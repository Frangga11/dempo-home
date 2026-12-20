package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.WeakHashMap;

/**
 * The four standby widgets, in clear frosted glass ({@link StandbyGlass}) with white words and one soft gold
 * accent: Linear (a bar), Column (a panel at the side), Bentang (large, in the middle) and Compact (a card,
 * the only one with room for weather and air quality cards). Each is built from its own views; the layout
 * file keeps the original tree for the first frame and for the screensaver's fallback.
 */
final class StandbyWidgetLayoutController {
    static final String COMPACT = "compact";
    static final String LINEAR = "linear";
    static final String COLUMN = "column";
    static final String BENTANG = "bentang";
    /** How much smaller than Linear the other three shapes are drawn. */
    static final float SMALLER = 0.84f;
    /** The type size factor of the shape being built. */
    private static float textScale = 1f;

    /** The shape a TV starts with: the long bar low in the middle. */
    static final String DEFAULT_SHAPE = LINEAR;

    /** While the editor is open, the shape on show there: the minute's refresh keeps it, not the saved one. */
    static String previewShape;

    /** Saved positions are kept per shape, so changing shape never carries one shape's place to another. */
    static String xKey(String style) { return "widget_x_" + known(style); }
    static String yKey(String style) { return "widget_y_" + known(style); }

    static final int WHITE = 0xFFFFFFFF;
    static final int GOLD = 0xFFF2CF7A;
    private static final int[] PRAYER_INDEX = {0, 2, 3, 4, 5};

    /** The views each widget fills in, per container. */
    private static final WeakHashMap<LinearLayout, Parts> PARTS = new WeakHashMap<>();

    private StandbyWidgetLayoutController() { }

    /** Builds {@code style} into {@code content}, then fills it in. */
    static void apply(Context context, LinearLayout content, float density, String style) {
        if (context == null || content == null) return;
        String shape = known(style);
        // Column, Wide and Compact are drawn a size smaller than Linear: at full size they took too much of a
        // TV screen. Every length and every type size of the shape follows the one factor.
        float k = LINEAR.equals(shape) ? 1f : SMALLER;
        textScale = k;
        Parts p = new Parts(shape, density * k);
        content.removeAllViews();
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setClipToPadding(false);
        content.setClipChildren(false);
        switch (shape) {
            case LINEAR: buildLinear(context, content, p); break;
            case COLUMN: buildColumn(context, content, p); break;
            case BENTANG: buildBentang(context, content, p); break;
            default: buildCompact(context, content, p); break;
        }
        PARTS.put(content, p);
        bind(context, content, p);
    }

    /** Fills in times, dates, the countdown and weather, in the day's or the night's palette. */
    static void refreshPalette(View root, String style, float density) {
        if (root == null) return;
        if (previewShape != null) style = previewShape;
        View found = root.findViewById(R.id.nightstandContent);
        if (!(found instanceof LinearLayout)) return;
        LinearLayout content = (LinearLayout) found;
        Parts p = PARTS.get(content);
        if (p == null || !p.shape.equals(known(style))) {
            apply(root.getContext(), content, density, style);
            return;
        }
        textScale = LINEAR.equals(p.shape) ? 1f : SMALLER;
        bind(root.getContext(), content, p);
        // The original tree's views are gone from the widget; a caller that still looks them up finds none.
        if (root.findViewById(R.id.nightstandClock) == null && root.findViewById(R.id.nightstandPrayerSchedule) == null) {
            content.invalidate();
        }
    }

    /** Where a widget sits when it has never been moved: as fractions of the free room across and down. */
    static float[] defaultPosition(String style, float freeWidthPx, float density) {
        switch (known(style)) {
            case LINEAR: return new float[]{0.5f, 0.92f};
            case COLUMN: return new float[]{freeWidthPx <= 0 ? 1f : Math.max(0f, 1f - (42f * density) / freeWidthPx), 0.5f};
            case BENTANG: return new float[]{0.5f, 0.5f};
            default: return new float[]{freeWidthPx <= 0 ? 0f : Math.min(1f, (42f * density) / freeWidthPx), 0.5f};
        }
    }

    /**
     * As {@link #place}, now and again whenever the widget's size settles after a new shape was built, so a
     * shape never sits where the previous shape's size put it.
     */
    static void placeSettled(View content, SharedPreferences prefs, String style, float density) {
        if (content == null) return;
        content.post(() -> place(content, prefs, style, density));
        content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l == or - ol && b - t == ob - ot) return;
                v.removeOnLayoutChangeListener(this);
                if (previewShape == null) place(v, prefs, style, density);
            }
        });
    }

    /** Puts the widget where it was saved, or where its shape belongs. */
    static void place(View content, SharedPreferences prefs, String style, float density) {
        if (content == null || !(content.getParent() instanceof View)) return;
        View area = (View) content.getParent();
        float maxX = Math.max(0f, area.getWidth() - content.getWidth());
        float maxY = Math.max(0f, area.getHeight() - content.getHeight());
        float[] home = defaultPosition(style, maxX, density);
        float x = prefs == null ? home[0] : prefs.getFloat(xKey(style), home[0]);
        float y = prefs == null ? home[1] : prefs.getFloat(yKey(style), home[1]);
        content.setTranslationX(Math.max(0f, Math.min(1f, x)) * maxX);
        content.setTranslationY(Math.max(0f, Math.min(1f, y)) * maxY);
    }

    /** For pictures in tests only: null follows the clock. */
    static Boolean nightForPictures;

    static boolean isNight(Context context) {
        if (nightForPictures != null) return nightForPictures;
        int hour = PrayerTimes.calendar(context).get(Calendar.HOUR_OF_DAY);
        return hour >= 22 || hour < 6;
    }

    // ---- The four shapes --------------------------------------------------------------------------------

    /** A long bar: time and dates, the next prayer, the day's five prayers. */
    private static void buildLinear(Context c, LinearLayout root, Parts p) {
        float d = p.density;
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(d, 22), dp(d, 8), dp(d, 10), dp(d, 8));
        glass(root, p, 40, false);
        size(root, Math.min(dp(d, 880), screenWidth(c) - dp(d, 40)), dp(d, 78));

        p.clock = clock(c, 44f);
        root.addView(p.clock, wrap());
        root.addView(rule(c, d, true), ruleLp(d, true, 44, 11));
        LinearLayout dates = stack(c, Gravity.START);
        p.day = text(c, 14f, true);
        p.date = text(c, 12f, false);
        p.hijri = text(c, 11f, true);
        dates.addView(p.day);
        dates.addView(p.date, topGap(d, 2));
        dates.addView(p.hijri, topGap(d, 2));
        root.addView(dates, wrap());
        root.addView(rule(c, d, true), ruleLp(d, true, 44, 10));

        // The next prayer, in a lighter pane of its own.
        LinearLayout next = new LinearLayout(c);
        next.setGravity(Gravity.CENTER_VERTICAL);
        next.setPadding(dp(d, 10), 0, dp(d, 12), 0);
        glass(next, p, 18, true);
        p.mosque = mosque(c, d, 26);
        next.addView(p.mosque, new LinearLayout.LayoutParams(dp(d, 26), dp(d, 26)));
        LinearLayout words = stack(c, Gravity.START);
        p.nextName = text(c, 14f, true);
        p.nextIn = text(c, 12f, true);
        words.addView(p.nextName);
        words.addView(p.nextIn, topGap(d, 2));
        LinearLayout.LayoutParams wordsLp = new LinearLayout.LayoutParams(-2, -2);
        wordsLp.setMarginStart(dp(d, 8));
        next.addView(words, wordsLp);
        root.addView(next, new LinearLayout.LayoutParams(-2, dp(d, 54)));
        root.addView(rule(c, d, true), ruleLp(d, true, 44, 8));

        LinearLayout schedule = scheduleRow(c, p, 12f, 18f, 0, 54);
        root.addView(schedule, new LinearLayout.LayoutParams(0, -1, 1f));
    }

    /** A panel at the side: time and dates, the countdown, the prayers one under the other, the weather. */
    private static void buildColumn(Context c, LinearLayout root, Parts p) {
        float d = p.density;
        root.setPadding(dp(d, 14), dp(d, 12), dp(d, 14), dp(d, 10));
        glass(root, p, 24, false);
        size(root, dp(d, 300), -2);

        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        p.clock = clock(c, 42f);
        header.addView(p.clock, wrap());
        header.addView(rule(c, d, true), ruleLp(d, true, 44, 10));
        LinearLayout dates = stack(c, Gravity.START);
        p.day = text(c, 14f, true);
        p.date = text(c, 11.5f, false);
        p.hijri = text(c, 10.5f, true);
        dates.addView(p.day);
        dates.addView(p.date, topGap(d, 2));
        dates.addView(p.hijri, topGap(d, 2));
        header.addView(dates, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        root.addView(diamond(c, d), diamondLp(d, 180, 7, 7));

        root.addView(countdownPane(c, p, 13.5f, 20), new LinearLayout.LayoutParams(-1, dp(d, 38)));

        LinearLayout list = stack(c, Gravity.CENTER);
        for (int i = 0; i < 5; i++) {
            LinearLayout line = new LinearLayout(c);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(d, 13), 0, dp(d, 13), 0);
            p.labels[i] = text(c, 15f, false);
            p.times[i] = text(c, 15.5f, true);
            line.addView(p.labels[i], new LinearLayout.LayoutParams(0, -2, 1f));
            line.addView(p.times[i], wrap());
            p.cells[i] = line;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(d, 30));
            lp.topMargin = dp(d, i == 0 ? 6 : 2);
            list.addView(line, lp);
        }
        root.addView(list, new LinearLayout.LayoutParams(-1, -2));
        p.weather = text(c, 11.5f, false);
        p.weather.setGravity(Gravity.CENTER);
        root.addView(p.weather, topGap(d, 8));
    }

    /** Large in the middle: the time over a glass band of the five prayers, and the countdown under it. */
    private static void buildBentang(Context c, LinearLayout root, Parts p) {
        float d = p.density;
        root.setPadding(dp(d, 8), dp(d, 8), dp(d, 8), dp(d, 8));
        root.setElevation(0f);
        size(root, Math.min(dp(d, 620), screenWidth(c) - dp(d, 40)), -2);
        // No glass panel, but a soft shade with no edges sits behind the words, so they stay sharp and readable
        // over a bright picture (a white wall, a sky) as well as a dark one.
        root.setBackground(new SoftShade());

        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER);
        p.clock = clock(c, 92f);
        header.addView(p.clock, wrap());
        header.addView(rule(c, d, true), ruleLp(d, true, 84, 18));
        LinearLayout dates = stack(c, Gravity.START);
        p.day = text(c, 14f, true);
        p.day.setLetterSpacing(0.16f);
        p.date = text(c, 18f, true);
        p.hijri = text(c, 15f, true);
        p.weather = text(c, 12.5f, false);
        dates.addView(p.day);
        dates.addView(p.date, topGap(d, 4));
        dates.addView(p.hijri, topGap(d, 4));
        dates.addView(p.weather, topGap(d, 4));
        header.addView(dates, wrap());
        // No glass behind the time here: a deeper shadow keeps it clear over a light sky too.
        // A close, dark shadow: it outlines each letter instead of blurring it.
        for (TextView open : new TextView[]{p.clock, p.day, p.date, p.hijri, p.weather}) {
            open.setShadowLayer(2.5f * d, 0f, 1f * d, 0xD9000000);
        }
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        root.addView(diamond(c, d), diamondLp(d, 300, 8, 12));

        LinearLayout band = scheduleRow(c, p, 14f, 24f, 4, 62);
        band.setPadding(dp(d, 10), dp(d, 6), dp(d, 10), dp(d, 6));
        glass(band, p, 28, false);
        root.addView(band, new LinearLayout.LayoutParams(-1, dp(d, 76)));

        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER);
        p.mosque = mosque(c, d, 28);
        line.addView(p.mosque, new LinearLayout.LayoutParams(dp(d, 28), dp(d, 28)));
        p.countdown = text(c, 19f, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(d, 10));
        line.addView(p.countdown, lp);
        p.countdown.setShadowLayer(2.5f * d, 0f, 1f * d, 0xD9000000);
        root.addView(line, topGap(d, 12));
    }

    /** A card for a corner: countdown, dates, time, weather and air quality, the day's prayers. */
    private static void buildCompact(Context c, LinearLayout root, Parts p) {
        float d = p.density;
        root.setPadding(dp(d, 12), dp(d, 12), dp(d, 12), dp(d, 10));
        glass(root, p, 24, false);
        size(root, dp(d, 290), -2);

        root.addView(countdownPane(c, p, 12.5f, 17), new LinearLayout.LayoutParams(-1, dp(d, 34)));
        p.date = text(c, 13f, true);
        p.date.setGravity(Gravity.CENTER);
        root.addView(p.date, topGap(d, 8));
        p.hijri = text(c, 11f, true);
        p.hijri.setGravity(Gravity.CENTER);
        root.addView(p.hijri, topGap(d, 3));
        p.clock = clock(c, 54f);
        p.clock.setGravity(Gravity.CENTER);
        root.addView(p.clock, topGap(d, 2));

        LinearLayout metrics = new LinearLayout(c);
        p.weather = text(c, 13f, true);
        p.aqi = text(c, 13f, true);
        for (TextView metric : new TextView[]{p.weather, p.aqi}) {
            metric.setGravity(Gravity.CENTER);
            metric.setPadding(dp(d, 6), 0, dp(d, 6), 0);
            glass(metric, p, 16, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(d, 36), 1f);
            if (metrics.getChildCount() > 0) lp.setMarginStart(dp(d, 6));
            metrics.addView(metric, lp);
        }
        root.addView(metrics, topGap(d, 8));

        TextView title = text(c, 11.5f, true);
        title.setText(R.string.standby_prayer_schedule_title);
        title.setGravity(Gravity.CENTER);
        p.extra.add(title);
        root.addView(title, topGap(d, 9));
        root.addView(scheduleRow(c, p, 10.5f, 13.5f, 0, 40), new LinearLayout.LayoutParams(-1, dp(d, 42)));
    }

    // ---- Filling in -------------------------------------------------------------------------------------

    private static void bind(Context c, LinearLayout content, Parts p) {
        boolean night = isNight(c);
        boolean english = AppLanguage.LANG_EN.equals(AppLanguage.getLanguage(c));
        Locale locale = english ? Locale.US : new Locale("id", "ID");
        Calendar now = PrayerTimes.calendar(c);
        int white = night ? 0xB3FFFFFF : WHITE;
        int soft = night ? 0x80FFFFFF : 0xD9FFFFFF;
        int gold = night ? 0x99F2CF7A : GOLD;

        if (p.clock != null) p.clock.setTextColor(white);
        SimpleDateFormat dayName = new SimpleDateFormat("EEEE", locale);
        SimpleDateFormat dateName = new SimpleDateFormat("d MMMM yyyy", locale);
        dayName.setTimeZone(now.getTimeZone());
        dateName.setTimeZone(now.getTimeZone());
        String day = dayName.format(now.getTime());
        if (p.day != null) {
            p.day.setText(BENTANG.equals(p.shape) ? day.toUpperCase(locale) : day);
            p.day.setTextColor(white);
        }
        if (p.date != null) {
            String date = dateName.format(now.getTime());
            if (BENTANG.equals(p.shape)) date = date.toUpperCase(locale);
            if (COMPACT.equals(p.shape)) date = day + ", " + date;
            p.date.setText(date);
            p.date.setTextColor(COMPACT.equals(p.shape) ? white : soft);
        }
        if (p.hijri != null) {
            p.hijri.setText(PrayerTimes.getHijriDate(c));
            p.hijri.setTextColor(gold);
        }

        // Today's five prayers, and which one comes next: one reckoning for the countdown and the highlight.
        PrayerTimes.Day today = PrayerTimes.day(c, null, now);
        String[] names = english ? new String[]{"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"}
                : new String[]{"Subuh", "Dzuhur", "Ashar", "Maghrib", "Isya"};
        int minuteNow = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int next = -1;
        int wait = 0;
        for (int i = 0; today != null && i < 5; i++) {
            int at = today.minutes[PRAYER_INDEX[i]];
            if (at >= minuteNow) {
                next = i;
                wait = at - minuteNow;
                break;
            }
        }
        if (next < 0 && today != null) {  // after Isya: tomorrow's Subuh
            Calendar tomorrow = (Calendar) now.clone();
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            PrayerTimes.Day after = PrayerTimes.day(c, null, tomorrow);
            int subuh = (after != null ? after : today).minutes[0];
            next = 0;
            wait = subuh + 1440 - minuteNow;
        }
        for (int i = 0; i < 5; i++) {
            if (p.labels[i] != null) {
                p.labels[i].setText(names[i]);
                p.labels[i].setTextColor(i == next ? white : soft);
            }
            if (p.times[i] != null) {
                p.times[i].setText(today == null ? "—" : clockText(today.minutes[PRAYER_INDEX[i]]));
                p.times[i].setTextColor(white);
            }
            if (p.cells[i] != null) {
                if (i == next) {
                    StandbyGlass pane = new StandbyGlass(p.cells[i], dp(p.density, 16), p.density, true);
                    pane.setNight(night);
                    p.cells[i].setBackground(pane);
                } else {
                    p.cells[i].setBackground(null);
                }
            }
        }
        String name = next < 0 ? "—" : names[next];
        String in = next < 0 ? "" : duration(c, wait);
        String inWord = c.getString(R.string.standby_in);
        if (p.nextName != null) {
            p.nextName.setText(name);
            p.nextName.setTextColor(white);
        }
        if (p.nextIn != null) p.nextIn.setText(phrase(inWord + " ", in, soft, gold, wait == 0));
        if (p.countdown != null) p.countdown.setText(phrase(name + " " + inWord + " ", in, white, gold, wait == 0));
        if (p.mosque != null) p.mosque.setColorFilter(white);

        // Weather and air quality, where the widget has room for them.
        WeatherAirQuality.FullWeather weather = WeatherAirQuality.getFullWeather(c);
        if (p.weather != null) {
            String sky = weather != null && weather.weatherAvailable ? weather.temp + "°" : "—";
            String icon = weather != null && weather.weatherAvailable && weather.icon != null ? weather.icon + "  " : "";
            String air = weather != null && weather.aqiAvailable
                    ? "AQI " + weather.aqi + " · " + WeatherAirQuality.getShortAqiStatus(weather.aqi, english) : "";
            if (COMPACT.equals(p.shape)) {
                p.weather.setText(icon + sky);
                if (p.aqi != null) p.aqi.setText(air.isEmpty() ? "AQI —" : air);
            } else {
                p.weather.setText(icon + sky + (air.isEmpty() ? "" : "   " + air));
            }
            p.weather.setTextColor(soft);
            if (p.aqi != null) p.aqi.setTextColor(soft);
        }
        for (TextView extra : p.extra) extra.setTextColor(white);
        for (StandbyGlass pane : p.panes) pane.setNight(night);
        content.invalidate();
    }

    /** "dalam 1 jam 18 menit", with the length in gold; "sekarang" when it is time. */
    private static CharSequence phrase(String lead, String length, int leadColor, int gold, boolean now) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (!now) {
            text.append(lead);
            text.setSpan(new ForegroundColorSpan(leadColor), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int start = text.length();
        text.append(length);
        text.setSpan(new ForegroundColorSpan(gold), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** 78 minutes → "1 jam 18 menit"; 60 → "1 jam"; 0 → "sekarang". */
    static String duration(Context c, int minutes) {
        if (minutes <= 0) return c.getString(R.string.standby_now);
        int hours = minutes / 60, rest = minutes % 60;
        if (hours == 0) return c.getString(R.string.standby_minutes, rest);
        if (rest == 0) return c.getString(R.string.standby_hours, hours);
        return c.getString(R.string.standby_hours, hours) + " " + c.getString(R.string.standby_minutes, rest);
    }

    private static String clockText(int minuteOfDay) {
        if (minuteOfDay < 0 || minuteOfDay >= 1440) return "—";
        return String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    // ---- Pieces -----------------------------------------------------------------------------------------

    private static LinearLayout countdownPane(Context c, Parts p, float sp, int radiusDp) {
        float d = p.density;
        LinearLayout pane = new LinearLayout(c);
        pane.setGravity(Gravity.CENTER);
        pane.setPadding(dp(d, 12), 0, dp(d, 12), 0);
        glass(pane, p, radiusDp, true);
        p.mosque = mosque(c, d, sp * 1.6f);
        int icon = dp(d, sp * 1.6f);
        pane.addView(p.mosque, new LinearLayout.LayoutParams(icon, icon));
        p.countdown = text(c, sp, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(d, 10));
        pane.addView(p.countdown, lp);
        return pane;
    }

    /** Five cells side by side, a fine line between them; the next prayer's cell gets a pane. */
    private static LinearLayout scheduleRow(Context c, Parts p, float labelSp, float timeSp, int padDp, int cellDp) {
        float d = p.density;
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 5; i++) {
            if (i > 0) row.addView(rule(c, d, true), ruleLp(d, true, Math.round(cellDp * 0.45f), 1));
            LinearLayout cell = stack(c, Gravity.CENTER);
            cell.setPadding(dp(d, padDp), 0, dp(d, padDp), 0);
            p.labels[i] = text(c, labelSp, true);
            p.times[i] = text(c, timeSp, true);
            p.labels[i].setGravity(Gravity.CENTER);
            p.times[i].setGravity(Gravity.CENTER);
            cell.addView(p.labels[i], new LinearLayout.LayoutParams(-1, -2));
            cell.addView(p.times[i], topGap(d, 2));
            p.cells[i] = cell;
            row.addView(cell, new LinearLayout.LayoutParams(0, dp(d, cellDp), 1f));
        }
        return row;
    }

    /**
     * A dark glow shaped to the widget (an ellipse that fades to nothing exactly at its edges), so it has no edge
     * or corner of its own: only the words over a bright picture look darker around them.
     */
    static final class SoftShade extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        @Override protected void onBoundsChange(android.graphics.Rect bounds) {
            float r = Math.max(1f, bounds.width() / 2f);
            paint.setShader(new android.graphics.RadialGradient(bounds.exactCenterX(), bounds.exactCenterY(), r,
                    new int[]{0x99000000, 0x80000000, 0x4D000000, 0x00000000}, new float[]{0f, 0.5f, 0.8f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            if (b.isEmpty()) return;
            canvas.save();
            canvas.scale(1f, b.height() / (float) b.width(), b.exactCenterX(), b.exactCenterY());
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), b.width() / 2f, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }

        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static void glass(View view, Parts p, int radiusDp, boolean inner) {
        StandbyGlass pane = new StandbyGlass(view, dp(p.density, radiusDp), p.density, inner);
        view.setBackground(pane);
        p.panes.add(pane);
        if (!inner) view.setElevation(8f * p.density);
    }

    private static TextClock clock(Context c, float sp) {
        TextClock clock = new TextClock(c);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        style(c, clock, sp, true);
        clock.setLetterSpacing(-0.03f);
        clock.setShadowLayer(sp * 0.12f * c.getResources().getDisplayMetrics().density, 0f,
                sp * 0.03f * c.getResources().getDisplayMetrics().density, 0x59000000);
        return clock;
    }

    private static TextView text(Context c, float sp, boolean bold) {
        TextView text = new TextView(c);
        style(c, text, sp, bold);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return text;
    }

    private static void style(Context c, TextView text, float sp, boolean bold) {
        float d = c.getResources().getDisplayMetrics().density;
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * textScale);
        text.setTextColor(WHITE);
        text.setIncludeFontPadding(false);
        Typeface inter = c.getResources().getFont(R.font.inter);
        text.setTypeface(inter, bold ? Typeface.BOLD : Typeface.NORMAL);
        text.setShadowLayer(2.2f * d, 0f, 0.8f * d, 0x66000000);
    }

    private static ImageView mosque(Context c, float d, float sizeDp) {
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_mosque);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return icon;
    }

    private static View rule(Context c, float d, boolean vertical) {
        View rule = new View(c);
        GradientDrawable line = new GradientDrawable(vertical ? GradientDrawable.Orientation.TOP_BOTTOM
                : GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x00FFFFFF, 0x99FFFFFF, 0x00FFFFFF});
        rule.setBackground(line);
        return rule;
    }

    private static LinearLayout.LayoutParams ruleLp(float d, boolean vertical, int lengthDp, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, dp(d, 1.2f)), dp(d, lengthDp));
        lp.setMarginStart(dp(d, marginDp));
        lp.setMarginEnd(dp(d, marginDp));
        return lp;
    }

    /** A fine line with a small diamond in its middle. */
    private static View diamond(Context c, float d) {
        View view = new View(c);
        view.setBackground(new DiamondRule(d));
        return view;
    }

    private static LinearLayout.LayoutParams diamondLp(float d, int widthDp, int topDp, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(d, widthDp), dp(d, 9));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(d, topDp);
        lp.bottomMargin = dp(d, bottomDp);
        return lp;
    }

    private static LinearLayout stack(Context c, int gravity) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(gravity | Gravity.CENTER_VERTICAL);
        return v;
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams topGap(float d, int dpGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(d, dpGap);
        return lp;
    }

    private static void size(View v, int width, int height) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp == null) lp = new FrameLayout.LayoutParams(width, height);
        lp.width = width;
        lp.height = height;
        v.setLayoutParams(lp);
    }

    private static int screenWidth(Context c) {
        return c.getResources().getDisplayMetrics().widthPixels;
    }

    private static String known(String style) {
        if (LINEAR.equals(style) || COLUMN.equals(style) || BENTANG.equals(style)) return style;
        return COMPACT;
    }

    private static int dp(float d, float value) { return Math.round(d * value); }

    private static final class Parts {
        final String shape;
        final float density;
        TextView clock, day, date, hijri, weather, aqi, nextName, nextIn, countdown;
        ImageView mosque;
        final TextView[] labels = new TextView[5];
        final TextView[] times = new TextView[5];
        final View[] cells = new View[5];
        final java.util.List<TextView> extra = new java.util.ArrayList<>();
        final java.util.List<StandbyGlass> panes = new java.util.ArrayList<>();

        Parts(String shape, float density) {
            this.shape = shape;
            this.density = density;
        }
    }

    /** A thin white line that fades at its ends, with a small diamond in the middle. */
    private static final class DiamondRule extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path diamond = new Path();
        private final float density;

        DiamondRule(float density) {
            this.density = density;
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float cy = b.exactCenterY(), cx = b.exactCenterX(), gap = 9f * density, half = 3.6f * density;
            paint.setStrokeWidth(Math.max(1f, 1.2f * density));
            paint.setShader(new android.graphics.LinearGradient(b.left, 0, cx - gap, 0, 0x00FFFFFF, 0xB3FFFFFF,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawLine(b.left, cy, cx - gap, cy, paint);
            paint.setShader(new android.graphics.LinearGradient(cx + gap, 0, b.right, 0, 0xB3FFFFFF, 0x00FFFFFF,
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawLine(cx + gap, cy, b.right, cy, paint);
            paint.setShader(null);
            paint.setColor(0xE6FFFFFF);
            diamond.reset();
            diamond.moveTo(cx, cy - half);
            diamond.lineTo(cx + half, cy);
            diamond.lineTo(cx, cy + half);
            diamond.lineTo(cx - half, cy);
            diamond.close();
            canvas.drawPath(diamond, paint);
        }

        @Override public void setAlpha(int alpha) { }

        @Override public void setColorFilter(ColorFilter colorFilter) { }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
