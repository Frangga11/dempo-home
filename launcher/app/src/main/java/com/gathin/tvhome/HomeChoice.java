package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Which launcher the person wants, and what the Home button does.
 *
 * <p>Android keeps the main launcher; only the person or the TV's debugging service may change it.
 * Some TVs open their own launcher whatever Android says. For those the Home button service opens the
 * chosen one, so the choice is remembered here as well.
 */
final class HomeChoice {
    static final String NOTHING = "nothing";
    static final String RECENT_APPS = "recent";
    static final String LAUNCHER_SETTINGS = "launcher_settings";
    static final String ANDROID_SETTINGS = "android_settings";
    static final String SLEEP = "sleep";
    /** In the order the choice lists them: "Nothing" first, as it is what a new TV starts with for a double press. */
    static final String[] ACTIONS = {NOTHING, LAUNCHER_SETTINGS, RECENT_APPS, ANDROID_SETTINGS, SLEEP};

    private static final String KEY_LAUNCHER = "launcher";
    private static final String KEY_DOUBLE = "double_press";
    private static final String KEY_HOLD = "hold";
    private static final String KEY_REPLACE = "replace_stock";

    private HomeChoice() { }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("home_button", Context.MODE_PRIVATE);
    }

    /** The launcher the Home button service opens: this one until another installed one is chosen. */
    static String launcher(Context context) {
        String chosen = prefs(context).getString(KEY_LAUNCHER, context.getPackageName());
        for (ResolveInfo home : DeviceSettingsStatus.getHomeActivities(context)) {
            if (home.activityInfo.packageName.equals(chosen)) return chosen;
        }
        return context.getPackageName();
    }

    static void setLauncher(Context context, String packageName) {
        prefs(context).edit().putString(KEY_LAUNCHER, packageName).apply();
    }

    static String doublePress(Context context) {
        // Nothing until the person picks something: a second press that opens recent apps, Android's settings or
        // sleep surprises someone who only pressed Home twice to be sure.
        return prefs(context).getString(KEY_DOUBLE, NOTHING);
    }

    static void setDoublePress(Context context, String action) {
        prefs(context).edit().putString(KEY_DOUBLE, action).apply();
    }

    static String hold(Context context) {
        return prefs(context).getString(KEY_HOLD, LAUNCHER_SETTINGS);
    }

    static void setHold(Context context, String action) {
        prefs(context).edit().putString(KEY_HOLD, action).apply();
    }

    /** Whether the TV's own launcher is replaced when it comes up by itself, such as after the TV wakes. */
    static boolean replacesStock(Context context) {
        return prefs(context).getBoolean(KEY_REPLACE, true);
    }

    static void setReplacesStock(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_REPLACE, on).apply();
    }

    static String systemPackage(Context context) {
        ResolveInfo home = DeviceSettingsStatus.getResolvedHome(context);
        return home == null || home.activityInfo == null ? null : home.activityInfo.packageName;
    }

    static String systemLabel(Context context) {
        String label = DeviceSettingsStatus.getDisplayLabel(context.getPackageManager(),
                DeviceSettingsStatus.getResolvedHome(context));
        return label == null || label.isEmpty() || "android".equals(systemPackage(context))
                ? context.getString(R.string.home_status_unknown) : label;
    }

    /** The launcher that really answers the Home button. */
    static String effectivePackage(Context context) {
        return DeviceSettingsStatus.isAccessibilityServiceEnabled(context, HomeKeyService.class)
                ? launcher(context) : systemPackage(context);
    }

    static String labelOf(Context context, String packageName) {
        for (ResolveInfo home : DeviceSettingsStatus.getHomeActivities(context)) {
            if (home.activityInfo.packageName.equals(packageName)) {
                return DeviceSettingsStatus.getDisplayLabel(context.getPackageManager(), home);
            }
        }
        return systemLabel(context);
    }

    static Intent openLauncher(Context context) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setPackage(launcher(context))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    /** True when {@code front} is the launcher Android insists on and it is not the chosen one. */
    static boolean isUnwanted(String front, String system, String chosen) {
        return front != null && front.equals(system) && !front.equals(chosen);
    }

    static List<ComponentName> components(List<ResolveInfo> homes) {
        List<ComponentName> result = new ArrayList<>();
        for (ResolveInfo home : homes) {
            result.add(new ComponentName(home.activityInfo.packageName, home.activityInfo.name));
        }
        return result;
    }
}
