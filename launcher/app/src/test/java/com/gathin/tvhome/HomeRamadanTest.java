package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;

/**
 * The Ramadan capsule on a 960×540dp TV: the same size, glass and left edge as Weather/AQI, 4dp under it; the
 * remote moves through it in the agreed order; OK opens the card with −1 / +1 for the Hijri date; and the
 * wallpaper caption steps aside while Now Playing shows.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class HomeRamadanTest {
    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;
    private float density;

    @Before public void launch() {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 8; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            Shadows.shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            try {
                Shadows.shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
        // Noon in WIB, whatever the hour the tests run at: from Maghrib to Isya the capsule is one greeting, undivided.
        long wib = 7 * 3_600_000L, day = 86_400_000L;
        long noon = Math.floorDiv(System.currentTimeMillis() + wib, day) * day - wib + 12 * 3_600_000L;
        RamadanMode.clock = () -> noon;
        RamadanMode.setPreview(context, true, noon);
        ShadowDialog.reset();
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        density = home.getResources().getDisplayMetrics().density;
        frames(80);
    }

    @After public void close() {
        if (controller != null) controller.pause().stop().destroy();
        RamadanMode.clock = System::currentTimeMillis;
    }

    @Test public void capsuleIsTheSameAsTheTwoAboveIt() {
        View pill = home.findViewById(R.id.ramadanPill);
        View weather = home.findViewById(R.id.weatherAirQuality);
        View location = home.findViewById(R.id.locationPill);
        assertEquals(View.VISIBLE, pill.getVisibility());
        assertTrue("shown on screen", pill.isShown() && pill.getWidth() > 0);
        assertEquals(weather.getWidth(), pill.getWidth());
        assertEquals(location.getWidth(), pill.getWidth());
        assertEquals(weather.getHeight(), pill.getHeight());
        assertEquals(Math.round(30 * density), pill.getHeight());
        Rect p = rect(pill), w = rect(weather);
        assertEquals(w.left, p.left);
        assertEquals(w.bottom + Math.round(4 * density), p.top);
        assertEquals(weather.getBackground().getClass(), pill.getBackground().getClass());
        assertTrue("the divider sits on the capsule's centre",
                SplitPillTextView.dividerIndex(((TextView) pill).getText()) >= 0);
        assertEquals("the countdown is white, like the capsules above", 0, ((android.text.Spanned)
                ((TextView) pill).getText()).getSpans(0, ((TextView) pill).length(),
                android.text.style.ForegroundColorSpan.class).length);
    }

    @Test public void capsuleLeavesRoomAboveTheDock() {
        Rect p = rect(home.findViewById(R.id.ramadanPill));
        View dock = home.findViewById(R.id.gridWrap);
        assertTrue("capsule " + p + " stays above the apps " + rect(dock), p.bottom <= rect(dock).top + 1);
        View hero = home.findViewById(R.id.heroShelf);
        if (hero.isShown() && hero.getHeight() > 0 && hero.getAlpha() > 0.05f) {
            Rect h = rect(hero);
            assertTrue("16dp at least between the capsule " + p + " and the wallpaper caption " + h,
                    h.top - p.bottom >= Math.round(16 * density));
        }
    }

    @Test public void remoteMovesThroughTheCapsule() {
        View weather = home.findViewById(R.id.weatherAirQuality);
        View pill = home.findViewById(R.id.ramadanPill);
        assertTrue(weather.requestFocus());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("Weather ▼", pill, focused());
        press(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("Ramadan ▲", weather, focused());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("Ramadan ►", home.findViewById(R.id.btnHome), focused());
        assertTrue(pill.requestFocus());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        View now = focused();
        assertNotNull(now);
        assertTrue("Ramadan ▼ reaches the apps, got " + now, isInside(now, home.findViewById(R.id.gridWrap)));
    }

    @Test public void okOpensTheCardWithTheHijriCorrection() {
        View pill = home.findViewById(R.id.ramadanPill);
        assertTrue(pill.requestFocus());
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        Dialog card = ShadowDialog.getLatestDialog();
        assertNotNull("the card opens", card);
        assertTrue(card.isShowing());
        View decor = card.getWindow().getDecorView();
        TextView hijri = decor.findViewWithTag("ramadan.hijri");
        assertNotNull(hijri);
        assertNotNull(decor.findViewWithTag("ramadan.countdown"));
        assertEquals("the switch lives in Settings only", null, decor.findViewWithTag("ramadan.settings"));
        assertEquals(0, RamadanMode.hijriOffset(home));
        View row = decor.findViewWithTag("ramadan.correction");
        assertNotNull(row);
        row.performClick();
        frames(10);
        Dialog choice = ShadowDialog.getLatestDialog();
        assertTrue("the row opens the choice of date", choice != card && choice.isShowing());
        View ahead = choice.getWindow().getDecorView().findViewWithTag("hijri.offset.1");
        assertNotNull(ahead);
        ahead.performClick();
        frames(10);
        assertEquals(1, RamadanMode.hijriOffset(home));
        choice.dismiss();
        card.dismiss();
        frames(10);
        assertEquals("back to the capsule", pill, focused());
    }

    @Test public void wallpaperCaptionStepsAsideForNowPlaying() throws Exception {
        ViewGroup caption = home.findViewById(R.id.heroShelf);
        View card = home.findViewById(R.id.nowPlayingCard);
        Method yield = MainActivity.class.getDeclaredMethod("applyHeroYieldToNowPlaying");
        yield.setAccessible(true);
        holdNowPlaying();
        card.setVisibility(View.VISIBLE);
        yield.invoke(home);
        frames(20);
        for (int i = 0; i < caption.getChildCount(); i++) assertEquals(0f, caption.getChildAt(i).getAlpha(), 0.01f);
        card.setVisibility(View.GONE);
        yield.invoke(home);
        frames(20);
        for (int i = 0; i < caption.getChildCount(); i++) assertEquals(1f, caption.getChildAt(i).getAlpha(), 0.01f);
    }

    /** What the check for music does when it finds none: the card goes and the caption comes back. */
    @Test public void captionComesBackWhenTheMusicEnds() throws Exception {
        ViewGroup caption = home.findViewById(R.id.heroShelf);
        View card = home.findViewById(R.id.nowPlayingCard);
        holdNowPlaying();
        for (int i = 0; i < caption.getChildCount(); i++) caption.getChildAt(i).setAlpha(0f);
        card.setVisibility(View.VISIBLE);
        Method update = MainActivity.class.getDeclaredMethod("updateNowPlayingUi", NowPlayingManager.MediaInfo.class);
        update.setAccessible(true);
        update.invoke(home, new NowPlayingManager.MediaInfo(false, "", "", "", "", null, null));
        frames(40);
        assertEquals(View.GONE, card.getVisibility());
        for (int i = 0; i < caption.getChildCount(); i++) assertEquals(1f, caption.getChildAt(i).getAlpha(), 0.01f);
    }

    @Test public void switchedOffTheCapsuleGoes() {
        home.setRamadanModeEnabled(false);
        frames(4);
        assertEquals(View.GONE, home.findViewById(R.id.ramadanPill).getVisibility());
        home.setRamadanModeEnabled(true);
        frames(4);
        assertEquals(View.VISIBLE, home.findViewById(R.id.ramadanPill).getVisibility());
    }

    /**
     * The tallest the left column gets: Ramadan and Now Playing together. Nothing overlaps, the apps' tray keeps
     * its place, and the row of apps that opens under the Dock is still whole on screen.
     */
    @Test public void tallestStackStillLeavesTheAppsWhole() throws Exception {
        View dockCard = firstDockCard();
        int trayBefore = rect(dockCard).top;
        holdNowPlaying();
        View card = home.findViewById(R.id.nowPlayingCard);
        ((TextView) home.findViewById(R.id.cardTitle)).setText("Judul lagu yang cukup panjang");
        ((TextView) home.findViewById(R.id.cardSubtitle)).setText("Penyanyi");
        card.setVisibility(View.VISIBLE);
        card.setAlpha(1f);
        frames(20);
        Rect pill = rect(home.findViewById(R.id.ramadanPill));
        Rect playing = rect(card);
        assertTrue("Now Playing " + playing + " sits under the capsule " + pill, playing.top >= pill.bottom);
        assertEquals("the apps' tray does not move", trayBefore, rect(firstDockCard()).top);
        assertTrue("Now Playing " + playing + " ends above the apps " + rect(firstDockCard()),
                playing.bottom + Math.round(16 * density) <= rect(firstDockCard()).top);

        // Into the Dock, then down into the row under it: every focused app fully visible.
        assertTrue(home.findViewById(R.id.btnHome).requestFocus());
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        View app = focused();
        assertNotNull(app);
        Rect seen = new Rect();
        assertTrue("the app under the Dock is on screen", app.getGlobalVisibleRect(seen));
        // A focused app is drawn larger; whole means none of that drawn size is clipped away.
        float scaleX = 1f, scaleY = 1f;
        for (Object v = app; v instanceof View; v = ((View) v).getParent()) {
            scaleX *= ((View) v).getScaleX();
            scaleY *= ((View) v).getScaleY();
        }
        assertTrue("the app under the Dock is whole, not cut: " + seen + " for " + app.getWidth() + "x"
                        + app.getHeight() + " at " + scaleX + "x",
                seen.width() >= Math.round(app.getWidth() * scaleX) - 2
                        && seen.height() >= Math.round(app.getHeight() * scaleY) - 2);
    }

    // ---- helpers ----

    private static long at(String date, String time) {
        return java.time.LocalDateTime.parse(date + "T" + time).atZone(java.time.ZoneId.of("Asia/Jakarta"))
                .toInstant().toEpochMilli();
    }

    private static long[] day(String date) {
        return new long[]{at(date, "04:50"), at(date, "06:05"), at(date, "12:14"), at(date, "15:24"),
                at(date, "18:21"), at(date, "19:31")};
    }

    private View firstDockCard() throws Exception {
        Field f = MainActivity.class.getDeclaredField("dockRecycler");
        f.setAccessible(true);
        ViewGroup dock = (ViewGroup) f.get(home);
        assertTrue("the Dock has apps", dock.getChildCount() > 0);
        View card = dock.getChildAt(0).findViewById(R.id.card);
        return card != null ? card : dock.getChildAt(0);
    }

    private View focused() {
        return home.getWindow().getDecorView().findFocus();
    }

    private void press(int code) {
        leaveTouchMode();
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        frames(20);
    }

    private Rect rect(View v) {
        int[] at = new int[2];
        v.getLocationInWindow(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    private static boolean isInside(View v, View container) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (p == container) return true;
        return false;
    }

    /**
     * Home checks for music on a real background thread. Its answer, "none", can arrive in the middle of a test and
     * put away the card the test has just shown; which test it hits is chance. Stop listening and checking first.
     */
    private void holdNowPlaying() throws Exception {
        Field listener = MainActivity.class.getDeclaredField("nowPlayingListener");
        listener.setAccessible(true);
        NowPlayingManager.unregisterListener((NowPlayingManager.Listener) listener.get(home));
        Field poll = MainActivity.class.getDeclaredField("nowPlayingPoll");
        poll.setAccessible(true);
        Field handlerField = MainActivity.class.getDeclaredField("handler");
        handlerField.setAccessible(true);
        ((android.os.Handler) handlerField.get(home)).removeCallbacks((Runnable) poll.get(home));
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            leaveTouchMode();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private void leaveTouchMode() {
        if (home != null) allowFocus(home.getWindow().getDecorView());
    }

    private static void allowFocus(View view) {
        if (view.isFocusable() && !view.isFocusableInTouchMode()) view.setFocusableInTouchMode(true);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) allowFocus(group.getChildAt(i));
    }
}
