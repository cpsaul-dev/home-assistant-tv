package org.homeruntime.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** A tap, jumping to the end or lifting early cannot authorize the next step. */
final class DoorSlide extends View {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator pulse = ValueAnimator.ofFloat(0,1);
    private Runnable done;
    private final float inset;
    private float progress, offset, phase;
    private boolean dragging;
    private static final float END = .85f;
    private static final float RELEASE = .8f;
    private boolean armed;
    private ValueAnimator reset;
    private void resetThumb() {
        dragging = armed = false;
        if (!ValueAnimator.areAnimatorsEnabled() || progress == 0) { progress=0; return; }
        reset=ValueAnimator.ofFloat(progress,0);
        reset.setDuration(150);
        reset.addUpdateListener(a -> {progress=(float)a.getAnimatedValue();invalidate();});
        reset.start();
    }

    DoorSlide(Context context) {
        super(context);
        setFocusable(true);
        inset=HomeVisual.dp(context,4);
        setContentDescription(context.getText(R.string.door_slide_description));
        setFilterTouchesWhenObscured(true);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pulse.setDuration(1250);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.addUpdateListener(a -> { phase=(float)a.getAnimatedValue(); invalidate(); });
    }

    void onComplete(Runnable action) { done = action; }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (ValueAnimator.areAnimatorsEnabled()) pulse.start();
    }

    @Override protected void onDetachedFromWindow() {
        pulse.cancel();
        if (reset != null) reset.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        float r=getHeight()/2f, x=r+progress*(getWidth()-2*r);
        if (getLayoutDirection()==LAYOUT_DIRECTION_RTL) canvas.scale(-1,1,getWidth()/2f,r);
        pen.setColor(HomeVisual.LIGHT_CONTROL_SURFACE);
        canvas.drawRoundRect(0,0,getWidth(),getHeight(),r,r,pen);
        pen.setColor(HomeVisual.NAVY);
        canvas.drawRoundRect(0,0,x+r,getHeight(),r,r,pen);
        for (int i=0;i<3;i++) {
            float cx=getWidth()/2f+(i-1)*r*.58f;
            if (cx<x+r+inset) continue;
            pen.setAlpha(dragging ? 255 : (int)(145+90*Math.cos(2*Math.PI*(phase-i*.18))));
            arrow(canvas,cx,r,.28f*r);
        }
        pen.setColor(dragging ? HomeVisual.LIGHT_CONTROL_SURFACE : HomeVisual.NAVY);
        canvas.drawCircle(x,r,r-inset,pen);
        pen.setColor(dragging ? HomeVisual.NAVY : HomeVisual.LIGHT_CONTROL_SURFACE);
        arrow(canvas,x,r,r*.34f);
    }

    private void arrow(Canvas c,float x,float y,float a) {
        pen.setStrokeWidth(inset*.8f);
        c.drawLine(x-a/3,y-a,x+a/2,y,pen);
        c.drawLine(x+a/2,y,x-a/3,y+a,pen);
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float x=getLayoutDirection()==LAYOUT_DIRECTION_RTL ? getWidth()-e.getX() : e.getX();
        float travel=getWidth()-getHeight();
        if (travel<=0 || !isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (x>getHeight()) return false;
                if (reset != null) reset.cancel();
                progress=0;
                armed=false;
                offset=x;
                dragging=true;
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false;
                progress=position(x-offset,travel);
                armed=ready(armed,progress);
            }
            case MotionEvent.ACTION_UP -> {
                boolean complete=completed(dragging,progress,armed,x-offset,travel,e.getY(),getHeight());
                getParent().requestDisallowInterceptTouchEvent(false);
                if (complete && done != null) {
                    dragging=false;
                    progress=position(x-offset,travel);
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    setEnabled(false);
                    done.run();
                } else resetThumb();
            }
            default -> resetThumb();
        }
        invalidate();
        return true;
    }

    static float position(float moved,float travel) {
        return travel>0 ? Math.max(0,Math.min(1,moved/travel)) : 0;
    }

    // Only the release decision has hysteresis. The thumb always follows the finger.
    static boolean ready(boolean wasArmed,float fraction) {
        return fraction >= (wasArmed ? RELEASE : END);
    }

    static boolean completed(boolean dragging,float progress,boolean armed,float moved,float travel,float y,float height) {
        return dragging && travel>0 && progress>=.7f && ready(armed,position(moved,travel))
                && y>=-height*.25f && y<=height*1.25f;
    }
}
