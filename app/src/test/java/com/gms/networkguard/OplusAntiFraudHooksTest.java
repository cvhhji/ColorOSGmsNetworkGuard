package com.gms.networkguard;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import android.os.Bundle;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.Hooker;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class OplusAntiFraudHooksTest {
    private MainHook module;
    private TestPreferences preferences;
    private OplusAntiFraudHooks hooks;

    @Before
    public void prepare() {
        module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        doNothing().when(module).err(anyString(), any(Throwable.class));
        preferences = new TestPreferences();
        GuardConfig config = ReflectionHelpers.getField(module, "config");
        config.bind(preferences.preferences);
        hooks = new OplusAntiFraudHooks(module);
    }

    @Test
    public void missing302ProfilesDoNotFallBackToObsoleteRomClasses() {
        List<String> requested = new ArrayList<>();
        ClassLoader loader = new ClassLoader(null) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                requested.add(name);
                throw new ClassNotFoundException(name);
            }
        };
        hooks.phoneManager(loader);
        hooks.phoneSettings(loader);
        hooks.blacklist(loader);
        hooks.securityGuard(loader);
        assertEquals(Arrays.asList("o32", "com.android.phone.OplusCallFeaturesSetting$a",
                "I4.f", "com.oplus.blacklistapp.callintercept.settings.J", "p", "j6",
                "com.oplus.securityguard.antifraud.data.collection.AppSwitchNotifyProvider",
                "com.oplus.securityguard.data.SecurityEventProvider"), requested);
        assertArrayEquals(new String[]{"q", "r", "H", "y0", "s", "D"},
                OplusAntiFraudHooks.MANAGER_302);
    }

    @Test
    public void fraudRulesDoNotDisableOrdinaryMarkedNumberInterception() throws Throwable {
        Hooker hook = hooks.fraudNumberHook();
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (String key : new String[]{"oplus_customize_harass_intercept_mark_number_fraud_v2",
                    "oplus_customize_harass_intercept_mark_number_fraud",
                    "oplus_customize_harass_intercept_mark_number_harass",
                    "oplus_customize_harass_intercept_mark_number_advertising", "white_list", null}) {
                Chain chain = mock(Chain.class);
                when(chain.getArg(1)).thenReturn(key);
                when(chain.proceed()).thenReturn(true);
                boolean block = Feature.ANTI_FRAUD.enabled(mask) && OplusAntiFraudHooks.isFraudRule(key);
                assertEquals(!block, hook.intercept(chain));
                verify(chain, times(block ? 0 : 1)).proceed();
            }
        }
    }

    @Test
    public void preferencesFollowOnlyEntrySwitchAndRestoreOriginalVisibility() throws Throwable {
        Fragment fragment = new Fragment();
        fragment.values.put("oplus_ai_voice_detect", new Preference(true));
        fragment.values.put("voice_anti_fraud_detect", new Preference(false));
        fragment.values.put("normal_call_setting", new Preference(true));
        Chain chain = mock(Chain.class);
        when(chain.getThisObject()).thenReturn(fragment);
        Object original = new Object();
        when(chain.proceed()).thenReturn(original);
        Hooker hook = hooks.preferenceHook(OplusAntiFraudHooks.PHONE_KEYS);
        assertSame(original, hook.intercept(chain));
        assertFalse(fragment.values.get("oplus_ai_voice_detect").visible);
        assertFalse(fragment.values.get("voice_anti_fraud_detect").visible);
        assertTrue(fragment.values.get("normal_call_setting").visible);
        preferences.cached = Feature.ANTI_FRAUD.update(Feature.ALL, false);
        hook.intercept(chain);
        assertFalse(fragment.values.get("oplus_ai_voice_detect").visible);
        preferences.cached = Feature.HIDE_FRAUD_ENTRIES.update(Feature.ALL, false);
        hook.intercept(chain);
        assertTrue(fragment.values.get("oplus_ai_voice_detect").visible);
        assertFalse(fragment.values.get("voice_anti_fraud_detect").visible);
        preferences.cached = Feature.ALL;
        hook.intercept(chain);
        assertFalse(fragment.values.get("oplus_ai_voice_detect").visible);
        verify(chain, times(4)).proceed();
        verify(module, never()).err(anyString(), any(Throwable.class));
    }

    @Test
    public void securityProviderLeavesUnrelatedActionsAndDisabledFeatureUntouched() throws Throwable {
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (String action : new String[]{"detectFraud", "updateFraudSequenceRecords",
                    "notifyFraudAppChanged", "syncAdIdentifyConfig", "getSecurityConfig", null}) {
                Chain chain = mock(Chain.class);
                when(chain.getArg(0)).thenReturn(action);
                Bundle original = new Bundle();
                when(chain.proceed()).thenReturn(original);
                Object result = hooks.securityEventHook().intercept(chain);
                boolean target = "detectFraud".equals(action) || "updateFraudSequenceRecords".equals(action)
                        || "notifyFraudAppChanged".equals(action);
                if (target && Feature.ANTI_FRAUD.enabled(mask)) {
                    assertNotSame(original, result);
                    assertEquals(0, ((Bundle) result).getInt("fraud_result"));
                    verify(chain, never()).proceed();
                } else {
                    assertSame(original, result);
                    verify(chain).proceed();
                }
            }
        }
    }

    @Test
    public void inCallEventsPreserveAllOtherConnectionEventsAcrossFeatureCombinations() throws Throwable {
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (String event : new String[]{"android.telecom.event.AI_CALL_ANTI_FRAUD",
                    "android.telecom.event.AI_voice_detect", "android.telecom.event.CALL_REMOTELY_HELD",
                    "ordinary_ai_call", null}) {
                Chain chain = mock(Chain.class);
                when(chain.getArg(1)).thenReturn(event);
                hooks.inCallEventHook().intercept(chain);
                boolean block = Feature.ANTI_FRAUD.enabled(mask) && TelecomAntiFraudHooks.isAntiFraudEvent(event);
                verify(chain, times(block ? 0 : 1)).proceed();
            }
        }
    }

    @Test
    public void missingPreferencesStillRunOriginalLifecycle() throws Throwable {
        Chain chain = mock(Chain.class);
        when(chain.getThisObject()).thenReturn(new Fragment());
        hooks.preferenceHook(OplusAntiFraudHooks.PHONE_KEYS).intercept(chain);
        verify(chain).proceed();
        verify(module, never()).err(anyString(), any(Throwable.class));
    }

    public static final class Fragment {
        final Map<String, Preference> values = new HashMap<>();
        public Preference findPreference(CharSequence key) { return values.get(key.toString()); }
    }

    public static final class Preference {
        boolean visible;
        Preference(boolean visible) { this.visible = visible; }
        public void setVisible(boolean visible) { this.visible = visible; }
        public boolean isVisible() { return visible; }
    }
}
