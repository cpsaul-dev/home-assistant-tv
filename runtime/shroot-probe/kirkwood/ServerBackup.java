package org.casa.runtimecore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Manual copy of the Home Assistant configuration and the Matter fabric as a .tar.gz.
 * The server must be stopped while it runs. Restore accepts only these folders, regular files and
 * plain names, so a damaged or foreign archive cannot write anywhere else.
 */
final class ServerBackup {
    static final String MATTER = "matter-lab-data";
    static final Set<String> CONFIGS = Set.of("config", "migration-config");
    static final String MANIFEST = "casa-server-copia.txt";
    /** Home Assistant's own backups can be large and are already copies: leave them out. */
    private static final String SKIPPED_FOLDER = "backups";
    private static final String STAGING = "restore-staging";
    private static final String BEFORE = ".before-restore";
    private static final int BLOCK = 512;

    private ServerBackup() {}

    /** Writes {@code configName} and the Matter data under {@code root} to {@code target}. Returns the files written. */
    static int export(File root, String configName, String version, OutputStream target) throws IOException {
        if (!CONFIGS.contains(configName)) throw new IOException("Unknown configuration folder");
        var config = new File(root, configName).toPath();
        if (!Files.isRegularFile(config.resolve("configuration.yaml"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Home Assistant configuration missing");
        }
        int files = 0;
        var gzip = new GZIPOutputStream(target, 65536);
        var manifest = ("Casa Server " + version + "\nconfig=" + configName + "\n").getBytes(StandardCharsets.UTF_8);
        writeEntry(gzip, MANIFEST, manifest.length, false, 0644);
        gzip.write(manifest);
        pad(gzip, manifest.length);
        files += writeTree(gzip, root.toPath(), config, configName + "/" + SKIPPED_FOLDER);
        var matter = new File(root, MATTER).toPath();
        if (Files.isDirectory(matter, LinkOption.NOFOLLOW_LINKS)) files += writeTree(gzip, root.toPath(), matter, null);
        gzip.write(new byte[BLOCK * 2]);
        gzip.finish();
        gzip.flush();
        return files;
    }

    private static int writeTree(OutputStream out, Path root, Path top, String skipped) throws IOException {
        var paths = new ArrayList<Path>();
        try (var walk = Files.walk(top)) {
            walk.sorted().forEach(paths::add);
        }
        int files = 0;
        for (var path : paths) {
            String name = root.relativize(path).toString().replace(File.separatorChar, '/');
            if (skipped != null && (name.equals(skipped) || name.startsWith(skipped + "/"))) continue;
            if (Files.isSymbolicLink(path)) continue;
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                writeEntry(out, name + "/", 0, true, 0755);
            } else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                long size = Files.size(path);
                writeEntry(out, name, size, false, Files.isExecutable(path) ? 0755 : 0644);
                long copied;
                try (var input = Files.newInputStream(path)) {
                    copied = copyExactly(input, out, size);
                }
                if (copied != size) throw new IOException("File changed during copy");
                pad(out, size);
                files++;
            }
        }
        return files;
    }

    private static long copyExactly(InputStream input, OutputStream out, long size) throws IOException {
        byte[] buffer = new byte[65536];
        long left = size;
        while (left > 0) {
            int n = input.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (n < 0) break;
            out.write(buffer, 0, n);
            left -= n;
        }
        return size - left;
    }

    private static void pad(OutputStream out, long size) throws IOException {
        int rest = (int) (size % BLOCK);
        if (rest != 0) out.write(new byte[BLOCK - rest]);
    }

    private static void writeEntry(OutputStream out, String name, long size, boolean directory, int mode)
            throws IOException {
        byte[] encoded = name.getBytes(StandardCharsets.UTF_8);
        if (encoded.length > 100) {
            // GNU long name, which tar on macOS and Linux both read.
            byte[] longName = java.util.Arrays.copyOf(encoded, encoded.length + 1);
            out.write(header("././@LongLink".getBytes(StandardCharsets.UTF_8), longName.length, 'L', 0644));
            out.write(longName);
            pad(out, longName.length);
            encoded = java.util.Arrays.copyOf(encoded, 100);
        }
        out.write(header(encoded, size, directory ? '5' : '0', mode));
    }

    private static byte[] header(byte[] name, long size, char type, int mode) {
        byte[] header = new byte[BLOCK];
        System.arraycopy(name, 0, header, 0, Math.min(name.length, 100));
        octal(header, 100, 8, mode);
        octal(header, 108, 8, 0);
        octal(header, 116, 8, 0);
        octal(header, 124, 12, size);
        octal(header, 136, 12, System.currentTimeMillis() / 1000);
        header[156] = (byte) type;
        System.arraycopy("ustar\u000000".getBytes(StandardCharsets.US_ASCII), 0, header, 257, 8);
        java.util.Arrays.fill(header, 148, 156, (byte) ' ');
        long sum = 0;
        for (byte b : header) sum += b & 0xff;
        octal(header, 148, 7, sum);
        return header;
    }

    private static void octal(byte[] header, int offset, int length, long value) {
        String text = Long.toOctalString(value);
        if (text.length() > length - 1) throw new IllegalArgumentException("Value too large for tar");
        var padded = new StringBuilder();
        for (int i = text.length(); i < length - 1; i++) padded.append('0');
        text = padded.append(text).toString();
        System.arraycopy(text.getBytes(StandardCharsets.US_ASCII), 0, header, offset, length - 1);
        header[offset + length - 1] = 0;
    }

    /**
     * Unpacks {@code source} into a staging folder under {@code root} and checks it. Returns the
     * configuration folder name found in the copy.
     */
    static String unpack(File root, InputStream source) throws IOException {
        var staging = new File(root, STAGING).toPath();
        deleteTree(staging);
        Files.createDirectories(staging);
        var input = new GZIPInputStream(source, 65536);
        byte[] block = new byte[BLOCK];
        String longName = null;
        String foundConfig = null;
        while (readBlock(input, block)) {
            if (isZero(block)) break;
            verifyChecksum(block);
            long size = parseOctal(block, 124, 12);
            char type = (char) block[156];
            String name = longName != null ? longName : text(block, 0, 100);
            longName = null;
            if (type == 'L') {
                if (size > 4096) throw new IOException("Name too long");
                var bytes = new ByteArrayOutputStream();
                copyExactly(input, bytes, size);
                skipPadding(input, size);
                longName = new String(bytes.toByteArray(), StandardCharsets.UTF_8).replace("\u0000", "");
                continue;
            }
            String clean = safeName(name);
            if (clean == null) throw new IOException("Unexpected entry in copy");
            String top = clean.contains("/") ? clean.substring(0, clean.indexOf('/')) : clean;
            if (CONFIGS.contains(top)) {
                if (foundConfig != null && !foundConfig.equals(top)) throw new IOException("Two configurations in copy");
                foundConfig = top;
            }
            var target = staging.resolve(clean).normalize();
            if (!target.startsWith(staging)) throw new IOException("Unexpected entry in copy");
            if (type == '5') {
                Files.createDirectories(target);
            } else if (type == '0' || type == 0) {
                Files.createDirectories(target.getParent());
                try (var output = Files.newOutputStream(target)) {
                    if (copyExactly(input, output, size) != size) throw new IOException("Copy is incomplete");
                }
                if ((parseOctal(block, 100, 8) & 0100) != 0) target.toFile().setExecutable(true, true);
                skipPadding(input, size);
            } else {
                throw new IOException("Unexpected entry type in copy");
            }
        }
        if (foundConfig == null || !Files.isRegularFile(staging.resolve(foundConfig).resolve("configuration.yaml"))) {
            throw new IOException("Not a Casa Server copy");
        }
        return foundConfig;
    }

    /**
     * Replaces the live configuration (and the Matter data, when the copy has it) with the staged
     * copy. The previous folders stay as *.before-restore until the next restore.
     */
    static void activate(File root, String stagedConfig, String liveConfig) throws IOException {
        var staging = new File(root, STAGING).toPath();
        var moves = new ArrayList<Path[]>();
        moves.add(new Path[]{staging.resolve(stagedConfig), root.toPath().resolve(liveConfig)});
        if (Files.isDirectory(staging.resolve(MATTER))) {
            moves.add(new Path[]{staging.resolve(MATTER), root.toPath().resolve(MATTER)});
        }
        var done = new ArrayList<Path[]>();
        try {
            for (var move : moves) {
                var live = move[1];
                var before = live.resolveSibling(live.getFileName() + BEFORE);
                deleteTree(before);
                if (Files.exists(live, LinkOption.NOFOLLOW_LINKS)) Files.move(live, before, StandardCopyOption.ATOMIC_MOVE);
                done.add(new Path[]{live, before});
                Files.move(move[0], live, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (IOException | RuntimeException failure) {
            // Put back what was already moved, newest first.
            for (int i = done.size() - 1; i >= 0; i--) {
                var live = done.get(i)[0];
                var before = done.get(i)[1];
                try {
                    if (Files.exists(before, LinkOption.NOFOLLOW_LINKS)) {
                        deleteTree(live);
                        Files.move(before, live, StandardCopyOption.ATOMIC_MOVE);
                    }
                } catch (IOException ignored) {
                    // The *.before-restore folder is still there to recover by hand.
                }
            }
            throw failure;
        } finally {
            deleteTree(staging);
        }
    }

    static void discardStaging(File root) {
        try {
            deleteTree(new File(root, STAGING).toPath());
        } catch (IOException ignored) {
            // Removed again before the next restore.
        }
    }

    /** Plain relative path under an allowed folder, or null. */
    static String safeName(String name) {
        if (name == null) return null;
        String clean = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        if (clean.isEmpty() || clean.startsWith("/") || clean.contains("\\") || clean.contains("\u0000")) return null;
        for (String part : clean.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return null;
        }
        if (clean.equals(MANIFEST)) return clean;
        String top = clean.contains("/") ? clean.substring(0, clean.indexOf('/')) : clean;
        return CONFIGS.contains(top) || top.equals(MATTER) ? clean : null;
    }

    private static boolean readBlock(InputStream input, byte[] block) throws IOException {
        int read = 0;
        while (read < BLOCK) {
            int n = input.read(block, read, BLOCK - read);
            if (n < 0) {
                if (read == 0) return false;
                throw new IOException("Copy is incomplete");
            }
            read += n;
        }
        return true;
    }

    private static void skipPadding(InputStream input, long size) throws IOException {
        int rest = (int) (size % BLOCK);
        if (rest == 0) return;
        byte[] skip = new byte[BLOCK - rest];
        if (!readFully(input, skip)) throw new IOException("Copy is incomplete");
    }

    private static boolean readFully(InputStream input, byte[] bytes) throws IOException {
        int read = 0;
        while (read < bytes.length) {
            int n = input.read(bytes, read, bytes.length - read);
            if (n < 0) return false;
            read += n;
        }
        return true;
    }

    private static boolean isZero(byte[] block) {
        for (byte b : block) if (b != 0) return false;
        return true;
    }

    private static void verifyChecksum(byte[] block) throws IOException {
        long expected = parseOctal(block, 148, 8);
        long sum = 0;
        for (int i = 0; i < BLOCK; i++) sum += (i >= 148 && i < 156) ? ' ' : block[i] & 0xff;
        if (sum != expected) throw new IOException("Damaged copy");
    }

    private static long parseOctal(byte[] block, int offset, int length) throws IOException {
        long value = 0;
        boolean digits = false;
        for (int i = offset; i < offset + length; i++) {
            byte b = block[i];
            if (b == 0 || b == ' ') {
                if (digits) break;
                continue;
            }
            if (b < '0' || b > '7') throw new IOException("Damaged copy");
            value = value * 8 + (b - '0');
            digits = true;
        }
        return value;
    }

    private static String text(byte[] block, int offset, int length) {
        int end = offset;
        while (end < offset + length && block[end] != 0) end++;
        return new String(block, offset, end - offset, StandardCharsets.UTF_8);
    }

    static void deleteTree(Path top) throws IOException {
        if (!Files.exists(top, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isDirectory(top, LinkOption.NOFOLLOW_LINKS)) {
            Files.delete(top);
            return;
        }
        List<Path> paths = new ArrayList<>();
        try (var walk = Files.walk(top)) {
            walk.sorted(Comparator.reverseOrder()).forEach(paths::add);
        }
        for (var path : paths) Files.deleteIfExists(path);
    }
}
