package org.casa.runtimecore;

public final class RetryPolicyTest {
    public static void main(String[] args) {
        check(RetryPolicy.delayMs(1, 2_000, RetryPolicy.CORE_MAX_MS) == 2_000);
        check(RetryPolicy.delayMs(2, 2_000, RetryPolicy.CORE_MAX_MS) == 4_000);
        check(RetryPolicy.delayMs(5, 2_000, RetryPolicy.CORE_MAX_MS) == 32_000);
        check(RetryPolicy.delayMs(9, 2_000, RetryPolicy.CORE_MAX_MS) == RetryPolicy.CORE_MAX_MS);
        // Far past any old retry limit the delay stays capped and positive: Core keeps retrying.
        check(RetryPolicy.delayMs(1_000, 2_000, RetryPolicy.CORE_MAX_MS) == RetryPolicy.CORE_MAX_MS);
        check(RetryPolicy.delayMs(3, 5_000, RetryPolicy.MATTER_MAX_MS) == 20_000);
        check(RetryPolicy.delayMs(10, 5_000, RetryPolicy.MATTER_MAX_MS) == RetryPolicy.MATTER_MAX_MS);
        System.out.println("7 retry policy checks passed");
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
