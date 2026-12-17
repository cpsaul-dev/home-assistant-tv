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

    @Test public void toleratesSmallDropsAndDebouncesASecondVisit() {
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
        assertEquals(2000, soon.lastNotice());
        var leftAgain = soon.sample(6000, -72, -63).sample(7000, -73, -63);
        var returned = leftAgain.sample(64000, -60, -63).sample(65000, -60, -63);
        assertEquals(65000, returned.lastNotice());
    }

    @Test public void renewsPresenceAcrossScansWithoutRepeatedNotices() {
        var near = DoorApproach.EMPTY.sample(1000, -60, -63).sample(2000, -61, -63);
        var first = near.sample(61_000, -60, -63);
        assertFalse(first.fresh(61_000));
        var second = first.sample(62_000, -61, -63);
        assertTrue(second.fresh(62_000));
        assertEquals(2000, second.lastNotice());
    }
}
