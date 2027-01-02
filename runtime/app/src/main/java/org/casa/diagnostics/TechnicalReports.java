package org.casa.diagnostics;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Opt-in Sentry reports built by hand (no SDK). What can be sent, and only while the user allows it:
 * <ul>
 * <li>Crashes and "not responding" freezes: exception type and stack frames (class, method, file, line).</li>
 * <li>Predefined failure codes with the fixed step that produced them.</li>
 * <li>Context: app version, device model, Android version, form factor, memory and storage (rounded),
 *     network type, and app-provided states such as "matter=up".</li>
 * <li>The last 50 steps as fixed codes (breadcrumbs), start-up timings, and one session per app start.</li>
 * </ul>
 * Never sent: exception messages, logs, variables, addresses, names, tokens or anything typed by the user.
 * Every free value passes {@link #code}, which only keeps short identifiers.
 *
 * <p>Uses only APIs available on Android 8 (Hogar's minimum) so it is safe on every device.
 */
public final class TechnicalReports {
    public enum Failure { CLIENT_CONNECTION, CLIENT_PAIRING, CLIENT_PUSH, SERVER_CORE, SERVER_MATTER,
        SERVER_PUSH, SERVER_TUNNEL, SERVER_BLUETOOTH, SERVER_BOOT, SERVER_DISK_LOW, SERVER_BACKUP,
        SERVER_INTEGRATION, TEST }

    /** App-specific state tags, for example "core" to "up". Values are filtered by {@link #code}. */
    public interface Tags { void fill(Map<String,String> tags); }

    /**
     * Log files to attach to a failure, by file name. Each text passes {@link #scrub} before it
     * leaves the device. Called on the sender thread, never on the main thread.
     */
    public interface Attachments { void collect(String failure, Map<String,String> files); }

    private static volatile TechnicalReports current;
    private static volatile Tags appTags;
    private static volatile Attachments appAttachments;
    /** Logs go with at most one failure every 30 minutes and five a day. */
    static final long ATTACH_INTERVAL_MS = 30 * 60_000L;
    static final int MAX_ATTACH_PER_DAY = 5, MAX_ATTACHMENT_BYTES = 768 * 1024;
    private long lastAttach;
    private static final ExecutorService sender=new ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8),new ThreadPoolExecutor.DiscardPolicy());
    /** Reports kept on disk while offline or after a crash. Older ones are dropped. */
    static final int MAX_PENDING = 10;
    /** Hard caps per device and day, so a blackout or a crash loop cannot flood the project. */
    static final int MAX_PER_DAY = 20, MAX_TRACES_PER_DAY = 10, MAX_SESSIONS_PER_DAY = 30;
    static final int MAX_FRAMES = 60, MAX_CHAIN = 5, MAX_BREADCRUMBS = 50, MAX_MARKS = 80;
    /** The same failure code is reported at most once every ten minutes. */
    static final long CODE_INTERVAL_MS = 10 * 60_000L;
    static final long ANR_MS = 5_000;
    private final Application context;
    private final android.content.SharedPreferences preferences;
    private final URI endpoint;
    private final String dsn, key, release, build;
    private final File pending, sessionFile;
    // A changed project or disclosure requires a fresh decision, independent of app updates.
    // v2: crash reports include the exception type and stack frames.
    // v3: failures in Casa Server include filtered log lines.
    private static final String NOTICE = "consent_v3_";
    private final String choice;
    private volatile File mirror;
    private final long processStart=System.currentTimeMillis();
    private final ArrayDeque<JSONObject> breadcrumbs=new ArrayDeque<>();
    private final Map<String,Long> lastCode=new ConcurrentHashMap<>();
    private Trace trace;
    private long lastAnr;

    public static synchronized void init(Context c) {
        if (current!=null) return;
        TechnicalReports t;
        try (var input=c.getAssets().open("casa-sentry.dsn")) {
            Context app=c.getApplicationContext();
            if (!(app instanceof Application)) return;
            t=new TechnicalReports((Application)app,new java.io.BufferedReader(new java.io.InputStreamReader(input,StandardCharsets.UTF_8)).readLine().trim());
        } catch (Exception absent) { return; /* Unconfigured installations never contact Sentry. */ }
        current=t;
        var previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error) -> {
            try { crashed(error); } catch (Throwable ignored) { /* Never hide the original crash. */ }
            if (previous!=null) previous.uncaughtException(thread,error);
        });
        t.context.registerActivityLifecycleCallbacks(new Screens());
        t.startWatchdog();
        sender.execute(() -> { t.closePreviousSession(); t.flush(); });
    }

    private TechnicalReports(Application context,String dsn) throws Exception {
        this.context=context;
        preferences=context.getSharedPreferences("technical",0);
        URI uri=URI.create(dsn);
        key=uri.getUserInfo();
        if (!"https".equals(uri.getScheme()) || uri.getHost()==null || key==null
                || !key.matches("[a-zA-Z0-9]{16,80}") || !uri.getPath().matches("/[0-9]+")
                || uri.getQuery()!=null || uri.getFragment()!=null) throw new IllegalArgumentException();
        this.dsn=dsn;
        endpoint=new URI("https",null,uri.getHost(),uri.getPort(),"/api"+uri.getPath()+"/envelope/",null,null);
        choice=NOTICE+endpoint.toString()+"_"+key;
        var info=context.getPackageManager().getPackageInfo(context.getPackageName(),0);
        release=context.getPackageName()+"@"+info.versionName;
        build=String.valueOf(Build.VERSION.SDK_INT>=28 ? info.getLongVersionCode() : info.versionCode);
        pending=new File(context.getFilesDir(),"technical-reports");
        sessionFile=new File(context.getFilesDir(),"technical-session.json");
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

    public static synchronized void setEnabled(boolean enabled) {
        var t=current;
        if (t==null) return;
        t.preferences.edit().remove(t.key).putBoolean(t.choice,enabled).putLong(t.choice+"_at",System.currentTimeMillis()).apply();
        t.writeMirror();
        if (enabled) sender.execute(t::flush);
        else { t.clearPending(); t.sessionFile.delete(); }
    }

    public static void setTags(Tags tags) { appTags=tags; }

    public static void setAttachments(Attachments attachments) { appAttachments=attachments; }

    private static final java.util.regex.Pattern[] SECRETS={
        java.util.regex.Pattern.compile("(?i)\\b(?:https?|wss?|rtsps?|mqtts?)://\\S+"),
        java.util.regex.Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
        java.util.regex.Pattern.compile("(?i)\\b(bearer|token|password|passwd|secret|api_key|apikey|access_token|refresh_token|authorization)(\\W{1,3})(?:(?:bearer|basic)\\s+)?\\S+"),
        java.util.regex.Pattern.compile("\\beyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"),
        java.util.regex.Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d+)?\\b"),
        java.util.regex.Pattern.compile("(?i)(?<![\\w:])(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{1,4}(?:%\\w+)?(?![\\w:])"),
        java.util.regex.Pattern.compile("\\b(?=[A-Za-z0-9_-]*\\d)(?=[A-Za-z0-9_-]*[A-Za-z])[A-Za-z0-9_-]{24,}\\b"),
    };
    private static final String[] SECRET_LABELS={"<url>","<email>","$1$2<secret>","<token>","<ip>","<ip>","<id>"};
    private static final java.util.regex.Pattern ENTITY=java.util.regex.Pattern.compile(
        "(?<![\\w.])(alarm_control_panel|binary_sensor|button|calendar|camera|climate|cover|device_tracker|event|fan|humidifier|image|input_boolean|input_button|input_datetime|input_number|input_select|input_text|lawn_mower|light|lock|media_player|number|person|remote|scene|script|select|sensor|siren|switch|text|todo|update|vacuum|valve|water_heater|weather|zone|automation)\\.[a-z0-9_]+");

    /**
     * Removes what a log line can reveal about a home: addresses, URLs, e-mails, tokens, long IDs and
     * entity IDs (kept as "light.&lt;entity&gt;"). Free names chosen by the user can remain.
     */
    public static String scrub(String text) {
        if (text==null) return "";
        String out=text;
        for (int i=0; i<SECRETS.length; i++) out=SECRETS[i].matcher(out).replaceAll(SECRET_LABELS[i]);
        return ENTITY.matcher(out).replaceAll("$1.<entity>");
    }

    /** The last lines of a text file, read from its end so large logs stay cheap. */
    public static String tail(File file,int lines) {
        if (file==null || !file.isFile()) return null;
        try (var in=new java.io.RandomAccessFile(file,"r")) {
            long size=in.length(), start=Math.max(0,size-256*1024);
            byte[] data=new byte[(int)(size-start)];
            in.seek(start);
            in.readFully(data);
            String[] all=new String(data,StandardCharsets.UTF_8).split("\n");
            int from=Math.max(start>0 ? 1 : 0,all.length-lines);
            var b=new StringBuilder();
            for (int i=from; i<all.length; i++) b.append(all[i]).append('\n');
            return b.toString();
        } catch (Exception unreadable) { return null; }
    }

    /**
     * Sends a diagnostic report now, with the logs, because the user pressed the button. Returns a short
     * code the user can quote, or null when nothing could be sent.
     */
    public static String sendDiagnostic() {
        var t=current;
        if (t==null) return null;
        try {
            var event=t.event("info").put("message","DIAGNOSTIC_REPORT");
            event.getJSONObject("tags").put("trigger","manual");
            var files=t.attachments("DIAGNOSTIC_REPORT");
            return t.send(event,"event",files)==SENT ? event.getString("event_id").substring(0,8) : null;
        } catch (Exception failed) { return null; }
    }

    private Map<String,String> attachments(String failure) {
        var provider=appAttachments;
        var files=new java.util.LinkedHashMap<String,String>();
        if (provider==null) return files;
        try { provider.collect(failure,files); } catch (RuntimeException ignored) { /* Send without logs. */ }
        int budget=MAX_ATTACHMENT_BYTES;
        var clean=new java.util.LinkedHashMap<String,String>();
        for (var e : files.entrySet()) {
            if (e.getValue()==null || code(e.getKey())==null) continue;
            String text=scrub(e.getValue());
            if (text.length()>budget) text=text.substring(text.length()-budget);
            budget-=text.length();
            clean.put(e.getKey(),text);
            if (budget<=0) break;
        }
        return clean;
    }

    private synchronized boolean mayAttach() {
        long now=SystemClock.elapsedRealtime();
        if (appAttachments==null || (lastAttach!=0 && now-lastAttach<ATTACH_INTERVAL_MS)) return false;
        if (!allow("attach_",MAX_ATTACH_PER_DAY)) return false;
        lastAttach=now;
        return true;
    }

    /** Keeps only short identifiers such as "core_exit=1" or "HomeActivity"; anything else is dropped. */
    static String code(String value) {
        if (value==null) return null;
        String v=value.trim();
        return v.matches("[A-Za-z0-9_.:=-]{1,60}") ? v : null;
    }

    /**
     * Keeps a small file that a sandboxed process (Home Assistant in Casa Server) reads before each
     * report. It exists only while reporting is on, so turning it off stops that process at once.
     */
    public static synchronized void mirrorTo(File file) {
        var t=current;
        if (t==null) {
            try { Mirror.replace(file.toPath(),null); } catch (Exception ignored) { /* Best effort. */ }
            return;
        }
        t.mirror=file;
        t.writeMirror();
    }

    private void writeMirror() {
        File target=mirror;
        if (target==null) return;
        try {
            if (!enabled()) { Mirror.replace(target.toPath(),null); return; }
            var device=deviceContext();
            Mirror.replace(target.toPath(),new JSONObject().put("dsn",dsn).put("release",release)
                    .put("tags",new JSONObject().put("casa_build",build).put("android_api",String.valueOf(Build.VERSION.SDK_INT))
                            .put("device",device.optString("model","")))
                    .put("contexts",new JSONObject().put("device",device).put("os",osContext()))
                    .toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception failed) {
            // Never leave an old opt-in active when the new state cannot be written.
            try { Files.deleteIfExists(target.toPath()); } catch (Exception ignored) { }
        }
    }

    /** Private directory mounted read-only by the guest, under the same Android UID. */
    static final class Mirror {
        static void replace(java.nio.file.Path target, byte[] bytes) throws java.io.IOException {
            var dir=target.getParent();
            var temp=target.resolveSibling(target.getFileName()+".tmp");
            if (bytes==null) {
                Files.deleteIfExists(target);
                Files.deleteIfExists(temp);
                return;
            }
            Files.createDirectories(dir);
            Files.setPosixFilePermissions(dir,java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            Files.deleteIfExists(temp);
            try {
                Files.createFile(temp);
                Files.setPosixFilePermissions(temp,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
                Files.write(temp,bytes);
                Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(temp); }
        }
    }

    // ---------------------------------------------------------------- breadcrumbs

    /** Records a step as a fixed code, kept in memory (last 50) and attached to the next report. */
    public static void breadcrumb(String category,String step) {
        var t=current;
        String c=code(category), s=code(step);
        if (t==null || c==null || s==null) return;
        try {
            var crumb=new JSONObject().put("timestamp",System.currentTimeMillis()/1000.0).put("category",c).put("message",s)
                    .put("level",s.contains("error")||s.contains("fail")||s.contains("exhausted")||s.contains("timeout") ? "warning" : "info");
            synchronized (t.breadcrumbs) {
                t.breadcrumbs.addLast(crumb);
                while (t.breadcrumbs.size()>MAX_BREADCRUMBS) t.breadcrumbs.removeFirst();
            }
        } catch (Exception ignored) { /* Skipped. */ }
        mark(category+"."+step);
    }

    // ---------------------------------------------------------------- reports

    public static void report(Failure code) { report(code,null,null); }

    /** A predefined failure, with the component and fixed step that produced it. */
    public static void report(Failure code,String component,String step) {
        var t=current;
        if (!enabled()) return;
        long now=SystemClock.elapsedRealtime();
        String c=code(component), s=code(step);
        String key=code.name()+"/"+(c==null?"":c);
        Long last=t.lastCode.get(key);
        if (code!=Failure.TEST && last!=null && now-last<CODE_INTERVAL_MS) return;
        t.lastCode.put(key,now);
        try {
            var event=t.event("error").put("message",code.name());
            var tags=event.getJSONObject("tags");
            if (c!=null) tags.put("component",c);
            if (s!=null) tags.put("step",s);
            event.put("fingerprint",new JSONArray().put(code.name()).put(c==null?"":c));
            t.countError();
            sender.execute(() -> t.deliver(event,true,code==Failure.TEST ? null : code.name()));
        } catch (Exception ignored) { /* Nothing to report. */ }
    }

    /**
     * Sends an exception that another process captured (Matter's Node server), already reduced to
     * types and frames. The values are rebuilt here so only known fields leave the device.
     */
    public static void reportForeign(String platform,String component,JSONArray values) {
        var t=current;
        if (!enabled() || values==null) return;
        try {
            var clean=new JSONArray();
            for (int i=0; i<values.length() && i<MAX_CHAIN; i++) {
                var v=values.getJSONObject(i);
                String type=code(v.optString("type"));
                var frames=new JSONArray();
                var raw=v.optJSONObject("stacktrace")==null ? null : v.getJSONObject("stacktrace").optJSONArray("frames");
                for (int f=0; raw!=null && f<raw.length() && f<MAX_FRAMES; f++) {
                    var in=raw.getJSONObject(f);
                    var out=new JSONObject();
                    String fn=frameText(in.optString("function")), file=frameText(in.optString("filename"));
                    if (fn!=null) out.put("function",fn);
                    if (file!=null) out.put("filename",file);
                    if (in.optInt("lineno")>0) out.put("lineno",in.optInt("lineno"));
                    if (in.optInt("colno")>0) out.put("colno",in.optInt("colno"));
                    out.put("in_app",in.optBoolean("in_app"));
                    frames.put(out);
                }
                clean.put(new JSONObject().put("type",type==null?"Error":type).put("stacktrace",new JSONObject().put("frames",frames)));
            }
            var event=t.event("fatal").put("platform",code(platform)==null?"other":code(platform))
                    .put("exception",new JSONObject().put("values",clean));
            String c=code(component);
            if (c!=null) event.getJSONObject("tags").put("component",c);
            t.countError();
            sender.execute(() -> t.deliver(event,true,"MATTER_CRASH"));
        } catch (Exception ignored) { /* Dropped. */ }
    }

    private static String frameText(String value) {
        if (value==null) return null;
        String v=value.trim();
        return v.matches("[A-Za-z0-9_.$<>@/:+ -]{1,160}") ? v : null;
    }

    /** Runs on the crashing thread: only builds JSON and writes small files. */
    private static void crashed(Throwable error) throws Exception {
        var t=current;
        if (t==null || !enabled()) return;
        t.store(t.event("fatal").put("exception",new JSONObject().put("values",exceptions(error,null))));
        t.updateSession("crashed");
    }

    static JSONArray exceptions(Throwable error,String typeOverride) throws Exception {
        var chain=new ArrayList<Throwable>();
        for (Throwable e=error; e!=null && chain.size()<MAX_CHAIN && !chain.contains(e); e=e.getCause()) chain.add(e);
        var values=new JSONArray();
        // Sentry expects the root cause first and the outermost exception last.
        for (int i=chain.size()-1; i>=0; i--) {
            Throwable e=chain.get(i);
            // The type only. Messages can contain addresses, names or tokens, so they are never sent.
            values.put(new JSONObject().put("type",typeOverride!=null&&i==0 ? typeOverride : e.getClass().getName())
                    .put("stacktrace",new JSONObject().put("frames",frames(e.getStackTrace()))));
        }
        return values;
    }

    static JSONArray frames(StackTraceElement[] stack) throws Exception {
        var frames=new JSONArray();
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
        return frames;
    }

    // ---------------------------------------------------------------- not responding (ANR)

    private void startWatchdog() {
        var main=new Handler(Looper.getMainLooper());
        var thread=new Thread(() -> {
            final long[] answered={SystemClock.uptimeMillis()};
            Runnable ping=() -> answered[0]=SystemClock.uptimeMillis();
            while (true) {
                if (!enabled()) {
                    try { Thread.sleep(30_000); } catch (InterruptedException stop) { return; }
                    continue;
                }
                long sent=SystemClock.uptimeMillis();
                main.post(ping);
                try { Thread.sleep(ANR_MS); } catch (InterruptedException stop) { return; }
                // uptimeMillis stops in deep sleep, so a sleeping device is never taken for a freeze.
                if (answered[0]<sent && enabled() && SystemClock.uptimeMillis()-sent>=ANR_MS) frozen();
            }
        },"casa-anr-watchdog");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private synchronized void frozen() {
        long now=SystemClock.elapsedRealtime();
        if (lastAnr!=0 && now-lastAnr<CODE_INTERVAL_MS) return;
        lastAnr=now;
        try {
            var values=new JSONArray().put(new JSONObject().put("type","ApplicationNotResponding")
                    .put("mechanism",new JSONObject().put("type","ANR").put("handled",false))
                    .put("stacktrace",new JSONObject().put("frames",frames(Looper.getMainLooper().getThread().getStackTrace()))));
            var event=event("error").put("exception",new JSONObject().put("values",values));
            countError();
            sender.execute(() -> deliver(event,true));
        } catch (Exception ignored) { /* Skipped. */ }
    }

    // ---------------------------------------------------------------- start-up timings

    /** Starts timing a start-up, for example "casa.boot". Later steps become its phases. */
    public static void traceStart(String name) {
        var t=current;
        String n=code(name);
        if (t==null || n==null) return;
        synchronized (t) { t.trace=new Trace(n); }
    }

    /** Ends the current start-up timing and sends it, with each step as a phase. */
    public static void traceFinish(String status) {
        var t=current;
        if (t==null) return;
        Trace done;
        synchronized (t) { done=t.trace; t.trace=null; }
        if (done==null || !enabled()) return;
        try {
            var event=done.toEvent(t,code(status)==null?"ok":status);
            sender.execute(() -> { if (t.allow("traces_",MAX_TRACES_PER_DAY)) t.send(event,"transaction"); });
        } catch (Exception ignored) { /* Skipped. */ }
    }

    private static void mark(String step) {
        var t=current;
        if (t==null) return;
        synchronized (t) { if (t.trace!=null) t.trace.mark(step); }
    }

    private static final class Trace {
        final String name, traceId=UUID.randomUUID().toString().replace("-",""), rootId=span();
        final long start=System.currentTimeMillis();
        final ArrayList<String> steps=new ArrayList<>();
        final ArrayList<Long> times=new ArrayList<>();
        Trace(String name) { this.name=name; }
        static String span() { return UUID.randomUUID().toString().replace("-","").substring(0,16); }
        void mark(String step) {
            if (steps.size()<MAX_MARKS) { steps.add(step); times.add(System.currentTimeMillis()); }
        }
        JSONObject toEvent(TechnicalReports t,String status) throws Exception {
            long end=System.currentTimeMillis();
            var spans=new JSONArray();
            long from=start;
            for (int i=0; i<steps.size(); i++) {
                // Each phase runs from the previous step until this step is reached.
                spans.put(new JSONObject().put("trace_id",traceId).put("span_id",span()).put("parent_span_id",rootId)
                        .put("op","phase").put("description",steps.get(i))
                        .put("start_timestamp",from/1000.0).put("timestamp",times.get(i)/1000.0).put("status","ok"));
                from=times.get(i);
            }
            var event=t.event("info").put("type","transaction").put("transaction",name)
                    .put("start_timestamp",start/1000.0).put("timestamp",end/1000.0).put("spans",spans);
            event.remove("level");
            event.getJSONObject("contexts").put("trace",new JSONObject().put("trace_id",traceId).put("span_id",rootId)
                    .put("op",name).put("status",status));
            return event;
        }
    }

    // ---------------------------------------------------------------- sessions (release health)

    /** One session per process start. It is sent at the next start, closed as "exited" or "crashed". */
    private void closePreviousSession() {
        try {
            if (sessionFile.isFile() && enabled()) {
                var session=new JSONObject(new String(Files.readAllBytes(sessionFile.toPath()),StandardCharsets.UTF_8));
                if (!"crashed".equals(session.optString("status"))) session.put("status","exited");
                if (allow("sessions_",MAX_SESSIONS_PER_DAY)) send(session,"session");
            }
            sessionFile.delete();
            if (!enabled()) return;
            String now=Instant.ofEpochMilli(processStart).toString();
            writeSession(new JSONObject().put("sid",UUID.randomUUID().toString()).put("init",true)
                    .put("started",now).put("timestamp",now).put("status","ok").put("errors",0).put("duration",0)
                    .put("attrs",new JSONObject().put("release",release).put("environment","production")));
        } catch (Exception broken) { sessionFile.delete(); }
    }

    private synchronized void updateSession(String status) {
        try {
            if (!sessionFile.isFile()) return;
            var session=new JSONObject(new String(Files.readAllBytes(sessionFile.toPath()),StandardCharsets.UTF_8));
            if (status!=null) session.put("status",status);
            else session.put("errors",session.optInt("errors")+1);
            long now=System.currentTimeMillis();
            session.put("timestamp",Instant.ofEpochMilli(now).toString()).put("duration",(now-processStart)/1000.0);
            writeSession(session);
        } catch (Exception ignored) { /* Kept as it was. */ }
    }

    private void countError() { sender.execute(() -> updateSession(null)); }

    private void writeSession(JSONObject session) throws Exception {
        File temp=new File(sessionFile.getParentFile(),sessionFile.getName()+".tmp");
        Files.write(temp.toPath(),session.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(temp.toPath(),sessionFile.toPath(),StandardCopyOption.REPLACE_EXISTING);
    }

    // ---------------------------------------------------------------- context

    private JSONObject event(String level) throws Exception {
        var tags=new JSONObject().put("android_api",String.valueOf(Build.VERSION.SDK_INT))
                .put("form_factor",formFactor()).put("network",network());
        var extra=new java.util.TreeMap<String,String>();
        var provider=appTags;
        if (provider!=null) {
            try { provider.fill(extra); } catch (RuntimeException ignored) { /* Keep the report. */ }
            for (var e : extra.entrySet()) {
                String k=code(e.getKey()), v=code(e.getValue());
                if (k!=null && v!=null && tags.length()<30) tags.put(k,v);
            }
        }
        var crumbs=new JSONArray();
        synchronized (breadcrumbs) { for (var c : breadcrumbs) crumbs.put(c); }
        var app=new JSONObject().put("app_start_time",Instant.ofEpochMilli(processStart).toString())
                .put("app_build",build).put("app_identifier",context.getPackageName());
        return new JSONObject().put("event_id",UUID.randomUUID().toString().replace("-",""))
                .put("timestamp",System.currentTimeMillis()/1000.0)
                .put("level",level).put("platform","java").put("release",release).put("environment","production")
                .put("tags",tags)
                .put("contexts",new JSONObject().put("device",deviceContext()).put("os",osContext()).put("app",app))
                .put("extra",new JSONObject().put("process_minutes",(System.currentTimeMillis()-processStart)/60000))
                .put("breadcrumbs",new JSONObject().put("values",crumbs));
    }

    private JSONObject deviceContext() throws Exception {
        var device=new JSONObject().put("model",Build.MODEL).put("manufacturer",Build.MANUFACTURER)
                .put("brand",Build.BRAND).put("arch",Build.SUPPORTED_ABIS.length>0 ? Build.SUPPORTED_ABIS[0] : "");
        var am=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am!=null) {
            var memory=new ActivityManager.MemoryInfo();
            am.getMemoryInfo(memory);
            // Rounded to 64 MB so the figures describe the device class, not the exact unit.
            device.put("memory_size",round(memory.totalMem,64L<<20)).put("free_memory",round(memory.availMem,64L<<20))
                    .put("low_memory",memory.lowMemory);
        }
        try {
            var stat=new StatFs(context.getFilesDir().getAbsolutePath());
            device.put("storage_size",round(stat.getTotalBytes(),1L<<30)).put("free_storage",round(stat.getAvailableBytes(),256L<<20));
        } catch (RuntimeException ignored) { /* Unknown. */ }
        return device;
    }

    private static long round(long value,long step) { return value/step*step; }

    private static JSONObject osContext() throws Exception {
        return new JSONObject().put("name","Android").put("version",Build.VERSION.RELEASE)
                .put("build",String.valueOf(Build.VERSION.SDK_INT));
    }

    private String formFactor() {
        var ui=(UiModeManager)context.getSystemService(Context.UI_MODE_SERVICE);
        if (ui!=null && ui.getCurrentModeType()==Configuration.UI_MODE_TYPE_TELEVISION) return "tv";
        return context.getResources().getConfiguration().smallestScreenWidthDp>=600 ? "tablet" : "phone";
    }

    private String network() {
        try {
            var cm=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
            var caps=cm==null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (caps==null) return "none";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "ethernet";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "wifi";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "cellular";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "vpn";
            return "other";
        } catch (RuntimeException unknown) { return "unknown"; }
    }

    /** Screen names (activity classes) as breadcrumbs, and the first screen ends a start-up timing. */
    private static final class Screens implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity a,Bundle b) { breadcrumb("screen",a.getClass().getSimpleName()+".created"); }
        @Override public void onActivityStarted(Activity a) { }
        @Override public void onActivityResumed(Activity a) {
            breadcrumb("screen",a.getClass().getSimpleName()+".resumed");
            var t=current;
            if (t!=null) { boolean starting; synchronized (t) { starting=t.trace!=null && t.trace.name.endsWith(".start"); }
                if (starting) traceFinish("ok"); }
        }
        @Override public void onActivityPaused(Activity a) { breadcrumb("screen",a.getClass().getSimpleName()+".paused"); }
        @Override public void onActivityStopped(Activity a) { }
        @Override public void onActivitySaveInstanceState(Activity a,Bundle b) { }
        @Override public void onActivityDestroyed(Activity a) { }
    }

    // ---------------------------------------------------------------- delivery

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

    private void flush() {
        var files=pending.listFiles((dir,name) -> name.endsWith(".json"));
        if (files==null) return;
        java.util.Arrays.sort(files,(a,b) -> a.getName().compareTo(b.getName()));
        for (var file : files) {
            if (!enabled()) { clearPending(); return; }
            try {
                var event=new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));
                if (!allow("day_",MAX_PER_DAY)) return; // Kept for tomorrow.
                int result=send(event,"event");
                if (result==SENT || result==REJECTED) file.delete();
                else return; // Still offline: keep the rest for the next start or report.
            } catch (Exception broken) { file.delete(); }
        }
    }

    private void deliver(JSONObject event,boolean keepIfOffline) { deliver(event,keepIfOffline,null); }

    private void deliver(JSONObject event,boolean keepIfOffline,String failure) {
        if (!enabled()) return;
        if (!allow("day_",MAX_PER_DAY)) return;
        // Logs are read now, while they still show what led to the failure. Stored reports go without them.
        var files=failure!=null && mayAttach() ? attachments(failure) : null;
        int result=send(event,"event",files);
        if (result==OFFLINE && keepIfOffline) store(event);
        else if (result==SENT) flush();
    }

    private static final int SENT=0, OFFLINE=1, REJECTED=2;

    private synchronized boolean allow(String prefix,int max) {
        String day=prefix+(System.currentTimeMillis()/86400000L);
        int used=preferences.getInt(day,0);
        if (used>=max) return false;
        var edit=preferences.edit();
        for (String k : preferences.getAll().keySet()) if (k.startsWith(prefix) && !k.equals(day)) edit.remove(k);
        edit.putInt(day,used+1).apply();
        return true;
    }

    private int send(JSONObject item,String type) { return enabled() ? send(item,type,null) : REJECTED; }

    private int send(JSONObject item,String type,Map<String,String> files) {
        HttpsURLConnection conn=null;
        try {
            var header=new JSONObject().put("sent_at",Instant.now().toString());
            if (item.has("event_id")) header.put("event_id",item.getString("event_id"));
            var body=new java.io.ByteArrayOutputStream();
            body.write((header+"\n"+new JSONObject().put("type",type)+"\n"+item+"\n").getBytes(StandardCharsets.UTF_8));
            if (files!=null) for (var e : files.entrySet()) {
                byte[] data=e.getValue().getBytes(StandardCharsets.UTF_8);
                body.write((new JSONObject().put("type","attachment").put("length",data.length)
                        .put("filename",e.getKey()).put("content_type","text/plain")+"\n").getBytes(StandardCharsets.UTF_8));
                body.write(data);
                body.write('\n');
            }
            conn=(HttpsURLConnection)endpoint.toURL().openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type","application/x-sentry-envelope");
            conn.setRequestProperty("User-Agent","Casa/1");
            conn.setRequestProperty("X-Sentry-Auth","Sentry sentry_version=7, sentry_key="+key);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(files!=null && !files.isEmpty() ? 20000 : 5000);
            try (var out=conn.getOutputStream()) { body.writeTo(out); }
            int code=conn.getResponseCode();
            return code>=200 && code<300 ? SENT : code==429 || code>=500 ? OFFLINE : REJECTED;
        } catch (java.io.IOException offline) { return OFFLINE; }
        catch (Exception ignored) { return REJECTED; /* No diagnostics recursion. */ }
        finally { if (conn!=null) conn.disconnect(); }
    }
}
