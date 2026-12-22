package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * RecyclerView-independent tile presentation and activation behavior.
 * A Dock renderer and an App Grid renderer can share this binder without sharing positions,
 * layout geometry, or adapter state.
 */
final class TileBinder {
    private final Context context;

    TileBinder(Context context) {
        this.context = context;
    }

    void bind(AppAdapter.Holder holder, AppAdapter.Entry entry,
              boolean showName, boolean iconAnimationsEnabled) {
        holder.name.setText(entry.name);
        holder.name.setVisibility(showName ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
        boolean focused = holder.card.isFocused();
        holder.setBreathingRimFocused(focused);
        holder.name.setAlpha(focused ? 1f : 0f);
        boolean zoom = iconAnimationsEnabled && AppAdapter.iconZoom;
        holder.card.setScaleX(focused && zoom ? holder.focusScale() : 1f);
        holder.card.setScaleY(focused && zoom ? holder.focusScale() : 1f);
        holder.name.setTranslationY(0f);
        if (entry.banner != null) {
            holder.banner.setImageDrawable(entry.banner);
            holder.banner.setVisibility(android.view.View.VISIBLE);
            holder.icon.setVisibility(android.view.View.GONE);
            holder.label.setVisibility(android.view.View.GONE);
        } else {
            holder.banner.setImageDrawable(null);
            holder.banner.setVisibility(android.view.View.GONE);
            holder.icon.setImageDrawable(entry.icon);
            holder.icon.setVisibility(android.view.View.VISIBLE);
            holder.label.setText(entry.label);
            holder.label.setVisibility(android.view.View.VISIBLE);
        }
    }

    void launch(AppAdapter.Entry entry) {
        SoundEffects.playLaunch();
        boolean leavesHome = entry.kind == AppAdapter.Entry.HOME_SETTINGS
                || entry.kind == AppAdapter.Entry.SYSTEM_HOME;
        // Both lead to the TV's own Home screen, where no app is locked.
        if (leavesHome && ChildModeManager.isChildModeEnabled(context)) {
            Context localized = LocaleContext.wrap(context);
            ChildModeManager.promptPin(localized, localized.getString(R.string.verify_parent_pin_title),
                    localized.getString(R.string.android_settings_summary), new ChildModeManager.PinCallback() {
                        @Override public void onSuccess() { open(entry); }
                        @Override public void onCancelled() { }
                    });
            return;
        }
        open(entry);
    }

    private void open(AppAdapter.Entry entry) {
        if (entry.kind == AppAdapter.Entry.HOME_SETTINGS) {
            context.startActivity(new Intent(context, HomeSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (entry.kind == AppAdapter.Entry.SYSTEM_HOME) {
            try {
                android.content.pm.ActivityInfo info = context.getPackageManager().getActivityInfo(
                        entry.component, android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS);
                if (!info.enabled || !info.applicationInfo.enabled) {
                    openSystemHomeAppDetails(entry);
                    return;
                }
                context.startActivity(ClassicSystemHome.launchIntent(info));
            } catch (Exception unavailable) {
                openSystemHomeAppDetails(entry);
            }
            return;
        }
        if (ChildModeManager.isAppLocked(context, entry.pkg)) {
            Context localized = LocaleContext.wrap(context);
            ChildModeManager.promptPin(localized,
                    localized.getString(R.string.locked_app_title),
                    localized.getString(R.string.enter_pin_to_open_app, entry.label),
                    new ChildModeManager.PinCallback() {
                        @Override
                        public void onSuccess() {
                            performLaunch(entry);
                        }

                        @Override
                        public void onCancelled() { }
                    });
            return;
        }
        performLaunch(entry);
    }

    private void openSystemHomeAppDetails(AppAdapter.Entry entry) {
        if (!SystemSettingsAccess.open(context, new Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + entry.pkg)))) {
            TvFeedback.show(context, context.getString(R.string.cant_open, entry.label), Toast.LENGTH_SHORT);
        }
    }

    private void performLaunch(AppAdapter.Entry entry) {
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                .setComponent(entry.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            RecentAppsManager.recordAppLaunch(context, entry.pkg);
            context.startActivity(intent);
        } catch (Exception ex) {
            TvFeedback.show(context, context.getString(R.string.cant_open, entry.label), Toast.LENGTH_SHORT);
        }
    }
}
