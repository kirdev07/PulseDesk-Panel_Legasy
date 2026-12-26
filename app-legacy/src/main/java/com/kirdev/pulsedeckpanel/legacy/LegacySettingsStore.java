package com.kirdev.pulsedeckpanel.legacy;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

final class LegacySettingsStore {
    private static final String PREFS = "settings";
    private static final String DISPLAY = "display_v2";
    private final SharedPreferences preferences;

    LegacySettingsStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    JSONObject readDisplay() {
        String saved = preferences.getString(DISPLAY, null);
        if (saved == null) return new JSONObject();
        try {
            return new JSONObject(saved);
        } catch (JSONException e) {
            Log.e("LegacySettings", "Invalid saved display settings", e);
            return new JSONObject();
        }
    }

    void saveDisplay(JSONObject settings) throws JSONException {
        preferences.edit().putString(DISPLAY, settings.toString()).apply();
    }

    void setBoolean(String key, boolean value) {
        if ("background".equals(key) || "openOnUnlock".equals(key)) {
            preferences.edit().putBoolean("background".equals(key) ? "background" : "open_on_unlock", value).apply();
        }
    }

    String getString(JSONObject display, String key, String fallback) {
        return display == null ? fallback : display.optString(key, fallback);
    }

    boolean getBoolean(JSONObject display, String key, boolean fallback) {
        if ("background".equals(key) || "openOnUnlock".equals(key)) {
            String storedKey = "background".equals(key) ? "background" : "open_on_unlock";
            return preferences.getBoolean(storedKey, fallback);
        }
        return display == null ? fallback : display.optBoolean(key, fallback);
    }

    int getInt(JSONObject display, String key, int fallback) {
        if (key.startsWith("limit")) {
            JSONObject limits = display == null ? null : display.optJSONObject("limits");
            return limits == null ? fallback : limits.optInt(key.substring(5), fallback);
        }
        return display == null ? fallback : display.optInt(key, fallback);
    }

    double getDouble(JSONObject display, String key, double fallback) {
        return display == null ? fallback : display.optDouble(key, fallback);
    }
}
