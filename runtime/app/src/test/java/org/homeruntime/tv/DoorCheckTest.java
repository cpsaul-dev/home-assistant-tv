package org.homeruntime.tv;

import static org.junit.Assert.*;
import org.junit.Test;

public final class DoorCheckTest {
    @Test public void onlyClearlyInsideSkipsSlide() {
        assertTrue(DoorCheck.insideZone(45,10,100,79,10));
        assertFalse(DoorCheck.insideZone(45,10,100,80,10));
        assertFalse(DoorCheck.insideZone(45,10,100,81,10));
        assertFalse(DoorCheck.insideZone(45,10,100,110,1));
        assertFalse(DoorCheck.insideZone(45,10,100,0,500));
    }

    @Test public void malformedZonesOrReadingsRequireSlide() {
        assertFalse(DoorCheck.insideZone(91,10,100,1,1));
        assertFalse(DoorCheck.insideZone(45,-181,100,1,1));
        assertFalse(DoorCheck.insideZone(45,10,Double.POSITIVE_INFINITY,1,1));
        assertFalse(DoorCheck.insideZone(45,10,100,1,0));
        assertFalse(DoorCheck.insideZone(45,10,100,Double.NaN,1));
    }

    @Test public void rejectsFutureAndOldFixes() {
        assertFalse(DoorCheck.recent(-1));
        assertTrue(DoorCheck.recent(15_000_000_000L));
        assertFalse(DoorCheck.recent(15_000_000_001L));
    }
}
