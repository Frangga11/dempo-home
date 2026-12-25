package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.Calendar;

/**
 * The Ramadan card hangs from its capsule: as wide, on the same left edge, 5dp under it, and at least 5dp above
 * the Dock's glass in every phase of the day and with every Dock size. Pictures of it over Home, for review.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class RamadanCardScreensTest {
    private static final File PICTURES = new File("build/test-results/testReleaseUnitTest/setup");
    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;

    @After public void clean() {
        RamadanMode.clock = System::currentTimeMillis;
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void fourApps() throws Exception {
        everyPhaseFits(4);
    }

    @Test public void fiveApps() throws Exception {
        everyPhaseFits(5);
    }

    @Test public void sixApps() throws Exception {
        everyPhaseFits(6);
    }

    private void everyPhaseFits(int capacity) throws Exception {
        PICTURES.mkdirs();
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        Context context = RuntimeEnvironment.getApplication();
        AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
        for (int i = 0; i < 8; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
        }
        DockPreferences.save(context, DockPreferences.Orientation.HORIZONTAL, capacity);
        at(context, 20, 18);
        RamadanMode.setPreview(context, true, RamadanMode.now());
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        MainActivity home = controller.get();
        idle(1500);
        View homeView = home.getWindow().getDecorView();
        float d = home.getResources().getDisplayMetrics().density;
        if (capacity == 5) save(over(homeView), "ramadan-0-home");
        cursorSitsOnBeranda(home, "right after Home first starts");

        int[][] hours = {{20, 18}, {14, 0}, {18, 50}};
        String[] names = {"imsak", "berbuka", "selamat"};
        for (int i = 0; i < hours.length; i++) {
            at(context, hours[i][0], hours[i][1]);
            home.onRamadanSettingsChanged();
            idle(300);
            Bitmap screen = over(homeView);
            View pill = home.findViewById(R.id.ramadanPill);
            assertEquals(View.VISIBLE, pill.getVisibility());
            int[] p = new int[2];
            pill.getLocationOnScreen(p);
            int dock = home.dockGlassTopOnScreen();
            assertTrue("the Dock's glass is known", dock > 0);

            Dialog card = RamadanCard.show(home);
            assertNotNull(card);
            idle(400);
            WindowManager.LayoutParams at = card.getWindow().getAttributes();
            View panel = card.getWindow().getDecorView().findViewWithTag("ramadan.card");
            View row = panel.findViewWithTag("ramadan.correction");
            assertTrue("opens with no cursor on the row, " + names[i], panel.isFocused() && !row.isFocused());
            if (i > 0) {
                panel.dispatchKeyEvent(new android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_DPAD_DOWN));
                assertTrue("Down brings the cursor to the row", row.isFocused());
                row.dispatchKeyEvent(new android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_DPAD_UP));
                assertTrue("Up puts it away", panel.isFocused());
                if (i == 2) panel.dispatchKeyEvent(new android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_DPAD_DOWN));
                idle(500);
            }
            panel.measure(View.MeasureSpec.makeMeasureSpec(pill.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            panel.layout(0, 0, pill.getWidth(), panel.getMeasuredHeight());
            String where = capacity + " apps, " + names[i] + ": card " + at.y / d + "–"
                    + (at.y + panel.getHeight()) / d + "dp, width " + at.width / d + "dp, Dock at " + dock / d + "dp";
            System.out.println("RAMADAN " + where);
            Canvas canvas = new Canvas(screen);
            canvas.translate(at.x, at.y);
            panel.draw(canvas);
            save(screen, "ramadan-" + capacity + "-" + names[i]);

            assertEquals("as wide as the capsule, " + where, pill.getWidth(), at.width);
            assertEquals("on its left edge, " + where, p[0], at.x, 1f);
            assertEquals("5dp under it, " + where, p[1] + pill.getHeight() + Math.round(5 * d), at.y);
            assertTrue("5dp or more above the Dock, " + where,
                    at.y + panel.getHeight() <= dock - Math.round(RamadanCard.GAP_ABOVE_DOCK_DP * d));
            for (String tag : new String[]{"ramadan.title", "ramadan.day", "ramadan.countdown", "ramadan.next",
                    "ramadan.hijri", "ramadan.offset"}) {
                TextView text = panel.findViewWithTag(tag);
                if (text.getVisibility() != View.VISIBLE || !text.isShown() || text.getLayout() == null) continue;
                assertEquals(tag + " is not cut short, " + where, 0, text.getLayout().getEllipsisCount(0));
                assertTrue(tag + " fits its line, " + where, text.getLayout().getLineWidth(0)
                        <= text.getWidth() - text.getCompoundPaddingLeft() - text.getCompoundPaddingRight() + 1);
            }
            card.dismiss();
            idle(300);
        }
        if (capacity != 5) return;
        // The choice of date that the card's last row opens.
        home.showHijriOffsetDialog();
        idle(600);
        View sheet = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView()
                .findViewWithTag("settings.sheet");
        assertNotNull(sheet);
        int w = Math.round(SettingsSheet.LIST_WIDTH_DP * d);
        sheet.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        sheet.layout(0, 0, w, sheet.getMeasuredHeight());
        Bitmap screen = over(homeView);
        Canvas canvas = new Canvas(screen);
        canvas.translate((1920 - w) / 2f, (1080 - sheet.getHeight()) / 2f);
        sheet.draw(canvas);
        save(screen, "ramadan-9-date");
    }

    /** The focus shape is exactly Beranda's own rectangle, not where Beranda was before the header settled. */
    private static void cursorSitsOnBeranda(MainActivity home, String when) throws Exception {
        View beranda = home.findViewById(R.id.btnHome);
        assertTrue(when + ": Beranda has the focus", beranda.isFocused());
        java.lang.reflect.Field f = MainActivity.class.getDeclaredField("glider");
        f.setAccessible(true);
        Glider glider = (Glider) f.get(home);
        float[] shape = new float[5];
        assertTrue(when + ": the cursor shows", glider.copyVisualBounds(shape));
        int[] b = new int[2], g = new int[2];
        beranda.getLocationInWindow(b);
        glider.getLocationInWindow(g);
        float[] want = {b[0] - g[0], b[1] - g[1], b[0] - g[0] + beranda.getWidth(), b[1] - g[1] + beranda.getHeight()};
        for (int i = 0; i < 4; i++) assertEquals(when + ": edge " + i, want[i], shape[i], 1.5f);
    }

    /** That time of 23 December 2026 on this TV's own clock. */
    private static void at(Context context, int hour, int minute) {
        Calendar c = PrayerTimes.calendar(context);
        c.set(2026, Calendar.DECEMBER, 23, hour, minute, 5);
        long ms = c.getTimeInMillis();
        RamadanMode.clock = () -> ms;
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
