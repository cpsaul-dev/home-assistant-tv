package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public final class HomeZoneTransitionTest {
    @Test public void automationTriggersMatchOnlyTheZoneAndTheTransition() throws Exception {
        for (String transition : new String[] {"enter", "leave"}) {
            var data = HomeAssistant.zoneTransitionData(transition);
            assertEquals(2, data.length());
            assertEquals("zone.home", data.getString("zone"));
            assertEquals(transition, data.getString("transition"));
            assertFalse(data.has("request_id"));
        }
    }
}
