package com.gathin.tvhome;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ActionMode;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SearchEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.EditText;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Interface sounds, adopted from TV Home Universal: three packs (PlayStation 5, PS2 System, Nintendo Switch)
 * with thirteen kinds of sound each. Only the chosen pack is loaded.
 *
 * <p>Who plays what:
 * <ul>
 * <li>NAV: the cursor moves with an arrow key, in every window ({@link #attach}, {@link #keyDown}).</li>
 * <li>BUMP: an arrow key that moves nothing, at the end of a row, a list or a popup.</li>
 * <li>CONFIRM: OK on something that acts in place. ON / OFF: a switch. VOLUME: a value stepping.</li>
 * <li>OPEN / CLOSE: a popup appears or goes; SIDE_OPEN / SIDE_CLOSE: the big Settings panel.</li>
 * <li>TAB: another Settings tab. BACK: Back that steps out without closing a window. LAUNCH: an app opens.</li>
 * </ul>
 * One press is one sound: sounds asked for together are held until the message that asked for them is done, and only the
 * most telling one plays (OK that opens a popup is heard as the popup opening, Cancel as it closing).
 */
final class SoundEffects {
    private static final String PREFS_NAME = "sound_prefs";
    private static final String PREF_THEME = "sound_theme";
    private static final String PREF_VOLUME = "sound_volume";

    public static final String THEME_PS5 = "ps5";
    public static final String THEME_PS2 = "ps2";
    public static final String THEME_SWITCH = "switch";
    public static final String THEME_OFF = "off";

    static final String[] PACKS = {THEME_PS5, THEME_PS2, THEME_SWITCH};
    private static final String[] NAMES = {"PlayStation 5", "PS2 System", "Nintendo Switch"};

    static final int NAV = 0, CONFIRM = 1, BACK = 2, LAUNCH = 3, OPEN = 4, CLOSE = 5, SIDE_OPEN = 6,
            SIDE_CLOSE = 7, ON = 8, OFF = 9, TAB = 10, VOLUME = 11, BUMP = 12;
    /** Which of several sounds asked for together is heard. */
    private static final int[] RANK = {1, 3, 5, 9, 8, 6, 8, 6, 5, 5, 4, 2, 0};

    private static final int[][] RESOURCES = {
            {R.raw.ps5_navigation, R.raw.ps5_confirm, R.raw.ps5_back, R.raw.ps5_launch, R.raw.ps5_open, R.raw.ps5_close, R.raw.ps5_side_open, R.raw.ps5_side_close, R.raw.ps5_on, R.raw.ps5_off, R.raw.ps5_tab, R.raw.ps5_volume, R.raw.ps5_bump},
            {R.raw.ps2_navigation, R.raw.ps2_confirm, R.raw.ps2_back, R.raw.ps2_launch, R.raw.ps2_open, R.raw.ps2_close, R.raw.ps2_side_open, R.raw.ps2_side_close, R.raw.ps2_on, R.raw.ps2_off, R.raw.ps2_tab, R.raw.ps2_volume, R.raw.ps2_bump},
            {R.raw.switch_navigation, R.raw.switch_confirm, R.raw.switch_back, R.raw.switch_launch, R.raw.switch_open, R.raw.switch_close, R.raw.switch_side_open, R.raw.switch_side_close, R.raw.switch_on, R.raw.switch_off, R.raw.switch_tab, R.raw.switch_volume, R.raw.switch_bump}
    };

    /**
     * The guided setup's own set, whatever pack is chosen: small bells, two rising for the next step, two falling for
     * the one before (tools/guide-sounds). Loaded only while the setup is open.
     */
    private static final int[] GUIDE = {R.raw.guide_move, R.raw.guide_choose, R.raw.guide_back, R.raw.guide_next,
            R.raw.guide_choose, R.raw.guide_back, R.raw.guide_next, R.raw.guide_back, R.raw.guide_on, R.raw.guide_off,
            R.raw.guide_next, R.raw.guide_move, R.raw.guide_bump};
    private static SoundPool guidePool;
    private static final int[] guideSounds = new int[GUIDE.length];
    private static boolean guiding;
    private static int guideOpening;
    /** When the setup's mark appears, and the latest its bells may still follow it. */
    private static final long GUIDE_OPENING_MS = 350, GUIDE_OPENING_LATEST_MS = 1_500;
    /** Leaving the setup, its last bells ring out before its sounds are let go. */
    private static final long GUIDE_RINGS_MS = 3_000;
    private static final Runnable LET_GUIDE_GO = () -> {
        if (guidePool != null) guidePool.release();
        guidePool = null;
    };

    private static SoundPool pool;
    private static String activeTheme = THEME_PS5;
    private static String loaded = "";
    private static int volume = 70;
    private static final int[] sounds = new int[13];
    private static int stream;
    private static SoundPool streamOf;
    private static int lastKind = -1;
    private static long lastSound = -1000, lastAction = -1000;
    private static int pending = -1;
    private static long pendingAt;
    /** Every sound asked for, heard or not: an arrow key that asked for none bumped. */
    private static long requests;
    private static long lastArrow = -1000;
    /**
     * One press of a remote key, one sound: when it was pressed, and whether it has been heard. A cursor move
     * with no fresh press (focus put back by code, a window coming back) is silent.
     */
    private static long pressAt = -10000;
    private static boolean pressHeard;
    private static boolean forced;
    private static final long PRESS_MS = 700;
    private static final android.os.Handler MAIN = new android.os.Handler(Looper.getMainLooper());
    /** Every popup shown on Home, so the Home key can close them all at once. */
    private static final Set<Dialog> SHOWN = Collections.newSetFromMap(new WeakHashMap<>());

    /** Closes every popup still open, the last one quietly: the Home key's own press is the one sound. */
    static void closeAllPopups() {
        for (Dialog dialog : new java.util.ArrayList<>(SHOWN)) {
            if (dialog != null && dialog.isShowing()) {
                try { dialog.dismiss(); } catch (RuntimeException ignored) { }
            }
        }
        SHOWN.clear();
    }

    private static final Set<Window> ATTACHED = Collections.newSetFromMap(new WeakHashMap<>());

    private SoundEffects() { }

    static void init(Context context) {
        if (context == null) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        activeTheme = known(sp.getString(PREF_THEME, THEME_PS5));
        volume = Math.max(0, Math.min(100, sp.getInt(PREF_VOLUME, 70)));
        loadSounds(context.getApplicationContext());
    }

    static void loadSounds(Context context) {
        if (pool != null && activeTheme.equals(loaded)) return;
        release();
        if (THEME_OFF.equals(activeTheme) || context == null) return;
        loaded = activeTheme;
        try {
            pool = newPool();
            int[] resources = RESOURCES[index(activeTheme)];
            for (int i = 0; i < resources.length; i++) sounds[i] = pool.load(context, resources[i], 1);
        } catch (RuntimeException ignored) {
            release();
        }
    }

    /** The guided setup is in front ({@code on}) or not: its bells instead of the chosen pack. Off stays off. */
    static void guide(Context context, boolean on) {
        MAIN.removeCallbacks(LET_GUIDE_GO);
        guiding = on;
        if (!on) {
            MAIN.postDelayed(LET_GUIDE_GO, GUIDE_RINGS_MS);
            return;
        }
        if (guidePool != null || THEME_OFF.equals(activeTheme)) return;
        try {
            guidePool = newPool();
            for (int i = 0; i < GUIDE.length; i++) {
                int same = i;
                for (int j = 0; j < i; j++) if (GUIDE[j] == GUIDE[i]) { same = j; break; }
                guideSounds[i] = same < i ? guideSounds[same] : guidePool.load(context.getApplicationContext(), GUIDE[i], 1);
            }
        } catch (RuntimeException unavailable) {
            LET_GUIDE_GO.run();
        }
    }

    /**
     * The setup coming up: soft bells as the mark appears. It rings under the sounds of the keys, and is left out if
     * the sound is ready only after the opening is over or a key was already heard.
     */
    static void playGuideOpening(Context context) {
        SoundPool from = guidePool;
        if (from == null || THEME_OFF.equals(activeTheme) || volume == 0) return;
        long shown = SystemClock.uptimeMillis(), heard = lastSound;
        from.setOnLoadCompleteListener((loadedPool, sample, status) -> {
            if (sample != guideOpening || status != 0) return;
            long late = SystemClock.uptimeMillis() - shown;
            if (late > GUIDE_OPENING_LATEST_MS) return;
            MAIN.postDelayed(() -> {
                if (!guiding || guidePool != from || lastSound != heard) return;
                from.play(guideOpening, volume / 100f, volume / 100f, 1, 0, 1f);
            }, Math.max(0, GUIDE_OPENING_MS - late));
        });
        guideOpening = from.load(context.getApplicationContext(), R.raw.guide_opening, 1);
    }

    private static SoundPool newPool() {
        return new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
    }

    static void setTheme(Context context, String theme) {
        if (context == null) return;
        activeTheme = known(theme);
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(PREF_THEME, activeTheme).apply();
        loadSounds(context.getApplicationContext());
    }

    static String getActiveTheme(Context context) {
        if (context != null) {
            activeTheme = known(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(PREF_THEME, THEME_PS5));
        }
        return activeTheme;
    }

    /** 0 to 100. */
    static int volume(Context context) {
        if (context != null) {
            volume = Math.max(0, Math.min(100, context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getInt(PREF_VOLUME, 70)));
        }
        return volume;
    }

    static void setVolume(Context context, int value) {
        volume = Math.max(0, Math.min(100, value));
        if (context != null) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putInt(PREF_VOLUME, volume).apply();
        }
    }

    static String getThemeDisplayName(String theme) {
        if (THEME_OFF.equalsIgnoreCase(theme)) return "Off";
        return NAMES[index(known(theme))];
    }

    static String getThemeDisplayName(String theme, Context context) {
        if (THEME_OFF.equalsIgnoreCase(theme) && context != null) {
            return LocaleContext.wrap(context).getString(R.string.sound_theme_off_display);
        }
        return getThemeDisplayName(theme);
    }

    static void playNav() { play(NAV); }

    static void playSelect() { play(CONFIRM); }

    static void playBack() { play(BACK); }

    static void playLaunch() { play(LAUNCH); }

    static void playOpen() { play(OPEN); }

    static void playClose() { play(CLOSE); }

    static void playSideOpen() { play(SIDE_OPEN); }

    static void playSideClose() { play(SIDE_CLOSE); }

    static void playToggle(boolean on) { play(on ? ON : OFF); }

    static void playTab() { play(TAB); }

    static void playVolume() { play(VOLUME); }

    static void playBump() { play(BUMP); }

    /** The new pack's own sound, heard even though the press that chose it was already heard. */
    static void playPreview(Context context, String theme) {
        if (THEME_OFF.equalsIgnoreCase(theme)) return;
        forced = true;
        play(CONFIRM);
    }

    /** Asks for a sound; it plays once the current message is handled, unless a more telling one was asked for too. */
    static void play(int kind) {
        if (kind < 0 || kind >= sounds.length) return;
        requests++;
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        long now = SystemClock.uptimeMillis();
        // A wait that never ended (its message was dropped with the window) must not silence every later sound.
        if (pending >= 0 && (now < pendingAt || now - pendingAt > 500)) pending = -1;
        if (pending < 0) {
            pendingAt = now;
            pending = kind;
            // Right after the message that asked: a key press and the focus moves it causes ask together.
            MAIN.post(() -> {
                int chosen = pending;
                pending = -1;
                sound(chosen);
            });
        } else if (RANK[kind] >= RANK[pending]) {
            pending = kind;
        }
    }

    /**
     * A move right after an action stays quiet, and the same sound twice within 70 ms is heard once, so a held
     * key or two listeners on one move never stack.
     */
    private static void sound(int kind) {
        boolean force = forced;
        forced = false;
        SoundPool from = guiding && guidePool != null ? guidePool : pool;
        if (kind < 0 || THEME_OFF.equals(activeTheme) || volume == 0 || from == null) return;
        long now = SystemClock.uptimeMillis();
        if (now < lastSound || now < lastAction) lastSound = lastAction = -1000;  // the clock started again
        if (now < pressAt) pressAt = -10000;
        boolean fresh = now - pressAt < PRESS_MS;
        if (!force) {
            if ((kind == NAV || kind == BUMP) && !fresh) return;  // moved by code, not by a key: silent
            if (fresh && pressHeard) return;                      // this press has had its one sound
        }
        if (fresh) pressHeard = true;
        if ((kind == NAV || kind == BUMP) && (now - lastSound < 70 || now - lastAction < 120)) return;
        if (kind == lastKind && now - lastSound < 70) return;
        lastSound = now;
        lastKind = kind;
        if (kind != NAV && kind != VOLUME && kind != BUMP) lastAction = now;
        float gain = volume / 100f * (kind == NAV || kind == BUMP ? 0.8f : 1f);
        try {
            if (stream != 0 && streamOf == from) from.stop(stream);
            stream = from.play((from == pool ? sounds : guideSounds)[kind], gain, gain, 1, 0, 1f);
            streamOf = from;
        } catch (RuntimeException ignored) { }
    }

    // ---- Every window: moves, bumps, opening and closing -------------------------------------------------

    /**
     * Called for each key a window receives, before it is handled. An arrow key notes the time, so the focus
     * move it causes is heard; if it moves nothing and asks for no sound, it is heard as a bump.
     */
    static void keyDown(KeyEvent event, View root) {
        if (event == null || root == null || event.getAction() != KeyEvent.ACTION_DOWN) return;
        // Every press, held repeats included, may be heard once.
        pressAt = SystemClock.uptimeMillis();
        pressHeard = false;
        int code = event.getKeyCode();
        if (code < KeyEvent.KEYCODE_DPAD_UP || code > KeyEvent.KEYCODE_DPAD_RIGHT) return;
        lastArrow = SystemClock.uptimeMillis();
        if (event.getRepeatCount() > 0) return;  // a held key at an edge bumps once, not on every repeat
        View before = root.findFocus();
        long asked = requests;
        root.postDelayed(() -> {
            if (!root.isAttachedToWindow() || !root.hasWindowFocus()) return;
            View now = root.findFocus();
            if (now == before && requests == asked && !(now instanceof EditText)) play(BUMP);
        }, 140);
    }

    /** The home screen and other full-screen windows: arrow moves are heard. */
    static void follow(View root) {
        if (root == null) return;
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((before, now) -> {
            if (before != null && now != null && SystemClock.uptimeMillis() - lastArrow < 400) play(NAV);
        });
    }

    /** A full-screen window of its own (weather, location, the call to prayer): its presses and moves are heard. */
    static void watch(android.app.Activity activity) {
        Window window = activity == null ? null : activity.getWindow();
        if (window == null || !ATTACHED.add(window)) return;
        init(activity);
        View decor = window.getDecorView();
        Window.Callback inner = window.getCallback();
        if (inner != null) window.setCallback(new Keys(inner, decor));
        follow(decor);
    }

    /**
     * A popup's sounds, set once when it is shown: its opening now, its closing when it goes, every cursor move
     * and bump inside it. {@code side} is the big Settings panel.
     */
    static void attach(Dialog dialog, boolean side) {
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null || !ATTACHED.add(window)) return;
        SHOWN.add(dialog);
        View decor = window.getDecorView();
        Window.Callback inner = window.getCallback();
        if (inner != null) window.setCallback(new Keys(inner, decor));
        follow(decor);
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }

            @Override public void onViewDetachedFromWindow(View v) {
                play(side ? SIDE_CLOSE : CLOSE);
            }
        });
        play(side ? SIDE_OPEN : OPEN);
    }

    /** Passes everything on; only notes the arrow keys. */
    private static final class Keys implements Window.Callback {
        private final Window.Callback inner;
        private final View root;

        Keys(Window.Callback inner, View root) {
            this.inner = inner;
            this.root = root;
        }

        @Override public boolean dispatchKeyEvent(KeyEvent event) {
            keyDown(event, root);
            return inner.dispatchKeyEvent(event);
        }

        @Override public boolean dispatchKeyShortcutEvent(KeyEvent event) { return inner.dispatchKeyShortcutEvent(event); }
        @Override public boolean dispatchTouchEvent(MotionEvent event) { return inner.dispatchTouchEvent(event); }
        @Override public boolean dispatchTrackballEvent(MotionEvent event) { return inner.dispatchTrackballEvent(event); }
        @Override public boolean dispatchGenericMotionEvent(MotionEvent event) { return inner.dispatchGenericMotionEvent(event); }
        @Override public boolean dispatchPopulateAccessibilityEvent(AccessibilityEvent event) {
            return inner.dispatchPopulateAccessibilityEvent(event);
        }
        @Override public View onCreatePanelView(int featureId) { return inner.onCreatePanelView(featureId); }
        @Override public boolean onCreatePanelMenu(int featureId, Menu menu) { return inner.onCreatePanelMenu(featureId, menu); }
        @Override public boolean onPreparePanel(int featureId, View view, Menu menu) {
            return inner.onPreparePanel(featureId, view, menu);
        }
        @Override public boolean onMenuOpened(int featureId, Menu menu) { return inner.onMenuOpened(featureId, menu); }
        @Override public boolean onMenuItemSelected(int featureId, MenuItem item) { return inner.onMenuItemSelected(featureId, item); }
        @Override public void onWindowAttributesChanged(WindowManager.LayoutParams attrs) { inner.onWindowAttributesChanged(attrs); }
        @Override public void onContentChanged() { inner.onContentChanged(); }
        @Override public void onWindowFocusChanged(boolean hasFocus) { inner.onWindowFocusChanged(hasFocus); }
        @Override public void onAttachedToWindow() { inner.onAttachedToWindow(); }
        @Override public void onDetachedFromWindow() { inner.onDetachedFromWindow(); }
        @Override public void onPanelClosed(int featureId, Menu menu) { inner.onPanelClosed(featureId, menu); }
        @Override public boolean onSearchRequested() { return inner.onSearchRequested(); }
        @Override public boolean onSearchRequested(SearchEvent searchEvent) { return inner.onSearchRequested(searchEvent); }
        @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback callback) {
            return inner.onWindowStartingActionMode(callback);
        }
        @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback callback, int type) {
            return inner.onWindowStartingActionMode(callback, type);
        }
        @Override public void onActionModeStarted(ActionMode mode) { inner.onActionModeStarted(mode); }
        @Override public void onActionModeFinished(ActionMode mode) { inner.onActionModeFinished(mode); }
        @Override public void onPointerCaptureChanged(boolean hasCapture) { inner.onPointerCaptureChanged(hasCapture); }
    }

    static void release() {
        if (pool != null) pool.release();
        pool = null;
        loaded = "";
        stream = 0;
        java.util.Arrays.fill(sounds, 0);
    }

    private static int index(String theme) {
        for (int i = 0; i < PACKS.length; i++) if (PACKS[i].equals(theme)) return i;
        return 0;
    }

    private static String known(String theme) {
        if (THEME_OFF.equalsIgnoreCase(theme)) return THEME_OFF;
        for (String pack : PACKS) if (pack.equalsIgnoreCase(theme)) return pack;
        return THEME_PS5;  // a pack that is no longer offered falls back to the first
    }
}
