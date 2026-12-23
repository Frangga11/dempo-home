package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;

/**
 * The prayer for breaking the fast, over whatever is on, in the look of the daily verse's reader: its title and
 * source, the Arabic, how it is read, what it means, when it is said, and TUTUP. As in the reader, the card opens
 * with no cursor; Down brings it to TUTUP, and OK or Back closes. When the app carries a recitation
 * ({@link #RECITATION}), it is read aloud once as the card opens, with whatever was playing paused.
 * <p>
 * At Maghrib it then calls the azan, whose card opens above this one, clear of it; both stay. However this card is
 * left before that, the azan still comes. The card stays through the azan and after it, until the remote closes it.
 */
public class IftarDuaActivity extends Activity {
    static final String RECITATION = "doa-berbuka.ogg";
    static final String EXTRA_THEN_AZAN = "then_azan";
    /** Its place is below the azan's card, which hangs from the top of the screen. */
    static final int WIDTH_DP = 560, HEIGHT_DP = 288, TOP_DP = 182;
    /** The card never closes by itself; after this it only stops holding off the TV's own screensaver. */
    static final long AWAKE_MS = 10 * 60_000L;
    /** Without a recitation, the time to read the prayer before the azan; with one, a breath after it. */
    static final long READING_MS = 20_000L, BREATH_MS = 1_500L;
    /** The hadith's own words (Abu Daud 2357), the same in every language. */
    static final String ARABIC =
            "ذَهَبَ الظَّمَأُ وَابْتَلَّتِ الْعُرُوقُ، وَثَبَتَ الأَجْرُ إِنْ شَاءَ اللهُ";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private float density;
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean shown;
    private boolean pressedHere;
    private LinearLayout panel;
    private TextView close;
    private boolean azanToCome;
    private static boolean opened;
    private static java.lang.ref.WeakReference<IftarDuaActivity> current;

    static void expect() {
        opened = false;
    }

    /** Whether the card asked for last did open, and so has the azan in its hands. */
    static boolean tookTheAzan() {
        return opened;
    }

    /** Closes the card if it is open; true when it was. */
    static boolean closeIfOpen() {
        IftarDuaActivity card = current == null ? null : current.get();
        if (card == null || card.isFinishing() || card.isDestroyed()) return false;
        SoundEffects.playSelect();
        card.finish();
        return true;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        opened = true;
        current = new java.lang.ref.WeakReference<>(this);
        azanToCome = state == null && getIntent().getBooleanExtra(EXTRA_THEN_AZAN, false);
        // Over the screensaver too, as the azan is.
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        density = getResources().getDisplayMetrics().density;
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.48f);
        w.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams place = w.getAttributes();
        place.y = dp(TOP_DP);
        w.setAttributes(place);

        panel = new LinearLayout(this);
        panel.setTag("iftar.card");
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(14), dp(9), dp(14), dp(10));
        panel.setBackground(new GlassDrawable(panel, 20 * density, density, null, 0.5f));

        TextView title = words(R.string.iftar_dua_title, 15f, TvUiTokens.TEXT_PRIMARY, true);
        title.setLetterSpacing(0.055f);
        panel.addView(title, line(0));
        TextView source = words(R.string.iftar_dua_source, 10f, TvUiTokens.TEXT_SECONDARY, false);
        source.setTag("iftar.source");
        GradientDrawable chip = new GradientDrawable();
        chip.setColor(0x223C7893);
        chip.setCornerRadius(18 * density);
        chip.setStroke(Math.max(1, dp(1)), 0x447FC5D8);
        source.setBackground(chip);
        source.setPadding(dp(12), dp(3), dp(12), dp(3));
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.topMargin = dp(5);
        panel.addView(source, chipLp);
        View rule = new View(this);
        rule.setBackgroundColor(0x66FFFFFF);
        LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        ruleLp.topMargin = dp(6);
        panel.addView(rule, ruleLp);

        FrameLayout stage = new FrameLayout(this);
        GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x223A9BB8, 0x102C7897, 0x002C7897});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(190 * density);
        stage.setBackground(glow);
        TextView arabic = new TextView(this);
        arabic.setTag("iftar.arabic");
        arabic.setText(ARABIC);
        arabic.setTextColor(TvUiTokens.ISLAMIC_GOLD);
        arabic.setTypeface(getResources().getFont(R.font.amiri_quran));
        arabic.setAutoSizeTextTypeUniformWithConfiguration(20, 34, 1, TypedValue.COMPLEX_UNIT_SP);
        arabic.setTextDirection(View.TEXT_DIRECTION_RTL);
        arabic.setGravity(Gravity.CENTER);
        arabic.setIncludeFontPadding(false);
        arabic.setMaxLines(1);
        arabic.setShadowLayer(3 * density, 0, density, 0xCC000000);
        stage.addView(arabic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        panel.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView latin = words(R.string.iftar_dua_latin, 12f, TvUiTokens.TEXT_SECONDARY, false);
        latin.setTypeface(latin.getTypeface(), Typeface.ITALIC);
        panel.addView(latin, line(2));
        panel.addView(meaningRule(), line(7));
        panel.addView(words(R.string.iftar_dua_meaning, 12f, TvUiTokens.TEXT_PRIMARY, false), line(5));
        panel.addView(words(R.string.iftar_dua_when, 10f, TvUiTokens.TEXT_SECONDARY, false), line(7));
        // That Maghrib is in, said on the card: the azan is only about to be heard.
        long[] times = PrayerTimes.timesFor(this, PrayerTimes.calendar(this));
        TextView hint = words(R.string.daily_ayah_navigation_hint, 9f, TvUiTokens.TEXT_SECONDARY, false);
        if (azanToCome && times != null && times.length > IftarDua.MAGHRIB) {
            hint.setText(getString(R.string.iftar_dua_time, PrayerTimes.clock(this, times[IftarDua.MAGHRIB])) + "  \u00B7  "
                    + getString(R.string.daily_ayah_navigation_hint));
        }
        panel.addView(hint, line(8));

        close = words(R.string.daily_ayah_close, 11f, TvUiTokens.TEXT_PRIMARY, true);
        close.setTag("iftar.close");
        close.setLetterSpacing(0.08f);
        close.setFocusable(true);
        close.setClickable(true);
        close.setBackground(TvFocusIndicator.createRoundedStateBackground(density, 18f, 0x334C7185,
                TvUiTokens.FOCUS_HALO, 0x55DCE5ED, TvUiTokens.FOCUS_BORDER));
        close.setOnClickListener(v -> finish());
        close.setOnFocusChangeListener((v, focused) -> {
            if (focused) SoundEffects.playNav();
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(88), dp(26));
        closeLp.topMargin = dp(4);
        panel.addView(close, closeLp);

        panel.setFocusable(true);
        panel.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        panel.setDefaultFocusHighlightEnabled(false);
        panel.setFocusedByDefault(true);
        setContentView(panel);
        w.setLayout(dp(WIDTH_DP), dp(HEIGHT_DP));
        Backdrop.watch(panel);
        panel.requestFocus();
        handler.postDelayed(() -> w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON), AWAKE_MS);
        boolean quiet = getIntent().getBooleanExtra(AzanActivity.EXTRA_QUIET, false);
        if (quiet || !recite()) handler.postDelayed(this::callAzan, READING_MS);
    }

    /** The prayer is said: the azan, once, above this card. */
    private void callAzan() {
        if (!azanToCome) return;
        azanToCome = false;
        AzanReceiver.open(getApplicationContext(), IftarDua.MAGHRIB,
                getIntent().getBooleanExtra(AzanActivity.EXTRA_QUIET, false));
    }

    /** Closed early, or left for Home: the azan does not wait any longer. */
    @Override
    public void finish() {
        super.finish();
        stopReciting();
        callAzan();
    }

    /** ARTINYA between two gold rules, as in the verse's reader. */
    private View meaningRule() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = words(R.string.iftar_dua_meaning_label, 9f, 0xFFE3C98B, true);
        label.setLetterSpacing(0.12f);
        label.setPadding(dp(10), 0, dp(10), 0);
        for (int i = 0; i < 3; i++) {
            if (i == 1) {
                row.addView(label);
                continue;
            }
            View rule = new View(this);
            rule.setBackgroundColor(0x66C8A85E);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.max(1, dp(1)), 1f);
            if (i == 0) lp.leftMargin = dp(34);
            else lp.rightMargin = dp(34);
            row.addView(rule, lp);
        }
        return row;
    }

    /** The recitation, once, if the app carries one; the card is whole without it. */
    private boolean recite() {
        try (AssetFileDescriptor file = getAssets().openFd(RECITATION)) {
            AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            player = new MediaPlayer();
            player.setAudioAttributes(attributes);
            player.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            player.prepare();
            audio = getSystemService(AudioManager.class);
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change -> { }).build();
            audio.requestAudioFocus(focus);
            player.setOnCompletionListener(p -> {
                stopReciting();
                handler.postDelayed(this::callAzan, BREATH_MS);
            });
            player.setOnErrorListener((p, what, extra) -> {
                stopReciting();
                handler.postDelayed(this::callAzan, READING_MS);
                return true;
            });
            player.start();
            return true;
        } catch (IOException | RuntimeException none) {
            stopReciting();
            return false;
        }
    }

    private void stopReciting() {
        if (player != null) player.release();
        player = null;
        if (audio != null && focus != null) audio.abandonAudioFocusRequest(focus);
        focus = null;
    }

    /** Down to TUTUP. OK, as the card says, or Back closes it on the key's release, which would otherwise reach the app under it. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (down) close.requestFocus();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_UP) {
            if (down) panel.requestFocus();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A;
        if (ok || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
            if (down && event.getRepeatCount() == 0) {
                pressedHere = true;
            } else if (!down && pressedHere) {
                SoundEffects.playSelect();
                finish();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = true;
    }

    /** Home or another app: the card, and its voice, go. Not on the way in, as the screensaver ends. */
    @Override
    protected void onStop() {
        super.onStop();
        if (shown && !isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        stopReciting();
    }

    private TextView words(int text, float sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(getResources().getFont(R.font.inter), bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setIncludeFontPadding(false);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private LinearLayout.LayoutParams line(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private int dp(float value) {
        return Math.round(value * density);
    }
}
