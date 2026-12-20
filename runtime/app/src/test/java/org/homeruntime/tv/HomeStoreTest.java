package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Before;
import org.junit.Test;

public final class HomeStoreTest {
    private Path folder;
    private final AtomicLong now = new AtomicLong(1_000_000_000L);
    private HomeStore store;

    @Before public void setUp() throws Exception {
        folder = Files.createTempDirectory("home-store");
        store = new HomeStore(folder, now::get);
    }

    @Test public void savedHomeIsReadBack() {
        assertTrue(store.save("home-a", "{\"devices\":[]}", "Casa"));
        var entry = store.load("home-a");
        assertEquals("{\"devices\":[]}", entry.dashboard);
        assertEquals("Casa", entry.name);
    }

    @Test public void eachSaveReplacesTheWholeFile() throws Exception {
        store.save("home-a", "x".repeat(50_000), "Casa");
        store.save("home-a", "small", "Casa");
        long size = Files.size(folder.resolve("home-store.json"));
        assertTrue("file must not keep old content, size=" + size, size < 1_000);
        assertEquals("small", store.load("home-a").dashboard);
    }

    @Test public void anotherHomeIsDeleted() {
        store.save("home-a", "dashboard", "Casa");
        assertNull(store.load("home-b"));
        assertFalse(Files.exists(folder.resolve("home-store.json")));
        assertNull(store.load("home-a"));
    }

    @Test public void tooLargeHomeIsNotKeptAndOldCopyIsRemoved() {
        store.save("home-a", "dashboard", "Casa");
        assertFalse(store.save("home-a", "x".repeat((int) HomeStore.MAX_BYTES), "Casa"));
        assertNull(store.load("home-a"));
    }

    @Test public void staleHomeIsDropped() {
        store.save("home-a", "dashboard", "Casa");
        now.addAndGet(HomeStore.MAX_AGE_MS + 1);
        assertNull(store.load("home-a"));
    }

    @Test public void damagedOrOtherFormatFileIsDeleted() throws Exception {
        Path file = folder.resolve("home-store.json");
        Files.write(file, "{not json".getBytes(StandardCharsets.UTF_8));
        assertNull(store.load("home-a"));
        assertFalse(Files.exists(file));
        Files.write(file, ("{\"format\":99,\"scope\":\"home-a\",\"saved_at\":" + now.get()
                + ",\"dashboard\":\"d\"}").getBytes(StandardCharsets.UTF_8));
        assertNull(store.load("home-a"));
        assertFalse(Files.exists(file));
    }

    @Test public void noTemporaryFilesAreLeftBehind() throws Exception {
        Files.write(folder.resolve(".home-store-old.tmp"), new byte[]{1});
        store.save("home-a", "dashboard", "Casa");
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count());
        }
    }

    @Test public void pendingSaveIsWrittenBeforeLoading() {
        store.saveLater("home-a", "later", "Casa");
        assertEquals("later", store.load("home-a").dashboard);
    }

    @Test public void clearRemovesTheHome() {
        store.save("home-a", "dashboard", "Casa");
        store.saveLater("home-a", "again", "Casa");
        store.clear();
        assertNull(store.load("home-a"));
    }
}
