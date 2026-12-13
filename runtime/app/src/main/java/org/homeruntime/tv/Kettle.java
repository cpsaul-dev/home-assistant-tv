package org.homeruntime.tv;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

record Kettle(String deviceId, Map<Control, JSONObject> entities) {
    enum Control {
        CURRENT_TEMPERATURE("sensor", R.string.kettle_current_temperature),
        TARGET_TEMPERATURE("sensor", R.string.kettle_target_temperature),
        ACTION("sensor", R.string.kettle_action),
        MODE("sensor", R.string.kettle_mode),
        KEEP_WARM_ELAPSED("sensor", R.string.kettle_keep_warm_elapsed),
        KEEP_WARM_TEMPERATURE("number", R.string.kettle_keep_warm_temperature),
        KEEP_WARM_TIME_LIMIT("number", R.string.kettle_keep_warm_time_limit),
        KEEP_WARM_TYPE("select", R.string.kettle_keep_warm_type),
        PRESET("select", R.string.kettle_preset),
        TURN_OFF_AFTER_BOIL("switch", R.string.kettle_turn_off_after_boil),
        REFRESH("button", R.string.kettle_refresh),
        BLE_PAUSE("switch", R.string.kettle_ble_pause),
        DUMP_CHARACTERISTICS("button", R.string.kettle_diagnostics);

        final String domain;
        final int label;

        Control(String domain, int label) {
            this.domain = domain;
            this.label = label;
        }

        boolean matches(String id) {
            return id.matches(domain + "\\.[a-z0-9_]+");
        }
    }

    static Map<String, Kettle> discover(JSONArray registry, JSONArray states) {
        var byId = new HashMap<String, JSONObject>();
        for (int i = 0; i < states.length(); i++) {
            var item = states.optJSONObject(i);
            if (item != null) byId.put(item.optString("entity_id"), item);
        }
        var groups = new LinkedHashMap<String, Map<Control, JSONObject>>();
        for (int i = 0; i < registry.length(); i++) {
            var entry = registry.optJSONObject(i);
            if (entry == null || !"mikettle_ble".equals(entry.optString("platform"))
                    || !entry.isNull("disabled_by") || entry.isNull("device_id")) continue;
            String id = entry.optString("entity_id");
            var state = byId.get(id);
            if (state == null) continue;
            String key = entry.optString("translation_key");
            for (var control : Control.values()) {
                String expected = control.name().toLowerCase(java.util.Locale.ROOT);
                if (control.matches(id) && (expected.equals(key)
                        || entry.optString("unique_id").endsWith("_" + expected))) {
                    groups.computeIfAbsent(entry.optString("device_id"), ignored -> new LinkedHashMap<>())
                            .put(control, state);
                    break;
                }
            }
        }
        var result = new LinkedHashMap<String, Kettle>();
        groups.forEach((deviceId, controls) -> {
            var temperature = controls.get(Control.CURRENT_TEMPERATURE);
            if (temperature != null) {
                result.put(temperature.optString("entity_id"), new Kettle(deviceId, Map.copyOf(controls)));
            }
        });
        return result;
    }

    // Compare the values presented on the dashboard, independent of JSON object identity.
    @Override public boolean equals(Object other) {
        return other instanceof Kettle kettle && deviceId.equals(kettle.deviceId)
                && dashboardUnit().equals(kettle.dashboardUnit());
    }

    @Override public int hashCode() {
        return java.util.Objects.hash(deviceId, dashboardUnit());
    }

    private String dashboardUnit() {
        return attributes(entities.get(Control.CURRENT_TEMPERATURE)).optString("unit_of_measurement");
    }

    static boolean available(JSONObject entity) {
        String state = entity.optString("state");
        return !state.isBlank() && !"unavailable".equals(state) && !"unknown".equals(state);
    }

    static JSONObject attributes(JSONObject entity) {
        var attributes = entity.optJSONObject("attributes");
        return attributes == null ? new JSONObject() : attributes;
    }

    static boolean validOption(JSONObject entity, String value) {
        var options = attributes(entity).optJSONArray("options");
        if (options == null) return false;
        for (int i = 0; i < options.length(); i++) {
            if (value.equals(options.optString(i))) return true;
        }
        return false;
    }

    static boolean validNumber(JSONObject entity, double value) {
        var attributes = attributes(entity);
        double min = attributes.optDouble("min");
        double max = attributes.optDouble("max");
        double step = attributes.optDouble("step");
        double steps = (value - min) / step;
        return Double.isFinite(value) && Double.isFinite(steps) && step > 0
                && value >= min - 1e-8 && value <= max + 1e-8 && Math.abs(steps - Math.rint(steps)) < 1e-8;
    }
}
