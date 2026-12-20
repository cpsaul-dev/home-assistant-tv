package org.casa.runtimecore;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** Replaces files so that a power cut leaves either the old or the new content, never an empty file. */
final class DurableFiles {
    private DurableFiles() {}

    /** Writes {@code data} only when it differs from what is there. */
    static void replace(Path destination, byte[] data) throws IOException {
        if (Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)
                && Files.size(destination) == data.length
                && Arrays.equals(Files.readAllBytes(destination), data)) return;
        Path pending = Files.createTempFile(destination.getParent(), ".new-", ".tmp");
        try {
            try (var channel = FileChannel.open(pending, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                var buffer = ByteBuffer.wrap(data);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            commit(pending, destination);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    /** Streams {@code input} into {@code destination}, for files too large to compare in memory. */
    static void replace(Path destination, InputStream input) throws IOException {
        Path pending = Files.createTempFile(destination.getParent(), ".new-", ".tmp");
        try {
            Files.copy(input, pending, StandardCopyOption.REPLACE_EXISTING);
            try (var channel = FileChannel.open(pending, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            commit(pending, destination);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static void commit(Path pending, Path destination) throws IOException {
        Files.move(pending, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        try (var directory = FileChannel.open(destination.getParent(), StandardOpenOption.READ)) {
            directory.force(true);
        } catch (IOException | RuntimeException unsupported) {
            // Some file systems cannot sync a directory; the file itself is already on disk.
        }
    }
}
