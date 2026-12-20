package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public final class SharedStatesTest {
    private ServerSocket server;
    private final AtomicInteger fullDownloads = new AtomicInteger();
    private final AtomicLong now = new AtomicLong(10_000);
    private String address;

    @Before public void setUp() throws Exception {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        var accept = new Thread(() -> {
            while (!server.isClosed()) {
                try (var client = server.accept()) {
                    var input = new java.io.BufferedReader(new java.io.InputStreamReader(
                            client.getInputStream(), StandardCharsets.US_ASCII));
                    String request = input.readLine();
                    for (String line = input.readLine(); line != null && !line.isEmpty(); line = input.readLine()) { }
                    if (request != null && request.startsWith("GET /api/states ")) fullDownloads.incrementAndGet();
                    byte[] body = "[{\"entity_id\":\"light.a\",\"state\":\"on\",\"attributes\":{}}]"
                            .getBytes(StandardCharsets.UTF_8);
                    var output = client.getOutputStream();
                    output.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\n"
                            + "Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    output.write(body);
                    output.flush();
                } catch (java.io.IOException closed) {
                    return;
                }
            }
        });
        accept.setDaemon(true);
        accept.start();
        address = "http://127.0.0.1:" + server.getLocalPort();
        HomeAssistant.statesClock = now::get;
        HomeAssistant.forgetSharedStates();
    }

    @After public void tearDown() throws Exception {
        server.close();
        HomeAssistant.forgetSharedStates();
    }

    private HomeAssistant open(String scope) {
        return new HomeAssistant(address, "token", true).shareStates(scope);
    }

    @Test public void connectionsToTheSameHomeShareOneDownload() throws Exception {
        open("home").states(0);
        open("home").states(10_000);
        open("home").states(60_000);
        assertEquals(1, fullDownloads.get());
    }

    @Test public void oldCopiesAreDownloadedAgain() throws Exception {
        var home = open("home");
        home.states(10_000);
        now.addAndGet(10_001);
        home.states(10_000);
        assertEquals(2, fullDownloads.get());
    }

    @Test public void zeroAgeAlwaysReadsFresh() throws Exception {
        var home = open("home");
        home.states(0);
        home.states(0);
        assertEquals(2, fullDownloads.get());
    }

    @Test public void anotherHomeNeverReusesTheList() throws Exception {
        open("home-a").states(60_000);
        open("home-b").states(60_000);
        open("home-a").states(60_000);
        assertEquals(3, fullDownloads.get());
    }
}
