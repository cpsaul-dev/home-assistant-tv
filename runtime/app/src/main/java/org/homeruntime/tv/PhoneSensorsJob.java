package org.homeruntime.tv;

import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Sends the phone data every 15 minutes, and soon after a change while Hogar's process runs. */
public final class PhoneSensorsJob extends JobService {
    private static final int PERIODIC = 38121;
    private static final int NOW = 38122;
    private final ConcurrentHashMap<JobParameters, Thread> jobs = new ConcurrentHashMap<>();
    private static volatile boolean listening;

    private static boolean active(Context context) {
        return PhoneSensors.anyEnabled(context) || HomePresence.enabled(context);
    }

    private static JobInfo.Builder job(Context context, int id) {
        return new JobInfo.Builder(id, new ComponentName(context, PhoneSensorsJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    /** Starts or stops the periodic job to match the switches, and sends once now. */
    static void reschedule(Context context) {
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (!active(context)) {
            scheduler.cancel(PERIODIC);
            scheduler.cancel(NOW);
            return;
        }
        if (scheduler.getPendingJob(PERIODIC) == null) {
            scheduler.schedule(job(context, PERIODIC).setPersisted(true)
                    .setPeriodic(TimeUnit.MINUTES.toMillis(15)).build());
        }
        now(context);
        listen(context.getApplicationContext());
    }

    /** Sends soon. Repeated calls before it runs collapse into one send. */
    static void now(Context context) {
        if (!active(context)) return;
        var scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(NOW) == null) {
            scheduler.schedule(job(context, NOW).setMinimumLatency(TimeUnit.SECONDS.toMillis(5)).build());
        }
    }

    /**
     * Listens for charger, Do Not Disturb and Wi-Fi changes while the process lives (always while
     * native notifications run). Android does not deliver these to receivers in the manifest.
     */
    static synchronized void listen(Context app) {
        if (listening || !PhoneSensors.anyEnabled(app)) return;
        var filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        androidx.core.content.ContextCompat.registerReceiver(app, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                now(context);
            }
        }, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        listening = true;
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        if (!active(this)) return false;
        var task = new Thread(() -> {
            try {
                PhoneSensors.sync(getApplicationContext());
            } catch (Exception offline) {
                Diagnostics.record(getApplicationContext(), "phone_sensors_error");
            }
            HomePresence.retry(getApplicationContext());
            if (jobs.remove(parameters) != null) jobFinished(parameters, false);
        }, "hogar-phone-sensors");
        jobs.put(parameters, task);
        task.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        var task = jobs.remove(parameters);
        if (task != null) task.interrupt();
        return false;
    }

    /** Restart, app update, alarm or location changes: arm the fence again and send. */
    public static final class Signals extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action == null) return;
            switch (action) {
                case Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                        android.location.LocationManager.MODE_CHANGED_ACTION -> {
                    HomePresence.arm(context);
                    reschedule(context);
                }
                case android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> {
                    if (PhoneSensors.enabled(context, PhoneSensors.ALARM)) now(context);
                }
                default -> { }
            }
        }
    }
}
