package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class AutomationConditionEditorTest {
    @Test public void presetsRequireTheProximityEventBeforeReadingItsData() throws Exception {
        var movement = AutomationConditionEditor.proximityCondition("Movimiento", true);
        var presence = AutomationConditionEditor.proximityCondition("Presencia", false);
        assertEquals("template", movement.getString("condition"));
        assertEquals("Movimiento", movement.getString("alias"));
        for (var condition : new org.json.JSONObject[]{movement, presence}) {
            String template = condition.getString("value_template");
            assertTrue(template.startsWith("{{ trigger is defined"));
            assertTrue(template.indexOf(DoorProximity.AUTOMATION_EVENT) < template.indexOf("trigger.event.data"));
        }
        assertTrue(movement.getString("value_template").contains("'walking_detected') is sameas true"));
        assertTrue(presence.getString("value_template").contains("'arrival_zone') == 'zone.home'"));
        assertTrue(presence.getString("value_template").contains("'ble_nearby') is sameas true"));
        assertTrue(presence.getString("value_template").contains("'biometric_confirmed') is sameas true"));
        assertFalse(presence.getString("value_template").contains("walking_detected"));
    }
}
