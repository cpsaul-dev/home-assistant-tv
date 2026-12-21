package org.casa.runtimecore;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** An authenticated, app-local transport for Home Assistant's remote BLE client. */
final class AndroidGattBridge implements AutoCloseable {
    private static final String TAG = "CasaBluetooth";
    private static final int MAX_FRAME = 128 * 1024;
    private static final long DEVICE_TTL_MS = 180_000;
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static final String ENDPOINT = ".casa-ble-gatt.json";

    private final Context context;
    private final BluetoothAdapter adapter;
    private final Path endpoint;
    private final ServerSocket server;
    private final String secret;
    private final Map<String, Long> seen = new HashMap<>();
    private final GattSlots<Socket> slots = new GattSlots<>(GattSlots.LIMIT);
    /** Android's stack copes badly with several connection attempts at once, so links are opened one by one. */
    private final java.util.concurrent.Semaphore opening = new java.util.concurrent.Semaphore(1, true);
    private final java.util.Set<Socket> peers = new java.util.HashSet<>();
    /**
     * Links Home Assistant let go of, kept open for a while so the next request to the same
     * device skips connecting and discovery. At most two, so with every slot busy and the
     * Streamer's remote Android stays within its seven LE links.
     */
    private final Map<String, Parked> parked = new java.util.LinkedHashMap<>();
    private final java.util.concurrent.ScheduledExecutorService expiry =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(task -> {
                var thread = new Thread(task, "casa-gatt-linger");
                thread.setDaemon(true);
                return thread;
            });
    private static final long LINGER_MS = 120_000;
    private static final int MAX_PARKED = 2;
    private boolean closed;

    private static final class Parked {
        private final Session session;

        Parked(Session session) {
            this.session = session;
        }

        Session session() {
            return session;
        }
    }

    AndroidGattBridge(Context context, BluetoothAdapter adapter, Path endpoint) throws IOException, JSONException {
        this.context = context;
        this.adapter = adapter;
        this.endpoint = endpoint;
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        secret = Base64.encodeToString(key, Base64.NO_WRAP);
        server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
        try {
            var descriptor = new JSONObject().put("port", server.getLocalPort()).put("key", secret);
            var pending = Files.createTempFile(endpoint.getParent(), ".casa-gatt-", ".tmp");
            try {
                Files.write(pending, descriptor.toString().getBytes(StandardCharsets.UTF_8));
                Files.move(pending, endpoint, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
            new Thread(this::serve, "casa-gatt-bridge").start();
        } catch (IOException | JSONException | RuntimeException error) {
            server.close();
            throw error;
        }
    }

    synchronized void saw(String address) {
        if (closed) return;
        long now = SystemClock.elapsedRealtime();
        seen.values().removeIf(seenAt -> now - seenAt > DEVICE_TTL_MS);
        if (seen.size() < 256 || seen.containsKey(address)) seen.put(address, now);
    }

    private synchronized boolean recentlySeen(String address) {
        return !closed && seen.containsKey(address)
                && SystemClock.elapsedRealtime() - seen.get(address) <= DEVICE_TTL_MS;
    }

    private void serve() {
        while (!server.isClosed()) {
            Socket peer;
            try {
                peer = server.accept();
            } catch (IOException error) {
                if (!server.isClosed()) {
                    Log.d(TAG, "gatt_accept_failed=" + error.getClass().getSimpleName());
                    SystemClock.sleep(200);
                }
                continue;
            }
            synchronized (this) {
                // Room for every slot plus a couple of handshakes; anything beyond that is refused at once.
                if (closed || peers.size() >= GattSlots.LIMIT + 2) {
                    try { peer.close(); } catch (IOException ignored) { }
                    continue;
                }
                peers.add(peer);
            }
            new Thread(() -> session(peer), "casa-gatt-session").start();
        }
    }

    private void session(Socket peer) {
        try (peer) {
            handle(peer);
        } catch (IOException | JSONException | RuntimeException error) {
            if (!server.isClosed() && !(error instanceof java.io.EOFException)) {
                Log.d(TAG, "gatt_session_ended=" + error.getClass().getSimpleName());
            }
        } finally {
            synchronized (this) {
                peers.remove(peer);
            }
        }
    }

    private void handle(Socket peer) throws IOException, JSONException {
        peer.setSoTimeout(2000);
        var input = new DataInputStream(peer.getInputStream());
        var output = new DataOutputStream(peer.getOutputStream());
        var auth = read(input);
        if (!MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                auth.optString("key").getBytes(StandardCharsets.UTF_8))) return;
        String address = auth.optString("address");
        if (!BluetoothAdapter.checkBluetoothAddress(address) || !recentlySeen(address)) {
            send(output, new JSONObject().put("error", "device_not_recently_seen"));
            return;
        }
        var claim = slots.claim(address, peer);
        if (!claim.granted) {
            Log.i(TAG, "gatt_slots_full=" + GattSlots.LIMIT);
            send(output, new JSONObject().put("error", "bridge_busy"));
            return;
        }
        if (claim.replaced != null) {
            // Home Assistant opened a new link to the same device, so the old one is stale.
            Log.i(TAG, "gatt_session_replaced");
            try { claim.replaced.close(); } catch (IOException ignored) { }
        }
        peer.setSoTimeout(25_000);
        long opened = SystemClock.elapsedRealtime();
        Session connection = unpark(address);
        boolean reusable = false;
        try {
            JSONArray services;
            if (connection != null) {
                services = connection.services;
                Log.i(TAG, "gatt_link_reused");
            } else {
                connection = new Session();
                makeRoom();
                services = openOneAtATime(connection, address);
            }
            send(output, new JSONObject().put("value", services));
            while (true) {
                var request = read(input);
                String operation = request.getString("operation");
                if ("close".equals(operation)) {
                    send(output, new JSONObject().put("value", JSONObject.NULL));
                    reusable = true;
                    return;
                }
                send(output, new JSONObject().put("value", connection.perform(operation, request)));
            }
        } catch (java.io.EOFException finished) {
            // Home Assistant closed its side after a normal session.
            reusable = true;
        } catch (IOException | JSONException | SecurityException error) {
            if (!peer.isClosed()) send(output, new JSONObject().put("error", "gatt_operation_failed"));
        } finally {
            slots.release(address, peer);
            if (connection != null) {
                if (reusable) {
                    // A connected device stops advertising; count the session as a sighting.
                    saw(address);
                    park(address, connection);
                }
                else connection.close();
            }
            Log.i(TAG, "gatt_session_ms=" + (SystemClock.elapsedRealtime() - opened));
        }
    }

    /** Returns a still-connected link kept for this device, or null. */
    private Session unpark(String address) {
        Parked kept;
        synchronized (this) {
            kept = parked.remove(address.toUpperCase(java.util.Locale.ROOT));
        }
        if (kept == null) return null;
        if (kept.session().reusable()) return kept.session();
        kept.session().close();
        return null;
    }

    private void park(String address, Session session) {
        if (!session.reusable()) {
            session.close();
            return;
        }
        session.forgetNotifications();
        String key = address.toUpperCase(java.util.Locale.ROOT);
        var entry = new Parked(session);
        var evicted = new java.util.ArrayList<Session>();
        synchronized (this) {
            if (closed) {
                evicted.add(session);
            } else {
                var previous = parked.put(key, entry);
                if (previous != null) evicted.add(previous.session());
                var oldest = parked.entrySet().iterator();
                while (parked.size() > MAX_PARKED && oldest.hasNext()) {
                    evicted.add(oldest.next().getValue().session());
                    oldest.remove();
                }
            }
        }
        evicted.forEach(Session::close);
        if (evicted.contains(session)) return;
        try {
            expiry.schedule(() -> {
                boolean expired;
                synchronized (this) {
                    expired = parked.remove(key, entry);
                }
                if (expired) session.close();
            }, LINGER_MS, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.RejectedExecutionException shuttingDown) {
            synchronized (this) {
                parked.remove(key, entry);
            }
            session.close();
        }
    }

    /** Before a new link, drops the oldest kept one if Android would otherwise run out of links. */
    private void makeRoom() {
        Session oldest = null;
        synchronized (this) {
            if (!parked.isEmpty() && slots.inUse() + parked.size() > GattSlots.LIMIT) {
                var first = parked.entrySet().iterator();
                oldest = first.next().getValue().session();
                first.remove();
            }
        }
        if (oldest != null) oldest.close();
    }

    private JSONArray openOneAtATime(Session connection, String address) throws IOException, JSONException {
        try {
            if (!opening.tryAcquire(20, TimeUnit.SECONDS)) throw new IOException("Bluetooth busy opening another link");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("GATT interrupted", error);
        }
        try {
            return connection.open(adapter.getRemoteDevice(address));
        } finally {
            opening.release();
        }
    }

    private static JSONObject read(DataInputStream input) throws IOException, JSONException {
        int length = input.readInt();
        if (length <= 0 || length > MAX_FRAME) throw new IOException("Invalid GATT request size");
        byte[] bytes = new byte[length];
        input.readFully(bytes);
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private static void send(DataOutputStream output, JSONObject value) throws IOException {
        byte[] bytes = value.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_FRAME) throw new IOException("GATT response too large");
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    @Override public synchronized void close() {
        closed = true;
        parked.values().forEach(kept -> kept.session().close());
        parked.clear();
        expiry.shutdownNow();
        try { server.close(); } catch (IOException ignored) { }
        slots.closeAll();
        for (var peer : peers) {
            try { peer.close(); } catch (IOException ignored) { }
        }
        try {
            if (Files.isRegularFile(endpoint) && new JSONObject(new String(Files.readAllBytes(endpoint), StandardCharsets.UTF_8))
                    .optString("key").equals(secret)) Files.deleteIfExists(endpoint);
        } catch (IOException | JSONException ignored) { }
    }

    private final class Session extends BluetoothGattCallback implements AutoCloseable {
        private final Map<Integer, BluetoothGattCharacteristic> characteristics = new java.util.concurrent.ConcurrentHashMap<>();
        private final Map<Integer, BluetoothGattDescriptor> descriptors = new HashMap<>();
        private final ArrayDeque<JSONObject> notifications = new ArrayDeque<>();
        private volatile CompletableFuture<byte[]> reply = new CompletableFuture<>();
        private volatile boolean connected;
        private BluetoothGatt link;
        private JSONArray services;

        JSONArray open(BluetoothDevice device) throws IOException, JSONException {
            long started = SystemClock.elapsedRealtime();
            link = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE);
            if (link == null) throw new IOException("Bluetooth connection unavailable");
            await();
            long linked = SystemClock.elapsedRealtime();
            // A short connection interval makes discovery and each request several times faster;
            // links are brief (connect, read, disconnect), so the extra radio use does not last.
            link.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
            begin(link::discoverServices);
            Log.i(TAG, "gatt_open_ms connect=" + (linked - started)
                    + " discover=" + (SystemClock.elapsedRealtime() - linked));
            var result = new JSONArray();
            int handle = 0;
            for (var service : link.getServices()) {
                int serviceHandle = ++handle;
                var chars = new JSONArray();
                for (var characteristic : service.getCharacteristics()) {
                    int charHandle = ++handle;
                    characteristics.put(charHandle, characteristic);
                    var descs = new JSONArray();
                    for (var descriptor : characteristic.getDescriptors()) {
                        int descHandle = ++handle;
                        descriptors.put(descHandle, descriptor);
                        descs.put(new JSONObject().put("id", descHandle).put("uuid", descriptor.getUuid()));
                    }
                    chars.put(new JSONObject().put("id", charHandle).put("uuid", characteristic.getUuid())
                            .put("properties", characteristic.getProperties()).put("descriptors", descs));
                }
                result.put(new JSONObject().put("id", serviceHandle).put("uuid", service.getUuid())
                        .put("characteristics", chars));
            }
            services = result;
            return result;
        }

        Object perform(String operation, JSONObject request) throws IOException, JSONException {
            if (!connected) throw new IOException("Bluetooth disconnected");
            if ("events".equals(operation)) {
                synchronized (notifications) {
                    var result = new JSONArray(notifications);
                    notifications.clear();
                    return result;
                }
            }
            int id = request.getInt("id");
            if ("read_descriptor".equals(operation) || "write_descriptor".equals(operation)) {
                var descriptor = descriptors.get(id);
                if (descriptor == null) throw new IOException("Unknown descriptor");
                if ("read_descriptor".equals(operation)) return encode(begin(() -> link.readDescriptor(descriptor)));
                byte[] data = decode(request);
                begin(() -> link.writeDescriptor(descriptor, data) == BluetoothStatusCodes.SUCCESS);
                return JSONObject.NULL;
            }
            var item = characteristics.get(id);
            if (item == null) throw new IOException("Unknown characteristic");
            switch (operation) {
                case "read":
                    return encode(begin(() -> link.readCharacteristic(item)));
                case "write":
                    byte[] data = decode(request);
                    int type = request.getBoolean("response") ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                            : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
                    begin(() -> link.writeCharacteristic(item, data, type) == BluetoothStatusCodes.SUCCESS);
                    return JSONObject.NULL;
                case "notify":
                    boolean enabled = request.getBoolean("enabled");
                    var descriptor = item.getDescriptor(CCCD);
                    if (descriptor == null || !link.setCharacteristicNotification(item, enabled)) {
                        throw new IOException("Notifications unavailable");
                    }
                    byte[] setting = !enabled ? BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                            : (item.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                            ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
                    begin(() -> link.writeDescriptor(descriptor, setting) == BluetoothStatusCodes.SUCCESS);
                    return JSONObject.NULL;
                default:
                    throw new IOException("Unknown GATT operation");
            }
        }

        boolean reusable() {
            return connected && link != null && services != null;
        }

        void forgetNotifications() {
            synchronized (notifications) {
                notifications.clear();
            }
        }

        private byte[] begin(java.util.function.BooleanSupplier operation) throws IOException {
            reply = new CompletableFuture<>();
            if (!operation.getAsBoolean()) throw new IOException("GATT operation not started");
            return await();
        }

        private byte[] await() throws IOException {
            try {
                return reply.get(10, TimeUnit.SECONDS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IOException("GATT interrupted", error);
            } catch (ExecutionException | TimeoutException error) {
                throw new IOException("GATT did not complete", error);
            }
        }

        private void report(int status, byte[] value) {
            if (status == BluetoothGatt.GATT_SUCCESS) reply.complete(value);
            else reply.completeExceptionally(new IOException("Android GATT status " + status));
        }

        @Override public void onConnectionStateChange(BluetoothGatt source, int status, int state) {
            connected = status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED;
            if (connected) reply.complete(null);
            else if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                reply.completeExceptionally(new IOException("GATT disconnected"));
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt source, int status) {
            report(status, null);
        }

        @Override public void onCharacteristicRead(BluetoothGatt source, BluetoothGattCharacteristic item,
                                                    byte[] data, int status) {
            report(status, data);
        }

        @Override public void onCharacteristicWrite(BluetoothGatt source, BluetoothGattCharacteristic item, int status) {
            report(status, null);
        }

        @Override public void onDescriptorRead(BluetoothGatt source, BluetoothGattDescriptor item, int status, byte[] data) {
            report(status, data);
        }

        @Override public void onDescriptorWrite(BluetoothGatt source, BluetoothGattDescriptor item, int status) {
            report(status, null);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt source, BluetoothGattCharacteristic item, byte[] value) {
            for (var entry : characteristics.entrySet()) {
                if (entry.getValue().getInstanceId() != item.getInstanceId()
                        || !entry.getValue().getUuid().equals(item.getUuid())) continue;
                try {
                    var event = new JSONObject().put("id", entry.getKey()).put("data", encode(value));
                    synchronized (notifications) {
                        if (notifications.size() == 64) notifications.removeFirst();
                        notifications.addLast(event);
                    }
                } catch (JSONException ignored) { }
                return;
            }
        }

        @Override public synchronized void close() {
            connected = false;
            var open = link;
            link = null;
            if (open != null) {
                try { open.disconnect(); }
                finally { open.close(); }
            }
        }
    }

    private static byte[] decode(JSONObject request) throws IOException, JSONException {
        byte[] data = Base64.decode(request.getString("data"), Base64.DEFAULT);
        if (data.length > 512) throw new IOException("GATT value too large");
        return data;
    }

    private static String encode(byte[] value) {
        return Base64.encodeToString(value, Base64.NO_WRAP);
    }
}
