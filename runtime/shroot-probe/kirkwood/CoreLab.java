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
    private volatile Process coreProcess;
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
            boolean continuous = intent != null && RUN_CONTINUOUSLY.equals(intent.getAction());
            new Thread(() -> {
                try { testCore(continuous); }
                finally { stopSelf(); }
            }, "casa-core-uid-lab").start();
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        stopping = true;
        var core = coreProcess;
        if (core != null) core.destroy();
        super.onDestroy();
    }

    private void testCore(boolean continuous) {
        File root = getFilesDir();
        File log = new File(root, "lab.log");
        String nativeDir = getApplicationInfo().nativeLibraryDir;
        var command = List.of(nativeDir + "/libshroot_cli.so", "--runtime", nativeDir,
                "--library", new File(root, "library").getAbsolutePath());
        try {
            Files.deleteIfExists(log.toPath());
            report(log, "network_loopback_retest");
            report(log, "app_uid=" + android.os.Process.myUid());
            if (new File(root, "library/names/corelab.json").isFile()) {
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
            var config = new File(root, "config");
            Files.createDirectories(config.toPath());
            var configuration = new File(config, "configuration.yaml").toPath();
            if (Files.notExists(configuration)) Files.write(configuration,
                    ("homeassistant:\n  name: Casa UID Lab\nhttp:\n  server_host: 127.0.0.1\n"
                    + "  server_port: 39127\nonboarding:\napi:\nconfig:\nfrontend:\n")
                    .getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE_NEW);
            report(log, "starting_core");
            String bootstrap;
            try (var source = getAssets().open("loopback-homeassistant.py")) {
                bootstrap = new String(source.readAllBytes(), StandardCharsets.UTF_8);
            }
            var coreArguments = List.of("exec", "corelab", "--network", "host", "--bind-create",
                    config.getAbsolutePath(), "/config", "--", "/usr/local/bin/python3", "-c",
                    bootstrap, "--config", "/config");
            while (!stopping) {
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
                if (!continuous || exit != 100 || stopping) break;
                report(log, "core_restart_requested");
                Thread.sleep(1000);
            }
        } catch (Exception | LinkageError error) {
            try { report(log, "error=" + error.getClass().getSimpleName()); }
            catch (IOException ignored) { }
        } finally {
            coreProcess = null;
        }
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
