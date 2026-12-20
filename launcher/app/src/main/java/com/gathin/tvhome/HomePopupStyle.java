package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The popups that open from the home screen's navigation (Profile, and the watch timer from it) are built
 * exactly as Quick Settings under Settings is: the same glass panel, the same 15sp title with an 18dp icon,
 * 13sp capsules 36dp tall with 5dp between them, no dimming, and the same moving glass cursor. The launcher's
 * own Settings popup has its own look; these must not borrow it.
 */
final class HomePopupStyle {
    private HomePopupStyle() { }

    static final float TITLE_SP = 15f;
    static final float TEXT_SP = 13f;
    static final float SMALL_SP = 11f;
    static final int CAPSULE_HEIGHT_DP = 32;
    static final int GAP_DP = 5;
    static final int INSET_DP = 10;
    static final float CAPSULE_RADIUS_DP = 10f;

    /** The panel: Quick Settings' glass and insets. */
    static LinearLayout panel(MainActivity activity, String tag) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout panel = new LinearLayout(activity);
        panel.setTag(tag);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(density, INSET_DP), px(density, INSET_DP), px(density, INSET_DP), px(density, INSET_DP));
        panel.setBackground(UniversalGlassMaterial.panel(activity, panel, density, TvUiTokens.POPUP_RADIUS_DP,
                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
        panel.setClipToOutline(true);
        return panel;
    }

    /** The 26dp title row: an 18dp icon and the 15sp bold title. */
    static TextView title(MainActivity activity, LinearLayout panel, int icon, CharSequence text) {
        float density = activity.getResources().getDisplayMetrics().density;
        TextView title = text(activity, text, TITLE_SP, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        Drawable glyph = activity.getDrawable(icon).mutate();
        glyph.setTint(TvUiTokens.TEXT_PRIMARY);
        glyph.setBounds(0, 0, px(density, 18), px(density, 18));
        title.setCompoundDrawablesRelative(glyph, null, null, null);
        title.setCompoundDrawablePadding(px(density, 7));
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);
        panel.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(density, 26)));
        return title;
    }

    static TextView text(MainActivity activity, CharSequence value, float sp, int color, int style) {
        float density = activity.getResources().getDisplayMetrics().density;
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setTypeface(activity.getResources().getFont(R.font.inter), style);
        text.setIncludeFontPadding(false);
        text.setShadowLayer(0.9f * density, 0f, 0.4f * density, 0x66000000);
        return text;
    }

    /** A 36dp capsule: 16dp icon, label, and a value at its end (may be null). Its look is set when shown. */
    static LinearLayout capsule(MainActivity activity, String tag, int icon, CharSequence label, CharSequence value) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout capsule = new LinearLayout(activity);
        capsule.setTag(tag);
        capsule.setId(View.generateViewId());
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        capsule.setFocusable(true);
        capsule.setClickable(true);
        capsule.setDefaultFocusHighlightEnabled(false);
        capsule.setMinimumHeight(px(density, CAPSULE_HEIGHT_DP));
        capsule.setPadding(px(density, 9), 0, px(density, 10), 0);
        capsule.setContentDescription(value == null ? label : label + ", " + value);
        if (icon != 0) {
            android.widget.ImageView glyph = new android.widget.ImageView(activity);
            glyph.setImageResource(icon);
            glyph.setColorFilter(TvUiTokens.TEXT_PRIMARY);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(density, 16), px(density, 16));
            lp.setMarginEnd(px(density, 7));
            capsule.addView(glyph, lp);
        }
        TextView name = text(activity, label, TEXT_SP, TvUiTokens.TEXT_PRIMARY, Typeface.NORMAL);
        name.setSingleLine(true);
        capsule.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null) {
            TextView end = text(activity, value, 12f, TvUiTokens.TEXT_SECONDARY, Typeface.BOLD);
            end.setTag(tag + ".value");
            end.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(px(density, 10));
            capsule.addView(end, lp);
        }
        return capsule;
    }

    static LinearLayout.LayoutParams below(float density) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                px(density, CAPSULE_HEIGHT_DP));
        lp.topMargin = px(density, GAP_DP);
        return lp;
    }

    /**
     * Shows {@code panel} right under the Profile capsule, without dimming, with Quick Settings' cursor over
     * {@code controls}; the cursor starts on {@code first}.
     */
    static AlertDialog show(MainActivity activity, LinearLayout panel, View[] controls, View first,
                            Runnable onDismiss) {
        return show(activity, panel, controls, first, onDismiss, R.id.btnCandyBox);
    }

    /** As {@link #show}, under the navigation capsule {@code anchorId} (Settings for Quick Settings' popups). */
    static AlertDialog show(MainActivity activity, LinearLayout panel, View[] controls, View first,
                            Runnable onDismiss, int anchorId) {
        return show(activity, panel, controls, first, onDismiss, anchorId, null);
    }

    /**
     * As {@link #show}, opening just under the popup {@code above} (the watch timer under Profile), as if it
     * came out of it; {@code above} stays where it is.
     */
    static AlertDialog showUnder(MainActivity activity, LinearLayout panel, View[] controls, View first,
                                 Runnable onDismiss, android.app.Dialog above) {
        return show(activity, panel, controls, first, onDismiss, R.id.btnCandyBox, above);
    }

    /**
     * As {@link #show} under Settings, for a popup whose content is pushed right by {@code pushedRight} inside a
     * window that starts that much further left (the wallpaper popup, which slides left as it opens).
     */
    static AlertDialog prepared(MainActivity activity, LinearLayout panel, View[] controls, View first,
                                Runnable onDismiss, int anchorId, int pushedRight) {
        panel.setTag(R.id.popup_left_shift, pushedRight);
        return show(activity, panel, controls, first, onDismiss, anchorId, null);
    }

    private static AlertDialog show(MainActivity activity, LinearLayout panel, View[] controls, View first,
                                    Runnable onDismiss, int anchorId, android.app.Dialog above) {
        float density = activity.getResources().getDisplayMetrics().density;
        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog).setView(panel).create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.getDecorView().setPadding(0, 0, 0, 0);
        }
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(false);
        Glider[] cursor = new Glider[1];
        dialog.setOnDismissListener(d -> {
            if (cursor[0] != null) {
                cursor[0].hideNow();
                if (cursor[0].getParent() instanceof ViewGroup) ((ViewGroup) cursor[0].getParent()).removeView(cursor[0]);
            }
            if (onDismiss != null && SettingsSheet.usable(activity)) onDismiss.run();
        });
        dialog.setOnShowListener(d -> {
            cursor[0] = QuickSettingsDialog.installDialogGlider(activity, dialog, controls, density);
            panel.post(() -> {
                if (first != null && first.isShown()) {
                    first.requestFocus();
                    QuickSettingsDialog.moveDialogGliderTo(first, cursor[0], density, CAPSULE_RADIUS_DP);
                }
            });
        });
        sameEntrance(activity, window);
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK || event.getAction() != KeyEvent.ACTION_UP) return false;
            dialog.dismiss();
            return true;
        });
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0f;
            window.setAttributes(params);
        }
        // In its place before it shows, so it appears there instead of moving there.
        if (above != null && above.isShowing() && above.getWindow() != null) {
            UserSwitchDialog.placeUnder(activity, dialog, panel, above);
        } else if (anchorId != 0) {
            UserSwitchDialog.anchorUnder(activity, dialog, panel, anchorId);
        } else if (window != null) {
            window.setGravity(Gravity.CENTER);  // in the middle of the screen
        }
        dialog.show();
        SoundEffects.attach(dialog, false);
        return dialog;
    }

    /**
     * The one way the home screen's popups (Profile, Quick Settings, Wi-Fi) appear: the Profile popup's own,
     * the glass dialog's entrance. Each window is in its place before it is shown, so none jumps after.
     */
    static void sameEntrance(android.content.Context context, Window window) {
        if (window == null) return;
        android.content.res.TypedArray theme = context.obtainStyledAttributes(R.style.Theme_TvHome_GlassDialog,
                new int[]{android.R.attr.windowAnimationStyle});
        int animation = theme.getResourceId(0, 0);
        theme.recycle();
        if (animation != 0) window.setWindowAnimations(animation);
    }

    /** A capsule whose label is centred, for buttons and choices laid side by side. */
    static LinearLayout button(MainActivity activity, String tag, int icon, CharSequence label) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout button = capsule(activity, tag, icon, label, null);
        button.setGravity(Gravity.CENTER);
        TextView name = (TextView) button.getChildAt(button.getChildCount() - 1);
        name.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        name.setTypeface(name.getTypeface(), Typeface.BOLD);
        button.setPadding(px(density, 8), 0, px(density, 8), 0);
        return button;
    }

    /** A row of equal capsules with the popup's gap between them. */
    static LinearLayout row(MainActivity activity, LinearLayout panel, View... cells) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (View cell : cells) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(density, CAPSULE_HEIGHT_DP), 1f);
            if (row.getChildCount() > 0) lp.setMarginStart(px(density, GAP_DP));
            row.addView(cell, lp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(density, GAP_DP);
        panel.addView(row, lp);
        return row;
    }

    /** One or two lines of plain words under the title, 12sp, in the secondary colour. */
    static TextView note(MainActivity activity, LinearLayout panel, CharSequence words) {
        float density = activity.getResources().getDisplayMetrics().density;
        TextView note = text(activity, words, 12f, TvUiTokens.TEXT_SECONDARY, Typeface.NORMAL);
        note.setLineSpacing(px(density, 2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(density, 2);
        lp.bottomMargin = px(density, 3);
        lp.setMarginStart(px(density, 2));
        panel.addView(note, lp);
        return note;
    }

    /** A small heading inside a popup, 11sp in capitals. */
    static TextView section(MainActivity activity, LinearLayout panel, CharSequence words) {
        float density = activity.getResources().getDisplayMetrics().density;
        TextView label = text(activity, String.valueOf(words).toUpperCase(java.util.Locale.getDefault()),
                SMALL_SP - 1f, TvUiTokens.TEXT_SECONDARY, Typeface.BOLD);
        label.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(density, 7);
        lp.setMarginStart(px(density, 2));
        panel.addView(label, lp);
        return label;
    }

    static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
