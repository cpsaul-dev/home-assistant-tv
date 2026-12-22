package org.homeruntime.tv;

import android.app.job.*;
import android.content.ComponentName;
import android.content.Context;
import android.os.PersistableBundle;
import android.os.SystemClock;

/** One transient job per failed reference. Never stores the message or the access token. */
public final class PushRetry extends JobService {
    static boolean allowed(int attempt,long age) {
        return attempt>=0 && attempt<3 && age>=0 && age<90_000;
    }

    static void schedule(Context c,String scope,String ref,long start,int attempt) {
        if (!allowed(attempt,SystemClock.elapsedRealtime()-start)) return;
        var data=new PersistableBundle();
        data.putString("scope",scope);
        data.putString("ref",ref);
        data.putLong("start",start);
        data.putInt("attempt",attempt);
        var job=new JobInfo.Builder(0x40000000 | (ref.hashCode() & 0x3fffffff),new ComponentName(c,PushRetry.class))
                .setExtras(data).setMinimumLatency(new long[]{1000,3000,9000}[attempt])
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build();
        try {
            if (c.getSystemService(JobScheduler.class).schedule(job)==JobScheduler.RESULT_SUCCESS) return;
        } catch (IllegalStateException ignored) { }
        Diagnostics.record(c,"fcm_retry_unavailable");
    }

    private final java.util.Set<JobParameters> running=java.util.concurrent.ConcurrentHashMap.newKeySet();
    @Override public boolean onStartJob(JobParameters job) {
        var data=job.getExtras();
        long start=data.getLong("start");
        int attempt=data.getInt("attempt");
        if (!allowed(attempt,SystemClock.elapsedRealtime()-start)) return false;
        String scope=data.getString("scope"),ref=data.getString("ref");
        running.add(job);
        new Thread(()->{
            boolean retry=FirebaseAlerts.fetch(this,scope,ref);
            new android.os.Handler(getMainLooper()).post(()->{
                if (!running.remove(job)) return;
                jobFinished(job,false);
                if (retry) schedule(this,scope,ref,start,attempt+1);
            });
        },"hogar-retry").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters job) { return running.remove(job); }
}
