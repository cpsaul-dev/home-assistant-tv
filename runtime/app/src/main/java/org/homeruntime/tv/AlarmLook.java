package org.homeruntime.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look of the alarm card and its settings: light cards on the sheet, beige keys inside them. */
final class AlarmLook {
    /** Cards sit a little lighter than the sheet. */
    static final int CARD = HomeVisual.LIGHT_CONTROL_SURFACE;
    /** Unselected keys and chips inside a card. */
    static final int KEY = 0xffeee6db;
    static final int KEY_FOCUSED = 0xffe2d8ca;
    static final int DISABLED = 0xfff1ebe3;
    static final int WARNING_TEXT = 0xff6b4a10;
    static final int WARNING_SURFACE = 0xfffdf2df;

    private AlarmLook() {}

    static int dp(Context context, int value) {
        return HomeVisual.dp(context, value);
    }

    /** A rounded card; {@code quick} is the TV's dark quick panel. */
    static LinearLayout card(Context context, boolean quick) {
        var card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(HomeVisual.shape(quick ? 0x1fffffff : CARD, dp(context, HomeVisual.TILE_RADIUS)));
        int pad = dp(context, 14);
        card.setPadding(pad, pad, pad, pad);
        return card;
    }

    static TextView label(Context context, CharSequence text, boolean quick, boolean centered) {
        var label = new TextView(context);
        label.setText(text);
        label.setTextSize(14);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setTextColor(quick ? 0xccffffff : HomeVisual.MUTED);
        if (centered) label.setGravity(Gravity.CENTER);
        if (android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        label.setPadding(0, 0, 0, dp(context, 4));
        return label;
    }

    /** Beige key or chip, outlined when focused with the remote. */
    static void key(Button button, int radiusDp) {
        var context = button.getContext();
        float radius = dp(context, radiusDp);
        var states = new StateListDrawable();
        var focused = HomeVisual.shape(KEY_FOCUSED, radius);
        focused.setStroke(dp(context, 2), HomeVisual.NAVY);
        states.addState(new int[]{-android.R.attr.state_enabled}, HomeVisual.shape(DISABLED, radius));
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], HomeVisual.shape(KEY, radius));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22262832), states, null));
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{0x99625a56, HomeVisual.INK}));
    }

    /** Navy chip or key for the selected choice. */
    static void selected(Button button, int radiusDp) {
        var context = button.getContext();
        float radius = dp(context, radiusDp);
        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, HomeVisual.shape(0xff46658b, radius));
        states.addState(new int[0], HomeVisual.shape(HomeVisual.NAVY, radius));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), states, null));
        button.setTextColor(Color.WHITE);
    }

    static Drawable icon(Context context, int resource, int color, int sizeDp) {
        var drawable = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, resource).mutate();
        int size = dp(context, sizeDp);
        drawable.setBounds(0, 0, size, size);
        drawable.setTint(color);
        return drawable;
    }

    /** Text with a small line icon before it, centred like the text; just the icon when {@code text} is empty. */
    static CharSequence glyph(Context context, int resource, int color, String text) {
        var result = new android.text.SpannableStringBuilder(text.isEmpty() ? " " : "  " + text);
        int align = android.os.Build.VERSION.SDK_INT >= 29 ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER
                : android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM;
        result.setSpan(new android.text.style.ImageSpan(icon(context, resource, color, text.isEmpty() ? 24 : 20), align),
                0, 1, 0);
        return result;
    }

    /** Code dots: filled for digits typed, at least four. */
    static void dots(LinearLayout row, int typed, boolean quick) {
        var context = row.getContext();
        row.removeAllViews();
        int size = dp(context, 12);
        for (int i = 0; i < Math.max(4, typed); i++) {
            var dot = new View(context);
            var fill = new android.graphics.drawable.GradientDrawable();
            fill.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            if (i < typed) fill.setColor(quick ? Color.WHITE : HomeVisual.NAVY);
            else fill.setStroke(dp(context, 2), quick ? 0x99ffffff : 0xff8a8f9c);
            dot.setBackground(fill);
            var placement = new LinearLayout.LayoutParams(size, size);
            placement.setMargins(dp(context, 6), 0, dp(context, 6), 0);
            row.addView(dot, placement);
        }
    }

    /** A line icon in a soft circle, as on the alarm's status card. */
    static View badge(Context context, int resource, int fill, int tint, int sizeDp) {
        var frame = new FrameLayout(context);
        frame.setBackground(HomeVisual.shape(fill, dp(context, sizeDp)));
        var image = new ImageView(context);
        image.setImageDrawable(icon(context, resource, tint, sizeDp / 2));
        image.setScaleType(ImageView.ScaleType.CENTER);
        frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return frame;
    }

    /** Small line icon at the start of a settings row. */
    static ImageView rowIcon(Context context, int resource) {
        var image = new ImageView(context);
        image.setImageDrawable(icon(context, resource, HomeVisual.INK, 24));
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    /** Lays chips out left to right and wraps to a new line when the next one does not fit. */
    static final class Flow extends ViewGroup {
        private final int gap;

        Flow(Context context) {
            super(context);
            gap = dp(context, 6);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                var params = child.getLayoutParams();
                child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), params != null && params.height > 0
                        ? MeasureSpec.makeMeasureSpec(params.height, MeasureSpec.EXACTLY)
                        : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x > 0 && x + child.getMeasuredWidth() > width) {
                    x = 0;
                    y += line + gap;
                    line = 0;
                }
                x += child.getMeasuredWidth() + gap;
                line = Math.max(line, child.getMeasuredHeight());
            }
            setMeasuredDimension(MeasureSpec.getSize(widthSpec), y + line + getPaddingTop() + getPaddingBottom());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l - getPaddingLeft() - getPaddingRight();
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int x = 0, y = getPaddingTop(), line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
                if (x > 0 && x + w > width) {
                    x = 0;
                    y += line + gap;
                    line = 0;
                }
                int left = rtl ? r - l - getPaddingRight() - x - w : getPaddingLeft() + x;
                child.layout(left, y, left + w, y + h);
                x += w + gap;
                line = Math.max(line, h);
            }
        }
    }

    /** The exit or entry countdown: a ring that empties as the time runs out, with the time inside. */
    static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint progress = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private float fraction;
        private String time = "";

        public Ring(Context context) {
            this(context, false, HomeVisual.NAVY);
        }

        Ring(Context context, boolean quick, int color) {
            super(context);
            float stroke = dp(context, 6);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(stroke);
            track.setColor(quick ? 0x33ffffff : 0xffe6ded5);
            progress.setStyle(Paint.Style.STROKE);
            progress.setStrokeWidth(stroke);
            progress.setStrokeCap(Paint.Cap.ROUND);
            progress.setColor(color);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(quick ? Color.WHITE : HomeVisual.INK);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextSize(dp(context, 30));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(float fraction, String time) {
            this.fraction = Math.max(0, Math.min(1, fraction));
            this.time = time;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float inset = track.getStrokeWidth() / 2 + 1;
            bounds.set(inset, inset, getWidth() - inset, getHeight() - inset);
            canvas.drawArc(bounds, 0, 360, false, track);
            if (fraction > 0) canvas.drawArc(bounds, -90, 360 * fraction, false, progress);
            float y = getHeight() / 2f - (text.descent() + text.ascent()) / 2;
            canvas.drawText(time, getWidth() / 2f, y, text);
        }
    }
}
