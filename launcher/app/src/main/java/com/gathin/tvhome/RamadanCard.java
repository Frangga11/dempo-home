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
 * The full Ramadan card, opened from the capsule on Home and placed just under it, in the same glass look as
 * the Profile and watch timer popups. It shows the day of Ramadan, the countdown with today's progress, the
 * times of the fasting day, and the Hijri date with −1 / +1 day to follow the sidang isbat right there.
 */
final class RamadanCard {
    private RamadanCard() { }

    static AlertDialog show(MainActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "ramadan.card");
        root.setMinimumWidth(px(density, 300));
        TextView title = HomePopupStyle.title(activity, root, R.drawable.ic_mosque, "");
        TextView preview = HomePopupStyle.note(activity, root, activity.getString(R.string.ramadan_card_preview));
        preview.setTag("ramadan.preview");

        // What comes next, the countdown, and the share of the fast already done.
        TextView label = HomePopupStyle.text(activity, "", 12f, TvUiTokens.TEXT_SECONDARY, Typeface.NORMAL);
        label.setTag("ramadan.label");
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = px(density, 4);
        labelLp.setMarginStart(px(density, 2));
        root.addView(label, labelLp);
        TextView big = HomePopupStyle.text(activity, "", 30f, HomeRamadan.GOLD, Typeface.BOLD);
        big.setTag("ramadan.countdown");
        big.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams bigLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bigLp.setMarginStart(px(density, 2));
        root.addView(big, bigLp);
        LinearLayout bar = new LinearLayout(activity);
        bar.setTag("ramadan.progress");
        bar.setBackground(rounded(0x33FFFFFF, 2f * density));
        View filled = new View(activity);
        filled.setBackground(rounded(HomeRamadan.GOLD, 2f * density));
        View rest = new View(activity);
        bar.addView(filled, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f));
        bar.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                px(density, 4));
        barLp.topMargin = px(density, 6);
        barLp.bottomMargin = px(density, 2);
        root.addView(bar, barLp);

        // Imsak, Subuh and Maghrib of the fasting day, then tomorrow's imsak.
        LinearLayout times = new LinearLayout(activity);
        times.setTag("ramadan.times");
        TextView imsak = cell(activity, times);
        TextView subuh = cell(activity, times);
        TextView maghrib = cell(activity, times);
        LinearLayout.LayoutParams timesLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        timesLp.topMargin = px(density, 8);
        root.addView(times, timesLp);
        TextView next = HomePopupStyle.note(activity, root, "");
        next.setTag("ramadan.next");
        TextView outside = HomePopupStyle.note(activity, root, activity.getString(R.string.ramadan_card_outside));
        outside.setTag("ramadan.outside");

        // The Hijri date with its correction, −1 and +1 beside it.
        HomePopupStyle.section(activity, root, activity.getString(R.string.ramadan_card_hijri_section));
        TextView hijri = HomePopupStyle.text(activity, "", HomePopupStyle.TEXT_SP, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        hijri.setTag("ramadan.hijri");
        LinearLayout.LayoutParams hijriLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hijriLp.topMargin = px(density, 3);
        hijriLp.setMarginStart(px(density, 2));
        root.addView(hijri, hijriLp);
        LinearLayout minus = HomePopupStyle.button(activity, "ramadan.minus", 0,
                activity.getString(R.string.ramadan_card_minus));
        LinearLayout plus = HomePopupStyle.button(activity, "ramadan.plus", 0,
                activity.getString(R.string.ramadan_card_plus));
        HomePopupStyle.row(activity, root, minus, plus);
        LinearLayout settings = HomePopupStyle.capsule(activity, "ramadan.settings", R.drawable.ic_settings,
                activity.getString(R.string.ramadan_card_settings), null);
        root.addView(settings, HomePopupStyle.below(density));

        AlertDialog[] dialog = new AlertDialog[1];
        // The day is worked out when the card opens, after a correction, when a phase ends and once a minute;
        // in between each second only redraws the countdown.
        RamadanMode.State[] held = new RamadanMode.State[1];
        long[] heldAt = {0L};
        float[] shownProgress = {-2f};
        Runnable update = () -> {
            long now = System.currentTimeMillis();
            if (heldAt[0] == 0L || now - heldAt[0] >= 60_000L || (held[0] != null && now >= held[0].phaseEndMs)) {
                held[0] = RamadanMode.current(activity);
                heldAt[0] = now;
            }
            RamadanMode.State s = held[0];
            int offset = RamadanMode.hijriOffset(activity);
            set(hijri, PrayerTimes.getHijriDate(activity) + "  ·  " + activity.getString(R.string.ramadan_card_offset,
                    (offset > 0 ? "+" : "") + offset));
            minus.setEnabled(offset > RamadanMode.MIN_OFFSET);
            minus.setAlpha(offset > RamadanMode.MIN_OFFSET ? 1f : 0.45f);
            plus.setEnabled(offset < RamadanMode.MAX_OFFSET);
            plus.setAlpha(offset < RamadanMode.MAX_OFFSET ? 1f : 0.45f);
            boolean on = s != null;
            outside.setVisibility(on ? View.GONE : View.VISIBLE);
            for (View v : new View[]{label, big, times}) v.setVisibility(on ? View.VISIBLE : View.GONE);
            if (!on) {
                set(title, activity.getString(R.string.ramadan_switch_title));
                preview.setVisibility(View.GONE);
                bar.setVisibility(View.GONE);
                next.setVisibility(View.GONE);
                return;
            }
            set(title, activity.getString(R.string.ramadan_card_title, s.hijriYear, s.day));
            preview.setVisibility(s.preview ? View.VISIBLE : View.GONE);
            switch (s.phase) {
                case SAHUR:
                    if (big.getTextSize() != 30f * activity.getResources().getDisplayMetrics().scaledDensity) big.setTextSize(30f);
                    set(label, activity.getString(R.string.ramadan_card_until_imsak));
                    set(big, RamadanMode.countdown(now, s.targetMs));
                    break;
                case FASTING:
                    if (big.getTextSize() != 30f * activity.getResources().getDisplayMetrics().scaledDensity) big.setTextSize(30f);
                    set(label, activity.getString(R.string.ramadan_card_until_berbuka));
                    set(big, RamadanMode.countdown(now, s.targetMs));
                    break;
                default:
                    set(label, activity.getString(R.string.prayer_maghrib) + " " + PrayerTimes.clock(activity, s.maghribMs));
                    set(big, activity.getString(R.string.ramadan_card_berbuka));
                    if (big.getTextSize() != 20f * activity.getResources().getDisplayMetrics().scaledDensity) big.setTextSize(20f);
                    break;
            }
            // The bar moves a hair every few minutes: lay it out again only when it does.
            float progress = Math.round(s.fastProgress(now) * 400f) / 400f;
            bar.setVisibility(progress < 0f ? View.GONE : View.VISIBLE);
            if (progress >= 0f && progress != shownProgress[0]) {
                shownProgress[0] = progress;
                ((LinearLayout.LayoutParams) filled.getLayoutParams()).weight = progress;
                ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = 1f - progress;
                bar.requestLayout();
            }
            set(imsak, activity.getString(R.string.ramadan_card_imsak) + "\n" + PrayerTimes.clock(activity, s.imsakMs));
            set(subuh, activity.getString(R.string.prayer_subuh) + "\n" + PrayerTimes.clock(activity, s.subuhMs));
            set(maghrib, activity.getString(R.string.prayer_maghrib) + "\n" + PrayerTimes.clock(activity, s.maghribMs));
            boolean showNext = s.phase != RamadanMode.Phase.SAHUR;
            next.setVisibility(showNext ? View.VISIBLE : View.GONE);
            if (showNext) set(next, activity.getString(R.string.ramadan_card_next_imsak,
                    PrayerTimes.clock(activity, s.nextImsakMs)));
        };
        Runnable recompute = () -> {
            heldAt[0] = 0L;
            update.run();
        };
        minus.setOnClickListener(v -> shift(activity, -1, recompute));
        plus.setOnClickListener(v -> shift(activity, 1, recompute));
        settings.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialog[0] != null) dialog[0].dismiss();
            activity.openRamadanSettings();
        });
        update.run();
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            update.run();
            if (big.isAttachedToWindow()) big.postDelayed(tick[0], 1000L - (System.currentTimeMillis() % 1000L) + 5L);
        };
        big.post(tick[0]);

        View[] controls = {minus, plus, settings};
        minus.setNextFocusUpId(minus.getId());
        plus.setNextFocusUpId(plus.getId());
        dialog[0] = HomePopupStyle.show(activity, root, controls, minus, activity::focusRamadanPillAfterCard,
                R.id.ramadanPill);
        return dialog[0];
    }

    private static void shift(MainActivity activity, int step, Runnable update) {
        int before = RamadanMode.hijriOffset(activity);
        int after = RamadanMode.clampOffset(before + step);
        if (after == before) return;
        SoundEffects.playSelect();
        RamadanMode.setHijriOffset(activity, after);
        update.run();
        activity.onRamadanSettingsChanged();
    }

    /** Writes only what changed, so the card's second-by-second redraw lays nothing out again. */
    private static void set(TextView view, CharSequence text) {
        if (!text.toString().contentEquals(view.getText())) view.setText(text);
    }

    private static TextView cell(MainActivity activity, LinearLayout row) {
        TextView cell = HomePopupStyle.text(activity, "", 12f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        cell.setGravity(Gravity.CENTER);
        cell.setLineSpacing(0f, 1.15f);
        row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return cell;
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
