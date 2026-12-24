package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.DateFormat;
import java.util.Date;

/**
 * The azan, as a floating glass card at the top of the screen over whatever was on (the app or Home stays
 * in view behind it, blurred through the card where the TV can blur). Video and music pause because the
 * azan takes the sound (audio focus). When it ends, or on Back, it closes and the app
 * underneath is where it was.
 */
public class AzanActivity extends Activity {
    // 0.843 total linear scale targets approximately 12% of screen area from the prior photo-based area estimate.
    // Keep the window anchor and top offset independent so the popup does not move.
    private static final float CARD_SCALE = 0.843f;
    /** Show the reminder without any sound. */
    static final String EXTRA_QUIET = "quiet";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private CardSound player;
    private float density;
    private TextView hint;
    /** True once the card has been on screen: until then a stop is the screensaver going, not the owner. */
    private boolean shown;
    /** A Back or OK pressed on this card, whose release may close it. */
    private boolean pressedHere;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Over the screensaver too: turn the screen on and come in front of it.
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        density = getResources().getDisplayMetrics().density;
        int prayer = getIntent().getIntExtra("prayer", 4);
        Typeface outfit = getResources().getFont(R.font.inter);
        Typeface amiri = getResources().getFont(R.font.amiri_quran);

        // A floating card at the top of the screen; the app or Home behind it stays in view.
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        w.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.y = dp(40);
        w.setAttributes(lp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(cardDp(30), cardDp(20), cardDp(34), cardDp(20));
        // Match the approved Waktu Sholat popup material exactly: shared blurred Backdrop fill,
        // the same veil, and the same 20dp glass rim. No popup-specific opaque tint.
        card.setBackground(new GlassDrawable(card, 20 * density * CARD_SCALE, density, null, 0.5f));
        GradientDrawable focusOutline = new GradientDrawable();
        focusOutline.setColor(0x00000000);
        focusOutline.setCornerRadius(cardDp(20));
        focusOutline.setStroke(Math.max(1, cardDp(1.5f)), 0x80DCE5ED);
        card.setForeground(focusOutline);
        card.setClipToOutline(true);
        card.setElevation(cardDp(16));

        TextView takbir = text("ٱللَّهُ أَكْبَرُ", amiri, 40, 0xFFF5D489, 400);
        card.addView(takbir);
        View line = new View(this);
        line.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Math.max(1, cardDp(1)), cardDp(70));
        llp.leftMargin = cardDp(26);
        llp.rightMargin = cardDp(26);
        card.addView(line, llp);

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        String town = Location.prefs(this).getString("now_town", "");
        String azanWord = AppLanguage.strAzanPopupTitle(this);
        TextView label = text(town.isEmpty() ? azanWord : azanWord + "  ·  " + town.toUpperCase(java.util.Locale.ROOT), outfit, 12, 0xB3FFFFFF, 600);
        label.setLetterSpacing(0.22f);
        label.setGravity(Gravity.START);
        words.addView(label);
        String when = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date());
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.BOTTOM);
        nameRow.setPadding(0, cardDp(2), 0, cardDp(2));

        String[] pNames = AppLanguage.getPrayerNames(this);
        int validPrayerIdx = Math.max(0, Math.min(prayer, pNames.length - 1));
        TextView name = text(pNames[validPrayerIdx], outfit, 28, 0xFFFFFFFF, 500);
        name.setSingleLine(true);
        nameRow.addView(name);
        TextView time = text(when, outfit, 20, 0xCCFFFFFF, 300);
        time.setSingleLine(true);
        time.setPadding(cardDp(14), 0, 0, cardDp(3));
        nameRow.addView(time);
        words.addView(nameRow);
        hint = text(AppLanguage.strAzanPopupHint(this), outfit, 12, 0x99FFFFFF, 400);
        hint.setGravity(Gravity.START);
        words.addView(hint);
        card.addView(words);
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(v -> finish());
        card.setOnFocusChangeListener((view, hasFocus) -> {
            focusOutline.setStroke(Math.max(1, cardDp(hasFocus ? 2f : 1.5f)),
                    hasFocus ? TvUiTokens.FOCUS_BORDER : 0x80DCE5ED);
            focusOutline.invalidateSelf();
        });

        // Attach the card first, then register it to redraw with the shared Home backdrop.
        setContentView(card);
        SoundEffects.watch(this);
        // Backdrop maps the same blurred Home wallpaper into this floating Activity window.
        Backdrop.watch(card);
        card.requestFocus();

        String soundChoice = getIntent().getBooleanExtra(EXTRA_QUIET, false)
                ? Azan.SOUND_SILENT : Azan.getSoundChoice(this);
        if (Azan.SOUND_SILENT.equals(soundChoice)) {
            hint.setText(AppLanguage.strAzanPopupSilentHint(this));
            handler.postDelayed(this::finish, 15_000);
        } else if (Azan.SOUND_CHIME.equals(soundChoice)) {
            hint.setText(AppLanguage.strAzanPopupChimeHint(this));
            playChime();
        } else {
            File file = Azan.recording(this, soundChoice);
            if (file == null) {
                hint.setText(AppLanguage.strAzanPopupDownloadingHint(this, Azan.soundLabel(this, soundChoice)));
                Azan.fetch(this, soundChoice);
                playChime();
                handler.postDelayed(this::finish, 8000);
                return;
            }
            play(file, soundChoice);
        }
    }

    private void playChime() {
        player = new CardSound(this, "chime");
        android.content.res.Resources resources = getApplicationContext().getResources();
        player.play(p -> {
            try (android.content.res.AssetFileDescriptor chime = resources.openRawResourceFd(R.raw.ps5_confirm)) {
                p.setDataSource(chime.getFileDescriptor(), chime.getStartOffset(), chime.getLength());
            }
        }, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, AudioAttributes.CONTENT_TYPE_SONIFICATION,
                () -> handler.postDelayed(this::finish, 5000), () -> handler.postDelayed(this::finish, 8000));
    }

    private void play(File file, String soundChoice) {
        player = new CardSound(this, "azan " + soundChoice);
        // Transient focus: Spotify and video players pause now and carry on when the azan is over.
        player.play(p -> p.setDataSource(file.getPath()), AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                AudioAttributes.CONTENT_TYPE_SPEECH, this::finish, () -> recordingFailed(soundChoice));
    }

    /**
     * The kept recording would not play: it is thrown away and fetched again, and this time the chime is
     * heard, with the card saying why, instead of the card closing in silence.
     */
    private void recordingFailed(String soundChoice) {
        android.util.Log.w("TvHome.Azan", "recording would not play: " + soundChoice);
        if (player != null) player.close();
        Azan.forget(this, soundChoice);
        Azan.fetch(this, soundChoice);
        if (hint != null) hint.setText(AppLanguage.strAzanPopupDownloadingHint(this, Azan.soundLabel(this, soundChoice)));
        playChime();
    }

    /**
     * Back or OK silences and hides the card the moment it is pressed. The window itself goes when the
     * key is released: gone sooner, the release would reach the app underneath and act there as Back.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_ESCAPE
                && code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER
                && code != KeyEvent.KEYCODE_NUMPAD_ENTER) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_UP) {
            // Only the release of a press made here: the OK that started the test from the prayer popup is
            // released on this card, and closed it at once, silencing the azan before it was heard.
            if (pressedHere) finish();
            return true;
        } else if (event.getRepeatCount() == 0) {
            pressedHere = true;
            // Hidden, but the window keeps the remote: hiding the window itself handed the rest of the press
            // (its repeats and release) to Home, which took it as Back and emptied the screen.
            View content = findViewById(android.R.id.content);
            if (content != null) content.setAlpha(0f);
            if (player != null) player.mute();
            handler.postDelayed(this::finish, 1_000); // In case the release never comes.
        }
        return true;
    }

    /** The notification that can also open this card must not bring it back once it has been closed. */
    @Override
    public void finish() {
        Azan.cancelNotification(this);
        if (player != null) player.close();
        super.finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = true;
    }

    /**
     * Left in any way (Home, another app): the azan stops with it. Not before it has been shown, though:
     * started while the screensaver was ending, it is stopped once on the way in, and must keep playing.
     */
    @Override
    protected void onStop() {
        super.onStop();
        if (shown && !isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (player != null) player.close();
    }

    private TextView text(String s, Typeface font, float sp, int color, int weight) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(font);
        t.setTextSize(sp * CARD_SCALE);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (font != null) t.setFontVariationSettings("'wght' " + weight);
        return t;
    }

    private int cardDp(float v) {
        return Math.max(1, Math.round(v * density * CARD_SCALE));
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
