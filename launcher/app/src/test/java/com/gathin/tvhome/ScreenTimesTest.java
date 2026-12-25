package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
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
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 15 minutes the standby screen, 30 the screensaver, 60 asleep: asked for once, on any TV, and undone as easily. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class ScreenTimesTest {
    private Context c;
    private FakeTv tv;
    private CacheCleaner.Shell before;
    private ScreenTimes.Result result;

    @Before public void aTvAsItComes() throws Exception {
        c = RuntimeEnvironment.getApplication();
        before = CacheCleaner.tv;
        tv = FakeTv.plugIn(c);
        FakeTv.stockScreensaver(c, true);
        // The Polytron as it was found.
        FakeTv.set(c, ScreenTimes.ENABLED, "1");
        FakeTv.set(c, ScreenTimes.ON_SLEEP, "1");
        FakeTv.set(c, ScreenTimes.COMPONENT, FakeTv.STOCK.flattenToString());
        FakeTv.set(c, ScreenTimes.START, "600000");
        FakeTv.set(c, ScreenTimes.SLEEP, "3600000");
    }

    @After public void leave() {
        FakeTv.unplug(c, before);
    }

    private void apply(Map<String, String> changes) {
        result = null;
        ScreenTimes.apply(c, changes, r -> result = r);
    }

    private void restore() {
        result = null;
        ScreenTimes.restore(c, r -> result = r);
    }

    private String clock() {
        return new ComponentName(c, ClockDream.class).flattenToString();
    }

    @Test public void theSuggestedOrderIsFifteenThirtySixty() {
        assertEquals(15, ScreenTimes.STANDBY_MINUTES);
        assertFalse(ScreenTimes.isRecommended(c));
        apply(ScreenTimes.recommended(c));
        assertEquals(ScreenTimes.Result.DONE, result);
        assertEquals("1800000", FakeTv.get(c, ScreenTimes.START));
        assertEquals("3600000", FakeTv.get(c, ScreenTimes.SLEEP));
        assertEquals("the TV's own screensaver works: it stays", FakeTv.STOCK.flattenToString(),
                FakeTv.get(c, ScreenTimes.COMPONENT));
        assertTrue(ScreenTimes.isRecommended(c));
        assertEquals(30, ScreenTimes.screensaverMinutes(c));
        assertEquals(60, ScreenTimes.sleepMinutes(c));
    }

    @Test public void aDisabledScreensaverGivesWayToTheClock() throws Exception {
        FakeTv.stockScreensaver(c, false);
        assertNull("nothing Android could show", ScreenTimes.screensaver(c));
        FakeTv.set(c, ScreenTimes.START, "1800000");
        assertFalse("the times alone are not enough", ScreenTimes.isRecommended(c));
        apply(ScreenTimes.recommended(c));
        assertEquals(clock(), FakeTv.get(c, ScreenTimes.COMPONENT));
        assertTrue(ScreenTimes.isRecommended(c));
        assertEquals(Collections.singletonList(ScreenTimes.ownClock(c)), ScreenTimes.screensavers(c));
    }

    @Test public void aTvThatNeverChoseAScreensaverKeepsItsDefault() {
        FakeTv.set(c, ScreenTimes.COMPONENT, null);
        FakeTv.set(c, "secure screensaver_default_component", FakeTv.STOCK.flattenToString());
        assertEquals(FakeTv.STOCK, ScreenTimes.screensaver(c));
        apply(ScreenTimes.recommended(c));
        assertNull(FakeTv.get(c, ScreenTimes.COMPONENT));
        assertEquals(ScreenTimes.Result.DONE, result);
    }

    @Test public void bothSwitchesAreTurnedOnOrTheTvWouldJustSleep() {
        FakeTv.set(c, ScreenTimes.ON_SLEEP, "0");
        assertFalse(ScreenTimes.screensaverOn(c));
        assertEquals("asleep at the screensaver's time", 10, ScreenTimes.sleepMinutes(c));
        apply(ScreenTimes.startingAfter(c, 20));
        assertTrue(ScreenTimes.screensaverOn(c));
        assertEquals(20, ScreenTimes.screensaverMinutes(c));
        assertEquals(60, ScreenTimes.sleepMinutes(c));
    }

    @Test public void theSleepTimeHoldsWithAndWithoutAScreensaver() {
        apply(ScreenTimes.sleepingAfter(c, 120));
        assertEquals("600000", FakeTv.get(c, ScreenTimes.START));
        assertEquals(120, ScreenTimes.sleepMinutes(c));
        FakeTv.set(c, ScreenTimes.ENABLED, "0");
        apply(ScreenTimes.sleepingAfter(c, 90));
        assertEquals(90, ScreenTimes.sleepMinutes(c));
        apply(ScreenTimes.sleepingAfter(c, ScreenTimes.NEVER));
        assertEquals(ScreenTimes.NEVER, ScreenTimes.sleepMinutes(c));
        assertEquals("-1", FakeTv.get(c, ScreenTimes.SLEEP));
    }

    @Test public void whatTheTvHadComesBackWhole() {
        FakeTv.set(c, ScreenTimes.SLEEP, null);
        FakeTv.set(c, ScreenTimes.ENABLED, "0");
        assertFalse(ScreenTimes.canRestore(c));
        apply(ScreenTimes.recommended(c));
        apply(ScreenTimes.showing(ScreenTimes.ownClock(c)));
        apply(ScreenTimes.sleepingAfter(c, 180));
        assertTrue(ScreenTimes.canRestore(c));
        restore();
        assertEquals(ScreenTimes.Result.DONE, result);
        assertEquals("0", FakeTv.get(c, ScreenTimes.ENABLED));
        assertEquals("1", FakeTv.get(c, ScreenTimes.ON_SLEEP));
        assertEquals(FakeTv.STOCK.flattenToString(), FakeTv.get(c, ScreenTimes.COMPONENT));
        assertEquals("600000", FakeTv.get(c, ScreenTimes.START));
        assertNull("never set: cleared, not zero", FakeTv.get(c, ScreenTimes.SLEEP));
        assertFalse("nothing left to put back", ScreenTimes.canRestore(c));
        assertFalse("and the guide does not undo that", ScreenTimes.offeredInSetup(c));
    }

    @Test public void aStrangeOldValueDoesNotBlockTheWayBack() {
        FakeTv.set(c, ScreenTimes.COMPONENT, "none");
        apply(ScreenTimes.recommended(c));
        assertEquals("nothing usable was chosen: the clock", clock(), FakeTv.get(c, ScreenTimes.COMPONENT));
        restore();
        assertEquals(ScreenTimes.Result.DONE, result);
        assertNull(FakeTv.get(c, ScreenTimes.COMPONENT));
        assertEquals("600000", FakeTv.get(c, ScreenTimes.START));
        tv.answer = CacheCleaner.HomeResult.UNREACHABLE;
        FakeTv.set(c, ScreenTimes.COMPONENT, "none");
        apply(ScreenTimes.recommended(c));
        assertFalse("nothing changed: nothing to put back", ScreenTimes.canRestore(c));
    }

    @Test public void withoutAnAnswerNothingIsClaimed() {
        tv.answer = CacheCleaner.HomeResult.UNREACHABLE;
        apply(ScreenTimes.recommended(c));
        assertEquals(ScreenTimes.Result.UNREACHABLE, result);
        assertFalse(ScreenTimes.canRestore(c));
        tv.answer = CacheCleaner.HomeResult.NOT_ALLOWED;
        apply(ScreenTimes.recommended(c));
        assertEquals(ScreenTimes.Result.REFUSED, result);
        tv.answer = CacheCleaner.HomeResult.DONE;
        tv.stubborn = true;
        apply(ScreenTimes.recommended(c));
        assertEquals("said yes, kept its own times", ScreenTimes.Result.IGNORED, result);
        assertFalse(ScreenTimes.canRestore(c));
        assertTrue(ScreenTimes.ready());
        assertEquals("600000", FakeTv.get(c, ScreenTimes.START));
    }

    @Test public void onlyNumbersAndComponentNamesReachTheShell() {
        assertNull(CacheCleaner.settingsCommand(Collections.emptyMap()));
        assertNull(CacheCleaner.settingsCommand(Collections.singletonMap("secure sleep_timeout; reboot", "1")));
        assertNull(CacheCleaner.settingsCommand(Collections.singletonMap("global adb_enabled", "0")));
        assertNull(CacheCleaner.settingsCommand(Collections.singletonMap(ScreenTimes.SLEEP, "1; reboot")));
        assertNull(CacheCleaner.settingsCommand(Collections.singletonMap(ScreenTimes.COMPONENT, "a/b'; reboot")));
        Map<String, String> changes = new LinkedHashMap<>();
        changes.put(ScreenTimes.COMPONENT, "a.b/c.D");
        changes.put(ScreenTimes.SLEEP, "-1");
        changes.put(ScreenTimes.START, null);
        assertEquals("settings put secure screensaver_components 'a.b/c.D' && settings put secure sleep_timeout -1"
                + " && settings delete system screen_off_timeout", CacheCleaner.typed(CacheCleaner.settingsCommand(changes)));
    }

    // ---- The guide ---------------------------------------------------------------------------------------

    private SetupActivity ready() {
        SetupActivity.prefs(c).edit().putString(SetupActivity.KEY_STEP, "READY").commit();
        SetupActivity a = Robolectric.buildActivity(SetupActivity.class).setup().get();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        return a;
    }

    private static String words(View v) {
        if (v instanceof TextView) return ((TextView) v).getText() + "\n";
        StringBuilder all = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all.append(words(((ViewGroup) v).getChildAt(i)));
        return all.toString();
    }

    private static View clickable(View v, String has) {
        if (v.isClickable() && words(v).contains(has)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View found = clickable(((ViewGroup) v).getChildAt(i), has);
            if (found != null) return found;
        }
        return null;
    }

    @Test public void theGuideSaysItFirstAndThenDoesIt() {
        SetupActivity a = ready();
        String named = a.getString(R.string.setup_all_times, 15, 30, 60);
        View root = a.getWindow().getDecorView();
        assertTrue("named before the press", words(root).contains(named));
        assertEquals("nothing before the press", 0, tv.commands.size());
        clickable(root, a.getString(R.string.setup_all_title)).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(tv.commands.toString(), ScreenTimes.isRecommended(c));
        assertTrue("the times come last, once", tv.commands.get(tv.commands.size() - 1).contains("sleep_timeout"));
        assertTrue("and can be undone", ScreenTimes.canRestore(c));
        assertFalse("not offered again", words(a.getWindow().getDecorView()).contains(named));
    }

    @Test public void theGuideLeavesAChoiceAlone() {
        apply(ScreenTimes.startingAfter(c, 45));
        int sent = tv.commands.size();
        SetupActivity a = ready();
        View root = a.getWindow().getDecorView();
        assertFalse(words(root).contains(a.getString(R.string.setup_all_times, 15, 30, 60)));
        clickable(root, a.getString(R.string.setup_all_title)).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(45, ScreenTimes.screensaverMinutes(c));
        for (String command : tv.commands.subList(sent, tv.commands.size())) assertFalse(command, command.contains("timeout"));
    }

    @Test public void aRefusedGuideDoesNotAskAgainForTheTimes() {
        tv.answer = CacheCleaner.HomeResult.NOT_ALLOWED;
        SetupActivity a = ready();
        clickable(a.getWindow().getDecorView(), a.getString(R.string.setup_all_title)).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        for (String command : tv.commands) assertFalse(command, command.contains("timeout"));
        assertEquals("600000", FakeTv.get(c, ScreenTimes.START));
    }
}
