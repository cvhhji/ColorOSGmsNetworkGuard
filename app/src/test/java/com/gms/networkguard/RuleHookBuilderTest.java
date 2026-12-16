package com.gms.networkguard;

import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class RuleHookBuilderTest {
    @Test
    public void registrationCountsOnlyReturnedHandlesAndDoesNotDuplicateReplacedRules() throws Exception {
        HookStatus status = new HookStatus();
        status.start(ReportingTargets.REG);
        Method method = String.class.getDeclaredMethod("isEmpty");
        XposedInterface.HookBuilder delegate = mock(XposedInterface.HookBuilder.class, RETURNS_SELF);
        XposedInterface.HookHandle handle = mock(XposedInterface.HookHandle.class);
        when(delegate.intercept(any())).thenReturn(handle);
        RuleHookBuilder tracked = new RuleHookBuilder(delegate, status, ReportingTargets.REG, method);
        tracked.setId("first").setPriority(10).intercept(chain -> null);
        tracked.intercept(chain -> null);
        Bundle report = status.snapshot().get(0);
        assertEquals(1, report.getStringArrayList("rules").size());
        assertEquals(1, report.getStringArrayList("installed").size());
        verify(delegate).setPriority(10);
        XposedInterface.HookBuilder failure = mock(XposedInterface.HookBuilder.class, RETURNS_SELF);
        when(failure.intercept(any())).thenThrow(new IllegalArgumentException("registration failed"));
        RuleHookBuilder failed = new RuleHookBuilder(failure, status, ReportingTargets.REG, method);
        failed.setId("second");
        assertThrows(IllegalArgumentException.class, () -> failed.intercept(chain -> null));
        report = status.snapshot().get(0);
        assertEquals(2, report.getStringArrayList("rules").size());
        assertEquals(1, report.getStringArrayList("installed").size());
        report.getStringArrayList("rules").clear();
        assertEquals(2, status.snapshot().get(0).getStringArrayList("rules").size());
    }

    @Test
    public void sharedProcessPackageRegistrationUsesTargetThenRestoresSystemAttribution() throws Exception {
        HookStatus status = new HookStatus();
        status.start("system");
        status.beginRegistration(HookStatus.TELECOM);
        assertEquals(HookStatus.TELECOM, status.registrationTarget());
        String key = RuleHookBuilder.key(String.class.getDeclaredMethod("isEmpty"), "rule");
        assertTrue(key.matches("[0-9a-f]{64}"));
        status.rule(status.registrationTarget(), key, true);
        status.endRegistration();
        assertEquals("system", status.registrationTarget());
        assertEquals(HookStatus.TELECOM, status.snapshot().get(0).getString("target"));
        assertEquals("system", status.snapshot().get(0).getString("origin"));
    }
}
