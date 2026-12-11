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
            new Thread(() -> {
                try { testCore(); }
                finally { stopSelf(); }
            }, "casa-core-uid-lab").start();
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private void testCore() {
        File root = getFilesDir();
        File log = new File(root, "lab.log");
        String nativeDir = getApplicationInfo().nativeLibraryDir;
        var command = List.of(nativeDir + "/libshroot_cli.so", "--runtime", nativeDir,
                "--library", new File(root, "library").getAbsolutePath());
        try {
            report(log, "app_uid=" + android.os.Process.myUid());
            File image = new File(root, "core.tar.gz");
            report(log, "copying_image");
            try (var source = getAssets().open("core.tar.gz")) {
                Files.copy(source, image.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            report(log, "importing_core");
            var importer = run(command, List.of("install", image.getAbsolutePath(),
                    "--rootfs", "--name", "corelab"), root, log);
            if (!importer.waitFor(25, TimeUnit.MINUTES)) {
                importer.destroyForcibly();
                report(log, "import_timeout");
                return;
            }
            report(log, "import_exit=" + importer.exitValue());
            Files.deleteIfExists(image.toPath());
            if (importer.exitValue() != 0) return;
            var config = new File(root, "config");
            Files.createDirectories(config.toPath());
            Files.write(new File(config, "configuration.yaml").toPath(),
                    ("homeassistant:\n  name: Casa UID Lab\nhttp:\n  server_host: 127.0.0.1\n"
                    + "  server_port: 39127\nonboarding:\napi:\nconfig:\nfrontend:\n")
                    .getBytes(StandardCharsets.UTF_8));
            report(log, "starting_core");
            var core = run(command, List.of("exec", "corelab", "--network", "host", "--bind-create",
                    config.getAbsolutePath(), "/config", "--", "/usr/local/bin/python3", "-m",
                    "homeassistant", "--config", "/config"), root, log);
            if (core.waitFor(5, TimeUnit.MINUTES)) report(log, "core_exit=" + core.exitValue());
            else {
                report(log, "core_timeout");
                core.destroyForcibly();
            }
        } catch (Exception | LinkageError error) {
            try { report(log, "error=" + error.getClass().getSimpleName()); }
            catch (IOException ignored) { }
        }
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
