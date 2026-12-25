package com.gathin.tvhome;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;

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
import org.robolectric.shadows.ShadowInstrumentation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Every screen opens on the oldest Android Dempo Home installs on, on the newest it is built for, and between. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 28, 31, 34}, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class EveryAndroidTest {
    private final List<ActivityController<? extends Activity>> opened = new ArrayList<>();
    private Context app;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        Azan.setSoundChoice(app, Azan.SOUND_SILENT);
    }

    @After public void close() {
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        for (ActivityController<? extends Activity> c : opened) c.pause().stop().destroy();
        CornerNotice.clear();
        BirthdayCard.dismiss();
    }

    private <T extends Activity> T open(Class<T> type, Intent intent) {
        ActivityController<T> c = Robolectric.buildActivity(type, intent).setup();
        opened.add(c);
        settle();
        return c.get();
    }

    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
    }

    @Test public void homeAndItsSettings() {
        MainActivity home = open(HomeModesIntegrationTest.FocusReportingHome.class, null);
        for (int tab : new int[]{NavigationState.TAB_PROFILE, NavigationState.TAB_HOME_SCREEN, NavigationState.TAB_APPEARANCE,
                NavigationState.TAB_STANDBY, NavigationState.TAB_DEVICE_SETTINGS, NavigationState.TAB_GENERAL}) {
            home.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE).edit()
                    .putInt(NavigationState.SETTINGS_TAB, tab).commit();
            ModernSettingsDialog.show(home);
            settle();
            Dialog popup = ShadowDialog.getLatestDialog();
            assertTrue("tab " + tab, popup != null && popup.isShowing());
            popup.dismiss();
            settle();
        }
        CornerNotice.show(home, CornerNotice.PRAYER_SOON, R.drawable.ic_mosque, "Maghrib");
        settle();
    }

    @Test public void theAzanCard() {
        assertNotNull(open(AzanActivity.class, new Intent(app, AzanActivity.class).putExtra("prayer", 4)).getWindow());
    }

    @Test public void theCardForBreakingTheFast() {
        assertNotNull(open(IftarDuaActivity.class, new Intent(app, IftarDuaActivity.class)
                .putExtra(AzanActivity.EXTRA_QUIET, true)).getWindow());
    }

    @Test public void theGuide() { open(SetupActivity.class, null); }
    @Test public void theWeather() { open(WeatherActivity.class, null); }
    @Test public void theLocation() { open(LocationActivity.class, null); }
    @Test public void recentApps() { open(RecentAppsActivity.class, null); }
    @Test public void theWatchTimer() { open(WatchTimerActivity.class, null); }
}
