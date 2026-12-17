package org.homeruntime.tv;

/** Debounces the signal used to offer an action. Biometric verification is separate. */
record DoorApproach(long lastReading, int strongReadings, int weakReadings,
                    long lastStrong, boolean near, long lastNotice) {
    static final DoorApproach EMPTY = new DoorApproach(0, 0, 0, 0, false, 0);
    static final long FRESH_MS = 15_000;
    private static final long SAMPLE_GAP_MS = 8_000;
    private static final long NOTICE_INTERVAL_MS = 60_000;

    boolean fresh(long now) {
        return near && lastStrong > 0 && now >= lastStrong && now - lastStrong <= FRESH_MS;
    }

    DoorApproach sample(long now, int rssi, int threshold) {
        if (now <= lastReading) return this;
        boolean continuous = now - lastReading <= SAMPLE_GAP_MS;
        // Walking scans can miss the departure entirely. A stale visit must
        // not suppress the next approach or authorize a single new sample.
        boolean stillNear = fresh(now);
        int strong = 0;
        int weak = 0;
        long confirmed = stillNear ? lastStrong : 0;
        long notice = lastNotice;

        if (rssi >= threshold) {
            strong = continuous ? Math.min(strongReadings + 1, 2) : 1;
            if (strong == 2) {
                if (!stillNear && (notice == 0 || now - notice >= NOTICE_INTERVAL_MS)) notice = now;
                stillNear = true;
                confirmed = now;
            } else if (fresh(now)) confirmed = now;
        } else if (rssi < threshold - 8) {
            weak = continuous ? Math.min(weakReadings + 1, 2) : 1;
            if (weak == 2) {
                stillNear = false;
                confirmed = 0;
            }
        }
        return new DoorApproach(now, strong, weak, confirmed, stillNear, notice);
    }
}
