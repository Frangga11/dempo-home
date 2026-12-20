package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.TypedValue;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.gathin.tvhome.qrcode.QrBitmapUtil;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The daily verse in full: Home's shelf shows a short preview, and this reader opens the whole verse, its
 * reference and translation in a centered glass panel. Moved out of MainActivity unchanged.
 */
final class HomeAyahReader {
    private final MainActivity home;

    HomeAyahReader(MainActivity home) {
        this.home = home;
    }

    void show() {
        showDailyAyahDialog();
    }

    /**
     * Opens the complete daily verse in a centered, bounded glass reader. The Home shelf remains a
     * deliberately short preview, so verse length cannot resize or displace the prayer timetable.
     */
    private void showDailyAyahDialog() {
        if (home.isFinishing() || home.isDestroyed()) return;
        final float density = home.density;
        final boolean reducedMotion = home.reducedMotion;
        View originFocus = home.getCurrentFocus();
        WeeklyAyah.Ayah ayah = WeeklyAyah.last(home);
        if (ayah == null || ayah.arabic == null || ayah.arabic.trim().isEmpty()) {
            TvFeedback.show(home, R.string.no_daily_ayah, Toast.LENGTH_SHORT);
            return;
        }

        final int screenHeightPx = home.getResources().getDisplayMetrics().heightPixels;
        final int screenWidthPx = home.getResources().getDisplayMetrics().widthPixels;
        final int panelHeightDp = Math.max(1, Math.round(screenHeightPx * 0.42f / density));
        final int panelWidthDp = Math.max(360, Math.round(screenWidthPx * 0.55f / density));

        // The reader follows the same GlassDrawable + Backdrop material as the Prayer popup.
        // Owner-approved proportion: 55% display width x 42% display height; no ScrollView is permitted.
        LinearLayout panel = new LinearLayout(home);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(Math.round(12 * density), Math.round(7 * density),
                Math.round(12 * density), Math.round(7 * density));
        panel.setClipToPadding(true);
        panel.setClipChildren(true);
        panel.setElevation(12 * density);
        panel.setBackground(new GlassDrawable(panel, 20 * density, density, null, 0.5f));
        Backdrop.watch(panel);

        FrameLayout header = new FrameLayout(home);

        LinearLayout heading = new LinearLayout(home);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setGravity(Gravity.CENTER);
        TextView title = new TextView(home);
        title.setText(R.string.daily_ayah_popup_title);
        title.setTextColor(TvUiTokens.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(home.getResources().getFont(R.font.inter), Typeface.BOLD);
        title.setLetterSpacing(0.055f);
        title.setGravity(Gravity.CENTER);
        title.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView reference = new TextView(home);
        reference.setText(ayah.reference != null ? ayah.reference : "");
        reference.setTextColor(TvUiTokens.TEXT_SECONDARY);
        reference.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        reference.setTypeface(home.getResources().getFont(R.font.inter), Typeface.NORMAL);
        reference.setGravity(Gravity.CENTER);
        reference.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        reference.setSingleLine(true);
        reference.setEllipsize(TextUtils.TruncateAt.END);
        reference.setLetterSpacing(0.035f);
        GradientDrawable referenceChip = new GradientDrawable();
        referenceChip.setColor(0x223C7893);
        referenceChip.setCornerRadius(18 * density);
        referenceChip.setStroke(Math.max(1, Math.round(density)), 0x447FC5D8);
        reference.setBackground(referenceChip);
        reference.setPadding(Math.round(12 * density), Math.round(2 * density),
                Math.round(12 * density), Math.round(2 * density));
        LinearLayout.LayoutParams referenceLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        referenceLp.weight = 1f;
        referenceLp.gravity = Gravity.CENTER;
        referenceLp.topMargin = Math.round(3 * density); // Exact 3dp breathing gap below the title.
        heading.addView(reference, referenceLp);
        FrameLayout.LayoutParams headingLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        heading.setPadding(Math.round(8 * density), 0, Math.round(8 * density), 0);
        header.addView(heading, headingLp);
        panel.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(39 * density)));

        View divider = new View(home);
        divider.setBackgroundColor(0x66FFFFFF);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(density)));
        dividerLp.topMargin = Math.round(3 * density);
        dividerLp.bottomMargin = Math.round(3 * density);
        panel.addView(divider, dividerLp);

        // Two independent, weighted text regions keep Arabic and translation inside this frame.
        // Auto-size reduces type size before either region can clip a one- or two-line passage.
        LinearLayout body = new LinearLayout(home);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setClipChildren(true);
        body.setClipToPadding(true);

        FrameLayout arabicStage = new FrameLayout(home);
        GradientDrawable arabicGlow = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0x223A9BB8, 0x102C7897, 0x002C7897});
        arabicGlow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        arabicGlow.setGradientRadius(190 * density);
        arabicGlow.setGradientCenter(0.5f, 0.5f);
        arabicStage.setBackground(arabicGlow);
        arabicStage.setClipToPadding(true);
        TextView arabic = new TextView(home);
        arabic.setText(ayah.arabic.trim());
        arabic.setTextColor(TvUiTokens.ISLAMIC_GOLD);
        arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 33f);
        arabic.setAutoSizeTextTypeUniformWithConfiguration(
                20, 35, 1, TypedValue.COMPLEX_UNIT_SP);
        arabic.setTypeface(home.getResources().getFont(R.font.amiri_quran));
        arabic.setTextDirection(View.TEXT_DIRECTION_RTL);
        arabic.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        arabic.setIncludeFontPadding(false);
        arabic.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
        arabic.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        arabic.setLineSpacing(0, 1.0f);
        arabic.setMaxLines(2);
        arabic.setEllipsize(null);
        arabic.setShadowLayer(3 * density, 0, 1 * density, 0xCC000000);
        FrameLayout.LayoutParams arabicLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        arabicLp.setMargins(Math.round(10 * density), Math.round(9 * density),
                Math.round(10 * density), Math.round(9 * density));
        arabicStage.addView(arabic, arabicLp);
        body.addView(arabicStage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.28f));

        TextView meaningLabel = new TextView(home);
        meaningLabel.setText(R.string.daily_ayah_meaning_label);
        meaningLabel.setTextColor(TvUiTokens.TEXT_SECONDARY);
        meaningLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        meaningLabel.setTypeface(home.getResources().getFont(R.font.inter), Typeface.BOLD);
        meaningLabel.setLetterSpacing(0.12f);
        meaningLabel.setTextColor(0xFFE3C98B);
        meaningLabel.setGravity(Gravity.CENTER);
        meaningLabel.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        meaningLabel.setSingleLine(true);
        LinearLayout meaningDivider = new LinearLayout(home);
        meaningDivider.setOrientation(LinearLayout.HORIZONTAL);
        meaningDivider.setGravity(Gravity.CENTER_VERTICAL);
        View meaningRuleLeft = new View(home);
        meaningRuleLeft.setBackgroundColor(0x88FFFFFF);
        View meaningRuleRight = new View(home);
        meaningRuleRight.setBackgroundColor(0x88FFFFFF);
        meaningRuleLeft.setBackgroundColor(0x66C8A85E);
        meaningRuleRight.setBackgroundColor(0x66C8A85E);
        LinearLayout.LayoutParams ruleLeftLp = new LinearLayout.LayoutParams(0,
                Math.max(1, Math.round(density)), 1f);
        ruleLeftLp.leftMargin = Math.round(34 * density);
        meaningDivider.addView(meaningRuleLeft, ruleLeftLp);
        LinearLayout.LayoutParams meaningTextLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        meaningTextLp.leftMargin = Math.round(10 * density);
        meaningTextLp.rightMargin = Math.round(10 * density);
        meaningDivider.addView(meaningLabel, meaningTextLp);
        LinearLayout.LayoutParams ruleRightLp = new LinearLayout.LayoutParams(0,
                Math.max(1, Math.round(density)), 1f);
        ruleRightLp.rightMargin = Math.round(34 * density);
        meaningDivider.addView(meaningRuleRight, ruleRightLp);
        body.addView(meaningDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(16 * density)));

        TextView translation = new TextView(home);
        String translated = ayah.translation(AppLanguage.getLanguage(home));
        translation.setText(translated != null && !translated.trim().isEmpty()
                ? translated.trim() : home.getString(R.string.daily_ayah_translation_unavailable));
        translation.setTextColor(TvUiTokens.TEXT_PRIMARY);
        translation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        translation.setAutoSizeTextTypeUniformWithConfiguration(
                9, 12, 1, TypedValue.COMPLEX_UNIT_SP);
        translation.setTypeface(home.getResources().getFont(R.font.inter), Typeface.NORMAL);
        translation.setTextDirection(View.TEXT_DIRECTION_LTR);
        translation.setGravity(Gravity.CENTER);
        translation.setIncludeFontPadding(false);
        translation.setLineSpacing(0, 0.96f);
        translation.setMaxLines(3);
        translation.setEllipsize(null);
        body.addView(translation, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        panel.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final AlertDialog[] dialogHolder = new AlertDialog[1];

        // Fixed footer: instruction first, then the sole TUTUP capsule.
        LinearLayout footer = new LinearLayout(home);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER);
        TextView footerHint = new TextView(home);
        footerHint.setText(R.string.daily_ayah_navigation_hint);
        footerHint.setTextColor(TvUiTokens.TEXT_SECONDARY);
        footerHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        footerHint.setTypeface(home.getResources().getFont(R.font.inter), Typeface.NORMAL);
        footerHint.setGravity(Gravity.CENTER);
        footerHint.setSingleLine(true);
        footer.addView(footerHint, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f));
        TextView closeAction = new TextView(home);
        closeAction.setText(R.string.daily_ayah_close);
        closeAction.setTextColor(TvUiTokens.TEXT_PRIMARY);
        closeAction.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        closeAction.setLetterSpacing(0.08f);
        closeAction.setTypeface(home.getResources().getFont(R.font.inter), Typeface.BOLD);
        closeAction.setGravity(Gravity.CENTER);
        closeAction.setFocusable(true);
        closeAction.setClickable(true);
        GradientDrawable closeResting = new GradientDrawable();
        closeResting.setColor(0x334C7185);
        closeResting.setCornerRadius(18 * density);
        closeResting.setStroke(Math.max(1, Math.round(density)), 0x88B8D7E5);
        android.graphics.drawable.Drawable closeFocus = TvFocusIndicator.createRoundedStateBackground(
                density, 18f, 0x334C7185, TvUiTokens.FOCUS_HALO, 0x55DCE5ED, TvUiTokens.FOCUS_BORDER);
        closeAction.setBackground(closeFocus);
        closeAction.setOnClickListener(v -> { SoundEffects.playSelect(); dialogHolder[0].dismiss(); });
        closeAction.setOnFocusChangeListener((v, focused) -> { if (focused) SoundEffects.playNav(); });
        LinearLayout.LayoutParams closeActionLp = new LinearLayout.LayoutParams(Math.round(88 * density), Math.round(26 * density));
        closeActionLp.topMargin = Math.round(2 * density);
        footer.addView(closeAction, closeActionLp);
        panel.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(40 * density)));

        AlertDialog dialog = new AlertDialog.Builder(home, R.style.Theme_TvHome_GlassDialog)
                .setView(panel)
                .create();
        dialogHolder[0] = dialog;
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> home.restoreFocusTo(originFocus));
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) { d.dismiss(); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { closeAction.requestFocus(); return true; }
            if (closeAction.hasFocus() && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A)) {
                closeAction.performClick(); return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return false;
        });
        // Initial focus stays on the panel; only DOWN transfers it to TUTUP.
        panel.setFocusable(true);
        panel.setFocusableInTouchMode(true);
        panel.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { closeAction.requestFocus(); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return false;
        });
        closeAction.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                closeAction.performClick();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return false;
        });
        dialog.show();
        TvDialogStyle.applyCustom(dialog, home, panelWidthDp, panelHeightDp, 0.48f);
        // Restrained premium entrance: animate the complete panel as one surface, never individual text.
        panel.setAlpha(0f);
        panel.setScaleX(0.985f);
        panel.setScaleY(0.985f);
        panel.setPivotX(panel.getWidth() / 2f);
        panel.setPivotY(panel.getHeight() / 2f);
        Backdrop.follow(panel).alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(reducedMotion ? 100 : 200)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();
        panel.requestFocus();
        panel.post(() -> {
            if (dialog.isShowing() && !closeAction.hasFocus()) panel.requestFocus();
        });
    }
}
