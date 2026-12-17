package org.homeruntime.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class DoorWalkWindowTest {
    @Test public void rejectsOldDuplicateAndFutureActivityReports() {
        assertTrue(DoorWalkWindow.accepts(19_000, 18_000, 20_000));
        assertFalse(DoorWalkWindow.accepts(19_000, 19_000, 20_000));
        assertFalse(DoorWalkWindow.accepts(9_000, 0, 25_000));
        assertFalse(DoorWalkWindow.accepts(25_001, 0, 25_000));
    }

    @Test public void limitsScanDurationAndKeepsPauseBetweenScans() {
        assertTrue(DoorWalkWindow.canStart(0, 0, 20_000));
        assertTrue(DoorWalkWindow.scanning(20_000, 27_999));
        assertFalse(DoorWalkWindow.canStart(20_000, 0, 27_999));
        assertFalse(DoorWalkWindow.scanning(20_000, 28_000));
        assertFalse(DoorWalkWindow.canStart(0, 28_000, 32_999));
        assertTrue(DoorWalkWindow.canStart(0, 28_000, 33_000));
    }
    @Test public void keepsAnInitialWindowForBleWhenWalkingStops() {
        assertTrue(DoorWalkWindow.stopDelay(20_000, 21_000) == 3_000);
        assertTrue(DoorWalkWindow.stopDelay(20_000, 24_000) == 0);
        assertTrue(DoorWalkWindow.stopDelay(0, 24_000) == 0);
    }

    @Test public void onlyTrustsRecentAccurateFixInsideTheRegisteredZone() {
        assertTrue(DoorWalkWindow.insideZone(15000, 50, 50, 150));
        assertFalse(DoorWalkWindow.insideZone(15001, 50, 50, 150));
        assertFalse(DoorWalkWindow.insideZone(-1, 50, 50, 150));
        assertFalse(DoorWalkWindow.insideZone(0, 51, 50, 150));
        assertFalse(DoorWalkWindow.insideZone(0, 1, 0, 150));
        assertFalse(DoorWalkWindow.insideZone(0, 200, 1, 150));
    }
}
