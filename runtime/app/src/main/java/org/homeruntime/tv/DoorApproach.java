package org.homeruntime.tv;

/** Debounces the signal used to offer an action. It never authorizes an unlock. */
record DoorApproach(long lastReading, int strongReadings, boolean near, long lastNotice) {
    static final DoorApproach EMPTY = new DoorApproach(0, 0, false, 0);
    private static final long SAMPLE_GAP_MS = 8_000;
    private static final long LONG_ABSENCE_MS = 120_000;
    private static final long NOTICE_INTERVAL_MS = 60_000;

    DoorApproach sample(long now, int rssi, int threshold) {
        if (now <= lastReading) return this;
        boolean stillNear = near && now - lastReading < LONG_ABSENCE_MS;
        long notice = lastNotice;
        int strong = 0;
        if (rssi >= threshold) {
            strong = now - lastReading <= SAMPLE_GAP_MS ? Math.min(strongReadings + 1, 2) : 1;
            if (strong == 2 && !stillNear && (notice == 0 || now - notice >= NOTICE_INTERVAL_MS)) {
                stillNear = true;
                notice = now;
            }
        } else if (rssi < threshold - 8) {
            stillNear = false;
        }
        return new DoorApproach(now, strong, stillNear, notice);
    }
}
