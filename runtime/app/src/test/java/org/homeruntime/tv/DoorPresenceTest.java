package org.homeruntime.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class DoorPresenceTest {
    @Test public void acceptsOnlyContemporaryMonotonicReadings() {
        assertTrue(DoorProximity.Presence.recent(5_000, 20_000));
        assertFalse(DoorProximity.Presence.recent(5_000, 20_001));
        assertFalse(DoorProximity.Presence.recent(20_001, 20_000));
        assertFalse(DoorProximity.Presence.recent(0, 3_000));
    }
}
