package com.freewatcher.app;

import android.app.job.*;
import android.content.*;

public class RefreshJob extends JobService {
    @Override public boolean onStartJob(JobParameters job) {
        new Thread(() -> {
            boolean retry = false;
            try { Store.refresh(this); } catch (Exception e) { retry = true; }
            jobFinished(job, retry);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters job) { return true; }

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, RefreshJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    static void daily(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s.getPendingJob(1) == null) s.schedule(job(c, 1).setPeriodic(86_400_000L).setPersisted(true).build());
    }

    static void now(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s.schedule(job(c, 2).setExpedited(true).build()) != JobScheduler.RESULT_SUCCESS)
            s.schedule(job(c, 2).setOverrideDeadline(0).build());
    }

    static void at(Context c, long time) {
        long delay = Math.max(60_000L, time - System.currentTimeMillis() + 300_000L);
        c.getSystemService(JobScheduler.class).schedule(job(c, 3).setMinimumLatency(delay).setPersisted(true).build());
    }
}
