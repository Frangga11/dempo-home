package com.gathin.tvhome;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;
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
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowInstrumentation;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The remote on every surface the other explorers leave out: each row of every Settings page is opened, walked and
 * left again, the screens of their own are walked, and Home takes thousands of random presses.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class RemoteEverywhereTest {
    private static final int[] ARROWS = {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT};
    private static final String[] NAMES = {"UP", "DOWN", "LEFT", "RIGHT"};

    private final List<ActivityController<? extends Activity>> opened = new ArrayList<>();
    private final Set<String> problems = new LinkedHashSet<>();
    private MainActivity home;

    @Before public void apps() throws Exception {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 14; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            Shadows.shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            Shadows.shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
        }
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
    }

    @After public void close() {
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        for (ActivityController<? extends Activity> c : opened) {
            try {
                c.pause().stop().destroy();
            } catch (RuntimeException ignored) {
                // already gone
            }
        }
        opened.clear();
    }

    private void home() {
        close();
        ShadowDialog.reset();
        ActivityController<HomeModesIntegrationTest.FocusReportingHome> c =
                Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        opened.add(c);
        home = c.get();
        frames(60);
    }

    // ---- Settings: every page, every row ----

    @Test public void profileRows() { rows(NavigationState.TAB_PROFILE, 0); }
    @Test public void profileListRows() { rows(NavigationState.TAB_PROFILE, 2); }
    @Test public void profileGuardRows() { rows(NavigationState.TAB_PROFILE, 3); }
    @Test public void profileTimerRows() { rows(NavigationState.TAB_PROFILE, 4); }
    @Test public void homeRows() { rows(NavigationState.TAB_HOME_SCREEN, 0); }
    @Test public void homeSecondRows() { rows(NavigationState.TAB_HOME_SCREEN, 1); }
    @Test public void appearanceRows() { rows(NavigationState.TAB_APPEARANCE, 0); }
    @Test public void standbyRows() { rows(NavigationState.TAB_STANDBY, 0); }
    @Test public void standbySecondRows() { rows(NavigationState.TAB_STANDBY, 1); }
    @Test public void standbyThirdRows() { rows(NavigationState.TAB_STANDBY, 2); }
    @Test public void standbyFourthRows() { rows(NavigationState.TAB_STANDBY, 3); }
    @Test public void standbyFourthRowsWithDebuggingOn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        CacheCleaner.Shell before = CacheCleaner.tv;
        FakeTv.plugIn(c);
        FakeTv.stockScreensaver(c, true);
        try {
            ScreenTimes.apply(c, ScreenTimes.startingAfter(c, 20), r -> { });
            rows(NavigationState.TAB_STANDBY, 3);
        } finally {
            FakeTv.unplug(c, before);
        }
    }
    @Test public void deviceRows() { rows(NavigationState.TAB_DEVICE_SETTINGS, 0); }
    @Test public void generalRows() { rows(NavigationState.TAB_GENERAL, 0); }

    private void rows(int tab, int page) {
        home();
        Dialog popup = settings(tab, page);
        List<String> tags = new ArrayList<>();
        for (View v : focusables(popup.getWindow().getDecorView())) {
            String tag = v.getTag() instanceof String ? (String) v.getTag() : null;
            if (tag != null && !tag.startsWith("settings.tab.") && !tag.equals("settings.back") && !tags.contains(tag)) tags.add(tag);
        }
        StringBuilder seen = new StringBuilder();
        for (String tag : tags) {
            String at = "tab " + tab + "." + page + " " + tag;
            try {
                popup = settings(tab, page);
                View row = popup.getWindow().getDecorView().findViewWithTag(tag);
                if (row == null || !row.requestFocus()) {
                    problems.add(at + ": cannot take the cursor");
                    continue;
                }
                while (Shadows.shadowOf(home).getNextStartedActivity() != null) { }
                press(KeyEvent.KEYCODE_DPAD_CENTER);
                frames(20);
                Dialog top = top();
                boolean left = Shadows.shadowOf(home).getNextStartedActivity() != null;
                if (top != null && top != popup) {
                    seen.append(tag).append("=popup ");
                    // The standby preview closes on any key, and the position editor moves the widget: no walk there.
                    if (!tag.equals("standby.preview") && !tag.equals("standby.position")) walk(at, top.getWindow().getDecorView(), top);
                    for (int i = 0; i < 4 && top() != null && top() != popup; i++) press(KeyEvent.KEYCODE_BACK);
                    if (top() == null) problems.add(at + ": Back from its popup closed Settings as well");
                    else if (top() != popup) problems.add(at + ": its popup does not close with Back");
                    else {
                        View f = focus();
                        if (f == null) problems.add(at + ": cursor lost after its popup closed");
                        else if (!tag.equals(f.getTag())) problems.add(at + ": after its popup the cursor is on " + name(f));
                    }
                } else if (left) {
                    seen.append(tag).append("=screen ");
                } else if (top == popup) {
                    seen.append(tag).append("=here ");
                    if (focus() == null) problems.add(at + ": cursor lost after OK");
                } else {
                    seen.append(tag).append("=closed ");
                }
            } catch (Throwable t) {
                StackTraceElement[] s = t.getStackTrace();
                problems.add(at + ": " + t + (s.length > 0 ? " at " + s[0] + " / " + (s.length > 1 ? s[1] : "") : ""));
                home();
            }
        }
        verdict(seen.toString());
    }

    private Dialog settings(int tab, int page) {
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        home.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE).edit().clear()
                .putInt(NavigationState.SETTINGS_TAB, tab)
                .putInt("home_subtab", tab == NavigationState.TAB_HOME_SCREEN ? page : 0).commit();
        home.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).edit()
                .putInt("settings_subtab", tab == NavigationState.TAB_STANDBY ? page : 0).commit();
        ModernSettingsDialog.show(home);
        frames(20);
        Dialog popup = top();
        if (tab == NavigationState.TAB_PROFILE && page > 0) {
            View row = popup.getWindow().getDecorView().findViewWithTag(ModernSettingsDialog.PROFILE_PAGE_ROWS[page]);
            row.requestFocus();
            row.performClick();
            frames(20);
        }
        return popup;
    }

    // ---- Screens of their own ----

    @Test public void weather() { screen(WeatherActivity.class); }
    @Test public void location() { screen(LocationActivity.class); }
    @Test public void recentApps() { screen(RecentAppsActivity.class); }
    @Test public void watchTimer() { screen(WatchTimerActivity.class); }

    private <T extends Activity> void screen(Class<T> type) {
        ActivityController<T> c = Robolectric.buildActivity(type).setup();
        opened.add(c);
        frames(60);
        if (c.get().isFinishing()) {
            verdict(type.getSimpleName() + " closed itself");
            return;
        }
        shown = c.get();
        walk(type.getSimpleName(), c.get().getWindow().getDecorView(), null);
        verdict(type.getSimpleName());
    }

    private Activity shown;

    // ---- Walking ----

    private void walk(String at, View surface, Dialog dialog) {
        View first = focus();
        List<View> all = focusables(surface);
        if (all.isEmpty()) return;
        if (first == null) {
            problems.add(at + ": opens without a cursor although it has " + all.size() + " controls");
            first = all.get(0);
            first.requestFocus();
        }
        Set<View> reached = new LinkedHashSet<>();
        ArrayDeque<View> queue = new ArrayDeque<>();
        reached.add(first);
        queue.add(first);
        while (!queue.isEmpty() && reached.size() < 80) {
            View from = queue.poll();
            for (int k = 0; k < ARROWS.length; k++) {
                if (dialog != null && !dialog.isShowing()) return;
                if (!from.isAttachedToWindow() || !from.isShown()) break;
                from.requestFocus();
                frames(2);
                press(ARROWS[k]);
                String step = at + " | " + name(from) + " " + NAMES[k];
                if (dialog != null && !dialog.isShowing()) {
                    if (k == 2) {  // Left leaves a sheet by design.
                        dialog.show();
                        frames(6);
                        if (!from.isAttachedToWindow()) return;
                        continue;
                    }
                    problems.add(step + ": closed the popup");
                    return;
                }
                View to = focus();
                if (to == null) {
                    problems.add(step + ": cursor lost");
                    continue;
                }
                if (!to.isShown() || to.getWidth() == 0 || to.getHeight() == 0) problems.add(step + " -> " + name(to) + ": cursor on something hidden");
                if (!inside(to, surface) && dialog != null) problems.add(step + " -> " + name(to) + ": left the popup");
                if (reached.add(to)) queue.add(to);
            }
        }
        // Location rebuilds the towns for each province the cursor passes: those on screen now are new views.
        if (shown instanceof LocationActivity) return;
        for (View v : focusables(surface)) {
            if (!reached.contains(v) && !(v instanceof android.widget.ScrollView)) problems.add(at + ": never reached by the arrows: " + name(v));
        }
    }

    // ---- Home under thousands of presses ----

    @Test public void homeTakesAnything1() { random(11, DockPreferences.Orientation.HORIZONTAL, 5); }
    @Test public void homeTakesAnything2() { random(22, DockPreferences.Orientation.VERTICAL, 5); }
    @Test public void homeTakesAnything3() { random(33, DockPreferences.Orientation.VERTICAL, 4); }
    @Test public void homeTakesAnything4() { random(44, DockPreferences.Orientation.HORIZONTAL, 6); }

    private void random(long seed, DockPreferences.Orientation orientation, int capacity) {
        DockPreferences.save(RuntimeEnvironment.getApplication(), orientation, capacity);
        RamadanMode.setPreview(RuntimeEnvironment.getApplication(), seed % 2 == 0, System.currentTimeMillis());
        home();
        Random random = new Random(seed);
        ArrayDeque<String> trail = new ArrayDeque<>();
        int lost = 0;
        for (int i = 0; i < 1500 && problems.size() < 12; i++) {
            int r = random.nextInt(100);
            int key = r < 80 ? ARROWS[random.nextInt(4)] : r < 91 ? KeyEvent.KEYCODE_DPAD_CENTER
                    : r < 98 ? KeyEvent.KEYCODE_BACK : r < 99 ? KeyEvent.KEYCODE_MENU : -1;
            trail.add(key < 0 ? "HOLD-OK" : KeyEvent.keyCodeToString(key).replace("KEYCODE_", "").replace("DPAD_", ""));
            if (trail.size() > 9) trail.poll();
            String before = name(focus());
            try {
                if (key < 0) hold(); else press(key);
                frames(random.nextInt(3) == 0 ? 2 : 25);
            } catch (Throwable t) {
                StackTraceElement[] s = t.getStackTrace();
                problems.add("press " + i + " on " + before + ", " + trail + ": " + t + " at " + (s.length > 0 ? s[0] : "?")
                        + " / " + (s.length > 1 ? s[1] : "") + " / " + (s.length > 2 ? s[2] : ""));
                home();
                continue;
            }
            if (home.isFinishing()) {
                problems.add("press " + i + " " + trail + ": Home closed itself");
                home();
            }
            if (focus() == null) {
                frames(40);
                if (focus() == null && ++lost < 8) {
                    problems.add("press " + i + " from " + before + ", " + trail + ": cursor lost, popup=" + (top() != null));
                    home();
                }
            } else if (top() == null) {
                View f = focus();
                frames(30);
                f = focus();
                if (f != null && !f.isShown()) problems.add("press " + i + " " + trail + ": cursor on hidden " + name(f));
            }
        }
        verdict("seed " + seed);
    }

    @Test public void settingsTakesAnything() {
        home();
        settings(NavigationState.TAB_PROFILE, 0);
        anything(55, () -> settings(NavigationState.TAB_APPEARANCE, 0));
    }

    @Test public void theGuideTakesAnything() {
        guide();
        anything(66, this::guide);
    }

    /** Another language opens the guide anew; the simulated one cannot reopen itself, so the test does it. */
    public static class Guide extends SetupActivity {
        @Override public void recreate() {
            finish();
        }
    }

    private void guide() {
        ActivityController<Guide> c = Robolectric.buildActivity(Guide.class).setup();
        opened.add(c);
        shown = c.get();
        frames(60);
    }

    /** Presses, held arrows and Back at random; {@code again} opens the place anew once it was left. */
    private void anything(long seed, Runnable again) {
        Random random = new Random(seed);
        ArrayDeque<String> trail = new ArrayDeque<>();
        for (int i = 0; i < 1200 && problems.size() < 12; i++) {
            int r = random.nextInt(100);
            int key = r < 84 ? ARROWS[random.nextInt(4)] : r < 95 ? KeyEvent.KEYCODE_DPAD_CENTER : KeyEvent.KEYCODE_BACK;
            boolean held = r < 8;
            trail.add(KeyEvent.keyCodeToString(key).replace("KEYCODE_", "").replace("DPAD_", "") + (held ? " held" : ""));
            if (trail.size() > 9) trail.poll();
            String before = name(focus());
            try {
                for (int k = 0; k < (held ? 6 : 1); k++) press(key);
                frames(25);
            } catch (Throwable t) {
                StackTraceElement[] s = t.getStackTrace();
                problems.add("press " + i + " on " + before + ", " + trail + ": " + t + " at " + (s.length > 0 ? s[0] : "?")
                        + " / " + (s.length > 1 ? s[1] : "") + " / " + (s.length > 2 ? s[2] : ""));
                again.run();
                continue;
            }
            boolean left = shown != null ? shown.isFinishing() : top() == null;
            if (left) {
                again.run();
                continue;
            }
            View f = focus();
            if (f == null) problems.add("press " + i + " from " + before + ", " + trail + ": cursor lost");
            else if (!f.isShown()) problems.add("press " + i + " from " + before + ", " + trail + ": cursor on hidden " + name(f));
            if (f == null) again.run();
        }
        verdict("seed " + seed);
    }

    // ---- Home for days ----

    /** Weeks of opening apps, coming back, and opening Settings, in one sitting: nothing may pile up. */
    @Test public void nothingPilesUpWhileHomeRunsForDays() {
        home();
        ActivityController<? extends Activity> c = opened.get(0);
        rounds(c, 6);
        int views = count(home.getWindow().getDecorView()), threads = ours();
        int waiting = waiting();
        StringBuilder diag = new StringBuilder("DIAG start " + names());
        for (int k = 0; k < 5; k++) { rounds(c, 60); diag.append(" || after ").append(k).append(" ").append(names()); }
        try { Thread.sleep(45_000); } catch (InterruptedException e) { throw new AssertionError(e); }
        diag.append(" || rested ").append(names());
        if (true) throw new AssertionError(diag.toString());
        assertTrue("views on Home: " + views + " then " + count(home.getWindow().getDecorView()),
                count(home.getWindow().getDecorView()) <= views + 2);
        assertTrue("threads: " + threads + " then " + ours(), ours() <= threads + 3);
        assertTrue("work waiting: " + waiting + " then " + waiting(), waiting() <= waiting + 5);
    }

    private void rounds(ActivityController<? extends Activity> c, int times) {
        for (int i = 0; i < times; i++) {
            c.pause().stop();
            frames(5);
            c.start().resume();
            frames(20);
            ModernSettingsDialog.show(home);
            frames(20);
            top().dismiss();
            frames(20);
        }
    }

    private static int waiting() {
        int n = 0;
        try {
            java.lang.reflect.Field first = android.os.MessageQueue.class.getDeclaredField("mMessages");
            java.lang.reflect.Field next = android.os.Message.class.getDeclaredField("next");
            first.setAccessible(true);
            next.setAccessible(true);
            for (Object m = first.get(Looper.getMainLooper().getQueue()); m != null; m = next.get(m)) n++;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return n;
    }

    private static String names() {
        java.util.TreeMap<String, Integer> n = new java.util.TreeMap<>();
        int all = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.isAlive()) { all++; n.merge(t.getName().replaceAll("[0-9]+", "#"), 1, Integer::sum); }
        return all + " " + n;
    }

    private static int ours() {
        int n = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.isAlive()) n++;
        return n;
    }

    private static int count(View v) {
        int n = 1;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) n += count(((ViewGroup) v).getChildAt(i));
        return n;
    }

    // ---- Remote and views ----

    private Dialog top() {
        List<Dialog> all = ShadowDialog.getShownDialogs();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).isShowing() && all.get(i).getWindow() != null) return all.get(i);
        return null;
    }

    private View focus() {
        Dialog d = top();
        if (d != null) return d.getWindow().getDecorView().findFocus();
        Activity a = shown != null ? shown : home;
        return a.getWindow().getDecorView().findFocus();
    }

    private void press(int code) {
        KeyEvent down = new KeyEvent(KeyEvent.ACTION_DOWN, code), up = new KeyEvent(KeyEvent.ACTION_UP, code);
        Dialog d = top();
        Activity a = shown != null ? shown : home;
        boolean used = d != null ? d.dispatchKeyEvent(down) : a.getWindow().getCallback().dispatchKeyEvent(down);
        if (!used) {
            View root = d != null ? d.getWindow().getDecorView() : a.getWindow().getDecorView();
            int direction = code == ARROWS[0] ? View.FOCUS_UP : code == ARROWS[1] ? View.FOCUS_DOWN
                    : code == ARROWS[2] ? View.FOCUS_LEFT : code == ARROWS[3] ? View.FOCUS_RIGHT : 0;
            View f = root.findFocus();
            if (direction != 0 && f != null) {
                View next = f.focusSearch(direction);
                if (next != null) next.requestFocus(direction);
            }
        }
        if (d != null && d.isShowing()) d.dispatchKeyEvent(up);
        else if (d == null) a.getWindow().getCallback().dispatchKeyEvent(up);
        frames(12);
    }

    private void hold() {
        Dialog d = top();
        View f = focus();
        if (d == null && f != null) f.performLongClick();
    }

    private static void frames(int count) {
        for (int i = 0; i < count; i++) Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
    }

    private static boolean inside(View v, View surface) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (p == surface) return true;
        return false;
    }

    private static List<View> focusables(View root) {
        List<View> out = new ArrayList<>();
        find(root, out);
        return out;
    }

    private static void find(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        boolean blocks = v instanceof ViewGroup
                && ((ViewGroup) v).getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS;
        if (v.isFocusable() && v.isEnabled() && !(v instanceof android.widget.ScrollView)
                && !(v instanceof androidx.recyclerview.widget.RecyclerView)
                && !(v instanceof android.widget.HorizontalScrollView)) out.add(v);
        if (blocks || !(v instanceof ViewGroup)) return;
        for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) find(((ViewGroup) v).getChildAt(i), out);
    }

    private static String name(View v) {
        if (v == null) return "<none>";
        if (v.getTag() instanceof String) return (String) v.getTag();
        String id = "";
        try {
            if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId());
        } catch (Exception ignored) {
            // made in code
        }
        String text = text(v);
        return v.getClass().getSimpleName() + (id.isEmpty() ? "" : "#" + id) + (text.isEmpty() ? "" : "\"" + text + "\"");
    }

    private static String text(View v) {
        if (v instanceof TextView && ((TextView) v).length() > 0) {
            String s = ((TextView) v).getText().toString().replace('\n', ' ');
            return s.length() > 24 ? s.substring(0, 24) : s;
        }
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                String s = text(((ViewGroup) v).getChildAt(i));
                if (!s.isEmpty()) return s;
            }
        }
        return "";
    }

    private void verdict(String seen) {
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (String p : problems) if (n++ < 40) out.append("\nPROBLEM ").append(p);
        assertTrue("The remote, " + seen + " (" + problems.size() + ")" + out, problems.isEmpty());
    }
}
