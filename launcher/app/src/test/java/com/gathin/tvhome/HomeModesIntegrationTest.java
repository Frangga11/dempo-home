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
 * Drives the real Home with DPAD keys in both app modes and at every Dock capacity.
 * The faults it guards against lived between layout passes, adapters and focus, where no
 * single-class test could see them.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class HomeModesIntegrationTest {
    private static final int APPS = 14;

    /** Robolectric answers getCurrentFocus() with a fixed value; Home relies on the real one. */
    public static class FocusReportingHome extends MainActivity {
        @Override public View getCurrentFocus() {
            return getWindow() == null ? null : getWindow().getDecorView().findFocus();
        }

        /** The simulated window never reports focus, which mutes sounds and the carousel's fixed cursor. */
        @Override public boolean hasWindowFocus() {
            return true;
        }
    }

    private ActivityController<FocusReportingHome> controller;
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
        controller = Robolectric.buildActivity(FocusReportingHome.class).setup();
        home = controller.get();
        frames(4); // The window attaches on its first frame.
        frames(60);
    }

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void horizontalModeKeepsItsDockAndDpadPathAtEveryCapacity() throws Exception {
        for (int capacity : new int[] {4, 5, 6}) {
            String at = "capacity " + capacity + ": ";
            choose(DockPreferences.Orientation.HORIZONTAL, capacity);
            CarouselRecyclerView dock = field("dockRecycler");
            assertTrue(at + "Dock must be on screen", dock.isShown() && dock.getHeight() > 0);
            assertTrue(at + "every app belongs to the carousel", dock.getAdapter().getItemCount() >= APPS);
            assertFalse(at + "tray must be drawn", trayIsMissing());
            assertLayoutIsAtRest(at);

            focusHeader(at);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 30);
            assertTrue(at + state() + "DOWN must reach the Dock from the header", focusedIn(dock) >= 0);
            for (int i = 0; i < APPS; i++) press(KeyEvent.KEYCODE_DPAD_LEFT, 0);
            frames(40);
            assertEquals(at + state(), 0, focusedIn(dock));

            float lane = Float.NaN;
            for (int i = 1; i <= 6; i++) {
                press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
                assertEquals(at + state(), i, focusedIn(dock));
                float x = centerX(focusedCard());
                if (i > 1) assertEquals(at + "the selected app rests in one lane", lane, x, 1.5f);
                lane = x;
                assertGliderOnFocusedCard(at + "slot " + i);
            }
            // Presses faster than frames must all count, and end with the cursor on the right app.
            for (int i = 0; i < 3; i++) press(KeyEvent.KEYCODE_DPAD_RIGHT, 0);
            frames(40);
            assertEquals(at + state(), 9, focusedIn(dock));
            assertGliderOnFocusedCard(at + "after fast right");
            for (int i = 0; i < 9; i++) press(KeyEvent.KEYCODE_DPAD_LEFT, 2);
            frames(40);
            assertEquals(at + state(), 0, focusedIn(dock));
            assertGliderOnFocusedCard(at + "after fast left");

            press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
            press(KeyEvent.KEYCODE_DPAD_UP, 30);
            assertEquals(at + "UP must reach the header", -1, focusedIn(dock));
            press(KeyEvent.KEYCODE_DPAD_DOWN, 30);
            assertEquals(at + "DOWN returns to the app last used", 2, focusedIn(dock));
        }
    }

    /** An app removed (adb, Bugjaeger) while its Grid tile has the cursor: the remote keeps working at once. */
    @Test public void removingTheAppUnderTheCursorLeavesTheRemoteWorking() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 4);
        RecyclerView grid = field("grid");
        AppAdapter gridAdapter = field("adapter");
        focusHeader("remove: ");
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
        int at = focusedIn(grid);
        assertTrue(state() + "the cursor is in the Grid", at >= 0);
        String key = gridAdapter.keyAt(at);
        String pkg = key.contains("/") ? key.substring(0, key.indexOf('/')) : key;
        Context context = RuntimeEnvironment.getApplication();
        // As adb uninstall leaves it: the app's launcher entry gone.
        ComponentName gone = new ComponentName(pkg, "com.example.Main");
        Shadows.shadowOf(context.getPackageManager()).clearIntentFilterForActivity(gone);
        Shadows.shadowOf(context.getPackageManager()).removeActivity(gone);
        home.sendBroadcast(new Intent(Intent.ACTION_PACKAGE_REMOVED, android.net.Uri.fromParts("package", pkg, null)));
        frames(Math.round(MainActivity.FOCUS_GUARD_MS / 16f) + 40);
        assertTrue(state() + "the app is gone", gridAdapter.positionOf(key) < 0);
        View focus = home.getCurrentFocus();
        assertFalse(state() + "the cursor is on a live control, not lost", home.cursorIsLost(focus));
        assertTrue(state() + "the cursor is on a tile", focusedCard() != null);
        View before = home.getCurrentFocus();
        press(KeyEvent.KEYCODE_DPAD_LEFT, 30);
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
        assertTrue(state() + "the remote still moves the cursor", focusedCard() != null);
        assertTrue(state() + "the cursor moved", before != home.getCurrentFocus() || focusedIn(grid) >= 0);
    }

    /** Removed through Android's own question, the app going before Home is back, or a moment after. */
    @Test public void theCursorStaysOnTheAppsAfterAnUninstall() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 4);
        RecyclerView grid = field("grid");
        RecyclerView dock = field("dockRecycler");
        AppAdapter apps = field("adapter");
        for (boolean goneBeforeHomeIsBack : new boolean[] {true, false}) {
            // A tile in the first row, one further down, the last one there is, then one in the Dock.
            for (int slot : goneBeforeHomeIsBack ? new int[] {1, 5, -1, -2} : new int[] {1, -1, -2}) {
                String at = (goneBeforeHomeIsBack ? "gone before" : "gone after") + ", tile " + slot + ": ";
                boolean inDock = slot == -2;
                focusHeader(at);
                press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
                int goal = slot;
                if (inDock) {
                    press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
                    goal = focusedIn(dock);
                } else {
                    press(KeyEvent.KEYCODE_DPAD_DOWN, 60);
                    if (slot < 0) {
                        goal = apps.getItemCount() - 1;
                        while (!apps.keyAt(goal).startsWith("com.example.app")) goal--;
                    }
                    for (int row = 0; row < goal / 4; row++) press(KeyEvent.KEYCODE_DPAD_DOWN, 60);
                    for (int i = 0; i < 4 && focusedIn(grid) % 4 < goal % 4; i++) press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
                    for (int i = 0; i < 4 && focusedIn(grid) % 4 > goal % 4; i++) press(KeyEvent.KEYCODE_DPAD_LEFT, 30);
                    assertEquals(at + state(), goal, focusedIn(grid));
                }
                String key = inDock ? ((DockAdapter) dock.getAdapter()).keyAt(goal) : apps.keyAt(goal);
                String pkg = key.substring(0, key.indexOf('/'));
                assertTrue(at + pkg, pkg.startsWith("com.example.app"));

                StringBuilder path = new StringBuilder("before: ").append(cursorAt());
                controller.pause();
                frames(10);
                ComponentName gone = new ComponentName(pkg, "com.example.Main");
                if (!goneBeforeHomeIsBack) {
                    controller.resume();
                    frames(20);
                }
                Shadows.shadowOf(home.getPackageManager()).clearIntentFilterForActivity(gone);
                Shadows.shadowOf(home.getPackageManager()).removeActivity(gone);
                if (goneBeforeHomeIsBack) controller.resume();
                else home.sendBroadcast(new Intent(Intent.ACTION_PACKAGE_REMOVED, android.net.Uri.fromParts("package", pkg, null)));
                String last = "";
                for (int i = 0; i < 120; i++) {
                    frames(1);
                    String now = cursorAt();
                    if (!now.equals(last)) path.append("\n").append(i).append(": ").append(now);
                    last = now;
                }
                at += path + "\n";
                assertTrue(at + "the app is gone", apps.positionOf(key) < 0);
                RecyclerView list = inDock ? dock : grid;
                assertEquals(at + "the tile that took its place", Math.min(goal, list.getAdapter().getItemCount() - 1), focusedIn(list));
                assertGliderOnFocusedCard(at);
                android.graphics.Rect card = inRoot(focusedCard());
                assertTrue(at + "the whole tile is on screen " + card, card.top >= 0
                        && card.bottom <= home.getWindow().getDecorView().getHeight());
                assertFalse(at + "the header is not remembered as the place to return to",
                        (Boolean) field("lastFocusWasTopPill"));
                // The remote still goes on from there, and up to the header.
                for (int i = 0; i < 5; i++) press(KeyEvent.KEYCODE_DPAD_UP, 60);
                assertTrue(at + "UP leaves the apps", focusedCard() == null && home.getCurrentFocus() != null);
            }
        }
    }

    @Test public void verticalModeAppliesEveryCapacityToTheDockAndItsFocusPath() throws Exception {
        for (int capacity : new int[] {4, 6, 5}) {
            String at = "capacity " + capacity + ": ";
            choose(DockPreferences.Orientation.VERTICAL, capacity);
            CarouselRecyclerView dock = field("dockRecycler");
            RecyclerView grid = field("grid");
            assertEquals(at + state(), capacity, dock.getAdapter().getItemCount());
            assertTrue(at + "Dock must be on screen", dock.isShown() && dock.getHeight() > 0);
            assertFalse(at + "tray must be drawn", trayIsMissing());
            assertEquals(at + "every Grid row holds as many apps as the Dock", capacity,
                    ((androidx.recyclerview.widget.GridLayoutManager) grid.getLayoutManager()).getSpanCount());
            View first = grid.getChildAt(0), last = grid.getChildAt(capacity - 1), next = grid.getChildAt(capacity);
            assertEquals(at, first.getTop(), last.getTop());
            if (next != null) assertTrue(at + "the next app starts a new row", next.getTop() > first.getTop());
            float[] dockX = new float[1];

            focusHeader(at);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
            for (int slot = 0; slot < capacity; slot++) {
                assertEquals(at + state(), slot, focusedIn(dock));
                dockX[0] = centerX(focusedCard());
                press(KeyEvent.KEYCODE_DPAD_DOWN, 60);
                int cell = focusedIn(grid);
                assertEquals(at + "DOWN leads to the app directly below", slot, cell);
                assertEquals(at + "Dock and Grid columns line up", dockX[0], centerX(focusedCard()), 2f);
                press(KeyEvent.KEYCODE_DPAD_UP, 60);
                assertEquals(at + "UP returns to the slot it came from", slot, focusedIn(dock));
                assertGliderOnFocusedCard(at + "slot " + slot);
                if (slot < capacity - 1) press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
            }
            for (int i = 0; i < capacity; i++) press(KeyEvent.KEYCODE_DPAD_LEFT, 0);
            frames(30);
            assertEquals(at + "presses faster than frames must all count", 0, focusedIn(dock));
        }
    }

    @Test public void switchingModesBackAndForthLeavesBothUsable() throws Exception {
        for (int round = 0; round < 2; round++) {
            choose(DockPreferences.Orientation.HORIZONTAL, 5);
            CarouselRecyclerView dock = field("dockRecycler");
            assertTrue(dock.isShown() && !trayIsMissing());
            assertTrue(dock.getAdapter().getItemCount() >= APPS);
            choose(DockPreferences.Orientation.VERTICAL, 5);
            assertEquals(5, dock.getAdapter().getItemCount());
            assertTrue(dock.isShown());
            assertLayoutIsAtRest("vertical: ");
        }
    }

    @Test public void moveModeCarriesTheSameAppInBothModes() throws Exception {
        for (int capacity : new int[] {4, 5, 6}) {
            String at = "capacity " + capacity + ": ";
            choose(DockPreferences.Orientation.VERTICAL, capacity);
            CarouselRecyclerView dock = field("dockRecycler");
            RecyclerView grid = field("grid");
            DockAdapter dockAdapter = field("dockAdapter");
            AppAdapter gridAdapter = field("adapter");
            focusHeader(at);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
            String key = dockAdapter.keyAt(0);
            startMove(key, true);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 20);
            assertEquals(at + state(), 1, dockAdapter.positionOf(key));
            assertEquals(at + state(), 1, focusedIn(dock));
            press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
            assertEquals(at + state(), 1, gridAdapter.positionOf(key));
            assertEquals(at + state(), 1, focusedIn(grid));
            assertEquals(at + state(), capacity, dockAdapter.getItemCount());
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 20);
            assertEquals(at + state(), 2, gridAdapter.positionOf(key));
            assertEquals(at + state(), 2, focusedIn(grid));
            assertGliderOnFocusedCard(at + "while moving");
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
            frames(40);
            assertEquals(at + state(), 2, gridAdapter.positionOf(key));

            choose(DockPreferences.Orientation.HORIZONTAL, capacity);
            focusHeader(at);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
            int from = focusedIn(dock);
            assertTrue(at, from >= 0 && from + 2 < dockAdapter.getItemCount());
            key = dockAdapter.keyAt(from);
            startMove(key, true);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 20);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 20);
            assertEquals(at + state(), from + 2, dockAdapter.positionOf(key));
            assertEquals(at + state(), from + 2, focusedIn(dock));
            assertGliderOnFocusedCard(at + "while moving in the carousel");
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
            frames(40);
        }
    }

    /** The tray records where it was drawn, so draw the Dock once and look. */
    private boolean trayIsMissing() throws Exception {
        View dock = field("dockRecycler");
        dock.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(
                dock.getWidth(), dock.getHeight(), android.graphics.Bitmap.Config.ARGB_8888)));
        return this.<DockDecoration>field("tray").area.isEmpty();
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

    @Test public void heldMoveKeySlidesCardsWithoutJumpsAndSoundsOncePerStep() throws Exception {
        for (DockPreferences.Orientation mode : DockPreferences.Orientation.values()) {
            choose(mode, 5);
            CarouselRecyclerView dock = field("dockRecycler");
            DockAdapter dockAdapter = field("dockAdapter");
            focusHeader(mode + ": ");
            press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
            int sounds = navSounds();
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
            assertEquals(mode + ": one sound per ordinary step", sounds + 1, navSounds());

            String key = dockAdapter.keyAt(focusedIn(dock));
            sounds = navSounds();
            startMove(key, true);
            assertEquals(mode + ": entering Move Mode adds no navigation sound", sounds, navSounds());
            int slot = dock.getChildAt(1).getLeft() - dock.getChildAt(0).getLeft();
            java.util.Map<String, Float> last = drawnPositions(dock, dockAdapter);
            int start = dockAdapter.positionOf(key);
            for (int step = 1; step <= 2; step++) {
                // Nine frames is shorter than the slide: each step interrupts the one before.
                home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
                for (int f = 0; f < 9; f++) {
                    frames(1);
                    java.util.Map<String, Float> now = drawnPositions(dock, dockAdapter);
                    for (String app : now.keySet()) if (last.containsKey(app)) {
                        assertEquals(mode + ": step " + step + " frame " + f + " " + app + " jumped",
                                last.get(app), now.get(app), slot * 0.45f);
                    }
                    last = now;
                }
                assertEquals(mode + ": ", start + step, dockAdapter.positionOf(key));
                assertEquals(mode + ": one sound per moved step", sounds + step, navSounds());
            }
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
            frames(30);
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
            home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
            frames(40);
            assertEquals(mode + ": putting it down adds no navigation sound", sounds + 2, navSounds());
        }
    }

    /**
     * In the Settings popup, for each of the three packs: every arrow press is heard exactly once, moves and
     * edges alike, and Back closing the popup is heard once (the owner heard doubles with PS2 and Switch).
     */
    @Test public void everyPressInSettingsIsHeardOnceInEachPack() throws Exception {
        for (String pack : SoundEffects.PACKS) {
            SoundEffects.setTheme(home, pack);
            frames(10);
            home.showSettingsPopup();
            frames(40);
            Field ref = ModernSettingsDialog.class.getDeclaredField("sSettingsDialog");
            ref.setAccessible(true);
            android.app.Dialog dialog = ((java.lang.ref.WeakReference<android.app.AlertDialog>) ref.get(null)).get();
            assertTrue(pack + ": Settings is open", dialog != null && dialog.isShowing());
            android.view.Window.Callback keys = dialog.getWindow().getCallback();
            int[] presses = {KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT};
            int step = 0;
            View decor = dialog.getWindow().getDecorView();
            for (int key : presses) {
                int before = allSounds(pack);
                View was = decor.findFocus();
                // As the window does it: the popup's own handlers first, then the focus search.
                boolean handled = keys.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
                if (!handled && was != null) {
                    int direction = key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                            : key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                            : key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : View.FOCUS_RIGHT;
                    View next = was.focusSearch(direction);
                    if (next != null) next.requestFocus(direction);
                }
                keys.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
                frames(30);
                String what = pack + ", press " + ++step + " (" + KeyEvent.keyCodeToString(key) + ")";
                if (decor.findFocus() != was) assertEquals(what + ": a move is heard once", before + 1, allSounds(pack));
                else assertTrue(what + ": never heard twice", allSounds(pack) <= before + 1);
            }
            int before = allSounds(pack);
            keys.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
            keys.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
            frames(30);
            if (dialog.isShowing()) {  // Back went up a level first; once more closes the popup
                keys.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
                keys.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
                frames(30);
                assertEquals(pack + ": each Back is heard once", before + 2, allSounds(pack));
            } else {
                assertEquals(pack + ": closing Settings is heard once", before + 1, allSounds(pack));
            }
            assertTrue(pack + ": Settings closed", !dialog.isShowing());
            frames(30);
        }
        SoundEffects.setTheme(home, SoundEffects.THEME_PS5);
    }

    /** Every sound of {@code pack} played so far. */
    private static int allSounds(String pack) throws Exception {
        Field pool = SoundEffects.class.getDeclaredField("pool");
        pool.setAccessible(true);
        org.robolectric.shadows.ShadowSoundPool shadow = Shadows.shadowOf((android.media.SoundPool) pool.get(null));
        int count = 0;
        for (Field f : R.raw.class.getFields()) {
            if (f.getName().startsWith(pack + "_")) count += shadow.getResourcePlaybacks(f.getInt(null)).size();
        }
        return count;
    }

    /** A TV with HDMI inputs and a long Wi-Fi name keeps the navigation's names whole (seen on a Polytron TV). */
    @Test public void theNavigationKeepsItsRoomOnEveryTv() throws Exception {
        android.widget.TextView wifi = home.findViewById(R.id.btnWifi);
        View nav = home.findViewById(R.id.navPill);
        assertEquals("Inputs open from Quick Settings, not from the header", View.GONE,
                home.findViewById(R.id.btnInputs).getVisibility());
        wifi.setText("Jaringan Rumah Keluarga Besar Lantai Dua 5G");
        Method apply = MainActivity.class.getDeclaredMethod("applyHeaderWidths");
        apply.setAccessible(true);
        for (int i = 0; i < 6; i++) {
            frames(2);
            apply.invoke(home);
        }
        frames(10);
        float density = home.getResources().getDisplayMetrics().density;
        View header = (View) home.findViewById(R.id.leftBlock).getParent();
        int needed = Math.min(Math.round(header.getWidth() * 0.39f), Math.round(330f * density));
        assertTrue("navigation " + nav.getWidth() + " < " + needed, nav.getWidth() >= needed - Math.round(2 * density));
        assertTrue("the Wi-Fi name gave way", wifi.getLayout() == null || wifi.getLayout().getEllipsisCount(0) > 0
                || wifi.getWidth() < Math.round(150f * density));
    }

    @Test public void carouselMovesOnTheFirstFrameAndNeverJumps() throws Exception {
        for (int capacity : new int[] {4, 5, 6}) {
            String at = "capacity " + capacity + ": ";
            choose(DockPreferences.Orientation.HORIZONTAL, capacity);
            CarouselRecyclerView dock = field("dockRecycler");
            DockAdapter adapter = field("dockAdapter");
            focusHeader(at);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
            for (int i = 0; i < APPS; i++) press(KeyEvent.KEYCODE_DPAD_LEFT, 0);
            frames(40);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 40);
            int slot = dock.getChildAt(1).getLeft() - dock.getChildAt(0).getLeft();
            java.util.Map<String, Float> last = drawnPositions(dock, adapter);
            // A held key repeats about every 50 ms, then the direction is reversed mid-slide.
            int[] keys = {KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT};
            for (int k = 0; k < keys.length; k++) {
                home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keys[k]));
                for (int f = 0; f < 3; f++) {
                    frames(1);
                    java.util.Map<String, Float> now = drawnPositions(dock, adapter);
                    float largest = 0f;
                    for (String app : now.keySet()) if (last.containsKey(app)) {
                        largest = Math.max(largest, Math.abs(now.get(app) - last.get(app)));
                    }
                    if (k == 0 && f == 0) assertTrue(at + "the first frame must already move", largest > slot * 0.08f);
                    assertTrue(at + "key " + k + " frame " + f + " jumped " + largest + " of " + slot,
                            largest < slot * 0.7f);
                    last = now;
                }
            }
            frames(40);
            assertEquals(at, 3, focusedIn(dock));
            assertGliderOnFocusedCard(at + "after reversing");
            for (int i = 0; i < dock.getChildCount(); i++) assertEquals(at, 0f, dock.getChildAt(i).getTranslationX(), 0f);
        }
    }

    @Test public void carryingAnAppBetweenDockAndGridSoundsOncePerStep() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 5);
        RecyclerView grid = field("grid");
        CarouselRecyclerView dock = field("dockRecycler");
        AppAdapter gridAdapter = field("adapter");
        focusHeader("");
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        press(KeyEvent.KEYCODE_DPAD_DOWN, 60);
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 30);
        assertEquals(1, focusedIn(grid));
        StringBuilder strays = new StringBuilder();
        home.getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> {
            if (n != null && n.getId() != R.id.card) strays.append(n.getId() == View.NO_ID ? n.getClass().getSimpleName()
                    : home.getResources().getResourceEntryName(n.getId())).append(' ');
        });
        startMove(gridAdapter.keyAt(1), false);
        int sounds = navSounds();
        int step = 0;
        for (int key : new int[] {KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP}) {
            press(key, 20);
            assertEquals("step " + ++step + ", focus strayed to: " + strays, sounds + step, navSounds());
        }
        assertTrue(focusedIn(dock) >= 0);
        assertEquals("focus must stay with the app being moved", "FadeTopFrame",
                strays.length() == 0 ? "FadeTopFrame" : strays.toString().replace("gridWrap", "FadeTopFrame")
                        .replaceAll("(FadeTopFrame ?)+", "FadeTopFrame"));
        assertFalse("the parking place must be closed again", home.findViewById(R.id.gridWrap).isFocused());
    }

    /**
     * Replays the same long run of remote presses in both modes and at every capacity, and compares
     * every step with the recorded one: where focus went, how far Home had scrolled and the app order.
     * The recording was made before the retired raised-Dock code was taken out of MainActivity, so it
     * shows that removing it changed nothing a person can see. Record again only for a wanted change.
     */
    @Test public void remotePressesLeadExactlyWhereTheyWereRecorded() throws Exception {
        StringBuilder trace = new StringBuilder();
        java.util.Random random = new java.util.Random(20261217L);
        int[] keys = {KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN};
        int[] waits = {0, 1, 3, 12, 50};
        for (DockPreferences.Orientation mode : DockPreferences.Orientation.values()) {
            for (int capacity : new int[] {4, 5, 6}) {
                trace.append(mode).append(' ').append(capacity).append('\n');
                choose(mode, capacity);
                focusHeader("");
                press(KeyEvent.KEYCODE_DPAD_DOWN, 50);
                for (int i = 0; i < 70; i++) {
                    press(keys[random.nextInt(keys.length)], waits[random.nextInt(waits.length)]);
                    step(trace);
                }
                for (int round = 0; round < 2; round++) {
                    frames(50);
                    DockAdapter dockAdapter = field("dockAdapter");
                    boolean inDock = round == 0 || mode == DockPreferences.Orientation.HORIZONTAL;
                    String app = inDock ? dockAdapter.keyAt(1) : this.<AppAdapter>field("adapter").keyAt(1);
                    trace.append("\nmove ").append(app.charAt("com.example.app".length())).append('\n');
                    startMove(app, inDock);
                    for (int i = 0; i < 25; i++) {
                        press(keys[random.nextInt(keys.length)], 9 + random.nextInt(12));
                        step(trace);
                    }
                    // Put it down the first time, take it back the second.
                    press(round == 0 ? KeyEvent.KEYCODE_DPAD_CENTER : KeyEvent.KEYCODE_BACK, 50);
                    step(trace);
                    trace.append("\norder ");
                    for (AppAdapter.Entry entry : this.<AppAdapter>field("adapter").allEntriesSnapshot()) {
                        trace.append(entry.pkg.charAt(entry.pkg.length() - 1));
                    }
                }
                trace.append('\n');
            }
        }
        assertMatchesRecording("/home-navigation-trace.txt", trace.toString());
    }

    @Test public void returningHomeWithNothingChangedRebuildsNothing() throws Exception {
        for (DockPreferences.Orientation mode : DockPreferences.Orientation.values()) {
            choose(mode, 5);
            focusHeader("");
            press(KeyEvent.KEYCODE_DPAD_DOWN, 50);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 50);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 60);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 60);
            RecyclerView dock = field("dockRecycler"), grid = field("grid");
            int[] changes = {0};
            RecyclerView.AdapterDataObserver counter = new RecyclerView.AdapterDataObserver() {
                @Override public void onChanged() { changes[0]++; }
                @Override public void onItemRangeChanged(int start, int count) { changes[0]++; }
            };
            dock.getAdapter().registerAdapterDataObserver(counter);
            grid.getAdapter().registerAdapterDataObserver(counter);
            View card = focusedCard();
            int slot = focusedIn(dock), cell = focusedIn(grid);
            View scroll = field("classicHomeScroll");
            int scrolled = scroll.getScrollY();
            assertNotNull(mode + state(), card);
            controller.pause().resume();
            frames(60);
            dock.getAdapter().unregisterAdapterDataObserver(counter);
            grid.getAdapter().unregisterAdapterDataObserver(counter);
            assertEquals(mode + ": tiles were rebuilt", 0, changes[0]);
            assertEquals(mode + ": the same app keeps the same view", card, focusedCard());
            assertEquals(mode + state(), slot, focusedIn(dock));
            assertEquals(mode + state(), cell, focusedIn(grid));
            assertEquals(mode + ": Home stays where it was", scrolled, scroll.getScrollY());
            assertGliderOnFocusedCard(mode + ": after returning");
        }
    }

    @Test public void homeKeyKeepsTheAppThatAlreadyHasFocus() throws Exception {
        for (DockPreferences.Orientation mode : DockPreferences.Orientation.values()) {
            choose(mode, 5);
            focusHeader("");
            press(KeyEvent.KEYCODE_DPAD_DOWN, 50);
            press(KeyEvent.KEYCODE_DPAD_RIGHT, 50);
            View card = focusedCard();
            assertNotNull(mode + state(), card);
            press(KeyEvent.KEYCODE_HOME, 50);
            assertEquals(mode + state(), card, focusedCard());
        }
    }

    @Test public void homeWithTheGridOpenClosesItAndStartsAtBeranda() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 5);
        RecyclerView grid = field("grid");
        focusHeader("grid home: ");
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        for (int i = 0; i < 3; i++) press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        assertTrue(state() + "the cursor is down in the Grid", focusedIn(grid) >= 0);
        controller.newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        frames(120);
        assertEquals(state() + "Home starts at Beranda", home.findViewById(R.id.btnHome), home.getCurrentFocus());
        assertTrue(state() + "the header is back", home.findViewById(R.id.homeHeaderRow).isShown());
        View scroll = field("classicHomeScroll");
        if (scroll != null) assertEquals(state() + "the Grid went down", 0, scroll.getScrollY());
    }

    @Test public void turningTheTvBackOnStartsAtBeranda() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 5);
        focusHeader("wake: ");
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        assertNotNull(state() + "on a Dock app", focusedCard());
        MainActivity.screenCameOn();
        frames(60);
        assertEquals(state() + "from an app", home.findViewById(R.id.btnHome), home.getCurrentFocus());
        View verse = home.findViewById(R.id.ayahOpenHint);
        if (verse != null && verse.isShown()) {
            leaveTouchMode();
            assertTrue(verse.requestFocus());
            MainActivity.screenCameOn();
            frames(60);
            assertEquals(state() + "from the verse", home.findViewById(R.id.btnHome), home.getCurrentFocus());
        }
    }

    @Test public void prayerHeadingKeepsTheCursorOnLeftAndRight() throws Exception {
        View heading = home.findViewById(R.id.prayerHeader);
        leaveTouchMode();
        assertTrue(state() + "the prayer heading takes the cursor", heading.requestFocus());
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 20);
        assertEquals(state() + "Right stays: nothing to its right", heading, home.getCurrentFocus());
        press(KeyEvent.KEYCODE_DPAD_LEFT, 20);
        assertEquals(state() + "Left stays", heading, home.getCurrentFocus());
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        assertNotNull(state() + "Down goes to the Dock", focusedCard());
    }

    @Test public void quickUpsAndDownsBetweenGridAndDockStayOnTheApps() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 5);
        RecyclerView dock = field("dockRecycler"), grid = field("grid");
        focusHeader("storm: ");
        press(KeyEvent.KEYCODE_DPAD_DOWN, 40);
        assertTrue(state() + "on the Dock", focusedIn(dock) >= 0);
        // From a held key's repeat (about 3 frames) to unhurried presses.
        for (int gap : new int[]{2, 3, 4, 6, 10}) {
            for (int round = 0; round < 3; round++) {
                // Fourteen apps, five in the Dock: two Grid rows below it.
                for (int i = 0; i < 2; i++) press(KeyEvent.KEYCODE_DPAD_DOWN, gap);
                frames(40);
                assertTrue(state() + "gap " + gap + ": two downs reach the second Grid row", focusedIn(grid) >= 5);
                for (int i = 0; i < 2; i++) {
                    press(KeyEvent.KEYCODE_DPAD_UP, gap);
                    // Up from a Grid row lands on a row above or on the Dock: never across the screen.
                    for (int f = 0; f < 12; f++) {
                        assertOnTheApps("gap " + gap + " up " + i + " frame " + f);
                        frames(1);
                    }
                }
                frames(60);
                assertTrue(state() + "gap " + gap + ": two downs and two ups end on the Dock",
                        focusedIn(dock) >= 0);
            }
        }
    }

    /** Never the verse, the prayer heading or the header: only a tile (or, for a frame, nothing). */
    private void assertOnTheApps(String at) throws Exception {
        View focus = home.getCurrentFocus();
        if (focus == null) return;
        View header = home.findViewById(R.id.homeHeaderRow);
        for (View v = focus; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            int id = v.getId();
            assertFalse(at + state() + "the cursor escaped to the Islamic shelf",
                    id == R.id.ayahOpenHint || id == R.id.prayerHeader || id == R.id.islamicShelf);
            assertFalse(at + state() + "the cursor escaped to the header", v == header);
        }
    }

    @Test public void returningHomeShowsWhatChangedMeanwhile() throws Exception {
        AppAdapter adapter = field("adapter");
        android.content.pm.PackageManager pm = home.getPackageManager();
        int before = adapter.allEntriesSnapshot().size();

        ComponentName added = new ComponentName("com.example.appz", "com.example.Main");
        Shadows.shadowOf(pm).addActivityIfNotPresent(added);
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        Shadows.shadowOf(pm).addIntentFilterForActivity(added, filter);
        controller.pause().resume();
        frames(60);
        assertEquals("an installed app appears", before + 1, adapter.allEntriesSnapshot().size());

        Shadows.shadowOf(pm).removeActivity(added);
        controller.pause().resume();
        frames(60);
        assertEquals("a removed app goes", before, adapter.allEntriesSnapshot().size());

        ChildModeManager.setChildModeEnabled(home, true);
        ChildModeManager.setAppHidden(home, "com.example.appc", true);
        home.reloadTiles();
        frames(60);
        assertEquals("a hidden app goes at once", before - 1, adapter.allEntriesSnapshot().size());
        assertTrue(hasApp(adapter, "com.example.appa") && !hasApp(adapter, "com.example.appc"));
        ChildModeManager.setChildModeEnabled(home, false);
        home.reloadTiles();
        frames(60);
        assertEquals("and returns with Child Mode off", before, adapter.allEntriesSnapshot().size());
    }

    private static boolean hasApp(AppAdapter adapter, String pkg) {
        for (AppAdapter.Entry entry : adapter.allEntriesSnapshot()) if (entry.pkg.equals(pkg)) return true;
        return false;
    }

    /** The prayer popup's layout, texts and DPAD path, compared with a recording of how they were. */
    @Test public void prayerPopupLooksAndStepsAsRecorded() throws Exception {
        StringBuilder trace = new StringBuilder();
        for (int capacity : new int[] {4, 6}) {
            trace.append("capacity ").append(capacity).append('\n');
            choose(DockPreferences.Orientation.VERTICAL, capacity);
            focusHeader("");
            home.findViewById(R.id.prayerHeader).performClick();
            frames(40);
            android.view.ViewGroup panel = field("openMenu");
            assertNotNull("the popup must open", panel);
            java.util.List<View> views = new java.util.ArrayList<>();
            describe(panel, 0, trace, views);
            trace.append("keys ");
            for (int key : new int[] {KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP}) {
                press(key, 5);
                trace.append(views.indexOf(home.getCurrentFocus())).append(Azan.isMasterEnabled(home) ? "+" : "-")
                        .append(Azan.getSoundChoice(home).substring(0, 2)).append(' ');
            }
            press(KeyEvent.KEYCODE_BACK, 40);
            View focus = home.getCurrentFocus();
            trace.append("\nclosed ").append(this.<Object>field("openMenu") == null).append(' ').append(focus == null
                    || focus.getId() == View.NO_ID ? "none" : home.getResources().getResourceEntryName(focus.getId())).append('\n');
        }
        assertMatchesRecording("/prayer-popup-trace.txt", trace.toString());
    }

    @Test public void prayerPopupShowsTheHeightOfTheChosenTownOnly() throws Exception {
        for (String code : new String[] {"ID_PGA", "ID_JKT"}) {
            Location.choose(home, Location.byCode(code));
            focusHeader("");
            home.findViewById(R.id.prayerHeader).performClick();
            frames(40);
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            this.<View>field("openMenu").findViewsWithText(found, "mdpl", View.FIND_VIEWS_WITH_TEXT);
            boolean shown = !found.isEmpty() && found.get(0).isShown();
            assertEquals(code, code.equals("ID_PGA"), shown);
            if (shown) assertEquals("800 mdpl", ((android.widget.TextView) found.get(0)).getText().toString());
            press(KeyEvent.KEYCODE_BACK, 40);
        }
    }

    @Test public void settingsButtonOpensItsPopupAtEveryCapacity() throws Exception {
        StringBuilder closed = new StringBuilder();
        for (DockPreferences.Orientation mode : DockPreferences.Orientation.values()) {
            for (int capacity : new int[] {4, 5, 6}) {
                choose(mode, capacity);
                focusHeader("");
                // Real fonts make the header a few dp taller than the simulated ones do.
                home.findViewById(R.id.homeHeaderRow).setTranslationY(8 * home.getResources().getDisplayMetrics().density);
                View button = home.findViewById(R.id.btnSettings);
                button.requestFocus();
                button.performClick();
                frames(20);
                android.app.AlertDialog dialog = field("quickSettingsDialog");
                if (dialog == null || !dialog.isShowing()) {
                    closed.append(mode).append(' ').append(capacity).append("; ");
                    continue;
                }
                View panel = dialog.getWindow().getDecorView().findViewWithTag("quick_settings_root");
                int bottom = dialog.getWindow().getAttributes().y + panel.getLayoutParams().height;
                assertTrue(mode + " " + capacity + ": below the header", dialog.getWindow().getAttributes().y
                        >= inRoot(button).bottom);
                assertTrue(mode + " " + capacity + ": inside the screen", bottom <= home.findViewById(R.id.root).getHeight());
                dialog.dismiss();
                frames(20);
            }
        }
        assertEquals("Settings did not open at: ", "", closed.toString());
    }

    @Test public void prayerPopupWaitsForTheRemoteBeforeShowingACursor() throws Exception {
        choose(DockPreferences.Orientation.VERTICAL, 5);
        for (int key : new int[] {KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT}) {
            focusHeader("");
            int sounds = navSounds();
            home.findViewById(R.id.prayerHeader).performClick();
            frames(40);
            android.view.ViewGroup panel = field("openMenu");
            assertEquals("no control is picked yet", panel, home.getCurrentFocus());
            assertEquals("and nothing sounds", sounds, navSounds());
            press(KeyEvent.KEYCODE_DPAD_CENTER, 5);
            assertEquals("OK has nothing to act on yet", panel, home.getCurrentFocus());
            press(key, 5);
            View azan = home.getCurrentFocus();
            // The first stop is the first prayer of today's timetable: each capsule is that prayer's azan switch.
            assertTrue("first stop is a prayer's azan switch", azan != null
                    && String.valueOf(azan.getContentDescription()).contains(", azan "));
            // Up from the top row stays there: above it are times to read, not controls.
            press(KeyEvent.KEYCODE_DPAD_UP, 5);
            assertEquals(azan, home.getCurrentFocus());
            press(KeyEvent.KEYCODE_DPAD_DOWN, 5);
            press(KeyEvent.KEYCODE_DPAD_DOWN, 5);
            assertTrue(home.getCurrentFocus() != azan && home.getCurrentFocus().isClickable());
            press(KeyEvent.KEYCODE_BACK, 40);
            assertEquals("Back returns to where it was opened", home.findViewById(R.id.btnHome), home.getCurrentFocus());
        }
    }

    /** One line per view. Clock times and which prayer comes next depend on the hour, so they are masked. */
    private static void describe(View view, int depth, StringBuilder out, java.util.List<View> views) {
        out.append(" ".repeat(depth)).append(views.size()).append(' ').append(view.getClass().getSimpleName()).append(' ')
                .append(view.getLeft()).append(',').append(view.getTop()).append(' ')
                .append(view.getWidth()).append('x').append(view.getHeight());
        if (view.isFocusable()) out.append(" focusable");
        if (view.getContentDescription() != null) out.append(" \"").append(view.getContentDescription()).append('"');
        if (view instanceof android.widget.TextView) {
            android.widget.TextView text = (android.widget.TextView) view;
            out.append(' ').append(text.getTextSize()).append(" '").append(text.getText().toString()
                    .replaceAll("[0-9]", "#").replaceAll("Subuh|Terbit|Syuruq|Syuruk|Dzuhur|Zuhur|Ashar|Asar|Maghrib|Isya", "<prayer>"))
                    .append('\'');
        }
        out.append('\n');
        views.add(view);
        if (!(view instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) describe(group.getChildAt(i), depth + 1, out, views);
    }

    private void assertMatchesRecording(String resource, String actual) throws Exception {
        String recorded;
        try (java.io.InputStream in = getClass().getResourceAsStream(resource)) {
            recorded = in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        String wanted = recorded.replaceAll("\\s*\n", "\n").trim();
        String got = allowForTheMomentOfSampling(wanted, actual.replaceAll("\\s*\n", "\n").trim());
        // A changed screen prints its new recording whole, to replace the file with once it is checked.
        if (!wanted.equals(got)) System.out.println("RECORDING-BEGIN " + resource + "\n" + actual + "\nRECORDING-END");
        assertEquals(wanted, got);
    }

    /**
     * A step sampled while Home is still scrolling may land a frame earlier or later than it did in the
     * recording. Where focus is, where Home comes to rest and the app order must match exactly.
     */
    private static String allowForTheMomentOfSampling(String recorded, String actual) {
        String[] want = recorded.split(" "), got = actual.split(" ");
        if (want.length != got.length) return actual;
        for (int i = 1; i + 1 < want.length; i++) {
            String[] w = want[i].split("\\+"), g = got[i].split("\\+");
            if (want[i].equals(got[i]) || w.length != 2 || g.length != 2 || !w[0].equals(g[0])
                    || !w[1].matches("\\d+") || !g[1].matches("\\d+")) continue;
            boolean moving = !want[i - 1].endsWith("+" + w[1]) && !want[i + 1].endsWith("+" + w[1]);
            if (moving && Math.abs(Integer.parseInt(w[1]) - Integer.parseInt(g[1])) <= 24) got[i] = want[i];
        }
        return String.join(" ", got);
    }

    private void step(StringBuilder trace) throws Exception {
        RecyclerView dock = field("dockRecycler"), grid = field("grid");
        int inDock = focusedIn(dock), inGrid = focusedIn(grid);
        View focus = home.getCurrentFocus(), scroll = field("classicHomeScroll");
        trace.append(inDock >= 0 ? "d" + inDock : inGrid >= 0 ? "g" + inGrid : focus == null ? "none"
                : focus.getId() == View.NO_ID ? "?" : home.getResources().getResourceEntryName(focus.getId()));
        if (scroll != null && scroll.getScrollY() != 0) trace.append('+').append(scroll.getScrollY());
        trace.append(' ');
    }

    private static int navSounds() throws Exception {
        Field pool = SoundEffects.class.getDeclaredField("pool");
        pool.setAccessible(true);
        return Shadows.shadowOf((android.media.SoundPool) pool.get(null)).getResourcePlaybacks(R.raw.ps5_navigation).size();
    }

    private java.util.Map<String, Float> drawnPositions(RecyclerView list, DockAdapter adapter) {
        java.util.Map<String, Float> result = new java.util.HashMap<>();
        for (int i = 0; i < list.getChildCount(); i++) {
            View item = list.getChildAt(i), card = item.findViewById(R.id.card);
            String key = adapter.keyAt(list.getChildAdapterPosition(item));
            if (key != null) result.put(key, item.getLeft() + item.getTranslationX() + card.getLeft() + card.getTranslationX());
        }
        return result;
    }

    private void assertLayoutIsAtRest(String at) throws Exception {
        View host = field("gridWrap");
        int[] passes = {0};
        View.OnLayoutChangeListener counter = (v, l, t, r, b, ol, ot, or, ob) -> passes[0]++;
        host.addOnLayoutChangeListener(counter);
        frames(30);
        host.removeOnLayoutChangeListener(counter);
        assertTrue(at + "Home kept laying itself out: " + passes[0] + " passes in 30 frames", passes[0] <= 2);
    }

    /** Where the focus is, where the cursor is drawn and how far the page is scrolled. */
    private String cursorAt() throws Exception {
        View focus = home.getCurrentFocus();
        float[] shape = new float[5];
        boolean seen = this.<Glider>field("glider").copyVisualBounds(shape);
        View scroll = field("classicHomeScroll");
        RecyclerView dock = field("dockRecycler"), grid = field("grid");
        String on = focus == null ? "nothing" : focus.getId() != R.id.card
                ? focus.getId() == View.NO_ID ? focus.getClass().getSimpleName() : home.getResources().getResourceEntryName(focus.getId())
                : (focusedIn(dock) >= 0 ? "d" + focusedIn(dock) : "g" + focusedIn(grid)) + " y" + Math.round(centerY(focus));
        return on + ", drawn " + (seen ? "y" + Math.round((shape[1] + shape[3]) / 2f) : "nowhere") + ", scroll " + scroll.getScrollY()
                + " blend " + field("classicGliderBlendActive") + " glass " + field("glassShown") + " headerHidden "
                + field("classicGridChromeHidden") + " dockTop " + dock.getTop() + " gridTop " + grid.getTop() + "+" + grid.getScrollY();
    }

    private void assertGliderOnFocusedCard(String at) throws Exception {
        float[] shape = new float[5];
        assertTrue(at, this.<Glider>field("glider").copyVisualBounds(shape));
        View card = focusedCard();
        assertNotNull(at, card);
        assertEquals(at + " cursor x [zoom " + AppAdapter.iconZoom + " pref " + home.isIconAnimationsEnabled()
                + " scale " + card.getScaleX() + " glider w " + (shape[2] - shape[0]) + " card w " + card.getWidth() + "]",
                centerX(card), (shape[0] + shape[2]) / 2f, 3f);
        assertEquals(at + " cursor y", centerY(card), (shape[1] + shape[3]) / 2f, 3f);
    }

    private void choose(DockPreferences.Orientation orientation, int capacity) throws Exception {
        assertTrue(DockPreferences.save(home, orientation, capacity));
        Method apply = MainActivity.class.getDeclaredMethod("applyDockPreferenceChange");
        apply.setAccessible(true);
        apply.invoke(home);
        frames(60);
    }

    private void startMove(String key, boolean inDock) throws Exception {
        Method start = MainActivity.class.getDeclaredMethod("startMove", String.class, boolean.class);
        start.setAccessible(true);
        start.invoke(home, key, inDock);
        frames(12);
    }

    /**
     * The simulated window keeps returning to touch mode, where TV controls give up their focus.
     * Letting every focusable view keep it there gives the focus rules of a remote.
     */
    private void leaveTouchMode() {
        if (home != null) allowFocus(home.getWindow().getDecorView());
    }

    private static void allowFocus(View view) {
        if (view.isFocusable() && !view.isFocusableInTouchMode()) view.setFocusableInTouchMode(true);
        if (!(view instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) allowFocus(group.getChildAt(i));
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

    private float centerX(View card) {
        android.graphics.Rect r = inRoot(card);
        return r.exactCenterX();
    }

    private float centerY(View card) {
        return inRoot(card).exactCenterY();
    }

    private android.graphics.Rect inRoot(View card) {
        android.graphics.Rect r = new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight());
        ((android.view.ViewGroup) home.findViewById(R.id.root)).offsetDescendantRectToMyCoords(card, r);
        return r;
    }

    @SuppressWarnings("unchecked")
    private <V> V field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return (V) field.get(home);
    }
}
