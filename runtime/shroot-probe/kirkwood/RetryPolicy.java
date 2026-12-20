package org.casa.runtimecore;

/** Capped exponential backoff for services that must keep trying, for example after a power cut. */
final class RetryPolicy {
    static final long CORE_MAX_MS = 300_000;
    static final long MATTER_MAX_MS = 120_000;
    static final long HEALTHY_RUN_MS = 600_000;

    private RetryPolicy() {}

    /** Delay before attempt number {@code failures} (1-based): base, 2x, 4x... up to {@code max}. */
    static long delayMs(int failures, long base, long max) {
        if (failures <= 1) return Math.min(base, max);
        int shift = Math.min(failures - 1, 20);
        long delay = base << shift;
        return delay <= 0 || delay > max ? max : delay;
    }
}
