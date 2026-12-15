package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class RingDeviceTest {
    @Test public void groupsRingEntitiesAndKeepsHiddenSourcesOut() throws Exception {
        var entry = new JSONObject().put("platform", "ring").put("device_id", "entry");
        var other = new JSONObject().put("platform", "another").put("device_id", "other");
        var registry = Map.of("camera.live_view", entry, "event.doorbell", entry,
                "event.motion", entry, "sensor.battery", entry, "event.other", other);
        var states = new JSONArray("""
                [{"entity_id":"camera.live_view","state":"idle"},
                 {"entity_id":"event.doorbell","state":"2026-12-15T12:15:00+00:00","attributes":{"event_type":"ding"}},
                 {"entity_id":"event.motion","state":"2026-12-15T12:16:00+00:00","attributes":{"event_type":"motion"}},
                 {"entity_id":"sensor.battery","state":"81","attributes":{"device_class":"battery"}},
                 {"entity_id":"event.other","state":"unknown"}]
                """);
        var cards = RingDevice.collect(registry, Map.of("entry", "Entrada"), Set.of("event.motion"), states);
        assertEquals(1, cards.size());
        var card = cards.get(0);
        assertEquals("Entrada", card.label());
        assertEquals("camera.live_view", card.id());
        assertTrue(card.ring().cameraAvailable());
        assertEquals("2026-12-15T12:15:00Z", card.ring().doorbellAt());
        assertEquals("", card.ring().motionAt());
        assertEquals("81 %", card.ring().battery());
        var stored = new HomeAssistant.HomeSnapshot(cards, List.of(), List.of(), null);
        assertEquals(stored, DashboardCache.decode(DashboardCache.encode(stored)));
    }

    @Test public void showsARingIntercomBeforeItPublishesItsFirstEvent() throws Exception {
        var entry = new JSONObject().put("platform", "ring").put("device_id", "entry");
        var cards = RingDevice.collect(Map.of("event.unlock", entry), Map.of("entry", "Intercom"),
                Set.of(), new JSONArray("[{\"entity_id\":\"event.unlock\",\"state\":\"unknown\"}]"));
        assertFalse(cards.get(0).unavailable());
        assertEquals("", cards.get(0).ring().camera());
    }

    @Test public void exposesOnlyTheVisibleRingOpenButtonForThatIntercom() throws Exception {
        var entry = new JSONObject().put("platform", "ring").put("device_id", "entry");
        var open = new JSONObject(entry.toString()).put("translation_key", "open_door")
                .put("entity_id", "button.entry_open");
        var other = new JSONObject(open.toString()).put("platform", "another")
                .put("entity_id", "button.fake");
        var registry = Map.of("event.doorbell", entry, "button.entry_open", open, "button.fake", other);
        var states = new JSONArray("""
                [{"entity_id":"event.doorbell","state":"unknown"},
                 {"entity_id":"button.entry_open","state":"unknown"},
                 {"entity_id":"button.fake","state":"unknown"}]
                """);
        var cards = RingDevice.collect(registry, Map.of(), Set.of(), states);
        assertEquals("button.entry_open", cards.get(0).ring().openButton());
        var visible = RingDevice.collect(registry, Map.of(), Set.of("button.entry_open"), states);
        assertEquals("", visible.get(0).ring().openButton());
    }
}
