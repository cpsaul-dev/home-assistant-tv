package org.casa.runtimecore;

/**
 * Capped exponential backoff with a limited number of consecutive attempts. The limits cover a
 * router that comes back several minutes after a power cut, then give up instead of retrying forever.
 */
final class RetryPolicy {
    static final long CORE_MAX_MS = 300_000;
    static final long MATTER_MAX_MS = 120_000;
    static final long TUNNEL_MAX_MS = 120_000;
    static final long SERVICE_MAX_MS = 600_000;
    static final long HEALTHY_RUN_MS = 600_000;
    /** Consecutive failures before Core, Matter or the tunnel stop retrying (about 13 to 20 minutes). */
    static final int MAX_FAILURES = 10;
    /** Full server start attempts after a startup failure (about 15 minutes in total). */
    static final int MAX_SERVICE_ATTEMPTS = 3;

    private RetryPolicy() {}

    /** Delay before attempt number {@code failures} (1-based): base, 2x, 4x... up to {@code max}. */
    static long delayMs(int failures, long base, long max) {
        if (failures <= 1) return Math.min(base, max);
        int shift = Math.min(failures - 1, 20);
        long delay = base << shift;
        return delay <= 0 || delay > max ? max : delay;
    }

    /** Whether another attempt is allowed after {@code failures} consecutive failures. */
    static boolean mayRetry(int failures, int limit) {
        return failures < limit;
    }

    /** Failure count after a run: a long healthy run starts the count again. */
    static int afterRun(int failures, long ranForMs) {
        return ranForMs >= HEALTHY_RUN_MS ? 1 : failures + 1;
    }
}
