package org.homeruntime.tv;

final class DoorWalkWindow {
    static final long SCAN_MS = 8_000;
    private static final long REST_MS = 5_000;
    private static final long MAX_SAMPLE_AGE_MS = 12_000;

    private DoorWalkWindow() { }

    static boolean accepts(long sample, long previous, long now) {
        return sample > previous && sample <= now && now - sample <= MAX_SAMPLE_AGE_MS;
    }

    static boolean scanning(long started, long now) {
        return started > 0 && started <= now && now - started < SCAN_MS;
    }

    static boolean canStart(long started, long stopped, long now) {
        return started == 0 && (stopped == 0 || now - stopped >= REST_MS);
    }
}
