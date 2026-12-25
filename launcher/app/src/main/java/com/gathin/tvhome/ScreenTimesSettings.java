package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.Map;

/** Standby › Android: what follows Dempo Home's standby screen, set here instead of on pages some TVs cannot show. */
final class ScreenTimesSettings {
    private ScreenTimesSettings() { }

    static final int[] SCREENSAVER_CHOICES = {5, 10, 20, 30, 45, 60};
    static final int[] SLEEP_CHOICES = {30, 60, 90, 120, 180, 240, ScreenTimes.NEVER};

    static void rows(MainActivity home, float density, Typeface font, LinearLayout page) {
        page.addView(SettingsRows.buildCardRow(home, density, font, "standby.times",
                home.getString(R.string.screen_times_title), order(home),
                () -> home.getString(ScreenTimes.isRecommended(home) ? R.string.screen_times_used
                        : R.string.screen_times_not_used), () -> {
                    if (ScreenTimes.isRecommended(home)) {
                        TvFeedback.show(home, R.string.screen_times_already, Toast.LENGTH_LONG);
                    } else {
                        change(home, ScreenTimes.recommended(home), SettingsPages.screensaver(home));
                    }
                }));
        page.addView(SettingsRows.buildCardRow(home, density, font, "standby.android-screensaver",
                home.getString(R.string.screensaver_settings_title), home.getString(R.string.screensaver_settings_summary),
                () -> ScreenTimes.label(home, ScreenTimes.screensaver(home)), () -> chooseScreensaver(home)));
        page.addView(SettingsRows.buildCardRow(home, density, font, "standby.screensaver-after",
                home.getString(R.string.screensaver_after_title), home.getString(R.string.screen_times_counted),
                () -> Boolean.FALSE.equals(ScreenTimes.screensaverState(home)) ? home.getString(R.string.device_service_disabled)
                        : time(home, ScreenTimes.screensaverMinutes(home)), () -> chooseStart(home)));
        page.addView(SettingsRows.buildCardRow(home, density, font, "standby.screen-off",
                home.getString(R.string.display_timeout_title), home.getString(R.string.screen_times_counted),
                () -> time(home, ScreenTimes.sleepMinutes(home)), () -> chooseSleep(home)));
        if (ScreenTimes.canRestore(home)) {
            page.addView(SettingsRows.buildCardRow(home, density, font, "standby.times-restore",
                    home.getString(R.string.screen_times_restore_title),
                    home.getString(R.string.screen_times_restore_summary), null, () -> restore(home)));
        }
        SettingsRows.addSectionHeader(page, font, home.getString(R.string.android_screensaver_status_title));
        page.addView(status(home, density, font));
    }

    /** The whole order in one line, without the standby screen where it is switched off. */
    static String order(Context c) {
        return standbyOn(c) ? c.getString(R.string.screen_times_order, ScreenTimes.STANDBY_MINUTES,
                ScreenTimes.SCREENSAVER_MINUTES, ScreenTimes.SLEEP_MINUTES)
                : c.getString(R.string.screen_times_order_no_standby, ScreenTimes.SCREENSAVER_MINUTES, ScreenTimes.SLEEP_MINUTES);
    }

    private static boolean standbyOn(Context c) {
        return c.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).getBoolean("standby_enabled", true);
    }

    static String time(Context c, int minutes) {
        if (minutes == ScreenTimes.UNREADABLE) return c.getString(R.string.android_state_unreadable);
        if (minutes == ScreenTimes.NEVER) return c.getString(R.string.screen_times_never);
        return c.getString(R.string.minutes_label, minutes);
    }

    private static LinearLayout status(Context c, float density, Typeface font) {
        java.util.List<String[]> facts = new java.util.ArrayList<>();
        facts.add(new String[] {c.getString(R.string.settings_tab_standby), standbyOn(c)
                ? c.getString(R.string.minutes_label, ScreenTimes.STANDBY_MINUTES) : c.getString(R.string.device_service_disabled)});
        Boolean saver = ScreenTimes.screensaverState(c);
        facts.add(new String[] {c.getString(R.string.android_screensaver_state), c.getString(saver == null
                ? R.string.android_state_unreadable : saver ? R.string.device_service_enabled : R.string.device_service_disabled)});
        facts.add(new String[] {c.getString(R.string.screen_times_debugging), c.getString(SetupActivity.debuggingOn(c)
                ? R.string.device_service_enabled : R.string.screen_times_debugging_off)});
        // A developer option that quietly holds every one of these times back.
        if (staysAwake(c)) facts.add(new String[] {c.getString(R.string.screen_times_awake),
                c.getString(R.string.screen_times_awake_on)});
        return SettingsRows.buildInfoList(c, density, font, "standby.android-status",
                c.getString(R.string.android_screensaver_status_title), facts.toArray(new String[0][]));
    }

    private static boolean staysAwake(Context c) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    // ---- The choices --------------------------------------------------------------------------------------

    private static void chooseScreensaver(MainActivity home) {
        Intent[] pages = SettingsPages.screensaver(home);
        ComponentName now = ScreenTimes.screensaver(home);
        if (!SetupActivity.debuggingOn(home)) {
            needsDebugging(home, now == null ? ScreenTimes.showing(ScreenTimes.ownClock(home))
                    : ScreenTimes.showing(now), pages);
            return;
        }
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_sleep,
                home.getString(R.string.screensaver_settings_title), home.getString(R.string.screensaver_settings_summary));
        for (ComponentName saver : ScreenTimes.screensavers(home)) {
            sheet.choice("standby.screensaver." + saver.flattenToShortString(), 0, ScreenTimes.label(home, saver), null,
                    saver.equals(now), () -> change(home, ScreenTimes.showing(saver), pages));
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void chooseStart(MainActivity home) {
        Intent[] pages = SettingsPages.screensaver(home);
        if (!SetupActivity.debuggingOn(home)) {
            needsDebugging(home, ScreenTimes.startingAfter(home, ScreenTimes.SCREENSAVER_MINUTES), pages);
            return;
        }
        int now = ScreenTimes.screensaverOn(home) ? ScreenTimes.screensaverMinutes(home) : ScreenTimes.UNREADABLE;
        int sleep = ScreenTimes.screensaverOn(home) ? ScreenTimes.sleepMinutes(home) : ScreenTimes.NEVER;
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_timer,
                home.getString(R.string.screensaver_after_title), home.getString(R.string.screen_times_counted));
        for (int minutes : SCREENSAVER_CHOICES) {
            String effect = sleep > 0 && minutes >= sleep ? home.getString(R.string.screen_times_no_screensaver)
                    : standbyOn(home) && minutes <= ScreenTimes.STANDBY_MINUTES
                    ? home.getString(R.string.screen_times_before_standby) : null;
            sheet.choice("standby.start." + minutes, 0, time(home, minutes), effect, minutes == now,
                    () -> change(home, ScreenTimes.startingAfter(home, minutes), pages));
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void chooseSleep(MainActivity home) {
        Intent[] pages = SettingsPages.screenOff(home);
        if (!SetupActivity.debuggingOn(home)) {
            needsDebugging(home, ScreenTimes.sleepingAfter(home, ScreenTimes.SLEEP_MINUTES), pages);
            return;
        }
        int now = ScreenTimes.sleepMinutes(home);
        int start = ScreenTimes.screensaverOn(home) ? ScreenTimes.screensaverMinutes(home) : ScreenTimes.NEVER;
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_power,
                home.getString(R.string.display_timeout_title), home.getString(R.string.screen_times_counted));
        for (int minutes : SLEEP_CHOICES) {
            String effect = minutes != ScreenTimes.NEVER && start > 0 && minutes <= start
                    ? home.getString(R.string.screen_times_no_screensaver) : null;
            sheet.choice("standby.sleep." + minutes, 0, time(home, minutes), effect, minutes == now,
                    () -> change(home, ScreenTimes.sleepingAfter(home, minutes), pages));
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void restore(MainActivity home) {
        Map<String, String> old = ScreenTimes.old(home);
        if (!SetupActivity.debuggingOn(home)) {
            needsDebugging(home, old, SettingsPages.screensaver(home));
            return;
        }
        run(home, old, true, null, SettingsPages.screensaver(home));
    }

    // ---- Doing it -----------------------------------------------------------------------------------------

    private static void change(MainActivity home, Map<String, String> changes, Intent[] pages) {
        if (SetupActivity.debuggingOn(home)) run(home, changes, false, null, pages);
        else needsDebugging(home, changes, pages);
    }

    private static void run(MainActivity home, Map<String, String> changes, boolean restoring, SettingsSheet open,
                            Intent[] pages) {
        SystemSettingsAccess.authorize(home, () -> {
            if (!ScreenTimes.ready()) {
                TvFeedback.show(home, R.string.setup_allow_debugging, Toast.LENGTH_LONG);
                return;
            }
            TvFeedback.show(home, R.string.screen_times_working, Toast.LENGTH_LONG);
            ScreenTimes.Callback done = result -> {
                if (!SettingsSheet.usable(home)) return;
                if (result == ScreenTimes.Result.DONE) {
                    if (open != null && open.dialog.isShowing()) open.dialog.dismiss();
                    TvFeedback.show(home, restoring ? R.string.screen_times_restored : R.string.screen_times_done,
                            Toast.LENGTH_LONG);
                    ModernSettingsDialog.refreshPane("standby.times-restore", "standby.times");
                } else if (result == ScreenTimes.Result.UNREACHABLE) {
                    TvFeedback.show(home, R.string.screen_times_unreachable, Toast.LENGTH_LONG);
                    if (open == null && ModernSettingsDialog.isOpen(home)) needsDebugging(home, changes, pages);
                } else {
                    TvFeedback.show(home, result == ScreenTimes.Result.REFUSED ? R.string.service_refused
                            : R.string.screen_times_ignored, Toast.LENGTH_LONG);
                    ModernSettingsDialog.refreshPane();
                }
            };
            if (restoring) ScreenTimes.restore(home, done);
            else ScreenTimes.apply(home, changes, done);
        });
    }

    /** Debugging is off or out of reach: the guide's two steps to it, the change itself, and the TV's own page. */
    private static void needsDebugging(MainActivity home, Map<String, String> changes, Intent[] pages) {
        if (!SettingsSheet.usable(home)) return;
        boolean restoring = ScreenTimes.canRestore(home) && changes.equals(ScreenTimes.old(home));
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_settings,
                home.getString(R.string.screen_times_needs_title), home.getString(R.string.screen_times_needs_summary));
        sheet.row("standby.times.developer", R.drawable.ic_info, home.getString(R.string.setup_dev_title),
                home.getString(SetupActivity.googleTv(home) ? R.string.setup_dev_steps_google : R.string.setup_dev_steps),
                null, () -> SystemSettingsAccess.authorize(home,
                        () -> open(home, new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))));
        sheet.row("standby.times.debugging", R.drawable.ic_settings, home.getString(R.string.setup_debug_title),
                home.getString(R.string.setup_debug_steps), null, () -> SystemSettingsAccess.authorize(home,
                        () -> open(home, new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))));
        sheet.row("standby.times.apply", R.drawable.ic_check, home.getString(R.string.screen_times_apply_title),
                home.getString(R.string.screen_times_apply_summary), null, () -> run(home, changes, restoring, sheet, pages));
        sheet.section(home.getString(R.string.screen_times_or));
        sheet.row("standby.times.page", R.drawable.ic_tv_display, home.getString(R.string.service_page_title),
                home.getString(R.string.screen_times_page_summary), null, () -> open(home, pages));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void open(MainActivity home, Intent... pages) {
        if (!SystemSettingsAccess.open(home, pages)) {
            TvFeedback.show(home, R.string.android_settings_unavailable, Toast.LENGTH_LONG);
        }
    }
}
