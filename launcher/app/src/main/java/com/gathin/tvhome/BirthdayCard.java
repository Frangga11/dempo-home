package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * A family birthday: a card in the middle of the screen, each time the TV is turned on that day. Who it is (a
 * man's or a woman's figure), the age, where and when born, and the words the family wrote; a short tune made for
 * Dempo Home plays once. OK goes to the next birthday of the day, if any, and then closes; Back closes.
 * <p>
 * It is a window of its own over whatever is on screen, not a screen Android has to open: Android holds back
 * screens an app opens from the background just as the TV wakes and Home comes up, which put the card seconds
 * after Home. A window shows at once. With Android's "display over other apps" permission it shows over any
 * app; without it, over Home only, when Home is in front. The tune only plays while the card is on screen.
 */
final class BirthdayCard {
    static final String TUNE = "birthday-tune.ogg";
    static final String BACKDROP = SetupActivity.BACKDROP;
    private static final int GOLD = 0xFFE3B865;
    private static final String TAG = "TvHome.Birthday";
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static BirthdayCard current;

    private final List<Family.Member> who = new ArrayList<>();
    private final Context ui;
    private final float density;
    private final Typeface font;
    private final WindowManager manager;
    private final Activity owner;
    private final Frame root;
    private final ImageView backdrop;
    private LinearLayout card;
    private Sparkles sparkles;
    private MediaPlayer tune;
    private AudioFocusRequest focus;
    private int at;
    private boolean leaving;

    // ---- Showing and closing --------------------------------------------------------------------------------

    /** Shows the card for {@code members}. Returns false when no window can be had for it now. */
    static boolean show(Context context, List<Family.Member> members) {
        if (members == null || members.isEmpty()) return false;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            List<Family.Member> copy = new ArrayList<>(members);
            main.post(() -> show(context, copy));
            return true;
        }
        if (current != null) return true;
        Context app = context.getApplicationContext();
        WindowManager wm;
        Activity home = null;
        int type;
        if (CornerNotice.overApps(app)) {
            wm = CornerNotice.managerOverApps(app);
            type = CornerNotice.typeOverApps(app);
        } else {
            home = MainActivity.isForeground() ? MainActivity.getInstance() : null;
            if (home == null || home.getWindow().getDecorView().getWindowToken() == null) return false;
            wm = home.getWindowManager();
            type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        }
        BirthdayCard shown = new BirthdayCard(app, wm, home, members);
        if (!shown.attach(type)) return false;
        current = shown;
        return true;
    }

    /** Settings' preview: one member's card, at any date. */
    static boolean preview(Context context, Family.Member member) {
        List<Family.Member> one = new ArrayList<>();
        if (member != null) one.add(member);
        return show(context, one);
    }

    /** Whether the card is on screen. */
    static boolean showing() {
        return current != null;
    }

    /** Takes the card away at once (the screen went off), with its tune. */
    static void dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(BirthdayCard::dismiss);
            return;
        }
        if (current != null) current.remove();
    }

    /** Home leaves the screen: a card living in Home's own window goes with it, and shows again next time. */
    static void homeHidden(Activity home) {
        if (current != null && current.owner == home) current.remove();
    }

    /** The service whose window this card may be in has stopped. */
    static void hostGone() {
        if (current != null && current.owner == null) current.remove();
    }

    // ---- For the tests ----------------------------------------------------------------------------------------

    static View windowForTests() {
        return current == null ? null : current.root;
    }

    static boolean backdropReadyForTests() {
        return current != null && current.backdrop.getDrawable() != null;
    }

    static boolean tunePlayingForTests() {
        return current != null && current.tune != null;
    }

    // ---- The window ------------------------------------------------------------------------------------------

    private BirthdayCard(Context app, WindowManager wm, Activity home, List<Family.Member> members) {
        who.addAll(members);
        manager = wm;
        owner = home;
        ui = home != null ? home : new ContextThemeWrapper(LocaleContext.wrap(app), R.style.Theme_TvHome);
        density = ui.getResources().getDisplayMetrics().density;
        font = ui.getResources().getFont(R.font.inter);
        root = new Frame(ui);
        root.setBackgroundColor(0xFF0B1016);
        backdrop = new ImageView(ui);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0.35f);
        root.addView(backdrop, match());
        View veil = new View(ui);
        veil.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x990B1016, 0x660B1016, 0xCC0B1016}));
        root.addView(veil, match());
    }

    private boolean attach(int type) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, type,
                // The remote's while it shows: OK and Back are the card's, not the app's behind it.
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE);
        p.setTitle("Dempo Home birthday");
        p.windowAnimations = 0;
        if (owner != null) p.token = owner.getWindow().getDecorView().getWindowToken();
        show(0, false);
        try {
            manager.addView(root, p);
        } catch (RuntimeException refused) {
            Log.w(TAG, "birthday card not shown: " + refused.getMessage());
            return false;
        }
        if (animate()) {
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(220).start();
            card.setAlpha(0f);
            card.setScaleX(0.94f);
            card.setScaleY(0.94f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420).setStartDelay(60)
                    .setInterpolator(new OvershootInterpolator(1.1f)).start();
        }
        loadBackdrop();
        if (Family.music(ui)) playTune();
        return true;
    }

    /** OK: the next birthday of the day, or the end. */
    private void next() {
        if (leaving) return;
        if (at < who.size() - 1) show(at + 1, animate());
        else close();
    }

    /** OK on the last card, or Back: the card fades as the tune fades, then the window goes. */
    private void close() {
        if (leaving) return;
        leaving = true;
        fadeTune(300);
        if (!animate()) {
            remove();
            return;
        }
        card.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(200).setStartDelay(0)
                .setInterpolator(new DecelerateInterpolator()).start();
        root.animate().alpha(0f).setDuration(240).setStartDelay(80).withEndAction(this::remove).start();
    }

    private void remove() {
        if (current == this) current = null;
        leaving = true;
        stopTune();
        if (sparkles != null) sparkles.stop();
        root.animate().cancel();
        try {
            manager.removeViewImmediate(root);
        } catch (RuntimeException alreadyGone) {
            // Its window went with Home.
        }
        backdrop.setImageDrawable(null);
    }

    private boolean animate() {
        return ValueAnimator.areAnimatorsEnabled() && !Config.isReducedMotion(ui);
    }

    // ---- The card ----------------------------------------------------------------------------------------------

    private void show(int index, boolean crossfade) {
        if (crossfade && card != null) {
            LinearLayout old = card;
            old.animate().alpha(0f).setDuration(140).withEndAction(() -> {
                build(index);
                card.setAlpha(0f);
                card.animate().alpha(1f).setDuration(200).start();
                root.removeView(old);
            }).start();
            return;
        }
        if (card != null) root.removeView(card);
        build(index);
    }

    private void build(int index) {
        at = index;
        if (sparkles != null) sparkles.stop();
        Family.Member m = who.get(index);
        card = new LinearLayout(ui);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(36), dp(26), dp(36), dp(26));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0161C24);
        bg.setCornerRadius(dp(30));
        bg.setStroke(dp(2), 0xC8E3B865);
        card.setBackground(bg);

        FrameLayout top = new FrameLayout(ui);
        sparkles = new Sparkles(ui);
        top.addView(sparkles, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(124)));
        FrameLayout ring = new FrameLayout(ui);
        GradientDrawable gold = new GradientDrawable();
        gold.setShape(GradientDrawable.OVAL);
        gold.setColor(GOLD);
        ring.setBackground(gold);
        ImageView face = new ImageView(ui);
        face.setImageResource(m.isWoman() ? R.drawable.ic_family_woman : R.drawable.ic_family_man);
        face.setContentDescription(ui.getString(m.isWoman() ? R.string.family_woman : R.string.family_man));
        ring.addView(face, new FrameLayout.LayoutParams(dp(104), dp(104), Gravity.CENTER));
        top.addView(ring, new FrameLayout.LayoutParams(dp(114), dp(114), Gravity.CENTER));
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(124)));

        TextView hello = text(ui.getString(R.string.birthday_greeting), 15, GOLD, Typeface.BOLD);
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
                ? ui.getString(R.string.birthday_born_in, m.place, Family.date(ui, m))
                : ui.getString(R.string.birthday_born, Family.date(ui, m));
        TextView facts = text((age > 0 ? ui.getString(R.string.birthday_age, age) + "  ·  " : "") + born,
                15, 0xCCFFFFFF, Typeface.NORMAL);
        facts.setPadding(0, dp(8), 0, 0);
        card.addView(facts);
        View line = new View(ui);
        line.setBackgroundColor(0x2EFFFFFF);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(420), dp(1));
        llp.topMargin = dp(18);
        llp.bottomMargin = dp(16);
        card.addView(line, llp);
        TextView words = text(m.message != null ? m.message : ui.getString(R.string.birthday_default_message),
                18, 0xEEFFFFFF, Typeface.NORMAL);
        words.setLineSpacing(0, 1.25f);
        words.setTag("birthday_message");
        card.addView(words, new LinearLayout.LayoutParams(dp(520), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout foot = new LinearLayout(ui);
        foot.setGravity(Gravity.CENTER);
        TextView ok = text(ui.getString(index < who.size() - 1 ? R.string.birthday_next : R.string.key_ok), 16,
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
        foot.addView(ok, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        if (who.size() > 1) {
            TextView count = text(ui.getString(R.string.birthday_count, index + 1, who.size()), 13, 0x99FFFFFF,
                    Typeface.NORMAL);
            count.setPadding(dp(16), 0, 0, 0);
            foot.addView(count);
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(22);
        card.addView(foot, flp);

        root.addView(card, new FrameLayout.LayoutParams(dp(640), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        ok.requestFocus();
        ok.post(ok::requestFocus);
        if (animate()) sparkles.start();
    }

    /** The window's root: OK and Back belong to the card, wherever the cursor is. */
    private final class Frame extends FrameLayout {
        Frame(Context c) {
            super(c);
            setFocusable(false);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent e) {
            int code = e.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                if (e.getAction() == KeyEvent.ACTION_UP) close();
                return true;
            }
            View focused = findFocus();
            if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER) && focused == null) {
                if (e.getAction() == KeyEvent.ACTION_UP) next();
                return true;
            }
            if (super.dispatchKeyEvent(e)) return true;
            // The arrows have nowhere else to go: the cursor stays on OK.
            return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
        }
    }

    // ---- The tune --------------------------------------------------------------------------------------------

    /** The tune, once, at the TV's media volume; other sound is lowered for it, and comes back after. */
    private void playTune() {
        try (AssetFileDescriptor fd = ui.getAssets().openFd(TUNE)) {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            player.setVolume(0.8f, 0.8f);
            player.setOnCompletionListener(done -> {
                if (tune == done) stopTune();
            });
            player.setOnErrorListener((broken, what, extra) -> {
                if (tune == broken) stopTune();
                return true;
            });
            player.setOnPreparedListener(ready -> {
                if (tune != ready || leaving) return;
                requestAudio();
                ready.start();
            });
            tune = player;
            player.prepareAsync();
        } catch (Exception unavailable) {
            Log.w(TAG, "tune unavailable: " + unavailable.getMessage());
            stopTune();
        }
    }

    private void requestAudio() {
        AudioManager audio = ui.getSystemService(AudioManager.class);
        if (audio == null) return;
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .build();
        audio.requestAudioFocus(focus);
    }

    /** Lowers the tune to silence over {@code ms}, then stops it. */
    private void fadeTune(long ms) {
        MediaPlayer playing = tune;
        if (playing == null) return;
        ValueAnimator fade = ValueAnimator.ofFloat(0.8f, 0f);
        fade.setDuration(ms);
        fade.addUpdateListener(a -> {
            if (tune != playing) return;
            float v = (float) a.getAnimatedValue();
            try {
                playing.setVolume(v, v);
            } catch (IllegalStateException released) {
                // Already stopped.
            }
        });
        fade.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (tune == playing) stopTune();
            }
        });
        fade.start();
    }

    private void stopTune() {
        MediaPlayer playing = tune;
        tune = null;
        if (playing != null) {
            try {
                playing.release();
            } catch (RuntimeException ignored) {
                // Released already.
            }
        }
        if (focus != null) {
            AudioManager audio = ui.getSystemService(AudioManager.class);
            if (audio != null) audio.abandonAudioFocusRequest(focus);
            focus = null;
        }
    }

    // ---- Pieces ----------------------------------------------------------------------------------------------

    private void loadBackdrop() {
        new Thread(() -> {
            Bitmap photo = null;
            try (java.io.InputStream in = ui.getAssets().open(BACKDROP)) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                o.inSampleSize = 2;
                photo = BitmapFactory.decodeStream(in, null, o);
            } catch (Exception | OutOfMemoryError ignored) {
                // The dark background alone is fine.
            }
            final Bitmap shown = photo;
            if (shown != null) main.post(() -> {
                if (current == this && !leaving) backdrop.setImageBitmap(shown);
            });
        }, "birthday-backdrop").start();
    }

    private TextView text(String s, float sp, int color, int style) {
        TextView t = new TextView(ui);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font, style);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private static FrameLayout.LayoutParams match() {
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
