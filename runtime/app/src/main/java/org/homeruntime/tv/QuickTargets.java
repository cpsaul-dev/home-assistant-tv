package org.homeruntime.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hogar outside the app: the favourites shown in widgets, quick settings tiles, Android device
 * controls and icon shortcuts. They follow the dashboard's favourites, in the dashboard's order.
 */
final class QuickTargets {
    private static final String CACHE = "quick_targets";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private QuickTargets() {}

    /** A favourite as the outside surfaces show it. {@code brightness} is 0–100 or -1. */
    record Target(String id, String label, String state, int brightness) {
        String domain() { return id.substring(0, Math.max(0, id.indexOf('.'))); }
        boolean active() { return active(state); }
        boolean available() { return !"unavailable".equals(state) && !"unknown".equals(state) || stateless(); }
        boolean stateless() { return Set.of("scene", "script", "automation", "button", "input_button").contains(domain()); }
        boolean actionable() { return !HomeAssistant.quickService(id).isEmpty(); }
        int icon() { return QuickTargets.icon(domain()); }

        static boolean active(String state) {
            return Set.of("on", "open", "opening", "unlocked", "playing", "heat", "cool", "heat_cool", "auto",
                    "cleaning", "armed_home", "armed_away", "armed_night").contains(state);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("label", label).put("state", state).put("brightness", brightness);
        }

        static Target from(JSONObject value) {
            return new Target(value.optString("id"), value.optString("label"), value.optString("state"),
                    value.optInt("brightness", -1));
        }
    }

    static int icon(String domain) {
        return switch (domain) {
            case "light" -> R.drawable.ic_home_bulb;
            case "switch", "input_boolean" -> R.drawable.ic_home_outlet;
            case "lock" -> R.drawable.ic_home_lock;
            case "scene", "script", "automation", "button", "input_button" -> R.drawable.ic_robot_play;
            case "climate", "water_heater" -> R.drawable.ic_sensor_temperature;
            case "cover" -> R.drawable.ic_shade;
            case "fan" -> R.drawable.ic_unit_fan;
            case "humidifier", "valve" -> R.drawable.ic_sensor_humidity;
            case "media_player" -> R.drawable.ic_robot_speaker;
            case "vacuum", "lawn_mower" -> R.drawable.ic_home_robot;
            case "alarm_control_panel", "siren" -> R.drawable.ic_shield;
            default -> R.drawable.ic_home_device;
        };
    }

    static SharedPreferences connection(Context context) {
        return context.getSharedPreferences("connection", Context.MODE_PRIVATE);
    }

    /** Favourite entity IDs in the dashboard order (pure, unit tested). */
    static List<String> ordered(Set<String> favourites, String order) {
        var result = new ArrayList<String>();
        if (order != null && !order.isEmpty()) {
            for (String id : order.split("\n")) if (favourites.contains(id) && !result.contains(id)) result.add(id);
        }
        favourites.stream().filter(id -> !result.contains(id)).sorted().forEach(result::add);
        return result;
    }

    static List<String> favourites(Context context) {
        var settings = connection(context);
        return ordered(settings.getStringSet("favorite_devices", Set.of()), settings.getString("dashboard_tile_order", ""));
    }

    /** Builds targets from /api/states for the given IDs, keeping their order (pure, unit tested). */
    static List<Target> fromStates(List<String> ids, JSONArray states) {
        Map<String, JSONObject> byId = new LinkedHashMap<>();
        for (int i = 0; i < states.length(); i++) {
            var value = states.optJSONObject(i);
            if (value != null) byId.put(value.optString("entity_id"), value);
        }
        var targets = new ArrayList<Target>();
        for (String id : ids) {
            var value = byId.get(id);
            if (value == null) continue;
            var attributes = value.optJSONObject("attributes");
            String label = attributes == null ? id : attributes.optString("friendly_name", id);
            int brightness = -1;
            if (id.startsWith("light.") && attributes != null && !attributes.isNull("brightness")) {
                brightness = Math.round(attributes.optInt("brightness", 0) * 100f / 255f);
            }
            targets.add(new Target(id, label, value.optString("state"), brightness));
        }
        return targets;
    }

    /** Last known favourites, for drawing without waiting for the network. */
    static List<Target> cached(Context context) {
        var targets = new ArrayList<Target>();
        try {
            var saved = new JSONArray(context.getSharedPreferences(CACHE, Context.MODE_PRIVATE).getString("targets", "[]"));
            for (int i = 0; i < saved.length(); i++) targets.add(Target.from(saved.getJSONObject(i)));
        } catch (JSONException damaged) {
            // Drawn empty until the next refresh.
        }
        return targets;
    }

    static Target cached(Context context, String id) {
        for (var target : cached(context)) if (target.id().equals(id)) return target;
        return null;
    }

    /** Reads the favourites from Home Assistant and redraws every outside surface. Worker thread. */
    static List<Target> load(Context context) throws Exception {
        var connection = connection(context);
        if (!connection.contains("url")) return List.of();
        var targets = fromStates(favourites(context), HomeConnection.open(connection).states(0));
        var saved = new JSONArray();
        for (var target : targets) saved.put(target.json());
        context.getSharedPreferences(CACHE, Context.MODE_PRIVATE).edit().putString("targets", saved.toString()).apply();
        return targets;
    }

    /** Refreshes in the background and redraws widgets, tiles and shortcuts. */
    static void refresh(Context context) {
        var app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                load(app);
            } catch (Exception offline) {
                // Keep the cached state.
            }
            redraw(app);
        });
    }

    static void redraw(Context app) {
        QuickWidget.updateAll(app);
        QuickTile.requestAll(app);
        QuickShortcuts.publish(app);
    }

    /** Runs a favourite's one-tap action, then refreshes. {@code done} runs on the worker with the result. */
    static void act(Context context, String id, java.util.function.Consumer<Boolean> done) {
        var app = context.getApplicationContext();
        WORKER.execute(() -> {
            boolean ok;
            try {
                HomeConnection.open(connection(app)).quickAction(id);
                ok = true;
            } catch (Exception failed) {
                Diagnostics.record(app, "quick_action_error");
                ok = false;
            }
            try {
                Thread.sleep(600);
                load(app);
            } catch (Exception offline) {
                // Keep the cached state.
            }
            redraw(app);
            if (done != null) done.accept(ok);
        });
    }
}
