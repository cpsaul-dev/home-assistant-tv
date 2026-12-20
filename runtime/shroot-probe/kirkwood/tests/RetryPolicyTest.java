package org.casa.runtimecore;

public final class RetryPolicyTest {
    public static void main(String[] args) {
        check(RetryPolicy.delayMs(1, 2_000, RetryPolicy.CORE_MAX_MS) == 2_000);
        check(RetryPolicy.delayMs(2, 2_000, RetryPolicy.CORE_MAX_MS) == 4_000);
        check(RetryPolicy.delayMs(5, 2_000, RetryPolicy.CORE_MAX_MS) == 32_000);
        check(RetryPolicy.delayMs(9, 2_000, RetryPolicy.CORE_MAX_MS) == RetryPolicy.CORE_MAX_MS);
        check(RetryPolicy.delayMs(1_000, 2_000, RetryPolicy.CORE_MAX_MS) == RetryPolicy.CORE_MAX_MS);
        check(RetryPolicy.delayMs(3, 5_000, RetryPolicy.MATTER_MAX_MS) == 20_000);
        check(RetryPolicy.delayMs(10, 5_000, RetryPolicy.MATTER_MAX_MS) == RetryPolicy.MATTER_MAX_MS);

        // Retries stop after a limited number of consecutive failures.
        check(RetryPolicy.mayRetry(RetryPolicy.MAX_FAILURES - 1, RetryPolicy.MAX_FAILURES));
        check(!RetryPolicy.mayRetry(RetryPolicy.MAX_FAILURES, RetryPolicy.MAX_FAILURES));
        int failures = 0;
        long waited = 0;
        while (true) {
            failures = RetryPolicy.afterRun(failures, 1_000);
            if (!RetryPolicy.mayRetry(failures, RetryPolicy.MAX_FAILURES)) break;
            waited += RetryPolicy.delayMs(failures, 2_000, RetryPolicy.CORE_MAX_MS);
        }
        // Long enough for a router that is back a few minutes after a power cut, and then it stops.
        check(failures == RetryPolicy.MAX_FAILURES);
        check(waited >= 10 * 60_000 && waited <= 30 * 60_000);

        // A long healthy run starts the count again.
        check(RetryPolicy.afterRun(7, RetryPolicy.HEALTHY_RUN_MS) == 1);
        check(RetryPolicy.afterRun(7, 1_000) == 8);
        System.out.println("13 retry policy checks passed");
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
