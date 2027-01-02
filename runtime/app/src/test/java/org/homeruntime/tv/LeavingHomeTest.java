package org.homeruntime.tv;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class LeavingHomeTest {
    @Test public void choicesSurviveSavingAndReading() throws Exception {
        var choices = new LeavingHome();
        choices.lights = false;
        choices.onlyWhenEmpty = false;
        choices.outlets.add("switch.plancha");
        var saved = choices.applyTo(new JSONObject(), "Al salir de casa", "d");
        var read = LeavingHome.read(new JSONObject(saved.toString()));
        assertFalse(read.lights);
        assertTrue(read.doors);
        assertFalse(read.onlyWhenEmpty);
        assertEquals(java.util.Set.of("switch.plancha"), read.outlets);
    }

    @Test public void savingKeepsTheNameAndOtherFields() throws Exception {
        var config = new JSONObject().put("id", "x").put("alias", "Mi aviso").put("icon", "mdi:home")
                .put("trigger", new JSONArray()).put("action", new JSONArray());
        var saved = new LeavingHome().applyTo(config, "Al salir de casa", "d");
        assertEquals("Mi aviso", saved.getString("alias"));
        assertEquals("mdi:home", saved.getString("icon"));
        for (String old : new String[]{"id", "trigger", "action"}) assertFalse(saved.has(old));
    }

    @Test public void onlyTheOlderLightsNoticeIsReplaced() throws Exception {
        var older = new JSONObject("{\"triggers\":[{\"trigger\":\"event\",\"event_type\":\"hogar_zona_casa\"}],"
                + "\"actions\":[{\"event\":\"hogar_aviso_luces\"}]}");
        var other = new JSONObject("{\"triggers\":[{\"trigger\":\"event\",\"event_type\":\"hogar_zona_casa\"}],"
                + "\"actions\":[{\"action\":\"light.turn_off\"}]}");
        assertTrue(LeavingHome.asksAboutLights(older));
        assertFalse(LeavingHome.asksAboutLights(other));
        assertFalse(LeavingHome.asksAboutLights(new LeavingHome().applyTo(new JSONObject(), "a", "d")));
        assertNull(LeavingHome.read(other));
    }

    @Test public void noticeReadsNewAndOlderAutomations() throws Exception {
        assertEquals(new LeavingHome.Notice(2, 0, 0, 5), LeavingHome.Notice.read(new JSONObject("{\"count\":2}")));
        var door = LeavingHome.Notice.read(new JSONObject("{\"count\":0,\"lights\":0,\"outlets\":0,\"doors\":1,\"minutes\":30}"));
        assertEquals(0, door.on());
        assertFalse(door.empty());
        assertTrue(LeavingHome.Notice.read(new JSONObject("{\"count\":0}")).empty());
    }

    @Test public void nothingChosenIsEmpty() {
        var choices = new LeavingHome();
        assertFalse(choices.empty());
        choices.lights = choices.doors = false;
        assertTrue(choices.empty());
        choices.outlets.add("switch.a");
        assertFalse(choices.empty());
    }
}
