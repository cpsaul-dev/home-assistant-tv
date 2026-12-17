package org.homeruntime.tv;

/** One main-thread registration. Release through the original scanner, even on timeout. */
final class DoorScanSession<T> {
    private T current;
    private Runnable stop;

    boolean active() {
        return current != null;
    }

    boolean owns(T callback) {
        return active() && current == callback;
    }

    void bind(T callback, Runnable release) {
        close();
        current = callback;
        stop = release;
    }

    void close() {
        var release = stop;
        current = null;
        stop = null;
        if (release != null) release.run();
    }
}
