package org.homeruntime.tv;

import android.net.Uri;
import android.os.SystemClock;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

final class LocalHomeLogin {
    static final String CALLBACK = "/home-runtime-auth/callback";
    private static final String VERIFIER = "code_verifier";
    private final String origin;
    /** Where token requests go now (home or outside); null keeps {@link #origin}. */
    private volatile java.util.function.Supplier<String> router;
    private final String clientOrigin;
    private final String state = random();
    private final String verifier = random();

    LocalHomeLogin(int port) {
        this(loopbackOrigin(port), loopbackOrigin(port));
    }

    LocalHomeLogin(String origin, String clientOrigin) {
        new HomeAssistant(origin, () -> "", true);
        this.origin = origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin;
        this.clientOrigin = clientOrigin;
    }

    private static String loopbackOrigin(int port) {
        if (port < 1024 || port > 65535) throw new IllegalArgumentException("Invalid local port");
        return "http://127.0.0.1:" + port;
    }

    static boolean serverResponds(String origin) {
        HttpURLConnection connection = null;
        try {
            var uri = java.net.URI.create(origin);
            if (!HomeAssistant.serverTransportAllowed(uri, true)) return false;
            connection = (HttpURLConnection) uri.resolve("/auth/providers").toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            RemoteAccess.apply(connection);
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            if (connection.getResponseCode() != 200) return false;
            try (var stream = connection.getInputStream()) {
                var response = new ByteArrayOutputStream();
                var buffer = new byte[2048];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (response.size() + count > 16 * 1024) return false;
                    response.write(buffer, 0, count);
                }
                var payload = new org.json.JSONTokener(
                        new String(response.toByteArray(), StandardCharsets.UTF_8)).nextValue();
                var providers = payload instanceof org.json.JSONObject object
                        ? object.optJSONArray("providers")
                        : payload instanceof org.json.JSONArray array ? array : null;
                if (providers == null) return false;
                for (int i = 0; i < providers.length(); i++) {
                    var provider = providers.optJSONObject(i);
                    if (provider != null && !provider.optString("type").isBlank()
                            && !provider.optString("name").isBlank()) return true;
                }
            }
        } catch (IOException | JSONException | IllegalArgumentException ignored) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
        return false;
    }

    LocalHomeLogin routed(java.util.function.Supplier<String> route) {
        router = route;
        return this;
    }

    String origin() {
        return origin;
    }

    boolean local(Uri uri) {
        Uri client = Uri.parse(clientOrigin);
        return client.getScheme().equals(uri.getScheme()) && client.getHost().equals(uri.getHost())
                && uri.getPort() == client.getPort() && uri.getUserInfo() == null;
    }

    String authorize() {
        try {
            String challenge = encode(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            return Uri.parse(origin + "/auth/authorize").buildUpon()
                    .appendQueryParameter("client_id", clientOrigin + "/")
                    .appendQueryParameter("redirect_uri", clientOrigin + CALLBACK)
                    .appendQueryParameter("state", state)
                    .appendQueryParameter("code_challenge", challenge)
                    .appendQueryParameter("code_challenge_method", "S256")
                    .build().toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    String accept(Uri uri) {
        if (!local(uri) || !CALLBACK.equals(uri.getPath()) || uri.getFragment() != null
                || !uri.getQueryParameters("state").equals(java.util.List.of(state))) return null;
        var codes = uri.getQueryParameters("code");
        return codes.size() == 1 && !codes.get(0).isEmpty() ? codes.get(0) : null;
    }

    String exchange(String code) throws IOException {
        JSONObject result = token(new Uri.Builder().appendQueryParameter("grant_type", "authorization_code")
                .appendQueryParameter("code", code).appendQueryParameter(VERIFIER, verifier), clientOrigin);
        try {
            String refresh = result.getString("refresh_token");
            if (refresh.isEmpty()) throw new IOException("Missing refresh credential");
            return refresh;
        } catch (JSONException exception) {
            throw new IOException("Invalid token response", exception);
        }
    }

    HomeAssistant.Credential refreshable(String refreshToken, int clientPort) {
        return refreshable(refreshToken, loopbackOrigin(clientPort));
    }

    HomeAssistant.Credential refreshable(String refreshToken) {
        return refreshable(refreshToken, clientOrigin);
    }

    AccessTokens.Source source(String refreshToken, int clientPort) {
        return source(refreshToken, loopbackOrigin(clientPort));
    }

    AccessTokens.Source source(String refreshToken) {
        return source(refreshToken, clientOrigin);
    }

    private AccessTokens.Source source(String refreshToken, String issuer) {
        return () -> {
            JSONObject result = token(new Uri.Builder().appendQueryParameter("grant_type", "refresh_token")
                    .appendQueryParameter("refresh_token", refreshToken), issuer);
            try {
                return new AccessTokens.Token(result.getString("access_token"), result.getLong("expires_in"));
            } catch (JSONException exception) {
                throw new IOException("Invalid token response", exception);
            }
        };
    }

    private HomeAssistant.Credential refreshable(String refreshToken, String issuer) {
        var source = source(refreshToken, issuer);
        return new HomeAssistant.Credential() {
            private String access;
            private long expires;

            @Override public synchronized String access() throws IOException {
                if (access != null && SystemClock.elapsedRealtime() < expires) return access;
                var fresh = source.fetch();
                access = fresh.value;
                expires = SystemClock.elapsedRealtime() + Math.max(0, fresh.lifetimeSeconds - 30) * 1000;
                return access;
            }
        };
    }

    private JSONObject token(Uri.Builder fields, String issuer) throws IOException {
        byte[] body = fields.appendQueryParameter("client_id", issuer + "/")
                .build().getEncodedQuery()
                .getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = (HttpURLConnection) new URL(tokenOrigin() + "/auth/token").openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            RemoteAccess.apply(connection);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (var output = connection.getOutputStream()) {
                output.write(body);
            }
            if (connection.getResponseCode() != 200) throw new IOException("Token request rejected");
            try (var input = connection.getInputStream(); var output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > 32768) throw new IOException("Token response too large");
                    output.write(buffer, 0, count);
                }
                return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            } catch (JSONException exception) {
                throw new IOException("Invalid token response", exception);
            }
        } finally {
            connection.disconnect();
        }
    }

    private String tokenOrigin() {
        var route = router;
        String address = route == null ? null : route.get();
        if (address == null || !address.startsWith("https://")) return origin;
        return address.endsWith("/") ? address.substring(0, address.length() - 1) : address;
    }

    private static String random() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return encode(bytes);
    }

    private static String encode(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.NO_PADDING | Base64.NO_WRAP | Base64.URL_SAFE);
    }
}
