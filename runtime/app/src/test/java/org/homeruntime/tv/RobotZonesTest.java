package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

public final class RobotZonesTest {
    // Attributes as Dreame Vacuum 2.0.5 publishes them on the map camera (real values, 80 px per metre).
    private static final String CALIBRATION = """
            [{"vacuum":{"x":0,"y":0},"map":{"x":286,"y":609}},
             {"vacuum":{"x":1000,"y":0},"map":{"x":366,"y":609}},
             {"vacuum":{"x":0,"y":1000},"map":{"x":286,"y":529}}]
            """;

    @Test
    public void calibrationMapsRobotMillimetresToImagePixelsAndBack() throws Exception {
        var calibration = RobotZones.Calibration.read(new org.json.JSONArray(CALIBRATION));
        assertNotNull(calibration);
        double[] image = calibration.toImage(4525, 2125);
        assertEquals(286 + 4525 * 0.08, image[0], 1e-6);
        assertEquals(609 - 2125 * 0.08, image[1], 1e-6);
        double[] robot = calibration.toRobot(image[0], image[1]);
        assertEquals(4525, robot[0], 1e-6);
        assertEquals(2125, robot[1], 1e-6);
        assertEquals(0.08, calibration.scale(), 1e-9);
    }

    @Test
    public void missingCalibrationIsNotEditable() throws Exception {
        var snapshot = RobotZones.read(new JSONObject("{\"calibration_points\":null,\"virtual_walls\":[]}"));
        assertNull(snapshot.calibration());
        assertTrue(!snapshot.editable());
    }

    @Test
    public void fourClosingWallsAreReadBackAsOneTurnedArea() throws Exception {
        var box = new RobotZones.Box(4525, 2125, 400, 250, Math.toRadians(17));
        var walls = new org.json.JSONArray();
        for (var wall : box.walls()) {
            walls.put(new JSONObject().put("x0", wall.x0()).put("y0", wall.y0()).put("x1", wall.x1()).put("y1", wall.y1()));
        }
        walls.put(new JSONObject("{\"x0\":0,\"y0\":0,\"x1\":500,\"y1\":300}"));
        var attributes = new JSONObject().put("calibration_points", new org.json.JSONArray(CALIBRATION))
                .put("virtual_walls", walls)
                .put("no_go_areas", new org.json.JSONArray("[{\"x0\":100,\"y0\":200,\"x1\":900,\"y1\":200,\"x2\":900,\"y2\":700,\"x3\":100,\"y3\":700}]"))
                .put("no_mopping_areas", new org.json.JSONArray());
        var snapshot = RobotZones.read(attributes);
        assertEquals(1, snapshot.walls().size());
        assertEquals(1, snapshot.boxes().size());
        var read = snapshot.boxes().get(0);
        assertEquals(4525, read.cx(), 1);
        assertEquals(2125, read.cy(), 1);
        assertEquals(800, 2 * Math.max(read.halfWidth(), read.halfHeight()), 2);
        assertEquals(500, 2 * Math.min(read.halfWidth(), read.halfHeight()), 2);
        assertEquals(new RobotZones.Rect(100, 200, 900, 700), snapshot.zones().get(0));
    }

    @Test
    public void theSquareAlreadyOnTomasaIsOneArea() throws Exception {
        var walls = new org.json.JSONArray("""
                [{"x0":4075,"y0":1675,"x1":4975,"y1":1675},{"x0":4975,"y0":1675,"x1":4975,"y1":2575},
                 {"x0":4975,"y0":2575,"x1":4075,"y1":2575},{"x0":4075,"y0":2575,"x1":4075,"y1":1675}]
                """);
        var snapshot = RobotZones.read(new JSONObject().put("virtual_walls", walls));
        assertEquals(0, snapshot.walls().size());
        assertEquals(1, snapshot.boxes().size());
        assertEquals(450, snapshot.boxes().get(0).halfWidth(), 1e-6);
    }

    @Test
    public void serviceDataKeepsOtherAreasAndWritesBoxesAsFourWalls() throws Exception {
        var box = new RobotZones.Box(1000, 1000, 400, 250, Math.toRadians(30));
        var data = RobotZones.serviceData("vacuum.tomasa", List.of(new RobotZones.Wall(0, 0, 10, 10)), List.of(box),
                List.of(new RobotZones.Rect(1, 2, 3, 4)), List.of(new RobotZones.Rect(5, 6, 7, 8)));
        assertEquals("vacuum.tomasa", data.getString("entity_id"));
        assertEquals(5, data.getJSONArray("walls").length());
        assertEquals("[1,2,3,4]", data.getJSONArray("zones").getJSONArray(0).toString());
        assertEquals("[5,6,7,8]", data.getJSONArray("no_mops").getJSONArray(0).toString());
        // The four box walls share their end points so they read back as a closed rectangle.
        var walls = new ArrayList<RobotZones.Wall>();
        for (int i = 1; i < 5; i++) {
            var line = data.getJSONArray("walls").getJSONArray(i);
            walls.add(new RobotZones.Wall(line.getInt(0), line.getInt(1), line.getInt(2), line.getInt(3)));
        }
        var boxes = new ArrayList<RobotZones.Box>();
        assertEquals(0, RobotZones.groupBoxes(walls, boxes).size());
        assertEquals(Math.toRadians(30), boxes.get(0).angle(), 0.01);
    }

    @Test
    public void tinyBoxesKeepAMinimumSize() {
        var box = new RobotZones.Box(0, 0, 1, 1, 0);
        assertEquals(RobotZones.Box.MIN_HALF, box.halfWidth(), 0);
    }
}
