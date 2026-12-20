package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public class AutomationYamlTest {
    private static final String PASTED = """
            alias: Luces Salón
            triggers:
              - trigger: button.pressed
                target:
                  device_id: 9cc24e999fa9f2d0ca986d99e37d52f5
                  exclude:
                    entity_id:
                      - event.remote_left
                options:
                  press_count: '1'
            actions:
              - action: light.toggle
                target:
                  entity_id:
                    - light.salon
                data: {}
            mode: single
            """;

    @Test
    public void readsHomeAssistantYaml() throws JSONException {
        JSONObject config = AutomationYaml.parse(PASTED);
        var trigger = config.getJSONArray("triggers").getJSONObject(0);
        assertEquals("button.pressed", trigger.getString("trigger"));
        assertEquals("1", trigger.getJSONObject("options").get("press_count"));
        assertEquals("event.remote_left", trigger.getJSONObject("target").getJSONObject("exclude")
                .getJSONArray("entity_id").getString(0));
        assertEquals(0, config.getJSONArray("actions").getJSONObject(0).getJSONObject("data").length());
    }

    @Test
    public void stillReadsJson() throws JSONException {
        var config = AutomationYaml.parse("{\"alias\": \"A\", \"mode\": \"single\", \"max\": 10}");
        assertEquals("A", config.getString("alias"));
        assertEquals(10, config.getInt("max"));
    }

    @Test
    public void roundTripsThroughYaml() throws JSONException {
        JSONObject config = AutomationYaml.parse(PASTED);
        assertEquals(config.toString(), AutomationYaml.parse(AutomationYaml.format(config)).toString());
    }

    @Test
    public void rejectsNonObjects() {
        assertThrows(JSONException.class, () -> AutomationYaml.parse("- a\n- b"));
        assertThrows(JSONException.class, () -> AutomationYaml.parse("alias: [unclosed"));
        assertThrows(JSONException.class, () -> AutomationYaml.parse(""));
    }
}
