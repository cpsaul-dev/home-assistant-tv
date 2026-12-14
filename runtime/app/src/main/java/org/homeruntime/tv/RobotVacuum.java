package org.homeruntime.tv;

import android.content.Context;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class RobotVacuum {
    enum Command {
        START("start", 8192),
        PAUSE("pause", 4),
        DOCK("return_to_base", 16),
        LOCATE("locate", 512),
        FAN("set_fan_speed", 32);

        final String service;
        final int flag;

        Command(String service, int flag) {
            this.service = service;
            this.flag = flag;
        }

        boolean supported(JSONObject state) {
            return (state.optJSONObject("attributes") != null
                    && (state.optJSONObject("attributes").optInt("supported_features") & flag) != 0);
        }

        boolean available(JSONObject state) {
            String activity = state.optString("state");
            if (activity.isBlank() || "unavailable".equals(activity) || "unknown".equals(activity)) return false;
            return switch (this) {
                case START -> !"cleaning".equals(activity);
                case PAUSE -> "cleaning".equals(activity) || "returning".equals(activity);
                case DOCK -> !"docked".equals(activity) && !"returning".equals(activity);
                case LOCATE, FAN -> true;
            };
        }
    }

    enum Scope { ALL, ROOMS, ZONES }

    record Cleaning(Scope scope, String map, List<Integer> targets, int passes) {}

    record Zone(String name, List<List<Integer>> rectangles) {}

    enum Tank {
        WATER("clean_water_tank_status", R.string.robot_tank_water),
        SOAP("detergent_status", R.string.robot_tank_soap),
        WASTE("dirty_water_tank_status", R.string.robot_tank_waste);

        final String key;
        final int label;

        Tank(String key, int label) {
            this.key = key;
            this.label = label;
        }
    }

    record Details(JSONObject state, List<JSONObject> linked, boolean dreame, Map<String, JSONObject> settings) {
        String battery() {
            for (var item : linked) {
                var attributes = item.optJSONObject("attributes");
                if (attributes != null && "battery".equals(attributes.optString("device_class"))
                        && item.optString("entity_id").startsWith("sensor.")) {
                    String value = percent(item.optDouble("state"));
                    if (!value.isEmpty()) return value;
                }
            }
            var attributes = state.optJSONObject("attributes");
            return attributes == null ? "" : percent(attributes.optDouble("battery_level"));
        }

        JSONObject attributes() {
            return state.optJSONObject("attributes") == null ? new JSONObject() : state.optJSONObject("attributes");
        }

        String mapKey() {
            var attributes = attributes();
            return attributes.optInt("selected_map_id", -1) + ":" + attributes.optString("selected_map");
        }

        Map<Integer, String> rooms() {
            var result = new LinkedHashMap<Integer, String>();
            var attributes = attributes();
            var maps = attributes.optJSONObject("rooms");
            var rooms = maps == null ? null : maps.optJSONArray(attributes.optString("selected_map"));
            if (dreame && rooms != null) for (int i = 0; i < rooms.length(); i++) {
                var room = rooms.optJSONObject(i);
                if (room != null && room.optInt("id") > 0 && !room.optString("name").isBlank()) {
                    result.put(room.optInt("id"), room.optString("name"));
                }
            }
            return result;
        }

        Map<Integer, Zone> zones() {
            var result = new LinkedHashMap<Integer, Zone>();
            var attrs = attributes();
            int mapId = attrs.optInt("selected_map_id", -1);
            var shortcuts = attrs.optJSONObject("shortcuts");
            if (!dreame || mapId < 0 || shortcuts == null) return result;
            var keys = shortcuts.keys();
            while (keys.hasNext()) {
                var shortcut = shortcuts.optJSONObject(keys.next());
                if (shortcut == null || shortcut.optInt("map_id", -1) != mapId
                        || shortcut.optInt("id", -1) < 0 || shortcut.optString("name").isBlank()) continue;
                var rectangles = zoneRectangles(shortcut.optJSONArray("tasks"));
                if (!rectangles.isEmpty()) result.put(shortcut.optInt("id"),
                        new Zone(shortcut.optString("name"), rectangles));
            }
            return result;
        }

        boolean repeatSupported(Scope scope) {
            if (scope == Scope.ZONES) return !zones().isEmpty();
            var attributes = attributes();
            var order = attributes.optJSONArray("cleaning_sequence");
            return !rooms().isEmpty() && !attributes.optBoolean("customized_cleaning")
                    && (order == null || order.length() == 0);
        }

        String tank(Context context, Tank tank) {
            var entity = settings.get(tank.key);
            if (entity == null && !attributes().has(tank.key)) return "—";
            String value = entity == null ? attributes().optString(tank.key) : entity.optString("state");
            return switch (value) {
                case "", "unknown", "unavailable" -> "—";
                case "empty" -> context.getString(R.string.robot_tank_empty);
                case "full" -> context.getString(R.string.robot_tank_full);
                case "ok", "normal", "installed" -> "OK";
                default -> (entity == null ? value : reading(context, entity)).replace(" %", "\u00a0%");
            };
        }
    }

    private static List<List<Integer>> zoneRectangles(JSONArray tasks) {
        var result = new ArrayList<List<Integer>>();
        if (tasks == null) return result;
        for (int i = 0; i < tasks.length(); i++) {
            var step = tasks.optJSONArray(i);
            if (step == null) return List.of();
            for (int j = 0; j < step.length(); j++) {
                var task = step.optJSONObject(j);
                if (task == null || task.optInt("task_type", -1) != 2) return List.of();
                var coords = task.optJSONArray("coords");
                if (coords == null || coords.length() != 4) return List.of();
                var rectangle = new ArrayList<Integer>();
                for (int k = 0; k < coords.length(); k++) {
                    if (!(coords.opt(k) instanceof Number coordinate)
                            || coordinate.doubleValue() != coordinate.intValue()) return List.of();
                    rectangle.add(coordinate.intValue());
                }
                if (rectangle.get(0) >= rectangle.get(2) || rectangle.get(1) >= rectangle.get(3)) return List.of();
                result.add(List.copyOf(rectangle));
            }
        }
        return List.copyOf(result);
    }

    static boolean supports(String id) {
        return id != null && id.matches("vacuum\\.[a-z0-9_]+");
    }

    // Only the entity registry can establish ownership. Never guess based on a name or prefix.
    static Map<String, String> owners(JSONArray registry, JSONArray states, Set<String> hidden) {
        var devices = new HashMap<String, String>();
        for (int i = 0; i < registry.length(); i++) {
            var entry = registry.optJSONObject(i);
            if (entry == null) continue;
            String parent = RoomRegistry.value(entry, "device_id");
            if (!parent.isBlank()) devices.put(entry.optString("entity_id"), parent);
        }
        var robots = new HashMap<String, String>();
        for (int i = 0; i < states.length(); i++) {
            var state = states.optJSONObject(i);
            if (state == null) continue;
            String id = state.optString("entity_id");
            String device = devices.get(id);
            if (device != null && supports(id) && !hidden.contains(id)) robots.putIfAbsent(device, id);
        }
        var owners = new HashMap<String, String>();
        devices.forEach((entity, parent) -> {
            String robot = robots.get(parent);
            if (robot != null && !supports(entity) && !hidden.contains(entity)) owners.put(entity, robot);
        });
        return owners;
    }

    static Details details(String id, JSONArray states, Map<String, String> owners, JSONArray registry)
            throws java.io.IOException {
        JSONObject robot = null;
        var linked = new ArrayList<JSONObject>();
        for (int i = 0; i < states.length(); i++) {
            var state = states.optJSONObject(i);
            if (state == null) continue;
            String entity = state.optString("entity_id");
            if (id.equals(entity)) robot = state;
            else if (id.equals(owners.get(entity))) linked.add(state);
        }
        if (robot == null) throw new java.io.IOException("Robot unavailable");
        boolean dreame = false;
        var keys = new HashMap<String, String>();
        for (int i = 0; i < registry.length(); i++) {
            var entry = registry.optJSONObject(i);
            if (entry == null) continue;
            String entity = entry.optString("entity_id");
            if (id.equals(entity)) dreame = "dreame_vacuum".equals(entry.optString("platform"));
            if (!id.equals(owners.get(entity))) continue;
            String key = entry.optString("translation_key");
            if ("cleaning_mode".equals(key) && entry.optString("unique_id").contains("_room_")) continue;
            keys.put(entity, key);
        }
        var settings = new HashMap<String, JSONObject>();
        var ambiguous = new java.util.HashSet<String>();
        for (var item : linked) {
            String key = keys.getOrDefault(item.optString("entity_id"), "");
            if (!key.isBlank() && settings.putIfAbsent(key, item) != null) ambiguous.add(key);
        }
        ambiguous.forEach(settings::remove);
        return new Details(robot, List.copyOf(linked), dreame, Map.copyOf(settings));
    }

    static String reading(Context context, JSONObject entity) {
        String state = entity.optString("state");
        if (state.isBlank() || "unknown".equals(state) || "unavailable".equals(state)) {
            return context.getString(R.string.home_tile_unavailable);
        }
        if (Set.of("on", "off", "open", "closed").contains(state)) {
            return context.getString(HomeActivity.deviceState(state));
        }
        var attributes = entity.optJSONObject("attributes");
        String unit = attributes == null ? "" : attributes.optString("unit_of_measurement");
        return unit.isBlank() ? state : state + " " + unit;
    }

    static int stateLabel(String state) {
        return switch (state) {
            case "docked" -> R.string.robot_docked;
            case "cleaning" -> R.string.robot_cleaning;
            case "paused" -> R.string.robot_paused;
            case "returning" -> R.string.robot_returning;
            case "error" -> R.string.robot_error;
            case "idle", "standby" -> R.string.home_device_idle;
            default -> R.string.home_tile_unavailable;
        };
    }

    static java.util.List<String> fanSpeeds(JSONObject state) {
        var attributes = state.optJSONObject("attributes");
        var values = attributes == null ? null : attributes.optJSONArray("fan_speed_list");
        var result = new ArrayList<String>();
        if (values != null) for (int i = 0; i < values.length(); i++) {
            String speed = values.optString(i);
            if (!speed.isBlank()) result.add(speed);
        }
        return result;
    }

    private static String percent(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 100 ? Math.round(value) + " %" : "";
    }

    private RobotVacuum() {}
}
