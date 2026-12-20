package org.homeruntime.tv;

import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Decides which light card a bulb gets, from what Home Assistant reports and the bulb's model. */
enum LightKind {
    ON_OFF, DIMMABLE, WHITE, COLOR, COLOR_AND_WHITE;

    /** A per-device choice that overrides what the bulb reports. */
    enum Choice {
        AUTO, WHITE, COLOR;

        static Choice of(String value) {
            for (var choice : values()) if (choice.name().equals(value)) return choice;
            return AUTO;
        }
    }

    static final int WARM_KELVIN = 2700;
    static final int NEUTRAL_KELVIN = 4000;
    static final int COOL_KELVIN = 6500;

    boolean dims() { return this != ON_OFF; }
    boolean whites() { return this == WHITE || this == COLOR_AND_WHITE; }
    boolean colors() { return this == COLOR || this == COLOR_AND_WHITE; }

    static LightKind of(JSONObject attributes, String model, Choice choice) {
        var modes = attributes == null ? null : attributes.optJSONArray("supported_color_modes");
        boolean temperature = has(modes, "color_temp") && validRange(attributes);
        boolean color = has(modes, "hs", "xy", "rgb", "rgbw", "rgbww");
        boolean dimmable = temperature || color || has(modes, "brightness", "white", "color_temp");
        if (choice == Choice.WHITE && temperature) return WHITE;
        if (choice == Choice.WHITE) return dimmable ? DIMMABLE : ON_OFF;
        // Some white-only bulbs, such as IKEA KAJPLATS WS over Matter, report colour they cannot make.
        if (choice == Choice.AUTO && color && temperature && whiteOnlyModel(model)) return WHITE;
        if (color && temperature) return COLOR_AND_WHITE;
        if (color) return COLOR;
        if (temperature) return WHITE;
        return dimmable ? DIMMABLE : ON_OFF;
    }

    /** True for models sold as white spectrum only. Colour models of the same range carry "CWS". */
    static boolean whiteOnlyModel(String model) {
        if (model == null) return false;
        var name = " " + model.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ") + " ";
        return name.contains(" KAJPLATS ") && name.contains(" WS ") && !name.contains(" CWS ");
    }

    static boolean validRange(JSONObject attributes) {
        int min = attributes.optInt("min_color_temp_kelvin");
        int max = attributes.optInt("max_color_temp_kelvin");
        return min > 0 && max > min;
    }

    /** A preset clamped to the bulb's range, or -1 when the bulb cannot reach it. */
    static int preset(JSONObject attributes, int kelvin) {
        int min = attributes.optInt("min_color_temp_kelvin");
        int max = attributes.optInt("max_color_temp_kelvin");
        if (min <= 0 || max <= min) return -1;
        // Allow a small margin so a 2700 K preset still shows on a bulb that starts at 2702 K.
        if (kelvin < min - 150 || kelvin > max + 150) return -1;
        return Math.max(min, Math.min(max, kelvin));
    }

    /** The word for a white tone: warm below 3300 K, cool above 4800 K, neutral between. */
    static int toneLabel(int kelvin) {
        return kelvin < 3300 ? R.string.light_warm : kelvin > 4800 ? R.string.light_cool : R.string.light_neutral;
    }

    private static boolean has(JSONArray array, String... options) {
        if (array == null) return false;
        for (int i = 0; i < array.length(); i++) {
            for (String option : options) if (option.equals(array.optString(i))) return true;
        }
        return false;
    }
}
