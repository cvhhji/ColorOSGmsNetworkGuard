package com.gms.networkguard;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBinder;
import org.robolectric.shadows.ShadowProcess;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class HookStatusTest {
    private Context context;
    private HookStatusProvider provider;

    @Before
    public void prepare() {
        ShadowProcess.setPid(4001);
        context = RuntimeEnvironment.getApplication();
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 7);
        provider = Robolectric.buildContentProvider(HookStatusProvider.class).create().get();
    }

    @Test
    public void moduleLoadAndZeroHookCountDoNotClaimSuccessfulHooks() {
        HookStatus status = new HookStatus();
        status.start(ReportingTargets.OLC);
        status.record("loaded " + ReportingTargets.OLC, null);
        status.record("OLC reporting hooks=0", null);
        assertTrue(status.snapshot().isEmpty());
        status.record("OLC reporting hooks=19", null);
        assertTrue(status.snapshot().get(0).getBoolean("loaded"));
        assertEquals(0, status.snapshot().get(0).getLong("hits"));
    }

    @Test
    public void systemInterceptionIsAttributedToTargetWithoutClaimingItsHooksLoaded() {
        HookStatus status = new HookStatus();
        status.start("system_server");
        status.record("reporting service lookup hooks=3", null);
        status.record("blocked reporting service com.oplus.olc/.service.AlarmService", null);
        ArrayList<Bundle> records = status.snapshot();
        Bundle olc = records.stream().filter(value -> ReportingTargets.OLC.equals(value.getString("target"))).findFirst().orElseThrow();
        assertEquals("system", olc.getString("origin"));
        assertEquals(1, olc.getLong("hits"));
        assertFalse(olc.getBoolean("loaded"));
        olc.putLong("hits", 900);
        assertEquals(1, status.snapshot().stream().filter(value -> ReportingTargets.OLC.equals(value.getString("target")))
                .findFirst().orElseThrow().getLong("hits"));
    }

    @Test
    public void errorReportDoesNotCopyExceptionMessagesOrStackTraces() {
        HookStatus status = new HookStatus();
        status.start(ReportingTargets.REG);
        status.record("collector#method", new IllegalStateException("private payload"));
        Bundle record = status.snapshot().get(0);
        assertEquals(1, record.getLong("errors"));
        assertEquals("collector#method · IllegalStateException", record.getString("error"));
        assertFalse(record.toString().contains("private payload"));
    }

    @Test
    public void customBatteryProcessUsesLoadedPackageIdentityAndDeclaredProcessName() throws Exception {
        HookStatus status = new HookStatus();
        status.start("com.oplus.athena");
        status.packageReady("com.oplus.athena");
        status.record("unrelated hooks=1", null);
        assertTrue(status.snapshot().isEmpty());
        status.packageReady("com.oplus.battery");
        status.record("OAppNetControl hooks ready android.nwpower.OAppNetControlManager", null);
        Bundle report = status.snapshot().get(0);
        assertEquals("com.oplus.battery", report.getString("origin"));
        assertEquals("com.oplus.athena", report.getString("process"));
        assertTrue(report.getBoolean("loaded"));
        PackageManager manager = mock(PackageManager.class);
        when(manager.getPackagesForUid(1000)).thenReturn(new String[]{"com.oplus.battery"});
        ApplicationInfo app = new ApplicationInfo();
        app.processName = "com.oplus.athena";
        when(manager.getApplicationInfo("com.oplus.battery", 0)).thenReturn(app);
        assertTrue(HookStatusProvider.authorized(manager, 1000, "com.oplus.battery", "com.oplus.athena"));
        assertFalse(HookStatusProvider.authorized(manager, 1000, "com.oplus.battery", "system_server"));
        assertFalse(HookStatusProvider.authorized(manager, 9999, "com.oplus.battery", "com.oplus.athena"));
    }

    @Test
    public void telecomInSystemGetsItsOwnVerifiedHookReportAndCountsPreventedActions() throws Exception {
        HookStatus status = new HookStatus();
        status.start("system");
        status.packageReady(HookStatus.TELECOM);
        status.record("Telecom anti-fraud hooks=3 profile=t5", null);
        status.record("prevented Telecom anti-fraud-center call interception", null);
        Bundle report = status.snapshot().get(0);
        assertEquals(HookStatus.TELECOM, report.getString("target"));
        assertEquals("system", report.getString("origin"));
        assertTrue(report.getBoolean("loaded"));
        assertEquals(1, report.getLong("hits"));
        ShadowBinder.setCallingUid(Process.SYSTEM_UID);
        submit(report);
        RuleStatus result = RuleStatus.read(HookStatus.TELECOM, HookStatusProvider.read(context), BuildConfig.VERSION_CODE);
        assertTrue(result.loaded);
        assertEquals(1, result.hits);
    }

    @Test
    public void statusSenderMustOwnOriginPackageAndCannotImpersonateSystem() {
        PackageManager manager = mock(PackageManager.class);
        when(manager.getPackagesForUid(10234)).thenReturn(new String[]{ReportingTargets.REG});
        assertTrue(HookStatusProvider.authorized(manager, 10234, ReportingTargets.REG, ReportingTargets.REG));
        assertFalse(HookStatusProvider.authorized(manager, 10234, ReportingTargets.OLC, ReportingTargets.OLC));
        assertFalse(HookStatusProvider.authorized(manager, 10234, ReportingTargets.REG, "system_server"));
        assertFalse(HookStatusProvider.authorized(manager, 10234, "system", "system_server"));
        assertTrue(HookStatusProvider.authorized(manager, Process.SYSTEM_UID, "system", "system_server"));
        assertFalse(HookStatusProvider.authorized(manager, Process.SYSTEM_UID, "system", ReportingTargets.OLC));
    }

    @Test
    public void reportVisibilityGrantsOnlyWriteAccessToInstalledTargetsAndContinuesAfterFailure() throws Exception {
        Context owner = mock(Context.class);
        PackageManager manager = mock(PackageManager.class);
        when(owner.getPackageManager()).thenReturn(manager);
        when(manager.getPackageUid(anyString(), eq(0))).thenThrow(new PackageManager.NameNotFoundException());
        doReturn(10234).when(manager).getPackageUid(ReportingTargets.REG, 0);
        doReturn(10130).when(manager).getPackageUid(ReportingTargets.CT, 0);
        doThrow(new SecurityException("private payload")).when(owner).grantUriPermission(
                ReportingTargets.REG, HookStatus.URI, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        HookStatusProvider.grantReportAccess(owner);
        verify(owner).grantUriPermission(ReportingTargets.REG, HookStatus.URI, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        verify(owner).grantUriPermission(ReportingTargets.CT, HookStatus.URI, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        verify(owner, times(2)).grantUriPermission(anyString(), any(), anyInt());
        ProviderInfo declared = context.getPackageManager().resolveContentProvider(HookStatus.URI.getAuthority(), 0);
        assertNotNull(declared);
        assertTrue(declared.grantUriPermissions);
        assertTrue(declared.directBootAware);
    }

    @Test
    public void currentProcessReplacesOldPidAndLateSnapshotsCannotOverwriteNewerReports() throws Exception {
        ShadowBinder.setCallingUid(Process.SYSTEM_UID);
        submit(record(10, 1, 1, 2));
        submit(record(10, 1, 3, 7));
        submit(record(10, 1, 2, 4));
        assertEquals(7, HookStatusProvider.read(context).getJSONObject(0).getLong("hits"));
        submit(record(11, 2, 1, 1));
        submit(record(10, 1, 4, 9));
        JSONArray records = HookStatusProvider.read(context);
        assertEquals(1, records.length());
        assertEquals(11, records.getJSONObject(0).getInt("pid"));
        assertEquals(1, records.getJSONObject(0).getLong("hits"));
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 8);
        assertEquals(0, HookStatusProvider.read(context).length());
        submit(record(12, 1, 1, 0));
        assertEquals(12, HookStatusProvider.read(context).getJSONObject(0).getInt("pid"));
    }

    @Test
    public void untrustedProviderCallsCannotReadOrReplaceReports() throws Exception {
        ShadowBinder.setCallingUid(Process.SYSTEM_UID);
        submit(record(10, 1, 1, 2));
        ShadowBinder.setCallingUid(19999);
        assertThrows(SecurityException.class, () -> submit(record(10, 1, 2, 900)));
        assertEquals(2, HookStatusProvider.read(context).getJSONObject(0).getLong("hits"));
        assertThrows(SecurityException.class, () -> provider.query(HookStatus.URI, null, null, null, null));
        assertThrows(SecurityException.class, () -> provider.insert(HookStatus.URI, new ContentValues()));
        assertThrows(IllegalArgumentException.class, () -> provider.call("read", null, new Bundle()));
    }

    @Test
    public void oldVersionAndSystemHitsDoNotClaimCurrentTargetHookSuccess() throws Exception {
        JSONArray records = new JSONArray();
        records.put(new JSONObject().put("target", ReportingTargets.OLC).put("origin", ReportingTargets.OLC)
                .put("code", 1).put("loaded", true).put("hits", 100));
        records.put(new JSONObject().put("target", ReportingTargets.OLC).put("origin", "system")
                .put("code", 2).put("loaded", false).put("hits", 4));
        RuleStatus state = RuleStatus.read(ReportingTargets.OLC, records, 2);
        assertTrue(state.current);
        assertTrue(state.previous);
        assertFalse(state.loaded);
        assertEquals(4, state.hits);
        assertEquals(0, state.errors);
        RuleStatus missing = RuleStatus.read(ReportingTargets.REG, records, 2);
        assertFalse(missing.current);
        assertFalse(missing.previous);
        assertFalse(missing.loaded);
    }

    @Test
    public void successfulRuleSetsAreDeduplicatedAcrossProcessesAndExcludeOldOrSystemOnlyReports() throws Exception {
        JSONArray records = new JSONArray();
        records.put(new JSONObject().put("target", ReportingTargets.REG).put("origin", ReportingTargets.REG)
                .put("code", 71).put("rules", new JSONArray(List.of("a", "b"))).put("installed", new JSONArray(List.of("a"))));
        records.put(new JSONObject().put("target", ReportingTargets.REG).put("origin", ReportingTargets.REG)
                .put("code", 71).put("rules", new JSONArray(List.of("b", "c"))).put("installed", new JSONArray(List.of("b", "c"))));
        records.put(new JSONObject().put("target", ReportingTargets.REG).put("origin", "system")
                .put("code", 71).put("rules", new JSONArray(List.of("system-rule"))).put("installed", new JSONArray(List.of("system-rule"))));
        records.put(new JSONObject().put("target", ReportingTargets.REG).put("origin", ReportingTargets.REG)
                .put("code", 70).put("rules", new JSONArray(List.of("old-rule"))).put("installed", new JSONArray(List.of("old-rule"))));
        RuleStatus state = RuleStatus.read(ReportingTargets.REG, records, 71);
        assertTrue(state.rulesReported);
        assertEquals(3, state.rules.size());
        assertEquals(3, state.installed.size());
    }

    @Test
    public void providerRejectsInstalledRuleIdsThatWereNotAttempted() throws Exception {
        ShadowBinder.setCallingUid(Process.SYSTEM_UID);
        Bundle valid = record(10, 1, 1, 0);
        valid.putString("target", HookStatus.TELECOM);
        valid.putStringArrayList("rules", new ArrayList<>(List.of("a".repeat(64), "b".repeat(64))));
        valid.putStringArrayList("installed", new ArrayList<>(List.of("a".repeat(64))));
        submit(valid);
        assertEquals(2, HookStatusProvider.read(context).getJSONObject(0).getJSONArray("rules").length());
        valid.putStringArrayList("installed", new ArrayList<>(List.of("c".repeat(64))));
        assertThrows(IllegalArgumentException.class, () -> submit(valid));
        assertEquals(1, HookStatusProvider.read(context).getJSONObject(0).getJSONArray("installed").length());
    }

    private Bundle record(int pid, long started, long sequence, long hits) {
        Bundle record = new Bundle();
        record.putString("target", ReportingTargets.OLC);
        record.putString("origin", "system");
        record.putString("process", "system_server");
        record.putString("version", "test");
        record.putInt("code", BuildConfig.VERSION_CODE);
        record.putInt("pid", pid);
        record.putLong("started", started);
        record.putLong("sequence", sequence);
        record.putLong("hits", hits);
        return record;
    }

    private void submit(Bundle record) {
        Bundle extras = new Bundle();
        extras.putParcelableArrayList("records", new ArrayList<>(List.of(record)));
        provider.call("report", null, extras);
    }
}
