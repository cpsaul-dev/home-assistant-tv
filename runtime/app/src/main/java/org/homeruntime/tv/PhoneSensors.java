package org.homeruntime.tv;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Phone data sent to Home Assistant through the mobile_app webhook, as the Companion app does.
 * Each value has its own switch. Nothing is sent until the person turns one on.
 * The webhook ID stays in {@link TokenStore}: never put it in a log, an Intent or a notification.
 */
final class PhoneSensors {
    static final String BATTERY = "battery";
    static final String WIFI = "wifi";
    static final String ALARM = "alarm";
    static final String DND = "dnd";
    static final String STEPS = "steps";
    static final List<String> GROUPS = List.of(BATTERY, WIFI, ALARM, DND, STEPS);

    private static final String PREFERENCES = "phone_sensors";

    private PhoneSensors() {}

    /** One Home Assistant entity. A group (battery, wifi…) can send several. */
    record Definition(String uniqueId, String group, String name, String type, String icon,
                      String deviceClass, String unit, String stateClass, String category) {}

    static final List<Definition> DEFINITIONS = List.of(
            new Definition("battery_level", BATTERY, "Batería", "sensor", "mdi:battery",
                    "battery", "%", "measurement", "diagnostic"),
            new Definition("battery_state", BATTERY, "Estado de la batería", "sensor", "mdi:battery-charging",
                    null, null, null, "diagnostic"),
            new Definition("is_charging", BATTERY, "Cargando", "binary_sensor", "mdi:power-plug",
                    "plug", null, null, null),
            new Definition("charger_type", BATTERY, "Tipo de cargador", "sensor", "mdi:power-plug",
                    null, null, null, "diagnostic"),
            new Definition("wifi_connection", WIFI, "Wifi", "sensor", "mdi:wifi",
                    null, null, null, null),
            new Definition("next_alarm", ALARM, "Próxima alarma", "sensor", "mdi:alarm",
                    "timestamp", null, null, null),
            new Definition("do_not_disturb", DND, "No molestar", "sensor", "mdi:minus-circle",
                    null, null, null, null),
            new Definition("daily_steps", STEPS, "Pasos de hoy", "sensor", "mdi:walk",
                    null, "pasos", "total_increasing", null));

    /** A reading ready to send. {@code state} is a String, Number or Boolean. */
    record Reading(String uniqueId, Object state) {}

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context, String group) {
        return settings(context).getBoolean("on_" + group, false);
    }

    static boolean anyEnabled(Context context) {
        for (String group : GROUPS) if (enabled(context, group)) return true;
        return false;
    }

    static void setEnabled(Context context, String group, boolean on) {
        settings(context).edit().putBoolean("on_" + group, on).apply();
        PhoneSensorsJob.reschedule(context);
    }

    static long lastSent(Context context) {
        return settings(context).getLong("last_sent", 0);
    }

    static boolean needsPermission(String group) {
        return STEPS.equals(group);
    }

    static boolean permitted(Context context, String group) {
        if (!STEPS.equals(group) || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return true;
        return context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED;
    }

    // ---------------------------------------------------------------------------------------
    // Payloads (pure, unit tested)

    static JSONObject registerSensor(Definition definition, Object state) throws JSONException {
        var data = new JSONObject()
                .put("unique_id", definition.uniqueId())
                .put("name", definition.name())
                .put("type", definition.type())
                .put("icon", definition.icon())
                .put("state", state == null ? JSONObject.NULL : state);
        if (definition.deviceClass() != null) data.put("device_class", definition.deviceClass());
        if (definition.unit() != null) data.put("unit_of_measurement", definition.unit());
        if (definition.stateClass() != null) data.put("state_class", definition.stateClass());
        if (definition.category() != null) data.put("entity_category", definition.category());
        return new JSONObject().put("type", "register_sensor").put("data", data);
    }

    static JSONObject updateStates(List<Reading> readings) throws JSONException {
        var data = new JSONArray();
        for (var reading : readings) {
            var definition = definition(reading.uniqueId());
            if (definition == null) continue;
            data.put(new JSONObject()
                    .put("unique_id", reading.uniqueId())
                    .put("type", definition.type())
                    .put("icon", definition.icon())
                    .put("state", reading.state() == null ? JSONObject.NULL : reading.state()));
        }
        return new JSONObject().put("type", "update_sensor_states").put("data", data);
    }

    static Definition definition(String uniqueId) {
        for (var definition : DEFINITIONS) if (definition.uniqueId().equals(uniqueId)) return definition;
        return null;
    }

    static String batteryState(int status) {
        return switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING -> "charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging";
            case BatteryManager.BATTERY_STATUS_FULL -> "full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging";
            default -> "unknown";
        };
    }

    static String chargerType(int plugged) {
        return switch (plugged) {
            case BatteryManager.BATTERY_PLUGGED_AC -> "ac";
            case BatteryManager.BATTERY_PLUGGED_USB -> "usb";
            case BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless";
            case BatteryManager.BATTERY_PLUGGED_DOCK -> "dock";
            default -> "none";
        };
    }

    static String interruptionFilter(int filter) {
        return switch (filter) {
            case NotificationManager.INTERRUPTION_FILTER_ALL -> "off";
            case NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority_only";
            case NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms_only";
            case NotificationManager.INTERRUPTION_FILTER_NONE -> "total_silence";
            default -> "unknown";
        };
    }

    /** Wi-Fi names come quoted from Android, or hidden as "<unknown ssid>" without location access. */
    static String ssid(String raw) {
        if (raw == null) return "";
        String value = raw.strip();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length() - 1);
        if (value.equalsIgnoreCase("<unknown ssid>") || value.equals("0x")) return "";
        return value.length() > 64 ? value.substring(0, 64) : value;
    }

    /**
     * Steps today from a counter that only grows since the phone started. The base is the first
     * reading of the day, and a counter lower than the base means the phone restarted.
     * Returns {base day, base value, steps today}.
     */
    static long[] dailySteps(long savedDay, long savedBase, long today, long counter) {
        if (savedDay != today || counter < savedBase) return new long[] {today, counter, 0};
        return new long[] {today, savedBase, counter - savedBase};
    }

    // ---------------------------------------------------------------------------------------
    // Reading the phone

    static List<Reading> read(Context context) {
        var readings = new ArrayList<Reading>();
        if (enabled(context, BATTERY)) {
            var battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery != null) {
                int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (level >= 0 && scale > 0) readings.add(new Reading("battery_level", Math.round(level * 100f / scale)));
                readings.add(new Reading("battery_state",
                        batteryState(battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1))));
                readings.add(new Reading("is_charging", plugged != 0));
                readings.add(new Reading("charger_type", chargerType(plugged)));
            }
        }
        if (enabled(context, WIFI)) readings.add(new Reading("wifi_connection", wifi(context)));
        if (enabled(context, ALARM)) {
            var alarms = context.getSystemService(AlarmManager.class);
            var next = alarms == null ? null : alarms.getNextAlarmClock();
            readings.add(new Reading("next_alarm", next == null ? null
                    : Instant.ofEpochMilli(next.getTriggerTime()).toString()));
        }
        if (enabled(context, DND)) {
            var notifications = context.getSystemService(NotificationManager.class);
            readings.add(new Reading("do_not_disturb", notifications == null ? "unknown"
                    : interruptionFilter(notifications.getCurrentInterruptionFilter())));
        }
        if (enabled(context, STEPS) && permitted(context, STEPS)) {
            long steps = steps(context);
            if (steps >= 0) readings.add(new Reading("daily_steps", steps));
        }
        return readings;
    }

    @SuppressWarnings("deprecation")
    private static String wifi(Context context) {
        var connectivity = context.getSystemService(ConnectivityManager.class);
        var network = connectivity == null ? null : connectivity.getActiveNetwork();
        var capabilities = network == null ? null : connectivity.getNetworkCapabilities(network);
        if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "<not connected>";
        var manager = context.getApplicationContext().getSystemService(WifiManager.class);
        String name = manager == null ? "" : ssid(manager.getConnectionInfo().getSSID());
        return name.isEmpty() ? "<connected>" : name;
    }

    /** Waits up to two seconds for the step counter. Returns -1 when the phone has none. */
    private static long steps(Context context) {
        var manager = context.getSystemService(SensorManager.class);
        var counter = manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (counter == null) return -1;
        var value = new long[] {-1};
        var ready = new CountDownLatch(1);
        var listener = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent event) {
                value[0] = (long) event.values[0];
                ready.countDown();
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        var thread = new android.os.HandlerThread("hogar-steps");
        thread.start();
        try {
            manager.registerListener(listener, counter, SensorManager.SENSOR_DELAY_NORMAL,
                    new android.os.Handler(thread.getLooper()));
            if (!ready.await(2, TimeUnit.SECONDS) || value[0] < 0) return -1;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return -1;
        } finally {
            manager.unregisterListener(listener);
            thread.quitSafely();
        }
        var preferences = settings(context);
        long today = LocalDate.now(ZoneId.systemDefault()).toEpochDay();
        var result = dailySteps(preferences.getLong("steps_day", -1), preferences.getLong("steps_base", 0), today, value[0]);
        preferences.edit().putLong("steps_day", result[0]).putLong("steps_base", result[1]).apply();
        return result[2];
    }

    // ---------------------------------------------------------------------------------------
    // Sending

    /** Thrown when Home Assistant deleted this phone's registration (HTTP 410). */
    static final class Gone extends java.io.IOException {
        Gone() { super("Registration removed"); }
    }

    /** The phone's mobile_app registration, created when missing. Shared with native notifications. */
    static synchronized String hook(Context context, SharedPreferences connection, HomeAssistant home) throws Exception {
        String scope = HomeConnection.scope(connection);
        var store = new TokenStore(connection, MobileChannel.key(scope));
        String hook = store.read();
        if (!hook.isEmpty()) return hook;
        String version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        var registration = MobileChannel.registration(FirebaseAlerts.device(connection), version,
                android.os.Build.VERSION.RELEASE);
        hook = home.registerMobile(registration);
        if (!scope.equals(HomeConnection.scope(connection))) throw new java.io.IOException("Home changed");
        store.save(connection.edit(), hook);
        return hook;
    }

    /** Forgets a registration that Home Assistant removed, so the next send creates a new one. */
    static synchronized void forget(Context context, SharedPreferences connection) {
        String key = MobileChannel.key(HomeConnection.scope(connection));
        connection.edit().remove(key + "iv").remove(key + "ciphertext").apply();
        settings(context).edit().remove("registered").remove("registered_scope").apply();
    }

    /** Sends the enabled readings. Runs on a worker thread. */
    static synchronized void sync(Context context) throws Exception {
        if (!anyEnabled(context)) return;
        var connection = RingWatch.settings(context);
        if (!connection.contains("url")) return;
        var home = HomeConnection.open(connection);
        try {
            send(context, connection, home);
        } catch (Gone gone) {
            forget(context, connection);
            send(context, connection, home);
        }
    }

    private static void send(Context context, SharedPreferences connection, HomeAssistant home) throws Exception {
        String scope = HomeConnection.scope(connection);
        String hook = hook(context, connection, home);
        var readings = read(context);
        if (readings.isEmpty()) return;
        var preferences = settings(context);
        Set<String> registered = new LinkedHashSet<>(scope.equals(preferences.getString("registered_scope", ""))
                ? preferences.getStringSet("registered", Set.of()) : Set.of());
        for (var reading : readings) {
            if (registered.contains(reading.uniqueId())) continue;
            home.mobileWebhook(hook, registerSensor(definition(reading.uniqueId()), reading.state()));
            registered.add(reading.uniqueId());
            preferences.edit().putString("registered_scope", scope).putStringSet("registered", new LinkedHashSet<>(registered)).apply();
        }
        var answer = home.mobileWebhook(hook, updateStates(readings));
        // Home Assistant answers per sensor; "not_registered" means the entity was deleted there.
        boolean missing = false;
        for (var reading : readings) {
            var result = answer.optJSONObject(reading.uniqueId());
            var error = result == null ? null : result.optJSONObject("error");
            if (error != null && "not_registered".equals(error.optString("code"))) {
                registered.remove(reading.uniqueId());
                missing = true;
            }
        }
        if (missing) {
            preferences.edit().putStringSet("registered", new LinkedHashSet<>(registered)).apply();
            for (var reading : readings) {
                if (registered.contains(reading.uniqueId())) continue;
                home.mobileWebhook(hook, registerSensor(definition(reading.uniqueId()), reading.state()));
                registered.add(reading.uniqueId());
            }
            preferences.edit().putStringSet("registered", new LinkedHashSet<>(registered)).apply();
        }
        preferences.edit().putLong("last_sent", System.currentTimeMillis()).apply();
    }

    /** Short text for the settings row, e.g. "78 % · cargando". Read on a worker thread for steps. */
    static String summary(Context context, String group, List<Reading> readings) {
        java.util.Map<String, Object> values = new java.util.HashMap<>();
        for (var reading : readings) values.put(reading.uniqueId(), reading.state());
        return switch (group) {
            case BATTERY -> {
                Object level = values.get("battery_level");
                boolean charging = Boolean.TRUE.equals(values.get("is_charging"));
                yield level == null ? "" : context.getString(charging ? R.string.phone_battery_charging
                        : R.string.phone_battery_level, ((Number) level).intValue());
            }
            case WIFI -> {
                Object value = values.get("wifi_connection");
                if (value == null) yield "";
                if ("<not connected>".equals(value)) yield context.getString(R.string.phone_wifi_off);
                if ("<connected>".equals(value)) yield context.getString(R.string.phone_wifi_on);
                yield context.getString(R.string.phone_wifi_named, value);
            }
            case ALARM -> {
                if (!values.containsKey("next_alarm")) yield "";
                Object value = values.get("next_alarm");
                if (value == null) yield context.getString(R.string.phone_alarm_none);
                var time = Instant.parse((String) value).atZone(ZoneId.systemDefault());
                var format = java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.SHORT)
                        .withLocale(context.getResources().getConfiguration().getLocales().get(0));
                yield format.format(time);
            }
            case DND -> {
                Object value = values.get("do_not_disturb");
                yield "off".equals(value) ? context.getString(R.string.phone_dnd_off)
                        : value == null ? "" : context.getString(R.string.phone_dnd_on);
            }
            case STEPS -> {
                Object value = values.get("daily_steps");
                yield value == null ? "" : String.format(Locale.getDefault(), "%,d", ((Number) value).longValue());
            }
            default -> "";
        };
    }
}
