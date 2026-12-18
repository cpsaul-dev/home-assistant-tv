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
    private String provider="";
    private final Runnable reconnect=this::connect;
    private int generation, delay=2;
    private SharedPreferences prefs;

    static String mode(SharedPreferences p) {
        return HomeConnection.scope(p).equals(p.getString(SCOPE,"")) ? p.getString(MODE,"off") : "off";
    }

    static boolean socketMode(String mode) {
        return "ntfy".equals(mode) || MobileChannel.MODE.equals(mode);
    }

    static void recover(Context c) {
        var p=RingWatch.settings(c);
        if (!socketMode(mode(p))) return;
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
        show(c,c.getString(R.string.app_name),message,null);
    }

    private static boolean show(Context c,String title,String message,JSONObject data) {
        var manager=c.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled() || message.isBlank()) return false;
        manager.createNotificationChannel(new NotificationChannel(ALERT,c.getString(R.string.push_title),
                NotificationManager.IMPORTANCE_DEFAULT));
        if (manager.getNotificationChannel(ALERT).getImportance()==NotificationManager.IMPORTANCE_NONE) return false;
        var open=PendingIntent.getActivity(c,940,new Intent(c,HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        var notice=new NotificationCompat.Builder(c,ALERT).setSmallIcon(R.drawable.ic_home_ring)
                .setContentTitle(title.isBlank() ? c.getText(R.string.app_name) : title).setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true);
        int id=nextId.incrementAndGet();
        for (var choice:MobileChannel.choices(data)) {
            var intent=new Intent(c,Response.class).setAction(java.util.UUID.randomUUID().toString())
                    .putExtra("value",choice.action()).putExtra("id",id)
                    .putExtra("scope",HomeConnection.scope(RingWatch.settings(c)))
                    .putExtra("time",SystemClock.elapsedRealtime());
            var reply=PendingIntent.getBroadcast(c,id,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT);
            notice.addAction(new NotificationCompat.Action.Builder(0,choice.title(),reply)
                    .setAuthenticationRequired(true).build());
        }
        try { manager.notify("home",id,notice.build()); return true; }
        catch (SecurityException denied) { Diagnostics.record(c,"push_permission_denied"); return false; }
    }

    private static final java.util.concurrent.atomic.AtomicInteger nextId =
            new java.util.concurrent.atomic.AtomicInteger((int)SystemClock.elapsedRealtime());

    /** Forward only an explicit button response. No URI, service invocation or unlock command. */
    public static final class Response extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent) {
            var p=RingWatch.settings(c);
            long age=SystemClock.elapsedRealtime()-intent.getLongExtra("time",-1);
            String scope=intent.getStringExtra("scope");
            String action=intent.getStringExtra("value");
            if (scope==null || action==null || age<0 || age>300_000
                    || !MobileChannel.MODE.equals(mode(p)) || !scope.equals(HomeConnection.scope(p))
                    || c.getSystemService(KeyguardManager.class).isDeviceLocked()) return;
            var result=goAsync();
            var app=c.getApplicationContext();
            new Thread(() -> {
                try {
                    var ha=HomeConnection.open(p);
                    if (!scope.equals(HomeConnection.scope(p)) || !MobileChannel.MODE.equals(mode(p))) return;
                    ha.mobileResponse(action);
                    app.getSystemService(NotificationManager.class).cancel("home",intent.getIntExtra("id",0));
                } catch (Exception offline) { Diagnostics.record(app,"push_response_failed"); }
                finally { result.finish(); }
            },"Hogar-alert-response").start();
        }
    }

    private Notification indicator() {
        return new NotificationCompat.Builder(this,WATCH).setSmallIcon(R.drawable.ic_home_ring)
                .setSilent(true).setOngoing(true).setOnlyAlertOnce(true)
                .setContentTitle(getString(R.string.push_title))
                .setContentText(getString(online ? R.string.push_live : R.string.push_connecting)).build();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener observer=(p,key)->{
        if (!socketMode(mode(p))) stopSelf();
        else if (!provider.equals(mode(p)) || (MobileChannel.MODE.equals(provider)
                && (MobileChannel.key(HomeConnection.scope(p))+"ciphertext").equals(key))) {
            generation++;
            online=false;
            main.removeCallbacks(reconnect);
            if (socket!=null) socket.cancel();
            delay=2;
            connect();
        }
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
        if (!socketMode(mode(prefs)) || !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            stopSelf(); return;
        }
        provider=mode(prefs);
        boolean nativePush=MobileChannel.MODE.equals(provider);
        int attempt=++generation;
        String scope=HomeConnection.scope(prefs);
        worker.execute(() -> {
            try {
                String hook=nativePush ? new TokenStore(prefs,MobileChannel.key(scope)).read() : "";
                var connection=HomeConnection.open(prefs);
                if (!scope.equals(HomeConnection.scope(prefs))) return;
                var channel=connection.ringSocket(new RingSocket() {
                    private int command=1;
                    @Override void receive(WebSocket ws,JSONObject msg) throws Exception {
                        switch (msg.optString("type")) {
                            case "auth_ok" -> ws.send((nativePush ? MobileChannel.subscribe(hook)
                                    : new JSONObject().put("type","casa_ntfy/subscribe").put("id",1)).toString());
                            case "result" -> main.post(() -> {
                                if (generation!=attempt || msg.optInt("id")!=1) return;
                                online=true;
                                if (!nativePush) RingDelivery.sync(HomePush.this,true);
                                delay=2;
                                startForeground(943,indicator());
                            });
                            case "event" -> {
                                if (msg.optInt("id")!=1) return;
                                var event=msg.getJSONObject("event");
                                if (nativePush) {
                                    main.post(() -> {
                                        if (generation!=attempt || !scope.equals(HomeConnection.scope(prefs))
                                                || !MobileChannel.MODE.equals(mode(prefs))) return;
                                        if (!show(HomePush.this,event.optString("title"),
                                                event.optString("message"),event.optJSONObject("data"))) {
                                            ws.cancel();
                                            return;
                                        }
                                        String confirmation=event.optString("hass_confirm_id");
                                        if (confirmation.isEmpty()) return;
                                        try {
                                            if (!ws.send(MobileChannel.confirm(hook,confirmation,++command).toString()))
                                                ws.cancel();
                                        } catch (org.json.JSONException invalid) { ws.cancel(); }
                                    });
                                    return;
                                }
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
            main.postDelayed(reconnect,delay*1000L);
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
