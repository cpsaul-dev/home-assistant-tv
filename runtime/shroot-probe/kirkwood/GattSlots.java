package org.casa.runtimecore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bookkeeping for the Bluetooth connections that Home Assistant holds through Casa Server.
 *
 * Android allows about seven LE links at once, and the Streamer's own remote uses one of them,
 * so Casa keeps a few free. A device has at most one link: a new connection to the same address
 * replaces the old one, which is usually a session that Home Assistant has already abandoned.
 */
final class GattSlots<T> {
    /** Concurrent GATT links offered to Home Assistant. Keep in sync with SLOTS in ble-component/gatt.py. */
    static final int LIMIT = 4;

    static final class Claim<T> {
        final boolean granted;
        final T replaced;

        private Claim(boolean granted, T replaced) {
            this.granted = granted;
            this.replaced = replaced;
        }
    }

    private final int limit;
    private final Map<String, T> holders = new LinkedHashMap<>();
    private boolean closed;

    GattSlots(int limit) {
        if (limit < 1) throw new IllegalArgumentException("limit");
        this.limit = limit;
    }

    /** Takes a slot for the address. The caller must close any replaced holder. */
    synchronized Claim<T> claim(String address, T holder) {
        if (closed) return new Claim<>(false, null);
        String key = address.toUpperCase(java.util.Locale.ROOT);
        T previous = holders.get(key);
        if (previous == null && holders.size() >= limit) return new Claim<>(false, null);
        holders.put(key, holder);
        return new Claim<>(true, previous);
    }

    /** Frees the slot, unless a newer connection to the same device already took it. */
    synchronized void release(String address, T holder) {
        holders.remove(address.toUpperCase(java.util.Locale.ROOT), holder);
    }

    synchronized int inUse() {
        return holders.size();
    }

    /** Refuses new claims and returns every holder so the caller can close them. */
    synchronized List<T> closeAll() {
        closed = true;
        var all = new ArrayList<>(holders.values());
        holders.clear();
        return all;
    }
}
