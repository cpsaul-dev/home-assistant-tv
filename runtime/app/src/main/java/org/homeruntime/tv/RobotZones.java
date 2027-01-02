package org.homeruntime.tv;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Restricted areas of a Dreame robot map, read from the map camera attributes and written back with
 * {@code dreame_vacuum.vacuum_set_restricted_zone}.
 *
 * <p>Dreame stores no-go zones as rectangles aligned with the robot axes, so a zone that follows a
 * piece of furniture standing at an angle cannot be stored as a zone. Virtual walls are plain lines at
 * any angle. Hogar therefore saves its turnable zones as four walls that close a rectangle, and reads
 * four walls closing a rectangle back as one zone. Coordinates are robot millimetres.
 */
final class RobotZones {
    private RobotZones() {}

    record Wall(int x0, int y0, int x1, int y1) {
        JSONArray json() {
            return new JSONArray().put(x0).put(y0).put(x1).put(y1);
        }
    }

    /** Axis aligned rectangle as Dreame stores no-go and no-mop zones. */
    record Rect(int left, int top, int right, int bottom) {
        static Rect of(int x0, int y0, int x1, int y1) {
            return new Rect(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
        }

        JSONArray json() {
            return new JSONArray().put(left).put(top).put(right).put(bottom);
        }

        Box box() {
            return new Box((left + right) / 2.0, (top + bottom) / 2.0, (right - left) / 2.0, (bottom - top) / 2.0, 0);
        }
    }

    /** Rectangle turned by {@code angle} radians around its centre. */
    record Box(double cx, double cy, double halfWidth, double halfHeight, double angle) {
        static final double MIN_HALF = 50;

        Box {
            halfWidth = Math.max(MIN_HALF, halfWidth);
            halfHeight = Math.max(MIN_HALF, halfHeight);
        }

        /** Corners in drawing order, rounded once so consecutive walls share exact end points. */
        int[][] corners() {
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double[][] local = {{-halfWidth, -halfHeight}, {halfWidth, -halfHeight}, {halfWidth, halfHeight}, {-halfWidth, halfHeight}};
            int[][] result = new int[4][2];
            for (int i = 0; i < 4; i++) {
                result[i][0] = (int) Math.round(cx + local[i][0] * cos - local[i][1] * sin);
                result[i][1] = (int) Math.round(cy + local[i][0] * sin + local[i][1] * cos);
            }
            return result;
        }

        List<Wall> walls() {
            var corners = corners();
            var walls = new ArrayList<Wall>(4);
            for (int i = 0; i < 4; i++) {
                int[] from = corners[i];
                int[] to = corners[(i + 1) % 4];
                walls.add(new Wall(from[0], from[1], to[0], to[1]));
            }
            return walls;
        }

        boolean contains(double x, double y) {
            double dx = x - cx;
            double dy = y - cy;
            double cos = Math.cos(-angle);
            double sin = Math.sin(-angle);
            double lx = dx * cos - dy * sin;
            double ly = dx * sin + dy * cos;
            return Math.abs(lx) <= halfWidth && Math.abs(ly) <= halfHeight;
        }

        Box moved(double dx, double dy) {
            return new Box(cx + dx, cy + dy, halfWidth, halfHeight, angle);
        }

        Box resized(double width, double height) {
            return new Box(cx, cy, width, height, angle);
        }

        Box turned(double radians) {
            return new Box(cx, cy, halfWidth, halfHeight, radians);
        }
    }

    /** Maps robot millimetres to pixels of the map image that Home Assistant serves. */
    record Calibration(double ox, double oy, double xx, double xy, double yx, double yy) {
        static Calibration read(JSONArray points) {
            if (points == null || points.length() < 3) return null;
            double[][] vacuum = new double[3][];
            double[][] map = new double[3][];
            for (int i = 0; i < 3; i++) {
                var point = points.optJSONObject(i);
                var v = point == null ? null : point.optJSONObject("vacuum");
                var m = point == null ? null : point.optJSONObject("map");
                if (v == null || m == null) return null;
                vacuum[i] = new double[]{v.optDouble("x", Double.NaN), v.optDouble("y", Double.NaN)};
                map[i] = new double[]{m.optDouble("x", Double.NaN), m.optDouble("y", Double.NaN)};
            }
            // Solve map = origin + vx * ex + vy * ey from three points.
            double ax = vacuum[1][0] - vacuum[0][0];
            double ay = vacuum[1][1] - vacuum[0][1];
            double bx = vacuum[2][0] - vacuum[0][0];
            double by = vacuum[2][1] - vacuum[0][1];
            double det = ax * by - ay * bx;
            if (!Double.isFinite(det) || Math.abs(det) < 1e-6) return null;
            double[] ex = new double[2];
            double[] ey = new double[2];
            for (int axis = 0; axis < 2; axis++) {
                double du = map[1][axis] - map[0][axis];
                double dv = map[2][axis] - map[0][axis];
                ex[axis] = (du * by - dv * ay) / det;
                ey[axis] = (dv * ax - du * bx) / det;
            }
            double ox = map[0][0] - vacuum[0][0] * ex[0] - vacuum[0][1] * ey[0];
            double oy = map[0][1] - vacuum[0][0] * ex[1] - vacuum[0][1] * ey[1];
            var result = new Calibration(ox, oy, ex[0], ex[1], ey[0], ey[1]);
            return result.valid() ? result : null;
        }

        private boolean valid() {
            double det = xx * yy - xy * yx;
            return Double.isFinite(ox) && Double.isFinite(oy) && Double.isFinite(det) && Math.abs(det) > 1e-9;
        }

        double[] toImage(double x, double y) {
            return new double[]{ox + x * xx + y * yx, oy + x * xy + y * yy};
        }

        double[] toRobot(double px, double py) {
            double det = xx * yy - xy * yx;
            double dx = px - ox;
            double dy = py - oy;
            return new double[]{(dx * yy - dy * yx) / det, (dy * xx - dx * xy) / det};
        }

        /** Image pixels per robot millimetre. */
        double scale() {
            return Math.sqrt(Math.abs(xx * yy - xy * yx));
        }
    }

    /** Everything restricted on the map, split into what Hogar edits and what it only keeps. */
    record Snapshot(Calibration calibration, List<Wall> walls, List<Box> boxes, List<Rect> zones, List<Rect> noMops) {
        boolean editable() {
            return calibration != null;
        }
    }

    static Snapshot read(JSONObject attributes) {
        if (attributes == null) return new Snapshot(null, List.of(), List.of(), List.of(), List.of());
        var walls = new ArrayList<Wall>();
        var listed = attributes.optJSONArray("virtual_walls");
        for (int i = 0; listed != null && i < listed.length(); i++) {
            var wall = wall(listed.opt(i));
            if (wall != null) walls.add(wall);
        }
        var boxes = new ArrayList<Box>();
        var loose = groupBoxes(walls, boxes);
        return new Snapshot(Calibration.read(attributes.optJSONArray("calibration_points")), loose, boxes,
                rects(attributes.optJSONArray("no_go_areas")), rects(attributes.optJSONArray("no_mopping_areas")));
    }

    static JSONObject serviceData(String vacuum, List<Wall> walls, List<Box> boxes, List<Rect> zones, List<Rect> noMops)
            throws JSONException {
        var lines = new JSONArray();
        for (var wall : walls) lines.put(wall.json());
        for (var box : boxes) for (var wall : box.walls()) lines.put(wall.json());
        var rects = new JSONArray();
        for (var zone : zones) rects.put(zone.json());
        var mops = new JSONArray();
        for (var zone : noMops) mops.put(zone.json());
        return new JSONObject().put("entity_id", vacuum).put("walls", lines).put("zones", rects).put("no_mops", mops);
    }

    private static Wall wall(Object value) {
        if (value instanceof JSONObject object) {
            if (!object.has("x0") || !object.has("y0") || !object.has("x1") || !object.has("y1")) return null;
            return new Wall(object.optInt("x0"), object.optInt("y0"), object.optInt("x1"), object.optInt("y1"));
        }
        if (value instanceof JSONArray array && array.length() >= 4) {
            return new Wall(array.optInt(0), array.optInt(1), array.optInt(2), array.optInt(3));
        }
        return null;
    }

    private static List<Rect> rects(JSONArray listed) {
        var result = new ArrayList<Rect>();
        for (int i = 0; listed != null && i < listed.length(); i++) {
            var value = listed.opt(i);
            if (value instanceof JSONObject area) {
                if (!area.has("x0") || !area.has("y0")) continue;
                // Dreame areas list four corners; the first and third are opposite.
                String x = area.has("x2") ? "x2" : "x1";
                String y = area.has("y2") ? "y2" : "y1";
                result.add(Rect.of(area.optInt("x0"), area.optInt("y0"), area.optInt(x), area.optInt(y)));
            } else if (value instanceof JSONArray array && array.length() >= 4) {
                result.add(Rect.of(array.optInt(0), array.optInt(1), array.optInt(2), array.optInt(3)));
            }
        }
        return result;
    }

    /** Moves every set of four walls that closes a rectangle into {@code boxes}; returns the other walls. */
    static List<Wall> groupBoxes(List<Wall> walls, List<Box> boxes) {
        var remaining = new ArrayList<>(walls);
        boolean found = true;
        while (found) {
            found = false;
            for (int i = 0; i < remaining.size() && !found; i++) {
                var chain = chain(remaining, i);
                if (chain == null) continue;
                var box = rectangle(chain);
                if (box == null) continue;
                for (var wall : chain) remaining.remove(wall);
                boxes.add(box);
                found = true;
            }
        }
        return remaining;
    }

    private static List<Wall> chain(List<Wall> walls, int start) {
        var chain = new ArrayList<Wall>(4);
        var first = walls.get(start);
        chain.add(first);
        int[] end = {first.x1(), first.y1()};
        for (int step = 0; step < 3; step++) {
            Wall next = null;
            for (var wall : walls) {
                if (chain.contains(wall)) continue;
                if (wall.x0() == end[0] && wall.y0() == end[1]) {
                    next = wall;
                    end = new int[]{wall.x1(), wall.y1()};
                    break;
                }
                if (wall.x1() == end[0] && wall.y1() == end[1]) {
                    next = wall;
                    end = new int[]{wall.x0(), wall.y0()};
                    break;
                }
            }
            if (next == null) return null;
            chain.add(next);
        }
        return end[0] == first.x0() && end[1] == first.y0() ? chain : null;
    }

    private static Box rectangle(List<Wall> chain) {
        // Walk the corners in order.
        var points = new ArrayList<double[]>(4);
        var first = chain.get(0);
        points.add(new double[]{first.x0(), first.y0()});
        double[] at = {first.x1(), first.y1()};
        points.add(at);
        for (int i = 1; i < 3; i++) {
            var wall = chain.get(i);
            at = wall.x0() == (int) at[0] && wall.y0() == (int) at[1]
                    ? new double[]{wall.x1(), wall.y1()} : new double[]{wall.x0(), wall.y0()};
            points.add(at);
        }
        double[] a = points.get(0);
        double[] b = points.get(1);
        double[] c = points.get(2);
        double[] d = points.get(3);
        double abx = b[0] - a[0];
        double aby = b[1] - a[1];
        double bcx = c[0] - b[0];
        double bcy = c[1] - b[1];
        double ab = Math.hypot(abx, aby);
        double bc = Math.hypot(bcx, bcy);
        if (ab < 1 || bc < 1) return null;
        // Rectangle: right angle at b and opposite sides equal, with a tolerance for rounding.
        if (Math.abs(abx * bcx + aby * bcy) / (ab * bc) > 0.02) return null;
        if (Math.abs(Math.hypot(d[0] - c[0], d[1] - c[1]) - ab) > 3) return null;
        if (Math.abs(Math.hypot(a[0] - d[0], a[1] - d[1]) - bc) > 3) return null;
        double cx = (a[0] + b[0] + c[0] + d[0]) / 4;
        double cy = (a[1] + b[1] + c[1] + d[1]) / 4;
        return new Box(cx, cy, ab / 2, bc / 2, Math.atan2(aby, abx));
    }
}
