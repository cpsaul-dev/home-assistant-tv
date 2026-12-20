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

    static HomeAssistant open(SharedPreferences settings) throws Exception {
        return connect(settings).shareStates(scope(settings));
    }

    private static HomeAssistant connect(SharedPreferences settings) throws Exception {
        String address = settings.getString("url", "");
        String token = new TokenStore(settings).read();
        boolean allowHttp = settings.getBoolean("http", false);
        int clientPort = settings.getInt("oauth_client_port", 0);
        String pairingOrigin = settings.getString("oauth_client_origin", "");
        if (!pairingOrigin.isEmpty()) {
            return new HomeAssistant(address, new LocalHomeLogin(address, pairingOrigin).refreshable(token), allowHttp);
        }
        if (clientPort != 0 && address.matches("http://127\\.0\\.0\\.1:[0-9]{4,5}")) {
            int port = URI.create(address).getPort();
            return new HomeAssistant(address, new LocalHomeLogin(port).refreshable(token, clientPort), true);
        }
        return new HomeAssistant(address, token, allowHttp);
    }
}
