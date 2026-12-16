package com.gms.networkguard;

import android.content.Context;
import android.os.Binder;
import android.os.Process;

import java.lang.reflect.Method;
import java.util.Arrays;

import io.github.libxposed.api.XposedInterface.Hooker;

final class RegServiceVisibilityHooks {
    private final MainHook module;

    RegServiceVisibilityHooks(MainHook module) {
        this.module = module;
    }

    void install(ClassLoader loader) {
        try {
            Class<?> owner = Class.forName("com.android.server.pm.OplusPackageManagerServiceEx", false, loader);
            Method method = owner.getDeclaredMethod("needHideApp", String.class, boolean.class, boolean.class);
            if (method.getReturnType() != boolean.class) throw new NoSuchMethodException(method.toGenericString());
            module.hook(method).setId("regservice-management-visibility").intercept(visibilityHook());
            module.info("RegService management visibility hooks=1");
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable error) {
            module.err("RegService management visibility", error);
        }
    }

    Hooker visibilityHook() {
        return chain -> {
            if (!ReportingTargets.REG.equals(chain.getArg(0))) return chain.proceed();
            int uid = Binder.getCallingUid();
            if (managementCaller(uid, null)) return false;
            Context context = MainHook.currentContext();
            if (context != null && managementCaller(uid, context.getPackageManager().getPackagesForUid(uid))) return false;
            return chain.proceed();
        };
    }

    static boolean managementCaller(int uid, String[] packages) {
        if (uid == Process.ROOT_UID || uid == Process.SHELL_UID) return true;
        return packages != null && Arrays.stream(packages).anyMatch(pkg ->
                "org.lsposed.manager".equals(pkg) || "com.gms.networkguard".equals(pkg));
    }
}
