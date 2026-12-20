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

    static void recover(Context c) {
        var p=RingWatch.settings(c);
        if (!DeliveryPolicy.socketMode(mode(p))) return;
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

    static boolean show(Context c,JSONObject event,String provider) {
        var prefs=RingWatch.settings(c);
        if (!MobileChannel.accepts(provider,mode(prefs))) return false;
        String title=event.optString("title","");
        String message=event.optBoolean("test") ? c.getString(R.string.push_sample) : event.optString("message","");
        JSONObject data=event.optJSONObject("data");
        var extras=NoticeExtras.parse(data);
        var manager=c.getSystemService(NotificationManager.class);
        if (NoticeExtras.CLEAR.equals(message.strip())) {
            if (!extras.tag().isEmpty()) manager.cancel(noticeTag(extras),0);
            return true;
        }
        if (NoticeExtras.TTS.equals(message.strip())) {
            String text=data==null ? "" : data.optString("tts_text","").strip();
            if (text.isEmpty() || text.length()>500) return false;
            Speech.say(c,text);
            return true;
        }
        if (!manager.areNotificationsEnabled() || message.isBlank()) return false;
        int level=MobileChannel.priority(data);
        String channel=extras.channelId(level==3 ? ALERT : ALERT+"_"+level);
        int importance=switch (level) {
            case 1 -> NotificationManager.IMPORTANCE_MIN;
            case 2 -> NotificationManager.IMPORTANCE_LOW;
            case 4,5 -> NotificationManager.IMPORTANCE_HIGH;
            default -> NotificationManager.IMPORTANCE_DEFAULT;
        };
        String name=extras.channel().isEmpty() ? c.getResources().getStringArray(R.array.push_levels)[level-1] : extras.channel();
        var settings=new NotificationChannel(channel,name,importance);
        settings.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        if (level==5) settings.enableVibration(true);
        manager.createNotificationChannel(settings);
        if (manager.getNotificationChannel(channel).getImportance()==NotificationManager.IMPORTANCE_NONE) return false;
        PendingIntent open=PendingIntent.getActivity(c,940,new Intent(c,HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        if (!extras.clickUrl().isEmpty()) {
            open=PendingIntent.getActivity(c,941,new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(extras.clickUrl()))
                    .addCategory(Intent.CATEGORY_BROWSABLE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        }
        var notice=new NotificationCompat.Builder(c,channel).setSmallIcon(R.drawable.ic_home_ring)
                .setContentTitle(title.isBlank() ? c.getText(R.string.app_name) : title).setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open)
                .setAutoCancel(!extras.sticky() && !extras.persistent()).setOngoing(extras.persistent());
        if (!extras.group().isEmpty()) notice.setGroup(extras.group());
        if (extras.color()!=null) notice.setColor(extras.color());
        if (extras.chronometerWhen()>0) {
            notice.setUsesChronometer(true).setWhen(extras.chronometerWhen()*1000).setShowWhen(true);
            notice.setChronometerCountDown(extras.chronometerWhen()*1000>System.currentTimeMillis());
        }
        if (extras.progressMax()>0) notice.setProgress(extras.progressMax(),Math.max(0,extras.progress()),extras.progress()<0);
        var picture=extras.image().isEmpty() ? null : image(c,extras.image());
        if (picture!=null) {
            notice.setLargeIcon(picture).setStyle(new NotificationCompat.BigPictureStyle().bigPicture(picture)
                    .bigLargeIcon((android.graphics.Bitmap) null).setSummaryText(message));
        }
        int id=extras.tag().isEmpty() ? nextId.incrementAndGet() : 0;
        String noticeTag=extras.tag().isEmpty() ? "home" : noticeTag(extras);
        for (var choice:MobileChannel.choices(data)) {
            var intent=new Intent(c,Response.class).setAction(java.util.UUID.randomUUID().toString())
                    .putExtra("provider",provider).putExtra("value",choice.action()).putExtra("id",id)
                    .putExtra("scope",HomeConnection.scope(RingWatch.settings(c)))
                    .putExtra("time",SystemClock.elapsedRealtime());
            var reply=PendingIntent.getBroadcast(c,id,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT);
            notice.addAction(new NotificationCompat.Action.Builder(0,choice.title(),reply)
                    .setAuthenticationRequired(true).build());
        }
        if (extras.replyTitle()!=null) {
            var intent=new Intent(c,Response.class).setAction(java.util.UUID.randomUUID().toString())
                    .putExtra("provider",provider).putExtra("value","REPLY").putExtra("id",id).putExtra("tag",noticeTag)
                    .putExtra("scope",HomeConnection.scope(RingWatch.settings(c)))
                    .putExtra("time",SystemClock.elapsedRealtime());
            // Mutable: Android adds the typed text to this intent.
            var reply=PendingIntent.getBroadcast(c,id^0x5e9,intent,PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_ONE_SHOT);
            var input=new androidx.core.app.RemoteInput.Builder(REPLY_TEXT).setLabel(extras.replyTitle()).build();
            notice.addAction(new NotificationCompat.Action.Builder(0,extras.replyTitle(),reply)
                    .addRemoteInput(input).setAllowGeneratedReplies(false).setAuthenticationRequired(true).build());
        }
        for (var link:extras.links()) {
            var view=PendingIntent.getActivity(c,(id+link.url()).hashCode(),new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(link.url()))
                    .addCategory(Intent.CATEGORY_BROWSABLE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            notice.addAction(new NotificationCompat.Action.Builder(0,link.title(),view).build());
        }
        try { manager.notify(noticeTag,id,notice.build()); return true; }
        catch (SecurityException denied) { Diagnostics.record(c,"push_permission_denied"); return false; }
    }

    static final String REPLY_TEXT="reply_text";

    private static String noticeTag(NoticeExtras extras) { return "home:"+extras.tag(); }

    /** A picture from the same Home Assistant, at most 4 MB and scaled for a notification. */
    private static android.graphics.Bitmap image(Context c,String path) {
        try {
            byte[] bytes=HomeConnection.open(RingWatch.settings(c)).notificationImage(path);
            var bounds=new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
            var options=new android.graphics.BitmapFactory.Options();
            options.inSampleSize=1;
            while (bounds.outWidth/options.inSampleSize>1440 || bounds.outHeight/options.inSampleSize>1440) options.inSampleSize*=2;
            return android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        } catch (Exception unavailable) {
            Diagnostics.record(c,"push_image_failed");
            return null;
        }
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
            String provider=intent.getStringExtra("provider");
            if (scope==null || action==null || age<0 || age>300_000
                    || !MobileChannel.accepts(provider,mode(p)) || !scope.equals(HomeConnection.scope(p))) return;
            var result=goAsync();
            var app=c.getApplicationContext();
            new Thread(() -> {
                try {
                    // SystemUI can deliver a secured action before Keyguard finishes dismissing.
                    var guard=app.getSystemService(KeyguardManager.class);
                    if (Build.VERSION.SDK_INT>=31) {
                        for (int i=0;i<20 && guard.isDeviceLocked();i++) Thread.sleep(100);
                    }
                    if (guard.isDeviceLocked()) return;
                    var ha=HomeConnection.open(p);
                    if (!scope.equals(HomeConnection.scope(p)) || !MobileChannel.accepts(provider,mode(p))) return;
                    if (guard.isDeviceLocked() || SystemClock.elapsedRealtime()-intent.getLongExtra("time",-1)>300_000) return;
                    if ("REPLY".equals(action)) {
                        var typed=androidx.core.app.RemoteInput.getResultsFromIntent(intent);
                        CharSequence text=typed==null ? null : typed.getCharSequence(REPLY_TEXT);
                        if (text==null || text.toString().isBlank()) return;
                        String reply=text.toString().strip();
                        ha.mobileReply(reply.length()>500 ? reply.substring(0,500) : reply);
                    } else ha.mobileResponse(action);
                    String tag=intent.getStringExtra("tag");
                    app.getSystemService(NotificationManager.class).cancel(tag==null ? "home" : tag,intent.getIntExtra("id",0));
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
        if (!DeliveryPolicy.socketMode(mode(p))) stopSelf();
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
        if (!DeliveryPolicy.socketMode(mode(prefs)) || !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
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
                                        if (!show(HomePush.this,event,MobileChannel.MODE)) {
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
                                main.post(() -> {
                                    if (generation==attempt && "ntfy".equals(mode(prefs))
                                            && scope.equals(HomeConnection.scope(prefs))) {
                                        if (event.has("bell")) RingDelivery.receive(HomePush.this,event,"ntfy");
                                        else show(HomePush.this,event,"ntfy");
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
