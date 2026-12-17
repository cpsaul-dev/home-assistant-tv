package org.homeruntime.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public final class HomeSocketLightsTest {
    @Test public void noticesLightStateChangesWithoutReloadingForBrightnessOrUnrelatedEntities() throws Exception {
        assertTrue(HomeSocket.lightChanged(event("light.living_room", "off", "on")));
        assertTrue(HomeSocket.lightChanged(event("light.living_room", "on", "unavailable")));
        assertFalse(HomeSocket.lightChanged(event("light.living_room", "on", "on")));
        assertFalse(HomeSocket.lightChanged(event("sensor.living_room", "on", "off")));
        assertFalse(HomeSocket.lightChanged(null));
    }

    private JSONObject event(String id, String before, String after) throws Exception {
        return new JSONObject().put("data", new JSONObject().put("entity_id", id)
                .put("old_state", new JSONObject().put("state", before))
                .put("new_state", new JSONObject().put("state", after)));
    }
}
