package org.homeruntime.tv;

import org.json.JSONObject;
import org.junit.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.*;

public class PhoneSensorsTest {
    @Test public void everyGroupHasSensorsAndIdsAreUnique() {
        var ids = new HashSet<String>();
        for (var definition : PhoneSensors.DEFINITIONS) {
            assertTrue(PhoneSensors.GROUPS.contains(definition.group()));
            assertTrue(ids.add(definition.uniqueId()));
            assertTrue(definition.type().equals("sensor") || definition.type().equals("binary_sensor"));
        }
        for (String group : PhoneSensors.GROUPS) {
            assertTrue(PhoneSensors.DEFINITIONS.stream().anyMatch(item -> item.group().equals(group)));
        }
    }

    @Test public void registrationCarriesOnlyKnownFields() throws Exception {
        var command = PhoneSensors.registerSensor(PhoneSensors.definition("battery_level"), 78);
        assertEquals("register_sensor", command.getString("type"));
        var data = command.getJSONObject("data");
        assertEquals("battery_level", data.getString("unique_id"));
        assertEquals("battery", data.getString("device_class"));
        assertEquals("%", data.getString("unit_of_measurement"));
        assertEquals("diagnostic", data.getString("entity_category"));
        assertEquals(78, data.getInt("state"));
        var wifi = PhoneSensors.registerSensor(PhoneSensors.definition("wifi_connection"), "Casa").getJSONObject("data");
        assertFalse(wifi.has("device_class"));
        assertFalse(wifi.has("entity_category"));
    }

    @Test public void updateSkipsUnknownSensorsAndKeepsNulls() throws Exception {
        var command = PhoneSensors.updateStates(List.of(
                new PhoneSensors.Reading("is_charging", true),
                new PhoneSensors.Reading("next_alarm", null),
                new PhoneSensors.Reading("made_up", "x")));
        assertEquals("update_sensor_states", command.getString("type"));
        var data = command.getJSONArray("data");
        assertEquals(2, data.length());
        assertEquals("binary_sensor", data.getJSONObject(0).getString("type"));
        assertTrue(data.getJSONObject(0).getBoolean("state"));
        assertTrue(data.getJSONObject(1).isNull("state"));
    }

    @Test public void androidValuesMapToCompanionStates() {
        assertEquals("charging", PhoneSensors.batteryState(android.os.BatteryManager.BATTERY_STATUS_CHARGING));
        assertEquals("unknown", PhoneSensors.batteryState(-1));
        assertEquals("wireless", PhoneSensors.chargerType(android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS));
        assertEquals("none", PhoneSensors.chargerType(0));
        assertEquals("off", PhoneSensors.interruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL));
        assertEquals("total_silence", PhoneSensors.interruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_NONE));
    }

    @Test public void wifiNamesLoseQuotesAndHiddenNames() {
        assertEquals("MiCasa", PhoneSensors.ssid("\"MiCasa\""));
        assertEquals("", PhoneSensors.ssid("<unknown ssid>"));
        assertEquals("", PhoneSensors.ssid(null));
        assertEquals(64, PhoneSensors.ssid("x".repeat(100)).length());
    }

    @Test public void stepsRestartEachDayAndAfterReboot() {
        assertArrayEquals(new long[] {10, 500, 0}, PhoneSensors.dailySteps(-1, 0, 10, 500));
        assertArrayEquals(new long[] {10, 500, 250}, PhoneSensors.dailySteps(10, 500, 10, 750));
        assertArrayEquals(new long[] {11, 900, 0}, PhoneSensors.dailySteps(10, 500, 11, 900));
        assertArrayEquals(new long[] {10, 20, 0}, PhoneSensors.dailySteps(10, 500, 10, 20));
    }

    @Test public void presenceSendsHomeOnlyWhenInside() throws Exception {
        JSONObject inside = HomePresence.locationUpdate(40.4, -3.7, 12.6f, true);
        assertEquals("update_location", inside.getString("type"));
        assertEquals("home", inside.getJSONObject("data").getString("location_name"));
        assertEquals(13, inside.getJSONObject("data").getInt("gps_accuracy"));
        JSONObject away = HomePresence.locationUpdate(40.4, -3.7, -1f, null);
        assertFalse(away.getJSONObject("data").has("location_name"));
        assertEquals(0, away.getJSONObject("data").getInt("gps_accuracy"));
        assertEquals(2, away.getJSONObject("data").getJSONArray("gps").length());
    }
}
