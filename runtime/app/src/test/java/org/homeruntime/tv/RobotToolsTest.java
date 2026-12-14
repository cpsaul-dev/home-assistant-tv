package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.time.LocalTime;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public final class RobotToolsTest {
    @Test
    public void persistsWeeklyScheduleForTheCorrectRobot() throws Exception {
        var schedule = new RobotSchedule(LocalTime.of(7, 45), List.of("sun", "mon"), false);
        var config = schedule.config("vacuum.tomasa", "Tomasa");
        assertEquals("casa_robot_schedule_tomasa", config.getString("id"));
        assertEquals("07:45:00", config.getJSONArray("trigger").getJSONObject(0).getString("at"));
        assertEquals("mon", config.getJSONArray("condition").getJSONObject(0).getJSONArray("weekday").getString(0));
        assertEquals("vacuum.start", config.getJSONArray("action").getJSONObject(0).getString("service"));
        assertEquals(schedule, RobotSchedule.read(config, "vacuum.tomasa"));
        var updated = new RobotSchedule(LocalTime.of(20, 15), List.of("sat"), true);
        config.put("alias", "Fin de semana");
        updated.update(config);
        assertEquals(updated, RobotSchedule.read(config, "vacuum.tomasa"));
        assertEquals("Fin de semana", config.getString("alias"));
        assertThrows(JSONException.class, () -> RobotSchedule.read(config, "vacuum.another_robot"));
        assertThrows(JSONException.class, () -> RobotSchedule.read(config.put("description", "User automation"),
                "vacuum.tomasa"));
    }

    @Test
    public void matchesCleaningMetricsToRealHistoryMapIndexes() throws Exception {
        var camera = new JSONObject("""
                {"entity_id":"camera.tomasa_map","attributes":{"cleaning_history_picture":{
                  "Older run":"/api/camera_history_map_proxy/camera.tomasa_map?token=test&index=2&v=100",
                  "Latest run":"/api/camera_history_map_proxy/camera.tomasa_map?token=test&index=1&v=300",
                  "Other device":"/api/camera_history_map_proxy/camera.other_map?token=test&index=1&v=800"
                }}}
                """);
        var sensor = new JSONObject("""
                {"attributes":{"old":{"timestamp":100,"cleaned_area":"27 m²","cleaning_time":"18 min","completed":true},
                  "latest":{"timestamp":300,"completed":false},"no map":{"timestamp":200,"cleaned_area":"3 m²"},
                  "friendly_name":"Tomasa history"}}
                """);
        var runs = RobotCleaningHistory.read(camera, sensor);
        assertEquals(3, runs.size());
        assertEquals(new RobotCleaningHistory.Run(300, 1, "", "", false), runs.get(0));
        assertEquals(new RobotCleaningHistory.Run(200, 0, "3 m²", "", null), runs.get(1));
        assertEquals(new RobotCleaningHistory.Run(100, 2, "27 m²", "18 min", true), runs.get(2));
        assertEquals(2, RobotCleaningHistory.read(camera, null).size());
        assertEquals(0, RobotCleaningHistory.read(null, sensor).get(0).mapIndex());
    }
}
