package org.homeruntime.tv;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class LightKindTest {
    private static JSONObject light(String modes) throws Exception {
        return new JSONObject("{supported_color_modes:" + modes
                + ",min_color_temp_kelvin:2202,max_color_temp_kelvin:4000}");
    }

    @Test public void classifiesByReportedModes() throws Exception {
        assertEquals(LightKind.ON_OFF, LightKind.of(light("['onoff']"), "", LightKind.Choice.AUTO));
        assertEquals(LightKind.DIMMABLE, LightKind.of(light("['brightness']"), "", LightKind.Choice.AUTO));
        assertEquals(LightKind.WHITE, LightKind.of(light("['color_temp']"), "", LightKind.Choice.AUTO));
        assertEquals(LightKind.COLOR, LightKind.of(light("['hs']"), "", LightKind.Choice.AUTO));
        assertEquals(LightKind.COLOR_AND_WHITE, LightKind.of(light("['color_temp','xy']"), "Hue color bulb", LightKind.Choice.AUTO));
    }

    @Test public void treatsIkeaWhiteSpectrumAsWhiteEvenWhenItReportsColour() throws Exception {
        var kajplats = light("['color_temp','xy']");
        assertEquals(LightKind.WHITE, LightKind.of(kajplats, "KAJPLATS E27 WS globe 1055lm", LightKind.Choice.AUTO));
        assertEquals(LightKind.COLOR_AND_WHITE, LightKind.of(kajplats, "KAJPLATS E27 CWS globe 1055lm", LightKind.Choice.AUTO));
        assertTrue(LightKind.whiteOnlyModel("KAJPLATS GU10 WS 575lm"));
        assertFalse(LightKind.whiteOnlyModel("KAJPLATS E27 CWS"));
        assertFalse(LightKind.whiteOnlyModel("TRADFRI bulb WS"));
        assertFalse(LightKind.whiteOnlyModel(null));
    }

    @Test public void choiceOverridesTheGuess() throws Exception {
        var kajplats = light("['color_temp','xy']");
        assertEquals(LightKind.COLOR_AND_WHITE, LightKind.of(kajplats, "KAJPLATS E27 WS", LightKind.Choice.COLOR));
        assertEquals(LightKind.WHITE, LightKind.of(light("['color_temp','hs']"), "", LightKind.Choice.WHITE));
        assertEquals(LightKind.DIMMABLE, LightKind.of(light("['hs']"), "", LightKind.Choice.WHITE));
        assertEquals(LightKind.Choice.AUTO, LightKind.Choice.of("nonsense"));
    }

    @Test public void ignoresATemperatureRangeThatIsMissing() throws Exception {
        var broken = new JSONObject("{supported_color_modes:['color_temp']}");
        assertEquals(LightKind.DIMMABLE, LightKind.of(broken, "", LightKind.Choice.AUTO));
        assertEquals(LightKind.ON_OFF, LightKind.of(null, "", LightKind.Choice.AUTO));
    }

    @Test public void presetsStayInsideTheBulbRange() throws Exception {
        var range = light("['color_temp']");
        assertEquals(2700, LightKind.preset(range, LightKind.WARM_KELVIN));
        assertEquals(4000, LightKind.preset(range, LightKind.NEUTRAL_KELVIN));
        assertEquals(-1, LightKind.preset(range, LightKind.COOL_KELVIN));
        assertEquals(2202, LightKind.preset(new JSONObject("{min_color_temp_kelvin:2202,max_color_temp_kelvin:6500}"), 2100));
        assertEquals(R.string.light_warm, LightKind.toneLabel(2700));
        assertEquals(R.string.light_neutral, LightKind.toneLabel(4000));
        assertEquals(R.string.light_cool, LightKind.toneLabel(6500));
    }

    @Test public void acceptsOnlyValidHueAndSaturation() throws Exception {
        var state = new JSONObject("{state:'on',attributes:{supported_color_modes:['color_temp','xy'],"
                + "min_color_temp_kelvin:2202,max_color_temp_kelvin:4000}}");
        assertTrue(PowerCard.Setting.HUE.accepts(state, true, new JSONArray("[225,100]")));
        assertFalse(PowerCard.Setting.HUE.accepts(state, true, new JSONArray("[400,100]")));
        assertFalse(PowerCard.Setting.HUE.accepts(state, true, new JSONArray("[225,101]")));
        assertFalse(PowerCard.Setting.HUE.accepts(state, false, new JSONArray("[225,100]")));
        assertTrue(PowerCard.Setting.WHITE.accepts(state, true, 2700));
        assertFalse(PowerCard.Setting.WHITE.accepts(state, true, 6500));
    }

    @Test public void findsTheModelThroughTheDeviceRegistry() throws Exception {
        var entities = new JSONArray("[{entity_id:'light.salon',device_id:'d1'},{entity_id:'light.loose',device_id:null}]");
        var devices = new JSONArray("[{id:'d1',model:'KAJPLATS E27 WS globe 1055lm',model_id:'LED2407G8'}]");
        assertEquals("KAJPLATS E27 WS globe 1055lm LED2407G8", HomeAssistant.deviceModel(entities, devices, "light.salon"));
        assertEquals("", HomeAssistant.deviceModel(entities, devices, "light.loose"));
        assertEquals("", HomeAssistant.deviceModel(entities, devices, "light.missing"));
    }

    @Test public void splitsQuickFavoritesIntoSections() {
        var catalogue = java.util.List.of(new TvQuick.Entry("automation.night", "Noche"),
                new TvQuick.Entry("scene.cinema", "Cine"), new TvQuick.Entry("scene.read", "Lectura"));
        var favorites = TvQuick.favorites(catalogue, java.util.Set.of("scene.cinema", "automation.night"));
        assertEquals(java.util.List.of(new TvQuick.Entry("scene.cinema", "Cine")), favorites.scenes());
        assertEquals(java.util.List.of(new TvQuick.Entry("automation.night", "Noche")), favorites.automations());
        assertTrue(TvQuick.favorites(catalogue, java.util.Set.of()).isEmpty());
    }
}
