package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Settings → Home screen → Apps: the order of the apps on Home, which of them Home leaves out, and removing
 * an app from the TV. Changing these needs the parent PIN while Child Mode is on.
 */
final class HomeAppsSettings {
    private HomeAppsSettings() { }

    /** An installed app that can be opened, once per package. */
    static final class App {
        final String pkg;
        final String label;
        final Drawable icon;
        final boolean removable;

        App(String pkg, String label, Drawable icon, boolean removable) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
            this.removable = removable;
        }
    }

    /** Every app with a TV or phone entry point, by name; Dempo Home itself is not one of them. */
    static List<App> installed(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Map<String, App> apps = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            List<ResolveInfo> found = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(category), 0);
            if (found == null) continue;
            for (ResolveInfo info : found) {
                if (info.activityInfo == null) continue;
                String pkg = info.activityInfo.packageName;
                if (pkg.equals(ctx.getPackageName()) || apps.containsKey(pkg)) continue;
                ApplicationInfo app = info.activityInfo.applicationInfo;
                boolean system = app != null && (app.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                CharSequence label = info.loadLabel(pm);
                Drawable icon = info.loadIcon(pm);
                apps.put(pkg, new App(pkg, Cards.cleanLabel(label == null ? pkg : label.toString(), pkg),
                        icon != null ? icon : pm.getDefaultActivityIcon(), !system));
            }
        }
        List<App> sorted = new ArrayList<>(apps.values());
        Collections.sort(sorted, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return sorted;
    }

    static int removableCount(Context ctx) {
        int count = 0;
        for (App app : installed(ctx)) if (app.removable) count++;
        return count;
    }

    // ------------------------------------------------------------------ order

    /**
     * The apps in Home's order. OK picks one up; Up and Down carry it; OK or Back puts it down. Each step
     * moves it on Home too, exactly as holding OK on its tile does.
     */
    static void showOrder(MainActivity activity) {
        SystemSettingsAccess.authorize(activity, () -> showOrderAuthorized(activity));
    }

    private static void showOrderAuthorized(MainActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        List<AppAdapter.Entry> apps = activity.homeAppsInOrder();
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_apps_manage,
                activity.getString(R.string.home_apps_order_title), activity.getString(R.string.home_apps_order_how));
        if (apps.isEmpty()) {
            sheet.note(activity.getString(R.string.app_picker_empty));
            sheet.show(SettingsSheet.LIST_WIDTH_DP);
            return;
        }
        List<LinearLayout> rows = new ArrayList<>();
        int[] carrying = {-1};
        LinearLayout[] list = new LinearLayout[1];
        Runnable renumber = () -> {
            int dock = activity.homeDockIsFirstApps() ? DockPreferences.load(activity).capacity : 0;
            for (int i = 0; i < rows.size(); i++) {
                LinearLayout row = rows.get(i);
                TextView place = row.findViewWithTag("order.place");
                place.setText(String.valueOf(i + 1));
                TextView badge = row.findViewWithTag("order.badge");
                boolean carried = i == carrying[0];
                badge.setText(carried ? activity.getString(R.string.home_apps_order_carrying)
                        : i < dock ? activity.getString(R.string.home_apps_order_dock) : "");
                row.setActivated(carried);
                row.setSelected(carried);
            }
        };
        for (AppAdapter.Entry entry : apps) {
            LinearLayout row = sheet.row("order." + entry.pkg, 0, entry.label, null,
                    null, null);
            TextView place = new TextView(activity);
            place.setTag("order.place");
            place.setTextColor(TvUiTokens.TEXT_SECONDARY);
            place.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            place.setMinWidth((int) (26 * density));
            row.addView(place, 0);
            ImageView picture = new ImageView(activity);
            picture.setImageDrawable(entry.icon != null ? entry.icon : entry.banner);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams pictureLp = new LinearLayout.LayoutParams((int) (40 * density), (int) (28 * density));
            pictureLp.setMarginEnd((int) (14 * density));
            row.addView(picture, 1, pictureLp);
            TextView badge = SettingsRows.valueLabel(activity, activity.getResources().getFont(R.font.inter), () -> "");
            badge.setTag("order.badge");
            // Nothing opens from these rows: where the arrow would be, the row says where the app is.
            LinearLayout end = (LinearLayout) row.getChildAt(row.getChildCount() - 1);
            end.removeAllViews();
            end.addView(badge);
            rows.add(row);
        }
        list[0] = (LinearLayout) rows.get(0).getParent();
        for (LinearLayout row : rows) {
            row.setOnClickListener(v -> {
                SoundEffects.playSelect();
                int index = rows.indexOf(row);
                carrying[0] = carrying[0] == index ? -1 : index;
                sheet.setSummary(activity.getString(carrying[0] >= 0
                        ? R.string.home_apps_order_moving : R.string.home_apps_order_how));
                renumber.run();
            });
            row.setOnKeyListener((v, keyCode, event) -> {
                int from = rows.indexOf(row);
                if (carrying[0] != from || event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    carrying[0] = -1;
                    sheet.setSummary(activity.getString(R.string.home_apps_order_how));
                    renumber.run();
                    return true;
                }
                int to = keyCode == KeyEvent.KEYCODE_DPAD_UP ? from - 1
                        : keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? from + 1 : from;
                if (to == from) return false;
                if (to < 0 || to >= rows.size()) {
                    SoundEffects.playNav();
                    return true;
                }
                if (!activity.moveHomeApp(from, to)) return true;
                SoundEffects.playNav();
                rows.remove(from);
                rows.add(to, row);
                list[0].removeView(row);
                list[0].addView(row, to);
                carrying[0] = to;
                renumber.run();
                row.requestFocus();
                row.getParent().requestChildFocus(row, row);
                return true;
            });
        }
        renumber.run();
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    // ------------------------------------------------------------------ hide

    static void showHidden(MainActivity activity) {
        SystemSettingsAccess.authorize(activity, () -> showHiddenAuthorized(activity));
    }

    private static void showHiddenAuthorized(MainActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        Set<String> hidden = new HashSet<>(HomeApps.hidden(activity));
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_eye_off,
                activity.getString(R.string.home_apps_hide_title),
                activity.getString(R.string.home_apps_hidden_count, hidden.size()));
        List<App> apps = installed(activity);
        sheet.note(activity.getString(apps.isEmpty() ? R.string.app_picker_empty : R.string.home_apps_hide_how));
        for (App app : apps) {
            LinearLayout row = sheet.toggle("hide." + app.pkg, 0, app.label, null, hidden.contains(app.pkg), chosen -> {
                if (chosen) hidden.add(app.pkg);
                else hidden.remove(app.pkg);
                sheet.setSummary(activity.getString(R.string.home_apps_hidden_count, hidden.size()));
            });
            row.addView(picture(activity, density, app.icon), 0, pictureLp(density));
        }
        sheet.cancel(activity.getString(R.string.cancel_action));
        sheet.primary(activity.getString(R.string.save_action), () -> {
            if (!HomeApps.setHidden(activity, hidden)) {
                TvFeedback.show(activity, R.string.app_policy_save_failed, Toast.LENGTH_LONG);
                return;
            }
            sheet.dialog.dismiss();
            activity.reloadTiles();
            ModernSettingsDialog.refreshPane();
        });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    // ------------------------------------------------------------------ remove

    static void showRemove(MainActivity activity) {
        SystemSettingsAccess.authorize(activity, () -> showRemoveAuthorized(activity));
    }

    private static void showRemoveAuthorized(MainActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_trash,
                activity.getString(R.string.home_apps_remove_title), activity.getString(R.string.home_apps_remove_how));
        int count = 0;
        for (App app : installed(activity)) {
            if (!app.removable) continue;
            count++;
            LinearLayout row = sheet.row("remove." + app.pkg, 0, app.label, null, null, () ->
                    SettingsSheet.question(activity, R.drawable.ic_trash,
                            activity.getString(R.string.home_apps_remove_question_title, app.label),
                            activity.getString(R.string.home_apps_remove_question),
                            activity.getString(R.string.home_apps_remove_action), () -> {
                                sheet.dialog.dismiss();
                                uninstall(activity, app.pkg);
                            }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));
            row.addView(picture(activity, density, app.icon), 0, pictureLp(density));
        }
        if (count == 0) sheet.note(activity.getString(R.string.home_apps_remove_none));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** Android's own question; where a TV has none, the app's page, which has its Uninstall button. */
    private static void uninstall(MainActivity activity, String pkg) {
        Uri uri = Uri.parse("package:" + pkg);
        try {
            activity.startActivity(new Intent(Intent.ACTION_DELETE, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException none) {
            if (!SystemSettingsAccess.open(activity,
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))) {
                TvFeedback.show(activity, R.string.android_settings_unavailable, Toast.LENGTH_LONG);
            }
        }
    }

    private static View picture(Context ctx, float density, Drawable icon) {
        ImageView picture = new ImageView(ctx);
        picture.setImageDrawable(icon);
        return picture;
    }

    private static LinearLayout.LayoutParams pictureLp(float density) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (28 * density), (int) (28 * density));
        lp.setMarginEnd((int) (14 * density));
        return lp;
    }
}
