package org.homeruntime.tv;

/** Last scan only, in memory. No identifiers, location, RSSI or wall-clock timestamps. */
final class DoorTiming {
    private static long step, scan, first, posted;
    private DoorTiming() {}

    static void start(long sample, long now) {
        step = sample;
        scan = now;
        first = posted = 0;
    }

    static void reading(long time) {
        if (first == 0 && time >= scan) first = time;
    }

    static void posted(long now) {
        posted = now;
    }

    static String summary(android.content.Context context) {
        if (step == 0) return "";
        return context.getString(R.string.door_timing, scan - step,
                first == 0 ? "—" : Long.toString(first - scan),
                posted == 0 || first == 0 ? "—" : Long.toString(posted - first));
    }
}
