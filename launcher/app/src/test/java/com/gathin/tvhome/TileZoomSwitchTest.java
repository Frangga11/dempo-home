package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;

/**
 * The "Icon animation" switch reaches every tile: with it off no tile grows when the cursor lands on it, in the
 * Dock carousel and the Grid, including tiles that were waiting off screen or in a list's cache.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class TileZoomSwitchTest {
    private static final int APPS = 14;
    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @Before public void launchHome() {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < APPS; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            Shadows.shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            try {
                Shadows.shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        // Home remembers the last app across restarts in statics; every test starts as a TV just switched on.
        for (String remembered : new String[]{"lastFocusedKey", "lastFocusedTopPillKey"}) {
            try {
                Field f = MainActivity.class.getDeclaredField(remembered);
                f.setAccessible(true);
                f.set(null, null);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        NavigationState.startAtHome = true;
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        frames(4); // The window attaches on its first frame.
        frames(60);
    }

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    /** Icon animation off: no tile grows, including tiles that were waiting off screen when it was switched off. */
    @Test public void iconAnimationOffMeansNoTileGrowsAnywhere() throws Exception {
        try {
            choose(DockPreferences.Orientation.HORIZONTAL, 5);
            CarouselRecyclerView dock = field("dockRecycler");
            focusHeader("zoom: ");
            press(KeyEvent.KEYCODE_DPAD_DOWN, 30);
            assertTrue(state(), focusedIn(dock) >= 0);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 40);
            assertTrue("with the switch on, the tile grows", focusedCard().getScaleX() > 1.01f);
            home.setIconAnimationsEnabled(false);
            frames(20);
            for (int i = 0; i < APPS; i++) {
                press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
                assertEquals(state() + "dock tile " + focusedIn(dock) + " stays its size", 1f, focusedCard().getScaleX(), 0.001f);
            }
            for (int i = 0; i < APPS; i++) {
                press(KeyEvent.KEYCODE_DPAD_LEFT, 30);
                assertEquals(state() + "dock tile " + focusedIn(dock) + " stays its size", 1f, focusedCard().getScaleX(), 0.001f);
            }
            choose(DockPreferences.Orientation.VERTICAL, 4);
            RecyclerView grid = field("grid");
            focusHeader("zoom grid: ");
            press(KeyEvent.KEYCODE_DPAD_DOWN, 30);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 30);
            for (int i = 0; i < APPS; i++) {
                View card = focusedCard();
                if (card != null) assertEquals(state() + "grid tile stays its size", 1f, card.getScaleX(), 0.001f);
                press(i % 4 == 3 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_RIGHT, 30);
            }
            assertTrue(state(), focusedIn(grid) >= 0 || focusedCard() != null);
        } finally {
            home.setIconAnimationsEnabled(true);
        }
    }

    private String state() throws Exception {
        View focus = home.getCurrentFocus();
        RecyclerView dock = field("dockRecycler"), grid = field("grid");
        StringBuilder s = new StringBuilder(" [focus=").append(focus == null ? "none"
                : home.getResources().getResourceEntryName(focus.getId())).append(" attached=")
                .append(focus != null && focus.isAttachedToWindow()).append(" dockChildren=");
        for (int i = 0; i < dock.getChildCount(); i++) {
            s.append(dock.getChildAdapterPosition(dock.getChildAt(i))).append(',');
        }
        s.append(" gridChildren=").append(grid.getChildCount()).append(" movingPos=")
                .append(this.<Integer>field("movingPos")).append(" pendingLayout=")
                .append(dock.isLayoutRequested()).append("] ");
        return s.toString();
    }

    private void choose(DockPreferences.Orientation orientation, int capacity) throws Exception {
        assertTrue(DockPreferences.save(home, orientation, capacity));
        Method apply = MainActivity.class.getDeclaredMethod("applyDockPreferenceChange");
        apply.setAccessible(true);
        apply.invoke(home);
        frames(60);
    }

    private void focusHeader(String at) throws Exception {
        leaveTouchMode();
        View button = home.findViewById(R.id.btnHome);
        assertTrue(at + state() + "header must take focus, shown=" + button.isShown() + " size="
                + button.getWidth() + "x" + button.getHeight(), button.requestFocus());
    }

    private void press(int code, int frames) {
        leaveTouchMode();
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        frames(frames);
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            leaveTouchMode();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private View focusedCard() {
        View focused = home.getCurrentFocus();
        return focused != null && focused.getId() == R.id.card ? focused : null;
    }

    private int focusedIn(RecyclerView list) {
        View card = focusedCard();
        if (card == null) return -1;
        RecyclerView.ViewHolder holder = list.findContainingViewHolder(card);
        return holder == null ? -1 : holder.getBindingAdapterPosition();
    }

    private void leaveTouchMode() {
        if (home != null) allowFocus(home.getWindow().getDecorView());
    }

    private static void allowFocus(View view) {
        if (view.isFocusable() && !view.isFocusableInTouchMode()) view.setFocusableInTouchMode(true);
        if (!(view instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) allowFocus(group.getChildAt(i));
    }

    @SuppressWarnings("unchecked")
    private <V> V field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return (V) field.get(home);
    }
}
