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
        first.pause().stop().destroy();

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
        home.pause().stop().destroy();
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
