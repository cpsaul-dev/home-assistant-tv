package org.homeruntime.tv;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import org.junit.Test;

public final class VentilationRemindersTest {
    private static LocalTime suggested(VentilationReminders.Season season) {
        return season.suggestedTime;
    }

    @Test public void fixedTimeUsesTheHomeZoneAndRollsOverToTomorrow() {
        var before = ZonedDateTime.parse("2026-12-15T17:10:00+01:00[Europe/Vienna]");
        var chosen = LocalTime.of(17, 35);
        assertEquals(before.plusMinutes(25), VentilationReminders.next(before, false, season -> chosen));
        assertEquals(before.plusDays(1).plusMinutes(25), VentilationReminders.next(before.plusHours(1), true, season -> chosen));
    }

    @Test public void suggestedScheduleChangesOnTheFirstDayOfASeason() {
        var endOfWinter = ZonedDateTime.parse("2026-02-28T15:00:00+01:00[Europe/Vienna]");
        assertEquals(endOfWinter.plusDays(1).withHour(10).withMinute(30),
                VentilationReminders.next(endOfWinter, false, VentilationRemindersTest::suggested));
    }

    @Test public void winterSuggestsMiddayAndSummerEarlyMorning() {
        var winter = ZonedDateTime.parse("2026-12-21T08:00:00+01:00[Europe/Madrid]");
        assertEquals(winter.withHour(13), VentilationReminders.next(winter, false, VentilationRemindersTest::suggested));
        var summer = ZonedDateTime.parse("2026-07-10T06:00:00+02:00[Europe/Madrid]");
        assertEquals(summer.withHour(7).withMinute(30),
                VentilationReminders.next(summer, false, VentilationRemindersTest::suggested));
        assertEquals(5, VentilationReminders.Season.WINTER.suggestedMinutes);
        assertEquals(15, VentilationReminders.Season.SUMMER.suggestedMinutes);
    }

    @Test public void southernHemisphereShiftsTheSeason() {
        assertEquals(VentilationReminders.Season.SUMMER,
                VentilationReminders.season(LocalDate.of(2026, 12, 21), true));
    }

    @Test public void durationIsKeptWithinLimits() {
        assertEquals(1, VentilationReminders.clampMinutes(0));
        assertEquals(60, VentilationReminders.clampMinutes(500));
        assertEquals(12, VentilationReminders.clampMinutes(12));
    }

    @Test public void fixedTimeAccountsForAHomeClockChange() {
        var evening = ZonedDateTime.parse("2026-03-28T17:00:00+01:00[Europe/Vienna]");
        var expected = ZonedDateTime.parse("2026-03-29T03:30:00+02:00[Europe/Vienna]");
        assertEquals(expected, VentilationReminders.next(evening, false, season -> LocalTime.of(2, 30)));
    }
}
