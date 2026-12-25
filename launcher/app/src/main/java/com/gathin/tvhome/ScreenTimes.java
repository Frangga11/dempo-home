package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the TV does when nobody touches it, after Dempo Home's own standby screen: when Android's screensaver
 * starts and when the TV sleeps. Both are counted by Android from the last key press.
 *
 * <p>Android keeps these settings from apps, so they are written through the TV's own debugging service, only when
 * a person asks for it, and what the TV had before is kept so it can be put back.
 *
 * <p>How Android reads them (PowerManagerService, 8 to 14): after {@code screen_off_timeout} it starts the
 * screensaver when both switches are on, and otherwise puts the TV to sleep there and then; after
 * {@code sleep_timeout} the TV sleeps in any case. A screensaver that is disabled or gone leaves it nothing to show.
 */
final class ScreenTimes {
    private ScreenTimes() { }

    static final int STANDBY_MINUTES = (int) (StandbyCoordinator.IDLE_TIMEOUT_MS / 60_000L);
    static final int SCREENSAVER_MINUTES = 30;
    static final int SLEEP_MINUTES = 60;
    /** "Never", for the time the TV sleeps. */
    static final int NEVER = 0;
    static final int UNREADABLE = -1;

    /** Table and name, as {@code settings put} takes them. */
    static final String ENABLED = "secure screensaver_enabled";
    static final String ON_SLEEP = "secure screensaver_activate_on_sleep";
    static final String COMPONENT = "secure screensaver_components";
    static final String START = "system screen_off_timeout";
    static final String SLEEP = "secure sleep_timeout";
    private static final String[] ALL = {ENABLED, ON_SLEEP, COMPONENT, START, SLEEP};
    private static final String DEFAULT_COMPONENT = "secure screensaver_default_component";

    private static final String DREAM = "android.service.dreams.DreamService";
    private static final String BIND_DREAM = "android.permission.BIND_DREAM_SERVICE";
    private static final String OLD = "old ";
    private static final String KEPT = "kept";
    private static final String TOUCHED = "touched";

    enum Result { DONE, REFUSED, UNREACHABLE, IGNORED }

    interface Callback {
        void onResult(Result result);
    }

    private static boolean busy;

    // ---- What the TV does now ----------------------------------------------------------------------------

    /** A setting's text, null when it was never set. Throws where the TV will not say. */
    private static String get(Context c, String key) {
        String name = key.substring(key.indexOf(' ') + 1);
        return key.startsWith("system ") ? Settings.System.getString(c.getContentResolver(), name)
                : Settings.Secure.getString(c.getContentResolver(), name);
    }

    private static Long number(Context c, String key) {
        try {
            String value = get(c, key);
            return value == null ? null : Long.valueOf(value.trim());
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** Whether Android shows a screensaver at all, which takes both of its switches; null where it will not say. */
    static Boolean screensaverState(Context c) {
        try {
            return "1".equals(get(c, ENABLED)) && "1".equals(get(c, ON_SLEEP));
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    static boolean screensaverOn(Context c) {
        return Boolean.TRUE.equals(screensaverState(c));
    }

    /** Minutes without a key press before the screensaver, {@link #NEVER} or {@link #UNREADABLE}. */
    static int screensaverMinutes(Context c) {
        Long millis = number(c, START);
        return millis == null ? UNREADABLE : minutes(millis);
    }

    /** Minutes without a key press before the TV sleeps, {@link #NEVER} or {@link #UNREADABLE}. */
    static int sleepMinutes(Context c) {
        int sleep;
        try {
            String value = get(c, SLEEP);
            // Android's own default, when it was never set, is not to sleep.
            sleep = value == null ? NEVER : minutes(Long.parseLong(value.trim()));
        } catch (RuntimeException unreadable) {
            return UNREADABLE;
        }
        if (screensaverOn(c)) return sleep;
        // With no screensaver to show, the TV sleeps when the screensaver would have started.
        int start = screensaverMinutes(c);
        if (start == UNREADABLE || start == NEVER) return sleep;
        return sleep == NEVER ? start : Math.min(start, sleep);
    }

    private static int minutes(long millis) {
        if (millis <= 0 || millis >= Integer.MAX_VALUE) return NEVER;
        return (int) Math.max(1, Math.round(millis / 60_000d));
    }

    /** The screensaver Android would show, or null when the one it is set to is disabled or gone. */
    static ComponentName screensaver(Context c) {
        for (String key : new String[] {COMPONENT, DEFAULT_COMPONENT}) {
            String names;
            try {
                names = get(c, key);
            } catch (RuntimeException unreadable) {
                continue;
            }
            if (names == null) continue;
            for (String name : names.split(",")) {
                ComponentName component = ComponentName.unflattenFromString(name.trim());
                if (usable(c, component)) return component;
            }
        }
        return null;
    }

    /** As Android checks it: the service is there, enabled, and only the system can start it. */
    private static boolean usable(Context c, ComponentName component) {
        if (component == null) return false;
        try {
            return usable(c.getPackageManager().getServiceInfo(component, 0));
        } catch (PackageManager.NameNotFoundException | RuntimeException gone) {
            return false;
        }
    }

    private static boolean usable(ServiceInfo s) {
        if (s == null || !s.enabled || s.applicationInfo != null && !s.applicationInfo.enabled) return false;
        return BIND_DREAM.equals(s.permission)
                || s.applicationInfo != null && s.applicationInfo.targetSdkVersion < Build.VERSION_CODES.LOLLIPOP;
    }

    static ComponentName ownClock(Context c) {
        return new ComponentName(c, ClockDream.class);
    }

    /** Every screensaver this TV can show, Dempo Home's own clock first. */
    static List<ComponentName> screensavers(Context c) {
        List<ComponentName> found = new ArrayList<>();
        found.add(ownClock(c));
        try {
            for (ResolveInfo r : c.getPackageManager().queryIntentServices(new Intent(DREAM), 0)) {
                if (!usable(r.serviceInfo)) continue;
                ComponentName component = new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name);
                if (!found.contains(component)) found.add(component);
            }
        } catch (RuntimeException unavailable) {
            // The clock alone.
        }
        return found;
    }

    static String label(Context c, ComponentName component) {
        if (component == null) return c.getString(R.string.android_state_none);
        if (component.equals(ownClock(c))) return c.getString(R.string.screensaver_own_clock);
        try {
            CharSequence label = c.getPackageManager().getServiceInfo(component, 0).loadLabel(c.getPackageManager());
            if (label != null && label.toString().trim().length() > 0) return label.toString().trim();
        } catch (PackageManager.NameNotFoundException | RuntimeException gone) {
            // Its package says what it is.
        }
        return component.getPackageName();
    }

    static boolean isRecommended(Context c) {
        return screensaverOn(c) && screensaver(c) != null && screensaverMinutes(c) == SCREENSAVER_MINUTES
                && sleepMinutes(c) == SLEEP_MINUTES;
    }

    /** The guide offers the recommended times once, and never over a choice made here or put back. */
    static boolean offeredInSetup(Context c) {
        return !prefs(c).getBoolean(TOUCHED, false) && !isRecommended(c);
    }

    // ---- What is written -----------------------------------------------------------------------------------

    static Map<String, String> recommended(Context c) {
        Map<String, String> changes = startingAfter(c, SCREENSAVER_MINUTES);
        changes.put(SLEEP, millis(SLEEP_MINUTES));
        return changes;
    }

    /** The screensaver on, started after {@code minutes}; Dempo Home's clock where the TV has none to show. */
    static Map<String, String> startingAfter(Context c, int minutes) {
        Map<String, String> changes = turnedOn();
        if (screensaver(c) == null) changes.put(COMPONENT, ownClock(c).flattenToString());
        changes.put(START, millis(minutes));
        return changes;
    }

    static Map<String, String> showing(ComponentName component) {
        Map<String, String> changes = turnedOn();
        changes.put(COMPONENT, component.flattenToString());
        return changes;
    }

    /** {@link #NEVER} leaves the TV on. */
    static Map<String, String> sleepingAfter(Context c, int minutes) {
        Map<String, String> changes = new LinkedHashMap<>();
        // Without a screensaver the TV would sleep at the screensaver's time: that one moves along.
        if (!screensaverOn(c)) changes.put(START, minutes == NEVER ? String.valueOf(Integer.MAX_VALUE) : millis(minutes));
        changes.put(SLEEP, minutes == NEVER ? "-1" : millis(minutes));
        return changes;
    }

    private static Map<String, String> turnedOn() {
        Map<String, String> changes = new LinkedHashMap<>();
        changes.put(ENABLED, "1");
        changes.put(ON_SLEEP, "1");
        return changes;
    }

    private static String millis(int minutes) {
        return String.valueOf(minutes * 60_000L);
    }

    // ---- Writing it, and putting it back -------------------------------------------------------------------

    static boolean canRestore(Context c) {
        return prefs(c).getBoolean(KEPT, false);
    }

    /** What the TV had before Dempo Home first changed it; null for what was never set. */
    static Map<String, String> old(Context c) {
        SharedPreferences p = prefs(c);
        Map<String, String> old = new LinkedHashMap<>();
        for (String key : ALL) {
            if (!p.contains(OLD + key)) continue;
            String value = p.getString(OLD + key, "");
            // What a maker left there and no command could write again is cleared, back to Android's default.
            boolean writable = CacheCleaner.settingsCommand(java.util.Collections.singletonMap(key, value)) != null;
            old.put(key, writable ? value : null);
        }
        return old;
    }

    static void restore(Context c, Callback callback) {
        write(c, old(c), result -> {
            if (result == Result.DONE) forget(c);
            callback.onResult(result);
        });
    }

    static void apply(Context c, Map<String, String> changes, Callback callback) {
        boolean first = !busy && !canRestore(c);
        if (first) keep(c);
        write(c, changes, result -> {
            if (result == Result.DONE) prefs(c).edit().putBoolean(TOUCHED, true).apply();
            else if (first && unchanged(c)) forget(c);
            callback.onResult(result);
        });
    }

    /** False while an earlier change still waits for the TV's answer. */
    static boolean ready() {
        return !busy;
    }

    private static void write(Context c, Map<String, String> changes, Callback callback) {
        if (busy) {
            callback.onResult(Result.REFUSED);
            return;
        }
        busy = true;
        CacheCleaner.run(c, CacheCleaner.settingsCommand(changes), answer -> {
            busy = false;
            boolean holds = holds(c, changes);
            if (holds && answer != CacheCleaner.HomeResult.DONE) holds = provable(c, changes);
            if (holds) callback.onResult(Result.DONE);
            else callback.onResult(answer == CacheCleaner.HomeResult.DONE ? Result.IGNORED
                    : answer == CacheCleaner.HomeResult.NOT_ALLOWED ? Result.REFUSED : Result.UNREACHABLE);
        });
    }

    /** Some TVs accept the command and keep their own times: what counts is what the TV says afterwards. */
    private static boolean holds(Context c, Map<String, String> changes) {
        for (Map.Entry<String, String> change : changes.entrySet()) {
            if (change.getValue() == null) continue;
            try {
                if (!change.getValue().equals(get(c, change.getKey()))) return false;
            } catch (RuntimeException unreadable) {
                // This TV does not say; the command's own answer stands.
            }
        }
        return true;
    }

    /** Whether the TV can be asked at all: without the command's word, silence is no proof. */
    private static boolean provable(Context c, Map<String, String> changes) {
        for (Map.Entry<String, String> change : changes.entrySet()) {
            try {
                if (change.getValue() == null && get(c, change.getKey()) != null) return false;
                get(c, change.getKey());
            } catch (RuntimeException unreadable) {
                return false;
            }
        }
        return true;
    }

    private static void keep(Context c) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (String key : ALL) {
            try {
                String value = get(c, key);
                e.putString(OLD + key, value == null ? "" : value);
            } catch (RuntimeException unreadable) {
                e.remove(OLD + key);
            }
        }
        e.putBoolean(KEPT, true).apply();
    }

    private static boolean unchanged(Context c) {
        for (Map.Entry<String, String> was : old(c).entrySet()) {
            try {
                String now = get(c, was.getKey());
                if (!prefs(c).getString(OLD + was.getKey(), "").equals(now == null ? "" : now)) return false;
            } catch (RuntimeException unreadable) {
                return false;
            }
        }
        return true;
    }

    private static void forget(Context c) {
        SharedPreferences.Editor e = prefs(c).edit().remove(KEPT);
        for (String key : ALL) e.remove(OLD + key);
        e.apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("screen_times", Context.MODE_PRIVATE);
    }
}
