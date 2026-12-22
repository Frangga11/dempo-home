package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The TV's own Settings page for one thing, on whatever TV this is: the page Android names, the pages Android TV
 * and Google TV ship (AOSP TvSettings), then a page of the TV's own Settings app whose name says what it is, and
 * only last the general pages. Each is checked to exist and to be open to other apps before it is offered, so
 * a press never ends on "No app can handle this action" or on the top of Settings when the page is there.
 */
final class SettingsPages {
    private SettingsPages() { }

    static final String TV_SETTINGS = "com.android.tv.settings";
    /** Android TV's screen saver page (AOSP TvSettings, exported). */
    static final ComponentName DAYDREAM =
            new ComponentName(TV_SETTINGS, TV_SETTINGS + ".device.display.daydream.DaydreamActivity");
    /** Google TV's screen saver ("Ambient mode") page. */
    static final String AMBIENT = "com.google.android.tv.settings.ambient";
    /** Android TV 12+ and Google TV: Power & energy's energy modes, next to when the display turns off. */
    static final String ENERGY_MODES = "com.google.android.tv.settings.energymodes";

    private static final String[] SCREENSAVER_WORDS = {"daydream", "screensaver", "screen_saver", "dream", "ambient"};
    private static final String[] SCREEN_OFF_WORDS = {"screenoff", "displayoff", "turnoffdisplay", "screentimeout",
            "timeout", "autooff", "energy", "powerandenergy", "power", "sleep"};

    /** Where the screen saver is chosen and started. */
    static Intent[] screensaver(Context context) {
        List<Intent> pages = new ArrayList<>();
        boolean google = isGoogleTv(context);
        if (google) add(context, pages, new Intent(AMBIENT));
        add(context, pages, new Intent(Settings.ACTION_DREAM_SETTINGS));
        add(context, pages, new Intent().setComponent(DAYDREAM));
        if (!google) add(context, pages, new Intent(AMBIENT));
        addFound(context, pages, SCREENSAVER_WORDS);
        add(context, pages, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        pages.add(new Intent(Settings.ACTION_SETTINGS));
        return pages.toArray(new Intent[0]);
    }

    /** Where the time before the screen turns off (or the TV sleeps) is set. */
    static Intent[] screenOff(Context context) {
        List<Intent> pages = new ArrayList<>();
        add(context, pages, new Intent(ENERGY_MODES));
        addFound(context, pages, SCREEN_OFF_WORDS);
        // Android TV 11 and earlier keep "Put device to sleep" on the screen saver page.
        add(context, pages, new Intent().setComponent(DAYDREAM));
        add(context, pages, new Intent(Settings.ACTION_DREAM_SETTINGS));
        add(context, pages, new Intent(Settings.ACTION_DISPLAY_SETTINGS));
        pages.add(new Intent(Settings.ACTION_SETTINGS));
        return pages.toArray(new Intent[0]);
    }

    static boolean isGoogleTv(Context context) {
        PackageManager pm = context.getPackageManager();
        try {
            return pm.hasSystemFeature("com.google.android.feature.GOOGLE_EXPERIENCE")
                    && pm.getPackageInfo("com.google.android.apps.tv.launcherx", 0) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Adds the page when an exported, enabled activity answers it, pinned to that activity. */
    private static void add(Context context, List<Intent> pages, Intent intent) {
        PackageManager pm = context.getPackageManager();
        List<ResolveInfo> found;
        try {
            found = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (found.isEmpty() && intent.getComponent() != null) {
                ActivityInfo info = pm.getActivityInfo(intent.getComponent(), 0);
                ResolveInfo r = new ResolveInfo();
                r.activityInfo = info;
                found = java.util.Collections.singletonList(r);
            }
        } catch (Exception unavailable) {
            return;
        }
        for (ResolveInfo info : found) {
            ActivityInfo a = info.activityInfo;
            if (!usable(a)) continue;
            Intent pinned = new Intent(intent).setClassName(a.packageName, a.name);
            if (!contains(pages, pinned)) pages.add(pinned);
            return;
        }
    }

    /** Pages of the TV's Settings apps whose class name says what they are, best word first. */
    private static void addFound(Context context, List<Intent> pages, String[] words) {
        PackageManager pm = context.getPackageManager();
        for (String word : words) {
            for (String pkg : settingsPackages(context)) {
                PackageInfo info;
                try {
                    info = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES);
                } catch (Exception e) {
                    continue;
                }
                if (info.activities == null) continue;
                for (ActivityInfo a : info.activities) {
                    if (!usable(a)) continue;
                    String simple = a.name.substring(a.name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                    if (!simple.contains(word) || simple.contains("confirm") || simple.contains("dialog")
                            || simple.contains("voice") || simple.contains("service")) continue;
                    Intent page = new Intent().setClassName(a.packageName, a.name);
                    if (!contains(pages, page)) pages.add(page);
                }
            }
        }
    }

    /** The TV's Settings apps: the one that answers Settings, and Android TV's own. */
    static Set<String> settingsPackages(Context context) {
        Set<String> pkgs = new LinkedHashSet<>();
        try {
            for (ResolveInfo r : context.getPackageManager().queryIntentActivities(
                    new Intent(Settings.ACTION_SETTINGS), PackageManager.MATCH_DEFAULT_ONLY)) {
                if (r.activityInfo != null) pkgs.add(r.activityInfo.packageName);
            }
        } catch (Exception ignored) {
            // The known package alone.
        }
        pkgs.add(TV_SETTINGS);
        return pkgs;
    }

    private static boolean usable(ActivityInfo a) {
        if (a == null || !a.exported || !a.enabled) return false;
        if (a.applicationInfo != null && !a.applicationInfo.enabled) return false;
        return a.permission == null || a.permission.isEmpty();
    }

    private static boolean contains(List<Intent> pages, Intent page) {
        ComponentName c = page.getComponent();
        for (Intent p : pages) {
            if (c != null && c.equals(p.getComponent())) return true;
        }
        return false;
    }
}
