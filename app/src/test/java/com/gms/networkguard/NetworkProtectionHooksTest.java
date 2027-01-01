package com.gms.networkguard;

import android.util.SparseIntArray;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import io.github.libxposed.api.XposedInterface.Chain;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class NetworkProtectionHooksTest {
    private MainHook module;
    private TestPreferences preferences;

    @Before
    public void prepare() {
        module = spy(new MainHook());
        doNothing().when(module).info(anyString());
        doReturn(true).when(module).googleUid(10104);
        doReturn(false).when(module).googleUid(10999);
        doReturn(Set.of(10104, 10120)).when(module).googleUids();
        preferences = new TestPreferences();
        GuardConfig config = ReflectionHelpers.getField(module, "config");
        config.bind(preferences.preferences);
    }

    private Chain chain(Object... args) throws Throwable {
        Chain chain = mock(Chain.class);
        when(chain.getArgs()).thenReturn(Arrays.asList(args));
        when(chain.proceed()).thenReturn("original");
        when(chain.proceed(any(Object[].class))).thenAnswer(call -> call.getRawArguments()[0]);
        return chain;
    }

    @Test
    public void nighttimeWhitelistUsesOnlyNumericGoogleUidsAndDoesNotMutateImmutableInput() throws Throwable {
        List<String> source = List.of("10999", "10888:1234", "10104");
        Object[] result = (Object[]) module.oAppWhitelistHook().intercept(chain(source, 0));
        assertEquals(List.of("10999", "10888:1234", "10104"), source);
        assertEquals(List.of("10999", "10888:1234", "10104", "10120"), result[0]);
        assertEquals(0, result[1]);
        for (Object value : (List<?>) result[0]) assertFalse(value.toString().startsWith("com."));
        doReturn(Set.of(10104, 10336)).when(module).googleUids();
        result = (Object[]) module.oAppWhitelistHook().intercept(chain(source, 0));
        assertTrue(((List<?>) result[0]).contains("10336"));
        assertFalse(((List<?>) result[0]).contains("10120"));
    }

    @Test
    public void whitelistNullStopAndDisabledProtectionRemainOriginal() throws Throwable {
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (Object source : new Object[]{null, List.of(), List.of("10999")}) {
                for (int enable : new int[]{0, 1}) {
                    Chain chain = chain(source, enable);
                    boolean changes = Feature.GOOGLE_NETWORK.enabled(mask) && source instanceof List
                            && !((List<?>) source).isEmpty() && enable != 1;
                    Object result = module.oAppWhitelistHook().intercept(chain);
                    if (changes) assertTrue(result instanceof Object[]);
                    else {
                        assertEquals("original", result);
                        verify(chain).proceed();
                    }
                }
            }
        }
        preferences.cached = Feature.ALL;
        assertEquals("original", module.oAppWhitelistHook().intercept(chain(List.of("10104", "10120"), 0)));
    }

    @Test
    public void dualChannelWhitelistPreservesStopInvalidArgumentsAndFeatureSwitch() throws Throwable {
        List<String> source = List.of("10999", "10104");
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (Object input : new Object[]{null, List.of(), source}) {
                for (String iface : new String[]{null, "", "wlan0"}) {
                    for (boolean enable : new boolean[]{false, true}) {
                        Object result = module.oAppDualWhitelistHook().intercept(chain(input, iface, enable));
                        boolean changes = Feature.GOOGLE_NETWORK.enabled(mask) && input == source
                                && "wlan0".equals(iface) && enable;
                        if (changes) {
                            Object[] actual = (Object[]) result;
                            assertEquals(List.of("10999", "10104", "10120"), actual[0]);
                            assertEquals("wlan0", actual[1]);
                            assertEquals(true, actual[2]);
                        } else assertEquals("original", result);
                        assertEquals(List.of("10999", "10104"), source);
                    }
                }
            }
        }
    }

    @Test
    public void bulkAllowlistAddsGoogleWhileDenylistRemovesGoogleAndPreservesOtherEntries() {
        for (int chain : new int[]{1, 3, 4, 5, 6, 10, 2, 11, 12}) {
            SparseIntArray source = new SparseIntArray();
            source.put(10104, 2);
            source.put(10999, 2);
            SparseIntArray result = MainHook.protectUidFirewallRules(chain, source, Set.of(10104, 10120));
            assertNotSame(source, result);
            assertEquals(2, source.get(10104));
            assertEquals(-1, source.get(10120, -1));
            assertEquals(2, result.get(10999));
            if (MainHook.firewallChainMode(chain) > 0) {
                assertEquals(1, result.get(10104));
                assertEquals(1, result.get(10120));
                assertEquals(3, result.size());
            } else {
                assertEquals(-1, result.get(10104, -1));
                assertEquals(-1, result.get(10120, -1));
                assertEquals(1, result.size());
            }
        }
    }

    @Test
    public void bulkUnknownNullAndAlreadyProtectedInputsAreNotChanged() {
        SparseIntArray source = new SparseIntArray();
        source.put(10104, 1);
        source.put(10999, 2);
        for (int chain : new int[]{0, 7, 8, 9, 99}) {
            assertEquals(0, MainHook.firewallChainMode(chain));
            assertSame(source, MainHook.protectUidFirewallRules(chain, source, Set.of(10104, 10120)));
        }
        assertNull(MainHook.protectUidFirewallRules(1, null, Set.of(10104)));
        assertSame(source, MainHook.protectUidFirewallRules(1, source, Set.of(10104)));
        assertSame(source, MainHook.protectUidFirewallRules(1, source, Set.of()));
        assertSame(source, MainHook.protectUidFirewallRules(2, source, Set.of(10120)));
    }

    @Test
    public void bulkHookRespectsEveryFeatureCombinationAndUsesSnapshotWithoutMutation() throws Throwable {
        SparseIntArray source = new SparseIntArray();
        source.put(10104, 2);
        source.put(10999, 2);
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (int chainId : new int[]{1, 2, 7}) {
                Chain chain = chain(chainId, source);
                Object result = module.uidFirewallBulkHook().intercept(chain);
                if (Feature.GOOGLE_NETWORK.enabled(mask) && chainId != 7) {
                    SparseIntArray updated = (SparseIntArray) ((Object[]) result)[1];
                    assertEquals(2, updated.get(10999));
                    assertEquals(chainId == 1 ? 1 : -1, updated.get(10104, -1));
                } else assertEquals("original", result);
                assertEquals(2, source.get(10104));
                assertEquals(2, source.size());
            }
        }
    }

    @Test
    public void singleFirewallUsesUidArgumentAndChainSpecificAllowRules() throws Throwable {
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (int chainId : new int[]{1, 2, 10, 11, 12, 7}) {
                Object result = module.uidFirewallHook().intercept(chain(chainId, 10104, 2));
                if (Feature.GOOGLE_NETWORK.enabled(mask) && chainId != 7) {
                    Object[] actual = (Object[]) result;
                    assertEquals(chainId, actual[0]);
                    assertEquals(10104, actual[1]);
                    assertEquals(MainHook.firewallChainMode(chainId) > 0 ? 1 : 0, actual[2]);
                } else assertEquals("original", result);
                assertEquals("original", module.uidFirewallHook().intercept(chain(10104, 10999, 2)));
            }
        }
    }

    @Test
    public void addingMeteredAllowClearsExistingRejectInsteadOfCombiningIntoPolicyFive() throws Throwable {
        MeteredService service = new MeteredService();
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            service.policy = 1;
            Chain chain = chain(10104, 1);
            when(chain.getThisObject()).thenReturn(service);
            Object result = module.meteredPolicyHook("addUidPolicy").intercept(chain);
            if (Feature.GOOGLE_NETWORK.enabled(mask)) {
                assertNull(result);
                assertEquals(4, service.policy);
                verify(chain, never()).proceed();
            } else {
                assertEquals("original", result);
                assertEquals(1, service.policy);
            }
            assertEquals("original", module.meteredPolicyHook("addUidPolicy").intercept(chain(10999, 1)));
        }
    }

    @Test
    public void oplusAndMeteredPoliciesUseDifferentConfirmedConstantsOnlyWhenEnabled() throws Throwable {
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            Object oplus = module.oplusPolicyHook().intercept(chain(10104, 4));
            Object metered = module.meteredPolicyHook("setUidPolicy").intercept(chain(10104, 1));
            if (Feature.GOOGLE_NETWORK.enabled(mask)) {
                assertArrayEquals(new Object[]{10104, 0}, (Object[]) oplus);
                assertArrayEquals(new Object[]{10104, 4}, (Object[]) metered);
            } else {
                assertEquals("original", oplus);
                assertEquals("original", metered);
            }
            assertEquals("original", module.oplusPolicyHook().intercept(chain(10999, 4)));
        }
    }

    @Test
    public void networkManagementBulkProtectsMembershipAndPreservesPairedNonGoogleRules() throws Throwable {
        int[] sourceUids = {10999, 10104, 10888};
        int[] sourceRules = {2, 2, 0};
        for (int chainId : new int[]{1, 3, 4, 5, 6, 10, 2, 11, 12}) {
            Object[] result = (Object[]) module.nmsFirewallBulkHook().intercept(chain(chainId, sourceUids, sourceRules));
            assertEquals(chainId, result[0]);
            if (MainHook.firewallChainMode(chainId) > 0) {
                assertArrayEquals(new int[]{10999, 10104, 10888, 10120}, (int[]) result[1]);
                assertArrayEquals(new int[]{2, 1, 0, 1}, (int[]) result[2]);
            } else {
                assertArrayEquals(new int[]{10999, 10888}, (int[]) result[1]);
                assertArrayEquals(new int[]{2, 0}, (int[]) result[2]);
            }
            assertArrayEquals(new int[]{10999, 10104, 10888}, sourceUids);
            assertArrayEquals(new int[]{2, 2, 0}, sourceRules);
        }
    }

    @Test
    public void networkManagementBulkRetainsOffUnknownInvalidAndAlreadyProtectedCalls() throws Throwable {
        for (int mask = 0; mask <= Feature.ALL; mask++) {
            preferences.cached = mask;
            for (int chainId : new int[]{1, 2, 7}) {
                Chain chain = chain(chainId, new int[]{10104, 10999}, new int[]{2, 2});
                Object result = module.nmsFirewallBulkHook().intercept(chain);
                if (Feature.GOOGLE_NETWORK.enabled(mask) && chainId != 7) assertTrue(result instanceof Object[]);
                else {
                    assertEquals("original", result);
                    verify(chain).proceed();
                }
            }
        }
        preferences.cached = Feature.ALL;
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(1, null, new int[]{1})));
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(1, new int[]{10104}, null)));
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(1, new int[]{10104}, new int[0])));
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(1, new int[]{10104, 10120, 10999}, new int[]{1, 1, 2})));
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(2, new int[]{10999}, new int[]{2})));
        Object[] empty = (Object[]) module.nmsFirewallBulkHook().intercept(chain(1, new int[0], new int[0]));
        assertEquals(2, ((int[]) empty[1]).length);
        assertArrayEquals(new int[]{1, 1}, (int[]) empty[2]);
    }

    @Test
    public void networkManagementBulkUsesOriginalGoogleUidWhenContextLookupIsUnavailable() throws Throwable {
        doReturn(Set.of()).when(module).googleUids();
        Object[] result = (Object[]) module.nmsFirewallBulkHook().intercept(chain(1, new int[]{10104, 10999}, new int[]{0, 2}));
        assertArrayEquals(new int[]{10104, 10999}, (int[]) result[1]);
        assertArrayEquals(new int[]{1, 2}, (int[]) result[2]);
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(1, new int[]{10999}, new int[]{2})));
        assertEquals("original", module.nmsFirewallBulkHook().intercept(chain(1, new int[0], new int[0])));
    }

    @Test
    public void socketWhitelistAndNmsMatchingAreExactAndCauseIsNeverTreatedAsUid() throws Exception {
        assertArrayEquals(new String[]{
                "android.permission.jarjar.android.permission.flags.Flags",
                "com.android.internal.hidden_from_bootclasspath.android.permission.flags.Flags"
        }, MainHook.ANDROID_ANTI_FRAUD_FLAG_CLASSES);
        assertTrue(MainHook.oAppSocketMethod(Api.class.getMethod("destroySocket", int.class)));
        assertTrue(MainHook.oAppSocketMethod(Api.class.getMethod("destroySocketForProc", int.class, int.class)));
        assertFalse(MainHook.oAppSocketMethod(Api.class.getMethod("forceStopNetDisbaleWhitelist", int.class)));
        assertFalse(MainHook.oAppSocketMethod(Api.class.getMethod("destroySocket", String.class)));
        assertTrue(MainHook.oAppWhitelistMethod(Api.class.getMethod("networkDisableWhiteList", List.class, int.class)));
        assertFalse(MainHook.oAppWhitelistMethod(Api.class.getMethod("networkDisableWhiteList", List.class, boolean.class)));
        assertTrue(MainHook.oAppDualWhitelistMethod(Api.class.getMethod("enableDualChannelWhiteList", List.class, String.class, boolean.class)));
        assertFalse(MainHook.oAppDualWhitelistMethod(Api.class.getMethod("enableDualChannelWhiteList", List.class, String.class, int.class)));
        assertTrue(MainHook.meteredPolicyMethod(Api.class.getMethod("setUidPolicy", int.class, int.class)));
        assertFalse(MainHook.meteredPolicyMethod(Api.class.getMethod("setUidPolicy", int.class, long.class)));
        assertTrue(MainHook.uidFirewallMethod(Api.class.getMethod("setUidFirewallRuleUL", int.class, int.class, int.class)));
        assertFalse(MainHook.uidFirewallMethod(Api.class.getMethod("setUidFirewallRule", int.class, int.class, int.class)));
        assertTrue(MainHook.uidFirewallMethod(Api.class.getMethod("setFirewallUidRule", int.class, int.class, int.class)));
        assertFalse(MainHook.uidFirewallMethod(Api.class.getMethod("setFirewallUidRule", int.class, long.class, int.class)));
        assertFalse(MainHook.uidFirewallMethod(Api.class.getMethod("setUidFirewallRuleUL", int.class, long.class, int.class)));
        assertTrue(MainHook.uidFirewallBulkMethod(Api.class.getMethod("setUidFirewallRulesUL", int.class, SparseIntArray.class)));
        assertFalse(MainHook.uidFirewallBulkMethod(Api.class.getMethod("setUidFirewallRulesUL", int.class, SparseIntArray.class, int.class)));
        assertTrue(MainHook.nmsFirewallBulkMethod(Api.class.getMethod("setFirewallUidRules", int.class, int[].class, int[].class)));
        assertFalse(MainHook.nmsFirewallBulkMethod(Api.class.getMethod("setFirewallUidRules", int.class, int[].class, long[].class)));
    }

    public static final class MeteredService {
        int policy;
        public void setUidPolicy(int uid, int value) { policy = value; }
    }

    public abstract static class Api {
        public abstract void destroySocket(int uid);
        public abstract void destroySocket(String uid);
        public abstract void destroySocketForProc(int uid, int pid);
        public abstract void forceStopNetDisbaleWhitelist(int cause);
        public abstract int networkDisableWhiteList(List<String> uids, int enable);
        public abstract int networkDisableWhiteList(List<String> uids, boolean enable);
        public abstract int enableDualChannelWhiteList(List<String> uids, String iface, boolean enable);
        public abstract int enableDualChannelWhiteList(List<String> uids, String iface, int enable);
        public abstract void setUidPolicy(int uid, int policy);
        public abstract void setUidPolicy(int uid, long policy);
        public abstract void setUidFirewallRuleUL(int chain, int uid, int rule);
        public abstract void setUidFirewallRule(int chain, int uid, int rule);
        public abstract void setUidFirewallRuleUL(int chain, long uid, int rule);
        public abstract void setFirewallUidRule(int chain, int uid, int rule);
        public abstract void setFirewallUidRule(int chain, long uid, int rule);
        public abstract void setUidFirewallRulesUL(int chain, SparseIntArray rules);
        public abstract void setUidFirewallRulesUL(int chain, SparseIntArray rules, int toggle);
        public abstract void setFirewallUidRules(int chain, int[] uids, int[] rules);
        public abstract void setFirewallUidRules(int chain, int[] uids, long[] rules);
    }
}
