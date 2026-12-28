package com.gathin.tvhome;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Standby, off and restart on whatever TV this is. Android's own way, through the Home button service, comes first;
 * where a TV has no such way (Android 8 has no sleep action, some TVs never show a power menu, others switch the
 * service off at every start) the TV's own debugging service does it, if the person has turned that on.
 */
final class TvPower {
    private static final String TAG = "TvPower";
    /** A TV that obeys is gone long before this; one still here did not restart. */
    static final long RESTART_WAIT_MS = 10_000;

    private TvPower() { }

    /** Whether there is any way to ask this TV for power at all. */
    static boolean available(Context c) {
        return serviceOn(c) || SetupActivity.debuggingOn(c);
    }

    /** Only the service can open the TV's power menu. */
    static boolean serviceOn(Context c) {
        return DeviceSettingsStatus.isAccessibilityServiceEnabled(c, HomeKeyService.class);
    }

    static void sleep(Context c) {
        if (HomeKeyService.sleepScreen()) return;
        if (!SetupActivity.debuggingOn(c)) {
            say(c, R.string.power_menu_failed);
            return;
        }
        Log.i(TAG, "standby through debugging");
        CacheCleaner.run(c, CacheCleaner.sleepCommand(), result -> {
            if (result != CacheCleaner.HomeResult.DONE) say(c, failure(result));
        });
    }

    /**
     * Off, and never standby in its place: that is its own button. Pressed in the TV's power menu where the maker put
     * an Off there. Many TV sticks have only a restart in it, and then the TV's debugging service shuts it down.
     */
    static void turnOff(Context c) {
        turnOff(c, null);
    }

    /** As {@link #turnOff(Context)}; {@code otherwise} runs, instead of a message, on a TV that cannot be turned off. */
    static void turnOff(Context c, Runnable otherwise) {
        offOtherwise = otherwise;
        if (!HomeKeyService.turnOffTv(c)) offWithoutMenu(c, c.getString(R.string.power_menu_failed));
    }

    private static Runnable offOtherwise;

    /** The TV's power menu came up without an Off; {@code rows} is what it has. */
    static void noOffInMenu(Context c, String rows) {
        Log.i(TAG, "no Off in the TV's power menu, only: " + rows);
        offWithoutMenu(c, LocaleContext.wrap(c).getString(R.string.power_off_not_offered, rows));
    }

    private static void offWithoutMenu(Context c, String whyNot) {
        if (!SetupActivity.debuggingOn(c)) {
            offFailed(c, whyNot);
            return;
        }
        Log.i(TAG, "off through debugging");
        say(c, R.string.power_off_starting);
        CacheCleaner.run(c, CacheCleaner.offCommand(), result -> {
            Runnable failed = () -> offFailed(c, LocaleContext.wrap(c).getString(failure(result)));
            if (result == CacheCleaner.HomeResult.NOT_ALLOWED) failed.run();
            // As with a restart: a TV going down cuts the connection. One still here later did not.
            else new Handler(Looper.getMainLooper()).postDelayed(failed, RESTART_WAIT_MS);
        });
    }

    private static void offFailed(Context c, String why) {
        Runnable otherwise = offOtherwise;
        offOtherwise = null;
        if (otherwise != null) otherwise.run();
        else TvFeedback.show(LocaleContext.wrap(c), why, Toast.LENGTH_LONG);
    }

    static void restart(Context c) {
        if (HomeKeyService.restartTv(c)) say(c, R.string.restart_tv_requested);
        else if (SetupActivity.debuggingOn(c)) restartThroughDebugging(c);
        else say(c, R.string.restart_tv_failed);
    }

    /** The TV was asked for its power menu and showed none. */
    static void menuNeverCame(Context c, boolean restart) {
        Log.w(TAG, "the TV showed no power menu");
        if (!restart) offWithoutMenu(c, LocaleContext.wrap(c).getString(R.string.power_menu_absent));
        else if (SetupActivity.debuggingOn(c)) restartThroughDebugging(c);
        else say(c, R.string.power_menu_absent);
    }

    private static void restartThroughDebugging(Context c) {
        Log.i(TAG, "restart through debugging");
        say(c, R.string.restart_tv_starting);
        CacheCleaner.run(c, CacheCleaner.restartCommand(), result -> {
            if (result == CacheCleaner.HomeResult.NOT_ALLOWED) {
                say(c, failure(result));
                return;
            }
            // A TV going down cuts the connection, which looks the same as never reaching it. Still running later
            // tells the two apart.
            new Handler(Looper.getMainLooper()).postDelayed(() -> say(c, failure(result)), RESTART_WAIT_MS);
        });
    }

    private static int failure(CacheCleaner.HomeResult result) {
        return result == CacheCleaner.HomeResult.NOT_ALLOWED ? R.string.service_refused
                : result == CacheCleaner.HomeResult.UNREACHABLE ? R.string.screen_times_unreachable
                : R.string.power_menu_not_obeyed;
    }

    private static void say(Context c, int text) {
        TvFeedback.show(LocaleContext.wrap(c), text, Toast.LENGTH_LONG);
    }
}
