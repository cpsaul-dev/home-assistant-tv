package org.homeruntime.tv;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class HomeSocket {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(5, TimeUnit.SECONDS)
            .addInterceptor(RemoteAccess.HEADERS)
            .build();

    private HomeSocket() {}

    static List<HomeAssistant.RegisteredDevice> list(String address, String token) throws IOException, JSONException {
        return devices(request(address, token, new JSONObject().put("type", "config/device_registry/list"))
                .getJSONArray("result"));
    }

    static JSONObject request(String address, String token, JSONObject command) throws IOException, JSONException {
        return request(address, token, command, 12);
    }

    static JSONObject request(String address, String token, JSONObject command, int timeout)
            throws IOException, JSONException {
        return exchange(address, token, command, timeout, null, null);
    }

    static JSONObject firstEvent(String address, String token, JSONObject command) throws IOException, JSONException {
        return exchange(address, token, command, 8, null, event -> event);
    }

    static WebSocket watchLights(String address, String token, Runnable ready, Runnable changed, Runnable disconnected)
            throws JSONException {
        return watchEvents(address,token,ready,disconnected,event->{ if(lightChanged(event))changed.run(); });
    }

    static WebSocket watchEvents(String address,String token,Runnable changed,Runnable disconnected,
            java.util.function.Consumer<JSONObject> listener) throws JSONException {
        String auth = new JSONObject().put("type", "auth").put("access_token", token).toString();
        String subscribe = new JSONObject().put("id", 1).put("type", "subscribe_events")
                .put("event_type", "state_changed").toString();
        return CLIENT.newWebSocket(new Request.Builder().url(address).build(), new WebSocketListener() {
            @Override public void onMessage(WebSocket socket, String text) {
                try {
                    var message = new JSONObject(text);
                    switch (message.optString("type")) {
                        case "auth_required" -> socket.send(auth);
                        case "auth_ok" -> socket.send(subscribe);
                        case "auth_invalid" -> {
                            socket.cancel();
                            disconnected.run();
                        }
                        case "result" -> {
                            if (message.optInt("id") != 1) return;
                            if (message.optBoolean("success")) changed.run();
                            else {
                                socket.cancel();
                                disconnected.run();
                            }
                        }
                        case "event" -> {
                            listener.accept(message.optJSONObject("event"));
                        }
                        default -> { }
                    }
                } catch (JSONException ignored) { }
            }

            @Override public void onClosed(WebSocket socket, int code, String reason) { disconnected.run(); }
            @Override public void onClosing(WebSocket socket, int code, String reason) { socket.close(1000, null); }
            @Override public void onFailure(WebSocket socket, Throwable error, Response response) { disconnected.run(); }
        });
    }

    static final String[] REGISTRY_EVENTS = {
            "entity_registry_updated", "device_registry_updated", "area_registry_updated"};

    interface LiveListener {
        /** The first full list arrived: {@code live} now holds every entity. */
        void ready();
        void changed(java.util.Set<String> entities);
        void registryChanged();
        void disconnected();
    }

    /**
     * Keeps {@code live} up to date with {@code subscribe_entities} and reports registry changes,
     * so the dashboard no longer downloads {@code /api/states} or the registries on a timer.
     */
    static WebSocket watchEntities(String address, String token, LiveStates live, LiveListener listener)
            throws JSONException {
        String auth = new JSONObject().put("type", "auth").put("access_token", token).toString();
        long session = live.attach();
        var lost = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable disconnected = () -> {
            if (!lost.compareAndSet(false, true)) return;
            live.detach(session);
            listener.disconnected();
        };
        return CLIENT.newWebSocket(new Request.Builder().url(address).build(), new WebSocketListener() {
            @Override public void onMessage(WebSocket socket, String text) {
                if (lost.get()) return;
                try {
                    var message = new JSONObject(text);
                    switch (message.optString("type")) {
                        case "auth_required" -> socket.send(auth);
                        case "auth_ok" -> {
                            socket.send(new JSONObject().put("id", 1).put("type", "subscribe_entities").toString());
                            for (int i = 0; i < REGISTRY_EVENTS.length; i++) {
                                socket.send(new JSONObject().put("id", i + 2).put("type", "subscribe_events")
                                        .put("event_type", REGISTRY_EVENTS[i]).toString());
                            }
                        }
                        case "auth_invalid" -> {
                            socket.cancel();
                            disconnected.run();
                        }
                        case "result" -> {
                            // Without the entity list there is nothing live to show; registry events are optional.
                            if (message.optInt("id") == 1 && !message.optBoolean("success")) {
                                socket.cancel();
                                disconnected.run();
                            }
                        }
                        case "event" -> {
                            int id = message.optInt("id");
                            if (id == 1) {
                                boolean first = !live.ready();
                                var changed = live.apply(session, message.optJSONObject("event"));
                                if (first && live.ready()) listener.ready();
                                else if (!changed.isEmpty()) listener.changed(changed);
                            } else if (id >= 2 && id < 2 + REGISTRY_EVENTS.length) {
                                listener.registryChanged();
                            }
                        }
                        default -> { }
                    }
                } catch (JSONException ignored) { }
            }

            @Override public void onClosed(WebSocket socket, int code, String reason) { disconnected.run(); }
            @Override public void onClosing(WebSocket socket, int code, String reason) { socket.close(1000, null); }
            @Override public void onFailure(WebSocket socket, Throwable error, Response response) { disconnected.run(); }
        });
    }

    static boolean lightChanged(JSONObject event) {
        var data = event == null ? null : event.optJSONObject("data");
        if (data == null || !data.optString("entity_id").startsWith("light.")) return false;
        var before = data.optJSONObject("old_state");
        var after = data.optJSONObject("new_state");
        return before == null || after == null || !before.optString("state").equals(after.optString("state"));
    }

    interface Publish {
        void run() throws IOException;
    }

    static JSONObject mqttReply(String address, String token, String topic, String transaction, Publish publish)
            throws IOException, JSONException {
        var subscription = new JSONObject().put("type", "mqtt/subscribe").put("topic", topic);
        return exchange(address, token, subscription, 12, publish, message -> {
            if (!topic.equals(message.optString("topic"))) return null;
            var payload = new JSONObject(message.optString("payload"));
            return transaction.equals(payload.optString("transaction")) ? payload : null;
        });
    }

    static final String LEAVING_NOTICE = "hogar_aviso_luces";

    static LeavingHome.Notice zoneNotice(String address, String token, String requestId, Publish publish)
            throws IOException, JSONException {
        var command = new JSONObject().put("type", "subscribe_events").put("event_type", LEAVING_NOTICE);
        var response = exchange(address, token, command, 5, publish, message -> {
            var data = message.optJSONObject("data");
            if (data == null || !requestId.equals(data.optString("request_id"))) return null;
            return LeavingHome.Notice.read(data).empty() ? null : data;
        });
        return LeavingHome.Notice.read(response);
    }

    private interface EventResult {
        JSONObject read(JSONObject event) throws JSONException;
    }

    static String pairingFailure(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof TimeoutException || cause instanceof java.net.SocketTimeoutException)
                return "pairing_timeout";
            if ("Home Assistant rejected the request".equals(cause.getMessage())) return "pairing_rejected";
            if ("Unauthorized WebSocket access".equals(cause.getMessage())) return "pairing_auth_failed";
            if (cause instanceof java.net.UnknownHostException) return "pairing_dns_failed";
            if (cause instanceof javax.net.ssl.SSLException) return "pairing_tls_failed";
            if (cause instanceof java.net.SocketException || "Home Assistant disconnected".equals(cause.getMessage()))
                return "pairing_socket_closed";
        }
        return "accessory_pairing_unconfirmed";
    }

    private static JSONObject exchange(String address, String token, JSONObject command, int timeout,
                                       Publish publish, EventResult eventResult) throws IOException, JSONException {
        var ready = new CompletableFuture<Void>();
        var result = new CompletableFuture<JSONObject>();
        String payload = command.put("id", 1).toString();
        var auth = new JSONObject().put("type", "auth").put("access_token", token).toString();
        WebSocket socket = CLIENT.newWebSocket(new Request.Builder().url(address).build(), new WebSocketListener() {
            @Override public void onMessage(WebSocket connection, String text) {
                try {
                    var message = new JSONObject(text);
                    switch (message.optString("type")) {
                        case "auth_required" -> connection.send(auth);
                        case "auth_ok" -> connection.send(payload);
                        case "auth_invalid" -> fail(new IOException("Unauthorized WebSocket access"));
                        case "result" -> {
                            if (message.optInt("id") != 1) return;
                            if (!message.optBoolean("success")) fail(new IOException("Home Assistant rejected the request"));
                            else if (eventResult == null) result.complete(message);
                            else ready.complete(null);
                        }
                        case "event" -> {
                            if (eventResult == null || message.optInt("id") != 1) return;
                            var event = message.optJSONObject("event");
                            if (event == null) return;
                            try {
                                var match = eventResult.read(event);
                                if (match != null) result.complete(match);
                            } catch (JSONException invalidEvent) {
                                // A broker can publish unrelated, non-JSON messages on this topic.
                            }
                        }
                        default -> { }
                    }
                } catch (JSONException exception) {
                    fail(exception);
                }
            }

            private void fail(Throwable error) {
                ready.completeExceptionally(error);
                result.completeExceptionally(error);
            }

            @Override public void onClosing(WebSocket connection, int code, String reason) {
                fail(new IOException("Home Assistant disconnected"));
                connection.close(1000, null);
            }

            @Override public void onFailure(WebSocket connection, Throwable error, Response response) {
                fail(error);
            }
        });
        try {
            if (publish != null) {
                ready.get(8, TimeUnit.SECONDS);
                publish.run();
            }
            return result.get(timeout, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Home Assistant WebSocket interrupted", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IOException("Home Assistant WebSocket unavailable", exception);
        } finally {
            socket.cancel();
        }
    }

    static List<HomeAssistant.RegisteredDevice> devices(JSONArray values) throws JSONException {
        var devices = new ArrayList<HomeAssistant.RegisteredDevice>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject device = values.getJSONObject(i);
            String name = value(device, "name_by_user");
            if (name.isEmpty()) name = value(device, "name");
            String manufacturer = value(device, "manufacturer");
            String model = value(device, "model");
            if (name.isEmpty()) name = model;
            String id = value(device, "id");
            String entry = value(device, "config_entry_id");
            JSONArray entries = device.optJSONArray("config_entries");
            if (entries != null) entry = entries.length() == 1 ? entries.optString(0) : "";
            if (name.isBlank()) name = manufacturer;
            if (!id.isEmpty()) {
                devices.add(new HomeAssistant.RegisteredDevice(id, name, manufacturer, model, entry));
            }
        }
        devices.sort(Comparator.comparing(HomeAssistant.RegisteredDevice::name, String.CASE_INSENSITIVE_ORDER));
        return devices;
    }

    private static String value(JSONObject item, String key) {
        return item.isNull(key) ? "" : item.optString(key).trim();
    }
}
