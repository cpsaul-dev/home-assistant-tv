package org.homeruntime.tv;

import android.net.Uri;
import android.os.SystemClock;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

final class LanHomePairing implements AutoCloseable {
    private static final long TIMEOUT_MS = 180_000;
    private final ServerSocket listener;
    private final long deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS;
    final String clientOrigin;
    final LocalHomeLogin login;

    LanHomePairing(String server, InetAddress address) throws IOException {
        String host = address.getHostAddress();
        if (!HomeAssistant.privateIpv4(host) || address.isLoopbackAddress()) {
            throw new IOException("No private IPv4 address for pairing");
        }
        listener = new ServerSocket();
        try {
            listener.bind(new InetSocketAddress(address, 0), 4);
            listener.setSoTimeout(1000);
        } catch (IOException exception) {
            listener.close();
            throw exception;
        }
        clientOrigin = "http://" + host + ":" + listener.getLocalPort();
        login = new LocalHomeLogin(server, clientOrigin);
    }

    String awaitCode(String receivedMessage) throws IOException {
        while (SystemClock.elapsedRealtime() < deadline) {
            try (Socket client = listener.accept()) {
                client.setSoTimeout(1000);
                String code = callback(client);
                byte[] body = (code == null ? "Invalid request" : receivedMessage).getBytes(StandardCharsets.UTF_8);
                String response = (code == null ? "HTTP/1.1 400 Bad Request" : "HTTP/1.1 200 OK")
                        + "\r\nContent-Type: text/plain; charset=UTF-8\r\nCache-Control: no-store"
                        + "\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: "
                        + body.length + "\r\n\r\n";
                client.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                client.getOutputStream().write(body);
                if (code != null) return code;
            } catch (java.net.SocketTimeoutException ignored) {
                // Recheck the overall pairing deadline.
            } catch (java.net.SocketException exception) {
                if (listener.isClosed()) throw exception;
                // A disconnected browser can retry until the pairing deadline.
            }
        }
        throw new IOException("Pairing expired");
    }

    private String callback(Socket client) throws IOException {
        var input = new java.io.BufferedInputStream(client.getInputStream());
        var line = new java.io.ByteArrayOutputStream();
        int next;
        while ((next = input.read()) != -1 && next != '\n' && line.size() < 4096) {
            line.write(next);
            if (SystemClock.elapsedRealtime() >= deadline) return null;
        }
        if (next != '\n') return null;
        String[] parts = line.toString("US-ASCII").trim().split(" ");
        if (parts.length != 3 || !"GET".equals(parts[0]) || !parts[1].startsWith(LocalHomeLogin.CALLBACK + "?")
                || !parts[2].startsWith("HTTP/1.")) return null;
        int headerBytes = 0;
        int lineBytes = 0;
        while ((next = input.read()) != -1 && headerBytes++ < 8192) {
            if (SystemClock.elapsedRealtime() >= deadline) return null;
            if (next == '\n') {
                if (lineBytes == 0) return login.accept(Uri.parse(clientOrigin + parts[1]));
                lineBytes = 0;
            } else if (next != '\r') {
                lineBytes++;
            }
        }
        return null;
    }

    @Override public void close() throws IOException {
        listener.close();
    }
}
