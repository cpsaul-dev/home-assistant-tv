package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public final class AccessTokensTest {
    private final AtomicLong now = new AtomicLong(1_000_000_000L);
    private final AtomicInteger exchanges = new AtomicInteger();
    private final Disk disk = new Disk();

    private static class Disk implements AccessTokens.Vault {
        String value;
        int clears;
        @Override public String read() { return value; }
        @Override public void write(String next) { value = next; }
        @Override public void clear() { value = null; clears++; }
    }

    private AccessTokens.Source source(String prefix) {
        return () -> new AccessTokens.Token(prefix + exchanges.incrementAndGet(), 1800);
    }

    @Before public void setUp() {
        AccessTokens.clock = now::get;
        AccessTokens.forget(new Disk());
    }

    @After public void tearDown() {
        AccessTokens.clock = System::currentTimeMillis;
        AccessTokens.forget(new Disk());
    }

    @Test public void connectionsToTheSameHomeShareOneExchange() throws IOException {
        var first = AccessTokens.cached("home", disk, source("t"));
        var second = AccessTokens.cached("home", disk, source("t"));
        assertEquals("t1", first.access());
        assertEquals("t1", second.access());
        assertEquals(1, exchanges.get());
    }

    @Test public void savedTokenSurvivesARestart() throws IOException {
        AccessTokens.cached("home", disk, source("t")).access();
        AccessTokens.forget(new Disk()); // memory lost, disk kept
        now.addAndGet(10 * 60_000);
        assertEquals("t1", AccessTokens.cached("home", disk, source("t")).access());
        assertEquals(1, exchanges.get());
    }

    @Test public void tokenCloseToExpiryIsRenewed() throws IOException {
        var credential = AccessTokens.cached("home", disk, source("t"));
        credential.access();
        // 1800 s lifetime minus 30 s margin leaves 1770 s; at 1711 s fewer than 60 s remain.
        now.addAndGet(1_711_000);
        assertEquals("t2", credential.access());
    }

    @Test public void tokenOfAnotherHomeIsNeverUsed() throws IOException {
        AccessTokens.cached("old", disk, source("t")).access();
        AccessTokens.forget(new Disk());
        assertEquals("t2", AccessTokens.cached("new", disk, source("t")).access());
        assertEquals(2, exchanges.get());
    }

    @Test public void clockSetBackDiscardsTheSavedToken() throws IOException {
        AccessTokens.cached("home", disk, source("t")).access();
        AccessTokens.forget(new Disk());
        now.addAndGet(-60_000);
        assertEquals("t2", AccessTokens.cached("home", disk, source("t")).access());
    }

    @Test public void damagedOrUnreadableCopyIsClearedAndExchangedAgain() throws IOException {
        disk.value = "{not json";
        assertEquals("t1", AccessTokens.cached("home", disk, source("t")).access());
        var broken = new Disk() {
            @Override public String read() { throw new IllegalStateException("key lost"); }
        };
        AccessTokens.forget(new Disk());
        assertEquals("t2", AccessTokens.cached("home", broken, source("t")).access());
        assertEquals(1, broken.clears);
    }

    @Test public void forgetClearsDisk() throws IOException {
        AccessTokens.cached("home", disk, source("t")).access();
        AccessTokens.forget(disk);
        assertNull(disk.value);
    }
}
