package com.gms.networkguard;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBinder;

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
        RegServiceVisibilityHooks hooks = new RegServiceVisibilityHooks(new MainHook());
        for (String pkg : new String[]{ReportingTargets.REG, ReportingTargets.OLC, "private.hidden.package", null}) {
            Chain chain = mock(Chain.class);
            when(chain.getArg(0)).thenReturn(pkg);
            when(chain.proceed()).thenReturn(true);
            boolean exception = ReportingTargets.REG.equals(pkg);
            assertEquals(!exception, hooks.visibilityHook().intercept(chain));
            verify(chain, times(exception ? 0 : 1)).proceed();
        }
    }
}
