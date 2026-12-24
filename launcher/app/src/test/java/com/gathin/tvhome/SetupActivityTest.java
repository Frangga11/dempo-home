package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** The guided setup: who sees it, walking it with the remote, and the Home button test. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class SetupActivityTest {
    private Context context;

    private final java.util.List<ActivityController<SetupActivity>> opened = new java.util.ArrayList<>();

    @org.junit.After
    public void closeAll() {
        for (ActivityController<SetupActivity> c : opened) {
            try {
                c.pause().stop().destroy();
            } catch (RuntimeException alreadyGone) {
                // Finished by the test itself.
            }
        }
        opened.clear();
    }

    private SetupActivity start(Intent intent) {
        ActivityController<SetupActivity> c = intent == null ? Robolectric.buildActivity(SetupActivity.class)
                : Robolectric.buildActivity(SetupActivity.class, intent);
        opened.add(c.setup());
        return c.get();
    }

    @Before
    public void clean() throws Exception {
        context = RuntimeEnvironment.getApplication();
        // The sounds are the app's, not a screen's: each test counts from none.
        java.lang.reflect.Field bells = SoundEffects.class.getDeclaredField("guidePool");
        bells.setAccessible(true);
        bells.set(null, null);
        SoundEffects.release();
        SetupActivity.prefs(context).edit().clear().commit();
        AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
    }

    @Test
    public void aTvUpdatedFromAnEarlierVersionNeverSeesIt() {
        // Robolectric's package has no install time: it stands for a TV that updated.
        assertFalse(SetupActivity.due(context));
        assertTrue(SetupActivity.prefs(context).getBoolean(SetupActivity.KEY_DONE, false));
        assertFalse("asked once, settled for good", SetupActivity.due(context));
    }

    @Test
    public void aSetupLeftHalfwayComesBackWhereItWas() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "PRAYER").commit();
        assertTrue(SetupActivity.due(context));
        SetupActivity a = start(null);
        assertNotNull(find(a.getWindow().getDecorView(), a.getString(R.string.setup_prayer_title)));
    }

    @Test
    public void theWholeSetupWalksWithOkAndNextAndEndsDone() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "WELCOME").commit();
        SetupActivity a = start(null);
        tv(a);
        View focus = focus(a);
        assertNotNull("something holds the focus on the welcome", focus);
        assertNotNull(find(focus, a.getString(R.string.setup_start)));
        focus.performClick();
        tv(a);
        String[] titles = {a.getString(R.string.setup_language_title), a.getString(R.string.setup_network_title),
                a.getString(R.string.setup_location_title), a.getString(R.string.setup_prayer_title),
                a.getString(R.string.setup_ready_title),
                a.getString(R.string.setup_remote_title)};
        assertEquals("one title per numbered step", SetupActivity.STEPS, titles.length);
        for (int i = 0; i < titles.length; i++) {
            View root = a.getWindow().getDecorView();
            assertNotNull("step " + (i + 1) + " shows " + titles[i], find(root, titles[i]));
            assertNotNull(find(root, a.getString(R.string.setup_step_of, i + 1, titles.length)));
            assertNotNull("a row or button holds the focus on step " + (i + 1), focus(a));
            boolean optional = titles[i].equals(a.getString(R.string.setup_ready_title));
            View primary = find(root, a.getString(optional ? R.string.setup_skip_optional : R.string.setup_next));
            assertNotNull("the way on from step " + (i + 1), primary);
            primary.performClick();
            tv(a);
        }
        View root = a.getWindow().getDecorView();
        assertNotNull("the last screen says how to open the guide again", find(root, a.getString(R.string.setup_again)));
        View done = focus(a);
        assertEquals(a.getString(R.string.setup_done), ((TextView) done).getText().toString());
        done.performClick();
        assertTrue(a.isFinishing());
        assertTrue(SetupActivity.prefs(context).getBoolean(SetupActivity.KEY_DONE, false));
        assertFalse(SetupActivity.due(context));
    }

    @Test
    public void rightOnARowGoesStraightToNext() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "PRAYER").commit();
        SetupActivity a = start(null);
        tv(a);
        View row = focus(a);
        assertNotNull(row);
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        idle();
        View now = focus(a);
        assertTrue(now instanceof TextView);
        assertEquals(a.getString(R.string.setup_next), ((TextView) now).getText().toString());
    }

    @Test
    public void backOnTheWelcomeKeepsANewTvInTheSetup() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "WELCOME").commit();
        SetupActivity a = start(null);
        a.onBackPressed();
        assertFalse(a.isFinishing());
    }

    @Test
    public void fromSettingsItStartsAtTheIntroductionAndBackLeaves() {
        SetupActivity.prefs(context).edit().putBoolean(SetupActivity.KEY_DONE, true).commit();
        Intent open = new Intent(context, SetupActivity.class).putExtra(SetupActivity.EXTRA_FROM_SETTINGS, true);
        SetupActivity a = start(open);
        assertNotNull(find(a.getWindow().getDecorView(), a.getString(R.string.setup_intro_title)));
        find(a.getWindow().getDecorView(), a.getString(R.string.setup_next)).performClick();
        idle();
        assertNotNull("no restore or skip to choose from: straight to the language",
                find(a.getWindow().getDecorView(), a.getString(R.string.setup_language_title)));
        a.onBackPressed();
        assertNotNull(find(a.getWindow().getDecorView(), a.getString(R.string.setup_intro_title)));
        a.onBackPressed();
        assertTrue(a.isFinishing());
        assertFalse(SetupActivity.due(context));
    }

    @Test
    public void theHomeTestPassesOnlyForAHomePressItAskedFor() {
        SetupActivity.homePressed(context);
        assertFalse("a Home press nobody asked for proves nothing",
                SetupActivity.prefs(context).getBoolean(SetupActivity.KEY_HOME_PASSED, false));
        SetupActivity.prefs(context).edit().putLong(SetupActivity.KEY_HOME_TEST, SystemClock.elapsedRealtime()).commit();
        SetupActivity.homePressed(context);
        assertTrue(SetupActivity.prefs(context).getBoolean(SetupActivity.KEY_HOME_PASSED, false));
    }

    @Test
    public void theReadyStepNeverClaimsWhatTheTvHasNotDone() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "READY").commit();
        SetupActivity a = start(null);
        View root = a.getWindow().getDecorView();
        boolean home = SetupActivity.isHome(a);
        boolean key = SetupActivity.homeKeyOn(a);
        assertEquals("off: how to choose it; on: only the tick", !home, find(root, a.getString(R.string.setup_home_ask)) != null);
        assertEquals(!key, find(root, a.getString(R.string.setup_key_steps)) != null);
        assertTrue("the test is not passed before Home was pressed",
                find(root, a.getString(R.string.setup_test_done)) == null);
    }

    @Test
    public void withDebuggingOnOneRowSetsEverythingUpAndEachPartSaysWhereItStands() {
        android.provider.Settings.Global.putInt(context.getContentResolver(), android.provider.Settings.Global.ADB_ENABLED, 1);
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "READY").commit();
        SetupActivity a = start(null);
        View root = a.getWindow().getDecorView();
        assertNotNull("one row does it all", find(root, a.getString(R.string.setup_all_title)));
        assertNotNull(find(root, a.getString(R.string.setup_check_home_title)));
        assertNotNull("the remote's button is a row of its own", find(root, a.getString(R.string.setup_check_key_title)));
        assertNotNull("what is optional is on the same step", find(root, a.getString(R.string.setup_check_music_title)));
        assertNotNull("and says so", find(root, a.getString(R.string.setup_optional)));
        assertNotNull("nothing claimed before it is done", find(root, a.getString(R.string.setup_badge_todo)));
        assertTrue("the row at the top does it: no other instructions",
                find(root, a.getString(R.string.setup_key_steps)) == null
                        && find(root, a.getString(R.string.setup_turn_on_step)) == null);
        assertTrue("no separate jargon rows", find(root, a.getString(R.string.home_key_status_title)) == null);
        android.provider.Settings.Global.putInt(context.getContentResolver(), android.provider.Settings.Global.ADB_ENABLED, 0);
    }

    @Test
    public void aNewTvStartsWithWhatDempoHomeIs() {
        SetupActivity a = start(null);
        tv(a);
        View root = a.getWindow().getDecorView();
        assertNotNull(find(root, a.getString(R.string.setup_intro_title)));
        assertNotNull(find(root, a.getString(R.string.setup_intro_family)));
        a.onBackPressed();
        assertFalse(a.isFinishing());
        focus(a).performClick();
        tv(a);
        assertNotNull("then the ways in", find(root, a.getString(R.string.setup_restore)));
        a.onBackPressed();
        assertNotNull(find(root, a.getString(R.string.setup_intro_title)));
    }

    @Test
    public void skippingWhatIsOptionalChangesNothing() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "READY").commit();
        SetupActivity a = start(null);
        View root = a.getWindow().getDecorView();
        assertNotNull("said even before it is on: what it is for", find(root, a.getString(R.string.setup_music_what)));
        assertNotNull(find(root, a.getString(R.string.setup_check_music_title)));
        assertTrue("a stick has no HDMI: no Input row", SetupActivity.hasTvInputs(a)
                || find(root, a.getString(R.string.setup_check_input_title)) == null);
        assertNotNull(find(root, a.getString(R.string.setup_optional)));
        find(root, a.getString(R.string.setup_skip_optional)).performClick();
        idle();
        assertNotNull(find(root, a.getString(R.string.setup_remote_title)));
        assertFalse(SetupActivity.notificationsOn(a));
    }

    @Test
    public void nextAsksForTheHomeButtonFirstAndSkipDoesNot() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "READY").commit();
        SetupActivity a = start(null);
        tv(a);
        View root = a.getWindow().getDecorView();
        assertFalse(SetupActivity.homeKeyOn(a));
        View next = find(root, a.getString(R.string.setup_next)), skip = find(root, a.getString(R.string.setup_skip_optional));
        assertNotNull("two buttons", skip);
        assertEquals(next.getParent(), skip.getParent());
        next.requestFocus();
        next.performClick();
        idle();
        assertNotNull("still on the step", find(root, a.getString(R.string.setup_ready_title)));
        assertFalse("the cursor went to the row that sets it", focus(a) == next || focus(a) == skip);
        skip.performClick();
        idle();
        assertNotNull(find(root, a.getString(R.string.setup_remote_title)));
    }

    @Test
    public void holdingOkOnTheRemoteStepOnlyShowsTheKey() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "REMOTE").commit();
        SetupActivity a = start(null);
        tv(a);
        View next = focus(a);
        assertEquals(a.getString(R.string.setup_next), ((TextView) next).getText().toString());
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        for (int i = 1; i < 12; i++) {
            a.dispatchKeyEvent(new KeyEvent(t, t + i * 60, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, i));
        }
        a.dispatchKeyEvent(new KeyEvent(t, t + 720, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        idle();
        assertNotNull("still here", find(a.getWindow().getDecorView(), a.getString(R.string.setup_remote_title)));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
        idle();
        assertNotNull("a short press goes on", find(a.getWindow().getDecorView(), a.getString(R.string.setup_done)));
    }

    @Test
    public void everyStepRingsItsBellsAndHomeGetsItsOwnSoundsBack() throws Exception {
        SetupActivity a = start(null);
        tv(a);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertHeard("on to the next screen", R.raw.guide_next, 1);
        press(a, KeyEvent.KEYCODE_BACK);
        assertHeard("and back", R.raw.guide_back, 1);
        assertHeard("one press, one sound: no click of the cursor with it", R.raw.guide_move, 0);
        java.lang.reflect.Field guiding = SoundEffects.class.getDeclaredField("guiding");
        guiding.setAccessible(true);
        assertTrue(guiding.getBoolean(null));
        SoundEffects.guide(a, false);
        assertFalse(guiding.getBoolean(null));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4));
        assertTrue("let go once it has rung out", guidePool() == null);
    }

    @Test
    public void bellsRingAsTheSetupComesUpButOnlyTheFirstTime() throws Exception {
        SetupActivity a = start(null);
        org.robolectric.shadows.ShadowSoundPool sounds = org.robolectric.Shadows.shadowOf(guidePool());
        org.robolectric.shadows.ShadowLooper main =
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        // The setup asked for it by itself (this throws if it had not), but here its opening has already run to the
        // end: too late to ring.
        main.idleFor(java.time.Duration.ofSeconds(3));
        sounds.notifyResourceLoaded(R.raw.guide_opening, true);
        main.idleFor(java.time.Duration.ofMillis(400));
        assertHeard("ready only after the opening", R.raw.guide_opening, 0);
        // Ready in time, as on a TV.
        SoundEffects.playGuideOpening(a);
        sounds.notifyResourceLoaded(R.raw.guide_opening, true);
        assertHeard("not before the mark", R.raw.guide_opening, 0);
        main.idleFor(java.time.Duration.ofMillis(400));
        assertHeard("with the mark", R.raw.guide_opening, 1);
        tv(a);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        press(a, KeyEvent.KEYCODE_BACK);
        assertHeard("coming back to the first screen is only a step back", R.raw.guide_opening, 1);
    }

    @Test
    public void intoHomeSoundsLikeTheSettingsPanelClosing() throws Exception {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "SUMMARY").commit();
        SetupActivity a = start(null);
        tv(a);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.isFinishing());
        java.lang.reflect.Field pool = SoundEffects.class.getDeclaredField("pool");
        pool.setAccessible(true);
        assertEquals(1, org.robolectric.Shadows.shadowOf((android.media.SoundPool) pool.get(null))
                .getResourcePlaybacks(R.raw.ps5_side_close).size());
    }

    private void press(SetupActivity a, int key) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900));
        a.getWindow().getCallback().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        a.getWindow().getCallback().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
    }

    private static android.media.SoundPool guidePool() throws Exception {
        java.lang.reflect.Field pool = SoundEffects.class.getDeclaredField("guidePool");
        pool.setAccessible(true);
        return (android.media.SoundPool) pool.get(null);
    }

    private static void assertHeard(String what, int sound, int times) throws Exception {
        assertEquals(what, times, org.robolectric.Shadows.shadowOf(guidePool()).getResourcePlaybacks(sound).size());
    }

    @Test
    public void whileItIsOnScreenOnlyItsOwnKeysAndTheTvsWork() {
        SetupActivity a = start(null);
        HomeKeyService service = Robolectric.buildService(HomeKeyService.class).create().get();
        while (org.robolectric.Shadows.shadowOf(service).getNextStartedActivity() != null) { }
        for (int key : new int[]{KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_ALL_APPS, KeyEvent.KEYCODE_SETTINGS,
                KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_TV_INPUT}) {
            assertTrue("kept: " + key, service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key)));
            assertTrue(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key)));
        }
        idle();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        assertTrue("nothing opened", org.robolectric.Shadows.shadowOf(service).getNextStartedActivity() == null);
        assertFalse(a.isFinishing());
        for (int key : new int[]{KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_POWER}) {
            assertFalse("left alone: " + key, service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key)));
        }
        a.finish();
        assertFalse("the setup gone, Home is Home again",
                SetupActivity.keepsRemoteFrom(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HOME)));
    }

    @Test
    public void theHomeButtonServiceCatchesTheTestAndTheSetupStays() {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, "READY").commit();
        SetupActivity a = start(null);
        assertFalse("nothing to catch before the test is asked for", SetupActivity.catchHomeTest(context));
        SetupActivity.prefs(context).edit().putLong(SetupActivity.KEY_HOME_TEST, SystemClock.elapsedRealtime()).commit();
        assertTrue(SetupActivity.catchHomeTest(context));
        idle();
        assertFalse("the setup did not go away", a.isFinishing());
        assertTrue("done, its row is gone", find(a.getWindow().getDecorView(), a.getString(R.string.setup_test_title)) == null);
        assertTrue(SetupActivity.prefs(context).getBoolean(SetupActivity.KEY_HOME_PASSED, false));
    }

    @Test
    public void whenAndroidsHomeTookTheSetupAwayHomeBringsItStraightBack() {
        SetupActivity.prefs(context).edit().putLong(SetupActivity.KEY_HOME_TEST, SystemClock.elapsedRealtime()).commit();
        SetupActivity.homePressed(context);
        assertTrue(SetupActivity.reopenAfterHomeTest(context));
        assertFalse("once", SetupActivity.reopenAfterHomeTest(context));
        SetupActivity a = start(new Intent(context, SetupActivity.class).putExtra(SetupActivity.EXTRA_AT_HOME_STEP, true)
                .putExtra(SetupActivity.EXTRA_FROM_SETTINGS, true));
        assertNotNull("back on the Home step", find(a.getWindow().getDecorView(), a.getString(R.string.setup_ready_title)));
    }

    @Test
    public void aFinishedSetupIsGoneForHomeAtOnce() {
        ActivityController<SetupActivity> c = Robolectric.buildActivity(SetupActivity.class).setup();
        assertTrue(SetupActivity.showing);
        c.get().finish();
        c.pause();
        assertFalse("Home need not wait for Android to destroy it", SetupActivity.showing);
        c.stop().destroy();
    }

    /** As on a TV, which is never in touch mode: rows take the focus, and the step puts it where it belongs. */
    private static void tv(SetupActivity a) {
        allowFocus(a.getWindow().getDecorView());
        a.focusFirst();
        idle();
    }

    private static void allowFocus(View view) {
        if (view.isFocusable() && !view.isFocusableInTouchMode()) view.setFocusableInTouchMode(true);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) allowFocus(group.getChildAt(i));
    }

    private static View focus(SetupActivity a) {
        return a.getWindow().getDecorView().findFocus();
    }

    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    private static View find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v.isFocusable() ? v : climb(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = find(g.getChildAt(i), text);
                if (f != null) return f;
            }
        }
        return null;
    }

    /** The focusable row a text sits in, or the text itself. */
    private static View climb(View v) {
        View at = v;
        while (at != null && !at.isFocusable() && at.getParent() instanceof View) at = (View) at.getParent();
        return at != null && at.isFocusable() ? at : v;
    }
}
