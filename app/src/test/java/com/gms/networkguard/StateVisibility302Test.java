package com.gms.networkguard;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class StateVisibility302Test {
    private static final Map<String, String> HIDDEN = Map.of(
            "development_settings_enabled", "0",
            "adb_enabled", "0",
            "adb_wifi_enabled", "0",
            "accessibility_enabled", "0",
            "touch_exploration_enabled", "0",
            "enabled_accessibility_services", "",
            "accessibility_shortcut_target_service", "",
            "accessibility_button_targets", "",
            "accessibility_qs_targets", "");

    @Test
    public void allGetNamespacesPreserveGenerationMetadataAndOriginalBundle() {
        for (String operation : new String[]{"GET_global", "GET_secure", "GET_system"}) {
            for (Map.Entry<String, String> entry : HIDDEN.entrySet()) {
                Bundle original = new Bundle();
                original.putString("value", "original");
                original.putInt("_generation", 8);
                original.putInt("_generation_index", 3);
                original.putString("unrelated", "retained");
                Bundle result = StateVisibility.hideCallResult(operation, entry.getKey(), original,
                        StateVisibility.ALL);
                assertNotSame(original, result);
                assertEquals(entry.getValue(), result.getString("value"));
                assertEquals(8, result.getInt("_generation"));
                assertEquals(3, result.getInt("_generation_index"));
                assertEquals("retained", result.getString("unrelated"));
                assertEquals("original", original.getString("value"));
            }
        }
    }

    @Test
    public void listNamespacesChangeOnlyKnownNamesAndDoNotMutateTheSource() {
        for (String operation : new String[]{"LIST_global", "LIST_secure", "LIST_system"}) {
            Bundle original = new Bundle();
            ArrayList<String> values = new ArrayList<>();
            for (String name : HIDDEN.keySet()) values.add(name + "=original");
            values.add("unrelated=a=b");
            values.add("plain");
            original.putStringArrayList("result_settings_list", values);
            original.putInt("metadata", 7);
            Bundle result = StateVisibility.hideCallResult(operation, null, original,
                    StateVisibility.ALL);
            ArrayList<String> transformed = result.getStringArrayList("result_settings_list");
            assertNotNull(transformed);
            for (Map.Entry<String, String> entry : HIDDEN.entrySet()) {
                assertTrue(transformed.contains(entry.getKey() + "=" + entry.getValue()));
                assertTrue(values.contains(entry.getKey() + "=original"));
            }
            assertTrue(transformed.contains("unrelated=a=b"));
            assertTrue(transformed.contains("plain"));
            assertEquals(7, result.getInt("metadata"));
            assertNotSame(values, transformed);
        }
    }

    @Test
    public void debugOnlyMaskKeepsAccessibilityStateForServiceProviders() {
        for (String name : HIDDEN.keySet()) {
            Bundle original = new Bundle();
            original.putString("value", "real");
            Bundle result = StateVisibility.hideCallResult("GET_secure", name, original,
                    StateVisibility.DEBUG);
            boolean debug = Arrays.asList("development_settings_enabled", "adb_enabled",
                    "adb_wifi_enabled").contains(name);
            assertEquals(debug ? "0" : "real", result.getString("value"));
            if (!debug) assertSame(original, result);
        }
    }

    @Test
    public void addedNameProjectionPreservesColumnOrderTypesExtrasAndUnrelatedRows() {
        MatrixCursor original = new MatrixCursor(new String[]{"value", "_id", "name"});
        original.addRow(new Object[]{"1", 7L, "adb_enabled"});
        original.addRow(new Object[]{"2", 9L, "airplane_mode_on"});
        Bundle extras = new Bundle();
        extras.putString("metadata", "retained");
        original.setExtras(extras);
        try (Cursor result = StateVisibility.hideCursor(original, true, StateVisibility.ALL)) {
            assertTrue(original.isClosed());
            assertArrayEquals(new String[]{"value", "_id"}, result.getColumnNames());
            assertEquals("retained", result.getExtras().getString("metadata"));
            assertTrue(result.moveToFirst());
            assertEquals("0", result.getString(0));
            assertEquals(Cursor.FIELD_TYPE_INTEGER, result.getType(1));
            assertEquals(7L, result.getLong(1));
            assertTrue(result.moveToNext());
            assertEquals("2", result.getString(0));
            assertEquals(9L, result.getLong(1));
            assertFalse(result.moveToNext());
        }
    }

    @Test
    public void zeroMaskAndUnrelatedNamesKeepOriginalGetValues() {
        Bundle original = new Bundle();
        original.putString("value", "real");
        for (String name : HIDDEN.keySet()) {
            assertSame(original, StateVisibility.hideCallResult("GET_global", name, original, 0));
        }
        assertSame(original, StateVisibility.hideCallResult("GET_global", "airplane_mode_on",
                original, StateVisibility.ALL));
    }
}
