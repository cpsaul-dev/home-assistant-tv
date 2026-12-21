package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class AlarmTest {
    private static final int[] DELAYS = {0, 10, 20, 30, 45, 60, 90, 120, 180, 300};
    private static final int[] RINGING = {60, 180, 300, 600, 900, 1800, 0};

    @Test public void recognisesAlarmEntities() {
        assertTrue(HomeAssistant.isAlarm("alarm_control_panel.alarmo"));
        assertFalse(HomeAssistant.isAlarm("alarm_control_panel.Alarmo"));
        assertFalse(HomeAssistant.isAlarm("lock.front"));
        assertFalse(HomeAssistant.isAlarm(null));
    }

    @Test public void activeStatesDarkenTheTile() {
        assertTrue(AlarmPanel.active("armed_away"));
        assertTrue(AlarmPanel.active("arming"));
        assertTrue(AlarmPanel.active("pending"));
        assertTrue(AlarmPanel.active("triggered"));
        assertFalse(AlarmPanel.active("disarmed"));
        assertFalse(AlarmPanel.active("unavailable"));
    }

    @Test public void modesMatchHomeAssistantFeatures() {
        assertEquals(AlarmPanel.Mode.NIGHT, AlarmPanel.Mode.ofState("armed_night"));
        assertEquals(4, AlarmPanel.Mode.NIGHT.feature);
        assertEquals(32, AlarmPanel.Mode.VACATION.feature);
        assertEquals(null, AlarmPanel.Mode.ofState("disarmed"));
    }

    @Test public void delaysStepThroughTheList() {
        assertEquals(90, AlarmSettings.step(DELAYS, 60, 1));
        assertEquals(45, AlarmSettings.step(DELAYS, 60, -1));
        assertEquals(0, AlarmSettings.step(DELAYS, 0, -1));
        assertEquals(300, AlarmSettings.step(DELAYS, 300, 1));
        // A value set elsewhere (Alarmo's web panel) moves to its neighbours.
        assertEquals(60, AlarmSettings.step(DELAYS, 50, 1));
    }

    @Test public void ringingEndsWithNoLimit() {
        assertEquals(0, AlarmSettings.step(RINGING, 1800, 1));
        assertEquals(0, AlarmSettings.step(RINGING, 0, 1));
        assertEquals(1800, AlarmSettings.step(RINGING, 0, -1));
        assertEquals(180, AlarmSettings.step(RINGING, 200, 0));
    }

    @Test public void sensorDefaultsFollowWhatTheyDetect() throws Exception {
        JSONObject door = AlarmSettings.defaults("door", "a1");
        assertEquals("door", door.getString("type"));
        assertTrue(door.getBoolean("use_entry_delay"));
        assertEquals("a1", door.getString("area"));
        assertEquals("[\"armed_away\",\"armed_night\",\"armed_vacation\"]", door.getJSONArray("modes").toString());

        JSONObject window = AlarmSettings.defaults("window", "a1");
        assertFalse(window.getBoolean("use_entry_delay"));
        assertEquals(4, window.getJSONArray("modes").length());

        JSONObject smoke = AlarmSettings.defaults("smoke", "a1");
        assertEquals("environmental", smoke.getString("type"));
        assertTrue(smoke.getBoolean("always_on"));
    }

    @Test public void sensorsAreNamedAfterTheirDevice() {
        String raw = "Sensor de puertas y ventanas Magnet Sensor Contact State";
        assertEquals("Sensor de puertas y ventanas",
                AlarmSettings.sensorName("Sensor de puertas y ventanas", "Magnet Sensor Contact State", raw, false));
        assertEquals("Sensor de puertas y ventanas · Magnet Sensor Contact State",
                AlarmSettings.sensorName("Sensor de puertas y ventanas", "Magnet Sensor Contact State", raw, true));
        assertEquals("Puerta · Apertura", AlarmSettings.sensorName("Puerta", "", "Puerta Apertura", true));
        assertEquals("Puerta terraza", AlarmSettings.sensorName("", "", "Puerta terraza", false));
    }
}
