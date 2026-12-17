package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.List;

import org.junit.Test;

public final class DoorRangeCalibrationTest {
    @Test public void keepsCloseReadingsAboveTheThresholdAndDistantReadingsBelow() {
        assertEquals(-72, DoorRangeCalibration.threshold(List.of(-70, -68, -69), List.of(-76, -81)).orElseThrow());
        assertEquals(-72, DoorRangeCalibration.threshold(List.of(-70, -68), List.of()).orElseThrow());
    }

    @Test public void doesNotSaveFromTooLittleEvidenceOrOverlappingReadings() {
        assertFalse(DoorRangeCalibration.threshold(List.of(-70), List.of(-80)).isPresent());
        assertFalse(DoorRangeCalibration.threshold(List.of(-69, -70), List.of(-74, -77)).isPresent());
    }
}
