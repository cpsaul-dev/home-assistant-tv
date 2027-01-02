package org.homeruntime.tv;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Only the household's public Android client configuration is accepted here. */
public final class FirebaseAlerts extends FirebaseMessagingService {
    static synchronized void initialize(Context context,String options) throws Exception {
        var config=new JSONObject(options);
        String id=config.getString("app"), sender=config.getString("sender");
        if (!sender.matches("[0-9]+") || !id.startsWith("1:"+sender+":android:")) throw new IllegalArgumentException();
        if (!FirebaseApp.getApps(context).isEmpty()) {
            if (!FirebaseApp.getInstance().getOptions().getApplicationId().equals(id))
                throw new IllegalStateException("Restart required");
            return;
        }
        var firebase=new FirebaseOptions.Builder().setApplicationId(id).setGcmSenderId(sender)
                .setProjectId(config.getString("project")).setApiKey(config.getString("key")).build();
        FirebaseApp.initializeApp(context.getApplicationContext(),firebase);
    }

    static synchronized String device(SharedPreferences p) {
        String key="push_device_"+HomeConnection.scope(p);
        if (!p.contains(key)) p.edit().putString(key,UUID.randomUUID().toString()).apply();
        return p.getString(key,"");
    }

    record Check(String scope,String sender,String device,String bell,String challenge,
                         java.util.concurrent.CountDownLatch received) {
        boolean matches(JSONObject message) {
            return challenge.equals(message.optString("probe")) && bell.equals(message.optString("bell"))
                    && device.equals(message.optString("device"));
        }
    }
    private static volatile Check pending;

    private static void verify(Context c,SharedPreferences p,String scope,String options,String token) throws Exception {
        String bell=RingWatch.selected(p);
        String device=device(p);
        var ha=HomeConnection.open(p);
        ha.pushToken(device,token);
        if (bell.isEmpty()) return;
        var check=new Check(scope,new JSONObject(options).getString("sender"),device,bell,
                UUID.randomUUID().toString(),new java.util.concurrent.CountDownLatch(1));
        pending=check;
        boolean passed=false;
        try {
            ha.bindBell(device,bell,"fcm",check.challenge());
            passed=check.received().await(12,TimeUnit.SECONDS) && scope.equals(HomeConnection.scope(p))
                    && bell.equals(RingWatch.selected(p));
            if (!passed) throw new java.io.IOException("Ring probe failed");
        } finally {
            pending=null;
            if (!passed && scope.equals(HomeConnection.scope(p)) && !"fcm".equals(HomePush.mode(p))) {
                try { ha.pushToken(device,""); } catch (Exception offline) { Diagnostics.record(c,"fcm_remove_pending"); }
                RingDelivery.changed(c);
            }
        }
    }

    private static final Object selectionLock=new Object();
    static void select(Context context,String scope,String mode,String options) throws Exception {
        synchronized (selectionLock) { selectChannel(context,scope,mode,options); }
    }

    private static void selectChannel(Context context,String scope,String mode,String options) throws Exception {
        var p=RingWatch.settings(context);
        if (!HomeConnection.scope(p).equals(scope)) return;

        if (MobileChannel.MODE.equals(mode)) {
            String version=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;
            var registration=MobileChannel.registration(device(p),version,android.os.Build.VERSION.RELEASE);
            String hook=HomeConnection.open(p).registerMobile(registration);
            if (!scope.equals(HomeConnection.scope(p))) return;
            new TokenStore(p,MobileChannel.key(scope)).save(p.edit(),hook);
        }
        if ("fcm".equals(mode)) {
            initialize(context,options);
            String token=Tasks.await(FirebaseMessaging.getInstance().getToken(),20,TimeUnit.SECONDS);
            if (!scope.equals(HomeConnection.scope(p))) throw new IllegalStateException();
            verify(context,p,scope,options,token);
        } else if ("fcm".equals(HomePush.mode(p))) {
            try { HomeConnection.open(p).pushToken(device(p),""); } catch (Exception offline) { Diagnostics.record(context,"fcm_remove_pending"); }
            try {
                FirebaseMessaging.getInstance().setAutoInitEnabled(false);
                Tasks.await(FirebaseMessaging.getInstance().deleteToken(),10,TimeUnit.SECONDS);
            } catch (Exception ignored) { Diagnostics.record(context,"fcm_delete_error"); }
        }
        if (!scope.equals(HomeConnection.scope(p))) return;
        p.edit().putString(HomePush.MODE,mode).putString(HomePush.SCOPE,scope)
                .putString(HomePush.OPTIONS,"fcm".equals(mode) ? options : "").apply();
        if ("fcm".equals(mode)) {
            FirebaseMessaging.getInstance().setAutoInitEnabled(true);
            RingDelivery.confirmed(p);
        }
    }

    @Override public void onNewToken(String token) {
        var p=RingWatch.settings(this);
        if (!"fcm".equals(HomePush.mode(p))) return;
        try { HomeConnection.open(p).pushToken(device(p),token); RingDelivery.changed(this); }
        catch (Exception error) { Diagnostics.record(this,"fcm_refresh_error"); }
    }

    @Override public void onMessageReceived(RemoteMessage event) {
        receive(this,event);
    }

    static void receive(Context context,RemoteMessage event) {
        var p=RingWatch.settings(context);
        String scope=HomeConnection.scope(p);
        String ref=event.getData().get("notice");
        if (ref==null || !ref.matches("[a-f0-9]{48}")) return;
        Check check=pending;
        if (check!=null && check.scope().equals(scope) && check.sender().equals(event.getFrom())) {
            try {
                var message=HomeConnection.open(p).pushMessage(ref);
                if (check.matches(message)) {
                    check.received().countDown();
                    return;
                }
            } catch (Exception ignored) { /* Active channels can retry below. */ }
        }
        if (!"fcm".equals(HomePush.mode(p))) return;
        try {
            var options=new JSONObject(p.getString(HomePush.OPTIONS,""));
            if (!options.getString("sender").equals(event.getFrom())) return;
        } catch (Exception invalid) { return; }
        long start=android.os.SystemClock.elapsedRealtime();
        if (fetch(context,scope,ref)) PushRetry.schedule(context,scope,ref,start,0);
    }

    static boolean fetch(Context context,String scope,String ref) {
        var p=RingWatch.settings(context);
        if (!scope.equals(HomeConnection.scope(p)) || !"fcm".equals(HomePush.mode(p))) return false;
        try {
            JSONObject message=HomeConnection.open(p).pushMessage(ref);
            if (scope.equals(HomeConnection.scope(p)) && "fcm".equals(HomePush.mode(p))) {
                if (message.has("bell")) RingDelivery.receive(context,message,"fcm");
                else HomePush.show(context,message,"fcm");
            }
        } catch (Exception error) {
            Diagnostics.record(context,"fcm_notice_unavailable");
            return HomeAssistant.retryNotice(error);
        }
        return false;
    }
}
