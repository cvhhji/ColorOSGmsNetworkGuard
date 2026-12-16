package com.gms.networkguard;

import android.content.Context;
import android.os.Bundle;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface.Hooker;

final class OplusAntiFraudHooks {
    static final String[] PHONE_KEYS = {"oplus_ai_voice_detect", "voice_anti_fraud_detect"};
    static final String[] MANAGER_301 = {"q", "r", "H", "y0", "s", "D"};
    private static final String[] MANAGER_LEGACY = {
            "isAIVoiceDetectSupport", "isAiFraudDetectSupport", "isDeepfakeFaceDetectSupport",
            "isIntelligentAntiFraudFullySupported", "isSupportAntiFraudSequence",
            "isSupportCrossSceneFraud", "isSupportSecurePayFraudSeq", "isAiVoiceSwitchOn",
            "isAntiFraudSeqSwitchOn", "isSmartAntiFraudSwitchOn", "isFraudReportSupport"
    };
    private final MainHook module;
    private final Map<Object, Boolean> hidden = Collections.synchronizedMap(new WeakHashMap<>());

    OplusAntiFraudHooks(MainHook module) {
        this.module = module;
    }

    void phoneManager(ClassLoader loader) {
        Class<?> owner = profile(loader, "o32", "com.oplus.phonemanager.common.feature.FeatureOption");
        int count = 0;
        if (owner != null) {
            for (String name : owner.getName().equals("o32") ? MANAGER_301 : MANAGER_LEGACY) {
                count += install(owner, name, boolean.class, MainHook.phoneManagerFeatureControl(name), false);
            }
            if (owner.getName().equals("o32")) {
                Class<?> link = profile(loader, "com.oplus.phonemanager.common.feature.UtfsFeature");
                if (link != null) {
                    count += install(link, "a", boolean.class, Feature.ANTI_FRAUD, false);
                    count += install(link, "b", boolean.class, Feature.ANTI_FRAUD, false);
                }
                Class<?> scan = profile(loader,
                        "com.oplus.phonemanager.examination.scanmodule.AiFraudDetectScanable");
                if (scan != null) {
                    count += install(scan, "isEnable", boolean.class, Feature.HIDE_FRAUD_ENTRIES, false);
                    count += install(scan, "canSendNotification", boolean.class,
                            Feature.HIDE_FRAUD_ENTRIES, false, Context.class);
                }
            }
        }
        module.info("PhoneManager anti-fraud hooks=" + count
                + " profile=" + (owner == null ? "missing" : owner.getName()));
    }

    void phoneSettings(ClassLoader loader) {
        Class<?> owner = profile(loader, "com.android.phone.OplusCallFeaturesSetting$a",
                "com.android.phone.OplusCallFeaturesSetting$OplusCallFeaturesSettingFragment");
        int count = 0;
        if (owner != null) {
            if (owner.getName().endsWith("$a")) {
                count += preferenceHook(owner, "onCreate", PHONE_KEYS, Bundle.class);
                count += preferenceHook(owner, "onResume", PHONE_KEYS);
                count += preferenceHook(owner, "n0", PHONE_KEYS);
            } else {
                count += install(owner, "showAIAntiFraudPreference", void.class,
                        Feature.HIDE_FRAUD_ENTRIES, null);
                count += install(owner, "isShowAIVoiceDetectionToggle", Boolean.class,
                        Feature.HIDE_FRAUD_ENTRIES, Boolean.FALSE);
            }
        }
        module.info("Phone anti-fraud settings hooks=" + count);
    }

    void inCallUi(ClassLoader loader) {
        int count = 0;
        Class<?> support = profile(loader, "g3.b");
        if (support != null) count += install(support, "c", boolean.class,
                Feature.ANTI_FRAUD, false, Context.class);
        Class<?> guide = profile(loader, "com.android.incallui.oplus.utils.b");
        if (guide != null) count += install(guide, "a", void.class,
                Feature.HIDE_FRAUD_ENTRIES, null, Context.class, int.class);
        Class<?> call = profile(loader, "com.android.incallui.OplusCall");
        if (call != null) count += install(call, "maybeTriggerAiFraudGuideOnDisconnect", void.class,
                Feature.HIDE_FRAUD_ENTRIES, null, android.telecom.DisconnectCause.class);
        Class<?> callback = profile(loader, "com.android.incallui.Call$1");
        if (callback != null) {
            try {
                Method method = callback.getDeclaredMethod("onConnectionEvent",
                        android.telecom.Call.class, String.class, Bundle.class);
                require(method, void.class, false);
                module.rule(method).setId("disable-incallui-antifraud-events")
                        .intercept(inCallEventHook());
                count++;
            } catch (Throwable error) {
                module.err("InCallUI anti-fraud events", error);
            }
        }
        module.info("InCallUI anti-fraud hooks=" + count);
    }

    Hooker inCallEventHook() {
        return module.guard(Feature.ANTI_FRAUD, chain -> {
            if (TelecomAntiFraudHooks.isAntiFraudEvent(chain.getArg(1))) {
                module.info("blocked InCallUI anti-fraud connection event");
                return null;
            }
            return chain.proceed();
        });
    }

    void blacklist(ClassLoader loader) {
        int count = 0;
        Class<?> owner = profile(loader, "I4.f", "P4.f");
        if (owner != null) {
            try {
                Method method = owner.getDeclaredMethod("A", Context.class, String.class, int.class, int.class);
                require(method, boolean.class, true);
                module.rule(method).setId("disable-suspected-fraud-number-rule")
                        .intercept(fraudNumberHook());
                count++;
            } catch (Throwable error) {
                module.err("BlackListApp fraud rule", error);
            }
        }
        Class<?> fragment = profile(loader, "com.oplus.blacklistapp.callintercept.settings.J");
        if (fragment != null) {
            count += preferenceHook(fragment, "onCreate", new String[]{
                    "intercept_settings_nation_anti_fraud_category_key",
                    "intercept_settings_nation_anti_fraud_key"}, Bundle.class);
        }
        module.info("BlackListApp fraud rule and entry hooks=" + count);
    }

    Hooker fraudNumberHook() {
        return module.guard(Feature.ANTI_FRAUD, chain -> {
            if (!isFraudRule(chain.getArg(1))) return chain.proceed();
            module.info("blocked BlackListApp fraud marked-number rule");
            return false;
        });
    }

    static boolean isFraudRule(Object key) {
        return "oplus_customize_harass_intercept_mark_number_fraud_v2".equals(key)
                || "oplus_customize_harass_intercept_mark_number_fraud".equals(key);
    }

    void securityGuard(ClassLoader loader) {
        int count = 0;
        Class<?> switches = profile(loader, "p", "com.oplus.securityguard.antifraud.AntiFraudSeqSwitchHelper");
        if (switches != null) {
            for (String name : switches.getName().equals("p")
                    ? new String[]{"a", "b"} : new String[]{"d", "e"}) {
                count += install(switches, name, boolean.class, Feature.ANTI_FRAUD, false);
            }
        }
        Class<?> engine = profile(loader, "j6",
                "com.oplus.securityguard.antifraud.detect.engine.FraudDetectEngine");
        if (engine != null) {
            Class<?> event = profile(loader, engine.getName().equals("j6") ? "uf" : "s1.d");
            if (event != null) count += install(engine, "a", void.class, Feature.ANTI_FRAUD, null, event);
            count += install(engine, "b", void.class, Feature.ANTI_FRAUD, null, boolean.class);
        }
        Class<?> provider = profile(loader,
                "com.oplus.securityguard.antifraud.data.collection.AppSwitchNotifyProvider");
        if (provider != null) count += install(provider, "call", Bundle.class,
                Feature.ANTI_FRAUD, null, String.class, String.class, Bundle.class);
        Class<?> events = profile(loader, "com.oplus.securityguard.data.SecurityEventProvider");
        if (events != null) {
            try {
                Method method = events.getDeclaredMethod("call", String.class, String.class, Bundle.class);
                require(method, Bundle.class, false);
                module.rule(method).setId("disable-securityguard-antifraud-provider-actions")
                        .intercept(securityEventHook());
                count++;
            } catch (Throwable error) {
                module.err("SecurityGuard anti-fraud provider actions", error);
            }
        }
        module.info("SecurityGuard anti-fraud hooks=" + count
                + " profile=" + (engine == null ? "missing" : engine.getName()));
    }

    Hooker securityEventHook() {
        return module.guard(Feature.ANTI_FRAUD, chain -> {
            Object action = chain.getArg(0);
            if ("detectFraud".equals(action) || "updateFraudSequenceRecords".equals(action)
                    || "notifyFraudAppChanged".equals(action)) {
                Bundle result = new Bundle();
                result.putInt("fraud_result", 0);
                result.putBoolean("result", false);
                module.info("blocked SecurityGuard anti-fraud action " + action);
                return result;
            }
            return chain.proceed();
        });
    }

    private int install(Class<?> owner, String name, Class<?> result, Feature feature,
                        Object blocked, Class<?>... arguments) {
        try {
            Method method = owner.getDeclaredMethod(name, arguments);
            if (method.getReturnType() != result) throw new NoSuchMethodException(method.toGenericString());
            module.rule(method).setId("oplus-antifraud-" + owner.getName() + "-" + name)
                    .intercept(module.guard(feature, chain -> {
                        module.info("blocked Oplus anti-fraud " + owner.getName() + "#" + name);
                        return result == Bundle.class ? new Bundle() : blocked;
                    }));
            return 1;
        } catch (Throwable error) {
            module.err("Oplus anti-fraud " + owner.getName() + "#" + name, error);
            return 0;
        }
    }

    private int preferenceHook(Class<?> owner, String name, String[] keys, Class<?>... arguments) {
        try {
            Method method = owner.getDeclaredMethod(name, arguments);
            if (method.getReturnType() != void.class) throw new NoSuchMethodException(method.toGenericString());
            module.rule(method).setId("hide-antifraud-preferences-" + owner.getName() + "-" + name)
                    .intercept(preferenceHook(keys));
            return 1;
        } catch (Throwable error) {
            module.err("Oplus anti-fraud preference " + owner.getName() + "#" + name, error);
            return 0;
        }
    }

    Hooker preferenceHook(String[] keys) {
        return chain -> {
            Object fragment = chain.getThisObject();
            if (!module.fraudEntriesHidden()) setPreferences(fragment, keys, false);
            Object result = chain.proceed();
            if (module.fraudEntriesHidden()) setPreferences(fragment, keys, true);
            return result;
        };
    }

    private void setPreferences(Object fragment, String[] keys, boolean hide) {
        try {
            Method find = fragment.getClass().getMethod("findPreference", CharSequence.class);
            find.setAccessible(true);
            for (String key : keys) {
                Object preference = find.invoke(fragment, key);
                if (preference == null) continue;
                Method visible = preference.getClass().getMethod("setVisible", boolean.class);
                visible.setAccessible(true);
                if (hide) {
                    if (!hidden.containsKey(preference)) {
                        Method getter = preference.getClass().getMethod("isVisible");
                        getter.setAccessible(true);
                        hidden.put(preference, (Boolean) getter.invoke(preference));
                    }
                    visible.invoke(preference, false);
                    module.info("hidden anti-fraud preference " + key);
                } else {
                    Boolean previous = hidden.remove(preference);
                    if (previous != null) visible.invoke(preference, previous);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            module.err("Oplus anti-fraud preferences", error);
        }
    }

    private static void require(Method method, Class<?> result, boolean isStatic) throws NoSuchMethodException {
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic) {
            throw new NoSuchMethodException(method.toGenericString());
        }
    }

    private Class<?> profile(ClassLoader loader, String... names) {
        for (String name : names) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException ignored) {
            }
        }
        module.err("Oplus anti-fraud profile missing", new ClassNotFoundException(String.join(",", names)));
        return null;
    }
}
