package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class QuickTargetsTest {
    @Test public void favouritesFollowTheDashboardOrder() {
        var ids = QuickTargets.ordered(Set.of("light.b", "scene.a", "switch.c"), "switch.c\nlight.x\nlight.b");
        assertEquals(List.of("switch.c", "light.b", "scene.a"), ids);
        assertEquals(List.of("light.b"), QuickTargets.ordered(Set.of("light.b"), ""));
    }

    @Test public void statesBecomeTargetsInOrder() throws Exception {
        var states = new JSONArray()
                .put(new JSONObject().put("entity_id", "light.salon").put("state", "on")
                        .put("attributes", new JSONObject().put("friendly_name", "Salón").put("brightness", 153)))
                .put(new JSONObject().put("entity_id", "scene.peli").put("state", "2026-12-20T10:00:00")
                        .put("attributes", new JSONObject().put("friendly_name", "Peli")));
        var targets = QuickTargets.fromStates(List.of("scene.peli", "light.gone", "light.salon"), states);
        assertEquals(2, targets.size());
        assertEquals("Peli", targets.get(0).label());
        assertTrue(targets.get(0).stateless());
        assertTrue(targets.get(0).available());
        assertEquals(60, targets.get(1).brightness());
        assertTrue(targets.get(1).active());
    }

    @Test public void cacheRoundTrips() throws Exception {
        var target = new QuickTargets.Target("cover.persiana", "Persiana", "open", -1);
        assertEquals(target, QuickTargets.Target.from(target.json()));
    }

    @Test public void onlySafeDomainsActWithoutOpeningHogar() {
        assertEquals("toggle", HomeAssistant.quickService("light.salon"));
        assertEquals("turn_on", HomeAssistant.quickService("scene.peli"));
        assertEquals("trigger", HomeAssistant.quickService("automation.me_voy"));
        assertEquals("press", HomeAssistant.quickService("button.timbre"));
        assertEquals("", HomeAssistant.quickService("lock.puerta"));
        assertEquals("", HomeAssistant.quickService("alarm_control_panel.casa"));
        assertEquals("", HomeAssistant.quickService("light.salon/../x"));
        assertEquals("", HomeAssistant.quickService(null));
        assertFalse(new QuickTargets.Target("lock.puerta", "Puerta", "locked", -1).actionable());
    }
}
