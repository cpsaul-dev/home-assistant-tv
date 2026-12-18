package org.homeruntime.tv;

import static org.junit.Assert.*;
import java.nio.file.*;
import org.json.*;
import org.junit.Test;

public class ApplianceTest {
    @Test public void speedRequiresSupportAndUsesTheAdvertisedSteps() throws Exception {
        var attrs = new JSONObject().put("percentage_step",100d/3).put("percentage",67);
        var fan = new JSONObject().put("entity_id","fan.ceiling").put("state","on").put("attributes",attrs);
        assertNull(ApplianceRange.from(fan));
        attrs.put("supported_features",49);
        var range = ApplianceRange.from(fan);
        assertEquals(2,range.count());
        assertEquals(33,range.value(0),0);
        assertEquals(67,range.value(1),0);
        assertEquals(100,range.value(2),0);
        assertTrue(range.accepts(range.select(1)));
        assertFalse(range.accepts(new Appliance.Action("set_percentage",range.label(),"percentage",88d)));
        assertNull(ApplianceRange.from(fan.put("state","off")));
        assertNull(ApplianceRange.from(fan.put("state","unavailable")));
    }
    @Test public void checksDemoCapabilitiesAndUnavailableStates() throws Exception {
        var rows = new JSONArray(new String(Files.readAllBytes(Paths.get("../../docs/pruebas/hogar-demo/entidades.json")), java.nio.charset.StandardCharsets.UTF_8));
        int controls = 0;
        for (int i=0;i<rows.length();i++) {
            var entity = rows.getJSONObject(i);
            String id = entity.getString("entity_id");
            var actions = Appliance.actions(id,entity);
            if (!actions.isEmpty()) controls++;
            switch (id) {
                case "fan.living_room_fan" -> assertEquals("turn_on",actions.get(0).service());
                case "media_player.living_room" -> assertEquals("media_pause",actions.get(0).service());
                case "cover.bedroom_curtains" -> assertTrue(actions.stream().anyMatch(a -> a.service().equals("close_cover")));
                case "cover.garage_door","cover.front_gate","media_player.search" -> assertTrue(actions.isEmpty());
            }
            assertTrue(Appliance.actions("fan.other_id",entity).isEmpty());
            assertTrue(Appliance.actions(id,entity.put("state","unavailable")).isEmpty());
        }
        assertTrue(controls >= 10);
    }
}
