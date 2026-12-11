package org.homeruntime.tv;

import android.content.res.AssetManager;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipInputStream;

import javax.net.ssl.HttpsURLConnection;

final class RuntimeInstaller {
    static final File ROOT = new File("/data/local/tmp/hr03");
    static final String INSTANCE = "home-assistant";
    static final String CONFIG = "/config/casa";
    static final int PORT = 18127;
    static final int DOWNLOADING_CORE = 6;
    private static final long IMAGE_SIZE = 852832403L;
    private static final String IMAGE_SHA256 =
            "6759935626e9d14a54f12099a520faf4b82252b29dc369d99d9576f0e4c46f6e";
    private static final Set<String> FILES = new HashSet<>(java.util.Arrays.asList(
            "bin/shroot", "ld", "libc.so.6", "libm.so.6", "libexec/shroot/runtime.json",
            "libexec/shroot/libshroot_guest_bootstrap.so", "libexec/shroot/libshroot_guest_image.so",
            "libexec/shroot/libshroot_guest_run.so", "libexec/shroot/libshroot_guest_service.so",
            "libexec/shroot/libshroot_guest_supervisor.so"));
    private static final String BUNDLE = "runtime.hrpack";
    private static final String IMAGE = "home-assistant.hrimage";
    private static final String IMAGE_METADATA = "home-assistant-image.properties";
    private static final String URL = "home-assistant-url.txt";
    private static final String RESOLVER = "nameserver 1.1.1.1";
    private static final String REGISTRY = "home-assistant-official-oci.txt";
    private static final long CORE_INSTALL_SPACE = 5_000_000_000L;
    private static final String MATTER_IMAGE = "matter.hrimage";
    private static final Path LEGACY_MATTER_LIBRARY = new File("/data/local/tmp/hrsl/library").toPath();
    private static final Image MATTER = new Image(122959303L,
            "7a9aadd060a008aa522ab65f57f407ed56d00e4aa301a341cf3f485ea52005d4", "");
    static final int MATTER_PORT = 15581;
    static final class InsufficientSpace extends IOException {}

    private final AssetManager assets;
    private volatile Set<String> previousOciImages = Set.of();
    private record Image(long size, String sha256, String manifest) {}
    record Selection(String instance, String config, String manifest) {}

    RuntimeInstaller(AssetManager assets) {
        this.assets = assets;
    }

    boolean available() {
        return hasAsset(BUNDLE) && (hasAsset(IMAGE) || hasAsset(URL) || hasAsset(REGISTRY));
    }

    boolean installed() {
        return new File(ROOT, ".ready").isFile();
    }

    boolean matterAvailable() {
        return hasAsset(MATTER_IMAGE) || hasLegacyMatter();
    }

    Process startMatter() throws IOException, InterruptedException {
        Path root = ROOT.toPath();
        Path tools = root.resolve("matter-tools");
        Files.createDirectories(tools);
        boolean arm64 = android.os.Build.SUPPORTED_64_BIT_ABIS.length > 0;
        copyRuntimeAsset(arm64 ? "matter-ifindex-arm64" : "matter-ifindex-arm", tools.resolve("ifindex"), true);
        copyRuntimeAsset("matter-interface-map.so", tools.resolve("interface-map.so"), false);
        copyRuntimeAsset("streamer-matter.sh", tools.resolve("streamer-matter.sh"), false);
        Path library = root.resolve("library");
        boolean installedMatter = run("path", "matter-gnu");
        if (!installedMatter && hasLegacyMatter()) {
            library = LEGACY_MATTER_LIBRARY;
        } else if (!installedMatter) {
            if (new android.os.StatFs(ROOT.getPath()).getAvailableBytes() < 750_000_000L) {
                throw new InsufficientSpace();
            }
            Path archive = tools.resolve(MATTER_IMAGE);
            try (InputStream input = assets.open(MATTER_IMAGE)) {
                copyImage(input, archive, MATTER, ignored -> {});
                if (!run("install", archive.toString(), "--rootfs", "--sha256", MATTER.sha256(),
                        "--name", "matter-gnu")) {
                    throw new IOException("Shroot could not import the Matter image");
                }
            } finally {
                Files.deleteIfExists(archive);
            }
        }
        return new ProcessBuilder("/system/bin/sh", tools.resolve("streamer-matter.sh").toString(),
                root.toString(), library.toString(), tools.toString())
                .redirectInput(new File("/dev/null")).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.to(tools.resolve("matter.log").toFile())).start();
    }

    private boolean hasLegacyMatter() {
        return Files.isRegularFile(LEGACY_MATTER_LIBRARY.resolve("names/matter-gnu.json"))
                && hasAsset("streamer-matter.sh")
                && hasAsset("matter-interface-map.so")
                && hasAsset(android.os.Build.SUPPORTED_64_BIT_ABIS.length > 0
                        ? "matter-ifindex-arm64" : "matter-ifindex-arm");
    }

    private void copyRuntimeAsset(String asset, Path destination, boolean executable) throws IOException {
        Path temporary = Files.createTempFile(destination.getParent(), ".runtime-asset-", ".tmp");
        try {
            try (var input = assets.open(asset); var output = Files.newOutputStream(temporary)) {
                copy(input, output, 1024 * 1024L);
            }
            if (executable && !temporary.toFile().setExecutable(true, true)) {
                throw new IOException("Cannot prepare a runtime executable");
            }
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    boolean imagePublished() {
        if (hasAsset(REGISTRY)) {
            return ociImages().stream().anyMatch(name -> !previousOciImages.contains(name));
        }
        try {
            return new File(ROOT, "library/images/import-v1-rootfs-" + image().sha256()).isDirectory();
        } catch (IOException exception) {
            return false;
        }
    }

    private Set<String> ociImages() {
        String[] images = new File(ROOT, "library/images")
                .list((directory, name) -> name.startsWith("import-v1-local-"));
        return images == null ? Set.of() : Set.of(images);
    }

    private Image image() throws IOException {
        if (!hasAsset(IMAGE_METADATA)) return new Image(IMAGE_SIZE, IMAGE_SHA256, OfficialOciImage.MANIFEST);
        var properties = new java.util.Properties();
        try (InputStream input = assets.open(IMAGE_METADATA)) {
            properties.load(input);
            long size = Long.parseLong(properties.getProperty("size", ""));
            String sha = properties.getProperty("sha256", "");
            String manifest = properties.getProperty("manifest", "");
            if (size <= 0 || size > 2L * 1024 * 1024 * 1024 || !sha.matches("[0-9a-f]{64}")
                    || !manifest.matches("sha256:[0-9a-f]{64}")) {
                throw new IOException("Invalid Core image metadata");
            }
            return new Image(size, sha, manifest);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid Core image metadata", exception);
        }
    }

    String installedManifest() throws IOException {
        return activeSelection().manifest();
    }

    Selection activeSelection() throws IOException {
        Path selection = ROOT.toPath().resolve(".active-core");
        if (Files.isRegularFile(selection)) {
            var lines = Files.readAllLines(selection);
            if (lines.size() != 2 || !lines.get(0).matches("sha256:[0-9a-f]{64}")
                    || !lines.get(1).matches("/config/casa-update-[0-9a-f-]{36}")) {
                throw new IOException("Invalid active Core selection");
            }
            return new Selection(candidateName(lines.get(0)), lines.get(1), lines.get(0));
        }
        Path marker = ROOT.toPath().resolve(".core-manifest");
        String manifest = Files.isRegularFile(marker)
                ? new String(Files.readAllBytes(marker), java.nio.charset.StandardCharsets.UTF_8).trim()
                : OfficialOciImage.MANIFEST;
        if (!manifest.matches("sha256:[0-9a-f]{64}")) throw new IOException("Invalid installed image digest");
        return new Selection(INSTANCE, CONFIG, manifest);
    }

    Selection preparedUpdate() throws IOException, InterruptedException {
        if (!canStageUpdate()) return null;
        String manifest = updateManifest();
        String candidate = candidateName(manifest);
        if (!run("path", candidate)) return null;
        return new Selection(candidate, "/config/casa-update-" + java.util.UUID.randomUUID(), manifest);
    }

    void activate(Selection selection) throws IOException {
        Path root = ROOT.toPath();
        Path temporary = Files.createTempFile(root, ".active-core-", ".tmp");
        try {
            Files.write(temporary, (selection.manifest() + "\n" + selection.config() + "\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Files.move(temporary, root.resolve(".active-core"),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String candidateName(String manifest) {
        return "candidate-" + manifest.substring(7, 55);
    }

    boolean canStageUpdate() throws IOException {
        return installed() && (hasAsset(REGISTRY) || hasAsset(IMAGE) && hasAsset(IMAGE_METADATA))
                && !updateManifest().equals(installedManifest());
    }

    private String updateManifest() throws IOException {
        return hasAsset(REGISTRY) ? registryManifest() : image().manifest();
    }

    private String registryManifest() throws IOException {
        try (InputStream input = assets.open(REGISTRY);
             var output = new java.io.ByteArrayOutputStream()) {
            copy(input, output, 128);
            String digest = output.toString("UTF-8").trim();
            if (!digest.matches("sha256:[0-9a-f]{64}")) throw new IOException("Invalid OCI manifest digest");
            return digest;
        }
    }

    void stageUpdate(java.util.function.IntConsumer progress, java.util.function.IntConsumer percentage)
            throws IOException, InterruptedException {
        String manifest = updateManifest();
        String candidate = candidateName(manifest);
        if (run("path", candidate)) return;
        boolean registry = hasAsset(REGISTRY);
        requireCoreStorage(registry ? manifest : null);
        if (registry) {
            importRegistry(manifest, candidate, progress, percentage);
        } else {
            importFlat(ROOT.toPath().resolve("home-assistant-next.hrimage"), image(), candidate, progress, percentage);
        }
    }

    private void requireCoreStorage(String registryManifest) throws IOException {
        long available = new android.os.StatFs(ROOT.getPath()).getAvailableBytes();
        if (registryManifest != null) {
            available += OfficialOciImage.cachedBytes(ROOT.toPath().resolve("oci-download"), registryManifest);
        }
        if (available < CORE_INSTALL_SPACE) throw new InsufficientSpace();
    }

    private void importRegistry(String manifest, String instance, java.util.function.IntConsumer progress,
                                java.util.function.IntConsumer percentage) throws IOException, InterruptedException {
        Path root = ROOT.toPath();
        Path layout = root.resolve("oci-download");
        Path compat = root.resolve("oci-compat");
        Path locale = compat.resolve("locale");
        Path ctype = locale.resolve("C.utf8/LC_CTYPE");
        Path preload = compat.resolve("utf8-init.so");
        Files.createDirectories(ctype.getParent());
        copyRuntimeAsset("oci-lc-ctype", ctype, false);
        copyRuntimeAsset("oci-utf8.so", preload, false);
        progress.accept(DOWNLOADING_CORE);
        OfficialOciImage.download(layout, manifest, percentage);
        previousOciImages = ociImages();
        progress.accept(3);
        ProcessBuilder command = process(ROOT, "bin/shroot",
                List.of("install", layout.toString(), "--oci", "--name", instance));
        command.environment().put("LOCPATH", locale.toString());
        command.environment().put("LD_PRELOAD", preload.toString());
        if (!run(command, "install-oci")) throw new IOException("Shroot no pudo importar la imagen oficial.");
        deleteTree(layout);
    }

    private void importFlat(Path image, Image artifact, String instance, java.util.function.IntConsumer progress,
                            java.util.function.IntConsumer percentage) throws IOException, InterruptedException {
        Files.deleteIfExists(image);
        try {
            progress.accept(2);
            fetchImage(image, artifact, percentage);
            progress.accept(3);
            if (!run("install", image.toString(), "--rootfs", "--sha256", artifact.sha256(),
                    "--name", instance, "--replace-resolver", RESOLVER)) {
                throw new IOException("Shroot could not import the verified Core image");
            }
        } finally {
            Files.deleteIfExists(image);
        }
    }

    void install(java.util.function.IntConsumer progress, java.util.function.IntConsumer percentage) throws IOException, InterruptedException {
        Path root = ROOT.toPath();
        if (installed()) {
            prepareResolver(root);
            return;
        }
        progress.accept(1);
        if (!new File(ROOT, ".owned").isFile()) {
            if (Files.notExists(root, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && new android.os.StatFs(ROOT.getParent()).getAvailableBytes() < CORE_INSTALL_SPACE) {
                throw new InsufficientSpace();
            }
            unpack(root);
        }
        if (!run("--version")) throw new IOException("Este dispositivo no puede ejecutar Shroot ARM64.");

        Path image = root.resolve(IMAGE);
        if (!run("path", INSTANCE)) {
            boolean registry = hasAsset(REGISTRY);
            Image artifact = registry ? null : image();
            String manifest = registry ? registryManifest() : artifact.manifest();
            requireCoreStorage(registry ? manifest : null);
            Files.write(root.resolve(".core-manifest"),
                    manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (registry) {
                importRegistry(manifest, INSTANCE, progress, percentage);
            } else {
                importFlat(image, artifact, INSTANCE, progress, percentage);
            }
        }
        prepareResolver(root);
        Files.createFile(root.resolve(".ready"));
    }

    private void prepareResolver(Path root) throws IOException, InterruptedException {
        Path marker = root.resolve(".resolver-prepared");
        if (Files.isRegularFile(marker)) return;
        if (!run("resolver", INSTANCE, RESOLVER, "--replace")) {
            throw new IOException("Shroot no pudo preparar el resolvedor de Home Assistant.");
        }
        Files.createFile(marker);
    }

    void remove() throws IOException {
        Path root = ROOT.toPath();
        java.nio.file.LinkOption noLinks = java.nio.file.LinkOption.NOFOLLOW_LINKS;
        if (!Files.isDirectory(root, noLinks) || !Files.isRegularFile(root.resolve(".owned"), noLinks)) {
            throw new IOException("No hay una instalación administrada para borrar.");
        }
        try (var entries = Files.walk(root)) {
            for (Path path : entries.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) {
                if (!path.equals(root) && !path.equals(root.resolve(".owned"))) Files.delete(path);
            }
        }
        Files.delete(root.resolve(".owned"));
        Files.delete(root);
    }

    private static void deleteTree(Path directory) throws IOException {
        try (var entries = Files.walk(directory)) {
            for (Path path : entries.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) {
                Files.delete(path);
            }
        }
    }

    private boolean hasAsset(String name) {
        try {
            for (String file : assets.list("")) if (name.equals(file)) return true;
        } catch (IOException ignored) {
            return false;
        }
        return false;
    }

    private void unpack(Path root) throws IOException {
        if (Files.exists(root, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("La carpeta de instalación está ocupada.");
        }
        Path stage = Files.createTempDirectory(root.getParent(), "hr03-stage-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        try {
            Set<String> seen = new HashSet<>();
            try (var zip = new ZipInputStream(assets.open(BUNDLE))) {
                java.util.zip.ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    String name = entry.getName();
                    if (!FILES.contains(name) || !seen.add(name) || entry.isDirectory()) {
                        throw new IOException("El paquete de Shroot contiene una entrada inesperada.");
                    }
                    Path destination = stage.resolve(name);
                    Files.createDirectories(destination.getParent());
                    try (var output = Files.newOutputStream(destination)) {
                        copy(zip, output, 16 * 1024 * 1024L);
                    }
                    if (!name.endsWith(".json") && !destination.toFile().setExecutable(true, true)) {
                        throw new IOException("No se pudo preparar un ejecutable de Shroot.");
                    }
                }
            }
            if (!seen.equals(FILES)) throw new IOException("El paquete de Shroot está incompleto.");
            Files.createFile(stage.resolve(".owned"));
            Files.move(stage, root, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            if (Files.exists(stage)) {
                try (var entries = Files.walk(stage)) {
                    for (Path path : entries.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    private void fetchImage(Path destination, Image image, java.util.function.IntConsumer percentage) throws IOException {
        if (hasAsset(IMAGE)) {
            try (InputStream source = assets.open(IMAGE)) {
                copyImage(source, destination, image, percentage);
            }
            return;
        }
        final URI address;
        try (InputStream source = assets.open(URL)) {
            var addressBytes = new java.io.ByteArrayOutputStream();
            copy(source, addressBytes, 2048);
            address = URI.create(addressBytes.toString("UTF-8").trim());
        } catch (IllegalArgumentException exception) {
            throw new IOException("La dirección de descarga no es válida.");
        }
        if (!"https".equals(address.getScheme()) || address.getHost() == null
                || address.getUserInfo() != null) {
            throw new IOException("La imagen requiere una dirección HTTPS.");
        }
        HttpsURLConnection connection = (HttpsURLConnection) address.toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            if (connection.getResponseCode() != 200) {
                throw new IOException("La descarga de Home Assistant no está disponible.");
            }
            try (InputStream source = connection.getInputStream()) {
                copyImage(source, destination, image, percentage);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void copyImage(InputStream source, Path destination, Image image,
                                  java.util.function.IntConsumer percentage) throws IOException {
        final MessageDigest checksum;
        try {
            checksum = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
        try (var output = Files.newOutputStream(destination);
             var input = new DigestInputStream(source, checksum)) {
            long length = copy(input, output, image.size(), size -> percentage.accept((int) (size * 100 / image.size())));
            StringBuilder hex = new StringBuilder(64);
            for (byte value : checksum.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
            if (length != image.size() || !image.sha256().contentEquals(hex)) {
                throw new IOException("La imagen de Home Assistant no coincide con la versión verificada.");
            }
        }
    }

    private static long copy(InputStream input, java.io.OutputStream output, long limit) throws IOException {
        return copy(input, output, limit, ignored -> {});
    }

    private static long copy(InputStream input, java.io.OutputStream output, long limit,
                             java.util.function.LongConsumer written) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        long size = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            size += count;
            if (size > limit) throw new IOException("El paquete supera el tamaño permitido.");
            output.write(buffer, 0, count);
            written.accept(size);
        }
        return size;
    }

    private static boolean run(String... arguments) throws IOException, InterruptedException {
        return run(process(ROOT, "bin/shroot", java.util.Arrays.asList(arguments)), arguments[0]);
    }

    private static boolean run(ProcessBuilder builder, String operation) throws IOException, InterruptedException {
        Process process = builder.redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(new File(ROOT, "instalacion.log"))).start();
        try {
            if (!process.waitFor(45, TimeUnit.MINUTES)) {
                throw new IOException("Shroot agotó el tiempo de instalación.");
            }
            int status = process.exitValue();
            android.util.Log.i(Diagnostics.TAG, "shroot_operation=" + operation + " exit=" + status);
            return status == 0;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    static ProcessBuilder process(File root, String executable, List<String> arguments) {
        List<String> command = new ArrayList<>();
        command.add(new File(root, executable).getAbsolutePath());
        command.addAll(arguments);
        ProcessBuilder builder = new ProcessBuilder(command).directory(root);
        builder.environment().put("SHROOT_LIBRARY", new File(root, "library").getAbsolutePath());
        builder.environment().put("LD_LIBRARY_PATH", root.getAbsolutePath());
        File sink = new File("/dev/null");
        return builder.redirectInput(sink).redirectOutput(sink).redirectError(sink);
    }
}
