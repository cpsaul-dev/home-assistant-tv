package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class RestartCardsTest {
    private static HomeAssistant.HomeSnapshot snapshot(List<HomeAssistant.Device> devices,
                                                       List<HomeAssistant.Camera> cameras) {
        return new HomeAssistant.HomeSnapshot(devices, List.of(), cameras, null);
    }

    private static HomeAssistant.Device light(String id, String state) {
        return new HomeAssistant.Device(id, id, state, null, false);
    }

    @Test
    public void keepsCardsNotLoadedYetAsUnavailable() {
        var before = snapshot(List.of(light("light.a", "on"), light("light.b", "off")),
                List.of(new HomeAssistant.Camera("camera.door", "Door", true)));
        var starting = snapshot(List.of(light("light.a", "on")), List.of());
        assertTrue(HomeAssistant.missesCards(starting, before));
        var shown = HomeAssistant.keepMissing(starting, before);
        assertEquals(2, shown.devices().size());
        assertEquals("on", shown.devices().get(0).state());
        assertTrue(shown.devices().get(1).unavailable());
        assertFalse(shown.cameras().get(0).available());
        assertFalse(HomeAssistant.missesCards(shown, before));
    }

    @Test
    public void offlineShowsEveryCardUnavailable() {
        var before = snapshot(List.of(light("light.a", "on")), List.of());
        var offline = HomeAssistant.allUnavailable(before);
        assertTrue(offline.devices().get(0).unavailable());
        assertEquals(offline, HomeAssistant.allUnavailable(offline));
        assertFalse(HomeAssistant.missesCards(before, null));
    }

    @Test public void partialRegistryCannotExposeNewEntitiesOrRestoreHiddenCards() {
        var before=snapshot(List.of(light("light.a","on"),light("light.hidden","on")),List.of());
        var fresh=snapshot(List.of(light("light.a","off"),light("light.aux","on")),
                List.of(new HomeAssistant.Camera("camera.hidden","Door",true)));
        var merged=HomeAssistant.keepMissing(fresh,before);
        var visible=HomeAssistant.visibleSnapshot(merged,before,false,java.util.Set.of("light.hidden"));
        assertEquals(List.of(light("light.a","off")),visible.devices());
        assertTrue(visible.cameras().isEmpty());
        assertTrue(HomeAssistant.visibleSnapshot(fresh,null,false,java.util.Set.of()).devices().isEmpty());
        assertEquals(2,HomeAssistant.visibleSnapshot(merged,before,true,java.util.Set.of("light.hidden")).devices().size());
    }
}
