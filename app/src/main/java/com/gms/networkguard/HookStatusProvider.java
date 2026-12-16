package com.gms.networkguard;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;

public final class HookStatusProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        grantReportAccess(getContext());
        return true;
    }

    static void grantReportAccess(Context context) {
        for (String target : HookStatus.TARGETS.keySet()) {
            if ("system".equals(target)) continue;
            try {
                context.getPackageManager().getPackageUid(target, 0);
                context.grantUriPermission(target, HookStatus.URI, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (PackageManager.NameNotFoundException ignored) {
            } catch (IllegalArgumentException | SecurityException error) {
                Log.w(MainHook.TAG, "status visibility grant failed: " + target + " " + error.getClass().getSimpleName());
            }
        }
    }

    static SharedPreferences preferences(Context context) {
        return context.createDeviceProtectedStorageContext().getSharedPreferences("hook_status", Context.MODE_PRIVATE);
    }

    static int boot(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }

    static boolean authorized(PackageManager manager, int uid, String origin, String process) {
        if (origin == null || process == null || !HookStatus.TARGETS.containsKey(origin)) return false;
        if ("system".equals(origin)) return uid == Process.SYSTEM_UID
                && (process.equals("system") || process.equals("system_server"));
        String[] packages = manager.getPackagesForUid(uid);
        if (packages == null || !Arrays.asList(packages).contains(origin)) return false;
        if (process.equals(origin) || process.startsWith(origin + ":") || process.startsWith(origin + ".")) return true;
        try {
            ApplicationInfo application = manager.getApplicationInfo(origin, 0);
            return application != null && process.equals(application.processName);
        } catch (PackageManager.NameNotFoundException error) {
            return false;
        }
    }

    @Override
    public synchronized Bundle call(String method, String arg, Bundle extras) {
        if (!"report".equals(method) || extras == null) throw new IllegalArgumentException("Unknown status operation");
        Context context = getContext();
        int uid = Binder.getCallingUid();
        long identity = Binder.clearCallingIdentity();
        try {
            return receive(context, uid, extras);
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private Bundle receive(Context context, int uid, Bundle extras) {
        ArrayList<Bundle> records = Build.VERSION.SDK_INT >= 33
                ? extras.getParcelableArrayList("records", Bundle.class) : extras.getParcelableArrayList("records");
        if (records == null || records.size() > HookStatus.TARGETS.size()) throw new IllegalArgumentException("Invalid reports");
        SharedPreferences prefs = preferences(context);
        int currentBoot = boot(context);
        if (currentBoot < 0) throw new IllegalStateException("Boot identity unavailable");
        SharedPreferences.Editor editor = prefs.edit();
        if (prefs.getInt("boot", -1) != currentBoot) editor.clear().putInt("boot", currentBoot);
        try {
            for (Bundle record : records) {
                String target = record.getString("target");
                String origin = record.getString("origin");
                String process = record.getString("process");
                if (!HookStatus.TARGETS.containsKey(target) || !authorized(context.getPackageManager(), uid, origin, process)
                        || (!target.equals(origin) && !"system".equals(origin))) throw new SecurityException("Untrusted status sender");
                if (process.length() > 180 || record.getInt("pid") <= 0 || record.getLong("hits") < 0
                        || record.getLong("errors") < 0) throw new IllegalArgumentException("Invalid status values");
                JSONObject data = new JSONObject();
                for (String key : new String[]{"target", "origin", "process", "version", "error"}) {
                    String value = record.getString(key, "");
                    if (value.length() > 240) throw new IllegalArgumentException("Status value too long");
                    data.put(key, value);
                }
                data.put("pid", record.getInt("pid"));
                data.put("code", record.getInt("code"));
                data.put("started", record.getLong("started"));
                data.put("sequence", record.getLong("sequence"));
                data.put("loaded", (target.equals(origin) || "system".equals(origin) && HookStatus.TELECOM.equals(target))
                        && record.getBoolean("loaded"));
                data.put("hits", record.getLong("hits"));
                data.put("errors", record.getLong("errors"));
                ArrayList<String> rules = record.getStringArrayList("rules");
                ArrayList<String> installed = record.getStringArrayList("installed");
                if (rules != null || installed != null) {
                    if (rules == null || installed == null || rules.size() > 512 || installed.size() > 512
                            || !new HashSet<>(rules).containsAll(installed)) throw new IllegalArgumentException("Invalid rule counts");
                    for (String key : rules) if (key == null || !key.matches("[0-9a-f]{64}"))
                        throw new IllegalArgumentException("Invalid rule identity");
                    data.put("rules", new JSONArray(rules));
                    data.put("installed", new JSONArray(installed));
                }
                data.put("received", System.currentTimeMillis());
                data.put("elapsed", SystemClock.elapsedRealtime());
                String key = target + "|" + origin + "|" + process;
                if (prefs.getInt("boot", -1) == currentBoot && prefs.contains(key)) {
                    JSONObject previous = new JSONObject(prefs.getString(key, "{}"));
                    if (previous.optLong("started") > record.getLong("started")
                            || (previous.optInt("pid") == record.getInt("pid")
                            && previous.optLong("started") == record.getLong("started")
                            && previous.optLong("sequence") > record.getLong("sequence"))) continue;
                }
                editor.putString(key, data.toString());
            }
        } catch (JSONException error) {
            throw new IllegalArgumentException("Invalid status report", error);
        }
        if (!editor.commit()) throw new IllegalStateException("Status persistence failed");
        context.getContentResolver().notifyChange(HookStatus.URI, null);
        return Bundle.EMPTY;
    }

    static JSONArray read(Context context) throws JSONException {
        JSONArray records = new JSONArray();
        SharedPreferences prefs = preferences(context);
        int currentBoot = boot(context);
        if (currentBoot < 0 || prefs.getInt("boot", -1) != currentBoot) return records;
        for (Object value : prefs.getAll().values()) {
            if (value instanceof String) records.put(new JSONObject((String) value));
        }
        return records;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        throw new SecurityException("Status records are private");
    }

    @Override
    public String getType(Uri uri) { return null; }

    @Override
    public Uri insert(Uri uri, ContentValues values) { throw new SecurityException("Unsupported"); }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new SecurityException("Unsupported"); }

    @Override
    public int delete(Uri uri, String selection, String[] args) { throw new SecurityException("Unsupported"); }
}
