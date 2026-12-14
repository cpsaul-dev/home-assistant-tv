package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.Map;
import org.json.JSONObject;
import org.junit.Test;

public final class RobotWaterTest {
    @Test
    public void preservesTheSettingOptionsAndReadsTheActualPosition() throws Exception {
        var setting = new JSONObject("""
                {"entity_id":"select.robot_mop_pad_humidity","state":"moist",
                 "attributes":{"options":["slightly_dry","moist","wet"]}}
                """);
        var robot = new RobotVacuum.Details(new JSONObject(), List.of(), true, Map.of("mop_pad_humidity", setting));
        assertEquals(setting, robot.waterSetting());
        var stops = RobotVacuum.waterStops(setting);
        assertEquals(List.of("slightly_dry", "moist", "wet"), stops);
        assertEquals(1, RobotVacuum.waterPosition(setting, stops));
        setting.put("state", "unavailable");
        assertNull(robot.waterSetting());
    }

    @Test
    public void usesNumericLimitsAndStepsReportedByHomeAssistant() throws Exception {
        var setting = new JSONObject("""
                {"entity_id":"number.robot_wetness_level","state":"3.0",
                 "attributes":{"min":2,"max":4,"step":0.5}}
                """);
        var stops = RobotVacuum.waterStops(setting);
        assertEquals(List.of("2", "2.5", "3", "3.5", "4"), stops);
        assertEquals(2, RobotVacuum.waterPosition(setting, stops));
    }
}
