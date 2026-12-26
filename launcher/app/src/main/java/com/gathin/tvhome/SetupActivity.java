package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.TimeZone;

/**
 * The guided setup a new TV sees once. It says what Dempo Home is, then takes one thing per screen: language,
 * internet, location, prayer, turning Dempo Home on (its optional parts can be skipped), and the remote; the last screen says where the TV stands and opens Home. Every
 * choice uses what Settings already has (the Location screen, the azan and Ramadan switches, the Home request and
 * the TV's own debugging service), so nothing here is a second way to do the same thing. Shown only after a fresh
 * install; a TV that updates from an earlier version never sees it. Settings › General opens it again.
 */
public class SetupActivity extends Activity {
    static final String PREFS = "first_setup";
    static final String KEY_DONE = "done";
    static final String KEY_STEP = "step";
    static final String KEY_HOME_TEST = "home_test_at";
    static final String KEY_HOME_PASSED = "home_passed";
    /** From Settings: starts at the introduction, without the ways in a new TV has, and leaving changes nothing about whether it was done. */
    static final String EXTRA_FROM_SETTINGS = "from_settings";
    /** Back after the Home test: open on the Home step, wherever the setup was opened from. */
    static final String EXTRA_AT_HOME_STEP = "at_home_step";
    /** The person chose to restore a backup: Home opens the QR backup page. */
    static final int RESULT_RESTORE = RESULT_FIRST_USER + 1;
    /** How long after "press Home now" a Home press counts as the test. */
    static final long HOME_TEST_WINDOW_MS = 90_000;
    private static final int REQUEST_LOCATION = 1;

    /** INTRO, WELCOME and SUMMARY fill the screen; the ones between are the numbered steps. */
    enum Step { INTRO, WELCOME, LANGUAGE, NETWORK, LOCATION, PRAYER, READY, REMOTE, SUMMARY }

    /** The numbered steps: LANGUAGE to REMOTE. */
    static final int STEPS = Step.REMOTE.ordinal() - Step.LANGUAGE.ordinal() + 1;

    private static boolean wide(Step s) {
        return s == Step.INTRO || s == Step.WELCOME || s == Step.SUMMARY;
    }

    static volatile boolean showing;

    /** The panel's rows: small enough to read as a list, large enough for the remote's cursor. */
    private static final int ROW_DP = 48;

    private Step step = Step.INTRO;
    private float density;
    private Typeface font;
    private TextView stepLabel, title, subtitle;
    private LinearLayout list, footer;
    private ScrollView scroll;
    private boolean fromSettings;
    /** A command is running through the TV's debugging service; its row says so. */
    private boolean working;

    // ---- When it shows ----------------------------------------------------------------------------------

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Whether Home should open the setup now: a fresh install that has not finished or skipped it. */
    static boolean due(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean(KEY_DONE, false)) return false;
        if (!p.contains(KEY_STEP) && !freshInstall(c)) {
            // Updated from a version without the setup: this TV is already set up.
            p.edit().putBoolean(KEY_DONE, true).apply();
            return false;
        }
        return true;
    }

    static boolean freshInstall(Context c) {
        try {
            PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return info.firstInstallTime > 0 && info.firstInstallTime == info.lastUpdateTime;
        } catch (Exception e) {
            return false;
        }
    }

    static void markDone(Context c) {
        prefs(c).edit().putBoolean(KEY_DONE, true).remove(KEY_STEP).remove(KEY_HOME_TEST).apply();
    }

    /** Set when the Home test took the setup off screen: Home brings it straight back, on the same step. */
    static final String KEY_REOPEN = "reopen_at_home";
    /** The setup on screen, if any: a Home press caught by the Home button service ticks its row in place. */
    private static java.lang.ref.WeakReference<SetupActivity> front;

    /** Home was pressed and reached Dempo Home: if the setup asked for it, the test passed. */
    static void homePressed(Context c) {
        if (!homeTestArmed(c)) return;
        prefs(c).edit().putBoolean(KEY_HOME_PASSED, true).remove(KEY_HOME_TEST).putBoolean(KEY_REOPEN, true).commit();
    }

    static boolean homeTestArmed(Context c) {
        long asked = prefs(c).getLong(KEY_HOME_TEST, 0);
        return asked > 0 && SystemClock.elapsedRealtime() - asked < HOME_TEST_WINDOW_MS;
    }

    /**
     * The Home button service caught a Home press while the setup is on screen and waiting for it: the test
     * passed, and the setup stays where it is. Returns whether the press was the test's.
     */
    static boolean catchHomeTest(Context c) {
        SetupActivity shown = front == null ? null : front.get();
        if (shown == null || shown.isFinishing() || !homeTestArmed(c)) return false;
        prefs(c).edit().putBoolean(KEY_HOME_PASSED, true).remove(KEY_HOME_TEST).commit();
        shown.runOnUiThread(() -> {
            if (shown.isFinishing() || shown.isDestroyed()) return;
            SoundEffects.playToggle(true);
            TvFeedback.show(shown, R.string.setup_test_done, Toast.LENGTH_SHORT);
            shown.render();
        });
        return true;
    }

    /**
     * Whether the setup, on screen, keeps this key from doing anything: every key but the ones it is used with
     * (arrows, OK, Back) and those of the TV itself (volume, power). So nobody leaves it half done by accident.
     */
    static boolean keepsRemoteFrom(android.view.KeyEvent event) {
        SetupActivity shown = front == null ? null : front.get();
        if (shown == null || shown.isFinishing()) return false;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_TV_POWER:
            case KeyEvent.KEYCODE_STB_POWER:
            case KeyEvent.KEYCODE_AVR_POWER:
            case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_SOFT_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP:
                return false;
            default:
                return true;
        }
    }

    /** Whether Home should bring the setup back now, after the Home test took it off screen. */
    static boolean reopenAfterHomeTest(Context c) {
        if (!prefs(c).getBoolean(KEY_REOPEN, false)) return false;
        prefs(c).edit().remove(KEY_REOPEN).apply();
        return true;
    }

    // ---- What the TV says about itself ------------------------------------------------------------------

    static boolean isHome(Context c) {
        ResolveInfo home = DeviceSettingsStatus.getResolvedHome(c);
        return home != null && home.activityInfo != null && c.getPackageName().equals(home.activityInfo.packageName);
    }

    static boolean homeKeyOn(Context c) {
        return DeviceSettingsStatus.isAccessibilityServiceEnabled(c, HomeKeyService.class);
    }

    static boolean notificationsOn(Context c) {
        return DeviceSettingsStatus.isNotificationListenerEnabled(c, MediaNotificationListener.class);
    }

    static boolean developerOptionsOn(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
    }

    static boolean debuggingOn(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
    }

    /** Google TV keeps its menus in other places than Android TV; the guidance names the right ones. */
    static boolean googleTv(Context c) {
        return c.getPackageManager().hasSystemFeature("com.google.android.feature.GOOGLE_EXPERIENCE")
                && isInstalled(c, "com.google.android.apps.tv.launcherx");
    }

    private static boolean isInstalled(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean online() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    // ---- Screen -----------------------------------------------------------------------------------------

    /** The built-in photo behind the setup: Gunung Dempo at dawn, the same one Home ships with. */
    static final String BACKDROP = "kabut-pagi-dempo.jpg";
    /** Text on the bright focus of a button. */
    private static final int INK = 0xFF14202A;
    private static final int TEXT_SOFT = 0xB8FFFFFF;
    private static final int TEXT_DIM = 0x80FFFFFF;

    private FrameLayout root, welcomeView, stepView;
    private ImageView backdrop;
    private View blackout;
    private LinearLayout progress, choices, action, hint, welcomeHint, stepHint;
    private TextView welcomeTitle, welcomeSubtitle, welcomeNote, comingNext;
    private FrameLayout mark, stepIcon;
    private ImageView welcomeLogo;
    private View welcomeGlow;
    private LinearLayout titleBlock;
    private boolean motion;
    /** +1 forward, -1 back, 0 first show: which way the next step slides in. */
    private int direction;
    private Thread decoder;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        showing = true;
        density = getResources().getDisplayMetrics().density;
        font = getResources().getFont(R.font.inter);
        // Off when the TV's animations are off (Developer options) or the theme asks for calmer motion.
        motion = ValueAnimator.areAnimatorsEnabled() && !Config.isReducedMotion(this);
        fromSettings = getIntent().getBooleanExtra(EXTRA_FROM_SETTINGS, false);
        String saved = fromSettings && state == null ? null : prefs(this).getString(KEY_STEP, null);
        if (saved != null) {
            try {
                step = Step.valueOf(saved);
            } catch (IllegalArgumentException ignored) {
                step = Step.INTRO;
            }
        }
        if (getIntent().getBooleanExtra(EXTRA_AT_HOME_STEP, false)) step = Step.READY;

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0E141A);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backdrop, match());
        View veil = new View(this);
        veil.setBackground(new LayerDrawable(new android.graphics.drawable.Drawable[]{
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{0xE60D131A, 0xC20D131A, 0xA60D131A}),
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x330D131A, 0x000D131A, 0xCC0D131A})}));
        root.addView(veil, match());

        buildWelcome();
        buildSteps();

        blackout = new View(this);
        blackout.setBackgroundColor(0xFF000000);
        blackout.setVisibility(View.GONE);
        root.addView(blackout, match());

        setContentView(root);
        SoundEffects.watch(this);
        loadBackdrop();
        boolean intro = motion && state == null && step == Step.INTRO;
        render();
        if (intro) playIntro();
        openingSound = state == null && step == Step.INTRO;
    }

    /** The photo, decoded off the main thread at the size a TV screen needs, as RGB_565 (no alpha to keep). */
    private void loadBackdrop() {
        final int wide = getResources().getDisplayMetrics().widthPixels;
        decoder = new Thread(() -> {
            android.graphics.Bitmap bitmap = null;
            try (java.io.InputStream in = getAssets().open(BACKDROP)) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
                o.inSampleSize = wide > 0 && wide <= 960 ? 2 : 1;
                bitmap = android.graphics.BitmapFactory.decodeStream(in, null, o);
            } catch (java.io.IOException | OutOfMemoryError ignored) {
                // The dark shell alone still reads well.
            }
            final android.graphics.Bitmap photo = bitmap;
            if (photo != null) runOnUiThread(() -> {
                if (isDestroyed()) return;
                backdrop.setImageBitmap(photo);
                if (motion && blackout.getVisibility() != View.VISIBLE) {
                    backdrop.setAlpha(0f);
                    backdrop.animate().alpha(1f).setDuration(500).start();
                }
            });
        }, "setup-backdrop");
        decoder.start();
    }

    /** Whether the photo is on screen; for the tests. */
    boolean backdropReady() {
        return backdrop.getDrawable() != null;
    }

    private void buildWelcome() {
        welcomeView = new FrameLayout(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);

        mark = new FrameLayout(this);
        mark.setClipChildren(false);
        welcomeGlow = new View(this);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(dp(84));
        // Warm gold, the colour of the logo's ring.
        glow.setColors(new int[]{0x66E3B865, 0x1FE3B865, 0x00E3B865});
        welcomeGlow.setBackground(glow);
        mark.addView(welcomeGlow, new FrameLayout.LayoutParams(dp(176), dp(176), Gravity.CENTER));
        welcomeLogo = new ImageView(this);
        welcomeLogo.setImageResource(R.drawable.logo_dempo);
        mark.addView(welcomeLogo, new FrameLayout.LayoutParams(dp(92), dp(92), Gravity.CENTER));
        column.addView(mark, new LinearLayout.LayoutParams(dp(176), dp(150)));

        welcomeTitle = text("", 34, TvUiTokens.TEXT_PRIMARY, 650);
        welcomeTitle.setGravity(Gravity.CENTER);
        column.addView(welcomeTitle);
        welcomeSubtitle = text("", 16, TEXT_SOFT, 400);
        welcomeSubtitle.setGravity(Gravity.CENTER);
        welcomeSubtitle.setLineSpacing(0, 1.2f);
        welcomeSubtitle.setPadding(0, dp(10), 0, 0);
        column.addView(welcomeSubtitle, new LinearLayout.LayoutParams(dp(700), ViewGroup.LayoutParams.WRAP_CONTENT));

        choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        // Cards rise from below their place: nothing on the way clips them.
        choices.setClipChildren(false);
        choices.setClipToPadding(false);
        column.setClipChildren(false);
        welcomeView.setClipChildren(false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(24);
        column.addView(choices, clp);
        // The one button of the introduction and of the last screen.
        action = new LinearLayout(this);
        action.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(20);
        column.addView(action, alp);
        welcomeNote = text("", 13, TEXT_SOFT, 400);
        welcomeNote.setGravity(Gravity.CENTER);
        welcomeNote.setPadding(0, dp(12), 0, 0);
        column.addView(welcomeNote);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.bottomMargin = dp(20);
        welcomeView.addView(column, lp);
        welcomeHint = hintRow();
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = dp(32);
        welcomeView.addView(welcomeHint, hlp);
        root.addView(welcomeView, match());
    }

    private void buildSteps() {
        stepView = new FrameLayout(this);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_dempo);
        brand.addView(logo, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView name = text(getString(R.string.app_name), 14, 0xE6FFFFFF, 600);
        name.setPadding(dp(10), 0, 0, 0);
        brand.addView(name);
        left.addView(brand);

        // Where in the setup this is: said in words, and as a bar with one piece per step.
        stepLabel = text("", 12, 0xFF7FD0E6, 650);
        stepLabel.setLetterSpacing(0.12f);
        stepLabel.setPadding(0, dp(28), 0, dp(9));
        left.addView(stepLabel);
        progress = new LinearLayout(this);
        progress.setOrientation(LinearLayout.HORIZONTAL);
        left.addView(progress, new LinearLayout.LayoutParams(dp(252), dp(5)));

        titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        stepIcon = new FrameLayout(this);
        LinearLayout.LayoutParams silp = new LinearLayout.LayoutParams(dp(56), dp(56));
        silp.topMargin = dp(34);
        titleBlock.addView(stepIcon, silp);
        title = text("", 30, TvUiTokens.TEXT_PRIMARY, 650);
        title.setPadding(0, dp(16), 0, 0);
        title.setLineSpacing(0, 1.05f);
        titleBlock.addView(title);
        subtitle = text("", 14, TEXT_SOFT, 400);
        subtitle.setPadding(0, dp(10), 0, 0);
        subtitle.setLineSpacing(0, 1.2f);
        titleBlock.addView(subtitle);
        left.addView(titleBlock);

        // What comes next and the keys sit at the foot of the column.
        left.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        comingNext = text("", 13, TEXT_SOFT, 500);
        left.addView(comingNext);
        stepHint = hintRow();
        LinearLayout.LayoutParams shl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        shl.topMargin = dp(16);
        left.addView(stepHint, shl);
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.MATCH_PARENT);
        leftLp.leftMargin = dp(56);
        leftLp.topMargin = dp(40);
        leftLp.bottomMargin = dp(38);
        stepView.addView(left, leftLp);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_glass_dialog);
        panel.setPadding(dp(18), dp(18), dp(18), dp(16));
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(22));
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(2), dp(2), dp(2), dp(2));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        View line = new View(this);
        line.setBackgroundColor(0x24FFFFFF);
        LinearLayout.LayoutParams line_lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        line_lp.topMargin = dp(10);
        panel.addView(line, line_lp);
        footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(2), dp(14), dp(2), dp(2));
        panel.addView(footer);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(dp(520), ViewGroup.LayoutParams.MATCH_PARENT);
        panelLp.gravity = Gravity.END;
        panelLp.rightMargin = dp(44);
        panelLp.topMargin = dp(36);
        panelLp.bottomMargin = dp(36);
        stepView.addView(panel, panelLp);
        root.addView(stepView, match());
    }

    /** How long the opening runs, in ms. */
    static final int INTRO_MS = 2600;
    /** How long a step takes to slide in, in ms. */
    static final int SLIDE_MS = 360;
    private static final DecelerateInterpolator EASE = new DecelerateInterpolator(1.8f);
    private static final DecelerateInterpolator SOFT = new DecelerateInterpolator(1.6f);
    private static final OvershootInterpolator SETTLE = new OvershootInterpolator(1.3f);
    private ValueAnimator running;
    private float slideFrom;

    /**
     * The first look at a new TV: the mountain comes out of the dark, the mark settles, then the words and the
     * choices rise in. One animator drives it all through {@link #introAt}, which places everything for a moment.
     */
    private void playIntro() {
        introAt(0);
        play(INTRO_MS, this::introAt);
    }

    /** Everything of the opening as it stands {@code ms} after it began. */
    void introAt(long ms) {
        float dark = part(ms, 0, 1100, SOFT);
        blackout.setAlpha(1f - dark);
        blackout.setVisibility(dark >= 1f ? View.GONE : View.VISIBLE);
        float zoom = 1.08f - 0.08f * part(ms, 0, INTRO_MS, SOFT);
        backdrop.setScaleX(zoom);
        backdrop.setScaleY(zoom);
        float glow = part(ms, 300, 1000, SOFT);
        welcomeGlow.setAlpha(glow);
        welcomeGlow.setScaleX(0.5f + 0.5f * glow);
        welcomeGlow.setScaleY(0.5f + 0.5f * glow);
        float mark = part(ms, 350, 750, SETTLE);
        welcomeLogo.setAlpha(Math.min(1f, part(ms, 350, 400, SOFT)));
        welcomeLogo.setScaleX(0.6f + 0.4f * mark);
        welcomeLogo.setScaleY(0.6f + 0.4f * mark);
        rise(welcomeTitle, ms, 750);
        rise(welcomeSubtitle, ms, 880);
        for (int i = 0; i < choices.getChildCount(); i++) rise(choices.getChildAt(i), ms, 1020 + i * 90);
        rise(action, ms, 1400);
        rise(welcomeHint, ms, 1500);
    }

    private void rise(View v, long ms, long delay) {
        float p = part(ms, delay, 560, EASE);
        v.setAlpha(p);
        v.setTranslationY(dp(18) * (1f - p));
    }

    /** Eased progress of a part that starts at {@code delay} and lasts {@code length}, from 0 to 1. */
    private static float part(long ms, long delay, long length, android.view.animation.Interpolator ease) {
        float t = Math.max(0f, Math.min(1f, (ms - delay) / (float) length));
        return ease.getInterpolation(t);
    }

    /** A step comes in from the side it was reached from; the panel's rows follow a beat later. */
    private void slideIn() {
        if (!motion || direction == 0) return;
        slideFrom = dp(22) * direction;
        slideAt(0);
        play(SLIDE_MS, this::slideAt);
    }

    /** The step's words and rows as they stand {@code ms} into sliding in. */
    void slideAt(long ms) {
        float words = part(ms, 0, 280, SOFT), rows = part(ms, 60, 300, SOFT);
        titleBlock.setAlpha(words);
        titleBlock.setTranslationX(slideFrom * (1f - words));
        list.setAlpha(rows);
        list.setTranslationX(slideFrom * (1f - rows));
        if (fadeSteps) stepView.setAlpha(part(ms, 0, 320, SOFT));
    }

    /** Leaving the welcome: the whole step screen fades in as it slides. */
    private boolean fadeSteps;

    interface At {
        void at(long ms);
    }

    /** Runs {@code at} from 0 to {@code length} ms, ending exactly at the end even if frames are skipped. */
    private void play(int length, At at) {
        if (running != null) running.end();
        ValueAnimator v = ValueAnimator.ofInt(0, length);
        v.setDuration(length);
        v.setInterpolator(new android.view.animation.LinearInterpolator());
        v.addUpdateListener(x -> at.at((Integer) x.getAnimatedValue()));
        v.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                at.at(length);
                if (running == animation) running = null;
            }
        });
        running = v;
        v.start();
    }

    private LinearLayout hintRow() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        return h;
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @Override
    protected void onPause() {
        super.onPause();
        SoundEffects.fadeWelcome();
        if (front != null && front.get() == this) front = null;
        watchNetwork(false);
        // Android destroys a finished screen only when Home is idle, which on a busy TV is seconds later: Home
        // must not wait for that to know the setup has gone.
        if (isFinishing()) showing = false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        front = new java.lang.ref.WeakReference<>(this);
        if (openingSound) SoundEffects.playWelcome(this);
        openingSound = false;
        watchNetwork(true);
        // Back from Android's pages or the Location screen: show what changed, the cursor where it was.
        if (step == Step.NETWORK || step == Step.LOCATION || step == Step.READY
                || step == Step.SUMMARY) render();
    }

    @Override
    protected void onDestroy() {
        showing = false;
        if (running != null) running.cancel();
        backdrop.setImageDrawable(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (step == Step.INTRO) {
            if (fromSettings) {
                SoundEffects.playClose();
                finish();
            }
            return; // A new TV keeps its setup on screen; Skip is on the next one.
        }
        go(-1);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (step == Step.REMOTE && tryKeys(e)) return true;
        // Right on a row goes straight to Next, so a long list need not be walked to the end.
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT
                && footer.getChildCount() > 0) {
            View f = getWindow().getDecorView().findFocus();
            if (f != null && f.getParent() == list) {
                primary().requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_LOCATION) render();
    }

    private void go(int by) {
        int next = Math.max(0, Math.min(Step.values().length - 1, step.ordinal() + by));
        // Reopened from Settings there is nothing to restore or skip: the introduction leads to the language.
        if (fromSettings && Step.values()[next] == Step.WELCOME) next += Integer.signum(by);
        direction = Integer.signum(by);
        step = Step.values()[next];
        // As any popup of the launcher opens and closes.
        if (by > 0) SoundEffects.playOpen();
        else SoundEffects.playClose();
        prefs(this).edit().putString(KEY_STEP, step.name()).apply();
        render();
        direction = 0;
    }

    private void finishSetup() {
        // Into Home as out of the Settings panel; skipping the setup is just a press.
        if (step == Step.SUMMARY) SoundEffects.playSideClose();
        else SoundEffects.playSelect();
        markDone(this);
        setResult(RESULT_OK);
        finish();
    }

    // ---- Steps ------------------------------------------------------------------------------------------

    private void render() {
        // A redraw of the same step keeps the cursor on the row it was on.
        View had = getWindow().getDecorView().findFocus();
        String keep = had == null ? null : (String) had.getTag(R.id.setup_key);
        boolean sameStep = step == shown;
        shown = step;
        if (!sameStep && running != null) running.end();

        list.removeAllViews();
        footer.removeAllViews();
        choices.removeAllViews();
        action.removeAllViews();
        if (!sameStep) scroll.scrollTo(0, 0);
        boolean welcome = wide(step);
        welcomeView.setVisibility(welcome ? View.VISIBLE : View.GONE);
        stepView.setVisibility(welcome ? View.GONE : View.VISIBLE);
        fadeSteps = !welcome && !sameStep && previousWasWelcome && shownBefore;
        stepView.setAlpha(1f);
        welcomeView.animate().cancel();
        welcomeView.setAlpha(1f);
        if (welcome && motion && direction != 0) {
            // A full screen reached by the remote comes in quickly, without the dark opening.
            welcomeView.setAlpha(0f);
            welcomeView.animate().alpha(1f).setDuration(280).start();
        }
        previousWasWelcome = welcome;
        shownBefore = true;
        if (!welcome) buildProgress(step.ordinal() - Step.LANGUAGE.ordinal() + 1);
        buildHint(welcome);

        switch (step) {
            case INTRO: intro(); break;
            case WELCOME: welcome(); break;
            case LANGUAGE: language(); break;
            case NETWORK: network(); break;
            case LOCATION: location(); break;
            case PRAYER: prayer(); break;
            case READY: ready(); break;
            case REMOTE: remote(); break;
            default: summary(); break;
        }
        if (!welcome) {
            button(getString(R.string.setup_back), false, () -> go(-1));
            View gap = new View(this);
            footer.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
            if (step == Step.READY && !allOn()) {
                skipButton();
                button(getString(R.string.setup_next), true, this::nextFromReady);
            } else {
                button(getString(R.string.setup_next), true, () -> go(1));
            }
            wireFocus();
            if (!sameStep) slideIn();
        }
        View back = keep == null || !sameStep ? null : findKey(keep);
        if (back != null) back.post(back::requestFocus);
        else focusFirst();
    }

    private Step shown;
    private boolean previousWasWelcome, shownBefore, openingSound;

    private View findKey(String key) {
        ViewGroup[] places = {list, footer, choices, action};
        for (ViewGroup g : places) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (key.equals(c.getTag(R.id.setup_key)) && c.isFocusable()) return c;
            }
        }
        return null;
    }

    private static final int[] NAMES = {R.string.setup_rail_language, R.string.setup_rail_network,
            R.string.setup_rail_location, R.string.setup_rail_prayer, R.string.setup_rail_home,
            R.string.setup_rail_remote};
    private static final int[] ICONS = {R.drawable.ic_language, R.drawable.ic_wifi, R.drawable.ic_location,
            R.drawable.ic_mosque, R.drawable.ic_header_home, R.drawable.ic_remote};

    /** Step {@code at} of the numbered ones, from 1: its piece of the bar lit, the ones before it filled. */
    private void buildProgress(int at) {
        stepLabel.setText(getString(R.string.setup_step_of, at, STEPS));
        progress.removeAllViews();
        for (int i = 1; i <= STEPS; i++) {
            View piece = new View(this);
            piece.setBackground(rounded(i < at ? 0xFF3E93AC : i == at ? TvUiTokens.TEXT_PRIMARY : 0x33FFFFFF, dp(3), 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 1) lp.setMarginStart(dp(5));
            progress.addView(piece, lp);
        }
        stepIcon.removeAllViews();
        stepIcon.addView(iconTile(ICONS[at - 1], 0x404CA9C4, dp(56)), new FrameLayout.LayoutParams(dp(56), dp(56)));
        comingNext.setText(at < STEPS ? getString(R.string.setup_coming_next, getString(NAMES[at]))
                : getString(R.string.setup_coming_last));
    }

    /** The remote's keys as small caps along the bottom; Back only where it does something. */
    private void buildHint(boolean welcome) {
        welcomeHint.removeAllViews();
        stepHint.removeAllViews();
        hint = welcome ? welcomeHint : stepHint;
        keycap("OK", getString(R.string.setup_hint_ok));
        keycap("◀▶▲▼", getString(R.string.setup_hint_move));
        if (step != Step.INTRO || fromSettings) keycap(getString(R.string.setup_hint_back_key), getString(R.string.setup_hint_back));
    }

    private void keycap(String key, String what) {
        TextView cap = text(key, 11, 0xE6FFFFFF, 650);
        cap.setPadding(dp(8), dp(3), dp(8), dp(3));
        cap.setBackground(rounded(0x1FFFFFFF, dp(6), dp(1), 0x40FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (hint.getChildCount() > 0) lp.setMarginStart(dp(14));
        hint.addView(cap, lp);
        TextView w = text(what, 12, TEXT_DIM, 450);
        w.setPadding(dp(6), 0, 0, 0);
        hint.addView(w);
    }

    /** Up and down stay inside the panel, the last row leads down to Next, and nothing steps off the edges. */
    private void wireFocus() {
        View last = null, first = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (!c.isFocusable()) continue;
            if (first == null) first = c;
            last = c;
            c.setNextFocusLeftId(c.getId());
        }
        View next = primary(), back = footer.getChildAt(0);
        if (first != null) first.setNextFocusUpId(first.getId());
        if (last != null) {
            last.setNextFocusDownId(next.getId());
            next.setNextFocusUpId(last.getId());
            back.setNextFocusUpId(last.getId());
        } else {
            next.setNextFocusUpId(next.getId());
            back.setNextFocusUpId(back.getId());
        }
        back.setNextFocusLeftId(back.getId());
        back.setNextFocusDownId(back.getId());
        next.setNextFocusRightId(next.getId());
        next.setNextFocusDownId(next.getId());
        View skip = footer.getChildCount() > 3 ? footer.getChildAt(2) : null;
        back.setNextFocusRightId((skip != null ? skip : next).getId());
        next.setNextFocusLeftId((skip != null ? skip : back).getId());
        if (skip != null) {
            skip.setNextFocusLeftId(back.getId());
            skip.setNextFocusRightId(next.getId());
            skip.setNextFocusUpId(last != null ? last.getId() : skip.getId());
            skip.setNextFocusDownId(skip.getId());
        }
        // A note below the last row is read too: reaching that row shows the end of the list, the first its top.
        final View top = first, end = last;
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (!c.isFocusable()) continue;
            c.setOnFocusChangeListener((v, has) -> {
                if (!has) return;
                if (v == end) scroll.post(() -> scroll.smoothScrollTo(0, list.getHeight()));
                else if (v == top) scroll.post(() -> scroll.smoothScrollTo(0, 0));
            });
        }
    }

    /** Next, always the last one. */
    private View primary() {
        return footer.getChildAt(footer.getChildCount() - 1);
    }

    /** The full screens' mark, words and room; {@code compact} leaves more of it to the tiles. */
    private void wideTop(int heading, CharSequence words, boolean compact) {
        mark.getLayoutParams().height = dp(compact ? 118 : 150);
        mark.requestLayout();
        welcomeTitle.setText(heading);
        welcomeSubtitle.setText(words);
        action.setVisibility(compact ? View.VISIBLE : View.GONE);
        welcomeNote.setVisibility(View.GONE);
    }

    /** What Dempo Home gives, in four tiles, and one way on. */
    private void intro() {
        wideTop(R.string.setup_intro_title, getString(R.string.setup_intro_summary), true);
        tile(R.drawable.ic_sparkle, getString(R.string.setup_intro_clean), getString(R.string.setup_intro_clean_text), End.NONE);
        tile(R.drawable.ic_appearance, getString(R.string.setup_intro_yours), getString(R.string.setup_intro_yours_text), End.NONE);
        tile(R.drawable.ic_mosque, getString(R.string.setup_intro_prayer), getString(R.string.setup_intro_prayer_text), End.NONE);
        tile(R.drawable.ic_people, getString(R.string.setup_intro_family), getString(R.string.setup_intro_family_text), End.NONE);
        bigButton(getString(R.string.setup_next), () -> go(1));
    }

    /** One fact on a full screen, to read, not to press; with a tick or a word when it reports how things stand. */
    private void tile(int icon, String name, String words, End end) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(14), dp(14));
        card.setMinimumHeight(dp(122));
        card.setBackground(rounded(0x1FFFFFFF, dp(TvUiTokens.ROW_RADIUS_DP), dp(1), 0x33DCE5ED));
        FrameLayout top = new FrameLayout(this);
        top.addView(iconTile(icon, 0x1AFFFFFF, dp(34)), new FrameLayout.LayoutParams(dp(34), dp(34)));
        View state = endView(end);
        if (state != null) top.addView(state, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL));
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        TextView t = text(name, 15, TvUiTokens.TEXT_PRIMARY, 650);
        t.setPadding(0, dp(10), 0, 0);
        card.addView(t);
        TextView s = text(words, 13, TEXT_SOFT, 400);
        s.setPadding(0, dp(4), 0, 0);
        s.setLineSpacing(0, 1.15f);
        card.addView(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(212), ViewGroup.LayoutParams.MATCH_PARENT);
        if (choices.getChildCount() > 0) lp.setMarginStart(dp(12));
        choices.addView(card, lp);
    }

    private void bigButton(String words, Runnable run) {
        TextView b = button(action, words, true, run);
        b.setTextSize(17);
        b.setMinWidth(dp(250));
        b.getLayoutParams().height = dp(50);
        b.setNextFocusUpId(b.getId());
        b.setNextFocusDownId(b.getId());
        b.setNextFocusLeftId(b.getId());
        b.setNextFocusRightId(b.getId());
    }

    private void welcome() {
        wideTop(R.string.setup_welcome_title, getString(R.string.setup_welcome_summary), false);
        View start = choiceCard(R.drawable.ic_sparkle, getString(R.string.setup_start),
                getString(R.string.setup_start_summary), true, () -> go(1));
        View restore = choiceCard(R.drawable.ic_upload, getString(R.string.setup_restore),
                getString(R.string.setup_restore_summary), false, () -> {
                    markDone(this);
                    setResult(RESULT_RESTORE);
                    finish();
                });
        View skip = choiceCard(R.drawable.ic_skip_next, getString(R.string.setup_skip),
                getString(R.string.setup_skip_summary), false, this::finishSetup);
        View[] row = {start, restore, skip};
        for (int i = 0; i < row.length; i++) {
            View c = row[i];
            c.setNextFocusLeftId(row[Math.max(0, i - 1)].getId());
            c.setNextFocusRightId(row[Math.min(row.length - 1, i + 1)].getId());
            c.setNextFocusUpId(c.getId());
            c.setNextFocusDownId(c.getId());
        }
    }

    /** One of the three ways in: a tall card with its icon, name and what it does. */
    private View choiceCard(int icon, String name, String summary, boolean lead, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(20));
        card.setMinimumHeight(dp(168));
        card.setBackground(lead ? card(0x2E4CA9C4, 0x804CA9C4) : card());
        card.setFocusable(true);
        card.setClickable(true);
        card.setId(View.generateViewId());
        card.setTag(R.id.setup_key, "welcome:" + name);
        card.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        card.addView(iconTile(icon, lead ? 0x404CA9C4 : 0x1AFFFFFF, dp(42)));
        TextView t = text(name, 17, TvUiTokens.TEXT_PRIMARY, 650);
        t.setPadding(0, dp(14), 0, 0);
        card.addView(t);
        TextView s = text(summary, 13, TEXT_SOFT, 400);
        s.setPadding(0, dp(5), 0, 0);
        s.setLineSpacing(0, 1.15f);
        card.addView(s);
        // As tall as the tallest of the three, so the row stays even whatever the words.
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.MATCH_PARENT);
        if (choices.getChildCount() > 0) lp.setMarginStart(dp(14));
        choices.addView(card, lp);
        return card;
    }

    private void language() {
        title.setText(R.string.setup_language_title);
        subtitle.setText(R.string.setup_language_summary);
        String now = AppLanguage.getLanguage(this);
        choice("Bahasa Indonesia", AppLanguage.LANG_ID.equals(now), () -> setLanguage(AppLanguage.LANG_ID));
        choice("English", AppLanguage.LANG_EN.equals(now), () -> setLanguage(AppLanguage.LANG_EN));
    }

    private void setLanguage(String lang) {
        if (lang.equals(AppLanguage.getLanguage(this))) {
            go(1);
            return;
        }
        AppLanguage.setLanguage(this, lang);
        WeeklyAyah.setEnglish(this, AppLanguage.LANG_EN.equals(lang));
        WeeklyAyah.clearCache(this);
        // The setup's own words follow at once; it opens again on the next step in the new language.
        step = Step.NETWORK;
        SoundEffects.playOpen();
        prefs(this).edit().putString(KEY_STEP, step.name()).apply();
        recreate();
    }

    // ---- Internet and Bluetooth ---------------------------------------------------------------------------

    /** How the TV is connected: by cable, by Wi-Fi (its name when Android tells it), and whether the internet answers. */
    private static final class Net {
        boolean cable, wifi, internet;
        String name = "";

        String key() {
            return cable + "|" + wifi + "|" + internet + "|" + name;
        }
    }

    private Net net() {
        Net n = new Net();
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            // All networks, not just the active one: with a VPN on, the active one is the VPN itself.
            for (android.net.Network network : cm != null ? cm.getAllNetworks() : new android.net.Network[0]) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                        || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                n.cable |= caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                n.wifi |= caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                n.internet |= caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            }
            if (n.wifi) {
                android.net.wifi.WifiManager wm = getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
                android.net.wifi.WifiInfo info = wm == null ? null : wm.getConnectionInfo();
                String name = info == null || info.getSSID() == null ? "" : info.getSSID().replace("\"", "").trim();
                if (!name.contains("unknown") && !name.equals("0x")) n.name = name;
            }
        } catch (RuntimeException unavailable) {
            // Shown as not connected; the button still opens the TV's own page.
        }
        return n;
    }

    private void network() {
        title.setText(R.string.setup_network_title);
        subtitle.setText(R.string.setup_network_summary);
        Net n = net();
        netShown = n.key();
        if (n.cable) {
            status(R.drawable.ic_ethernet, getString(R.string.setup_network_cable),
                    getString(n.internet ? R.string.setup_network_on : R.string.setup_network_no_internet), n.internet);
        }
        String wifi = n.wifi ? getString(n.internet ? R.string.setup_network_on : R.string.setup_network_no_internet)
                + (n.name.isEmpty() ? "" : "\n" + getString(R.string.setup_network_name, n.name))
                : getString(n.cable ? R.string.setup_network_wifi_spare : R.string.setup_network_wifi_steps);
        row(R.drawable.ic_wifi, getString(R.string.setup_network_wifi), wifi,
                n.wifi ? n.internet ? End.DONE : End.TODO : n.cable ? End.OPTIONAL : End.TODO,
                () -> open(tvPage(Settings.ACTION_WIFI_SETTINGS), new Intent(Settings.ACTION_WIFI_SETTINGS)));
        if (getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH)) {
            // Android TV's own "Remotes & accessories" page; its pairing screen where that page is missing.
            row(R.drawable.ic_bluetooth, getString(R.string.setup_bluetooth_title), getString(R.string.setup_bluetooth_steps),
                    End.OPTIONAL, () -> open(tvPage(Settings.ACTION_BLUETOOTH_SETTINGS), tvPage(PAIR_ACCESSORY)));
        }
        if (!n.cable && !n.wifi) {
            note(R.drawable.ic_info, getString(R.string.setup_network_later));
        }
    }

    private static final String PAIR_ACCESSORY = "com.google.android.intent.action.CONNECT_INPUT";

    /** The TV's real page for {@code action}, or null: some TVs only have a stand-in that says it cannot open. */
    private Intent tvPage(String action) {
        Intent page = SystemSettingsAccess.page(this, action);
        ComponentName at = page == null ? null : page.getComponent();
        return at == null || at.getPackageName().contains("frameworkpackagestubs") ? null : page;
    }

    private String netShown = "";
    private ConnectivityManager.NetworkCallback netWatch;

    /** While the setup is in front, the internet step follows the connection by itself. */
    private void watchNetwork(boolean on) {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return;
        try {
            if (on && netWatch == null) {
                ConnectivityManager.NetworkCallback watch = new ConnectivityManager.NetworkCallback() {
                    @Override public void onCapabilitiesChanged(android.net.Network network, NetworkCapabilities caps) {
                        changed();
                    }

                    @Override public void onLost(android.net.Network network) {
                        changed();
                    }

                    private void changed() {
                        runOnUiThread(() -> {
                            if (netWatch != null && step == Step.NETWORK && !isFinishing() && !net().key().equals(netShown)) render();
                        });
                    }
                };
                cm.registerDefaultNetworkCallback(watch);
                netWatch = watch;
            } else if (!on && netWatch != null) {
                ConnectivityManager.NetworkCallback watch = netWatch;
                netWatch = null;
                cm.unregisterNetworkCallback(watch);
            }
        } catch (RuntimeException unavailable) {
            // The step still refreshes when the setup comes back to the front.
        }
    }

    private void location() {
        title.setText(R.string.setup_location_title);
        subtitle.setText(R.string.setup_location_summary);
        Location.Zone z = Location.chosen(this);
        String place = placeName(z);
        row(R.drawable.ic_location, getString(R.string.setup_location_choose), place, End.OPEN, () ->
                startActivityForResult(new Intent(this, LocationActivity.class), REQUEST_LOCATION));
        KemenagPlaces.Point point = PrayerTimes.point(this);
        if (point != null) {
            note(R.drawable.ic_mosque, getString(R.string.setup_location_prayer, point.title()));
            long now = System.currentTimeMillis();
            int tvHours = TimeZone.getDefault().getOffset(now) / 3_600_000;
            if (tvHours != (int) point.zoneHours) {
                row(R.drawable.ic_wx_clock, TvUiTokens.WARNING, getString(R.string.setup_clock_title, zoneName(point.zoneHours)),
                        getString(R.string.setup_clock_summary, zoneName(tvHours)), End.OPEN,
                        () -> open(new Intent(Settings.ACTION_DATE_SETTINGS)));
            }
        }
        if (!online()) note(R.drawable.ic_wifi, getString(R.string.setup_offline));
    }

    /** The place as people say it: its name and the first area it is in, not the whole list of districts. */
    static String placeName(Location.Zone z) {
        if (z == null) return "—";
        String town = z.town == null ? "" : z.town.trim();
        String first = z.districts == null ? "" : z.districts.split(",")[0].trim();
        if (first.isEmpty() || first.equalsIgnoreCase(town)) return town.isEmpty() ? "—" : town;
        return town.isEmpty() ? first : town + ", " + first;
    }

    private static String zoneName(double hours) {
        if (hours == 7) return "WIB";
        if (hours == 8) return "WITA";
        if (hours == 9) return "WIT";
        return "UTC" + (hours >= 0 ? "+" : "") + (int) hours;
    }

    private void prayer() {
        title.setText(R.string.setup_prayer_title);
        subtitle.setText(R.string.setup_prayer_summary);
        toggle(R.drawable.ic_azan, getString(R.string.azan_master_title), getString(R.string.setup_azan_text),
                Azan.isMasterEnabled(this), on -> {
                    Azan.setMasterEnabled(this, on);
                    Location.Zone z = Location.chosen(this);
                    Azan.schedule(this, z == null ? "ID_PGA" : z.code);
                });
        toggle(R.drawable.ic_book, getString(R.string.daily_ayah_switch_title), getString(R.string.setup_ayah_text),
                WeeklyAyah.shown(this), on -> WeeklyAyah.setShown(this, on));
        toggle(R.drawable.wx_moon, getString(R.string.ramadan_switch_title), getString(R.string.setup_ramadan_text),
                RamadanMode.enabled(this), on -> RamadanMode.setEnabled(this, on));
    }

    /**
     * Turning Dempo Home on, with nothing of the TV's disabled: the launcher and the Home button, then what is
     * optional. With the TV's debugging on, one row does it all after one question on the TV, and the rows below only
     * say what is on. Without it, each is one short step on Android's own page. Last, pressing Home as the proof.
     */
    private void ready() {
        title.setText(R.string.setup_ready_title);
        subtitle.setText(R.string.setup_ready_summary);
        HomeChoice.setReplacesStock(this, true);
        boolean home = isHome(this), key = homeKeyOn(this);
        boolean music = notificationsOn(this), debug = debuggingOn(this);

        if (debug && !allOn()) {
            row(R.drawable.ic_check, getString(R.string.setup_all_title),
                    getString(working ? R.string.setup_working : R.string.setup_all_summary)
                            + (!working && ScreenTimes.offeredInSetup(this) ? "\n" + getString(R.string.setup_all_times,
                            ScreenTimes.STANDBY_MINUTES, ScreenTimes.SCREENSAVER_MINUTES, ScreenTimes.SLEEP_MINUTES) : ""),
                    End.NONE, this::autoSetup);
        } else if (!debug && (!home || !key)) {
            section(R.string.setup_quick_way);
            debuggingRow();
            section(R.string.setup_one_by_one);
        }

        part(R.drawable.ic_header_home, R.string.setup_check_home_title, R.string.setup_home_ask, home, End.TODO, false,
                () -> startActivity(HomeSettingsActivity.intent(this, true)));
        part(R.drawable.ic_remote, R.string.setup_check_key_title, R.string.setup_key_steps, key, End.TODO, debug,
                this::openHomeKeyPage);
        if (!debug && !key && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            row(R.drawable.ic_info, getString(R.string.setup_restricted_title), getString(R.string.setup_restricted_steps),
                    End.OPEN, () -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", getPackageName(), null))));
        }
        // Reminders over what is being watched need nothing here: the Home button service shows them.
        if (music) {
            status(R.drawable.ic_music, getString(R.string.setup_check_music_title), null, true);
        } else {
            row(R.drawable.ic_music, getString(R.string.setup_check_music_title), getString(R.string.setup_music_what), End.OPTIONAL,
                    () -> open(SystemSettingsAccess.page(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        }
        if (hasTvInputs(this)) {
            part(R.drawable.ic_hdmi, R.string.setup_check_input_title, R.string.setup_turn_on_step, inputKeyOn(this), End.OPTIONAL,
                    debug, () -> open(SystemSettingsAccess.page(this, Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        }

        // The proof, until it is given: pressing Home must land on Dempo Home. With the Home button on, the press
        // is caught here.
        if (!prefs(this).getBoolean(KEY_HOME_PASSED, false) && (home || key)) {
            row(R.drawable.ic_play, getString(R.string.setup_test_title), getString(R.string.setup_test_steps), End.OPEN, () -> {
                prefs(this).edit().putLong(KEY_HOME_TEST, SystemClock.elapsedRealtime()).apply();
                TvFeedback.show(this, R.string.setup_test_now, Toast.LENGTH_LONG);
            });
        }
    }

    /** On: its name and a tick. Off: how it is turned on, or only its name when the row at the top does it. */
    private void part(int icon, int name, int how, boolean on, End off, boolean byTheRowAbove, Runnable open) {
        if (on || byTheRowAbove) status(icon, getString(name), null, on ? End.DONE : off);
        else row(icon, getString(name), getString(how), off, open);
    }

    /** Debugging, the quick way: turned on in two short steps, after which one row does the rest. */
    private void debuggingRow() {
        if (!developerOptionsOn(this)) {
            row(R.drawable.ic_info, getString(R.string.setup_dev_title),
                    getString(googleTv(this) ? R.string.setup_dev_steps_google : R.string.setup_dev_steps),
                    End.OPEN, () -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)));
        } else {
            row(R.drawable.ic_settings, getString(R.string.setup_debug_title), getString(R.string.setup_debug_steps),
                    End.OPEN, () -> open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        }
    }

    /** Everything this TV has a use for is on, the optional parts too. */
    private boolean allOn() {
        return isHome(this) && homeKeyOn(this) && notificationsOn(this)
                && (!hasTvInputs(this) || inputKeyOn(this));
    }

    /** Skip: goes on and leaves what is off as it is. */
    private void skipButton() {
        TextView b = button(footer, getString(R.string.setup_skip_optional), false, () -> go(1));
        b.setCompoundDrawablesRelative(null, null, null, null);
        b.setPadding(dp(17), dp(8), dp(17), dp(8));
        b.setMinWidth(dp(88));
        b.setTag(R.id.setup_key, "footer:skip");
        ((LinearLayout.LayoutParams) b.getLayoutParams()).setMarginEnd(dp(10));
    }

    /** Next, once the Home button is set; before that it points at the row that sets it. */
    private void nextFromReady() {
        if (isHome(this) && homeKeyOn(this)) {
            go(1);
            return;
        }
        SoundEffects.playToggle(false);
        TvFeedback.show(this, R.string.setup_ready_first, Toast.LENGTH_LONG);
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i).isFocusable()) {
                list.getChildAt(i).requestFocus();
                return;
            }
        }
    }

    private void section(int words) {
        TextView t = text(getString(words), 12, 0xFF7FD0E6, 650);
        t.setPadding(dp(4), dp(list.getChildCount() == 0 ? 0 : 6), 0, dp(8));
        list.addView(t);
    }

    // ---- The remote ---------------------------------------------------------------------------------------

    private SetupRemoteView remotePicture;
    private final java.util.Map<SetupRemoteView.Key, View> remoteRows = new java.util.EnumMap<>(SetupRemoteView.Key.class);
    private boolean okHeld;
    private final Runnable keysOut = () -> light(null);

    /** The remote drawn beside what its keys do; pressing a key lights it, so they can be tried right here. */
    private void remote() {
        title.setText(R.string.setup_remote_title);
        subtitle.setText(R.string.setup_remote_summary);
        okHeld = false;
        LinearLayout both = new LinearLayout(this);
        both.setOrientation(LinearLayout.HORIZONTAL);
        both.setGravity(Gravity.CENTER_VERTICAL);
        remotePicture = new SetupRemoteView(this);
        both.addView(remotePicture, new LinearLayout.LayoutParams(dp(112), dp(330)));
        LinearLayout keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        klp.setMarginStart(dp(16));
        both.addView(keys, klp);
        remoteRows.clear();
        keyRow(keys, SetupRemoteView.Key.ARROWS, R.string.setup_remote_arrows, getString(R.string.setup_remote_arrows_text));
        keyRow(keys, SetupRemoteView.Key.OK, R.string.setup_remote_ok, getString(R.string.setup_remote_ok_text));
        keyRow(keys, SetupRemoteView.Key.HOLD, R.string.setup_remote_hold, getString(R.string.setup_remote_hold_text));
        keyRow(keys, SetupRemoteView.Key.BACK, R.string.setup_remote_back, getString(R.string.setup_remote_back_text));
        // Holding Home opens Settings only through the Home button service: said only where it is on.
        keyRow(keys, SetupRemoteView.Key.HOME, R.string.setup_remote_home, getString(homeKeyOn(this)
                ? R.string.setup_remote_home_text_hold : R.string.setup_remote_home_text));
        list.addView(both);
    }

    private void keyRow(LinearLayout into, SetupRemoteView.Key key, int name, String words) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(10), dp(6), dp(10), dp(6));
        r.setMinimumHeight(dp(52));
        r.setBackground(rounded(0x14FFFFFF, dp(12), dp(1), 0x1FFFFFFF));
        SetupRemoteView glyph = new SetupRemoteView(this, key);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(30), dp(30));
        glp.setMarginEnd(dp(12));
        r.addView(glyph, glp);
        LinearLayout both = new LinearLayout(this);
        both.setOrientation(LinearLayout.VERTICAL);
        both.addView(text(getString(name), 14, TvUiTokens.TEXT_PRIMARY, 650));
        TextView s = text(words, 12, TEXT_SOFT, 400);
        s.setPadding(0, dp(2), 0, 0);
        s.setLineSpacing(0, 1.08f);
        both.addView(s);
        r.addView(both, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (into.getChildCount() > 0) lp.topMargin = dp(6);
        into.addView(r, lp);
        remoteRows.put(key, r);
    }

    /** Lights a key on the picture and its row, for a moment; null puts them out. */
    private void light(SetupRemoteView.Key key) {
        root.removeCallbacks(keysOut);
        if (remotePicture != null) remotePicture.light(key);
        for (java.util.Map.Entry<SetupRemoteView.Key, View> r : remoteRows.entrySet()) {
            boolean lit = r.getKey() == key;
            r.getValue().setBackground(rounded(lit ? 0x404CA9C4 : 0x14FFFFFF, dp(12), dp(1), lit ? 0xFF7FD0E6 : 0x1FFFFFFF));
        }
        if (key != null) root.postDelayed(keysOut, 1200);
    }

    /** Shows which key was pressed; a held OK is only shown, and does not press the button under it. */
    private boolean tryKeys(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (down) {
                light(SetupRemoteView.Key.ARROWS);
                SoundEffects.playNav();
            }
            return false;
        }
        if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER
                && code != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
        if (down && e.getRepeatCount() == 0) {
            okHeld = false;
            light(SetupRemoteView.Key.OK);
            return false;
        }
        if (down) {
            if (!okHeld && e.getEventTime() - e.getDownTime() >= 400) {
                okHeld = true;
                light(SetupRemoteView.Key.HOLD);
                SoundEffects.playSelect();
            }
            return true;
        }
        if (!okHeld) return false;
        okHeld = false;
        View f = getWindow().getDecorView().findFocus();
        if (f != null) f.setPressed(false);
        return true;
    }

    static boolean inputKeyOn(Context c) {
        return DeviceSettingsStatus.isAccessibilityServiceEnabled(c, InputKeyService.class);
    }

    /** A TV with HDMI inputs, where the remote's Input button means something; sticks and boxes have none. */
    static boolean hasTvInputs(Context c) {
        try {
            android.media.tv.TvInputManager tim = c.getSystemService(android.media.tv.TvInputManager.class);
            if (tim == null) return false;
            for (android.media.tv.TvInputInfo info : tim.getTvInputList()) {
                if (info.getType() == android.media.tv.TvInputInfo.TYPE_HDMI) return true;
            }
        } catch (RuntimeException unavailable) {
            // No TV input service: a stick or a box.
        }
        return false;
    }

    /**
     * Everything at once through the TV's own debugging service, one part after the other: Home, the Home
     * button, the Input button (TVs with HDMI), showing over other apps, song titles, and last the times the row
     * itself names. Each service command is written when its turn comes, so it adds to the list the one before it left.
     */
    private void autoSetup() {
        if (working) return;
        working = true;
        TvFeedback.show(this, R.string.setup_allow_debugging, Toast.LENGTH_LONG);
        render();
        java.util.ArrayDeque<java.util.function.Supplier<String>> parts = new java.util.ArrayDeque<>();
        if (!homeKeyOn(this)) parts.add(() -> homeKeyOn(this) ? null
                : ServiceSwitch.command(this, ServiceSwitch.Kind.ACCESSIBILITY, HomeKeyService.class));
        if (hasTvInputs(this) && !inputKeyOn(this)) parts.add(() -> inputKeyOn(this) ? null
                : ServiceSwitch.command(this, ServiceSwitch.Kind.ACCESSIBILITY, InputKeyService.class));
        if (!CornerNotice.overApps(this)) parts.add(() -> CacheCleaner.overlayCommand(getPackageName()));
        if (!notificationsOn(this)) parts.add(() ->
                ServiceSwitch.command(this, ServiceSwitch.Kind.NOTIFICATION, MediaNotificationListener.class));
        CacheCleaner.HomeResult[] first = new CacheCleaner.HomeResult[1];
        CacheCleaner.HomeResult[] last = new CacheCleaner.HomeResult[1];
        boolean[] times = {ScreenTimes.offeredInSetup(this)};
        Runnable[] nextPart = new Runnable[1];
        nextPart[0] = () -> {
            if (isFinishing() || isDestroyed()) {
                working = false;
                return;
            }
            java.util.function.Supplier<String> part = parts.poll();
            if (part == null && times[0] && ScreenTimes.ready()
                    && (last[0] == null || last[0] == CacheCleaner.HomeResult.DONE)) {
                times[0] = false;
                ScreenTimes.apply(this, ScreenTimes.recommended(this), result -> nextPart[0].run());
                return;
            }
            if (part == null) {
                working = false;
                if (!isHome(this) && !homeKeyOn(this) && first[0] != null) {
                    TvFeedback.show(this, first[0] == CacheCleaner.HomeResult.NOT_ALLOWED
                            ? R.string.service_refused : R.string.service_unreachable, Toast.LENGTH_LONG);
                }
                render();
                return;
            }
            String command = part.get();
            if (command == null) nextPart[0].run();
            else CacheCleaner.run(this, command, result -> {
                last[0] = result;
                nextPart[0].run();
            });
        };
        if (isHome(this)) {
            nextPart[0].run();
        } else {
            CacheCleaner.setHome(this, new ComponentName(this, MainActivity.class), result -> {
                first[0] = last[0] = result;
                nextPart[0].run();
            });
        }
    }

    /** The Home button service's own page where Android has one, else the accessibility list. */
    private void openHomeKeyPage() {
        String component = new ComponentName(this, HomeKeyService.class).flattenToString();
        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component);
        open(details, SystemSettingsAccess.page(this, Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    /** The last screen: how the TV stands now, honestly, and one big way into Home. */
    private void summary() {
        boolean home = isHome(this) && homeKeyOn(this);
        wideTop(home ? R.string.setup_summary_title : R.string.setup_summary_almost_title,
                getString(home ? R.string.setup_summary_summary : R.string.setup_summary_almost), true);
        Net n = net();
        boolean linked = n.cable || n.wifi;
        tile(R.drawable.ic_wifi, getString(R.string.setup_rail_network), getString(n.internet ? R.string.setup_network_on
                : linked ? R.string.setup_network_no_internet : R.string.setup_network_off), n.internet ? End.DONE : End.TODO);
        Location.Zone z = Location.chosen(this);
        tile(R.drawable.ic_location, getString(R.string.setup_location_title), placeName(z), z == null ? End.TODO : End.DONE);
        boolean azan = Azan.isMasterEnabled(this);
        tile(R.drawable.ic_mosque, getString(R.string.azan_master_title), onOff(azan), azan ? End.DONE : End.NONE);
        tile(R.drawable.ic_header_home, getString(R.string.setup_check_key_title),
                getString(home ? R.string.setup_check_key_done : R.string.setup_later), home ? End.DONE : End.TODO);
        bigButton(getString(R.string.setup_done), this::finishSetup);
        welcomeNote.setText(R.string.setup_again);
        welcomeNote.setVisibility(View.VISIBLE);
    }

    private String onOff(boolean on) {
        return getString(on ? R.string.setup_on : R.string.setup_off);
    }

    private void open(Intent... intents) {
        for (Intent i : intents == null ? new Intent[0] : intents) {
            if (i == null) continue;
            try {
                if (i.resolveActivity(getPackageManager()) == null) continue;
                startActivity(i);
                return;
            } catch (RuntimeException ignored) {
                // The next page, if any.
            }
        }
        // No page of its own on this TV: the Settings home, with the path still on screen.
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        } catch (RuntimeException unavailable) {
            TvFeedback.show(this, R.string.android_settings_unavailable, Toast.LENGTH_LONG);
        }
    }

    // ---- Rows -------------------------------------------------------------------------------------------

    /** What a row shows at its end. */
    enum End { NONE, OPEN, DONE, TODO, OPTIONAL, RADIO_ON, RADIO_OFF }

    private void status(int icon, String name, String value, boolean done) {
        status(icon, name, value, done ? End.DONE : End.TODO);
    }

    private void status(int icon, String name, String value, End end) {
        LinearLayout r = rowView(icon, 0, name, value, end);
        r.setFocusable(true);
        r.setClickable(false);
        r.setTag(R.id.setup_key, name);
        list.addView(r, rowLp());
    }

    private void row(int icon, String name, String summary, End end, Runnable action) {
        row(icon, 0, name, summary, end, action);
    }

    private void row(int icon, int tint, String name, String summary, End end, Runnable action) {
        LinearLayout r = rowView(icon, tint, name, summary, end);
        r.setFocusable(true);
        r.setClickable(true);
        r.setTag(R.id.setup_key, name);
        r.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        list.addView(r, rowLp());
    }

    private void choice(String name, boolean chosen, Runnable action) {
        row(R.drawable.ic_language, name, null, chosen ? End.RADIO_ON : End.RADIO_OFF, action);
        if (chosen) list.getChildAt(list.getChildCount() - 1).setTag(Boolean.TRUE);
    }

    interface Flip {
        void to(boolean on);
    }

    private void toggle(int icon, String name, String summary, boolean on, Flip flip) {
        boolean[] state = {on};
        LinearLayout r = rowView(icon, 0, name, summary, End.NONE);
        Switch sw = new Switch(this, on);
        TextView word = text(onOff(on), 12, on ? TvUiTokens.TEXT_PRIMARY : TEXT_DIM, 600);
        word.setPadding(dp(10), 0, dp(10), 0);
        r.addView(word);
        r.addView(sw, new LinearLayout.LayoutParams(dp(40), dp(22)));
        r.setFocusable(true);
        r.setClickable(true);
        r.setTag(R.id.setup_key, name);
        r.setTag(R.id.setup_end, word);
        r.setContentDescription(name + ", " + onOff(on));
        r.setOnClickListener(v -> {
            state[0] = !state[0];
            SoundEffects.playToggle(state[0]);
            flip.to(state[0]);
            sw.set(state[0], motion);
            word.setText(onOff(state[0]));
            word.setTextColor(state[0] ? TvUiTokens.TEXT_PRIMARY : TEXT_DIM);
            r.setContentDescription(name + ", " + onOff(state[0]));
        });
        list.addView(r, rowLp());
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(7);
        return lp;
    }

    private LinearLayout rowView(int icon, int tint, String name, String summary, End end) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(10), dp(8), dp(12), dp(8));
        r.setMinimumHeight(dp(ROW_DP));
        r.setBackground(card());
        r.setId(View.generateViewId());
        if (icon != 0) {
            View tile = iconTile(icon, tint == 0 ? 0x1AFFFFFF : (tint & 0x00FFFFFF) | 0x33000000, dp(30));
            if (tint != 0) ((ImageView) ((ViewGroup) tile).getChildAt(0)).setImageTintList(ColorStateList.valueOf(tint));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(30), dp(30));
            ilp.setMarginEnd(dp(12));
            r.addView(tile, ilp);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(name, 14, TvUiTokens.TEXT_PRIMARY, 600));
        if (summary != null && !summary.isEmpty()) {
            TextView s = text(summary, 12, TEXT_SOFT, 400);
            s.setPadding(0, dp(2), 0, 0);
            s.setLineSpacing(0, 1.15f);
            words.addView(s);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View e = endView(end);
        if (e != null) {
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.setMarginStart(dp(12));
            r.addView(e, elp);
        }
        r.setTag(R.id.setup_end, e);
        return r;
    }

    private View endView(End end) {
        switch (end) {
            case DONE: {
                FrameLayout dot = new FrameLayout(this);
                dot.setBackground(rounded(TvUiTokens.SUCCESS, dp(12), 0, 0));
                ImageView tick = new ImageView(this);
                tick.setImageResource(R.drawable.ic_check);
                tick.setImageTintList(ColorStateList.valueOf(TvUiTokens.TEXT_PRIMARY));
                dot.addView(tick, new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER));
                dot.setLayoutParams(new LinearLayout.LayoutParams(dp(20), dp(20)));
                dot.setMinimumWidth(dp(20));
                dot.setMinimumHeight(dp(20));
                dot.setContentDescription(getString(R.string.setup_badge_done));
                return dot;
            }
            case TODO: return pill(getString(R.string.setup_badge_todo), TvUiTokens.WARNING, 0x2EF59E0B);
            case OPTIONAL: return pill(getString(R.string.setup_optional), TEXT_SOFT, 0x1AFFFFFF);
            case OPEN: {
                ImageView go = new ImageView(this);
                go.setImageResource(R.drawable.ic_chevron_right);
                go.setImageTintList(ColorStateList.valueOf(TEXT_SOFT));
                go.setMinimumWidth(dp(18));
                go.setMinimumHeight(dp(18));
                return go;
            }
            case RADIO_ON:
            case RADIO_OFF: {
                FrameLayout ring = new FrameLayout(this);
                boolean on = end == End.RADIO_ON;
                ring.setBackground(rounded(0, dp(11), dp(2), on ? TvUiTokens.TEXT_PRIMARY : 0x80FFFFFF));
                if (on) {
                    View in = new View(this);
                    in.setBackground(rounded(TvUiTokens.TEXT_PRIMARY, dp(5), 0, 0));
                    ring.addView(in, new FrameLayout.LayoutParams(dp(10), dp(10), Gravity.CENTER));
                }
                ring.setMinimumWidth(dp(22));
                ring.setMinimumHeight(dp(22));
                return ring;
            }
            default: return null;
        }
    }

    private TextView pill(String words, int color, int fill) {
        TextView p = text(words, 11, color, 650);
        p.setPadding(dp(9), dp(3), dp(9), dp(3));
        p.setBackground(rounded(fill, dp(11), 0, 0));
        return p;
    }

    /** An icon on a soft rounded tile, as in Settings. */
    private FrameLayout iconTile(int icon, int fill, int size) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(rounded(fill, size * 0.3f, 0, 0));
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setImageTintList(ColorStateList.valueOf(TvUiTokens.TEXT_PRIMARY));
        int glyph = Math.round(size * 0.52f);
        tile.addView(i, new FrameLayout.LayoutParams(glyph, glyph, Gravity.CENTER));
        tile.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return tile;
    }

    /** A short explanation in the panel, on a quiet tile so it reads as information, not as a choice. */
    private void note(int icon, String words) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(dp(12), dp(10), dp(14), dp(10));
        box.setBackground(rounded(0x12FFFFFF, dp(12), 0, 0));
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setImageTintList(ColorStateList.valueOf(0xFF7FD0E6));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(16), dp(16));
        ilp.topMargin = dp(2);
        ilp.setMarginEnd(dp(10));
        box.addView(i, ilp);
        TextView t = text(words, 12, 0xD9FFFFFF, 400);
        t.setLineSpacing(0, 1.18f);
        box.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = rowLp();
        lp.bottomMargin = dp(10);
        list.addView(box, lp);
    }

    private void button(String words, boolean lead, Runnable run) {
        button(footer, words, lead, run);
    }

    private TextView button(LinearLayout into, String words, boolean lead, Runnable action) {
        TextView b = text(words, 14, 0, 650);
        b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{INK, TvUiTokens.TEXT_PRIMARY}));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(lead ? 20 : 15), dp(8), dp(lead ? 17 : 19), dp(8));
        b.setMinWidth(dp(lead ? 128 : 102));
        b.setFocusable(true);
        b.setClickable(true);
        android.graphics.drawable.Drawable arrow = getDrawable(lead ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left);
        if (arrow != null) {
            arrow.setBounds(0, 0, dp(16), dp(16));
            if (lead) b.setCompoundDrawablesRelative(null, null, arrow, null);
            else b.setCompoundDrawablesRelative(arrow, null, null, null);
            b.setCompoundDrawablePadding(dp(6));
            b.setCompoundDrawableTintList(b.getTextColors());
        }
        StateListDrawable bg = new StateListDrawable();
        bg.setEnterFadeDuration(TvUiTokens.FOCUS_ANIMATION_MS);
        bg.setExitFadeDuration(TvUiTokens.FOCUS_ANIMATION_MS);
        bg.addState(new int[]{android.R.attr.state_focused},
                rounded(0xFFF4F8FB, dp(22), dp(2), TvUiTokens.SETTINGS_CURSOR));
        bg.addState(new int[]{}, lead ? rounded(0x334CA9C4, dp(22), dp(1.5f), 0xAA7FD0E6)
                : rounded(0x14FFFFFF, dp(22), dp(1), 0x40FFFFFF));
        b.setBackground(bg);
        b.setId(View.generateViewId());
        b.setTag(R.id.setup_key, "footer:" + lead);
        b.setOnClickListener(v -> action.run());
        into.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
        return b;
    }

    /** Puts the focus on the chosen row, else the first; package-private for the tests. */
    void focusFirst() {
        ViewGroup in = !wide(step) ? list : step == Step.WELCOME ? choices : action;
        View first = null, chosen = null;
        for (int i = 0; i < in.getChildCount(); i++) {
            View c = in.getChildAt(i);
            if (!c.isFocusable()) continue;
            if (first == null) first = c;
            if (chosen == null && Boolean.TRUE.equals(c.getTag())) chosen = c;
        }
        View target = chosen != null ? chosen : first != null ? first
                : footer.getChildCount() > 0 ? primary() : null;
        if (target != null) target.post(target::requestFocus);
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font);
        t.setFontVariationSettings("'wght' " + weight);
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable rounded(int fill, float radius, int stroke, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (stroke > 0) g.setStroke(stroke, strokeColor);
        return g;
    }

    private StateListDrawable card() {
        return card(0x1FFFFFFF, 0x33DCE5ED);
    }

    /** A row or card: quiet glass at rest, the Settings cursor when the remote is on it. */
    private StateListDrawable card(int fill, int edge) {
        StateListDrawable s = new StateListDrawable();
        s.setEnterFadeDuration(TvUiTokens.FOCUS_ANIMATION_MS);
        s.setExitFadeDuration(TvUiTokens.FOCUS_ANIMATION_MS);
        s.addState(new int[]{android.R.attr.state_focused},
                rounded(0x40DCE5ED, dp(TvUiTokens.ROW_RADIUS_DP), dp(2), TvUiTokens.SETTINGS_CURSOR));
        s.addState(new int[]{}, rounded(fill, dp(TvUiTokens.ROW_RADIUS_DP), dp(1), edge));
        return s;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    /** A small on/off switch drawn in place; the knob slides when the row is pressed. */
    private final class Switch extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float at;

        Switch(Context c, boolean on) {
            super(c);
            at = on ? 1f : 0f;
        }

        void set(boolean on, boolean animate) {
            float to = on ? 1f : 0f;
            if (!animate) {
                at = to;
                invalidate();
                return;
            }
            ValueAnimator a = ValueAnimator.ofFloat(at, to);
            a.setDuration(160);
            a.addUpdateListener(v -> {
                at = (float) v.getAnimatedValue();
                invalidate();
            });
            a.start();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            paint.setColor(blend(0x40FFFFFF, TvUiTokens.SUCCESS, at));
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);
            paint.setColor(TvUiTokens.TEXT_PRIMARY);
            float knob = r - dp(3);
            canvas.drawCircle(r + (w - 2 * r) * at, r, knob, paint);
        }

        private int blend(int a, int b, float t) {
            int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
            int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
            return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                    | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
        }
    }
}
