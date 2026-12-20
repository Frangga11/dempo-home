package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Home remembers the last app used in the Dock. After Home is created again (the TV restarted, or Android
 * reclaimed it while another app was in front), DOWN from the header must land on that app with the glass
 * cursor on it, in the horizontal carousel at every Dock size.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class HomeDockReturnTest {
    private static final int APPS = 14;

    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @After public void close() {
        if (controller != null) controller.pause().stop().destroy();
        controller = null;
    }

    @Test public void returnsToTheRememberedDockAppWithTheCursorOnIt() throws Exception {
        List<String> problems = new ArrayList<>();
        for (int capacity : new int[] {4, 5, 6}) {
            for (int remembered : new int[] {1, 4, 9}) {
                String at = "HORIZONTAL/" + capacity + " remembered app " + remembered + ": ";
                launch(capacity, null);
                DockAdapter adapter = field("dockAdapter");
                String key = adapter.keyAt(remembered);
                assertNotNull(at + "the Dock holds that app", key);
                launch(capacity, key); // Home created again, with the app remembered

                RecyclerView dockList = field("dockRecycler");
                StringBuilder trace = new StringBuilder("scroll after launch " + dockList.computeHorizontalScrollOffset());
                View header = home.findViewById(R.id.btnHome);
                assertTrue(at + "header takes focus", header.requestFocus());
                frames(20);
                trace.append(", header ").append(dockList.computeHorizontalScrollOffset());
                leaveTouchMode();
                home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
                trace.append(", key down ").append(dockList.computeHorizontalScrollOffset());
                home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN));
                for (int f = 0; f < 12; f++) {
                    frames(1);
                    trace.append(" f").append(f).append('=').append(dockList.computeHorizontalScrollOffset());
                }
                frames(78);
                View first = dockList.getChildAt(0);
                trace.append("; item width ").append(first == null ? -1 : first.getWidth())
                        .append(" slot ").append(DockGeometry.horizontalDockSlotWidthPx(
                                DockGeometry.horizontalContentWidthPx(dockList.getWidth(), home.getResources().getDisplayMetrics().density),
                                capacity, home.getResources().getDisplayMetrics().density))
                        .append(" children ").append(dockList.getChildCount());
                View card = home.getCurrentFocus();
                int position = positionInDock(card);
                if (position != remembered) {
                    problems.add(at + "DOWN landed on dock[" + position + "]");
                    continue;
                }
                String off = cursorOff(card);
                if (off != null) problems.add(at + off + " | " + trace);
                // One step each way must keep the cursor on the app too.
                press(KeyEvent.KEYCODE_DPAD_RIGHT);
                off = cursorOff(home.getCurrentFocus());
                if (off != null) problems.add(at + "after RIGHT: " + off);
                press(KeyEvent.KEYCODE_DPAD_LEFT);
                off = cursorOff(home.getCurrentFocus());
                if (off != null) problems.add(at + "after LEFT: " + off);
            }
        }
        assertTrue("Returning to the remembered Dock app:\n  " + String.join("\n  ", problems), problems.isEmpty());
    }

    private void launch(int capacity, String rememberedKey) throws Exception {
        close();
        resetRememberedFocus();
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < APPS; i++) {
            ComponentName app = new ComponentName("com.example.app" + (char) ('a' + i), "com.example.Main");
            Shadows.shadowOf(context.getPackageManager()).addActivityIfNotPresent(app);
            IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
            filter.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            Shadows.shadowOf(context.getPackageManager()).addIntentFilterForActivity(app, filter);
        }
        DockPreferences.save(context, DockPreferences.Orientation.HORIZONTAL, capacity);
        if (rememberedKey != null) {
            context.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE).edit()
                    .putString("home_dock_focus_key", rememberedKey)
                    .putString("home_focus_region", "dock")
                    .commit();
        }
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        frames(90);
    }

    /** What a person's earlier session left behind is cleared, so each case starts from its own memory only. */
    private static void resetRememberedFocus() throws Exception {
        for (String name : new String[] {"lastFocusedKey", "lastFocusedTopPillKey", "lastDockFocusedKey"}) {
            Field f = MainActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, null);
        }
        RuntimeEnvironment.getApplication().getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    private int positionInDock(View card) throws Exception {
        if (card == null) return -2;
        RecyclerView dock = field("dockRecycler");
        for (Object p = card.getParent(); p instanceof View; p = ((View) p).getParent()) {
            if (p == dock) {
                RecyclerView.ViewHolder h = dock.findContainingViewHolder(card);
                return h == null ? -1 : h.getBindingAdapterPosition();
            }
        }
        return -3;
    }

    private String cursorOff(View card) throws Exception {
        if (card == null || card.getId() != R.id.card) return "focus is not on an app card";
        Glider glider = field("glider");
        float[] shape = new float[5];
        if (!glider.copyVisualBounds(shape)) return "the cursor has no position";
        Rect r = new Rect(0, 0, card.getWidth(), card.getHeight());
        ((ViewGroup) home.findViewById(R.id.root)).offsetDescendantRectToMyCoords(card, r);
        float dx = Math.abs(r.exactCenterX() - (shape[0] + shape[2]) / 2f);
        float dy = Math.abs(r.exactCenterY() - (shape[1] + shape[3]) / 2f);
        if (dx <= 4f && dy <= 4f) return null;
        RecyclerView dock = field("dockRecycler");
        View item = card;
        while (item.getParent() != dock && item.getParent() instanceof View) item = (View) item.getParent();
        Object animator = field("horizontalCarouselAnimator");
        return "cursor off the app by " + Math.round(dx) + "," + Math.round(dy) + " px (app x "
                + Math.round(r.exactCenterX()) + ", cursor x " + Math.round((shape[0] + shape[2]) / 2f)
                + "; item left " + item.getLeft() + " translationX " + item.getTranslationX()
                + "; dock scroll " + dock.computeHorizontalScrollOffset() + " width " + dock.getWidth()
                + " padding " + dock.getPaddingLeft() + "; carouselShift " + field("carouselShift")
                + "; sliding " + (animator != null) + "; manualFocus " + manual(dock) + ")";
    }

    private void press(int code) {
        leaveTouchMode();
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        frames(90);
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

    private static Object manual(RecyclerView dock) {
        try {
            Field f = dock.getClass().getDeclaredField("manualHorizontalFocus");
            f.setAccessible(true);
            return f.get(dock);
        } catch (Exception e) {
            return "?";
        }
    }

    @SuppressWarnings("unchecked")
    private <V> V field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return (V) field.get(home);
    }
}
