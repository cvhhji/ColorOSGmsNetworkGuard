package com.gms.networkguard;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBinder;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface.Chain;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class RegServiceVisibilityHooksTest {
    @Test
    public void packageListExceptionIsLimitedToManagementCallers() {
        assertTrue(RegServiceVisibilityHooks.managementCaller(0, null));
        assertTrue(RegServiceVisibilityHooks.managementCaller(2000, null));
        assertTrue(RegServiceVisibilityHooks.managementCaller(10486, new String[]{"org.lsposed.manager"}));
        assertTrue(RegServiceVisibilityHooks.managementCaller(10458, new String[]{"com.gms.networkguard"}));
        assertFalse(RegServiceVisibilityHooks.managementCaller(1000, new String[]{"android", "com.oplus.olc"}));
        assertFalse(RegServiceVisibilityHooks.managementCaller(10234, new String[]{ReportingTargets.REG}));
        assertFalse(RegServiceVisibilityHooks.managementCaller(10120, new String[]{"com.android.vending"}));
        assertFalse(RegServiceVisibilityHooks.managementCaller(19999, null));
    }

    @Test
    public void shellCanSeeOnlyRegServiceAndOtherPackagesKeepOriginalFiltering() throws Throwable {
        ShadowBinder.setCallingUid(2000);
        MainHook module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        RegServiceVisibilityHooks hooks = new RegServiceVisibilityHooks(module);
        for (String pkg : new String[]{ReportingTargets.REG, ReportingTargets.OLC, "private.hidden.package", null}) {
            Chain chain = mock(Chain.class);
            when(chain.getArg(0)).thenReturn(pkg);
            when(chain.proceed()).thenReturn(true);
            boolean exception = ReportingTargets.REG.equals(pkg);
            assertEquals(!exception, hooks.visibilityHook().intercept(chain));
            verify(chain, times(exception ? 0 : 1)).proceed();
        }
    }

    @Test
    public void deoptimizationIsLimitedToExactPackageEnumerationCallers() {
        int selected = 0;
        for (Method method : Enumeration.class.getDeclaredMethods()) {
            boolean expected = method.getName().startsWith("getInstalled") && method.getParameterTypes()[0] == long.class;
            assertEquals(expected, RegServiceVisibilityHooks.enumerationCaller(method));
            if (expected) selected++;
        }
        assertEquals(3, selected);
    }

    @Test
    public void delegatedSystemQueryDoesNotAllowRemoteAppsSharingSystemUid() {
        assertTrue(RegServiceVisibilityHooks.localSystemQuery(1000, 4174, 4174));
        assertFalse(RegServiceVisibilityHooks.localSystemQuery(1000, 10380, 4174));
        assertFalse(RegServiceVisibilityHooks.localSystemQuery(10486, 4174, 4174));
    }

    public abstract static class Enumeration {
        public abstract Object getInstalledPackages(long flags, int user);
        public abstract Object getInstalledPackagesBody(long flags, int user, int uid);
        public abstract Object getInstalledApplications(long flags, int user, int uid, boolean force);
        public abstract Object getInstalledPackages(int flags, int user);
        public abstract Object queryIntentActivities(long flags, int user);
    }
}
