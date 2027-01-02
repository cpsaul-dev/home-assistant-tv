package org.homeruntime.tv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * NovaLocate, the locator app on this same phone. It tells which watched objects were left behind. Both apps check
 * each other's certificate, and no position comes this way: Hogar sends its Home zone and gets a yes or a no.
 */
final class NovaLocate {
    static final String PACKAGE = "com.cpsaul.novalocate";
    /** SHA-256 of the certificate of every NovaLocate release since 0.2.0. It is public. */
    private static final String CERTIFICATE = "12e21f9bb5b5a83c08db7d60bd52b7e54d28b76614f8517d6764e90f0a83dac6";
    private static final String OBJECTS = PACKAGE + ".hogar";

    private NovaLocate() {}

    /** {@code heardAt} is the wall clock, 0 if unknown. {@code atHome} is null when the place is not known. */
    record Item(String key, String name, boolean left, long heardAt, Boolean atHome, boolean notified) {}

    static boolean trusted(Context context, String provider) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !PACKAGE.equals(provider)) return false;
        return context.getPackageManager().hasSigningCertificate(PACKAGE, bytes(CERTIFICATE),
                PackageManager.CERT_INPUT_SHA256);
    }

    /** Installed, and recent enough to share its objects. */
    static boolean available(Context context) {
        return trusted(context, PACKAGE)
                && context.getPackageManager().resolveContentProvider(OBJECTS, 0) != null;
    }

    static Intent open(Context context) {
        return context.getPackageManager().getLaunchIntentForPackage(PACKAGE);
    }

    /**
     * The watched objects, or only those in {@code keys} when not null. Null if NovaLocate did not answer.
     * {@code follow} says whether it has to tell about changes; null leaves that as it is. Not for the main thread.
     */
    static List<Item> list(Context context, Collection<String> keys, HomeAssistant.HomeZone home, Boolean follow) {
        if (!available(context)) return null;
        var extras = new Bundle();
        if (keys != null) extras.putStringArray("keys", keys.toArray(new String[0]));
        if (follow != null) extras.putBoolean("follow", follow);
        if (home != null) {
            extras.putDouble("latitude", home.latitude());
            extras.putDouble("longitude", home.longitude());
            extras.putDouble("radius", home.radius());
        }
        try {
            var answer = context.getContentResolver().call(Uri.parse("content://" + OBJECTS), "objects", null, extras);
            return answer == null ? null : read(answer.getString("objects"));
        } catch (RuntimeException | JSONException unavailable) {
            Diagnostics.record(context, "locators_unavailable");
            return null;
        }
    }

    static List<Item> read(String text) throws JSONException {
        var items = new ArrayList<Item>();
        var list = new JSONArray(text == null ? "[]" : text);
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            String key = item.optString("key");
            if (!validKey(key)) continue;
            String name = item.optString("name").strip();
            items.add(new Item(key, name.length() > 60 ? name.substring(0, 60) : name, item.optBoolean("left"),
                    Math.max(0, item.optLong("heard_at")),
                    item.has("at_home") ? (Boolean) item.optBoolean("at_home") : null, item.optBoolean("notified")));
        }
        return items;
    }

    static boolean validKey(String key) {
        return key.matches("[0-9a-f]{16}");
    }

    private static byte[] bytes(String hex) {
        var result = new byte[hex.length() / 2];
        for (int i = 0; i < result.length; i++) result[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        return result;
    }
}
