package com.gms.networkguard;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

final class NumberRecognitionSchedules {
    static final String PARSE_SERVICE = "com.oplus.nationalantifraud.parse.ParseJobService";
    private final MainHook module;
    private final Method schedule;
    private final Field instance;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Context context;
    private boolean suspended;

    NumberRecognitionSchedules(MainHook module, Class<?> owner) throws ReflectiveOperationException {
        this.module = module;
        schedule = owner.getDeclaredMethod("g");
        instance = owner.getDeclaredField("c");
        if (schedule.getReturnType() != void.class || Modifier.isStatic(schedule.getModifiers())
                || instance.getType() != owner || !Modifier.isStatic(instance.getModifiers())) {
            throw new NoSuchMethodException(owner.getName() + " singleton schedule");
        }
        schedule.setAccessible(true);
        instance.setAccessible(true);
        module.onAntiFraudChanged(() -> handler.post(this::update));
    }

    void attach(Context context) {
        this.context = context.getApplicationContext();
        update();
    }

    void update() {
        if (context == null) return;
        if (module.antiFraudBlocked()) {
            suspended = true;
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            if (scheduler == null) return;
            JobInfo pending = scheduler.getPendingJob(101);
            if (isAntiFraudJob(pending)) {
                scheduler.cancel(pending.getId());
                module.info("cancelled NumberRecognition persisted anti-fraud job 101");
            }
        } else if (suspended) {
            suspended = false;
            try {
                schedule.invoke(instance.get(null));
                module.info("restored NumberRecognition anti-fraud schedule");
            } catch (ReflectiveOperationException | RuntimeException error) {
                module.err("NumberRecognition restore anti-fraud schedule", error);
            }
        }
    }

    static boolean isAntiFraudJob(JobInfo job) {
        return job != null && job.getId() == 101 && new ComponentName(MainHook.NUMBER_RECOGNITION,
                PARSE_SERVICE).equals(job.getService());
    }
}
