package org.casa.runtimecore;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Every long-lived child (Core, Matter, ntfy, tunnel) of this app process. A new start waits for
 * the previous children to exit, so two servers never write the same configuration or fabric.
 */
final class ChildProcesses {
    private static final List<Process> LIVE = new ArrayList<>();

    private ChildProcesses() {}

    static Process track(Process process) {
        synchronized (LIVE) {
            LIVE.removeIf(child -> !child.isAlive());
            LIVE.add(process);
        }
        return process;
    }

    static boolean anyAlive() {
        synchronized (LIVE) {
            LIVE.removeIf(child -> !child.isAlive());
            return !LIVE.isEmpty();
        }
    }

    /** Asks every child to stop, waits up to {@code graceMs}, then kills what is left. */
    static boolean stopAll(long graceMs) throws InterruptedException {
        List<Process> children;
        synchronized (LIVE) {
            children = new ArrayList<>(LIVE);
        }
        for (var child : children) if (child.isAlive()) child.destroy();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(graceMs);
        for (var child : children) {
            long left = deadline - System.nanoTime();
            if (left > 0) child.waitFor(left, TimeUnit.NANOSECONDS);
        }
        boolean clean = true;
        for (var child : children) {
            if (child.isAlive()) {
                clean = false;
                child.destroyForcibly();
                child.waitFor(5, TimeUnit.SECONDS);
            }
        }
        return clean && !anyAlive();
    }
}
