package org.homeruntime.tv;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.ArrayList;

public final class DoorScanSessionTest {
    @Test public void timeoutAndServiceStopReleaseTheSameRegistrationOnlyOnce() {
        var session = new DoorScanSession<Object>();
        var callback = new Object();
        var stopped = new ArrayList<Object>();
        session.bind(callback, () -> {
            assertFalse(session.owns(callback));
            stopped.add(callback);
        });
        assertTrue(session.owns(callback));
        session.close();
        session.close();
        assertEquals(java.util.List.of(callback), stopped);
    }

    @Test public void replacementStopsThePreviousScannerAndRejectsLateCallbacks() {
        var session = new DoorScanSession<Object>();
        var old = new Object();
        var next = new Object();
        var stopped = new ArrayList<Object>();
        session.bind(old, () -> stopped.add(old));
        session.bind(next, () -> stopped.add(next));
        assertEquals(java.util.List.of(old), stopped);
        assertFalse(session.owns(old));
        assertTrue(session.owns(next));
        session.close();
        assertEquals(java.util.List.of(old, next), stopped);
    }

    @Test public void permissionLossDoesNotRetainTheCallback() {
        var session = new DoorScanSession<Object>();
        session.bind(new Object(), () -> { throw new SecurityException(); });
        assertThrows(SecurityException.class, session::close);
        assertFalse(session.active());
        session.close();
    }
}
