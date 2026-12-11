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
            .build();

    private HomeSocket() {}

    static List<HomeAssistant.RegisteredDevice> list(String address, String token) throws IOException, JSONException {
        return devices(request(address, token, new JSONObject().put("type", "config/device_registry/list"))
                .getJSONArray("result"));
    }

    static JSONObject request(String address, String token, JSONObject command) throws IOException, JSONException {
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
                        case "auth_invalid" -> result.completeExceptionally(new IOException("Unauthorized WebSocket access"));
                        case "result" -> {
                            if (message.optInt("id") != 1) return;
                            if (message.optBoolean("success")) result.complete(message);
                            else result.completeExceptionally(new IOException("Home Assistant rejected the request"));
                        }
                        default -> { }
                    }
                } catch (JSONException exception) {
                    result.completeExceptionally(exception);
                }
            }

            @Override public void onClosing(WebSocket connection, int code, String reason) {
                result.completeExceptionally(new IOException("Home Assistant disconnected"));
                connection.close(1000, null);
            }

            @Override public void onFailure(WebSocket connection, Throwable error, Response response) {
                result.completeExceptionally(error);
            }
        });
        try {
            return result.get(12, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Home Assistant WebSocket interrupted", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IOException("Home Assistant WebSocket unavailable", exception);
        } finally {
            socket.cancel();
        }
    }

    private static List<HomeAssistant.RegisteredDevice> devices(JSONArray values) throws JSONException {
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
            if (!id.isEmpty() && !name.isEmpty()) {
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
