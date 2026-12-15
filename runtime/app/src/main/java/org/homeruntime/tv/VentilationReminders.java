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

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class VentilationReminders extends BroadcastReceiver {
    private static final String PREFERENCES = "ventilation";
    private static final String DAILY_MINUTE = "daily_minute";
    private static final String CHANNEL = "casa_ventilation";
    private static final String REMIND = "org.homeruntime.tv.VENTILATE";
    private static final int NOTICE = 41;

    enum Season {
        WINTER(12, R.string.ventilation_winter), SPRING(9, R.string.ventilation_spring),
        SUMMER(8, R.string.ventilation_summer), AUTUMN(9, R.string.ventilation_autumn);

        final LocalTime time;
        final int text;

        Season(int hour, int text) {
            this.time = LocalTime.of(hour, 0);
            this.text = text;
        }
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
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
        context.getSystemService(AlarmManager.class).cancel(alarm(context));
        context.getSystemService(NotificationManager.class).cancel(NOTICE);
    }

    static LocalTime dailyTime(Context context) {
        int minute = settings(context).getInt(DAILY_MINUTE, -1);
        return minute >= 0 && minute < 24 * 60 ? LocalTime.of(minute / 60, minute % 60) : null;
    }

    static void setDailyTime(Context context, LocalTime time) {
        var update = settings(context).edit();
        if (time == null) update.remove(DAILY_MINUTE);
        else update.putInt(DAILY_MINUTE, time.getHour() * 60 + time.getMinute());
        update.apply();
        schedule(context);
    }

    private static ZoneId zone(Context context) {
        return ZoneId.of(settings(context).getString("zone", ZoneId.systemDefault().getId()));
    }

    static Season season(LocalDate date, boolean southern) {
        int northern = date.getMonthValue() % 12 / 3;
        return Season.values()[(northern + (southern ? 2 : 0)) % 4];
    }

    static ZonedDateTime next(ZonedDateTime now, boolean southern, LocalTime daily) {
        LocalDate day = now.toLocalDate();
        ZonedDateTime candidate = day.atTime(daily == null ? season(day, southern).time : daily).atZone(now.getZone());
        if (candidate.isAfter(now)) return candidate;
        LocalDate tomorrow = day.plusDays(1);
        return tomorrow.atTime(daily == null ? season(tomorrow, southern).time : daily).atZone(now.getZone());
    }

    static ZonedDateTime next(Context context) {
        return next(ZonedDateTime.now(zone(context)), settings(context).getBoolean("southern", false), dailyTime(context));
    }

    private static PendingIntent alarm(Context context) {
        return PendingIntent.getBroadcast(context, NOTICE,
                new Intent(context, VentilationReminders.class).setAction(REMIND),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void schedule(Context context) {
        if (!enabled(context)) return;
        context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                next(context).toInstant().toEpochMilli(), alarm(context));
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!enabled(context)) return;
        if (REMIND.equals(intent.getAction())) showNotification(context);
        schedule(context);
    }

    private static void showNotification(Context context) {
        var notifications = context.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) return;
        var channel = new NotificationChannel(CHANNEL, context.getText(R.string.ventilation_reminders),
                NotificationManager.IMPORTANCE_DEFAULT);
        notifications.createNotificationChannel(channel);
        var open = PendingIntent.getActivity(context, NOTICE,
                new Intent(context, HomeActivity.class).setAction("org.homeruntime.tv.OPEN_HOME"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        var season = season(LocalDate.now(zone(context)), settings(context).getBoolean("southern", false));
        notifications.notify(NOTICE, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_home_wind)
                .setContentTitle(context.getText(R.string.ventilation_reminders))
                .setContentText(context.getText(season.text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }
}
