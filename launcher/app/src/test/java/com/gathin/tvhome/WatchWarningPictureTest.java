package com.gathin.tvhome;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowSettings;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.Calendar;

/**
 * Pictures for review: the watch-time warning as it first was (its own small screen in the top right, 330 dp,
 * with an OK button that takes the remote) next to the corner card that replaced it, both over Home.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class WatchWarningPictureTest {
    private static final File PICTURES = new File("build/test-results/testReleaseUnitTest/setup");

    @After
    public void clean() {
        CornerNotice.clear();
        ShadowSettings.setCanDrawOverlays(false);
    }

    @Test
    public void theFirstWarningAndTheCornerCardOverHome() throws Exception {
        PICTURES.mkdirs();
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        Context context = RuntimeEnvironment.getApplication();
        AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
        // Bedtime five minutes from now: the warning's own words, "5 menit lagi".
        Calendar soon = Calendar.getInstance();
        soon.add(Calendar.MINUTE, 5);
        WatchTimer.setBedtime(context, true);
        WatchTimer.setBedStart(context, soon.get(Calendar.HOUR_OF_DAY) * 60 + soon.get(Calendar.MINUTE));
        WatchTimer.setBedEnd(context, (soon.get(Calendar.HOUR_OF_DAY) * 60 + soon.get(Calendar.MINUTE) + 600) % 1440);

        ActivityController<HomeModesIntegrationTest.FocusReportingHome> home =
                Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        idle(1500);
        View homeView = home.get().getWindow().getDecorView();
        float d = context.getResources().getDisplayMetrics().density;

        ActivityController<WatchTimerActivity> first = Robolectric.buildActivity(WatchTimerActivity.class,
                new Intent(context, WatchTimerActivity.class)
                        .putExtra(WatchTimerActivity.EXTRA_MODE, WatchTimerActivity.MODE_WARN)).setup();
        idle(400);
        View card = first.get().getWindow().getDecorView().findViewWithTag("watch_timer_card");
        assertNotNull("the first warning card", card);
        int w = Math.round(330 * d);
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        card.layout(0, 0, w, card.getMeasuredHeight());
        Bitmap screen = over(homeView);
        Canvas canvas = new Canvas(screen);
        canvas.translate(1920 - Math.round(32 * d) - w, Math.round(32 * d));
        card.draw(canvas);
        save(screen, "watch-01-first-warning");

        // The very first warning (Glass TV Home, 18 December, before it was made small): a 440 dp card 40 dp
        // from the top and right, its title and reason, "5 menit lagi" large, and Tambah 15 menit / Oke.
        View v1 = firstWarning(first.get(), d);
        int w1 = Math.round(440 * d);
        v1.measure(View.MeasureSpec.makeMeasureSpec(w1, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        v1.layout(0, 0, w1, v1.getMeasuredHeight());
        screen = over(homeView);
        canvas = new Canvas(screen);
        canvas.translate(1920 - Math.round(40 * d) - w1, Math.round(40 * d));
        v1.draw(canvas);
        save(screen, "watch-00-very-first-warning");

        ShadowSettings.setCanDrawOverlays(true);
        assertTrue(CornerNotice.show(context, CornerNotice.WATCH_TIMER, R.drawable.ic_timer,
                LocaleContext.wrap(context).getString(R.string.watch_timer_soon), "5 menit lagi · Waktu tidur"));
        idle(400);
        View window = CornerNotice.windowForTests();
        int width = Math.round((CornerNotice.CARD_DP * 2 + CornerNotice.GAP_DP) * d);
        window.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        window.layout(0, 0, width, window.getMeasuredHeight());
        screen = over(homeView);
        canvas = new Canvas(screen);
        canvas.translate(1920 - Math.round(CornerNotice.RIGHT_DP * d) - width, Math.round(CornerNotice.TOP_DP * d));
        window.draw(canvas);
        save(screen, "watch-02-corner-card-now");
        first.pause().stop().destroy();
        home.pause().stop().destroy();
    }

    /** The first warning's card, built as its code built it on 18 December (commit cf30d063). */
    private static View firstWarning(android.app.Activity a, float d) {
        android.graphics.Typeface font = a.getResources().getFont(R.font.inter);
        android.widget.LinearLayout card = new android.widget.LinearLayout(a);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setPadding(px(24, d), px(20, d), px(24, d), px(20, d));
        card.setBackground(SettingsRows.panel(a, card, d));
        card.setClipToOutline(true);
        android.widget.LinearLayout head = new android.widget.LinearLayout(a);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.addView(SettingsRows.glyph(a, R.drawable.ic_timer), new android.widget.LinearLayout.LayoutParams(px(24, d), px(24, d)));
        android.widget.LinearLayout words = new android.widget.LinearLayout(a);
        words.setOrientation(android.widget.LinearLayout.VERTICAL);
        words.setPadding(px(12, d), 0, 0, 0);
        words.addView(text(a, a.getString(R.string.watch_timer_soon), TvUiTokens.SETTINGS_ROW_TITLE_SP, TvUiTokens.TEXT_PRIMARY, font, true));
        android.widget.TextView why = text(a, WatchTimerActivity.reason(a, WatchTimer.plan(a, System.currentTimeMillis()).reason),
                TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_SECONDARY, font, false);
        why.setPadding(0, px(3, d), 0, 0);
        words.addView(why);
        head.addView(words);
        card.addView(head);
        android.widget.TextView time = text(a, a.getResources().getQuantityString(R.plurals.watch_timer_minutes_left, 5, 5),
                34f, TvUiTokens.TEXT_PRIMARY, font, true);
        time.setPadding(0, px(10, d), 0, px(2, d));
        card.addView(time);
        android.widget.LinearLayout buttons = new android.widget.LinearLayout(a);
        buttons.setGravity(android.view.Gravity.END);
        buttons.setPadding(0, px(16, d), 0, 0);
        buttons.addView(button(a, a.getString(R.string.watch_timer_more, WatchTimer.EXTEND_MINUTES), R.drawable.ic_plus, font, d, false),
                new android.widget.LinearLayout.LayoutParams(-2, px(40, d)));
        android.widget.LinearLayout.LayoutParams okLp = new android.widget.LinearLayout.LayoutParams(-2, px(40, d));
        okLp.setMarginStart(px(10, d));
        buttons.addView(button(a, a.getString(R.string.watch_timer_ok), R.drawable.ic_check, font, d, true), okLp);
        card.addView(buttons, new android.widget.LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private static android.widget.TextView text(android.app.Activity a, String s, float sp, int color,
                                                android.graphics.Typeface font, boolean bold) {
        android.widget.TextView t = new android.widget.TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font, bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setIncludeFontPadding(false);
        return t;
    }

    private static android.widget.TextView button(android.app.Activity a, String label, int icon,
                                                  android.graphics.Typeface font, float d, boolean focused) {
        android.widget.TextView b = text(a, label, TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_PRIMARY, font, true);
        b.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.Drawable g = a.getDrawable(icon).mutate();
        g.setTint(TvUiTokens.TEXT_PRIMARY);
        g.setBounds(0, 0, px(16, d), px(16, d));
        b.setCompoundDrawablesRelative(g, null, null, null);
        b.setCompoundDrawablePadding(px(8, d));
        b.setPadding(px(18, d), 0, px(20, d), 0);
        b.setBackground(SettingsRows.capsule(a, d, TvUiTokens.NAV_ROW_RADIUS_DP));
        if (focused) {
            // The cursor was on Oke.
            android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
            ring.setCornerRadius(TvUiTokens.NAV_ROW_RADIUS_DP * d);
            ring.setColor(0x33FFFFFF);
            ring.setStroke(px(2, d), TvUiTokens.SETTINGS_CURSOR);
            b.setBackground(ring);
        }
        return b;
    }

    private static int px(float dp, float d) {
        return Math.round(dp * d);
    }

    private static Bitmap over(View home) {
        Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        canvas.scale(1920f / home.getWidth(), 1080f / home.getHeight());
        home.draw(canvas);
        return screen;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(PICTURES, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
    }
}
