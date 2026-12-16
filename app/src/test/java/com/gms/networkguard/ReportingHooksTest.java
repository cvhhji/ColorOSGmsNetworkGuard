package com.gms.networkguard;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.Hooker;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class ReportingHooksTest {
    private MainHook module;
    private TestPreferences preferences;

    @Before
    public void prepare() {
        module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        doNothing().when(module).err(anyString(), any(Throwable.class));
        preferences = new TestPreferences();
        GuardConfig config = ReflectionHelpers.getField(module, "config");
        config.bind(preferences.preferences);
    }

    @Test
    public void registrationControlsFollowOnlyReportingForEveryFeatureMask() throws Throwable {
        for (String pkg : ReportingTargets.PACKAGES) {
            Hooker hooker = new ReportingHooks(module, pkg).blocked("collection", chain -> null);
            for (int mask = 0; mask <= Feature.ALL; mask++) {
                preferences.cached = mask;
                Chain chain = mock(Chain.class);
                Object original = new Object();
                when(chain.proceed()).thenReturn(original);
                assertSame(Feature.BLOCK_REPORTING.enabled(mask) ? null : original, hooker.intercept(chain));
                verify(chain, times(Feature.BLOCK_REPORTING.enabled(mask) ? 0 : 1)).proceed();
            }
        }
    }

    @Test
    public void olcBootSignalAlwaysRunsOriginalForEveryFeatureMask() throws Throwable {
        Hooker hooker = new ReportingHooks(module, ReportingTargets.OLC).bootSignal();
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            Chain chain = mock(Chain.class);
            Object original = new Object();
            when(chain.proceed()).thenReturn(original);
            assertSame(original, hooker.intercept(chain));
            verify(chain).proceed();
        }
    }

    @Test
    public void collectionProviderReturnsFailureButKeepsPresenceAndUnknownMethods() throws Throwable {
        Hooker hooker = new ReportingHooks(module, ReportingTargets.REG).collectionProvider();
        Chain chain = mock(Chain.class);
        when(chain.getArg(0)).thenReturn("cn.richinfo.dmyk.method.collectData");
        Bundle result = (Bundle) hooker.intercept(chain);
        assertEquals(-1, result.getInt("extra_request_code"));
        verify(chain, never()).proceed();
        Object original = new Object();
        when(chain.proceed()).thenReturn(original);
        for (String method : new String[]{"cn.richinfo.dmyk.method.existCheck", "unknown"}) {
            when(chain.getArg(0)).thenReturn(method);
            assertSame(original, hooker.intercept(chain));
        }
        when(chain.getArg(0)).thenReturn("cn.richinfo.dmyk.method.collectData");
        preferences.cached = Feature.BLOCK_REPORTING.update(Feature.ALL, false);
        assertSame(original, hooker.intercept(chain));
    }

    @Test
    public void serviceLookupBlocksExplicitAndResolvedImplicitTargetsButPreservesBootAndOtherPackages() throws Throwable {
        Hooker hooker = new ReportingServiceHooks(module).lookup(
                Lookup.class.getField("record"), Record.class.getField("name"));
        ComponentName boot = new ComponentName(ReportingTargets.OLC, ReportingTargets.BOOT_SERVICE);
        ComponentName log = new ComponentName(ReportingTargets.OLC, "com.oplus.olc.crashbox.CrashMonitorService");
        Chain explicit = mock(Chain.class);
        when(explicit.getArgs()).thenReturn(List.of(new Intent().setComponent(log)));
        assertNull(hooker.intercept(explicit));
        verify(explicit, never()).proceed();

        for (ComponentName component : new ComponentName[]{boot, log,
                new ComponentName("com.other.app", log.getClassName())}) {
            Chain implicit = mock(Chain.class);
            when(implicit.getArgs()).thenReturn(List.of(new Intent("test.action")));
            Lookup result = new Lookup(component);
            when(implicit.proceed()).thenReturn(result);
            assertSame(component.equals(log) ? null : result, hooker.intercept(implicit));
            verify(implicit).proceed();
        }
        preferences.cached = Feature.BLOCK_REPORTING.update(Feature.ALL, false);
        Object original = new Object();
        when(explicit.proceed()).thenReturn(original);
        assertSame(original, hooker.intercept(explicit));
    }

    @Test
    public void packageAndServiceNamesBothDetermineTargets() {
        for (String name : ReportingTargets.REG_SERVICES) {
            assertTrue(ReportingTargets.blocks(new ComponentName(ReportingTargets.REG, name)));
            assertFalse(ReportingTargets.blocks(new ComponentName("com.other.app", name)));
        }
        for (String name : ReportingTargets.CT_SERVICES) {
            assertTrue(ReportingTargets.blocks(new ComponentName(ReportingTargets.CT, name)));
        }
        assertFalse(ReportingTargets.blocks(new ComponentName(ReportingTargets.REG, "com.other.Service")));
        assertFalse(ReportingTargets.blocks(new ComponentName(ReportingTargets.OLC, ReportingTargets.BOOT_SERVICE)));
        assertFalse(ReportingTargets.blocks(new ComponentName(ReportingTargets.OLC, ".service.OlcService")));
        assertTrue(ReportingTargets.blocks(new ComponentName(ReportingTargets.OLC, "com.other.Service")));
        assertFalse(ReportingTargets.blocks(null));
    }

    public static final class Lookup {
        public final Record record;
        Lookup(ComponentName name) { record = new Record(name); }
    }

    public static final class Record {
        public final ComponentName name;
        Record(ComponentName name) { this.name = name; }
    }
}
