package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public class RemoteAutomationTest {
    private static final List<String> IKEA = List.of("press_end", "long_press_start", "long_press_end");

    private static RemoteAutomation remote(String area, List<String> lights) {
        var remote = new RemoteAutomation();
        remote.name = "Mando IKEA";
        remote.area = area;
        remote.lights = new java.util.ArrayList<>(lights);
        remote.buttons.add(new RemoteAutomation.Button("event.remote_up", "Botón de encendido", IKEA));
        remote.buttons.add(new RemoteAutomation.Button("event.remote_down", "Botón de apagado", IKEA));
        remote.steps.put(RemoteAutomation.key("event.remote_up", RemoteAutomation.Press.PRESS),
                new RemoteAutomation.Step(RemoteAutomation.Action.UP, 10));
        remote.steps.put(RemoteAutomation.key("event.remote_up", RemoteAutomation.Press.DOUBLE),
                new RemoteAutomation.Step(RemoteAutomation.Action.MAX, 10));
        remote.steps.put(RemoteAutomation.key("event.remote_down", RemoteAutomation.Press.PRESS),
                new RemoteAutomation.Step(RemoteAutomation.Action.DOWN, 10));
        remote.steps.put(RemoteAutomation.key("event.remote_down", RemoteAutomation.Press.HOLD),
                new RemoteAutomation.Step(RemoteAutomation.Action.GRADUAL_DOWN, 10));
        return remote;
    }

    @Test
    public void ikeaRemoteOffersPressDoubleAndHold() {
        var button = new RemoteAutomation.Button("event.x", "x", IKEA);
        assertEquals(List.of(RemoteAutomation.Press.PRESS, RemoteAutomation.Press.DOUBLE, RemoteAutomation.Press.HOLD),
                RemoteAutomation.presses(button));
        assertEquals(List.of(), RemoteAutomation.presses(new RemoteAutomation.Button("event.y", "y", List.of("other"))));
    }

    @Test
    public void buildsOneAutomationForTheWholeRemote() throws JSONException {
        var config = remote("", List.of("light.a", "light.b")).applyTo(new JSONObject().put("alias", "Mando"));
        assertEquals(2, config.getJSONArray("triggers").length());
        assertEquals("single", config.getString("mode"));
        var choices = config.getJSONArray("actions").getJSONObject(0).getJSONArray("choose");
        assertEquals(3, choices.length());
        String text = config.toString();
        assertTrue(text.contains("wait_for_trigger"));
        assertTrue(text.contains("select('is_state', 'on')"));
        assertTrue(text.contains("long_press_end"));
        dump("lights", config);
    }

    @Test
    public void readsBackWhatItWrote() throws JSONException {
        var config = remote("salon", List.of()).applyTo(new JSONObject());
        assertTrue(RemoteAutomation.isRemote(config));
        var read = RemoteAutomation.read(config);
        assertEquals("salon", read.area);
        assertEquals(2, read.buttons.size());
        assertEquals(4, read.steps.size());
        assertEquals(config.toString(), read.applyTo(config).toString());
        assertTrue(config.toString().contains("area_entities('salon')"));
        dump("area", config);
    }

    @Test
    public void nativeDoublePressNeedsNoWaiting() throws JSONException {
        var remote = new RemoteAutomation();
        remote.lights.add("light.a");
        remote.buttons.add(new RemoteAutomation.Button("event.hue", "Botón",
                List.of("initial_press", "short_release", "long_press", "long_release", "multi_press_1", "multi_press_2")));
        remote.steps.put(RemoteAutomation.key("event.hue", RemoteAutomation.Press.PRESS),
                new RemoteAutomation.Step(RemoteAutomation.Action.ON, 10));
        remote.steps.put(RemoteAutomation.key("event.hue", RemoteAutomation.Press.DOUBLE),
                new RemoteAutomation.Step(RemoteAutomation.Action.OFF, 10));
        String text = remote.applyTo(new JSONObject()).toString();
        assertFalse(text.contains("wait_for_trigger"));
        assertTrue(text.contains("multi_press_2"));
        assertTrue(text.contains("multi_press_1"));
    }

    @Test
    public void namesButtonsAfterTheDevice() {
        assertEquals("Botón de encendido", DeviceTypes.shortName("Mando IKEA Botón de encendido", "Mando IKEA"));
        assertEquals("Lámpara", DeviceTypes.shortName("Lámpara", "Mando IKEA"));
        assertTrue(DeviceTypes.lowers("Botón de apagado"));
        assertFalse(DeviceTypes.lowers("Botón de encendido"));
    }

    private static void dump(String name, JSONObject config) {
        String folder = System.getenv("REMOTE_AUTOMATION_DUMP");
        if (folder == null) return;
        try {
            java.nio.file.Files.write(java.nio.file.Paths.get(folder, name + ".json"),
                    config.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // Only used to check the output against a real Home Assistant.
        }
    }
}
