package com.gathin.tvhome;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * A number chosen with the remote: one large value, ◀ ▶ step it (holding repeats), a row of quick choices
 * below, and one button that uses it. For durations and clock times.
 */
final class ValuePicker {
    private ValuePicker() { }

    static final class Spec {
        int icon;
        String title;
        String summary;
        int value;
        int min;
        int max;
        int step;
        /** Past the end it starts again from the other end, as a clock does. */
        boolean wraps;
        int[] quick = new int[0];
        IntFunction<String> label;
        /** A second line under the value, such as when it ends; may be null. */
        IntFunction<String> hint;
        String action;
        /** A second way out, shown as a row under the quick choices; may be null. */
        String extra;
        String extraSummary;
        Runnable extraAction;
        /** Shorter names for the quick choices, so five fit side by side; may be null. */
        IntFunction<String> quickLabel;
        /** Over a dark veil: the sheet in deep glass instead of the wallpaper's. */
        boolean solid;
    }

    static android.app.AlertDialog show(android.app.Activity activity, Spec spec, IntConsumer chosen) {
        float density = activity.getResources().getDisplayMetrics().density;
        Typeface font = activity.getResources().getFont(R.font.inter);
        int[] value = {clamp(spec, spec.value)};
        SettingsSheet sheet = new SettingsSheet(activity, spec.icon, spec.title, spec.summary);
        if (spec.solid) sheet.solid();

        LinearLayout stepper = new LinearLayout(activity);
        stepper.setTag("picker.value");
        stepper.setOrientation(LinearLayout.HORIZONTAL);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        stepper.setFocusable(true);
        stepper.setClickable(true);
        stepper.setDefaultFocusHighlightEnabled(false);
        stepper.setId(View.generateViewId());
        // Left and Right belong to the value here, not to the popup's way out or to its button.
        stepper.setNextFocusLeftId(stepper.getId());
        stepper.setNextFocusRightId(stepper.getId());
        stepper.setPadding(px(density, 16), px(density, 10), px(density, 16), px(density, 10));
        stepper.setBackground(SettingsRows.capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
        ImageView less = SettingsRows.glyph(activity, R.drawable.ic_chevron_left);
        stepper.addView(less, new LinearLayout.LayoutParams(px(density, 26), px(density, 26)));
        LinearLayout middle = new LinearLayout(activity);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setGravity(Gravity.CENTER);
        TextView big = new TextView(activity);
        big.setTag("picker.big");
        big.setTextSize(30f);
        big.setTypeface(font, Typeface.BOLD);
        big.setTextColor(TvUiTokens.TEXT_PRIMARY);
        big.setGravity(Gravity.CENTER);
        big.setIncludeFontPadding(false);
        middle.addView(big);
        TextView hint = new TextView(activity);
        hint.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        hint.setTypeface(font, Typeface.NORMAL);
        hint.setTextColor(TvUiTokens.TEXT_SECONDARY);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, px(density, 6), 0, 0);
        middle.addView(hint);
        stepper.addView(middle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView more = SettingsRows.glyph(activity, R.drawable.ic_chevron_right);
        stepper.addView(more, new LinearLayout.LayoutParams(px(density, 26), px(density, 26)));
        LinearLayout.LayoutParams stepperLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        stepperLp.bottomMargin = px(density, 12);
        sheet.view(stepper);
        stepper.setLayoutParams(stepperLp);

        Runnable show = () -> {
            big.setText(spec.label.apply(value[0]));
            String line = spec.hint == null ? null : spec.hint.apply(value[0]);
            hint.setText(line == null ? "" : line);
            hint.setVisibility(line == null || line.isEmpty() ? View.GONE : View.VISIBLE);
            less.setAlpha(spec.wraps || value[0] > spec.min ? 1f : 0.3f);
            more.setAlpha(spec.wraps || value[0] < spec.max ? 1f : 0.3f);
        };
        stepper.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int direction = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (direction == 0) return false;
            // Held down, it goes faster: four steps a press after the first second.
            int steps = event.getRepeatCount() > 8 ? 4 : 1;
            int next = value[0] + direction * spec.step * steps;
            if (spec.wraps) {
                int span = spec.max - spec.min + spec.step;
                next = spec.min + Math.floorMod(next - spec.min, span);
            }
            next = clamp(spec, next);
            if (next != value[0]) {
                value[0] = next;
                SoundEffects.playVolume();
                show.run();
            } else {
                SoundEffects.playBump();  // at the end of the range
            }
            return true;
        });

        if (spec.quick.length > 0) {
            LinearLayout chips = new LinearLayout(activity);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < spec.quick.length; i++) {
                int quick = spec.quick[i];
                TextView chip = new TextView(activity);
                chip.setTag("picker.quick." + quick);
                chip.setText((spec.quickLabel != null ? spec.quickLabel : spec.label).apply(quick));
                chip.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                chip.setTypeface(font, Typeface.BOLD);
                chip.setTextColor(TvUiTokens.TEXT_PRIMARY);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setFocusable(true);
                chip.setClickable(true);
                chip.setDefaultFocusHighlightEnabled(false);
                chip.setBackground(SettingsRows.capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
                chip.setOnClickListener(v -> {
                    SoundEffects.playSelect();
                    value[0] = clamp(spec, quick);
                    show.run();
                    stepper.requestFocus();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        px(density, TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP), 1f);
                if (i > 0) lp.setMarginStart(px(density, 8));
                chips.addView(chip, lp);
            }
            sheet.view(chips);
            // Room under the chips, so the row below never touches them, even with the cursor on one.
            LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            chipsLp.bottomMargin = px(density, 12);
            chips.setLayoutParams(chipsLp);
        }
        if (spec.extra != null) {
            sheet.row("picker.extra", R.drawable.ic_play, spec.extra, spec.extraSummary, null, () -> {
                sheet.dialog.dismiss();
                spec.extraAction.run();
            });
        }
        show.run();
        sheet.cancel(activity.getString(R.string.cancel_action));
        sheet.primary(spec.action, () -> {
            sheet.dialog.dismiss();
            chosen.accept(value[0]);
        });
        sheet.focus(stepper);
        return sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static int clamp(Spec spec, int value) {
        return Math.max(spec.min, Math.min(spec.max, value));
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
