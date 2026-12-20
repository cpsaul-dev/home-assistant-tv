package org.homeruntime.tv;

import okhttp3.*;
import org.json.JSONObject;
import java.util.concurrent.TimeUnit;

abstract class RingSocket extends WebSocketListener {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder().followRedirects(false)
            .followSslRedirects(false).pingInterval(30, TimeUnit.SECONDS)
            .addInterceptor(RemoteAccess.HEADERS).build();

    static WebSocket connect(String url, String token, WebSocketListener delegate) {
        return CLIENT.newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
            @Override public void onMessage(WebSocket ws, String raw) {
                try {
                    var msg = new JSONObject(raw);
                    switch (msg.optString("type")) {
                        case "auth_required" -> ws.send(new JSONObject().put("type","auth").put("access_token",token).toString());
                        case "auth_invalid" -> ws.cancel();
                        default -> delegate.onMessage(ws, raw);
                    }
                } catch (Exception invalid) { ws.cancel(); }
            }
            @Override public void onClosing(WebSocket ws, int code, String reason) { ws.close(1000, null); }
            @Override public void onClosed(WebSocket ws, int code, String reason) { delegate.onClosed(ws, code, ""); }
            @Override public void onFailure(WebSocket ws, Throwable error, Response response) { delegate.onClosed(ws, 0, ""); }
        });
    }

    @Override public final void onMessage(WebSocket ws, String raw) {
        try {
            var msg = new JSONObject(raw);
            if ("result".equals(msg.optString("type")) && !msg.optBoolean("success")) ws.cancel();
            else receive(ws, msg);
        } catch (Exception failure) { ws.cancel(); }
    }

    abstract void receive(WebSocket ws, JSONObject message) throws Exception;
}
