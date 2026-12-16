package com.gms.networkguard;

import org.junit.Test;

import static org.junit.Assert.*;

public final class RuleDiagnosticsTest {
    @Test
    public void missingReportExplainsAbsenceDisabledScopeAndRuntimeWithoutClaimingHookFailure() {
        RuleDiagnostics details = new RuleDiagnostics();
        RuleStatus state = new RuleStatus();
        assertEquals(R.string.rule_reason_unknown, details.explanation(MainHook.PM, state));
        details.running = false;
        assertEquals(R.string.rule_reason_not_running, details.explanation(MainHook.PM, state));
        details.running = true;
        assertEquals(R.string.rule_reason_delivery, details.explanation(MainHook.PM, state));
        details.oldProcess = true;
        assertEquals(R.string.rule_reason_old, details.explanation(MainHook.PM, state));
        details.scoped = false;
        assertEquals(R.string.rule_reason_scope, details.explanation(MainHook.PM, state));
        details.enabled = false;
        assertEquals(R.string.rule_reason_disabled, details.explanation(MainHook.PM, state));
        details.installed = false;
        assertEquals(R.string.rule_reason_absent, details.explanation(MainHook.PM, state));
    }

    @Test
    public void zeroCountUsesActualFeatureMaskAndKeepsSystemHitsSeparateFromTargetHookLoading() {
        RuleDiagnostics details = new RuleDiagnostics();
        RuleStatus state = new RuleStatus();
        state.current = true;
        assertEquals(R.string.rule_reason_system_only, details.explanation(ReportingTargets.CT, state));
        state.loaded = true;
        details.mask = Feature.BLOCK_REPORTING.update(Feature.ALL, false);
        assertEquals(R.string.rule_reason_switch_off, details.explanation(ReportingTargets.CT, state));
        assertEquals(R.string.rule_reason_zero_calls, details.explanation(HookStatus.TELECOM, state));
        details.mask = Feature.HIDE_FRAUD_ENTRIES.update(Feature.ALL, false);
        assertEquals(R.string.rule_reason_switch_off, details.explanation("com.android.phone", state));
        assertEquals(R.string.rule_reason_zero_reporting, details.explanation(ReportingTargets.CT, state));
        state.errors = 1;
        assertEquals(R.string.rule_reason_error, details.explanation(ReportingTargets.CT, state));
    }

    @Test
    public void runtimeMatchingIncludesDeclaredSharedProcessesWithoutMatchingUnrelatedOnes() {
        assertTrue(RuleDiagnostics.matchesProcess("com.oplus.battery", "com.oplus.athena", "com.oplus.athena"));
        assertTrue(RuleDiagnostics.matchesProcess(HookStatus.TELECOM, "system", "system"));
        assertTrue(RuleDiagnostics.matchesProcess("com.oplus.safecenter", "com.oplus.safecenter", "com.oplus.safecenter:accessibility"));
        assertFalse(RuleDiagnostics.matchesProcess("com.oplus.battery", "com.oplus.athena", "com.oplus.olc"));
        assertFalse(RuleDiagnostics.matchesProcess("com.oplus.battery", "com.oplus.athena", null));
    }
}
