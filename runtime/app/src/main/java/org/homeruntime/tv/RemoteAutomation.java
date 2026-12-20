package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A remote's buttons mapped to light actions, kept as one Home Assistant automation.
 * Hogar stores its own description in {@code variables.hogar_remote} so the automation can be edited again.
 */
final class RemoteAutomation {
    static final String MARKER = "hogar_remote";

    enum Press { PRESS, DOUBLE, HOLD }

    enum Action { ON, OFF, UP, DOWN, MAX, MIN, GRADUAL_UP, GRADUAL_DOWN }

    record Button(String entity, String label, List<String> types) {}

    record Step(Action action, int percent) {}

    private static final List<String> NATIVE_SINGLE = List.of("multi_press_1");
    private static final List<String> NATIVE_DOUBLE = List.of("multi_press_2", "double_press", "double");
    private static final List<String> SINGLE = List.of("short_release", "press_end", "short_press", "single_press",
            "single", "press", "pressed", "initial_press", "press_start");
    private static final List<String> HOLD_START = List.of("long_press", "long_press_start", "hold", "hold_start");
    private static final List<String> HOLD_END = List.of("long_release", "long_press_end", "hold_release",
            "hold_end", "release");
    /** Time to wait for a second press when the remote cannot report double presses itself. */
    static final String DOUBLE_WINDOW = "00:00:00.500";

    String device = "";
    String name = "";
    String area = "";
    List<String> lights = new ArrayList<>();
    boolean onlyOn = true;
    final List<Button> buttons = new ArrayList<>();
    final Map<String, Step> steps = new LinkedHashMap<>();

    static String key(String entity, Press press) {
        return entity + "|" + press.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Presses this button can report, double press included because Hogar can time it. */
    static List<Press> presses(Button button) {
        var found = new ArrayList<Press>();
        if (single(button.types()) != null) {
            found.add(Press.PRESS);
            found.add(Press.DOUBLE);
        }
        if (first(button.types(), HOLD_START) != null) found.add(Press.HOLD);
        return found;
    }

    static boolean gradual(Action action) {
        return action == Action.GRADUAL_UP || action == Action.GRADUAL_DOWN;
    }

    static boolean usesBrightness(Action action) {
        return action != Action.ON && action != Action.OFF;
    }

    static boolean isRemote(JSONObject config) {
        var variables = config.optJSONObject("variables");
        return variables != null && variables.optJSONObject(MARKER) != null;
    }

    static RemoteAutomation read(JSONObject config) {
        var result = new RemoteAutomation();
        var variables = config.optJSONObject("variables");
        var stored = variables == null ? null : variables.optJSONObject(MARKER);
        if (stored == null) return result;
        result.device = stored.optString("device");
        result.name = stored.optString("name");
        result.area = stored.optString("area");
        result.onlyOn = stored.optBoolean("only_on", true);
        var lights = stored.optJSONArray("lights");
        if (lights != null) for (int i = 0; i < lights.length(); i++) result.lights.add(lights.optString(i));
        var buttons = stored.optJSONArray("buttons");
        if (buttons != null) for (int i = 0; i < buttons.length(); i++) {
            var item = buttons.optJSONObject(i);
            if (item == null || !item.optString("entity").matches("event\\.[a-z0-9_]+")) continue;
            var types = new ArrayList<String>();
            var listed = item.optJSONArray("types");
            if (listed != null) for (int j = 0; j < listed.length(); j++) types.add(listed.optString(j));
            result.buttons.add(new Button(item.optString("entity"), item.optString("label"), List.copyOf(types)));
        }
        var steps = stored.optJSONObject("steps");
        if (steps != null) {
            var keys = steps.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                var step = steps.optJSONObject(key);
                if (step == null) continue;
                try {
                    result.steps.put(key, new Step(Action.valueOf(step.optString("do")), step.optInt("percent", 10)));
                } catch (IllegalArgumentException unknown) {
                    // Skip actions written by a newer Hogar.
                }
            }
        }
        return result;
    }

    JSONObject describe() throws JSONException {
        var buttonList = new JSONArray();
        for (var button : buttons) {
            buttonList.put(new JSONObject().put("entity", button.entity()).put("label", button.label())
                    .put("types", new JSONArray(button.types())));
        }
        var stepList = new JSONObject();
        for (var entry : steps.entrySet()) {
            stepList.put(entry.getKey(), new JSONObject().put("do", entry.getValue().action().name())
                    .put("percent", entry.getValue().percent()));
        }
        return new JSONObject().put("device", device).put("name", name).put("area", area)
                .put("lights", new JSONArray(lights)).put("only_on", onlyOn)
                .put("buttons", buttonList).put("steps", stepList);
    }

    boolean hasTarget() {
        return !area.isBlank() || !lights.isEmpty();
    }

    /** Writes triggers, actions and Hogar's description into {@code config}, keeping its other keys. */
    JSONObject applyTo(JSONObject config) throws JSONException {
        if (!hasTarget() || steps.isEmpty()) throw new IllegalStateException("Nothing to do");
        var result = new JSONObject(config.toString());
        result.remove("trigger");
        result.remove("action");
        result.remove("id");
        var triggers = new JSONArray();
        var choices = new JSONArray();
        for (var button : buttons) {
            boolean used = false;
            for (Press press : Press.values()) used |= steps.containsKey(key(button.entity(), press));
            if (!used) continue;
            triggers.put(new JSONObject().put("trigger", "state").put("entity_id", button.entity())
                    .put("id", button.entity()).put("not_from", new JSONArray(List.of("unavailable")))
                    .put("not_to", new JSONArray(List.of("unavailable", "unknown"))));
            addChoices(choices, button);
        }
        var variables = result.optJSONObject("variables");
        variables = variables == null ? new JSONObject() : new JSONObject(variables.toString());
        variables.put(MARKER, describe());
        result.put("variables", variables);
        result.put("triggers", triggers);
        result.put("actions", new JSONArray().put(new JSONObject().put("choose", choices)));
        result.put("mode", "single");
        result.put("max_exceeded", "silent");
        return result;
    }

    private void addChoices(JSONArray choices, Button button) throws JSONException {
        String entity = button.entity();
        Step single = steps.get(key(entity, Press.PRESS));
        Step twice = steps.get(key(entity, Press.DOUBLE));
        Step hold = steps.get(key(entity, Press.HOLD));
        String nativeDouble = first(button.types(), NATIVE_DOUBLE);
        String press = single(button.types());
        if (press != null && (single != null || twice != null)) {
            if (twice == null || nativeDouble != null) {
                if (single != null) choices.put(option(entity, List.of(press), sequence(single, button)));
                if (twice != null) choices.put(option(entity, List.of(nativeDouble), sequence(twice, button)));
            } else {
                var wait = new JSONObject().put("wait_for_trigger", new JSONArray().put(new JSONObject()
                                .put("trigger", "state").put("entity_id", entity)
                                .put("not_to", new JSONArray(List.of("unavailable", "unknown")))))
                        .put("timeout", DOUBLE_WINDOW).put("continue_on_timeout", true);
                var branch = new JSONObject().put("if", new JSONArray().put(template(
                                "{{ wait.trigger is not none and wait.trigger.to_state.attributes.event_type == "
                                        + quote(press) + " }}")))
                        .put("then", sequence(twice, button));
                if (single != null) branch.put("else", sequence(single, button));
                choices.put(option(entity, List.of(press), new JSONArray().put(wait).put(branch)));
            }
        }
        String holdStart = first(button.types(), HOLD_START);
        if (hold != null && holdStart != null) choices.put(option(entity, List.of(holdStart), sequence(hold, button)));
    }

    private JSONObject option(String entity, List<String> types, JSONArray sequence) throws JSONException {
        var conditions = new JSONArray()
                .put(new JSONObject().put("condition", "trigger").put("id", entity))
                .put(template("{{ trigger.to_state.attributes.event_type in " + list(types) + " }}"));
        return new JSONObject().put("conditions", conditions).put("sequence", sequence);
    }

    private JSONArray sequence(Step step, Button button) throws JSONException {
        var result = new JSONArray();
        if (!usesBrightness(step.action())) {
            var target = area.isBlank() ? new JSONObject().put("entity_id", new JSONArray(lights))
                    : new JSONObject().put("area_id", area);
            return result.put(new JSONObject().put("action", step.action() == Action.ON ? "light.turn_on" : "light.turn_off")
                    .put("target", target));
        }
        result.put(new JSONObject().put("variables", new JSONObject().put("lights", lightsTemplate())));
        result.put(template("{{ lights | count > 0 }}"));
        var data = new JSONObject();
        int percent = Math.max(1, Math.min(100, step.percent()));
        switch (step.action()) {
            case UP, GRADUAL_UP -> data.put("brightness_step_pct", percent);
            case DOWN, GRADUAL_DOWN -> data.put("brightness_step_pct", -percent);
            case MAX -> data.put("brightness_pct", 100);
            case MIN -> data.put("brightness_pct", 1);
            default -> { }
        }
        if (gradual(step.action())) data.put("transition", 0.4);
        var call = new JSONObject().put("action", "light.turn_on")
                .put("target", new JSONObject().put("entity_id", "{{ lights }}")).put("data", data);
        if (!gradual(step.action())) return result.put(call);
        var ends = HOLD_END.stream().filter(button.types()::contains).collect(java.util.stream.Collectors.toList());
        String stop = ends.isEmpty() ? "repeat.index >= 10"
                : "state_attr(" + quote(button.entity()) + ", 'event_type') in " + list(ends) + " or repeat.index >= 25";
        return result.put(new JSONObject().put("repeat", new JSONObject()
                .put("sequence", new JSONArray().put(call).put(new JSONObject().put("delay", "00:00:00.400")))
                .put("until", new JSONArray().put(template("{{ " + stop + " }}")))));
    }

    private String lightsTemplate() {
        String source = area.isBlank() ? list(lights)
                : "area_entities(" + quote(area) + ") | select('match', 'light\\\\.')";
        return "{{ " + source + (onlyOn ? " | select('is_state', 'on')" : "") + " | list }}";
    }

    private static JSONObject template(String value) throws JSONException {
        return new JSONObject().put("condition", "template").put("value_template", value);
    }

    private static String single(List<String> types) {
        if (first(types, NATIVE_DOUBLE) != null && types.contains("multi_press_1")) return "multi_press_1";
        String found = first(types, SINGLE);
        return found != null ? found : first(types, NATIVE_SINGLE);
    }

    private static String first(List<String> types, List<String> candidates) {
        for (String candidate : candidates) if (types.contains(candidate)) return candidate;
        return null;
    }

    private static String quote(String value) {
        return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private static String list(List<String> values) {
        var quoted = new ArrayList<String>();
        for (String value : values) quoted.add(quote(value));
        return "[" + String.join(", ", quoted) + "]";
    }
}
