package org.homeruntime.tv;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

record RingProfile(int level, List<Double> hz) {
    static final RingProfile DEFAULT = new RingProfile(1,List.of());

    RingProfile {
        if (level < 0 || level > 2 || hz.size() > 6) throw new IllegalArgumentException();
        hz = List.copyOf(hz);
        for (double value : hz)
            if (!Double.isFinite(value) || value < 30 || value > 8000) throw new IllegalArgumentException();
    }

    static RingProfile parse(int level, JSONArray values) {
        if (values == null || values.length() > 6) throw new IllegalArgumentException();
        var result = new ArrayList<Double>();
        for (int i=0;i<values.length();i++) result.add(values.optDouble(i));
        return new RingProfile(level,result);
    }

    static RingProfile read(SharedPreferences prefs, String scope, String event) {
        var key = "ring_audio_" + scope + "_" + event;
        try {
            return parse(prefs.getInt(key,1),new JSONArray(prefs.getString(key+"_hz","[]")));
        } catch (org.json.JSONException | IllegalArgumentException error) { return DEFAULT; }
    }

    void save(SharedPreferences prefs, String scope, String event) {
        var key = "ring_audio_" + scope + "_" + event;
        prefs.edit().putInt(key,level).putString(key+"_hz",hz.toString())
                .putBoolean(RingCallActivity.VOICE,true).apply();
    }

    String script() { return "configureVoice("+hz+","+level+");"; }
}
