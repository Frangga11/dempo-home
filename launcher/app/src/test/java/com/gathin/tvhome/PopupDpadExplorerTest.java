package com.gathin.tvhome;

import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.After;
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

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Opens each popup of Home the way the remote does (focus its button, press OK) and walks every control in it
 * with all four arrows: focus is never lost, never leaves the popup for Home behind it, never lands on something
 * hidden or on two overlapping controls, and an arrow never closes the popup.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class PopupDpadExplorerTest {
    private static final int APPS = 14;
    private static final int[] KEYS = {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT};
    private static final String[] KEY_NAMES = {"UP", "DOWN", "LEFT", "RIGHT"};
    private static final int MAX_STATES = 45;

    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @After public void close() {
        if (controller != null) controller.pause().stop().destroy();
        controller = null;
    }

    @Test public void quickSettings() throws Exception {
        explore("Pengaturan Cepat", R.id.btnSettings);
    }

    @Test public void wifi() throws Exception {
        explore("Wi-Fi", R.id.btnWifi);
    }

    @Test public void profiles() throws Exception {
        explore("Profil", R.id.btnCandyBox);
    }

    @Test public void prayerTimes() throws Exception {
        explore("Jadwal salat", R.id.prayerHeader);
    }

    /** The Ramadan card from its capsule: −1 day, +1 day and Settings, nothing doubled, focus kept inside. */
    @Test public void ramadanCard() throws Exception {
        ramadanPreview = true;
        explore("Kartu Ramadan", R.id.ramadanPill);
    }

    private boolean ramadanPreview;

    private void explore(String popup, int opener) throws Exception {
        List<String> problems = new ArrayList<>();
        Map<String, List<Integer>> pathTo = new LinkedHashMap<>();
        Map<String, String> edges = new LinkedHashMap<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        Set<String> everShown = new LinkedHashSet<>();

        View surface = open(opener);
        if (surface == null) {
            assertTrue(popup + ": did not open", false);
        }
        String first = name(focus());
        if (!inside(focus(), surface)) problems.add(popup + ": opened without focus inside it (focus on " + first + ")");
        collect(surface, everShown);
        pathTo.put(first, new ArrayList<>());
        queue.add(first);

        while (!queue.isEmpty() && pathTo.size() <= MAX_STATES) {
            String state = queue.poll();
            List<Integer> path = pathTo.get(state);
            for (int k = 0; k < KEYS.length; k++) {
                surface = open(opener);
                for (int key : path) press(key);
                surface = currentSurface(surface);
                String before = name(focus());
                if (!state.equals(before)) {
                    problems.add(popup + " replay of " + state + " landed on " + before);
                    break;
                }
                press(KEYS[k]);
                View after = focus();
                View nowSurface = currentSurface(null);
                String to = name(after);
                String at = popup + " " + state + " " + KEY_NAMES[k] + " -> " + to + ": ";
                edges.put(state + " " + KEY_NAMES[k], to);
                if (nowSurface == null) {
                    problems.add(at + "the arrow closed the popup");
                    continue;
                }
                collect(nowSurface, everShown);
                if (after == null) {
                    problems.add(at + "focus lost");
                    continue;
                }
                if (!inside(after, nowSurface)) problems.add(at + "focus left the popup for the screen behind it");
                if (!after.isShown() || after.getWidth() == 0 || after.getHeight() == 0 || alpha(after) < 0.05f) {
                    problems.add(at + "focus on something not visible");
                }
                String overlap = overlapping(after, nowSurface);
                if (overlap != null) problems.add(at + "overlaps another control: " + overlap);
                if (!pathTo.containsKey(to)) {
                    List<Integer> next = new ArrayList<>(path);
                    next.add(KEYS[k]);
                    pathTo.put(to, next);
                    queue.add(to);
                }
            }
        }
        Set<String> unreachable = new LinkedHashSet<>(everShown);
        unreachable.removeAll(pathTo.keySet());
        for (String u : unreachable) problems.add(popup + ": shown but never reached by the remote: " + u);

        StringBuilder map = new StringBuilder("\nDPAD map " + popup + " (" + pathTo.size() + " places):\n");
        for (Map.Entry<String, String> e : edges.entrySet()) map.append("  ").append(e.getKey()).append(" -> ").append(e.getValue()).append('\n');
        System.out.println(map);
        assertTrue("DPAD problems in " + popup + ":\n  " + String.join("\n  ", problems) + map, problems.isEmpty());
    }

    // ---- Opening ----

    private View open(int opener) throws Exception {
        close();
        for (String name : new String[] {"lastFocusedKey", "lastFocusedTopPillKey", "lastDockFocusedKey"}) {
            Field f = MainActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, null);
        }
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        RamadanMode.setPreview(context, ramadanPreview, System.currentTimeMillis());
        for (int i = 0; i < APPS; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            Shadows.shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            Shadows.shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
        }
        ShadowDialog.reset();
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        frames(90);
        View button = home.findViewById(opener);
        leaveTouchMode();
        assertTrue("the popup's button takes focus", button != null && button.requestFocus());
        frames(10);
        View homeFocus = focus();
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        frames(30);
        return currentSurface(homeFocus == null ? null : home.getWindow().getDecorView());
    }

    /** The open popup: the newest showing dialog, or an overlay panel inside Home when no dialog is up. */
    private View currentSurface(View fallback) {
        Dialog d = ShadowDialog.getLatestDialog();
        if (d != null && d.isShowing() && d.getWindow() != null) return d.getWindow().getDecorView();
        if (home.openMenu != null && home.openMenu.isShown()) return home.openMenu;
        return null;
    }

    private View focus() {
        Dialog d = ShadowDialog.getLatestDialog();
        if (d != null && d.isShowing() && d.getWindow() != null) return d.getWindow().getDecorView().findFocus();
        return home.getCurrentFocus();
    }

    private void press(int code) {
        leaveTouchMode();
        KeyEvent down = new KeyEvent(KeyEvent.ACTION_DOWN, code), up = new KeyEvent(KeyEvent.ACTION_UP, code);
        Dialog d = ShadowDialog.getLatestDialog();
        if (d != null && d.isShowing()) {
            boolean used = d.dispatchKeyEvent(down);
            d.dispatchKeyEvent(up);
            fallBack(d.getWindow().getDecorView(), used, code);
        } else {
            boolean used = home.dispatchKeyEvent(down);
            home.dispatchKeyEvent(up);
            fallBack(home.getWindow().getDecorView(), used, code);
        }
        frames(40);
    }


    /** What the TV's window does with an arrow nobody handled: move focus to the nearest control that way. */
    private static void fallBack(View root, boolean used, int code) {
        int direction = code == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                : code == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : code == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT
                : code == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        if (used || direction == 0 || root == null) return;
        View focused = root.findFocus();
        if (focused == null) return;
        View next = focused.focusSearch(direction);
        if (next != null) next.requestFocus(direction);
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            leaveTouchMode();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private void leaveTouchMode() {
        if (home != null) allowFocus(home.getWindow().getDecorView());
        Dialog d = ShadowDialog.getLatestDialog();
        if (d != null && d.isShowing() && d.getWindow() != null) allowFocus(d.getWindow().getDecorView());
    }

    private static void allowFocus(View view) {
        if (view.isFocusable() && !view.isFocusableInTouchMode()) view.setFocusableInTouchMode(true);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) allowFocus(group.getChildAt(i));
    }

    // ---- Names and checks ----

    private static boolean inside(View v, View surface) {
        if (v == null || surface == null) return false;
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (p == surface) return true;
        return false;
    }

    private String name(View v) {
        if (v == null) return "<none>";
        String base = idName(v);
        for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
            if (p instanceof RecyclerView) {
                RecyclerView.ViewHolder h = ((RecyclerView) p).findContainingViewHolder(v);
                return idName((View) p) + "[" + (h == null ? -1 : h.getBindingAdapterPosition()) + "]";
            }
        }
        if (v.getId() == View.NO_ID && !(v.getTag() instanceof String)) {
            CharSequence text = v instanceof android.widget.TextView ? ((android.widget.TextView) v).getText()
                    : v.getContentDescription();
            if (text == null && v instanceof ViewGroup) text = firstText((ViewGroup) v);
            if (text != null && text.length() > 0) base += "\"" + shorten(text) + "\"";
        }
        return base;
    }

    private static CharSequence firstText(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c instanceof android.widget.TextView && ((android.widget.TextView) c).getText().length() > 0) return ((android.widget.TextView) c).getText();
            if (c instanceof ViewGroup) {
                CharSequence t = firstText((ViewGroup) c);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static String shorten(CharSequence t) {
        String s = t.toString().replace('\n', ' ');
        return s.length() > 28 ? s.substring(0, 28) : s;
    }

    private String idName(View v) {
        if (v.getId() != View.NO_ID) {
            try {
                return v.getResources().getResourceEntryName(v.getId());
            } catch (Exception ignored) {
                // generated id
            }
        }
        if (v.getTag() instanceof String) return v.getClass().getSimpleName() + "(" + v.getTag() + ")";
        return v.getClass().getSimpleName();
    }

    private void collect(View surface, Set<String> into) {
        List<View> all = new ArrayList<>();
        focusables(surface, all);
        for (View v : all) into.add(name(v));
    }

    private void focusables(View v, List<View> into) {
        if (!v.isShown() || v.getWidth() == 0 || v.getHeight() == 0 || alpha(v) < 0.05f) return;
        if (v.isFocusable() && v.isEnabled() && !isContainer(v)) into.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            if (g.getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) return;
            for (int i = 0; i < g.getChildCount(); i++) focusables(g.getChildAt(i), into);
        }
    }

    private static boolean isContainer(View v) {
        if (!(v instanceof ViewGroup)) return false;
        ViewGroup g = (ViewGroup) v;
        if (g.getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) return false;
        ArrayList<View> inside = new ArrayList<>();
        for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).addFocusables(inside, View.FOCUS_DOWN);
        return !inside.isEmpty() || v instanceof RecyclerView || v instanceof android.widget.ScrollView;
    }

    private static float alpha(View v) {
        float a = 1f;
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) a *= ((View) p).getAlpha();
        return a;
    }

    private static Rect rect(View v) {
        int[] xy = new int[2];
        v.getLocationOnScreen(xy);
        return new Rect(xy[0], xy[1], xy[0] + Math.round(v.getWidth() * v.getScaleX()), xy[1] + Math.round(v.getHeight() * v.getScaleY()));
    }

    private String overlapping(View focused, View surface) {
        List<View> all = new ArrayList<>();
        focusables(surface, all);
        Rect f = rect(focused);
        for (View o : all) {
            if (o == focused || inside(o, focused) || inside(focused, o)) continue;
            Rect r = rect(o), both = new Rect();
            if (!both.setIntersect(f, r)) continue;
            long area = (long) both.width() * both.height();
            long smaller = Math.min((long) f.width() * f.height(), (long) r.width() * r.height());
            if (smaller > 0 && area * 3 >= smaller) return name(o) + " " + r + " vs " + f;
        }
        return null;
    }
}
