package com.gms.networkguard;

import android.content.ComponentName;
import android.content.Intent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface.Hooker;

final class ReportingServiceHooks {
    private final MainHook module;
    private final ThreadLocal<Integer> starts = ThreadLocal.withInitial(() -> 0);

    ReportingServiceHooks(MainHook module) {
        this.module = module;
    }

    void install(ClassLoader loader) {
        int count = 0;
        try {
            Class<?> owner = Class.forName("com.android.server.am.ActiveServices", false, loader);
            Class<?> result = Class.forName(owner.getName() + "$ServiceLookupResult", false, loader);
            Field record = result.getDeclaredField("record");
            Field name = record.getType().getDeclaredField("name");
            if (name.getType() != ComponentName.class) throw new NoSuchFieldException("ServiceRecord.name");
            record.setAccessible(true);
            name.setAccessible(true);
            int requests = 0;
            for (Method method : owner.getDeclaredMethods()) {
                if (!module.hasIntentParameter(method) || !((method.getName().equals("startServiceLocked")
                        && method.getReturnType() == ComponentName.class)
                        || (method.getName().equals("bindServiceLocked") && method.getReturnType() == int.class))) continue;
                module.rule(method).setId("reporting-service-request-" + method.getName() + "-" + method.getParameterCount())
                        .intercept(module.guard(Feature.BLOCK_REPORTING, chain -> {
                            int depth = starts.get();
                            starts.set(depth + 1);
                            try {
                                return chain.proceed();
                            } finally {
                                if (depth == 0) starts.remove();
                                else starts.set(depth);
                            }
                        }));
                requests++;
            }
            if (requests == 0) throw new NoSuchMethodException("ActiveServices service requests");
            Hooker lookup = lookup(record, name);
            for (Method method : owner.getDeclaredMethods()) {
                if (!method.getName().equals("retrieveServiceLocked")
                        || method.getReturnType() != result || !module.hasIntentParameter(method)) continue;
                module.rule(method).setId("block-reporting-service-" + method.getParameterCount())
                        .intercept(chain -> starts.get() > 0 ? lookup.intercept(chain) : chain.proceed());
                count++;
            }
            if (count == 0) throw new NoSuchMethodException("ActiveServices.retrieveServiceLocked");
            module.info("reporting service start/bind hooks=" + requests);
        } catch (Throwable error) {
            module.err("reporting service lookup", error);
        }
        module.info("reporting service lookup hooks=" + count);
    }

    Hooker lookup(Field record, Field name) {
        return module.guard(Feature.BLOCK_REPORTING, chain -> {
            Intent intent = module.firstIntent(chain.getArgs().toArray());
            if (intent != null && blocked(intent.getComponent())) return null;
            Object result = chain.proceed();
            Object service = result == null ? null : record.get(result);
            if (service != null && blocked((ComponentName) name.get(service))) return null;
            return result;
        });
    }

    private boolean blocked(ComponentName component) {
        if (!ReportingTargets.blocks(component)) return false;
        module.info("blocked reporting service " + component.flattenToShortString());
        return true;
    }
}
