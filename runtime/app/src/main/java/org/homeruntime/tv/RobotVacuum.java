package org.homeruntime.tv;

import android.content.Context;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class RobotVacuum {
    enum Command {
        START("start", 8192, R.string.robot_start),
        PAUSE("pause", 4, R.string.robot_pause),
        DOCK("return_to_base", 16, R.string.robot_dock),
        STOP("stop", 8, R.string.robot_stop),
        LOCATE("locate", 512, R.string.robot_locate),
        FAN("set_fan_speed", 32, R.string.robot_fan);

        final String service;
        final int flag;
        final int label;

        Command(String service, int flag, int label) {
            this.service = service;
            this.flag = flag;
            this.label = label;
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
                case STOP -> "cleaning".equals(activity) || "paused".equals(activity) || "returning".equals(activity);
                case LOCATE, FAN -> true;
            };
        }
    }

    record Details(JSONObject state, java.util.List<JSONObject> linked) {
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

    static Details details(String id, JSONArray states, Map<String, String> owners) throws java.io.IOException {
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
        linked.sort(java.util.Comparator.comparing(RobotVacuum::label, String.CASE_INSENSITIVE_ORDER));
        return new Details(robot, java.util.List.copyOf(linked));
    }

    static String label(JSONObject entity) {
        String id = entity.optString("entity_id");
        var attributes = entity.optJSONObject("attributes");
        return attributes == null ? id : attributes.optString("friendly_name", id);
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
