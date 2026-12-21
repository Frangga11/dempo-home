package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Indonesian prayer timetable support with a validated Kemenag data mirror and a local
 * astronomical estimate as an offline fallback.
 */
final class PrayerTimes {
    private static final String TAG = "TvHome.Prayer";
    private static final String PREFS_NAME = "prayer_times_cache";
    private static final String KEY_JSON = "takwim_indonesia_annual";
    private static final String KEY_MONTH = "takwim_month";
    private static final String KEY_YEAR = "takwim_year";
    private static final String KEY_LAST_SYNC_ATTEMPT = "last_sync_attempt_ms";
    private static final long SYNC_RETRY_COOLDOWN_MS = 6L * 60L * 60L * 1000L;
    private static final AtomicBoolean SYNC_RUNNING = new AtomicBoolean(false);

    // Default coordinates and timezone for Kota Pagar Alam.
    private static final double LATITUDE = -4.0212;
    private static final double LONGITUDE = 103.2517;
    private static final double TIMEZONE = 7.0;

    static final String[] NAMES = {"Subuh", "Terbit", "Dzuhur", "Ashar", "Maghrib", "Isya"};
    private static final String[] PRAYER_NAMES = NAMES;

    static final class Day {
        final int[] minutes;
        final String hijri;

        Day(int[] minutes, String hijri) {
            this.minutes = minutes;
            this.hijri = hijri;
        }
    }

    static Day day(Context ctx, String zone, Calendar date) {
        if (zone == null || zone.isEmpty() || !zone.startsWith("ID_")) zone = getPrayerZone(ctx);
        long[] times = getTimesForDate(ctx, date);
        if (times == null || times.length < 6) {
            times = calculateFallback(ctx, date);
        }
        if (times == null || times.length < 6) return null;
        int[] minutes = new int[6];
        for (int i = 0; i < 6; i++) {
            Calendar c = Calendar.getInstance(getPrayerTimeZone(ctx));
            c.setTimeInMillis(times[i]);
            minutes[i] = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        }
        return new Day(minutes, getHijriDate(ctx));
    }

    static boolean due(Context ctx, String zone) {
        return day(ctx, zone, calendar(ctx)) == null;
    }

    static boolean refresh(Context ctx, String zone) {
        sync(ctx, null);
        return true;
    }

    private PrayerTimes() {
    }

    /** Forces an immediate background sync for the active location/zone. */
    static void sync(Context context, Runnable onUpdated) {
        syncInternal(context, onUpdated, true);
    }

    /** Refresh timetable in background if needed (once a month / day). */
    static void syncIfDue(Context context, Runnable onUpdated) {
        syncInternal(context, onUpdated, false);
    }

    private static void syncInternal(Context context, Runnable onUpdated, boolean force) {
        if (!SYNC_RUNNING.compareAndSet(false, true)) return;
        new Thread(() -> {
            try {
                SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                long attemptTime = System.currentTimeMillis();
                Calendar now = calendar(context);
                int currentMonth = now.get(Calendar.YEAR) * 100 + (now.get(Calendar.MONTH) + 1);
                String zone = getPrayerZone(context);
                String attemptKey = KEY_LAST_SYNC_ATTEMPT + "_" + String.valueOf(zone) + "_" + currentMonth;
                long lastAttempt = prefs.getLong(attemptKey, 0L);
                if (!force && lastAttempt > 0L && attemptTime - lastAttempt < SYNC_RETRY_COOLDOWN_MS) return;
                prefs.edit().putLong(attemptKey, attemptTime).apply();
                String cachedZone = prefs.getString("cached_zone", "");

                if (zone != null && zone.startsWith("ID_")) {
                    if (!"ID_PGA".equals(zone)) {
                        Log.w(TAG, "No verified Kemenag city timetable configured for " + zone + "; using local fallback only");
                        if (onUpdated != null) new Handler(Looper.getMainLooper()).post(onUpdated);
                        return;
                    }
                    int year = now.get(Calendar.YEAR);
                    if (bundledTimetable(context, year) != null) {
                        // This year's official timetable ships in the APK: nothing to download.
                        if (onUpdated != null) new Handler(Looper.getMainLooper()).post(onUpdated);
                        return;
                    }
                    String cachedJson = prefs.getString(KEY_JSON, null);
                    boolean validCache = false;
                    if (!force && zone.equals(cachedZone) && prefs.getInt(KEY_YEAR, 0) == year
                            && prefs.getInt(KEY_MONTH, 0) == currentMonth && cachedJson != null) {
                        try {
                            validCache = isValidIndonesiaTimetable(new JSONObject(cachedJson), year);
                        } catch (Exception ignored) {
                            // A damaged cache must trigger a fresh download, never block recovery.
                        }
                    }
                    if (validCache) return;

                    String yearUrl = "https://sajadah.org/api/v1/times/id/kota-pagar-alam/" + year + ".json";
                    HttpURLConnection idConn = (HttpURLConnection) new URL(yearUrl).openConnection();
                    idConn.setConnectTimeout(10000);
                    idConn.setReadTimeout(10000);
                    idConn.setRequestMethod("GET");
                    try {
                        if (idConn.getResponseCode() != HttpURLConnection.HTTP_OK)
                            throw new IllegalStateException("Timetable HTTP " + idConn.getResponseCode());
                        StringBuilder idJson = new StringBuilder();
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                                idConn.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) idJson.append(line);
                        }
                        JSONObject timetable = new JSONObject(idJson.toString());
                        if (!isValidIndonesiaTimetable(timetable, year))
                            throw new IllegalStateException("Invalid Kemenag timetable for Kota Pagar Alam");
                        prefs.edit().putString(KEY_JSON, idJson.toString()).putInt(KEY_YEAR, year).putInt(KEY_MONTH, currentMonth)
                                .putString("cached_zone", zone).apply();
                        Log.i(TAG, "Loaded validated Kemenag RI timetable for Kota Pagar Alam, " + year);
                        if (onUpdated != null) new Handler(Looper.getMainLooper()).post(onUpdated);
                    } finally { idConn.disconnect(); }
                    return;
                }
                // Every zone is Indonesian (getPrayerZone migrates anything else to Pagar Alam): places
                // outside Kota Pagar Alam are calculated on the TV and need nothing downloaded.
                if (onUpdated != null) new Handler(Looper.getMainLooper()).post(onUpdated);
            } catch (Exception e) {
                Log.w(TAG, "Prayer sync offline/failed: " + e.getMessage());
            } finally {
                SYNC_RUNNING.set(false);
            }
        }, "prayer-sync").start();
    }

    /** Validate the full annual timetable before trusting or caching the Kemenag mirror. */
    static boolean isValidIndonesiaTimetable(JSONObject obj, int expectedYear) {
        try {
            JSONObject authority = obj.getJSONObject("authority");
            JSONObject region = obj.getJSONObject("region");
            if (obj.optInt("schema", -1) != 1 || !"ID".equals(obj.optString("country"))
                    || obj.optInt("year", -1) != expectedYear || !obj.optBoolean("official", false)
                    || !"kemenag".equalsIgnoreCase(authority.optString("id"))
                    || !"kota-pagar-alam".equalsIgnoreCase(region.optString("id"))
                    || !"Asia/Jakarta".equals(region.optString("tz"))) return false;
            JSONArray fields = obj.getJSONArray("fields");
            String[] required = {"date", "fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"};
            int[] indexes = new int[required.length];
            for (int i = 0; i < required.length; i++) {
                indexes[i] = -1;
                for (int j = 0; j < fields.length(); j++)
                    if (required[i].equals(fields.optString(j))) { indexes[i] = j; break; }
                if (indexes[i] < 0) return false;
            }
            JSONArray days = obj.getJSONArray("days");
            Calendar expected = new java.util.GregorianCalendar(TimeZone.getTimeZone("Asia/Jakarta"), Locale.ROOT);
            expected.clear();
            expected.set(expectedYear, Calendar.JANUARY, 1, 0, 0, 0);
            if (days.length() != expected.getActualMaximum(Calendar.DAY_OF_YEAR)) return false;
            for (int i = 0; i < days.length(); i++) {
                JSONArray row = days.getJSONArray(i);
                if (row.length() < fields.length()) return false;
                String date = String.format(Locale.ROOT, "%04d-%02d-%02d",
                        expected.get(Calendar.YEAR), expected.get(Calendar.MONTH) + 1, expected.get(Calendar.DAY_OF_MONTH));
                if (!date.equals(row.optString(indexes[0]))) return false;
                int previous = -1;
                for (int k = 1; k < indexes.length; k++) {
                    String value = row.optString(indexes[k]);
                    if (!value.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) return false;
                    int minute = Integer.parseInt(value.substring(0, 2)) * 60 + Integer.parseInt(value.substring(3, 5));
                    if (minute <= previous) return false;
                    previous = minute;
                }
                expected.add(Calendar.DAY_OF_MONTH, 1);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Kemenag timetable validation failed: " + e.getMessage());
            return false;
        }
    }

    static boolean isUsingOfficialKemenagSchedule(Context context) {
        if (!"ID_PGA".equals(getActiveZone(context))) return false;
        return officialTimetable(context, calendar(context).get(Calendar.YEAR)) != null;
    }

    /** Where bundled timetables live in the APK; the release build fills it (tools/kemenag_timetable.py). */
    static final String BUNDLED_DIR = "prayer";
    private static final java.util.Map<Integer, JSONObject> BUNDLED = new java.util.HashMap<>();
    private static final java.util.Set<Integer> NOT_BUNDLED = new java.util.HashSet<>();

    static String bundledFileName(int year) {
        return "kemenag-kota-pagar-alam-" + year + ".json";
    }

    /** The Kemenag timetable for Kota Pagar Alam that ships inside this APK for that year, validated; or null. */
    static JSONObject bundledTimetable(Context context, int year) {
        synchronized (BUNDLED) {
            JSONObject known = BUNDLED.get(year);
            if (known != null || NOT_BUNDLED.contains(year)) return known;
            JSONObject found = null;
            try (java.io.InputStream in = context.getAssets().open(BUNDLED_DIR + "/" + bundledFileName(year))) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                JSONObject candidate = new JSONObject(out.toString("UTF-8"));
                if (isValidIndonesiaTimetable(candidate, year)) found = candidate;
                else Log.w(TAG, "Bundled Kemenag timetable for " + year + " failed validation; not used");
            } catch (java.io.FileNotFoundException none) {
                // No timetable shipped for this year.
            } catch (Exception e) {
                Log.w(TAG, "Bundled Kemenag timetable for " + year + " unreadable: " + e.getMessage());
            }
            if (found != null) BUNDLED.put(year, found);
            else NOT_BUNDLED.add(year);
            return found;
        }
    }

    /**
     * The one Kemenag timetable used for a year, in a fixed order with no mixing: the one bundled in the APK,
     * otherwise the one downloaded and validated for that year, otherwise none (the TV calculates).
     */
    static JSONObject officialTimetable(Context context, int year) {
        JSONObject bundled = bundledTimetable(context, year);
        if (bundled != null) return bundled;
        try {
            String json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_JSON, null);
            if (json == null) return null;
            JSONObject cached = new JSONObject(json);
            return isValidIndonesiaTimetable(cached, year) ? cached : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** What the prayer times on screen come from right now, for the settings row: "Kemenag RI 2026" or calculated. */
    static String sourceLabel(Context context) {
        if (isUsingOfficialKemenagSchedule(context)) {
            return context.getString(R.string.prayer_source_kemenag, calendar(context).get(Calendar.YEAR));
        }
        return context.getString(R.string.prayer_source_calculated);
    }

    private static TimeZone getPrayerTimeZone(Context context) {
        String zone = getActiveZone(context);
        if (zone != null && zone.startsWith("ID_")) {
            double longitude = AppLocationManager.getLongitude(context);
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (prefs.contains("manual_lon")) {
                try { longitude = Double.parseDouble(prefs.getString("manual_lon", String.valueOf(longitude))); }
                catch (NumberFormatException ignored) { }
            }
            if (longitude < 114.0) return TimeZone.getTimeZone("Asia/Jakarta");
            if (longitude < 125.0) return TimeZone.getTimeZone("Asia/Makassar");
            return TimeZone.getTimeZone("Asia/Jayapura");
        }
        return TimeZone.getDefault();
    }

    static Calendar calendar(Context context) {
        return Calendar.getInstance(getPrayerTimeZone(context));
    }

    private static SimpleDateFormat prayerTimeFormat(Context context, String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.getDefault());
        format.setTimeZone(getPrayerTimeZone(context));
        return format;
    }

    public static String getActiveZone(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.contains("manual_prayer_zone")) {
            return getPrayerZone(context);
        }
        return getPrayerZone(context);
    }

    public static String getActiveZoneName(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.contains("manual_prayer_zone_name")) {
            return prefs.getString("manual_prayer_zone_name", "Pagar Alam");
        }
        String zone = getActiveZone(context);
        if ("ID_PGA".equals(zone)) return "Pagar Alam";
        return AppLocationManager.getLocationName(context);
    }

    public static String getShortZoneName(Context context) {
        String name = getActiveZoneName(context);
        if (name == null || name.trim().isEmpty()) return "Pagar Alam";
        int cut = name.indexOf(',');
        if (cut > 0) name = name.substring(0, cut);
        cut = name.indexOf('&');
        if (cut > 0) name = name.substring(0, cut);
        cut = name.indexOf('(');
        if (cut > 0) name = name.substring(0, cut);
        name = name.trim();
        return name.isEmpty() ? "Pagar Alam" : name;
    }

    public static void clearManualZone(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .remove("manual_prayer_zone")
                .remove("manual_prayer_zone_name")
                .remove("manual_lat")
                .remove("manual_lon")
                .apply();
    }

    public static void setZone(Context context, String zoneCode, String name, double lat, double lon) {
        if (zoneCode == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString("manual_prayer_zone", zoneCode)
                .putString("manual_prayer_zone_name", name != null ? name : zoneCode)
                .putString("manual_lat", String.valueOf(lat))
                .putString("manual_lon", String.valueOf(lon))
                .remove(KEY_JSON)
                .remove("cached_zone")
                .apply();
        sync(context, null);
    }

    public static void setZone(Context context, String zoneCode) {
        if (zoneCode == null) return;
        Location.Zone z = Location.byCode(zoneCode);
        if (z != null) {
            setZone(context, z.code, z.town, z.lat, z.lon);
        } else {
            setZone(context, zoneCode, zoneCode, 0, 0);
        }
    }

    private static String getPrayerZone(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String selected = prefs.getString("manual_prayer_zone", "ID_PGA");
        if (selected == null || !selected.startsWith("ID_")) {
            // Migrate any former non-Indonesian default to the user's Pagar Alam location.
            prefs.edit().putString("manual_prayer_zone", "ID_PGA")
                    .putString("manual_prayer_zone_name", "Pagar Alam")
                    .putString("manual_lat", "-4.0212")
                    .putString("manual_lon", "103.2517")
                    .apply();
            return "ID_PGA";
        }
        return selected;
    }

    static class PrayerItem {
        final String name;
        final String timeStr;
        final boolean isNext;
        final boolean isPast;

        PrayerItem(String name, String timeStr, boolean isNext, boolean isPast) {
            this.name = name;
            this.timeStr = timeStr;
            this.isNext = isNext;
            this.isPast = isPast;
        }
    }

    /** Returns the next prayer index, or -1 when all five prayers have passed today. */
    static int findNextPrayerIndex(long[] times, long nowMs) {
        if (times == null || times.length < 6) return -1;
        for (int i = 0; i < 6; i++) {
            if (i == 1) continue; // Sunrise is not one of the five obligatory prayers.
            if (times[i] > nowMs) return i;
        }
        return -1;
    }

    /** Tomorrow Subuh timestamp; fallback preserves a future timestamp if tomorrow data is absent. */
    static long nextSubuhTime(long[] todayTimes, long[] tomorrowTimes) {
        if (tomorrowTimes != null && tomorrowTimes.length > 0 && tomorrowTimes[0] > 0L) return tomorrowTimes[0];
        return todayTimes != null && todayTimes.length > 0 ? todayTimes[0] + 86400000L : 0L;
    }

    private static long[] getTomorrowTimes(Context context, Calendar now, long[] todayTimes) {
        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_MONTH, 1);
        long[] times = getTimesForDate(context, tomorrow);
        if (times == null || times.length < 6) times = calculateFallback(context, tomorrow);
        return times != null && times.length >= 6 ? times : new long[]{nextSubuhTime(todayTimes, null)};
    }

    /** Returns all 6 prayers for today with formatted times and status. */
    static PrayerItem[] getPrayerItems(Context context) {
        Calendar now = calendar(context);
        long[] times = getTimesForDate(context, now);
        if (times == null || times.length < 6) {
            times = calculateFallback(context, now);
        }
        long nowMs = now.getTimeInMillis();
        int nextIdx = findNextPrayerIndex(times, nowMs);
        long[] displayTimes = times.clone();
        if (nextIdx == -1) {
            nextIdx = 0;
            displayTimes[0] = nextSubuhTime(times, getTomorrowTimes(context, now, times));
        }

        SimpleDateFormat timeFmt = prayerTimeFormat(context, "HH:mm");
        String[] prayerNames = AppLanguage.getPrayerNames(context);
        PrayerItem[] items = new PrayerItem[6];
        for (int i = 0; i < 6; i++) {
            items[i] = new PrayerItem(
                    prayerNames[i],
                    timeFmt.format(new Date(displayTimes[i])),
                    i == nextIdx,
                    displayTimes[i] < nowMs
            );
        }
        return items;
    }

    /** Returns formatted clean UI CharSequence with highlighted next prayer, bold and legible. */
    static CharSequence getFormatted(Context context) {
        Calendar now = calendar(context);
        long[] times = getTimesForDate(context, now);

        if (times == null || times.length < 6) {
            times = calculateFallback(context, now);
        }

        long nowMs = now.getTimeInMillis();
        int nextIdx = findNextPrayerIndex(times, nowMs);
        long[] displayTimes = times.clone();
        if (nextIdx == -1) {
            nextIdx = 0;
            displayTimes[0] = nextSubuhTime(times, getTomorrowTimes(context, now, times));
        }

        SimpleDateFormat timeFmt = prayerTimeFormat(context, "HH:mm");
        String[] prayerNames = AppLanguage.getPrayerNames(context);
        String nextWord = AppLanguage.getNextPrayerPrefix(context);

        SpannableStringBuilder sb = new SpannableStringBuilder();

        // LINE 1: LOCATION  •  NEXT / SETERUSNYA: ASAR 16:18
        String nextName = prayerNames[nextIdx].toUpperCase(Locale.ROOT);
        long displayTimeMs = displayTimes[nextIdx];
        String nextTime = timeFmt.format(new Date(displayTimeMs));

        int l1Start = sb.length();
        String zoneHeader = getShortZoneName(context).toUpperCase(Locale.ROOT);
        sb.append(zoneHeader).append("  •  ").append(nextWord).append(": ").append(nextName).append(" ").append(nextTime);
        int l1End = sb.length();
        sb.setSpan(new ForegroundColorSpan(0xFFFFFFFF), l1Start, l1End, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), l1Start, l1End, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        sb.append("\n");

        // LINE 2: SUBUH 05:49  •  SYURUK 06:55  •  ZOHOR 13:01  •  ASAR 16:18  •  MAGHRIB 19:00  •  ISYAK 20:10
        int[] displayIndices = {0, 1, 2, 3, 4, 5}; // Subuh, Syuruk, Zohor, Asar, Maghrib, Isyak
        for (int i = 0; i < displayIndices.length; i++) {
            int idx = displayIndices[i];
            boolean isNext = (idx == nextIdx);
            int start = sb.length();

            String name = prayerNames[idx].toUpperCase(Locale.ROOT);
            String timeStr = timeFmt.format(new Date(displayTimes[idx]));

            sb.append(name).append(" ").append(timeStr);
            if (isNext) {
                sb.setSpan(new ForegroundColorSpan(0xFF4ADE80), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                sb.setSpan(new ForegroundColorSpan(0xE6FFFFFF), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            if (i < displayIndices.length - 1) {
                int dotStart = sb.length();
                sb.append("  •  ");
                sb.setSpan(new ForegroundColorSpan(0x80FFFFFF), dotStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        return sb;
    }

    /** A prayer time as Home's timetable writes it, 24-hour, in the prayer zone's time: 04:40. */
    static String clock(Context context, long ms) {
        return prayerTimeFormat(context, "HH:mm").format(new Date(ms));
    }

    /** The six times of a date, official where there is a timetable and calculated otherwise; null when neither works. */
    static long[] timesFor(Context context, Calendar date) {
        // Ramadan asks every minute for today and tomorrow; reading a downloaded year means parsing and checking
        // the whole timetable, so the answer for a date is kept until the place or the timetable changes.
        String key = timesKey(context, date);
        synchronized (TIMES_CACHE) {
            long[] known = TIMES_CACHE.get(key);
            if (known != null) return known.clone();
        }
        long[] times = getTimesForDate(context, date);
        if (times == null || times.length < 6) times = calculateFallback(context, date);
        if (times == null || times.length < 6) return null;
        synchronized (TIMES_CACHE) {
            TIMES_CACHE.put(key, times.clone());
        }
        return times;
    }

    private static final java.util.Map<String, long[]> TIMES_CACHE =
            new java.util.LinkedHashMap<String, long[]>(8, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, long[]> eldest) {
                    return size() > 6;
                }
            };

    /** Everything a date's times depend on: the date in the prayer zone, the place, and the timetable held. */
    private static String timesKey(Context context, Calendar date) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        day.setTimeZone(getPrayerTimeZone(context));
        String json = prefs.getString(KEY_JSON, null);
        return day.format(date.getTime()) + "|" + getActiveZone(context)
                + "|" + prefs.getString("manual_lat", "") + "," + prefs.getString("manual_lon", "")
                + "|" + AppLocationManager.getLatitude(context) + "," + AppLocationManager.getLongitude(context)
                + "|" + (json == null ? 0 : json.length() + ":" + json.hashCode());
    }

    private static long[] getTimesForDate(Context context, Calendar requestedDate) {
        try {
            if (requestedDate == null) return null;
            String activeZone = getActiveZone(context);
            if ("ID_PGA".equals(activeZone)) {
                TimeZone tz = getPrayerTimeZone(context);
                Calendar target = (Calendar) requestedDate.clone();
                target.setTimeZone(tz);
                int year = target.get(Calendar.YEAR);
                JSONObject obj = officialTimetable(context, year);
                if (obj == null) return null;
                SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
                dateFormat.setTimeZone(tz);
                String dateKey = dateFormat.format(target.getTime());
                JSONArray fields = obj.getJSONArray("fields"), days = obj.getJSONArray("days");
                int dateIndex = -1;
                String[] wanted = {"fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"};
                int[] indexes = new int[wanted.length];
                for (int j = 0; j < fields.length(); j++) {
                    String field = fields.optString(j);
                    if ("date".equals(field)) dateIndex = j;
                    for (int k = 0; k < wanted.length; k++) if (wanted[k].equals(field)) indexes[k] = j;
                }
                if (dateIndex < 0) return null;
                for (int i = 0; i < days.length(); i++) {
                    JSONArray row = days.getJSONArray(i);
                    if (!dateKey.equals(row.optString(dateIndex))) continue;
                    long[] result = new long[6];
                    for (int k = 0; k < 6; k++) {
                        String value = row.optString(indexes[k]);
                        if (!value.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) return null;
                        Calendar local = (Calendar) target.clone();
                        local.set(Calendar.HOUR_OF_DAY, Integer.parseInt(value.substring(0, 2)));
                        local.set(Calendar.MINUTE, Integer.parseInt(value.substring(3, 5)));
                        local.set(Calendar.SECOND, 0);
                        local.set(Calendar.MILLISECOND, 0);
                        result[k] = local.getTimeInMillis();
                    }
                    return result;
                }
                return null;
            }
            // Outside Kota Pagar Alam there is no official city timetable: the TV calculates.
            return null;
        } catch (Exception e) { Log.w(TAG, "Unable to read cached prayer timetable: " + e.getMessage()); }
        return null;
    }

    /** Astronomical calculation fallback based on the selected Indonesian location. */
    private static long[] calculateFallback(Context context, Calendar cal) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String zone = getActiveZone(context);
        double latitude = prefs.contains("manual_lat")
                ? Double.parseDouble(prefs.getString("manual_lat", String.valueOf(LATITUDE)))
                : ("ID_PGA".equals(zone) ? LATITUDE : AppLocationManager.getLatitude(context));
        double longitude = prefs.contains("manual_lon")
                ? Double.parseDouble(prefs.getString("manual_lon", String.valueOf(LONGITUDE)))
                : ("ID_PGA".equals(zone) ? LONGITUDE : AppLocationManager.getLongitude(context));

        double tz = 7.0;
        if (zone != null && zone.startsWith("ID_")) {
            if (longitude < 114.0) tz = 7.0;
            else if (longitude < 125.0) tz = 8.0;
            else tz = 9.0;
        }
        int year = cal.get(Calendar.YEAR);
        int month = cal.get(Calendar.MONTH) + 1;
        int day = cal.get(Calendar.DAY_OF_MONTH);

        double d = 367.0 * year - Math.floor((7.0 * (year + Math.floor((month + 9.0) / 12.0))) / 4.0)
                + Math.floor((275.0 * month) / 9.0) + day - 730531.5;

        double L = (280.461 + 0.9856474 * d) % 360.0;
        if (L < 0) L += 360.0;
        double M = (357.528 + 0.9856003 * d) % 360.0;
        if (M < 0) M += 360.0;

        double lambda = L + 1.915 * Math.sin(Math.toRadians(M)) + 0.020 * Math.sin(Math.toRadians(2 * M));
        double epsilon = 23.439 - 0.0000004 * d;
        double alpha = Math.toDegrees(Math.atan2(Math.cos(Math.toRadians(epsilon)) * Math.sin(Math.toRadians(lambda)), Math.cos(Math.toRadians(lambda)))) / 15.0;
        double delta = Math.toDegrees(Math.asin(Math.sin(Math.toRadians(epsilon)) * Math.sin(Math.toRadians(lambda))));

        double noon = 12.0 + tz - (longitude / 15.0) - (L / 15.0 - alpha);
        if (noon < 0) noon += 24.0;
        if (noon >= 24) noon -= 24.0;

        double fajrHour = noon - sunAngleHour(-20.0, latitude, delta);
        double sunriseHour = noon - sunAngleHour(-0.833, latitude, delta);
        double asrHour = noon + asrHour(1, latitude, delta);
        double sunsetHour = noon + sunAngleHour(-0.833, latitude, delta);
        double ishaHour = noon + sunAngleHour(-18.0, latitude, delta);

        // Conservative minute rounding and small ihtiyat for the offline estimate.
        double[] hours = {fajrHour + 0.05, sunriseHour, noon + 0.04, asrHour + 0.04, sunsetHour + 0.05, ishaHour + 0.05};
        long[] res = new long[6];
        Calendar base = (Calendar) cal.clone();
        base.set(Calendar.SECOND, 0);
        base.set(Calendar.MILLISECOND, 0);

        for (int i = 0; i < 6; i++) {
            int h = (int) hours[i];
            int m = (int) ((hours[i] - h) * 60.0);
            base.set(Calendar.HOUR_OF_DAY, h);
            base.set(Calendar.MINUTE, m);
            res[i] = base.getTimeInMillis();
        }
        return res;
    }

    private static double sunAngleHour(double angle, double lat, double delta) {
        double cosH = (Math.sin(Math.toRadians(angle)) - Math.sin(Math.toRadians(lat)) * Math.sin(Math.toRadians(delta)))
                / (Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(delta)));
        cosH = Math.max(-1.0, Math.min(1.0, cosH));
        return Math.toDegrees(Math.acos(cosH)) / 15.0;
    }

    private static double asrHour(int shadowFactor, double lat, double delta) {
        double phi = Math.abs(lat - delta);
        double cotA = shadowFactor + Math.tan(Math.toRadians(phi));
        double angle = Math.toDegrees(Math.atan(1.0 / cotA));
        return sunAngleHour(angle, lat, delta);
    }

    static class ScheduleItem {
        final String name;
        final String timeFormatted;
        final boolean isNext;
        final boolean isPast;

        ScheduleItem(String name, String timeFormatted, boolean isNext, boolean isPast) {
            this.name = name;
            this.timeFormatted = timeFormatted;
            this.isNext = isNext;
            this.isPast = isPast;
        }
    }

    /** Returns full day prayer list for popup display. */
    static java.util.List<ScheduleItem> getFullSchedule(Context context) {
        java.util.List<ScheduleItem> list = new java.util.ArrayList<>();
        Calendar now = calendar(context);
        long[] times = getTimesForDate(context, now);
        if (times == null || times.length < 6) times = calculateFallback(context, now);

        long nowMs = now.getTimeInMillis();
        int nextIdx = findNextPrayerIndex(times, nowMs);
        long[] displayTimes = times.clone();
        if (nextIdx == -1) {
            nextIdx = 0;
            displayTimes[0] = nextSubuhTime(times, getTomorrowTimes(context, now, times));
        }

        SimpleDateFormat sdf = prayerTimeFormat(context, "h:mm a");
        String[] prayerNames = AppLanguage.getPrayerNames(context);
        for (int i = 0; i < times.length; i++) {
            boolean isNext = (i == nextIdx);
            boolean isPast = (displayTimes[i] < nowMs);
            list.add(new ScheduleItem(prayerNames[i], sdf.format(new Date(displayTimes[i])), isNext, isPast));
        }
        return list;
    }

    /** Returns short summary of next prayer (e.g. for screensaver). */
    static String getNextPrayerSummary(Context context) {
        Calendar now = calendar(context);
        long[] times = getTimesForDate(context, now);
        if (times == null || times.length < 6) times = calculateFallback(context, now);

        long nowMs = now.getTimeInMillis();
        int nextIdx = findNextPrayerIndex(times, nowMs);

        String[] prayerNames = AppLanguage.getPrayerNames(context);
        long nextTimeMs;
        String prayerName;
        if (nextIdx != -1) {
            prayerName = prayerNames[nextIdx];
            nextTimeMs = times[nextIdx];
        } else {
            // All prayers today have passed (after Isyak) -> Next is tomorrow's Subuh
            prayerName = prayerNames[0];
            nextTimeMs = nextSubuhTime(times, getTomorrowTimes(context, now, times));
        }

        SimpleDateFormat sdf = prayerTimeFormat(context, "h:mm a");
        String zone = getShortZoneName(context);
        return prayerName + " • " + sdf.format(new Date(nextTimeMs)) + " (" + zone + ")";
    }

    /** Returns Islamic Hijrah date localized according to active language (e.g. "11 Jamadilawal 1448H"). */
    static String getHijriDate(Context context) {
        return getHijriDate(context, RamadanMode.hijriOffset(context));
    }

    /** As {@link #getHijriDate(Context)}, with the correction {@code offset} days in place of the saved one. */
    static String getHijriDate(Context context, int offset) {
        try {
            // The correction set to follow the sidang isbat moves the date a day either way.
            java.time.ZoneId zoneId = context != null ? getPrayerTimeZone(context).toZoneId()
                    : java.time.ZoneId.systemDefault();
            java.time.chrono.HijrahDate h = RamadanMode.hijri(java.time.LocalDate.now(zoneId), offset);
            int day = h.get(java.time.temporal.ChronoField.DAY_OF_MONTH);
            int month = h.get(java.time.temporal.ChronoField.MONTH_OF_YEAR);
            int year = h.get(java.time.temporal.ChronoField.YEAR);
            String lang = context != null ? AppLanguage.getLanguage(context) : AppLanguage.LANG_ID;
            String[] months;
            switch (lang) {
                case AppLanguage.LANG_EN:
                    months = new String[]{
                        "Muharram", "Safar", "Rabi' al-Awwal", "Rabi' al-Thani",
                        "Jumada al-Awwal", "Jumada al-Thani", "Rajab", "Sha'ban",
                        "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
                    };
                    break;
                case AppLanguage.LANG_ID:
                default:
                    months = new String[]{
                        "Muharram", "Safar", "Rabiul Awal", "Rabiul Akhir",
                        "Jumadil Awal", "Jumadil Akhir", "Rajab", "Sya'ban",
                        "Ramadhan", "Syawal", "Zulkaidah", "Zulhijjah"
                    };
                    break;
            }
            String monthName = (month >= 1 && month <= 12) ? months[month - 1] : "Hijrah";
            return day + " " + monthName + " " + year + "H";
        } catch (Exception e) {
            return "";
        }
    }

    static String getHijriDate() {
        return getHijriDate(null);
    }
}
