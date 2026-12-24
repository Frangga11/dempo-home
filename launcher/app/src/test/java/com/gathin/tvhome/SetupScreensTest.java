package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.text.Layout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowInstrumentation;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The guided setup as a 1080p TV shows it: a picture of every step and of the opening, every word whole and on
 * screen, and the remote reaching every row in order with nothing stepping off the panel.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class SetupScreensTest {
    private static final File PICTURES = new File("build/test-results/testReleaseUnitTest/setup");
    private Context context;

    @Before
    public void clean() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        context = RuntimeEnvironment.getApplication();
        SetupActivity.prefs(context).edit().clear().commit();
        AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
        PICTURES.mkdirs();
    }

    private Float scale;

    /** Animations as on a TV with them on; Robolectric starts with them off. */
    private void motionOn() {
        scale = android.animation.ValueAnimator.getDurationScale();
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, 1f));
    }

    @After
    public void motionBack() {
        if (scale == null) return;
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    @Test
    public void withTheTvsAnimationsOffItShowsAtOnce() throws Exception {
        SetupActivity a = open("INTRO");
        View title = find(a.getWindow().getDecorView(), a.getString(R.string.setup_intro_title));
        assertEquals("nothing waits on an animation that will not play", 1f, title.getAlpha(), 0.001f);
        assertNotNull(focus(a));
    }

    @Test
    public void theOpeningPlaysThenSettlesOnStart() throws Exception {
        motionOn();
        SetupActivity a = open("INTRO");
        View title = find(a.getWindow().getDecorView(), a.getString(R.string.setup_intro_title));
        // The opening, frame by frame, as the TV draws it.
        long[] at = {0, 250, 500, 800, 1100, 1400, 1800};
        for (long t : at) {
            a.introAt(t);
            picture(a, String.format(java.util.Locale.ROOT, "00-intro-%04dms", t));
        }
        a.introAt(0);
        assertEquals("the words wait for the mark", 0f, title.getAlpha(), 0.001f);
        a.introAt(1000);
        assertTrue("the words are on their way", title.getAlpha() > 0.3f && title.getAlpha() < 1f);
        a.introAt(SetupActivity.INTRO_MS);
        assertEquals("the words have settled", 1f, title.getAlpha(), 0.001f);
        assertEquals(0f, title.getTranslationY(), 0.001f);
        idleFor(100);
        View focus = focus(a);
        assertNotNull("the remote starts on the one button", focus);
        assertTrue(text(focus).contains(a.getString(R.string.setup_next)));
        picture(a, "00-intro");
        checkWords(a);
        for (int name : new int[]{R.string.setup_intro_clean, R.string.setup_intro_yours, R.string.setup_intro_prayer,
                R.string.setup_intro_family}) {
            assertEquals("a tile's name stays on one line: " + a.getString(name), 1,
                    ((TextView) find(a.getWindow().getDecorView(), a.getString(name))).getLayout().getLineCount());
        }
        for (int key : new int[]{KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN}) {
            press(a, key);
            assertEquals("one thing on this screen", focus, focus(a));
        }
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        idleFor(600);
        picture(a, "01-welcome");
        checkWords(a);

        // Left and right walk the three cards and stop at the ends; up and down stay put.
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertTrue(text(focus(a)).contains(a.getString(R.string.setup_start)));
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(text(focus(a)).contains(a.getString(R.string.setup_start)));
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(text(focus(a)).contains(a.getString(R.string.setup_restore)));
        picture(a, "01-welcome-restore");
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(text(focus(a)).contains(a.getString(R.string.setup_skip)));
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(text(focus(a)).contains(a.getString(R.string.setup_skip)));
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertTrue(text(focus(a)).contains(a.getString(R.string.setup_skip)));
    }

    @Test
    public void everyStepReadsWholeAndTheRemoteReachesEveryRow() throws Exception {
        String[] steps = {"LANGUAGE", "NETWORK", "LOCATION", "PRAYER", "READY", "REMOTE"};
        shadowOf(context.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH, true);
        for (int i = 0; i < steps.length; i++) {
            SetupActivity a = open(steps[i]);
            idleFor(800);
            String name = String.format(java.util.Locale.ROOT, "%02d-%s", i + 2, steps[i].toLowerCase(java.util.Locale.ROOT));
            picture(a, name);
            checkWords(a);
            walk(a, steps[i], name);
        }
    }

    @Test
    public void withDebuggingOnTheHomeStepIsOneButtonAndAChecklist() throws Exception {
        android.provider.Settings.Global.putInt(context.getContentResolver(), android.provider.Settings.Global.ADB_ENABLED, 1);
        try {
            SetupActivity a = open("READY");
            idleFor(800);
            picture(a, "05-ready-auto");
            assertTrue("the cursor starts on the one button",
                    text(focus(a)).contains(a.getString(R.string.setup_all_title)));
            checkWords(a);
            walk(a, "READY", "05-ready-auto");
        } finally {
            android.provider.Settings.Global.putInt(context.getContentResolver(), android.provider.Settings.Global.ADB_ENABLED, 0);
        }
    }

    @Test
    public void englishReadsWholeToo() throws Exception {
        AppLanguage.setLanguage(context, AppLanguage.LANG_EN);
        String[] steps = {"INTRO", "WELCOME", "NETWORK", "LOCATION", "PRAYER", "READY", "REMOTE", "SUMMARY"};
        for (String step : steps) {
            SetupActivity a = open(step);
            idleFor(2500);
            picture(a, "en-" + step.toLowerCase(java.util.Locale.ROOT));
            checkWords(a);
        }
    }

    @Test
    public void theRemoteStepLightsTheKeyThatWasPressed() throws Exception {
        SetupActivity a = open("REMOTE");
        idleFor(800);
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        picture(a, "08-remote-arrows");
        assertEquals("the cursor stays on the way on", a.getString(R.string.setup_next),
                ((TextView) focus(a)).getText().toString());
        idleFor(1500);
        long t = android.os.SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 500, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1));
        picture(a, "08-remote-hold");
        a.dispatchKeyEvent(new KeyEvent(t, t + 520, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
    }

    @Test
    public void theLastScreenIsOneButtonIntoHome() throws Exception {
        SetupActivity a = open("SUMMARY");
        idleFor(800);
        picture(a, "09-finish");
        checkWords(a);
        View go = focus(a);
        assertEquals(a.getString(R.string.setup_done), ((TextView) go).getText().toString());
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(go, focus(a));
    }

    @Test
    public void aPlaceReadsAsPeopleSayIt() {
        assertEquals("—", SetupActivity.placeName(null));
    }

    @Test
    public void aSwitchFlipsAndKeepsTheCursor() throws Exception {
        SetupActivity a = open("PRAYER");
        idleFor(800);
        View row = focus(a);
        assertNotNull(row);
        boolean before = Azan.isMasterEnabled(a);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        idleFor(400);
        assertEquals(!before, Azan.isMasterEnabled(a));
        assertEquals("the cursor stays on the switch it pressed", row, focus(a));
        picture(a, "04-prayer-flipped");
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        idleFor(400);
        assertEquals(before, Azan.isMasterEnabled(a));
    }

    @Test
    public void goingOnFromTheWelcomeSlidesIntoTheLanguage() throws Exception {
        motionOn();
        SetupActivity a = open("WELCOME");
        idleFor(2500);
        a.introAt(SetupActivity.INTRO_MS);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        a.slideAt(0);
        picture(a, "01b-into-language-0ms");
        a.slideAt(140);
        picture(a, "01b-into-language-140ms");
        a.slideAt(SetupActivity.SLIDE_MS);
        idleFor(800);
        View root = a.getWindow().getDecorView();
        View heading = find(root, a.getString(R.string.setup_language_title));
        assertNotNull(heading);
        View block = (View) heading.getParent();
        assertEquals("the step has finished sliding in", 0f, block.getTranslationX(), 0.001f);
        assertEquals(1f, block.getAlpha(), 0.001f);
        assertNotNull("the cursor lands on the language in use", focus(a));
        picture(a, "01c-into-language-settled");
    }

    // ---- The remote, row by row ----------------------------------------------------------------------------

    /** Down from the first row visits every row in order, then Next, and stops; the footer's keys stay inside. */
    private void walk(SetupActivity a, String step, String name) throws Exception {
        List<View> rows = rows(a);
        View next = last(footer(a));
        View back = ((ViewGroup) next.getParent()).getChildAt(0);
        View at = focus(a);
        assertNotNull(step + ": the remote starts somewhere", at);
        // Language starts on the language in use; walk from the top for the full order.
        if (!rows.isEmpty()) {
            for (int i = 0; i < rows.size(); i++) press(a, KeyEvent.KEYCODE_DPAD_UP);
            assertEquals(step + ": up from the first row stays there", rows.get(0), focus(a));
        }
        for (int i = 0; i < rows.size(); i++) {
            assertEquals(step + ": row " + (i + 1) + " in order", rows.get(i), focus(a));
            idleFor(500);
            whollyVisible(a, focus(a), step + " row " + (i + 1));
            if (i == 1) picture(a, name + "-row2");
            press(a, KeyEvent.KEYCODE_DPAD_LEFT);
            assertEquals(step + ": left on a row stays on it", rows.get(i), focus(a));
            press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        }
        assertEquals(step + ": down from the last row reaches Next", next, focus(a));
        idleFor(500);
        picture(a, name + "-next");
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(step + ": down on Next stays", next, focus(a));
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(step + ": right on Next stays", next, focus(a));
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        View skip = find(footer(a), a.getString(R.string.setup_skip_optional));
        if (skip != null) {
            assertEquals(step + ": Skip is beside Next", skip, focus(a));
            press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        }
        assertEquals(step + ": then Back", back, focus(a));
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(step + ": left on Back stays", back, focus(a));
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        if (skip != null) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(step + ": and right again to Next", next, focus(a));
        if (!rows.isEmpty()) {
            press(a, KeyEvent.KEYCODE_DPAD_UP);
            assertEquals(step + ": up from Next is the last row", rows.get(rows.size() - 1), focus(a));
            idleFor(500);
            whollyVisible(a, focus(a), step + " last row again");
            // Right on any row jumps to Next.
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
            assertEquals(step + ": right on a row is Next", next, focus(a));
        }
    }

    private List<View> rows(SetupActivity a) {
        ViewGroup list = (ViewGroup) ((ViewGroup) scroll(a)).getChildAt(0);
        List<View> out = new ArrayList<>();
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).isFocusable()) out.add(list.getChildAt(i));
        return out;
    }

    private View scroll(SetupActivity a) {
        return findType(a.getWindow().getDecorView(), ScrollView.class);
    }

    private ViewGroup footer(SetupActivity a) {
        View next = find(a.getWindow().getDecorView(), a.getString(R.string.setup_next));
        if (next == null) next = find(a.getWindow().getDecorView(), a.getString(R.string.setup_skip_optional));
        return (ViewGroup) next.getParent();
    }

    private static View last(ViewGroup g) {
        return g.getChildAt(g.getChildCount() - 1);
    }

    /** The row sits inside the panel's visible list, top to bottom. */
    private void whollyVisible(SetupActivity a, View v, String what) {
        View scroll = scroll(a);
        int[] s = new int[2], r = new int[2];
        scroll.getLocationOnScreen(s);
        v.getLocationOnScreen(r);
        assertTrue(what + " starts inside the panel (" + r[1] + " < " + s[1] + ")", r[1] >= s[1] - 1);
        assertTrue(what + " ends inside the panel", r[1] + v.getHeight() <= s[1] + scroll.getHeight() + 1);
    }

    // ---- Words -----------------------------------------------------------------------------------------------

    /** No word cut off or running off the screen. */
    private void checkWords(SetupActivity a) {
        View root = a.getWindow().getDecorView();
        List<TextView> texts = new ArrayList<>();
        collect(root, texts);
        Rect screen = new Rect(0, 0, root.getWidth(), root.getHeight());
        View scroll = scroll(a);
        if (scroll != null && shown(scroll) && rows(a).isEmpty()) {
            assertTrue("a step with nothing to press shows whole, without scrolling: "
                    + ((ViewGroup) scroll).getChildAt(0).getHeight() + " in " + scroll.getHeight(),
                    ((ViewGroup) scroll).getChildAt(0).getHeight() <= scroll.getHeight());
        }
        View panel = scroll != null && shown(scroll) ? (View) scroll.getParent() : null;
        List<TextView> placed = new ArrayList<>();
        for (TextView t : texts) {
            if (t.getVisibility() != View.VISIBLE || !shown(t) || t.getText().length() == 0) continue;
            Layout layout = t.getLayout();
            assertNotNull(t.getText() + " is laid out", layout);
            for (int i = 0; i < layout.getLineCount(); i++) {
                assertEquals("'" + t.getText() + "' is not cut short", 0, layout.getEllipsisCount(i));
            }
            assertTrue("'" + t.getText() + "' fits its box",
                    layout.getHeight() <= t.getHeight() - t.getPaddingTop() - t.getPaddingBottom() + 2);
            if (inScroll(t)) continue; // the list scrolls: its rows are checked as the remote reaches them
            Rect box = box(t);
            assertTrue("'" + t.getText() + "' is on the screen: " + box, screen.contains(box));
            if (panel != null && !inside(t, panel)) {
                assertTrue("'" + t.getText() + "' stays clear of the panel", !Rect.intersects(box, box(panel)));
            }
            for (TextView o : placed) {
                assertTrue("'" + t.getText() + "' and '" + o.getText() + "' do not overlap",
                        !Rect.intersects(box, box(o)));
            }
            placed.add(t);
        }
    }

    private static Rect box(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    private static boolean inside(View v, View group) {
        Object p = v.getParent();
        while (p instanceof View) {
            if (p == group) return true;
            p = ((View) p).getParent();
        }
        return false;
    }

    private static boolean shown(View v) {
        View at = v;
        while (at != null) {
            if (at.getVisibility() != View.VISIBLE) return false;
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return true;
    }

    private static boolean inScroll(View v) {
        Object p = v.getParent();
        while (p instanceof View) {
            if (p instanceof ScrollView) return true;
            p = ((View) p).getParent();
        }
        return false;
    }

    private static void collect(View v, List<TextView> out) {
        if (v instanceof TextView) out.add((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    // ---- Helpers ---------------------------------------------------------------------------------------------

    /** Every screen this test opened, closed afterwards so their photos and pictures are freed. */
    private final List<ActivityController<SetupActivity>> opened = new ArrayList<>();

    @After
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

    private SetupActivity open(String step) throws Exception {
        SetupActivity.prefs(context).edit().putString(SetupActivity.KEY_STEP, step).commit();
        ActivityController<SetupActivity> c = Robolectric.buildActivity(SetupActivity.class).setup();
        opened.add(c);
        SetupActivity a = c.get();
        // The photo is decoded off the main thread.
        for (int i = 0; i < 100 && !a.backdropReady(); i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue("the backdrop photo loads", a.backdropReady());
        idleFor(16);
        return a;
    }

    private static void idleFor(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void press(SetupActivity a, int key) {
        boolean used = a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        // What the TV's window does with an arrow nobody handled: the nearest control that way, or none.
        int direction = key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT
                : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        View focused = focus(a);
        if (!used && direction != 0 && focused != null) {
            View next = focused.focusSearch(direction);
            if (next != null && next != focused) next.requestFocus(direction);
        }
        idleFor(50);
    }

    private static View focus(SetupActivity a) {
        return a.getWindow().getDecorView().findFocus();
    }

    private static String text(View v) {
        StringBuilder b = new StringBuilder();
        List<TextView> all = new ArrayList<>();
        collect(v, all);
        for (TextView t : all) b.append(t.getText()).append('\n');
        return b.toString();
    }

    private static View find(View v, String words) {
        if (v instanceof TextView && words.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = find(g.getChildAt(i), words);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static View findType(View v, Class<?> type) {
        if (type.isInstance(v)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = findType(g.getChildAt(i), type);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static void picture(SetupActivity a, String name) throws Exception {
        View decor = a.getWindow().getDecorView();
        Bitmap screen = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(screen));
        try (FileOutputStream out = new FileOutputStream(new File(PICTURES, name + ".png"))) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        screen.recycle();
    }
}
