package org.homeruntime.tv;

import android.content.Context;
import android.os.Binder;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

public final class RuntimeService extends IRuntimeService.Stub {
    private final int clientUid;
    private final Context context;
    private final RuntimeInstaller installer;
    private final android.content.res.AssetManager assets;
    private volatile Process server;
    private volatile int stage;
    private volatile int percentage;
    private volatile boolean installing;
    private String startupResult = "";
    private int currentPort = RuntimeInstaller.PORT;
    private RuntimeInstaller.Selection trialSelection;
    private java.nio.file.Path stopRequest;
    private Process intentionalStop;
    private Process deferredUpdateRecovery;
    private Process lastHealthy;
    private volatile Process fullyStarted;
    private static final byte[] CORE_STARTED = "HOME_RUNTIME_CORE_STARTED\n"
            .getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private int restartAttempts;
    private final java.util.concurrent.locks.ReentrantLock matterLifecycle =
            new java.util.concurrent.locks.ReentrantLock();
    private Process matter;

    public RuntimeService(Context context) {
        this.context = context;
        clientUid = context.getApplicationInfo().uid;
        assets = context.getAssets();
        installer = new RuntimeInstaller(assets);
    }

    private void verifyCaller() {
        if (Binder.getCallingUid() != clientUid) throw new SecurityException("Cliente no autorizado.");
    }

    @Override public synchronized String start(String activeLanAddress) {
        verifyCaller();
        if (server == null || !server.isAlive()) {
            deferredUpdateRecovery = null;
            restartAttempts = 0;
        }
        installing = true;
        try {
            startupResult = startInternal(activeLanAddress);
            return startupResult;
        } finally {
            installing = false;
        }
    }

    @Override public boolean isInstalling() {
        verifyCaller();
        return installing;
    }

    @Override public synchronized String awaitStartup() {
        verifyCaller();
        return startupResult;
    }

    private String startInternal(String activeLanAddress) {
        if (server != null && server.isAlive()) {
            stage = 4;
            startBundledMatter();
            return "";
        }
        try {
            if (!installer.available()) return context.getString(R.string.server_bundle_missing);
            percentage = 0;
            installer.install(value -> stage = value, value -> percentage = value);
            stage = 4;
            Process setup = prepareConfiguration(activeLanAddress);
            if (!setup.waitFor(10, TimeUnit.SECONDS)) {
                setup.destroyForcibly();
                return context.getString(R.string.server_prepare_timeout);
            }
            if (setup.exitValue() != 0) return context.getString(R.string.server_prepare_failed);
            try (var output = new java.io.BufferedReader(new java.io.InputStreamReader(
                    setup.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                currentPort = Integer.parseInt(output.readLine());
            }
            if (RuntimeHealth.portInUse(currentPort)) return context.getString(R.string.server_port_busy);
            var control = java.nio.file.Files.createTempDirectory(RuntimeInstaller.ROOT.toPath(), ".core-control-",
                    java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                            java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")));
            try {
                server = processFor(selection(), java.util.List.of("--bind-ro-create", control.toString(),
                                "/tmp/home-runtime-control"), "host", "/usr/local/bin/python3", "-c",
                        "import base64,sys; exec(base64.b64decode(sys.argv.pop(1))); exec(base64.b64decode(sys.argv.pop(1)))",
                        encodedAsset("core-control.py"), encodedAsset("streamer-homeassistant.py"),
                        "--config", selection().config())
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.PIPE).start();
            } catch (IOException | RuntimeException exception) {
                java.nio.file.Files.deleteIfExists(control);
                throw exception;
            }
            stopRequest = control.resolve("stop");
            captureLog(server, trialSelection != null);
            watchExit(server, control, activeLanAddress);
            startBundledMatter();
            return "";
        } catch (RuntimeException exception) {
            android.util.Log.e(Diagnostics.TAG, "runtime_exception phase=" + stage, exception);
            return context.getString(R.string.server_runtime_failure);
        } catch (IOException exception) {
            android.util.Log.e(Diagnostics.TAG, "server_failure phase=" + stage + " type=" + exception.getClass().getSimpleName());
            return context.getString(exception instanceof RuntimeInstaller.InsufficientSpace
                    ? R.string.server_storage_needed : R.string.server_runtime_failure);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return context.getString(R.string.server_start_interrupted);
        }
    }

    private void startBundledMatter() {
        if (!installer.matterAvailable()) return;
        Thread worker = new Thread(() -> {
            if (!matterLifecycle.tryLock()) return;
            try {
                if (!installer.installed() || (matter != null && matter.isAlive())) return;
                if (RuntimeHealth.portInUse(RuntimeInstaller.MATTER_PORT)) {
                    android.util.Log.i(Diagnostics.TAG, RuntimeHealth.matterUpgrade(RuntimeInstaller.MATTER_PORT)
                            ? "matter_existing_websocket" : "matter_port_unavailable");
                    return;
                }
                matter = installer.startMatter();
                long deadline = android.os.SystemClock.elapsedRealtime() + 60_000;
                while (matter.isAlive() && android.os.SystemClock.elapsedRealtime() < deadline) {
                    if (RuntimeHealth.matterUpgrade(RuntimeInstaller.MATTER_PORT)) {
                        android.util.Log.i(Diagnostics.TAG, "matter_listening");
                        return;
                    }
                    Thread.sleep(1000);
                }
                android.util.Log.w(Diagnostics.TAG, "matter_not_listening");
            } catch (IOException | RuntimeException exception) {
                android.util.Log.w(Diagnostics.TAG, "matter_start_failed type=" + exception.getClass().getSimpleName());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                matterLifecycle.unlock();
            }
        }, "home-runtime-matter");
        worker.start();
    }

    @Override public synchronized String stop() {
        verifyCaller();
        deferredUpdateRecovery = null;
        intentionalStop = server;
        if (server == null || !server.isAlive()) return context.getString(R.string.server_stop_inactive);
        try {
            requestStop();
            return context.getString(R.string.server_stop_requested);
        } catch (IOException exception) {
            android.util.Log.w(Diagnostics.TAG, "runtime_stop_failed", exception);
            return context.getString(R.string.server_runtime_failure);
        }
    }

    @Override public int stage() {
        verifyCaller();
        int current = stage;
        return current == 3 && installer.imagePublished() ? 5 : current;
    }

    @Override public int progressPercent() {
        verifyCaller();
        return percentage;
    }

    @Override public synchronized boolean isReady() {
        verifyCaller();
        return server != null && server == fullyStarted && server.isAlive() && responding();
    }

    @Override public synchronized boolean isRunning() {
        verifyCaller();
        return server != null && server.isAlive();
    }

    private void captureLog(Process running, boolean trial) {
        Thread logger = new Thread(() -> {
            String filename = trial ? "home-assistant-update.log" : "home-assistant-runtime.log";
            File destination = new File(RuntimeInstaller.ROOT, filename);
            try (var source = running.getInputStream();
                 var target = new java.io.RandomAccessFile(destination, "rw")) {
                target.setLength(0);
                byte[] buffer = new byte[4096];
                int count;
                int matched = 0;
                while ((count = source.read(buffer)) != -1) {
                    if (fullyStarted != running) {
                        for (int i = 0; i < count; i++) {
                            if (buffer[i] == CORE_STARTED[matched]) {
                                if (++matched == CORE_STARTED.length) {
                                    if (server == running) fullyStarted = running;
                                    matched = 0;
                                    break;
                                }
                            } else {
                                matched = buffer[i] == CORE_STARTED[0] ? 1 : 0;
                            }
                        }
                    }
                    if (target.length() + count > 128 * 1024) {
                        target.setLength(0);
                        target.seek(0);
                    }
                    target.write(buffer, 0, count);
                }
            } catch (IOException exception) {
                android.util.Log.w(Diagnostics.TAG, "runtime_log_unavailable");
            }
        }, "home-assistant-output");
        logger.setDaemon(true);
        logger.start();
    }

    @Override public synchronized String restart(String activeLanAddress) {
        verifyCaller();
        deferredUpdateRecovery = null;
        try {
            stopOwnedProcess();
            return start(activeLanAddress);
        } catch (IOException exception) {
            return context.getString(R.string.server_stop_waiting);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return context.getString(R.string.server_restart_interrupted);
        }
    }

    @Override public synchronized String setLanAccess(boolean enabled, String activeLanAddress) {
        verifyCaller();
        String address = enabled && activeLanAddress != null ? activeLanAddress : "";
        if (enabled && address.isEmpty()) return context.getString(R.string.server_lan_no_address);
        if (!installer.installed()) return context.getString(R.string.server_lan_incomplete);
        boolean wasRunning = server != null && server.isAlive();
        if (!wasRunning && RuntimeHealth.portInUse(currentPort)) {
            return context.getString(R.string.server_lan_busy);
        }
        try {
            stopOwnedProcess();
            Process update = process("/usr/local/bin/python3", "-c",
                    "import base64,sys; source=sys.argv.pop(1); exec(base64.b64decode(source))",
                    encodedAsset("lan-access.py"), selection().config(),
                    Integer.toString(currentPort), address).start();
            if (!update.waitFor(60, TimeUnit.SECONDS)) {
                update.destroyForcibly();
                if (wasRunning) start(activeLanAddress);
                return context.getString(R.string.server_lan_error);
            }
            if (update.exitValue() != 0 && wasRunning) start(activeLanAddress);
            return switch (update.exitValue()) {
                case 0 -> start(activeLanAddress);
                case 11 -> context.getString(R.string.server_lan_incomplete);
                case 12 -> context.getString(R.string.server_lan_custom);
                default -> context.getString(R.string.server_lan_error);
            };
        } catch (IOException exception) {
            return context.getString(R.string.server_lan_error);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return context.getString(R.string.server_lan_error);
        }
    }

    @Override public synchronized int port() {
        verifyCaller();
        return currentPort;
    }

    @Override public synchronized String setPort(int port, String activeLanAddress) {
        verifyCaller();
        if (port < 1024 || port > 65535) return context.getString(R.string.server_port_invalid);
        if (port == currentPort) return "";
        if (server == null || !server.isAlive() || !responding()) {
            return context.getString(R.string.server_lan_busy);
        }
        int previous = currentPort;
        try {
            stopOwnedProcess();
            int status = writePort(previous, port);
            if (status != 0) {
                start(activeLanAddress);
                return context.getString(status == 15 ? R.string.server_port_busy : R.string.server_lan_custom);
            }
            if (start(activeLanAddress).isEmpty() && waitForPort()) return "";
            stopOwnedProcess();
            if (writePort(port, previous) == 0 && start(activeLanAddress).isEmpty() && waitForPort()) {
                return context.getString(R.string.server_port_reverted);
            }
        } catch (IOException exception) {
            android.util.Log.w(Diagnostics.TAG, "port_change_failed", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        return context.getString(R.string.server_port_recovery);
    }

    private int writePort(int previous, int requested) throws IOException, InterruptedException {
        Process update = process("/usr/local/bin/python3", "-c",
                "import base64,sys; source=sys.argv.pop(1); exec(base64.b64decode(source))",
                encodedAsset("lan-access.py"), selection().config(),
                Integer.toString(previous), "--port", Integer.toString(requested)).start();
        if (!update.waitFor(15, TimeUnit.SECONDS)) {
            update.destroyForcibly();
            throw new IOException("HTTP configuration change timed out");
        }
        return update.exitValue();
    }

    private boolean waitForPort() throws InterruptedException {
        long deadline = android.os.SystemClock.elapsedRealtime() + 180_000;
        while (server != null && server.isAlive() && android.os.SystemClock.elapsedRealtime() < deadline) {
            if (fullyStarted == server && responding()) return true;
            Thread.sleep(1500);
        }
        return false;
    }

    @Override public synchronized String remove() {
        verifyCaller();
        if (!matterLifecycle.tryLock()) return context.getString(R.string.server_remove_busy);
        try {
            if (matter != null && matter.isAlive()) {
                matter.destroy();
                if (!matter.waitFor(15, TimeUnit.SECONDS)) return context.getString(R.string.server_remove_busy);
            }
            if (new File(RuntimeInstaller.ROOT, "matter-tools").isDirectory()
                    && RuntimeHealth.portInUse(RuntimeInstaller.MATTER_PORT)) {
                return context.getString(R.string.server_remove_busy);
            }
            deferredUpdateRecovery = null;
            stopOwnedProcess();
            if (RuntimeHealth.portInUse(currentPort)) return context.getString(R.string.server_remove_busy);
            installer.remove();
            return context.getString(R.string.server_removed);
        } catch (IOException exception) {
            return context.getString(R.string.server_remove_failed);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return context.getString(R.string.server_remove_interrupted);
        } finally {
            matterLifecycle.unlock();
        }
    }

    @Override public synchronized String createCheckpoint(String activeLanAddress) {
        verifyCaller();
        if (server == null || !server.isAlive() || !responding()) {
            return context.getString(R.string.server_lan_busy);
        }
        boolean stopped = false;
        boolean saved = false;
        try {
            stopOwnedProcess();
            stopped = true;
            saveCheckpoint(selection());
            saved = true;
        } catch (IOException exception) {
            android.util.Log.w(Diagnostics.TAG, "checkpoint_failed", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        if (stopped && !start(activeLanAddress).isEmpty()) {
            return context.getString(saved ? R.string.server_checkpoint_restart : R.string.server_checkpoint_failed);
        }
        if (!saved) {
            if (stopped) {
                try {
                    if (!waitForPort()) return context.getString(R.string.server_checkpoint_failed);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            return context.getString(R.string.server_checkpoint_failed);
        }
        return "";
    }

    private static final String CHECKPOINT_GUEST = "/tmp/home-runtime-recovery";

    private java.nio.file.Path recoveryFolder() throws IOException {
        var folder = RuntimeInstaller.ROOT.toPath().resolve("recovery");
        if (!java.nio.file.Files.exists(folder, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            java.nio.file.Files.createDirectory(folder, java.nio.file.attribute.PosixFilePermissions
                    .asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")));
        }
        if (!java.nio.file.Files.isDirectory(folder, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Recovery location is not a directory");
        }
        return folder;
    }

    private String saveCheckpoint(RuntimeInstaller.Selection source) throws IOException, InterruptedException {
        String checkpoint = CHECKPOINT_GUEST + "/" + java.util.UUID.randomUUID();
        checkpointCommand(source, false, "create", source.config(), checkpoint, source.manifest());
        return checkpoint;
    }

    private void checkpointCommand(RuntimeInstaller.Selection target, boolean readOnly, String... arguments)
            throws IOException, InterruptedException {
        var argv = new java.util.ArrayList<>(java.util.List.of("/usr/local/bin/python3", "-c",
                "import base64,sys; exec(base64.b64decode(sys.argv.pop(1)))", encodedAsset("core-checkpoint.py")));
        java.util.Collections.addAll(argv, arguments);
        Process copy = processFor(target, java.util.List.of(readOnly ? "--bind-ro-create" : "--bind-create",
                recoveryFolder().toString(), CHECKPOINT_GUEST), "none", argv.toArray(new String[0])).start();
        try {
            if (!copy.waitFor(5, TimeUnit.MINUTES) || copy.exitValue() != 0) {
                throw new IOException("Core checkpoint operation failed");
            }
        } finally {
            if (copy.isAlive()) copy.destroyForcibly();
        }
    }

    private void stopOwnedProcess() throws IOException, InterruptedException {
        intentionalStop = server;
        if (server == null || !server.isAlive()) return;
        requestStop();
        if (!server.waitFor(30, TimeUnit.SECONDS)) {
            throw new IOException("El servidor aún se está deteniendo.");
        }
    }

    private void requestStop() throws IOException {
        if (stopRequest == null) throw new IOException("Missing Core control file");
        try {
            java.nio.file.Files.createFile(stopRequest);
        } catch (java.nio.file.FileAlreadyExistsException ignored) {
            // A previous attempt already requested this shutdown.
        } catch (IOException exception) {
            if (server.isAlive()) throw exception;
        }
    }

    private boolean responding() {
        boolean ready = RuntimeHealth.setupStatus(currentPort) != 0;
        if (ready && server != null && server.isAlive()) lastHealthy = server;
        return ready;
    }

    @Override public boolean hasCoreUpdate() {
        verifyCaller();
        try {
            return installer.canStageUpdate();
        } catch (IOException exception) {
            return false;
        }
    }

    @Override public synchronized String stageCoreUpdate() {
        verifyCaller();
        installing = true;
        try {
            if (!installer.canStageUpdate()) return context.getString(R.string.server_update_unavailable);
            percentage = 0;
            stage = 1;
            installer.stageUpdate(value -> stage = value, value -> percentage = value);
            return context.getString(R.string.server_update_staged);
        } catch (RuntimeInstaller.InsufficientSpace exception) {
            return context.getString(R.string.server_storage_needed);
        } catch (IOException exception) {
            android.util.Log.w(Diagnostics.TAG, "core_update_stage_failed", exception);
            return context.getString(R.string.server_update_failed);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return context.getString(R.string.server_update_failed);
        } finally {
            installing = false;
        }
    }

    @Override public synchronized String applyCoreUpdate(String activeLanAddress) {
        verifyCaller();
        if (server == null || !server.isAlive() || RuntimeHealth.setupStatus(currentPort) != 200) {
            return context.getString(R.string.server_lan_busy);
        }
        int previousPort = currentPort;
        Process previousProcess = server;
        java.nio.file.Path previousStop = stopRequest;
        boolean stopping = false;
        boolean stopped = false;
        boolean interrupted = false;
        installing = true;
        stage = 1;
        try {
            RuntimeInstaller.Selection candidate = installer.preparedUpdate();
            if (candidate == null) return context.getString(R.string.server_update_not_prepared);
            RuntimeInstaller.Selection source = selection();
            stopping = true;
            stopOwnedProcess();
            stopped = true;
            String checkpoint = saveCheckpoint(source);
            checkpointCommand(candidate, true, "restore", checkpoint, candidate.config());
            trialSelection = candidate;
            if (startInternal(activeLanAddress).isEmpty() && currentPort == previousPort
                    && (waitForPort() || (server.isAlive() && RuntimeHealth.setupStatus(previousPort) == 200
                            && waitForPort()))
                    && RuntimeHealth.setupStatus(previousPort) == 200) {
                installer.activate(candidate);
                return context.getString(R.string.server_update_applied);
            }
        } catch (IOException | RuntimeException exception) {
            android.util.Log.w(Diagnostics.TAG, "core_update_apply_failed", exception);
        } catch (InterruptedException exception) {
            interrupted = true;
        } finally {
            trialSelection = null;
            installing = false;
        }

        interrupted |= Thread.interrupted();
        try {
            if (!stopped && previousProcess.isAlive()) {
                if (stopping && previousStop != null && java.nio.file.Files.isRegularFile(previousStop)) {
                    deferredUpdateRecovery = previousProcess;
                    return context.getString(R.string.server_update_shutdown_pending);
                }
                if (previousProcess.isAlive()) return context.getString(R.string.server_update_kept_running);
            }
            installing = true;
            stopOwnedProcess();
            if (startInternal(activeLanAddress).isEmpty() && waitForPort()) {
                return context.getString(R.string.server_update_rolled_back);
            }
        } catch (IOException | RuntimeException exception) {
            android.util.Log.w(Diagnostics.TAG, "core_update_rollback_failed", exception);
        } catch (InterruptedException exception) {
            interrupted = true;
        } finally {
            installing = false;
            if (interrupted) Thread.currentThread().interrupt();
        }
        return context.getString(R.string.server_update_recovery_needed);
    }

    private void watchExit(Process launched, java.nio.file.Path control, String activeLanAddress) {
        long startedAt = android.os.SystemClock.elapsedRealtime();
        Thread watch = new Thread(() -> {
            try {
                while (!launched.waitFor(5, TimeUnit.SECONDS)) {
                    synchronized (this) {
                        if (server != launched || intentionalStop == launched) break;
                        if (lastHealthy == launched || responding()) break;
                    }
                }
                int exit = launched.waitFor();
                try {
                    java.nio.file.Files.deleteIfExists(control.resolve("stop"));
                    java.nio.file.Files.deleteIfExists(control);
                } catch (IOException exception) {
                    android.util.Log.w(Diagnostics.TAG, "runtime_control_cleanup_failed");
                }
                int attempt;
                synchronized (this) {
                    if (server != launched) return;
                    if (deferredUpdateRecovery == launched) {
                        deferredUpdateRecovery = null;
                        installing = true;
                        try {
                            startupResult = startInternal(activeLanAddress);
                        } finally {
                            installing = false;
                        }
                        return;
                    }
                    if (intentionalStop == launched) return;
                    if (lastHealthy != launched && restartAttempts == 0) return;
                    if (android.os.SystemClock.elapsedRealtime() - startedAt >= TimeUnit.MINUTES.toMillis(10)) {
                        restartAttempts = 0;
                    }
                    if (restartAttempts >= 3) {
                        android.util.Log.w(Diagnostics.TAG, "runtime_restart_limit exit=" + exit);
                        return;
                    }
                    attempt = ++restartAttempts;
                }
                Thread.sleep(TimeUnit.SECONDS.toMillis(5L * attempt));
                synchronized (this) {
                    if (server != launched || intentionalStop == launched) return;
                    android.util.Log.i(Diagnostics.TAG, "runtime_restart attempt=" + attempt + " exit=" + exit);
                    installing = true;
                    try {
                        startupResult = startInternal(activeLanAddress);
                    } finally {
                        installing = false;
                    }
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }, "home-assistant-recovery");
        watch.setDaemon(true);
        watch.start();
    }

    private Process prepareConfiguration(String activeLanAddress) throws IOException {
        String initialize = """
                from pathlib import Path
                import base64
                import sys

                config = Path(sys.argv[1])
                config.mkdir(parents=True, exist_ok=True)
                settings = config / 'configuration.yaml'
                if not settings.exists():
                    text = f'default_config:\\nhttp:\\n  server_host: 127.0.0.1\\n  server_port: {sys.argv[2]}\\n'
                    if len(sys.argv) > 3:
                        theme = config / 'themes' / 'casa-nordica.yaml'
                        theme.parent.mkdir(exist_ok=True)
                        theme.write_bytes(base64.b64decode(sys.argv[3]))
                        (config / 'casa-tv.yaml').write_bytes(base64.b64decode(sys.argv[4]))
                        text += ('frontend:\\n  themes: !include_dir_merge_named themes\\n'
                                'lovelace:\\n  dashboards:\\n    casa-tv:\\n'
                                '      mode: yaml\\n      title: Casa TV\\n'
                                '      show_in_sidebar: true\\n      filename: casa-tv.yaml\\n')
                    settings.write_text(text)

                lan = {"__name__": "homeruntime_lan"}
                exec(base64.b64decode(sys.argv[5]), lan)
                if lan["recover_listener"](config) != 0:
                    sys.exit(12)
                port = lan["configured_port"](settings, sys.argv[2])
                if not port or not 1024 <= int(port) <= 65535:
                    sys.exit(12)
                result = lan["withdraw_stale_listener"](config, port, sys.argv[6])
                if result == 0:
                    lan["retire_migrated_yaml"](config, port)
                    print(port)
                sys.exit(result)
                """;
        return process("/usr/local/bin/python3", "-c", initialize,
                selection().config(), Integer.toString(RuntimeInstaller.PORT),
                encodedAsset("casa-nordica.yaml"), encodedAsset("casa-tv.yaml"),
                encodedAsset("lan-access.py"), activeLanAddress == null ? "" : activeLanAddress)
                .redirectOutput(ProcessBuilder.Redirect.PIPE).start();
    }

    private String encodedAsset(String name) throws IOException {
        try (var input = assets.open(name); var bytes = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP);
        }
    }

    private RuntimeInstaller.Selection selection() throws IOException {
        return trialSelection == null ? installer.activeSelection() : trialSelection;
    }

    private ProcessBuilder process(String... args) throws IOException {
        return processFor(selection(), java.util.List.of(), "host", args);
    }

    private ProcessBuilder processFor(RuntimeInstaller.Selection target, java.util.List<String> bindings,
                                      String network, String... args) {
        var command = new java.util.ArrayList<>(java.util.Arrays.asList(
                "exec", target.instance(), "--user", "0:0", "--network", network,
                "--env", "PATH=/usr/local/bin:/usr/local/sbin:/usr/sbin:/usr/bin:/sbin:/bin"));
        if ("host".equals(network)) java.util.Collections.addAll(command, "--dns", "1.1.1.1");
        command.addAll(bindings);
        command.add("--");
        java.util.Collections.addAll(command, args);
        return RuntimeInstaller.process(RuntimeInstaller.ROOT, "bin/shroot", command);
    }
}
