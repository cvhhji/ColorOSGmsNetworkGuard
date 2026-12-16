package com.gms.networkguard;

import android.graphics.Bitmap;
import android.app.Activity;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "zh-rCN-w393dp-h851dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class RuleStatusPageTest {
    @Test
    public void noReportIsShownWithoutClaimingLoadOrInterception() throws Exception {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).create()) {
            Activity activity = controller.get();
            RuleStatusPage page = new RuleStatusPage(activity);
            LinearLayout rows = ReflectionHelpers.getField(page, "rows");
            assertEquals(HookStatus.TARGETS.size(), rows.getChildCount());
            List<TextView> texts = new ArrayList<>();
            collect(rows, texts);
            assertEquals(HookStatus.TARGETS.size(), texts.stream().filter(value -> value.getText().toString()
                    .equals(activity.getString(R.string.rule_status_none))).count());
            assertFalse(texts.stream().anyMatch(value -> value.getText().toString().contains("拦截命中")));
            capture(activity, page, "rule-status-empty");
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-night-xhdpi")
    public void narrowLargeTextKeepsPackageStateCountsAndErrorsReadable() throws Exception {
        RuntimeEnvironment.setFontScale(1.5f);
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).create()) {
            Activity activity = controller.get();
            RuleStatusPage page = new RuleStatusPage(activity);
            JSONArray records = new JSONArray();
            records.put(new JSONObject().put("target", ReportingTargets.REG).put("origin", ReportingTargets.REG)
                    .put("process", ReportingTargets.REG).put("pid", 12345).put("code", BuildConfig.VERSION_CODE)
                    .put("version", "test fixture").put("loaded", true).put("hits", 12).put("errors", 1)
                    .put("error", "collector#method · NoSuchMethodException").put("received", 1797400000000L));
            ReflectionHelpers.callInstanceMethod(page, "render", ReflectionHelpers.ClassParameter.from(JSONArray.class, records));
            List<TextView> texts = new ArrayList<>();
            collect(ReflectionHelpers.getField(page, "rows"), texts);
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals("拦截命中 12 次")));
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals("记录错误 1 次")));
            capture(activity, page, "rule-status-night-font150-fixture");
            for (TextView text : texts) {
                assertTrue(text.getWidth() > 0);
                assertNotNull(text.getLayout());
                assertEquals(0, text.getLayout().getEllipsisCount(text.getLineCount() - 1));
            }
        }
    }

    @Test
    public void zeroHitExplanationAppearsDirectlyBelowCount() throws Exception {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).create()) {
            Activity activity = controller.get();
            RuleStatusPage page = new RuleStatusPage(activity);
            JSONArray records = new JSONArray().put(new JSONObject().put("target", "com.android.phone")
                    .put("origin", "com.android.phone").put("code", BuildConfig.VERSION_CODE).put("loaded", true));
            ReflectionHelpers.callInstanceMethod(page, "render", ReflectionHelpers.ClassParameter.from(JSONArray.class, records));
            List<TextView> texts = new ArrayList<>();
            collect(ReflectionHelpers.getField(page, "rows"), texts);
            int index = -1;
            for (int i = 0; i < texts.size(); i++) if ("拦截命中 0 次".equals(texts.get(i).getText().toString())) index = i;
            assertTrue(index >= 0);
            assertEquals(activity.getString(R.string.rule_reason_zero_settings), texts.get(index + 1).getText().toString());
            capture(activity, page, "rule-status-zero-reason");
        }
    }

    @Test
    public void disabledAppWithEarlierHitsStillShowsDisabledLabelAndExplanation() throws Exception {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).create()) {
            Activity activity = controller.get();
            RuleStatusPage page = new RuleStatusPage(activity);
            RuleDiagnostics disabled = new RuleDiagnostics();
            disabled.enabled = false;
            ReflectionHelpers.setField(page, "diagnostics", Map.of(ReportingTargets.REG, disabled));
            JSONArray records = new JSONArray().put(new JSONObject().put("target", ReportingTargets.REG)
                    .put("origin", ReportingTargets.REG).put("code", BuildConfig.VERSION_CODE).put("loaded", true).put("hits", 6));
            ReflectionHelpers.callInstanceMethod(page, "render", ReflectionHelpers.ClassParameter.from(JSONArray.class, records));
            List<TextView> texts = new ArrayList<>();
            collect(ReflectionHelpers.getField(page, "rows"), texts);
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals(activity.getString(R.string.rule_status_disabled))));
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals("拦截命中 6 次")));
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals(activity.getString(R.string.rule_reason_disabled))));
            capture(activity, page, "rule-status-disabled-with-hits");
        }
    }

    @Test
    public void hookRatioAndInterceptionCountAreDisplayedSeparately() throws Exception {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).create()) {
            Activity activity = controller.get();
            RuleStatusPage page = new RuleStatusPage(activity);
            JSONArray records = new JSONArray().put(new JSONObject().put("target", ReportingTargets.REG)
                    .put("origin", ReportingTargets.REG).put("code", BuildConfig.VERSION_CODE).put("loaded", true)
                    .put("rules", new JSONArray(List.of("a", "b", "c"))).put("installed", new JSONArray(List.of("a", "b")))
                    .put("hits", 25));
            ReflectionHelpers.callInstanceMethod(page, "render", ReflectionHelpers.ClassParameter.from(JSONArray.class, records));
            List<TextView> texts = new ArrayList<>();
            collect(ReflectionHelpers.getField(page, "rows"), texts);
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals("成功挂接 Hook 2/3 条")));
            assertTrue(texts.stream().anyMatch(value -> value.getText().toString().equals("拦截命中 25 次")));
            capture(activity, page, "rule-status-hook-ratio");
        }
    }

    private static void collect(View root, List<TextView> values) {
        if (root instanceof TextView) values.add((TextView) root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), values);
        }
    }

    private static void capture(Activity activity, RuleStatusPage status, String name) throws Exception {
        LinearLayout rows = ReflectionHelpers.getField(status, "rows");
        View page = (View) rows.getParent();
        int width = Math.round(activity.getResources().getDisplayMetrics().widthPixels);
        page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        page.layout(0, 0, width, page.getMeasuredHeight());
        Bitmap image = Bitmap.createBitmap(width, Math.min(page.getHeight(), 3000), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.drawColor(activity.getColor(R.color.page_background));
        page.draw(canvas);
        File folder = new File("build/reports/ui-tests");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(folder, name + ".png"))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
        image.recycle();
    }
}
