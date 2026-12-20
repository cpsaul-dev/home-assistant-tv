package org.casa.diagnostics;

import android.content.Context;
import android.os.Build;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Minimal Sentry envelope. Sends a predefined failure code or, for crashes, the exception type and
 * stack frames (class, method, file, line). Never sends exception messages, logs, variables,
 * request context or anything typed by the user.
 */
public final class TechnicalReports {
    public enum Failure { CLIENT_CONNECTION, CLIENT_PAIRING, CLIENT_PUSH, SERVER_CORE, SERVER_MATTER,
        SERVER_PUSH, SERVER_TUNNEL, SERVER_BLUETOOTH, TEST }
    private static volatile TechnicalReports current;
    private static final ExecutorService sender=new ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4),new ThreadPoolExecutor.DiscardPolicy());
    /** Reports kept on disk while offline or after a crash. Older ones are dropped. */
    static final int MAX_PENDING = 10;
    /** Hard cap per device and day, so a blackout or a crash loop cannot flood the project. */
    static final int MAX_PER_DAY = 20;
    static final int MAX_FRAMES = 60, MAX_CHAIN = 5;
    private final android.content.SharedPreferences preferences;
    private final URI endpoint;
    private final String dsn, key, release;
    private final File pending;
    // A changed project or disclosure requires a fresh decision, independent of app updates.
    // v2: crash reports now include the exception type and stack frames.
    private static final String NOTICE = "consent_v2_";
    private final String choice;
    private volatile File mirror;
    private long next;

    public static synchronized void init(Context c) {
        if (current!=null) return;
        try (var input=c.getAssets().open("casa-sentry.dsn")) {
            current=new TechnicalReports(c.getApplicationContext(),new java.io.BufferedReader(new java.io.InputStreamReader(input,StandardCharsets.UTF_8)).readLine().trim());
        } catch (Exception absent) { return; /* Unconfigured installations never contact Sentry. */ }
        var previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error) -> {
            try { crashed(error); } catch (Throwable ignored) { /* Never hide the original crash. */ }
            if (previous!=null) previous.uncaughtException(thread,error);
        });
        flushLater();
    }

    private TechnicalReports(Context context,String dsn) throws Exception {
        preferences=context.getSharedPreferences("technical",0);
        URI uri=URI.create(dsn);
        key=uri.getUserInfo();
        if (!"https".equals(uri.getScheme()) || uri.getHost()==null || key==null
                || !key.matches("[a-zA-Z0-9]{16,80}") || !uri.getPath().matches("/[0-9]+")
                || uri.getQuery()!=null || uri.getFragment()!=null) throw new IllegalArgumentException();
        this.dsn=dsn;
        endpoint=new URI("https",null,uri.getHost(),uri.getPort(),"/api"+uri.getPath()+"/envelope/",null,null);
        choice=NOTICE+endpoint.toString()+"_"+key;
        release=context.getPackageName()+"@"+context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;
        pending=new File(context.getFilesDir(),"technical-reports");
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
        if (t==null) return;
        t.preferences.edit().remove(t.key).putBoolean(t.choice,enabled).putLong(t.choice+"_at",System.currentTimeMillis()).commit();
        t.writeMirror();
        if (enabled) flushLater();
        else t.clearPending();
    }

    /**
     * Keeps a small file that a sandboxed process (Home Assistant in Casa Server) reads before each
     * report. It exists only while reporting is on, so turning it off stops that process at once.
     */
    public static void mirrorTo(File file) {
        var t=current;
        if (t==null) {
            try { Files.deleteIfExists(file.toPath()); } catch (Exception ignored) { /* Best effort. */ }
            return;
        }
        t.mirror=file;
        t.writeMirror();
    }

    private void writeMirror() {
        File target=mirror;
        if (target==null) return;
        try {
            if (!enabled()) { Files.deleteIfExists(target.toPath()); return; }
            target.getParentFile().mkdirs();
            File temp=new File(target.getParentFile(),target.getName()+".tmp");
            Files.write(temp.toPath(),new JSONObject().put("dsn",dsn).put("release",release).toString()
                    .getBytes(StandardCharsets.UTF_8));
            temp.setReadable(true,false);
            Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception ignored) { /* Python reporting simply stays off. */ }
    }

    public static synchronized void report(Failure code) {
        var t=current;
        long now=android.os.SystemClock.elapsedRealtime();
        if (!enabled() || (code!=Failure.TEST && now<t.next)) return;
        t.next=now+60000;
        try {
            var event=t.event("error").put("message",code.name());
            sender.execute(() -> t.deliver(event,true));
        } catch (Exception ignored) { /* Nothing to report. */ }
    }

    /** Runs on the crashing thread: only builds JSON and writes one small file. */
    private static void crashed(Throwable error) throws Exception {
        var t=current;
        if (t==null || !enabled()) return;
        t.store(t.event("fatal").put("exception",new JSONObject().put("values",exceptions(error))));
    }

    static JSONArray exceptions(Throwable error) throws Exception {
        var chain=new java.util.ArrayList<Throwable>();
        for (Throwable e=error; e!=null && chain.size()<MAX_CHAIN && !chain.contains(e); e=e.getCause()) chain.add(e);
        var values=new JSONArray();
        // Sentry expects the root cause first and the outermost exception last.
        for (int i=chain.size()-1; i>=0; i--) {
            Throwable e=chain.get(i);
            var frames=new JSONArray();
            StackTraceElement[] stack=e.getStackTrace();
            int count=Math.min(stack.length,MAX_FRAMES);
            // Sentry lists the caller first; Java lists the throwing frame first.
            for (int f=count-1; f>=0; f--) {
                var s=stack[f];
                var frame=new JSONObject().put("module",s.getClassName()).put("function",s.getMethodName())
                        .put("in_app",s.getClassName().startsWith("org.homeruntime.")||s.getClassName().startsWith("org.casa."));
                if (s.getFileName()!=null) frame.put("filename",s.getFileName());
                if (s.getLineNumber()>0) frame.put("lineno",s.getLineNumber());
                frames.put(frame);
            }
            // The type only. Messages can contain addresses, names or tokens, so they are never sent.
            values.put(new JSONObject().put("type",e.getClass().getName())
                    .put("stacktrace",new JSONObject().put("frames",frames)));
        }
        return values;
    }

    private JSONObject event(String level) throws Exception {
        return new JSONObject().put("event_id",UUID.randomUUID().toString().replace("-",""))
                .put("timestamp",System.currentTimeMillis()/1000.0)
                .put("level",level).put("platform","java").put("release",release)
                .put("tags",new JSONObject().put("android_api",String.valueOf(Build.VERSION.SDK_INT)));
    }

    private synchronized void store(JSONObject event) {
        try {
            pending.mkdirs();
            var files=pending.listFiles();
            if (files!=null && files.length>=MAX_PENDING) {
                java.util.Arrays.sort(files,(a,b) -> a.getName().compareTo(b.getName()));
                for (int i=0; i<=files.length-MAX_PENDING; i++) files[i].delete();
            }
            File temp=new File(pending,event.getString("event_id")+".tmp");
            Files.write(temp.toPath(),event.toString().getBytes(StandardCharsets.UTF_8));
            temp.renameTo(new File(pending,System.currentTimeMillis()+"-"+event.getString("event_id")+".json"));
        } catch (Exception ignored) { /* Dropped. */ }
    }

    private synchronized void clearPending() {
        var files=pending.listFiles();
        if (files!=null) for (var f : files) f.delete();
    }

    private static void flushLater() {
        var t=current;
        if (t!=null && enabled()) sender.execute(t::flush);
    }

    private void flush() {
        var files=pending.listFiles((dir,name) -> name.endsWith(".json"));
        if (files==null) return;
        java.util.Arrays.sort(files,(a,b) -> a.getName().compareTo(b.getName()));
        for (var file : files) {
            if (!enabled()) { clearPending(); return; }
            try {
                var event=new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));
                int result=send(event);
                if (result==SENT || result==REJECTED) file.delete();
                else return; // Still offline: keep the rest for the next start or report.
            } catch (Exception broken) { file.delete(); }
        }
    }

    private void deliver(JSONObject event,boolean keepIfOffline) {
        if (!enabled()) return;
        int result=send(event);
        if (result==OFFLINE && keepIfOffline) store(event);
        else if (result==SENT) flush();
    }

    private static final int SENT=0, OFFLINE=1, REJECTED=2, LIMITED=3;

    private synchronized boolean allowToday() {
        String day="day_"+(System.currentTimeMillis()/86400000L);
        int used=preferences.getInt(day,0);
        if (used>=MAX_PER_DAY) return false;
        var edit=preferences.edit();
        for (String k : preferences.getAll().keySet()) if (k.startsWith("day_") && !k.equals(day)) edit.remove(k);
        edit.putInt(day,used+1).apply();
        return true;
    }

    private int send(JSONObject event) {
        HttpsURLConnection conn=null;
        try {
            if (!enabled()) return REJECTED;
            if (!allowToday()) return LIMITED;
            String envelope=new JSONObject().put("event_id",event.getString("event_id"))+"\n{\"type\":\"event\"}\n"+event+"\n";
            conn=(HttpsURLConnection)endpoint.toURL().openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type","application/x-sentry-envelope");
            conn.setRequestProperty("User-Agent","Casa/1");
            conn.setRequestProperty("X-Sentry-Auth","Sentry sentry_version=7, sentry_key="+key);
            try (var out=conn.getOutputStream()) { out.write(envelope.getBytes(StandardCharsets.UTF_8)); }
            int code=conn.getResponseCode();
            return code>=200 && code<300 ? SENT : code==429 || code>=500 ? OFFLINE : REJECTED;
        } catch (java.io.IOException offline) { return OFFLINE; }
        catch (Exception ignored) { return REJECTED; /* No diagnostics recursion. */ }
        finally { if (conn!=null) conn.disconnect(); }
    }
}
