package org.homeruntime.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.TreeSet;

/**
 * The ready-made «Al salir de casa» automation. Home Assistant keeps and runs it; its own variables hold
 * the choices made in Hogar, so the form can be opened again from any device.
 */
final class LeavingHome {
    static final String ID = "hogar_al_salir";
    private static final String OPTIONS = "al_salir";
    private static final int ANSWER_MINUTES = 30;

    boolean lights = true;
    boolean doors = true;
    boolean onlyWhenEmpty = true;
    final TreeSet<String> outlets = new TreeSet<>();
    /** Keys of the objects of {@link NovaLocate}, and their names. */
    final TreeSet<String> locators = new TreeSet<>();
    final java.util.HashMap<String, String> locatorNames = new java.util.HashMap<>();
    /** Transition of the Home zone event that says which objects stayed there. */
    static final String FORGOTTEN = "forgotten";

    boolean empty() {
        return !lights && !doors && outlets.isEmpty() && locators.isEmpty();
    }

    /** The choices stored in {@code config}, or null when it is another automation. */
    static LeavingHome read(JSONObject config) throws JSONException {
        var variables = config.optJSONObject("variables");
        var options = variables == null ? null : variables.optJSONObject(OPTIONS);
        if (options == null) return null;
        var result = new LeavingHome();
        result.lights = options.optBoolean("luces");
        result.doors = options.optBoolean("puertas");
        result.onlyWhenEmpty = options.optBoolean("solo_vacia");
        var list = options.optJSONArray("enchufes");
        for (int i = 0; list != null && i < list.length(); i++) {
            String id = list.optString(i);
            if (isOutlet(id)) result.outlets.add(id);
        }
        var objects = options.optJSONArray("localizadores");
        for (int i = 0; objects != null && i < objects.length(); i++) {
            var item = objects.optJSONObject(i);
            if (item == null || !NovaLocate.validKey(item.optString("key"))) continue;
            result.locators.add(item.getString("key"));
            result.locatorNames.put(item.getString("key"), item.optString("name"));
        }
        return result;
    }

    static boolean isOutlet(String id) {
        return id.matches("switch\\.[a-z0-9_]+");
    }

    /** Another automation that already asks about the lights on leaving: both would answer the same exit. */
    static boolean asksAboutLights(JSONObject config) throws JSONException {
        if (read(config) != null) return false;
        String text = config.toString();
        return text.contains(HomeAssistant.HOME_ZONE_EVENT) && text.contains(HomeSocket.LEAVING_NOTICE);
    }

    JSONObject applyTo(JSONObject config, String alias, String description) throws JSONException {
        var objects = new JSONArray();
        for (String key : locators) {
            objects.put(new JSONObject().put("key", key).put("name", locatorNames.getOrDefault(key, "")));
        }
        var options = new JSONObject().put("localizadores", objects).put("luces", lights).put("enchufes", new JSONArray(List.copyOf(outlets)))
                .put("puertas", doors).put("solo_vacia", onlyWhenEmpty);
        var leaving = new JSONObject().put("trigger", "event").put("event_type", HomeAssistant.HOME_ZONE_EVENT)
                .put("event_data", HomeAssistant.zoneTransitionData("leave"));
        var triggers = new JSONArray().put(leaving);
        if (!locators.isEmpty()) triggers.put(new JSONObject().put("trigger", "event")
                .put("event_type", HomeAssistant.HOME_ZONE_EVENT)
                .put("event_data", HomeAssistant.zoneTransitionData(FORGOTTEN)));
        var variables = new JSONObject().put(OPTIONS, options)
                // The person leaving may still be «home» for Home Assistant, so only the others count.
                .put("nobody_home", "{{ not al_salir.solo_vacia or (trigger is defined and trigger.event is defined"
                        + " and states.person | selectattr('state', 'eq', 'home')"
                        + " | rejectattr('attributes.user_id', 'eq', trigger.event.context.user_id)"
                        + " | list | count == 0) }}")
                .put("forgotten", "{{ trigger.event.data.get('locators', []) | selectattr('key', 'in',"
                        + " al_salir.localizadores | map(attribute='key') | list) | map(attribute='name') | list"
                        + " if trigger is defined and trigger.event is defined else [] }}");
        var conditions = new JSONArray()
                .put(template("{{ trigger is defined and trigger.event is defined"
                        + " and trigger.event.context.user_id is not none"
                        + " and (trigger.event.data.get('request_id', '') | string) is match('^[a-f0-9]{32}$') }}"))
                // A forgotten object matters also when someone stays; what is on, only as chosen.
                .put(template("{{ forgotten | count > 0 if trigger.event.data.transition == 'forgotten' else nobody_home }}"));
        var found = new JSONObject()
                .put("request_id", "{{ trigger.event.data.request_id }}")
                .put("user_id", "{{ trigger.event.context.user_id }}")
                .put("lights_on", "{% set r = namespace(ids=[]) %}{% if al_salir.luces and nobody_home %}"
                        + "{% for light in states.light | selectattr('state', 'eq', 'on') %}"
                        + "{% if not is_hidden_entity(light.entity_id) and light.attributes.entity_id is not defined %}"
                        + "{% set r.ids = r.ids + [light.entity_id] %}{% endif %}{% endfor %}{% endif %}{{ r.ids }}")
                .put("outlets_on", "{% set r = namespace(ids=[]) %}{% for id in al_salir.enchufes %}"
                        + "{% if nobody_home and is_state(id, 'on') %}{% set r.ids = r.ids + [id] %}{% endif %}{% endfor %}{{ r.ids }}")
                .put("doors_open", "{% set r = namespace(ids=[]) %}{% if al_salir.puertas and nobody_home %}"
                        + "{% for lock in states.lock | selectattr('state', 'in', ['unlocked', 'open', 'jammed']) %}"
                        + "{% if not is_hidden_entity(lock.entity_id) %}"
                        + "{% set r.ids = r.ids + [lock.entity_id] %}{% endif %}{% endfor %}{% endif %}{{ r.ids }}");
        var notice = new JSONObject().put("request_id", "{{ request_id }}")
                // Older Hogar versions read only «count» and offer to turn that many things off.
                .put("count", "{{ lights_on | count + outlets_on | count }}")
                .put("lights", "{{ lights_on | count }}")
                .put("outlets", "{{ outlets_on | count }}")
                .put("doors", "{{ doors_open | count }}")
                .put("locators", "{{ forgotten }}")
                .put("minutes", ANSWER_MINUTES);
        var answer = new JSONObject().put("trigger", "event").put("event_type", "hogar_accion_aviso")
                .put("event_data", new JSONObject().put("request_id", "{{ request_id }}").put("action", "apagar_luces"));
        var actions = new JSONArray()
                .put(new JSONObject().put("variables", found))
                .put(template("{{ lights_on | count + outlets_on | count + doors_open | count + forgotten | count > 0 }}"))
                .put(new JSONObject().put("event", HomeSocket.LEAVING_NOTICE).put("event_data", notice))
                .put(template("{{ lights_on | count + outlets_on | count > 0 }}"))
                .put(new JSONObject().put("wait_for_trigger", new JSONArray().put(answer))
                        .put("timeout", new JSONObject().put("minutes", ANSWER_MINUTES)).put("continue_on_timeout", true))
                .put(template("{{ wait.completed and wait.trigger.event.context.user_id == user_id }}"))
                .put(new JSONObject().put("variables", new JSONObject().put("still_on",
                        "{{ (lights_on + outlets_on) | select('is_state', 'on') | list }}")))
                .put(template("{{ still_on | count > 0 }}"))
                .put(new JSONObject().put("action", "homeassistant.turn_off")
                        .put("target", new JSONObject().put("entity_id", "{{ still_on }}")));
        var result = new JSONObject(config.toString());
        for (String old : List.of("id", "trigger", "condition", "action")) result.remove(old);
        if (result.optString("alias").isBlank()) result.put("alias", alias);
        if (result.optString("description").isBlank()) result.put("description", description);
        return result.put("mode", "parallel").put("max", 5)
                .put("variables", variables)
                .put("triggers", triggers).put("conditions", conditions).put("actions", actions);
    }

    private static JSONObject template(String value) throws JSONException {
        return new JSONObject().put("condition", "template").put("value_template", value);
    }

    /** What was left on or unlocked, as the automation reports it. */
    record Notice(int lights, int outlets, int doors, List<String> locators, int minutes) {
        static final Notice NONE = new Notice(0, 0, 0, List.of(), 0);

        /** Automations written before this one send only «count», always lights, and wait five minutes. */
        static Notice read(JSONObject data) {
            int count = Math.max(0, data.optInt("count"));
            int minutes = Math.max(2, Math.min(60, data.optInt("minutes", 5)));
            if (!data.has("lights")) return new Notice(count, 0, 0, List.of(), minutes);
            var names = new java.util.ArrayList<String>();
            var list = data.optJSONArray("locators");
            for (int i = 0; list != null && i < list.length(); i++) names.add(list.optString(i));
            return new Notice(Math.max(0, data.optInt("lights")), Math.max(0, data.optInt("outlets")),
                    Math.max(0, data.optInt("doors")), List.copyOf(names), minutes);
        }

        int on() {
            return lights + outlets;
        }

        boolean empty() {
            return on() + doors == 0 && locators.isEmpty();
        }
    }
}
