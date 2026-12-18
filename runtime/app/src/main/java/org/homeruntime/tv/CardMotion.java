package org.homeruntime.tv;

import android.animation.ValueAnimator;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import androidx.core.view.OneShotPreDrawListener;
import androidx.transition.Transition;
import androidx.transition.TransitionListenerAdapter;
import androidx.transition.TransitionManager;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.transition.MaterialContainerTransform;

/** The Material transform only draws a surface. Text, controls and maps stay at native size. */
final class CardMotion implements View.OnAttachStateChangeListener {
    private final ViewGroup dashboard;
    private final View card;
    private final String entity;
    private final FrameLayout scene;
    private final View surface;
    private final int dim;
    private boolean running, disposed, opened;
    private Runnable dismiss;
    private ValueAnimator reveal;

    static CardMotion open(Window window, View root, String id) {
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
        dim=(window.getAttributes().flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND)==0
                ? 0 : Math.round(255*window.getAttributes().dimAmount);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setElevation(0);
        scene=new FrameLayout(root.getContext());
        scene.setId(R.id.card_motion_scene);
        scene.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        surface=new View(root.getContext());
        scene.addView(surface,0,0);
        card.setAlpha(0f);
        card.addOnAttachStateChangeListener(this);
        OneShotPreDrawListener.add(card,() -> {
            if (disposed) return;
            dashboard.getOverlay().add(scene);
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
        if (!running && !opened) return false;
        dismiss=finish;
        if (!running && !run(false)) return false;
        return true;
    }

    private void place(Rect rect) {
        surface.layout(rect.left,rect.top,rect.right,rect.bottom);
    }

    private boolean run(boolean entering) {
        View tile=visibleTile(dashboard,entity);
        if (tile==null || card.getWidth()==0 || card.getHeight()==0 || !scene.isAttachedToWindow()) return false;
        Rect small=bounds(tile,dashboard), large=bounds(card,dashboard);
        if (small.equals(large)) return false;
        scene.layout(0,0,dashboard.getWidth(),dashboard.getHeight());
        place(entering ? small : large);
        var background=card.getBackground();
        float radius=0;
        int color=HomeVisual.PAPER;
        if (background instanceof GradientDrawable shape) {
            radius=shape.getCornerRadius();
            if (shape.getColor()!=null) color=shape.getColor().getDefaultColor();
            else if (shape.getColors()!=null && shape.getColors().length>0) color=shape.getColors()[0];
        } else if (background instanceof ColorDrawable solid) color=solid.getColor();
        var compact=ShapeAppearanceModel.builder().setAllCornerSizes(HomeVisual.dp(card.getContext(),HomeVisual.TILE_RADIUS)).build();
        var detail=ShapeAppearanceModel.builder().setAllCornerSizes(radius).build();
        var transform=new MaterialContainerTransform();
        transform.addTarget(surface);
        transform.setDrawingViewId(scene.getId());
        transform.setStartShapeAppearanceModel(entering ? compact : detail);
        transform.setEndShapeAppearanceModel(entering ? detail : compact);
        transform.setContainerColor(color);
        transform.setElevationShadowEnabled(false);
        transform.setScrimColor(Color.TRANSPARENT);
        transform.setTransitionDirection(entering ? MaterialContainerTransform.TRANSITION_DIRECTION_ENTER
                : MaterialContainerTransform.TRANSITION_DIRECTION_RETURN);
        transform.setFitMode(MaterialContainerTransform.FIT_MODE_WIDTH);
        transform.setDuration(entering ? 320 : 260);
        var ease=new android.view.animation.PathInterpolator(.2f,0f,0f,1f);
        // Keep the full surface behind the controls while they leave the dialog window.
        transform.setInterpolator(t -> ease.getInterpolation(entering
                ? Math.min(1f,t/.83f) : Math.max(0f,(t-.23f)/.77f)));
        transform.addListener(new TransitionListenerAdapter() {
            @Override public void onTransitionStart(Transition transition) {
                if (disposed) return;
                reveal=ValueAnimator.ofFloat(0,1);
                reveal.setDuration(transition.getDuration());
                reveal.setInterpolator(new android.view.animation.LinearInterpolator());
                reveal.addUpdateListener(v -> {
                    float t=v.getAnimatedFraction();
                    float opacity=entering ? ramp(t,.42f,.79f) : 1-ramp(t,0,.18f);
                    card.setAlpha(opacity);
                    scene.setAlpha(entering ? ramp(t,0,.22f) : 1-ramp(t,.72f,1));
                });
                reveal.start();
            }
            @Override public void onTransitionEnd(Transition transition) {
                if (!disposed) settle(entering);
            }
        });
        running=true;
        scene.setBackgroundColor(Color.argb(dim,0,0,0));
        scene.setAlpha(entering ? 0f : 1f);
        TransitionManager.beginDelayedTransition(scene,transform);
        place(entering ? large : small);
        dashboard.invalidate();
        return true;
    }

    private static float ramp(float t,float a,float b) {
        float x=Math.max(0,Math.min(1,(t-a)/(b-a)));
        return x*x*(3-2*x);
    }

    private void settle(boolean entering) {
        running=false;
        if (reveal!=null) reveal.cancel();
        card.setAlpha(entering ? 1f : 0f);
        scene.setAlpha(entering ? 1f : 0f);
        opened=entering;
        if (dismiss==null) return;
        if (!entering) dismiss.run();
        else card.postOnAnimation(() -> {
            if (!disposed && !run(false)) dismiss.run();
        });
    }

    void dispose() {
        if (disposed) return;
        disposed=true;
        card.removeOnAttachStateChangeListener(this);
        if (reveal!=null) reveal.cancel();
        if (running) TransitionManager.endTransitions(scene);
        dashboard.getOverlay().remove(scene);
        dismiss=null;
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { dispose(); }
}
