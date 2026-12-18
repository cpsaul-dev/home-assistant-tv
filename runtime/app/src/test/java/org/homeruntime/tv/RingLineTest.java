package org.homeruntime.tv;

import static org.junit.Assert.*;
import java.util.Set;
import java.time.Instant;
import org.json.*;
import org.junit.Test;

public final class RingLineTest {
    public RingLineTest() throws Exception {}
    private final JSONArray registry = new JSONArray("""
        [{"entity_id":"event.door","platform":"ring","device_id":"a","translation_key":"ding"},
         {"entity_id":"camera.voice","platform":"ring_intercom_camera"},
         {"entity_id":"camera.other","platform":"ring_intercom_camera"},
         {"entity_id":"button.open","platform":"ring","device_id":"a","translation_key":"open_door"},
         {"entity_id":"button.other","platform":"ring","device_id":"b","translation_key":"open_door"}]
        """);
    private final JSONArray states = new JSONArray("""
        [{"entity_id":"event.door","state":"unknown"},
         {"entity_id":"camera.voice","state":"idle","attributes":{"ring_event":"event.door","audio_only":true}},
         {"entity_id":"camera.other","state":"idle","attributes":{"ring_event":"event.other","audio_only":true}},
         {"entity_id":"button.open","state":"unknown"},
         {"entity_id":"button.other","state":"unknown"}]
        """);

    @Test public void associatesOnlySameDoor() throws Exception {
        assertEquals(new RingLine("event.door","camera.voice","button.open"),
                RingLine.resolve("event.door",registry,Set.of(),states));
        assertEquals(new RingLine("event.door","",""),
                RingLine.resolve("event.door",registry,Set.of("button.open","camera.voice"),states));
    }

    @Test public void rejectsUnavailableAndHidden() throws Exception {
        states.getJSONObject(1).put("state","unavailable");
        assertEquals("",RingLine.resolve("event.door",registry,Set.of(),states).camera());
        assertThrows(java.io.IOException.class,() -> RingLine.resolve("event.door",registry,Set.of("event.door"),states));
    }

    @Test public void followsDeltasWithoutRepeatingOldCalls() throws Exception {
        var bell = new RingLine.Bell();
        long now = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli();
        var initial = new JSONObject("""
          {"a":{"event.door":{"s":"unknown","a":{"event_type":null}}}}
          """);
        var first = new JSONObject("""
          {"c":{"event.door":{"+":{"s":"2026-01-01T00:00:00+00:00","a":{"event_type":"ring"}}}}}
          """);
        var later = new JSONObject("""
          {"c":{"event.door":{"+":{"s":"2026-01-01T00:00:01.000Z"}}}}
          """);
        assertEquals(0,bell.received(initial,"event.door",now,0));
        assertEquals(now,bell.received(first,"event.door",now,0));
        assertEquals(0,bell.received(first,"event.door",now,now));
        assertEquals(now+1000,bell.received(later,"event.door",now+1000,now));
        assertEquals(0,bell.received(first,"event.door",now+46000,0));
        assertEquals(0,bell.received(first,"event.other",now,0));
        assertEquals(0,bell.received(new JSONObject(first.toString().replace("ring","unlock")),"event.door",now,0));
    }
}
