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

    boolean empty() {
        return !lights && !doors && outlets.isEmpty();
    }

    /** The choices stored in {@code config}, or null when it is another automation. */
    static LeavingHome read(JSONObject config) {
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
        return result;
    }

    static boolean isOutlet(String id) {
        return id.matches("switch\\.[a-z0-9_]+");
    }

    /** Another automation that already asks about the lights on leaving: both would answer the same exit. */
    static boolean asksAboutLights(JSONObject config) {
        if (read(config) != null) return false;
        String text = config.toString();
        return text.contains(HomeAssistant.HOME_ZONE_EVENT) && text.contains(HomeSocket.LEAVING_NOTICE);
    }

    JSONObject applyTo(JSONObject config, String alias, String description) throws JSONException {
        var options = new JSONObject().put("luces", lights).put("enchufes", new JSONArray(List.copyOf(outlets)))
                .put("puertas", doors).put("solo_vacia", onlyWhenEmpty);
        var leaving = new JSONObject().put("trigger", "event").put("event_type", HomeAssistant.HOME_ZONE_EVENT)
                .put("event_data", HomeAssistant.zoneTransitionData("leave"));
        var conditions = new JSONArray()
                .put(template("{{ trigger is defined and trigger.event is defined"
                        + " and trigger.event.context.user_id is not none"
                        + " and (trigger.event.data.get('request_id', '') | string) is match('^[a-f0-9]{32}$') }}"))
                // The person leaving may still be «home» for Home Assistant, so only the others count.
                .put(template("{{ not al_salir.solo_vacia or states.person | selectattr('state', 'eq', 'home')"
                        + " | rejectattr('attributes.user_id', 'eq', trigger.event.context.user_id)"
                        + " | list | count == 0 }}"));
        var found = new JSONObject()
                .put("request_id", "{{ trigger.event.data.request_id }}")
                .put("user_id", "{{ trigger.event.context.user_id }}")
                .put("lights_on", "{% set r = namespace(ids=[]) %}{% if al_salir.luces %}"
                        + "{% for light in states.light | selectattr('state', 'eq', 'on') %}"
                        + "{% if not is_hidden_entity(light.entity_id) and light.attributes.entity_id is not defined %}"
                        + "{% set r.ids = r.ids + [light.entity_id] %}{% endif %}{% endfor %}{% endif %}{{ r.ids }}")
                .put("outlets_on", "{% set r = namespace(ids=[]) %}{% for id in al_salir.enchufes %}"
                        + "{% if is_state(id, 'on') %}{% set r.ids = r.ids + [id] %}{% endif %}{% endfor %}{{ r.ids }}")
                .put("doors_open", "{% set r = namespace(ids=[]) %}{% if al_salir.puertas %}"
                        + "{% for lock in states.lock | selectattr('state', 'in', ['unlocked', 'open', 'jammed']) %}"
                        + "{% if not is_hidden_entity(lock.entity_id) %}"
                        + "{% set r.ids = r.ids + [lock.entity_id] %}{% endif %}{% endfor %}{% endif %}{{ r.ids }}");
        var notice = new JSONObject().put("request_id", "{{ request_id }}")
                // Older Hogar versions read only «count» and offer to turn that many things off.
                .put("count", "{{ lights_on | count + outlets_on | count }}")
                .put("lights", "{{ lights_on | count }}")
                .put("outlets", "{{ outlets_on | count }}")
                .put("doors", "{{ doors_open | count }}")
                .put("minutes", ANSWER_MINUTES);
        var answer = new JSONObject().put("trigger", "event").put("event_type", "hogar_accion_aviso")
                .put("event_data", new JSONObject().put("request_id", "{{ request_id }}").put("action", "apagar_luces"));
        var actions = new JSONArray()
                .put(new JSONObject().put("variables", found))
                .put(template("{{ lights_on | count + outlets_on | count + doors_open | count > 0 }}"))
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
                .put("variables", new JSONObject().put(OPTIONS, options))
                .put("triggers", new JSONArray().put(leaving)).put("conditions", conditions).put("actions", actions);
    }

    private static JSONObject template(String value) throws JSONException {
        return new JSONObject().put("condition", "template").put("value_template", value);
    }

    /** What was left on or unlocked, as the automation reports it. */
    record Notice(int lights, int outlets, int doors, int minutes) {
        static final Notice NONE = new Notice(0, 0, 0, 0);

        /** Automations written before this one send only «count», always lights, and wait five minutes. */
        static Notice read(JSONObject data) {
            int count = Math.max(0, data.optInt("count"));
            int minutes = Math.max(2, Math.min(60, data.optInt("minutes", 5)));
            if (!data.has("lights")) return new Notice(count, 0, 0, minutes);
            return new Notice(Math.max(0, data.optInt("lights")), Math.max(0, data.optInt("outlets")),
                    Math.max(0, data.optInt("doors")), minutes);
        }

        int on() {
            return lights + outlets;
        }

        boolean empty() {
            return on() + doors == 0;
        }
    }
}
