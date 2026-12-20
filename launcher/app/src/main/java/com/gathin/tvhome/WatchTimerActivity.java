package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The watch timer over whatever is playing.
 * <ul>
 * <li>Warning: a card in the corner some minutes before the end. It leaves by itself.</li>
 * <li>Time is up: the screen is covered, so whatever played stops behind it. Two ways on: turn the TV off,
 * or go on watching, which asks for the parent PIN and then how much longer. Back does not get past it, and
 * Home brings it back.</li>
 * </ul>
 */
public class WatchTimerActivity extends Activity {
    static final String EXTRA_MODE = "mode";
    static final int MODE_WARN = 1, MODE_TIME_UP = 2;
    private static final long WARN_SHOWN_MS = 15_000L;

    private final Handler ticks = new Handler(Looper.getMainLooper());
    private TextView time;
    private TextView autoOff;
    /** The time-is-up card; it steps aside while the PIN or the picker is on top of it. */
    private View timeUpCard;

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (timeUpCard == null) return;
        timeUpCard.animate().cancel();
        timeUpCard.animate().alpha(hasFocus ? 1f : 0f).setDuration(hasFocus ? 200 : 120).start();
    }
    private int mode;
    private final Runnable tick = this::tick;
    private final Runnable leave = this::finish;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_WARN);
        build();
        SoundEffects.init(this);
        SoundEffects.follow(getWindow().getDecorView());
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int next = intent.getIntExtra(EXTRA_MODE, mode);
        // A warning never replaces "time is up".
        if (mode == MODE_TIME_UP && next == MODE_WARN) return;
        mode = next;
        build();
    }

    private void build() {
        ticks.removeCallbacksAndMessages(null);
        if (mode == MODE_TIME_UP) buildTimeUp();
        else buildWarning();
        tick();
    }

    /** A small card in the top right corner: what ends, in how long, and OK. It leaves by itself. */
    private void buildWarning() {
        float density = getResources().getDisplayMetrics().density;
        Typeface font = getResources().getFont(R.font.inter);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setTag("watch_timer_card");
        card.setPadding(px(12), px(10), px(10), px(10));
        card.setBackground(UniversalGlassMaterial.panel(this, card, density, 18f,
                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
        card.setClipToOutline(true);
        card.addView(SettingsRows.glyph(this, R.drawable.ic_timer), new LinearLayout.LayoutParams(px(20), px(20)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(px(10), 0, px(10), 0);
        words.addView(text(getString(R.string.watch_timer_soon), 13f, TvUiTokens.TEXT_PRIMARY, font, Typeface.BOLD));
        time = text("", 12f, TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
        time.setTag("watch_timer_time");
        time.setPadding(0, px(3), 0, 0);
        words.addView(time);
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView ok = button(getString(R.string.watch_timer_ok), R.drawable.ic_check, "watch_timer.ok", font, this::finish);
        ok.setTextSize(12f);
        ok.setPadding(px(10), 0, px(12), 0);
        card.addView(ok, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(32)));
        setContentView(card);
        Window window = getWindow();
        window.setLayout(px(330), ViewGroup.LayoutParams.WRAP_CONTENT);
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = px(32);
        params.y = px(32);
        params.dimAmount = 0f;
        window.setAttributes(params);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        ok.requestFocus();
        ticks.postDelayed(leave, WARN_SHOWN_MS);
    }

    private void buildTimeUp() {
        float density = getResources().getDisplayMetrics().density;
        Typeface font = getResources().getFont(R.font.inter);
        long now = System.currentTimeMillis();
        WatchTimer.Plan plan = WatchTimer.plan(this, now);

        // The whole screen, darkened: the programme behind stops and cannot be watched past this.
        android.widget.FrameLayout screen = new android.widget.FrameLayout(this);
        screen.setTag("watch_timer_screen");
        // A deep veil, a little lighter in the middle where the card is, instead of a flat black.
        android.graphics.drawable.GradientDrawable veil = new android.graphics.drawable.GradientDrawable();
        veil.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        veil.setGradientRadius(Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) * 0.75f);
        veil.setColors(new int[]{0xE6182230, 0xF2070B11});
        screen.setBackground(veil);

        LinearLayout card = card(density, 32, 28);
        card.setBackground(SettingsRows.solidPanel(density));
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        timeUpCard = card;
        ImageView icon = SettingsRows.glyph(this, R.drawable.ic_timer);
        card.addView(icon, new LinearLayout.LayoutParams(px(44), px(44)));
        TextView title = text(getString(R.string.watch_timer_ending), 26f, TvUiTokens.TEXT_PRIMARY, font, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, px(14), 0, 0);
        card.addView(title, matchWidth());
        TextView why = text(reachedReason(this, plan.reason), TvUiTokens.SETTINGS_ROW_TITLE_SP,
                TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
        why.setGravity(Gravity.CENTER);
        why.setPadding(0, px(6), 0, 0);
        card.addView(why, matchWidth());

        // Two small facts: the time now, and how long the TV has been on today.
        LinearLayout facts = new LinearLayout(this);
        facts.setGravity(Gravity.CENTER);
        facts.setPadding(0, px(20), 0, px(4));
        time = fact(facts, getString(R.string.watch_timer_fact_now), clock(WatchTimerSettings.minuteOfDay(now)), font);
        fact(facts, getString(R.string.watch_timer_fact_today),
                minutes(this, (int) (WatchTimer.usedToday(this, now) / 60_000L)), font);
        card.addView(facts, matchWidth());

        autoOff = text("", TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
        autoOff.setGravity(Gravity.CENTER);
        autoOff.setPadding(0, px(8), 0, 0);
        card.addView(autoOff, matchWidth());

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(0, px(22), 0, 0);
        TextView off = button(getString(R.string.watch_timer_turn_off_tv), R.drawable.ic_power, "watch_timer.off", font, () -> {
            finish();
            WatchTimer.turnOff(getApplicationContext());
        });
        buttons.addView(off, buttonLp(false));
        boolean pin = WatchTimer.pinProtected(this);
        TextView more = button(getString(R.string.watch_timer_continue), pin ? R.drawable.ic_lock : R.drawable.ic_play,
                "watch_timer.continue", font, this::askToContinue);
        buttons.addView(more, buttonLp(true));
        card.addView(buttons, matchWidth());
        if (pin) {
            TextView note = text(getString(R.string.watch_timer_continue_pin_note), TvUiTokens.SETTINGS_HINT_SP,
                    TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
            note.setGravity(Gravity.CENTER);
            note.setPadding(0, px(12), 0, 0);
            card.addView(note, matchWidth());
        }

        android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
                px(560), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        screen.addView(card, cardLp);
        setContentView(screen);
        Window window = getWindow();
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.CENTER;
        params.x = 0;
        params.y = 0;
        window.setAttributes(params);
        // OK alone turns the TV off; going on needs a choice and, usually, the PIN.
        off.requestFocus();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        WatchTimer.Plan plan = WatchTimer.plan(this, now);
        if (!plan.active() || (mode == MODE_TIME_UP && !WatchTimer.timeIsUp(this, now))) {
            finish();  // turned off in settings, or more time was given elsewhere
            return;
        }
        if (mode == MODE_TIME_UP) {
            time.setText(clock(WatchTimerSettings.minuteOfDay(now)));
            int wait = WatchTimer.autoOffMinutes(this);
            long shown = WatchTimer.timeUpAt(this);
            if (wait > 0 && shown > 0) {
                autoOff.setText(getString(R.string.watch_timer_auto_off_in,
                        WatchTimerSettings.countdown(shown + wait * 60_000L - now)));
                autoOff.setVisibility(View.VISIBLE);
            } else {
                autoOff.setVisibility(View.GONE);
            }
            ticks.postDelayed(tick, 1000);
        } else {
            long minutes = Math.max(1L, (plan.deadline - now + 59_999) / 60_000);
            time.setText(getResources().getQuantityString(R.plurals.watch_timer_minutes_left, (int) minutes, (int) minutes)
                    + " · " + reason(this, plan.reason));
            ticks.postDelayed(tick, 5000);
        }
    }

    /** The PIN, then how much longer: the watch timer's own picker, over this screen. */
    private void askToContinue() {
        Runnable choose = () -> {
            ValuePicker.Spec spec = new ValuePicker.Spec();
            spec.icon = R.drawable.ic_timer;
            spec.title = getString(R.string.watch_timer_continue_title);
            spec.summary = getString(R.string.watch_timer_continue_summary);
            spec.value = 30;
            spec.min = 5;
            spec.max = 360;
            spec.step = 5;
            spec.quick = new int[]{15, 30, 60, 90, 120};
            spec.label = minutes -> minutes(this, minutes);
            spec.quickLabel = minutes -> minutes < 60 ? getString(R.string.duration_minutes_short, minutes)
                    : minutes % 60 == 0 ? minutes(this, minutes) : getString(R.string.duration_hours_half, minutes / 60);
            spec.solid = true;
            spec.hint = minutes -> getString(R.string.watch_timer_until,
                    clock(WatchTimerSettings.minuteOfDay(System.currentTimeMillis() + minutes * 60_000L)));
            spec.action = getString(R.string.watch_timer_continue_action);
            spec.extra = getString(R.string.watch_timer_continue_free);
            spec.extraSummary = getString(R.string.watch_timer_continue_free_summary);
            spec.extraAction = () -> {
                WatchTimer.continueUntilStandby(getApplicationContext());
                TvFeedback.show(getApplicationContext(), getString(R.string.watch_timer_continue_free_given),
                        android.widget.Toast.LENGTH_LONG);
                finish();
            };
            ValuePicker.show(this, spec, minutes -> {
                WatchTimer.extend(getApplicationContext(), minutes);
                TvFeedback.show(getApplicationContext(), getString(R.string.watch_timer_until,
                        clock(WatchTimerSettings.minuteOfDay(System.currentTimeMillis() + minutes * 60_000L))),
                        android.widget.Toast.LENGTH_LONG);
                finish();
            });
        };
        if (!WatchTimer.pinProtected(this)) {
            choose.run();
            return;
        }
        ChildModeManager.promptPin(this, getString(R.string.watch_timer_pin_title),
                getString(R.string.watch_timer_pin_continue), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        choose.run();
                    }

                    @Override public void onCancelled() { }
                }, true);
    }

    /** Why time is up, in a sentence. */
    static String reachedReason(Context ctx, int reason) {
        switch (reason) {
            case WatchTimer.REASON_SESSION:
                return ctx.getString(R.string.watch_timer_reached_session);
            case WatchTimer.REASON_DAILY:
                return ctx.getString(R.string.watch_timer_reached_daily, minutes(ctx, WatchTimer.dailyLimit(ctx)));
            case WatchTimer.REASON_BEDTIME:
                return ctx.getString(R.string.watch_timer_reached_bedtime,
                        clock(WatchTimer.bedStart(ctx)), clock(WatchTimer.bedEnd(ctx)));
            default:
                return "";
        }
    }

    /** Why the TV turns off, in a few words. */
    static String reason(Context ctx, int reason) {
        switch (reason) {
            case WatchTimer.REASON_SESSION:
                return ctx.getString(R.string.watch_timer_reason_session);
            case WatchTimer.REASON_DAILY:
                return ctx.getString(R.string.watch_timer_reason_daily, minutes(ctx, WatchTimer.dailyLimit(ctx)));
            case WatchTimer.REASON_BEDTIME:
                return ctx.getString(R.string.watch_timer_reason_bedtime,
                        clock(WatchTimer.bedStart(ctx)), clock(WatchTimer.bedEnd(ctx)));
            default:
                return "";
        }
    }

    /** "45 menit", "2 jam", "1 jam 30 menit". */
    static String minutes(Context ctx, int minutes) {
        int hours = minutes / 60, rest = minutes % 60;
        if (hours == 0) return ctx.getString(R.string.duration_minutes, rest);
        if (rest == 0) return ctx.getString(R.string.duration_hours, hours);
        return ctx.getString(R.string.duration_hours_minutes, hours, rest);
    }

    static String clock(int minuteOfDay) {
        return String.format(Locale.ROOT, "%02d.%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    @Override
    public void onBackPressed() {
        if (mode == MODE_TIME_UP) return;  // only a choice gets past it
        super.onBackPressed();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        SoundEffects.keyDown(event, getWindow().getDecorView());
        // Any key while the warning shows keeps it a moment longer.
        if (mode == MODE_WARN && event.getAction() == KeyEvent.ACTION_DOWN) {
            ticks.removeCallbacks(leave);
            ticks.postDelayed(leave, WARN_SHOWN_MS);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        ticks.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private TextView text(String value, float sp, int color, Typeface font, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(font, style);
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout card(float density, int padH, int padV) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("watch_timer_card");
        card.setPadding(px(padH), px(padV), px(padH), px(padV));
        card.setBackground(SettingsRows.panel(this, card, density));
        card.setClipToOutline(true);
        return card;
    }

    /** A small label over a larger value, side by side with the others. Returns the value. */
    private TextView fact(LinearLayout row, String label, String value, Typeface font) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER);
        block.setPadding(px(22), 0, px(22), 0);
        TextView small = text(label.toUpperCase(Locale.getDefault()), TvUiTokens.SETTINGS_EYEBROW_SP,
                TvUiTokens.TEXT_SECONDARY, font, Typeface.BOLD);
        small.setLetterSpacing(0.14f);
        block.addView(small);
        TextView big = text(value, 22f, TvUiTokens.TEXT_PRIMARY, font, Typeface.BOLD);
        big.setPadding(0, px(6), 0, 0);
        block.addView(big);
        row.addView(block);
        return big;
    }

    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView button(String label, int icon, String tag, Typeface font, Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTag(tag);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        button.setTextColor(TvUiTokens.TEXT_PRIMARY);
        button.setTypeface(font, Typeface.BOLD);
        android.graphics.drawable.Drawable glyph = getDrawable(icon).mutate();
        glyph.setTint(TvUiTokens.TEXT_PRIMARY);
        glyph.setBounds(0, 0, px(16), px(16));
        button.setCompoundDrawablesRelative(glyph, null, null, null);
        button.setCompoundDrawablePadding(px(8));
        button.setPadding(px(18), 0, px(20), 0);
        button.setFocusable(true);
        button.setClickable(true);
        button.setDefaultFocusHighlightEnabled(false);
        button.setBackground(SettingsRows.capsule(this, getResources().getDisplayMetrics().density,
                TvUiTokens.NAV_ROW_RADIUS_DP));
        button.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        return button;
    }

    private LinearLayout.LayoutParams buttonLp(boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                px(TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP));
        if (last) lp.setMarginStart(px(10));
        return lp;
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
