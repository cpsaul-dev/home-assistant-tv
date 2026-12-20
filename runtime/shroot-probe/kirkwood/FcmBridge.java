package org.casa.runtimecore;

import android.content.Context;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Only the local Casa UID may request wakeups. No message content goes to Google. */
final class FcmBridge {
    private final File folder;
    private LocalServerSocket socket;
    private static final String AUTH = "https://oauth2.googleapis.com/token";
    private static final String PACKAGE = "org.homeruntime.tv";
    private static final Object LOCK = new Object();
    static final int PHONES_PER_USER = 8;
    static final int PHONES_TOTAL = 256;
    private static final long SEND_DEADLINE_MS = 10_000;
    // Room for a registration while sends are in flight (each send waits at most SEND_DEADLINE_MS).
    private final java.util.concurrent.ExecutorService requests = java.util.concurrent.Executors.newFixedThreadPool(4);
    private final java.util.concurrent.ExecutorService deliveries = java.util.concurrent.Executors.newFixedThreadPool(4);
    private static volatile PushSender cachedSender;
    private static volatile String cachedAccount = "";
    private static File folder(Context c) { return new File(c.getFilesDir(),"firebase"); }
    static boolean configured(Context c) { return CloudflareTokenStore.exists(folder(c)); }
    static void remove(Context c) throws IOException {
        synchronized (LOCK) { CloudflareTokenStore.save(folder(c),new byte[0]); }
        forgetToken();
    }

    private static void forgetToken() {
        var sender = cachedSender;
        if (sender != null) sender.forget();
        cachedAccount = "";
    }

    static void provision(Context c, JSONObject google, JSONObject account) throws Exception {
        JSONObject info = google.getJSONObject("project_info");
        String project = info.getString("project_id");
        if (!project.matches("[a-z][a-z0-9-]{4,29}") || !project.equals(account.getString("project_id"))
                || !"service_account".equals(account.getString("type"))) throw new IOException();
        key(account);
        JSONArray apps = google.getJSONArray("client");
        for (int i=0;i<apps.length();i++) {
            JSONObject app = apps.getJSONObject(i), client = app.getJSONObject("client_info");
            if (!PACKAGE.equals(client.getJSONObject("android_client_info").getString("package_name"))) continue;
            var options = new JSONObject().put("project",project).put("sender",info.getString("project_number"))
                    .put("app",client.getString("mobilesdk_app_id"))
                    .put("key",app.getJSONArray("api_key").getJSONObject(0).getString("current_key"));
            var data = new JSONObject().put("options",options).put("account",account).put("phones",new JSONObject());
            synchronized (LOCK) {
                File dir = folder(c);
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                CloudflareTokenStore.save(dir,data.toString().getBytes(UTF_8));
            }
            forgetToken();
            return;
        }
        throw new IOException();
    }

    FcmBridge(Context c) { folder = folder(c); }

    synchronized String start() throws IOException {
        String name="casa."+UUID.randomUUID();
        socket=new LocalServerSocket(name);
        final var server=socket;
        new Thread(() -> {
            while (true) {
                LocalSocket peer;
                try { peer=server.accept(); } catch (IOException stopped) { return; }
                // Requests run on a small pool, so a registration does not wait behind a slow send.
                try {
                    requests.execute(() -> serve(peer));
                } catch (java.util.concurrent.RejectedExecutionException closed) {
                    try { peer.close(); } catch (IOException ignored) { }
                    return;
                }
            }
        },"casa-fcm").start();
        return name;
    }

    private void serve(LocalSocket peer) {
        try (peer) {
            if (peer.getPeerCredentials().getUid()!=android.os.Process.myUid()) return;
            peer.setSoTimeout(3000);
            var in=new DataInputStream(peer.getInputStream());
            int size=in.readInt();
            if (size<2 || size>8192) return;
            byte[] data=new byte[size];
            in.readFully(data);
            var reply=handle(new JSONObject(new String(data,UTF_8)));
            peer.getOutputStream().write(reply.toString().getBytes(UTF_8));
        } catch (Exception error) { ServerDiagnostics.record(folder.getParentFile(),"fcm","request_error"); }
    }

    synchronized void close() {
        try { if (socket!=null) socket.close(); } catch(IOException ignored) { }
        requests.shutdownNow();
        deliveries.shutdownNow();
    }

    static int phonesFor(JSONObject phones, String user) {
        int count = 0;
        for (Iterator<String> it=phones.keys();it.hasNext();) if (it.next().startsWith(user+".")) count++;
        return count;
    }

    private JSONObject handle(JSONObject req) throws Exception {
        String op=req.getString("op"), user=req.getString("user");
        JSONObject data,phones;
        synchronized (LOCK) {
            if (!CloudflareTokenStore.exists(folder)) return new JSONObject();
            data=new JSONObject(new String(CloudflareTokenStore.load(folder),UTF_8));
            if ("config".equals(op)) return data.getJSONObject("options");
            phones=data.getJSONObject("phones");
            if ("register".equals(op)) {
                String phone=user+"."+req.getString("device");
                String token=req.getString("token");
                if (token.isEmpty()) phones.remove(phone);
                else {
                    // Limit per account so one user cannot fill the list for everyone.
                    if (!phones.has(phone) && (phonesFor(phones,user)>=PHONES_PER_USER
                            || phones.length()>=PHONES_TOTAL)) throw new IOException();
                    phones.put(phone,token);
                }
                CloudflareTokenStore.save(folder,data.toString().getBytes(UTF_8));
                return new JSONObject().put("ok",true);
            }
        }
        if (!"send".equals(op)) throw new IOException();
        var targets=new java.util.LinkedHashMap<String,String>();
        for (Iterator<String> it=phones.keys();it.hasNext();) {
            String phone=it.next();
            if (phone.startsWith(user+".")) targets.put(phone,phones.getString(phone));
        }
        String notice=req.getString("notice");
        String priority=req.optBoolean("urgent") ? "HIGH" : "NORMAL";
        String endpoint="https://fcm.googleapis.com/v1/projects/"+data.getJSONObject("options").getString("project")+"/messages:send";
        var result=sender(data.getJSONObject("account")).send(deliveries,targets,SEND_DEADLINE_MS,
                (bearer,phone) -> {
                    var msg=new JSONObject().put("token",phone)
                            .put("data",new JSONObject().put("notice",notice))
                            .put("android",new JSONObject().put("priority",priority).put("ttl","90s"));
                    post(endpoint,new JSONObject().put("message",msg).toString(),bearer);
                });
        if (!result.unregistered().isEmpty()) forget(result.unregistered(), targets);
        return new JSONObject().put("sent",result.sent()).put("failed",result.failed())
                .put("removed",result.unregistered().size());
    }

    /** Drops phones that FCM reports as gone, unless they re-registered with a new token meanwhile. */
    private void forget(java.util.List<String> gone, java.util.Map<String,String> sentTo) {
        try {
            synchronized (LOCK) {
                if (!CloudflareTokenStore.exists(folder)) return;
                var data=new JSONObject(new String(CloudflareTokenStore.load(folder),UTF_8));
                var phones=data.getJSONObject("phones");
                boolean changed=false;
                for (String phone : gone) {
                    if (sentTo.get(phone).equals(phones.optString(phone))) {
                        phones.remove(phone);
                        changed=true;
                    }
                }
                if (changed) CloudflareTokenStore.save(folder,data.toString().getBytes(UTF_8));
            }
            ServerDiagnostics.record(folder.getParentFile(),"fcm","removed_unregistered="+gone.size());
        } catch (IOException | JSONException error) {
            ServerDiagnostics.record(folder.getParentFile(),"fcm","remove_unregistered_error");
        }
    }

    private static PushSender sender(JSONObject account) {
        String id=account.optString("client_email")+"\n"+account.optString("private_key_id");
        PushSender sender=cachedSender;
        if (sender==null || !id.equals(cachedAccount)) {
            sender=new PushSender(System::currentTimeMillis, () -> authorize(account));
            cachedSender=sender;
            cachedAccount=id;
        }
        return sender;
    }

    private static PrivateKey key(JSONObject account) throws Exception {
        String key=account.getString("private_key").replace("-----BEGIN PRIVATE KEY-----","")
                .replace("-----END PRIVATE KEY-----","").replaceAll("\\s","");
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(key)));
    }

    private static String encode(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }

    private static PushSender.Token authorize(JSONObject account) throws Exception {
        long now=System.currentTimeMillis()/1000;
        var claims=new JSONObject().put("iss",account.getString("client_email"))
                .put("scope","https://www.googleapis.com/auth/firebase.messaging")
                .put("aud",AUTH).put("iat",now).put("exp",now+600);
        String body=encode("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(UTF_8))+"."+encode(claims.toString().getBytes(UTF_8));
        Signature sig=Signature.getInstance("SHA256withRSA");
        sig.initSign(key(account));
        sig.update(body.getBytes(UTF_8));
        var reply=post(AUTH,"grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion="+
                body+"."+encode(sig.sign()),null);
        return new PushSender.Token(reply.getString("access_token"),reply.optLong("expires_in",3600));
    }

    private static JSONObject post(String url,String data,String token) throws Exception {
        var conn=(HttpsURLConnection)new URL(url).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(5000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type",token==null ? "application/x-www-form-urlencoded" : "application/json");
            if (token!=null) conn.setRequestProperty("Authorization","Bearer "+token);
            try (var out=conn.getOutputStream()) { out.write(data.getBytes(UTF_8)); }
            int status=conn.getResponseCode();
            if (status!=200) throw new PushSender.Rejected(status);
            try (var in=conn.getInputStream()) { return new JSONObject(new String(in.readAllBytes(),UTF_8)); }
        } finally { conn.disconnect(); }
    }
}
