package org.homeruntime.tv;

import android.app.*;
import android.content.*;
import android.os.*;
import androidx.core.app.NotificationCompat;
import okhttp3.WebSocket;
import org.json.*;
import java.util.concurrent.Executors;

/** A single opt-in subscription. No microphone or door command runs in the service. */
public final class RingWatch extends Service {
    private static final String WATCH = "ring_watch", CALLS = "ring_calls";
    static final String EVENT = "ring_alert_event", SCOPE = "ring_alert_scope";
    private static final int SERVICE = 814, CALL = 815;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private static volatile boolean running;
    static void recover(Context c) {
        if (!running && !selected(settings(c)).isEmpty()) {
            try { c.startForegroundService(new Intent(c, RingWatch.class)); }
            catch (IllegalStateException | SecurityException denied) { /* Android may restrict background use. */ }
        }
    }
    private WebSocket socket;
    private int generation;
    private int waitSeconds = 2;
    private SharedPreferences prefs;
    private NotificationManager manager;

    static SharedPreferences settings(Context c) { return c.getSharedPreferences("connection", MODE_PRIVATE); }
    static String selected(SharedPreferences p) {
        return HomeConnection.scope(p).equals(p.getString(SCOPE, "")) ? p.getString(EVENT, "") : "";
    }

    static void enable(Context c, String event) {
        var p = settings(c);
        p.edit().putString(EVENT, event).putString(SCOPE, HomeConnection.scope(p)).apply();
        if (event.isEmpty()) c.stopService(new Intent(c, RingWatch.class));
        else c.startForegroundService(new Intent(c, RingWatch.class));
    }

    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
            if (!selected(settings(c)).isEmpty()) {
                try { c.startForegroundService(new Intent(c, RingWatch.class)); }
                catch (IllegalStateException | SecurityException denied) { /* Restart when Hogar is foregrounded. */ }
            }
        }
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener observer = (p, key) -> {
        if (selected(p).isEmpty()) stopSelf();
    };

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        prefs = settings(this);
        prefs.registerOnSharedPreferenceChangeListener(observer);
        manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(WATCH, getString(R.string.ring_watch), NotificationManager.IMPORTANCE_LOW));
        var incoming = new NotificationChannel(CALLS, getString(R.string.ring_calls), NotificationManager.IMPORTANCE_HIGH);
        incoming.enableVibration(true);
        incoming.setSound(android.provider.Settings.System.DEFAULT_RINGTONE_URI, new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
        incoming.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(incoming);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private Notification indicator(int status) {
        return new NotificationCompat.Builder(this, WATCH).setSmallIcon(R.drawable.ic_home_ring)
                .setContentTitle(getText(R.string.ring_calls)).setContentText(getText(status))
                .setOngoing(true).setOnlyAlertOnce(true).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        startForeground(SERVICE, indicator(R.string.ring_connecting));
        reset();
        connect();
        return START_STICKY;
    }

    private void reset() {
        generation++;
        main.removeCallbacksAndMessages(null);
        if (socket != null) socket.cancel();
        socket = null;
        dismiss(this);
    }

    private void connect() {
        var event = selected(prefs);
        if (event.isEmpty() || !manager.areNotificationsEnabled()) { stopSelf(); return; }
        int attempt = ++generation;
        worker.execute(() -> {
            try {
                var channel = HomeConnection.open(prefs).ringSocket(new RingSocket() {
                    final RingLine.Bell bell = new RingLine.Bell();
                    @Override void receive(WebSocket ws, JSONObject message) throws JSONException {
                        switch (message.optString("type")) {
                            case "auth_ok" -> ws.send(new JSONObject().put("id",1).put("type","subscribe_entities")
                                    .put("entity_ids",new JSONArray().put(event)).toString());
                            case "result" -> main.post(() -> {
                                if (attempt != generation) return;
                                waitSeconds = 2;
                                manager.notify(SERVICE, indicator(R.string.ring_ready));
                            });
                            case "event" -> {
                                var delta = message.getJSONObject("event");
                                main.post(() -> {
                                    if (attempt != generation || !event.equals(selected(prefs))) return;
                                    String key = "last_bell_" + HomeConnection.scope(prefs) + event;
                                    long at = bell.received(delta, event, System.currentTimeMillis(), prefs.getLong(key,0));
                                    if (at > 0) {
                                        prefs.edit().putLong(key, at).apply();
                                        notifyCall(event, at);
                                    }
                                });
                            }
                            default -> { }
                        }
                    }
                    @Override public void onClosed(WebSocket ws, int code, String reason) { retry(attempt); }
                });
                main.post(() -> {
                    if (generation == attempt) socket = channel;
                    else channel.cancel();
                });
            } catch (Exception offline) { retry(attempt); }
        });
    }

    private void retry(int attempt) {
        main.post(() -> {
            if (generation != attempt) return;
            generation++;
            manager.notify(SERVICE, indicator(R.string.ring_connecting));
            main.postDelayed(this::connect, waitSeconds * 1000L);
            waitSeconds = Math.min(60, waitSeconds * 2);
        });
    }

    static final String PENDING = "ring_pending_at";
    static final long TIMEOUT = 45000L;

    public static final class Decline extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (pending(context,intent.getLongExtra("incoming",0))) dismiss(context);
        }
    }

    static boolean pending(Context c,long at) {
        return at>0 && settings(c).getLong(PENDING,0)==at;
    }

    static void dismiss(Context context) {
        settings(context).edit().remove(PENDING).apply();
        context.getSystemService(NotificationManager.class).cancel(CALL);
    }

    static boolean fullScreen(Context c) {
        return Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }

    private void notifyCall(String event, long at) {
        if (!manager.areNotificationsEnabled()) return;
        long remaining = at+TIMEOUT-System.currentTimeMillis();
        if (remaining<=0 || manager.getNotificationChannel(CALLS).getImportance()==NotificationManager.IMPORTANCE_NONE) return;
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        var intent = new Intent(this,RingCallActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("incoming",at).putExtra("source",event).putExtra("scope",HomeConnection.scope(prefs));
        var answer = PendingIntent.getActivity(this,CALL,new Intent(intent).putExtra("answer",true),flags);
        var decline = PendingIntent.getBroadcast(this,CALL,new Intent(this,Decline.class).putExtra("incoming",at),flags);
        var view = PendingIntent.getActivity(this,CALL+1,intent,flags);
        var caller = new androidx.core.app.Person.Builder().setName(getText(R.string.ring_label)).build();
        var builder = new NotificationCompat.Builder(this,CALLS)
                .setSmallIcon(R.drawable.ic_home_ring).setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(view)
                .setDeleteIntent(decline).setOngoing(true).setTimeoutAfter(remaining)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentTitle(getText(R.string.ring_calls)).setContentText(getText(R.string.ring_incoming));
        // Android requires CallStyle to have full-screen access or be the service notification.
        // Our service already owns a separate, silent notification.
        boolean fullscreen = fullScreen(this);
        if (fullscreen) builder.setFullScreenIntent(view,true)
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller,decline,answer));
        else builder.addAction(R.drawable.ic_ring_hang,getText(R.string.ring_ignore),decline)
                .addAction(R.drawable.ic_ring_listen,getText(R.string.ring_pickup),answer);
        var notification = builder.build();
        notification.flags |= Notification.FLAG_INSISTENT;
        prefs.edit().putLong(PENDING,at).apply();
        try { manager.notify(CALL,notification); }
        catch (SecurityException | IllegalArgumentException denied) { dismiss(this); return; }
        main.postDelayed(() -> { if (pending(this,at)) dismiss(this); },remaining);
    }

    @Override public void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(observer);
        reset();
        worker.shutdownNow();
        running = false;
        super.onDestroy();
    }
}
