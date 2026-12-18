package org.homeruntime.tv;

final class DoorWalkWindow {
    static final long SCAN_MS = 8_000;
    static final long EXTENSION_MS = 6_000;
    private static final long REST_MS = 5_000;
    private static final long MIN_SCAN_MS = 4_000;
    private static final long MAX_SAMPLE_AGE_MS = 12_000;

    private DoorWalkWindow() { }

    static boolean insideZone(long age, float distance, float accuracy, float radius) {
        return age >= 0 && age <= 15_000 && distance >= 0 && accuracy > 0
                && Float.isFinite(radius) && distance + 2 * accuracy <= radius;
    }

    static boolean accepts(long sample, long previous, long now) {
        return sample > previous && sample <= now && now - sample <= MAX_SAMPLE_AGE_MS;
    }

    static boolean scanning(long started, long now) {
        return started > 0 && started <= now && now - started < SCAN_MS;
    }

    static long stopDelay(long started, long now) {
        return scanning(started, now) ? Math.max(0, MIN_SCAN_MS - (now - started)) : 0;
    }

    static boolean approaching(int previous, int current, int threshold) {
        return current >= threshold - 8 || (previous < 0 && current >= previous + 4);
    }

    static boolean recent(long sample, long now, long limit) {
        return sample > 0 && now >= sample && now - sample <= limit;
    }

    static boolean extend(long started, long now, long step, long approach) {
        return started > 0 && now >= started + SCAN_MS && now < started + SCAN_MS + EXTENSION_MS
                && recent(step, now, 5_500) && approach >= started && recent(approach, now, 4_000);
    }

    static boolean canStart(long started, long stopped, long now) {
        return started == 0 && (stopped == 0 || now - stopped >= REST_MS);
    }
}
