package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class RuntimeHealthSavedTest {
    @Test public void roundTripsAndRejectsDamagedValues() {
        var saved = new RuntimeHealth.Saved(302, 1_700_000_000_000L);
        assertEquals(saved, RuntimeHealth.Saved.decode(saved.encode()));
        assertFalse(RuntimeHealth.Saved.decode("x:y").known());
        assertFalse(RuntimeHealth.Saved.decode(null).known());
        assertFalse(RuntimeHealth.Saved.decode("200").known());
    }

    @Test public void freshOnlyWithinAMinuteAndNotFromTheFuture() {
        var saved = new RuntimeHealth.Saved(200, 1_000_000L);
        assertTrue(saved.fresh(1_000_000L + 59_999));
        assertFalse(saved.fresh(1_000_000L + 60_000));
        assertFalse(saved.fresh(999_999L));
    }
}
