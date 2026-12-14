package org.casa.runtimecore;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Publishes interface addresses from Android without querying netlink in Core. */
final class CoreNetworkInterfaces extends ConnectivityManager.NetworkCallback implements AutoCloseable {
    private final ConnectivityManager connectivity;
    private final Path directory;
    private boolean registered;
    private boolean closed;

    CoreNetworkInterfaces(Context context, Path directory) throws IOException {
        this.directory = directory;
        Files.createDirectories(directory);
        connectivity = context.getSystemService(ConnectivityManager.class);
        var network = connectivity == null ? null : connectivity.getActiveNetwork();
        publish(network == null ? null : connectivity.getLinkProperties(network));
        if (connectivity != null) {
            try {
                connectivity.registerDefaultNetworkCallback(this);
                registered = true;
            } catch (RuntimeException error) {
                android.util.Log.w("CasaCore", "core_network_callback_unavailable");
            }
        }
    }

    @Override public synchronized void onLinkPropertiesChanged(Network network, LinkProperties links) {
        update(links);
    }

    @Override public synchronized void onLost(Network network) {
        update(null);
    }

    private void update(LinkProperties links) {
        if (closed) return;
        try {
            publish(links);
        } catch (IOException error) {
            android.util.Log.w("CasaCore", "core_network_snapshot_unavailable");
        }
    }

    private void publish(LinkProperties links) throws IOException {
        var interfaces = new JSONObject();
        if (links != null && links.getInterfaceName() != null) {
            var addresses = new JSONArray();
            for (var link : links.getLinkAddresses()) {
                addresses.put(link.getAddress().getHostAddress() + "/" + link.getPrefixLength());
            }
            try {
                interfaces.put(links.getInterfaceName(), addresses);
            } catch (JSONException error) {
                throw new IOException("Unable to serialize network interfaces", error);
            }
        }
        var pending = directory.resolve("interfaces.tmp");
        Files.write(pending, interfaces.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(pending, directory.resolve("interfaces.json"),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override public synchronized void close() {
        closed = true;
        if (registered) {
            connectivity.unregisterNetworkCallback(this);
            registered = false;
        }
    }
}
