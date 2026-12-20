package org.homeruntime.tv;

import android.content.Context;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class RobotVacuum {
    enum Command {
        START("start", 8192),
        RESUME("start", 8192),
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
            String activity = activityState(state, null);
            if (activity.isBlank() || "unavailable".equals(activity) || "unknown".equals(activity)) return false;
            return switch (this) {
                case RESUME -> "paused".equals(activity) && !washingPaused(state,null);
                case START -> !isCleaning(activity) && !"washing".equals(activity) && !"drying".equals(activity);
                case PAUSE -> isCleaning(activity) || "returning".equals(activity);
                case DOCK -> !List.of("docked", "charging", "charged").contains(activity) && !"returning".equals(activity)
                        && !"washing".equals(activity) && !"drying".equals(activity);
                case LOCATE, FAN -> true;
            };
        }
    }

    enum CleaningMode {
        SWEEP(R.string.robot_vacuum_only, R.drawable.ic_robot_broom),
        SWEEP_AND_MOP(R.string.robot_vacuum_and_mop, R.drawable.ic_robot_vacuum_mop),
        MOP(R.string.robot_mop_only, R.drawable.ic_robot_water),
        MOP_AFTER_SWEEP(R.string.robot_mop_after_vacuum, R.drawable.ic_robot_layers);

        final int label;
        final int icon;

        CleaningMode(int label, int icon) {
            this.label = label;
            this.icon = icon;
        }

        static CleaningMode from(String value) {
            return switch (statusKey(value)) {
                case "sweeping", "vacuum", "vacuum_only" -> SWEEP;
                case "sweeping_and_mopping", "vacuum_and_mop" -> SWEEP_AND_MOP;
                case "mopping", "mop", "mop_only" -> MOP;
                case "mopping_after_sweeping", "mop_after_vacuum" -> MOP_AFTER_SWEEP;
                default -> null;
            };
        }
    }

    private static String statusKey(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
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
        JSONObject modeSetting() {
            return settings.get("cleaning_mode");
        }

        CleaningMode activeMode() {
            var setting = modeSetting();
            var active = setting == null ? null : CleaningMode.from(setting.optString("state"));
            return active == null ? CleaningMode.from(attributes().optString("cleaning_mode")) : active;
        }

        String modeOption(CleaningMode mode) {
            var setting = modeSetting();
            if (setting == null || !setting.optString("entity_id").startsWith("select.")) return "";
            var availability = statusKey(setting.optString("state"));
            if ("unavailable".equals(availability) || "unknown".equals(availability) || availability.isEmpty()) return "";
            var options = Kettle.attributes(setting).optJSONArray("options");
            if (options != null) for (int i = 0; i < options.length(); i++) {
                String option = options.optString(i);
                if (CleaningMode.from(option) == mode) return option;
            }
            return "";
        }

        String filterLife() {
            for (String key : List.of("filter_left", "filter_life")) {
                var sensor = settings.get(key);
                String value = percent(sensor == null ? attributes().optDouble(key) : sensor.optDouble("state"));
                if (!value.isEmpty()) return value;
            }
            return "";
        }

        JSONObject waterSetting() {
            if (!dreame) return null;
            for (String key : List.of("wetness_level", "mop_pad_humidity", "water_volume")) {
                var entity = settings.get(key);
                if (entity != null && Kettle.available(entity) && !waterStops(entity).isEmpty()) return entity;
            }
            return null;
        }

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

        /** Traffic light for a tank: 0 fine, 1 soon, 2 now, -1 unknown or switched off. */
        int tankLevel(Tank tank) {
            var entity = settings.get(tank.key);
            if (entity == null && !attributes().has(tank.key)) return -1;
            String value = entity == null ? attributes().optString(tank.key) : entity.optString("state");
            return switch (statusKey(value)) {
                case "ok", "normal", "installed", "sufficient" -> 0;
                case "low", "low_detergent", "low_water", "water_shortage" -> 1;
                case "empty", "full", "not_installed_or_full", "not_installed_or_empty", "not_installed" -> 2;
                default -> {
                    // Numeric levels: the waste tank is bad when high, the others when low.
                    double level = entity == null ? attributes().optDouble(tank.key) : entity.optDouble("state");
                    if (!Double.isFinite(level)) yield -1;
                    double fill = tank == Tank.WASTE ? 100 - level : level;
                    yield fill < 10 ? 2 : fill < 25 ? 1 : 0;
                }
            };
        }

        /** Cleaning progress the integration reports, as {percent, square metres, minutes}; -1 when unknown. */
        double[] progress() {
            var attributes = attributes();
            return new double[]{
                    reported(attributes, "cleaning_progress"),
                    reported(attributes, "cleaned_area"),
                    reported(attributes, "cleaning_time")};
        }

        private double reported(JSONObject attributes, String key) {
            var sensor = settings.get(key);
            double value = sensor != null ? sensor.optDouble("state") : attributes.optDouble(key);
            return Double.isFinite(value) && value >= 0 ? value : -1;
        }

        String tank(Context context, Tank tank, boolean compact) {
            var entity = settings.get(tank.key);
            if (entity == null && !attributes().has(tank.key)) return "—";
            String value = entity == null ? attributes().optString(tank.key) : entity.optString("state");
            return switch (statusKey(value)) {
                case "", "unknown", "unavailable", "not_available" -> "—";
                case "empty" -> context.getString(R.string.robot_tank_empty);
                case "full" -> context.getString(R.string.robot_tank_full);
                case "ok", "normal", "installed", "sufficient" -> "OK";
                case "low", "low_detergent", "low_water", "water_shortage" -> context.getString(R.string.robot_tank_low);
                case "not_installed_or_full" -> context.getString(compact ? R.string.robot_tank_check : R.string.robot_tank_missing_or_full);
                case "not_installed_or_empty" -> context.getString(compact ? R.string.robot_tank_check : R.string.robot_tank_missing_or_empty);
                case "not_installed" -> context.getString(R.string.robot_tank_missing);
                case "disabled", "off" -> context.getString(R.string.robot_tank_disabled);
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
            if ("cleaning_mode".equals(key) && (!entity.startsWith("select.")
                    || entity.contains("_room_") || entry.optString("unique_id").contains("_room_"))) continue;
            if (Set.of("wetness_level", "mop_pad_humidity", "water_volume").contains(key)
                    && (entity.contains("_room_") || entry.optString("unique_id").contains("_room_"))) continue;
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

    static String activityState(JSONObject vacuum, JSONObject station) {
        String state = statusKey(vacuum.optString("state"));
        if (state.isBlank() || "unavailable".equals(state) || "unknown".equals(state)
                || "error".equals(state)) return state;
        var attributes = Kettle.attributes(vacuum);
        String base = station != null && Kettle.available(station) ? statusKey(station.optString("state")) : "";
        String reported = statusKey(attributes.optString("vacuum_state"));
        // A detailed activity takes precedence over dock flags that can lag a task transition.
        String active = switch (reported) {
            case "error", "sweeping", "mopping", "sweeping_and_mopping", "paused" -> reported;
            case "returning", "returning_to_wash", "returning_to_drain",
                    "returning_auto_empty", "returning_install_mop", "returning_remove_mop" -> "returning";
            case "cleaning", "spot_cleaning", "second_cleaning", "extra_cleaning",
                    "initial_deep_cleaning", "clean_summon" -> "cleaning";
            default -> "";
        };
        if (!active.isEmpty()) return active;
        if ("drying".equals(reported) || attributes.optBoolean("drying")
                || List.of("drying", "2").contains(base)) return "drying";
        if (washingPaused(vacuum,station)) return "paused";
        if ("washing".equals(reported) || attributes.optBoolean("washing")
                || List.of("washing", "1").contains(base)) return "washing";
        if (attributes.optBoolean("returning_to_wash") || attributes.optBoolean("returning")
                || List.of("returning", "returning_to_wash", "returning_to_drain",
                        "returning_for_dry_mop", "3", "6", "7").contains(base)) return "returning";
        if (isCleaning(state) || "paused".equals(state) || "returning".equals(state)) return state;
        if ("charging_completed".equals(reported)) return "charged";
        if ("charging".equals(reported) || attributes.optBoolean("charging")) return "charging";
        if ("docked".equals(state) || attributes.optBoolean("docked")) return "docked";
        return state;
    }

    static boolean washingPaused(JSONObject vacuum, JSONObject station) {
        var attributes = Kettle.attributes(vacuum);
        return "washing_paused".equals(statusKey(attributes.optString("vacuum_state")))
                || attributes.optBoolean("washing_paused")
                || station != null && Kettle.available(station)
                && List.of("paused","4").contains(statusKey(station.optString("state")));
    }

    static boolean isCleaning(String activity) {
        return switch (activity) {
            case "cleaning", "sweeping", "mopping", "sweeping_and_mopping" -> true;
            default -> false;
        };
    }

    static int stateLabel(String state) {
        return switch (state) {
            case "docked" -> R.string.robot_docked;
            case "charging" -> R.string.robot_charging;
            case "charged" -> R.string.robot_charged;
            case "cleaning" -> R.string.robot_cleaning;
            case "sweeping" -> R.string.robot_sweeping;
            case "mopping" -> R.string.robot_mopping;
            case "sweeping_and_mopping" -> R.string.robot_sweeping_and_mopping;
            case "drying" -> R.string.robot_drying_mops;
            case "washing" -> R.string.robot_washing_mops;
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

    static List<String> waterStops(JSONObject entity) {
        if (entity == null) return List.of();
        String id = entity.optString("entity_id");
        var attrs = Kettle.attributes(entity);
        var result = new ArrayList<String>();
        if (id.startsWith("select.")) {
            var options = attrs.optJSONArray("options");
            if (options != null) for (int i = 0; i < options.length(); i++) {
                String option = options.optString(i);
                if (!option.isBlank()) result.add(option);
            }
        } else if (id.startsWith("number.")) {
            double min = attrs.optDouble("min");
            double max = attrs.optDouble("max");
            double step = attrs.optDouble("step");
            double count = (max - min) / step;
            if (step > 0 && Double.isFinite(count) && count >= 0 && count <= 200) {
                for (int i = 0; i <= (int) Math.floor(count + 1e-8); i++) {
                    result.add(java.math.BigDecimal.valueOf(min).add(java.math.BigDecimal.valueOf(step)
                            .multiply(java.math.BigDecimal.valueOf(i))).stripTrailingZeros().toPlainString());
                }
            }
        }
        return result;
    }

    static int waterPosition(JSONObject setting, List<String> stops) {
        String state = setting.optString("state");
        if (!setting.optString("entity_id").startsWith("number.")) return stops.indexOf(state);
        double value = setting.optDouble("state");
        for (int i = 0; i < stops.size(); i++) {
            if (Math.abs(value - Double.parseDouble(stops.get(i))) < 1e-8) return i;
        }
        return -1;
    }

    /** Traffic light for a percentage: 0 fine, 1 soon, 2 now, -1 unknown. */
    static int percentLevel(String value, int soon, int now) {
        try {
            double number = Double.parseDouble(value.replace("%", "").replace("\u00a0", "").trim());
            return number < now ? 2 : number < soon ? 1 : 0;
        } catch (NumberFormatException unknown) {
            return -1;
        }
    }

    private static String percent(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 100 ? Math.round(value) + " %" : "";
    }

    private RobotVacuum() {}
}
