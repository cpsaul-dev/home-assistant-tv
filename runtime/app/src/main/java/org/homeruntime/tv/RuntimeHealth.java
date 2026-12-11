package org.homeruntime.tv;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;

final class RuntimeHealth {
    private static final String ONBOARDING = "/onboarding.html";

    private RuntimeHealth() {}

    static boolean portInUse(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 500);
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    static boolean matterUpgrade(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 500);
            socket.setSoTimeout(1500);
            var ascii = java.nio.charset.StandardCharsets.US_ASCII;
            socket.getOutputStream().write(("GET /ws HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n").getBytes(ascii));
            var response = new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream(), ascii));
            String status = response.readLine();
            if (status == null || !status.startsWith("HTTP/1.1 101 ")) return false;
            for (int header = 0; header < 32; header++) {
                String line = response.readLine();
                if (line == null || line.isEmpty()) return false;
                String name = "Sec-WebSocket-Accept:";
                if (line.regionMatches(true, 0, name, 0, name.length())) {
                    return line.substring(name.length()).trim().equals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=");
                }
            }
            return false;
        } catch (IOException exception) {
            return false;
        }
    }

    static int setupStatus(int port) {
        try {
            String origin = "http://127.0.0.1:" + port;
            Response root = probe(origin + "/");
            if (root.status() != 200 && !isOnboarding(root)) return 0;
            if (probe(origin + "/api/").status() != 401) return 0;
            if (root.status() == 302 && probe(origin + ONBOARDING).status() != 200) return 0;
            return root.status();
        } catch (IOException exception) {
            return 0;
        }
    }

    private static boolean isOnboarding(Response response) {
        return response.status() == 302 && ONBOARDING.equals(response.location());
    }

    private static Response probe(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(1500);
            connection.setReadTimeout(1500);
            return new Response(connection.getResponseCode(), connection.getHeaderField("Location"));
        } finally {
            connection.disconnect();
        }
    }

    private record Response(int status, String location) {}
}
