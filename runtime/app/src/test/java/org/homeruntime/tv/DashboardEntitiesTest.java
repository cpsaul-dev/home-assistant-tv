package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class DashboardEntitiesTest {
    @Test public void showsTheDeviceNameForAStandardGeneratedControlLabel() {
        assertEquals("Dormitorio uno", DashboardEntities.label("light.dormitorio_uno_light",
                "Dormitorio uno Light", "Dormitorio uno", ""));
        assertEquals("Estufa", DashboardEntities.label("switch.estufa", "Estufa Switch", "Estufa", ""));
        assertEquals("Escritorio", DashboardEntities.label("light.lampara", "Lámpara Light", "Lámpara", "Escritorio"));
        assertEquals("Regleta Outlet 2", DashboardEntities.label("switch.regleta_outlet_2",
                "Regleta Outlet 2", "Regleta", ""));
        assertEquals("Dormitorio uno", DashboardEntities.label("light.dormitorio_uno_light",
                "Dormitorio uno Light", "", ""));
        assertEquals("Desk Light", DashboardEntities.label("light.desk_light", "Desk", "", "Desk Light"));
    }

    @Test public void hidesIndicatorsAndInternalSensorsButKeepsIndependentControls() {
        assertTrue(DashboardEntities.auxiliary("switch.garden_switch_led", "", ""));
        assertTrue(DashboardEntities.auxiliary("light.garden_2", "", "", "Indicator Light"));
        assertTrue(DashboardEntities.auxiliary("switch.garden_status", "config", ""));
        assertTrue(DashboardEntities.auxiliary("binary_sensor.lock_motor", "diagnostic", ""));
        assertTrue(DashboardEntities.auxiliary("binary_sensor.lock_low_battery", "", "battery"));
        assertFalse(DashboardEntities.auxiliary("light.desk_light", "", "", "Desk Light"));
        assertFalse(DashboardEntities.auxiliary("light.rgb_led", "", "", "Tira LED"));
        assertFalse(DashboardEntities.auxiliary("switch.garden_outlet", "", "outlet"));
        assertFalse(DashboardEntities.auxiliary("binary_sensor.front_door", "", "door"));
        assertFalse(DashboardEntities.auxiliary("sensor.room_temperature", "", "temperature"));
    }
    @Test public void usesRegisteredLightFunctionInsteadOfTheDisplayName() {
        assertFalse(DashboardEntities.auxiliary("light.status_light", "", "",
                "Status Light", "Light", "light"));
        assertTrue(DashboardEntities.auxiliary("light.module_2", "", "",
                "Lámpara", "Indicator light", "indicator_light"));
        assertTrue(DashboardEntities.auxiliary("light.module_3", "config", "",
                "Luz piloto", "Light", "light"));
    }

    @Test public void keepsSmokeAlarmsButDoesNotGuessFromTheirNames() {
        assertTrue(DashboardEntities.smoke("binary_sensor.detector", "smoke"));
        assertFalse(DashboardEntities.smoke("binary_sensor.smoke_battery", "battery"));
        assertFalse(DashboardEntities.smoke("binary_sensor.smoke", ""));
        assertFalse(DashboardEntities.auxiliary("binary_sensor.detector", "diagnostic", "smoke"));
    }
}
