package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.Calendar;

/**
 * Ramadan on Home: whether today is a fasting day, which phase of it the TV is in, and what to count down to.
 *
 * <p>A fasting day runs from imsak to Maghrib. Before imsak the TV counts down to imsak; through the day it
 * counts down to Maghrib; from Maghrib to Isya it says the fast is broken; after Isya it counts down to the
 * next morning's imsak, but only when that next day is in Ramadan too. Imsak is ten minutes before Subuh, the
 * Kemenag convention. The Hijri date can be moved a day either way to follow the sidang isbat; that correction
 * also moves the Hijri date shown in the prayer heading all year.</p>
 */
final class RamadanMode {
    static final String PREFS = "ramadan_prefs";
    static final String KEY_ENABLED = "enabled";
    static final String KEY_HIJRI_OFFSET = "hijri_offset";
    /** Until when (epoch ms) Home acts as though it is Ramadan, for trying the feature out of season. */
    static final String KEY_PREVIEW_UNTIL = "preview_until";
    static final int MIN_OFFSET = -1;
    static final int MAX_OFFSET = 1;
    static final int RAMADAN_MONTH = 9;
    static final long IMSAK_BEFORE_SUBUH_MS = 10L * 60_000L;
    static final long PREVIEW_LENGTH_MS = 24L * 60L * 60_000L;

    enum Phase { SAHUR, FASTING, BERBUKA }

    /** One moment of a Ramadan day, everything Home and the card show. */
    static final class State {
        final Phase phase;
        /** Day of Ramadan (1–30) of the fast this moment belongs to. */
        final int day;
        final int hijriYear;
        /** What the countdown reaches: imsak in SAHUR, Maghrib in FASTING, tomorrow's imsak in BERBUKA. */
        final long targetMs;
        final long imsakMs;
        final long subuhMs;
        final long maghribMs;
        final long nextImsakMs;
        /** When this phase gives way to the next one (imsak, Maghrib, Isya). */
        final long phaseEndMs;
        final boolean preview;

        State(Phase phase, int day, int hijriYear, long targetMs, long imsakMs, long subuhMs, long maghribMs,
              long nextImsakMs, long phaseEndMs, boolean preview) {
            this.phase = phase;
            this.day = day;
            this.hijriYear = hijriYear;
            this.targetMs = targetMs;
            this.imsakMs = imsakMs;
            this.subuhMs = subuhMs;
            this.maghribMs = maghribMs;
            this.nextImsakMs = nextImsakMs;
            this.phaseEndMs = phaseEndMs;
            this.preview = preview;
        }

        /** Share of today's fast already done, 0–1, for the card's bar; -1 outside FASTING. */
        float fastProgress(long nowMs) {
            if (phase != Phase.FASTING || maghribMs <= imsakMs) return -1f;
            return Math.max(0f, Math.min(1f, (nowMs - imsakMs) / (float) (maghribMs - imsakMs)));
        }
    }

    /** The moment everything Ramadan on Home goes by; the tests set their own. */
    static java.util.function.LongSupplier clock = System::currentTimeMillis;

    static long now() {
        return clock.getAsLong();
    }

    private RamadanMode() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    static void setEnabled(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    static int hijriOffset(Context context) {
        if (context == null) return 0;
        return clampOffset(prefs(context).getInt(KEY_HIJRI_OFFSET, 0));
    }

    static void setHijriOffset(Context context, int offset) {
        prefs(context).edit().putInt(KEY_HIJRI_OFFSET, clampOffset(offset)).apply();
    }

    static int clampOffset(int offset) {
        return Math.max(MIN_OFFSET, Math.min(MAX_OFFSET, offset));
    }

    static boolean previewOn(Context context, long nowMs) {
        return prefs(context).getLong(KEY_PREVIEW_UNTIL, 0L) > nowMs;
    }

    static void setPreview(Context context, boolean on, long nowMs) {
        prefs(context).edit().putLong(KEY_PREVIEW_UNTIL, on ? nowMs + PREVIEW_LENGTH_MS : 0L).apply();
    }

    /** Whether the civil day of {@code atMs} on this TV is a Ramadan fasting day, or the preview stands in for one. */
    static boolean fastingDay(Context context, long atMs) {
        if (!enabled(context)) return false;
        ZoneId zone = PrayerTimes.calendar(context).getTimeZone().toZoneId();
        LocalDate date = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate();
        return hijri(date, hijriOffset(context)).get(ChronoField.MONTH_OF_YEAR) == RAMADAN_MONTH
                || previewOn(context, atMs);
    }

    /** The Hijri date of a civil date, moved by the correction. */
    static HijrahDate hijri(LocalDate date, int offset) {
        return HijrahDate.from(date.plusDays(clampOffset(offset)));
    }

    /** Today's state on this TV, or null when Home shows nothing for Ramadan. */
    static State current(Context context) {
        if (context == null || !enabled(context)) return null;
        Calendar now = PrayerTimes.calendar(context);
        long nowMs = now();
        now.setTimeInMillis(nowMs);
        long[] today = PrayerTimes.timesFor(context, now);
        Calendar tomorrowCal = (Calendar) now.clone();
        tomorrowCal.add(Calendar.DAY_OF_MONTH, 1);
        long[] tomorrow = PrayerTimes.timesFor(context, tomorrowCal);
        ZoneId zone = now.getTimeZone().toZoneId();
        LocalDate date = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
        return compute(date, nowMs, today, tomorrow, hijriOffset(context), previewOn(context, nowMs));
    }

    /**
     * The rule itself, free of Android: {@code today} and {@code tomorrow} hold Subuh, Terbit, Dzuhur, Ashar,
     * Maghrib and Isya as epoch milliseconds.
     */
    static State compute(LocalDate date, long nowMs, long[] today, long[] tomorrow, int offset, boolean preview) {
        if (today == null || today.length < 6 || tomorrow == null || tomorrow.length < 6) return null;
        long imsak = today[0] - IMSAK_BEFORE_SUBUH_MS;
        long maghrib = today[4];
        long isya = today[5];
        long nextImsak = tomorrow[0] - IMSAK_BEFORE_SUBUH_MS;

        Phase phase;
        LocalDate fastDate = date;
        long target;
        long end;
        long subuh = today[0], dayImsak = imsak, dayMaghrib = maghrib;
        if (nowMs < imsak) {
            phase = Phase.SAHUR;
            target = imsak;
            end = imsak;
        } else if (nowMs < maghrib) {
            phase = Phase.FASTING;
            target = maghrib;
            end = maghrib;
        } else if (nowMs < isya) {
            phase = Phase.BERBUKA;
            target = nextImsak;
            end = isya;
        } else {
            // After Isya the coming night belongs to tomorrow's fast.
            phase = Phase.SAHUR;
            fastDate = date.plusDays(1);
            target = nextImsak;
            end = nextImsak;
            subuh = tomorrow[0];
            dayImsak = nextImsak;
            dayMaghrib = tomorrow[4];
        }
        HijrahDate h = hijri(fastDate, offset);
        boolean ramadan = h.get(ChronoField.MONTH_OF_YEAR) == RAMADAN_MONTH;
        if (!ramadan && !preview) return null;
        return new State(phase, h.get(ChronoField.DAY_OF_MONTH), h.get(ChronoField.YEAR), target,
                dayImsak, subuh, dayMaghrib, nextImsak, end, !ramadan);
    }

    /** Hours, minutes and seconds left, as 00:44:12. */
    static String countdown(long fromMs, long toMs) {
        long s = Math.max(0L, (toMs - fromMs + 999L) / 1000L);
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", s / 3600L, (s / 60L) % 60L, s % 60L);
    }
}
