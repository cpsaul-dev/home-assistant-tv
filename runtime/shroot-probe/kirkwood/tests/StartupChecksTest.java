package org.casa.runtimecore;

import java.io.IOException;

public final class StartupChecksTest {
    public static void main(String[] args) throws Exception {
        int[] calls = {0}, retries = {0};
        long[] time = {0};
        boolean ready = StartupChecks.run(true, () -> false, () -> {
            if (++calls[0] == 1) throw new IOException();
            return calls[0] == 3;
        }, n -> retries[0] = n, ms -> time[0] += ms);
        if (!ready || retries[0] != 2 || time[0] != 15000) throw new AssertionError();

        calls[0] = 0;
        if (StartupChecks.run(true, () -> false, () -> ++calls[0] > 4, n -> {}, ms -> {})
                || calls[0] != 4) throw new AssertionError();
        if (StartupChecks.run(false, () -> false, () -> false, n -> { throw new AssertionError(); }, ms -> {}))
            throw new AssertionError();
        boolean[] stopped = {false};
        if (StartupChecks.run(true, () -> stopped[0], () -> false, n -> {}, ms -> stopped[0] = true))
            throw new AssertionError();
        try {
            StartupChecks.run(true, () -> false, () -> { throw new SecurityException(); },
                    n -> { throw new AssertionError(); }, ms -> {});
            throw new AssertionError();
        } catch (SecurityException expected) { }
        System.out.println("5 startup checks passed");
    }
}
