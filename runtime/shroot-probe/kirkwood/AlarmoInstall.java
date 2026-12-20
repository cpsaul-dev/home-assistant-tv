package org.casa.runtimecore;

import android.content.res.AssetManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Keeps the bundled Alarmo integration in custom_components/alarmo. Alarmo is set up from Hogar
 * through its config flow, so no YAML is written. A copy the user installed by hand (no marker)
 * is never touched.
 */
final class AlarmoInstall {
    static final String DOMAIN = "alarmo";
    private static final String MARKER = ".managed-by-casa";

    private AlarmoInstall() {}

    static void prepare(AssetManager assets, Path config) throws IOException {
        if (!Arrays.asList(assets.list("")).contains(DOMAIN)) return;
        String version = bundledVersion(assets);
        Path custom = config.resolve("custom_components");
        Path component = custom.resolve(DOMAIN);
        if (Files.isSymbolicLink(custom) || Files.isSymbolicLink(component)) throw new IOException("Unexpected link");
        Path marker = component.resolve(MARKER);
        if (Files.exists(component, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return;
            if (version.equals(new String(Files.readAllBytes(marker), StandardCharsets.UTF_8).trim())) return;
        }
        Files.createDirectories(custom);
        Path stage = Files.createTempDirectory(custom, ".alarmo-stage-");
        Path old = custom.resolve(".alarmo-old");
        try {
            copy(assets, DOMAIN, stage);
            Files.write(stage.resolve(MARKER), (version + "\n").getBytes(StandardCharsets.UTF_8));
            delete(old);
            if (Files.exists(component, LinkOption.NOFOLLOW_LINKS)) Files.move(component, old, StandardCopyOption.ATOMIC_MOVE);
            Files.move(stage, component, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            delete(stage);
            delete(old);
        }
    }

    private static String bundledVersion(AssetManager assets) throws IOException {
        try (InputStream input = assets.open(DOMAIN + "/manifest.json")) {
            // Only Java 8 APIs here: the Streamer's Android runtime lacks some Java 11 ones (see 0.2.27).
            var bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) != -1; ) bytes.write(buffer, 0, count);
            String manifest = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            var match = java.util.regex.Pattern.compile("\"version\"\\s*:\\s*\"([0-9A-Za-z.+-]{1,32})\"").matcher(manifest);
            if (!match.find()) throw new IOException("Alarmo manifest has no version");
            return match.group(1);
        }
    }

    /** Asset folders list their children; files list nothing and can be opened. */
    private static void copy(AssetManager assets, String path, Path target) throws IOException {
        String[] children = assets.list(path);
        if (children == null || children.length == 0) {
            try (InputStream input = assets.open(path)) {
                Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return;
        }
        Files.createDirectories(target);
        for (String child : children) {
            if (child.isEmpty() || child.startsWith(".") || child.contains("/")) throw new IOException("Unexpected asset");
            copy(assets, path + "/" + child, target.resolve(child));
        }
    }

    private static void delete(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path item : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(item);
        }
    }
}
