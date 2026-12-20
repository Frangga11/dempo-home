package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Multi-language support for Dempo Home:
 * - Bahasa Indonesia (id) [Default]
 * - English (en)
 */
final class AppLanguage {
    public static final String LANG_EN = "en"; // English
    public static final String LANG_ID = "id"; // Bahasa Indonesia

    private static final String PREFS_NAME = "language_prefs";
    private static final String KEY_LANG = "selected_lang";

    private AppLanguage() {}

    public static String getLanguage(Context ctx) {
        if (ctx == null) return LANG_ID;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        // On Android 13+, a language selected in Android's per-app settings is authoritative.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.app.LocaleManager localeManager =
                    (android.app.LocaleManager) ctx.getSystemService(Context.LOCALE_SERVICE);
            android.os.LocaleList appLocales = localeManager == null ? null : localeManager.getApplicationLocales();
            if (appLocales != null && !appLocales.isEmpty()) {
                String platformLanguage = normalizeLanguage(appLocales.get(0).getLanguage());
                String saved = prefs.getString(KEY_LANG, LANG_ID);
                if (!platformLanguage.equals(saved)) {
                    prefs.edit().putString(KEY_LANG, platformLanguage).apply();
                }
                return platformLanguage;
            }
        }

        String selected = prefs.getString(KEY_LANG, LANG_ID);
        String normalized = normalizeLanguage(selected);
        if (!normalized.equals(selected)) {
            // Migrate the former Malay preference and canonicalize/reject unsupported values.
            prefs.edit().putString(KEY_LANG, normalized).apply();
        }
        return normalized;
    }

    static String normalizeLanguage(String language) {
        return LANG_EN.equalsIgnoreCase(language) ? LANG_EN : LANG_ID;
    }

    public static void setLanguage(Context ctx, String lang) {
        if (ctx == null || lang == null) return;
        String normalized = normalizeLanguage(lang);
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANG, normalized)
                .apply();

        // Keep Android 13+ system per-app language settings aligned with the launcher's selector.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.app.LocaleManager localeManager =
                    (android.app.LocaleManager) ctx.getSystemService(Context.LOCALE_SERVICE);
            if (localeManager != null) {
                android.os.LocaleList current = localeManager.getApplicationLocales();
                String currentTags = current == null ? "" : current.toLanguageTags();
                if (!normalized.equalsIgnoreCase(currentTags)) {
                    localeManager.setApplicationLocales(android.os.LocaleList.forLanguageTags(normalized));
                }
            }
        }
    }

    public static String getLanguageDisplayName(Context ctx) {
        String lang = getLanguage(ctx);
        switch (lang) {
            case LANG_EN:
                return "English";
            case LANG_ID: default:
                return "Bahasa Indonesia";
        }
    }

    public static String getLanguageBadge(Context ctx) {
        String lang = getLanguage(ctx);
        switch (lang) {
            case LANG_EN:
                return "🇬🇧 EN";
            case LANG_ID: default:
                return "🇮🇩 ID";
        }
    }

    public static String[] getPrayerNames(Context ctx) {
        String lang = getLanguage(ctx);
        switch (lang) {
            case LANG_EN:
                return new String[]{"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
            case LANG_ID: default:
                return new String[]{"Subuh", "Terbit", "Dzuhur", "Ashar", "Maghrib", "Isya"};
        }
    }

    public static String getPrayerHeaderPrefix(Context ctx) {
        String lang = getLanguage(ctx);
        switch (lang) {
            case LANG_EN:
                return "PRAYER TIMES";
            case LANG_ID: default:
                return "WAKTU SHOLAT";
        }
    }

    public static String getAyahLabel(Context ctx, String reference) {
        return getAyahLabel(ctx, reference, true, true);
    }

    public static String getAyahLabel(Context ctx, String reference, boolean current, boolean cached) {
        String lang = getLanguage(ctx);
        boolean english = LANG_EN.equals(lang);
        String prefix = english ? "DAILY VERSE" : "AYAT PILIHAN";
        if (!current) {
            if (cached) prefix += english ? " • SAVED COPY" : " • TERSIMPAN";
            else prefix += english ? " • LOCAL FALLBACK" : " • DATA LOKAL";
        }
        if (reference != null && !reference.isEmpty()) {
            return prefix + "  •  " + reference.toUpperCase(Locale.ROOT);
        }
        return prefix + (english ? " • VERSE OF THE DAY" : " • HARIAN");
    }

    public static String getNextPrayerPrefix(Context ctx) {
        String lang = getLanguage(ctx);
        switch (lang) {
            case LANG_EN:
                return "NEXT";
            case LANG_ID: default:
                return "SELANJUTNYA";
        }
    }

    public static String getPeriodString(Context ctx, int hour) {
        String lang = getLanguage(ctx);
        switch (lang) {
            case LANG_EN:
                return hour < 12 ? "AM" : "PM";
            case LANG_ID: default:
                if (hour >= 1 && hour < 11) return "PAGI";
                else if (hour >= 11 && hour < 15) return "SIANG";
                else if (hour >= 15 && hour < 18) return "SORE";
                else return "MLM";
        }
    }

    // --- UI Labels for Popups & Settings ---

    public static String strRestart(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Restart TV";
            case LANG_ID: default: return "Mulai Ulang TV";
        }
    }

    public static String strTurnOff(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Turn Off TV";
            case LANG_ID: default: return "Matikan TV";
        }
    }

    public static String strCleanCache(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Clean TV Cache";
            case LANG_ID: default: return "Bersihkan Cache TV";
        }
    }

    public static String strWallpaper(Context ctx) {
        return "Wallpaper";
    }

    public static String strAllSettings(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "All Android Settings";
            case LANG_ID: default: return "Semua Pengaturan Android";
        }
    }

    public static String strClose(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Close";
            case LANG_ID: default: return "Tutup";
        }
    }

    // --- Modern Settings UI Strings ---
    public static String strProfileSubtitle(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "User Profiles";
            case LANG_ID: default: return "Profil Pengguna";
        }
    }

    public static String strAvatars(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Avatars";
            case LANG_ID: default: return "Avatar";
        }
    }

    public static String strYourPhotos(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Your Photos";
            case LANG_ID: default: return "Foto Anda";
        }
    }

    public static String strYourPhotosDesc(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Add photos to the TV's Pictures or Download folder.";
            case LANG_ID: default: return "Tambahkan foto ke folder Gambar atau Unduhan TV.";
        }
    }

    public static String strRemoteAccessibility(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Remote & Accessibility";
            case LANG_ID: default: return "Remote & Aksesibilitas";
        }
    }

    public static String strChildMode(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Child Mode";
            case LANG_ID: default: return "Mode Anak";
        }
    }

    public static String strGeneral(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "General";
            case LANG_ID: default: return "Umum";
        }
    }

    public static String strTv(Context ctx) {
        return "TV";
    }

    public static String strLocation(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Location";
            case LANG_ID: default: return "Lokasi";
        }
    }

    public static String strLocationRow(Context ctx, String zoneName) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "📍 Location (Weather & Prayer): " + zoneName;
            case LANG_ID: default: return "📍 Lokasi (Cuaca & Sholat): " + zoneName;
        }
    }

    public static String strDynamicWeather(Context ctx, boolean on) {
        String state = on ? "ON" : "OFF";
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Dynamic Weather: " + state;
            case LANG_ID: default: return "Cuaca Dinamis: " + state;
        }
    }

    public static String strAzanRow(Context ctx, boolean on) {
        String state = on ? "ON" : "OFF";
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Adhan Settings: " + state;
            case LANG_ID: default: return "Pengaturan Adzan: " + state;
        }
    }

    public static String strDailyDoaRow(Context ctx, boolean on) {
        String state = on ? "ON" : "OFF";
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Daily Prayer: " + state;
            case LANG_ID: default: return "Doa Harian: " + state;
        }
    }

    public static String strSoundRow(Context ctx, String themeName) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Sound: " + themeName;
            case LANG_ID: default: return "Efek Suara: " + themeName;
        }
    }

    public static String strAutoUpdateRow(Context ctx, boolean on, String version) {
        String state = on ? "ON" : "OFF";
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Auto-Update: " + state + " (v" + version + ")";
            case LANG_ID: default: return "Pembaruan Otomatis: " + state + " (v" + version + ")";
        }
    }

    public static String strScreensaver(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Nightstand Screensaver";
            case LANG_ID: default: return "Screensaver Meja Tidur";
        }
    }

    public static String strAzanSettings(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Adhan Settings";
            case LANG_ID: default: return "Pengaturan Adzan";
        }
    }

    public static String strSoundEffects(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Sound Effects";
            case LANG_ID: default: return "Efek Suara";
        }
    }

    public static String strAutoUpdate(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Auto-Update";
            case LANG_ID: default: return "Pembaruan Otomatis";
        }
    }

    public static String strLanguageChangedToast(Context ctx, String lang) {
        switch (lang) {
            case LANG_EN:
                return "Language switched to English 🇬🇧";
            case LANG_ID: default:
                return "Bahasa diubah ke Bahasa Indonesia 🇮🇩";
        }
    }

    public static String strNowBadge(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Now";
            case LANG_ID: default: return "Aktif";
        }
    }

    // --- Restart Dialog ---
    public static String strRestartToast(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Restarting TV...";
            case LANG_ID: default: return "Memulai ulang TV...";
        }
    }

    // --- Turn Off Dialog ---
    public static String strTurnOffTitle(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "🔌 Turn Off TV";
            case LANG_ID: default: return "🔌 Matikan TV";
        }
    }

    // --- Clean Cache Dialog ---
    public static String strCleanCacheTitle(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "🧹 Clean TV Cache";
            case LANG_ID: default: return "🧹 Bersihkan Cache TV";
        }
    }

    // --- Azan Settings Dialog ---
    // --- Wallpaper Dialog ---
    public static String strWallpaperDialogSub(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Pexels & Unsplash CDN • Ultra HD 3840×2160 Resolution";
            case LANG_ID: default: return "Pexels & Unsplash CDN • Resolusi Ultra HD 3840×2160";
        }
    }

    public static String strWallpaperIntervalSub(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Select how often wallpaper changes automatically";
            case LANG_ID: default: return "Pilih frekuensi wallpaper berganti otomatis";
        }
    }

    public static String strWallpaperIntervalText(Context ctx, int curInterval) {
        String lang = getLanguage(ctx);
        if (curInterval == 1) {
            return LANG_EN.equals(lang) ? "Every 1 Minute" : (LANG_ID.equals(lang) ? "Setiap 1 Menit" : "Setiap 1 Minit");
        } else if (curInterval == 5) {
            return LANG_EN.equals(lang) ? "Every 5 Minutes (Recommended)" : (LANG_ID.equals(lang) ? "Setiap 5 Menit (Disarankan)" : "Setiap 5 Minit (Disyorkan)");
        } else if (curInterval == 10) {
            return LANG_EN.equals(lang) ? "Every 10 Minutes (Recommended)" : (LANG_ID.equals(lang) ? "Setiap 10 Menit (Disarankan)" : "Setiap 10 Minit (Disyorkan)");
        } else if (curInterval == 15) {
            return LANG_EN.equals(lang) ? "Every 15 Minutes" : (LANG_ID.equals(lang) ? "Setiap 15 Menit" : "Setiap 15 Minit");
        } else if (curInterval == 30) {
            return LANG_EN.equals(lang) ? "Every 30 Minutes" : (LANG_ID.equals(lang) ? "Setiap 30 Menit" : "Setiap 30 Minit");
        } else if (curInterval == 60) {
            return LANG_EN.equals(lang) ? "Every 1 Hour" : (LANG_ID.equals(lang) ? "Setiap 1 Jam" : "Setiap 1 Jam");
        } else if (curInterval == 0) {
            return LANG_EN.equals(lang) ? "Manual Only (Off)" : (LANG_ID.equals(lang) ? "Manual Saja (Mati)" : "Manual Sahaja (Mati)");
        } else {
            return LANG_EN.equals(lang) ? "Every " + curInterval + " Minutes" : (LANG_ID.equals(lang) ? "Setiap " + curInterval + " Menit" : "Setiap " + curInterval + " Minit");
        }
    }

    // --- Azan Popup Card Strings ---
    public static String strAzanPopupTitle(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "ADHAN";
            case LANG_ID: default: return "ADZAN";
        }
    }

    public static String strAzanPopupHint(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Press Back / OK to dismiss";
            case LANG_ID: default: return "Tekan Kembali / OK untuk menutup";
        }
    }

    public static String strAzanPopupSilentHint(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Silent Mode • Press Back to dismiss";
            case LANG_ID: default: return "Mode Hening • Tekan Kembali untuk menutup";
        }
    }

    public static String strAzanPopupChimeHint(Context ctx) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Short Chime Tone • Press Back to dismiss";
            case LANG_ID: default: return "Nada Dering Singkat • Tekan Kembali untuk menutup";
        }
    }

    public static String strAzanPopupDownloadingHint(Context ctx, String soundLabel) {
        switch (getLanguage(ctx)) {
            case LANG_EN: return "Downloading audio " + soundLabel + "...";
            case LANG_ID: default: return "Mengunduh audio " + soundLabel + "...";
        }
    }
}
