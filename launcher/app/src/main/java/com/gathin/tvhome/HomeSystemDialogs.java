package com.gathin.tvhome;

import android.widget.Toast;

/**
 * Short settings popups: Dock, Hijri date, sounds, language, power and updates. Split out of MainActivity;
 * behaviour unchanged. The cache popup stays there: its result must not hold on to a closed Home.
 */
final class HomeSystemDialogs {
    private final MainActivity home;

    HomeSystemDialogs(MainActivity home) {
        this.home = home;
    }

    void showDockOrientationDialog() {
        DockPreferences current = DockPreferences.load(home);
        boolean vertical = current.orientation == DockPreferences.Orientation.VERTICAL;
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_dock, home.getString(R.string.dock_orientation_title),
                home.getString(R.string.dock_orientation_sheet_summary));
        sheet.choice("dock.horizontal", 0, home.getString(R.string.dock_orientation_horizontal),
                home.getString(R.string.dock_orientation_horizontal_summary), !vertical,
                () -> home.saveDockPreferences(DockPreferences.Orientation.HORIZONTAL, current.capacity));
        sheet.choice("dock.vertical", 0, home.getString(R.string.dock_orientation_vertical),
                home.getString(R.string.dock_orientation_vertical_summary), vertical,
                () -> home.saveDockPreferences(DockPreferences.Orientation.VERTICAL, current.capacity));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** Umum › Lokasi TV: move the Hijri date a day either way, each choice showing the date it gives. */
    void showHijriOffsetDialog() {
        int current = RamadanMode.hijriOffset(home);
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_mosque, home.getString(R.string.hijri_offset_title),
                home.getString(R.string.hijri_offset_explained));
        for (int offset = RamadanMode.MIN_OFFSET; offset <= RamadanMode.MAX_OFFSET; offset++) {
            final int chosen = offset;
            // The date itself is the choice: which one is today, by the government's announcement.
            sheet.choice("hijri.offset." + offset, 0, PrayerTimes.getHijriDate(home, offset),
                    home.getString(offset < 0 ? R.string.hijri_offset_back : offset > 0 ? R.string.hijri_offset_forward
                            : R.string.hijri_offset_none), current == offset, () -> {
                        RamadanMode.setHijriOffset(home, chosen);
                        home.onRamadanSettingsChanged();
                    });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showDockCapacityDialog() {
        DockPreferences current = DockPreferences.load(home);
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_grid, home.getString(R.string.dock_capacity_title),
                home.getString(R.string.dock_capacity_sheet_summary));
        for (int capacity = 4; capacity <= 6; capacity++) {
            final int chosen = capacity;
            sheet.choice("dock.capacity." + capacity, 0, home.getString(R.string.app_count_value, capacity), null,
                    current.capacity == capacity, () -> home.saveDockPreferences(current.orientation, chosen));
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showSoundEffectsDialog() {
        String[] keys = {SoundEffects.THEME_PS5, SoundEffects.THEME_PS2, SoundEffects.THEME_SWITCH,
                SoundEffects.THEME_OFF};
        int[] summaries = {R.string.sound_ps5_summary, R.string.sound_ps2_summary, R.string.sound_switch_summary,
                R.string.sound_off_summary};
        String current = SoundEffects.getActiveTheme(home);
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_sound, home.getString(R.string.interface_sound_title),
                home.getString(R.string.interface_sound_summary));
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            String name = SoundEffects.getThemeDisplayName(key, home);
            sheet.choice("sound." + key, 0, name, home.getString(summaries[i]), key.equalsIgnoreCase(current), () -> {
                SoundEffects.setTheme(home, key);
                if (SoundEffects.THEME_OFF.equalsIgnoreCase(key)) {
                    TvFeedback.show(home, R.string.sound_effects_off, Toast.LENGTH_SHORT);
                } else {
                    TvFeedback.show(home, home.getString(R.string.sound_effects_selected, name), Toast.LENGTH_SHORT);
                    // Play sample of the selected theme
                    home.handler.postDelayed(SoundEffects::playSelect, 120);
                }
            });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** How loud the navigation sounds are, 10 to 100%; each step plays the chosen pack's volume sound. */
    void showSoundVolumeDialog(Runnable changed) {
        ValuePicker.Spec spec = new ValuePicker.Spec();
        spec.icon = R.drawable.ic_sound;
        spec.title = home.getString(R.string.sound_volume_title);
        spec.summary = home.getString(R.string.sound_volume_summary);
        spec.value = Math.max(10, SoundEffects.volume(home));
        spec.min = 10;
        spec.max = 100;
        spec.step = 10;
        spec.quick = new int[]{30, 50, 70, 100};
        spec.label = level -> home.getString(R.string.sound_volume_value, level);
        spec.action = home.getString(R.string.save_action);
        ValuePicker.show(home, spec, level -> {
            SoundEffects.setVolume(home, level);
            SoundEffects.playSelect();
            if (changed != null) changed.run();
        });
    }

    void showLanguageDialog() {
        SoundEffects.playSelect();
        String current = AppLanguage.getLanguage(home);
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_language, home.getString(R.string.app_language_title),
                home.getString(R.string.app_language_summary));
        sheet.choice("language.id", 0, "Bahasa Indonesia", null, AppLanguage.LANG_ID.equalsIgnoreCase(current),
                () -> home.applyLanguage(AppLanguage.LANG_ID, current));
        sheet.choice("language.en", 0, "English", null, AppLanguage.LANG_EN.equalsIgnoreCase(current),
                () -> home.applyLanguage(AppLanguage.LANG_EN, current));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showRestartDialog() {
        showPowerQuestion(R.drawable.ic_restart, R.string.restart_tv_title, R.string.restart_tv_question,
                R.string.restart_tv_action, () -> home.handler.postDelayed(() -> TvFeedback.show(home,
                        HomeKeyService.restartTv(home) ? R.string.restart_tv_requested : R.string.restart_tv_failed,
                        Toast.LENGTH_LONG), 300));
    }

    void showTurnOffDialog() {
        if (!DeviceSettingsStatus.isAccessibilityServiceEnabled(home, HomeKeyService.class)) {
            showPowerQuestion(R.drawable.ic_power, R.string.power_tv_title, 0, 0, null);
            return;
        }
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_power, home.getString(R.string.power_tv_title),
                home.getString(R.string.power_tv_summary));
        sheet.row("power.sleep", R.drawable.ic_sleep, home.getString(R.string.power_sleep_title),
                home.getString(R.string.power_sleep_summary), null, () -> {
                    sheet.dialog.dismiss();
                    if (!HomeKeyService.sleepScreen()) {
                        TvFeedback.show(home, R.string.power_menu_failed, Toast.LENGTH_LONG);
                    }
                });
        sheet.row("power.off", R.drawable.ic_power, home.getString(R.string.power_tv_action),
                home.getString(R.string.power_tv_question), null, () -> {
                    sheet.dialog.dismiss();
                    if (!HomeKeyService.turnOffTv(home)) {
                        TvFeedback.show(home, R.string.power_menu_failed, Toast.LENGTH_LONG);
                    }
                });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** Android lets only the accessibility service open the power menu. Without it, offer the way to turn it on. */
    private void showPowerQuestion(int icon, int title, int question, int action, Runnable request) {
        if (DeviceSettingsStatus.isAccessibilityServiceEnabled(home, HomeKeyService.class)) {
            SettingsSheet.question(home, icon, home.getString(title), home.getString(question),
                    home.getString(action), request)
                    .show(SettingsSheet.QUESTION_WIDTH_DP);
            return;
        }
        SettingsSheet.question(home, icon, home.getString(title), home.getString(R.string.power_service_needed),
                home.getString(R.string.service_turn_on_action), () -> ModernSettingsDialog.showHomeService(home, null))
                .show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    void showManualUpdateDialog() {
        SoundEffects.playSelect();
        boolean available = AppUpdateManager.UPDATE_CHANNEL_ENABLED;
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_update, home.getString(R.string.check_updates_title),
                home.getString(R.string.version_value, home.getAppVersionName()));
        sheet.note(home.getString(available ? R.string.ota_manual_update_status : R.string.update_no_release_yet));
        if (available) {
            sheet.cancel(home.getString(R.string.close_label));
            sheet.primary(home.getString(R.string.ota_check_now), () -> {
                sheet.dialog.dismiss();
                AppUpdateManager.checkForUpdates(home, true);
            });
        }
        sheet.show(SettingsSheet.QUESTION_WIDTH_DP);
    }
}
