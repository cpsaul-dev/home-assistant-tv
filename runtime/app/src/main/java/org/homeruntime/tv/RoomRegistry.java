package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

record RoomRegistry(List<Area> areas, Map<String, Assignment> assignments, Set<String> hidden,
                    Map<String, String> deviceNames) {
    record Area(String id, String label, String icon) {}
    record Assignment(boolean device, String id, String area, String label) {}
    private record RegisteredDevice(String name, String area, boolean hidden) {}
    static final RoomRegistry EMPTY = new RoomRegistry(List.of(), Map.of(), Set.of(), Map.of());

    String areaOf(String entity) {
        var assignment = assignments.get(entity);
        return assignment == null ? "" : assignment.area();
    }

    String encode() {
        try {
            var storedAreas = new JSONArray();
            for (var area : areas) {
                storedAreas.put(new JSONObject().put("id", area.id()).put("label", area.label()).put("icon", area.icon()));
            }
            var storedLinks = new JSONObject();
            for (var entry : assignments.entrySet()) {
                var link = entry.getValue();
                storedLinks.put(entry.getKey(), new JSONObject().put("device", link.device())
                        .put("id", link.id()).put("area", link.area()).put("label", link.label()));
            }
            return new JSONObject().put("areas", storedAreas).put("assignments", storedLinks)
                    .put("hidden", new JSONArray(hidden)).put("device_names", new JSONObject(deviceNames)).toString();
        } catch (JSONException invalid) {
            return "";
        }
    }

    static RoomRegistry decode(String text) {
        if (text == null || text.isEmpty()) return EMPTY;
        try {
            var stored = new JSONObject(text);
            var rooms = new ArrayList<Area>();
            var storedAreas = stored.getJSONArray("areas");
            for (int i = 0; i < storedAreas.length(); i++) {
                var item = storedAreas.getJSONObject(i);
                rooms.add(new Area(item.getString("id"), item.getString("label"), item.getString("icon")));
            }
            var links = new HashMap<String, Assignment>();
            var storedLinks = stored.getJSONObject("assignments");
            var entities = storedLinks.keys();
            while (entities.hasNext()) {
                String entity = entities.next();
                var link = storedLinks.getJSONObject(entity);
                links.put(entity, new Assignment(link.getBoolean("device"), link.getString("id"),
                        link.getString("area"), link.getString("label")));
            }
            var hidden = new HashSet<String>();
            var storedHidden = stored.getJSONArray("hidden");
            for (int i = 0; i < storedHidden.length(); i++) hidden.add(storedHidden.getString(i));
            var names = new HashMap<String, String>();
            var storedNames = stored.getJSONObject("device_names");
            var devices = storedNames.keys();
            while (devices.hasNext()) {
                String id = devices.next();
                names.put(id, storedNames.getString(id));
            }
            return new RoomRegistry(List.copyOf(rooms), Map.copyOf(links), Set.copyOf(hidden), Map.copyOf(names));
        } catch (JSONException invalid) {
            return EMPTY;
        }
    }

    RoomRegistry withAdditionalHidden(Set<String> entities) {
        if (hidden.containsAll(entities)) return this;
        var merged = new HashSet<>(hidden);
        merged.addAll(entities);
        return new RoomRegistry(areas, assignments, Set.copyOf(merged), deviceNames);
    }

    static String value(JSONObject item, String key) {
        return item.isNull(key) ? "" : item.optString(key);
    }

    static RoomRegistry read(JSONArray entities, JSONArray devices, JSONArray areas) {
        var roomList = new ArrayList<Area>();
        for (int i = 0; i < areas.length(); i++) {
            var item = areas.optJSONObject(i);
            if (item != null && !value(item, "area_id").isBlank() && !value(item, "name").isBlank()) {
                roomList.add(new Area(value(item, "area_id"), value(item, "name"), value(item, "icon")));
            }
        }
        var registry = new HashMap<String, RegisteredDevice>();
        var names = new HashMap<String, String>();
        for (int i = 0; i < devices.length(); i++) {
            var item = devices.optJSONObject(i);
            if (item == null || value(item, "id").isBlank()) continue;
            String name = value(item, "name_by_user");
            if (name.isBlank()) name = value(item, "name");
            String id = value(item, "id");
            registry.put(id, new RegisteredDevice(name, value(item, "area_id"), !item.isNull("disabled_by")));
            if (!name.isBlank()) names.put(id, name);
        }
        var links = new HashMap<String, Assignment>();
        var hiddenEntities = new HashSet<String>();
        for (int i = 0; i < entities.length(); i++) {
            var item = entities.optJSONObject(i);
            if (item == null) continue;
            String id = value(item, "entity_id");
            if (!id.matches("[a-z0-9_]+\\.[a-z0-9_]+")) continue;
            String area = value(item, "area_id");
            String parent = value(item, "device_id");
            var device = registry.get(parent);
            if (!item.isNull("hidden_by") || !item.isNull("disabled_by") || (device != null && device.hidden())) {
                hiddenEntities.add(id);
            }
            if (area.isBlank() && device != null) {
                links.put(id, new Assignment(true, parent, device.area(), device.name()));
            } else {
                links.put(id, new Assignment(false, id, area, ""));
            }
        }
        return new RoomRegistry(List.copyOf(roomList), Map.copyOf(links), Set.copyOf(hiddenEntities), Map.copyOf(names));
    }
}
