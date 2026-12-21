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
        photo = shaded(getResources(), image);
        invalidate();
    }

    // The photo is darkened once here instead of with drawColor on every frame. Mixing in
    // 8-bit steps squeezed the sky into a few levels and showed as bands on large TVs, so the
    // shade is mixed at higher precision and spread with an ordered dither.
    private static int cachedImage;
    private static Bitmap cachedPhoto;

    private static synchronized Bitmap shaded(android.content.res.Resources resources, int image) {
        if (cachedPhoto != null && cachedImage == image) return cachedPhoto;
        var options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inScaled = false;
        Bitmap source = BitmapFactory.decodeResource(resources, image, options);
        int width = source.getWidth();
        int height = source.getHeight();
        int[] row = new int[width];
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        int alpha = SHADE >>> 24;
        int keep = 255 - alpha;
        // Shade colour premultiplied by its alpha, in 1/255 units, times 64 for the dither.
        int red = ((SHADE >> 16) & 0xff) * alpha * 64;
        int green = ((SHADE >> 8) & 0xff) * alpha * 64;
        int blue = (SHADE & 0xff) * alpha * 64;
        for (int y = 0; y < height; y++) {
            source.getPixels(row, 0, width, 0, y, width, 1);
            int matrixRow = (y & 7) * 8;
            for (int x = 0; x < width; x++) {
                int pixel = row[x];
                // Bayer threshold in 1/64 of a level, scaled to the 255 * 64 fixed point.
                int threshold = BAYER[matrixRow + (x & 7)] * 255;
                int r = (((pixel >> 16) & 0xff) * keep * 64 + red + threshold) / (255 * 64);
                int g = (((pixel >> 8) & 0xff) * keep * 64 + green + threshold) / (255 * 64);
                int b = ((pixel & 0xff) * keep * 64 + blue + threshold) / (255 * 64);
                row[x] = 0xff000000 | Math.min(r, 255) << 16 | Math.min(g, 255) << 8 | Math.min(b, 255);
            }
            result.setPixels(row, 0, width, 0, y, width, 1);
        }
        source.recycle();
        cachedImage = image;
        cachedPhoto = result;
        return result;
    }

    private static final int SHADE = 0x86202b40;
    private static final int[] BAYER = {
            0, 32, 8, 40, 2, 34, 10, 42,
            48, 16, 56, 24, 50, 18, 58, 26,
            12, 44, 4, 36, 14, 46, 6, 38,
            60, 28, 52, 20, 62, 30, 54, 22,
            3, 35, 11, 43, 1, 33, 9, 41,
            51, 19, 59, 27, 49, 17, 57, 25,
            15, 47, 7, 39, 13, 45, 5, 37,
            63, 31, 55, 23, 61, 29, 53, 21};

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
