package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.TypedValue;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.gathin.tvhome.qrcode.QrBitmapUtil;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Prayer settings sheets: azan, azan sound, and the prayer and daily verse sheet. Split out of MainActivity; behaviour unchanged. */
final class HomePrayerSettings {
    private final MainActivity home;

    HomePrayerSettings(MainActivity home) {
        this.home = home;
    }

    void showAzanSettingsDialog() {
        SoundEffects.playSelect();
        Location.Zone chosenPlace = Location.chosen(home);
        String zoneCode = (chosenPlace != null) ? chosenPlace.code : "ID_PGA";
        PrayerTimes.Day today = PrayerTimes.day(home, zoneCode, PrayerTimes.calendar(home));

        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_mosque, home.getString(R.string.azan_settings_row_title),
                home.getString(R.string.azan_sheet_summary));
        int[] prayers = {0, 2, 3, 4, 5};
        View[] prayerRows = new View[prayers.length];
        Runnable showWhetherPrayersApply = () -> {
            boolean on = Azan.isMasterEnabled(home);
            for (View row : prayerRows) {
                row.setEnabled(on);
                row.setFocusable(on);
                row.setAlpha(on ? 1f : 0.45f);
            }
        };
        sheet.toggle("azan.master", R.drawable.ic_mosque, home.getString(R.string.azan_master_title),
                home.getString(R.string.azan_master_summary), Azan.isMasterEnabled(home), on -> {
                    Azan.setMasterEnabled(home, on);
                    Azan.schedule(home, zoneCode);
                    showWhetherPrayersApply.run();
                });
        sheet.row("azan.sound", R.drawable.ic_sound, home.getString(R.string.azan_sound_title), null,
                () -> Azan.soundLabel(home, Azan.getSoundChoice(home)), this::showAzanSoundDialog);
        sheet.row("azan.test", R.drawable.ic_play, home.getString(R.string.azan_test_title),
                home.getString(R.string.azan_test_summary), null, () -> {
                    Intent azanIntent = new Intent(home, AzanActivity.class);
                    azanIntent.putExtra("prayer", 4);
                    azanIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    home.startActivity(azanIntent);
                });

        sheet.toggle("azan.soon", R.drawable.ic_timer, home.getString(R.string.azan_soon_title),
                home.getString(R.string.azan_soon_summary), Azan.soonEnabled(home), on -> {
                    Azan.setSoonEnabled(home, on);
                    Azan.schedule(home, zoneCode);
                });
        sheet.row("azan.soon.test", R.drawable.ic_play, home.getString(R.string.azan_soon_test_title),
                home.getString(R.string.corner_check_row_summary), null, () -> CornerNoticeCheck.ask(home, null));
        sheet.toggle("azan.iftar", R.drawable.wx_moon, home.getString(R.string.iftar_dua_title),
                home.getString(R.string.iftar_dua_summary), IftarDua.enabled(home), on -> IftarDua.setEnabled(home, on));
        sheet.row("azan.iftar.test", R.drawable.ic_play, home.getString(R.string.iftar_dua_test), null, null, () -> {
                    if (Azan.isMasterEnabled(home) && Azan.on(home, IftarDua.MAGHRIB)) IftarDua.openThenAzan(home, false);
                    else IftarDua.open(home, false);
                });
        // Over other apps, which Android TV seldom has a page for: through the TV's debugging service.
        sheet.row("azan.overlay", R.drawable.ic_layers, home.getString(R.string.overlay_title),
                home.getString(R.string.overlay_summary),
                () -> home.getString(CornerNotice.overApps(home) ? R.string.overlay_allowed : R.string.overlay_not_yet),
                () -> {
                    if (CornerNotice.overApps(home)) return;
                    String grant = CacheCleaner.overlayCommand(home.getPackageName());
                    if (grant == null) return;
                    TvFeedback.show(home, R.string.setup_allow_debugging, android.widget.Toast.LENGTH_LONG);
                    CacheCleaner.run(home, grant, result -> TvFeedback.show(home,
                            CornerNotice.overApps(home) ? R.string.overlay_allowed : R.string.service_unreachable,
                            android.widget.Toast.LENGTH_LONG));
                });

        sheet.section(home.getString(R.string.azan_prayers_section));
        String[] names = AppLanguage.getPrayerNames(home);
        for (int i = 0; i < prayers.length; i++) {
            final int prayer = prayers[i];
            String name = names[prayer];
            if (today != null && prayer < today.minutes.length) {
                int minutes = today.minutes[prayer];
                name += String.format(Locale.ROOT, "  ·  %02d:%02d", minutes / 60, minutes % 60);
            }
            prayerRows[i] = sheet.toggle("azan.prayer." + prayer, 0, name, null, Azan.on(home, prayer), on -> {
                Azan.set(home, prayer, on);
                Azan.schedule(home, zoneCode);
            });
        }
        showWhetherPrayersApply.run();
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void showAzanSoundDialog() {
        String[] keys = {Azan.SOUND_MAKKAH, Azan.SOUND_MADINAH, Azan.SOUND_CHIME, Azan.SOUND_SILENT};
        String current = Azan.getSoundChoice(home);
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_sound, home.getString(R.string.azan_sound_title),
                home.getString(R.string.azan_sound_summary));
        for (String key : keys) {
            String name = Azan.soundLabel(home, key);
            sheet.choice("azan.sound." + key, 0, name, null, key.equalsIgnoreCase(current), () -> {
                Azan.setSoundChoice(home, key);
                boolean recording = !Azan.SOUND_CHIME.equals(key) && !Azan.SOUND_SILENT.equals(key);
                if (!recording || Azan.recording(home, key) != null) {
                    TvFeedback.show(home, home.getString(R.string.azan_audio_selected, name), Toast.LENGTH_SHORT);
                    return;
                }
                // Chosen, but heard only once it has arrived: say so, and say when it has.
                TvFeedback.show(home, home.getString(R.string.azan_audio_downloading, name), Toast.LENGTH_SHORT);
                Azan.fetch(home, key, here -> {
                    if (home.isFinishing() || home.isDestroyed()) return;
                    TvFeedback.show(home, home.getString(here ? R.string.azan_audio_ready : R.string.azan_audio_failed, name),
                            Toast.LENGTH_LONG);
                });
            });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showPrayerAndAyahDialog() {
        Location.Zone zone = Location.chosen(home);
        WeeklyAyah.Ayah ayah = WeeklyAyah.last(home);
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_book, home.getString(R.string.info_prayer_title),
                home.getString(R.string.info_prayer_summary));
        sheet.facts(home.getString(R.string.info_prayer_title), new String[][]{
                {home.getString(R.string.info_location_label), zone == null || zone.town == null
                        ? home.getString(R.string.info_location_missing) : zone.town},
                {home.getString(R.string.info_hijri_label), PrayerTimes.getHijriDate(home)},
                {home.getString(R.string.info_prayer_label), PrayerTimes.getNextPrayerSummary(home)}});
        if (ayah == null || ayah.arabic == null || ayah.arabic.trim().isEmpty()) {
            sheet.note(home.getString(R.string.no_daily_ayah));
            sheet.show(SettingsSheet.LIST_WIDTH_DP);
            return;
        }
        LinearLayout verse = SettingsRows.buildRow(home, home.density, home.getResources().getFont(R.font.inter), null,
                home.getString(R.string.info_prayer_title), null, null);
        verse.removeAllViews();
        verse.setOrientation(LinearLayout.VERTICAL);
        verse.setClickable(false);
        TextView arabic = new TextView(home);
        arabic.setText(ayah.arabic.trim());
        arabic.setTextColor(TvUiTokens.TEXT_PRIMARY);
        arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f);
        arabic.setTypeface(home.getResources().getFont(R.font.amiri_quran));
        arabic.setTextDirection(View.TEXT_DIRECTION_RTL);
        arabic.setGravity(Gravity.RIGHT);
        arabic.setLineSpacing(Math.round(5 * home.density), 1.12f);
        verse.addView(arabic, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String translated = ayah.translation(AppLanguage.getLanguage(home));
        for (String words : new String[]{translated == null ? "" : translated.trim(), ayah.reference}) {
            if (words == null || words.isEmpty()) continue;
            TextView line = new TextView(home);
            line.setText(words);
            line.setTextColor(words.equals(ayah.reference) ? TvUiTokens.ACCENT_SECTION : TvUiTokens.TEXT_PRIMARY);
            line.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            line.setTypeface(home.getResources().getFont(R.font.inter));
            line.setLineSpacing(0, 1.2f);
            line.setTextDirection(View.TEXT_DIRECTION_LTR);
            line.setPadding(0, Math.round(10 * home.density), 0, 0);
            verse.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        sheet.view(verse);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }
}
