package org.homeruntime.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * The last dashboard of the configured home, kept on disk so Hogar opens without waiting.
 *
 * <p>Cleanup rules: one file for the current home only, rewritten whole on every save (never
 * appended), dropped when the home or account changes, when it is older than 30 days, when it is
 * damaged or from another format, and never written above 2 MB. It holds what the tiles show,
 * never tokens, and it is only used for display: commands always read the entity again.
 */
final class HomeStore {
    static final int FORMAT = 1;
    static final long MAX_BYTES = 2L * 1024 * 1024;
    static final long MAX_AGE_MS = TimeUnit.DAYS.toMillis(30);
    static final long SAVE_DELAY_MS = 2_000;
    private static final String FILE = "home-store.json";

    static final class Entry {
        final String dashboard;
        final String name;
        final long savedAt;

        Entry(String dashboard, String name, long savedAt) {
            this.dashboard = dashboard;
            this.name = name;
            this.savedAt = savedAt;
        }
    }

    private static HomeStore shared;
    private final Path file;
    private final LongSupplier clock;
    private ScheduledExecutorService writer;
    private ScheduledFuture<?> pendingWrite;
    private Runnable pendingSave;

    HomeStore(Path directory, LongSupplier clock) {
        this.file = directory.resolve(FILE);
        this.clock = clock;
    }

    static synchronized HomeStore of(android.content.Context context) {
        if (shared == null) {
            shared = new HomeStore(context.getApplicationContext().getNoBackupFilesDir().toPath(),
                    System::currentTimeMillis);
        }
        return shared;
    }

    /** Returns the saved dashboard of {@code scope}, or null. Anything unusable is deleted. */
    synchronized Entry load(String scope) {
        flushPending();
        if (!Files.isRegularFile(file)) return null;
        try {
            if (Files.size(file) > MAX_BYTES) {
                clear();
                return null;
            }
            var data = new JSONObject(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            long savedAt = data.getLong("saved_at");
            long age = clock.getAsLong() - savedAt;
            if (data.getInt("format") != FORMAT || !scope.equals(data.getString("scope"))
                    || age > MAX_AGE_MS || age < -MAX_AGE_MS) {
                // Another home, an old format or stale data: drop it rather than show it.
                clear();
                return null;
            }
            return new Entry(data.getString("dashboard"), data.optString("name", ""), savedAt);
        } catch (IOException | JSONException | RuntimeException damaged) {
            clear();
            return null;
        }
    }

    /** Replaces the file with this home's dashboard. Returns false when it was too large to keep. */
    synchronized boolean save(String scope, String dashboard, String name) {
        cancelPending();
        return write(scope, dashboard, name);
    }

    /** Coalesces frequent refreshes into one write a couple of seconds later, off the UI thread. */
    synchronized void saveLater(String scope, String dashboard, String name) {
        cancelPending();
        if (writer == null) {
            writer = Executors.newSingleThreadScheduledExecutor(task -> {
                var thread = new Thread(task, "hogar-home-store");
                thread.setDaemon(true);
                return thread;
            });
        }
        Runnable save = () -> {
            synchronized (HomeStore.this) {
                pendingWrite = null;
                pendingSave = null;
                write(scope, dashboard, name);
            }
        };
        pendingSave = save;
        pendingWrite = writer.schedule(save, SAVE_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    /** Deletes the saved home, for example after signing out or switching server or account. */
    synchronized void clear() {
        cancelPending();
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // Nothing else can be done; the next load deletes it again or rejects it.
        }
    }

    private void flushPending() {
        var save = pendingSave;
        if (save == null) return;
        cancelPending();
        save.run();
    }

    private void cancelPending() {
        if (pendingWrite != null) pendingWrite.cancel(false);
        pendingWrite = null;
        pendingSave = null;
    }

    private boolean write(String scope, String dashboard, String name) {
        if (scope == null || scope.isEmpty() || dashboard == null || dashboard.isEmpty()) return false;
        byte[] bytes;
        try {
            bytes = new JSONObject().put("format", FORMAT).put("scope", scope)
                    .put("saved_at", clock.getAsLong()).put("name", name == null ? "" : name)
                    .put("dashboard", dashboard).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException invalid) {
            return false;
        }
        if (bytes.length > MAX_BYTES) {
            // Never keep a partial home: without a saved copy Hogar simply loads as before.
            clear();
            return false;
        }
        Path temporary = null;
        try {
            Files.createDirectories(file.getParent());
            temporary = Files.createTempFile(file.getParent(), ".home-store-", ".tmp");
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.write(java.nio.ByteBuffer.wrap(bytes));
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temporary = null;
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // A leftover temporary file is removed by the next successful write.
                }
            }
            removeLeftovers();
        }
    }

    private void removeLeftovers() {
        try (var leftovers = Files.newDirectoryStream(file.getParent(), ".home-store-*.tmp")) {
            for (Path leftover : leftovers) Files.deleteIfExists(leftover);
        } catch (IOException | RuntimeException ignored) {
            // Best effort only.
        }
    }
}
