package com.gms.networkguard;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class NumberRecognitionSchedulesTest {
    private static int restores;
    private TestPreferences preferences;
    private NumberRecognitionSchedules schedules;
    private Context context;
    private JobScheduler scheduler;

    @Before
    public void prepare() throws Exception {
        MainHook module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        preferences = new TestPreferences();
        GuardConfig config = ReflectionHelpers.getField(module, "config");
        config.bind(preferences.preferences);
        schedules = new NumberRecognitionSchedules(module, AntiFraudModule.class);
        context = RuntimeEnvironment.getApplication();
        scheduler = context.getSystemService(JobScheduler.class);
        restores = 0;
    }

    @Test
    public void cancelsOnlyConfirmedJobAndRetainsAllNumberDictionaryUpdates() {
        scheduler.schedule(job(101, NumberRecognitionSchedules.PARSE_SERVICE));
        scheduler.schedule(job(1001, "com.oplus.harassdetec.SetIncrementalUpdatePeriodJob"));
        scheduler.schedule(job(1002, "com.oplus.harassdetec.LocalDicUpdateJob"));
        scheduler.schedule(job(1003, "com.oplus.harassdetec.IncrementalUpdatePeriodJob"));
        schedules.attach(context);
        assertNull(scheduler.getPendingJob(101));
        assertEquals(3, scheduler.getAllPendingJobs().size());
        assertEquals(0, restores);
    }

    @Test
    public void reusedIdForOtherServiceIsPreserved() {
        JobInfo normal = job(101, "com.ted.number.service.NumberService");
        scheduler.schedule(normal);
        schedules.attach(context);
        assertEquals(normal, scheduler.getPendingJob(101));
        assertFalse(NumberRecognitionSchedules.isAntiFraudJob(null));
        assertFalse(NumberRecognitionSchedules.isAntiFraudJob(job(102, NumberRecognitionSchedules.PARSE_SERVICE)));
    }

    @Test
    public void offStartupLeavesJobAndOnOffOnRestoresOnlyOnce() {
        preferences.cached = Feature.ANTI_FRAUD.update(Feature.ALL, false);
        preferences.notifyChanged();
        JobInfo target = job(101, NumberRecognitionSchedules.PARSE_SERVICE);
        scheduler.schedule(target);
        schedules.attach(context);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(target, scheduler.getPendingJob(101));
        preferences.cached = Feature.ALL;
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(scheduler.getPendingJob(101));
        preferences.cached = Feature.HIDE_FRAUD_ENTRIES.update(Feature.ALL, false);
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, restores);
        preferences.cached = Feature.ANTI_FRAUD.update(Feature.ALL, false);
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, restores);
        preferences.notifyChanged();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, restores);
    }

    private JobInfo job(int id, String service) {
        return new JobInfo.Builder(id, new ComponentName(MainHook.NUMBER_RECOGNITION, service))
                .setMinimumLatency(100000).build();
    }

    public static final class AntiFraudModule {
        private static final AntiFraudModule c = new AntiFraudModule();

        public void g() { restores++; }
    }
}
