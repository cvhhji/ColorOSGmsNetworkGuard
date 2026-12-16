package com.gms.networkguard;

import android.content.ComponentName;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

final class ReportingTargets {
    static final String REG = "com.coloros.regservice";
    static final String CT = "com.oppo.ctautoregist";
    static final String OLC = "com.oplus.olc";
    static final String BOOT_SERVICE = "com.oplus.olc.service.OlcService";
    static final Set<String> PACKAGES = new HashSet<>(Arrays.asList(REG, CT, OLC));
    static final Set<String> REG_SERVICES = new HashSet<>(Arrays.asList(
            "cn.richinfo.dm.service.DMService",
            "com.dmyk.android.telephony.NetworkReadyJobService",
            "com.dmyk.android.telephony.ElevatingBucketService"));
    static final Set<String> CT_SERVICES = new HashSet<>(Arrays.asList(
            CT + ".ImsSmsSim1RegisterService", CT + ".ImsSmsSim2RegisterService",
            CT + ".SatelliteSmsSim1RegisterService", CT + ".SatelliteSmsSim2RegisterService"));

    static boolean blocks(ComponentName component) {
        if (component == null) return false;
        String pkg = component.getPackageName();
        String name = component.getClassName();
        if (name.startsWith(".")) name = pkg + name;
        if (OLC.equals(pkg)) return !BOOT_SERVICE.equals(name);
        if (REG.equals(pkg)) return REG_SERVICES.contains(name);
        return CT.equals(pkg) && CT_SERVICES.contains(name);
    }
}
