package io.github.edvinn8.carradio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Background update check, about twice a day when there is a network. Notifies about new versions. */
public class UpdateJobService extends JobService {
    private static final int JOB_ID = 4242;

    /** Schedules or cancels the periodic check to match the setting. Safe to call often. */
    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (!Updater.get(context).isAutoCheck()) {
            scheduler.cancel(JOB_ID);
            return;
        }
        for (JobInfo job : scheduler.getAllPendingJobs()) {
            if (job.getId() == JOB_ID) return;
        }
        scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, UpdateJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(TimeUnit.HOURS.toMillis(12))
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            boolean retry = false;
            try {
                Updater.get(this).checkBlocking(true);
            } catch (IOException e) {
                retry = true;
            }
            jobFinished(params, retry);
        }, "update-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
