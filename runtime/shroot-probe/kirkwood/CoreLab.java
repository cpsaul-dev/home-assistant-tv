package org.casa.runtimecore;
import org.casa.diagnostics.TechnicalReports;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;

public final class CoreLab extends Service {
    private static final String CHANNEL = "casa-core-lab";
    private boolean started;

    static final String RUN_CONTINUOUSLY = "org.casa.runtimecore.RUN_CONTINUOUSLY";
    static final String SETTINGS = "lab";
    static final String LAN_ENABLED = "lan";
    static final String START_ON_BOOT = "start_on_boot";
    static final String KEEP_RUNNING = "keep_running";

    public static final class BootReceiver extends android.content.BroadcastReceiver {
        private static final String TAG = "CasaCoreBoot";

        @Override public void onReceive(android.content.Context context, Intent intent) {
            String action = intent.getAction();
            if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                    && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
            var settings = context.getSharedPreferences(SETTINGS, MODE_PRIVATE);
            boolean shouldStart = shouldStartAutomatically(settings,
                    Intent.ACTION_MY_PACKAGE_REPLACED.equals(action));
            if (!shouldStart) {
                android.util.Log.i(TAG, "automatic_start_disabled");
                return;
            }
            try {
                var files = context.getFilesDir();
                var library = libraryDirectory(files, layout(files));
                if (!new File(library, "names/corelab.json").isFile()) {
                    android.util.Log.i(TAG, "boot_library_not_ready");
                    ServerDiagnostics.record(files, "android", "boot_library_not_ready");
                    return;
                }
                context.startForegroundService(new Intent(context, CoreLab.class).setAction(RUN_CONTINUOUSLY));
                android.util.Log.i(TAG, Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                        ? "updated_package_start_requested" : "boot_start_requested");
            } catch (IOException | IllegalStateException | SecurityException error) {
                String event = "boot_start_rejected=" + error.getClass().getSimpleName();
                android.util.Log.w(TAG, event);
                ServerDiagnostics.record(context.getFilesDir(), "android", event);
            }
        }
    }

    /** On by default so the server comes back after a power cut; an explicit Stop is kept. */
    static boolean startOnBoot(android.content.SharedPreferences settings) {
        return settings.getBoolean(START_ON_BOOT, true);
    }

    static boolean shouldStartAutomatically(android.content.SharedPreferences settings, boolean packageReplaced) {
        boolean bootEnabled = startOnBoot(settings);
        return packageReplaced ? settings.getBoolean(KEEP_RUNNING, bootEnabled)
                : bootEnabled && settings.getBoolean(KEEP_RUNNING, true);
    }

    private static volatile long coreStartingUntil;
    private static volatile long matterStartingUntil;

    static boolean coreStarting() {
        return android.os.SystemClock.elapsedRealtime() < coreStartingUntil;
    }

    static boolean matterStarting() {
        return android.os.SystemClock.elapsedRealtime() < matterStartingUntil;
    }

    static void markStarting() {
        coreStartingUntil = android.os.SystemClock.elapsedRealtime() + CORE_START_GRACE_MS;
        matterStartingUntil = coreStartingUntil;
    }

    static void reportReadiness(boolean core, boolean matter) {
        if (core) coreStartingUntil = 0;
        if (matter) matterStartingUntil = 0;
    }

    private boolean continuous;
    private volatile Process coreProcess;
    private volatile MatterRuntime matter;
    private volatile BleAdvertisements bluetooth;
    private volatile CloudflareRuntime cloudflare;
    private volatile FcmBridge push;
    private volatile NtfyRuntime ntfy;
    private volatile boolean stopping;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        TechnicalReports.init(this);
        TechnicalReports.setTags(this::reportTags);
        var reportContext = getApplicationContext();
        TechnicalReports.setAttachments((failure, files) -> ServerDiagnostics.attach(reportContext, failure, files));
        var manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Casa Core Lab",
                NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Casa Core Lab")
                .setContentText("Testing a separate Home Assistant installation")
                .build());
        if (!started) {
            started = true;
            continuous = intent == null || RUN_CONTINUOUSLY.equals(intent.getAction());
            if (continuous) {
                markStarting();
                getSharedPreferences(SETTINGS, MODE_PRIVATE).edit().putBoolean(KEEP_RUNNING, true).apply();
            }
            new Thread(() -> {
                try { supervise(continuous); }
                finally { stopSelf(); }
            }, "casa-core-uid-lab").start();
        }
        return continuous ? START_STICKY : START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        TechnicalReports.setTags(null);
        stopping = true;
        var alerts = ntfy;
        if (alerts != null) alerts.close();
        coreStartingUntil = 0;
        matterStartingUntil = 0;
        var scan = bluetooth;
        if (scan != null) scan.stop();
        var runtime = matter;
        if (runtime != null) runtime.close();
        var connector = cloudflare;
        if (connector != null) connector.close();
        var core = coreProcess;
        if (core != null) core.destroy();
        super.onDestroy();
    }

    /**
     * Starts the server and, after a startup failure, tries again a limited number of times.
     * Each attempt first waits for the previous children to exit, so two servers never share data.
     */
    private void supervise(boolean continuous) {
        File root = getFilesDir();
        try {
            for (int attempt = 1; !stopping; attempt++) {
                if (!ChildProcesses.stopAll(CORE_SHUTDOWN_GRACE_MS)) {
                    ServerDiagnostics.record(root, "core", "previous_children_killed");
                }
                if (stopping) return;
                boolean retry = testCore(continuous);
                if (!continuous || stopping || !retry) return;
                if (!RetryPolicy.mayRetry(attempt, RetryPolicy.MAX_SERVICE_ATTEMPTS)) {
                    ServerDiagnostics.record(root, "core", "service_retries_exhausted");
                    return;
                }
                long wait = RetryPolicy.delayMs(attempt, 60_000, RetryPolicy.SERVICE_MAX_MS);
                ServerDiagnostics.record(root, "core", "service_retry=" + attempt);
                for (long slept = 0; slept < wait && !stopping; slept += 500) Thread.sleep(500);
                markStarting();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** One start attempt. Returns true when it failed in a way that another attempt may fix. */
    private boolean testCore(boolean continuous) {
        File root = getFilesDir();
        TechnicalReports.traceStart("casa.boot");
        try {
            // Home Assistant, Matter and backups all fail in odd ways on a nearly full disk.
            if (new android.os.StatFs(root.getAbsolutePath()).getAvailableBytes() < 1L << 30) {
                ServerDiagnostics.record(root, "android", "disk_low");
            }
        } catch (RuntimeException unknown) { /* Not reported. */ }
        ntfy = new NtfyRuntime();
        LogFiles.trim(new File(root, "lab-matter.log"));
        File log = new File(root, "lab.log");
        String nativeDir = getApplicationInfo().nativeLibraryDir;
        CoreNetworkInterfaces coreNetwork = null;
        try {
            String selectedLayout = layout(root);
            File library = libraryDirectory(root, selectedLayout);
            var command = List.of(nativeDir + "/libshroot_cli.so", "--runtime", nativeDir,
                    "--library", library.getAbsolutePath());
            Files.deleteIfExists(log.toPath());
            report(log, "network_loopback_retest");
            report(log, "app_uid=" + android.os.Process.myUid());
            if (new File(library, "names/corelab.json").isFile()) {
                report(log, "reusing_restored_library");
            } else {
                List<String> assets = Arrays.asList(getAssets().list(""));
                if (assets.contains("prepared-library.tar.gz")) {
                    if (!unpackPreparedLibrary(root, log)) return true;
                } else if (assets.contains("portable-backup.tar.zst") || assets.contains("core.tar.gz")) {
                    boolean portable = assets.contains("portable-backup.tar.zst");
                    if (!importArchive(command, root, log, portable)) return true;
                } else {
                    report(log, "library_missing");
                    return false;
                }
            }
            if (!startupCheck(continuous, root, () -> check(command, List.of("path", "corelab"), root, log, "library_lookup"))) return true;
            if (!startupCheck(continuous, root, () -> check(command, List.of("exec", "corelab", "--", "/bin/true"), root, log, "guest_check"))) return true;
            if (!startupCheck(continuous, root, () -> check(command, List.of("exec", "corelab", "--", "/usr/local/bin/python3", "--version"),
                    root, log, "python_check"))) return true;
            var config = configDirectory(root, selectedLayout);
            Files.createDirectories(config.toPath());
            var configuration = new File(config, "configuration.yaml").toPath();
            if (Files.notExists(configuration)) DurableFiles.replace(configuration,
                    ("homeassistant:\n  name: Casa\nhttp:\n  server_host: 127.0.0.1\n"
                    + "  server_port: 39127\nonboarding:\napi:\nconfig:\nfrontend:\n")
                    .getBytes(StandardCharsets.UTF_8));
            if (continuous && new File(config, ".storage/http").isFile()) {
                if (getSharedPreferences(SETTINGS, MODE_PRIVATE).getBoolean(LAN_ENABLED, false)
                        && localAddress().isEmpty()) {
                    report(log, "waiting_for_lan");
                    for (int i = 0; i < 60 && !stopping && localAddress().isEmpty(); i++) Thread.sleep(500);
                    if (stopping) return false;
                    if (localAddress().isEmpty()) report(log, "starting_loopback_only");
                }
                if (!startupCheck(true, root, () -> applyLanSetting(command, root, config, log))) return true;
            }
            if (continuous && !stopping) {
                try { RingInstall.prepare(getAssets(), config.toPath()); }
                catch (IOException | RuntimeException | LinkageError error) { report(log, "ring_install_failed"); }
            }
            if (continuous && !stopping) {
                try { AlarmoInstall.prepare(getAssets(), config.toPath()); }
                catch (IOException | RuntimeException | LinkageError error) { report(log, "alarmo_install_failed"); }
            }
            Thread matterWorker = null;
            boolean hasMatterLibrary = new File(root, "matter-library/names/matter-gnu.json").isFile();
            if (continuous && !stopping) {
                var runtime = new MatterRuntime(this);
                matter = runtime;
                if (stopping) runtime.close();
                matterWorker = new Thread(() -> {
                    var matterLog = new File(root, "lab-matter.log");
                    int failures = 0;
                    try {
                        // Wait for a late network after a power cut and restart after a crash, a limited number of times.
                        while (!stopping && !runtime.isClosed() && MatterRuntime.available(this, root)) {
                            long began = android.os.SystemClock.elapsedRealtime();
                            try {
                                runtime.start(root, nativeDir, matterLog);
                            } catch (IOException | org.json.JSONException | RuntimeException | LinkageError error) {
                                String failure = "matter_start_error=" + error.getClass().getSimpleName();
                                android.util.Log.w("CasaMatter", failure);
                                ServerDiagnostics.record(root, "matter", failure);
                            } finally {
                                matterStartingUntil = 0;
                            }
                            if (stopping || runtime.isClosed()) break;
                            failures = RetryPolicy.afterRun(failures, android.os.SystemClock.elapsedRealtime() - began);
                            if (!RetryPolicy.mayRetry(failures, RetryPolicy.MAX_FAILURES)) {
                                ServerDiagnostics.record(root, "matter", "matter_retries_exhausted");
                                break;
                            }
                            long wait = RetryPolicy.delayMs(failures, 5_000, RetryPolicy.MATTER_MAX_MS);
                            ServerDiagnostics.record(root, "matter", "matter_retry=" + failures);
                            for (long slept = 0; slept < wait && !stopping && !runtime.isClosed(); slept += 500) Thread.sleep(500);
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    } finally {
                        runtime.close();
                    }
                }, "casa-matter-lab");
                matterWorker.start();
            }
            if (continuous && !stopping) {
                var connector = new CloudflareRuntime();
                cloudflare = connector;
                if (stopping) connector.close();
                new Thread(() -> {
                    int failures = 0;
                    try {
                        // A router that is late after a power cut leaves no DNS at first: try again, a limited number of times.
                        while (!stopping && !connector.isClosed()) {
                            long began = android.os.SystemClock.elapsedRealtime();
                            boolean configured = true;
                            try {
                                configured = connector.start(this, root, command);
                            } catch (IOException | RuntimeException error) {
                                String event = "connector_error=" + error.getClass().getSimpleName();
                                android.util.Log.w("CasaCloudflare", event);
                                ServerDiagnostics.record(root, "cloudflare", event);
                            }
                            if (!configured || stopping || connector.isClosed()) break;
                            failures = RetryPolicy.afterRun(failures, android.os.SystemClock.elapsedRealtime() - began);
                            if (!RetryPolicy.mayRetry(failures, RetryPolicy.MAX_FAILURES)) {
                                ServerDiagnostics.record(root, "cloudflare", "connector_retries_exhausted");
                                break;
                            }
                            long wait = RetryPolicy.delayMs(failures, 5_000, RetryPolicy.TUNNEL_MAX_MS);
                            ServerDiagnostics.record(root, "cloudflare", "connector_retry=" + failures);
                            for (long slept = 0; slept < wait && !stopping && !connector.isClosed(); slept += 500) {
                                Thread.sleep(500);
                            }
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        connector.close();
                    }
                }, "casa-cloudflare").start();
            }
            if (continuous && !stopping) {
                boolean enabled = getSharedPreferences(SETTINGS, MODE_PRIVATE)
                        .getBoolean(BleAdvertisements.ENABLED, false);
                try {
                    if (enabled) installBluetoothComponent(config);
                    configureBluetoothYaml(configuration, enabled);
                    if (enabled) {
                        bluetooth = new BleAdvertisements(this, config);
                        if (stopping) bluetooth.stop();
                        else bluetooth.start();
                    }
                } catch (IOException error) {
                    ServerDiagnostics.record(root, "bluetooth", "configuration_error=" + error.getClass().getSimpleName());
                    android.util.Log.w("CasaBluetooth", "Bluetooth configuration failed");
                }
            }
            if (matterWorker != null && hasMatterLibrary) awaitMatter(matterWorker, log);
            if (stopping) return false;
            report(log, "starting_core");
            String bootstrap;
            try (var source = getAssets().open("loopback-homeassistant.py")) {
                bootstrap = new String(source.readAllBytes(), StandardCharsets.UTF_8);
            }
            var networkDirectory = new File(root, "core-network");
            coreNetwork = new CoreNetworkInterfaces(this, networkDirectory.toPath());
            var coreArguments = new java.util.ArrayList<>(List.of("exec", "corelab", "--network", "host",
                    "--bind-create", config.getAbsolutePath(), "/config",
                    "--bind-ro-create", networkDirectory.getAbsolutePath(), "/casa-core-network"));
            if (continuous && !stopping && NtfyRuntime.enabled(this)) {
                try {
                    File alerts = NtfyRuntime.directory(this);
                    Files.createDirectories(alerts.toPath());
                    Files.deleteIfExists(new File(alerts,"clients").toPath());
                    NtfyRuntime.install(this, config.toPath());
                    try {
                        push=new FcmBridge(this);
                        String name=push.start();
                        coreArguments.addAll(List.of("--env","CASA_FCM="+name));
                    } catch (IOException error) { ServerDiagnostics.record(root,"fcm","bridge_error"); }
                    // Home Assistant delivers alerts to Hogar itself now: the old ntfy relay is not started.
                    Files.deleteIfExists(new File(alerts,"bus.sock").toPath());
                    coreArguments.addAll(List.of("--bind-create",alerts.getAbsolutePath(),"/casa-alerts",
                            "--env","CASA_NTFY=1"));
                } catch (Exception | LinkageError failure) {
                    // Notifications are optional: a failure here must never stop Home Assistant or Matter.
                    ServerDiagnostics.record(root,"ntfy","install_error=" + failure.getClass().getSimpleName());
                }
            }
            // DNS servers are inserted here before every launch, so a network that came up late is used.
            int dnsPosition = coreArguments.size();
            if (continuous && CloudflareTokenStore.exists(root)
                    && Arrays.asList(getAssets().list("")).contains(CloudflareRuntime.ASSET)) {
                coreArguments.addAll(List.of("--env", "CASA_CLOUDFLARE_PROXY=1"));
            }
            File dreame = DreameRuntime.prepare(this, root, log);
            if (dreame != null) {
                coreArguments.addAll(List.of("--bind-ro-create", dreame.getAbsolutePath(),
                        "/casa-dreame", "--env", "LD_LIBRARY_PATH=/casa-dreame/lib"));
                if (new File(dreame, "wheels").isDirectory()) {
                    coreArguments.addAll(List.of("--env", "UV_FIND_LINKS=/casa-dreame/wheels"));
                }
            }
            if (TechnicalReports.available()) {
                // The reporter is always loaded; it only sends while state.json exists (reporting allowed).
                var reports = reportsDirectory(this);
                try (var source = getAssets().open("casa_reports.py")) {
                    Files.createDirectories(reports.toPath());
                    DurableFiles.replace(new File(reports, "reporter.py").toPath(), source.readAllBytes());
                    TechnicalReports.mirrorTo(new File(reports, "state.json"));
                    coreArguments.addAll(List.of("--bind-ro-create", reports.getAbsolutePath(), "/casa-reports"));
                } catch (IOException | RuntimeException error) { report(log, "reports_unavailable"); }
            }
            coreArguments.addAll(List.of("--", "/usr/local/bin/python3", "-c",
                    bootstrap, "--config", "/config"));
            int consecutiveFailures = 0;
            var lifecycle = new File(config, ".casa-core-lifecycle").toPath();
            List<java.net.InetAddress> lastResolvers = List.of();
            boolean firstLaunch = true;
            while (!stopping) {
                Files.deleteIfExists(lifecycle);
                if (continuous && !firstLaunch && lanPending() && new File(config, ".storage/http").isFile()) {
                    try { applyLanSetting(command, root, config, log); }
                    catch (IOException | RuntimeException error) { report(log, "lan_reapply_failed"); }
                }
                firstLaunch = false;
                var resolvers = androidDns(this);
                if (resolvers.isEmpty()) resolvers = lastResolvers;
                lastResolvers = resolvers;
                var launchArguments = new java.util.ArrayList<>(coreArguments.subList(0, dnsPosition));
                for (var address : resolvers) {
                    launchArguments.add("--dns");
                    launchArguments.add(address.getHostAddress());
                }
                launchArguments.addAll(coreArguments.subList(dnsPosition, coreArguments.size()));
                report(log, "core_android_dns_count=" + resolvers.size());
                if (continuous) coreStartingUntil = android.os.SystemClock.elapsedRealtime() + CORE_START_GRACE_MS;
                var core = run(command, launchArguments, root, log);
                coreProcess = core;
                if (stopping) {
                    core.destroy();
                    break;
                }
                if (!continuous && !core.waitFor(5, TimeUnit.MINUTES)) {
                    report(log, "core_timeout");
                    core.destroyForcibly();
                    break;
                }
                var result = continuous ? waitForCore(core, root, lifecycle, log) : new CoreResult(core.waitFor(), false, false);
                int exit = result.exitCode;
                report(log, "core_exit=" + exit);
                if (!continuous || stopping || (exit == 0 && !result.timedOut)) break;
                if (result.healthy) consecutiveFailures = 0;
                if (exit == 100 && !result.timedOut) {
                    report(log, "core_restart_requested");
                    Thread.sleep(1000);
                    continue;
                }
                // Cover a fault right after a power cut, then give up instead of retrying forever.
                if (!RetryPolicy.mayRetry(++consecutiveFailures, RetryPolicy.MAX_FAILURES)) {
                    report(log, "core_retries_exhausted");
                    TechnicalReports.traceFinish("internal_error");
                    break;
                }
                long wait = RetryPolicy.delayMs(consecutiveFailures, 2_000, RetryPolicy.CORE_MAX_MS);
                report(log, "core_retry=" + consecutiveFailures);
                for (long slept = 0; slept < wait && !stopping; slept += 500) Thread.sleep(500);
            }
            return false;
        } catch (Exception | LinkageError error) {
            try { report(log, "error=" + error.getClass().getSimpleName()); }
            catch (IOException ignored) { }
            return true;
        } finally {
            // Stop everything this attempt started, so a later attempt starts from a clean state.
            var child = coreProcess;
            coreProcess = null;
            if (child != null && child.isAlive()) child.destroy();
            var alerts = push;
            push = null;
            if (alerts != null) alerts.close();
            var bus = ntfy;
            if (bus != null) bus.close();
            if (coreNetwork != null) coreNetwork.close();
            var runtime = matter;
            if (runtime != null) runtime.close();
            var connector = cloudflare;
            if (connector != null) connector.close();
            var scan = bluetooth;
            bluetooth = null;
            if (scan != null) scan.stop();
        }
    }

    private static final long CORE_START_GRACE_MS = 180_000;
    private static final long CORE_LOST_GRACE_MS = 45_000;
    /** Running Home Assistant that answers no HTTP for this long is restarted. */
    private static final long CORE_UNRESPONSIVE_MS = 90_000;
    private static final long CORE_SHUTDOWN_GRACE_MS = 240_000;

    private static final class CoreResult {
        final int exitCode;
        final boolean healthy;
        final boolean timedOut;

        CoreResult(int exitCode, boolean healthy, boolean timedOut) {
            this.exitCode = exitCode;
            this.healthy = healthy;
            this.timedOut = timedOut;
        }
    }

    private CoreResult waitForCore(Process core, File root, Path lifecycle, File log) throws IOException, InterruptedException {
        long startedAt = android.os.SystemClock.elapsedRealtime();
        long lastSeen = 0;
        long firstSeen = 0;
        int port = 0;
        boolean healthy = false;
        String observedPhase = "";
        long phaseSince = startedAt;
        long answeredAt = 0;
        long httpCheckedAt = 0;
        while (!core.waitFor(5, TimeUnit.SECONDS)) {
            if (stopping) {
                core.destroy();
                return new CoreResult(0, healthy, false);
            }
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - logsTrimmedAt >= 600_000) {
                logsTrimmedAt = now;
                LogFiles.trim(log);
                LogFiles.trim(new File(root, "lab-matter.log"));
            }
            if (lastSeen != 0 && now - lanCheckedAt >= 30_000 && now - lanRestartAt >= 3_600_000) {
                lanCheckedAt = now;
                if (lanPending()) {
                    lanRestartAt = now;
                    // LAN access was requested but started on loopback only; apply it now that the network is back.
                    report(log, "lan_address_available_restart");
                    core.destroy();
                    if (!core.waitFor(CORE_SHUTDOWN_GRACE_MS, TimeUnit.MILLISECONDS)) {
                        core.destroyForcibly();
                        if (!core.waitFor(5, TimeUnit.SECONDS)) throw new IOException("Core worker did not stop");
                    }
                    return new CoreResult(100, healthy, false);
                }
            }
            String phase = corePhase(lifecycle);
            if (!phase.equals(observedPhase)) {
                if (!phase.isEmpty()) report(log, "core_phase=" + phase);
                if (!phase.isEmpty() && !observedPhase.startsWith("stopping_")) phaseSince = now;
                observedPhase = phase;
            }
            if (port == 0 || lastSeen == 0 || now - lastSeen >= 10_000) {
                try { port = configuredPort(root); }
                catch (IOException | org.json.JSONException failure) {
                    // A config file being replaced during restart can be read on the next pass.
                }
            }
            if (port != 0 && corePortOpen(port)) {
                // An open port is not enough: in 0.2.28 Home Assistant froze with the port open. Once it has
                // reported running, it must also answer HTTP. The wait leaves time for the loop watcher in
                // casa_reports.py (30 s) to send where each thread was stuck before Home Assistant is restarted.
                if (phase.equals("running") && now - httpCheckedAt >= 15_000) {
                    httpCheckedAt = now;
                    if (coreAnswers(port)) answeredAt = now;
                    else if (now - Math.max(answeredAt, phaseSince) >= CORE_UNRESPONSIVE_MS) {
                        report(log, "core_unresponsive_timeout");
                        core.destroy();
                        if (!core.waitFor(CORE_SHUTDOWN_GRACE_MS, TimeUnit.MILLISECONDS)) {
                            core.destroyForcibly();
                            if (!core.waitFor(5, TimeUnit.SECONDS)) throw new IOException("Core worker did not stop");
                        }
                        return new CoreResult(core.exitValue(), healthy, true);
                    }
                }
                if (firstSeen == 0) {
                    firstSeen = now;
                    report(log, "core_port_open");
                    TechnicalReports.traceFinish("ok");
                }
                healthy |= now - firstSeen >= 60_000;
                lastSeen = now;
                coreStartingUntil = 0;
                continue;
            }
            boolean shuttingDown = phase.startsWith("stopping_");
            boolean withinGrace = shuttingDown ? now - phaseSince < CORE_SHUTDOWN_GRACE_MS
                    : lastSeen == 0 ? now - startedAt < CORE_START_GRACE_MS : now - lastSeen < CORE_LOST_GRACE_MS;
            if (withinGrace) continue;
            boolean requestedStop = phase.equals("stopping_normal") || phase.equals("exited_normal");
            report(log, "core_watchdog_phase=" + (phase.isEmpty() ? "unknown" : phase));
            report(log, requestedStop ? "core_stop_watchdog_timeout"
                    : lastSeen == 0 ? "core_start_watchdog_timeout" : "core_port_lost_watchdog_restart");
            core.destroy();
            if (!core.waitFor(10, TimeUnit.SECONDS)) {
                core.destroyForcibly();
                if (!core.waitFor(5, TimeUnit.SECONDS)) throw new IOException("Core worker did not stop");
            }
            return new CoreResult(requestedStop ? 0 : core.exitValue(), healthy, !requestedStop);
        }
        return new CoreResult(core.exitValue(), healthy, false);
    }

    private static String corePhase(Path lifecycle) {
        try {
            if (Files.size(lifecycle) > 40) return "";
            String phase = new String(Files.readAllBytes(lifecycle), StandardCharsets.UTF_8).trim();
            return Set.of("booting", "running", "stopping_restart", "stopping_normal",
                    "exited_restart", "exited_normal", "exited_error").contains(phase) ? phase : "";
        } catch (IOException ignored) {
            return "";
        }
    }

    /** True when Home Assistant answers an HTTP request at all (any status). */
    private static boolean coreAnswers(int port) {
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + port + "/manifest.json")
                    .openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(2000);
            connection.setReadTimeout(8000);
            return connection.getResponseCode() > 0;
        } catch (IOException error) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static boolean corePortOpen(int port) {
        try (var socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress("127.0.0.1", port), 700);
            return true;
        } catch (IOException error) {
            return false;
        }
    }

    private void awaitMatter(Thread worker, File log) throws IOException, InterruptedException {
        long deadline = android.os.SystemClock.elapsedRealtime() + 60_000;
        while (!stopping && worker.isAlive() && android.os.SystemClock.elapsedRealtime() < deadline) {
            if (MatterRuntime.websocketReady()) {
                report(log, "matter_ready_before_core");
                return;
            }
            worker.join(500);
        }
        if (!stopping) report(log, "starting_core_without_matter");
    }

    private static final String MANAGED_BLUETOOTH = "# Casa Server Bluetooth (managed)\ncasa_ble:\n";

    private void configureBluetoothYaml(java.nio.file.Path configuration, boolean enabled) throws IOException {
        String current = new String(Files.readAllBytes(configuration), StandardCharsets.UTF_8);
        String updated = current;
        if (enabled && !java.util.regex.Pattern.compile("(?m)^[\"']?casa_ble[\"']?[ \t]*:")
                .matcher(current).find()) {
            updated = current + (current.endsWith("\n") || current.isEmpty() ? "" : "\n") + MANAGED_BLUETOOTH;
        } else if (!enabled && current.endsWith(MANAGED_BLUETOOTH)) {
            updated = current.substring(0, current.length() - MANAGED_BLUETOOTH.length());
        }
        if (updated.equals(current)) return;
        DurableFiles.replace(configuration, updated.getBytes(StandardCharsets.UTF_8));
    }

    private void installBluetoothComponent(File config) throws IOException {
        var folder = new File(config, "custom_components/casa_ble").toPath();
        Files.createDirectories(folder);
        for (String file : List.of("manifest.json", "__init__.py", "gatt.py")) {
            try (var source = getAssets().open("casa_ble/" + file)) {
                DurableFiles.replace(folder.resolve(file), source.readAllBytes());
            }
        }
    }

    /** Current state of each part, as short codes for error reports. */
    private void reportTags(java.util.Map<String, String> tags) {
        var core = coreProcess;
        tags.put("core", core != null && core.isAlive() ? "up" : "down");
        tags.put("matter", matter != null ? "on" : "off");
        tags.put("tunnel", cloudflare != null ? "on" : "off");
        tags.put("bluetooth", bluetooth != null ? "on" : "off");
        tags.put("push", push != null ? "fcm" : ntfy != null && NtfyRuntime.enabled(this) ? "ntfy" : "none");
        tags.put("mode", continuous ? "server" : "test");
    }

    static File reportsDirectory(android.content.Context context) {
        return new File(context.getFilesDir(), "technical-reports-core");
    }

    private static String layout(File root) throws IOException {
        var marker = new File(root, "active-layout").toPath();
        if (Files.notExists(marker)) return "default";
        String selected = new String(Files.readAllBytes(marker), StandardCharsets.UTF_8).trim();
        if (!selected.equals("next") && !selected.equals("migrated")) throw new IOException("Invalid runtime layout");
        return selected;
    }

    private static File libraryDirectory(File root, String layout) {
        return new File(root, layout.equals("default") ? "library" : "core-next-library");
    }

    /** Folder name of the active Home Assistant configuration under the app files. */
    static String configDirectoryName(File root) throws IOException {
        return configDirectory(root, layout(root)).getName();
    }

    private static File configDirectory(File root, String layout) {
        return new File(root, layout.equals("migrated") ? "migration-config" : "config");
    }

    static int configuredPort(File root) throws IOException, org.json.JSONException {
        var storage = new File(configDirectory(root, layout(root)), ".storage/http").toPath();
        if (Files.notExists(storage)) return 39127;
        var document = new org.json.JSONObject(new String(Files.readAllBytes(storage), StandardCharsets.UTF_8));
        var data = document.getJSONObject("data");
        var pending = data.optJSONObject("pending");
        int port = pending == null
                ? data.getJSONObject("stable").getInt("server_port") : pending.getInt("server_port");
        if (port < 1024 || port > 65535) throw new IOException("Invalid Home Assistant port");
        return port;
    }

    static List<java.net.InetAddress> androidDns(android.content.Context context) {
        var connectivity = context.getSystemService(android.net.ConnectivityManager.class);
        var active = connectivity == null ? null : connectivity.getActiveNetwork();
        var links = active == null ? null : connectivity.getLinkProperties(active);
        return links == null ? List.of() : links.getDnsServers();
    }

    private boolean startupCheck(boolean continuous, File root, StartupChecks.Probe probe)
            throws IOException, InterruptedException {
        boolean ready = StartupChecks.run(continuous, () -> stopping, probe, attempt -> {
            markStarting();
            ServerDiagnostics.record(root, "core", "startup_retry=" + attempt);
        }, Thread::sleep);
        if (!ready && !stopping) ServerDiagnostics.record(root, "core", "startup_check_failed");
        return ready;
    }

    private volatile String lanApplied = "";
    private long logsTrimmedAt;
    private long lanCheckedAt;
    private long lanRestartAt = -3_600_000;

    /** True when LAN access is on but Core is not yet listening on the current LAN address. */
    private boolean lanPending() {
        if (!getSharedPreferences(SETTINGS, MODE_PRIVATE).getBoolean(LAN_ENABLED, false)) return false;
        String current = localAddress();
        return !current.isEmpty() && !current.equals(lanApplied);
    }

    private String localAddress() {
        var connectivity = getSystemService(android.net.ConnectivityManager.class);
        var active = connectivity.getActiveNetwork();
        var links = active == null ? null : connectivity.getLinkProperties(active);
        if (links != null) {
            for (var link : links.getLinkAddresses()) {
                var candidate = link.getAddress();
                if (candidate instanceof java.net.Inet4Address && candidate.isSiteLocalAddress()) {
                    return candidate.getHostAddress();
                }
            }
        }
        return "";
    }

    private boolean applyLanSetting(List<String> command, File root, File config, File log)
            throws IOException, InterruptedException {
        String address = getSharedPreferences(SETTINGS, MODE_PRIVATE).getBoolean(LAN_ENABLED, false)
                ? localAddress() : "";
        String helper;
        try (var source = getAssets().open("lan-access.py")) {
            helper = new String(source.readAllBytes(), StandardCharsets.UTF_8);
        }
        int port;
        try { port = configuredPort(root); }
        catch (org.json.JSONException invalid) { throw new IOException("Invalid port configuration", invalid); }
        var arguments = List.of("exec", "corelab", "--network", "host", "--bind-create",
                config.getAbsolutePath(), "/config", "--", "/usr/local/bin/python3", "-c",
                helper, "/config", Integer.toString(port), address);
        var update = run(command, arguments, root, log);
        if (!update.waitFor(90, TimeUnit.SECONDS)) {
            update.destroyForcibly();
            if (!update.waitFor(5, TimeUnit.SECONDS)) throw new IllegalStateException("LAN helper still active");
            report(log, "lan_policy_timeout");
            return false;
        }
        int result = update.exitValue();
        report(log, "lan_policy_exit=" + result);
        if (result >= 12 && result <= 19) throw new SecurityException("LAN policy rejected configuration");
        // 11 means onboarding is not finished; do not keep restarting Core for it.
        if (result == 0 || result == 11) lanApplied = address;
        return result == 0 || result == 11;
    }

    private boolean unpackPreparedLibrary(File root, File log) throws IOException, InterruptedException {
        report(log, "unpacking_prepared_library");
        var unpack = new ProcessBuilder("/system/bin/tar", "-xz", "-f", "-", "-C", root.getAbsolutePath())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
        try {
            try (var source = getAssets().open("prepared-library.tar.gz");
                 var sink = unpack.getOutputStream()) {
                byte[] buffer = new byte[65536];
                for (int read; (read = source.read(buffer)) != -1; ) sink.write(buffer, 0, read);
            }
            if (!unpack.waitFor(10, TimeUnit.MINUTES)) {
                report(log, "unpack_timeout");
                return false;
            }
            report(log, "unpack_exit=" + unpack.exitValue());
            return unpack.exitValue() == 0;
        } finally {
            if (unpack.isAlive()) unpack.destroyForcibly();
        }
    }

    private boolean importArchive(List<String> command, File root, File log, boolean portable)
            throws IOException, InterruptedException {
        String asset = portable ? "portable-backup.tar.zst" : "core.tar.gz";
        File image = new File(root, asset);
        report(log, "copying_image");
        try (var source = getAssets().open(asset)) {
            Files.copy(source, image.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        report(log, portable ? "restoring_portable_library" : "importing_core");
        List<String> args = portable
                ? List.of("restore", image.getAbsolutePath(), "--name", "corelab")
                : List.of("install", image.getAbsolutePath(), "--rootfs", "--name", "corelab");
        var importer = run(command, args, root, log);
        if (!importer.waitFor(45, TimeUnit.MINUTES)) {
            importer.destroyForcibly();
            report(log, "import_timeout");
            return false;
        }
        report(log, "import_exit=" + importer.exitValue());
        Files.deleteIfExists(image.toPath());
        return importer.exitValue() == 0;
    }

    private static boolean check(List<String> command, List<String> args, File root, File log, String name)
            throws IOException, InterruptedException {
        var child = run(command, args, root, log);
        if (!child.waitFor(30, TimeUnit.SECONDS)) {
            child.destroyForcibly();
            if (!child.waitFor(5, TimeUnit.SECONDS)) throw new IllegalStateException("Probe still active");
            report(log, name + "_timeout");
            return false;
        }
        report(log, name + "_exit=" + child.exitValue());
        return child.exitValue() == 0;
    }

    private static java.lang.Process run(List<String> base, List<String> args, File root, File log)
            throws IOException {
        var command = new ArrayList<>(base);
        command.addAll(args);
        return ChildProcesses.track(new ProcessBuilder(command).directory(root)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start());
    }

    private static void report(File log, String message) throws IOException {
        android.util.Log.i("CasaRuntime", message);
        if (!message.startsWith("app_uid=")) ServerDiagnostics.record(log.getParentFile(), "core", message);
        // A full disk must not stop the supervisor: losing a log line is better than losing Core.
        try (var out = new FileOutputStream(log, true)) {
            out.write((message + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            android.util.Log.w("CasaRuntime", "runtime_log_unavailable");
        }
    }
}
