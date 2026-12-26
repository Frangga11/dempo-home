package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.Callable;

/** Dempo Home's own standby screen: how it opens and closes, its photos, its preview and its widget editor. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class HomeStandbyTest {
    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @Before public void launchHome() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        pass(1000);
    }

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    // Opening and closing

    @Test public void itCoversHomeAndAnyKeyClosesIt() {
        assertNull("nothing is built before it is needed", stand());
        home.showNightstandScreensaver();
        pass(1000);
        View stand = stand();
        assertTrue(home.screensaverActive);
        assertEquals(View.VISIBLE, stand.getVisibility());
        assertEquals(1f, stand.getAlpha(), 0.01f);
        assertTrue("it holds the cursor", stand.hasFocus());
        assertTrue(text(R.id.nightstandHijri), text(R.id.nightstandHijri).endsWith(PrayerTimes.getHijriDate(home)));
        assertTrue(text(R.id.nightstandPrayer).length() > 3);

        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(home.screensaverActive);
        pass(1000);
        assertEquals(View.GONE, stand.getVisibility());

        home.showNightstandScreensaver();
        pass(1000);
        assertSame("one screen, used again", stand, stand());
        assertEquals(View.VISIBLE, stand.getVisibility());
    }

    @Test public void eachArrowAndBackClosesItFromItsOwnView() {
        for (int key : new int[] {KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE}) {
            home.showNightstandScreensaver();
            pass(1000);
            assertTrue(stand().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key)));
            assertFalse(KeyEvent.keyCodeToString(key), home.screensaverActive);
            pass(1000);
            assertEquals(View.GONE, stand().getVisibility());
        }
    }

    @Test public void backTwiceOpensItAndBackClosesIt() {
        home.onBackPressed();
        home.onBackPressed();
        assertTrue(home.screensaverActive);
        pass(1000);
        home.onBackPressed();
        assertFalse(home.screensaverActive);
    }

    @Test public void openedAgainWhileItFadesItStays() {
        home.showNightstandScreensaver();
        pass(1000);
        home.onBackPressed();
        home.showNightstandScreensaver();
        pass(2000);
        assertTrue(home.screensaverActive);
        assertEquals(View.VISIBLE, stand().getVisibility());
        assertEquals(1f, stand().getAlpha(), 0.01f);
    }

    @Test public void settingsAskedForFromElsewhereCloseIt() {
        controller.newIntent(new Intent(home, MainActivity.class).putExtra("screensaver", true));
        assertTrue(home.screensaverActive);
        pass(1000);
        controller.newIntent(new Intent(home, MainActivity.class).putExtra("open_settings", true));
        assertFalse(home.screensaverActive);
    }

    // Photos

    @Test public void photosAreRefusedWhileThereAreNone() {
        assertFalse(home.setStandbyPhotoMode(true));
        assertEquals(home.getString(R.string.standby_photo_required), ShadowToast.getTextOfLatestToast());
        assertFalse(home.isStandbyPhotoMode());
        assertEquals(0, home.getStandbyPhotoCount());
    }

    @Test public void photosTakeTurnsWhileItIsOpenAndRestWhenItIsClosed() throws Exception {
        save(photo("a", 40, 20), photo("b", 20, 40));
        assertTrue(home.setStandbyPhotoMode(true));
        assertEquals(home.getString(R.string.standby_photo_mode_enabled), ShadowToast.getTextOfLatestToast());
        assertTrue(home.isStandbyPhotoMode());
        assertEquals(2, home.getStandbyPhotoCount());

        home.showNightstandScreensaver();
        ImageView photo = stand().findViewById(R.id.nightstandPhoto);
        until("the first photo", () -> photo.getDrawable() != null);
        assertEquals(View.VISIBLE, photo.getVisibility());
        assertEquals(View.VISIBLE, stand().findViewById(R.id.nightstandPhotoScrim).getVisibility());
        int first = width(photo);
        pass(StandbyPhotoStore.ROTATION_INTERVAL_MS);
        until("the other one after 20 s", () -> photo.getDrawable() != null && width(photo) != first);

        int last = width(photo);
        home.onBackPressed();
        pass(StandbyPhotoStore.ROTATION_INTERVAL_MS + 1000);
        assertEquals("closed, it loads nothing more", last, width(photo));
    }

    @Test public void clearingTheListTakesThePhotoAway() throws Exception {
        save(photo("a", 40, 20));
        home.setStandbyPhotoMode(true);
        home.showNightstandScreensaver();
        ImageView photo = stand().findViewById(R.id.nightstandPhoto);
        until("the photo", () -> photo.getDrawable() != null);
        home.clearStandbyPhotos();
        assertEquals(home.getString(R.string.standby_list_cleared), ShadowToast.getTextOfLatestToast());
        assertNull(photo.getDrawable());
        assertEquals(View.GONE, photo.getVisibility());
        assertEquals(View.GONE, stand().findViewById(R.id.nightstandPhotoScrim).getVisibility());
        assertFalse(home.isStandbyPhotoMode());
        assertEquals(0, home.getStandbyPhotoCount());
        assertTrue("the clock stays", home.screensaverActive);
    }

    @Test public void backToTheClockHidesThePhotoAndKeepsTheList() throws Exception {
        save(photo("a", 40, 20));
        home.setStandbyPhotoMode(true);
        home.showNightstandScreensaver();
        ImageView photo = stand().findViewById(R.id.nightstandPhoto);
        until("the photo", () -> photo.getDrawable() != null);
        assertTrue(home.setStandbyPhotoMode(false));
        assertEquals(home.getString(R.string.standby_clock_mode_enabled), ShadowToast.getTextOfLatestToast());
        assertEquals(View.GONE, photo.getVisibility());
        assertEquals(1, home.getStandbyPhotoCount());
    }

    @Test public void aBrokenPhotoLeavesTheClock() throws Exception {
        File broken = new File(home.getFilesDir(), "broken.png");
        try (FileOutputStream out = new FileOutputStream(broken)) {
            out.write("not a picture".getBytes(StandardCharsets.UTF_8));
        }
        save(broken);
        home.setStandbyPhotoMode(true);
        home.showNightstandScreensaver();
        ImageView photo = stand().findViewById(R.id.nightstandPhoto);
        assertEquals("room is made for it", View.VISIBLE, photo.getVisibility());
        until("the empty frame goes", () -> photo.getVisibility() == View.GONE);
        assertEquals(View.GONE, stand().findViewById(R.id.nightstandPhotoScrim).getVisibility());
        assertTrue(home.screensaverActive);
    }

    // Preview and editor, both opened from Settings

    @Test public void thePreviewShowsItOnTopAndPutsItBack() {
        home.showStandbyPreviewWindow();
        pass(1000);
        Dialog preview = ShadowDialog.getLatestDialog();
        assertNotNull(preview);
        assertTrue(preview.isShowing());
        View stand = preview.getWindow().getDecorView().findViewById(R.id.nightstandRoot);
        assertNotNull("in the preview's own window", stand);
        assertNull(stand());
        preview.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        pass(1000);
        assertFalse(preview.isShowing());
        assertFalse(home.screensaverActive);
        assertSame("back under Home for the next time", stand, stand());
        assertEquals(View.GONE, stand.getVisibility());
    }

    @Test public void leavingTheEditorClosesStandbyToo() {
        home.showStandbyWidgetEditor();
        pass(1000);
        assertTrue(home.screensaverActive);
        Dialog editor = ShadowDialog.getLatestDialog();
        assertNotNull(editor);
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        pass(1000);
        assertFalse(editor.isShowing());
        assertFalse(home.screensaverActive);
        assertNotNull(stand());
        assertEquals(View.GONE, stand().getVisibility());
    }

    private View stand() {
        return home.findViewById(R.id.nightstandRoot);
    }

    private String text(int id) {
        return String.valueOf(((TextView) stand().findViewById(id)).getText());
    }

    private void press(int key) {
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    }

    private void save(File... photos) {
        assertTrue(StandbyPhotoStore.saveUris(home, Arrays.stream(photos).map(Uri::fromFile)
                .collect(java.util.stream.Collectors.toList())));
    }

    private File photo(String name, int width, int height) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xFF336699);
        File file = new File(home.getFilesDir(), name + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        return file;
    }

    private static int width(ImageView view) {
        return ((BitmapDrawable) view.getDrawable()).getBitmap().getWidth();
    }

    private static void pass(long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    /** Photos are read on a thread of their own, in real time. */
    private static void until(String what, Callable<Boolean> done) throws Exception {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!done.call()) {
            assertTrue(what, System.nanoTime() < end);
            Thread.sleep(10);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }
}
