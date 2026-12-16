package com.gms.networkguard;

import android.app.Application;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Message;
import android.telephony.SmsManager;

import org.json.JSONObject;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import io.github.libxposed.api.XposedInterface.Hooker;

final class ReportingHooks {
    private final MainHook module;
    private final String pkg;
    private int count;

    ReportingHooks(MainHook module, String pkg) {
        this.module = module;
        this.pkg = pkg;
    }

    void install(ClassLoader loader) {
        select(loader, "android.app.JobSchedulerImpl", method -> method.getName().equals("schedule")
                && method.getReturnType() == int.class && Arrays.equals(method.getParameterTypes(),
                new Class<?>[]{JobInfo.class}), chain -> {
            JobInfo job = (JobInfo) chain.getArg(0);
            if (job != null && pkg.equals(job.getService().getPackageName()) && ReportingTargets.blocks(job.getService())) {
                return JobScheduler.RESULT_FAILURE;
            }
            return chain.proceed();
        });
        if (ReportingTargets.REG.equals(pkg)) reg(loader);
        else if (ReportingTargets.CT.equals(pkg)) ct(loader);
        else if (ReportingTargets.OLC.equals(pkg)) olc(loader);
        module.info(pkg + " reporting hooks=" + count);
    }

    private void reg(ClassLoader loader) {
        for (String receiver : new String[]{"com.dmyk.android.telephony.OppoReceiver",
                "com.dmyk.android.telephony.OppoDMReceiver", "com.dmyk.android.telephony.DMReceiver",
                "cn.richinfo.dm.receiver.DMBroadCastReceiver", "cn.richinfo.dm.receiver.DynamicBroadcast"}) {
            install(loader, receiver, "onReceive", void.class, blocked(receiver, chain -> null), Context.class, Intent.class);
        }
        for (String name : new String[]{"e", "i", "j", "c"}) {
            install(loader, "o.k", name, void.class, blocked("SDK initialization and listeners " + name,
                    chain -> null), Context.class);
        }
        install(loader, "cn.richinfo.dm.DMSDK", "init", void.class,
                blocked("SDK startup", chain -> null), Application.class);
        select(loader, "cn.richinfo.dm.DMController", method -> method.getName().startsWith("on")
                && method.getReturnType() == void.class, chain -> null);
        Set<String> writes = new HashSet<>(Arrays.asList("insertAppInfo", "insertBatteryInfo", "insertLockDevInfo",
                "insertNetSpeedInfo", "insertNetworkInfo", "insertPreinstallInfo", "insertTimeRelatedTrafficRecord",
                "insertWifiInfo", "updateAllAppInfo", "updateAppUseInfo", "updateBluetoothInfo"));
        select(loader, "cn.richinfo.dm.db.DbManager", method -> writes.contains(method.getName())
                && method.getReturnType() == void.class, chain -> null);
        select(loader, "cn.richinfo.dm.util.DMDeviceInfoCollection", method -> Modifier.isStatic(method.getModifiers())
                && Modifier.isPublic(method.getModifiers()) && method.getReturnType() == String.class, chain -> "");
        install(loader, "cn.richinfo.dm.provider.DMProvider", "call", Bundle.class,
                collectionProvider(), String.class, String.class, Bundle.class);
        select(loader, "cn.richinfo.dm.util.AlarmManagerUtil", method -> method.getName().equals("setAlarm")
                && method.getReturnType() == void.class, chain -> null);
        try {
            Class<?> request = Class.forName("com.android.volley.Request", false, loader);
            Class<?> response = Class.forName("com.android.volley.toolbox.HttpResponse", false, loader);
            install(loader, "com.android.volley.toolbox.HurlStack", "executeRequest", response,
                    blocked("HTTP transport", chain -> { throw new IOException("Reporting disabled"); }), request, Map.class);
        } catch (Throwable error) {
            module.err(pkg + " HTTP transport", error);
        }
        lifecycle(loader, "com.dmyk.android.telephony.DMApplication", context -> {
            invoke(loader, "o.k", "i", null, new Class<?>[]{Context.class}, context);
            invoke(loader, "o.k", "j", null, new Class<?>[]{Context.class}, context);
            invoke(loader, "o.k", "e", null, new Class<?>[]{Context.class}, context);
        });
    }

    private void ct(ClassLoader loader) {
        install(loader, ReportingTargets.CT + ".RegisterReceiver", "onReceive", void.class,
                blocked("registration receiver", chain -> null), Context.class, Intent.class);
        install(loader, ReportingTargets.CT + ".RegisterReceiver$a", "onCellInfoChanged", void.class,
                blocked("cell information callback", chain -> null), List.class);
        install(loader, ReportingTargets.CT + ".RegisterApplication", "b", void.class,
                blocked("cell information cache", chain -> null), int.class, String.class);
        for (String worker : new String[]{"r.i", "u.d"}) {
            install(loader, worker, "run", void.class, blocked("registration worker " + worker, chain -> null));
        }
        for (String service : ReportingTargets.CT_SERVICES) {
            String worker = service + (service.contains("Satellite") ? "$d" : "$b");
            install(loader, worker, "run", void.class, blocked("SMS registration timer", chain -> null));
            install(loader, service, "onStart", void.class, blocked("SMS registration service", chain -> null),
                    Intent.class, int.class);
        }
        select(loader, SmsManager.class.getName(), method -> method.getName().equals("sendDataMessage")
                && method.getReturnType() == void.class, chain -> null);
        Set<String> alarms = new HashSet<>(Arrays.asList("a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "o"));
        select(loader, "t.a", method -> alarms.contains(method.getName()) && method.getReturnType() == void.class,
                chain -> null);
        install(loader, "u.b", "a", void.class, blocked("tablet alarm", chain -> null),
                Context.class, String.class, int.class, long.class, Bundle.class);
        select(loader, "s.c", method -> (method.getName().equals("b") || method.getName().equals("e"))
                && method.getReturnType() == void.class, chain -> null);
        install(loader, "t.j", "c", JSONObject.class, failedHttp(), String.class, byte[].class);
        install(loader, "u.a", "c", JSONObject.class, failedHttp(), String.class);
        lifecycle(loader, ReportingTargets.CT + ".RegisterApplication", context -> {
            boolean tablet = (Boolean) invoke(loader, "t.u", "c", null, new Class<?>[]{Context.class}, context);
            if (tablet) {
                invoke(loader, "u.b", "a", null, new Class<?>[]{Context.class, String.class, int.class, long.class, Bundle.class},
                        context, "oplus.intent.action.wifi_tablet_delay", 2002, 10000L, null);
            } else {
                invoke(loader, "t.a", "g", null, new Class<?>[]{Context.class, int.class, int.class, int.class}, context, 1, 10, 1);
                for (int slot = 0; slot < 2; slot++) {
                    invoke(loader, "t.a", "i", null, new Class<?>[]{Context.class, int.class, String.class, boolean.class},
                            context, slot, "oppo.intent.action.ims_regist", false);
                }
            }
        });
    }

    private void olc(ClassLoader loader) {
        install(loader, "com.oplus.olc.OlcApplication", "n", void.class,
                blocked("daily alarm", chain -> null), Context.class);
        install(loader, "com.oplus.olc.OlcApplication", "h", void.class,
                blocked("process statistics", chain -> null), Context.class);
        for (String name : new String[]{"d", "e"}) {
            install(loader, "i3.q", name, void.class, blocked("device identifiers", chain -> null), Context.class);
        }
        install(loader, "y2.d", "i", void.class, blocked("DCS worker message", chain -> null), int.class, Intent.class);
        install(loader, "t2.b", "f", void.class, blocked("diagnostic task", chain -> null), int.class, Bundle.class);
        install(loader, "t2.b", "g", void.class, blocked("delayed diagnostic task", chain -> null),
                int.class, Bundle.class, long.class);
        install(loader, "o1.i", "handleMessage", void.class, chain -> {
            Message message = (Message) chain.getArg(0);
            if (module.reportingBlocked() && message != null && message.what != 101) {
                module.info("blocked OLC collection message " + message.what);
                return null;
            }
            return chain.proceed();
        }, Message.class);
        install(loader, "com.oplus.olc.logcollection.LogCollector", "d", void.class,
                blocked("log collection", chain -> null));
        Set<String> requests = new HashSet<>(Arrays.asList("raiseException", "sendEvent", "uploadSpecifiedFiles"));
        select(loader, ReportingTargets.BOOT_SERVICE + "$a", method -> requests.contains(method.getName())
                && method.getReturnType() == int.class, chain -> -1);
        install(loader, ReportingTargets.BOOT_SERVICE, "b", void.class, bootSignal());
        lifecycle(loader, "com.oplus.olc.OlcApplication", context -> {
            invoke(loader, "com.oplus.olc.OlcApplication", "k", context, new Class<?>[]{});
            invoke(loader, "y2.d", "f", null, new Class<?>[]{Context.class}, context);
            Object worker = invoke(loader, "y2.d", "c", null, new Class<?>[]{});
            invoke(loader, "y2.d", "h", worker, new Class<?>[]{int.class}, 2);
            invoke(loader, "t2.b", "d", null, new Class<?>[]{Context.class}, context);
        });
    }

    private void lifecycle(ClassLoader loader, String application, ReportingSchedules.Resume resume) {
        ReportingSchedules schedules = new ReportingSchedules(module, pkg, resume);
        install(loader, application, "onCreate", void.class, chain -> {
            Object result = chain.proceed();
            if (pkg.equals(Application.getProcessName())) schedules.attach((Context) chain.getThisObject());
            return result;
        });
    }

    Hooker collectionProvider() {
        return chain -> {
            if (!module.reportingBlocked() || !"cn.richinfo.dmyk.method.collectData".equals(chain.getArg(0))) {
                return chain.proceed();
            }
            module.info("blocked RegService external collection request");
            Bundle result = new Bundle();
            result.putInt("extra_request_code", -1);
            result.putString("extra_request_msg", "Reporting disabled");
            return result;
        };
    }

    Hooker bootSignal() {
        return chain -> {
            Object result = chain.proceed();
            module.info("preserved OLC boot service registration and success signal");
            return result;
        };
    }

    private Hooker failedHttp() {
        return blocked("HTTP registration", chain -> new JSONObject().put("Status Code", 300));
    }

    Hooker blocked(String operation, Hooker hooker) {
        return module.guard(Feature.BLOCK_REPORTING, chain -> {
            module.info("blocked " + pkg + " reporting " + operation);
            return hooker.intercept(chain);
        });
    }

    private void install(ClassLoader loader, String owner, String name, Class<?> result, Hooker hooker, Class<?>... args) {
        try {
            Method method = Class.forName(owner, false, loader).getDeclaredMethod(name, args);
            if (!SystemHelperHooks.signature(method, result, args)) throw new NoSuchMethodException(method.toString());
            hook(method, hooker);
        } catch (Throwable error) {
            module.err(pkg + " " + owner + "#" + name, error);
        }
    }

    private void select(ClassLoader loader, String owner, Predicate<Method> predicate, Hooker hooker) {
        try {
            int found = 0;
            for (Method method : Class.forName(owner, false, loader).getDeclaredMethods()) {
                if (predicate.test(method)) {
                    hook(method, blocked(owner + "#" + method.getName(), hooker));
                    found++;
                }
            }
            if (found == 0) throw new NoSuchMethodException(owner);
        } catch (Throwable error) {
            module.err(pkg + " " + owner, error);
        }
    }

    private void hook(Method method, Hooker hooker) {
        module.rule(method).setId("block-reporting-" + method.getDeclaringClass().getName() + "-"
                + method.getName() + "-" + Integer.toHexString(method.toGenericString().hashCode())).intercept(hooker);
        count++;
    }

    private static Object invoke(ClassLoader loader, String owner, String name, Object target, Class<?>[] types, Object... args)
            throws ReflectiveOperationException {
        Method method = Class.forName(owner, false, loader).getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(target, args);
    }
}
