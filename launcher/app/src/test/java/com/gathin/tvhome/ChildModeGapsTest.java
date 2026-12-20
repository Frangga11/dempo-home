package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Ways around Child Mode that used to be open. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class ChildModeGapsTest {
    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        ShadowAlertDialog.reset();
    }

    @Test public void guessingThePinGetsSlowerButNeverEnds() {
        long now = 1_000_000L;
        for (int i = 1; i < PinAttemptLimiter.FREE_ATTEMPTS; i++) {
            PinAttemptLimiter.recordFailure(activity, now);
            assertEquals("try " + i, 0L, PinAttemptLimiter.remainingMs(activity, now));
        }
        PinAttemptLimiter.recordFailure(activity, now);
        assertEquals(30_000L, PinAttemptLimiter.remainingMs(activity, now));
        assertEquals(0L, PinAttemptLimiter.remainingMs(activity, now + 30_000L));
        PinAttemptLimiter.recordFailure(activity, now);
        assertEquals(60_000L, PinAttemptLimiter.remainingMs(activity, now));
        for (int i = 0; i < 100; i++) PinAttemptLimiter.recordFailure(activity, now);
        assertEquals(PinAttemptLimiter.LONGEST_WAIT_MS, PinAttemptLimiter.remainingMs(activity, now));
        // Setting the clock back must not turn ten minutes into days.
        assertEquals(PinAttemptLimiter.LONGEST_WAIT_MS, PinAttemptLimiter.remainingMs(activity, 0L));
        PinAttemptLimiter.reset(activity);
        assertEquals(0L, PinAttemptLimiter.remainingMs(activity, now));
    }

    @Test public void anAppInstalledLaterWaitsForAParent() {
        Set<String> installed = new HashSet<>(Arrays.asList("com.example.tv", "com.example.film"));
        ChildModeManager.rememberInstalledApps(activity, installed);
        ChildModeManager.setChildModeEnabled(activity, true);
        assertFalse("nothing is remembered before Child Mode is on",
                ChildModeManager.isAppLocked(activity, "com.example.new"));

        ChildModeManager.rememberInstalledApps(activity, installed);
        assertFalse("apps already in use stay open", ChildModeManager.isAppLocked(activity, "com.example.film"));
        assertTrue(ChildModeManager.isAppLocked(activity, "com.example.new"));
        installed.add("com.example.new");
        ChildModeManager.rememberInstalledApps(activity, installed);
        assertTrue("being seen on Home is not approval", ChildModeManager.isAppLocked(activity, "com.example.new"));

        String profile = ProfileManager.getActiveProfile(activity).id;
        ChildModeManager.markAppsReviewed(activity, profile, installed);
        assertFalse(ChildModeManager.isAppLocked(activity, "com.example.new"));
        ChildModeManager.setChildModeEnabled(activity, false);
        assertFalse(ChildModeManager.isAppLocked(activity, "com.example.other"));
    }

    @Test public void waysOutOfHomeAskForTheParentPin() {
        TileBinder binder = new TileBinder(activity);
        AppAdapter.Entry homeSettings = new AppAdapter.Entry(AppAdapter.Entry.HOME_SETTINGS, "Home",
                new ComponentName(activity, HomeSettingsActivity.class), null, null, null, 0);
        Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.example.tv"));

        binder.launch(homeSettings);
        assertNotNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertTrue(SystemSettingsAccess.open(activity, details));
        assertNotNull("App info opens as before without Child Mode", Shadows.shadowOf(activity).getNextStartedActivity());
        assertNull(ShadowAlertDialog.getLatestAlertDialog());

        ChildModeManager.setChildModeEnabled(activity, true);
        binder.launch(homeSettings);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertNotNull("the PIN is asked for instead", ShadowAlertDialog.getLatestAlertDialog());
        ShadowAlertDialog.reset();
        SystemSettingsAccess.open(activity, details);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertNotNull(ShadowAlertDialog.getLatestAlertDialog());
    }
}
