package com.gms.networkguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class HookStatus {
    static final Uri URI = Uri.parse("content://com.gms.networkguard.hookstatus");
    static final String REQUEST = "com.gms.networkguard.REQUEST_STATUS";
    static final String TELECOM = "com.android.server.telecom";
    static final Map<String, String> TARGETS = new LinkedHashMap<>();
    private static final Pattern HOOKS = Pattern.compile("\\bhooks=(\\d+)");
    private final Map<String, Bundle> reports = new LinkedHashMap<>();
    private String process;
    private String origin;
    private boolean pending;
    private boolean registered;
    private final long started = SystemClock.elapsedRealtime();
    private long sequence;

    static {
        TARGETS.put("system", "系统框架");
        TARGETS.put(ReportingTargets.REG, "RegService");
        TARGETS.put(ReportingTargets.CT, "CTAutoRegist");
        TARGETS.put(ReportingTargets.OLC, "OLC");
        TARGETS.put(MainHook.SYSTEM_HELPER, "SystemHelper");
        TARGETS.put(MainHook.PM, "手机管家");
        TARGETS.put(MainHook.SECURITY_GUARD, "安全守护");
        TARGETS.put(MainHook.SAFE_CENTER, "安全中心");
        TARGETS.put(MainHook.BLACKLIST, "骚扰拦截");
        TARGETS.put(MainHook.NUMBER_RECOGNITION, "号码识别");
        TARGETS.put("com.android.phone", "电话");
        TARGETS.put("com.android.incallui", "通话界面");
        TARGETS.put("com.android.server.telecom", "通话服务");
        TARGETS.put("com.oplus.battery", "电池");
        TARGETS.put("com.oplus.securitypermission", "权限管理");
        TARGETS.put(MainHook.PERMISSION_CONTROLLER, "权限控制器");
        TARGETS.put(MainHook.PACKAGE_INSTALLER, "软件包安装器");
    }

    synchronized void start(String process) {
        this.process = process;
        if ("system".equals(process) || "system_server".equals(process)) origin = "system";
        else {
            for (String pkg : TARGETS.keySet()) {
                if (process.equals(pkg) || process.startsWith(pkg + ":") || process.startsWith(pkg + ".")) {
                    origin = pkg;
                    break;
                }
            }
        }
    }

    synchronized void packageReady(String pkg) {
        if (origin == null && TARGETS.containsKey(pkg)) origin = pkg;
    }

    synchronized void record(String message, Throwable error) {
        if (origin == null) return;
        Matcher matcher = HOOKS.matcher(message);
        boolean loaded = false;
        while (matcher.find()) {
            if (Long.parseLong(matcher.group(1)) > 0) loaded = true;
        }
        loaded |= message.contains("hooks ready") || message.contains("cache hook ready");
        boolean hit = message.startsWith("blocked ") || message.startsWith("prevent ") || message.startsWith("prevented ")
                || message.startsWith("disabled Android call-protection flag ")
                || message.startsWith("hidden anti-fraud preference ")
                || message.startsWith("excluded anti-fraud InCallService ");
        if (!loaded && !hit && error == null) return;
        sequence++;
        String target = "system".equals(origin) && (message.startsWith("Telecom ")
                || message.startsWith("blocked Telecom ") || message.startsWith("prevented Telecom ")) ? TELECOM : origin;
        if (hit) {
            for (String pkg : TARGETS.keySet()) {
                if (message.contains(pkg + "/") || message.startsWith("blocked " + pkg + " reporting ")) {
                    target = pkg;
                    break;
                }
            }
        }
        if (loaded || error != null) {
            Bundle report = report(target);
            report.putBoolean("loaded", report.getBoolean("loaded") || loaded);
            if (error != null) {
                report.putLong("errors", report.getLong("errors") + 1);
                String text = message + " · " + error.getClass().getSimpleName();
                report.putString("error", text.substring(0, Math.min(240, text.length())));
            }
            report.putLong("sequence", sequence);
        }
        if (hit) {
            Bundle report = report(target);
            report.putLong("hits", report.getLong("hits") + 1);
            report.putLong("sequence", sequence);
        }
        requestFlush();
    }

    private Bundle report(String target) {
        return reports.computeIfAbsent(target, value -> {
            Bundle report = new Bundle();
            report.putString("target", target);
            report.putString("origin", origin);
            report.putString("process", process);
            report.putInt("pid", Process.myPid());
            report.putLong("started", started);
            report.putInt("code", BuildConfig.VERSION_CODE);
            report.putString("version", BuildConfig.VERSION_NAME);
            return report;
        });
    }

    synchronized ArrayList<Bundle> snapshot() {
        ArrayList<Bundle> result = new ArrayList<>();
        for (Bundle report : reports.values()) result.add(new Bundle(report));
        return result;
    }

    synchronized void requestFlush() {
        if (pending || origin == null || Looper.getMainLooper() == null) return;
        pending = true;
        new Handler(Looper.getMainLooper()).postDelayed(() -> new Thread(this::flush, "GmsGuardStatus").start(), 3000);
    }

    private void flush() {
        synchronized (this) { pending = false; }
        Context context = MainHook.currentContext();
        if (context == null) return;
        try {
            synchronized (this) {
                if (!registered) {
                    context.registerReceiver(new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context owner, Intent intent) {
                            if (REQUEST.equals(intent.getAction())) requestFlush();
                        }
                    }, new IntentFilter(REQUEST), "com.gms.networkguard.permission.REQUEST_STATUS", null,
                            Build.VERSION.SDK_INT >= 33 ? Context.RECEIVER_EXPORTED : 0);
                    registered = true;
                }
            }
            ArrayList<Bundle> records = snapshot();
            if (records.isEmpty()) return;
            Bundle payload = new Bundle();
            payload.putParcelableArrayList("records", records);
            context.getContentResolver().call(URI, "report", null, payload);
        } catch (RuntimeException ignored) {
        }
    }
}
