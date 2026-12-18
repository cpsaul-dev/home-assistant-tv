package org.homeruntime.tv;

import android.app.*;
import android.content.*;
import android.os.*;
import androidx.core.app.NotificationCompat;
import java.util.concurrent.*;
import org.json.JSONObject;
import okhttp3.WebSocket;

/** Opt-in socket to the user's HA. The broker never listens on the LAN. */
public final class HomePush extends Service {
    static final String MODE="push_mode", SCOPE="push_scope", OPTIONS="push_options";
    static final String WATCH="ntfy_connection";
    private static final String ALERT="home_alerts";
    private static volatile boolean running;
    private static volatile boolean online;
    static boolean connected() { return online; }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WebSocket socket;
    private int generation, delay=2;
    private SharedPreferences prefs;

    static String mode(SharedPreferences p) {
        return HomeConnection.scope(p).equals(p.getString(SCOPE,"")) ? p.getString(MODE,"off") : "off";
    }

    static void recover(Context c) {
        var p=RingWatch.settings(c);
        if (!"ntfy".equals(mode(p))) return;
        try {
            if (!running) c.startForegroundService(new Intent(c,HomePush.class));
        } catch (IllegalStateException | SecurityException denied) { Diagnostics.record(c,"push_background_restricted"); }
    }

    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                    || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) recover(c);
        }
    }

    static void show(Context c,String message) {
        var manager=c.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled() || message.isBlank()) return;
        manager.createNotificationChannel(new NotificationChannel(ALERT,c.getString(R.string.push_title),
                NotificationManager.IMPORTANCE_DEFAULT));
        var open=PendingIntent.getActivity(c,940,new Intent(c,HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        var notice=new NotificationCompat.Builder(c,ALERT).setSmallIcon(R.drawable.ic_home_ring)
                .setContentTitle(c.getText(R.string.app_name)).setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build();
        try { manager.notify("home", (int)SystemClock.elapsedRealtime(),notice); }
        catch (SecurityException denied) { Diagnostics.record(c,"push_permission_denied"); }
    }

    private Notification indicator() {
        return new NotificationCompat.Builder(this,WATCH).setSmallIcon(R.drawable.ic_home_ring)
                .setSilent(true).setOngoing(true).setOnlyAlertOnce(true)
                .setContentTitle(getString(R.string.push_title))
                .setContentText(getString(online ? R.string.push_live : R.string.push_connecting)).build();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener observer=(p,key)->{
        if (!"ntfy".equals(mode(p))) stopSelf();
    };

    @Override public void onCreate() {
        super.onCreate();
        running=true;
        prefs=RingWatch.settings(this);
        prefs.registerOnSharedPreferenceChangeListener(observer);
        var channel=new NotificationChannel(WATCH,getString(R.string.push_channel),NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null,null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        startForeground(943,indicator());
        if (generation==0) connect();
        return START_STICKY;
    }

    private void connect() {
        if (!"ntfy".equals(mode(prefs)) || !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            stopSelf(); return;
        }
        int attempt=++generation;
        String scope=HomeConnection.scope(prefs);
        worker.execute(() -> {
            try {
                var channel=HomeConnection.open(prefs).ringSocket(new RingSocket() {
                    @Override void receive(WebSocket ws,JSONObject msg) throws Exception {
                        switch (msg.optString("type")) {
                            case "auth_ok" -> ws.send(new JSONObject().put("type","casa_ntfy/subscribe").put("id",1).toString());
                            case "result" -> main.post(() -> {
                                if (generation!=attempt) return;
                                online=true;
                                RingDelivery.sync(HomePush.this,true);
                                delay=2;
                                startForeground(943,indicator());
                            });
                            case "event" -> {
                                var event=msg.getJSONObject("event");
                                String text=event.optBoolean("test") ? getString(R.string.push_sample) : event.optString("message");
                                main.post(() -> {
                                    if (generation==attempt && "ntfy".equals(mode(prefs))
                                            && scope.equals(HomeConnection.scope(prefs))) {
                                        if (event.has("bell")) RingDelivery.receive(HomePush.this,event,"ntfy");
                                        else show(HomePush.this,text);
                                    }
                                });
                            }
                            default -> { }
                        }
                    }
                    @Override public void onClosed(WebSocket ws,int code,String reason) { retry(attempt); }
                });
                main.post(() -> {
                    if (generation==attempt) socket=channel;
                    else channel.cancel();
                });
            } catch (Exception offline) { retry(attempt); }
        });
    }

    private void retry(int attempt) {
        main.post(() -> {
            if (generation!=attempt) return;
            if (delay == 2) Diagnostics.record(this, "push_channel_interrupted");
            generation++;
            online=false;
            RingDelivery.disconnected(this);
            startForeground(943,indicator());
            main.postDelayed(this::connect,delay*1000L);
            delay=Math.min(120,delay*2);
        });
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        generation++;
        running=false;
        online=false;
        prefs.unregisterOnSharedPreferenceChangeListener(observer);
        main.removeCallbacksAndMessages(null);
        if (socket!=null) socket.cancel();
        worker.shutdownNow();
        super.onDestroy();
    }
}
