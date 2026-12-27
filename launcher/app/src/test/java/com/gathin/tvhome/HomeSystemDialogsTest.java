package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.os.Looper;
import android.provider.Settings;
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
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowToast;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * What each short settings popup does once something in it is chosen: Dock, Hijri date, sounds, language,
 * power and updates. {@link SettingsPopupTest} checks how they open and look.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class HomeSystemDialogsTest {
    /** Notes the language asked for instead of recreating the whole screen. */
    public static class LanguageNotingHome extends HomeModesIntegrationTest.FocusReportingHome {
        final List<String> asked = new ArrayList<>();

        @Override void applyLanguage(String chosenLang, String currentLang) {
            asked.add(chosenLang + " from " + currentLang);
        }
    }

    private ActivityController<LanguageNotingHome> controller;
    private LanguageNotingHome home;

    @Before public void launchHome() throws Exception {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        // No accessibility service runs here, whatever an earlier test left behind.
        Field service = HomeKeyService.class.getDeclaredField("instance");
        service.setAccessible(true);
        service.set(null, null);
        controller = Robolectric.buildActivity(LanguageNotingHome.class).setup();
        home = controller.get();
        settle();
    }

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void dockOrientationIsSavedAndAppliedAndKeepsTheCapacity() throws Exception {
        assertTrue(DockPreferences.save(home, DockPreferences.Orientation.VERTICAL, 6));
        home.showDockOrientationDialog();
        assertCurrent("dock.vertical", "dock.horizontal");
        choose("dock.horizontal");
        assertEquals(DockPreferences.Orientation.HORIZONTAL, DockPreferences.load(home).orientation);
        assertEquals(6, DockPreferences.load(home).capacity);
        assertTrue("Home follows at once", carousel());

        home.showDockOrientationDialog();
        assertCurrent("dock.horizontal", "dock.vertical");
        choose("dock.vertical");
        assertEquals(DockPreferences.Orientation.VERTICAL, DockPreferences.load(home).orientation);
        assertEquals(6, DockPreferences.load(home).capacity);
        assertFalse("Home follows at once", carousel());
    }

    @Test public void dockCapacityIsSavedAndAppliedAndKeepsTheOrientation() {
        assertTrue(DockPreferences.save(home, DockPreferences.Orientation.HORIZONTAL, 5));
        for (int capacity : new int[]{4, 6, 5}) {
            int before = DockPreferences.load(home).capacity;
            home.showDockCapacityDialog();
            assertCurrent("dock.capacity." + before, "dock.capacity." + capacity);
            choose("dock.capacity." + capacity);
            assertEquals(capacity, DockPreferences.load(home).capacity);
            assertEquals(DockPreferences.Orientation.HORIZONTAL, DockPreferences.load(home).orientation);
            assertEquals("Home follows at once", capacity, MainActivity.COLUMNS);
        }
    }

    @Test public void backChangesNothing() {
        assertTrue(DockPreferences.save(home, DockPreferences.Orientation.VERTICAL, 5));
        home.showDockCapacityDialog();
        AlertDialog sheet = shown();
        sheet.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        sheet.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
        settle();
        assertFalse(sheet.isShowing());
        assertEquals(5, DockPreferences.load(home).capacity);
    }

    @Test public void hijriDateMovesEitherWayAndBack() {
        for (int offset : new int[]{1, -1, 0}) {
            int before = RamadanMode.hijriOffset(home);
            home.showHijriOffsetDialog();
            assertCurrent("hijri.offset." + before, "hijri.offset." + offset);
            assertNotNull("each choice is the date it gives",
                    text(row("hijri.offset." + offset), PrayerTimes.getHijriDate(home, offset)));
            choose("hijri.offset." + offset);
            assertEquals(offset, RamadanMode.hijriOffset(home));
        }
    }

    /** Every place that shows the Hijri date follows the correction at once, and still does later on. */
    @Test public void theCorrectedHijriDateIsTheOneShownEverywhere() throws Exception {
        TextView heading = home.findViewById(R.id.prayerHeader);
        // The shape from the start has no Hijri line; this one does.
        home.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).edit()
                .putString("widget_layout", StandbyWidgetLayoutController.COLUMN).commit();
        for (int offset : new int[]{1, -1, 0}) {
            String at = "correction " + offset + ": ";
            home.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE).edit()
                    .putInt(NavigationState.SETTINGS_TAB, NavigationState.TAB_GENERAL).commit();
            ModernSettingsDialog.show(home);
            AlertDialog settings = shown();
            settle();
            row("prayer.hijri-offset").performClick();
            settle();
            choose("hijri.offset." + offset);
            settle(2000);
            String date = PrayerTimes.getHijriDate(home, offset);
            for (int other = -1; other <= 1; other++) {
                if (other != offset) assertFalse(date.equals(PrayerTimes.getHijriDate(home, other)));
            }
            String upper = date.toUpperCase(java.util.Locale.ROOT);
            assertTrue(at + heading.getText(), heading.getText().toString().contains(upper));
            settle(61_000);
            assertTrue(at + "a minute later " + heading.getText(), heading.getText().toString().contains(upper));
            controller.pause().resume();
            settle();
            assertTrue(at + "after another app " + heading.getText(), heading.getText().toString().contains(upper));
            home.showPrayerAndAyahDialog();
            assertNotNull(at + "the prayer facts", text(decor(), date));
            shown().dismiss();
            home.showNightstandScreensaver();
            settle(1000);
            assertNotNull(at + "standby", text(home.findViewById(R.id.nightstandRoot), date));
            home.findViewById(R.id.nightstandRoot).performClick();
            settle(1000);
            settings.dismiss();
            settle();
        }
    }

    @Test public void soundPackIsSavedAndSaysSo() {
        SoundEffects.setTheme(home, SoundEffects.THEME_PS5);
        home.showSoundEffectsDialog();
        assertCurrent("sound." + SoundEffects.THEME_PS5, "sound." + SoundEffects.THEME_SWITCH);
        choose("sound." + SoundEffects.THEME_SWITCH);
        assertEquals(SoundEffects.THEME_SWITCH, SoundEffects.getActiveTheme(home));
        assertEquals(home.getString(R.string.sound_effects_selected,
                SoundEffects.getThemeDisplayName(SoundEffects.THEME_SWITCH, home)), ShadowToast.getTextOfLatestToast());

        home.showSoundEffectsDialog();
        assertCurrent("sound." + SoundEffects.THEME_SWITCH, "sound." + SoundEffects.THEME_OFF);
        choose("sound." + SoundEffects.THEME_OFF);
        assertEquals(SoundEffects.THEME_OFF, SoundEffects.getActiveTheme(home));
        assertEquals(home.getString(R.string.sound_effects_off), ShadowToast.getTextOfLatestToast());
    }

    @Test public void soundVolumeIsSavedOnlyWithTheButton() {
        SoundEffects.setVolume(home, 70);
        int[] told = {0};
        home.showSoundVolumeDialog(() -> told[0]++);
        AlertDialog picker = shown();
        assertSame("the remote starts on the value", tagged("picker.value"), decor().findFocus());
        assertVolumeShown(70);
        picker.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        picker.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertVolumeShown(80);
        assertEquals("not before Save", 70, SoundEffects.volume(home));
        tagged("settings.cancel").performClick();
        settle();
        assertFalse(picker.isShowing());
        assertEquals("Cancel keeps the old one", 70, SoundEffects.volume(home));
        assertEquals(0, told[0]);

        home.showSoundVolumeDialog(() -> told[0]++);
        for (int quick : new int[]{50, 70, 100, 30}) {
            tagged("picker.quick." + quick).performClick();
            assertVolumeShown(quick);
        }
        choose("settings.primary");
        assertEquals(30, SoundEffects.volume(home));
        assertEquals("the caller hears of it once", 1, told[0]);
    }

    @Test public void soundVolumeStaysInItsRangeAndNeedsNoCaller() {
        SoundEffects.setVolume(home, 0);
        home.showSoundVolumeDialog(null);
        assertVolumeShown(10);
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        assertVolumeShown(10);
        tagged("picker.quick.100").performClick();
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertVolumeShown(100);
        choose("settings.primary");
        assertEquals(100, SoundEffects.volume(home));
    }

    @Test public void languageAsksHomeToChangeIt() {
        assertEquals(AppLanguage.LANG_ID, AppLanguage.getLanguage(home));
        home.showLanguageDialog();
        assertCurrent("language.id", "language.en");
        choose("language.en");
        home.showLanguageDialog();
        choose("language.id");
        assertEquals(java.util.Arrays.asList("en from id", "id from id"), home.asked);
    }

    @Test public void powerWithoutTheServiceOffersToTurnItOn() {
        Runnable[] openers = {home::showRestartDialog, home::showTurnOffDialog};
        int[] titles = {R.string.restart_tv_title, R.string.power_tv_title};
        for (int i = 0; i < openers.length; i++) {
            openers[i].run();
            AlertDialog question = shown();
            assertNotNull(text(decor(), home.getString(titles[i])));
            assertNotNull(text(decor(), home.getString(R.string.power_service_needed)));
            assertNull(tagged("power.off"));
            assertEquals(home.getString(R.string.service_turn_on_action),
                    ((TextView) tagged("settings.primary")).getText().toString());
            choose("settings.primary");
            assertFalse(question.isShowing());
            assertTrue("the service's own popup opens", shown().isShowing());
            assertNotNull(text(decor(), home.getString(R.string.home_key_status_title)));
            shown().dismiss();
        }
    }

    @Test public void restartAsksFirstAndSaysWhenItFails() {
        turnOnService();
        home.showRestartDialog();
        assertNotNull(text(decor(), home.getString(R.string.restart_tv_question)));
        tagged("settings.cancel").performClick();
        settle(1000);
        assertNull("Cancel asks for nothing", ShadowToast.getLatestToast());

        home.showRestartDialog();
        assertEquals(home.getString(R.string.restart_tv_action),
                ((TextView) tagged("settings.primary")).getText().toString());
        choose("settings.primary");
        settle(1000);
        assertEquals(home.getString(R.string.restart_tv_failed), ShadowToast.getTextOfLatestToast());
    }

    @Test public void turnOffListsSleepAndPowerAndSaysWhenItFails() {
        turnOnService();
        for (String id : new String[]{"power.sleep", "power.off"}) {
            ShadowToast.reset();
            home.showTurnOffDialog();
            assertNotNull(tagged("power.sleep"));
            assertNotNull(tagged("power.off"));
            choose(id);
            assertEquals(id, home.getString(R.string.power_menu_failed), ShadowToast.getTextOfLatestToast());
        }
    }

    @Test public void updatesShowTheVersionAndACheckButton() {
        home.showManualUpdateDialog();
        assertNotNull(text(decor(), home.getString(R.string.version_value, home.getAppVersionName())));
        assertNotNull(text(decor(), home.getString(R.string.ota_manual_update_status)));
        assertEquals(home.getString(R.string.ota_check_now),
                ((TextView) tagged("settings.primary")).getText().toString());
        tagged("settings.cancel").performClick();
        settle();
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }

    private void turnOnService() {
        Settings.Secure.putString(home.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                new ComponentName(home, HomeKeyService.class).flattenToString());
        Settings.Secure.putInt(home.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        ShadowToast.reset();
    }

    private boolean carousel() throws Exception {
        Field mode = MainActivity.class.getDeclaredField("horizontalCarouselMode");
        mode.setAccessible(true);
        return mode.getBoolean(home);
    }

    private void assertVolumeShown(int level) {
        assertEquals(home.getString(R.string.sound_volume_value, level),
                ((TextView) tagged("picker.big")).getText().toString());
    }

    /** The one in use has the tick and the remote's cursor; another choice has neither. */
    private void assertCurrent(String current, String other) {
        assertNotNull(current + " is ticked", row(current).findViewWithTag("settings.tick"));
        assertSame(current + " has the cursor", row(current), decor().findFocus());
        assertNull(other + " is not ticked", row(other).findViewWithTag("settings.tick"));
    }

    private void choose(String tag) {
        AlertDialog sheet = shown();
        assertTrue(sheet.isShowing());
        assertTrue(tag, row(tag).performClick());
        settle();
        assertFalse(tag + " closes its popup", sheet.isShowing());
    }

    private void press(int key) {
        shown().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        shown().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    }

    private static AlertDialog shown() {
        settle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        return dialog;
    }

    private static View decor() {
        return shown().getWindow().getDecorView();
    }

    private static View tagged(String tag) {
        return decor().findViewWithTag(tag);
    }

    private static View row(String tag) {
        View row = tagged(tag);
        assertNotNull("no " + tag, row);
        return row;
    }

    private static View text(View view, String wanted) {
        if (view instanceof TextView && wanted.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = text(group.getChildAt(i), wanted);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void settle() {
        settle(300);
    }

    private static void settle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
