package com.kirdev.pulsedeckpanel.legacy;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class LegacyPairingStore {
    private static final String TAG = "LegacyPairing";
    private static final String PREFS = "paired_computers";
    private static final String PCS = "pcs";
    private static final String ACTIVE = "active";
    private final SharedPreferences preferences;

    LegacyPairingStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    void migrate(SharedPreferences legacy) {
        String host = legacy.getString("host", null);
        String fingerprint = legacy.getString("fingerprint", null);
        String token = legacy.getString("token_enc", null);
        if (host != null && fingerprint != null && token != null && all().isEmpty()) {
            save(host, legacy.getInt("port", 8767), fingerprint,
                    legacy.getString("name", host), token);
            if (all().isEmpty()) return; // keep the old keys until the token is stored
        }
        legacy.edit().remove("host").remove("port").remove("fingerprint")
                .remove("token_enc").remove("token").remove("name").apply();
    }

    synchronized List<PairedPc> all() {
        ArrayList<PairedPc> result = new ArrayList<>();
        try {
            JSONArray pcs = new JSONArray(preferences.getString(PCS, "[]"));
            for (int i = 0; i < pcs.length(); i++) {
                JSONObject item = pcs.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id");
                String host = item.optString("host");
                String fingerprint = item.optString("fingerprint");
                String token = item.optString("token_enc");
                if (!id.isEmpty() && !host.isEmpty() && !fingerprint.isEmpty() && !token.isEmpty()) {
                    result.add(new PairedPc(id, item.optString("name", host), host,
                            item.optInt("port", 8767), fingerprint, token));
                }
            }
        } catch (JSONException e) {
            Log.e(TAG, "Invalid paired-computer list", e);
        }
        return result;
    }

    synchronized PairedPc active() {
        List<PairedPc> pcs = all();
        String activeId = preferences.getString(ACTIVE, null);
        for (PairedPc pc : pcs) if (pc.id.equals(activeId)) return pc;
        return pcs.isEmpty() ? null : pcs.get(0);
    }

    synchronized void save(String host, int port, String fingerprint, String name, String encryptedToken) {
        try {
            String id = fingerprint.toUpperCase(java.util.Locale.US);
            JSONArray updated = new JSONArray();
            for (PairedPc pc : all()) {
                if (!pc.id.equals(id)) updated.put(toJson(pc));
            }
            updated.put(new JSONObject().put("id", id).put("name", name).put("host", host)
                    .put("port", port).put("fingerprint", fingerprint).put("token_enc", encryptedToken));
            preferences.edit().putString(PCS, updated.toString()).putString(ACTIVE, id).apply();
        } catch (JSONException e) {
            Log.e(TAG, "Could not save paired computer", e);
        }
    }

    synchronized void activate(String id) {
        for (PairedPc pc : all()) {
            if (pc.id.equals(id)) {
                preferences.edit().putString(ACTIVE, id).apply();
                return;
            }
        }
    }

    synchronized void updateEndpoint(String id, String host, int port) {
        try {
            JSONArray updated = new JSONArray();
            for (PairedPc pc : all()) {
                if (pc.id.equals(id)) {
                    updated.put(new JSONObject().put("id", pc.id).put("name", pc.name).put("host", host)
                            .put("port", port).put("fingerprint", pc.fingerprint).put("token_enc", pc.encryptedToken));
                } else {
                    updated.put(toJson(pc));
                }
            }
            preferences.edit().putString(PCS, updated.toString()).apply();
        } catch (JSONException e) {
            Log.e(TAG, "Could not update paired computer address", e);
        }
    }

    synchronized void forget(String id) {
        try {
            JSONArray updated = new JSONArray();
            for (PairedPc pc : all()) {
                if (!pc.id.equals(id)) updated.put(toJson(pc));
            }
            String active = preferences.getString(ACTIVE, null);
            if (id.equals(active)) active = updated.length() == 0 ? null : updated.optJSONObject(0).optString("id");
            preferences.edit().putString(PCS, updated.toString()).putString(ACTIVE, active).apply();
        } catch (JSONException e) {
            Log.e(TAG, "Could not remove paired computer", e);
        }
    }

    private JSONObject toJson(PairedPc pc) throws JSONException {
        return new JSONObject().put("id", pc.id).put("name", pc.name).put("host", pc.host)
                .put("port", pc.port).put("fingerprint", pc.fingerprint).put("token_enc", pc.encryptedToken);
    }

    static final class PairedPc {
        final String id;
        final String name;
        final String host;
        final int port;
        final String fingerprint;
        final String encryptedToken;

        PairedPc(String id, String name, String host, int port, String fingerprint, String encryptedToken) {
            this.id = id;
            this.name = name;
            this.host = host;
            this.port = port;
            this.fingerprint = fingerprint;
            this.encryptedToken = encryptedToken;
        }
    }
}
