package com.gms.networkguard;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class ReportingSchedulesTest {
    private MainHook module;
    private TestPreferences preferences;
    private Context context;
    private AlarmManager alarms;
    private final List<String> restored = new ArrayList<>();

    @Before
    public void prepare() {
        module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        doNothing().when(module).err(anyString(), any(Throwable.class));
        preferences = new TestPreferences();
        GuardConfig config = ReflectionHelpers.getField(module, "config");
        config.bind(preferences.preferences);
        context = RuntimeEnvironment.getApplication();
        alarms = context.getSystemService(AlarmManager.class);
    }

    @Test
    public void cancellationMatchesMutableFlagsIdentifiersRequestCodesAndServiceTokens() {
        for (String pkg : ReportingTargets.PACKAGES) {
            for (ReportingSchedules.Alarm target : ReportingSchedules.alarms(pkg)) schedule(target);
        }
        int known = shadowOf(alarms).getScheduledAlarms().size();
        assertTrue(known > 20);
        schedule(new ReportingSchedules.Alarm(new Intent("cn.richinfo.dmyk.action.HEARTBEAT")
                .setPackage("com.other.app"), 0, PendingIntent.FLAG_MUTABLE, false));
        schedule(new ReportingSchedules.Alarm(new Intent("oppo.intent.action.ims_regist")
                .setClassName(ReportingTargets.CT, ReportingTargets.CT + ".RegisterReceiver")
                .setIdentifier("slotId2"), 0, PendingIntent.FLAG_IMMUTABLE, false));
        schedule(new ReportingSchedules.Alarm(new Intent().setClassName(ReportingTargets.CT,
                ReportingTargets.CT + ".RegisterReceiver"), 999, PendingIntent.FLAG_IMMUTABLE, false));
        for (String pkg : ReportingTargets.PACKAGES) attach(pkg);
        assertEquals(3, shadowOf(alarms).getScheduledAlarms().size());
        assertTrue(restored.isEmpty());
    }

    @Test
    public void cancellationDoesNotCreateAbsentTokens() {
        for (String pkg : ReportingTargets.PACKAGES) {
            attach(pkg);
            for (ReportingSchedules.Alarm target : ReportingSchedules.alarms(pkg)) {
                assertNull(target.service ? PendingIntent.getService(context, target.request, target.intent,
                        target.flags | PendingIntent.FLAG_NO_CREATE)
                        : PendingIntent.getBroadcast(context, target.request, target.intent,
                        target.flags | PendingIntent.FLAG_NO_CREATE));
            }
        }
        assertTrue(shadowOf(alarms).getScheduledAlarms().isEmpty());
    }

    @Test
    public void sharedUidJobsAreSelectedByServicePackageAndRestoredOnlyWhenReportingChanges() {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        JobInfo target = new JobInfo.Builder(65568, new ComponentName(ReportingTargets.OLC,
                "com.oplus.olc.crashbox.CrashBoxJobService")).setMinimumLatency(60000).build();
        JobInfo other = new JobInfo.Builder(1001, new ComponentName("com.other.system.app",
                "com.other.system.app.Service")).setMinimumLatency(60000).build();
        jobs.schedule(target);
        jobs.schedule(other);
        attach(ReportingTargets.OLC);
        assertNull(jobs.getPendingJob(target.getId()));
        assertNotNull(jobs.getPendingJob(other.getId()));
        preferences.cached = Feature.HIDE_STATE.update(Feature.ALL, false);
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(restored.isEmpty());
        preferences.cached = Feature.BLOCK_REPORTING.update(preferences.cached, false);
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(ReportingTargets.OLC), restored);
        assertNotNull(jobs.getPendingJob(target.getId()));
        assertNotNull(jobs.getPendingJob(other.getId()));
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, restored.size());
        preferences.cached = Feature.ALL;
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(jobs.getPendingJob(target.getId()));
        assertNotNull(jobs.getPendingJob(other.getId()));
    }

    @Test
    public void restoringCancelledJobsDoesNotReplaceAnotherSystemPackagesNewJob() {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        int id = 65568;
        jobs.schedule(new JobInfo.Builder(id, new ComponentName(ReportingTargets.OLC,
                "com.oplus.olc.crashbox.CrashBoxJobService")).setMinimumLatency(60000).build());
        attach(ReportingTargets.OLC);
        ComponentName other = new ComponentName("com.other.system.app", "com.other.system.app.Service");
        jobs.schedule(new JobInfo.Builder(id, other).setMinimumLatency(60000).build());
        preferences.cached = Feature.BLOCK_REPORTING.update(Feature.ALL, false);
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(other, jobs.getPendingJob(id).getService());
    }

    @Test
    public void offStartupLeavesOriginalTasksAndDoesNotRunResume() {
        preferences.cached = Feature.BLOCK_REPORTING.update(Feature.ALL, false);
        preferences.notifyChanged();
        schedule(ReportingSchedules.alarms(ReportingTargets.CT).get(0));
        attach(ReportingTargets.CT);
        assertEquals(1, shadowOf(alarms).getScheduledAlarms().size());
        assertTrue(restored.isEmpty());
    }

    private void attach(String pkg) {
        new ReportingSchedules(module, pkg, value -> restored.add(pkg)).attach(context);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void schedule(ReportingSchedules.Alarm target) {
        int flags = target.flags | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent token = target.service
                ? PendingIntent.getService(context, target.request, target.intent, flags)
                : PendingIntent.getBroadcast(context, target.request, target.intent, flags);
        alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, 600000, token);
    }
}
