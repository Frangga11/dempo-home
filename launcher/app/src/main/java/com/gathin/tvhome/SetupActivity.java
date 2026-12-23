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
 * The guided setup a new TV sees once: language, location, prayer, and making Dempo Home the TV's Home. Every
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
    /** From Settings: starts at the language, and leaving changes nothing about whether it was done. */
    static final String EXTRA_FROM_SETTINGS = "from_settings";
    /** Back after the Home test: open on the Home step, wherever the setup was opened from. */
    static final String EXTRA_AT_HOME_STEP = "at_home_step";
    /** The person chose to restore a backup: Home opens the QR backup page. */
    static final int RESULT_RESTORE = RESULT_FIRST_USER + 1;
    /** How long after "press Home now" a Home press counts as the test. */
    static final long HOME_TEST_WINDOW_MS = 90_000;
    private static final int REQUEST_LOCATION = 1;

    enum Step { WELCOME, LANGUAGE, LOCATION, PRAYER, READY, SUMMARY }

    static volatile boolean showing;

    private Step step = Step.WELCOME;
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
            TvFeedback.show(shown, R.string.setup_test_done, Toast.LENGTH_SHORT);
            shown.render();
        });
        return true;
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
    private LinearLayout rail, choices, hint, welcomeHint, stepHint;
    private TextView welcomeTitle, welcomeSubtitle;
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
                step = Step.WELCOME;
            }
        } else if (fromSettings) {
            step = Step.LANGUAGE;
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
        boolean intro = motion && state == null && step == Step.WELCOME;
        render();
        if (intro) playIntro();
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

        FrameLayout mark = new FrameLayout(this);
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
        column.addView(welcomeSubtitle, new LinearLayout.LayoutParams(dp(560), ViewGroup.LayoutParams.WRAP_CONTENT));

        choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        // Cards rise from below their place: nothing on the way clips them.
        choices.setClipChildren(false);
        choices.setClipToPadding(false);
        column.setClipChildren(false);
        welcomeView.setClipChildren(false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(30);
        column.addView(choices, clp);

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

        titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        stepLabel = text("", 12, 0xFF7FD0E6, 650);
        stepLabel.setLetterSpacing(0.12f);
        stepLabel.setPadding(0, dp(30), 0, 0);
        titleBlock.addView(stepLabel);
        title = text("", 30, TvUiTokens.TEXT_PRIMARY, 650);
        title.setPadding(0, dp(8), 0, 0);
        title.setLineSpacing(0, 1.05f);
        titleBlock.addView(title);
        subtitle = text("", 14, TEXT_SOFT, 400);
        subtitle.setPadding(0, dp(10), 0, 0);
        subtitle.setLineSpacing(0, 1.2f);
        titleBlock.addView(subtitle);
        left.addView(titleBlock);

        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(22);
        left.addView(rail, rlp);

        // The keys sit at the foot of the column, under the rail, never on top of it.
        left.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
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
        rise(welcomeHint, ms, 1350);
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
        if (front != null && front.get() == this) front = null;
        // Android destroys a finished screen only when Home is idle, which on a busy TV is seconds later: Home
        // must not wait for that to know the setup has gone.
        if (isFinishing()) showing = false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        front = new java.lang.ref.WeakReference<>(this);
        // Back from Android's pages or the Location screen: show what changed, the cursor where it was.
        if (step == Step.LOCATION || step == Step.READY || step == Step.SUMMARY) render();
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
        if (step == Step.WELCOME || (fromSettings && step == Step.LANGUAGE)) {
            if (fromSettings) finish();
            return; // A new TV keeps its setup on screen; Skip is one press away.
        }
        go(-1);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Right on a row goes straight to Next, so a long list need not be walked to the end.
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT
                && footer.getChildCount() > 0 && step != Step.WELCOME) {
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
        direction = Integer.signum(by);
        step = Step.values()[next];
        prefs(this).edit().putString(KEY_STEP, step.name()).apply();
        render();
        direction = 0;
    }

    private void finishSetup() {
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

        list.removeAllViews();
        footer.removeAllViews();
        choices.removeAllViews();
        if (!sameStep) scroll.scrollTo(0, 0);
        boolean welcome = step == Step.WELCOME;
        welcomeView.setVisibility(welcome ? View.VISIBLE : View.GONE);
        stepView.setVisibility(welcome ? View.GONE : View.VISIBLE);
        fadeSteps = !welcome && !sameStep && previousWasWelcome && shownBefore;
        stepView.setAlpha(1f);
        if (welcome && motion && direction < 0) {
            // Back to the welcome: it rises in again, quickly, without the dark opening.
            for (int i = 0; i < choices.getChildCount(); i++) choices.getChildAt(i).setAlpha(1f);
            welcomeView.setAlpha(0f);
            welcomeView.animate().alpha(1f).setDuration(280).start();
        }
        previousWasWelcome = welcome;
        shownBefore = true;
        int count = Step.values().length - 1; // the welcome is not counted
        stepLabel.setText(welcome ? "" : getString(R.string.setup_step_of, step.ordinal(), count));
        buildRail(count);
        buildHint(welcome);

        switch (step) {
            case WELCOME: welcome(); break;
            case LANGUAGE: language(); break;
            case LOCATION: location(); break;
            case PRAYER: prayer(); break;
            case READY: ready(); break;
            default: summary(); break;
        }
        if (!welcome) {
            button(getString(R.string.setup_back), false, () -> go(-1));
            View gap = new View(this);
            footer.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
            if (step == Step.SUMMARY) button(getString(R.string.setup_done), true, this::finishSetup);
            else button(getString(R.string.setup_next), true, () -> go(1));
            wireFocus();
            if (!sameStep) slideIn();
        }
        View back = keep == null || !sameStep ? null : findKey(keep);
        if (back != null) back.post(back::requestFocus);
        else focusFirst();
    }

    private Step shown;
    private boolean previousWasWelcome, shownBefore;

    private View findKey(String key) {
        ViewGroup[] places = {list, footer, choices};
        for (ViewGroup g : places) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (key.equals(c.getTag(R.id.setup_key)) && c.isFocusable()) return c;
            }
        }
        return null;
    }

    /** The five steps down the left: done ones ticked, the current one lit, the rest waiting. */
    private void buildRail(int count) {
        rail.removeAllViews();
        int[] names = {R.string.setup_rail_language, R.string.setup_rail_location, R.string.setup_rail_prayer,
                R.string.setup_rail_home, R.string.setup_rail_summary};
        for (int i = 1; i <= count; i++) {
            boolean done = i < step.ordinal(), now = i == step.ordinal();
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(6), dp(4), dp(14), dp(4));
            if (now) item.setBackground(rounded(0x1FFFFFFF, dp(19), 0, 0));

            FrameLayout dot = new FrameLayout(this);
            dot.setBackground(now ? rounded(TvUiTokens.TEXT_PRIMARY, dp(14), 0, 0)
                    : done ? rounded(0xFF3E93AC, dp(14), 0, 0) : rounded(0, dp(14), dp(1.5f), 0x66FFFFFF));
            if (done) {
                ImageView tick = new ImageView(this);
                tick.setImageResource(R.drawable.ic_check);
                tick.setImageTintList(ColorStateList.valueOf(TvUiTokens.TEXT_PRIMARY));
                dot.addView(tick, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
            } else {
                TextView n = text(String.valueOf(i), 12, now ? INK : TEXT_DIM, 700);
                dot.addView(n, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            }
            item.addView(dot, new LinearLayout.LayoutParams(dp(26), dp(26)));
            TextView label = text(getString(names[i - 1]), 14, now ? TvUiTokens.TEXT_PRIMARY : done ? TEXT_SOFT : TEXT_DIM,
                    now ? 650 : 500);
            label.setPadding(dp(12), 0, 0, 0);
            item.addView(label);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rail.addView(item, lp);
            if (i < count) {
                View link = new View(this);
                link.setBackgroundColor(done ? 0xAA3E93AC : 0x26FFFFFF);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(2), dp(6));
                llp.leftMargin = dp(18);
                rail.addView(link, llp);
            }
        }
    }

    /** The remote's keys as small caps along the bottom; Back only where it does something. */
    private void buildHint(boolean welcome) {
        welcomeHint.removeAllViews();
        stepHint.removeAllViews();
        hint = welcome ? welcomeHint : stepHint;
        keycap("OK", getString(R.string.setup_hint_ok));
        keycap("◀▶▲▼", getString(R.string.setup_hint_move));
        if (!welcome) keycap(getString(R.string.setup_hint_back_key), getString(R.string.setup_hint_back));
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
        back.setNextFocusRightId(next.getId());
        next.setNextFocusLeftId(back.getId());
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

    /** Next, or Done on the last step. */
    private View primary() {
        return footer.getChildAt(footer.getChildCount() - 1);
    }

    private void welcome() {
        welcomeTitle.setText(R.string.setup_welcome_title);
        welcomeSubtitle.setText(R.string.setup_welcome_summary);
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
        card.setOnClickListener(v -> action.run());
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
        step = Step.LOCATION;
        prefs(this).edit().putString(KEY_STEP, step.name()).apply();
        recreate();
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
        toggle(R.drawable.ic_azan, getString(R.string.azan_master_title), getString(R.string.azan_master_summary),
                Azan.isMasterEnabled(this), on -> {
                    Azan.setMasterEnabled(this, on);
                    Location.Zone z = Location.chosen(this);
                    Azan.schedule(this, z == null ? "ID_PGA" : z.code);
                });
        toggle(R.drawable.ic_book, getString(R.string.daily_ayah_switch_title), getString(R.string.daily_ayah_switch_summary),
                WeeklyAyah.shown(this), on -> WeeklyAyah.setShown(this, on));
        toggle(R.drawable.wx_moon, getString(R.string.ramadan_switch_title), getString(R.string.ramadan_switch_summary),
                RamadanMode.enabled(this), on -> RamadanMode.setEnabled(this, on));
    }

    /**
     * Dempo Home as the TV's Home, nothing disabled, in words anyone can follow. With the TV's debugging on, one
     * row does all of it at once (one question on the TV): Android's choice of Home, the Home button, the Input
     * button on a TV with HDMI, showing over other apps, and song titles. Below it, what each part means, ticked
     * when done. Without debugging, the same parts are steps on Android's own pages. Last, the proof: pressing
     * Home on the remote, which ticks its row here without leaving the setup.
     */
    private void ready() {
        title.setText(R.string.setup_ready_title);
        subtitle.setText(R.string.setup_ready_summary);
        HomeChoice.setReplacesStock(this, true);
        boolean home = isHome(this), key = homeKeyOn(this), debug = debuggingOn(this);
        boolean inputs = hasTvInputs(this), input = !inputs || inputKeyOn(this);
        boolean overlay = CornerNotice.overApps(this), music = notificationsOn(this);
        boolean all = home && key && input && overlay && music;

        if (debug) {
            if (!all) {
                row(R.drawable.ic_check, getString(R.string.setup_all_title),
                        getString(working ? R.string.setup_working : R.string.setup_all_summary), End.NONE,
                        this::autoSetup);
            }
            String pending = getString(R.string.setup_check_pending);
            // Two different things, each with its own row: which launcher Android opens, and the remote's button.
            if (home) {
                status(R.drawable.ic_header_home, getString(R.string.setup_check_home_title),
                        getString(R.string.setup_check_home_done), true);
            } else {
                row(R.drawable.ic_header_home, getString(R.string.setup_check_home_title),
                        getString(R.string.setup_check_home_choose), End.TODO,
                        () -> startActivity(HomeSettingsActivity.intent(this, true)));
            }
            status(R.drawable.ic_remote, getString(R.string.setup_check_key_title),
                    key ? getString(R.string.setup_check_key_done) : pending, key);
            if (inputs) {
                status(R.drawable.ic_remote, getString(R.string.setup_check_input_title),
                        input ? getString(R.string.setup_check_input_done) : pending, input);
            }
            status(R.drawable.ic_layers, getString(R.string.setup_check_overlay_title),
                    overlay ? getString(R.string.setup_check_overlay_done) : pending, overlay);
            status(R.drawable.ic_music, getString(R.string.setup_check_music_title),
                    music ? getString(R.string.setup_check_music_done) : pending,
                    music ? End.DONE : End.OPTIONAL);
        } else {
            manualSteps(home, key, overlay, music);
        }

        // Some TVs cut the edge off a stick's picture: see the reminder once, and lower it if it is cut.
        if (overlay) {
            boolean seen = CornerNotice.checked(this);
            row(R.drawable.ic_layers, getString(R.string.corner_check_row_title),
                    getString(seen ? R.string.corner_check_row_done : R.string.corner_check_row_summary),
                    seen ? End.DONE : End.OPTIONAL, () -> CornerNoticeCheck.ask(this, this::render));
        }

        // The proof: pressing Home must land on Dempo Home. With the Home button on, the press is caught here.
        boolean passed = prefs(this).getBoolean(KEY_HOME_PASSED, false);
        if (passed) {
            status(R.drawable.ic_check, getString(R.string.setup_test_title), getString(R.string.setup_test_done), true);
        } else {
            row(R.drawable.ic_play, getString(R.string.setup_test_title), getString(R.string.setup_test_steps), End.TODO, () -> {
                prefs(this).edit().putLong(KEY_HOME_TEST, SystemClock.elapsedRealtime()).apply();
                TvFeedback.show(this, R.string.setup_test_now, Toast.LENGTH_LONG);
            });
        }
    }

    /**
     * No debugging: first the easier way (turn it on once, then one row does everything), then each part as a
     * step on one of Android's pages, said in one sentence, for a TV where debugging cannot be turned on.
     */
    private void manualSteps(boolean home, boolean key, boolean overlay, boolean music) {
        note(R.drawable.ic_info, getString(R.string.setup_auto_intro));
        if (!developerOptionsOn(this)) {
            row(R.drawable.ic_info, getString(R.string.setup_dev_title),
                    getString(googleTv(this) ? R.string.setup_dev_steps_google : R.string.setup_dev_steps),
                    End.OPEN, () -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)));
        } else {
            row(R.drawable.ic_settings, getString(R.string.setup_debug_title), getString(R.string.setup_debug_steps),
                    End.OPEN, () -> open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        }
        note(R.drawable.ic_info, getString(R.string.setup_manual_intro));
        if (home) {
            status(R.drawable.ic_header_home, getString(R.string.setup_home_title), getString(R.string.setup_home_done), true);
        } else {
            row(R.drawable.ic_header_home, getString(R.string.setup_home_title), getString(R.string.setup_home_ask),
                    End.TODO, () -> startActivity(HomeSettingsActivity.intent(this, true)));
        }
        if (key) {
            status(R.drawable.ic_remote, getString(R.string.setup_key_title), getString(R.string.setup_key_done), true);
        } else {
            row(R.drawable.ic_remote, getString(R.string.setup_key_title), getString(R.string.setup_key_steps),
                    End.TODO, this::openHomeKeyPage);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                row(R.drawable.ic_info, getString(R.string.setup_restricted_title), getString(R.string.setup_restricted_steps),
                        End.OPEN, () -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", getPackageName(), null))));
            }
        }
        if (overlay) {
            status(R.drawable.ic_layers, getString(R.string.setup_check_overlay_title),
                    getString(R.string.setup_check_overlay_done), true);
        } else {
            row(R.drawable.ic_layers, getString(R.string.setup_check_overlay_title), getString(R.string.setup_overlay_summary),
                    End.TODO, () -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:" + getPackageName())),
                            new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + getPackageName()))));
        }
        if (music) {
            status(R.drawable.ic_music, getString(R.string.setup_check_music_title),
                    getString(R.string.setup_check_music_done), true);
        } else {
            row(R.drawable.ic_music, getString(R.string.setup_check_music_title), getString(R.string.setup_notification_summary),
                    End.OPTIONAL, () -> open(SystemSettingsAccess.page(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        }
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
     * button, the Input button (TVs with HDMI), showing over other apps, song titles. Each service command is
     * written when its turn comes, so it adds to the list the one before it left.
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
        Runnable[] nextPart = new Runnable[1];
        nextPart[0] = () -> {
            if (isFinishing() || isDestroyed()) {
                working = false;
                return;
            }
            java.util.function.Supplier<String> part = parts.poll();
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
            else CacheCleaner.run(this, command, result -> nextPart[0].run());
        };
        if (isHome(this)) {
            nextPart[0].run();
        } else {
            CacheCleaner.setHome(this, new ComponentName(this, MainActivity.class), result -> {
                first[0] = result;
                nextPart[0].run();
            });
        }
    }

    private void runShell(String command) {
        if (command == null || working) return;
        working = true;
        TvFeedback.show(this, R.string.setup_allow_debugging, Toast.LENGTH_LONG);
        CacheCleaner.run(this, command, result -> {
            working = false;
            if (!isFinishing() && !isDestroyed()) render();
        });
    }

    /** The Home button service's own page where Android has one, else the accessibility list. */
    private void openHomeKeyPage() {
        String component = new ComponentName(this, HomeKeyService.class).flattenToString();
        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component);
        open(details, SystemSettingsAccess.page(this, Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private void summary() {
        title.setText(R.string.setup_summary_title);
        subtitle.setText(R.string.setup_summary_summary);
        boolean en = AppLanguage.LANG_EN.equals(AppLanguage.getLanguage(this));
        status(R.drawable.ic_language, getString(R.string.app_language_title), en ? "English" : "Bahasa Indonesia", End.DONE);
        KemenagPlaces.Point point = PrayerTimes.point(this);
        Location.Zone z = Location.chosen(this);
        status(R.drawable.ic_location, getString(R.string.setup_location_title),
                placeName(z) + (point == null ? "" : "\n" + getString(R.string.setup_location_prayer, point.title())),
                z == null ? End.TODO : End.DONE);
        status(R.drawable.ic_azan, getString(R.string.azan_master_title), onOff(Azan.isMasterEnabled(this)), Azan.isMasterEnabled(this) ? End.DONE : End.NONE);
        status(R.drawable.ic_book, getString(R.string.daily_ayah_switch_title), onOff(WeeklyAyah.shown(this)), WeeklyAyah.shown(this) ? End.DONE : End.NONE);
        status(R.drawable.wx_moon, getString(R.string.ramadan_switch_title), onOff(RamadanMode.enabled(this)), RamadanMode.enabled(this) ? End.DONE : End.NONE);
        boolean home = isHome(this), key = homeKeyOn(this);
        status(R.drawable.ic_header_home, getString(R.string.setup_home_title),
                getString(home ? R.string.setup_home_done : R.string.setup_later), home);
        status(R.drawable.ic_remote, getString(R.string.home_key_status_title),
                getString(key ? R.string.setup_key_done : R.string.setup_later), key);
        boolean listen = notificationsOn(this);
        status(R.drawable.ic_music, getString(R.string.notification_access_title),
                getString(listen ? R.string.setup_optional_on : R.string.setup_later), listen ? End.DONE : End.OPTIONAL);
        boolean over = CornerNotice.overApps(this);
        status(R.drawable.ic_layers, getString(R.string.overlay_title),
                getString(over ? R.string.setup_overlay_on : R.string.setup_later), over);
    }

    private String onOff(boolean on) {
        return getString(on ? R.string.setup_on : R.string.setup_off);
    }

    private void open(Intent... intents) {
        for (Intent i : intents) {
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
        r.setOnClickListener(v -> action.run());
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
        TextView word = text(onOff(on), 13, on ? TvUiTokens.TEXT_PRIMARY : TEXT_DIM, 600);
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
        lp.bottomMargin = dp(8);
        return lp;
    }

    private LinearLayout rowView(int icon, int tint, String name, String summary, End end) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), dp(11), dp(14), dp(11));
        r.setMinimumHeight(dp(TvUiTokens.MIN_DPAD_TARGET_DP));
        r.setBackground(card());
        r.setId(View.generateViewId());
        if (icon != 0) {
            View tile = iconTile(icon, tint == 0 ? 0x1AFFFFFF : (tint & 0x00FFFFFF) | 0x33000000, dp(36));
            if (tint != 0) ((ImageView) ((ViewGroup) tile).getChildAt(0)).setImageTintList(ColorStateList.valueOf(tint));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(36), dp(36));
            ilp.setMarginEnd(dp(14));
            r.addView(tile, ilp);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(name, 16, TvUiTokens.TEXT_PRIMARY, 600));
        if (summary != null && !summary.isEmpty()) {
            TextView s = text(summary, 13, TEXT_SOFT, 400);
            s.setPadding(0, dp(3), 0, 0);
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
                dot.addView(tick, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
                dot.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
                dot.setMinimumWidth(dp(24));
                dot.setMinimumHeight(dp(24));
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
        TextView p = text(words, 12, color, 650);
        p.setPadding(dp(10), dp(4), dp(10), dp(4));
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
        TextView t = text(words, 13, 0xD9FFFFFF, 400);
        t.setLineSpacing(0, 1.18f);
        box.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = rowLp();
        lp.bottomMargin = dp(10);
        list.addView(box, lp);
    }

    private void button(String words, boolean lead, Runnable action) {
        TextView b = text(words, 15, 0, 650);
        b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{INK, TvUiTokens.TEXT_PRIMARY}));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(lead ? 24 : 18), dp(10), dp(lead ? 20 : 22), dp(10));
        b.setMinWidth(dp(lead ? 150 : 120));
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
        footer.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
    }

    /** Puts the focus on the chosen row, else the first; package-private for the tests. */
    void focusFirst() {
        ViewGroup in = step == Step.WELCOME ? choices : list;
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
