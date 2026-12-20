package org.casa.runtimecore;

import android.content.res.AssetManager;
import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.regex.Pattern;

/** Only an explicitly opted-in installer contains this optional asset. */
final class RingInstall {
    private static final String DOMAIN = "ring_intercom_camera";

    static void prepare(AssetManager assets, Path config) throws IOException {
        if (!Arrays.asList(assets.list("")).contains(DOMAIN)) return;
        Path yaml = config.resolve("configuration.yaml");
        Path custom = config.resolve("custom_components");
        Path component = custom.resolve(DOMAIN);
        Path backup = config.resolve(".casa-before-ring.yaml");
        if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) return;
        if (Files.isSymbolicLink(yaml) || Files.isSymbolicLink(custom)
                || Files.exists(component, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unexpected installation");
        String current = new String(Files.readAllBytes(yaml), java.nio.charset.StandardCharsets.UTF_8);
        if (Pattern.compile("(?m)^[\"']?ring_intercom_camera[\"']?\\s*:|^\\.\\.\\.").matcher(current).find()) return;
        Files.createDirectories(custom);
        Path stage = Files.createTempDirectory(config, ".ring-stage-");
        Path next = Files.createTempFile(config, ".ring-config-", ".yaml");
        try {
            for (String file : new String[]{"__init__.py", "camera.py", "manifest.json", "LICENSE"}) {
                try (var input = assets.open(DOMAIN + "/" + file)) {
                    Files.copy(input, stage.resolve(file));
                }
            }
            try (var channel = java.nio.channels.FileChannel.open(next, StandardOpenOption.WRITE)) {
                var buffer = java.nio.ByteBuffer.wrap((current + "\n# Casa Server: Ring Intercom audio\n" + DOMAIN + ":\n")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            if (!current.equals(new String(Files.readAllBytes(yaml), java.nio.charset.StandardCharsets.UTF_8))) throw new IOException("Configuration changed");
            Files.copy(yaml, backup);
            Files.move(stage, component, StandardCopyOption.ATOMIC_MOVE);
            Files.move(next, yaml, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(next);
        }
    }
}
