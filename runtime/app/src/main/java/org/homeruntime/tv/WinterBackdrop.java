package org.homeruntime.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

final class WinterBackdrop extends View {
    private static final int PARTICLES = 28;
    private Bitmap photo;
    private final boolean motion;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF photoBounds = new RectF();
    private final float[] positions = new float[PARTICLES * 3];
    private long previousFrame;
    private double elapsed;

    WinterBackdrop(Context context) {
        this(context, R.drawable.nordic_house, true);
    }

    WinterBackdrop(Context context, int image, boolean motion) {
        super(context);
        this.motion = motion;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setImage(image);
        if (motion) {
            Random random = new Random(58);
            for (int i = 0; i < positions.length; i++) positions[i] = random.nextFloat();
        }
    }

    void setImage(int image) {
        photo = BitmapFactory.decodeResource(getResources(), image);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        boolean effects = motion && ValueAnimator.areAnimatorsEnabled();
        boolean animated = effects && isShown() && hasWindowFocus() && getWindowVisibility() == VISIBLE;
        long now = SystemClock.uptimeMillis();
        if (animated && previousFrame != 0) elapsed += Math.min(now - previousFrame, 64L) / 1000.0;
        previousFrame = animated ? now : 0;
        double time = elapsed;
        float drift = effects ? (float) Math.sin(time / 15) : 0f;
        float scale = Math.max(width / photo.getWidth(), height / photo.getHeight()) * (motion ? 1.035f : 1f);
        float bitmapWidth = photo.getWidth() * scale;
        float bitmapHeight = photo.getHeight() * scale;
        float left = (width - bitmapWidth) * 0.5f + width * drift * 0.012f;
        float top = (height - bitmapHeight) * 0.5f;
        photoBounds.set(left, top, left + bitmapWidth, top + bitmapHeight);
        paint.setAlpha(255);
        canvas.drawBitmap(photo, null, photoBounds, paint);
        canvas.drawColor(0x86202b40);

        if (effects) {
            paint.setColor(Color.WHITE);
            for (int i = 0; i < positions.length; i += 3) {
                float depth = positions[i + 2];
                double fall = (positions[i + 1] + time * (0.008 + depth * 0.015)) % 1;
                float breeze = (float) Math.sin(time / 4 + i) * width * 0.025f;
                paint.setAlpha(60 + Math.round(115 * depth));
                canvas.drawCircle(positions[i] * width + breeze, (float) fall * height, 1 + 3 * depth, paint);
            }
            if (animated) postInvalidateDelayed(33);
        }
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        previousFrame = 0;
        if (visible) invalidate();
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        previousFrame = 0;
        invalidate();
    }
}
