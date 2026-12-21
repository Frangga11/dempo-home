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
import android.graphics.drawable.GradientDrawable;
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
    private TextView stepLabel, title, subtitle, hint;
    private LinearLayout progress, list, footer;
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

    /** Home was pressed and reached Dempo Home: if the setup asked for it, the test passed. */
    static void homePressed(Context c) {
        long asked = prefs(c).getLong(KEY_HOME_TEST, 0);
        if (asked > 0 && SystemClock.elapsedRealtime() - asked < HOME_TEST_WINDOW_MS) {
            prefs(c).edit().putBoolean(KEY_HOME_PASSED, true).remove(KEY_HOME_TEST).apply();
        }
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

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{TvUiTokens.SHELL, TvUiTokens.DOCK_SURFACE}));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        progress = new LinearLayout(this);
        progress.setOrientation(LinearLayout.HORIZONTAL);
        left.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));
        stepLabel = text("", 12, TvUiTokens.ACCENT_BLUE, 600);
        stepLabel.setLetterSpacing(0.1f);
        stepLabel.setPadding(0, dp(14), 0, 0);
        left.addView(stepLabel);
        title = text("", 34, TvUiTokens.TEXT_PRIMARY, 600);
        title.setPadding(0, dp(10), 0, 0);
        left.addView(title);
        subtitle = text("", 15, 0xB3FFFFFF, 400);
        subtitle.setPadding(0, dp(12), 0, 0);
        subtitle.setLineSpacing(0, 1.15f);
        left.addView(subtitle);
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(dp(330), ViewGroup.LayoutParams.WRAP_CONTENT);
        leftLp.leftMargin = dp(56);
        leftLp.topMargin = dp(72);
        root.addView(left, leftLp);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(4), dp(4), dp(4), dp(4));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        right.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding(0, dp(12), 0, 0);
        right.addView(footer);
        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(dp(470), ViewGroup.LayoutParams.MATCH_PARENT);
        rightLp.gravity = Gravity.END;
        rightLp.rightMargin = dp(48);
        rightLp.topMargin = dp(56);
        rightLp.bottomMargin = dp(40);
        root.addView(right, rightLp);

        hint = text(getString(R.string.setup_keys_hint), 12, 0x80FFFFFF, 400);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        hintLp.leftMargin = dp(56);
        hintLp.bottomMargin = dp(36);
        root.addView(hint, hintLp);

        setContentView(root);
        SoundEffects.watch(this);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back from Android's pages or the Location screen: show what changed.
        if (step == Step.LOCATION || step == Step.READY || step == Step.SUMMARY) render();
    }

    @Override
    protected void onDestroy() {
        showing = false;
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
                && footer.getChildCount() > 0) {
            View f = getWindow().getDecorView().findFocus();
            if (f != null && f.getParent() == list) {
                footer.getChildAt(footer.getChildCount() - 1).requestFocus();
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
        step = Step.values()[next];
        prefs(this).edit().putString(KEY_STEP, step.name()).apply();
        render();
    }

    private void finishSetup() {
        markDone(this);
        setResult(RESULT_OK);
        finish();
    }

    // ---- Steps ------------------------------------------------------------------------------------------

    private void render() {
        list.removeAllViews();
        footer.removeAllViews();
        scroll.scrollTo(0, 0);
        progress.removeAllViews();
        int count = Step.values().length - 1; // the welcome is not counted
        for (int i = 1; i <= count; i++) {
            View seg = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(2));
            g.setColor(i < step.ordinal() ? 0xB34CA9C4 : i == step.ordinal() ? TvUiTokens.ACCENT_BLUE : 0x33FFFFFF);
            seg.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT,
                    i == step.ordinal() ? 2.5f : 1f);
            if (i > 1) lp.leftMargin = dp(6);
            progress.addView(seg, lp);
        }
        progress.setVisibility(step == Step.WELCOME ? View.INVISIBLE : View.VISIBLE);
        stepLabel.setText(step == Step.WELCOME ? "" : getString(R.string.setup_step_of, step.ordinal(), count));

        switch (step) {
            case WELCOME: welcome(); break;
            case LANGUAGE: language(); break;
            case LOCATION: location(); break;
            case PRAYER: prayer(); break;
            case READY: ready(); break;
            default: summary(); break;
        }
        if (step != Step.WELCOME) {
            button(getString(R.string.setup_back), false, () -> go(-1));
            if (step == Step.SUMMARY) button(getString(R.string.setup_done), true, this::finishSetup);
            else button(getString(R.string.setup_next), true, () -> go(1));
        }
        focusFirst();
    }

    private void welcome() {
        title.setText(R.string.setup_welcome_title);
        subtitle.setText(R.string.setup_welcome_summary);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(72), dp(72));
        logoLp.bottomMargin = dp(16);
        list.addView(logo, logoLp);
        note(getString(R.string.setup_welcome_keys));
        row(R.drawable.ic_sparkle, getString(R.string.setup_start), getString(R.string.setup_start_summary), null,
                () -> go(1));
        row(R.drawable.ic_upload, getString(R.string.setup_restore), getString(R.string.setup_restore_summary), null,
                () -> {
                    markDone(this);
                    setResult(RESULT_RESTORE);
                    finish();
                });
        row(0, getString(R.string.setup_skip), getString(R.string.setup_skip_summary), null, this::finishSetup);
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
        String place = z == null ? "—" : (z.districts == null || z.districts.isEmpty() ? z.town : z.town + ", " + z.districts);
        row(R.drawable.ic_location, getString(R.string.setup_location_choose), place, null, () ->
                startActivityForResult(new Intent(this, LocationActivity.class), REQUEST_LOCATION));
        KemenagPlaces.Point point = PrayerTimes.point(this);
        if (point != null) {
            note(getString(R.string.setup_location_prayer, point.title()));
            long now = System.currentTimeMillis();
            int tvHours = TimeZone.getDefault().getOffset(now) / 3_600_000;
            if (tvHours != (int) point.zoneHours) {
                row(R.drawable.ic_info, getString(R.string.setup_clock_title, zoneName(point.zoneHours)),
                        getString(R.string.setup_clock_summary, zoneName(tvHours)), null,
                        () -> open(new Intent(Settings.ACTION_DATE_SETTINGS)));
            }
        }
        if (!online()) note(getString(R.string.setup_offline));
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
        toggle(getString(R.string.azan_master_title), getString(R.string.azan_master_summary),
                Azan.isMasterEnabled(this), on -> {
                    Azan.setMasterEnabled(this, on);
                    Location.Zone z = Location.chosen(this);
                    Azan.schedule(this, z == null ? "ID_PGA" : z.code);
                });
        toggle(getString(R.string.daily_ayah_switch_title), getString(R.string.daily_ayah_switch_summary),
                WeeklyAyah.shown(this), on -> WeeklyAyah.setShown(this, on));
        toggle(getString(R.string.ramadan_switch_title), getString(R.string.ramadan_switch_summary),
                RamadanMode.enabled(this), on -> RamadanMode.setEnabled(this, on));
    }

    /**
     * Dempo Home as the TV's Home, nothing disabled: Android's choice of Home, the Home button service, and the
     * service bringing Dempo Home back in front when the TV's own launcher shows itself. Each row goes straight
     * to the one page that does its part, and says in one sentence what to press there.
     */
    private void ready() {
        title.setText(R.string.setup_ready_title);
        subtitle.setText(R.string.setup_ready_summary);
        HomeChoice.setReplacesStock(this, true);
        boolean home = isHome(this), key = homeKeyOn(this), debug = debuggingOn(this);

        // 1. Android's Home.
        if (home) {
            status(R.drawable.ic_header_home, getString(R.string.setup_home_title), getString(R.string.setup_home_done), true);
        } else if (debug) {
            row(R.drawable.ic_header_home, getString(R.string.setup_home_title),
                    getString(working ? R.string.setup_working : R.string.setup_auto_summary), mark(false), this::autoSetup);
        } else {
            row(R.drawable.ic_header_home, getString(R.string.setup_home_title), getString(R.string.setup_home_ask),
                    mark(false), () -> startActivity(HomeSettingsActivity.intent(this, true)));
            note(getString(R.string.setup_auto_intro));
            if (!developerOptionsOn(this)) {
                row(R.drawable.ic_info, getString(R.string.setup_dev_title),
                        getString(googleTv(this) ? R.string.setup_dev_steps_google : R.string.setup_dev_steps),
                        null, () -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)));
            } else {
                row(R.drawable.ic_settings, getString(R.string.setup_debug_title), getString(R.string.setup_debug_steps),
                        null, () -> open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
            }
        }

        // 2. The Home button.
        if (key) {
            status(R.drawable.ic_remote, getString(R.string.home_key_status_title), getString(R.string.setup_key_done), true);
        } else if (debug) {
            row(R.drawable.ic_remote, getString(R.string.home_key_status_title),
                    getString(working ? R.string.setup_working : R.string.setup_auto_summary), mark(false), this::autoSetup);
        } else {
            row(R.drawable.ic_remote, getString(R.string.home_key_status_title), getString(R.string.setup_key_steps),
                    mark(false), this::openHomeKeyPage);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                row(R.drawable.ic_info, getString(R.string.setup_restricted_title), getString(R.string.setup_restricted_steps),
                        null, () -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", getPackageName(), null))));
            }
        }

        // 3. The proof: pressing Home must land here.
        boolean passed = prefs(this).getBoolean(KEY_HOME_PASSED, false);
        if (passed) {
            status(R.drawable.ic_check, getString(R.string.setup_test_title), getString(R.string.setup_test_done), true);
        } else {
            row(R.drawable.ic_play, getString(R.string.setup_test_title), getString(R.string.setup_test_steps), mark(false), () -> {
                prefs(this).edit().putLong(KEY_HOME_TEST, SystemClock.elapsedRealtime()).apply();
                TvFeedback.show(this, R.string.setup_test_now, Toast.LENGTH_LONG);
            });
        }

        // 4. Optional: the music card.
        boolean listen = notificationsOn(this);
        if (listen) {
            status(R.drawable.ic_play, getString(R.string.notification_access_title), getString(R.string.setup_optional_on), true);
        } else {
            row(R.drawable.ic_play, getString(R.string.notification_access_title), getString(R.string.setup_notification_summary),
                    getString(R.string.setup_optional), () -> {
                        if (debug) {
                            runShell(ServiceSwitch.command(this, ServiceSwitch.Kind.NOTIFICATION, MediaNotificationListener.class));
                        } else {
                            open(SystemSettingsAccess.page(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                        }
                    });
        }
    }

    /** Through the TV's own debugging service: Dempo Home as Android's Home, and the Home button service on. */
    private void autoSetup() {
        if (working) return;
        working = true;
        TvFeedback.show(this, R.string.setup_allow_debugging, Toast.LENGTH_LONG);
        render();
        ComponentName home = new ComponentName(this, MainActivity.class);
        CacheCleaner.setHome(this, home, first -> {
            String service = ServiceSwitch.command(this, ServiceSwitch.Kind.ACCESSIBILITY, HomeKeyService.class);
            Runnable after = () -> {
                working = false;
                if (isFinishing() || isDestroyed()) return;
                if (!isHome(this) && !homeKeyOn(this)) {
                    TvFeedback.show(this, first == CacheCleaner.HomeResult.NOT_ALLOWED
                            ? R.string.service_refused : R.string.service_unreachable, Toast.LENGTH_LONG);
                }
                render();
            };
            if (homeKeyOn(this) || service == null) after.run();
            else CacheCleaner.run(this, service, second -> after.run());
        });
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
        status(R.drawable.ic_language, getString(R.string.app_language_title), en ? "English" : "Bahasa Indonesia", true);
        KemenagPlaces.Point point = PrayerTimes.point(this);
        Location.Zone z = Location.chosen(this);
        status(R.drawable.ic_location, getString(R.string.setup_location_title),
                (z == null ? "—" : z.town) + (point == null ? "" : "  ·  " + getString(R.string.setup_location_prayer, point.title())), true);
        status(R.drawable.ic_mosque, getString(R.string.azan_master_title), onOff(Azan.isMasterEnabled(this)), true);
        status(R.drawable.ic_mosque, getString(R.string.daily_ayah_switch_title), onOff(WeeklyAyah.shown(this)), true);
        status(R.drawable.ic_mosque, getString(R.string.ramadan_switch_title), onOff(RamadanMode.enabled(this)), true);
        boolean home = isHome(this), key = homeKeyOn(this);
        status(R.drawable.ic_header_home, getString(R.string.setup_home_title),
                getString(home ? R.string.setup_home_done : R.string.setup_later), home);
        status(R.drawable.ic_remote, getString(R.string.home_key_status_title),
                getString(key ? R.string.setup_key_done : R.string.setup_later), key);
        boolean listen = notificationsOn(this);
        status(R.drawable.ic_play, getString(R.string.notification_access_title),
                getString(listen ? R.string.setup_optional_on : R.string.setup_later), listen);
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

    private String mark(boolean done) {
        return done ? "✓" : "○";
    }

    private void status(int icon, String name, String value, boolean done) {
        LinearLayout r = rowView(icon, name, value, mark(done));
        r.setFocusable(true);
        r.setClickable(false);
        list.addView(r, rowLp());
    }

    private void row(int icon, String name, String summary, String end, Runnable action) {
        LinearLayout r = rowView(icon, name, summary, end);
        r.setFocusable(true);
        r.setClickable(true);
        r.setOnClickListener(v -> action.run());
        list.addView(r, rowLp());
    }

    private void choice(String name, boolean chosen, Runnable action) {
        row(0, name, null, chosen ? "●" : "○", action);
        if (chosen) list.getChildAt(list.getChildCount() - 1).setTag(Boolean.TRUE);
    }

    interface Flip {
        void to(boolean on);
    }

    private void toggle(String name, String summary, boolean on, Flip flip) {
        boolean[] state = {on};
        LinearLayout r = rowView(R.drawable.ic_mosque, name, summary, onOff(on));
        r.setFocusable(true);
        r.setClickable(true);
        TextView end = (TextView) r.getTag(R.id.setup_end);
        r.setOnClickListener(v -> {
            state[0] = !state[0];
            flip.to(state[0]);
            end.setText(onOff(state[0]));
        });
        list.addView(r, rowLp());
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        return lp;
    }

    private LinearLayout rowView(int icon, String name, String summary, String end) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(11), dp(16), dp(11));
        r.setBackground(card());
        r.setId(View.generateViewId());
        if (icon != 0) {
            ImageView i = new ImageView(this);
            i.setImageResource(icon);
            i.setImageTintList(ColorStateList.valueOf(TvUiTokens.TEXT_PRIMARY));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(22), dp(22));
            ilp.setMarginEnd(dp(14));
            r.addView(i, ilp);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(name, 16, TvUiTokens.TEXT_PRIMARY, 500));
        if (summary != null && !summary.isEmpty()) {
            TextView s = text(summary, 13, 0xB3FFFFFF, 400);
            s.setPadding(0, dp(3), 0, 0);
            s.setLineSpacing(0, 1.1f);
            words.addView(s);
        }
        r.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView e = text(end == null ? "" : end, 15, "✓".equals(end) ? TvUiTokens.SUCCESS : TvUiTokens.TEXT_SECONDARY, 600);
        e.setPadding(dp(12), 0, 0, 0);
        r.addView(e);
        r.setTag(R.id.setup_end, e);
        return r;
    }

    private void note(String words) {
        TextView t = text(words, 13, 0xCCFFFFFF, 400);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(dp(4), dp(2), dp(4), dp(10));
        list.addView(t);
    }

    private void button(String words, boolean primary, Runnable action) {
        TextView b = text(words, 15, TvUiTokens.TEXT_PRIMARY, primary ? 600 : 500);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(22), dp(10), dp(22), dp(10));
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(card());
        b.setId(View.generateViewId());
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(10));
        footer.addView(b, lp);
    }

    /** Puts the focus on the chosen row, else the first; package-private for the tests. */
    void focusFirst() {
        View first = null, chosen = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (!c.isFocusable()) continue;
            if (first == null) first = c;
            if (chosen == null && Boolean.TRUE.equals(c.getTag())) chosen = c;
        }
        View target = chosen != null ? chosen : first != null ? first
                : footer.getChildCount() > 0 ? footer.getChildAt(footer.getChildCount() - 1) : null;
        if (target != null) target.post(target::requestFocus);
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font);
        t.setFontVariationSettings("'wght' " + weight);
        return t;
    }

    private StateListDrawable card() {
        GradientDrawable on = new GradientDrawable();
        on.setColor(TvUiTokens.FOCUS_HALO);
        on.setCornerRadius(dp(14));
        on.setStroke(dp(2), TvUiTokens.SETTINGS_CURSOR);
        GradientDrawable off = new GradientDrawable();
        off.setColor(0x223F4B56);
        off.setCornerRadius(dp(14));
        off.setStroke(dp(1), 0x55DCE5ED);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, off);
        return s;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
