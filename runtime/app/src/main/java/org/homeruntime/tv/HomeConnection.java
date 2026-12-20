package org.homeruntime.tv;

import android.content.SharedPreferences;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

final class HomeConnection {
    private HomeConnection() {}

    static String scope(SharedPreferences settings) {
        String address = settings.getString("url", "");
        String identity = (TvRuntime.local(address) ? settings.getString("scope_local_url", address) : address) + "\n" + settings.getString("ciphertext", "");
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Set by {@link HogarApplication}: where the encrypted access token is kept between starts. */
    static volatile AccessTokens.Vault accessVault;

    static HomeAssistant open(SharedPreferences settings) throws Exception {
        String scope = scope(settings);
        return connect(settings, scope).shareStates(scope);
    }

    private static HomeAssistant.Credential cached(String scope, AccessTokens.Source source) {
        var vault = accessVault;
        if (vault == null) vault = new AccessTokens.Vault() {
            @Override public String read() { return ""; }
            @Override public void write(String value) { }
            @Override public void clear() { }
        };
        return AccessTokens.cached(scope, vault, source);
    }

    private static HomeAssistant connect(SharedPreferences settings, String scope) throws Exception {
        String address = settings.getString("url", "");
        java.util.function.Supplier<String> route = () -> RemoteAccess.address(settings);
        String token = new TokenStore(settings).read();
        boolean allowHttp = settings.getBoolean("http", false);
        int clientPort = settings.getInt("oauth_client_port", 0);
        String pairingOrigin = settings.getString("oauth_client_origin", "");
        if (!pairingOrigin.isEmpty()) {
            var login = new LocalHomeLogin(address, pairingOrigin).routed(route);
            return new HomeAssistant(address, cached(scope, login.source(token)), allowHttp).routed(route);
        }
        if (clientPort != 0 && address.matches("http://127\\.0\\.0\\.1:[0-9]{4,5}")) {
            int port = URI.create(address).getPort();
            return new HomeAssistant(address, cached(scope, new LocalHomeLogin(port).source(token, clientPort)), true);
        }
        return new HomeAssistant(address, token, allowHttp).routed(route);
    }
}
