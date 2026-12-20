package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/** Drives {@link HomeSocket#watchEntities} against a minimal Home Assistant WebSocket fake. */
public final class LiveSocketTest {
    private ServerSocket server;
    private final List<String> received = new CopyOnWriteArrayList<>();
    private final LinkedBlockingQueue<String> outgoing = new LinkedBlockingQueue<>();
    private final AtomicInteger httpRequests = new AtomicInteger();

    @After public void tearDown() throws IOException {
        if (server != null) server.close();
    }

    private String start() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        var thread = new Thread(() -> {
            try (Socket client = server.accept()) {
                var input = new DataInputStream(client.getInputStream());
                var output = client.getOutputStream();
                String key = null;
                String request = line(input);
                if (!request.startsWith("GET /api/websocket ")) httpRequests.incrementAndGet();
                for (String line = line(input); !line.isEmpty(); line = line(input)) {
                    if (line.toLowerCase().startsWith("sec-websocket-key:")) key = line.substring(18).trim();
                }
                String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(
                        (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
                output.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                send(output, "{\"type\":\"auth_required\"}");
                received.add(frame(input));
                send(output, "{\"type\":\"auth_ok\"}");
                for (int i = 0; i < 4; i++) received.add(frame(input));
                send(output, "{\"id\":1,\"type\":\"result\",\"success\":true,\"result\":null}");
                while (true) {
                    String next = outgoing.poll(5, TimeUnit.SECONDS);
                    if (next == null || next.equals("close")) return;
                    send(output, next);
                }
            } catch (Exception closed) {
                // The test ended the connection.
            }
        });
        thread.setDaemon(true);
        thread.start();
        return "http://127.0.0.1:" + server.getLocalPort();
    }

    private static String line(InputStream input) throws IOException {
        var text = new StringBuilder();
        for (int c = input.read(); c != -1 && c != '\n'; c = input.read()) if (c != '\r') text.append((char) c);
        return text.toString();
    }

    private static void send(OutputStream output, String text) throws IOException {
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        output.write(0x81);
        if (payload.length < 126) output.write(payload.length);
        else {
            output.write(126);
            output.write(payload.length >> 8);
            output.write(payload.length & 0xff);
        }
        output.write(payload);
        output.flush();
    }

    private static String frame(DataInputStream input) throws IOException {
        input.readUnsignedByte();
        int length = input.readUnsignedByte() & 0x7f;
        if (length == 126) length = input.readUnsignedShort();
        else if (length == 127) length = (int) input.readLong();
        byte[] mask = new byte[4];
        input.readFully(mask);
        byte[] payload = new byte[length];
        input.readFully(payload);
        for (int i = 0; i < length; i++) payload[i] ^= mask[i % 4];
        return new String(payload, StandardCharsets.UTF_8);
    }

    @Test public void liveListReplacesDownloadsAndFollowsChanges() throws Exception {
        String address = start();
        var client = new HomeAssistant(address, "fixture", true).shareStates("live-socket-test");
        var ready = new CountDownLatch(1);
        var changed = new LinkedBlockingQueue<Set<String>>();
        var registry = new CountDownLatch(1);
        var disconnected = new CountDownLatch(1);
        var socket = client.watchLive(() -> true, new HomeSocket.LiveListener() {
            @Override public void ready() { ready.countDown(); }
            @Override public void changed(Set<String> entities) { changed.add(entities); }
            @Override public void registryChanged() { registry.countDown(); }
            @Override public void disconnected() { disconnected.countDown(); }
        });
        outgoing.add("{\"id\":1,\"type\":\"event\",\"event\":{\"a\":{\"light.desk\":{\"s\":\"on\",\"a\":{}}}}}");
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        assertTrue(client.live());
        // No HTTP server answers /api/states here: this only works because the live list is used.
        assertEquals("on", client.states(0).getJSONObject(0).getString("state"));

        outgoing.add("{\"id\":1,\"type\":\"event\",\"event\":{\"c\":{\"light.desk\":{\"+\":{\"s\":\"off\"}}}}}");
        assertEquals(Set.of("light.desk"), changed.poll(5, TimeUnit.SECONDS));
        assertEquals("off", client.states(0).getJSONObject(0).getString("state"));

        outgoing.add("{\"id\":2,\"type\":\"event\",\"event\":{\"event_type\":\"entity_registry_updated\"}}");
        assertTrue(registry.await(5, TimeUnit.SECONDS));

        assertEquals("fixture", new JSONObject(received.get(0)).getString("access_token"));
        assertEquals("subscribe_entities", new JSONObject(received.get(1)).getString("type"));
        var events = new ArrayList<String>();
        for (int i = 2; i < 5; i++) events.add(new JSONObject(received.get(i)).getString("event_type"));
        assertEquals(List.of(HomeSocket.REGISTRY_EVENTS), events);

        socket.cancel();
        assertTrue(disconnected.await(5, TimeUnit.SECONDS));
        assertFalse(client.live());
        assertEquals(0, httpRequests.get());
    }

    @Test public void pauseDuringTokenRefreshDoesNotOpenLiveSocket() throws Exception {
        var visible = new AtomicBoolean(true);
        var client = new HomeAssistant("https://example.invalid", () -> {
            visible.set(false);
            return "fixture";
        }, false);
        assertNull(client.watchLive(visible::get, new HomeSocket.LiveListener() {
            @Override public void ready() { fail(); }
            @Override public void changed(Set<String> entities) { fail(); }
            @Override public void registryChanged() { fail(); }
            @Override public void disconnected() { fail(); }
        }));
    }
}
