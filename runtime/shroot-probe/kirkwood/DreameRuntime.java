package org.casa.runtimecore;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

final class DreameRuntime {
    private static final String VERSION = "dreame-runtime-v2";

    static File prepare(Context context, File root, File log) throws InterruptedException {
        var installed = new File(root, VERSION).toPath();
        if (Files.isRegularFile(installed.resolve("activate.py"))) return installed.toFile();
        Path staging = null;
        try (InputStream archive = context.getAssets().open(VERSION + ".tar.gz")) {
            staging = Files.createTempDirectory(root.toPath(), VERSION + "-");
            // Write the asset first so the timeout also covers a stalled extractor.
            var input = staging.resolve("input.tar.gz");
            Files.copy(archive, input);
            var unpack = new ProcessBuilder("/system/bin/tar", "-xzf", input.toString(),
                    "-C", staging.toString()).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
            try {
                if (!unpack.waitFor(90, TimeUnit.SECONDS) || unpack.exitValue() != 0
                        || !Files.isRegularFile(staging.resolve("activate.py"))) {
                    throw new IOException("Dreame compatibility extraction failed");
                }
            } finally {
                if (unpack.isAlive()) unpack.destroyForcibly();
            }
            Files.delete(input);
            Files.move(staging, installed, StandardCopyOption.ATOMIC_MOVE);
            ServerDiagnostics.record(root, "core", "dreame_runtime_ready");
            return installed.toFile();
        } catch (java.io.FileNotFoundException missingAsset) {
            return null;
        } catch (IOException failure) {
            ServerDiagnostics.record(root, "core", "dreame_runtime_unavailable");
            return null;
        } finally {
            if (staging != null && Files.exists(staging)) {
                try (var files = Files.walk(staging)) {
                    for (var file : files.sorted(Comparator.reverseOrder())
                            .collect(java.util.stream.Collectors.toList())) {
                        Files.deleteIfExists(file);
                    }
                } catch (IOException cleanupFailure) {
                    ServerDiagnostics.record(root, "core", "dreame_runtime_cleanup_failed");
                }
            }
        }
    }

    private DreameRuntime() {}
}
