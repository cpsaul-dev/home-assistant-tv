package org.homeruntime.tv;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class NfcAutomationEventTest {
    @Test public void dispatchesExactlyTheAutomationTagId() throws Exception {
        try (var fixture = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var executor = Executors.newSingleThreadExecutor()) {
            fixture.setSoTimeout(5_000);
            var received = executor.submit(() -> {
                try (var socket = fixture.accept()) {
                    socket.setSoTimeout(5_000);
                    var input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    String requestLine = input.readLine();
                    int length = 0;
                    for (String line = input.readLine(); line != null && !line.isEmpty(); line = input.readLine()) {
                        if (line.regionMatches(true, 0, "Content-Length:", 0, 15)) {
                            length = Integer.parseInt(line.substring(15).trim());
                        }
                    }
                    char[] data = new char[length];
                    int read = 0;
                    while (read < data.length) {
                        int count = input.read(data, read, data.length - read);
                        if (count < 0) throw new java.io.EOFException("Incomplete event");
                        read += count;
                    }
                    socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                    .getBytes(StandardCharsets.US_ASCII));
                    return new String[]{requestLine, new String(data)};
                }
            });
            var assistant = new HomeAssistant("http://127.0.0.1:" + fixture.getLocalPort(), "test-fixture", true);
            String automationTagId = "50a3c7c8-1fe7-4be8-8dc9-06e07d41b63d";
            assistant.scanAutomationTag(automationTagId);
            var request = received.get(5, TimeUnit.SECONDS);
            assertEquals("POST /api/events/tag_scanned HTTP/1.1", request[0]);
            var body = new JSONObject(request[1]);
            assertEquals(automationTagId, body.getString("tag_id"));
            assertTrue(body.has("device_id") && body.isNull("device_id"));
        }
    }
}
