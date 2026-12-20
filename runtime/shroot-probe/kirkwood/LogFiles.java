package org.casa.runtimecore;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

/** Keeps the runtime logs bounded. Children write with O_APPEND, so truncating in place is safe. */
final class LogFiles {
    static final long MAX_BYTES = 8L * 1024 * 1024;
    static final int KEEP_BYTES = 512 * 1024;

    private LogFiles() {}

    /** If {@code log} is larger than {@code max}, keeps its tail in {@code log.previous} and empties it. */
    static boolean trim(File log, long max, int keep) {
        try {
            if (!log.isFile() || log.length() <= max) return false;
            byte[] tail;
            try (var file = new RandomAccessFile(log, "r")) {
                long length = file.length();
                int size = (int) Math.min(keep, length);
                tail = new byte[size];
                file.seek(length - size);
                file.readFully(tail);
            }
            Files.write(new File(log.getPath() + ".previous").toPath(), tail);
            try (var channel = java.nio.channels.FileChannel.open(log.toPath(), StandardOpenOption.WRITE)) {
                channel.truncate(0);
            }
            return true;
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    static void trim(File log) {
        trim(log, MAX_BYTES, KEEP_BYTES);
    }
}
