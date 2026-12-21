package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

/** Standby › Android opens the TV's own screen saver and screen-off pages, whatever the TV calls them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class SettingsPagesTest {
    private Context context;
    private ShadowPackageManager pm;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        pm = shadowOf(context.getPackageManager());
    }

    private void activity(ComponentName c, String... actions) throws Exception {
        ActivityInfo info = pm.addActivityIfNotPresent(c);
        info.exported = true;
        info.enabled = true;
        for (String action : actions) {
            IntentFilter f = new IntentFilter(action);
            f.addCategory(Intent.CATEGORY_DEFAULT);
            pm.addIntentFilterForActivity(c, f);
        }
    }

    private static String first(Intent[] pages) {
        return pages[0].getComponent() == null ? pages[0].getAction() : pages[0].getComponent().getClassName();
    }

    @Test
    public void androidTvOpensItsScreenSaverPageNotTheTopOfSettings() throws Exception {
        activity(new ComponentName(SettingsPages.TV_SETTINGS, SettingsPages.TV_SETTINGS + ".MainSettings"),
                Settings.ACTION_SETTINGS);
        activity(SettingsPages.DAYDREAM);
        Intent[] pages = SettingsPages.screensaver(context);
        assertEquals(SettingsPages.DAYDREAM.getClassName(), first(pages));
        assertEquals("the top of Settings comes last", Settings.ACTION_SETTINGS, pages[pages.length - 1].getAction());
    }

    @Test
    public void aTvThatNamesThePageUsesIt() throws Exception {
        ComponentName dream = new ComponentName("com.vendor.settings", "com.vendor.settings.DreamPicker");
        activity(dream, Settings.ACTION_DREAM_SETTINGS);
        assertEquals(dream.getClassName(), first(SettingsPages.screensaver(context)));
    }

    @Test
    public void anotherBrandsSettingsAppIsSearchedByName() throws Exception {
        ComponentName top = new ComponentName("com.brand.tvsettings", "com.brand.tvsettings.Home");
        activity(top, Settings.ACTION_SETTINGS);
        ComponentName saver = new ComponentName("com.brand.tvsettings", "com.brand.tvsettings.ui.ScreenSaverSettingsActivity");
        activity(saver);
        ComponentName off = new ComponentName("com.brand.tvsettings", "com.brand.tvsettings.ui.AutoOffTimerActivity");
        activity(off);
        assertEquals(saver.getClassName(), first(SettingsPages.screensaver(context)));
        assertEquals(off.getClassName(), first(SettingsPages.screenOff(context)));
    }

    @Test
    public void newerTvsOpenPowerAndEnergyForTheScreenOffTime() throws Exception {
        ComponentName energy = new ComponentName(SettingsPages.TV_SETTINGS,
                SettingsPages.TV_SETTINGS + ".device.eco.EnergyModesActivity");
        activity(energy, SettingsPages.ENERGY_MODES);
        activity(SettingsPages.DAYDREAM);
        Intent[] pages = SettingsPages.screenOff(context);
        assertEquals(energy.getClassName(), first(pages));
        boolean daydreamToo = false;
        for (Intent p : pages) daydreamToo |= p.getComponent() != null && p.getComponent().equals(SettingsPages.DAYDREAM);
        assertTrue("Android TV 11 and earlier: the screen saver page has the sleep time", daydreamToo);
    }

    @Test
    public void aPageClosedToOtherAppsIsNeverOffered() throws Exception {
        ActivityInfo info = pm.addActivityIfNotPresent(SettingsPages.DAYDREAM);
        info.exported = false;
        for (Intent p : SettingsPages.screensaver(context)) {
            assertTrue(p.getComponent() == null || !p.getComponent().equals(SettingsPages.DAYDREAM));
        }
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                context.getPackageManager().getComponentEnabledSetting(SettingsPages.DAYDREAM));
    }
}
