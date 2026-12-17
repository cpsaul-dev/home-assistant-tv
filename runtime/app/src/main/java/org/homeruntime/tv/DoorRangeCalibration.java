package org.homeruntime.tv;

import java.util.Collections;
import java.util.List;
import java.util.OptionalInt;

final class DoorRangeCalibration {
    private static final int NEAR_MARGIN_DB = 2;
    private static final int AWAY_MARGIN_DB = 4;
    private static final int MIN_SEPARATION_DB = 6;

    private DoorRangeCalibration() {}

    static OptionalInt threshold(List<Integer> near, List<Integer> away) {
        if (near.size() < 2) return OptionalInt.empty();
        int nearMinimum = Collections.min(near);
        if (!away.isEmpty() && nearMinimum - Collections.max(away) < MIN_SEPARATION_DB) {
            return OptionalInt.empty();
        }
        int threshold = nearMinimum - NEAR_MARGIN_DB;
        if (!away.isEmpty()) threshold = Math.max(threshold, Collections.max(away) + AWAY_MARGIN_DB);
        return OptionalInt.of(threshold);
    }
}
