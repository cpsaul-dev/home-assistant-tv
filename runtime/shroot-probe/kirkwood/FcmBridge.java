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
    private static File folder(Context c) { return new File(c.getFilesDir(),"firebase"); }
    static boolean configured(Context c) { return CloudflareTokenStore.exists(folder(c)); }
    static void remove(Context c) throws IOException {
        synchronized (LOCK) { CloudflareTokenStore.save(folder(c),new byte[0]); }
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
                try (peer) {
                    if (peer.getPeerCredentials().getUid()!=android.os.Process.myUid()) continue;
                    peer.setSoTimeout(3000);
                    var in=new DataInputStream(peer.getInputStream());
                    int size=in.readInt();
                    if (size<2 || size>8192) continue;
                    byte[] data=new byte[size];
                    in.readFully(data);
                    var reply=handle(new JSONObject(new String(data,UTF_8)));
                    peer.getOutputStream().write(reply.toString().getBytes(UTF_8));
                } catch (Exception error) { ServerDiagnostics.record(folder.getParentFile(),"fcm","request_error"); }
            }
        },"casa-fcm").start();
        return name;
    }

    synchronized void close() {
        try { if (socket!=null) socket.close(); } catch(IOException ignored) { }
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
                    if (!phones.has(phone) && phones.length()>=64) throw new IOException();
                    phones.put(phone,token);
                }
                CloudflareTokenStore.save(folder,data.toString().getBytes(UTF_8));
                return new JSONObject().put("ok",true);
            }
        }
        if (!"send".equals(op)) throw new IOException();
        String bearer=null;
        int sent=0, failed=0;
        for (Iterator<String> it=phones.keys();it.hasNext();) {
            String phone=it.next();
            if (!phone.startsWith(user+".")) continue;
            try {
                if (bearer==null) bearer=authorize(data.getJSONObject("account"));
                var msg=new JSONObject().put("token",phones.getString(phone))
                        .put("data",new JSONObject().put("notice",req.getString("notice")))
                        .put("android",new JSONObject().put("priority",req.optBoolean("urgent") ? "HIGH" : "NORMAL").put("ttl","90s"));
                post("https://fcm.googleapis.com/v1/projects/"+data.getJSONObject("options").getString("project")+
                        "/messages:send",new JSONObject().put("message",msg).toString(),bearer);
                sent++;
            } catch (IOException failedSend) { failed++; }
        }
        return new JSONObject().put("sent",sent).put("failed",failed);
    }

    private static PrivateKey key(JSONObject account) throws Exception {
        String key=account.getString("private_key").replace("-----BEGIN PRIVATE KEY-----","")
                .replace("-----END PRIVATE KEY-----","").replaceAll("\\s","");
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(key)));
    }

    private static String encode(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }

    private static String authorize(JSONObject account) throws Exception {
        long now=System.currentTimeMillis()/1000;
        var claims=new JSONObject().put("iss",account.getString("client_email"))
                .put("scope","https://www.googleapis.com/auth/firebase.messaging")
                .put("aud",AUTH).put("iat",now).put("exp",now+600);
        String body=encode("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(UTF_8))+"."+encode(claims.toString().getBytes(UTF_8));
        Signature sig=Signature.getInstance("SHA256withRSA");
        sig.initSign(key(account));
        sig.update(body.getBytes(UTF_8));
        return post(AUTH,"grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion="+
                body+"."+encode(sig.sign()),null).getString("access_token");
    }

    private static JSONObject post(String url,String data,String token) throws Exception {
        var conn=(HttpsURLConnection)new URL(url).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(7000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type",token==null ? "application/x-www-form-urlencoded" : "application/json");
            if (token!=null) conn.setRequestProperty("Authorization","Bearer "+token);
            try (var out=conn.getOutputStream()) { out.write(data.getBytes(UTF_8)); }
            if (conn.getResponseCode()!=200) throw new IOException();
            try (var in=conn.getInputStream()) { return new JSONObject(new String(in.readAllBytes(),UTF_8)); }
        } finally { conn.disconnect(); }
    }
}
