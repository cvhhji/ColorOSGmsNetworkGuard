package com.gms.networkguard;

import android.content.SharedPreferences;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

final class GuardConfig {
    private volatile SharedPreferences preferences;
    private final CopyOnWriteArrayList<Runnable> visibilityListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean previousVisibility = new AtomicBoolean(true);
    private final CopyOnWriteArrayList<Runnable> reportingListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean previousReporting = new AtomicBoolean(true);
    private final CopyOnWriteArrayList<Runnable> antiFraudListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean previousAntiFraud = new AtomicBoolean(true);
    private final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener = (changed, key) -> {
        if (changed == preferences && (key == null || Feature.MASK_KEY.equals(key))) {
            updateVisibility();
            updateReporting();
            updateAntiFraud();
        }
    };

    void bind(SharedPreferences preferences) {
        this.preferences = preferences;
        previousVisibility.set(enabled(Feature.HIDE_STATE));
        previousReporting.set(enabled(Feature.BLOCK_REPORTING));
        previousAntiFraud.set(enabled(Feature.ANTI_FRAUD));
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener);
        updateVisibility();
        updateReporting();
        updateAntiFraud();
    }

    boolean isBound() {
        return preferences != null;
    }

    int mask() {
        SharedPreferences current = preferences;
        if (current == null) return Feature.ALL;
        try {
            return Feature.readMask(current);
        } catch (RuntimeException error) {
            return Feature.ALL;
        }
    }

    boolean enabled(Feature feature) {
        return feature.enabled(mask());
    }

    int visibilityMask() {
        return enabled(Feature.HIDE_STATE) ? StateVisibility.ALL : 0;
    }

    void onVisibilityChanged(Runnable listener) {
        visibilityListeners.add(listener);
    }

    void onReportingChanged(Runnable listener) {
        reportingListeners.add(listener);
    }

    void onAntiFraudChanged(Runnable listener) {
        antiFraudListeners.add(listener);
    }

    private void updateAntiFraud() {
        boolean enabled = enabled(Feature.ANTI_FRAUD);
        if (previousAntiFraud.getAndSet(enabled) != enabled) {
            for (Runnable listener : antiFraudListeners) listener.run();
        }
    }

    private void updateReporting() {
        boolean enabled = enabled(Feature.BLOCK_REPORTING);
        if (previousReporting.getAndSet(enabled) != enabled) {
            for (Runnable listener : reportingListeners) listener.run();
        }
    }

    private void updateVisibility() {
        boolean enabled = enabled(Feature.HIDE_STATE);
        if (previousVisibility.getAndSet(enabled) != enabled) {
            for (Runnable listener : visibilityListeners) listener.run();
        }
    }
}
