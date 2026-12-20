package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Turns on one of Dempo Home's services in whichever way this TV allows: by itself through the TV's own
 * debugging service, on Android's page when the TV has one, or by a command typed from a phone.
 * Some TVs list Android's Accessibility page but cannot show it, and Android then only says
 * "No app can handle this action"; this sheet never sends anyone there.
 */
final class ServiceSwitch {
    private ServiceSwitch() { }

    enum Kind { ACCESSIBILITY, NOTIFICATION }

    static boolean isOn(Context context, Kind kind, Class<?> service) {
        return kind == Kind.NOTIFICATION
                ? DeviceSettingsStatus.isNotificationListenerEnabled(context, service)
                : DeviceSettingsStatus.isAccessibilityServiceEnabled(context, service);
    }

    /** The command that turns {@code service} on, as the TV's debugging service runs it. */
    static String command(Context context, Kind kind, Class<?> service) {
        String name = new ComponentName(context, service).flattenToString();
        if (kind == Kind.NOTIFICATION) return CacheCleaner.notificationCommand(name);
        return CacheCleaner.accessibilityCommand(Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), name);
    }

    static String pageAction(Kind kind) {
        return kind == Kind.NOTIFICATION ? Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                : Settings.ACTION_ACCESSIBILITY_SETTINGS;
    }

    /**
     * @param purpose what the service is for, in a sentence
     * @param pageSteps where to find the switch on Android's page
     * @param changed runs once the service has been turned on from here
     */
    static void show(MainActivity activity, Kind kind, Class<?> service, int icon, int title,
                     int purpose, int pageSteps, Runnable changed) {
        if (!SettingsSheet.usable(activity)) return;
        String name = activity.getString(title);
        boolean on = isOn(activity, kind, service);
        Intent page = SystemSettingsAccess.page(activity, pageAction(kind));
        SettingsSheet sheet = new SettingsSheet(activity, icon, name, activity.getString(purpose));

        if (on) {
            sheet.row("service.on", R.drawable.ic_check, activity.getString(R.string.home_service_on_title),
                    activity.getString(page != null ? R.string.service_on_summary : R.string.service_on_no_page),
                    null, () -> {
                        if (page != null) SystemSettingsAccess.open(activity, page);
                        else sheet.dialog.cancel();
                    });
            sheet.show(SettingsSheet.LIST_WIDTH_DP);
            return;
        }

        String command = command(activity, kind, service);
        sheet.row("service.auto", R.drawable.ic_settings, activity.getString(R.string.service_auto_title),
                activity.getString(R.string.service_auto_summary), null,
                () -> turnOn(activity, sheet, command, kind, service, name, changed));
        if (page != null) {
            int steps = pageSteps;
            if (kind == Kind.ACCESSIBILITY && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                steps = R.string.service_page_restricted;
            }
            sheet.row("service.page", R.drawable.ic_tv_display, activity.getString(R.string.service_page_title),
                    activity.getString(steps), null, () -> SystemSettingsAccess.open(activity, page));
        }
        sheet.section(activity.getString(R.string.service_manual_section));
        sheet.note(activity.getString(R.string.service_manual_steps));
        TextView typed = sheet.note("adb shell " + CacheCleaner.typed(command));
        typed.setTypeface(Typeface.MONOSPACE);
        typed.setTextColor(TvUiTokens.TEXT_PRIMARY);
        typed.setTextIsSelectable(false);
        sheet.dialog.setOnShowListener(d -> sheet.dialog.getWindow().getDecorView().getViewTreeObserver()
                .addOnWindowFocusChangeListener(hasFocus -> {
                    // Back from Android's page: say at once whether the service is on now.
                    if (!hasFocus || !sheet.dialog.isShowing() || !isOn(activity, kind, service)) return;
                    sheet.dialog.dismiss();
                    done(activity, name, changed);
                }));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void turnOn(MainActivity activity, SettingsSheet sheet, String command, Kind kind,
                               Class<?> service, String name, Runnable changed) {
        if (command == null) {
            TvFeedback.show(activity, R.string.service_unreachable, Toast.LENGTH_LONG);
            return;
        }
        SystemSettingsAccess.authorize(activity, () -> {
            TvFeedback.show(activity, R.string.service_waiting, Toast.LENGTH_LONG);
            CacheCleaner.run(activity, command, result -> {
                if (!SettingsSheet.usable(activity)) return;
                if (result == CacheCleaner.HomeResult.DONE || isOn(activity, kind, service)) {
                    if (sheet.dialog.isShowing()) sheet.dialog.dismiss();
                    done(activity, name, changed);
                } else {
                    TvFeedback.show(activity, result == CacheCleaner.HomeResult.NOT_ALLOWED
                            ? R.string.service_refused : R.string.service_unreachable, Toast.LENGTH_LONG);
                }
            });
        });
    }

    private static void done(MainActivity activity, String name, Runnable changed) {
        TvFeedback.show(activity, activity.getString(R.string.service_done, name), Toast.LENGTH_LONG);
        if (changed != null) changed.run();
    }
}
