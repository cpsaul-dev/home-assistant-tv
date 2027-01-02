package org.homeruntime.tv.robot.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * Draws the robot map with its restricted areas and lets the person move, resize and turn one
 * selected area. The view knows nothing about Home Assistant: the owner gives it shapes in image
 * pixels through {@link Model} and reads them back the same way.
 */
@android.annotation.SuppressLint("ViewConstructor") // Created in code with its theme colours only.
public final class RobotZoneEditorView extends View {
    /** A shape in image pixels. Boxes turn around their centre by {@code angle} radians. */
    public record Shape(Kind kind, float cx, float cy, float halfWidth, float halfHeight, float angle,
                        float x0, float y0, float x1, float y1) {
        public enum Kind { BOX, WALL, ZONE, NO_MOP }

        public static Shape box(float cx, float cy, float halfWidth, float halfHeight, float angle) {
            return new Shape(Kind.BOX, cx, cy, halfWidth, halfHeight, angle, 0, 0, 0, 0);
        }

        public static Shape line(float x0, float y0, float x1, float y1) {
            return new Shape(Kind.WALL, 0, 0, 0, 0, 0, x0, y0, x1, y1);
        }

        public static Shape rect(Kind kind, float left, float top, float right, float bottom) {
            return new Shape(kind, 0, 0, 0, 0, 0, left, top, right, bottom);
        }
    }

    public interface Model {
        int count();
        Shape shape(int index);
        void replace(int index, Shape shape);
        /** Shapes the person cannot select, such as no-mop zones kept as they are. */
        default boolean locked(int index) {
            return shape(index).kind() == Shape.Kind.NO_MOP;
        }
    }

    public enum Mode { MOVE, SIZE, TURN }

    private static final float MIN_HALF_PX = 3f;
    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mute = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final RectF area = new RectF();
    private final Path outline = new Path();
    private final float density;
    private Bitmap map;
    private Model model;
    private int selected = -1;
    private Mode mode = Mode.MOVE;
    private Runnable changed = () -> {};
    private float fit = 1f;
    private float scale = 1f;
    private float left;
    private float top;
    private float zoom = 1f;
    private float focusX;
    private float focusY;
    private static final float MAX_ZOOM = 4f;
    // Touch state.
    private int dragging;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private static final int DRAG_NONE = 0;
    private static final int DRAG_MOVE = 1;
    private static final int DRAG_CORNER = 2;
    private static final int DRAG_TURN = 3;

    public RobotZoneEditorView(Context context, int accent, int danger, int surface) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor((danger & 0x00ffffff) | 0x47000000);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2.5f * density);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(danger);
        handle.setColor(accent);
        handleRing.setStyle(Paint.Style.STROKE);
        handleRing.setStrokeWidth(2.5f * density);
        handleRing.setColor(surface);
        mute.setStyle(Paint.Style.STROKE);
        mute.setStrokeWidth(1.5f * density);
        mute.setColor((accent & 0x00ffffff) | 0x80000000);
        mute.setPathEffect(new DashPathEffect(new float[]{4 * density, 4 * density}, 0));
        setFocusable(true);
        setFocusableInTouchMode(false);
    }

    public void show(Bitmap bitmap, Model shapes) {
        map = bitmap;
        model = shapes;
        selected = -1;
        zoom = 1f;
        focusX = bitmap.getWidth() / 2f;
        focusY = bitmap.getHeight() / 2f;
        layoutMap();
        invalidate();
    }

    public void setOnChanged(Runnable listener) {
        changed = listener;
    }

    public int selected() {
        return selected;
    }

    public void select(int index) {
        selected = model != null && index >= 0 && index < model.count() && !model.locked(index) ? index : -1;
        mode = Mode.MOVE;
        frameSelection();
        invalidate();
        changed.run();
    }

    public Mode mode() {
        return mode;
    }

    /** Centre of the visible map in image pixels, used to place a new area. */
    public float[] centre() {
        return map == null ? new float[]{0, 0} : new float[]{focusX, focusY};
    }

    /** Zooms in on a selected area so its handles do not cover it, and back out when nothing is selected. */
    private void frameSelection() {
        if (map == null || model == null) return;
        if (selected < 0) {
            zoom = 1f;
            focusX = map.getWidth() / 2f;
            focusY = map.getHeight() / 2f;
        } else if (model.shape(selected).kind() == Shape.Kind.BOX) {
            var box = model.shape(selected);
            float diagonal = 2f * (float) Math.hypot(box.halfWidth(), box.halfHeight());
            float room = 0.3f * Math.min(getWidth(), getHeight());
            zoom = fit <= 0 || diagonal <= 0 ? 1f : Math.max(1f, Math.min(MAX_ZOOM, room / (diagonal * fit)));
            focusX = box.cx();
            focusY = box.cy();
        }
        layoutMap();
    }

    /** Image pixels per view pixel, so a new area can be given a sensible size on screen. */
    public float imagePerViewPixel() {
        return 1f / scale;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        layoutMap();
    }

    private void layoutMap() {
        if (map == null || getWidth() == 0 || getHeight() == 0) return;
        fit = Math.min(getWidth() / (float) map.getWidth(), getHeight() / (float) map.getHeight());
        scale = fit * zoom;
        left = getWidth() / 2f - focusX * scale;
        top = getHeight() / 2f - focusY * scale;
    }

    private float vx(float x) {
        return left + x * scale;
    }

    private float vy(float y) {
        return top + y * scale;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (map == null || model == null) return;
        bounds.set(left, top, left + map.getWidth() * scale, top + map.getHeight() * scale);
        canvas.drawBitmap(map, null, bounds, image);
        for (int i = 0; i < model.count(); i++) drawShape(canvas, model.shape(i), i == selected);
        if (selected >= 0 && selected < model.count() && model.shape(selected).kind() == Shape.Kind.BOX) {
            drawHandles(canvas, model.shape(selected));
        }
    }

    private void drawShape(Canvas canvas, Shape shape, boolean chosen) {
        switch (shape.kind()) {
            case WALL -> canvas.drawLine(vx(shape.x0()), vy(shape.y0()), vx(shape.x1()), vy(shape.y1()), stroke);
            case ZONE, NO_MOP -> {
                var rect = area;
                rect.set(vx(Math.min(shape.x0(), shape.x1())), vy(Math.min(shape.y0(), shape.y1())),
                        vx(Math.max(shape.x0(), shape.x1())), vy(Math.max(shape.y0(), shape.y1())));
                if (shape.kind() == Shape.Kind.NO_MOP) {
                    canvas.drawRect(rect, mute);
                } else {
                    canvas.drawRect(rect, fill);
                    canvas.drawRect(rect, stroke);
                }
            }
            case BOX -> {
                var path = boxPath(shape);
                canvas.drawPath(path, fill);
                canvas.drawPath(path, stroke);
            }
        }
        if (chosen && shape.kind() != Shape.Kind.BOX) {
            float[] c = centreOf(shape);
            canvas.drawCircle(vx(c[0]), vy(c[1]), 7 * density, handle);
            canvas.drawCircle(vx(c[0]), vy(c[1]), 7 * density, handleRing);
        }
    }

    private Path boxPath(Shape shape) {
        var corners = corners(shape);
        var path = outline;
        path.reset();
        path.moveTo(vx(corners[0][0]), vy(corners[0][1]));
        for (int i = 1; i < 4; i++) path.lineTo(vx(corners[i][0]), vy(corners[i][1]));
        path.close();
        return path;
    }

    private void drawHandles(Canvas canvas, Shape box) {
        var corners = corners(box);
        float radius = 8 * density;
        for (var corner : corners) {
            canvas.drawCircle(vx(corner[0]), vy(corner[1]), mode == Mode.SIZE ? radius * 1.25f : radius, handle);
            canvas.drawCircle(vx(corner[0]), vy(corner[1]), mode == Mode.SIZE ? radius * 1.25f : radius, handleRing);
        }
        float[] knob = turnKnob(box);
        float[] edge = edgeMiddle(box);
        canvas.drawLine(vx(edge[0]), vy(edge[1]), knob[0], knob[1], handle);
        canvas.drawCircle(knob[0], knob[1], radius, handleRing);
        canvas.drawCircle(knob[0], knob[1], radius - 2 * density, mode == Mode.TURN ? handle : fill);
        canvas.drawCircle(vx(box.cx()), vy(box.cy()), (mode == Mode.MOVE ? 5 : 3) * density, handle);
    }

    static float[][] corners(Shape box) {
        float cos = (float) Math.cos(box.angle());
        float sin = (float) Math.sin(box.angle());
        float[][] local = {{-box.halfWidth(), -box.halfHeight()}, {box.halfWidth(), -box.halfHeight()},
                {box.halfWidth(), box.halfHeight()}, {-box.halfWidth(), box.halfHeight()}};
        float[][] result = new float[4][2];
        for (int i = 0; i < 4; i++) {
            result[i][0] = box.cx() + local[i][0] * cos - local[i][1] * sin;
            result[i][1] = box.cy() + local[i][0] * sin + local[i][1] * cos;
        }
        return result;
    }

    private float[] edgeMiddle(Shape box) {
        var corners = corners(box);
        return new float[]{(corners[0][0] + corners[1][0]) / 2f, (corners[0][1] + corners[1][1]) / 2f};
    }

    /** Turn knob in view pixels, a fixed distance outside the top edge. */
    private float[] turnKnob(Shape box) {
        float[] edge = edgeMiddle(box);
        float dx = edge[0] - box.cx();
        float dy = edge[1] - box.cy();
        float length = (float) Math.hypot(dx, dy);
        if (length < 1e-3f) {
            dx = 0;
            dy = -1;
            length = 1;
        }
        float out = 26 * density;
        return new float[]{vx(edge[0]) + dx / length * out, vy(edge[1]) + dy / length * out};
    }

    private static float[] centreOf(Shape shape) {
        return switch (shape.kind()) {
            case BOX -> new float[]{shape.cx(), shape.cy()};
            default -> new float[]{(shape.x0() + shape.x1()) / 2f, (shape.y0() + shape.y1()) / 2f};
        };
    }

    // Touch.

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (map == null || model == null) return super.onTouchEvent(event);
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = x;
                downY = y;
                lastX = x;
                lastY = y;
                dragging = grab(x, y);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(dragging != DRAG_NONE);
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (dragging != DRAG_NONE) drag(x, y);
                lastX = x;
                lastY = y;
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (dragging == DRAG_NONE && Math.hypot(x - downX, y - downY) < 12 * density) {
                    select(hit(x, y));
                    performClick();
                } else if (dragging != DRAG_NONE) {
                    changed.run();
                }
                dragging = DRAG_NONE;
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                dragging = DRAG_NONE;
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    private int grab(float x, float y) {
        if (selected < 0 || selected >= model.count()) return DRAG_NONE;
        var shape = model.shape(selected);
        if (shape.kind() != Shape.Kind.BOX) return DRAG_NONE;
        // The nearest handle wins, so a small area can still be moved from its middle.
        int best = DRAG_NONE;
        double nearest = 22 * density;
        float[] knob = turnKnob(shape);
        double distance = Math.hypot(x - knob[0], y - knob[1]);
        if (distance < nearest) {
            best = DRAG_TURN;
            nearest = distance;
        }
        for (var corner : corners(shape)) {
            distance = Math.hypot(x - vx(corner[0]), y - vy(corner[1]));
            if (distance < nearest) {
                best = DRAG_CORNER;
                nearest = distance;
            }
        }
        if (insideBox(shape, (x - left) / scale, (y - top) / scale, 6 * density / scale)) {
            distance = Math.hypot(x - vx(shape.cx()), y - vy(shape.cy()));
            if (best == DRAG_NONE || distance < nearest) best = DRAG_MOVE;
        }
        return best;
    }

    private void drag(float x, float y) {
        var shape = model.shape(selected);
        float ix = (x - left) / scale;
        float iy = (y - top) / scale;
        Shape next = switch (dragging) {
            case DRAG_MOVE -> Shape.box(shape.cx() + (x - lastX) / scale, shape.cy() + (y - lastY) / scale,
                    shape.halfWidth(), shape.halfHeight(), shape.angle());
            case DRAG_CORNER -> {
                float dx = ix - shape.cx();
                float dy = iy - shape.cy();
                float cos = (float) Math.cos(-shape.angle());
                float sin = (float) Math.sin(-shape.angle());
                yield Shape.box(shape.cx(), shape.cy(), Math.max(MIN_HALF_PX, Math.abs(dx * cos - dy * sin)),
                        Math.max(MIN_HALF_PX, Math.abs(dx * sin + dy * cos)), shape.angle());
            }
            case DRAG_TURN -> Shape.box(shape.cx(), shape.cy(), shape.halfWidth(), shape.halfHeight(),
                    (float) (Math.atan2(iy - shape.cy(), ix - shape.cx()) + Math.PI / 2));
            default -> shape;
        };
        model.replace(selected, next);
        invalidate();
    }

    private int hit(float x, float y) {
        float ix = (x - left) / scale;
        float iy = (y - top) / scale;
        float tolerance = 14 * density / scale;
        // Topmost first, so the newest area wins.
        for (int i = model.count() - 1; i >= 0; i--) {
            if (model.locked(i)) continue;
            var shape = model.shape(i);
            boolean inside = switch (shape.kind()) {
                case BOX -> insideBox(shape, ix, iy, tolerance);
                case WALL -> distanceToSegment(ix, iy, shape) < tolerance;
                case ZONE -> ix >= Math.min(shape.x0(), shape.x1()) - tolerance && ix <= Math.max(shape.x0(), shape.x1()) + tolerance
                        && iy >= Math.min(shape.y0(), shape.y1()) - tolerance && iy <= Math.max(shape.y0(), shape.y1()) + tolerance;
                default -> false;
            };
            if (inside) return i;
        }
        return -1;
    }

    private static boolean insideBox(Shape box, float x, float y, float tolerance) {
        float dx = x - box.cx();
        float dy = y - box.cy();
        float cos = (float) Math.cos(-box.angle());
        float sin = (float) Math.sin(-box.angle());
        return Math.abs(dx * cos - dy * sin) <= box.halfWidth() + tolerance
                && Math.abs(dx * sin + dy * cos) <= box.halfHeight() + tolerance;
    }

    private static float distanceToSegment(float x, float y, Shape wall) {
        float dx = wall.x1() - wall.x0();
        float dy = wall.y1() - wall.y0();
        float length = dx * dx + dy * dy;
        float t = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - wall.x0()) * dx + (y - wall.y0()) * dy) / length));
        return (float) Math.hypot(x - (wall.x0() + t * dx), y - (wall.y0() + t * dy));
    }

    // Remote control: OK changes what the arrows do, the arrows move, resize or turn.

    public void nextMode() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        invalidate();
        changed.run();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (model == null || map == null) return super.onKeyDown(keyCode, event);
        boolean box = selected >= 0 && selected < model.count() && model.shape(selected).kind() == Shape.Kind.BOX;
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (box) {
                nextMode();
            } else {
                selectNext();
            }
            return true;
        }
        int dx = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = keyCode == KeyEvent.KEYCODE_DPAD_UP ? -1 : keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (!box || dx == 0 && dy == 0) return super.onKeyDown(keyCode, event);
        var shape = model.shape(selected);
        float step = Math.max(1f, 6 * density / scale) * (event.getRepeatCount() > 3 ? 3 : 1);
        Shape next = switch (mode) {
            case MOVE -> Shape.box(shape.cx() + dx * step, shape.cy() + dy * step, shape.halfWidth(), shape.halfHeight(), shape.angle());
            case SIZE -> Shape.box(shape.cx(), shape.cy(), Math.max(MIN_HALF_PX, shape.halfWidth() + dx * step / 2),
                    Math.max(MIN_HALF_PX, shape.halfHeight() - dy * step / 2), shape.angle());
            case TURN -> Shape.box(shape.cx(), shape.cy(), shape.halfWidth(), shape.halfHeight(),
                    shape.angle() + (float) Math.toRadians((dx != 0 ? dx : dy) * (event.getRepeatCount() > 3 ? 5 : 1)));
        };
        model.replace(selected, next);
        invalidate();
        changed.run();
        return true;
    }

    private void selectNext() {
        if (model.count() == 0) return;
        for (int step = 1; step <= model.count(); step++) {
            int index = (selected + step) % model.count();
            if (!model.locked(index)) {
                select(index);
                return;
            }
        }
    }
}
