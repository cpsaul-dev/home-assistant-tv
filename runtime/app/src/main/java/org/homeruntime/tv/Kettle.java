package org.homeruntime.tv;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

record Kettle(String deviceId, Map<Control, JSONObject> entities) {
    private static final String XIAOMI_PLATFORM = "mikettle_ble";

    private record Source(String device, String platform) {}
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

    enum Preset {
        PROBIOTICS(40, R.string.kettle_use_probiotics, R.drawable.ic_kettle_probiotics),
        MILK(50, R.string.kettle_use_milk, R.drawable.ic_kettle_milk),
        RICE(70, R.string.kettle_use_rice, R.drawable.ic_kettle_rice),
        TEA(80, R.string.kettle_use_tea, R.drawable.ic_kettle_tea),
        COFFEE(90, R.string.kettle_use_coffee, R.drawable.ic_kettle_coffee);

        final int degrees;
        final int label;
        final int icon;
        final String option;

        Preset(int degrees, int label, int icon) {
            this.degrees = degrees;
            this.label = label;
            this.icon = icon;
            option = "p" + degrees;
        }

        static Preset forOption(String option) {
            for (Preset preset : values()) if (preset.option.equals(option)) return preset;
            return null;
        }
    }

    enum HeatingPreset {
        POWDERED_MILK(40, R.string.kettle_use_powdered_milk, R.drawable.ic_kettle_milk),
        INFUSION(60, R.string.kettle_use_infusion, R.drawable.ic_kettle_tea),
        GREEN_TEA(75, R.string.kettle_use_green_tea, R.drawable.ic_kettle_green_tea),
        COFFEE(85, R.string.kettle_use_coffee, R.drawable.ic_kettle_coffee),
        BOIL(100, R.string.kettle_use_boil, R.drawable.ic_home_kettle);

        final int degrees;
        final int label;
        final int icon;

        HeatingPreset(int degrees, int label, int icon) {
            this.degrees = degrees;
            this.label = label;
            this.icon = icon;
        }

        boolean supported(JSONObject entity) {
            return entity != null && "°C".equals(attributes(entity).optString("unit_of_measurement"))
                    && validNumber(entity, degrees);
        }
    }

    static boolean candidate(JSONObject entry) {
        return entry != null && !entry.isNull("device_id") && entry.isNull("disabled_by")
                && controlFor(entry) != null;
    }

    private static Control controlFor(JSONObject entry) {
        String id = entry.optString("entity_id");
        String key = entry.optString("translation_key");
        String legacyId = XIAOMI_PLATFORM.equals(entry.optString("platform")) ? entry.optString("unique_id") : "";
        for (var control : Control.values()) {
            String expected = control.name().toLowerCase(java.util.Locale.ROOT);
            if (control.matches(id) && (expected.equals(key) || legacyId.endsWith("_" + expected))) return control;
        }
        return null;
    }

    static Map<String, Kettle> discover(JSONArray registry, JSONArray states) {
        var byId = new HashMap<String, JSONObject>();
        for (int i = 0; i < states.length(); i++) {
            var item = states.optJSONObject(i);
            if (item != null) byId.put(item.optString("entity_id"), item);
        }
        var groups = new LinkedHashMap<Source, Map<Control, JSONObject>>();
        for (int i = 0; i < registry.length(); i++) {
            var entry = registry.optJSONObject(i);
            if (!candidate(entry)) continue;
            var state = byId.get(entry.optString("entity_id"));
            if (state == null) continue;
            var source = new Source(entry.optString("device_id"), entry.optString("platform"));
            groups.computeIfAbsent(source, ignored -> new LinkedHashMap<>())
                    .put(controlFor(entry), state);
        }
        var byDevice = new LinkedHashMap<String, Map<Control, JSONObject>>();
        groups.forEach((source, controls) -> {
            boolean knownIntegration = XIAOMI_PLATFORM.equals(source.platform());
            boolean kettleCapabilities = controls.containsKey(Control.KEEP_WARM_TEMPERATURE)
                    && controls.containsKey(Control.KEEP_WARM_TIME_LIMIT);
            if (!controls.containsKey(Control.CURRENT_TEMPERATURE) || (!knownIntegration && !kettleCapabilities)) return;
            // Keep each device on a single integration, so its actions cannot mix across bridges.
            if (knownIntegration) byDevice.put(source.device(), controls);
            else byDevice.merge(source.device(), controls, (prior, next) -> prior);
        });
        var result = new LinkedHashMap<String, Kettle>();
        byDevice.forEach((deviceId, controls) -> {
            String id = controls.get(Control.CURRENT_TEMPERATURE).optString("entity_id");
            result.put(id, new Kettle(deviceId, Map.copyOf(controls)));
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

    static double[] numberSettings(Control control, JSONObject entity) {
        if (entity == null) return new double[0];
        var attributes = attributes(entity);
        if (control == Control.KEEP_WARM_TEMPERATURE && "°C".equals(attributes.optString("unit_of_measurement"))) {
            return Arrays.stream(HeatingPreset.values()).filter(preset -> preset.supported(entity))
                    .mapToDouble(preset -> preset.degrees).toArray();
        }
        double min = attributes.optDouble("min");
        double step = attributes.optDouble("step");
        double count = (attributes.optDouble("max") - min) / step;
        if (step <= 0 || !Double.isFinite(count) || count < 0 || count > 10_000) return new double[0];
        var values = new double[(int) Math.floor(count + 1e-8) + 1];
        Arrays.setAll(values, position -> min + position * step);
        return values;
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
