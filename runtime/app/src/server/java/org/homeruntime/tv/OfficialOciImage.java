package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Retrieves the pinned Home Assistant OCI layout with Android HTTPS and DNS. */
final class OfficialOciImage {
    static final String MANIFEST = "sha256:1e012167d650898aed39e087eeeee982cb1a40122286400e5e11b54ece702a12";
    private static final String REGISTRY = "https://ghcr.io";
    private static final String REPOSITORY = "/v2/home-assistant/home-assistant";
    private static final String TOKEN = REGISTRY + "/token?service=ghcr.io&scope=repository:home-assistant/home-assistant:pull";
    private static final String ACCEPT = "application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.v2+json";
    private static final long METADATA_LIMIT = 1024 * 1024;
    private static final long IMAGE_LIMIT = 2L * 1024 * 1024 * 1024;

    private record Blob(String digest, long size) {
        Blob {
            if (!digest.matches("sha256:[0-9a-f]{64}") || size < 0 || size > IMAGE_LIMIT) {
                throw new IllegalArgumentException("Descriptor OCI inválido.");
            }
        }

        String fileName() {
            return digest.substring("sha256:".length());
        }
    }

    private OfficialOciImage() {}

    static void download(Path layout, String manifestDigest, IntConsumer percentage) throws IOException {
        try {
            String token = null;
            Path folder = layout.resolve("blobs/sha256");
            Path pinned = folder.resolve(manifestDigest.substring(7));
            byte[] manifestBytes = cachedManifest(pinned, manifestDigest);
            if (manifestBytes == null) {
                token = registryToken();
                manifestBytes = metadata(REGISTRY + REPOSITORY + "/manifests/" + manifestDigest, token, ACCEPT);
                if (!manifestMatches(manifestBytes, manifestDigest)) {
                    throw new IOException("El manifiesto oficial no coincide con su SHA-256.");
                }
                Files.createDirectories(folder);
                Files.write(pinned, manifestBytes);
            }
            JSONObject manifest = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
            Blob configBlob = descriptor(manifest.getJSONObject("config"));
            Map<String, Blob> unique = blobs(manifest);
            long total = 0;
            for (Blob blob : unique.values()) total += blob.size();
            if (total <= 0 || total > IMAGE_LIMIT) throw new IOException("Tamaño de imagen OCI inesperado.");

            long completed = 0;
            for (Blob blob : unique.values()) {
                Path target = folder.resolve(blob.fileName());
                if (!verified(target, blob)) {
                    if (token == null) token = registryToken();
                    transfer(blob, target, token, percentage, completed, total);
                }
                completed += blob.size();
                percentage.accept((int) (completed * 100 / total));
            }
            JSONObject config = new JSONObject(new String(
                    Files.readAllBytes(folder.resolve(configBlob.fileName())), StandardCharsets.UTF_8));
            if (!"arm64".equals(config.getString("architecture")) || !"linux".equals(config.getString("os"))) {
                throw new IOException("La imagen oficial no corresponde a Linux ARM64.");
            }
            var entry = new JSONObject().put("digest", manifestDigest).put("size", manifestBytes.length)
                    .put("mediaType", manifest.getString("mediaType"));
            Files.write(layout.resolve("index.json"), new JSONObject().put("schemaVersion", 2)
                    .put("manifests", new JSONArray().put(entry)).toString().getBytes(StandardCharsets.UTF_8));
            Files.write(layout.resolve("oci-layout"), "{\"imageLayoutVersion\":\"1.0.0\"}"
                    .getBytes(StandardCharsets.UTF_8));
        } catch (JSONException | IllegalArgumentException exception) {
            throw new IOException("El registro oficial no entregó una imagen OCI válida.", exception);
        }
    }

    static long cachedBytes(Path layout, String manifestDigest) throws IOException {
        Path folder = layout.resolve("blobs/sha256");
        byte[] manifest = cachedManifest(folder.resolve(manifestDigest.substring(7)), manifestDigest);
        if (manifest == null) return 0;
        try {
            long total = 0;
            for (Blob blob : blobs(new JSONObject(new String(manifest, StandardCharsets.UTF_8))).values()) {
                Path full = folder.resolve(blob.fileName());
                Path partial = folder.resolve(blob.fileName() + ".part");
                long completeSize = cachedSize(full, blob);
                total += completeSize == blob.size() ? completeSize : cachedSize(partial, blob);
            }
            return Math.min(total, IMAGE_LIMIT);
        } catch (JSONException | IllegalArgumentException exception) {
            return 0;
        }
    }

    private static byte[] cachedManifest(Path path, String digest) throws IOException {
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || Files.size(path) > METADATA_LIMIT) return null;
        byte[] bytes = Files.readAllBytes(path);
        return manifestMatches(bytes, digest) ? bytes : null;
    }

    private static boolean manifestMatches(byte[] bytes, String digest) {
        return digest.equals("sha256:" + hash().digestHex(bytes));
    }

    private static String registryToken() throws IOException, JSONException {
        return new JSONObject(new String(metadata(TOKEN, null, null), StandardCharsets.UTF_8)).getString("token");
    }

    private static long cachedSize(Path path, Blob blob) throws IOException {
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return 0;
        long length = Files.size(path);
        return length <= blob.size() ? length : 0;
    }

    private static Map<String, Blob> blobs(JSONObject manifest) throws JSONException, IOException {
        Map<String, Blob> unique = new LinkedHashMap<>();
        Blob config = descriptor(manifest.getJSONObject("config"));
        unique.put(config.digest(), config);
        JSONArray layers = manifest.getJSONArray("layers");
        for (int i = 0; i < layers.length(); i++) {
            Blob layer = descriptor(layers.getJSONObject(i));
            Blob previous = unique.putIfAbsent(layer.digest(), layer);
            if (previous != null && previous.size() != layer.size()) {
                throw new IOException("El manifiesto declara tamaños distintos para la misma capa.");
            }
        }
        return unique;
    }

    private static Blob descriptor(JSONObject value) throws JSONException {
        return new Blob(value.getString("digest"), value.getLong("size"));
    }

    private static void transfer(Blob blob, Path target, String token, IntConsumer progress,
                                 long completed, long total) throws IOException {
        Path partial = target.resolveSibling(target.getFileName() + ".part");
        long offset = 0;
        if (Files.isRegularFile(partial)) {
            long length = Files.size(partial);
            if (length == blob.size() && verified(partial, blob)) {
                Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
            if (length < blob.size()) offset = length;
        }
        HttpURLConnection connection = connect(REGISTRY + REPOSITORY + "/blobs/" + blob.digest(), token, null, offset);
        try {
            if (connection.getResponseCode() == 206) {
                String expected = "bytes " + offset + "-" + (blob.size() - 1) + "/" + blob.size();
                if (!expected.equals(connection.getHeaderField("Content-Range"))) {
                    Files.deleteIfExists(partial);
                    throw new IOException("El registro no reanudó la capa desde el byte esperado.");
                }
            } else {
                offset = 0;
            }
            long start = offset;
            try (var source = connection.getInputStream();
                 var destination = start == 0 ? Files.newOutputStream(partial)
                         : Files.newOutputStream(partial, StandardOpenOption.APPEND)) {
                long length = copy(source, destination, blob.size() - start, size -> progress.accept(
                        (int) ((completed + start + size) * 100 / total)));
                if (length != blob.size() - start) throw new IOException("La capa oficial aún está incompleta.");
            }
            if (!verified(partial, blob)) {
                Files.deleteIfExists(partial);
                throw new IOException("Una capa oficial no coincide con su SHA-256.");
            }
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            connection.disconnect();
        }
    }

    private static boolean verified(Path target, Blob blob) throws IOException {
        if (!Files.isRegularFile(target) || Files.size(target) != blob.size()) return false;
        var checksum = hash();
        try (var source = new DigestInputStream(Files.newInputStream(target), checksum.digest())) {
            byte[] buffer = new byte[128 * 1024];
            while (source.read(buffer) != -1) {
                // Consume each byte so DigestInputStream can verify the cached layer.
            }
        }
        return blob.fileName().equals(checksum.finish());
    }

    private static byte[] metadata(String address, String token, String accept) throws IOException {
        HttpURLConnection connection = connect(address, token, accept, 0);
        try (InputStream source = connection.getInputStream(); var result = new ByteArrayOutputStream()) {
            copy(source, result, METADATA_LIMIT, ignored -> {});
            return result.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection connect(String address, String token, String accept, long offset) throws IOException {
        URL current = new URL(address);
        for (int redirects = 0; redirects < 5; redirects++) {
            if (!"https".equals(current.getProtocol()) || current.getUserInfo() != null) {
                throw new IOException("Redirección inesperada del registro oficial.");
            }
            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            if (token != null && sameOrigin(current)) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (accept != null) connection.setRequestProperty("Accept", accept);
            if (offset > 0) connection.setRequestProperty("Range", "bytes=" + offset + "-");
            try {
                int status = connection.getResponseCode();
                if (status == 200 || status == 206 && offset > 0) return connection;
                String destination = connection.getHeaderField("Location");
                if (status >= 300 && status < 400 && destination != null) {
                    current = new URL(current, destination);
                } else {
                    throw new IOException("El registro oficial respondió HTTP " + status + ".");
                }
            } catch (IOException | RuntimeException exception) {
                connection.disconnect();
                throw exception;
            }
            connection.disconnect();
        }
        throw new IOException("Demasiadas redirecciones del registro oficial.");
    }

    private static boolean sameOrigin(URL target) {
        return "ghcr.io".equalsIgnoreCase(target.getHost())
                && (target.getPort() < 0 || target.getPort() == 443);
    }

    private static long copy(InputStream input, OutputStream output, long limit,
                             java.util.function.LongConsumer written) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        int count;
        long total = 0;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > limit) throw new IOException("La descarga excede el tamaño declarado.");
            output.write(buffer, 0, count);
            written.accept(total);
        }
        return total;
    }

    private record Checksum(MessageDigest digest) {
        String digestHex(byte[] value) {
            digest.update(value);
            return finish();
        }

        String finish() {
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            return result.toString();
        }
    }

    private static Checksum hash() {
        try {
            return new Checksum(MessageDigest.getInstance("SHA-256"));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
