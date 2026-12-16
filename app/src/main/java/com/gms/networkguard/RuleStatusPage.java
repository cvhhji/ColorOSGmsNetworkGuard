package com.gms.networkguard;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Build;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

final class RuleStatusPage {
    private final Activity activity;
    final ScrollView view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout rows;
    private boolean active;
    private Map<String, RuleDiagnostics> diagnostics = Collections.emptyMap();
    private final Runnable reload = this::load;
    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getData() != null && HookStatus.TARGETS.containsKey(intent.getData().getSchemeSpecificPart())) {
                main.removeCallbacks(reload);
                main.postDelayed(reload, 200);
            }
        }
    };
    private final ContentObserver observer = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            main.removeCallbacks(reload);
            main.postDelayed(reload, 200);
        }
    };

    RuleStatusPage(Activity activity) {
        this.activity = activity;
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = activity.getResources().getDimensionPixelSize(R.dimen.page_inset);
        page.setPadding(inset, dp(24), inset, dp(24));
        TextView title = text(activity.getString(R.string.rule_status_title), 28, true, R.color.text_primary);
        title.setAccessibilityHeading(true);
        page.addView(title);
        TextView summary = text(activity.getString(R.string.rule_status_summary), 14, false, R.color.text_secondary);
        summary.setPadding(0, dp(10), 0, dp(20));
        page.addView(summary);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        page.addView(rows);
        view = new ScrollView(activity);
        view.setFillViewport(true);
        view.setBackgroundColor(activity.getColor(R.color.page_background));
        view.addView(page);
        render(new JSONArray());
    }

    void resume() {
        if (active) return;
        active = true;
        activity.getContentResolver().registerContentObserver(HookStatus.URI, false, observer);
        IntentFilter packages = new IntentFilter();
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addAction(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addDataScheme("package");
        activity.registerReceiver(packagesChanged, packages, Build.VERSION.SDK_INT >= 33 ? Context.RECEIVER_NOT_EXPORTED : 0);
        activity.sendBroadcast(new Intent(HookStatus.REQUEST));
        load();
    }

    void pause() {
        if (!active) return;
        active = false;
        activity.getContentResolver().unregisterContentObserver(observer);
        activity.unregisterReceiver(packagesChanged);
        main.removeCallbacksAndMessages(null);
    }

    void refresh() {
        if (active) load();
    }

    private void load() {
        if (!active) return;
        try {
            ((GuardApplication) activity.getApplication()).execute(() -> {
                try {
                    JSONArray records = HookStatusProvider.read(activity);
                    Map<String, RuleDiagnostics> details = RuleDiagnostics.collect(activity,
                            ((GuardApplication) activity.getApplication()).service());
                    main.post(() -> {
                        if (active) {
                            diagnostics = details;
                            render(records);
                        }
                    });
                } catch (Exception error) {
                    main.post(() -> { if (active) showError(); });
                }
            });
        } catch (RejectedExecutionException error) {
            showError();
        }
    }

    private void showError() {
        rows.removeAllViews();
        rows.addView(text(activity.getString(R.string.rule_status_failed), 15, false, R.color.error));
    }

    private void render(JSONArray records) {
        rows.removeAllViews();
        for (Map.Entry<String, String> target : HookStatus.TARGETS.entrySet()) {
            RuleStatus state = RuleStatus.read(target.getKey(), records, BuildConfig.VERSION_CODE);
            RuleDiagnostics details = diagnostics.get(target.getKey());
            boolean disabled = details != null && Boolean.FALSE.equals(details.enabled);
            boolean healthy = state.loaded && !disabled;
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            int inset = activity.getResources().getDimensionPixelSize(R.dimen.card_inset);
            card.setPadding(inset, dp(18), inset, dp(16));
            GradientDrawable background = new GradientDrawable();
            background.setColor(activity.getColor(R.color.card_background));
            background.setCornerRadius(activity.getResources().getDimensionPixelSize(R.dimen.card_radius));
            card.setBackground(background);
            TextView heading = text(target.getValue(), 18, true, R.color.text_primary);
            heading.setAccessibilityHeading(true);
            card.addView(heading);
            card.addView(text(target.getKey(), 12, false, R.color.text_tertiary));
            int label = disabled ? R.string.rule_status_disabled : state.current ? (state.loaded ? R.string.rule_status_loaded : R.string.rule_status_no_hooks)
                    : state.previous ? R.string.rule_status_old : R.string.rule_status_none;
            TextView status = text(activity.getString(label), 15, false, healthy ? R.color.primary : R.color.text_secondary);
            LinearLayout statusRow = new LinearLayout(activity);
            statusRow.setGravity(Gravity.CENTER_VERTICAL);
            statusRow.setPadding(0, dp(10), 0, dp(4));
            ImageView icon = new ImageView(activity);
            icon.setImageResource(healthy && state.errors == 0 ? R.drawable.ic_status_check : R.drawable.ic_status_attention);
            int statusColor = state.errors > 0 ? R.color.error : healthy ? R.color.primary : R.color.text_tertiary;
            icon.setImageTintList(ColorStateList.valueOf(activity.getColor(statusColor)));
            GradientDrawable iconBackground = new GradientDrawable();
            iconBackground.setShape(GradientDrawable.OVAL);
            iconBackground.setColor(activity.getColor(state.errors > 0 ? R.color.error_container
                    : healthy ? R.color.primary_container : R.color.switch_track));
            icon.setBackground(iconBackground);
            icon.setPadding(dp(4), dp(4), dp(4), dp(4));
            icon.setImportantForAccessibility(ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(28), dp(28));
            iconParams.setMarginEnd(dp(8));
            statusRow.addView(icon, iconParams);
            statusRow.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(statusRow);
            if (state.current) {
                card.addView(text(state.rulesReported
                        ? activity.getString(R.string.rule_status_hooks, state.installed.size(), state.rules.size())
                        : activity.getString(R.string.rule_status_hooks_pending), 14, false, R.color.text_secondary));
                card.addView(text(activity.getString(R.string.rule_status_hits, state.hits), 14, false, R.color.text_secondary));
                if (state.hits == 0 || disabled) addReason(card, target.getKey(), state);
                card.addView(text(activity.getString(R.string.rule_status_errors, state.errors), 14, false,
                        state.errors > 0 ? R.color.error : R.color.text_secondary));
            } else addReason(card, target.getKey(), state);
            for (JSONObject source : state.sources) {
                String time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
                        .format(new Date(source.optLong("received")));
                String detail = source.optString("process") + " · PID " + source.optInt("pid")
                        + " · " + source.optString("version") + "\n" + time;
                TextView info = text(detail, 12, false, R.color.text_tertiary);
                info.setPadding(0, dp(8), 0, 0);
                card.addView(info);
                if (!source.optString("error").isEmpty()) {
                    card.addView(text(source.optString("error"), 12, false, R.color.error));
                }
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(14);
            rows.addView(card, params);
        }
    }

    private void addReason(LinearLayout card, String target, RuleStatus state) {
        RuleDiagnostics details = diagnostics.get(target);
        if (details == null) details = new RuleDiagnostics();
        TextView reason = text(activity.getString(details.explanation(target, state)), 13, false, R.color.text_tertiary);
        reason.setPadding(0, dp(4), 0, dp(4));
        card.addView(reason);
    }

    private TextView text(String value, int size, boolean bold, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(activity.getColor(color));
        view.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL));
        view.setLineSpacing(dp(3), 1f);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
