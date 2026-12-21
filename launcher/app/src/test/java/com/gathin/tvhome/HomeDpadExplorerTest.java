package com.gathin.tvhome;

import static org.junit.Assert.assertTrue;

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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Walks every place the remote can reach on Home, presses all four arrows from each, and checks where focus
 * lands: never lost, never on something hidden, never on two overlapping controls, the glass cursor on the
 * focused card, and the screen settling after every press. Each state is rebuilt from a fresh Home by replaying
 * the keys that reached it, so the grid's rows, the raised Dock and the hidden capsules are part of the state.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class HomeDpadExplorerTest {
    private static final int APPS = 14;
    private static final int[] KEYS = {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT};
    private static final String[] KEY_NAMES = {"UP", "DOWN", "LEFT", "RIGHT"};
    private static final int MAX_STATES = 70;

    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
        controller = null;
    }

    @Test public void verticalDockCapacityFour() throws Exception {
        explore(DockPreferences.Orientation.VERTICAL, 4);
    }

    @Test public void verticalDockCapacitySix() throws Exception {
        explore(DockPreferences.Orientation.VERTICAL, 6);
    }

    @Test public void horizontalDockCapacityFour() throws Exception {
        explore(DockPreferences.Orientation.HORIZONTAL, 4);
    }

    @Test public void horizontalDockCapacitySix() throws Exception {
        explore(DockPreferences.Orientation.HORIZONTAL, 6);
    }

    /** During Ramadan a capsule joins the header under Weather/AQI: still one place per press, nothing doubled. */
    @Test public void horizontalDockDuringRamadan() throws Exception {
        ramadanPreview = true;
        explore(DockPreferences.Orientation.HORIZONTAL, 4);
    }

    @Test public void verticalDockDuringRamadan() throws Exception {
        ramadanPreview = true;
        explore(DockPreferences.Orientation.VERTICAL, 4);
    }

    private boolean ramadanPreview;

    private void explore(DockPreferences.Orientation orientation, int capacity) throws Exception {
        String mode = orientation + "/" + capacity + (ramadanPreview ? "/ramadan" : "");
        List<String> problems = new ArrayList<>();
        Map<String, List<Integer>> pathTo = new LinkedHashMap<>();
        Map<String, String> edges = new LinkedHashMap<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        Set<String> everShown = new LinkedHashSet<>();

        start(orientation, capacity);
        String first = name(home.getCurrentFocus());
        collectShownFocusables(everShown);
        pathTo.put(first, new ArrayList<>());
        queue.add(first);

        while (!queue.isEmpty() && pathTo.size() <= MAX_STATES) {
            String state = queue.poll();
            List<Integer> path = pathTo.get(state);
            for (int k = 0; k < KEYS.length; k++) {
                start(orientation, capacity);
                for (int key : path) press(key);
                String before = name(home.getCurrentFocus());
                if (!state.equals(before)) {
                    problems.add(mode + " replay of " + state + " landed on " + before + " (state depends on more than the keys)");
                    break;
                }
                int passes = pressCountingLayouts(KEYS[k]);
                View now = home.getCurrentFocus();
                String after = name(now);
                String at = mode + " " + state + " " + KEY_NAMES[k] + " -> " + after + ": ";
                edges.put(state + " " + KEY_NAMES[k], after);
                collectShownFocusables(everShown);
                if (now == null) {
                    problems.add(at + "focus lost");
                    continue;
                }
                if (!now.isShown() || now.getWidth() == 0 || now.getHeight() == 0 || visibleAlpha(now) < 0.05f) {
                    problems.add(at + "focus on something not visible (shown=" + now.isShown() + " size="
                            + now.getWidth() + "x" + now.getHeight() + " alpha=" + visibleAlpha(now) + ")");
                }
                if (!onScreen(now)) problems.add(at + "focused view is outside the screen " + screenRect(now));
                String overlap = overlappingFocusable(now);
                if (overlap != null) problems.add(at + "overlaps another focusable control: " + overlap);
                String glider = gliderMismatch(now);
                if (glider != null) problems.add(at + glider);
                if (passes > 3) problems.add(at + "screen kept laying out after the key: " + passes + " passes in 30 frames");
                if (!pathTo.containsKey(after)) {
                    List<Integer> next = new ArrayList<>(path);
                    next.add(KEYS[k]);
                    pathTo.put(after, next);
                    queue.add(after);
                }
            }
        }

        if (ramadanPreview && !pathTo.containsKey("ramadanPill")) {
            problems.add(mode + " the Ramadan capsule was never reached (shown=" + everShown.contains("ramadanPill") + ")");
        }
        Set<String> unreachable = new LinkedHashSet<>(everShown);
        unreachable.removeAll(pathTo.keySet());
        for (String u : unreachable) problems.add(mode + " shown and focusable but never reached by the remote: " + u);

        StringBuilder map = new StringBuilder("\nDPAD map " + mode + " (" + pathTo.size() + " places):\n");
        for (Map.Entry<String, String> e : edges.entrySet()) map.append("  ").append(e.getKey()).append(" -> ").append(e.getValue()).append('\n');
        System.out.println(map);
        assertTrue("DPAD problems in " + mode + ":\n  " + String.join("\n  ", problems) + map, problems.isEmpty());
    }

    // ---- Home ----

    private void start(DockPreferences.Orientation orientation, int capacity) throws Exception {
        closeHome();
        // Home remembers the last place it was focused; each replay must start from the same memory.
        for (String name : new String[] {"lastFocusedKey", "lastFocusedTopPillKey", "lastDockFocusedKey"}) {
            Field f = MainActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, null);
        }
        RuntimeEnvironment.getApplication().getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE)
                .edit().clear().commit();
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < APPS; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            Shadows.shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            Shadows.shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
        }
        DockPreferences.save(context, orientation, capacity);
        RamadanMode.setPreview(context, ramadanPreview, System.currentTimeMillis());
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        frames(64);
        waitUntilSettled();
        leaveTouchMode();
        View button = home.findViewById(R.id.btnHome);
        assertTrue("Home's first button must take focus", button.requestFocus());
        frames(20);
    }

    /**
     * Apps load on a background thread: wait until both lists hold every app and stand still, the way a person
     * only presses the remote once Home is drawn. Without this the same keys could land in different places.
     */
    private void waitUntilSettled() throws Exception {
        CarouselRecyclerView dock = field("dockRecycler");
        RecyclerView grid = field("grid");
        int stable = 0;
        String last = "";
        for (int i = 0; i < 200 && stable < 6; i++) {
            Thread.sleep(5);
            frames(4);
            int inDock = dock == null || dock.getAdapter() == null ? 0 : dock.getAdapter().getItemCount();
            int inGrid = grid == null || grid.getAdapter() == null ? 0 : grid.getAdapter().getItemCount();
            boolean still = (dock == null || dock.getScrollState() == RecyclerView.SCROLL_STATE_IDLE)
                    && (grid == null || grid.getScrollState() == RecyclerView.SCROLL_STATE_IDLE);
            String now = inDock + "/" + inGrid + "/" + still;
            stable = still && inDock + inGrid >= APPS && now.equals(last) ? stable + 1 : 0;
            last = now;
        }
    }

    private void press(int code) {
        leaveTouchMode();
        boolean used = home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        fallBack(home.getWindow().getDecorView(), used, code);
        frames(40);
        try {
            waitUntilSettled();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private int pressCountingLayouts(int code) {
        leaveTouchMode();
        boolean used = home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        fallBack(home.getWindow().getDecorView(), used, code);
        frames(40); // the move and its animations
        try {
            waitUntilSettled();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        View host = home.findViewById(R.id.root);
        int[] passes = {0};
        View.OnLayoutChangeListener counter = (v, l, t, r, b, ol, ot, or, ob) -> passes[0]++;
        host.addOnLayoutChangeListener(counter);
        frames(30);
        host.removeOnLayoutChangeListener(counter);
        return passes[0];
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
    }

    private static void allowFocus(View view) {
        if (view.isFocusable() && !view.isFocusableInTouchMode()) view.setFocusableInTouchMode(true);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) allowFocus(group.getChildAt(i));
    }

    // ---- What a place is called ----

    private String name(View v) {
        if (v == null) return "<none>";
        RecyclerView list = containingList(v);
        if (list != null) {
            RecyclerView.ViewHolder holder = list.findContainingViewHolder(v);
            int pos = holder == null ? -1 : holder.getBindingAdapterPosition();
            return listName(list) + "[" + pos + "]";
        }
        if (v instanceof RecyclerView) return listName((RecyclerView) v);
        return idName(v);
    }

    private String idName(View v) {
        if (v.getId() != View.NO_ID) {
            try {
                return v.getResources().getResourceEntryName(v.getId());
            } catch (Exception ignored) {
                // generated id
            }
        }
        Object tag = v.getTag();
        if (tag instanceof String) return v.getClass().getSimpleName() + "(" + tag + ")";
        for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
            View pv = (View) p;
            if (pv.getId() != View.NO_ID) return idName(pv) + "/" + v.getClass().getSimpleName();
        }
        return v.getClass().getSimpleName();
    }

    private String listName(RecyclerView list) {
        try {
            if (list == field("dockRecycler")) return "dock";
            if (list == field("grid")) return "grid";
        } catch (Exception ignored) {
            // fall back to the view's own name
        }
        if (list.getId() != View.NO_ID) return idName(list);
        // A list inside a card or popup: name it by the nearest parent with an id.
        for (Object p = list.getParent(); p instanceof View; p = ((View) p).getParent()) {
            View pv = (View) p;
            if (pv.getId() != View.NO_ID) return idName(pv) + "/" + list.getClass().getSimpleName();
        }
        return list.getClass().getSimpleName();
    }

    private RecyclerView containingList(View v) {
        for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
            if (p instanceof RecyclerView) return (RecyclerView) p;
        }
        return null;
    }

    // ---- Checks ----

    private void collectShownFocusables(Set<String> into) {
        List<View> all = new ArrayList<>();
        focusables(home.getWindow().getDecorView(), all);
        for (View v : all) into.add(name(v));
    }

    private void focusables(View v, List<View> into) {
        if (!v.isShown() || v.getWidth() == 0 || v.getHeight() == 0 || visibleAlpha(v) < 0.05f) return;
        if (v.isFocusable() && v.isEnabled() && onScreen(v) && !isContainer(v)) into.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            if (g.getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) return;
            for (int i = 0; i < g.getChildCount(); i++) focusables(g.getChildAt(i), into);
        }
    }

    /** A scrolling list or panel that passes focus on to its children never takes it itself. */
    private static boolean isContainer(View v) {
        if (!(v instanceof ViewGroup)) return false;
        ViewGroup g = (ViewGroup) v;
        if (g.getDescendantFocusability() == ViewGroup.FOCUS_BLOCK_DESCENDANTS) return false;
        java.util.ArrayList<View> inside = new java.util.ArrayList<>();
        for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).addFocusables(inside, View.FOCUS_DOWN);
        return !inside.isEmpty() || v instanceof RecyclerView || v instanceof android.widget.ScrollView;
    }

    private static float visibleAlpha(View v) {
        float a = 1f;
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) a *= ((View) p).getAlpha();
        return a;
    }

    private Rect screenRect(View v) {
        int[] xy = new int[2];
        v.getLocationInWindow(xy);
        return new Rect(xy[0], xy[1], xy[0] + Math.round(v.getWidth() * v.getScaleX()),
                xy[1] + Math.round(v.getHeight() * v.getScaleY()));
    }

    private boolean onScreen(View v) {
        View root = home.getWindow().getDecorView();
        Rect r = screenRect(v);
        Rect screen = new Rect(0, 0, root.getWidth(), root.getHeight());
        return Rect.intersects(r, screen) && r.width() > 0;
    }

    /** Another shown focusable control covering at least a third of the focused one: the remote's target is ambiguous. */
    private String overlappingFocusable(View focused) {
        List<View> all = new ArrayList<>();
        focusables(home.getWindow().getDecorView(), all);
        Rect f = screenRect(focused);
        for (View other : all) {
            if (other == focused || isAncestor(other, focused) || isAncestor(focused, other)) continue;
            Rect o = screenRect(other);
            Rect both = new Rect();
            if (!both.setIntersect(f, o)) continue;
            long area = (long) both.width() * both.height();
            long smaller = Math.min((long) f.width() * f.height(), (long) o.width() * o.height());
            if (smaller > 0 && area * 3 >= smaller) return name(other) + " at " + o + " vs " + f;
        }
        return null;
    }

    private static boolean isAncestor(View maybeAncestor, View v) {
        for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) if (p == maybeAncestor) return true;
        return false;
    }

    /** The glass cursor must sit on the focused card, within a few pixels. */
    private String gliderMismatch(View focused) throws Exception {
        if (focused.getId() != R.id.card) return null;
        Glider glider = field("glider");
        if (glider == null) return null;
        float[] shape = new float[5];
        if (!glider.copyVisualBounds(shape)) return "glass cursor has no position on a focused card";
        Rect r = new Rect(0, 0, focused.getWidth(), focused.getHeight());
        ((ViewGroup) home.findViewById(R.id.root)).offsetDescendantRectToMyCoords(focused, r);
        float dx = Math.abs(r.exactCenterX() - (shape[0] + shape[2]) / 2f);
        float dy = Math.abs(r.exactCenterY() - (shape[1] + shape[3]) / 2f);
        if (dx <= 4f && dy <= 4f) return null;
        frames(90); // a slow glide still lands; a stuck one does not
        View still = home.getCurrentFocus();
        float[] later = new float[5];
        glider.copyVisualBounds(later);
        Rect r2 = new Rect(0, 0, still.getWidth(), still.getHeight());
        ((ViewGroup) home.findViewById(R.id.root)).offsetDescendantRectToMyCoords(still, r2);
        float dx2 = Math.abs(r2.exactCenterX() - (later[0] + later[2]) / 2f);
        float dy2 = Math.abs(r2.exactCenterY() - (later[1] + later[3]) / 2f);
        return "glass cursor is off the focused card by " + Math.round(dx) + "," + Math.round(dy)
                + " px (card centre x " + Math.round(r.exactCenterX()) + ", cursor x " + Math.round((shape[0] + shape[2]) / 2f)
                + "); 1.5 s later " + Math.round(dx2) + "," + Math.round(dy2) + " px (card x " + Math.round(r2.exactCenterX())
                + ", cursor x " + Math.round((later[0] + later[2]) / 2f) + ", focus " + name(still) + ")";
    }

    @SuppressWarnings("unchecked")
    private <V> V field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return (V) field.get(home);
    }

    @SuppressWarnings("unused")
    private static Method method(String name, Class<?>... types) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m;
    }
}
