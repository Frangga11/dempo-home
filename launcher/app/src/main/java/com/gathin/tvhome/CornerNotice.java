package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Small cards in the top-right corner over whatever is on screen: "Maghrib in 5 minutes", "Watch time is almost
 * up". They never take the remote (the show goes on being controlled as before) and leave by themselves after
 * {@link #SHOWN_MS}. Each is one line, a capsule as tall as Home's, in the free strip above the Wi-Fi and mic
 * capsules, their right edge on Home's own margin, so nothing on Home is covered. When a second card comes while one is showing, the first slides left by its width
 * and a gap, so both read in full; when one leaves, the other slides back to the corner.
 * <p>
 * Over other apps this needs Android's "display over other apps" permission, which Dempo Home turns on through
 * the TV's debugging service (Android TV seldom has a page for it). Without it the cards show only over Home.
 */
final class CornerNotice {
    static final long SHOWN_MS = 10_000L;
    /** A capsule's height, the gap between two, Home's right margin, and the top: above the Wi-Fi and mic row. */
    static final int HEIGHT_DP = 30, GAP_DP = 8, RIGHT_DP = 30, TOP_DP = 6;
    /** Lowered, for a TV whose picture runs past the edge of its screen: level with Home's Wi-Fi capsule. */
    static final int LOWERED_TOP_DP = 41;
    static final String PREFS = "corner_prefs", KEY_LOWERED = "lowered", KEY_CHECKED = "checked";
    /** Room for two capsules side by side; it takes no touch, so what is empty of it stands in no one's way. */
    static final int ROOM_DP = 720;
    /** One card per kind: the watch timer and the prayer reminder. */
    static final String WATCH_TIMER = "watch_timer", PRAYER_SOON = "prayer_soon";
    private static final String TAG = "TvHome.Corner";

    /**
     * Some TVs enlarge a stick's or box's picture past the edge of the screen (overscan), and Android has no way
     * to know. The person tells it once, from the reminder's test (see {@link CornerNoticeCheck}): the capsule
     * then shows level with Home's Wi-Fi capsule, where Home itself is seen whole, and Wi-Fi and mic step aside.
     */
    static boolean lowered(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LOWERED, false);
    }

    static void setLowered(Context context, boolean lowered) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_LOWERED, lowered).apply();
        clear();
    }

    static boolean checked(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CHECKED, false);
    }

    static void setChecked(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CHECKED, true).apply();
    }

    /** Whether a capsule is where Home's Wi-Fi and mic are, so Home hides those two for as long. */
    static boolean overHomeCorner() {
        return window != null && low;
    }

    private static boolean low;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static WindowManager manager;
    private static FrameLayout window;
    private static Activity owner;
    private static final List<View> cards = new ArrayList<>();

    private CornerNotice() { }

    /**
     * Whether cards can show over other apps: with Android's permission for it, or through the Home button
     * service, which may show its own windows without that permission. So turning the Home button on is enough.
     */
    static boolean overApps(Context context) {
        return permitted(context) || HomeKeyService.host() != null;
    }

    /** Android's own "display over other apps" permission. */
    static boolean permitted(Context context) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context);
    }

    /** The window manager that shows a card over other apps; ask {@link #overApps} first. */
    static WindowManager managerOverApps(Context app) {
        Context service = permitted(app) ? null : HomeKeyService.host();
        return (service != null ? service : app).getSystemService(WindowManager.class);
    }

    static int typeOverApps(Context app) {
        if (!permitted(app)) return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    /** The Home button service stops, and Android takes its windows away: forget the ones that were its. */
    static void hostGone(Context app) {
        if (permitted(app)) return;
        if (owner == null) clear();
        BirthdayCard.hostGone();
    }

    /**
     * Shows a card. Returns false when it could not be shown at all (no permission and Home not in front), so
     * the caller can fall back.
     */
    static boolean show(Context context, String kind, int icon, String words) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(() -> show(context, kind, icon, words));
            return true;
        }
        if (!attach(context)) return false;
        View old = find(kind);
        if (old != null) {
            // The same kind again: new words in place, a fresh ten seconds.
            fill(old, icon, words);
            window.post(() -> arrange(true));
            main.removeCallbacksAndMessages(old);
            main.postAtTime(() -> leave(old), old, android.os.SystemClock.uptimeMillis() + SHOWN_MS);
            return true;
        }
        View card = card(window.getContext(), kind, icon, words);
        cards.add(card);
        window.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                px(window.getContext(), HEIGHT_DP), Gravity.TOP | Gravity.END));
        card.setAlpha(0f);
        card.setTranslationY(-px(window.getContext(), 12));
        card.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        arrange(true);
        main.postAtTime(() -> leave(card), card, android.os.SystemClock.uptimeMillis() + SHOWN_MS);
        Log.i(TAG, "shown: " + kind + (owner != null ? " (over Home only)" : ""));
        return true;
    }

    /** Home leaves the screen: cards that live in Home's own window go with it. */
    static void homeHidden(Activity home) {
        if (owner != home) return;
        clear();
    }

    /** Whether a card of this kind is on screen; for the tests. */
    static boolean showing(String kind) {
        return find(kind) != null;
    }

    /** The card of this kind, or null; for the tests. */
    static View card(String kind) {
        return find(kind);
    }

    /** The corner's window, or null; for the tests' pictures. */
    static View windowForTests() {
        return window;
    }

    /** Takes every card away now. */
    static void clear() {
        for (View c : cards) main.removeCallbacksAndMessages(c);
        cards.clear();
        detach();
    }

    // ---- The window -----------------------------------------------------------------------------------------

    private static boolean attach(Context context) {
        if (window != null) return true;
        Context app = context.getApplicationContext();
        WindowManager.LayoutParams p;
        WindowManager wm;
        Activity home = null;
        if (overApps(app)) {
            wm = managerOverApps(app);
            p = params(typeOverApps(app));
        } else {
            home = MainActivity.isForeground() ? MainActivity.getInstance() : null;
            if (home == null) return false;
            wm = home.getWindowManager();
            p = params(WindowManager.LayoutParams.TYPE_APPLICATION_PANEL);
            p.token = home.getWindow().getDecorView().getWindowToken();
            if (p.token == null) return false;
        }
        Context ui = home != null ? home : new android.view.ContextThemeWrapper(app, R.style.Theme_TvHome);
        FrameLayout frame = new FrameLayout(ui);
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        p.width = px(ui, ROOM_DP);
        p.x = px(ui, RIGHT_DP);
        boolean down = lowered(app);
        p.y = px(ui, down ? LOWERED_TOP_DP : TOP_DP);
        // Lowered, a second capsule goes under the first: beside it is Home's navigation.
        p.height = px(ui, down ? 2 * HEIGHT_DP + GAP_DP : HEIGHT_DP);
        try {
            wm.addView(frame, p);
        } catch (RuntimeException refused) {
            Log.w(TAG, "corner card not shown: " + refused.getMessage());
            return false;
        }
        manager = wm;
        window = frame;
        owner = home;
        low = down;
        MainActivity.cornerChanged();
        return true;
    }

    private static WindowManager.LayoutParams params(int type) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, type,
                // Never the remote's: no focus, no touch, so keys keep going to the app being watched.
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.END;
        p.setTitle("Dempo Home corner");
        return p;
    }

    private static void detach() {
        if (window != null && manager != null) {
            try {
                manager.removeViewImmediate(window);
            } catch (RuntimeException alreadyGone) {
                // Its window went with Home.
            }
        }
        window = null;
        manager = null;
        owner = null;
        low = false;
        MainActivity.cornerChanged();
    }

    // ---- Cards -----------------------------------------------------------------------------------------------

    /** The newest card in the corner, each older one a card's width and a gap further left (lowered: under it). */
    private static void arrange(boolean animate) {
        if (window == null) return;
        int gap = px(window.getContext(), GAP_DP);
        float x = 0f, y = 0f;
        for (int i = cards.size() - 1; i >= 0; i--) {
            View c = cards.get(i);
            if (animate) {
                c.animate().translationX(x).translationY(y).setDuration(320).setInterpolator(new DecelerateInterpolator(1.6f)).start();
            } else {
                c.setTranslationX(x);
                c.setTranslationY(y);
            }
            if (low) y += px(window.getContext(), HEIGHT_DP) + gap;
            else x -= width(c) + gap;
        }
    }

    private static void leave(View card) {
        if (!cards.contains(card)) return;
        card.animate().alpha(0f).translationY(-px(card.getContext(), 8)).setDuration(240).withEndAction(() -> {
            cards.remove(card);
            if (window != null) window.removeView(card);
            if (cards.isEmpty()) detach();
            else arrange(true);
        }).start();
    }

    private static View find(String kind) {
        for (View c : cards) if (kind.equals(c.getTag())) return c;
        return null;
    }

    /** The capsule's own width, laid out yet or not. */
    private static int width(View card) {
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        card.measure(any, View.MeasureSpec.makeMeasureSpec(px(card.getContext(), HEIGHT_DP), View.MeasureSpec.EXACTLY));
        return card.getMeasuredWidth();
    }

    private static View card(Context ctx, String kind, int icon, String words) {
        TextView card = new TextView(ctx);
        card.setTag(kind);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setSingleLine(true);
        card.setIncludeFontPadding(false);
        card.setTypeface(ctx.getResources().getFont(R.font.inter), Typeface.BOLD);
        card.setTextSize(low ? 11.5f : 12.5f);
        card.setTextColor(TvUiTokens.TEXT_PRIMARY);
        card.setPadding(px(ctx, 12), 0, px(ctx, 14), 0);
        card.setCompoundDrawablePadding(px(ctx, 7));
        // Dark whatever is behind it: over a film there is no Home wallpaper for glass to show.
        android.graphics.drawable.GradientDrawable dark = new android.graphics.drawable.GradientDrawable();
        dark.setColor(0xE61A222B);
        dark.setCornerRadius(px(ctx, HEIGHT_DP) / 2f);
        dark.setStroke(px(ctx, 1), 0x8CDCE5ED);
        card.setBackground(dark);
        fill(card, icon, words);
        return card;
    }

    private static void fill(View card, int icon, String words) {
        TextView text = (TextView) card;
        android.graphics.drawable.Drawable glyph = card.getContext().getDrawable(icon).mutate();
        glyph.setTint(HomeRamadan.GOLD);
        glyph.setBounds(0, 0, px(card.getContext(), 16), px(card.getContext(), 16));
        text.setCompoundDrawablesRelative(glyph, null, null, null);
        text.setText(words);
    }

    private static int px(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }
}
