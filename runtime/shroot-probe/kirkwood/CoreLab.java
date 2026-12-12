package org.casa.runtimecore;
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

    public static final class BootReceiver extends android.content.BroadcastReceiver {
        private static final String TAG = "CasaCoreBoot";

        @Override public void onReceive(android.content.Context context, Intent intent) {
            String action = intent.getAction();
            if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                    && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
            if (!context.getSharedPreferences(SETTINGS, MODE_PRIVATE).getBoolean(START_ON_BOOT, false)) {
                android.util.Log.i(TAG, "boot_start_disabled");
                return;
            }
            try {
                var files = context.getFilesDir();
                var library = libraryDirectory(files, layout(files));
                if (!new File(library, "names/corelab.json").isFile()) {
                    android.util.Log.i(TAG, "boot_library_not_ready");
                    return;
                }
                context.startForegroundService(new Intent(context, CoreLab.class).setAction(RUN_CONTINUOUSLY));
                android.util.Log.i(TAG, Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                        ? "updated_package_start_requested" : "boot_start_requested");
            } catch (IOException | IllegalStateException | SecurityException error) {
                android.util.Log.w(TAG, "boot_start_rejected=" + error.getClass().getSimpleName());
            }
        }
    }

    private boolean continuous;
    private volatile Process coreProcess;
    private volatile MatterRuntime matter;
    private volatile BleAdvertisements bluetooth;
    private volatile CloudflareRuntime cloudflare;
    private volatile boolean stopping;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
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
            new Thread(() -> {
                try { testCore(continuous); }
                finally { stopSelf(); }
            }, "casa-core-uid-lab").start();
        }
        return continuous ? START_STICKY : START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        stopping = true;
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

    private void testCore(boolean continuous) {
        File root = getFilesDir();
        File log = new File(root, "lab.log");
        String nativeDir = getApplicationInfo().nativeLibraryDir;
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
                    if (!unpackPreparedLibrary(root, log)) return;
                } else if (assets.contains("portable-backup.tar.zst") || assets.contains("core.tar.gz")) {
                    boolean portable = assets.contains("portable-backup.tar.zst");
                    if (!importArchive(command, root, log, portable)) return;
                } else {
                    report(log, "library_missing");
                    return;
                }
            }
            if (!check(command, List.of("path", "corelab"), root, log, "library_lookup")) return;
            if (!check(command, List.of("exec", "corelab", "--", "/bin/true"), root, log, "guest_check")) return;
            if (!check(command, List.of("exec", "corelab", "--", "/usr/local/bin/python3", "--version"),
                    root, log, "python_check")) return;
            var config = configDirectory(root, selectedLayout);
            Files.createDirectories(config.toPath());
            var configuration = new File(config, "configuration.yaml").toPath();
            if (Files.notExists(configuration)) Files.write(configuration,
                    ("homeassistant:\n  name: Casa UID Lab\nhttp:\n  server_host: 127.0.0.1\n"
                    + "  server_port: 39127\nonboarding:\napi:\nconfig:\nfrontend:\n")
                    .getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE_NEW);
            if (continuous && new File(config, ".storage/http").isFile()) {
                applyLanSetting(command, root, config, log);
            }
            if (continuous && !stopping) {
                var runtime = new MatterRuntime(this);
                matter = runtime;
                if (stopping) runtime.close();
                new Thread(() -> {
                    var matterLog = new File(root, "lab-matter.log");
                    try {
                        runtime.start(root, nativeDir, matterLog);
                    } catch (IOException | org.json.JSONException | RuntimeException | LinkageError error) {
                        String failure = "matter_start_error=" + error.getClass().getSimpleName();
                        android.util.Log.w("CasaMatter", failure);
                        try { report(matterLog, failure); }
                        catch (IOException ignored) { }
                        runtime.close();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        runtime.close();
                    }
                }, "casa-matter-lab").start();
            }
            if (continuous && !stopping) {
                var connector = new CloudflareRuntime();
                cloudflare = connector;
                if (stopping) connector.close();
                new Thread(() -> {
                    try {
                        connector.start(this, root, command);
                    } catch (IOException | RuntimeException error) {
                        android.util.Log.w("CasaCloudflare", "connector_error=" + error.getClass().getSimpleName());
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        connector.close();
                    }
                }, "casa-cloudflare").start();
            }
            if (continuous && !stopping && getSharedPreferences(SETTINGS, MODE_PRIVATE)
                    .getBoolean(BleAdvertisements.ENABLED, false)) {
                try {
                    installBluetoothComponent(config);
                    bluetooth = new BleAdvertisements(this, config);
                    if (stopping) bluetooth.stop();
                    else bluetooth.start();
                } catch (IOException error) {
                    android.util.Log.w("CasaBluetooth", "Could not install the Bluetooth integration", error);
                }
            }
            report(log, "starting_core");
            String bootstrap;
            try (var source = getAssets().open("loopback-homeassistant.py")) {
                bootstrap = new String(source.readAllBytes(), StandardCharsets.UTF_8);
            }
            var coreArguments = List.of("exec", "corelab", "--network", "host", "--bind-create",
                    config.getAbsolutePath(), "/config", "--", "/usr/local/bin/python3", "-c",
                    bootstrap, "--config", "/config");
            int consecutiveFailures = 0;
            while (!stopping) {
                long startedAt = android.os.SystemClock.elapsedRealtime();
                var core = run(command, coreArguments, root, log);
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
                int exit = core.waitFor();
                report(log, "core_exit=" + exit);
                if (!continuous || exit == 0 || stopping) break;
                if (exit == 100) {
                    report(log, "core_restart_requested");
                    Thread.sleep(1000);
                    continue;
                }
                if (android.os.SystemClock.elapsedRealtime() - startedAt >= 60_000) {
                    consecutiveFailures = 0;
                }
                if (++consecutiveFailures > 3) {
                    report(log, "core_retry_limit");
                    break;
                }
                report(log, "core_retry=" + consecutiveFailures);
                Thread.sleep(1000L << consecutiveFailures);
            }
        } catch (Exception | LinkageError error) {
            try { report(log, "error=" + error.getClass().getSimpleName()); }
            catch (IOException ignored) { }
        } finally {
            coreProcess = null;
        }
    }

    private void installBluetoothComponent(File config) throws IOException {
        var folder = new File(config, "custom_components/casa_ble").toPath();
        Files.createDirectories(folder);
        for (String file : List.of("manifest.json", "__init__.py")) {
            try (var source = getAssets().open("casa_ble/" + file)) {
                Files.copy(source, folder.resolve(file), StandardCopyOption.REPLACE_EXISTING);
            }
        }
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

    private void applyLanSetting(List<String> command, File root, File config, File log)
            throws IOException, org.json.JSONException, InterruptedException {
        String address = "";
        if (getSharedPreferences(SETTINGS, MODE_PRIVATE).getBoolean(LAN_ENABLED, false)) {
            var connectivity = getSystemService(android.net.ConnectivityManager.class);
            var active = connectivity.getActiveNetwork();
            var links = active == null ? null : connectivity.getLinkProperties(active);
            if (links != null) {
                for (var link : links.getLinkAddresses()) {
                    var candidate = link.getAddress();
                    if (candidate instanceof java.net.Inet4Address && candidate.isSiteLocalAddress()) {
                        address = candidate.getHostAddress();
                        break;
                    }
                }
            }
        }
        String helper;
        try (var source = getAssets().open("lan-access.py")) {
            helper = new String(source.readAllBytes(), StandardCharsets.UTF_8);
        }
        var arguments = List.of("exec", "corelab", "--network", "host", "--bind-create",
                config.getAbsolutePath(), "/config", "--", "/usr/local/bin/python3", "-c",
                helper, "/config", Integer.toString(configuredPort(root)), address);
        var update = run(command, arguments, root, log);
        if (!update.waitFor(30, TimeUnit.SECONDS)) {
            update.destroyForcibly();
            throw new IOException("LAN policy timed out");
        }
        int result = update.exitValue();
        report(log, "lan_policy_exit=" + result);
        if (result != 0 && result != 11) throw new IOException("LAN policy rejected configuration");
    }

    private boolean unpackPreparedLibrary(File root, File log) throws IOException, InterruptedException {
        report(log, "unpacking_prepared_library");
        var unpack = new ProcessBuilder("/system/bin/tar", "-xz", "-f", "-", "-C", root.getAbsolutePath())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
        try {
            try (var source = getAssets().open("prepared-library.tar.gz");
                 var sink = unpack.getOutputStream()) {
                source.transferTo(sink);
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
        return new ProcessBuilder(command).directory(root)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
    }

    private static void report(File log, String message) throws IOException {
        try (var out = new FileOutputStream(log, true)) {
            out.write((message + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }
}
