package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Slows down guessing of the four-digit parent PIN. After five wrong entries each further try waits,
 * 30 seconds at first and twice as long every time, up to ten minutes. It is kept across restarts of
 * the app, and it always ends: a parent who mistyped is never shut out.
 */
final class PinAttemptLimiter {
    static final int FREE_ATTEMPTS = 5;
    static final long FIRST_WAIT_MS = 30_000L;
    static final long LONGEST_WAIT_MS = 10 * 60_000L;
    private static final String PREFS = "pin_attempts", FAILURES = "failures", WAIT_UNTIL = "wait_until";

    private PinAttemptLimiter() { }

    /** How long to wait after this many wrong entries in a row. */
    static long waitAfter(int failures) {
        if (failures < FREE_ATTEMPTS) return 0L;
        int doublings = Math.min(10, failures - FREE_ATTEMPTS);
        return Math.min(LONGEST_WAIT_MS, FIRST_WAIT_MS << doublings);
    }

    static synchronized long remainingMs(Context context, long now) {
        SharedPreferences prefs = prefs(context);
        long left = prefs.getLong(WAIT_UNTIL, 0L) - now;
        // A clock set back must not stretch the wait beyond what was asked for.
        return Math.max(0L, Math.min(left, waitAfter(prefs.getInt(FAILURES, 0))));
    }

    static synchronized void recordFailure(Context context, long now) {
        SharedPreferences prefs = prefs(context);
        int failures = Math.min(1_000, prefs.getInt(FAILURES, 0) + 1);
        prefs.edit().putInt(FAILURES, failures).putLong(WAIT_UNTIL, now + waitAfter(failures)).commit();
    }

    static synchronized void reset(Context context) {
        prefs(context).edit().clear().commit();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
