package com.gms.networkguard;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.Hooker;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class OAppNetControlHooksTest {
    private MainHook module;
    private TestPreferences preferences;

    @Before
    public void prepare() {
        module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        doReturn(true).when(module).googleUid(10104);
        doReturn(false).when(module).googleUid(10999);
        preferences = new TestPreferences();
        GuardConfig config = ReflectionHelpers.getField(module, "config");
        config.bind(preferences.preferences);
    }

    @Test
    public void managerAndServiceUseTheSameAllowHookWithoutOppositePolarity() {
        ClassLoader loader = getClass().getClassLoader();
        doNothing().when(module).hookNms(loader);
        doNothing().when(module).hookPolicy(eq(loader), anyString());
        doNothing().when(module).hookOAppNetControl(eq(loader), anyString());
        module.hookNetworking(loader);
        verify(module).hookOAppNetControl(loader, "com.android.server.nwpower.OAppNetControlService");
        verify(module).hookOAppNetControl(loader, "android.nwpower.OAppNetControlManager");
    }

    @Test
    public void everyFeatureCombinationOnlyChangesGoogleAllowAndPreservesRemainingArguments() throws Throwable {
        Hooker hook = module.oAppFirewallHook();
        Object original = new Object();
        Object allowed = new Object();
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (int uid : new int[]{10104, 10999}) {
                for (boolean input : new boolean[]{false, true}) {
                    for (List<Object> args : List.of(List.<Object>of(uid, input), List.<Object>of(uid, input, 7, 9))) {
                        Chain chain = mock(Chain.class);
                        when(chain.getArgs()).thenReturn(args);
                        when(chain.proceed()).thenReturn(original);
                        when(chain.proceed(any(Object[].class))).thenReturn(allowed);
                        boolean changes = Feature.GOOGLE_NETWORK.enabled(mask) && uid == 10104;
                        assertSame(changes ? allowed : original, hook.intercept(chain));
                        if (changes) {
                            Object[] expected = args.toArray();
                            expected[1] = true;
                            verify(chain).proceed(expected);
                            verify(chain, never()).proceed();
                        } else {
                            verify(chain).proceed();
                            verify(chain, never()).proceed(any(Object[].class));
                        }
                        assertEquals(input, args.get(1));
                    }
                }
            }
        }
    }

    @Test
    public void nestedManagerServiceAndLegacyCallsNeverTurnAllowBackIntoDeny() throws Throwable {
        Hooker hook = module.oAppFirewallHook();
        Object[] args = {10104, false};
        for (int layer = 0; layer < 3; layer++) {
            Chain chain = mock(Chain.class);
            when(chain.getArgs()).thenReturn(Arrays.asList(args));
            when(chain.proceed(any(Object[].class))).thenAnswer(call -> call.getRawArguments()[0]);
            args = (Object[]) hook.intercept(chain);
            assertEquals(10104, args[0]);
            assertEquals(true, args[1]);
        }
    }

    @Test
    public void methodMatchingRejectsDifferentParameterMeaningsAndUnsupportedOverloads() {
        int selected = 0;
        for (Method method : FirewallApi.class.getDeclaredMethods()) {
            boolean expected = method.getReturnType() == void.class
                    && ((method.getParameterCount() == 2 && method.getParameterTypes()[0] == int.class
                    && method.getParameterTypes()[1] == boolean.class
                    && !method.getName().equals("unrelated"))
                    || (method.getName().equals("setFirewallWithArgs")
                    && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class, boolean.class, int.class, int.class})));
            assertEquals(method.toString(), expected, MainHook.oAppFirewallMethod(method));
            if (expected) selected++;
        }
        assertEquals(3, selected);
    }

    public abstract static class FirewallApi {
        public abstract void setFirewall(int uid, boolean allow);
        public abstract void legacySetFirewall(int uid, boolean allow);
        public abstract void setFirewallWithArgs(int uid, boolean allow, int netrestore, int scenes);
        public abstract void setFirewall(int uid, int policy);
        public abstract void setFirewall(long uid, boolean allow);
        public abstract void setFirewall(int uid, boolean allow, int extra);
        public abstract void setFirewallWithArgs(int uid, boolean allow, String reason, int scenes);
        public abstract boolean legacySetFirewall(int uid, Boolean allow);
        public abstract void unrelated(int uid, boolean allow);
    }
}
