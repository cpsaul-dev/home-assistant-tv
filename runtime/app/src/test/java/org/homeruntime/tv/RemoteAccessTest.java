package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class RemoteAccessTest {
    @Test public void outsideAddressMustBePlainHttps() {
        assertEquals("https://casa.example.com", RemoteAccess.validExternal(" https://Casa.Example.com/ "));
        assertEquals("https://casa.example.com:8443", RemoteAccess.validExternal("https://casa.example.com:8443"));
        assertNull(RemoteAccess.validExternal("http://casa.example.com"));
        assertNull(RemoteAccess.validExternal("https://user@casa.example.com"));
        assertNull(RemoteAccess.validExternal("https://casa.example.com/lovelace"));
        assertNull(RemoteAccess.validExternal("https://casa.example.com?x=1"));
        assertNull(RemoteAccess.validExternal("casa.example.com"));
        assertNull(RemoteAccess.validExternal(null));
    }

    @Test public void knownWifiMeansHomeWithoutProbing() {
        var probes = new AtomicInteger();
        assertTrue(RemoteAccess.atHome(Set.of("MiCasa"), "MiCasa", true, () -> probes.incrementAndGet() > 0));
        assertEquals(0, probes.get());
    }

    @Test public void mobileDataMeansOutside() {
        var probes = new AtomicInteger();
        assertFalse(RemoteAccess.atHome(Set.of("MiCasa"), "", false, () -> probes.incrementAndGet() > 0));
        assertEquals(0, probes.get());
    }

    @Test public void otherWifiAsksTheHomeAddress() {
        assertTrue(RemoteAccess.atHome(Set.of("MiCasa"), "Bar", true, () -> true));
        assertFalse(RemoteAccess.atHome(Set.of(), "", true, () -> false));
    }

    @Test public void accessTokenOnlyForTheOutsideHost() {
        var gate = new RemoteAccess.Gate("casa.example.com", "id", "secret");
        assertTrue(gate.covers("CASA.example.com"));
        assertFalse(gate.covers("192.168.1.40"));
        assertFalse(gate.covers("casa.example.com.evil.net"));
        assertFalse(new RemoteAccess.Gate("casa.example.com", "id", "").covers("casa.example.com"));
    }
}
