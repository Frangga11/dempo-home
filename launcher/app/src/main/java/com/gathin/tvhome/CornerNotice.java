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
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Small cards in the top-right corner over whatever is on screen: "Maghrib in 5 minutes", "Watch time is almost
 * up". They never take the remote (the show goes on being controlled as before) and leave by themselves after
 * {@link #SHOWN_MS}. They sit just under Home's Wi-Fi and mic capsules, their right edge on Home's own margin, so
 * neither capsule is covered. When a second card comes while one is showing, the first slides left by its width
 * and a gap, so both read in full; when one leaves, the other slides back to the corner.
 * <p>
 * Over other apps this needs Android's "display over other apps" permission, which Dempo Home turns on through
 * the TV's debugging service (Android TV seldom has a page for it). Without it the cards show only over Home.
 */
final class CornerNotice {
    static final long SHOWN_MS = 10_000L;
    /** Card width, the gap between two cards, Home's right margin, and the top: under the Wi-Fi and mic row. */
    static final int CARD_DP = 260, GAP_DP = 12, RIGHT_DP = 30, TOP_DP = 82;
    /** One card per kind: the watch timer and the prayer reminder. */
    static final String WATCH_TIMER = "watch_timer", PRAYER_SOON = "prayer_soon";
    private static final String TAG = "TvHome.Corner";

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static WindowManager manager;
    private static FrameLayout window;
    private static Activity owner;
    private static final List<View> cards = new ArrayList<>();

    private CornerNotice() { }

    /** Whether cards can show over other apps. */
    static boolean overApps(Context context) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context);
    }

    /**
     * Shows a card. Returns false when it could not be shown at all (no permission and Home not in front), so
     * the caller can fall back.
     */
    static boolean show(Context context, String kind, int icon, String title, String detail) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(() -> show(context, kind, icon, title, detail));
            return true;
        }
        if (!attach(context)) return false;
        View old = find(kind);
        if (old != null) {
            // The same kind again: new words in place, a fresh ten seconds.
            fill(old, icon, title, detail);
            main.removeCallbacksAndMessages(old);
            main.postAtTime(() -> leave(old), old, android.os.SystemClock.uptimeMillis() + SHOWN_MS);
            return true;
        }
        View card = card(window.getContext(), kind, icon, title, detail);
        cards.add(card);
        window.addView(card, new FrameLayout.LayoutParams(px(window.getContext(), CARD_DP),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));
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
            wm = app.getSystemService(WindowManager.class);
            p = params(Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE);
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
        // Room for two cards side by side and the gap between them.
        p.width = px(ui, CARD_DP * 2 + GAP_DP);
        p.x = px(ui, RIGHT_DP);
        p.y = px(ui, TOP_DP);
        try {
            wm.addView(frame, p);
        } catch (RuntimeException refused) {
            Log.w(TAG, "corner card not shown: " + refused.getMessage());
            return false;
        }
        manager = wm;
        window = frame;
        owner = home;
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
    }

    // ---- Cards -----------------------------------------------------------------------------------------------

    /** The newest card in the corner, each older one a card's width and a gap further left. */
    private static void arrange(boolean animate) {
        if (window == null) return;
        int step = px(window.getContext(), CARD_DP + GAP_DP);
        for (int i = 0; i < cards.size(); i++) {
            View c = cards.get(i);
            float x = -(cards.size() - 1 - i) * step;
            if (animate) {
                c.animate().translationX(x).setDuration(320).setInterpolator(new DecelerateInterpolator(1.6f)).start();
            } else {
                c.setTranslationX(x);
            }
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

    private static View card(Context ctx, String kind, int icon, String title, String detail) {
        float density = ctx.getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setTag(kind);
        card.setPadding(px(ctx, 11), px(ctx, 8), px(ctx, 12), px(ctx, 8));
        // The watch timer's card, as it was: the popup glass, or its solid surface with glass off.
        card.setBackground(UniversalGlassMaterial.panel(ctx, card, density, 14f,
                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
        card.setClipToOutline(true);
        card.addView(SettingsRows.glyph(ctx, icon), new LinearLayout.LayoutParams(px(ctx, 18), px(ctx, 18)));
        LinearLayout words = new LinearLayout(ctx);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(px(ctx, 9), 0, 0, 0);
        Typeface font = ctx.getResources().getFont(R.font.inter);
        TextView t = new TextView(ctx);
        t.setTypeface(font, Typeface.BOLD);
        t.setTextSize(12.5f);
        t.setTextColor(TvUiTokens.TEXT_PRIMARY);
        t.setTag("corner_title");
        words.addView(t);
        TextView d = new TextView(ctx);
        d.setTypeface(font);
        d.setTextSize(11f);
        d.setTextColor(TvUiTokens.TEXT_SECONDARY);
        d.setPadding(0, px(ctx, 1), 0, 0);
        d.setTag("corner_detail");
        words.addView(d);
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fill(card, icon, title, detail);
        return card;
    }

    private static void fill(View card, int icon, String title, String detail) {
        ViewGroup g = (ViewGroup) card;
        ((android.widget.ImageView) g.getChildAt(0)).setImageResource(icon);
        ((TextView) card.findViewWithTag("corner_title")).setText(title);
        TextView d = card.findViewWithTag("corner_detail");
        d.setText(detail);
        d.setVisibility(detail == null || detail.isEmpty() ? View.GONE : View.VISIBLE);
        card.setContentDescription(title + (detail == null ? "" : ", " + detail));
    }

    private static int px(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }
}
