package com.gathin.tvhome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.util.Log;

import java.util.Calendar;
import java.util.Locale;

/**
 * Watch time: how long the TV may stay on, and what turns it off. Three limits, of which the earliest wins:
 * <ul>
 * <li>a timer for this sitting ("turn off in 60 minutes"),</li>
 * <li>a daily limit, counted only while the screen is on and starting afresh at midnight,</li>
 * <li>bedtime: between two clock times the TV turns itself off, also when someone turns it on again.</li>
 * </ul>
 * Some minutes before the end a card warns in the corner. At the end the TV does not switch off by itself:
 * a "time is up" screen covers whatever plays, with two ways on: turn the TV off, or go on watching, which
 * asks for the parent PIN and then for how much longer. Only if nobody answers for a set time (off unless
 * chosen) does the TV go to standby. Each step is one exact alarm, so nothing runs in between.
 */
final class WatchTimer {
    private static final String TAG = "TvHome.WatchTimer";
    static final String PREFS = "watch_timer";

    static final String ACTION_ALARM = "id.dempo.home.WATCH_TIMER";
    static final int STAGE_WARN = 1, STAGE_TIME_UP = 2, STAGE_AUTO_OFF = 3;
    static final int EXTEND_MINUTES = 15;

    static final int REASON_NONE = 0, REASON_SESSION = 1, REASON_DAILY = 2, REASON_BEDTIME = 3;

    static final String END_SLEEP = "sleep", END_POWER_OFF = "off";

    private static final String SESSION_END = "session_end", SESSION_MINUTES = "session_minutes";
    private static final String DAILY_LIMIT = "daily_limit", USED_DAY = "used_day", USED_MS = "used_ms",
            EXTRA_MS = "extra_ms", ON_SINCE = "on_since";
    private static final String BEDTIME = "bedtime", BED_START = "bed_start", BED_END = "bed_end",
            BED_SNOOZE = "bed_snooze";
    private static final String WARN_MINUTES = "warn_minutes", END_ACTION = "end_action", PIN = "pin";
    /** Watching allowed until then, whatever the limits say: given with the PIN after time ran out. */
    private static final String GRANT_UNTIL = "grant_until";
    /** Minutes the "time is up" screen waits for an answer before standby; 0: it waits for ever. */
    private static final String AUTO_OFF = "auto_off";
    /** When the "time is up" screen first showed for the limit that ran out; 0 while time is left. */
    private static final String TIME_UP_AT = "time_up_at";

    private WatchTimer() { }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- settings

    static int sessionMinutes(Context ctx) { return prefs(ctx).getInt(SESSION_MINUTES, 60); }
    static long sessionEnd(Context ctx) { return prefs(ctx).getLong(SESSION_END, 0L); }
    static int dailyLimit(Context ctx) { return prefs(ctx).getInt(DAILY_LIMIT, 0); }
    static boolean bedtimeOn(Context ctx) { return prefs(ctx).getBoolean(BEDTIME, false); }
    static int bedStart(Context ctx) { return prefs(ctx).getInt(BED_START, 21 * 60); }
    static int bedEnd(Context ctx) { return prefs(ctx).getInt(BED_END, 5 * 60); }
    static int warnMinutes(Context ctx) { return prefs(ctx).getInt(WARN_MINUTES, 5); }
    static int autoOffMinutes(Context ctx) { return prefs(ctx).getInt(AUTO_OFF, 0); }

    static void setAutoOffMinutes(Context ctx, int minutes) {
        prefs(ctx).edit().putInt(AUTO_OFF, Math.max(0, minutes)).commit();
        reschedule(ctx);
    }

    static String endAction(Context ctx) { return prefs(ctx).getString(END_ACTION, END_SLEEP); }
    /** More time needs the parent PIN. On by default, so a child cannot simply add time. */
    static boolean pinProtected(Context ctx) { return prefs(ctx).getBoolean(PIN, true); }

    static void startSession(Context ctx, int minutes, long now) {
        prefs(ctx).edit().putInt(SESSION_MINUTES, minutes)
                .putLong(SESSION_END, now + minutes * 60_000L).putLong(TIME_UP_AT, 0L).putLong(GRANT_UNTIL, 0L).commit();
        reschedule(ctx);
    }

    static void extendSession(Context ctx, int minutes) {
        long end = sessionEnd(ctx);
        if (end <= 0) return;
        prefs(ctx).edit().putLong(SESSION_END, Math.max(end, System.currentTimeMillis()) + minutes * 60_000L).commit();
        reschedule(ctx);
    }

    static void stopSession(Context ctx) {
        prefs(ctx).edit().putLong(SESSION_END, 0L).commit();
        reschedule(ctx);
    }

    static void setDailyLimit(Context ctx, int minutes) {
        prefs(ctx).edit().putInt(DAILY_LIMIT, Math.max(0, minutes)).commit();
        reschedule(ctx);
    }

    static void setBedtime(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(BEDTIME, on).putLong(BED_SNOOZE, 0L).commit();
        reschedule(ctx);
    }

    static void setBedStart(Context ctx, int minuteOfDay) {
        prefs(ctx).edit().putInt(BED_START, Math.floorMod(minuteOfDay, 1440)).commit();
        reschedule(ctx);
    }

    static void setBedEnd(Context ctx, int minuteOfDay) {
        prefs(ctx).edit().putInt(BED_END, Math.floorMod(minuteOfDay, 1440)).commit();
        reschedule(ctx);
    }

    static void setWarnMinutes(Context ctx, int minutes) {
        prefs(ctx).edit().putInt(WARN_MINUTES, minutes).commit();
        reschedule(ctx);
    }

    static void setEndAction(Context ctx, String action) {
        prefs(ctx).edit().putString(END_ACTION, END_POWER_OFF.equals(action) ? END_POWER_OFF : END_SLEEP).commit();
    }

    static void setPinProtected(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(PIN, on).commit();
    }

    /** Whether anything at all is set to turn the TV off. */
    static boolean anyActive(Context ctx) {
        return sessionEnd(ctx) > System.currentTimeMillis() || dailyLimit(ctx) > 0 || bedtimeOn(ctx);
    }

    // ---------------------------------------------------------------- the plan

    /** When the TV turns off, and why. */
    static final class Plan {
        final long deadline;
        final int reason;

        Plan(long deadline, int reason) {
            this.deadline = deadline;
            this.reason = reason;
        }

        boolean active() {
            return reason != REASON_NONE;
        }
    }

    /**
     * The earliest of the three limits. Pure, so it can be tested without a clock.
     *
     * @param usedToday screen time counted today so far, including the running sitting
     * @param bedSnooze until when bedtime has been put off, or 0
     */
    static Plan plan(long now, long sessionEnd, int dailyLimitMinutes, long usedToday, long extraToday,
                     boolean bedtime, int bedStart, int bedEnd, long bedSnooze, Calendar clock) {
        return plan(now, sessionEnd, dailyLimitMinutes, usedToday, extraToday, bedtime, bedStart, bedEnd,
                bedSnooze, 0L, clock);
    }

    /** @param grantUntil no limit ends before this; 0 for none */
    static Plan plan(long now, long sessionEnd, int dailyLimitMinutes, long usedToday, long extraToday,
                     boolean bedtime, int bedStart, int bedEnd, long bedSnooze, long grantUntil, Calendar clock) {
        Plan plan = earliest(now, sessionEnd, dailyLimitMinutes, usedToday, extraToday, bedtime, bedStart, bedEnd,
                bedSnooze, clock);
        if (plan.active() && grantUntil > plan.deadline) return new Plan(grantUntil, plan.reason);
        return plan;
    }

    private static Plan earliest(long now, long sessionEnd, int dailyLimitMinutes, long usedToday, long extraToday,
                                 boolean bedtime, int bedStart, int bedEnd, long bedSnooze, Calendar clock) {
        long best = Long.MAX_VALUE;
        int reason = REASON_NONE;
        if (sessionEnd > 0) {
            best = sessionEnd;
            reason = REASON_SESSION;
        }
        if (dailyLimitMinutes > 0) {
            long left = dailyLimitMinutes * 60_000L + extraToday - usedToday;
            long at = now + Math.max(0L, left);
            if (at < best) {
                best = at;
                reason = REASON_DAILY;
            }
        }
        if (bedtime && bedStart != bedEnd) {
            long at = inWindow(minuteOfDay(now, clock), bedStart, bedEnd) ? now : nextClock(now, bedStart, clock);
            if (bedSnooze > at) at = bedSnooze;
            if (at < best) {
                best = at;
                reason = REASON_BEDTIME;
            }
        }
        return new Plan(best, reason);
    }

    static boolean inWindow(int minute, int start, int end) {
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    private static int minuteOfDay(long now, Calendar clock) {
        Calendar c = (Calendar) clock.clone();
        c.setTimeInMillis(now);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** The next time the clock shows {@code minuteOfDay}, today or tomorrow. */
    static long nextClock(long now, int minuteOfDay, Calendar clock) {
        Calendar c = (Calendar) clock.clone();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        c.set(Calendar.MINUTE, minuteOfDay % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    static Plan plan(Context ctx, long now) {
        SharedPreferences p = prefs(ctx);
        long sessionEnd = p.getLong(SESSION_END, 0L);
        if (sessionEnd > 0 && sessionEnd < now - 120_000L) sessionEnd = 0;  // a stale one from before a restart
        String today = day(now);
        long extra = today.equals(p.getString(USED_DAY, "")) ? p.getLong(EXTRA_MS, 0L) : 0L;
        return plan(now, sessionEnd, p.getInt(DAILY_LIMIT, 0), usedToday(ctx, now), extra,
                p.getBoolean(BEDTIME, false), p.getInt(BED_START, 21 * 60), p.getInt(BED_END, 5 * 60),
                p.getLong(BED_SNOOZE, 0L), p.getLong(GRANT_UNTIL, 0L), Calendar.getInstance());
    }

    /** Which step is due next while time is left, and when: the warning, then "time is up". */
    static long[] nextStage(long now, long deadline, long warnMs) {
        if (deadline == Long.MAX_VALUE) return null;
        if (warnMs > 0 && deadline - warnMs > now + 1000) return new long[]{STAGE_WARN, deadline - warnMs};
        return new long[]{STAGE_TIME_UP, Math.max(deadline, now + 1000)};
    }

    /** After "time is up" showed at {@code shownAt}: standby when nobody answered, only if that was chosen. */
    static long[] afterTimeUp(long now, long shownAt, long autoOffMs) {
        if (shownAt <= 0) return new long[]{STAGE_TIME_UP, now + 1000};
        if (autoOffMs <= 0) return null;
        return new long[]{STAGE_AUTO_OFF, Math.max(now + 1000, shownAt + autoOffMs)};
    }

    static void markTimeUp(Context ctx, long now) {
        if (prefs(ctx).getLong(TIME_UP_AT, 0L) == 0L) prefs(ctx).edit().putLong(TIME_UP_AT, now).commit();
    }

    /** When "time is up" first showed, or 0. */
    static long timeUpAt(Context ctx) {
        return prefs(ctx).getLong(TIME_UP_AT, 0L);
    }

    /** Time is up and nobody has given more: the "time is up" screen belongs in front. */
    static boolean timeIsUp(Context ctx, long now) {
        Plan plan = plan(ctx, now);
        return plan.active() && plan.deadline <= now + 1000;
    }

    // ---------------------------------------------------------------- screen time

    static String day(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        return String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static long midnight(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Screen time today: what was counted, plus the sitting that is on now. */
    static long usedToday(Context ctx, long now) {
        SharedPreferences p = prefs(ctx);
        long used = day(now).equals(p.getString(USED_DAY, "")) ? p.getLong(USED_MS, 0L) : 0L;
        long since = p.getLong(ON_SINCE, 0L);
        if (since > 0 && since < now) used += now - Math.max(since, midnight(now));
        return used;
    }

    static void onScreenOn(Context ctx) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(ctx);
        if (p.getLong(ON_SINCE, 0L) == 0L) p.edit().putLong(ON_SINCE, now).commit();
        reschedule(ctx);
    }

    /** The TV went to standby: count the sitting, and a timer for it ends with it. */
    static void onScreenOff(Context ctx) {
        NavigationState.startAtHome = true;  // waking up, Home starts on Beranda
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(ctx);
        long used = usedToday(ctx, now);
        SharedPreferences.Editor e = p.edit().putLong(ON_SINCE, 0L).putLong(USED_MS, used).putLong(SESSION_END, 0L)
                .putLong(TIME_UP_AT, 0L).putLong(GRANT_UNTIL, 0L);
        String today = day(now);
        if (!today.equals(p.getString(USED_DAY, ""))) e.putString(USED_DAY, today).putLong(EXTRA_MS, 0L);
        e.commit();
        cancel(ctx);
    }

    /** The launcher's process started: if the screen is on, the sitting is already running. */
    static void onProcessStart(Context ctx) {
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        if (pm == null || pm.isInteractive()) onScreenOn(ctx);
    }

    private static boolean listening;

    /** Screen on and off are only told to running apps; the launcher and its Home service run all day. */
    static synchronized void listen(Context ctx) {
        if (listening) return;
        Context app = ctx.getApplicationContext();
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        BroadcastReceiver screen = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                    onScreenOff(c);
                    Family.screenOff(c);
                } else {
                    onScreenOn(c);
                    // Home starts over at Beranda, not wherever Android puts the cursor back.
                    MainActivity.screenCameOn();
                    // The same moment a family birthday card is due: the TV was just turned on.
                    Family.screenOn(c);
                }
            }
        };
        try {
            app.registerReceiver(screen, filter);
            listening = true;
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "screen events unavailable: " + unavailable.getMessage());
        }
        onProcessStart(app);
    }

    // ---------------------------------------------------------------- more time

    /**
     * Watching goes on for {@code minutes} from now (or from the end, before it), whichever limit stopped it:
     * one grant covers the sitting's timer, the daily limit and bedtime alike.
     */
    static void extend(Context ctx, int minutes) {
        long now = System.currentTimeMillis();
        Plan plan = plan(ctx, now);
        long from = plan.active() ? Math.max(plan.deadline, now) : now;
        SharedPreferences.Editor e = prefs(ctx).edit().putLong(TIME_UP_AT, 0L).putLong(GRANT_UNTIL, from + minutes * 60_000L);
        if (sessionEnd(ctx) > 0 && sessionEnd(ctx) <= now) e.putLong(SESSION_END, 0L);
        e.commit();
        reschedule(ctx);
    }

    /**
     * Watching goes on with no limit until the TV next goes to standby; then the limits apply again.
     * "Keep watching without a timer" on the time's-up screen, after the parent PIN.
     */
    static void continueUntilStandby(Context ctx) {
        long now = System.currentTimeMillis();
        prefs(ctx).edit().putLong(GRANT_UNTIL, now + UNTIL_STANDBY_MS).putLong(TIME_UP_AT, 0L)
                .putLong(SESSION_END, 0L).commit();
        reschedule(ctx);
    }

    /** Far enough to mean "until standby": the grant ends with the sitting, never by this time. */
    static final long UNTIL_STANDBY_MS = 3L * 24 * 60 * 60_000L;

    // ---------------------------------------------------------------- alarms

    static void reschedule(Context ctx) {
        cancel(ctx);
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) return;
        long now = System.currentTimeMillis();
        Plan plan = plan(ctx, now);
        if (!plan.active() || plan.deadline - now > UNTIL_STANDBY_MS / 2) return;
        long[] stage = plan.deadline <= now + 1000
                ? afterTimeUp(now, timeUpAt(ctx), autoOffMinutes(ctx) * 60_000L)
                : nextStage(now, plan.deadline, warnMinutes(ctx) * 60_000L);
        if (stage == null) return;
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return;
        try {
            am.setExact(AlarmManager.RTC_WAKEUP, stage[1], pending(ctx, (int) stage[0], PendingIntent.FLAG_UPDATE_CURRENT));
            Log.i(TAG, "next step " + stage[0] + " in " + (stage[1] - now) / 1000 + " s, reason " + plan.reason);
        } catch (SecurityException notAllowed) {
            Log.w(TAG, "exact alarms not allowed: " + notAllowed.getMessage());
        }
    }

    static void cancel(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        PendingIntent old = pending(ctx, 0, PendingIntent.FLAG_NO_CREATE);
        if (am != null && old != null) am.cancel(old);
    }

    private static PendingIntent pending(Context ctx, int stage, int flags) {
        Intent intent = new Intent(ctx, WatchTimerReceiver.class).setAction(ACTION_ALARM).putExtra("stage", stage);
        return PendingIntent.getBroadcast(ctx, 7301, intent, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------------------------------------------------------------- the end

    /** Standby (or power off), by the Home button service, else by the TV's debugging service. */
    static void turnOff(Context ctx) {
        long now = System.currentTimeMillis();
        Plan plan = plan(ctx, now);
        prefs(ctx).edit().putLong(SESSION_END, 0L).putLong(TIME_UP_AT, 0L).putLong(GRANT_UNTIL, 0L).commit();
        Log.i(TAG, "turning the TV off (reason " + plan.reason + ")");
        // Time is up: a TV that cannot be turned off goes to standby, rather than play on.
        if (END_POWER_OFF.equals(endAction(ctx))) TvPower.turnOff(ctx, () -> standby(ctx));
        else standby(ctx);
    }

    private static void standby(Context ctx) {
        if (HomeKeyService.sleepScreen()) return;
        CacheCleaner.run(ctx, CacheCleaner.sleepCommand(), result ->
                Log.i(TAG, "standby through debugging: " + result));
    }

    /** Whether this TV can turn itself off now. */
    static boolean canTurnOff(Context ctx) {
        return DeviceSettingsStatus.isAccessibilityServiceEnabled(ctx, HomeKeyService.class);
    }
}
