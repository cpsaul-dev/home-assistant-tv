package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class DoorApproachTest {
    @Test public void rejectsWeakIsolatedAndStaleSamples() {
        var weak = DoorApproach.EMPTY.sample(1000, -64, -63).sample(2000, -64, -63);
        assertFalse(weak.near());
        var first = weak.sample(3000, -63, -63);
        assertFalse(first.near());
        var stale = first.sample(12000, -62, -63);
        assertFalse(stale.near());
        var second = stale.sample(13000, -63, -63);
        assertTrue(second.near());
        assertEquals(13000, second.lastNotice());
        assertEquals(second, second.sample(12500, -72, -63));
    }

    @Test public void toleratesSmallDropsAndRearmsOnDeparture() {
        var near = DoorApproach.EMPTY.sample(1000, -60, -63).sample(2000, -61, -63);
        assertTrue(near.sample(3000, -70, -63).near());
        var firstWeak = near.sample(3000, -72, -63);
        assertTrue(firstWeak.near());
        var away = firstWeak.sample(3500, -73, -63);
        assertFalse(away.near());
        assertTrue(near.fresh(17_000));
        assertFalse(near.fresh(17_001));
        assertFalse(near.fresh(1000));
        var soon = away.sample(4000, -60, -63).sample(5000, -61, -63);
        assertEquals(soon.lastReading(), soon.lastNotice());
        var leftAgain = soon.sample(6000, -72, -63).sample(7000, -73, -63);
        var returned = leftAgain.sample(64000, -60, -63).sample(65000, -60, -63);
        assertEquals(65000, returned.lastNotice());
    }

    @Test public void renewsFreshPresenceAcrossScansWithoutRepeatedNotices() {
        var near = DoorApproach.EMPTY.sample(1000, -60, -63).sample(2000, -61, -63);
        var first = near.sample(13_000, -60, -63);
        assertTrue(first.fresh(13_000));
        var second = first.sample(14_000, -61, -63);
        assertTrue(second.fresh(14_000));
        assertEquals(2000, second.lastNotice());
    }

    @Test public void expiredVisitRequiresTwoNewReadingsAndCanNotifyAgain() {
        var near = DoorApproach.EMPTY.sample(1000, -40, -42).sample(2000, -41, -42);
        // No scan while stationary, so no weak readings to mark departure.
        var first = near.sample(65_000, -40, -42);
        assertFalse(first.fresh(65_000));
        assertEquals(2000, first.lastNotice());
        var returned = first.sample(66_000, -42, -42);
        assertTrue(returned.fresh(66_000));
        assertEquals(66_000, returned.lastNotice());
        assertEquals(66_000, returned.sample(67_000, -40, -42).lastNotice());
    }

    @Test public void stalePresenceRequiresNewEvidence() {
        var near = DoorApproach.EMPTY.sample(1000, -40, -42).sample(2000, -41, -42);
        var soon = near.sample(25_000, -40, -42).sample(26_000, -42, -42);
        assertEquals(soon.lastReading(), soon.lastNotice());
        var weak = soon.sample(90_000, -43, -42).sample(91_000, -43, -42);
        assertFalse(weak.fresh(91_000));
        assertEquals(26000, weak.lastNotice());
    }
}
