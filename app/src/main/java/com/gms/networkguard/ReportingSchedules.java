package com.gms.networkguard;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

final class ReportingSchedules {
    interface Resume {
        void run(Context context) throws ReflectiveOperationException;
    }

    static final class Alarm {
        final Intent intent;
        final int request;
        final int flags;
        final boolean service;

        Alarm(Intent intent, int request, int flags, boolean service) {
            this.intent = intent;
            this.request = request;
            this.flags = flags;
            this.service = service;
        }
    }

    private final MainHook module;
    private final String pkg;
    private final Resume resume;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<JobInfo> cancelledJobs = new ArrayList<>();
    private final List<ComponentName> stoppedServices = new ArrayList<>();
    private Context context;
    private boolean suspended;

    ReportingSchedules(MainHook module, String pkg, Resume resume) {
        this.module = module;
        this.pkg = pkg;
        this.resume = resume;
        module.onReportingChanged(() -> handler.post(this::update));
    }

    void attach(Context context) {
        this.context = context.getApplicationContext();
        if (Looper.myLooper() == handler.getLooper()) update();
        else handler.post(this::update);
    }

    void update() {
        if (context == null) return;
        if (module.reportingBlocked()) {
            suspended = true;
            cancel();
        } else if (suspended) {
            try {
                resume.run(context);
                JobScheduler jobs = context.getSystemService(JobScheduler.class);
                if (jobs != null) {
                    for (JobInfo job : cancelledJobs) {
                        JobInfo current = jobs.getPendingJob(job.getId());
                        if (current != null && !current.getService().equals(job.getService())) {
                            module.err(pkg + " reporting job ID occupied: " + job.getId(), new IllegalStateException());
                            continue;
                        }
                        if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) {
                            throw new IllegalStateException("Job restoration failed: " + job.getId());
                        }
                    }
                }
                for (ComponentName service : stoppedServices) context.startService(new Intent().setComponent(service));
                cancelledJobs.clear();
                stoppedServices.clear();
                suspended = false;
                module.info(pkg + " reporting schedules restored");
            } catch (ReflectiveOperationException | RuntimeException error) {
                module.err(pkg + " restore reporting schedules", error);
            }
        }
    }

    private void cancel() {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        int alarms = 0;
        if (manager != null) {
            for (Alarm target : alarms(pkg)) {
                try {
                    int flags = PendingIntent.FLAG_NO_CREATE | target.flags;
                    PendingIntent token = target.service
                            ? PendingIntent.getService(context, target.request, target.intent, flags)
                            : PendingIntent.getBroadcast(context, target.request, target.intent, flags);
                    if (token != null) {
                        manager.cancel(token);
                        alarms++;
                    }
                } catch (RuntimeException error) {
                    module.err(pkg + " cancel reporting alarm", error);
                }
            }
        }
        int count = 0;
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs != null) {
            for (JobInfo job : jobs.getAllPendingJobs()) {
                if (pkg.equals(job.getService().getPackageName()) && ReportingTargets.blocks(job.getService())) {
                    cancelledJobs.removeIf(old -> old.getId() == job.getId());
                    cancelledJobs.add(job);
                    jobs.cancel(job.getId());
                    count++;
                }
            }
        }
        int services = 0;
        if (ReportingTargets.OLC.equals(pkg)) {
            try {
                PackageInfo info = context.getPackageManager().getPackageInfo(pkg, PackageManager.GET_SERVICES);
                if (info.services != null) {
                    for (ServiceInfo service : info.services) {
                        ComponentName component = new ComponentName(pkg, service.name);
                        if (!ReportingTargets.blocks(component)) continue;
                        if (context.stopService(new Intent().setComponent(component))) {
                            if (!"android.permission.BIND_JOB_SERVICE".equals(service.permission)
                                    && !stoppedServices.contains(component)) stoppedServices.add(component);
                            services++;
                        }
                    }
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException error) {
                module.err(pkg + " stop reporting services", error);
            }
        }
        module.info(pkg + " reporting cancellation alarms=" + alarms + " jobs=" + count + " services=" + services);
    }

    static List<Alarm> alarms(String pkg) {
        List<Alarm> result = new ArrayList<>();
        if (ReportingTargets.REG.equals(pkg)) {
            for (String action : new String[]{
                    "cn.richinfo.dmyk.action.APPINFO", "cn.richinfo.dmyk.action.APPINFO_RETRY",
                    "cn.richinfo.dmyk.action.HEARTBEAT", "cn.richinfo.dmyk.action.HEARTBEAT_RETRY",
                    "cn.richinfo.dmyk.action.REGISITER_RETRY", "cn.richinfo.dmyk.action.SNAPSHOT_RETRY",
                    "android.dmyk.action.ACTION_NETWORK_COLLECT", "android.dmyk.action.ACTION_NET_SPEED_COLLECT",
                    "android.dmyk.action.ACTION_LOCK_QUERY_RETRY"}) {
                result.add(new Alarm(new Intent(action).setPackage(pkg), 0, PendingIntent.FLAG_MUTABLE, false));
            }
        } else if (ReportingTargets.CT.equals(pkg)) {
            result.add(broadcast(pkg, null, null, 0));
            for (int slot = 0; slot < 2; slot++) {
                result.add(broadcast(pkg, "oppo.intent.action.ims_regist", "slotId" + slot, 0));
                result.add(broadcast(pkg, "oplus.intent.action.satellite_regist_delay", "slotId" + slot, 0));
                result.add(broadcast(pkg, "oplus.intent.action.ims_sms_period_retry_action", null, 1001 + slot));
            }
            for (String action : new String[]{"oplus.intent.action.ims_sms1_retry_action",
                    "oplus.intent.action.ims_sms2_retry_action", "oplus.intent.action.satellite_sms_retry_action_0",
                    "oplus.intent.action.satellite_sms_retry_action_1"}) {
                result.add(new Alarm(new Intent(action), 1000, PendingIntent.FLAG_IMMUTABLE, false));
            }
            String[] actions = {"wifi_tablet_heartbeat", "wifi_tablet_retry", "wifi_tablet_delay"};
            for (int i = 0; i < actions.length; i++) {
                result.add(broadcast(pkg, "oplus.intent.action." + actions[i], null, 2000 + i));
            }
        } else if (ReportingTargets.OLC.equals(pkg)) {
            result.add(new Alarm(new Intent().setComponent(new ComponentName(pkg,
                    "com.oplus.olc.service.AlarmService")), 0, PendingIntent.FLAG_IMMUTABLE, true));
        }
        return result;
    }

    private static Alarm broadcast(String pkg, String action, String identifier, int request) {
        return new Alarm(new Intent(action).setClassName(pkg, pkg + ".RegisterReceiver")
                .setIdentifier(identifier), request, PendingIntent.FLAG_IMMUTABLE, false);
    }
}
