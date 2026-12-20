package org.homeruntime.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Several homes on one phone. The active home always lives in the "connection" preferences, which
 * the whole app reads. Every other home is a saved copy of those preferences in its own file, so a
 * switch is a swap of copies: each home keeps its session, favourites and notices, and switching
 * never asks to sign in again. The encrypted token is copied as it is; the Keystore key is shared.
 * Writes use commit(): the activity is recreated right after, and must read the new home.
 */
@android.annotation.SuppressLint("ApplySharedPref")
final class Homes {
    private static final String INDEX = "homes";
    private static final String ORDER = "order";
    private static final String ACTIVE = "active";

    record Home(String id, String name, String address, boolean active) {}

    private Homes() {}

    private static SharedPreferences index(Context context) {
        return context.getSharedPreferences(INDEX, Context.MODE_PRIVATE);
    }

    private static SharedPreferences saved(Context context, String id) {
        if (!id.matches("[0-9a-f-]{36}")) throw new IllegalArgumentException("Invalid home");
        return context.getSharedPreferences("home_" + id, Context.MODE_PRIVATE);
    }

    static List<String> order(SharedPreferences index) {
        var ids = new ArrayList<String>();
        try {
            var array = new JSONArray(index.getString(ORDER, "[]"));
            for (int i = 0; i < array.length(); i++) {
                String id = array.optString(i);
                if (id.matches("[0-9a-f-]{36}") && !ids.contains(id)) ids.add(id);
            }
        } catch (JSONException broken) {
            return ids;
        }
        return ids;
    }

    /** The id of the active home, created the first time. */
    static synchronized String activeId(Context context) {
        var index = index(context);
        String id = index.getString(ACTIVE, "");
        var ids = order(index);
        if (id.isEmpty()) id = UUID.randomUUID().toString();
        if (!ids.contains(id)) ids.add(0, id);
        index.edit().putString(ACTIVE, id).putString(ORDER, new JSONArray(ids).toString()).apply();
        return id;
    }

    /** All homes, the active one first in its saved place. Names come from the dashboard cache. */
    static List<Home> list(Context context) {
        String active = activeId(context);
        var connection = context.getSharedPreferences("connection", Context.MODE_PRIVATE);
        var store = HomeStore.of(context);
        var homes = new ArrayList<Home>();
        for (String id : order(index(context))) {
            var prefs = id.equals(active) ? connection : saved(context, id);
            String address = prefs.getString("url", "");
            if (address.isEmpty() && !id.equals(active)) continue;
            var entry = address.isEmpty() ? null : store.load(HomeConnection.scope(prefs));
            String name = entry == null ? "" : entry.name;
            homes.add(new Home(id, name, address, id.equals(active)));
        }
        return homes;
    }

    /** Saves the active home and makes {@code id} the active one. Main thread is fine. */
    static synchronized void switchTo(Context context, String id) {
        String current = activeId(context);
        if (current.equals(id)) return;
        var connection = context.getSharedPreferences("connection", Context.MODE_PRIVATE);
        copy(connection, saved(context, current));
        var target = saved(context, id);
        copy(target, connection);
        target.edit().clear().commit();
        index(context).edit().putString(ACTIVE, id).commit();
        settle(context, connection);
    }

    /** Saves the active home and empties the connection, so the setup flow adds a new home. */
    static synchronized void addNew(Context context) {
        String current = activeId(context);
        var connection = context.getSharedPreferences("connection", Context.MODE_PRIVATE);
        if (connection.getString("url", "").isEmpty()) return;
        copy(connection, saved(context, current));
        connection.edit().clear().commit();
        String id = UUID.randomUUID().toString();
        var index = index(context);
        var ids = order(index);
        ids.add(id);
        index.edit().putString(ACTIVE, id).putString(ORDER, new JSONArray(ids).toString()).commit();
        settle(context, connection);
    }

    /** Removes a saved (not active) home and its copy. */
    static synchronized void remove(Context context, String id) {
        if (id.equals(activeId(context))) return;
        saved(context, id).edit().clear().commit();
        var index = index(context);
        var ids = order(index);
        ids.remove(id);
        index.edit().putString(ORDER, new JSONArray(ids).toString()).commit();
    }

    private static void settle(Context context, SharedPreferences connection) {
        RemoteAccess.reload(connection);
        QuickTargets.refresh(context);
        PhoneSensorsJob.now(context);
    }

    @SuppressWarnings("unchecked")
    static void copy(SharedPreferences from, SharedPreferences to) {
        var editor = to.edit().clear();
        for (Map.Entry<String, ?> entry : from.getAll().entrySet()) {
            Object value = entry.getValue();
            String key = entry.getKey();
            if (value instanceof String text) editor.putString(key, text);
            else if (value instanceof Boolean flag) editor.putBoolean(key, flag);
            else if (value instanceof Integer number) editor.putInt(key, number);
            else if (value instanceof Long number) editor.putLong(key, number);
            else if (value instanceof Float number) editor.putFloat(key, number);
            else if (value instanceof Set<?> set) editor.putStringSet(key, (Set<String>) set);
        }
        if (!editor.commit()) throw new IllegalStateException("Home not saved");
    }
}
