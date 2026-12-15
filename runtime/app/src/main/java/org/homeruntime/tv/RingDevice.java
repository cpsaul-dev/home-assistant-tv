package org.homeruntime.tv;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Groups the entities exposed by the Ring integration for each physical device. */
record RingDevice(String camera, boolean cameraAvailable, String doorbellAt, String motionAt, String battery, String openButton) {
    private record Entity(String id, String state, JSONObject attributes, boolean opensDoor) {
        boolean available() {
            return !state.isBlank() && !state.equals("unavailable")
                    && (!state.equals("unknown") || id.startsWith("event."));
        }
    }

    static List<HomeAssistant.Device> collect(Map<String, JSONObject> registry, Map<String, String> names,
                             Set<String> hidden, JSONArray states) {
        var groups = new HashMap<String, List<Entity>>();
        for (int i = 0; i < states.length(); i++) {
            var state = states.optJSONObject(i);
            if (state == null) continue;
            String id = state.optString("entity_id");
            if (!HomeAssistant.isCamera(id) && !id.startsWith("event.") && !id.startsWith("button.")
                    && !id.startsWith("sensor.") && !id.startsWith("select.")) continue;
            var entry = registry.get(id);
            if (entry == null || !"ring".equals(entry.optString("platform"))) continue;
            String device = RoomRegistry.value(entry, "device_id");
            if (device.isBlank()) continue;
            var attributes = state.optJSONObject("attributes");
            groups.computeIfAbsent(device, key -> new ArrayList<>())
                    .add(new Entity(id, state.optString("state"), attributes == null ? new JSONObject() : attributes,
                            openButton(entry)));
        }

        var cards = new ArrayList<HomeAssistant.Device>();
        groups.forEach((id, entities) -> {
            entities.sort(Comparator.comparingInt(RingDevice::priority).thenComparing(Entity::id));
            var camera = entities.stream().filter(entity -> HomeAssistant.isCamera(entity.id())
                    && !entity.id().endsWith("_last_recording")).findFirst().orElse(null);
            var representative = camera == null ? entities.get(0) : camera;
            if (hidden.contains(representative.id())) return;
            entities.removeIf(entity -> hidden.contains(entity.id()));
            String label = names.getOrDefault(id, representative.attributes().optString("friendly_name", representative.id()));
            String battery = entities.stream()
                    .filter(entity -> entity.available() && entity.id().startsWith("sensor.")
                            && "battery".equals(entity.attributes().optString("device_class")))
                    .map(entity -> entity.state() + " %").findFirst().orElse("");
            var ring = new RingDevice(camera == null ? "" : camera.id(), camera != null && camera.available(),
                    latest(entities, "ding", "ring", "doorbell"), latest(entities, "motion"), battery,
                    entities.stream().filter(Entity::opensDoor).map(Entity::id).findFirst().orElse(""));
            String state = entities.stream().anyMatch(Entity::available) ? "idle" : "unavailable";
            cards.add(new HomeAssistant.Device(representative.id(), label, state, null, false, "", ring));
        });
        return List.copyOf(cards);
    }

    static boolean openButton(JSONObject entry) {
        return entry != null && entry.optString("entity_id").matches("button\\.[a-z0-9_]+")
                && "ring".equals(entry.optString("platform"))
                && "open_door".equals(entry.optString("translation_key"));
    }

    private static int priority(Entity entity) {
        if (HomeAssistant.isCamera(entity.id()) && !entity.id().endsWith("_last_recording")) return 0;
        if (entity.id().startsWith("event.")) return 1;
        if (entity.id().startsWith("button.")) return 2;
        if (entity.id().startsWith("sensor.")) return 3;
        return 4;
    }

    private static String latest(List<Entity> entities, String... acceptedTypes) {
        var types = Set.of(acceptedTypes);
        Instant latest = null;
        for (var entity : entities) {
            if (!entity.id().startsWith("event.")) continue;
            String type = entity.attributes().optString("event_type");
            if (!types.contains(type)) continue;
            try {
                var occurrence = Instant.parse(entity.state());
                if (latest == null || occurrence.isAfter(latest)) latest = occurrence;
            } catch (DateTimeParseException ignored) {
                // There may be no event recorded yet.
            }
        }
        return latest == null ? "" : latest.toString();
    }
}
