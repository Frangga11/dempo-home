package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.os.Build;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Standby, off, restart and the mic on TVs that differ: in language, in power menu, in Android and in assistants. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class PowerAndVoiceTest {
    private static final String SYSTEM = "com.android.systemui";

    private Context context;
    private CacheCleaner.Shell shell;
    private ServiceController<HomeKeyService> controller;
    private HomeKeyService service;
    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> screen;
    private int android;

    @Before public void setUp() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        context = RuntimeEnvironment.getApplication();
        shell = CacheCleaner.tv;
        android = Build.VERSION.SDK_INT;
    }

    @After public void tearDown() {
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", android);
        if (screen != null) screen.pause().stop().destroy();
        if (controller != null) controller.destroy();
        FakeTv.unplug(context, shell);
    }

    private void turnServiceOn() {
        Settings.Secure.putString(context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                new ComponentName(context, HomeKeyService.class).flattenToString());
        Settings.Secure.putInt(context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        controller = Robolectric.buildService(HomeKeyService.class).create();
        service = controller.get();
        service.onServiceConnected();
    }

    private MainActivity home() {
        screen = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        pass(1);
        return screen.get();
    }

    private static void pass(int seconds) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds));
    }

    private static AccessibilityWindowInfo window(String pkg, AccessibilityNodeInfo... rows) {
        AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
        root.setPackageName(pkg);
        for (AccessibilityNodeInfo row : rows) Shadows.shadowOf(root).addChild(row);
        AccessibilityWindowInfo window = AccessibilityWindowInfo.obtain();
        Shadows.shadowOf(window).setRoot(root);
        return window;
    }

    private static AccessibilityNodeInfo row(String pkg, String text) {
        AccessibilityNodeInfo row = AccessibilityNodeInfo.obtain();
        row.setPackageName(pkg);
        row.setText(text);
        row.setClickable(true);
        row.setEnabled(true);
        return row;
    }

    private static boolean pressed(AccessibilityNodeInfo row) {
        return Shadows.shadowOf(row).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /** What the TV shows now, told to the service as Android does. */
    private void appears(String pkg, AccessibilityWindowInfo... windows) {
        Shadows.shadowOf((AccessibilityService) service).setWindows(new ArrayList<>(Arrays.asList(windows)));
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(pkg);
        service.onAccessibilityEvent(event);
    }

    private static boolean ran(FakeTv tv, String words) {
        for (String command : tv.commands) if (command != null && command.contains(words)) return true;
        return false;
    }

    // ---- The TV's power menu ---------------------------------------------------------------------------------

    @Test public void theMenuOfOlderIndonesianTvsIsUnderstood() {
        turnServiceOn();
        for (String word : new String[] {"Matikan daya", "Matikan perangkat", "Matikan"}) {
            assertTrue(HomeKeyService.turnOffTv(context));
            AccessibilityNodeInfo off = row(SYSTEM, word);
            appears(SYSTEM, window(SYSTEM, off));
            assertTrue(word, pressed(off));
        }
    }

    @Test @Config(qualifiers = "fr-w960dp-h540dp-land-xhdpi")
    public void aTvInAnyLanguageIsUnderstood() {
        turnServiceOn();
        Resources tv = Resources.getSystem();
        String restart = tv.getString(tv.getIdentifier("global_action_restart", "string", "android"));
        String off = tv.getString(tv.getIdentifier("global_action_power_off", "string", "android"));
        assertFalse(restart, restart.equalsIgnoreCase("restart"));
        assertFalse(off, off.equalsIgnoreCase("power off"));

        assertTrue(HomeKeyService.restartTv(context));
        AccessibilityNodeInfo restartRow = row(SYSTEM, restart), offRow = row(SYSTEM, off);
        appears(SYSTEM, window(SYSTEM, offRow, restartRow));
        assertTrue(restart, pressed(restartRow));
        assertFalse(off, pressed(offRow));
        assertTrue(HomeKeyService.turnOffTv(context));
        appears(SYSTEM, window(SYSTEM, offRow, restartRow));
        assertTrue(off, pressed(offRow));
    }

    @Test public void itsOwnRowsAreNeverPressedInTheMenusPlace() {
        turnServiceOn();
        String us = context.getPackageName();
        AccessibilityNodeInfo ours = row(us, "Mulai ulang TV"), theirs = row(SYSTEM, "Mulai ulang");
        assertTrue(HomeKeyService.restartTv(context));
        appears(us, window(us, ours));
        assertFalse("the settings row that asked for it", pressed(ours));
        appears(SYSTEM, window(us, ours), window(SYSTEM, theirs));
        assertFalse(pressed(ours));
        assertTrue("the real menu is still waited for", pressed(theirs));
    }

    @Test public void aTvWithoutAMenuRestartsThroughDebugging() {
        FakeTv tv = FakeTv.plugIn(context);
        turnServiceOn();
        assertTrue(HomeKeyService.restartTv(context));
        pass(6);
        assertTrue("Android may still draw its plain menu", tv.commands.isEmpty());
        pass(2);
        assertTrue(tv.commands.toString(), ran(tv, "svc power reboot"));
        pass(20);
        assertEquals("asked once", 1, tv.commands.size());
    }

    private List<Integer> systemActions() {
        return Shadows.shadowOf((AccessibilityService) service).getGlobalActionsPerformed();
    }

    /** Off is off: Tidurkan is the button for standby. */
    @Test public void aTvWithoutAMenuIsTurnedOffThroughDebugging() {
        FakeTv tv = FakeTv.plugIn(context);
        turnServiceOn();
        TvPower.turnOff(context);
        pass(8);
        assertEquals(tv.commands.toString(), 1, tv.commands.size());
        assertTrue(tv.commands.toString(), ran(tv, "svc power shutdown; reboot -p"));
        assertFalse(systemActions().contains(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN));
    }

    /** Many TV sticks: the maker put a restart in the power menu and no Off. */
    @Test public void aMenuWithOnlyARestartStillEndsInOff() {
        FakeTv tv = FakeTv.plugIn(context);
        turnServiceOn();
        for (String word : new String[] {"Mulai ulang", "Restart", "Reboot"}) {
            tv.commands.clear();
            TvPower.turnOff(context);
            AccessibilityNodeInfo restart = row(SYSTEM, word), heading = row(SYSTEM, "Power"), standby = row(SYSTEM, "Sleep");
            appears(SYSTEM, window(SYSTEM, heading, restart, standby));
            pass(3);
            assertFalse(word + ": asked for off, never a restart", pressed(restart));
            assertFalse(word + ": nor standby", pressed(standby));
            assertFalse(word + ": nor the heading", pressed(heading));
            assertEquals("the menu is closed", Integer.valueOf(AccessibilityService.GLOBAL_ACTION_BACK),
                    systemActions().get(systemActions().size() - 1));
            assertEquals(tv.commands.toString(), 1, tv.commands.size());
            assertTrue(tv.commands.toString(), ran(tv, "svc power shutdown; reboot -p"));
            pass(20);
            assertEquals(word + ": once", 1, tv.commands.size());
            assertEquals("a TV still on says so", context.getString(R.string.power_menu_not_obeyed), ShadowToast.getTextOfLatestToast());
        }
        assertFalse(systemActions().contains(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN));
    }

    @Test public void withoutDebuggingItSaysWhatTheMenuHasInsteadOfSleeping() {
        turnServiceOn();
        TvPower.turnOff(context);
        appears(SYSTEM, window(SYSTEM, row(SYSTEM, "Mulai ulang")));
        pass(3);
        assertEquals(context.getString(R.string.power_off_not_offered, "Mulai ulang"), ShadowToast.getTextOfLatestToast());
        pass(20);
        assertFalse(systemActions().contains(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN));
    }

    /** A child's time is up: a TV that cannot be turned off must not play on. */
    @Test public void theWatchTimerStillEndsInStandbyWhereOffIsImpossible() {
        turnServiceOn();
        WatchTimer.setEndAction(context, WatchTimer.END_POWER_OFF);
        WatchTimer.turnOff(context);
        appears(SYSTEM, window(SYSTEM, row(SYSTEM, "Mulai ulang")));
        pass(3);
        assertTrue(systemActions().contains(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN));
    }

    @Test public void anOffMenuItCannotReadIsLeftOpen() {
        FakeTv tv = FakeTv.plugIn(context);
        turnServiceOn();
        TvPower.turnOff(context);
        appears(SYSTEM, window(SYSTEM, row(SYSTEM, "???")));
        pass(13);
        assertTrue(tv.commands.toString(), tv.commands.isEmpty());
        assertFalse(systemActions().contains(AccessibilityService.GLOBAL_ACTION_BACK));
        assertEquals(context.getString(R.string.power_menu_not_recognised), ShadowToast.getTextOfLatestToast());
    }

    /** The menu's rows can come one after another: off is still taken when it comes second. */
    @Test public void offThatComesAfterRestartIsStillPressed() {
        turnServiceOn();
        assertTrue(HomeKeyService.turnOffTv(context));
        AccessibilityNodeInfo restart = row(SYSTEM, "Mulai ulang"), off = row(SYSTEM, "Matikan daya");
        appears(SYSTEM, window(SYSTEM, restart));
        appears(SYSTEM, window(SYSTEM, restart, off));
        pass(20);
        assertTrue(pressed(off));
        assertFalse(pressed(restart));
        assertFalse(Shadows.shadowOf((AccessibilityService) service).getGlobalActionsPerformed()
                .contains(AccessibilityService.GLOBAL_ACTION_BACK));
    }

    @Test public void aMenuItCannotReadIsLeftToThePerson() {
        FakeTv tv = FakeTv.plugIn(context);
        turnServiceOn();
        assertTrue(HomeKeyService.restartTv(context));
        appears(SYSTEM, window(SYSTEM, row(SYSTEM, "???")));
        pass(8);
        assertTrue("the menu is on screen: nothing is done behind it", tv.commands.isEmpty());
        pass(5);
        assertEquals(context.getString(R.string.power_menu_not_recognised), ShadowToast.getTextOfLatestToast());
    }

    // ---- Standby ---------------------------------------------------------------------------------------------

    @Test public void android8SleepsThroughDebugging() {
        FakeTv tv = FakeTv.plugIn(context);
        turnServiceOn();
        HomeChoice.setHold(context, HomeChoice.SLEEP);
        hold();
        assertTrue("Android 9 and later have their own way", tv.commands.isEmpty());

        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", Build.VERSION_CODES.O_MR1);
        hold();
        assertTrue(tv.commands.toString(), ran(tv, "KEYCODE_SLEEP"));
    }

    private void hold() {
        service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HOME));
        pass(1);
        service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HOME));
        pass(1);
    }

    // ---- TVs that switch the Home button service off at every start --------------------------------------------

    @Test public void withTheServiceOffDebuggingStillGivesStandbyAndRestart() {
        FakeTv tv = FakeTv.plugIn(context);
        MainActivity home = home();
        AlertDialog power = HomeQuickPopups.power(home);
        assertNotNull(power);
        pass(1);
        View panel = power.getWindow().getDecorView();
        assertNull("off needs the TV's menu, which only the service opens", panel.findViewWithTag("power.off"));
        panel.findViewWithTag("power.sleep").performClick();
        pass(1);
        assertTrue(tv.commands.toString(), ran(tv, "KEYCODE_SLEEP"));
        assertNotNull(HomeQuickPopups.restart(home));
    }

    @Test public void withNeitherTheServiceIsOffered() {
        MainActivity home = home();
        assertNull(HomeQuickPopups.power(home));
        assertNull(HomeQuickPopups.restart(home));
    }

    // ---- The mic -----------------------------------------------------------------------------------------------

    private void assistant(String pkg) {
        ShadowPackageManager packages = Shadows.shadowOf(context.getPackageManager());
        ActivityInfo info = new ActivityInfo();
        info.packageName = pkg;
        info.name = pkg + ".Assist";
        info.exported = true;
        // Without this the simulated TV opens the first one, where Android shows its list.
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = pkg;
        packages.addOrUpdateActivity(info);
        IntentFilter filter = new IntentFilter(Intent.ACTION_ASSIST);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        packages.addIntentFilterForActivity(new ComponentName(pkg, info.name), filter);
    }

    private Intent micOpens(boolean twoAnswer) {
        MainActivity home = home();
        // Android's own list of apps, which the simulated TV keeps per screen.
        Shadows.shadowOf(home.getPackageManager()).setShouldShowActivityChooser(twoAnswer);
        if (twoAnswer) assertEquals("the case on trial", "android", home.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_ASSIST), 0).activityInfo.packageName);
        while (Shadows.shadowOf(home).getNextStartedActivity() != null) { }
        home.findViewById(R.id.btnAssistant).performClick();
        return Shadows.shadowOf(home).getNextStartedActivity();
    }

    @Test public void theMicOpensGooglesVoiceSearchFirst() {
        assistant("com.other.assistant");
        assistant("com.google.android.katniss");
        assertEquals("com.google.android.katniss", micOpens(false).getPackage());
    }

    /** Google's search listens through the remote it is told about, as Google's own launcher tells it. */
    @Test public void theMicTellsTheAssistantWhichRemoteWasPressed() {
        assistant("com.google.android.katniss");
        MainActivity home = home();
        while (Shadows.shadowOf(home).getNextStartedActivity() != null) { }
        View mic = home.findViewById(R.id.btnAssistant);
        assertTrue(mic.requestFocus());
        for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            home.dispatchKeyEvent(new KeyEvent(0, 0, action, KeyEvent.KEYCODE_DPAD_CENTER, 0, 0, 7, 0));
        }
        pass(1);
        Intent opened = Shadows.shadowOf(home).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(Intent.ACTION_ASSIST, opened.getAction());
        assertEquals(7, opened.getIntExtra(Intent.EXTRA_ASSIST_INPUT_DEVICE_ID, -1));
        assertEquals("voice", 1, opened.getIntExtra("search_type", 0));
    }

    @Test public void aTvWithTwoOtherAssistantsStillOpensOne() {
        assistant("com.first.assistant");
        assistant("com.second.assistant");
        Intent opened = micOpens(true);
        assertNotNull("Android answers with its list; the press must not be lost", opened);
        assertNotNull(opened.toString(), opened.getComponent());
        assertEquals("com.first.assistant", opened.getComponent().getPackageName());
    }
}
