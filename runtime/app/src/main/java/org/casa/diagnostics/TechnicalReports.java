package org.casa.diagnostics;

import android.content.Context;
import android.os.Build;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Minimal Sentry envelope. Never accepts logs, exception messages or request context. */
public final class TechnicalReports {
    public enum Failure { CLIENT_CONNECTION, CLIENT_PAIRING, CLIENT_PUSH, SERVER_CORE, SERVER_MATTER,
        SERVER_PUSH, SERVER_TUNNEL, SERVER_BLUETOOTH, TEST }
    private static volatile TechnicalReports current;
    private static final ExecutorService sender=new ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4),new ThreadPoolExecutor.DiscardPolicy());
    private final android.content.SharedPreferences preferences;
    private final URI endpoint;
    private final String key, release, choice;
    // A changed project or disclosure requires a fresh decision, independent of app updates.
    private static final String NOTICE = "consent_v1_";
    private long next;

    public static synchronized void init(Context c) {
        if (current!=null) return;
        try (var input=c.getAssets().open("casa-sentry.dsn")) {
            current=new TechnicalReports(c.getApplicationContext(),new java.io.BufferedReader(new java.io.InputStreamReader(input,StandardCharsets.UTF_8)).readLine().trim());
        } catch (Exception absent) { /* Unconfigured installations never contact Sentry. */ }
    }

    private TechnicalReports(Context context,String dsn) throws Exception {
        preferences=context.getSharedPreferences("technical",0);
        URI uri=URI.create(dsn);
        key=uri.getUserInfo();
        if (!"https".equals(uri.getScheme()) || uri.getHost()==null || key==null
                || !key.matches("[a-zA-Z0-9]{16,80}") || !uri.getPath().matches("/[0-9]+")
                || uri.getQuery()!=null || uri.getFragment()!=null) throw new IllegalArgumentException();
        endpoint=new URI("https",null,uri.getHost(),uri.getPort(),"/api"+uri.getPath()+"/envelope/",null,null);
        choice=NOTICE+endpoint.toString()+"_"+key;
        release=context.getPackageName()+"@"+context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;
    }

    public static boolean available() { return current!=null; }
    public static boolean needsConsent() {
        var t=current;
        return t!=null && !t.preferences.contains(t.choice);
    }

    public static boolean enabled() {
        var t=current;
        return t!=null && t.preferences.getBoolean(t.choice,false);
    }

    public static void setEnabled(boolean enabled) {
        var t=current;
        if (t!=null) t.preferences.edit().remove(t.key).putBoolean(t.choice,enabled).putLong(t.choice+"_at",System.currentTimeMillis()).apply();
    }

    public static synchronized void report(Failure code) {
        var t=current;
        long now=android.os.SystemClock.elapsedRealtime();
        if (!enabled() || (code!=Failure.TEST && now<t.next)) return;
        t.next=now+60000;
        sender.execute(() -> { if (enabled()) t.send(code); });
    }

    private void send(Failure code) {
        HttpsURLConnection conn=null;
        try {
            String id=UUID.randomUUID().toString().replace("-","");
            var event=new JSONObject().put("event_id",id).put("level","error").put("platform","java")
                    .put("release",release).put("message",code.name())
                    .put("tags",new JSONObject().put("android_api",String.valueOf(Build.VERSION.SDK_INT)));
            String envelope=new JSONObject().put("event_id",id)+"\n{\"type\":\"event\"}\n"+event+"\n";
            conn=(HttpsURLConnection)endpoint.toURL().openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type","application/x-sentry-envelope");
            conn.setRequestProperty("User-Agent","Casa/1");
            conn.setRequestProperty("X-Sentry-Auth","Sentry sentry_version=7, sentry_key="+key);
            if (!enabled()) return;
            try (var out=conn.getOutputStream()) { out.write(envelope.getBytes(StandardCharsets.UTF_8)); }
            conn.getResponseCode();
        } catch (Exception ignored) { /* No retry queue or diagnostics recursion. */ }
        finally { if (conn!=null) conn.disconnect(); }
    }
}
