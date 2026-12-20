package org.homeruntime.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.SystemClock;

import java.net.HttpURLConnection;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import okhttp3.Interceptor;

/**
 * Chooses between the home address (inside the house) and the outside address, such as Casa
 * Server's Cloudflare tunnel, the way the Home Assistant app does.
 *
 * <p>The saved "url" stays the home's identity: tokens, caches and registrations are keyed by it.
 * Only the address used for requests changes. Outside, requests to the outside host carry the
 * Cloudflare Access service token when one is set. The token is kept encrypted and never goes to
 * any other host.
 */
final class RemoteAccess {
    static final String EXTERNAL = "external_url";
    static final String SSIDS = "home_ssids";
    static final String ACCESS_ID = "cf_access_id";
    private static final String SECRET = "cf_access_";
    private static final long PROBE_TTL_MS = 60_000;

    enum Route { HOME, OUTSIDE, DEVICE }

    record Gate(String host, String id, String secret) {
        boolean covers(String other) {
            return other != null && host.equalsIgnoreCase(other) && !id.isEmpty() && !secret.isEmpty();
        }
    }

    /** Always the application context, which lives as long as the process. */
    @android.annotation.SuppressLint("StaticFieldLeak")
    private static volatile Context app;
    private static volatile Gate gate;
    private static volatile Route route = Route.HOME;
    private static volatile String probedNetwork = "";
    private static volatile long probedAt;
    private static volatile boolean probedHome;
    private static final java.util.concurrent.atomic.AtomicBoolean PROBING = new java.util.concurrent.atomic.AtomicBoolean();

    private RemoteAccess() {}

    static void init(Context context) {
        app = context.getApplicationContext();
        reload(context.getSharedPreferences("connection", Context.MODE_PRIVATE));
    }

    /** Rereads the outside host and its Access token after a change or a switch of home. */
    static void reload(SharedPreferences settings) {
        probedAt = 0;
        String host = host(settings.getString(EXTERNAL, ""));
        String id = settings.getString(ACCESS_ID, "");
        String secret = "";
        if (host != null && !id.isEmpty()) {
            try {
                secret = new TokenStore(settings, SECRET).read();
            } catch (Exception unreadable) {
                secret = "";
            }
        }
        gate = host == null ? null : new Gate(host, id, secret);
    }

    /** The outside address, or null when it is not a plain https origin. */
    static String validExternal(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        try {
            var uri = URI.create(trimmed);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !(uri.getRawPath() == null || uri.getRawPath().isEmpty())) return null;
            return "https://" + uri.getHost().toLowerCase(Locale.ROOT) + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static String host(String external) {
        String valid = validExternal(external);
        return valid == null ? null : URI.create(valid).getHost();
    }

    static void save(SharedPreferences settings, String external, String accessId, String accessSecret) throws Exception {
        var editor = settings.edit();
        if (external == null || external.isEmpty()) {
            editor.remove(EXTERNAL).remove(ACCESS_ID).remove(SECRET + "ciphertext").remove(SECRET + "iv");
            if (!editor.commit()) throw new IllegalStateException("Not saved");
        } else {
            editor.putString(EXTERNAL, external);
            if (accessId == null || accessId.isBlank()) {
                editor.remove(ACCESS_ID).remove(SECRET + "ciphertext").remove(SECRET + "iv");
                if (!editor.commit()) throw new IllegalStateException("Not saved");
            } else {
                editor.putString(ACCESS_ID, accessId.trim());
                if (accessSecret != null && !accessSecret.isBlank()) {
                    new TokenStore(settings, SECRET).save(editor, accessSecret.trim());
                } else if (!editor.commit()) throw new IllegalStateException("Not saved");
            }
        }
        reload(settings);
    }

    static boolean hasAccessSecret(SharedPreferences settings) {
        return !settings.getString(SECRET + "ciphertext", "").isEmpty();
    }

    static Set<String> homeWifi(SharedPreferences settings) {
        return new LinkedHashSet<>(settings.getStringSet(SSIDS, Set.of()));
    }

    static void setHomeWifi(SharedPreferences settings, Set<String> names) {
        settings.edit().putStringSet(SSIDS, new LinkedHashSet<>(names)).apply();
        probedAt = 0;
    }

    /** Adds the Cloudflare Access headers, only for the outside host. */
    static void apply(HttpURLConnection connection) {
        var current = gate;
        if (current == null || !current.covers(connection.getURL().getHost())) return;
        connection.setRequestProperty("CF-Access-Client-Id", current.id());
        connection.setRequestProperty("CF-Access-Client-Secret", current.secret());
    }

    /** The same for OkHttp (WebSocket) clients. */
    static final Interceptor HEADERS = chain -> {
        var request = chain.request();
        var current = gate;
        if (current == null || !current.covers(request.url().host())) return chain.proceed(request);
        return chain.proceed(request.newBuilder()
                .header("CF-Access-Client-Id", current.id())
                .header("CF-Access-Client-Secret", current.secret()).build());
    };

    static Route route() {
        return route;
    }

    /** The address to use now. Off the main thread: it can probe the home address. */
    static String address(SharedPreferences settings) {
        String internal = settings.getString("url", "");
        String external = validExternal(settings.getString(EXTERNAL, ""));
        if (TvRuntime.local(internal)) {
            route = Route.DEVICE;
            return internal;
        }
        if (external == null) {
            route = Route.HOME;
            return internal;
        }
        boolean home = choose(homeWifi(settings), internal);
        route = home ? Route.HOME : Route.OUTSIDE;
        return home ? internal : external;
    }

    /** Pure rule, kept apart for tests: known wifi means home; no wifi means outside; else probe. */
    static boolean atHome(Set<String> homeWifi, String ssid, boolean onWifi, java.util.function.BooleanSupplier probe) {
        if (!ssid.isEmpty() && homeWifi.contains(ssid)) return true;
        if (!onWifi) return false;
        return probe.getAsBoolean();
    }

    private static boolean choose(Set<String> homeWifi, String internal) {
        var context = app;
        boolean onWifi = true;
        String network = "";
        String ssid = "";
        if (context != null) {
            var connectivity = context.getSystemService(ConnectivityManager.class);
            var active = connectivity == null ? null : connectivity.getActiveNetwork();
            var capabilities = active == null ? null : connectivity.getNetworkCapabilities(active);
            onWifi = capabilities != null && (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
            network = active == null ? "" : active.toString();
            if (onWifi) ssid = currentWifi(context);
        }
        String key = network;
        return atHome(homeWifi, ssid, onWifi, () -> {
            boolean fresh = key.equals(probedNetwork) && SystemClock.elapsedRealtime() - probedAt < PROBE_TTL_MS;
            if (fresh) return probedHome;
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                // No network on the main thread: answer from the last check and refresh it behind.
                if (PROBING.compareAndSet(false, true)) new Thread(() -> {
                    try {
                        probe(key, internal);
                    } finally {
                        PROBING.set(false);
                    }
                }, "home-probe").start();
                return !key.equals(probedNetwork) || probedHome;
            }
            return probe(key, internal);
        });
    }

    private static boolean probe(String network, String internal) {
        boolean responds = LocalHomeLogin.serverResponds(internal);
        probedNetwork = network;
        probedHome = responds;
        probedAt = SystemClock.elapsedRealtime();
        return responds;
    }

    /** The current wifi name, or "" when Android hides it (no location permission). */
    @SuppressWarnings("deprecation")
    static String currentWifi(Context context) {
        var manager = context.getApplicationContext().getSystemService(WifiManager.class);
        if (manager == null) return "";
        try {
            return PhoneSensors.ssid(manager.getConnectionInfo().getSSID());
        } catch (SecurityException hidden) {
            return "";
        }
    }
}
