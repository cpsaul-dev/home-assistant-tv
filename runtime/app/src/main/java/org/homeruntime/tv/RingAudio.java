package org.homeruntime.tv;

import android.app.Activity;
import android.view.ViewGroup;
import android.webkit.*;
import okhttp3.WebSocket;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Local WebRTC document. Signalling, credentials and door control stay native. */
final class RingAudio extends RingSocket {
    private static final String ORIGIN = "https://appassets.androidplatform.net/";
    private final Activity host;
    private final Consumer<Boolean> state;
    private final Consumer<Boolean> enhancement;
    private boolean improve;
    private RingProfile profile = RingProfile.DEFAULT;
    private Consumer<JSONObject> calibration;

    private boolean capture, muted;

    void initialMute(boolean value) { muted = value; }

    void recordSample(Consumer<JSONObject> observer) {
        capture = true;
        improve = false;
        calibration = java.util.Objects.requireNonNull(observer);
    }

    void configure(RingProfile settings, Consumer<JSONObject> observer) {
        profile = settings;
        calibration = observer;
        if (started && !closed) page.evaluateJavascript(profile.script(),null);
    }

    void compare(boolean original) {
        if (started && !closed && calibration != null)
            page.evaluateJavascript("receiver?.compare("+original+")",null);
    }
    private final String camera;
    private final ArrayList<JSONObject> pending = new ArrayList<>();
    private WebSocket socket;
    private WebView page;
    private boolean loaded, authenticated, started, closed;
    private String session;
    private int id;

    RingAudio(Activity host, String camera, boolean improve, Consumer<Boolean> enhancement, Consumer<Boolean> state) {
        this.host = host;
        this.enhancement = enhancement;
        this.improve = improve;
        this.camera = camera;
        this.state = state;
    }

    private byte[] asset(String name) throws java.io.IOException {
        try (var file = host.getAssets().open(name);
             var buffer = new java.io.ByteArrayOutputStream()) {
            byte[] chunk = new byte[4096];
            int count;
            while ((count = file.read(chunk)) != -1) buffer.write(chunk,0,count);
            return buffer.toByteArray();
        }
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    void connect(HomeAssistant ha, Executor worker) throws Exception {
        byte[] html = asset("ring.html");
        byte[] bands = asset("ring-bands.js");
        page = new WebView(host);
        host.addContentView(page,new ViewGroup.LayoutParams(1,1));
        var config = page.getSettings();
        config.setAllowFileAccess(false);
        config.setAllowContentAccess(false);
        config.setMediaPlaybackRequiresUserGesture(false);
        config.setJavaScriptEnabled(true);
        page.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest request) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest request) {
                if (request.isForMainFrame() && ORIGIN.equals(request.getUrl().toString()))
                    return new WebResourceResponse("text/html","UTF-8",new java.io.ByteArrayInputStream(html));
                if (!request.isForMainFrame() && (ORIGIN+"ring-bands.js").equals(request.getUrl().toString()))
                    return new WebResourceResponse("application/javascript","UTF-8",new java.io.ByteArrayInputStream(bands));
                return new WebResourceResponse("text/plain","utf-8",null);
            }
            @Override public void onPageFinished(WebView w, String url) {
                if (ORIGIN.equals(url)) { loaded = true; start(); }
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                fail();
                return true;
            }
        });
        page.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                if (calibration == null && !closed && started && android.net.Uri.parse(ORIGIN).buildUpon().path("").build().equals(request.getOrigin().buildUpon().path("").build())
                        && java.util.Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                else request.deny();
            }
        });
        page.addJavascriptInterface(new Object() {
            @JavascriptInterface public void signal(String json) {
                host.runOnUiThread(() -> signalFromPage(json));
            }
        },"Hogar");
        page.loadUrl(ORIGIN);
        worker.execute(() -> {
            try {
                var channel = ha.ringSocket(this);
                host.runOnUiThread(() -> { if (closed) channel.cancel(); else socket = channel; });
            } catch (Exception offline) { host.runOnUiThread(this::fail); }
        });
    }

    private void start() {
        if (!closed && loaded && authenticated && !started) {
            started = true;
            page.evaluateJavascript(profile.script()+"improveVoice("+improve+");start("+(calibration!=null)+","+capture+","+muted+")",null);
        }
    }

    private void signalFromPage(String json) {
        if (closed || !started) return;
        if (json.length() > 650000) { fail(); return; }
        try {
            var msg = new JSONObject(json);
            switch (msg.getString("type")) {
                case "sample" -> { if (capture) calibration.accept(msg); }
                case "countdown","measured" -> { if (calibration != null) calibration.accept(msg); }
                case "plain" -> { if (improve) enhancement.accept(false); }
                case "enhanced" -> { if (improve) enhancement.accept(true); }
                case "connected" -> state.accept(true);
                case "failed" -> fail();
                case "offer" -> {
                    if (id == 0) send(new JSONObject().put("type","camera/webrtc/offer").put("offer",msg.getString("data")));
                }
                case "candidate" -> {
                    var ice = msg.getJSONObject("data");
                    if (session == null) pending.add(ice);
                    else candidate(ice);
                }
                default -> { }
            }
        } catch (Exception invalid) { fail(); }
    }

    private void send(JSONObject command) throws Exception {
        if (!socket.send(command.put("entity_id",camera).put("id",++id).toString())) fail();
    }

    private void candidate(JSONObject ice) throws Exception {
        ice.remove("usernameFragment");
        send(new JSONObject().put("type","camera/webrtc/candidate").put("session_id",session).put("candidate",ice));
    }

    @Override void receive(WebSocket ws, JSONObject message) {
        host.runOnUiThread(() -> {
            if (closed) return;
            try {
                if ("auth_ok".equals(message.optString("type"))) {
                    socket = ws;
                    authenticated = true;
                    start();
                } else if ("event".equals(message.optString("type"))) {
                    var event = message.getJSONObject("event");
                    switch (event.getString("type")) {
                        case "session" -> {
                            session = event.getString("session_id");
                            for (var ice : pending) candidate(ice);
                            pending.clear();
                        }
                        case "answer","candidate" -> page.evaluateJavascript("receive("+JSONObject.quote(event.toString())+")",null);
                        default -> fail();
                    }
                }
            } catch (Exception invalid) { fail(); }
        });
    }

    void improveVoice(boolean value) {
        improve = value;
        if (started && !closed) page.evaluateJavascript("improveVoice("+value+")",null);
    }

    void mute(boolean value) { if (!closed) page.evaluateJavascript("mute("+value+")",null); }
    private void fail() { if (!closed) state.accept(false); }
    @Override public void onClosed(WebSocket ws,int code,String reason) { host.runOnUiThread(this::fail); }
    void close() {
        closed = true;
        if (socket != null) socket.close(1000,null);
        if (page != null) {
            ((ViewGroup)page.getParent()).removeView(page);
            page.destroy();
        }
    }
}
