package org.homeruntime.tv;

import android.content.Context;
import android.view.Gravity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.ContextThemeWrapper;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;

/** Shared visual roles for Hogar's panels and device controls. */
final class HomeVisual {
    static final int PAPER = 0xfff7f1e8;
    static final int LIGHT_CONTROL_SURFACE = 0xfffffbf4;
    static final int INK = 0xff262832;
    static final int NAVY = 0xff23395b;
    static final int MUTED = 0xff625a56;
    static final int SENSOR_SURFACE = 0xff28303d;
    static final int SENSOR_INK = Color.WHITE;
    static final int LIGHT_WARM = 0xffe6a438;
    static final int SUCCESS_TEXT = 0xff267346;
    static final int SUCCESS_SURFACE = 0xffe1f1e0;
    static final int TILE_RADIUS = 18;
    static final int SMALL_RADIUS = 10;
    static final int SHEET_RADIUS = 24;
    static final int COMPACT_PILL_HEIGHT = 40;
    static final int SECONDARY_PILL_HEIGHT = 32;
    static final int PILL_RADIUS = 9999;
    static final int PAGE_INSET = 16;
    static final int SECTION_GAP = 12;
    static final int CONTROL_GAP = 8;
    static final int TOUCH_TARGET = 48;
    static final int TITLE_SP = 25;
    static final int LABEL_SP = 14;
    static final int TILE_DETAIL_SP = 13;
    static final int SETTINGS_SP = 15;
    static final Typeface DISPLAY = Typeface.SERIF;

    final Context context;
    final int surface;
    final int tonal;
    final int ink;
    final int muted;
    final int border;
    final int primary;
    final int onPrimary;
    final int successSurface;
    final int successText;
    final int errorText;

    static HomeVisual cream(Context host) {
        return new HomeVisual(host);
    }

    private HomeVisual(Context host) {
        var themed = new ContextThemeWrapper(host, com.google.android.material.R.style.Theme_Material3_Light_NoActionBar);
        var configuration = new Configuration();
        configuration.uiMode = Configuration.UI_MODE_NIGHT_NO;
        themed.applyOverrideConfiguration(configuration);
        context = themed;
        surface = PAPER;
        tonal = LIGHT_CONTROL_SURFACE;
        ink = INK;
        muted = MUTED;
        border = ColorUtils.blendARGB(tonal, color(com.google.android.material.R.attr.colorOutlineVariant), .7f);
        primary = NAVY;
        onPrimary = Color.WHITE;
        successSurface = SUCCESS_SURFACE;
        successText = SUCCESS_TEXT;
        errorText = color(androidx.appcompat.R.attr.colorError);
    }

    private int color(int attribute) {
        return MaterialColors.getColor(context, attribute, INK);
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable shape(int fill, float radiusPx) {
        var shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(radiusPx);
        return shape;
    }

    GradientDrawable shape(int fill, int radius, int stroke) {
        var shape = shape(fill, dp(context, radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(context, 1), stroke);
        return shape;
    }

    void styleSlider(android.widget.SeekBar slider,int accent,int handle,int inset) {
        var track = shape(border, 3, Color.TRANSPARENT);
        var level = new android.graphics.drawable.ClipDrawable(
                shape(accent, 3, Color.TRANSPARENT),
                Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        var progress = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track, level});
        progress.setId(0, android.R.id.background);
        progress.setId(1, android.R.id.progress);
        for (int i = 0; i < progress.getNumberOfLayers(); i++) {
            progress.setLayerHeight(i, dp(context, 4));
            progress.setLayerGravity(i, Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL);
        }
        slider.setProgressDrawable(progress);
        var thumb = shape(handle, PILL_RADIUS, surface);
        int diameter = dp(context, 18);
        thumb.setSize(diameter, diameter);
        slider.setThumb(thumb);
        slider.setThumbOffset(diameter / 2);
        slider.setPaddingRelative(inset, 0, inset, 0);
    }

    /** A slider whose whole track shows a colour scale, such as warm to cool white or the hues. */
    /** Same track and handle as {@link #styleSlider}, but the whole track shows a colour scale, such as warm to cool. */
    void styleScaleSlider(android.widget.SeekBar slider,int[] scale,int handle,int inset) {
        var track = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, scale);
        track.setCornerRadius(dp(context, 3));
        var level = shape(Color.TRANSPARENT, 3, Color.TRANSPARENT);
        var progress = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track, level});
        progress.setId(0, android.R.id.background);
        progress.setId(1, android.R.id.progress);
        for (int i = 0; i < progress.getNumberOfLayers(); i++) {
            progress.setLayerHeight(i, dp(context, 4));
            progress.setLayerGravity(i, Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL);
        }
        slider.setProgressDrawable(progress);
        var thumb = shape(handle, PILL_RADIUS, surface);
        int diameter = dp(context, 18);
        thumb.setSize(diameter, diameter);
        slider.setThumb(thumb);
        slider.setThumbOffset(diameter / 2);
        slider.setPaddingRelative(inset, 0, inset, 0);
    }

    ColorStateList controlText(boolean prominent) {
        return new ColorStateList(new int[][]{
                {-android.R.attr.state_enabled}, {android.R.attr.state_selected}, {}},
                new int[]{muted, onPrimary, prominent ? onPrimary : ink});
    }

    RippleDrawable controlBackground(boolean prominent, boolean outlined, int radius) {
        var states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},
                shape(outlined || prominent ? tonal : Color.TRANSPARENT, radius,
                        outlined ? border : Color.TRANSPARENT));
        states.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_focused},
                focused(primary, radius, onPrimary));
        states.addState(new int[]{android.R.attr.state_selected}, shape(primary, radius, Color.TRANSPARENT));
        states.addState(new int[]{android.R.attr.state_focused},
                focused(prominent ? primary : tonal, radius, prominent ? onPrimary : ink));
        states.addState(new int[0], shape(prominent ? primary : outlined ? tonal : Color.TRANSPARENT,
                radius, outlined && !prominent ? border : Color.TRANSPARENT));
        return ripple(states, radius);
    }

    RippleDrawable ripple(StateListDrawable states, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 28)),
                states, shape(Color.WHITE, radius, Color.TRANSPARENT));
    }

    private GradientDrawable focused(int fill, int radius, int stroke) {
        var outline = shape(fill, radius, Color.TRANSPARENT);
        outline.setStroke(dp(context, 2), stroke);
        return outline;
    }
}
