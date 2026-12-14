package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public final class RoomRegistryCacheTest {
    @Test
    public void preservesRoomOrderAndDeviceVisibilityOnRestart() {
        var registry = new RoomRegistry(
                List.of(new RoomRegistry.Area("living", "Salón", "mdi:sofa"),
                        new RoomRegistry.Area("kitchen", "Cocina", "")),
                Map.of("light.living", new RoomRegistry.Assignment(true, "device", "living", "Lámpara"),
                        "switch.kitchen", new RoomRegistry.Assignment(false, "switch.kitchen", "kitchen", "")),
                Set.of("light.hidden"), Map.of("device", "Lámpara"));

        assertEquals(registry, RoomRegistry.decode(registry.encode()));
        assertSame(RoomRegistry.EMPTY, RoomRegistry.decode(""));
        assertSame(RoomRegistry.EMPTY, RoomRegistry.decode("{\"areas\":[]}"));
    }

    @Test
    public void partialRegistryReadAddsVisibilityRestrictionsWithoutDroppingRooms() {
        var registry = new RoomRegistry(List.of(new RoomRegistry.Area("kitchen", "Cocina", "")),
                Map.of("switch.kitchen", new RoomRegistry.Assignment(false, "switch.kitchen", "kitchen", "")),
                Set.of("light.hidden"), Map.of());
        var partial = registry.withAdditionalHidden(Set.of("sensor.unlisted"));

        assertEquals(registry.areas(), partial.areas());
        assertEquals("kitchen", partial.areaOf("switch.kitchen"));
        assertEquals(Set.of("light.hidden", "sensor.unlisted"), partial.hidden());
    }
}
