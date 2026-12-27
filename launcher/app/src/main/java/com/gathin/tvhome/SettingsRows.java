package com.gathin.tvhome;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The pieces every settings surface is built from: the popup itself, its pages, and each popup that
 * opens from it ({@link SettingsSheet}). One height, one padding, one type scale, one cursor.
 */
final class SettingsRows {
    private static final Map<String, Integer> ICONS = new HashMap<>();

    static {
        ICONS.put("profile.rename", R.drawable.ic_pencil);
        ICONS.put("profile.avatars", R.drawable.ic_wallpaper);
        ICONS.put("profile.list", R.drawable.ic_people);
        ICONS.put("profile.parental", R.drawable.ic_shield_child);
        ICONS.put("profile.avatar.upload", R.drawable.ic_upload);
        ICONS.put("profile.avatar.default", R.drawable.ic_person);
        ICONS.put("profile.add", R.drawable.ic_plus);
        ICONS.put("profile.child-mode", R.drawable.ic_shield_child);
        ICONS.put("profile.lock-apps", R.drawable.ic_lock);
        ICONS.put("profile.hide-apps", R.drawable.ic_eye_off);
        ICONS.put("profile.pin", R.drawable.ic_key);
        ICONS.put("profile.timer", R.drawable.ic_timer);
        ICONS.put("profile.family", R.drawable.ic_cake);
        ICONS.put("family.add", R.drawable.ic_upload);
        ICONS.put("family.music", R.drawable.ic_music);
        ICONS.put("profile.watch-timer", R.drawable.ic_timer);
        ICONS.put("timer.status", R.drawable.ic_timer);
        ICONS.put("timer.service", R.drawable.ic_remote);
        ICONS.put("timer.start", R.drawable.ic_play);
        ICONS.put("timer.add", R.drawable.ic_plus);
        ICONS.put("timer.stop", R.drawable.ic_close);
        ICONS.put("timer.daily", R.drawable.ic_standby_clock);
        ICONS.put("timer.used", R.drawable.ic_info);
        ICONS.put("timer.bedtime", R.drawable.ic_sleep);
        ICONS.put("timer.bed-start", R.drawable.ic_sleep);
        ICONS.put("timer.bed-end", R.drawable.ic_weather_sun);
        ICONS.put("timer.warn", R.drawable.ic_timer);
        ICONS.put("timer.end", R.drawable.ic_power);
        ICONS.put("timer.auto-off", R.drawable.ic_sleep);
        ICONS.put("timer.pin", R.drawable.ic_key);
        ICONS.put("home.apps-order", R.drawable.ic_apps_manage);
        ICONS.put("home.apps-hide", R.drawable.ic_eye_off);
        ICONS.put("home.apps-remove", R.drawable.ic_trash);
        ICONS.put("home.dock-orientation", R.drawable.ic_dock);
        ICONS.put("home.dock-capacity", R.drawable.ic_grid);
        ICONS.put("home.location-pill", R.drawable.ic_header_mountain);
        ICONS.put("home.weather", R.drawable.ic_weather_cloud);
        ICONS.put("home.interface-sound", R.drawable.ic_sound);
        ICONS.put("appearance.wallpaper-collection", R.drawable.ic_wallpaper);
        ICONS.put("appearance.wallpaper-interval", R.drawable.ic_standby_clock);
        ICONS.put("appearance.custom-wallpaper", R.drawable.ic_upload);
        ICONS.put("effects.glass", R.drawable.ic_layers);
        ICONS.put("effects.icon-animation", R.drawable.ic_sparkle);
        ICONS.put("effects.icon-glow", R.drawable.ic_weather_sun);
        ICONS.put("effects.weather", R.drawable.ic_weather_rain);
        ICONS.put("prayer.location", R.drawable.ic_location);
        ICONS.put("prayer.source", R.drawable.ic_mosque);
        ICONS.put("general.backup", R.drawable.ic_upload);
        ICONS.put("prayer.azan", R.drawable.ic_sound);
        ICONS.put("prayer.panel", R.drawable.ic_mosque);
        ICONS.put("prayer.daily-ayah", R.drawable.ic_book);
        ICONS.put("prayer.ramadan", R.drawable.wx_moon);
        ICONS.put("prayer.hijri-offset", R.drawable.ic_wx_calendar);
        ICONS.put("standby.enabled", R.drawable.ic_standby_clock);
        ICONS.put("standby.preview", R.drawable.ic_play);
        ICONS.put("standby.use-photos", R.drawable.ic_wallpaper);
        ICONS.put("standby.upload", R.drawable.ic_upload);
        ICONS.put("standby.clear-photos", R.drawable.ic_trash);
        ICONS.put("standby.position", R.drawable.ic_move);
        ICONS.put("standby.shape", R.drawable.ic_grid);
        ICONS.put("standby.android-screensaver", R.drawable.ic_sleep);
        ICONS.put("standby.screen-off", R.drawable.ic_power);
        ICONS.put("standby.times", R.drawable.ic_check);
        ICONS.put("standby.screensaver-after", R.drawable.ic_timer);
        ICONS.put("standby.times-restore", R.drawable.ic_restart);
        ICONS.put("device.default-launcher", R.drawable.ic_header_home);
        ICONS.put("device.home-key", R.drawable.ic_remote);
        ICONS.put("device.input-key", R.drawable.ic_input);
        ICONS.put("device.notification-access", R.drawable.ic_music);
        ICONS.put("device.power", R.drawable.ic_power);
        ICONS.put("device.restart", R.drawable.ic_restart);
        ICONS.put("device.clear-cache", R.drawable.ic_clean);
        ICONS.put("device.information", R.drawable.ic_info);
        ICONS.put("general.language", R.drawable.ic_language);
        ICONS.put("general.setup", R.drawable.ic_sparkle);
        ICONS.put("general.updates", R.drawable.ic_update);
        ICONS.put("general.info-actions", R.drawable.ic_info);
        ICONS.put("general.android-settings", R.drawable.ic_settings);
    }

    private SettingsRows() { }

    interface SwitchCallback {
        void onChanged(boolean isChecked);
    }

    /** The picture of a control, or 0: rows that show a person or an app bring their own. */
    static int iconFor(String id) {
        Integer icon = id == null ? null : ICONS.get(id);
        return icon == null ? 0 : icon;
    }

    static void addIcon(LinearLayout row, float density, int iconRes) {
        if (iconRes == 0) return;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (22 * density), (int) (22 * density));
        lp.setMarginEnd((int) (16 * density));
        row.addView(glyph(row.getContext(), iconRes), 0, lp);
    }

    /** An arrow promises that something opens; a switch or a tick acts at once and has none. */
    static LinearLayout withArrow(Context ctx, float density, View value) {
        LinearLayout end = new LinearLayout(ctx);
        end.setGravity(Gravity.CENTER_VERTICAL);
        if (value != null) end.addView(value);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams((int) (20 * density), (int) (20 * density));
        arrowLp.setMarginStart((int) (8 * density));
        end.addView(glyph(ctx, R.drawable.ic_chevron_right), arrowLp);
        return end;
    }

    /**
     * Every capsule of the popup: the home screen's own light glass when idle, the same glass lit up
     * with the blue edge under the cursor.
     */
    static Drawable capsule(Context ctx, float density, float radiusDp) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, lit(ctx, density, radiusDp, true));
        states.addState(new int[]{android.R.attr.state_selected}, lit(ctx, density, radiusDp, false));
        states.addState(new int[0], UniversalGlassMaterial.controlIdle(ctx, density, radiusDp,
                TvUiTokens.SURFACE_IDLE, TvUiTokens.DISABLED_BORDER));
        return states;
    }

    private static GradientDrawable lit(Context ctx, float density, float radiusDp, boolean cursor) {
        GradientDrawable shape = UniversalGlassMaterial.isGlassEnabled(ctx)
                ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, cursor
                        ? new int[]{0x40FFFFFF, 0x24FFFFFF} : new int[]{0x30FFFFFF, 0x1EFFFFFF})
                : new GradientDrawable();
        if (!UniversalGlassMaterial.isGlassEnabled(ctx)) {
            shape.setColor(cursor ? TvUiTokens.SURFACE_FOCUSED : TvUiTokens.SURFACE_SELECTED);
        }
        shape.setCornerRadius(radiusDp * density);
        shape.setStroke(Math.max(1, Math.round((cursor ? 2f : 1f) * density)),
                cursor ? TvUiTokens.SETTINGS_CURSOR : TvUiTokens.NAV_SELECTION_BORDER);
        return shape;
    }

    /** One sheet of glass for the popup and for everything that opens from it. */
    static Drawable panel(Context ctx, View owner, float density) {
        Drawable glass = UniversalGlassMaterial.panel(ctx, owner, density, TvUiTokens.POPUP_RADIUS_DP,
                TvUiTokens.SHELL, TvUiTokens.BORDER);
        if (!UniversalGlassMaterial.isGlassEnabled(ctx)) return glass;
        // Lighter at the top, deeper at the bottom: the glass reads fresh and the long texts stay clear.
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{TvUiTokens.SETTINGS_PANEL_SHADE_TOP, TvUiTokens.SETTINGS_PANEL_SHADE});
        shade.setCornerRadius(TvUiTokens.POPUP_RADIUS_DP * density);
        return new LayerDrawable(new Drawable[]{glass, shade});
    }

    /**
     * Deep, quiet glass for screens over a dark veil (time is up): no picture shows through it, so it
     * matches the darkness around it instead of a bright wallpaper patch.
     */
    static Drawable solidPanel(float density) {
        GradientDrawable panel = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF2222C38, 0xF2151C25});
        panel.setCornerRadius(TvUiTokens.POPUP_RADIUS_DP * density);
        panel.setStroke(Math.max(1, Math.round(density)), 0x38FFFFFF);
        return panel;
    }

    static ImageView glyph(Context ctx, int iconRes) {
        ImageView icon = new ImageView(ctx);
        icon.setImageResource(iconRes);
        icon.setColorFilter(TvUiTokens.TEXT_PRIMARY);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    /** Icon, name and purpose of a page. A page behind another one starts with a way back. */
    static LinearLayout pageHeader(Context ctx, float density, Typeface font, int iconRes,
                                           String title, String summary, Runnable back) {
        LinearLayout header = new LinearLayout(ctx);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, (int) (8 * density));
        ImageView icon = glyph(ctx, back == null ? iconRes : R.drawable.ic_chevron_left);
        int size = (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density);
        int inset = (int) ((back == null ? 5 : 8) * density);
        icon.setPadding(inset, inset, inset, inset);
        if (back != null) {
            icon.setTag("settings.back");
            icon.setFocusable(true);
            icon.setClickable(true);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            icon.setContentDescription(ctx.getString(R.string.back_action));
            icon.setBackground(capsule(ctx, density, TvUiTokens.NAV_ROW_RADIUS_DP));
            icon.setOnClickListener(v -> back.run());
        }
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(size, size);
        iconLp.setMarginEnd((int) (12 * density));
        header.addView(icon, iconLp);

        LinearLayout words = new LinearLayout(ctx);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(ctx);
        name.setText(title);
        name.setTextSize(TvUiTokens.SETTINGS_PAGE_TITLE_SP);
        name.setTextColor(TvUiTokens.TEXT_PRIMARY);
        name.setTypeface(font, Typeface.BOLD);
        words.addView(name);
        TextView purpose = new TextView(ctx);
        purpose.setText(summary);
        purpose.setTextSize(TvUiTokens.SETTINGS_ROW_SUMMARY_SP);
        purpose.setTextColor(TvUiTokens.TEXT_SECONDARY);
        purpose.setTypeface(font, Typeface.NORMAL);
        purpose.setTag("settings.summary");
        if (summary == null || summary.isEmpty()) purpose.setVisibility(View.GONE);
        words.addView(purpose);
        header.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    static TextView sectionLabel(Context ctx, Typeface font, String title) {
        float density = ctx.getResources().getDisplayMetrics().density;
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextSize(TvUiTokens.SETTINGS_SECTION_SP);
        tv.setTextColor(TvUiTokens.ACCENT_SECTION);
        tv.setTypeface(font, Typeface.BOLD);
        tv.setPadding((int) (4 * density), (int) (8 * density), 0, (int) (8 * density));
        return tv;
    }

    static void addSectionHeader(LinearLayout root, Typeface font, String title) {
        root.addView(sectionLabel(root.getContext(), font, title));
    }

    /** The current value of a setting, shown at the end of its row and read again when the window returns. */
    static final class ValueView extends TextView {
        private final Supplier<String> source;

        ValueView(Context ctx, Supplier<String> source) {
            super(ctx);
            this.source = source;
            refresh();
        }

        void refresh() {
            setText(source.get());
        }
    }

    static void refreshValues(View view) {
        if (view instanceof ValueView) ((ValueView) view).refresh();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) refreshValues(group.getChildAt(i));
        }
    }

    /** One settings capsule: title and summary, then whatever the row ends with. */
    static LinearLayout buildRow(Context ctx, float density, Typeface font, String id,
                                         String title, String subtitle, View trailing) {
        int padH = (int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density);
        int padV = (int) (TvUiTokens.SETTINGS_ROW_PADDING_VERTICAL_DP * density);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(padH, padV, padH, padV);
        card.setMinimumHeight((int) (TvUiTokens.SETTINGS_ROW_MIN_HEIGHT_DP * density));
        card.setFocusable(true);
        card.setClickable(true);
        card.setContentDescription(title);
        card.setId(View.generateViewId());
        if (id != null) card.setTag(id);
        card.setBackground(capsule(ctx, density, TvUiTokens.NAV_ROW_RADIUS_DP));

        addIcon(card, density, iconFor(id));
        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        tvTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvTitle.setTypeface(font, Typeface.BOLD);
        textCol.addView(tvTitle);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextSize(TvUiTokens.SETTINGS_ROW_SUMMARY_SP);
            tvSub.setTextColor(TvUiTokens.TEXT_SECONDARY);
            tvSub.setTypeface(font, Typeface.NORMAL);
            tvSub.setPadding(0, (int) (1 * density), 0, 0);
            if (id != null) {
                // On a page every capsule is as tall as its neighbours; popups may explain more.
                tvSub.setSingleLine(true);
                tvSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            textCol.addView(tvSub);
        }
        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailing != null) {
            LinearLayout.LayoutParams trailingLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            trailingLp.setMarginStart((int) (14 * density));
            card.addView(trailing, trailingLp);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (TvUiTokens.SETTINGS_ROW_GAP_DP * density);
        card.setLayoutParams(lp);
        return card;
    }

    static ValueView valueLabel(Context ctx, Typeface font, Supplier<String> value) {
        ValueView label = new ValueView(ctx, value);
        label.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        label.setTextColor(TvUiTokens.ACCENT_SECTION);
        label.setTypeface(font, Typeface.BOLD);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setMaxWidth((int) (190 * ctx.getResources().getDisplayMetrics().density));
        return label;
    }

    /** A row that opens something. {@code value} may be null when there is nothing to report. */
    static LinearLayout buildCardRow(Context ctx, float density, Typeface font, String id, String title,
                                             String subtitle, Supplier<String> value, Runnable action) {
        LinearLayout card = buildRow(ctx, density, font, id, title, subtitle,
                withArrow(ctx, density, value == null ? null : valueLabel(ctx, font, value)));
        card.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (action != null) action.run();
        });
        return card;
    }

    static LinearLayout buildSwitchRow(Context ctx, float density, Typeface font, String id, String title,
                                               String subtitle, boolean isChecked, SwitchCallback callback) {
        Switch sw = new Switch(ctx);
        sw.setChecked(isChecked);
        sw.setFocusable(false);
        sw.setClickable(false);
        // White is on, grey is off; blue stays the cursor's.
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{TvUiTokens.TEXT_PRIMARY, TvUiTokens.SETTINGS_SWITCH_OFF}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{TvUiTokens.ACCENT_SECTION, TvUiTokens.SETTINGS_SWITCH_OFF}));
        LinearLayout card = buildRow(ctx, density, font, id, title, subtitle, sw);
        card.setOnClickListener(v -> {
            boolean newVal = !sw.isChecked();
            SoundEffects.playToggle(newVal);
            sw.setChecked(newVal);
            if (callback != null) callback.onChanged(newVal);
        });
        return card;
    }

    /** Facts in one capsule. It takes the cursor only so that the pane can scroll down to it. */
    static LinearLayout buildInfoList(Context ctx, float density, Typeface font, String id,
                                              String description, String[][] facts) {
        int padH = (int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density);
        int padV = (int) (TvUiTokens.SETTINGS_ROW_PADDING_VERTICAL_DP * density);
        LinearLayout card = buildRow(ctx, density, font, id, description, null, null);
        card.removeAllViews();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(padH, padV, padH, padV);
        card.setClickable(false);
        for (String[] fact : facts) {
            LinearLayout line = new LinearLayout(ctx);
            line.setPadding(0, (int) (3 * density), 0, (int) (3 * density));
            TextView name = new TextView(ctx);
            name.setText(fact[0]);
            name.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            name.setTextColor(TvUiTokens.TEXT_SECONDARY);
            name.setTypeface(font, Typeface.NORMAL);
            line.addView(name, new LinearLayout.LayoutParams((int) (190 * density), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView value = new TextView(ctx);
            value.setText(fact[1]);
            value.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            value.setTextColor(TvUiTokens.TEXT_PRIMARY);
            value.setTypeface(font, Typeface.BOLD);
            line.addView(value, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(line);
        }
        return card;
    }
}
