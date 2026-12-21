package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.view.KeyEvent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.ArrayList;
import java.util.List;

/** Choosing the main launcher, and what the Home button then does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class HomeChoiceTest {
    private static final String OTHER = "io.github.other.launcher";
    private Context context;

    @Before public void installLaunchers() {
        context = RuntimeEnvironment.getApplication();
        install(OTHER, OTHER + ".Home");
        install("com.android.tv.settings", "com.android.tv.settings.FallbackHome");
    }

    private void install(String packageName, String activity) {
        ShadowPackageManager packages = Shadows.shadowOf(context.getPackageManager());
        ActivityInfo info = new ActivityInfo();
        info.packageName = packageName;
        info.name = activity;
        info.nonLocalizedLabel = packageName;
        packages.addOrUpdateActivity(info);
        IntentFilter home = new IntentFilter(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.addCategory(Intent.CATEGORY_DEFAULT);
        packages.addIntentFilterForActivity(new ComponentName(packageName, activity), home);
    }

    @Test public void theListHoldsLaunchersAndNotAndroidsStandIn() {
        List<String> names = new ArrayList<>();
        for (ResolveInfo home : DeviceSettingsStatus.getHomeActivities(context)) names.add(home.activityInfo.packageName);
        assertTrue(names.toString(), names.contains(OTHER));
        assertTrue(names.toString(), names.contains(context.getPackageName()));
        assertFalse(names.toString(), names.contains("com.android.tv.settings"));
    }

    @Test public void theHomeButtonOpensTheChosenLauncherWhileItIsInstalled() {
        assertEquals(context.getPackageName(), HomeChoice.openLauncher(context).getPackage());
        HomeChoice.setLauncher(context, OTHER);
        assertEquals(OTHER, HomeChoice.openLauncher(context).getPackage());
        HomeChoice.setLauncher(context, "com.example.removed");
        assertEquals("a removed launcher leaves this one", context.getPackageName(),
                HomeChoice.openLauncher(context).getPackage());
    }

    @Test public void onlyTheLauncherAndroidInsistsOnIsReplaced() {
        assertTrue(HomeChoice.isUnwanted("stock", "stock", "ours"));
        assertFalse("an app", HomeChoice.isUnwanted("app", "stock", "ours"));
        assertFalse("the chosen one", HomeChoice.isUnwanted("stock", "stock", "stock"));
        assertFalse(HomeChoice.isUnwanted(null, null, "ours"));
    }

    @Test public void withoutADoublePressHomeAnswersAtOnce() {
        HomeKeyService service = Robolectric.buildService(HomeKeyService.class).create().get();
        HomeChoice.setLauncher(context, OTHER);
        assertEquals("a new TV: a double press does nothing until the person picks an action",
                HomeChoice.NOTHING, HomeChoice.doublePress(context));
        HomeChoice.setDoublePress(context, HomeChoice.RECENT_APPS);
        pressHome(service);
        assertNull("with a double-press action, it waits for a second press",
                Shadows.shadowOf(service).getNextStartedActivity());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertEquals(OTHER, Shadows.shadowOf(service).getNextStartedActivity().getPackage());

        HomeChoice.setDoublePress(context, HomeChoice.NOTHING);
        pressHome(service);
        Intent opened = Shadows.shadowOf(service).getNextStartedActivity();
        assertNotNull("nothing to wait for", opened);
        assertEquals(OTHER, opened.getPackage());
    }

    private static void pressHome(HomeKeyService service) {
        service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HOME));
        service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HOME));
    }

    @Test public void theAndroidListOpensOverAPlainScreenThatClosesOnTheWayBack() {
        ActivityController<HomeSettingsActivity> screen = Robolectric.buildActivity(HomeSettingsActivity.class,
                HomeSettingsActivity.intent(context, false)).setup();
        assertEquals(Settings.ACTION_HOME_SETTINGS,
                Shadows.shadowOf(screen.get()).getNextStartedActivity().getAction());
        assertFalse("it stays behind Android's list", screen.get().isFinishing());
        screen.pause().resume();
        assertTrue("and closes on the way back", screen.get().isFinishing());
    }

    @Test public void onlyAPlainComponentNameReachesTheShell() {
        assertTrue(CacheCleaner.homeCommand("a.b/a.b.Home$Main").contains("set-home-activity 'a.b/a.b.Home$Main'"));
        assertNull(CacheCleaner.homeCommand("a.b/a'; reboot; '"));
        assertNull(CacheCleaner.homeCommand("a.b"));
        assertNull(CacheCleaner.homeCommand(null));
    }
}
