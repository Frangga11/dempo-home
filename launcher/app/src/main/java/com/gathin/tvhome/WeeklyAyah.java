package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The daily selected Quran verse above the prayer times: one of 52 short verses, selected by the
 * Western Indonesian (WIB) calendar day, with Uthmani text and available Malay, English and Indonesian
 * translations from Quran.com. The last valid verse is retained for offline display.
 */
final class WeeklyAyah {
    private static final String TAG = "TvHome.Ayah";
    private static final String API = "https://api.quran.com/api/v4/";
    private static final String KEY_DAY_INDEX = "day_index";
    private static final String KEY_LAST_ATTEMPT_DAY = "last_attempt_day";
    private static final String KEY_LAST_ATTEMPT_MS = "last_attempt_ms";
    static final long RETRY_COOLDOWN_MS = 30L * 60L * 1000L;
    private static final AtomicBoolean REFRESH_RUNNING = new AtomicBoolean(false);
    /** Short enough for two lines of Arabic and a few of Malay; read in order, one a day. */
    static final String[] VERSES = {
            "2:152", "94:5", "13:28", "2:153", "20:25", "2:45", "3:8", "94:6", "3:134", "7:23",
            "2:201", "93:5", "3:31", "40:60", "20:114", "2:156", "14:7", "4:28", "18:10", "17:24",
            "6:162", "10:62", "11:115", "15:99", "16:128", "19:96", "20:46", "23:118", "33:41", "47:7",
            "49:10", "50:16", "51:56", "55:13", "73:9", "76:9", "87:14", "93:3", "94:8", "96:1",
            "103:2", "108:1", "110:3", "112:1", "2:155", "3:92", "28:24", "31:18", "35:34", "42:19",
            "67:2", "9:129"};
    /** Abdullah Muhammad Basmeih (Malay), Saheeh International (English), Kemenag (Indonesian). */
    private static final int MALAY = 39, ENGLISH = 20, INDONESIAN = 33;

    /** The day's verse: Arabic, translations, and "Al-Baqarah 2:152". */
    static final class Ayah {
        final String arabic, malay, english, indonesian, reference;

        Ayah(String arabic, String malay, String english, String indonesian, String reference) {
            this.arabic = arabic;
            this.malay = malay;
            this.english = english;
            this.indonesian = indonesian != null ? indonesian : "";
            this.reference = reference;
        }

        Ayah(String arabic, String malay, String english, String reference) {
            this(arabic, malay, english, "", reference);
        }

        String translation(String lang) {
            if (AppLanguage.LANG_EN.equals(lang)) return firstNonEmpty(english, malay, indonesian);
            if (AppLanguage.LANG_ID.equals(lang)) return firstNonEmpty(indonesian, malay, english);
            return firstNonEmpty(malay, english, indonesian);
        }

        String translation(boolean inEnglish) {
            return inEnglish ? firstNonEmpty(english, malay, indonesian) : firstNonEmpty(malay, english, indonesian);
        }

        private static String firstNonEmpty(String... values) {
            for (String value : values) if (value != null && !value.trim().isEmpty()) return value;
            return "";
        }
    }

    /**
     * The owner's choice of translation, from the Wallpaper menu: Malay unless set to English. Its key is
     * not the English text's: one name for both, a boolean and a string, crashed Home on its first start.
     */
    static boolean english(Context ctx) {
        return prefs(ctx).getBoolean("show_english", false);
    }

    static void setEnglish(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean("show_english", on).apply();
    }

    /** Whether the owner shows the ayat on Home (Wallpaper menu → Text & ayat); shown unless hidden there. */
    static boolean shown(Context ctx) {
        return !prefs(ctx).getBoolean("hidden", false);
    }

    static void setShown(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean("hidden", !on).apply();
    }

    private WeeklyAyah() {}

    /** Days since 1970 in Western Indonesian time (WIB): the verse changes at local midnight. */
    static int day() {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"));
        return (int) ((c.getTimeInMillis() + c.getTimeZone().getOffset(c.getTimeInMillis())) / 86_400_000L);
    }

    static String keyFor(int day) {
        return VERSES[Math.floorMod(day, VERSES.length)];
    }

    /** Today's valid verse from storage, or null when today's verse is not cached. */
    static Ayah stored(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p.getInt(KEY_DAY_INDEX, Integer.MIN_VALUE) != day()
                || !keyFor(day()).equals(p.getString("key", null)) || !hasUsableContent(p)) return null;
        return read(p);
    }

    /** True when any valid verse is retained, even if it belongs to an earlier day. */
    static boolean hasCached(Context ctx) {
        return hasUsableContent(prefs(ctx));
    }

    /** Avoid creating a background thread on every Home minute tick while retry is cooling down. */
    static boolean shouldAttemptRefresh(Context ctx) {
        if (stored(ctx) != null) return false;
        SharedPreferences p = prefs(ctx);
        return isRetryDue(p.getInt(KEY_LAST_ATTEMPT_DAY, Integer.MIN_VALUE),
                p.getLong(KEY_LAST_ATTEMPT_MS, 0L), day(), System.currentTimeMillis());
    }
    private static boolean hasUsableContent(SharedPreferences p) {
        String arabic = p.getString("arabic", "");
        boolean hasTranslation = !p.getString("translation", "").trim().isEmpty()
                || !p.getString("text_english", "").trim().isEmpty()
                || !p.getString("text_indonesian", "").trim().isEmpty();
        return arabic != null && !arabic.trim().isEmpty() && hasTranslation;
    }

    static void clearCache(Context ctx) {
        prefs(ctx).edit().remove("key").remove(KEY_DAY_INDEX).remove("text_indonesian").apply();
    }

    /** The last verse kept, whatever day it was for: shown while today's is on its way. */
    static Ayah last(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (hasUsableContent(p)) {
            return read(p);
        }
        return new Ayah(
                "فَاذْكُرُونِي أَذْكُرْكُمْ وَاشْكُرُوا لِي وَلَا تَكْفُرُونِ",
                "Oleh itu ingatlah kamu kepada-Ku, supaya Aku membalas ingat kepada kamu; dan bersyukurlah kamu kepada-Ku dan janganlah kamu kufur.",
                "So remember Me; I will remember you. And be grateful to Me and do not deny Me.",
                "Maka ingatlah kepada-Ku, niscaya Aku ingat kepadamu. Bersyukurlah kepada-Ku, dan janganlah kamu ingkar kepada-Ku.",
                "Al-Baqarah 2:152"
        );
    }

    private static Ayah read(SharedPreferences p) {
        return new Ayah(p.getString("arabic", ""), p.getString("translation", ""), p.getString("text_english", ""),
                p.getString("text_indonesian", ""), p.getString("reference", ""));
    }

    /** Whether another refresh may run for the selected day after the persisted retry cooldown. */
    static boolean isRetryDue(int lastAttemptDay, long lastAttemptMs, int currentDay, long nowMs) {
        return lastAttemptDay != currentDay || lastAttemptMs <= 0L
                || nowMs - lastAttemptMs >= RETRY_COOLDOWN_MS;
    }

    /** Fetches today's verse. Network; never on the UI thread. */
    static Ayah refresh(Context ctx) {
        if (!REFRESH_RUNNING.compareAndSet(false, true)) return null;
        try {
            int dayIndex = day();
            String key = keyFor(dayIndex);
            SharedPreferences cache = prefs(ctx);
            long attemptTime = System.currentTimeMillis();
            if (!isRetryDue(cache.getInt(KEY_LAST_ATTEMPT_DAY, Integer.MIN_VALUE),
                    cache.getLong(KEY_LAST_ATTEMPT_MS, 0L), dayIndex, attemptTime)) return null;
            cache.edit().putInt(KEY_LAST_ATTEMPT_DAY, dayIndex).putLong(KEY_LAST_ATTEMPT_MS, attemptTime).apply();
            try {
                JSONObject v = new JSONObject(get(API + "verses/by_key/" + key + "?fields=text_uthmani&translations="
                        + MALAY + "," + ENGLISH + "," + INDONESIAN)).getJSONObject("verse");
                JSONArray trs = v.optJSONArray("translations");
                String malay = "", english = "", indonesian = "";
                for (int i = 0; trs != null && i < trs.length(); i++) {
                    JSONObject t = trs.getJSONObject(i);
                    String text = t.optString("text").replaceAll("<sup[^>]*>.*?</sup>", "").replaceAll("<[^>]+>", "").trim();
                    if (t.optInt("resource_id") == MALAY) malay = text;
                    else if (t.optInt("resource_id") == ENGLISH) english = text;
                    else if (t.optInt("resource_id") == INDONESIAN) indonesian = text;
                }
                String chapter = key.substring(0, key.indexOf(':'));
                String name = new JSONObject(get(API + "chapters/" + chapter + "?language=ms"))
                        .getJSONObject("chapter").optString("name_simple");
                String arabic = v.optString("text_uthmani", "").trim();
                if (arabic.isEmpty() || (malay.isEmpty() && english.isEmpty() && indonesian.isEmpty())) {
                    throw new IllegalStateException("Incomplete Quran verse payload for " + key);
                }
                if (name == null || name.trim().isEmpty()) name = "Surah";
                Ayah a = new Ayah(arabic, malay, english, indonesian, name + " " + key);
                cache.edit().putString("key", key).putInt(KEY_DAY_INDEX, dayIndex)
                        .putString("arabic", a.arabic).putString("translation", a.malay)
                        .putString("text_english", a.english).putString("text_indonesian", a.indonesian)
                        .putString("reference", a.reference).apply();
                return a;
            } catch (Exception e) {
                Log.w(TAG, "verse " + key + ": " + e.getMessage());
                return null;
            }
        } finally {
            REFRESH_RUNNING.set(false);
        }
    }
    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "DempoHome/1.0 (Android TV home screen)");
        try {
            if (c.getResponseCode() != 200) throw new IllegalStateException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) {
                    out.write(buf, 0, r);
                    if (out.size() > 256 * 1024) throw new IllegalStateException("response too large");
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("weekly_ayah", Context.MODE_PRIVATE);
    }
}
