package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Single-owner DPAD state machine for the live standby widget editor. */
final class StandbyWidgetEditor {
    private StandbyWidgetEditor() { }

    static void show(Activity activity, FrameLayout host, View widget, float density,
                     Runnable reapply, Runnable onClose) {
        if (activity == null || host == null || widget == null
                || !(host.getParent() instanceof ViewGroup)) return;

        final ViewGroup originalParent = (ViewGroup) host.getParent();
        final int originalIndex = originalParent.indexOfChild(host);
        final ViewGroup.LayoutParams originalParams = host.getLayoutParams();
        final float startX = widget.getTranslationX();
        final float startY = widget.getTranslationY();
        final float step = Math.max(4f, 12f * density);
        final SharedPreferences prefs = activity.getSharedPreferences(
                "standby_prefs", Activity.MODE_PRIVATE);

        final boolean[] finished = {false};
        final int[] mode = {0}; // 0 = move widget, 1 = choose action
        final int[] selectedAction = {0};
        final TextView[] actionViews = new TextView[4];
        // The shape can be changed here too, live: OK on Shape steps through the four.
        final String startShape = prefs.getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE);
        final String[] shape = {startShape};
        final boolean[] centred = {false, false};
        final LinearLayout[] keyHints = new LinearLayout[1];
        final Runnable[] cancel = {null};
        final Runnable[] perform = {null};
        final Runnable[] placeBar = {null};
        StandbyWidgetLayoutController.previewShape = startShape;

        Dialog dialog = new Dialog(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (finished[0]) return true;
                if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                int key = event.getKeyCode();
                if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
                    if (cancel[0] != null) cancel[0].run();
                    return true;
                }
                if (mode[0] == 0) {
                    float maxX = Math.max(0f, host.getWidth() - widget.getWidth());
                    float maxY = Math.max(0f, host.getHeight() - widget.getHeight());
                    float x = widget.getTranslationX();
                    float y = widget.getTranslationY();
                    // Held down, it goes three times as far a step.
                    float move = event.getRepeatCount() > 4 ? step * 3f : step;
                    if (key == KeyEvent.KEYCODE_DPAD_LEFT) x -= move;
                    else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) x += move;
                    else if (key == KeyEvent.KEYCODE_DPAD_UP) y -= move;
                    else if (key == KeyEvent.KEYCODE_DPAD_DOWN) y += move;
                    else if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                        mode[0] = 1;
                        renderActionSelection(actionViews, selectedAction[0], density);
                        showKeys(keyHints[0], 1, density);
                    }
                    // Held at an edge it stays there; the edge sounds once.
                    float maxXNow = maxX, maxYNow = maxY;
                    if (mode[0] == 0 && event.getRepeatCount() == 0
                            && ((x < 0f && widget.getTranslationX() <= 0f) || (x > maxXNow && widget.getTranslationX() >= maxXNow)
                            || (y < 0f && widget.getTranslationY() <= 0f) || (y > maxYNow && widget.getTranslationY() >= maxYNow))) {
                        SoundEffects.playBump();
                    }
                    // Close to the middle it settles exactly there, and a guide line shows it.
                    if (mode[0] == 0) {
                        centred[0] = Math.abs(x - maxX / 2f) < step * 0.75f;
                        centred[1] = Math.abs(y - maxY / 2f) < step * 0.75f;
                        if (centred[0]) x = maxX / 2f;
                        if (centred[1]) y = maxY / 2f;
                    }
                    widget.setTranslationX(Math.max(0f, Math.min(maxX, x)));
                    widget.setTranslationY(Math.max(0f, Math.min(maxY, y)));
                    if (placeBar[0] != null) placeBar[0].run();
                    host.findViewWithTag("standby_widget_editor").invalidate();
                    return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    int delta = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    selectedAction[0] = (selectedAction[0] + delta + actionViews.length)
                            % actionViews.length;
                    renderActionSelection(actionViews, selectedAction[0], density);
                } else if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    mode[0] = 0;
                    renderActionSelection(actionViews, -1, density);
                    showKeys(keyHints[0], 0, density);
                    if (placeBar[0] != null) placeBar[0].run();
                    host.findViewWithTag("standby_widget_editor").invalidate();
                } else if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                    if (perform[0] != null) perform[0].run();
                }
                if (placeBar[0] != null) placeBar[0].run();
                return true;
            }
        };

        FrameLayout windowRoot = new FrameLayout(activity);
        windowRoot.setTag("standby_widget_root");
        windowRoot.setFocusable(true);
        windowRoot.setFocusableInTouchMode(true);
        windowRoot.setBackgroundColor(Color.TRANSPARENT);
        dialog.setContentView(windowRoot);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        // The widget being moved is outlined: dashed while it moves, quiet while a button is chosen.
        Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(Math.max(1f, 2f * density));
        DashPathEffect dashes = new DashPathEffect(new float[]{10f * density, 6f * density}, 0f);
        FrameLayout overlay = new FrameLayout(activity) {
            @Override protected void dispatchDraw(Canvas canvas) {
                // Measured afresh each frame from the widget as laid out now: a new shape's size, never the last one's.
                Rect bounds = new Rect(0, 0, widget.getWidth(), widget.getHeight());
                if (widget.getParent() != null && bounds.width() > 0) {
                    try {
                        host.offsetDescendantRectToMyCoords(widget, bounds);
                    } catch (IllegalArgumentException notInside) {
                        super.dispatchDraw(canvas);
                        return;
                    }
                    RectF box = new RectF(bounds);
                    box.offset(widget.getTranslationX(), widget.getTranslationY());
                    float pad = 8f * density;
                    box.inset(-pad, -pad);
                    boolean moving = mode[0] == 0;
                    outline.setColor(moving ? 0xE6FFFFFF : 0x59FFFFFF);
                    outline.setPathEffect(moving ? dashes : null);
                    canvas.drawRoundRect(box, 24f * density, 24f * density, outline);
                    if (moving && (centred[0] || centred[1])) {
                        outline.setColor(0x99FFFFFF);
                        outline.setPathEffect(dashes);
                        if (centred[0]) canvas.drawLine(getWidth() / 2f, 0, getWidth() / 2f, getHeight(), outline);
                        if (centred[1]) canvas.drawLine(0, getHeight() / 2f, getWidth(), getHeight() / 2f, outline);
                    }
                }
                super.dispatchDraw(canvas);
            }
        };
        overlay.setWillNotDraw(false);
        overlay.setTag("standby_widget_editor");
        overlay.setFocusable(false);
        overlay.setClickable(false);
        overlay.setBackgroundColor(0x1F000000);

        // Top: what this is, and what each key does now, as chips like the settings footer.
        // One slim row in the standby screen's own clear glass: it takes its colour from the photo behind.
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Math.round(18*density), Math.round(10*density), Math.round(18*density), Math.round(10*density));
        top.setBackground(new StandbyGlass(top, 22f * density, density, false));
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView titleIcon = SettingsRows.glyph(activity, R.drawable.ic_move);
        titleRow.addView(titleIcon, new LinearLayout.LayoutParams(Math.round(20*density), Math.round(20*density)));
        TextView title = new TextView(activity);
        title.setText(R.string.widget_editor_title);
        title.setTextColor(TvUiTokens.TEXT_PRIMARY);
        title.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        title.setTypeface(activity.getResources().getFont(R.font.inter), Typeface.BOLD);
        title.setPadding(Math.round(10*density), 0, 0, 0);
        titleRow.addView(title);
        top.addView(titleRow);
        View split = new View(activity);
        split.setBackgroundColor(0x4DFFFFFF);
        LinearLayout.LayoutParams splitLp = new LinearLayout.LayoutParams(Math.max(1, Math.round(density)),
                Math.round(18*density));
        splitLp.setMarginStart(Math.round(16*density));
        splitLp.setMarginEnd(Math.round(16*density));
        top.addView(split, splitLp);
        LinearLayout hints = new LinearLayout(activity);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        keyHints[0] = hints;
        top.addView(hints);
        showKeys(hints, 0, density);
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        topLp.topMargin = Math.round(24*density);
        overlay.addView(top, topLp);

        // Bottom: three capsules with their icons, in the settings popup's glass.
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(Math.round(10*density), Math.round(10*density),
                Math.round(10*density), Math.round(10*density));
        actions.setBackground(new StandbyGlass(actions, 24f * density, density, false));
        int[] labels = {R.string.widget_editor_save, R.string.widget_editor_cancel, R.string.widget_editor_reset,
                R.string.standby_shape_title};
        int[] icons = {R.drawable.ic_check, R.drawable.ic_close, R.drawable.ic_restart, R.drawable.ic_apps_manage};
        Typeface font = activity.getResources().getFont(R.font.inter);
        for (int i = 0; i < labels.length; i++) {
            TextView button = new TextView(activity);
            actionViews[i] = button;
            button.setText(labels[i]);
            button.setTextColor(TvUiTokens.TEXT_PRIMARY);
            button.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            button.setTypeface(font, Typeface.BOLD);
            button.setGravity(Gravity.CENTER);
            android.graphics.drawable.Drawable glyph = activity.getDrawable(icons[i]).mutate();
            glyph.setTint(TvUiTokens.TEXT_PRIMARY);
            int size = Math.round(16*density);
            glyph.setBounds(0, 0, size, size);
            button.setCompoundDrawablesRelative(glyph, null, null, null);
            button.setCompoundDrawablePadding(Math.round(8*density));
            button.setMinWidth(Math.round(116*density));
            button.setPadding(Math.round(18*density), 0, Math.round(20*density), 0);
            // Focus only shows the cursor: every key still goes through this dialog's own handler.
            button.setFocusable(true);
            button.setClickable(false);
            button.setDefaultFocusHighlightEnabled(false);
            button.setBackground(clearCapsule(density));
            if (i == 3) button.setText(shapeLabel(activity, shape[0]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP*density));
            if (i > 0) lp.leftMargin = Math.round(10*density);
            actions.addView(button, lp);
        }
        FrameLayout.LayoutParams actionsLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        actionsLp.bottomMargin = Math.round(28*density);
        overlay.addView(actions, actionsLp);

        // While moving, the buttons wait at the bottom, faint where they cover the widget. Once OK is pressed
        // they come up just above the widget (or under it, near the top), clear of it, to Save, Cancel or Reset.
        placeBar[0] = () -> {
            if (actions.getHeight() == 0 || overlay.getHeight() == 0) return;
            // The bar rests at the bottom in the middle, whatever is being chosen. Only when the widget would
            // touch it does it step aside, to the free side of the widget: above it, or else below it.
            float gap = 14f * density;
            float widgetLeft = widget.getLeft() + widget.getTranslationX();
            float widgetRight = widgetLeft + widget.getWidth();
            float widgetTop = widget.getTop() + widget.getTranslationY();
            float widgetBottom = widgetTop + widget.getHeight();
            float restingTop = overlay.getHeight() - actionsLp.bottomMargin - actions.getHeight();
            float topLimit = top.getBottom() + gap;
            boolean touches = widgetLeft < actions.getRight() + gap && widgetRight > actions.getLeft() - gap
                    && widgetBottom > restingTop - gap && widgetTop < restingTop + actions.getHeight() + gap;
            float target = restingTop;
            if (touches) {
                float above = widgetTop - gap - actions.getHeight();
                float below = widgetBottom + gap;
                if (above >= topLimit) target = above;
                else if (below + actions.getHeight() <= overlay.getHeight() - gap) target = below;
                else target = topLimit;
            }
            float by = target - restingTop;
            if (Math.abs(actions.getTranslationY() - by) < 0.5f) return;
            actions.animate().cancel();
            actions.animate().translationY(by).setDuration(200)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            actions.setAlpha(1f);
        };
        // The outline and the buttons follow every change of the widget's size (a new shape) or place.
        widget.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (finished[0]) {
                    v.removeOnLayoutChangeListener(this);
                    return;
                }
                float maxX = Math.max(0f, host.getWidth() - v.getWidth());
                float maxY = Math.max(0f, host.getHeight() - v.getHeight());
                v.setTranslationX(Math.max(0f, Math.min(maxX, v.getTranslationX())));
                v.setTranslationY(Math.max(0f, Math.min(maxY, v.getTranslationY())));
                overlay.invalidate();
                placeBar[0].run();
            }
        });
        actions.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeBar[0].run());

        cancel[0] = () -> {
            if (finished[0]) return;
            finished[0] = true;
            if (!shape[0].equals(startShape) && widget instanceof LinearLayout) {
                StandbyWidgetLayoutController.apply(activity, (LinearLayout) widget, density, startShape);
            }
            widget.setTranslationX(startX);
            widget.setTranslationY(startY);
            dialog.dismiss();
        };
        perform[0] = () -> {
            if (finished[0]) return;
            if (selectedAction[0] == 0) {
                float maxX = Math.max(0f, host.getWidth() - widget.getWidth());
                float maxY = Math.max(0f, host.getHeight() - widget.getHeight());
                float x = maxX <= 0f ? 0f : clamp(widget.getTranslationX() / maxX);
                float y = maxY <= 0f ? 0f : clamp(widget.getTranslationY() / maxY);
                if (!prefs.edit().putFloat(StandbyWidgetLayoutController.xKey(shape[0]), x)
                        .putFloat(StandbyWidgetLayoutController.yKey(shape[0]), y)
                        .putString("widget_layout", shape[0]).commit()) return;
                finished[0] = true;
                dialog.dismiss();
                if (reapply != null) reapply.run();
            } else if (selectedAction[0] == 1) {
                cancel[0].run();
            } else if (selectedAction[0] == 3) {
                // The next shape, shown at once where it belongs; Save keeps it, Cancel brings the old one back.
                String[] order = {StandbyWidgetLayoutController.COMPACT, StandbyWidgetLayoutController.LINEAR,
                        StandbyWidgetLayoutController.COLUMN, StandbyWidgetLayoutController.BENTANG};
                int at = 0;
                for (int i = 0; i < order.length; i++) if (order[i].equals(shape[0])) at = i;
                shape[0] = order[(at + 1) % order.length];
                StandbyWidgetLayoutController.previewShape = shape[0];
                if (widget instanceof LinearLayout) {
                    StandbyWidgetLayoutController.apply(activity, (LinearLayout) widget, density, shape[0]);
                }
                actionViews[3].setText(shapeLabel(activity, shape[0]));
                // Where this shape was last saved, or where it belongs; placed once its new size is known.
                String placed = shape[0];
                Runnable settle = () -> {
                    if (finished[0] || !placed.equals(shape[0])) return;
                    StandbyWidgetLayoutController.place(widget, prefs, placed, density);
                    overlay.invalidate();
                    placeBar[0].run();
                };
                widget.post(settle);
                widget.postDelayed(settle, 120);
            } else {
                float maxX = Math.max(0f, host.getWidth() - widget.getWidth());
                float maxY = Math.max(0f, host.getHeight() - widget.getHeight());
                // Back to where this shape belongs: Linear low in the middle, Column at the right, and so on.
                float[] home = StandbyWidgetLayoutController.defaultPosition(shape[0], maxX, density);
                widget.setTranslationX(maxX * home[0]);
                widget.setTranslationY(maxY * home[1]);
                mode[0] = 0;
                renderActionSelection(actionViews, -1, density);
                showKeys(keyHints[0], 0, density);
                overlay.invalidate();
            }
        };

        dialog.setOnDismissListener(ignored -> {
            finished[0] = true;
            StandbyWidgetLayoutController.previewShape = null;
            if (overlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            }
            if (host.getParent() instanceof ViewGroup) {
                ((ViewGroup) host.getParent()).removeView(host);
            }
            int index = Math.max(0, Math.min(originalIndex, originalParent.getChildCount()));
            originalParent.addView(host, index, originalParams);
            if (onClose != null) onClose.run();
        });

        // Reparent the actual standby view, preserving its photo, data bindings and child state.
        originalParent.removeView(host);
        windowRoot.addView(host, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.addView(overlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        dialog.show();
        SoundEffects.attach(dialog, false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        windowRoot.post(windowRoot::requestFocus);
        windowRoot.post(placeBar[0]);
    }

    private static void renderActionSelection(TextView[] actions, int selected, float density) {
        for (int i = 0; i < actions.length; i++) {
            TextView action = actions[i];
            if (action == null) continue;
            if (i == selected) action.requestFocus();
        }
        // Back to moving: the cursor leaves the buttons.
        if (selected < 0 && actions[0] != null) {
            View root = actions[0].getRootView().findViewWithTag("standby_widget_root");
            if (root != null) root.requestFocus();
        }
    }

    /** {@code mode} 0: moving the widget; 1: choosing a button. */
    private static void showKeys(LinearLayout hints, int mode, float density) {
        if (hints == null) return;
        hints.removeAllViews();
        android.content.Context ctx = hints.getContext();
        Typeface font = ctx.getResources().getFont(R.font.inter);
        int[][] pairs = mode == 0
                ? new int[][]{{R.string.key_arrows, R.string.widget_editor_hint_move},
                        {R.string.key_ok, R.string.widget_editor_hint_buttons},
                        {R.string.key_back, R.string.widget_editor_hint_cancel}}
                : new int[][]{{R.string.key_left_right, R.string.hint_choose},
                        {R.string.key_ok, R.string.widget_editor_hint_run},
                        {R.string.key_up_down, R.string.widget_editor_hint_back_to_move}};
        for (int[] pair : pairs) {
            TextView key = new TextView(ctx);
            key.setText(pair[0]);
            key.setTextColor(TvUiTokens.TEXT_PRIMARY);
            key.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
            key.setTypeface(font, Typeface.NORMAL);
            key.setIncludeFontPadding(false);
            key.setPadding(Math.round(7*density), Math.round(3*density), Math.round(7*density), Math.round(3*density));
            GradientDrawable cap = new GradientDrawable();
            cap.setCornerRadius(6*density);
            cap.setColor(0x26FFFFFF);
            cap.setStroke(Math.max(1, Math.round(density)), 0x4DFFFFFF);
            key.setBackground(cap);
            LinearLayout.LayoutParams keyLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            keyLp.setMarginStart(Math.round((hints.getChildCount() == 0 ? 0 : 16) * density));
            hints.addView(key, keyLp);
            TextView meaning = new TextView(ctx);
            meaning.setText(pair[1]);
            meaning.setTextColor(TvUiTokens.TEXT_SECONDARY);
            meaning.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
            meaning.setTypeface(font, Typeface.NORMAL);
            meaning.setPadding(Math.round(7*density), 0, 0, 0);
            hints.addView(meaning);
        }
    }

    /** "Bentuk: Ringkas" and so on. */
    private static String shapeLabel(android.content.Context ctx, String shape) {
        int name = StandbyWidgetLayoutController.LINEAR.equals(shape) ? R.string.standby_shape_linear
                : StandbyWidgetLayoutController.COLUMN.equals(shape) ? R.string.standby_shape_column
                : StandbyWidgetLayoutController.BENTANG.equals(shape) ? R.string.standby_shape_wide
                : R.string.standby_shape_compact;
        return ctx.getString(R.string.widget_editor_shape, ctx.getString(name));
    }

    /** A capsule of clear glass; the chosen one is brighter, with a full white rim. */
    private static android.graphics.drawable.Drawable clearCapsule(float density) {
        GradientDrawable chosen = new GradientDrawable();
        chosen.setCornerRadius(16f * density);
        chosen.setColor(0x40FFFFFF);
        chosen.setStroke(Math.max(1, Math.round(2f * density)), 0xE6FFFFFF);
        GradientDrawable idle = new GradientDrawable();
        idle.setCornerRadius(16f * density);
        idle.setColor(0x14FFFFFF);
        idle.setStroke(Math.max(1, Math.round(density)), 0x4DFFFFFF);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, chosen);
        states.addState(new int[]{}, idle);
        return states;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
