package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The full Ramadan card, opened from the capsule on Home. It hangs from that capsule: exactly as wide, 5dp under
 * it, and ending at least 5dp above the Dock's glass. From the top: the day of Ramadan, the countdown with
 * today's progress, the times of the fasting day in a box each, and the Hijri date, whose row opens the choice of
 * date with its explanation. The feature's on/off switch is in Settings; the card does not repeat it.
 */
final class RamadanCard {
    /** Clear space between the card and the Dock's glass. */
    static final int GAP_ABOVE_DOCK_DP = 5;
    private static final float RADIUS_DP = 16f;
    private static final float BIG_SP = 28f, WORDS_SP = 18f, COMPACT_SP = 22f;

    private RamadanCard() { }

    static AlertDialog show(MainActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        View capsule = activity.findViewById(R.id.ramadanPill);
        int width = capsule != null && capsule.getWidth() > 0 ? capsule.getWidth() : px(density, 250);
        int inner = width - 2 * px(density, HomePopupStyle.INSET_DP);
        LinearLayout root = HomePopupStyle.panel(activity, "ramadan.card");
        root.setMinimumWidth(width);
        // Quieter corners than the wide popups', and air under the last row.
        root.setBackground(UniversalGlassMaterial.panel(activity, root, density, RADIUS_DP,
                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
        root.setPadding(root.getPaddingLeft(), root.getPaddingTop(), root.getPaddingRight(), px(density, 15));

        // The year on the left, the day of the fast on the right.
        LinearLayout head = line(activity, root, 0);
        TextView title = HomePopupStyle.text(activity, "", 14f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        title.setTag("ramadan.title");
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.Drawable moon = activity.getDrawable(R.drawable.wx_moon).mutate();
        moon.setTint(HomeRamadan.GOLD);
        moon.setBounds(0, 0, px(density, 16), px(density, 16));
        title.setCompoundDrawablesRelative(moon, null, null, null);
        title.setCompoundDrawablePadding(px(density, 6));
        head.addView(title, new LinearLayout.LayoutParams(0, px(density, 22), 1f));
        TextView day = HomePopupStyle.text(activity, "", 12f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        day.setTag("ramadan.day");
        day.setSingleLine(true);
        head.addView(day);

        // What comes next, the countdown, and the share of the fast already done.
        TextView label = small(activity, "ramadan.label");
        label.setGravity(Gravity.CENTER);
        root.addView(label, wide(density, 5));
        TextView big = HomePopupStyle.text(activity, "", BIG_SP, HomeRamadan.GOLD, Typeface.BOLD);
        big.setTag("ramadan.countdown");
        big.setFontFeatureSettings("tnum");
        big.setSingleLine(true);
        big.setMaxWidth(inner);
        big.setGravity(Gravity.CENTER);
        root.addView(big, wide(density, 2));
        TextView next = small(activity, "ramadan.next");
        next.setGravity(Gravity.CENTER);
        root.addView(next, wide(density, 3));
        LinearLayout bar = new LinearLayout(activity);
        bar.setTag("ramadan.progress");
        bar.setBackground(rounded(0x33FFFFFF, 2f * density));
        View filled = new View(activity);
        filled.setBackground(rounded(HomeRamadan.GOLD, 2f * density));
        View rest = new View(activity);
        bar.addView(filled, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f));
        bar.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams barLp = wide(density, 5);
        barLp.height = px(density, 4);
        root.addView(bar, barLp);

        // Imsak, Subuh and Maghrib of the fasting day; the one being counted down to is gold.
        LinearLayout times = new LinearLayout(activity);
        times.setTag("ramadan.times");
        TextView imsak = cell(activity, times, activity.getString(R.string.ramadan_card_imsak));
        TextView subuh = cell(activity, times, activity.getString(R.string.prayer_subuh));
        TextView maghrib = cell(activity, times, activity.getString(R.string.prayer_maghrib));
        root.addView(times, wide(density, 8));
        TextView outside = small(activity, "ramadan.outside");
        outside.setText(R.string.ramadan_card_outside);
        outside.setLineSpacing(px(density, 2), 1f);
        outside.setMaxWidth(inner);
        root.addView(outside, wide(density, 4));

        // The Hijri date the day above is counted by; OK opens the choice of date, which says what it is for.
        LinearLayout correction = HomePopupStyle.capsule(activity, "ramadan.correction", R.drawable.ic_wx_calendar,
                activity.getString(R.string.ramadan_card_adjust), null);
        correction.removeViewAt(1);
        LinearLayout date = new LinearLayout(activity);
        date.setOrientation(LinearLayout.VERTICAL);
        TextView hijri = HomePopupStyle.text(activity, "", 12f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        hijri.setTag("ramadan.hijri");
        TextView offsetText = HomePopupStyle.text(activity, "", 10f, TvUiTokens.TEXT_SECONDARY, Typeface.NORMAL);
        offsetText.setTag("ramadan.offset");
        for (TextView t : new TextView[]{hijri, offsetText}) {
            t.setSingleLine(true);
            date.addView(t, wide(density, t == hijri ? 0 : 2));
        }
        correction.addView(date, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView adjust = HomePopupStyle.text(activity, activity.getString(R.string.ramadan_card_adjust) + "  \u203A",
                11f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        adjust.setSingleLine(true);
        correction.addView(adjust);
        LinearLayout.LayoutParams correctionLp = wide(density, HomePopupStyle.GAP_DP);
        correctionLp.height = px(density, 38);
        root.addView(correction, correctionLp);

        AlertDialog[] dialog = new AlertDialog[1];
        // The day is worked out when the card opens, after a correction, when a phase ends and once a minute;
        // in between each second only redraws the countdown.
        RamadanMode.State[] held = new RamadanMode.State[1];
        long[] heldAt = {0L};
        float[] shownProgress = {-2f};
        int room = roomAboveDock(activity, capsule, density);
        boolean[] compact = new boolean[1];
        Runnable update = () -> {
            long now = RamadanMode.now();
            if (heldAt[0] == 0L || now - heldAt[0] >= 60_000L || (held[0] != null && now >= held[0].phaseEndMs)) {
                held[0] = RamadanMode.current(activity);
                heldAt[0] = now;
            }
            RamadanMode.State s = held[0];
            int offset = RamadanMode.hijriOffset(activity);
            set(hijri, PrayerTimes.getHijriDate(activity));
            set(offsetText, offset == 0 ? activity.getString(R.string.ramadan_card_hijri)
                    : activity.getString(R.string.ramadan_card_moved, (offset > 0 ? "+" : "") + offset));
            boolean on = s != null;
            outside.setVisibility(on ? View.GONE : View.VISIBLE);
            for (View v : new View[]{day, label, big, times}) v.setVisibility(on ? View.VISIBLE : View.GONE);
            if (!on) {
                set(title, activity.getString(R.string.ramadan_switch_title));
                bar.setVisibility(View.GONE);
                next.setVisibility(View.GONE);
                return;
            }
            set(title, activity.getString(R.string.ramadan_card_title, s.hijriYear));
            set(day, activity.getString(R.string.ramadan_card_day, s.day));
            boolean broken = s.phase == RamadanMode.Phase.BERBUKA;
            boolean sahur = s.phase == RamadanMode.Phase.SAHUR;
            size(big, broken ? WORDS_SP : compact[0] ? COMPACT_SP : BIG_SP);
            if (broken) {
                set(label, activity.getString(R.string.prayer_maghrib) + " " + PrayerTimes.clock(activity, s.maghribMs));
                set(big, activity.getString(R.string.ramadan_card_berbuka));
            } else {
                String until = activity.getString(sahur ? R.string.ramadan_card_until_imsak
                        : R.string.ramadan_card_until_berbuka);
                set(label, s.preview ? activity.getString(R.string.ramadan_card_preview) + " · " + until : until);
                set(big, RamadanMode.countdown(now, s.targetMs));
            }
            // Tomorrow's imsak matters once today's fast is over.
            next.setVisibility(broken ? View.VISIBLE : View.GONE);
            if (broken) set(next, activity.getString(R.string.ramadan_card_next_imsak,
                    PrayerTimes.clock(activity, s.nextImsakMs)));
            // The bar moves a hair every few minutes: lay it out again only when it does.
            float progress = Math.round(s.fastProgress(now) * 400f) / 400f;
            bar.setVisibility(progress < 0f ? View.GONE : View.VISIBLE);
            if (progress >= 0f && progress != shownProgress[0]) {
                shownProgress[0] = progress;
                ((LinearLayout.LayoutParams) filled.getLayoutParams()).weight = progress;
                ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = 1f - progress;
                bar.requestLayout();
            }
            set(imsak, PrayerTimes.clock(activity, s.imsakMs));
            set(subuh, PrayerTimes.clock(activity, s.subuhMs));
            set(maghrib, PrayerTimes.clock(activity, s.maghribMs));
            imsak.setTextColor(sahur ? HomeRamadan.GOLD : TvUiTokens.TEXT_PRIMARY);
            maghrib.setTextColor(s.phase == RamadanMode.Phase.FASTING ? HomeRamadan.GOLD : TvUiTokens.TEXT_PRIMARY);
        };
        correction.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialog[0] != null) dialog[0].dismiss();
            activity.showHijriOffsetDialog();
        });
        update.run();
        // A Dock of large tiles leaves less room: a smaller countdown and closer lines, never over the Dock.
        if (room > 0 && height(root, width) > room) {
            compact[0] = true;
            root.setPadding(root.getPaddingLeft(), px(density, 8), root.getPaddingRight(), px(density, 12));
            ((LinearLayout.LayoutParams) times.getLayoutParams()).topMargin = px(density, 5);
            for (int i = 0; i < times.getChildCount(); i++) {
                times.getChildAt(i).setPadding(0, px(density, 3), 0, px(density, 3));
            }
            update.run();
        }
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            update.run();
            if (big.isAttachedToWindow()) big.postDelayed(tick[0], 1000L - (RamadanMode.now() % 1000L) + 5L);
        };
        big.post(tick[0]);

        // Opened to be read: the card itself holds the remote, with no cursor. Down brings the cursor to the row,
        // Up puts it away again.
        root.setFocusable(true);
        root.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        root.setDefaultFocusHighlightEnabled(false);
        root.setFocusedByDefault(true);
        root.setOnKeyListener((v, code, event) -> {
            if (!root.isFocused() || !direction(code)) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && code == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                    && correction.requestFocus()) SoundEffects.playNav();
            return true;
        });
        correction.setOnKeyListener((v, code, event) -> {
            if (!direction(code)) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                root.requestFocus();
                SoundEffects.playNav();
                Object cursor = root.getRootView().getTag();
                if (cursor instanceof Glider) ((Glider) cursor).hide();
            }
            return true;
        });
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{correction}, null, activity::focusRamadanPillAfterCard,
                R.id.ramadanPill);
        if (dialog[0].getWindow() != null) dialog[0].getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        root.requestFocus();
        return dialog[0];
    }

    private static boolean direction(int code) {
        return code == android.view.KeyEvent.KEYCODE_DPAD_DOWN || code == android.view.KeyEvent.KEYCODE_DPAD_UP
                || code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    /** From just under the capsule to just above the Dock's glass, or 0 when no Dock is in the way. */
    private static int roomAboveDock(MainActivity activity, View capsule, float density) {
        int dock = activity.dockGlassTopOnScreen();
        if (dock < 0 || capsule == null) return 0;
        int[] at = new int[2];
        capsule.getLocationOnScreen(at);
        return dock - px(density, GAP_ABOVE_DOCK_DP)
                - (at[1] + capsule.getHeight() + px(density, UserSwitchDialog.GAP_UNDER_NAVIGATION_DP));
    }

    private static int height(View root, int width) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return root.getMeasuredHeight();
    }

    private static LinearLayout line(MainActivity activity, LinearLayout root, int topDp) {
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(line, wide(activity.getResources().getDisplayMetrics().density, topDp));
        return line;
    }

    private static LinearLayout.LayoutParams wide(float density, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(density, topDp);
        return lp;
    }

    private static TextView small(MainActivity activity, String tag) {
        TextView text = HomePopupStyle.text(activity, "", HomePopupStyle.SMALL_SP, TvUiTokens.TEXT_SECONDARY,
                Typeface.NORMAL);
        text.setTag(tag);
        return text;
    }

    private static void size(TextView view, float sp) {
        float px = sp * view.getResources().getDisplayMetrics().scaledDensity;
        if (Math.abs(view.getTextSize() - px) > 0.5f) view.setTextSize(sp);
    }

    /** Writes only what changed, so the card's second-by-second redraw lays nothing out again. */
    private static void set(TextView view, CharSequence text) {
        if (!text.toString().contentEquals(view.getText())) view.setText(text);
    }

    /** One time in its box, its name small above it; returns the time's own text. */
    private static TextView cell(MainActivity activity, LinearLayout row, CharSequence name) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        TextView above = HomePopupStyle.text(activity, name, 10f, TvUiTokens.TEXT_SECONDARY, Typeface.NORMAL);
        TextView time = HomePopupStyle.text(activity, "", 13f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        float density = activity.getResources().getDisplayMetrics().density;
        for (TextView t : new TextView[]{above, time}) {
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            cell.addView(t, wide(density, t == above ? 0 : 2));
        }
        // A box of its own, the popup's gap from the next one.
        cell.setBackground(rounded(0x26FFFFFF, HomePopupStyle.CAPSULE_RADIUS_DP * density));
        cell.setPadding(0, px(density, 5), 0, px(density, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) lp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
        row.addView(cell, lp);
        return time;
    }

    private static GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
