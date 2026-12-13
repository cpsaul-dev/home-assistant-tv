package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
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
