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
        int hooks = 0;
        int deoptimized = 0;
        try {
            Class<?> owner = Class.forName("com.android.server.pm.OplusPackageManagerServiceEx", false, loader);
            Method method = owner.getDeclaredMethod("needHideApp", String.class, boolean.class, boolean.class);
            if (method.getReturnType() != boolean.class) throw new NoSuchMethodException(method.toGenericString());
            module.rule(method).setId("regservice-management-visibility").intercept(visibilityHook());
            hooks++;
            Class<?> extension = Class.forName("com.android.server.pm.PackageManagerServiceExtImpl", false, loader);
            for (String name : new String[]{"filterPackageInComputerEngineGIPB", "filterApplicationInfoInGIALI"}) {
                Method filter = extension.getDeclaredMethod(name, String.class, boolean.class);
                if (filter.getReturnType() != boolean.class) throw new NoSuchMethodException(filter.toGenericString());
                module.rule(filter).setId("regservice-management-" + name).intercept(visibilityHook());
                hooks++;
                if (module.deoptimize(filter)) deoptimized++;
            }
            Class<?> computer = Class.forName("com.android.server.pm.ComputerEngine", false, loader);
            for (Method caller : computer.getDeclaredMethods()) {
                if (enumerationCaller(caller) && module.deoptimize(caller)) deoptimized++;
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable error) {
            module.err("RegService management visibility", error);
        }
        module.info("RegService management visibility hooks=" + hooks + " deoptimized=" + deoptimized);
    }

    Hooker visibilityHook() {
        return chain -> {
            if (!ReportingTargets.REG.equals(chain.getArg(0))) return chain.proceed();
            int uid = Binder.getCallingUid();
            if (managementCaller(uid, null) || localSystemQuery(uid, Binder.getCallingPid(), Process.myPid())) {
                module.info("RegService management visibility allowed uid=" + uid);
                return false;
            }
            Context context = MainHook.currentContext();
            if (context != null && managementCaller(uid, context.getPackageManager().getPackagesForUid(uid))) {
                module.info("RegService management visibility allowed uid=" + uid);
                return false;
            }
            return chain.proceed();
        };
    }

    static boolean localSystemQuery(int uid, int callingPid, int ownPid) {
        return uid == Process.SYSTEM_UID && callingPid == ownPid;
    }

    static boolean enumerationCaller(Method method) {
        String name = method.getName();
        Class<?>[] params = method.getParameterTypes();
        return "getInstalledPackages".equals(name) && Arrays.equals(params, new Class<?>[]{long.class, int.class})
                || "getInstalledPackagesBody".equals(name) && Arrays.equals(params, new Class<?>[]{long.class, int.class, int.class})
                || "getInstalledApplications".equals(name)
                && Arrays.equals(params, new Class<?>[]{long.class, int.class, int.class, boolean.class});
    }

    static boolean managementCaller(int uid, String[] packages) {
        if (uid == Process.ROOT_UID || uid == Process.SHELL_UID) return true;
        return packages != null && Arrays.stream(packages).anyMatch(pkg ->
                "org.lsposed.manager".equals(pkg) || "com.gms.networkguard".equals(pkg));
    }
}
