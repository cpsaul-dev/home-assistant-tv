package org.homeruntime.tv;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.RingtoneManager;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Function;

/**
 * Daily ventilation reminder plus a countdown that rings when the windows should be closed.
 * Each season has a suggested time and duration; both can be changed per season.
 */
public final class VentilationReminders extends BroadcastReceiver {
    private static final String PREFERENCES = "ventilation";
    private static final String LEGACY_DAILY_MINUTE = "daily_minute";
    private static final String TIMER_END = "timer_end";
    private static final String TIMER_MINUTES = "timer_minutes";
    private static final String CHANNEL = "casa_ventilation";
    private static final String TIMER_CHANNEL = "casa_ventilation_timer";
    private static final String ALARM_CHANNEL = "casa_ventilation_alarm";
    private static final String REMIND = "org.homeruntime.tv.VENTILATE";
    static final String START = "org.homeruntime.tv.VENTILATE_START";
    private static final String SNOOZE = "org.homeruntime.tv.VENTILATE_SNOOZE";
    private static final String EXTEND = "org.homeruntime.tv.VENTILATE_EXTEND";
    private static final String STOP = "org.homeruntime.tv.VENTILATE_STOP";
    private static final String FINISH = "org.homeruntime.tv.VENTILATE_FINISH";
    private static final int NOTICE = 41;
    private static final int TIMER = 42;
    private static final int LATER = 43;
    private static final int RING = 44;
    static final int SNOOZE_MINUTES = 30;
    static final int EXTEND_MINUTES = 2;
    static final int MIN_MINUTES = 1;
    static final int MAX_MINUTES = 60;

    enum Season {
        WINTER(13, 0, 5, R.string.ventilation_season_winter),
        SPRING(10, 30, 10, R.string.ventilation_season_spring),
        SUMMER(7, 30, 15, R.string.ventilation_season_summer),
        AUTUMN(11, 30, 10, R.string.ventilation_season_autumn);

        final LocalTime suggestedTime;
        final int suggestedMinutes;
        final int label;

        Season(int hour, int minute, int minutes, int label) {
            this.suggestedTime = LocalTime.of(hour, minute);
            this.suggestedMinutes = minutes;
            this.label = label;
        }

        String timeKey() { return "time_" + name().toLowerCase(java.util.Locale.ROOT); }
        String minutesKey() { return "minutes_" + name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static SharedPreferences settings(Context context) {
        var settings = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        int legacy = settings.getInt(LEGACY_DAILY_MINUTE, -1);
        if (settings.contains(LEGACY_DAILY_MINUTE)) {
            // A time chosen before seasons had their own time is kept for every season.
            var update = settings.edit().remove(LEGACY_DAILY_MINUTE);
            if (legacy >= 0 && legacy < 24 * 60) {
                for (Season season : Season.values()) {
                    if (!settings.contains(season.timeKey())) update.putInt(season.timeKey(), legacy);
                }
            }
            update.apply();
        }
        return settings;
    }

    static boolean enabled(Context context) {
        return settings(context).getBoolean("enabled", false);
    }

    static void enable(Context context, boolean southern, ZoneId zone) {
        settings(context).edit().putBoolean("enabled", true).putBoolean("southern", southern)
                .putString("zone", zone.getId()).apply();
        schedule(context);
    }

    static void disable(Context context) {
        settings(context).edit().putBoolean("enabled", false).apply();
        var alarms = context.getSystemService(AlarmManager.class);
        alarms.cancel(broadcast(context, REMIND, NOTICE));
        alarms.cancel(broadcast(context, REMIND, LATER));
        context.getSystemService(NotificationManager.class).cancel(NOTICE);
    }

    static LocalTime time(Context context, Season season) {
        int minute = settings(context).getInt(season.timeKey(), -1);
        return minute >= 0 && minute < 24 * 60 ? LocalTime.of(minute / 60, minute % 60) : season.suggestedTime;
    }

    static int minutes(Context context, Season season) {
        return clampMinutes(settings(context).getInt(season.minutesKey(), season.suggestedMinutes));
    }

    static boolean isSuggested(Context context, Season season) {
        return time(context, season).equals(season.suggestedTime) && minutes(context, season) == season.suggestedMinutes;
    }

    static void setSeason(Context context, Season season, LocalTime time, int minutes) {
        settings(context).edit().putInt(season.timeKey(), time.getHour() * 60 + time.getMinute())
                .putInt(season.minutesKey(), clampMinutes(minutes)).apply();
        schedule(context);
    }

    static void useSuggested(Context context, Season season) {
        settings(context).edit().remove(season.timeKey()).remove(season.minutesKey()).apply();
        schedule(context);
    }

    static int clampMinutes(int minutes) {
        return Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, minutes));
    }

    private static ZoneId zone(Context context) {
        try {
            return ZoneId.of(settings(context).getString("zone", ZoneId.systemDefault().getId()));
        } catch (java.time.DateTimeException error) {
            return ZoneId.systemDefault();
        }
    }

    static Season season(LocalDate date, boolean southern) {
        int northern = date.getMonthValue() % 12 / 3;
        return Season.values()[(northern + (southern ? 2 : 0)) % 4];
    }

    static Season season(Context context) {
        return season(LocalDate.now(zone(context)), settings(context).getBoolean("southern", false));
    }

    static ZonedDateTime next(ZonedDateTime now, boolean southern, Function<Season, LocalTime> times) {
        LocalDate day = now.toLocalDate();
        ZonedDateTime candidate = day.atTime(times.apply(season(day, southern))).atZone(now.getZone());
        if (candidate.isAfter(now)) return candidate;
        LocalDate tomorrow = day.plusDays(1);
        return tomorrow.atTime(times.apply(season(tomorrow, southern))).atZone(now.getZone());
    }

    static ZonedDateTime next(Context context) {
        return next(ZonedDateTime.now(zone(context)), settings(context).getBoolean("southern", false),
                season -> time(context, season));
    }

    private static PendingIntent broadcast(Context context, String action, int code) {
        return PendingIntent.getBroadcast(context, code,
                new Intent(context, VentilationReminders.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void schedule(Context context) {
        if (!enabled(context)) return;
        context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                next(context).toInstant().toEpochMilli(), broadcast(context, REMIND, NOTICE));
    }

    /** Exact delivery needs the user's permission on Android 12+; otherwise the alarm may be a little late. */
    static boolean exactAlarmsAllowed(Context context) {
        return android.os.Build.VERSION.SDK_INT < 31
                || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static void at(Context context, long when, PendingIntent intent) {
        var alarms = context.getSystemService(AlarmManager.class);
        if (exactAlarmsAllowed(context)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, intent);
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, intent);
    }

    static boolean timerRunning(Context context) {
        return settings(context).getLong(TIMER_END, 0) > System.currentTimeMillis();
    }

    /** Starts (or restarts) the countdown with the current season's duration. */
    static void start(Context context) {
        startTimer(context, minutes(context, season(context)));
    }

    private static void startTimer(Context context, int minutes) {
        long end = System.currentTimeMillis() + minutes * 60_000L;
        settings(context).edit().putLong(TIMER_END, end).putInt(TIMER_MINUTES, minutes).apply();
        var notifications = context.getSystemService(NotificationManager.class);
        notifications.cancel(NOTICE);
        notifications.cancel(RING);
        at(context, end, broadcast(context, FINISH, RING));
        showTimer(context, end);
    }

    private static void extend(Context context) {
        var settings = settings(context);
        long now = System.currentTimeMillis();
        long end = Math.max(settings.getLong(TIMER_END, 0), now) + EXTEND_MINUTES * 60_000L;
        int total = settings.getInt(TIMER_MINUTES, 0) + EXTEND_MINUTES;
        settings.edit().putLong(TIMER_END, end).putInt(TIMER_MINUTES, total).apply();
        context.getSystemService(NotificationManager.class).cancel(RING);
        at(context, end, broadcast(context, FINISH, RING));
        showTimer(context, end);
    }

    static void stop(Context context) {
        settings(context).edit().remove(TIMER_END).remove(TIMER_MINUTES).apply();
        context.getSystemService(AlarmManager.class).cancel(broadcast(context, FINISH, RING));
        var notifications = context.getSystemService(NotificationManager.class);
        notifications.cancel(TIMER);
        notifications.cancel(RING);
    }

    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (REMIND.equals(action)) {
            if (enabled(context)) showReminder(context);
        } else if (START.equals(action)) {
            start(context);
        } else if (SNOOZE.equals(action)) {
            context.getSystemService(NotificationManager.class).cancel(NOTICE);
            context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L, broadcast(context, REMIND, LATER));
        } else if (EXTEND.equals(action)) {
            extend(context);
        } else if (STOP.equals(action)) {
            stop(context);
        } else if (FINISH.equals(action)) {
            finish(context);
        } else {
            // Boot or app update: alarms were cleared, restore a countdown that is still running.
            long end = settings(context).getLong(TIMER_END, 0);
            if (end > System.currentTimeMillis()) {
                at(context, end, broadcast(context, FINISH, RING));
                showTimer(context, end);
            } else if (end != 0) {
                stop(context);
            }
        }
        schedule(context);
    }

    private static void channels(Context context) {
        var notifications = context.getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getText(R.string.ventilation_reminders), NotificationManager.IMPORTANCE_DEFAULT));
        var timer = new NotificationChannel(TIMER_CHANNEL, context.getText(R.string.ventilation_timer_channel),
                NotificationManager.IMPORTANCE_LOW);
        timer.setShowBadge(false);
        notifications.createNotificationChannel(timer);
        var alarm = new NotificationChannel(ALARM_CHANNEL, context.getText(R.string.ventilation_alarm_channel),
                NotificationManager.IMPORTANCE_HIGH);
        var sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        alarm.setSound(sound, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        alarm.enableVibration(true);
        alarm.setVibrationPattern(new long[] {0, 600, 400, 600, 400, 600});
        alarm.setBypassDnd(false);
        notifications.createNotificationChannel(alarm);
    }

    private static PendingIntent openHome(Context context) {
        return PendingIntent.getActivity(context, NOTICE,
                new Intent(context, HomeActivity.class).setAction("org.homeruntime.tv.OPEN_HOME"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification.Action action(Context context, String label, String action, int code) {
        return new Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_home_wind),
                label, broadcast(context, action, code)).build();
    }

    private static void showReminder(Context context) {
        var notifications = context.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) return;
        channels(context);
        var season = season(context);
        int minutes = minutes(context, season);
        notifications.notify(NOTICE, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_home_wind)
                .setContentTitle(context.getText(R.string.ventilation_time_to_ventilate))
                .setContentText(context.getString(R.string.ventilation_reminder_text,
                        context.getString(season.label), minutes))
                .setContentIntent(openHome(context))
                .setAutoCancel(true)
                .addAction(action(context, context.getString(R.string.ventilation_start_minutes, minutes), START, 45))
                .addAction(action(context, context.getString(R.string.ventilation_later), SNOOZE, 46))
                .build());
    }

    private static void showTimer(Context context, long end) {
        var notifications = context.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) return;
        channels(context);
        var timer = new Notification.Builder(context, TIMER_CHANNEL)
                .setSmallIcon(R.drawable.ic_home_wind)
                .setContentTitle(context.getText(R.string.ventilation_running))
                .setWhen(end)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openHome(context))
                .addAction(action(context, context.getString(R.string.ventilation_extend, EXTEND_MINUTES), EXTEND, 47))
                .addAction(action(context, context.getString(R.string.ventilation_stop), STOP, 48));
        if (android.os.Build.VERSION.SDK_INT >= 31) timer.setCategory(Notification.CATEGORY_STOPWATCH);
        notifications.notify(TIMER, timer.build());
    }

    private static void finish(Context context) {
        var settings = settings(context);
        long end = settings.getLong(TIMER_END, 0);
        if (end == 0) return;
        if (end > System.currentTimeMillis() + 1000) {
            // Extended after this alarm was set: the newer alarm will ring.
            at(context, end, broadcast(context, FINISH, RING));
            return;
        }
        int minutes = settings.getInt(TIMER_MINUTES, 0);
        settings.edit().remove(TIMER_END).apply();
        var notifications = context.getSystemService(NotificationManager.class);
        notifications.cancel(TIMER);
        if (!notifications.areNotificationsEnabled()) return;
        channels(context);
        var notice = new Notification.Builder(context, ALARM_CHANNEL)
                .setSmallIcon(R.drawable.ic_home_wind)
                .setContentTitle(context.getText(R.string.ventilation_close_windows))
                .setContentText(context.getString(R.string.ventilation_elapsed, minutes))
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openHome(context))
                .setDeleteIntent(broadcast(context, STOP, 49))
                .setAutoCancel(true)
                .addAction(action(context, context.getString(R.string.ventilation_done), STOP, 50))
                .addAction(action(context, context.getString(R.string.ventilation_extend, EXTEND_MINUTES), EXTEND, 51))
                .build();
        notice.flags |= Notification.FLAG_INSISTENT;
        notifications.notify(RING, notice);
    }
}
