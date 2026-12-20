package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashSet;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class SettingsBackupTest {
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
    }

    private SharedPreferences prefs(String name) {
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    @Test public void theBackupCarriesChoicesButNeverThePinCachesTimersOrPhotos() throws Exception {
        prefs("dock_presentation").edit().putString("orientation", "HORIZONTAL").putInt("capacity", 6).commit();
        prefs("home_apps").edit().putStringSet("hidden", new HashSet<>(Arrays.asList("com.a", "com.b"))).commit();
        prefs("child_mode_prefs").edit().putString("security_pin_hash_v1", "secret").putString("security_pin_salt_v1", "salt")
                .putBoolean("security_pin_is_default_v1", false).putBoolean("child_mode_enabled", true).commit();
        prefs(WatchTimer.PREFS).edit().putInt("daily_limit", 120).putLong("session_end", 99L).putLong("used_ms", 5L).commit();
        prefs("prayer_times_cache").edit().putString("manual_prayer_zone", "ID_CUSTOM")
                .putString("takwim_json", "{}").putString("cached_zone", "ID_PGA").commit();
        prefs("standby_prefs").edit().putString("photo_uris", "content://x").putString("widget_shape", "wide").commit();
        prefs("weather_aqi_cache").edit().putString("weather_json", "{}").commit();

        JSONObject backup = SettingsBackup.export(context, "1.0.1");
        JSONObject stores = backup.getJSONObject("stores");
        String all = stores.toString();
        assertTrue(SettingsBackup.isBackup(backup));
        assertEquals("HORIZONTAL", stores.getJSONObject("dock_presentation").getJSONArray("orientation").getString(1));
        assertEquals(120, stores.getJSONObject(WatchTimer.PREFS).getJSONArray("daily_limit").getInt(1));
        assertEquals("ID_CUSTOM", stores.getJSONObject("prayer_times_cache").getJSONArray("manual_prayer_zone").getString(1));
        assertFalse("the PIN never travels", all.contains("secret") || all.contains("security_pin"));
        assertFalse("a running timer does not travel", all.contains("session_end") || all.contains("used_ms"));
        assertFalse("caches do not travel", all.contains("takwim_json") || all.contains("cached_zone") || stores.has("weather_aqi_cache"));
        assertFalse("photo files do not travel", all.contains("photo_uris"));
        assertTrue(all.contains("widget_shape"));
    }

    @Test public void restoringPutsEveryChoiceBackAndLeavesThePinAlone() throws Exception {
        prefs("dock_presentation").edit().putString("orientation", "HORIZONTAL").putInt("capacity", 6).commit();
        prefs("sound_prefs").edit().putFloat("volume", 0.4f).commit();
        prefs("home_apps").edit().putStringSet("hidden", new HashSet<>(Arrays.asList("com.a"))).commit();
        JSONObject backup = SettingsBackup.export(context, "1.0.1");

        // The TV changes afterwards, and gets a PIN of its own.
        prefs("dock_presentation").edit().putString("orientation", "VERTICAL").putInt("capacity", 4)
                .putBoolean("only_here", true).commit();
        prefs("sound_prefs").edit().clear().commit();
        prefs("home_apps").edit().clear().commit();
        prefs("child_mode_prefs").edit().putString("security_pin_hash_v1", "mine").commit();

        int written = SettingsBackup.restore(context, new JSONObject(backup.toString()));
        assertTrue(written > 0);
        assertEquals("HORIZONTAL", prefs("dock_presentation").getString("orientation", null));
        assertEquals(6, prefs("dock_presentation").getInt("capacity", 0));
        assertFalse("a setting the backup did not have is cleared", prefs("dock_presentation").contains("only_here"));
        assertEquals(0.4f, prefs("sound_prefs").getFloat("volume", 0f), 0.0001f);
        assertEquals(new HashSet<>(Arrays.asList("com.a")), prefs("home_apps").getStringSet("hidden", null));
        assertEquals("the PIN stays as it is", "mine", prefs("child_mode_prefs").getString("security_pin_hash_v1", null));
    }

    @Test public void anythingElseIsRefusedWithoutTouchingTheTv() throws Exception {
        prefs("dock_presentation").edit().putInt("capacity", 5).commit();
        assertEquals(-1, SettingsBackup.restore(context, new JSONObject("{\"format\":\"other\"}")));
        JSONObject wrongApp = SettingsBackup.export(context, "1.0.1").put("app", "com.example");
        assertEquals(-1, SettingsBackup.restore(context, wrongApp));
        JSONObject badValue = SettingsBackup.export(context, "1.0.1");
        badValue.getJSONObject("stores").put("dock_presentation",
                new JSONObject().put("capacity", new JSONArray().put("zz").put(1)));
        assertEquals(-1, SettingsBackup.restore(context, badValue));
        assertEquals(5, prefs("dock_presentation").getInt("capacity", 0));
        assertNull(SettingsBackup.describe(new JSONObject("{}")));
    }

    @Test public void onlyTheSessionsOwnAddressesAnswer() {
        assertTrue(SettingsBackupServer.isPagePath("/backup/abc", "abc"));
        assertTrue(SettingsBackupServer.isDownloadPath("/backup-file/abc", "abc"));
        assertTrue(SettingsBackupServer.isRestorePath("/backup-restore/abc", "abc"));
        assertFalse(SettingsBackupServer.isPagePath("/backup/abd", "abc"));
        assertFalse(SettingsBackupServer.isRestorePath("/backup-restore/abc/x", "abc"));
        assertFalse(SettingsBackupServer.isDownloadPath(null, "abc"));
    }
}
