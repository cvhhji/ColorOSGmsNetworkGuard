package com.gms.networkguard;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.SparseIntArray;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Executable;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.Hooker;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;

@SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
public final class MainHook extends XposedModule {
    private final GuardConfig config = new GuardConfig();
    private final HookStatus status = new HookStatus();
    static final String TAG = "GmsAntiFraudGuard";
    static final String PM = "com.coloros.phonemanager";
    static final String BLACKLIST = "com.oplus.blacklistapp";
    static final String NUMBER_RECOGNITION = "com.ted.number";
    static final String SYSTEM_HELPER = "com.mobiletools.systemhelper";
    static final String SECURITY_GUARD = "com.coloros.securityguard";
    static final String SAFE_CENTER = "com.oplus.safecenter";
    static final String PERMISSION_CONTROLLER = "com.android.permissioncontroller";
    static final String PACKAGE_INSTALLER = "com.android.packageinstaller";

    static final Set<String> ANDROID_ANTI_FRAUD_FLAGS = new HashSet<>(Arrays.asList(
            "enhancedConfirmationInCallApisEnabled",
            "unknownCallPackageInstallBlockingEnabled"
    ));

    static final String[] ANDROID_ANTI_FRAUD_FLAG_CLASSES = {
            "android.permission.flags.Flags",
            "android.permission.jarjar.android.permission.flags.Flags",
            "com.android.internal.hidden_from_bootclasspath.android.permission.flags.Flags"
    };

    static final Set<String> ANDROID_ANTI_FRAUD_DEVICE_CONFIG_FLAGS = new HashSet<>(Arrays.asList(
            "android.permission.flags.enhanced_confirmation_in_call_apis_enabled",
            "android.permission.flags.unknown_call_package_install_blocking_enabled"
    ));

    static final Set<String> ANTI_FRAUD_SERVICE_COMPONENTS = new HashSet<>(Arrays.asList(
            "com.google.android.gms/com.google.android.gms.bankscamwarning.services.BankScamCallDetectionService",
            "com.google.android.gms/com.google.android.gms.fraudprotect.service.CallDetectionService",
            "com.google.android.gms/com.google.android.gms.bankscamwarning.services.InCallProtectionPersistentService",
            "com.google.android.gms/com.google.android.gms.fraudprotect.service.SimStateMonitorService",
            "com.ted.number/com.oplus.nationalantifraud.parse.ParseJobService",
            "com.coloros.phonemanager/com.oplus.phonemanager.aivoicecalldetect.trigger.SimCallDetectTriggerService",
            "android/com.android.ecm.EnhancedConfirmationCallTrackerService"
    ));

    static final Set<String> IN_CALL_ANTI_FRAUD_SERVICES = new HashSet<>(Arrays.asList(
            "com.coloros.phonemanager/com.oplus.phonemanager.aivoicecalldetect.trigger.SimCallDetectTriggerService",
            "com.google.android.gms/com.google.android.gms.bankscamwarning.services.BankScamCallDetectionService",
            "com.google.android.gms/com.google.android.gms.fraudprotect.service.CallDetectionService",
            "android/com.android.ecm.EnhancedConfirmationCallTrackerService"
    ));

    static final Set<String> GOOGLE = new HashSet<>(Arrays.asList(
            "com.google.android.gms",
            "com.android.vending",
            "com.google.android.gsf"
    ));

    static final Set<String> ANTI_FRAUD_ACTIVITY_COMPONENTS = new HashSet<>(Arrays.asList(
            "com.google.android.gms/com.google.android.gms.fraudprotect.settings.VerifiedCallerSettingsActivity",
            "com.google.android.gms/com.google.android.gms.fraudprotect.settings.VerifiedCallerSettingsActivitySecurity",
            "com.google.android.gms/com.google.android.gms.fraudprotect.settings.VerifiedCallerSettingsActivityAdvancedSettings",
            "com.google.android.gms/com.google.android.gms.fraudprotect.settings.VerifiedCallerSettingsActivityLegacyAdvancedSecurity",
            "com.google.android.gms/com.google.android.gms.fraudprotect.settings.VerifiedCallerSettingsActivityAdvancedSecurity",
            "com.google.android.gms/com.google.android.gms.bankscamwarning.ui.BankWarningDialogActivity",
            "com.google.android.gms/com.google.android.gms.bankscamwarning.ui.A11yAccessBlockedDialogActivity",
            "com.google.android.gms/com.google.android.gms.bankscamwarning.ui.BankScamHatsActivity"
    ));

    static final String[] FRAUD_COMPONENTS = {
            "com.oplus.phonemanager.aivoicecalldetect.antifraudhome.SecurityHomeActivity",
            "com.oplus.phonemanager.aivoicecalldetect.settings.AiVoiceCallDetectSettingsActivity",
            "com.oplus.phonemanager.aivoicecalldetect.settings.CrossSceneFraudDetectSettingsActivity",
            "com.oplus.phonemanager.aivoicecalldetect.frauddetailpage.FraudDetailActivity",
            "com.oplus.phonemanager.aivoicecalldetect.records.FraudDetectRecordsActivity",
            "com.oplus.phonemanager.aivoicecalldetect.riskdetail.ui.AntiFraudSeqDetailsActivity",
            "com.oplus.phonemanager.aivoicecalldetect.antifraudrecords.view.SecurityEventStatisticsActivity",
            "com.oplus.phonemanager.aivoicecalldetect.feedback.FalseReportFeedbackActivity",
            "com.oplus.phonemanager.aivoicecalldetect.report.AntiFraudReportHomeActivity",
            "com.oplus.phonemanager.aivoicecalldetect.report.ReportTypeActivity",
            "com.oplus.phonemanager.aivoicecalldetect.report.ReportFlowActivity",
            "com.oplus.phonemanager.aivoicecalldetect.report.MyReportsActivity",
            "com.oplus.phonemanager.aivoicecalldetect.dialog.FraudRiskDialogActivity",
            "com.oplus.phonemanager.aivoicecalldetect.utils.RecommendFullAntiFraudDialogActivity",
            "com.oplus.phonemanager.aivoicecalldetect.receiver.InCallRiskDialogReceiver",
            "com.oplus.phonemanager.aivoicecalldetect.trigger.VoipCallDetectTriggerReceiver",
            "com.oplus.phonemanager.aivoicecalldetect.trigger.SimCallDetectTriggerService",
            "com.oplus.phonemanager.aivoicecalldetect.service.AiVoiceDetectForegroundService",
            "com.oplus.phonemanager.aivoicecalldetect.provider.AiVoiceDetectProvider",
            "com.oplus.phonemanager.aivoicecalldetect.provider.FeedbackFileLogProvider",
            "com.oplus.phonemanager.common.provider.FraudDetectRuleFilePipeProvider",
            "com.oplus.phonemanager.aivoicecalldetect.receiver.TriggerGuideActionReceiver",
            "com.oplus.phonemanager.deepfakedetect.ui.DeepfakeFaceDetectSettingsActivity",
            "com.oplus.phonemanager.deepfakedetect.ui.DeepfakeDetailActivity",
            "com.oplus.phonemanager.deepfakedetect.ui.DeepfakeImagePreviewActivity",
            "com.oplus.phonemanager.deepfakedetect.service.DeepfakeForegroundService",
            "com.oplus.phonemanager.deepfakedetect.receiver.DeepfakeFaceGuideActionReceiver",
            "com.oplus.phonemanager.utfs.service.UtfsCheckService",
            "com.oplus.phonemanager.utfs.ux.UtfsSettingsActivity",
            "com.oplus.phonemanager.utfs.ux.UtfsRecordDetailActivity",
            "com.oplus.phonemanager.utfs.ux.UtfsConsentDialogActivity",
            "com.oplus.phonemanager.utfs.ux.UtfsStrongAlertActivity"
    };

    static final String[] FRAUD_SERVICES = {
            "com.oplus.phonemanager.aivoicecalldetect.trigger.SimCallDetectTriggerService",
            "com.oplus.phonemanager.aivoicecalldetect.service.AiVoiceDetectForegroundService",
            "com.oplus.phonemanager.deepfakedetect.service.DeepfakeForegroundService",
            "com.oplus.phonemanager.utfs.service.UtfsCheckService"
    };

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        status.start(param.getProcessName());
        loadConfig();
        info("loaded " + param.getProcessName());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        status.packageReady(param.getPackageName());
        status.beginRegistration(param.getPackageName());
        try {
            installPackageHooks(param);
        } finally {
            status.endRegistration();
        }
    }

    private void installPackageHooks(PackageReadyParam param) {
        loadConfig();
        String pkg = param.getPackageName();
        ClassLoader cl = param.getClassLoader();

        if ("com.android.providers.settings".equals(pkg)) {
            new SystemStateVisibilityHooks(this).installSettingsProvider(cl);
        }

        if (BLACKLIST.equals(pkg)) {
            hookNationalAntiFraud(cl);
            hookFraudNumberIntercept(cl);
        }

        if (NUMBER_RECOGNITION.equals(pkg)) {
            new NumberRecognitionHooks(this).install(cl);
        }

        if (SYSTEM_HELPER.equals(pkg)) {
            new SystemHelperHooks(this).install(cl);
        }

        if (ReportingTargets.PACKAGES.contains(pkg)) {
            new ReportingHooks(this, pkg).install(cl);
        }

        if ("com.android.phone".equals(pkg)) {
            hookPhoneAntiFraudSettings(cl);
        }

        if ("com.android.incallui".equals(pkg)) {
            new OplusAntiFraudHooks(this).inCallUi(cl);
        }

        if ("com.android.server.telecom".equals(pkg)) {
            hookTelecomAntiFraud(cl);
            hookAntiFraudInCallServiceDiscovery(cl);
        }

        if (PERMISSION_CONTROLLER.equals(pkg) || PACKAGE_INSTALLER.equals(pkg)) {
            hookAndroidAntiFraudFlags(cl);
        }

        if (SECURITY_GUARD.equals(pkg)) {
            hookSecurityGuardAntiFraud(cl);
        }

        if (SAFE_CENTER.equals(pkg)) {
            hookSafeCenterAntiFraud(cl);
        }

        if ("com.oplus.securitypermission".equals(pkg)) {
            hookAntiFraudSettingsEntry(cl);
        }

        if ("com.oplus.battery".equals(pkg)) {
            hookNetworking(cl);
            Context ctx = currentContext();
            if (ctx != null) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    repair(ctx);
                }, 4000);
            } else {
                info("system context unavailable");
            }
        }

        if (PM.equals(pkg)) {
            hookFraudComponentStateWrites(cl);
            hookPhoneManagerAntiFraud(cl);
            hookFraudComponentCallbacks(cl);
        }
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        loadConfig();
        ClassLoader cl = param.getClassLoader();
        hookNetworking(cl);
        hookSystemServer(cl);
        new RegServiceVisibilityHooks(this).install(cl);
        hookFraudActivityStarts(cl);
        hookFraudServiceStarts(cl);
        new ReportingServiceHooks(this).install(cl);
        hookAndroidAntiFraudFlags(cl);
        new SystemStateVisibilityHooks(this).installAccessibility(cl);
    }

    private void loadConfig() {
        if (config.isBound()) return;
        try {
            config.bind(getRemotePreferences(Feature.PREFERENCES));
        } catch (Throwable error) {
            err("feature preferences unavailable; keeping existing defaults", error);
        }
    }

    Hooker guard(Feature feature, Hooker hooker) {
        return chain -> config.enabled(feature) ? hooker.intercept(chain) : chain.proceed();
    }

    io.github.libxposed.api.XposedInterface.HookBuilder rule(Executable method) {
        return new RuleHookBuilder(hook(method), status, status.registrationTarget(), method);
    }

    int visibilityMask() {
        return config.visibilityMask();
    }

    void onVisibilityChanged(Runnable listener) {
        config.onVisibilityChanged(listener);
    }

    boolean reportingBlocked() {
        return config.enabled(Feature.BLOCK_REPORTING);
    }

    boolean antiFraudBlocked() {
        return config.enabled(Feature.ANTI_FRAUD);
    }

    boolean fraudEntriesHidden() {
        return config.enabled(Feature.HIDE_FRAUD_ENTRIES);
    }

    void onAntiFraudChanged(Runnable listener) {
        config.onAntiFraudChanged(listener);
    }

    void onReportingChanged(Runnable listener) {
        config.onReportingChanged(listener);
    }

    void hookAndroidAntiFraudFlags(ClassLoader cl) {
        int flagHooks = 0;
        Set<Method> hooked = new HashSet<>();
        for (String className : ANDROID_ANTI_FRAUD_FLAG_CLASSES) {
            try {
                Class<?> flags = Class.forName(className, false, cl);
                int classHooks = 0;
                for (Method method : flags.getDeclaredMethods()) {
                    if (!ANDROID_ANTI_FRAUD_FLAGS.contains(method.getName())
                            || method.getParameterCount() != 0
                            || method.getReturnType() != boolean.class
                            || !Modifier.isStatic(method.getModifiers())
                            || !hooked.add(method)) {
                        continue;
                    }
                    rule(method).setId("disable-android-antifraud-flag-" + method.getName())
                            .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                                info("disabled Android call-protection flag " + method.getName());
                                return false;
                            }));
                    classHooks++;
                }
                flagHooks += classHooks;
                if (classHooks > 0) {
                    info("Android anti-fraud flag class=" + className + " hooks=" + classHooks);
                }
            } catch (ClassNotFoundException ignored) {
            } catch (Throwable t) {
                err("Android anti-fraud feature flags " + className, t);
            }
        }

        int deviceConfigHooks = 0;
        try {
            Class<?> deviceConfig = Class.forName("android.provider.DeviceConfig", false, cl);
            Method method = deviceConfig.getDeclaredMethod(
                    "getBoolean", String.class, String.class, boolean.class);
            if (Modifier.isStatic(method.getModifiers()) && method.getReturnType() == boolean.class) {
                rule(method).setId("disable-android-antifraud-device-config-flags")
                        .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                            Object namespace = chain.getArg(0);
                            Object name = chain.getArg(1);
                            if ("permissions".equals(namespace)
                                    && name instanceof String
                                    && ANDROID_ANTI_FRAUD_DEVICE_CONFIG_FLAGS.contains(name)) {
                                info("disabled Android call-protection flag " + name);
                                return false;
                            }
                            return chain.proceed();
                        }));
                deviceConfigHooks++;
            }
        } catch (Throwable t) {
            err("Android anti-fraud DeviceConfig flags", t);
        }
        info("Android anti-fraud feature flag hooks=" + flagHooks
                + " DeviceConfig hooks=" + deviceConfigHooks);
    }

    void hookAntiFraudInCallServiceDiscovery(ClassLoader cl) {
        int queryHooks = 0;
        try {
            Class<?> packageManager = Class.forName(
                    "android.app.ApplicationPackageManager", false, cl);
            for (Method method : packageManager.getDeclaredMethods()) {
                if ((!method.getName().equals("queryIntentServices")
                        && !method.getName().equals("queryIntentServicesAsUser"))
                        || !List.class.isAssignableFrom(method.getReturnType())) {
                    continue;
                }
                if (!hasIntentParameter(method)) continue;
                rule(method).setId("exclude-antifraud-incall-service-query-"
                        + Integer.toHexString(method.toGenericString().hashCode()))
                        .intercept(chain -> filterAntiFraudInCallServices(
                                chain.proceed(), method.getName()));
                queryHooks++;
            }
        } catch (Throwable t) {
            err("Telecom anti-fraud service queries", t);
        }

        int controllerHooks = 0;
        try {
            Class<?> controller = Class.forName(
                    "com.android.server.telecom.InCallController", false, cl);
            for (Method method : controller.getDeclaredMethods()) {
                if (!method.getName().equals("getInCallServiceComponents")
                        || !List.class.isAssignableFrom(method.getReturnType())) {
                    continue;
                }
                rule(method).setId("exclude-antifraud-incall-service-controller-"
                        + Integer.toHexString(method.toGenericString().hashCode()))
                        .intercept(chain -> filterAntiFraudInCallServices(
                                chain.proceed(), method.getName()));
                controllerHooks++;
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            err("Telecom anti-fraud InCallController", t);
        }
        info("Telecom anti-fraud service query hooks=" + queryHooks
                + " InCallController hooks=" + controllerHooks);
    }

    Object filterAntiFraudInCallServices(Object result, String source) {
        if (!config.enabled(Feature.ANTI_FRAUD)) return result;
        if (!(result instanceof List)) return result;
        List<?> services = (List<?>) result;
        ArrayList<Object> filtered = new ArrayList<>(services.size());
        boolean removed = false;
        for (Object service : services) {
            ComponentName component = resolvedInCallServiceComponent(service);
            if (matchesComponent(IN_CALL_ANTI_FRAUD_SERVICES, component)) {
                info("excluded anti-fraud InCallService "
                        + component.flattenToShortString() + " via " + source);
                removed = true;
            } else {
                filtered.add(service);
            }
        }
        return removed ? filtered : result;
    }

    static boolean matchesComponent(Set<String> targets, ComponentName component) {
        return component != null && targets.contains(component.flattenToString());
    }

    ComponentName resolvedInCallServiceComponent(Object service) {
        if (service instanceof ResolveInfo) {
            android.content.pm.ServiceInfo serviceInfo = ((ResolveInfo) service).serviceInfo;
            if (serviceInfo != null && serviceInfo.packageName != null && serviceInfo.name != null) {
                return new ComponentName(serviceInfo.packageName, serviceInfo.name);
            }
        }
        return inCallServiceComponent(service);
    }

    ComponentName inCallServiceComponent(Object service) {
        if (service == null) return null;
        for (Class<?> current = service.getClass(); current != null;
             current = current.getSuperclass()) {
            try {
                Method getter = current.getDeclaredMethod("getComponentName");
                getter.setAccessible(true);
                Object value = getter.invoke(service);
                if (value instanceof ComponentName) {
                    return (ComponentName) value;
                }
            } catch (Throwable ignored) {
            }
            try {
                Field field = current.getDeclaredField("mComponentName");
                if (field.getType() == ComponentName.class) {
                    field.setAccessible(true);
                    Object value = field.get(service);
                    if (value instanceof ComponentName) {
                        return (ComponentName) value;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    void hookFraudComponentCallbacks(ClassLoader cl) {
        Set<String> targets = new HashSet<>(Arrays.asList(FRAUD_COMPONENTS));
        Set<String> covered = new HashSet<>();
        Set<Method> hooked = new HashSet<>();
        int count = 0;
        try {
            Class<?> activity = Class.forName("android.app.Activity", false, cl);
            Set<String> receiverCallbacks = new HashSet<>(Arrays.asList("onReceive"));
            Set<String> serviceCallbacks = new HashSet<>(Arrays.asList(
                    "onCreate", "onStartCommand", "onBind", "onRebind", "onUnbind",
                    "onTaskRemoved", "onCallAdded", "onCallRemoved"));
            Set<String> providerCallbacks = new HashSet<>(Arrays.asList(
                    "onCreate", "query", "insert", "update", "delete", "bulkInsert",
                    "call", "openFile", "openAssetFile", "openTypedAssetFile", "getType",
                    "canonicalize", "uncanonicalize", "refresh"));

            Class<?> receiver = Class.forName("android.content.BroadcastReceiver", false, cl);
            Class<?> service = Class.forName("android.app.Service", false, cl);
            Class<?> provider = Class.forName("android.content.ContentProvider", false, cl);

            for (String className : FRAUD_COMPONENTS) {
                Class<?> component = Class.forName(className, false, cl);
                if (activity.isAssignableFrom(component)) {
                    covered.add(className);
                } else if (receiver.isAssignableFrom(component)) {
                    count += hookComponentHierarchy(component, receiver, receiverCallbacks,
                            targets, hooked);
                    covered.add(className);
                } else if (service.isAssignableFrom(component)) {
                    count += hookComponentHierarchy(component, service, serviceCallbacks,
                            targets, hooked);
                    covered.add(className);
                } else if (provider.isAssignableFrom(component)) {
                    count += hookComponentHierarchy(component, provider, providerCallbacks,
                            targets, hooked);
                    covered.add(className);
                }
            }
        } catch (Throwable t) {
            err("PhoneManager component callbacks", t);
        }
        info("PhoneManager component callback hooks=" + count);
        Set<String> missing = new HashSet<>(targets);
        missing.removeAll(covered);
        info("PhoneManager anti-fraud component coverage=" + covered.size() + "/"
                + targets.size() + (missing.isEmpty() ? "" : " missing=" + missing));
    }

    void hookFraudActivityStarts(ClassLoader cl) {
        Set<String> targets = new HashSet<>(Arrays.asList(FRAUD_COMPONENTS));
        int count = 0;
        try {
            Class<?> starter = Class.forName("com.android.server.wm.ActivityStarter", false, cl);
            Class<?> activityManager = Class.forName("android.app.ActivityManager", false, cl);
            Field abortedField = activityManager.getDeclaredField("START_ABORTED");
            abortedField.setAccessible(true);
            int aborted = abortedField.getInt(null);
            for (Method method : starter.getDeclaredMethods()) {
                if (!method.getName().equals("executeRequest")
                        || method.getReturnType() != int.class
                        || method.getParameterCount() != 1) {
                    continue;
                }
                rule(method).setId("block-antifraud-activity-start")
                        .intercept(guard(Feature.HIDE_FRAUD_ENTRIES, chain -> {
                            Object request = chain.getArg(0);
                            android.content.Intent intent = requestIntent(request);
                            if (isFraudActivityIntent(intent, targets)) {
                                info("blocked anti-fraud activity start "
                                        + intent.getComponent().flattenToShortString());
                                return aborted;
                            }
                            return chain.proceed();
                        }));
                count++;
            }
        } catch (Throwable t) {
            err("anti-fraud activity starts", t);
        }
        info("anti-fraud activity start hooks=" + count);
    }

    android.content.Intent requestIntent(Object request) {
        if (request == null) return null;
        for (Class<?> current = request.getClass(); current != null; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.getType() != android.content.Intent.class) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(request);
                    if (value instanceof android.content.Intent) {
                        return (android.content.Intent) value;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    boolean isFraudActivityIntent(android.content.Intent intent, Set<String> targets) {
        if (intent == null) return false;
        ComponentName component = intent.getComponent();
        if (isFraudActivityComponent(component, targets)) return true;
        android.content.Intent selector = intent.getSelector();
        if (selector != null && selector != intent) {
            ComponentName selected = selector.getComponent();
            return isFraudActivityComponent(selected, targets);
        }
        return false;
    }

    private boolean isFraudActivityComponent(ComponentName component, Set<String> targets) {
        return component != null && ((PM.equals(component.getPackageName())
                && targets.contains(component.getClassName()))
                || matchesComponent(ANTI_FRAUD_ACTIVITY_COMPONENTS, component));
    }

    void hookFraudServiceStarts(ClassLoader cl) {
        Set<String> targets = new HashSet<>(Arrays.asList(FRAUD_SERVICES));
        int count = 0;
        try {
            Class<?> activeServices = Class.forName(
                    "com.android.server.am.ActiveServices", false, cl);
            for (Method method : activeServices.getDeclaredMethods()) {
                boolean start = method.getName().equals("startServiceLocked")
                        && ComponentName.class.isAssignableFrom(method.getReturnType());
                boolean bind = method.getName().equals("bindServiceLocked")
                        && method.getReturnType() == int.class;
                if ((!start && !bind) || !hasIntentParameter(method)) continue;
                rule(method).setId("block-antifraud-service-"
                        + method.getName() + "-"
                        + Integer.toHexString(method.toGenericString().hashCode()))
                        .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                            android.content.Intent intent = firstIntent(chain.getArgs().toArray());
                            ComponentName component = intent == null ? null : intent.getComponent();
                            if (component != null && ((PM.equals(component.getPackageName())
                                    && targets.contains(component.getClassName()))
                                    || matchesComponent(ANTI_FRAUD_SERVICE_COMPONENTS, component))) {
                                info("blocked anti-fraud service "
                                        + component.flattenToShortString());
                                return defaultValue(method.getReturnType());
                            }
                            return chain.proceed();
                        }));
                count++;
            }
        } catch (Throwable t) {
            err("anti-fraud service starts", t);
        }
        info("anti-fraud service targets="
                + (targets.size() + ANTI_FRAUD_SERVICE_COMPONENTS.size())
                + " start/bind hooks=" + count);
    }

    boolean hasIntentParameter(Method method) {
        for (Class<?> type : method.getParameterTypes()) {
            if (type == android.content.Intent.class) return true;
        }
        return false;
    }

    android.content.Intent firstIntent(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof android.content.Intent) {
                return (android.content.Intent) arg;
            }
        }
        return null;
    }

    int hookComponentHierarchy(Class<?> component, Class<?> boundary, Set<String> callbacks,
                               Set<String> targets, Set<Method> hooked) {
        int count = 0;
        for (Class<?> current = component;
             current != null && boundary.isAssignableFrom(current);
             current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                int modifiers = method.getModifiers();
                if (!callbacks.contains(method.getName())
                        || Modifier.isAbstract(modifiers)
                        || Modifier.isStatic(modifiers)
                        || hooked.contains(method)) {
                    continue;
                }
                String id = "block-antifraud-callback-" + current.getName() + "-"
                        + method.getName() + "-" + method.getParameterCount();
                rule(method).setId(id).intercept(guard(Feature.ANTI_FRAUD, chain -> {
                    Object target = chain.getThisObject();
                    if (isFraudComponent(target, targets)) {
                        info("blocked anti-fraud component " + target.getClass().getName()
                                + "#" + method.getName());
                        return defaultValue(method.getReturnType());
                    }
                    return chain.proceed();
                }));
                hooked.add(method);
                count++;
            }
        }
        return count;
    }

    boolean isFraudComponent(Object target, Set<String> targets) {
        return target != null && targets.contains(target.getClass().getName());
    }

    Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return (char) 0;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0F;
        if (type == double.class) return 0D;
        return null;
    }

    void hookFraudComponentStateWrites(ClassLoader cl) {
        Set<String> targets = new HashSet<>(Arrays.asList(FRAUD_COMPONENTS));
        int count = 0;
        try {
            Class<?> manager = Class.forName("android.app.ApplicationPackageManager", false, cl);
            for (Method method : manager.getDeclaredMethods()) {
                if (method.getName().equals("setComponentEnabledSetting")
                        && method.getParameterCount() == 3
                        && method.getParameterTypes()[0] == ComponentName.class
                        && method.getParameterTypes()[1] == int.class
                        && method.getReturnType() == void.class) {
                    rule(method).setId("keep-phone-manager-antifraud-component-default")
                            .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                                Object componentArg = chain.getArg(0);
                                Object stateArg = chain.getArg(1);
                                if (componentArg instanceof ComponentName
                                        && stateArg instanceof Integer) {
                                    ComponentName component = (ComponentName) componentArg;
                                    int state = (Integer) stateArg;
                                    if (PM.equals(component.getPackageName())
                                            && targets.contains(component.getClassName())
                                            && state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                                        info("prevent component state " + component.getClassName()
                                                + "=" + state);
                                        return null;
                                    }
                                }
                                return chain.proceed();
                            }));
                    count++;
                }
            }
        } catch (Throwable t) {
            err("PhoneManager component state", t);
        }
        info("PhoneManager component state hooks=" + count);
    }

    void hookPhoneManagerAntiFraud(ClassLoader cl) {
        new OplusAntiFraudHooks(this).phoneManager(cl);
    }

    static Feature phoneManagerFeatureControl(String methodName) {
        return "isFraudReportSupport".equals(methodName)
                ? Feature.HIDE_FRAUD_ENTRIES : Feature.ANTI_FRAUD;
    }

    void hookNationalAntiFraud(ClassLoader cl) {
        int count = 0;
        try {
            Class<?> util = Class.forName("com.oplus.utils.I", false, cl);
            for (Method method : util.getDeclaredMethods()) {
                String name = method.getName();
                if ((name.equals("a") || name.equals("c") || name.equals("d"))
                        && method.getParameterCount() == 1
                        && method.getReturnType() == boolean.class) {
                    rule(method).setId("disable-national-antifraud-" + name)
                            .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                                info("blocked National Anti-Fraud Center support " + name);
                                return false;
                            }));
                    count++;
                } else if (name.equals("b")
                        && method.getParameterCount() == 2
                        && method.getReturnType() == void.class) {
                    rule(method).setId("disable-national-antifraud-write")
                            .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                                info("blocked National Anti-Fraud Center settings write");
                                return null;
                            }));
                    count++;
                }
            }
        } catch (Throwable t) {
            err("National Anti-Fraud Center", t);
        }
        info("National Anti-Fraud Center hooks=" + count);
    }

    void hookFraudNumberIntercept(ClassLoader cl) {
        int count = 0;
        try {
            Class<?> feature = Class.forName("com.oplus.feature.LazyLoadFeatureOption", false, cl);
            for (Method method : feature.getDeclaredMethods()) {
                if (method.getName().equals("C0")
                        && method.getParameterCount() == 0
                        && method.getReturnType() == boolean.class) {
                    rule(method).setId("disable-blacklist-antifraud-sequence-support")
                            .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                                info("blocked BlackListApp anti-fraud sequence support");
                                return false;
                            }));
                    count++;
                }
            }
        } catch (Throwable t) {
            err("BlackListApp anti-fraud support", t);
        }
        info("BlackListApp fraud number support hooks=" + count);
        new OplusAntiFraudHooks(this).blacklist(cl);
    }

    void hookPhoneAntiFraudSettings(ClassLoader cl) {
        new OplusAntiFraudHooks(this).phoneSettings(cl);
    }

    void hookTelecomAntiFraud(ClassLoader cl) {
        new TelecomAntiFraudHooks(this).install(cl);
    }

    void hookSecurityGuardAntiFraud(ClassLoader cl) {
        new OplusAntiFraudHooks(this).securityGuard(cl);
    }

    void hookSafeCenterAntiFraud(ClassLoader cl) {
        int count = 0;
        try {
            Class<?> provider = Class.forName(
                    "com.oplus.safecenter.accessibility.provider.FraudRiskProvider", false, cl);
            for (Method method : provider.getDeclaredMethods()) {
                Class<?>[] params = method.getParameterTypes();
                if (method.getName().equals("call")
                        && method.getReturnType() == Bundle.class
                        && params.length == 3
                        && params[0] == String.class
                        && params[1] == String.class
                        && params[2] == Bundle.class) {
                    rule(method).setId("disable-safecenter-antifraud-actions")
                            .intercept(guard(Feature.ANTI_FRAUD, chain -> {
                                Object action = chain.getArg(0);
                                if (action instanceof String
                                        && ((String) action).startsWith("trigger_")) {
                                    info("blocked SafeCenter anti-fraud action " + action);
                                    return new Bundle();
                                }
                                return chain.proceed();
                            }));
                    count++;
                }
            }
        } catch (Throwable t) {
            err("SafeCenter anti-fraud actions", t);
        }
        info("SafeCenter anti-fraud hooks=" + count);
    }

    void hookAntiFraudSettingsEntry(ClassLoader cl) {
        int count = 0;
        try {
            Class<?> controller = Class.forName(
                    "com.oplusos.securitypermission.privacy.controller.AntifraudProtectionController",
                    false, cl);
            for (Method method : controller.getDeclaredMethods()) {
                if (method.getName().equals("isPreferenceAvailable")
                        && method.getReturnType() == boolean.class
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0] == Context.class) {
                    rule(method).setId("hide-securitypermission-antifraud-entry")
                            .intercept(guard(Feature.HIDE_FRAUD_ENTRIES, chain -> {
                                info("blocked SecurityPermission anti-fraud settings entry");
                                return false;
                            }));
                    count++;
                }
            }
        } catch (Throwable t) {
            err("SecurityPermission anti-fraud setting", t);
        }
        info("SecurityPermission anti-fraud setting hooks=" + count);
    }

    static Context currentContext() {
        try {
            Class<?> c = Class.forName("android.app.ActivityThread");
            Context ctx = (Context) c.getMethod("currentApplication").invoke(null);
            if (ctx != null) return ctx;
            Object at = c.getMethod("currentActivityThread").invoke(null);
            Method m = c.getDeclaredMethod("getSystemContext");
            m.setAccessible(true);
            return (Context) m.invoke(at);
        } catch (Throwable ignored) {
            return null;
        }
    }

    void hookSystemServer(ClassLoader cl) {
        try {
            Class<?> c = Class.forName("com.android.server.SystemServer", false, cl);
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals("startOtherServices")) {
                    rule(m).setId("gms-repair-start").intercept(chain -> {
                        Object result = chain.proceed();
                        Context ctx = context(chain.getThisObject());
                        if (ctx != null) {
                            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                repair(ctx);
                                status.requestFlush();
                            }, 5000);
                        }
                        return result;
                    });
                    break;
                }
            }
        } catch (Throwable t) {
            err("systemserver", t);
        }
    }

    static Context context(Object target) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField("mSystemContext");
                f.setAccessible(true);
                return (Context) f.get(target);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    void hookNetworking(ClassLoader cl) {
        hookNms(cl);
        hookPolicy(cl, "android.net.OplusNetworkingControlManager");
        hookPolicy(cl, "android.net.IOplusNetworkingControlManager$Stub$Proxy");
        hookOAppNetControl(cl, "com.android.server.nwpower.OAppNetControlService");
        hookOAppNetControl(cl, "android.nwpower.OAppNetControlManager");
    }

    void hookOAppNetControl(ClassLoader cl, String className) {
        try {
            Class<?> c = Class.forName(className, false, cl);
            for (Method m : c.getDeclaredMethods()) {
                String name = m.getName();
                if (oAppFirewallMethod(m)) {
                    rule(m).setId("allow-gms-fw-" + className + "-" + name).intercept(oAppFirewallHook());
                } else if (oAppSocketMethod(m)) {
                    rule(m).setId("keep-gms-socket-" + className + "-" + name).intercept(guard(Feature.GOOGLE_NETWORK, chain -> {
                        Object arg = chain.getArg(0);
                        if (arg instanceof Integer && googleUid((Integer) arg)) {
                            info("prevent socket destroy uid=" + arg);
                            return null;
                        }
                        return chain.proceed();
                    }));
                } else if (oAppWhitelistMethod(m)) {
                    rule(m).setId("gms-net-whitelist").intercept(oAppWhitelistHook());
                } else if (oAppDualWhitelistMethod(m)) {
                    rule(m).setId("gms-dual-net-whitelist").intercept(oAppDualWhitelistHook());
                }
            }
            info("OAppNetControl hooks ready " + className);
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            err("OAppNetControl " + className, t);
        }
    }

    static boolean oAppFirewallMethod(Method method) {
        String name = method.getName();
        Class<?>[] parameters = method.getParameterTypes();
        if (method.getReturnType() != void.class || parameters.length < 2
                || parameters[0] != int.class || parameters[1] != boolean.class) return false;
        if (name.equals("setFirewall") || name.equals("legacySetFirewall")) return parameters.length == 2;
        return name.equals("setFirewallWithArgs") && parameters.length == 4
                && parameters[2] == int.class && parameters[3] == int.class;
    }

    Hooker oAppFirewallHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            if (args[0] instanceof Integer && args[1] instanceof Boolean
                    && googleUid((Integer) args[0])) {
                if (!((Boolean) args[1])) info("prevent firewall uid=" + args[0]);
                args[1] = true;
                return chain.proceed(args);
            }
            return chain.proceed();
        });
    }

    static boolean oAppSocketMethod(Method method) {
        if (method.getReturnType() != void.class) return false;
        Class<?>[] parameters = method.getParameterTypes();
        return method.getName().equals("destroySocket") && Arrays.equals(parameters, new Class<?>[]{int.class})
                || method.getName().equals("destroySocketForProc")
                && Arrays.equals(parameters, new Class<?>[]{int.class, int.class});
    }

    static boolean oAppWhitelistMethod(Method method) {
        return method.getName().equals("networkDisableWhiteList") && method.getReturnType() == int.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{List.class, int.class});
    }

    Hooker oAppWhitelistHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            if (!(args[0] instanceof List) || Integer.valueOf(1).equals(args[1])) return chain.proceed();
            List<?> list = protectGoogleWhitelist((List<?>) args[0]);
            if (list == args[0]) return chain.proceed();
            info("prevent Google network whitelist exclusion");
            args[0] = list;
            return chain.proceed(args);
        });
    }

    static boolean oAppDualWhitelistMethod(Method method) {
        return method.getName().equals("enableDualChannelWhiteList") && method.getReturnType() == int.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{List.class, String.class, boolean.class});
    }

    Hooker oAppDualWhitelistHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            if (!(args[0] instanceof List) || !(args[1] instanceof String)
                    || ((String) args[1]).isEmpty() || !Boolean.TRUE.equals(args[2])) return chain.proceed();
            List<?> list = protectGoogleWhitelist((List<?>) args[0]);
            if (list == args[0]) return chain.proceed();
            info("prevent Google dual-channel whitelist exclusion");
            args[0] = list;
            return chain.proceed(args);
        });
    }

    List<?> protectGoogleWhitelist(List<?> original) {
        if (original.isEmpty()) return original;
        List<Object> list = new ArrayList<>(original);
        for (int uid : googleUids()) {
            String value = String.valueOf(uid);
            if (!list.contains(value)) list.add(value);
        }
        return list.size() == original.size() ? original : list;
    }

    Set<Integer> googleUids() {
        Set<Integer> result = new HashSet<>();
        Context context = currentContext();
        if (context == null) return result;
        for (String packageName : GOOGLE) {
            try {
                int uid = context.getPackageManager().getPackageUid(packageName, 0);
                if (uid > 0) result.add(uid);
            } catch (Throwable ignored) {
            }
        }
        return result;
    }

    void hookNms(ClassLoader cl) {
        String[] classes = {
                "com.android.server.NetworkManagementService",
                "com.android.server.net.NetworkPolicyManagerService",
                "com.android.server.net.NetworkPolicyManagerService$NetworkPolicyManagerInternalImpl"
        };
        for (String className : classes) {
            try {
                Class<?> c = Class.forName(className, false, cl);
                for (Method m : c.getDeclaredMethods()) {
                    String name = m.getName();
                    if (meteredPolicyMethod(m)) {
                        rule(m).setId("allow-google-mobile-" + className + "-" + name).intercept(meteredPolicyHook(name));
                    } else if (uidFirewallMethod(m)) {
                        rule(m).setId("allow-google-mobile-" + className + "-" + name).intercept(uidFirewallHook());
                    } else if (uidFirewallBulkMethod(m)) {
                        rule(m).setId("allow-google-mobile-bulk-" + className + "-" + name).intercept(uidFirewallBulkHook());
                    } else if (nmsFirewallBulkMethod(m)) {
                        rule(m).setId("allow-google-mobile-bulk-" + className + "-" + name).intercept(nmsFirewallBulkHook());
                    }
                }
                info("metered policy hooks ready " + className);
            } catch (Throwable ignored) {
            }
        }
    }

    static boolean meteredPolicyMethod(Method method) {
        return (method.getName().equals("setUidPolicy") || method.getName().equals("addUidPolicy"))
                && method.getReturnType() == void.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class, int.class});
    }

    static boolean uidFirewallMethod(Method method) {
        return (method.getName().equals("setUidFirewallRule") || method.getName().equals("setUidFirewallRuleUL")
                || method.getName().equals("setFirewallUidRule"))
                && method.getReturnType() == void.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class, int.class, int.class});
    }

    static boolean uidFirewallBulkMethod(Method method) {
        return method.getName().equals("setUidFirewallRulesUL") && method.getReturnType() == void.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class, SparseIntArray.class});
    }

    static boolean nmsFirewallBulkMethod(Method method) {
        return method.getName().equals("setFirewallUidRules") && method.getReturnType() == void.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class, int[].class, int[].class});
    }

    static int firewallChainMode(int chain) {
        switch (chain) {
            case 1:
            case 3:
            case 4:
            case 5:
            case 6:
            case 10:
                return 1;
            case 2:
            case 11:
            case 12:
                return -1;
            default:
                return 0;
        }
    }

    Hooker meteredPolicyHook(String name) {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            if (!(args[0] instanceof Integer) || !googleUid((Integer) args[0])) return chain.proceed();
            if (name.equals("setUidPolicy") && Integer.valueOf(4).equals(args[1])) return chain.proceed();
            info("prevent metered deny uid=" + args[0] + " via " + name);
            if (name.equals("addUidPolicy")) {
                try {
                    return chain.getThisObject().getClass().getMethod("setUidPolicy", int.class, int.class)
                            .invoke(chain.getThisObject(), args[0], 4);
                } catch (InvocationTargetException error) {
                    throw error.getCause();
                }
            }
            args[1] = 4;
            return chain.proceed(args);
        });
    }

    Hooker uidFirewallHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            int mode = firewallChainMode((Integer) args[0]);
            if (mode == 0 || !(args[1] instanceof Integer) || !googleUid((Integer) args[1])) return chain.proceed();
            int allow = mode > 0 ? 1 : 0;
            if (Integer.valueOf(allow).equals(args[2])) return chain.proceed();
            args[2] = allow;
            info("prevent metered deny uid=" + args[1] + " via firewall chain=" + args[0]);
            return chain.proceed(args);
        });
    }

    Hooker uidFirewallBulkHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            if (!(args[1] instanceof SparseIntArray) || firewallChainMode((Integer) args[0]) == 0) return chain.proceed();
            SparseIntArray original = (SparseIntArray) args[1];
            Set<Integer> targets = new HashSet<>(googleUids());
            for (int index = 0; index < original.size(); index++) {
                int uid = original.keyAt(index);
                if (googleUid(uid)) targets.add(uid);
            }
            SparseIntArray updated = protectUidFirewallRules((Integer) args[0], original, targets);
            if (updated == original) return chain.proceed();
            args[1] = updated;
            info("prevent Google bulk firewall exclusion chain=" + args[0]);
            return chain.proceed(args);
        });
    }

    static SparseIntArray protectUidFirewallRules(int chain, SparseIntArray original, Set<Integer> targets) {
        int mode = firewallChainMode(chain);
        if (original == null || mode == 0 || targets.isEmpty()) return original;
        SparseIntArray updated = null;
        for (int uid : targets) {
            if (uid <= 0 || (mode > 0 ? original.get(uid, 0) == 1 : original.indexOfKey(uid) < 0)) continue;
            if (updated == null) updated = original.clone();
            if (mode > 0) updated.put(uid, 1);
            else updated.delete(uid);
        }
        return updated == null ? original : updated;
    }

    Hooker nmsFirewallBulkHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            int mode = firewallChainMode((Integer) args[0]);
            if (mode == 0 || !(args[1] instanceof int[]) || !(args[2] instanceof int[])) return chain.proceed();
            int[] originalUids = (int[]) args[1];
            int[] originalRules = (int[]) args[2];
            if (originalUids.length != originalRules.length) return chain.proceed();
            Set<Integer> targets = new HashSet<>(googleUids());
            for (int uid : originalUids) {
                if (googleUid(uid)) targets.add(uid);
            }
            targets.removeIf(uid -> uid <= 0);
            if (targets.isEmpty()) return chain.proceed();
            int[] uids = new int[originalUids.length + targets.size()];
            int[] rules = new int[uids.length];
            Set<Integer> seen = new HashSet<>();
            int size = 0;
            boolean changed = false;
            for (int index = 0; index < originalUids.length; index++) {
                int uid = originalUids[index];
                boolean target = targets.contains(uid);
                if (target && mode < 0) {
                    changed = true;
                    continue;
                }
                int rule = target ? 1 : originalRules[index];
                changed |= rule != originalRules[index];
                uids[size] = uid;
                rules[size++] = rule;
                seen.add(uid);
            }
            if (mode > 0) {
                for (int uid : targets) {
                    if (seen.add(uid)) {
                        uids[size] = uid;
                        rules[size++] = 1;
                        changed = true;
                    }
                }
            }
            if (!changed) return chain.proceed();
            args[1] = Arrays.copyOf(uids, size);
            args[2] = Arrays.copyOf(rules, size);
            info("prevent Google network management firewall exclusion chain=" + args[0]);
            return chain.proceed(args);
        });
    }

    void hookPolicy(ClassLoader cl, String className) {
        try {
            Class<?> c = Class.forName(className, false, cl);
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals("setUidPolicy") && meteredPolicyMethod(m)) {
                    rule(m).setId("allow-google-policy-" + className).intercept(oplusPolicyHook());
                }
            }
        } catch (Throwable ignored) {
        }
    }

    Hooker oplusPolicyHook() {
        return guard(Feature.GOOGLE_NETWORK, chain -> {
            Object[] args = chain.getArgs().toArray();
            if (!(args[0] instanceof Integer) || !googleUid((Integer) args[0])) return chain.proceed();
            if (!Integer.valueOf(0).equals(args[1])) info("prevent network policy uid=" + args[0]);
            args[1] = 0;
            return chain.proceed(args);
        });
    }

    @SuppressLint("WrongConstant")
    void repair(Context context) {
        if (!config.enabled(Feature.GOOGLE_NETWORK)) return;
        try {
            PackageManager pm = context.getPackageManager();
            for (String packageName : GOOGLE) {
                int uid = pm.getPackageUid(packageName, 0);
                try {
                    Class<?> c = Class.forName("android.net.OplusNetworkingControlManager");
                    Object manager = c.getMethod("getOplusNetworkingControlManager").invoke(null);
                    c.getMethod("setUidPolicy", int.class, int.class).invoke(manager, uid, 0);
                    int policy = (Integer) c.getMethod("getUidPolicy", int.class).invoke(manager, uid);
                    info("oplus policy " + packageName + "=" + policy);
                } catch (Throwable t) {
                    err("policy " + packageName, t);
                }
                try {
                    Object npm = context.getSystemService("netpolicy");
                    Class<?> nc = Class.forName("android.net.NetworkPolicyManager");
                    nc.getMethod("setUidPolicy", int.class, int.class).invoke(npm, uid, 4);
                    info("metered policy " + packageName + "=4");
                } catch (Throwable t) {
                    err("metered " + packageName, t);
                }
                try {
                    android.app.usage.UsageStatsManager us =
                            (android.app.usage.UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
                    us.getClass()
                            .getMethod("setAppStandbyBucket", String.class, int.class)
                            .invoke(us, packageName, android.app.usage.UsageStatsManager.STANDBY_BUCKET_ACTIVE);
                } catch (Throwable ignored) {
                }
                info("repaired " + packageName + " uid=" + uid);
            }
        } catch (Throwable t) {
            err("repair", t);
        }
    }

    boolean googleUid(int uid) {
        try {
            Object pm = Class.forName("android.app.AppGlobals")
                    .getMethod("getPackageManager")
                    .invoke(null);
            String[] packages = (String[]) pm.getClass()
                    .getMethod("getPackagesForUid", int.class)
                    .invoke(pm, uid);
            if (packages != null) {
                for (String pkg : packages) {
                    if (GOOGLE.contains(pkg)) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    void info(String message) {
        log(Log.INFO, TAG, message);
        status.record(message, null);
    }

    void err(String message, Throwable throwable) {
        log(Log.ERROR, TAG, message, throwable);
        status.record(message, throwable);
    }
}
