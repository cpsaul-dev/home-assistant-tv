package org.homeruntime.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.ContextThemeWrapper;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.DynamicColors;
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
    static final int SUCCESS_TEXT = 0xff267346;
    static final int SUCCESS_SURFACE = 0xffe1f1e0;
    static final int TILE_RADIUS = 18;
    static final int SMALL_RADIUS = 10;
    static final int SHEET_RADIUS = 24;
    static final int PILL_RADIUS = 9999;
    static final int SECTION_GAP = 12;
    static final int CONTROL_GAP = 8;
    static final int TOUCH_TARGET = 48;
    static final int TITLE_SP = 25;
    static final int LABEL_SP = 14;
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

    HomeVisual(Context host) {
        this(host, false);
    }

    static HomeVisual cream(Context host) {
        return new HomeVisual(host, true);
    }

    private HomeVisual(Context host, boolean cream) {
        boolean night = !cream && (host.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        var themed = new ContextThemeWrapper(host,
                night ? com.google.android.material.R.style.Theme_Material3_Dark_NoActionBar
                        : com.google.android.material.R.style.Theme_Material3_Light_NoActionBar);
        if (cream) {
            var configuration = new Configuration();
            configuration.uiMode = Configuration.UI_MODE_NIGHT_NO;
            themed.applyOverrideConfiguration(configuration);
        }
        context = cream ? themed : DynamicColors.wrapContextIfAvailable(themed);
        int themeSurface = color(com.google.android.material.R.attr.colorSurface);
        int themeTonal = color(com.google.android.material.R.attr.colorSurfaceContainerLow);
        int themePrimary = color(androidx.appcompat.R.attr.colorPrimary);
        surface = cream ? PAPER : night ? themeSurface : ColorUtils.blendARGB(PAPER, themeSurface, .30f);
        tonal = cream ? LIGHT_CONTROL_SURFACE : night ? themeTonal : ColorUtils.blendARGB(themeSurface, PAPER, .32f);
        ink = night ? color(com.google.android.material.R.attr.colorOnSurface) : INK;
        muted = night ? color(com.google.android.material.R.attr.colorOnSurfaceVariant) : MUTED;
        border = ColorUtils.blendARGB(tonal, color(com.google.android.material.R.attr.colorOutlineVariant), .7f);
        primary = cream ? NAVY : night ? themePrimary : ColorUtils.blendARGB(NAVY, themePrimary, .25f);
        onPrimary = night ? color(com.google.android.material.R.attr.colorOnPrimary) : Color.WHITE;
        successSurface = night ? color(com.google.android.material.R.attr.colorSecondaryContainer) : SUCCESS_SURFACE;
        successText = night ? color(com.google.android.material.R.attr.colorOnSecondaryContainer) : SUCCESS_TEXT;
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
