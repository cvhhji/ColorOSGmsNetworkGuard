package com.gms.networkguard;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;

final class RuleDiagnostics {
    Boolean installed;
    Boolean enabled;
    Boolean scoped;
    Boolean running;
    boolean oldProcess;
    Integer mask;

    static Map<String, RuleDiagnostics> collect(Context context, XposedService service) {
        List<String> scope = null;
        List<HookedTarget> targets = null;
        Integer mask = null;
        if (service != null) {
            try {
                scope = service.getScope();
                targets = service.getRunningTargets();
                mask = Feature.readMask(service.getRemotePreferences(Feature.PREFERENCES));
            } catch (RuntimeException ignored) {
            }
        }
        Map<String, RuleDiagnostics> result = new LinkedHashMap<>();
        for (String pkg : HookStatus.TARGETS.keySet()) {
            RuleDiagnostics state = new RuleDiagnostics();
            state.mask = mask;
            if (scope != null) state.scoped = scope.contains(pkg);
            try {
                ApplicationInfo app = context.getPackageManager().getApplicationInfo("system".equals(pkg) ? "android" : pkg,
                        PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_UNINSTALLED_PACKAGES);
                state.installed = (app.flags & ApplicationInfo.FLAG_INSTALLED) != 0;
                state.enabled = app.enabled;
                int enabledSetting = context.getPackageManager().getApplicationEnabledSetting(app.packageName);
                if (enabledSetting != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                    state.enabled = enabledSetting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
                if (targets != null) {
                    state.running = false;
                    for (HookedTarget target : targets) {
                        String process = target.getProcessName();
                        if (target.getUid() != app.uid || !matchesProcess(pkg, app.processName, process)) continue;
                        state.running = true;
                        state.oldProcess |= target.getLoadedVersionCode() > 0
                                && target.getLoadedVersionCode() != BuildConfig.VERSION_CODE;
                    }
                }
            } catch (PackageManager.NameNotFoundException error) {
                state.installed = false;
            } catch (RuntimeException ignored) {
            }
            result.put(pkg, state);
        }
        return result;
    }

    static boolean matchesProcess(String pkg, String declared, String process) {
        if (process == null) return false;
        return process.equals(declared) || process.equals(pkg) || process.startsWith(pkg + ":")
                || process.startsWith(pkg + ".") || "system".equals(pkg) && "system_server".equals(process);
    }

    int explanation(String target, RuleStatus state) {
        if (Boolean.FALSE.equals(installed)) return R.string.rule_reason_absent;
        if (Boolean.FALSE.equals(enabled)) return R.string.rule_reason_disabled;
        if (!state.current) {
            if (Boolean.FALSE.equals(scoped)) return R.string.rule_reason_scope;
            if (state.previous || oldProcess) return R.string.rule_reason_old;
            if (Boolean.FALSE.equals(running)) return R.string.rule_reason_not_running;
            if (Boolean.TRUE.equals(running)) return R.string.rule_reason_delivery;
            return R.string.rule_reason_unknown;
        }
        if (!state.loaded) return state.errors > 0 ? R.string.rule_reason_error : R.string.rule_reason_system_only;
        if (mask != null && (mask & controls(target)) == 0) return R.string.rule_reason_switch_off;
        if (state.errors > 0) return R.string.rule_reason_error;
        if ("com.oplus.battery".equals(target)) return R.string.rule_reason_zero_network;
        if (ReportingTargets.PACKAGES.contains(target) || MainHook.SYSTEM_HELPER.equals(target))
            return R.string.rule_reason_zero_reporting;
        if ("com.android.phone".equals(target) || "com.oplus.securitypermission".equals(target))
            return R.string.rule_reason_zero_settings;
        if ("com.android.incallui".equals(target) || HookStatus.TELECOM.equals(target))
            return R.string.rule_reason_zero_calls;
        if (MainHook.PACKAGE_INSTALLER.equals(target) || MainHook.PERMISSION_CONTROLLER.equals(target))
            return R.string.rule_reason_zero_flags;
        return R.string.rule_reason_zero;
    }

    private static int controls(String target) {
        if ("system".equals(target)) return Feature.ALL;
        if ("com.oplus.battery".equals(target)) return Feature.GOOGLE_NETWORK.bit;
        if (ReportingTargets.PACKAGES.contains(target) || MainHook.SYSTEM_HELPER.equals(target)) return Feature.BLOCK_REPORTING.bit;
        if ("com.android.phone".equals(target) || "com.oplus.securitypermission".equals(target)) return Feature.HIDE_FRAUD_ENTRIES.bit;
        if ("com.android.incallui".equals(target) || MainHook.PM.equals(target) || MainHook.BLACKLIST.equals(target))
            return Feature.ANTI_FRAUD.bit | Feature.HIDE_FRAUD_ENTRIES.bit;
        return Feature.ANTI_FRAUD.bit;
    }
}
