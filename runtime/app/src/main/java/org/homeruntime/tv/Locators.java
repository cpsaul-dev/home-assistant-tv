package org.homeruntime.tv;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells Home Assistant when an object watched by {@link NovaLocate} is left behind. Only the objects chosen in
 * «Al salir de casa» or in an automation are read. Home Assistant decides what to do with it.
 */
public final class Locators extends JobService {
    static final String EVENT = "hogar_localizador";
    private static final String LEAVING = "leaving";
    private static final String TRIGGERS = "triggers";
    private static final String STATES = "states";
    private static final int NOW = 38130;
    private static final int LATER = 38131;
    /** Both jobs may run at once, and each thing is told only once. */
    private static final Object SENDING = new Object();
    private static volatile boolean sending;
    private final ConcurrentHashMap<JobParameters, Thread> jobs = new ConcurrentHashMap<>();

    record Left(String key, String name, boolean atHome, boolean notified) {}

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("locators", MODE_PRIVATE);
    }

    private static String scope(Context context) {
        return HomeConnection.scope(RingWatch.settings(context));
    }

    /** The choices belong to one home. In another one nothing is shared until something is chosen there. */
    private static Set<String> chosen(Context context, String use) {
        var settings = settings(context);
        return scope(context).equals(settings.getString("scope", ""))
                ? new HashSet<>(settings.getStringSet(use, Set.of())) : new HashSet<>();
    }

    private static Set<String> followed(Context context) {
        var keys = chosen(context, LEAVING);
        keys.addAll(chosen(context, TRIGGERS));
        return keys;
    }

    /** Not for the main thread. */
    static void followLeaving(Context context, Collection<String> keys) {
        follow(context, LEAVING, new HashSet<>(keys));
    }

    /** Not for the main thread. */
    static void followTrigger(Context context, String key) {
        var keys = chosen(context, TRIGGERS);
        keys.add(key);
        follow(context, TRIGGERS, keys);
    }

    private static void follow(Context context, String use, Set<String> keys) {
        synchronized (Locators.class) {
            var other = use.equals(LEAVING) ? TRIGGERS : LEAVING;
            settings(context).edit().putStringSet(other, chosen(context, other)).putStringSet(use, keys)
                    .putString("scope", scope(context)).apply();
        }
        var all = followed(context);
        if (NovaLocate.list(context, all, null, !all.isEmpty()) != null) update(context);
    }

    /** The phone left home or came back. */
    static void crossed(Context context, boolean entering) {
        if (followed(context).isEmpty()) return;
        if (!entering) {
            schedule(context, LATER, LocatorState.SEARCH_MS);
            return;
        }
        synchronized (Locators.class) {
            var states = states(context);
            for (String key : Set.copyOf(states.keySet())) states.put(key, states.get(key).asArrived());
            save(context, states);
        }
    }

    private static java.util.Map<String, LocatorState> states(Context context) {
        var states = new java.util.HashMap<String, LocatorState>();
        try {
            var saved = new JSONObject(settings(context).getString(STATES, "{}"));
            for (var keys = saved.keys(); keys.hasNext(); ) {
                String key = keys.next();
                var state = LocatorState.read(saved.optJSONObject(key));
                if (state != null) states.put(key, state);
            }
        } catch (JSONException damaged) {
            // Starts again with what NovaLocate says now.
        }
        return states;
    }

    private static void save(Context context, java.util.Map<String, LocatorState> states) {
        try {
            var saved = new JSONObject();
            for (var entry : states.entrySet()) saved.put(entry.getKey(), entry.getValue().json());
            settings(context).edit().putString(STATES, saved.toString()).apply();
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    /** Asks NovaLocate and returns what has to be told now. */
    private static List<Left> check(Context context) {
        var keys = followed(context);
        var items = keys.isEmpty() ? null : NovaLocate.list(context, keys, HomeZoneAlerts.home(context), true);
        return items == null ? List.of() : decide(context, keys, items);
    }

    private static synchronized List<Left> decide(Context context, Set<String> keys, List<NovaLocate.Item> items) {
        var left = new ArrayList<Left>();
        var states = states(context);
        states.keySet().retainAll(keys);
        Boolean inside = HomeZoneAlerts.inside(context);
        long departedAt = HomeZoneAlerts.departedAt(context);
        long now = System.currentTimeMillis();
        boolean later = false;
        for (var item : items) {
            if (!keys.contains(item.key())) continue;
            var decision = LocatorState.next(item, states.get(item.key()), inside, departedAt, now);
            if (decision.state() == null) states.remove(item.key());
            else states.put(item.key(), decision.state());
            switch (decision.step()) {
                case TELL -> left.add(new Left(item.key(), item.name(),
                        decision.state().leftAtHome(inside, departedAt), decision.state().notified()));
                case BACK -> HomeZoneAlerts.locatorBack(context, item.key());
                case WAIT -> later |= Boolean.FALSE.equals(inside);
                default -> { }
            }
        }
        save(context, states);
        if (later) schedule(context, LATER, Math.max(1_000, departedAt + LocatorState.SEARCH_MS - now));
        return left;
    }

    private static synchronized void told(Context context, List<Left> items) {
        var states = states(context);
        for (var item : items) states.computeIfPresent(item.key(), (key, state) -> state.asTold());
        save(context, states);
    }

    private static void update(Context context) {
        // Scheduling it again would stop the one that is sending.
        if (!check(context).isEmpty() && !sending) schedule(context, NOW, 0);
    }

    private static void schedule(Context context, int id, long delay) {
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        var request = new JobInfo.Builder(id, new ComponentName(context, Locators.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        if (delay > 0) request.setMinimumLatency(delay).setOverrideDeadline(delay + 60_000);
        else if (Build.VERSION.SDK_INT >= 31) {
            if (scheduler.schedule(request.setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS) return;
            request.setExpedited(false);
        }
        scheduler.schedule(request.build());
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        var task = new Thread(() -> {
            boolean retry = false;
            try {
                synchronized (SENDING) {
                    sending = true;
                    // What is left behind meanwhile goes out in another round.
                    for (var left = check(this); !left.isEmpty(); left = check(this)) send(left);
                }
            } catch (Exception offline) {
                Diagnostics.record(this, "locators_unconfirmed");
                retry = true;
            } finally {
                sending = false;
                if (jobs.remove(parameters) != null) jobFinished(parameters, retry);
            }
        }, "hogar-locators");
        jobs.put(parameters, task);
        task.start();
        return true;
    }

    private void send(List<Left> left) throws Exception {
        var home = HomeConnection.open(RingWatch.settings(this));
        for (var item : left) home.locatorLeft(item);
        var chosen = chosen(this, LEAVING);
        // What NovaLocate has already shown is not repeated.
        var forgotten = left.stream().filter(item -> item.atHome() && !item.notified() && chosen.contains(item.key())).toList();
        if (!forgotten.isEmpty()) HomeZoneAlerts.forgotten(this, home, forgotten);
        told(this, left);
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        var task = jobs.remove(parameters);
        if (task != null) task.interrupt();
        return true;
    }

    /** NovaLocate says here that something changed. It brings no data: Hogar asks for it. */
    public static final class Inbox extends ContentProvider {
        @Override public boolean onCreate() {
            return true;
        }

        @Override public Bundle call(String method, String argument, Bundle extras) {
            var context = getContext();
            if (context == null) return null;
            if (!NovaLocate.trusted(context, getCallingPackage())) throw new SecurityException("Not allowed");
            if (!"changed".equals(method)) return null;
            // Otherwise Hogar would ask in the name of the caller.
            long identity = android.os.Binder.clearCallingIdentity();
            try {
                Locators.update(context);
            } finally {
                android.os.Binder.restoreCallingIdentity(identity);
            }
            return Bundle.EMPTY;
        }

        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) { return null; }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues values) { return null; }
        @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
    }
}
