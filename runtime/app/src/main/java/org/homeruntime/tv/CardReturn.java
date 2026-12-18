package org.homeruntime.tv;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.PathInterpolator;
import java.lang.ref.WeakReference;

/** Draw the closing surface above the dashboard, outside the floating window's clip. */
final class CardReturn extends Dialog {
    private final View dashboard;
    private final String entity;
    private boolean closed;

    CardReturn(HomeActivity home, Context context, String entity, boolean page) {
        super(context, page ? R.style.HomeDevicePage : 0);
        this.entity = entity;
        dashboard = home.getWindow().getDecorView();
        getWindow().setWindowAnimations(0);
    }

    CardReturn(HomeActivity home, String entity) {
        this(home, home, entity, false);
    }

    @Override public void dismiss() {
        if (!closed && isShowing()) {
            closed = true;
            collapse(getWindow(), dashboard, entity);
        }
        super.dismiss();
    }

    // Only the in-app intercom has an originating dashboard. Never retain the activity.
    private static WeakReference<View> launching = new WeakReference<>(null);

    static void launchIntercom(HomeActivity home, android.content.Intent intent) {
        launching = new WeakReference<>(home.getWindow().getDecorView());
        home.startActivity(intent);
    }

    static WeakReference<View> takeDashboard() {
        var source = launching;
        launching = new WeakReference<>(null);
        return source;
    }

    static void collapse(Window window, View root, String id) {
        if (root == null || id == null || !root.isAttachedToWindow() ||
                root.getWindowVisibility() != View.VISIBLE || !ValueAnimator.areAnimatorsEnabled()) return;
        View tile = root.findViewWithTag(id);
        ViewGroup content = window.findViewById(android.R.id.content);
        if (tile == null || content == null || content.getChildCount() != 1) return;
        View card = content.getChildAt(0);
        Rect visible = new Rect();
        if (!tile.getLocalVisibleRect(visible) || visible.width() != tile.getWidth()
                || visible.height() != tile.getHeight() || !card.isAttachedToWindow()
                || card.getWidth() == 0 || card.getHeight() == 0) return;
        int[] origin = new int[2];
        root.getLocationOnScreen(origin);
        RectF start = bounds(card, origin), end = bounds(tile, origin);
        // Keep the content at a uniform scale even when a tall page returns to a wide tile.
        var frame = new Frame(start,end,HomeVisual.dp(root.getContext(),HomeVisual.TILE_RADIUS));
        // A RenderNode references children which Android discards when the dialog detaches.
        // Freeze once, with bounded memory, rather than asking detached views to draw each frame.
        float factor = (float)Math.min(1,1080d/Math.max(card.getWidth(),card.getHeight()));
        var bitmap = Bitmap.createBitmap(Math.max(1,Math.round(card.getWidth()*factor)),
                Math.max(1,Math.round(card.getHeight()*factor)),Bitmap.Config.ARGB_8888);
        var capture = new Canvas(bitmap);
        capture.scale(factor,factor);
        try {
            card.draw(capture);
        } catch (IllegalArgumentException | IllegalStateException unsupportedImage) {
            // Hardware-only images cannot be copied to a software canvas.
            return;
        }
        frame.image = bitmap;
        frame.startRadius = card.getBackground() instanceof android.graphics.drawable.GradientDrawable surface
                ? surface.getCornerRadius() : 0;
        frame.fill = bitmap.getPixel(bitmap.getWidth()/2,0);
        frame.setBounds(0,0,root.getWidth(),root.getHeight());
        var overlay = root.getOverlay();
        overlay.add(frame);
        var motion = ValueAnimator.ofFloat(0f,1f);
        motion.setDuration(240);
        motion.setInterpolator(new PathInterpolator(.25f,0f,.2f,1f));
        motion.addUpdateListener(value -> {
            if (!tile.isAttachedToWindow() || !tile.isShown()) { value.cancel(); return; }
            frame.progress = value.getAnimatedFraction();
            frame.invalidateSelf();
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { overlay.remove(frame); }
        });
        motion.start();
    }

    private static RectF bounds(View view,int[] origin) {
        int[] xy = new int[2];
        view.getLocationOnScreen(xy);
        float x = xy[0]-origin[0], y = xy[1]-origin[1];
        return new RectF(x,y,x+view.getWidth(),y+view.getHeight());
    }

    private static final class Frame extends Drawable {
        final RectF start, end, box = new RectF();
        final Path outline = new Path();
        final float radius;
        float progress, startRadius;
        int fill;
        Bitmap image;
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        final RectF local = new RectF();

        Frame(RectF start, RectF end, float radius) {
            this.start = start;
            this.end = end;
            this.radius = radius;
            local.set(0,0,start.width(),start.height());
        }

        private float mix(float a,float b) { return a+(b-a)*progress; }

        @Override public void draw(Canvas canvas) {
            box.set(mix(start.left,end.left),mix(start.top,end.top),
                    mix(start.right,end.right),mix(start.bottom,end.bottom));
            float scale = Math.min(box.width()/start.width(),box.height()/start.height());
            int save = canvas.save();
            outline.rewind();
            float corner = mix(startRadius,radius);
            outline.addRoundRect(box,corner,corner,Path.Direction.CW);
            canvas.clipPath(outline);
            canvas.drawColor(fill);
            canvas.translate(box.centerX(),box.centerY());
            canvas.scale(scale,scale);
            canvas.translate(-start.width()/2,-start.height()/2);
            canvas.drawBitmap(image,null,local,paint);
            canvas.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
