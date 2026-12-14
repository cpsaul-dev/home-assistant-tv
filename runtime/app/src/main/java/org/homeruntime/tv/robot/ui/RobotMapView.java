package org.homeruntime.tv.robot.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import androidx.appcompat.widget.AppCompatImageView;

public final class RobotMapView extends AppCompatImageView {
    private static final float MAX_ZOOM = 4f;
    private static final float ZOOM_STEP = 1.5f;
    private final Matrix transform = new Matrix();
    private final GestureDetector drag;
    private final ScaleGestureDetector pinch;
    private Runnable zoomChanged = () -> {};
    private Bitmap map;
    private float zoom = 1f;
    private float offsetX;
    private float offsetY;

    public RobotMapView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        setClipToOutline(true);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector event) {
                zoomTo(zoom * event.getScaleFactor(), event.getFocusX(), event.getFocusY());
                return true;
            }
        });
        drag = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) {
                return true;
            }

            @Override public boolean onScroll(MotionEvent down, MotionEvent move, float distanceX, float distanceY) {
                if (zoom <= 1f || pinch.isInProgress()) return false;
                offsetX -= distanceX;
                offsetY -= distanceY;
                positionMap();
                return true;
            }
        });
    }

    public void setOnZoomChanged(Runnable listener) {
        zoomChanged = listener;
    }

    public void showMap(Bitmap bitmap) {
        map = bitmap;
        zoom = 1f;
        offsetX = 0f;
        offsetY = 0f;
        setImageBitmap(bitmap);
        positionMap();
        zoomChanged.run();
    }

    public boolean canZoomIn() {
        return map != null && zoom < MAX_ZOOM;
    }

    public boolean canZoomOut() {
        return map != null && zoom > 1f;
    }

    public void zoom(boolean increase) {
        zoomTo(increase ? zoom * ZOOM_STEP : zoom / ZOOM_STEP, getWidth() / 2f, getHeight() / 2f);
    }

    private void zoomTo(float desired, float anchorX, float anchorY) {
        float next = Math.max(1f, Math.min(MAX_ZOOM, desired));
        float ratio = next / zoom;
        offsetX = (offsetX + getWidth() / 2f - anchorX) * ratio - getWidth() / 2f + anchorX;
        offsetY = (offsetY + getHeight() / 2f - anchorY) * ratio - getHeight() / 2f + anchorY;
        zoom = next;
        positionMap();
        zoomChanged.run();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        positionMap();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (map == null) return super.onTouchEvent(event);
        pinch.onTouchEvent(event);
        drag.onTouchEvent(event);
        var parent = getParent();
        if (parent != null) {
            int action = event.getActionMasked();
            boolean interacting = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
            parent.requestDisallowInterceptTouchEvent(interacting && (zoom > 1f || event.getPointerCount() > 1));
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    private void positionMap() {
        if (map == null || getWidth() == 0 || getHeight() == 0) return;
        float scale = Math.min(getWidth() / (float) map.getWidth(), getHeight() / (float) map.getHeight()) * zoom;
        float freeX = getWidth() - map.getWidth() * scale;
        float freeY = getHeight() - map.getHeight() * scale;
        offsetX = constrain(offsetX, freeX);
        offsetY = constrain(offsetY, freeY);
        transform.setScale(scale, scale);
        transform.postTranslate(freeX / 2f + offsetX, freeY / 2f + offsetY);
        setImageMatrix(transform);
    }

    private static float constrain(float offset, float free) {
        float limit = Math.max(0f, -free / 2f);
        return Math.max(-limit, Math.min(limit, offset));
    }
}
