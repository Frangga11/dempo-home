package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * A family birthday: a card in the middle of the screen, before Home, each time the TV is turned on that day.
 * Who it is (a man's or a woman's figure), the age, where and when born, and the words the family wrote. A short
 * tune made for Dempo Home plays once. OK goes to the next birthday of the day, if any, and then closes;
 * Back closes. Behind it: the Gunung Dempo photo, darkened, so the card is the only thing to read.
 */
public class BirthdayActivity extends Activity {
    /** Settings' preview: one member, at any date. */
    static final String EXTRA_PREVIEW = "preview_id";
    static final String TUNE = "birthday-tune.ogg";
    private static final int GOLD = 0xFFE3B865;

    private final List<Family.Member> who = new ArrayList<>();
    private int at;
    private float density;
    private Typeface font;
    private FrameLayout root;
    private LinearLayout card;
    private ImageView backdrop;
    private MediaPlayer tune;
    private Sparkles sparkles;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        density = getResources().getDisplayMetrics().density;
        font = getResources().getFont(R.font.inter);
        String preview = getIntent().getStringExtra(EXTRA_PREVIEW);
        if (preview != null) {
            Family.Member m = Family.get(this, preview);
            if (m != null) who.add(m);
        } else {
            who.addAll(Family.birthdaysOn(this, Calendar.getInstance()));
        }
        if (who.isEmpty()) {
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B1016);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0.35f);
        root.addView(backdrop, match());
        View veil = new View(this);
        veil.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x990B1016, 0x660B1016, 0xCC0B1016}));
        root.addView(veil, match());
        setContentView(root);
        SoundEffects.watch(this);
        loadBackdrop();
        show(0);
        if (Family.music(this)) playTune();
    }

    private void show(int index) {
        at = index;
        if (card != null) root.removeView(card);
        Family.Member m = who.get(index);
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(36), dp(26), dp(36), dp(26));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0161C24);
        bg.setCornerRadius(dp(30));
        bg.setStroke(dp(2), 0xC8E3B865);
        card.setBackground(bg);

        FrameLayout top = new FrameLayout(this);
        sparkles = new Sparkles(this);
        top.addView(sparkles, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(124)));
        FrameLayout ring = new FrameLayout(this);
        GradientDrawable gold = new GradientDrawable();
        gold.setShape(GradientDrawable.OVAL);
        gold.setColor(GOLD);
        ring.setBackground(gold);
        ImageView face = new ImageView(this);
        face.setImageResource(m.isWoman() ? R.drawable.ic_family_woman : R.drawable.ic_family_man);
        face.setContentDescription(getString(m.isWoman() ? R.string.family_woman : R.string.family_man));
        ring.addView(face, new FrameLayout.LayoutParams(dp(104), dp(104), Gravity.CENTER));
        top.addView(ring, new FrameLayout.LayoutParams(dp(114), dp(114), Gravity.CENTER));
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(124)));

        TextView hello = text(getString(R.string.birthday_greeting), 15, GOLD, Typeface.BOLD);
        hello.setLetterSpacing(0.12f);
        hello.setPadding(0, dp(12), 0, 0);
        card.addView(hello);
        TextView name = text(m.name, 34, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        name.setPadding(0, dp(6), 0, 0);
        name.setTag("birthday_name");
        card.addView(name);
        Calendar today = Calendar.getInstance();
        int age = Family.age(m, today);
        String born = m.place != null
                ? getString(R.string.birthday_born_in, m.place, Family.date(this, m))
                : getString(R.string.birthday_born, Family.date(this, m));
        TextView facts = text((age > 0 ? getString(R.string.birthday_age, age) + "  ·  " : "") + born,
                15, 0xCCFFFFFF, Typeface.NORMAL);
        facts.setPadding(0, dp(8), 0, 0);
        card.addView(facts);
        View line = new View(this);
        line.setBackgroundColor(0x2EFFFFFF);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(420), dp(1));
        llp.topMargin = dp(18);
        llp.bottomMargin = dp(16);
        card.addView(line, llp);
        TextView words = text(m.message != null ? m.message : getString(R.string.birthday_default_message),
                18, 0xEEFFFFFF, Typeface.NORMAL);
        words.setLineSpacing(0, 1.25f);
        words.setTag("birthday_message");
        card.addView(words, new LinearLayout.LayoutParams(dp(520), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER);
        TextView ok = text(getString(index < who.size() - 1 ? R.string.birthday_next : R.string.key_ok), 16,
                TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        ok.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF14202A, TvUiTokens.TEXT_PRIMARY}));
        ok.setGravity(Gravity.CENTER);
        ok.setMinWidth(dp(150));
        ok.setPadding(dp(24), 0, dp(24), 0);
        ok.setFocusable(true);
        ok.setClickable(true);
        ok.setTag("birthday_ok");
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = new GradientDrawable();
        on.setColor(0xFFF4F8FB);
        on.setCornerRadius(dp(22));
        on.setStroke(dp(2), TvUiTokens.SETTINGS_CURSOR);
        GradientDrawable off = new GradientDrawable();
        off.setColor(0x26FFFFFF);
        off.setCornerRadius(dp(22));
        states.addState(new int[]{android.R.attr.state_focused}, on);
        states.addState(new int[]{}, off);
        ok.setBackground(states);
        ok.setOnClickListener(v -> next());
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        foot.addView(ok, olp);
        if (who.size() > 1) {
            TextView count = text(getString(R.string.birthday_count, index + 1, who.size()), 13, 0x99FFFFFF,
                    Typeface.NORMAL);
            count.setPadding(dp(16), 0, 0, 0);
            foot.addView(count);
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(22);
        card.addView(foot, flp);

        root.addView(card, new FrameLayout.LayoutParams(dp(640), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        ok.post(ok::requestFocus);
        if (ValueAnimator.areAnimatorsEnabled() && !Config.isReducedMotion(this)) {
            card.setAlpha(0f);
            card.setScaleX(0.94f);
            card.setScaleY(0.94f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
            sparkles.start();
        }
    }

    private void next() {
        if (at < who.size() - 1) show(at + 1);
        else finish();
    }

    @Override
    public void onBackPressed() {
        finish();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // The remote's OK, wherever the cursor is, means "seen".
        if (e.getAction() == KeyEvent.ACTION_UP && (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER
                || e.getKeyCode() == KeyEvent.KEYCODE_ENTER) && getCurrentFocus() == null) {
            next();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onDestroy() {
        if (tune != null) {
            tune.release();
            tune = null;
        }
        if (sparkles != null) sparkles.stop();
        if (backdrop != null) backdrop.setImageDrawable(null);
        super.onDestroy();
    }

    /** The tune, once, quietly over whatever volume the TV is at. */
    private void playTune() {
        try (AssetFileDescriptor fd = getAssets().openFd(TUNE)) {
            tune = new MediaPlayer();
            tune.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            tune.setVolume(0.8f, 0.8f);
            tune.setOnCompletionListener(done -> {
                done.release();
                if (tune == done) tune = null;
            });
            tune.setOnPreparedListener(MediaPlayer::start);
            tune.prepareAsync();
        } catch (Exception unavailable) {
            tune = null;
        }
    }

    private void loadBackdrop() {
        new Thread(() -> {
            Bitmap photo = null;
            try (java.io.InputStream in = getAssets().open(SetupActivity.BACKDROP)) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                o.inSampleSize = 2;
                photo = BitmapFactory.decodeStream(in, null, o);
            } catch (Exception | OutOfMemoryError ignored) {
                // The dark background alone is fine.
            }
            final Bitmap shown = photo;
            if (shown != null) runOnUiThread(() -> {
                if (!isDestroyed()) backdrop.setImageBitmap(shown);
            });
        }, "birthday-backdrop").start();
    }

    /** Whether the photo is on screen; for the tests. */
    boolean backdropReady() {
        return backdrop != null && backdrop.getDrawable() != null;
    }

    private TextView text(String s, float sp, int color, int style) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font, style);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    /** Small gold, white and blue lights around the figure that slowly twinkle. */
    private static final class Sparkles extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] x = new float[34], y = new float[34], r = new float[34], phase = new float[34];
        private final int[] colour = new int[34];
        private ValueAnimator clock;
        private float t;

        Sparkles(Context c) {
            super(c);
            Random random = new Random(7);
            int[] palette = {0xFFE3B865, 0xFFF4F6F8, 0xFF7FD0E6};
            for (int i = 0; i < x.length; i++) {
                x[i] = random.nextFloat();
                y[i] = random.nextFloat();
                r[i] = 1.6f + random.nextFloat() * 2.4f;
                phase[i] = random.nextFloat() * 6.28f;
                colour[i] = palette[i % palette.length];
            }
        }

        void start() {
            clock = ValueAnimator.ofFloat(0f, 6.28f);
            clock.setDuration(4000);
            clock.setRepeatCount(ValueAnimator.INFINITE);
            clock.setInterpolator(new android.view.animation.LinearInterpolator());
            clock.addUpdateListener(a -> {
                t = (float) a.getAnimatedValue();
                invalidate();
            });
            clock.start();
        }

        void stop() {
            if (clock != null) clock.cancel();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
            float cx = w / 2f, keep = 66 * d;
            for (int i = 0; i < x.length; i++) {
                float px = x[i] * w, py = y[i] * h;
                if (Math.abs(px - cx) < keep) continue; // clear of the figure
                paint.setColor(colour[i]);
                paint.setAlpha((int) (150 + 105 * Math.sin(t + phase[i])));
                canvas.drawCircle(px, py, r[i] * d, paint);
            }
        }
    }
}
