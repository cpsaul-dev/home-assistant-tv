package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import org.junit.Test;

public final class VentilationRemindersTest {
    @Test public void fixedTimeUsesTheHomeZoneAndRollsOverToTomorrow() {
        var before = ZonedDateTime.parse("2026-12-15T17:10:00+01:00[Europe/Vienna]");
        var chosen = LocalTime.of(17, 35);
        assertEquals(before.plusMinutes(25), VentilationReminders.next(before, false, chosen));
        assertEquals(before.plusDays(1).plusMinutes(25), VentilationReminders.next(before.plusHours(1), true, chosen));
    }

    @Test public void seasonalScheduleChangesOnTheFirstDayOfASeason() {
        var endOfWinter = ZonedDateTime.parse("2026-02-28T15:00:00+01:00[Europe/Vienna]");
        assertEquals(endOfWinter.plusDays(1).withHour(9), VentilationReminders.next(endOfWinter, false, null));
    }

    @Test public void fixedTimeAccountsForAHomeClockChange() {
        var evening = ZonedDateTime.parse("2026-03-28T17:00:00+01:00[Europe/Vienna]");
        var expected = ZonedDateTime.parse("2026-03-29T03:30:00+02:00[Europe/Vienna]");
        assertEquals(expected, VentilationReminders.next(evening, false, LocalTime.of(2, 30)));
    }
}
