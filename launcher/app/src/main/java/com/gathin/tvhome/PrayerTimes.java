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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The prayer times Home shows, from one source: {@link KemenagHisab}, the Kemenag RI method worked out on the TV for
 * the point Kemenag uses for the kab/kota the TV is in ({@link KemenagPlaces}). Nothing is downloaded or stored;
 * older versions' downloaded timetables are removed once.
 */
final class PrayerTimes {
    private static final String PREFS_NAME = "prayer_times_cache";
    /** What older versions downloaded or kept about a downloaded timetable; removed on first use. */
    private static final String[] LEGACY_KEYS = {"takwim_indonesia_annual", "takwim_month", "takwim_year", "cached_zone"};
    private static volatile boolean legacyCleared;

    // Default coordinates and timezone for Kota Pagar Alam.
    private static final double LATITUDE = -4.0212;
    private static final double LONGITUDE = 103.2517;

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
        long[] times = calculate(ctx, date);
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

    /** The place or the date changed: drop the remembered times and refresh. Nothing is downloaded. */
    static void sync(Context context, Runnable onUpdated) {
        synchronized (TIMES_CACHE) {
            TIMES_CACHE.clear();
        }
        syncIfDue(context, onUpdated);
    }

    /** Times are worked out on the TV, so nothing is ever due; this only clears what older versions stored, once. */
    static void syncIfDue(Context context, Runnable onUpdated) {
        if (!legacyCleared) {
            legacyCleared = true;
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor edit = prefs.edit();
            for (String key : LEGACY_KEYS) edit.remove(key);
            for (String key : prefs.getAll().keySet()) if (key.startsWith("last_sync_attempt_ms")) edit.remove(key);
            edit.apply();
        }
        if (onUpdated != null) new Handler(Looper.getMainLooper()).post(onUpdated);
    }

    /** Where the times on screen come from, for the settings row: the kab/kota whose official times they are. */
    static String sourceLabel(Context context) {
        KemenagPlaces.Point point = point(context);
        return point == null ? context.getString(R.string.prayer_source_hisab) : point.title();
    }

    /** The TV's place: the chosen location's latitude and longitude. */
    private static double[] place(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String zone = getActiveZone(context);
        double latitude = coordinate(prefs, "manual_lat",
                "ID_PGA".equals(zone) ? LATITUDE : AppLocationManager.getLatitude(context));
        double longitude = coordinate(prefs, "manual_lon",
                "ID_PGA".equals(zone) ? LONGITUDE : AppLocationManager.getLongitude(context));
        return new double[]{latitude, longitude};
    }

    /**
     * The Kemenag kab/kota point for the TV's place, or null outside Indonesia: the kab/kota named in the place's
     * address (a desa or kelurahan typed on the Location screen carries it), else the nearest one.
     */
    static KemenagPlaces.Point point(Context context) {
        double[] at = place(context);
        Location.Zone chosen = Location.chosen(context);
        // The towns on the list stand at their city's centre, so the nearest point is their own kab/kota.
        return chosen != null && Location.CUSTOM.equals(chosen.code)
                ? KemenagPlaces.forPlace(context, at[0], at[1], chosen.districts)
                : KemenagPlaces.nearest(context, at[0], at[1]);
    }

    private static TimeZone getPrayerTimeZone(Context context) {
        KemenagPlaces.Point point = point(context);
        if (point != null) {
            // The kab/kota's own zone, as Kemenag prints its times: WIB, WITA or WIT.
            if (point.zoneHours >= 9) return TimeZone.getTimeZone("Asia/Jayapura");
            if (point.zoneHours >= 8) return TimeZone.getTimeZone("Asia/Makassar");
            return TimeZone.getTimeZone("Asia/Jakarta");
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
        return calculate(context, tomorrow);
    }

    /** Returns all 6 prayers for today with formatted times and status. */
    static PrayerItem[] getPrayerItems(Context context) {
        Calendar now = calendar(context);
        long[] times = calculate(context, now);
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
        long[] times = calculate(context, now);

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

    /** The six times of a date, worked out by the Kemenag method for the chosen place. */
    static long[] timesFor(Context context, Calendar date) {
        // Ramadan asks every minute for today and tomorrow: the answer for a date is kept until the place changes.
        String key = timesKey(context, date);
        synchronized (TIMES_CACHE) {
            long[] known = TIMES_CACHE.get(key);
            if (known != null) return known.clone();
        }
        long[] times = calculate(context, date);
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

    /** Everything a date's times depend on: the date in the prayer zone and the place. */
    private static String timesKey(Context context, Calendar date) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        day.setTimeZone(getPrayerTimeZone(context));
        Location.Zone place = Location.chosen(context);
        KemenagPlaces.Point point = point(context);
        return day.format(date.getTime()) + "|" + getActiveZone(context)
                + "|" + prefs.getString("manual_lat", "") + "," + prefs.getString("manual_lon", "")
                + "|" + AppLocationManager.getLatitude(context) + "," + AppLocationManager.getLongitude(context)
                + "|" + (place == null ? "" : place.altitudeMeters) + "|" + KemenagPlaces.key(point);
    }

    /**
     * The six times of {@code cal}'s date, by the Kemenag method: in Indonesia for the Kemenag point of the TV's
     * kab/kota, so they are that kab/kota's official times; elsewhere for the place itself.
     */
    private static long[] calculate(Context context, Calendar cal) {
        double[] at = place(context);
        KemenagPlaces.Point point = point(context);
        TimeZone tz = getPrayerTimeZone(context);
        Calendar date = (Calendar) cal.clone();
        date.setTimeZone(tz);
        int y = date.get(Calendar.YEAR), m = date.get(Calendar.MONTH) + 1, d = date.get(Calendar.DAY_OF_MONTH);
        int[] minutes = point != null
                ? KemenagHisab.minutes(y, m, d, point.lat, point.lon, point.zoneHours, point.altitude, point.twilight)
                : KemenagHisab.minutes(y, m, d, at[0], at[1], tz.getOffset(date.getTimeInMillis()) / 3_600_000.0,
                        altitude(context, at[0], at[1]));
        long[] res = new long[6];
        for (int i = 0; i < 6; i++) {
            Calendar time = (Calendar) date.clone();
            time.set(Calendar.HOUR_OF_DAY, minutes[i] / 60);
            time.set(Calendar.MINUTE, minutes[i] % 60);
            time.set(Calendar.SECOND, 0);
            time.set(Calendar.MILLISECOND, 0);
            res[i] = time.getTimeInMillis();
        }
        return res;
    }

    private static double coordinate(SharedPreferences prefs, String key, double fallback) {
        if (!prefs.contains(key)) return fallback;
        try {
            return Double.parseDouble(prefs.getString(key, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** Outside Indonesia only: the chosen place's height, which moves sunrise and Maghrib; else 0. */
    private static double altitude(Context context, double latitude, double longitude) {
        Location.Zone place = Location.chosen(context);
        if (place == null || place.altitudeMeters == null) return 0;
        if (Math.abs(place.lat - latitude) > 0.05 || Math.abs(place.lon - longitude) > 0.05) return 0;
        return Math.max(0, place.altitudeMeters);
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
        long[] times = calculate(context, now);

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
        long[] times = calculate(context, now);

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
