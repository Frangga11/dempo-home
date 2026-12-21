package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * A TV's settings as one small JSON file, to keep on a phone and put back on this TV or another. Only the
 * person's choices travel: never the parent PIN, nothing cached, no running timer, no photo files. Restoring
 * replaces exactly the keys a backup can carry, so the PIN and every cache stay as they are.
 */
final class SettingsBackup {
    static final String FORMAT = "dempo-home-settings";
    static final int FORMAT_VERSION = 1;
    static final int MAX_BYTES = 512 * 1024;

    /** Every store a backup carries, with the keys of it that never travel (secrets, caches, live state). */
    private static final Map<String, Set<String>> STORES = new LinkedHashMap<>();

    static {
        STORES.put("tiles", none());                                // the order of the apps
        STORES.put("dock_presentation", none());                    // Dock orientation and size
        STORES.put("home_apps", none());                            // apps hidden from Home
        STORES.put("theme_prefs", none());                          // capsules, panels, effects
        STORES.put("wallpaper_prefs", keys("custom_single_file", "custom_single_mode"));
        STORES.put("standby_prefs", keys("photo_uris", "display_mode"));
        STORES.put("sound_prefs", none());
        STORES.put("language_prefs", none());
        STORES.put("app_location_prefs", none());
        STORES.put("location", none());
        STORES.put("prayer_times_cache", none());                   // only its manual_ keys: see travels()
        STORES.put("azan", none());
        STORES.put(RamadanMode.PREFS, keys(RamadanMode.KEY_PREVIEW_UNTIL)); // Ramadan switch and Hijri correction
        STORES.put("home_button", none());
        STORES.put("app_weather_prefs", none());
        STORES.put("profile_prefs", none());
        STORES.put("child_mode_prefs", keys("security_pin", "security_pin_salt_v1", "security_pin_hash_v1",
                "security_pin_is_default_v1"));
        STORES.put(WatchTimer.PREFS, keys("session_end", "session_minutes", "used_day", "used_ms", "extra_ms",
                "on_since", "bed_snooze", "grant_until", "time_up_at"));
    }

    private SettingsBackup() {}

    private static Set<String> none() {
        return Collections.emptySet();
    }

    private static Set<String> keys(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    static Set<String> stores() {
        return Collections.unmodifiableSet(STORES.keySet());
    }

    /** Whether this key of this store travels in a backup. */
    static boolean travels(String store, String key) {
        Set<String> excluded = STORES.get(store);
        if (excluded == null || key == null || excluded.contains(key)) return false;
        // The prayer store is mostly a downloaded timetable: only the chosen place travels.
        return !"prayer_times_cache".equals(store) || key.startsWith("manual_");
    }

    /** This TV's settings, ready to save as a file. */
    static JSONObject export(Context context, String appVersion) throws JSONException {
        JSONObject stores = new JSONObject();
        int settings = 0;
        for (String store : STORES.keySet()) {
            SharedPreferences prefs = context.getSharedPreferences(store, Context.MODE_PRIVATE);
            JSONObject values = new JSONObject();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                if (!travels(store, entry.getKey())) continue;
                JSONArray typed = typed(entry.getValue());
                if (typed == null) continue;
                values.put(entry.getKey(), typed);
                settings++;
            }
            if (values.length() > 0) stores.put(store, values);
        }
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT);
        iso.setTimeZone(TimeZone.getDefault());
        return new JSONObject()
                .put("format", FORMAT)
                .put("formatVersion", FORMAT_VERSION)
                .put("app", "id.dempo.home")
                .put("appVersion", appVersion == null ? "" : appVersion)
                .put("created", iso.format(new Date()))
                .put("device", Build.MANUFACTURER + " " + Build.MODEL)
                .put("profiles", ProfileManager.getAllProfiles(context).size())
                .put("settings", settings)
                .put("stores", stores);
    }

    private static JSONArray typed(Object value) throws JSONException {
        if (value instanceof String) return new JSONArray().put("s").put(value);
        if (value instanceof Boolean) return new JSONArray().put("b").put(value);
        if (value instanceof Integer) return new JSONArray().put("i").put(value);
        if (value instanceof Long) return new JSONArray().put("l").put(value);
        if (value instanceof Float) return new JSONArray().put("f").put(((Float) value).doubleValue());
        if (value instanceof Set) {
            JSONArray items = new JSONArray();
            for (Object item : (Set<?>) value) if (item instanceof String) items.put(item);
            return new JSONArray().put("ss").put(items);
        }
        return null;
    }

    /** What a person sees before restoring: when and where the backup was made. Null when it is not a backup. */
    static String describe(JSONObject backup) {
        if (!isBackup(backup)) return null;
        return backup.optString("created") + " · " + backup.optString("device") + " · Dempo Home "
                + backup.optString("appVersion");
    }

    static boolean isBackup(JSONObject backup) {
        return backup != null && FORMAT.equals(backup.optString("format"))
                && backup.optInt("formatVersion", 0) >= 1 && backup.optInt("formatVersion", 0) <= FORMAT_VERSION
                && "id.dempo.home".equals(backup.optString("app"))
                && backup.optJSONObject("stores") != null;
    }

    /**
     * Puts a backup back. Every key a backup can carry is replaced by the backup's (keys it lacks are cleared);
     * the PIN, caches and live timers are not touched. Returns how many settings were written, or -1 when the
     * file is not a Dempo Home backup or a store could not be saved.
     */
    static int restore(Context context, JSONObject backup) {
        if (!isBackup(backup)) return -1;
        JSONObject stores = backup.optJSONObject("stores");
        // Check every value first: a half-applied restore would leave the TV in neither state.
        Map<String, Map<String, Object>> plan = new LinkedHashMap<>();
        for (String store : STORES.keySet()) {
            Map<String, Object> values = new LinkedHashMap<>();
            JSONObject saved = stores.optJSONObject(store);
            if (saved != null) {
                for (Iterator<String> it = saved.keys(); it.hasNext(); ) {
                    String key = it.next();
                    if (!travels(store, key)) continue;
                    Object value = untyped(saved.optJSONArray(key));
                    if (value == null) return -1;
                    values.put(key, value);
                }
            }
            plan.put(store, values);
        }
        int written = 0;
        for (Map.Entry<String, Map<String, Object>> entry : plan.entrySet()) {
            String store = entry.getKey();
            SharedPreferences prefs = context.getSharedPreferences(store, Context.MODE_PRIVATE);
            SharedPreferences.Editor edit = prefs.edit();
            for (String key : prefs.getAll().keySet()) if (travels(store, key)) edit.remove(key);
            for (Map.Entry<String, Object> value : entry.getValue().entrySet()) {
                put(edit, value.getKey(), value.getValue());
                written++;
            }
            if (!edit.commit()) return -1;
        }
        return written;
    }

    private static Object untyped(JSONArray typed) {
        if (typed == null || typed.length() != 2) return null;
        String type = typed.optString(0);
        try {
            switch (type) {
                case "s": return typed.getString(1);
                case "b": return typed.getBoolean(1);
                case "i": return typed.getInt(1);
                case "l": return typed.getLong(1);
                case "f": return (float) typed.getDouble(1);
                case "ss": {
                    JSONArray items = typed.getJSONArray(1);
                    Set<String> set = new HashSet<>();
                    for (int i = 0; i < items.length(); i++) set.add(items.getString(i));
                    return set;
                }
                default: return null;
            }
        } catch (JSONException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor edit, String key, Object value) {
        if (value instanceof String) edit.putString(key, (String) value);
        else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) edit.putInt(key, (Integer) value);
        else if (value instanceof Long) edit.putLong(key, (Long) value);
        else if (value instanceof Float) edit.putFloat(key, (Float) value);
        else if (value instanceof Set) edit.putStringSet(key, (Set<String>) value);
    }
}
