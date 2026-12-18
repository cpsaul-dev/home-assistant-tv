package org.homeruntime.tv;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import androidx.core.view.OneShotPreDrawListener;

/** One clock for the rounded surface and the native-size controls, with no window scrim. */
final class CardMotion implements View.OnAttachStateChangeListener {
    private final ViewGroup dashboard;
    private final View card;
    private final String entity;
    private final GradientDrawable surface = new GradientDrawable();
    private final android.view.animation.PathInterpolator ease =
            new android.view.animation.PathInterpolator(.2f,0f,0f,1f);
    private ValueAnimator animator;
    private boolean disposed, opened;
    private Runnable dismiss;

    static CardMotion open(Window window, View root, String id) {
        // Also applies to instant navigation (reduced motion or off-screen origin).
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        if (!(root instanceof ViewGroup dashboard) || id == null || !ValueAnimator.areAnimatorsEnabled()
                || !dashboard.isAttachedToWindow() || dashboard.getWindowVisibility()!=View.VISIBLE
                || visibleTile(dashboard,id)==null) return null;
        ViewGroup content = window.findViewById(android.R.id.content);
        if (content==null || content.getChildCount()!=1) return null;
        return new CardMotion(window,dashboard,content.getChildAt(0),id);
    }

    private CardMotion(Window window, ViewGroup root, View child, String id) {
        dashboard=root;
        entity=id;
        card=child;
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setElevation(0);
        card.setAlpha(0f);
        card.addOnAttachStateChangeListener(this);
        OneShotPreDrawListener.add(card,() -> {
            if (disposed) return;

            if (!run(true)) settle(true);
        });
    }

    private static View visibleTile(ViewGroup root,String id) {
        View tile=root.findViewWithTag(id);
        Rect visible=new Rect();
        return tile!=null && tile.isShown() && tile.getLocalVisibleRect(visible)
                && visible.width()==tile.getWidth() && visible.height()==tile.getHeight() ? tile : null;
    }

    private static Rect bounds(View view,View root) {
        int[] point=new int[2];
        view.getLocationOnScreen(point);
        int x=point[0], y=point[1];
        root.getLocationOnScreen(point);
        return new Rect(x-point[0],y-point[1],x-point[0]+view.getWidth(),y-point[1]+view.getHeight());
    }

    boolean close(Runnable finish) {
        if (disposed || !card.isAttachedToWindow() || !dashboard.isAttachedToWindow()
                || !ValueAnimator.areAnimatorsEnabled() || dashboard.getWindowVisibility()!=View.VISIBLE) return false;
        if (dismiss!=null) return true;
        if (animator==null && !opened) return false;
        dismiss=finish;
        if (animator!=null) {
            animator.reverse();
            return true;
        }
        return run(false);
    }

    private boolean run(boolean entering) {
        View tile=visibleTile(dashboard,entity);
        if (tile==null || card.getWidth()==0 || card.getHeight()==0 || !dashboard.isAttachedToWindow()) return false;
        Rect small=bounds(tile,dashboard), large=bounds(card,dashboard);
        if (small.equals(large)) return false;
        var background=card.getBackground();
        float radius=0;
        int color=HomeVisual.PAPER;
        if (background instanceof GradientDrawable shape) {
            radius=shape.getCornerRadius();
            if (shape.getColor()!=null) color=shape.getColor().getDefaultColor();
            else if (shape.getColors()!=null && shape.getColors().length>0) color=shape.getColors()[0];
        } else if (background instanceof ColorDrawable solid) color=solid.getColor();
        float tileRadius=HomeVisual.dp(card.getContext(),HomeVisual.TILE_RADIUS);
        float detailRadius=radius;
        surface.setColor(color);
        surface.setBounds(entering ? small : large);
        surface.setCornerRadius(entering ? tileRadius : detailRadius);
        dashboard.getOverlay().add(surface);
        var bounds=new android.animation.RectEvaluator(new Rect());
        animator=ValueAnimator.ofFloat(0,1);
        animator.setDuration(entering ? 320 : 260);
        animator.setInterpolator(new android.view.animation.LinearInterpolator());
        animator.addUpdateListener(v -> {
            float t=v.getAnimatedFraction();
            float progress=entering ? ease.getInterpolation(Math.min(1f,t/.75f))
                    : 1-ease.getInterpolation(Math.max(0f,(t-.25f)/.75f));
            surface.setBounds(bounds.evaluate(progress,small,large));
            // Full pages lose their radius only as the surface meets the screen edges.
            float rounding=detailRadius==0 ? ramp(progress,.92f,1f) : progress;
            surface.setCornerRadius(tileRadius+(detailRadius-tileRadius)*rounding);
            card.setAlpha(entering ? ramp(t,.75f,1f) : 1-ramp(t,0,.25f));
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (!disposed) settle(entering && dismiss==null);
            }
        });
        animator.start();
        return true;
    }

    private static float ramp(float t,float a,float b) {
        float x=Math.max(0,Math.min(1,(t-a)/(b-a)));
        return x*x*(3-2*x);
    }

    private void settle(boolean entering) {
        animator=null;
        opened=entering;
        card.setAlpha(entering ? 1f : 0f);
        dashboard.getOverlay().remove(surface);
        if (!entering && dismiss!=null) dismiss.run();
    }

    void dispose() {
        if (disposed) return;
        disposed=true;
        card.removeOnAttachStateChangeListener(this);
        if (animator!=null) animator.cancel();
        dashboard.getOverlay().remove(surface);
        dismiss=null;
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { dispose(); }
}
