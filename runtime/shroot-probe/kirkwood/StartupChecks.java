package org.casa.runtimecore;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Only for idempotent probes before any long-lived child has started. */
final class StartupChecks {
    interface Probe {
        boolean run() throws IOException, InterruptedException;
    }
    interface Delay {
        void sleep(long millis) throws InterruptedException;
    }

    static boolean run(boolean continuous, BooleanSupplier stopping, Probe probe,
                       IntConsumer retry, Delay delay) throws InterruptedException, IOException {
        for (int attempt = 0; !stopping.getAsBoolean(); attempt++) {
            try {
                if (probe.run()) return !stopping.getAsBoolean();
            } catch (IOException transientFailure) {
                if (!continuous || attempt >= 3) throw transientFailure;
            }
            if (!continuous || attempt >= 3 || stopping.getAsBoolean()) return false;
            retry.accept(attempt + 1);
            long wait = 5000L << attempt;
            for (long elapsed = 0; elapsed < wait; elapsed += 500) {
                if (stopping.getAsBoolean()) return false;
                delay.sleep(500);
            }
        }
        return false;
    }

    private StartupChecks() {}
}
