package com.kirdev.pulsedeckpanel.legacy;

import android.graphics.Color;

import org.json.JSONObject;

import java.util.Calendar;

final class LegacyAppearance {
    private final LegacySettingsStore settings;
    private JSONObject display;

    LegacyAppearance(LegacySettingsStore settings, JSONObject display) {
        this.settings = settings;
        this.display = display;
    }

    boolean isLightTheme() {
        if (!settings.getBoolean(display, "themeByTime", false))
            return "LIGHT".equals(settings.getString(display, "theme", "DARK"));
        Calendar now = Calendar.getInstance();
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int from = settings.getInt(display, "dayFrom", 420);
        int to = settings.getInt(display, "dayTo", 1200);
        return from <= to ? minute >= from && minute < to : minute >= from || minute < to;
    }

    int backgroundColor() {
        String key = settings.getString(display, isLightTheme() ? "bgLight" : "bgDark", "default");
        if (isLightTheme()) {
            if ("cream".equals(key)) return Color.rgb(251, 246, 236);
            if ("mint".equals(key)) return Color.rgb(237, 248, 241);
            if ("sky".equals(key)) return Color.rgb(237, 243, 255);
            if ("lavender".equals(key)) return Color.rgb(243, 239, 255);
            if ("rose".equals(key)) return Color.rgb(255, 240, 243);
            if ("sand".equals(key)) return Color.rgb(246, 239, 227);
            return Color.WHITE;
        }
        if ("graphite".equals(key)) return Color.rgb(18, 20, 23);
        if ("midnight".equals(key)) return Color.rgb(11, 16, 32);
        if ("forest".equals(key)) return Color.rgb(10, 23, 18);
        if ("plum".equals(key)) return Color.rgb(23, 13, 28);
        if ("wine".equals(key)) return Color.rgb(28, 10, 16);
        if ("coffee".equals(key)) return Color.rgb(23, 17, 12);
        return Color.BLACK;
    }

    int settingsSurfaceColor() {
        return blend(backgroundColor(), isLightTheme() ? Color.BLACK : Color.WHITE,
                isLightTheme() ? 0.025f : 0.075f);
    }

    int settingsBorderColor() {
        return blend(backgroundColor(), isLightTheme() ? Color.BLACK : Color.WHITE, 0.14f);
    }

    int settingsControlColor() {
        return blend(settingsSurfaceColor(), accentColor(Color.WHITE, false), 0.12f);
    }

    int settingsTextColor() {
        return isLightTheme() ? Color.rgb(32, 36, 43) : Color.rgb(244, 246, 249);
    }

    int settingsSecondaryColor() {
        return isLightTheme() ? Color.rgb(60, 66, 76) : Color.rgb(214, 220, 230);
    }

    int accentColor(int coverAccent, boolean hasCoverAccent) {
        String key = settings.getString(display, "accent", "white");
        if (settings.getBoolean(display, "coverColors", true) && hasCoverAccent) return coverAccent;
        if ("blue".equals(key)) return Color.rgb(76, 141, 255);
        if ("green".equals(key)) return Color.rgb(52, 199, 123);
        if ("purple".equals(key)) return Color.rgb(166, 121, 255);
        if ("orange".equals(key)) return Color.rgb(255, 159, 67);
        if ("red".equals(key)) return Color.rgb(255, 92, 92);
        if ("pink".equals(key)) return Color.rgb(255, 111, 181);
        return isLightTheme() ? Color.BLACK : Color.WHITE;
    }

    int clockColor(int coverAccent, boolean hasCoverAccent) {
        String key = settings.getString(display, "clockColor", "ink");
        if ("accent".equals(key)) return accentColor(coverAccent, hasCoverAccent);
        if ("white".equals(key)) return Color.WHITE;
        if ("blue".equals(key)) return Color.rgb(122, 167, 255);
        if ("green".equals(key)) return Color.rgb(95, 217, 154);
        if ("purple".equals(key)) return Color.rgb(184, 150, 255);
        if ("orange".equals(key) || "gold".equals(key)) return Color.rgb(255, 177, 102);
        if ("red".equals(key)) return Color.rgb(255, 122, 122);
        return isLightTheme() ? Color.BLACK : Color.WHITE;
    }

    float clockSize(boolean portrait) {
        String size = settings.getString(display, "clockSize", "m");
        if (portrait) return "s".equals(size) ? 58 : "l".equals(size) ? 92 : 76;
        return "s".equals(size) ? 100 : "l".equals(size) ? 156 : 128;
    }

    String uiFont() {
        String font = settings.getString(display, "uiFont", "system");
        if ("condensed".equals(font)) return "sans-serif-condensed";
        if ("serif".equals(font)) return "serif";
        if ("mono".equals(font)) return "monospace";
        return "sans-serif";
    }

    String clockFont() {
        String font = settings.getString(display, "clockFont", "system");
        String weight = settings.getString(display, "clockWeight", "thin");
        if ("serif".equals(font)) return "serif";
        if ("mono".equals(font)) return "monospace";
        if ("hand".equals(font)) return "cursive";
        if ("condensed".equals(font)) return "sans-serif-condensed";
        if ("bold".equals(weight)) return "sans-serif-black";
        if ("regular".equals(weight)) return "sans-serif";
        return "sans-serif-thin";
    }

    int clockTypefaceStyle() {
        return "bold".equals(settings.getString(display, "clockWeight", "thin"))
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL;
    }

    private int blend(int base, int overlay, float amount) {
        float inverse = 1f - amount;
        return Color.rgb(
                Math.round(Color.red(base) * inverse + Color.red(overlay) * amount),
                Math.round(Color.green(base) * inverse + Color.green(overlay) * amount),
                Math.round(Color.blue(base) * inverse + Color.blue(overlay) * amount));
    }
}
