package org.homeruntime.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import java.util.List;

/** A quiet line chart in Hogar's navy, for one numeric sensor over a time window. */
final class HistoryChart extends View {
    record Point(long time, double value) {}

    private List<Point> points = List.of();
    private long start;
    private long end;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String[] labels = new String[0];
    private final Path path = new Path();
    private final Path area = new Path();

    HistoryChart(Context context) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        line.setColor(HomeVisual.NAVY);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * density);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        grid.setColor(0xffece3d6);
        grid.setStrokeWidth(density);
        label.setColor(HomeVisual.MUTED);
        label.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        dot.setColor(HomeVisual.NAVY);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setData(List<Point> points, long start, long end, String[] labels) {
        this.points = points;
        this.start = start;
        this.end = end;
        this.labels = labels;
        invalidate();
    }

    /** Min and max with a little air, so a flat line sits in the middle (pure, unit tested). */
    static double[] range(List<Point> points) {
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (var point : points) {
            low = Math.min(low, point.value());
            high = Math.max(high, point.value());
        }
        if (points.isEmpty()) return new double[] {0, 1};
        double pad = Math.max((high - low) * .12, Math.max(Math.abs(high) * .02, .5));
        return new double[] {low - pad, high + pad};
    }

    /** Average weighted by how long each value lasted (pure, unit tested). */
    static double timeWeightedMean(List<Point> points, long end) {
        double total = 0;
        long span = 0;
        for (int i = 0; i < points.size(); i++) {
            long until = i + 1 < points.size() ? points.get(i + 1).time() : end;
            long duration = Math.max(0, until - points.get(i).time());
            total += points.get(i).value() * duration;
            span += duration;
        }
        return span == 0 ? points.get(points.size() - 1).value() : total / span;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        float density = getResources().getDisplayMetrics().density;
        fill.setShader(new LinearGradient(0, 8 * density, 0, height - 22 * density, 0x2e23395b, 0x0023395b,
                Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float left = 4 * density;
        float right = getWidth() - 4 * density;
        float top = 8 * density;
        float bottom = getHeight() - 22 * density;
        for (int i = 0; i < 3; i++) {
            float y = top + (bottom - top) * i / 2f;
            canvas.drawLine(left, y, right, y, grid);
        }
        for (int i = 0; i < labels.length; i++) {
            float x = left + (right - left) * i / Math.max(1, labels.length - 1);
            label.setTextAlign(i == 0 ? Paint.Align.LEFT : i == labels.length - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(labels[i], x, getHeight() - 4 * density, label);
        }
        if (points.size() < 2 || end <= start) return;
        double[] range = range(points);
        path.reset();
        float lastY = 0;
        for (int i = 0; i < points.size(); i++) {
            var point = points.get(i);
            float x = left + (right - left) * (Math.max(start, point.time()) - start) / (float) (end - start);
            float y = (float) (bottom - (bottom - top) * (point.value() - range[0]) / (range[1] - range[0]));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
            lastY = y;
        }
        path.lineTo(right, lastY);
        area.set(path);
        area.lineTo(right, bottom);
        area.lineTo(left + (right - left) * (Math.max(start, points.get(0).time()) - start) / (float) (end - start), bottom);
        area.close();
        canvas.drawPath(area, fill);
        canvas.drawPath(path, line);
        canvas.drawCircle(right, lastY, 4 * density, dot);
    }
}
