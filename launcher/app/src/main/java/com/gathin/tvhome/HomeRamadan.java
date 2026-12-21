package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.widget.TextView;

/**
 * The Ramadan capsule on Home, under Weather/AQI: the same glass, height, width and centred divider as the two
 * capsules above it. Left of the divider what comes next (Imsak or Berbuka, with its time where it fits),
 * right of it the countdown; from Maghrib to Isya the greeting alone, centred. It shows only on a Ramadan
 * fasting day, counts each second only while Home is in front and the capsule is on screen, and works out the
 * phase again once a minute or when a countdown ends.
 */
final class HomeRamadan {
    static final int GOLD = 0xFFFFC45A;

    private final MainActivity home;
    private final TextView pill;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private RamadanMode.State state;
    private boolean ticking;
    private long lastRefreshMs;
    private final Runnable tick = this::tickOnce;

    HomeRamadan(MainActivity home, TextView pill) {
        this.home = home;
        this.pill = pill;
    }

    TextView view() {
        return pill;
    }

    RamadanMode.State state() {
        return state;
    }

    boolean shown() {
        return pill != null && pill.getVisibility() == View.VISIBLE;
    }

    /** Works the state out again and shows or hides the capsule; true when it appeared or went away. */
    boolean refresh() {
        if (pill == null) return false;
        state = RamadanMode.current(home);
        lastRefreshMs = System.currentTimeMillis();
        boolean wasShown = shown();
        boolean show = state != null;
        if (show) render(lastRefreshMs);
        if (wasShown != show) {
            if (!show && pill.hasFocus()) home.focusAfterRamadanPillLeft();
            pill.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (show && ticking) schedule();
        return wasShown != show;
    }

    /** Home is in front: count each second while the capsule shows. */
    void start() {
        ticking = true;
        refresh();
        schedule();
    }

    /** Home went behind another app: nothing runs. */
    void stop() {
        ticking = false;
        handler.removeCallbacks(tick);
    }

    private void schedule() {
        handler.removeCallbacks(tick);
        if (!ticking || !shown()) return;
        long now = System.currentTimeMillis();
        handler.postDelayed(tick, 1000L - (now % 1000L) + 5L);
    }

    private void tickOnce() {
        if (!ticking || !shown()) return;
        long now = System.currentTimeMillis();
        boolean phaseOver = state == null || now >= state.phaseEndMs;
        if (phaseOver || now - lastRefreshMs >= 60_000L) {
            refresh();
        } else {
            render(now);
        }
        schedule();
    }

    private void render(long now) {
        if (state == null) return;
        boolean whole = state.phase == RamadanMode.Phase.BERBUKA;
        int gravity = (whole ? android.view.Gravity.CENTER : android.view.Gravity.START)
                | android.view.Gravity.CENTER_VERTICAL;
        if (pill.getGravity() != gravity) pill.setGravity(gravity);
        CharSequence text = text(home, state, now, pill);
        if (!text.toString().contentEquals(pill.getText())) pill.setText(text);
    }

    /**
     * The capsule's words. Before imsak and through the day: what comes next on the left of the divider, with
     * its time when that fits the half, and the countdown on the right. From Maghrib to Isya one centred line,
     * the greeting. {@code fitTo}, once laid out, decides whether the time fits beside the word.
     */
    static CharSequence text(Context context, RamadanMode.State state, long now, TextView fitTo) {
        float density = context.getResources().getDisplayMetrics().density;
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int glyph = sb.length();
        sb.append('\uFFFC');
        MoonSpan moon = new MoonSpan(context);
        sb.setSpan(moon, glyph, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (state.phase == RamadanMode.Phase.BERBUKA) {
            int start = sb.length();
            sb.append(context.getString(R.string.ramadan_pill_selamat));
            sb.setSpan(new ForegroundColorSpan(GOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return sb;
        }
        boolean sahur = state.phase == RamadanMode.Phase.SAHUR;
        String word = context.getString(sahur ? R.string.ramadan_card_imsak : R.string.ramadan_pill_berbuka_word);
        String withTime = context.getString(sahur ? R.string.ramadan_pill_imsak : R.string.ramadan_pill_berbuka,
                PrayerTimes.clock(context, sahur ? state.imsakMs : state.maghribMs));
        String left = fits(fitTo, withTime, moon.width(), density) ? withTime : word;
        int leftStart = sb.length();
        sb.append(left);
        sb.setSpan(new ForegroundColorSpan(0xFFFFFFFF), leftStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int divider = sb.length();
        sb.append('\uFFFC');
        sb.setSpan(new WeatherAirQuality.WeatherDividerSpan(density), divider, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int rightStart = sb.length();
        sb.append(RamadanMode.countdown(now, state.targetMs));
        sb.setSpan(new ForegroundColorSpan(GOLD), rightStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** Whether the moon and {@code words} fit the capsule's left half (SplitPillTextView's own measure). */
    static boolean fits(TextView pill, String words, int glyphWidth, float density) {
        if (pill == null || pill.getWidth() <= 0) return false;
        int inner = pill.getWidth() - pill.getPaddingLeft() - pill.getPaddingRight();
        int half = Math.round(inner / 2f) - Math.round(12f * density);
        return glyphWidth + pill.getPaint().measureText(words) <= half;
    }

    /** The crescent before the words, gold, centred on the line like the air quality glyph. */
    static final class MoonSpan extends ReplacementSpan {
        private final Drawable glyph;
        private final int size;
        private final int gap;

        MoonSpan(Context context) {
            float density = context.getResources().getDisplayMetrics().density;
            size = Math.round(16f * density);
            gap = Math.round(6f * density);
            glyph = context.getDrawable(R.drawable.wx_moon).mutate();
            glyph.setTint(GOLD);
            glyph.setBounds(0, 0, size, size);
        }

        int width() {
            return size + gap;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return size + gap;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                         int bottom, Paint paint) {
            canvas.save();
            canvas.translate(x, (top + bottom - size) / 2f);
            glyph.draw(canvas);
            canvas.restore();
        }
    }
}
