package com.gms.networkguard;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

final class RuleStatus {
    boolean loaded;
    boolean current;
    boolean previous;
    long hits;
    long errors;
    boolean rulesReported;
    final Set<String> rules = new HashSet<>();
    final Set<String> installed = new HashSet<>();
    final List<JSONObject> sources = new ArrayList<>();

    static RuleStatus read(String target, JSONArray records, int version) {
        RuleStatus state = new RuleStatus();
        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.optJSONObject(i);
            if (record == null || !target.equals(record.optString("target"))) continue;
            state.sources.add(record);
            if (record.optInt("code") != version) {
                state.previous = true;
                continue;
            }
            state.current = true;
            state.loaded |= record.optBoolean("loaded") && (target.equals(record.optString("origin"))
                    || HookStatus.TELECOM.equals(target) && "system".equals(record.optString("origin")));
            if (target.equals(record.optString("origin"))
                    || HookStatus.TELECOM.equals(target) && "system".equals(record.optString("origin"))) {
                JSONArray rules = record.optJSONArray("rules");
                JSONArray installed = record.optJSONArray("installed");
                if (rules != null && installed != null) {
                    state.rulesReported = true;
                    for (int j = 0; j < rules.length(); j++) state.rules.add(rules.optString(j));
                    for (int j = 0; j < installed.length(); j++) state.installed.add(installed.optString(j));
                }
            }
            state.hits += record.optLong("hits");
            state.errors += record.optLong("errors");
        }
        return state;
    }
}
