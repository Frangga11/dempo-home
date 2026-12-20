package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Supplier;

/**
 * Every popup that opens from Settings. It has the page's header, rows and cursor, so a choice, a
 * confirmation and a form look like the page behind them.
 *
 * <p>A list starts with a back arrow; Left and Back both close it. A popup with buttons starts with
 * its icon, and Back means Cancel.
 */
final class SettingsSheet {
    static final int LIST_WIDTH_DP = 540;
    static final int QUESTION_WIDTH_DP = 480;
    private static final int MAX_HEIGHT_DP = 440;

    final AlertDialog dialog;
    private final Context context;
    private final float density;
    private final Typeface font;
    private final int icon;
    private final String title;
    private String summary;
    private final LinearLayout root;
    private final LinearLayout list;
    private final ScrollView scroll;
    private LinearLayout buttons;
    private TextView primary;
    private View firstFocus;

    SettingsSheet(Context context, int icon, String title, String summary) {
        this.context = context;
        this.icon = icon;
        this.title = title;
        this.summary = summary;
        density = context.getResources().getDisplayMetrics().density;
        font = context.getResources().getFont(R.font.inter);

        int maxHeight = TvDialogStyle.resolveHeightPx(
                context.getResources().getDisplayMetrics().heightPixels, density, MAX_HEIGHT_DP);
        // As tall as its content, up to a limit; beyond it the list scrolls and the rest stays put.
        root = new LinearLayout(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                        ? maxHeight : Math.min(maxHeight, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(20), px(18), px(20), px(16));
        root.setTag("settings.sheet");
        root.setBackground(SettingsRows.panel(context, root, density));

        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(px(20));
        scroll.setFocusable(false);
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog = new AlertDialog.Builder(context, R.style.Theme_TvHome_GlassDialog).setView(root).create();
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }

    SettingsSheet section(String label) {
        SettingsRows.addSectionHeader(list, font, label);
        return this;
    }

    /** A sentence between rows. It takes no focus. */
    TextView note(String text) {
        TextView note = new TextView(context);
        note.setText(text);
        note.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        note.setTextColor(TvUiTokens.TEXT_SECONDARY);
        note.setTypeface(font, Typeface.NORMAL);
        note.setLineSpacing(0, 1.2f);
        note.setPadding(px(4), 0, px(4), px(12));
        list.addView(note);
        return note;
    }

    void facts(String description, String[][] facts) {
        list.addView(SettingsRows.buildInfoList(context, density, font, null, description, facts));
    }

    /** The deep glass of {@link SettingsRows#solidPanel}, for sheets shown over a dark veil. */
    void solid() {
        root.setBackground(SettingsRows.solidPanel(root.getResources().getDisplayMetrics().density));
    }

    void view(View view) {
        list.addView(view);
    }

    LinearLayout row(String id, int iconRes, String label, String purpose, Supplier<String> value, Runnable action) {
        return add(id, iconRes, SettingsRows.buildCardRow(context, density, font, null, label, purpose, value, action));
    }

    LinearLayout toggle(String id, int iconRes, String label, String purpose, boolean checked,
                        SettingsRows.SwitchCallback changed) {
        return add(id, iconRes, SettingsRows.buildSwitchRow(context, density, font, null, label, purpose, checked, changed));
    }

    /** One of several. The current one carries a tick and the first focus; choosing closes the popup. */
    LinearLayout choice(String id, int iconRes, String label, String purpose, boolean current, Runnable chosen) {
        ImageView tick = null;
        if (current) {
            tick = SettingsRows.glyph(context, R.drawable.ic_check);
            tick.setLayoutParams(new LinearLayout.LayoutParams(px(22), px(22)));
            tick.setTag("settings.tick");
        }
        LinearLayout row = SettingsRows.buildRow(context, density, font, null, label, purpose, tick);
        row.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog.dismiss();
            chosen.run();
        });
        if (current) {
            row.setSelected(true);
            firstFocus = row;
        }
        return add(id, iconRes, row);
    }

    private LinearLayout add(String id, int iconRes, LinearLayout row) {
        SettingsRows.addIcon(row, density, iconRes);
        if (id != null) row.setTag(id);
        list.addView(row);
        return row;
    }

    /** {@code inputType} 0 is plain text. The keyboard's Done key presses the main button. */
    EditText input(String hint, String text, int inputType) {
        EditText input = new EditText(context);
        input.setSingleLine(true);
        if (inputType != 0) input.setInputType(inputType);
        else input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setHint(hint);
        input.setContentDescription(hint);
        if (text != null) {
            input.setText(text);
            input.setSelection(input.getText().length());
        }
        input.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        input.setTextColor(TvUiTokens.TEXT_PRIMARY);
        input.setHintTextColor(TvUiTokens.TEXT_SECONDARY);
        input.setTypeface(font, Typeface.NORMAL);
        input.setPadding(px(TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP), 0,
                px(TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP), 0);
        input.setBackground(SettingsRows.capsule(context, density, TvUiTokens.NAV_ROW_RADIUS_DP));
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE || primary == null) return false;
            primary.performClick();
            return true;
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(48));
        lp.bottomMargin = px(TvUiTokens.SETTINGS_ROW_GAP_DP + 2);
        list.addView(input, lp);
        if (firstFocus == null) firstFocus = input;
        return input;
    }

    /** The button that does what the title says. It stays open unless the action closes it. */
    TextView primary(String label, Runnable action) {
        primary = button(label, "settings.primary", action);
        return primary;
    }

    SettingsSheet cancel(String label) {
        button(label, "settings.cancel", dialog::cancel);
        return this;
    }

    private TextView button(String label, String tag, Runnable action) {
        if (buttons == null) {
            buttons = new LinearLayout(context);
            buttons.setGravity(Gravity.END);
            buttons.setPadding(0, px(8), 0, 0);
        }
        TextView button = new TextView(context);
        button.setText(label);
        button.setTag(tag);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        button.setTextColor(TvUiTokens.TEXT_PRIMARY);
        button.setTypeface(font, Typeface.BOLD);
        button.setPadding(px(20), 0, px(20), 0);
        button.setMinWidth(px(120));
        button.setFocusable(true);
        button.setClickable(true);
        button.setDefaultFocusHighlightEnabled(false);
        button.setBackground(SettingsRows.capsule(context, density, TvUiTokens.NAV_ROW_RADIUS_DP));
        button.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, px(TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP));
        if (buttons.getChildCount() > 0) lp.setMarginStart(px(10));
        buttons.addView(button, lp);
        return button;
    }

    /** Start on Cancel: for anything that cannot be undone. */
    SettingsSheet focusCancel() {
        firstFocus = buttons.findViewWithTag("settings.cancel");
        return this;
    }

    SettingsSheet focus(View view) {
        firstFocus = view;
        return this;
    }

    void setSummary(String text) {
        summary = text;
        TextView line = root.findViewWithTag("settings.summary");
        if (line != null) line.setText(text);
    }

    /** Runs when the popup is left with Back, Left, the arrow or Cancel, not when it did its job. */
    SettingsSheet onBack(Runnable action) {
        dialog.setOnCancelListener(d -> {
            if (usable(context)) action.run();
        });
        return this;
    }

    AlertDialog show(int widthDp) {
        Runnable back = buttons == null ? () -> {
            dialog.cancel();  // heard as the popup closing
        } : null;
        LinearLayout header = SettingsRows.pageHeader(context, density, font, icon, title, summary, back);
        root.addView(header);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (list.getChildCount() == 0) scroll.setVisibility(View.GONE);
        if (buttons != null) root.addView(buttons);

        boolean[] moved = new boolean[1];
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            moved[0] = keyCode >= KeyEvent.KEYCODE_DPAD_UP && keyCode <= KeyEvent.KEYCODE_DPAD_RIGHT;
            View focused = root.findFocus();
            if (focused == null || focused instanceof EditText) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && buttons == null
                    && focused.focusSearch(View.FOCUS_LEFT) == null) {
                if (event.getRepeatCount() == 0) dialog.cancel();
                return true;
            }
            // A long list must not stand between the remote and Save.
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && primary != null
                    && focused.focusSearch(View.FOCUS_RIGHT) == null) {
                return primary.requestFocus();
            }
            return false;
        });
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((before, now) -> {
            if (moved[0] && before != null && now != null) SoundEffects.playNav();
            moved[0] = false;
        });
        root.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (hasFocus) SettingsRows.refreshValues(list);
        });
        dialog.show();
        // The window itself is clear: the popup's glass is painted once, by the sheet.
        TvDialogStyle.applyCustom(dialog, context, widthDp, 0, 0.5f);
        ModernSettingsDialog.centreOnPage(dialog);

        View target = firstFocus;
        if (target == null && primary != null) target = primary;
        for (int i = 0; target == null && i < list.getChildCount(); i++) {
            if (list.getChildAt(i).isFocusable()) target = list.getChildAt(i);
        }
        if (target == null) target = header.findViewWithTag("settings.back");
        if (target != null) target.requestFocus();
        return dialog;
    }

    static boolean usable(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper && !(current instanceof Activity)) {
            current = ((ContextWrapper) current).getBaseContext();
        }
        return !(current instanceof Activity)
                || !((Activity) current).isFinishing() && !((Activity) current).isDestroyed();
    }

    /** A question with one action. {@code action} runs after the popup has closed. */
    static SettingsSheet question(Context context, int icon, String title, String message,
                                  String actionLabel, Runnable action) {
        SettingsSheet sheet = new SettingsSheet(context, icon, title, null);
        sheet.note(message);
        sheet.cancel(context.getString(R.string.cancel_action));
        sheet.primary(actionLabel, () -> {
            sheet.dialog.dismiss();
            action.run();
        });
        return sheet;
    }
}
