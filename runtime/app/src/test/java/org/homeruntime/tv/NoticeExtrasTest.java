package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class NoticeExtrasTest {
    @Test public void readsCompanionOptions() throws Exception {
        var data = new JSONObject().put("tag", "timbre").put("group", "puerta").put("channel", "Timbre")
                .put("image", "/api/camera_proxy/camera.entrada").put("clickAction", "https://example.com/x")
                .put("persistent", true).put("color", "#23395B").put("progress", 3).put("progress_max", 10)
                .put("actions", new JSONArray()
                        .put(new JSONObject().put("action", "REPLY").put("title", "Responder"))
                        .put(new JSONObject().put("action", "URI").put("title", "Abrir").put("uri", "https://example.com")));
        var extras = NoticeExtras.parse(data);
        assertEquals("timbre", extras.tag());
        assertEquals("puerta", extras.group());
        assertEquals("/api/camera_proxy/camera.entrada", extras.image());
        assertEquals("https://example.com/x", extras.clickUrl());
        assertTrue(extras.persistent());
        assertEquals(Integer.valueOf(0xff23395b), extras.color());
        assertEquals(3, extras.progress());
        assertEquals("Responder", extras.replyTitle());
        assertEquals(1, extras.links().size());
        assertNotEquals(extras.channelId("home_alerts"), "home_alerts");
    }

    @Test public void rejectsUnsafeValues() throws Exception {
        var data = new JSONObject().put("tag", "../x").put("image", "https://evil.example/a.jpg")
                .put("url", "intent://scan#Intent;end").put("persistent", true).put("color", "red")
                .put("actions", new JSONArray().put(new JSONObject().put("action", "URI").put("title", "X")
                        .put("uri", "file:///sdcard/a")));
        var extras = NoticeExtras.parse(data);
        assertEquals("", extras.tag());
        assertEquals("", extras.image());
        assertEquals("", extras.clickUrl());
        assertFalse(extras.persistent());
        assertNull(extras.color());
        assertTrue(extras.links().isEmpty());
        assertEquals("", NoticeExtras.imagePath("/api/camera_proxy/../../config"));
        assertEquals("", NoticeExtras.imagePath("//evil.example/x"));
        assertEquals("", NoticeExtras.httpsUrl("https://user@evil.example/"));
        assertEquals("home_alerts", NoticeExtras.parse(null).channelId("home_alerts"));
    }
}
