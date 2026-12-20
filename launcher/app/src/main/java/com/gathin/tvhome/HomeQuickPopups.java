package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * The popups Quick Settings opens: wallpaper, restart, power, language and cache. They hang under the
 * Settings capsule in Quick Settings' own look, wide and low, with every choice in the popup itself.
 * The launcher's Settings keeps its own sheets for the same actions.
 */
final class HomeQuickPopups {
    private HomeQuickPopups() { }

    private static final String[] COLLECTIONS = {"Default", "Natural", "Skyscraper", "Space", "Ocean", "Minimalist"};
    private static final int[] INTERVALS = {1, 5, 10, 15, 30, 60, 0};

    // ---- Wallpaper ----------------------------------------------------------------------------------

    /**
     * One column of choices: Collection (its list opens beside it), Title, Next, Change automatically and
     * Order. Everything is set in place; only the own-photos manager opens a window of its own.
     */
    static AlertDialog wallpaper(MainActivity activity) {
        if (!SettingsSheet.usable(activity)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout both = new LinearLayout(activity);
        both.setTag("wallpaper.popup");
        both.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout root = HomePopupStyle.panel(activity, "wallpaper.main");
        root.setMinimumWidth(px(density, 250));
        HomePopupStyle.title(activity, root, R.drawable.ic_wallpaper,
                activity.getString(R.string.quick_settings_wallpaper_title));
        both.addView(root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout side = HomePopupStyle.panel(activity, "wallpaper.collections");
        side.setMinimumWidth(px(density, 215));
        side.setVisibility(View.INVISIBLE);  // its room is kept, so the window never changes size
        side.setAlpha(0f);
        HomePopupStyle.title(activity, side, R.drawable.ic_wallpaper,
                activity.getString(R.string.wallpaper_collection_short));
        LinearLayout.LayoutParams sideLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sideLp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
        both.addView(side, sideLp);
        List<View> controls = new ArrayList<>();
        AlertDialog[] dialog = new AlertDialog[1];

        // 1. Collection: what is showing now; OK or Right opens the list beside it.
        LinearLayout collection = HomePopupStyle.capsule(activity, "wallpaper.collection", R.drawable.ic_wallpaper,
                activity.getString(R.string.wallpaper_collection_title), collectionName(activity) + "  ›");
        root.addView(collection, HomePopupStyle.below(density));
        controls.add(collection);

        List<LinearLayout> choices = new ArrayList<>();
        Runnable mark = () -> {
            String current = activity.getActiveWallpaperCategory();
            for (LinearLayout choice : choices) {
                String key = String.valueOf(choice.getTag()).substring("wallpaper.collection.".length());
                TextView end = choice.findViewWithTag(choice.getTag() + ".value");
                boolean on = key.equalsIgnoreCase(current);
                if (end != null && !"Custom".equals(key)) end.setText(on ? "✓" : "");
                choice.setSelected(on);
            }
            ((TextView) collection.findViewWithTag("wallpaper.collection.value"))
                    .setText(collectionName(activity) + "  ›");
        };
        for (String key : COLLECTIONS) {
            LinearLayout choice = HomePopupStyle.capsule(activity, "wallpaper.collection." + key, 0,
                    activity.wallpaperCollectionName(key), "");
            choice.setOnClickListener(v -> {
                SoundEffects.playSelect();
                if (!key.equalsIgnoreCase(activity.getActiveWallpaperCategory())) activity.switchWallpaperCategory(key);
                mark.run();
            });
            side.addView(choice, HomePopupStyle.below(density));
            choices.add(choice);
            controls.add(choice);
        }
        LinearLayout own = HomePopupStyle.capsule(activity, "wallpaper.collection.Custom", R.drawable.ic_upload,
                activity.getString(R.string.wallpaper_manage_title_card),
                activity.getString(R.string.photo_count_value, activity.uploadedWallpapers().length));
        own.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialog[0] != null) dialog[0].dismiss();
            activity.showCustomWallpaperManagerDialog(true);
        });
        LinearLayout.LayoutParams ownLp = HomePopupStyle.below(density);
        ownLp.topMargin = px(density, 9);
        side.addView(own, ownLp);
        choices.add(own);
        controls.add(own);
        mark.run();

        // The window is as wide as both panels from the start, with its right edge level with the right edge of
        // the verse panel (Ayat Pilihan). Closed, the collections are hidden and the main panel is pushed right,
        // under Settings as Quick Settings is; opening them slides the pair left once, smoothly, into place.
        int[] slide = {0};
        Runnable openList = () -> {
            View current = own;
            for (LinearLayout choice : choices) if (choice.isSelected()) current = choice;
            View target = current;
            side.setVisibility(View.VISIBLE);
            side.animate().cancel();
            side.animate().alpha(1f).setDuration(200).start();
            both.animate().cancel();
            both.animate().translationX(0f).setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                    .withEndAction(target::requestFocus).start();
        };
        Runnable closeList = () -> {
            side.animate().cancel();
            side.animate().alpha(0f).setDuration(160)
                    .withEndAction(() -> side.setVisibility(View.INVISIBLE)).start();
            both.animate().cancel();
            both.animate().translationX(slide[0]).setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                    .withEndAction(collection::requestFocus).start();
        };
        collection.setOnClickListener(v -> {
            SoundEffects.playSelect();
            openList.run();
        });
        collection.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) openList.run();
            return true;
        });
        for (LinearLayout choice : choices) {
            choice.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
                if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN) closeList.run();
                return true;
            });
        }

        // 2. Title on the home screen, on or off.
        LinearLayout title = HomePopupStyle.capsule(activity, "wallpaper.description", R.drawable.ic_info,
                activity.getString(R.string.wallpaper_description_title), onOff(activity, activity.isWallpaperDescEnabled()));
        title.setOnClickListener(v -> {
            SoundEffects.playSelect();
            boolean shown = !activity.isWallpaperDescEnabled();
            activity.showWallpaperDescription(shown);
            ((TextView) title.findViewWithTag("wallpaper.description.value")).setText(onOff(activity, shown));
        });
        root.addView(title, HomePopupStyle.below(density));
        controls.add(title);

        // 3. The next picture now; the popup stays open to go on.
        LinearLayout next = HomePopupStyle.capsule(activity, "wallpaper.next", R.drawable.ic_play,
                activity.getString(R.string.wallpaper_next_action), null);
        next.setOnClickListener(v -> {
            SoundEffects.playSelect();
            activity.showNextWallpaperFromSettings();
        });
        root.addView(next, HomePopupStyle.below(density));
        controls.add(next);

        // 4. Change automatically: ◀ ▶ step through the lengths.
        int[] at = {indexOfInterval(activity.getWallpaperIntervalMinutes())};
        LinearLayout interval = HomePopupStyle.capsule(activity, "wallpaper.interval", R.drawable.ic_standby_clock,
                activity.getString(R.string.wallpaper_interval_title), "");
        TextView intervalValue = interval.findViewWithTag("wallpaper.interval.value");
        Runnable showInterval = () -> {
            int minutes = INTERVALS[at[0]];
            String value = minutes == 0 ? activity.getString(R.string.wallpaper_interval_manual)
                    : minutes == 60 ? activity.getString(R.string.one_hour_label)
                    : activity.getString(R.string.minutes_label, minutes);
            intervalValue.setText("‹ " + value + " ›");
            interval.setContentDescription(activity.getString(R.string.wallpaper_interval_title) + ", " + value);
        };
        showInterval.run();
        interval.setOnKeyListener((v, keyCode, event) -> {
            int step = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (step == 0) return false;
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            int moved = Math.max(0, Math.min(INTERVALS.length - 1, at[0] + step));
            if (moved == at[0]) {
                SoundEffects.playBump();  // at the end of the lengths
            } else {
                at[0] = moved;
                SoundEffects.playVolume();
                activity.applyWallpaperInterval(INTERVALS[moved]);
                showInterval.run();
            }
            return true;
        });
        interval.setOnClickListener(v -> {
            int moved = (at[0] + 1) % INTERVALS.length;
            at[0] = moved;
            SoundEffects.playSelect();
            activity.applyWallpaperInterval(INTERVALS[moved]);
            showInterval.run();
        });
        root.addView(interval, HomePopupStyle.below(density));
        controls.add(interval);

        // 5. Order: random or in turn.
        LinearLayout order = HomePopupStyle.capsule(activity, "wallpaper.order", R.drawable.ic_wallpaper,
                activity.getString(R.string.wallpaper_order_label), orderName(activity));
        order.setOnClickListener(v -> {
            SoundEffects.playSelect();
            activity.toggleWallpaperShuffleFromSettings();
            ((TextView) order.findViewWithTag("wallpaper.order.value")).setText(orderName(activity));
        });
        root.addView(order, HomePopupStyle.below(density));
        controls.add(order);
        for (View tab : new View[]{title, next, order}) tab.setNextFocusRightId(tab.getId());

        slide[0] = wallpaperSlide(activity, both, root, side, density);
        both.setTranslationX(slide[0]);
        dialog[0] = HomePopupStyle.prepared(activity, both, controls.toArray(new View[0]), collection, null,
                R.id.btnSettings, slide[0]);
        // Back closes the list first, then the popup.
        dialog[0].setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (side.getVisibility() == View.VISIBLE) closeList.run();
                else dialog[0].dismiss();
            }
            return true;
        });
        return dialog[0];
    }

    /**
     * How far right the pair is pushed while the collections are closed: from where the pair ends (its right edge
     * level with the verse panel's) to where Quick Settings starts under Settings.
     */
    private static int wallpaperSlide(MainActivity activity, View both, View main, View side, float density) {
        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        both.measure(View.MeasureSpec.makeMeasureSpec(screen, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int total = both.getMeasuredWidth();
        int sideRoom = total - main.getMeasuredWidth();
        View settings = activity.findViewById(R.id.btnSettings);
        View verse = activity.findViewById(R.id.islamicShelf);
        if (settings == null || verse == null || !verse.isShown() || verse.getWidth() == 0) return 0;
        int[] at = new int[2];
        verse.getLocationOnScreen(at);
        int pairLeft = at[0] + verse.getWidth() - total;
        int under = QuickSettingsDialog.panelLeftOnScreen(settings, density);
        return Math.max(0, Math.min(sideRoom, under - pairLeft));
    }

    private static String collectionName(MainActivity activity) {
        String current = activity.getActiveWallpaperCategory();
        return activity.wallpaperCollectionName(current);
    }

    private static int indexOfInterval(int minutes) {
        for (int i = 0; i < INTERVALS.length; i++) if (INTERVALS[i] == minutes) return i;
        return INTERVALS.length - 1;
    }

    private static String orderName(MainActivity activity) {
        boolean random = activity.getSharedPreferences("wallpaper_prefs", MainActivity.MODE_PRIVATE)
                .getBoolean("shuffle_mode", true);
        return activity.getString(random ? R.string.wallpaper_order_random : R.string.wallpaper_order_sequential);
    }

    private static String onOff(MainActivity activity, boolean on) {
        return activity.getString(on ? R.string.device_service_enabled : R.string.device_service_disabled);
    }

    // ---- Restart and power --------------------------------------------------------------------------

    static AlertDialog restart(MainActivity activity) {
        if (!serviceReady(activity, R.drawable.ic_restart, R.string.restart_tv_title)) return null;
        return ask(activity, "restart", R.drawable.ic_restart, activity.getString(R.string.restart_tv_title),
                activity.getString(R.string.restart_tv_question_short), R.drawable.ic_restart,
                activity.getString(R.string.restart_tv_action), () -> activity.handler.postDelayed(() ->
                        TvFeedback.show(activity, HomeKeyService.restartTv(activity)
                                ? R.string.restart_tv_requested : R.string.restart_tv_failed, Toast.LENGTH_LONG), 300), R.id.btnSettings);
    }

    /** Sleep, then Turn off, one under the other; Back closes. */
    static AlertDialog power(MainActivity activity) {
        if (!serviceReady(activity, R.drawable.ic_power, R.string.power_tv_title)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "power.popup");
        root.setMinimumWidth(px(density, 240));
        HomePopupStyle.title(activity, root, R.drawable.ic_power, activity.getString(R.string.power_tv_title));
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout sleep = HomePopupStyle.capsule(activity, "power.sleep", R.drawable.ic_sleep,
                activity.getString(R.string.power_sleep_short), null);
        sleep.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog[0].dismiss();
            if (!HomeKeyService.sleepScreen()) TvFeedback.show(activity, R.string.power_menu_failed, Toast.LENGTH_LONG);
        });
        LinearLayout off = HomePopupStyle.capsule(activity, "power.off", R.drawable.ic_power,
                activity.getString(R.string.power_tv_action), null);
        off.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog[0].dismiss();
            if (!HomeKeyService.turnOffTv(activity)) TvFeedback.show(activity, R.string.power_menu_failed, Toast.LENGTH_LONG);
        });
        root.addView(sleep, HomePopupStyle.below(density));
        root.addView(off, HomePopupStyle.below(density));
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{sleep, off}, sleep, null, R.id.btnSettings);
        return dialog[0];
    }

    /** Without the Home-button service Android refuses power actions: offer to turn the service on instead. */
    private static boolean serviceReady(MainActivity activity, int icon, int title) {
        if (DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class)) return true;
        ask(activity, "service", icon, activity.getString(title), activity.getString(R.string.power_service_needed),
                R.drawable.ic_power, activity.getString(R.string.service_turn_on_action),
                () -> ModernSettingsDialog.showHomeService(activity, null), R.id.btnSettings);
        return false;
    }

    // ---- Language -----------------------------------------------------------------------------------

    static AlertDialog language(MainActivity activity) {
        if (!SettingsSheet.usable(activity)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        String current = AppLanguage.getLanguage(activity);
        LinearLayout root = HomePopupStyle.panel(activity, "language.popup");
        root.setMinimumWidth(px(density, 240));
        HomePopupStyle.title(activity, root, R.drawable.ic_language, activity.getString(R.string.app_language_title));
        AlertDialog[] dialog = new AlertDialog[1];
        String[][] languages = {{AppLanguage.LANG_ID, "Bahasa Indonesia"}, {AppLanguage.LANG_EN, "English"}};
        LinearLayout[] cells = new LinearLayout[languages.length];
        View first = null;
        for (int i = 0; i < languages.length; i++) {
            String code = languages[i][0];
            boolean chosen = code.equalsIgnoreCase(current);
            LinearLayout cell = HomePopupStyle.capsule(activity, "language." + code, 0, languages[i][1],
                    chosen ? "✓" : null);
            cell.setSelected(chosen);
            cell.setOnClickListener(v -> {
                SoundEffects.playSelect();
                dialog[0].dismiss();
                activity.applyLanguage(code, current);
            });
            root.addView(cell, HomePopupStyle.below(density));
            cells[i] = cell;
            if (chosen || first == null) first = cell;
        }
        dialog[0] = HomePopupStyle.show(activity, root, cells, first, null, R.id.btnSettings);
        return dialog[0];
    }

    // ---- Cache --------------------------------------------------------------------------------------

    /** In the middle of the screen: what is removed, what stays safe, and how much room there is now. */
    static AlertDialog cache(MainActivity activity) {
        if (!SettingsSheet.usable(activity)) return null;
        String free = android.text.format.Formatter.formatFileSize(activity, CacheCleaner.getFreeStorageBytes());
        String total = android.text.format.Formatter.formatFileSize(activity, CacheCleaner.getTotalStorageBytes());
        return ask(activity, "cache", R.drawable.ic_clean, activity.getString(R.string.clear_tv_cache_title),
                activity.getString(R.string.cache_question_short) + "\n"
                        + activity.getString(R.string.cache_free_short, free, total),
                R.drawable.ic_clean, activity.getString(R.string.cache_action), () -> {
                    TvFeedback.show(activity, R.string.cache_cleaning, Toast.LENGTH_SHORT);
                    java.lang.ref.WeakReference<MainActivity> ref = new java.lang.ref.WeakReference<>(activity);
                    CacheCleaner.cleanNow(activity, report -> {
                        MainActivity home = ref.get();
                        if (home != null && SettingsSheet.usable(home)) cacheResult(home, report);
                    });
                }, 0);
    }

    /** The report: how much was freed, room before and after, and each step with what it did. */
    static AlertDialog cacheResult(MainActivity activity, CacheCleaner.Report report) {
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "cache.result");
        root.setMinimumWidth(px(density, 380));
        HomePopupStyle.title(activity, root, R.drawable.ic_clean, activity.getString(R.string.cache_result_title));

        LinearLayout facts = new LinearLayout(activity);
        String[][] top = {
                {activity.getString(R.string.cache_report_freed), size(activity, report.freedBytes())},
                {activity.getString(R.string.cache_report_free), size(activity, report.freeBefore) + " → "
                        + size(activity, report.freeAfter)},
                {activity.getString(R.string.cache_report_used), report.percentBefore + "% → " + report.percentAfter + "%"}};
        for (String[] fact : top) {
            LinearLayout cell = new LinearLayout(activity);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(px(density, 9), px(density, 6), px(density, 9), px(density, 7));
            cell.setBackground(UniversalGlassMaterial.controlIdle(activity, density, HomePopupStyle.CAPSULE_RADIUS_DP,
                    0x332D3741, 0x339EABB8));
            cell.addView(HomePopupStyle.text(activity, fact[0], HomePopupStyle.SMALL_SP, TvUiTokens.TEXT_SECONDARY,
                    Typeface.NORMAL));
            TextView value = HomePopupStyle.text(activity, fact[1], HomePopupStyle.TEXT_SP, TvUiTokens.TEXT_PRIMARY,
                    Typeface.BOLD);
            value.setSingleLine(true);
            value.setPadding(0, px(density, 3), 0, 0);
            cell.addView(value);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (facts.getChildCount() > 0) lp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
            facts.addView(cell, lp);
        }
        LinearLayout.LayoutParams factsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        factsLp.topMargin = px(density, HomePopupStyle.GAP_DP);
        root.addView(facts, factsLp);

        HomePopupStyle.section(activity, root, activity.getString(R.string.cache_report_done_section));
        step(activity, root, report.launcherCacheBytes > 0, activity.getString(R.string.cache_report_launcher),
                report.launcherCacheBytes > 0 ? activity.getString(R.string.cache_report_deleted,
                        size(activity, report.launcherCacheBytes)) : activity.getString(R.string.cache_report_none));
        step(activity, root, report.tempFiles > 0, activity.getString(R.string.cache_report_temp),
                report.tempFiles > 0 ? activity.getString(R.string.cache_report_files, report.tempFiles,
                        size(activity, report.tempBytes)) : activity.getString(R.string.cache_report_none));
        step(activity, root, report.systemTrimmed, activity.getString(R.string.cache_report_system),
                activity.getString(report.systemTrimmed ? R.string.cache_report_system_done
                        : R.string.cache_report_system_skipped));
        HomePopupStyle.note(activity, root, activity.getString(R.string.cache_report_safe,
                String.format(java.util.Locale.getDefault(), "%.1f", report.tookMs / 1000f)));

        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout close = HomePopupStyle.button(activity, "cache.close", 0, activity.getString(R.string.close_label));
        close.setOnClickListener(v -> dialog[0].dismiss());
        root.addView(close, HomePopupStyle.below(density));
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{close}, close, null, 0);
        return dialog[0];
    }

    /** One step of the report: ✓ when it removed something, a dash when there was nothing or it was skipped. */
    private static void step(MainActivity activity, LinearLayout root, boolean did, String label, String value) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(px(density, 9), 0, px(density, 10), 0);
        row.setBackground(UniversalGlassMaterial.controlIdle(activity, density, HomePopupStyle.CAPSULE_RADIUS_DP,
                0x332D3741, 0x339EABB8));
        TextView mark = HomePopupStyle.text(activity, did ? "✓" : "–", HomePopupStyle.TEXT_SP,
                did ? 0xFF7FE0A4 : TvUiTokens.TEXT_SECONDARY, Typeface.BOLD);
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(px(density, 18),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(mark, markLp);
        TextView name = HomePopupStyle.text(activity, label, HomePopupStyle.TEXT_SP, TvUiTokens.TEXT_PRIMARY,
                Typeface.NORMAL);
        name.setSingleLine(true);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView end = HomePopupStyle.text(activity, value, 12f, TvUiTokens.TEXT_SECONDARY, Typeface.BOLD);
        end.setSingleLine(true);
        row.addView(end);
        root.addView(row, HomePopupStyle.below(density));
    }

    private static String size(MainActivity activity, long bytes) {
        return android.text.format.Formatter.formatShortFileSize(activity, Math.max(0, bytes));
    }

    // ---- Shared -------------------------------------------------------------------------------------

    /**
     * Title and a short note, then the action and Cancel one under the other; the action has the cursor.
     * {@code anchorId} 0 puts it in the middle of the screen.
     */
    static AlertDialog ask(MainActivity activity, String tag, int icon, String title, String note,
                           int actionIcon, String action, Runnable run, int anchorId) {
        if (!SettingsSheet.usable(activity)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, tag + ".popup");
        root.setMinimumWidth(px(density, 260));
        HomePopupStyle.title(activity, root, icon, title);
        TextView words = HomePopupStyle.note(activity, root, note);
        words.setMaxWidth(px(density, 280));
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout go = HomePopupStyle.capsule(activity, tag + ".action", actionIcon, action, null);
        go.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog[0].dismiss();
            if (run != null) run.run();
        });
        LinearLayout cancel = HomePopupStyle.capsule(activity, tag + ".cancel", R.drawable.ic_close,
                activity.getString(R.string.cancel_action), null);
        cancel.setOnClickListener(v -> dialog[0].dismiss());
        root.addView(go, HomePopupStyle.below(density));
        root.addView(cancel, HomePopupStyle.below(density));
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{go, cancel}, go, null, anchorId);
        return dialog[0];
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
