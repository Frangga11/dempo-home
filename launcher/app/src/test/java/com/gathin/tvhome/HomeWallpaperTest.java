package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.TransitionDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The picture behind Home: which one is shown at the start, how they take turns, and what the settings popups change.
 * The pictures here differ in width, so the one on screen can be told apart.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class HomeWallpaperTest {
    private static final long MINUTE = 60_000L;

    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    // At the start

    @Test public void theBuiltInPicturesAreThereFromTheFirstStart() throws Exception {
        launch();
        assertEquals("Default", home.getActiveWallpaperCategory());
        assertEquals(WallpaperMetadata.DEFAULTS.length, home.wallpapers.size());
        assertNotNull(shown());
        ViewGroup root = (ViewGroup) home.wallView.getParent();
        assertEquals("behind everything", 0, root.indexOfChild(home.wallView));
        assertTrue("only the weather lies right over it", root.getChildAt(1) instanceof WeatherBackgroundView);
        assertNull("nothing is painted under an opaque picture", root.getBackground());
    }

    @Test public void aCollectionNoLongerOfferedBecomesTheBuiltInOne() throws Exception {
        prefs().edit().putString("active_category", "Retired").commit();
        launch();
        assertEquals("Default", prefs().getString("active_category", null));
        assertEquals(WallpaperMetadata.DEFAULTS.length, home.wallpapers.size());
    }

    @Test public void ownPhotosThatAreGoneGiveWayToNatural() throws Exception {
        own();
        prefs().edit().putBoolean("custom_single_mode", true).putString("custom_single_file", "gone.jpg").commit();
        launch();
        assertEquals("Natural", prefs().getString("active_category", null));
        assertFalse(prefs().getBoolean("custom_single_mode", true));
        assertFalse(prefs().contains("custom_single_file"));
    }

    @Test public void aPinnedPhotoThatIsGoneLetsTheOthersTakeTurns() throws Exception {
        own(20, 30);
        prefs().edit().putBoolean("custom_single_mode", true).putString("custom_single_file", "gone.jpg").commit();
        launch();
        assertEquals("Custom", home.getActiveWallpaperCategory());
        assertFalse(prefs().getBoolean("custom_single_mode", true));
        assertEquals(2, home.wallpapers.size());
        assertEquals(20, width());
    }

    @Test public void aPinnedPhotoStaysAlone() throws Exception {
        own(20, 30, 40);
        prefs().edit().putBoolean("custom_single_mode", true).putString("custom_single_file", "own-30.jpg").commit();
        launch();
        assertEquals(1, home.wallpapers.size());
        assertEquals(30, width());
        pass(6 * MINUTE);
        assertEquals(30, width());
    }

    @Test public void minimalistWithoutItsPicturesIsBlackAndNothingElse() throws Exception {
        prefs().edit().putString("active_category", "Minimalist").commit();
        // Its download waits for this lock: a machine with internet could have the pictures before we look.
        synchronized (OnlineWallpapers.class) {
            launch();
            assertTrue(home.wallpapers.isEmpty());
            assertEquals(Color.BLACK, ((ColorDrawable) home.root.getBackground()).getColor());
            assertTrue(home.wallView == null || home.wallView.getDrawable() == null);
        }
    }

    // Taking turns

    @Test public void theyTakeTurnsInOrderAndStartOver() throws Exception {
        own(20, 30, 40);
        every(1);
        launch();
        assertEquals("the newest first", 20, width());
        pass(MINUTE / 2);
        assertEquals("not before its time", 20, width());
        pass(MINUTE / 2);
        assertEquals(30, width());
        pass(MINUTE);
        assertEquals(40, width());
        pass(MINUTE);
        assertEquals(20, width());
    }

    @Test public void theChangeFadesAndLeavesOnePictureInMemory() throws Exception {
        own(20, 30);
        launch();
        assertTrue("no fade at the start", home.wallView.getDrawable() instanceof BitmapDrawable);
        home.showNextWallpaper(true);
        decoded();
        assertTrue(home.wallView.getDrawable() instanceof TransitionDrawable);
        assertEquals(30, width());
        pass(1000);
        assertTrue(home.wallView.getDrawable() instanceof BitmapDrawable);
        assertEquals(30, width());
    }

    @Test public void byHandNothingChangesByItself() throws Exception {
        own(20, 30);
        every(0);
        launch();
        pass(61 * MINUTE);
        assertEquals(20, width());
    }

    @Test public void awayFromHomeItWaitsAndCatchesUpOnceHomeHasSettled() throws Exception {
        own(20, 30, 40);
        every(5);
        launch();
        controller.pause();
        pass(30 * MINUTE);
        assertEquals("not while another app is in front", 20, width());
        controller.resume();
        pass(5000);
        assertEquals("not the moment Home is back", 20, width());
        pass(1500);
        assertEquals(30, width());
        pass(4 * MINUTE);
        assertEquals("then the full time again", 30, width());
        pass(MINUTE);
        assertEquals(40, width());
    }

    @Test public void aRestartGoesOnWithTheNextOne() throws Exception {
        own(20, 30, 40);
        launch();
        assertEquals(20, width());
        controller.pause().stop().destroy();
        launch();
        assertEquals(30, width());
    }

    @Test public void shuffledEachIsShownOnceBeforeAnyComesBack() throws Exception {
        own(20, 30, 40, 50);
        prefs().edit().putBoolean("shuffle_mode", true).commit();
        launch();
        List<Integer> seen = new ArrayList<>();
        seen.add(width());
        for (int i = 1; i < 12; i++) {
            home.showNextWallpaper(false);
            decoded();
            assertNotEquals("never the same twice running", seen.get(i - 1), (Integer) width());
            seen.add(width());
        }
        for (int round = 0; round < 12; round += 4) {
            assertEquals("round " + round, new HashSet<>(Arrays.asList(20, 30, 40, 50)),
                    new HashSet<>(seen.subList(round, round + 4)));
        }
    }

    // Pictures that are slow, huge or broken

    @Test public void ofSeveralQuickChangesOnlyTheLastIsShown() throws Exception {
        own(20, 30, 40, 50);
        launch();
        for (int i = 0; i < 3; i++) home.showNextWallpaper(false);
        home.wallDecoder.submit(() -> { }).get(20, TimeUnit.SECONDS);
        assertEquals("the old one until the new one is ready", 20, width());
        decoded();
        assertEquals(50, width());
    }

    @Test public void aBrokenPictureLeavesTheOldOne() throws Exception {
        own(20, 30, 40);
        launch();
        try (FileOutputStream out = new FileOutputStream(home.wallpapers.get(1))) {
            out.write("not a picture".getBytes(StandardCharsets.UTF_8));
        }
        home.showNextWallpaper(true);
        decoded();
        assertEquals(20, width());
        home.showNextWallpaper(true);
        decoded();
        assertEquals("and the turns go on", 40, width());
    }

    @Test public void aHugePictureIsReadAtTheScreensSize() throws Exception {
        File huge = new File(RuntimeEnvironment.getApplication().getFilesDir(), "huge.jpg");
        write(huge, 4000, 2250);
        launch();
        Bitmap read = home.decodeWallpaper(huge);
        assertEquals(2000, read.getWidth());
        assertEquals(1125, read.getHeight());
        assertEquals(Bitmap.Config.RGB_565, read.getConfig());
        assertNull(home.decodeWallpaper(new File(huge.getParentFile(), "none.jpg")));
    }

    @Test public void homeMayCloseWhileOneIsBeingRead() throws Exception {
        own(20, 30);
        launch();
        home.showNextWallpaper(true);
        controller.pause().stop().destroy();
        controller = null;
        pass(2000);
        assertEquals(20, width());
        assertTrue(home.wallDecoder.isShutdown());
        home.showNextWallpaper(true);
        pass(2000);
        assertEquals("nor afterwards", 20, width());
    }

    // The settings

    @Test public void nextSaysWhatItDidAndStartsTheTimeAnew() throws Exception {
        own(20, 30, 40);
        every(1);
        launch();
        pass(MINUTE / 2);
        home.showNextWallpaperFromSettings();
        decoded();
        assertEquals(30, width());
        assertEquals(home.getString(R.string.next_wallpaper_toast), ShadowToast.getTextOfLatestToast());
        pass(MINUTE * 3 / 4);
        assertEquals(30, width());
        pass(MINUTE / 4);
        assertEquals(40, width());

        home.wallpapers = Collections.singletonList(home.wallpapers.get(0));
        home.showNextWallpaperFromSettings();
        assertEquals("Koleksi ini hanya memiliki satu wallpaper.", ShadowToast.getTextOfLatestToast());
        home.wallpapers = Collections.emptyList();
        home.showNextWallpaperFromSettings();
        decoded();
        assertEquals(home.getString(R.string.default_wallpaper_missing), ShadowToast.getTextOfLatestToast());
        assertEquals(40, width());
    }

    @Test public void theChosenTimeCountsAtOnce() throws Exception {
        own(20, 30, 40);
        launch();
        assertEquals(5, home.getWallpaperIntervalMinutes());
        home.showWallpaperIntervalManagementDialog();
        pass(500);
        View popup = popup();
        for (int minutes : new int[] {1, 5, 10, 15, 30, 60, 0}) {
            assertNotNull(minutes + " min", popup.findViewWithTag("wallpaper.interval." + minutes));
        }
        popup.findViewWithTag("wallpaper.interval.1").performClick();
        assertEquals(1, home.getWallpaperIntervalMinutes());
        assertEquals(home.getString(R.string.minutes_label, 1), home.getWallpaperIntervalSummary());
        assertEquals(home.getString(R.string.wallpaper_auto_change_interval, home.getString(R.string.minutes_label, 1)),
                ShadowToast.getTextOfLatestToast());
        pass(MINUTE);
        assertEquals(30, width());

        home.applyWallpaperInterval(60);
        assertEquals(home.getString(R.string.one_hour_label), home.getWallpaperIntervalSummary());
        home.applyWallpaperInterval(0);
        assertEquals(home.getString(R.string.wallpaper_interval_manual), home.getWallpaperIntervalSummary());
        assertEquals(home.getString(R.string.wallpaper_auto_change_off), ShadowToast.getTextOfLatestToast());
        pass(61 * MINUTE);
        assertEquals(30, width());
    }

    @Test public void theCollectionPopupSwitchesTheCollection() throws Exception {
        own(20, 30);
        launch();
        home.showWallpaperCollectionManagementDialog();
        pass(500);
        View popup = popup();
        for (String key : new String[] {"Default", "Natural", "Skyscraper", "Space", "Ocean", "Minimalist", "own",
                "description"}) {
            assertNotNull(key, popup.findViewWithTag("wallpaper." + key));
        }
        popup.findViewWithTag("wallpaper.Default").performClick();
        decoded();
        assertEquals("Default", home.getActiveWallpaperCategory());
        assertEquals(home.getString(R.string.wallpaper_default), home.getWallpaperCollectionSummary());
        assertEquals(WallpaperMetadata.DEFAULTS.length, home.wallpapers.size());
        assertTrue("one of them is on screen", width() > 30);
    }

    @Test public void theBuiltInPicturesGoOnTakingTurnsOnceChosen() throws Exception {
        own(20, 30);
        every(1);
        launch();
        home.switchWallpaperCategory("Default");
        decoded();
        Bitmap first = shown();
        assertTrue(first.getWidth() > 30);
        pass(MINUTE / 2);
        assertEquals("not before its time", first, shown());
        pass(MINUTE / 2);
        Bitmap second = shown();
        assertNotEquals("without leaving Home first", first, second);
        assertEquals("Default", home.getActiveWallpaperCategory());
        pass(MINUTE);
        assertNotEquals("and on", second, shown());
    }

    @Test public void theBuiltInPicturesStayWhenChangedByHand() throws Exception {
        own(20, 30);
        every(0);
        launch();
        home.switchWallpaperCategory("Default");
        decoded();
        Bitmap first = shown();
        pass(61 * MINUTE);
        assertEquals(first, shown());
    }

    @Test public void theOrderIsSwitchedAndBegunAnew() throws Exception {
        own(20, 30);
        prefs().edit().putString("shuffle_cycle", "[]").putInt("shuffle_position", 1).commit();
        launch();
        home.toggleWallpaperShuffleFromSettings();
        assertTrue(prefs().getBoolean("shuffle_mode", false));
        assertFalse(prefs().contains("shuffle_cycle"));
        assertFalse(prefs().contains("shuffle_position"));
        assertEquals(home.getString(R.string.wallpaper_shuffle_random), ShadowToast.getTextOfLatestToast());
        home.toggleWallpaperShuffleFromSettings();
        assertFalse(prefs().getBoolean("shuffle_mode", true));
        assertEquals(home.getString(R.string.wallpaper_shuffle_ordered), ShadowToast.getTextOfLatestToast());
    }

    private void launch() throws Exception {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        decoded();
    }

    private static SharedPreferences prefs() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
    }

    private static void every(int minutes) {
        prefs().edit().putInt("wallpaper_interval_minutes", minutes).commit();
    }

    /** The user's own photos of these widths, the first one the newest, shown in that order. */
    private static void own(int... widths) throws Exception {
        File directory = new File(RuntimeEnvironment.getApplication().getFilesDir(), "custom_wallpapers");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        for (int i = 0; i < widths.length; i++) {
            File file = new File(directory, "own-" + widths[i] + ".jpg");
            write(file, widths[i], 10);
            assertTrue(file.setLastModified(1_700_000_000_000L - i * MINUTE));
        }
        prefs().edit().putString("active_category", "Custom").putBoolean("shuffle_mode", false).commit();
    }

    private static void write(File file, int width, int height) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xFF336699);
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out));
        }
        bitmap.recycle();
    }

    private Bitmap shown() {
        Drawable drawable = home.wallView.getDrawable();
        if (drawable instanceof TransitionDrawable) drawable = ((TransitionDrawable) drawable).getDrawable(1);
        return ((BitmapDrawable) drawable).getBitmap();
    }

    private int width() {
        return shown().getWidth();
    }

    private static View popup() {
        return ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView();
    }

    /** Lets time go by, then the picture that fell due be read and shown. */
    private void pass(long millis) throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
        decoded();
    }

    /** Pictures are read one at a time on a thread of their own, in real time. */
    private void decoded() throws Exception {
        if (!home.wallDecoder.isShutdown()) home.wallDecoder.submit(() -> { }).get(20, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
