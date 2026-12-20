package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * Applies the approved launcher-scoped parent-PIN policy to selected Android Settings pages.
 * This does not provide system-wide parental control outside Dempo Home entry points.
 */
final class SystemSettingsAccess {
    private SystemSettingsAccess() {}

    static boolean requiresParentPin(String action) {
        return Settings.ACTION_SETTINGS.equals(action)
                || Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(action)
                || Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS.equals(action)
                || Settings.ACTION_HOME_SETTINGS.equals(action)
                || Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(action) // has an Open button
                || Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS.equals(action);
    }

    /** Runs {@code action} now, or after the parent PIN when Child Mode is on. */
    static void authorize(Context context, Runnable action) {
        if (!ChildModeManager.isChildModeEnabled(context)) {
            action.run();
            return;
        }
        ChildModeManager.promptPin(context, context.getString(R.string.verify_parent_pin_title),
                context.getString(R.string.android_settings_summary), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        action.run();
                    }

                    @Override public void onCancelled() { }
                });
    }

    /**
     * A page some TVs list but cannot show: Android then answers "No app can handle this action"
     * instead of failing, so ask first. Returns the page to open, or null when there is none.
     */
    static Intent page(Context context, String action) {
        if (context == null || action == null) return null;
        Intent intent = new Intent(action);
        android.content.pm.PackageManager pm = context.getPackageManager();
        java.util.List<android.content.pm.ResolveInfo> found;
        try {
            found = pm.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        } catch (RuntimeException unavailable) {
            return null;
        }
        for (android.content.pm.ResolveInfo info : found) {
            android.content.pm.ActivityInfo activity = info.activityInfo;
            if (activity == null || !activity.exported || !activity.enabled) continue;
            if (activity.applicationInfo != null && !activity.applicationInfo.enabled) continue;
            return intent.setClassName(activity.packageName, activity.name);
        }
        return null;
    }

    static boolean open(Context context, Intent... intents) {
        if (context == null || intents == null || intents.length == 0) return false;
        return openFrom(context, intents, 0, false);
    }

    private static boolean openFrom(Context context, Intent[] intents, int index, boolean authorized) {
        if (index >= intents.length || intents[index] == null) return false;

        Intent intent = intents[index];
        boolean childMode = ChildModeManager.isChildModeEnabled(context);
        if (!authorized && childMode && requiresParentPin(intent.getAction())) {
            ChildModeManager.promptPin(context,
                    context.getString(R.string.verify_parent_pin_title),
                    context.getString(R.string.android_settings_summary),
                    new ChildModeManager.PinCallback() {
                        @Override public void onSuccess() {
                            openFrom(context, intents, index, true);
                        }

                        @Override public void onCancelled() {
                            // Cancellation is intentionally a no-op: do not open the system page.
                        }
                    });
            return true;
        }

        try {
            Intent launch = new Intent(intent);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(launch);
            return true;
        } catch (Exception unavailable) {
            // Preserve one successful PIN authorization while trying firmware fallbacks.
            return openFrom(context, intents, index + 1, authorized);
        }
    }
}
