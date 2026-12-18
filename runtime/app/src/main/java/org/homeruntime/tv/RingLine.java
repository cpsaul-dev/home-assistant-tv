package org.homeruntime.tv;

import java.io.IOException;
import java.time.Instant;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

record RingLine(String event, String camera, String button) {
    static RingLine resolve(String source, JSONArray registry, Set<String> hidden, JSONArray states) throws IOException {
        var entries = new java.util.HashMap<String, JSONObject>();
        for (int i = 0; i < registry.length(); i++) {
            var row = registry.optJSONObject(i);
            if (row == null) continue;
            String id = row.optString("entity_id");
            if (!hidden.contains(id) && row.isNull("disabled_by")) entries.put(id, row);
        }
        var anchor = entries.get(source);
        if (anchor == null || !"ring".equals(anchor.optString("platform")) || anchor.isNull("device_id")
                || anchor.optString("device_id").isBlank()) throw new IOException("Missing Ring");
        String owner = anchor.optString("device_id");
        String button = "", event = "";
        var cameras = new java.util.HashMap<String, String>();
        for (int i = 0; i < states.length(); i++) {
            var state = states.optJSONObject(i);
            if (state == null || "unavailable".equals(state.optString("state"))) continue;
            String id = state.optString("entity_id");
            var row = entries.get(id);
            if (row == null) continue;
            var attr = state.optJSONObject("attributes");
            if (id.startsWith("camera.") && "ring_intercom_camera".equals(row.optString("platform"))
                    && attr != null && attr.optBoolean("audio_only")) cameras.put(attr.optString("ring_event"), id);
            if (!owner.equals(row.optString("device_id")) || !"ring".equals(row.optString("platform"))) continue;
            if (RingDevice.openButton(row)) button = id;
            if (id.startsWith("event.") && ("ding".equals(row.optString("translation_key"))
                    || attr != null && "doorbell".equals(attr.optString("device_class")))) event = id;
        }
        if (event.isEmpty()) throw new IOException("Missing doorbell");
        return new RingLine(event, cameras.getOrDefault(event, ""), button);
    }

    // HA sends an initial snapshot and subsequently only the changed attributes.
    static final class Bell {
        private String kind = "";
        long received(JSONObject delta, String event, long now, long last) {
            var added = delta.optJSONObject("a");
            var changed = delta.optJSONObject("c");
            var row = added == null ? null : added.optJSONObject(event);
            if (row == null && changed != null && changed.optJSONObject(event) != null)
                row = changed.optJSONObject(event).optJSONObject("+");
            if (row == null) return 0;
            var attrs = row.optJSONObject("a");
            if (attrs != null && attrs.has("event_type")) kind = attrs.optString("event_type");
            if (!"ring".equals(kind) && !"ding".equals(kind)) return 0;
            try {
                long time = Instant.parse(row.optString("s")).toEpochMilli();
                return time > last && time > now - 45000 && time <= now + 5000 ? time : 0;
            } catch (java.time.DateTimeException ignored) { return 0; }
        }
    }
}
