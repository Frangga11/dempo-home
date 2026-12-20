package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Window;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Single-frame Quick Settings glass surface. Existing actions remain owned by their modules. */
final class QuickSettingsDialog {
    interface Actions {
        String languageSummary();
        String powerTitle();
        String cacheTitle();
        String wallpaperIntervalSummary();
        void openInputs();
        void restart();
        void chooseLanguage();
        void openPowerMenu();
        void cleanCache();
        void nextPhoto();
        void chooseWallpaperInterval();
        void manageWallpaper();
        void openGlassSettings();
        void openAndroidSettings();
    }

    // Reuse the approved global Frosted Silver Glass material; this popup is not a second theme.
    private static final int PANEL_TEXT_PRIMARY = TvUiTokens.TEXT_PRIMARY;
    private static final int PANEL_TEXT_SECONDARY = TvUiTokens.TEXT_SECONDARY;
    private static final int CAPSULE_IDLE_FILL = 0x662D3741;
    private static final int CAPSULE_IDLE_BORDER = 0x559EABB8;
    private static final int CAPSULE_FOCUS_FILL = TvUiTokens.SURFACE_FOCUSED;
    private static final int CAPSULE_FOCUS_BORDER = TvUiTokens.FOCUS_BORDER;
    private static final int PANEL_FALLBACK_SURFACE = TvUiTokens.POPUP_SURFACE;
    private static final int PANEL_FALLBACK_BORDER = TvUiTokens.BORDER;
    private static final int TILE_HEIGHT_DP = 36;
    private static final int PANEL_HEIGHT_DP = 330;
    private static final int HALF_TILE_WIDTH_DP = 110;
    private static final int WIDE_TILE_WIDTH_DP = 225;
    private static final int CAPSULE_GAP_DP = 5;
    private static final int PANEL_VERTICAL_INSET_DP = 10;
    private static final int PANEL_SIDE_INSET_DP = 10;

    private QuickSettingsDialog() { }

    static AlertDialog show(Activity activity, android.widget.FrameLayout host, View settingsAnchor,
                            View dock, Actions actions, int initialFocus, Runnable onDismiss) {
        if (activity == null || host == null || settingsAnchor == null || dock == null || actions == null
                || activity.isFinishing() || activity.isDestroyed()) return null;

        float density = activity.getResources().getDisplayMetrics().density;
        int[] hostAt = new int[2], anchorAt = new int[2], dockAt = new int[2];
        host.getLocationOnScreen(hostAt);
        settingsAnchor.getLocationOnScreen(anchorAt);
        dock.getLocationOnScreen(dockAt);
        int hostWidth = host.getWidth() > 0 ? host.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        int hostHeight = host.getHeight() > 0 ? host.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        int topClearancePx = dp(density, 5);
        int bottomClearancePx = dp(density, 5);
        // This is the minimum allowed top boundary. When the fixed-height panel leaves
        // unused vertical space, that space is absorbed above the popup, not below it.
        int top = panelTopInHost(anchorAt[1], settingsAnchor.getHeight(), hostAt[1], topClearancePx);
        // The Dock can be bottom-anchored (horizontal carousel) or start-anchored
        // (vertical rail). Its top edge is a valid popup boundary only in the former mode.
        // A vertical rail spans the screen height, so use the Home bottom safe edge instead.
        int dockTop = isBottomAnchoredDock(dock) && dock.isShown() && dock.getHeight() > 0
                ? dockAt[1] - hostAt[1]
                : hostHeight - DockGeometry.safeBottomInsetPx(density);
        int availableHeight = availablePanelHeight(dockTop, top, bottomClearancePx);
        // Keep every action row the same height. Do not squeeze rows dynamically from screen
        // height: that made the panel's vertical rhythm change with device/window measurements.
        // The panel ends 5dp above the dock wherever it fits there; content is never clipped.
        int tileHeightDp = TILE_HEIGHT_DP;

        // The 245dp panel is positioned from the Settings-tab gear, so the popup header gear
        // sits on the same vertical axis as the navigation gear instead of being screen-centered.
        int width = dp(density, 245);
        if (hostWidth < width + dp(density, 24)) {
            android.util.Log.e("TvHome.QuickSettings", "Host is too narrow for the fixed 245dp panel");
            return null;
        }
        int settingsGearCenter = settingsIconCenterX(settingsAnchor, anchorAt[0], density) - hostAt[0];
        int panelLeft = settingsGearCenter - dp(density, 12) - dp(density, 18) / 2;
        panelLeft = Math.max(dp(density, 12), Math.min(panelLeft, hostWidth - width - dp(density, 12)));

        View[] controls = new View[QuickSettingsFocusGraph.COUNT];
        AlertDialog[] dialogHolder = new AlertDialog[1];

        LinearLayout content = new LinearLayout(activity);
        content.setTag("quick_settings_root");
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(density, PANEL_SIDE_INSET_DP), dp(density, PANEL_VERTICAL_INSET_DP),
                dp(density, PANEL_SIDE_INSET_DP), dp(density, PANEL_VERTICAL_INSET_DP));
        content.setClipChildren(true);
        content.setClipToPadding(true);
        content.setBackground(UniversalGlassMaterial.panel(activity, content, density, TvUiTokens.POPUP_RADIUS_DP,
                PANEL_FALLBACK_SURFACE, PANEL_FALLBACK_BORDER));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText(R.string.quick_settings_title);
        title.setTextSize(15f);
        title.setTextColor(PANEL_TEXT_PRIMARY);
        title.setShadowLayer(0.9f * density, 0f, 0.4f * density, 0x66000000);
        title.setTypeface(activity.getResources().getFont(R.font.inter), Typeface.BOLD);
        Drawable headerIcon = activity.getDrawable(R.drawable.ic_settings);
        if (headerIcon != null) {
            headerIcon = headerIcon.mutate();
            headerIcon.setTint(PANEL_TEXT_PRIMARY);
            int iconSize = dp(density, 18);
            headerIcon.setBounds(0, 0, iconSize, iconSize);
            title.setCompoundDrawablesRelative(headerIcon, null, null, null);
            title.setCompoundDrawablePadding(dp(density, 7));
        }
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        header.addView(title);
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, 26)));
        addFixedVerticalGap(activity, content, CAPSULE_GAP_DP, "quick_settings_gap_header_grid");

        GridLayout grid = new GridLayout(activity);
        grid.setColumnCount(3);
        grid.setRowCount(3);
        grid.setUseDefaultMargins(false);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        controls[QuickSettingsFocusGraph.INPUT] = addGridTile(activity, grid, 0, 0, 1,
                R.drawable.ic_input, R.string.quick_settings_input_title, null,
                null, density, dialogHolder, actions::openInputs, tileHeightDp);
        controls[QuickSettingsFocusGraph.INPUT].setTag("quick_settings_input");
        controls[QuickSettingsFocusGraph.RESTART] = addGridTile(activity, grid, 0, 2, 1,
                R.drawable.ic_restart, R.string.quick_settings_restart_title, null,
                null,
                density, dialogHolder, actions::restart, tileHeightDp);
        controls[QuickSettingsFocusGraph.RESTART].setTag("quick_settings_restart");
        addGridColumnGap(activity, grid, 0, density, tileHeightDp);
        controls[QuickSettingsFocusGraph.LANGUAGE] = addGridTile(activity, grid, 1, 0, 1,
                R.drawable.ic_language, R.string.quick_settings_language_title, null,
                safe(actions.languageSummary(), ""),
                density, dialogHolder, actions::chooseLanguage, tileHeightDp);
        controls[QuickSettingsFocusGraph.LANGUAGE].setTag("quick_settings_language");
        controls[QuickSettingsFocusGraph.POWER] = addGridTile(activity, grid, 1, 2, 1,
                R.drawable.ic_power, 0, actions.powerTitle(),
                null,
                density, dialogHolder, actions::openPowerMenu, tileHeightDp);
        controls[QuickSettingsFocusGraph.POWER].setTag("quick_settings_power");
        addGridColumnGap(activity, grid, 1, density, tileHeightDp);
        controls[QuickSettingsFocusGraph.CACHE] = addGridTile(activity, grid, 2, 0, 3,
                R.drawable.ic_clean, 0, actions.cacheTitle(),
                activity.getString(R.string.quick_settings_cache_summary),
                density, dialogHolder, actions::cleanCache, tileHeightDp);
        controls[QuickSettingsFocusGraph.CACHE].setTag("quick_settings_cache");
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, tileHeightDp * 3 + CAPSULE_GAP_DP * 2));
        content.addView(grid, gridLp);
        addFixedVerticalGap(activity, content, CAPSULE_GAP_DP, "quick_settings_gap_grid_wallpaper");
        LinearLayout wallpaperHeader = new LinearLayout(activity);
        wallpaperHeader.setOrientation(LinearLayout.HORIZONTAL);
        wallpaperHeader.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        wallpaperHeader.setPaddingRelative(0, 0, 0, 0);
        TextView wallpaperTitle = new TextView(activity);
        wallpaperTitle.setText(R.string.quick_settings_wallpaper_title);
        wallpaperTitle.setTextSize(12f);
        wallpaperTitle.setTextColor(PANEL_TEXT_PRIMARY);
        wallpaperTitle.setShadowLayer(0.8f * density, 0f, 0.35f * density, 0x60000000);
        wallpaperTitle.setTypeface(activity.getResources().getFont(R.font.inter), Typeface.BOLD);
        wallpaperTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        wallpaperTitle.setPaddingRelative(0, 0, 0, 0);
        wallpaperTitle.setTranslationY(dp(density, 2));
        wallpaperTitle.setTag("quick_settings_wallpaper_title");
        wallpaperTitle.setLayoutParams(new LinearLayout.LayoutParams(dp(density, 156),
                ViewGroup.LayoutParams.MATCH_PARENT));
        wallpaperHeader.addView(wallpaperTitle);
        View wallpaperHeaderGap = new View(activity);
        wallpaperHeader.addView(wallpaperHeaderGap, new LinearLayout.LayoutParams(dp(density, 5), 1));
        TextView manageWallpaper = createLink(activity, R.string.quick_settings_manage_wallpaper, 20, density);
        controls[QuickSettingsFocusGraph.WALLPAPER_MANAGE] = manageWallpaper;
        manageWallpaper.setTag("quick_settings_manage_wallpaper");
        wallpaperHeader.addView(manageWallpaper, new LinearLayout.LayoutParams(
                dp(density, 64), dp(density, 20)));
        LinearLayout.LayoutParams wallpaperHeaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, 22));
        content.addView(wallpaperHeader, wallpaperHeaderLp);
        addFixedVerticalGap(activity, content, CAPSULE_GAP_DP, "quick_settings_gap_wallpaper_header_actions");
        bind(manageWallpaper, dialogHolder, actions::manageWallpaper);

        LinearLayout wallpaperActions = new LinearLayout(activity);
        wallpaperActions.setOrientation(LinearLayout.HORIZONTAL);
        wallpaperActions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        wallpaperActions.setPaddingRelative(0, 0, 0, 0);
        TextView nextPhoto = createTile(activity, R.drawable.ic_wallpaper,
                R.string.quick_settings_next_photo,
                null, tileHeightDp, density);
        controls[QuickSettingsFocusGraph.NEXT_PHOTO] = nextPhoto;
        nextPhoto.setTag("quick_settings_next_photo");
        bind(nextPhoto, dialogHolder, actions::nextPhoto);
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(dp(density, HALF_TILE_WIDTH_DP),
                ViewGroup.LayoutParams.MATCH_PARENT);
        nextLp.setMargins(0, 0, dp(density, CAPSULE_GAP_DP), 0);
        wallpaperActions.addView(nextPhoto, nextLp);

        TextView interval = createTile(activity, R.drawable.ic_wallpaper,
                R.string.quick_settings_interval_title,
                safe(actions.wallpaperIntervalSummary(), activity.getString(R.string.quick_settings_interval_summary)),
                tileHeightDp, density);
        controls[QuickSettingsFocusGraph.INTERVAL] = interval;
        interval.setTag("quick_settings_interval");
        bind(interval, dialogHolder, actions::chooseWallpaperInterval);
        LinearLayout.LayoutParams intervalLp = new LinearLayout.LayoutParams(dp(density, HALF_TILE_WIDTH_DP),
                ViewGroup.LayoutParams.MATCH_PARENT);
        intervalLp.setMargins(0, 0, 0, 0);
        wallpaperActions.addView(interval, intervalLp);
        LinearLayout.LayoutParams wallpaperActionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, tileHeightDp));
        content.addView(wallpaperActions, wallpaperActionsLp);
        addFixedVerticalGap(activity, content, CAPSULE_GAP_DP, "quick_settings_gap_wallpaper_to_settings");
        LinearLayout settingsActions = new LinearLayout(activity);
        settingsActions.setOrientation(LinearLayout.VERTICAL);
        settingsActions.setGravity(Gravity.CENTER_VERTICAL);
        TextView glassSettings = createTile(activity, R.drawable.ic_appearance,
                R.string.quick_settings_glass_settings,
                activity.getString(R.string.quick_settings_glass_settings_summary), tileHeightDp, density);
        controls[QuickSettingsFocusGraph.GLASS_SETTINGS] = glassSettings;
        glassSettings.setTag("quick_settings_glass_settings");
        bind(glassSettings, dialogHolder, actions::openGlassSettings);
        LinearLayout.LayoutParams glassLp = new LinearLayout.LayoutParams(
                dp(density, WIDE_TILE_WIDTH_DP), dp(density, tileHeightDp));
        glassLp.setMargins(0, 0, 0, dp(density, CAPSULE_GAP_DP));
        settingsActions.addView(glassSettings, glassLp);

        TextView androidSettings = createTile(activity, R.drawable.ic_tv_display,
                R.string.quick_settings_android_settings,
                activity.getString(R.string.quick_settings_android_settings_summary), tileHeightDp, density);
        controls[QuickSettingsFocusGraph.ANDROID_SETTINGS] = androidSettings;
        androidSettings.setTag("quick_settings_android_settings");
        bind(androidSettings, dialogHolder, actions::openAndroidSettings);
        LinearLayout.LayoutParams androidLp = new LinearLayout.LayoutParams(
                dp(density, WIDE_TILE_WIDTH_DP), dp(density, tileHeightDp));
        androidLp.setMargins(0, 0, 0, 0);
        settingsActions.addView(androidSettings, androidLp);
        LinearLayout.LayoutParams settingsActionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, tileHeightDp * 2 + CAPSULE_GAP_DP));
        content.addView(settingsActions, settingsActionsLp);

        QuickSettingsFocusGraph.connect(controls);

        int naturalHeight = measureNaturalHeight(content, width);
        int fixedPanelHeight = dp(density, PANEL_HEIGHT_DP);
        // Keep every capsule, row, inset and section gap at its approved size. The 330dp
        // panel includes optional vertical breathing room; never scale or compress the
        // actual content to make the dialog fit. Any surplus is assigned above the panel.
        int heightAboveDock = Math.min(fixedPanelHeight, availableHeight);
        // Anchor the panel to the Dock with an exact 5dp lower clearance. Any unused
        // space left by the 330dp design height moves the whole panel down, increasing
        // the distance from the Settings capsule to the popup's lower edge.
        boolean fitsAboveDock = naturalHeight <= heightAboveDock;
        // Four apps per row make the Dock too tall to leave this much room above it. The popup is modal,
        // so it then hangs from the header at its full size and covers the top of the Dock instead:
        // refusing to open left the Settings button dead.
        final int panelHeight = fitsAboveDock ? heightAboveDock : naturalHeight;
        int positionedTop = fitsAboveDock
                ? panelTopForBottomClearance(dockTop, panelHeight, bottomClearancePx) : top;
        if (positionedTop + panelHeight > hostHeight - dp(density, 5)) {
            android.util.Log.e("TvHome.QuickSettings", "Quick Settings content cannot fit without compression: "
                    + Math.round(naturalHeight / density) + "dp content, "
                    + Math.round(hostHeight / density) + "dp screen, "
                    + Math.round(availableHeight / density) + "dp available");
            return null;
        }

        // Preserve the full 330dp design panel whenever clearance permits. The popup is
        // bottom-anchored to the measured Dock edge, so surplus space becomes top clearance.
        android.util.Log.i("TvHome.QuickSettings", "Fixed panel " + Math.round(width / density)
                + "x" + Math.round(panelHeight / density) + "dp; side inset "
                + PANEL_SIDE_INSET_DP + "dp; capsule width " + WIDE_TILE_WIDTH_DP
                + "dp; capsule height " + tileHeightDp + "dp; all section gaps "
                + CAPSULE_GAP_DP + "dp; vertical inset " + PANEL_VERTICAL_INSET_DP
                + "dp; Dock clearance " + Math.round((dockTop - positionedTop - panelHeight) / density)
                + "dp; Settings-to-popup clearance "
                + Math.round((positionedTop - top) / density) + "dp surplus.");
        final int panelWidth = width;
        final int panelTop = positionedTop;
        final int finalPanelLeft = panelLeft;
        content.setLayoutParams(new android.widget.FrameLayout.LayoutParams(panelWidth, panelHeight));
        content.measure(View.MeasureSpec.makeMeasureSpec(panelWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(panelHeight, View.MeasureSpec.EXACTLY));

        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                .setView(content).create();
        dialogHolder[0] = dialog;
        // Remove the Material floating-dialog frame before DecorView is installed. Doing
        // this in onShow is too late: the frame's default vertical insets have already
        // reduced the measured content height even though the custom panel is transparent.
        Window dialogWindow = dialog.getWindow();
        if (dialogWindow != null) {
            dialogWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialogWindow.getDecorView().setPadding(0, 0, 0, 0);
            dialogWindow.setGravity(Gravity.TOP | Gravity.LEFT);
            // The Profile popup's entrance, and its place set before it shows: no jump after appearing.
            HomePopupStyle.sameEntrance(activity, dialogWindow);
            dialogWindow.setLayout(panelWidth, panelHeight);
            WindowManager.LayoutParams early = dialogWindow.getAttributes();
            early.x = finalPanelLeft;
            early.y = panelTop;
            early.dimAmount = 0f;
            dialogWindow.setAttributes(early);
            dialogWindow.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnKeyListener((ignored, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_TV_INPUT) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    dialog.dismiss();
                    actions.openInputs();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.getAction() == KeyEvent.ACTION_UP) dialog.dismiss();
                return true;
            }
            return false;
        });
        dialog.setOnDismissListener(d -> {
            Object tag = dialog.getWindow() != null ? dialog.getWindow().getDecorView().getTag() : null;
            if (tag instanceof Glider) {
                Glider glider = (Glider) tag;
                glider.hideNow();
                if (glider.getParent() instanceof ViewGroup) ((ViewGroup) glider.getParent()).removeView(glider);
            }
            if (onDismiss != null) onDismiss.run();
        });
        dialog.setOnShowListener(d -> {
            Window window = dialog.getWindow();
            if (window != null) {
                // AlertDialog.Builder.setView() places the supplied root inside an
                // internal custom-panel FrameLayout whose height is WRAP_CONTENT. That
                // wrapper remeasures the 330dp panel to its 319dp natural content height.
                // Give the custom-panel wrapper the same exact measured height as the panel;
                // this preserves the approved vertical insets and every capsule dimension.
                content.setLayoutParams(new android.widget.FrameLayout.LayoutParams(panelWidth, panelHeight));
                android.view.ViewParent contentParent = content.getParent();
                if (contentParent instanceof View) {
                    View wrapper = (View) contentParent;
                    ViewGroup.LayoutParams wrapperParams = wrapper.getLayoutParams();
                    if (wrapperParams != null) {
                        wrapperParams.width = panelWidth;
                        wrapperParams.height = panelHeight;
                        wrapper.setLayoutParams(wrapperParams);
                    }
                }
                content.requestLayout();
                window.setGravity(Gravity.TOP | Gravity.LEFT);
                window.setLayout(panelWidth, panelHeight);
                WindowManager.LayoutParams params = window.getAttributes();
                params.x = finalPanelLeft;
                params.y = panelTop;
                params.dimAmount = 0f;
                window.setAttributes(params);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);

                // LayoutParams.y is relative to the Dialog window's gravity frame, while
                // panelTop was calculated in the Activity host's coordinate space. Those
                // origins can differ (system/content insets and Dialog decor). Do not read
                // content.getLocationOnScreen() synchronously here: setAttributes() only
                // schedules the Window relayout, so that read can still return the PRE-relayout
                // position on Android TV and produce a stale/double Y correction. Correct only
                // after the attached DecorView reaches its first pre-draw with the requested
                // window geometry in place.
                final int desiredContentTopOnScreen = hostAt[1] + panelTop;
                final View decorView = window.getDecorView();
                final android.view.ViewTreeObserver.OnPreDrawListener[] positionListener =
                        new android.view.ViewTreeObserver.OnPreDrawListener[1];
                positionListener[0] = () -> {
                    android.view.ViewTreeObserver observer = decorView.getViewTreeObserver();
                    if (!observer.isAlive()) return true;
                    int[] contentAt = new int[2];
                    content.getLocationOnScreen(contentAt);
                    int windowYCorrection = desiredContentTopOnScreen - contentAt[1];
                    observer.removeOnPreDrawListener(positionListener[0]);
                    if (windowYCorrection != 0) {
                        WindowManager.LayoutParams corrected = window.getAttributes();
                        corrected.y += windowYCorrection;
                        window.setAttributes(corrected);
                    }
                    android.util.Log.d("TvHome.QuickSettings", "Dialog position (post-layout)"
                            + " hostTop=" + hostAt[1]
                            + " desiredContentTop=" + desiredContentTopOnScreen
                            + " measuredContentTop=" + contentAt[1]
                            + " windowYCorrection=" + windowYCorrection
                            + " dockTop=" + (hostAt[1] + dockTop)
                            + " panelHeight=" + content.getMeasuredHeight());
                    return true;
                };
                decorView.getViewTreeObserver().addOnPreDrawListener(positionListener[0]);
            }
            View target = controls[initialFocus >= 0 && initialFocus < controls.length
                    ? initialFocus : QuickSettingsFocusGraph.INPUT];
            Glider dialogGlider = installDialogGlider(activity, dialog, controls, density);
            content.post(() -> {
                alignWallpaperHeadingToCapsule(wallpaperTitle, nextPhoto, density);
                if (target != null && target.isShown()) {
                    target.requestFocus();
                    // A dialog may already have assigned initial focus before the Glider is
                    // installed. Explicitly seed its first target so the silver/cyan pane appears.
                    float radiusDp = "quick_settings_manage_wallpaper".equals(target.getTag()) ? 7f : 10f;
                    moveDialogGliderTo(target, dialogGlider, density, radiusDp);
                }
            });
        });
        dialog.show();
        SoundEffects.attach(dialog, false);
        return dialog;
    }

    /**
     * Quick Settings owns a dialog-window Glider, using the exact same spring-driven shape as
     * Home app icons. Each capsule paints that one moving shape in its own background pass.
     */
    static Glider installDialogGlider(Activity activity, AlertDialog dialog, View[] controls,
                                               float density) {
        Window window = dialog.getWindow();
        if (window == null) return null;
        View decor = window.getDecorView();
        if (!(decor instanceof ViewGroup)) return null;
        Glider glider = installGliderIn(activity, (ViewGroup) decor, controls, density);
        decor.setTag(glider);
        return glider;
    }

    /** The same cursor inside any layer of a window: the prayer timetable panel uses it on Home. */
    static Glider installGliderIn(Activity activity, ViewGroup layer, View[] controls, float density) {
        Glider glider = new Glider(activity, false);
        glider.setStyle(Glider.GLASS);
        // The popup renders the shared Glider only in clipped capsule companions. This prevents
        // the full-window shadow from leaking into the four rounded corners of each capsule.
        glider.setCompanionOnly(true);
        // One fine silver/cyan glass rim: no second focus outline layered over it.
        glider.setSingleGlassRim(true);
        glider.setGlassRimStrokeWidth(2.0f * density);
        layer.addView(glider, 0, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        for (View control : controls) {
            if (control == null) continue;
            boolean manageCapsule = "quick_settings_manage_wallpaper".equals(control.getTag());
            addGliderControl(activity, glider, control, density, manageCapsule ? 7f : 10f);
        }
        return glider;
    }

    /**
     * One capsule in the Quick Settings look: its idle glass, and the moving glass cursor painted inside it.
     * Popups that open from the home screen's navigation (Wi-Fi, Profile) use this too, so all match.
     */
    static void addGliderControl(Activity activity, Glider glider, View control, float density,
                                 float cornerRadiusDp) {
        if (glider == null || control == null) return;
        Drawable idle = UniversalGlassMaterial.controlIdle(activity, density, cornerRadiusDp,
                CAPSULE_IDLE_FILL, CAPSULE_IDLE_BORDER);
        control.setBackground(new LayerDrawable(new Drawable[]{
                idle, new GliderFocusDrawable(control, glider, cornerRadiusDp * density)
        }));
        glider.addCompanion(control);
        control.setOnFocusChangeListener((view, focused) -> {
            if (!focused || !view.isShown()) return;
            moveDialogGliderTo(view, glider, density, cornerRadiusDp);
            if (view instanceof TextView) {
                TextView label = (TextView) view;
                label.setTextColor(PANEL_TEXT_PRIMARY);
                label.setShadowLayer(0.8f * density, 0f,
                        0.35f * density, 0x60000000);
            }
        });
    }

    /** Aligns the Glider's outer silver rim to the actual capsule perimeter. */
    static void moveDialogGliderTo(View view, Glider glider, float density,
                                           float cornerRadiusDp) {
        if (view == null || glider == null || !view.isShown()
                || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        int[] targetAt = new int[2], gliderAt = new int[2];
        view.getLocationInWindow(targetAt);
        glider.getLocationInWindow(gliderAt);
        float left = targetAt[0] - gliderAt[0];
        float top = targetAt[1] - gliderAt[1];
        // Target the measured capsule bounds exactly. The 0.75dp rim is clipped to the
        // rounded capsule silhouette, so its visible outer edge lands on the capsule perimeter.
        glider.moveTo(left, top,
                left + view.getWidth(), top + view.getHeight(),
                density * cornerRadiusDp);
    }

    private static boolean isBottomAnchoredDock(View dock) {
        ViewGroup.LayoutParams params = dock != null ? dock.getLayoutParams() : null;
        if (params instanceof android.widget.FrameLayout.LayoutParams) {
            int verticalGravity = ((android.widget.FrameLayout.LayoutParams) params).gravity
                    & Gravity.VERTICAL_GRAVITY_MASK;
            return verticalGravity == Gravity.BOTTOM;
        }
        // Preserve the historical bottom-Dock contract for non-FrameLayout callers.
        return true;
    }

    static int panelTopInHost(int anchorScreenTop, int anchorHeight, int hostScreenTop,
                              int topClearancePx) {
        return anchorScreenTop + anchorHeight - hostScreenTop + topClearancePx;
    }

    static int availablePanelHeight(int dockTopInHost, int minimumPanelTopInHost,
                                     int bottomClearancePx) {
        return dockTopInHost - minimumPanelTopInHost - bottomClearancePx;
    }

    /** Positions the panel against the Dock while preserving its exact lower clearance. */
    static int panelTopForBottomClearance(int dockTopInHost, int panelHeightPx,
                                          int bottomClearancePx) {
        return dockTopInHost - panelHeightPx - bottomClearancePx;
    }

    /**
     * Aligns the first painted pixel of the Wallpaper heading with the capsule's actual left edge.
     * This runs after layout so it includes the final Dialog window position, parent insets,
     * TextView compound padding, and the runtime Inter font's glyph side-bearing.
     */
    private static void alignWallpaperHeadingToCapsule(TextView heading, View capsule, float density) {
        if (heading == null || capsule == null || !heading.isLaidOut() || !capsule.isLaidOut()) return;
        android.graphics.Rect inkBounds = new android.graphics.Rect();
        String label = heading.getText().toString();
        heading.getPaint().getTextBounds(label, 0, label.length(), inkBounds);

        int[] headingAt = new int[2];
        int[] capsuleAt = new int[2];
        heading.getLocationOnScreen(headingAt);
        capsule.getLocationOnScreen(capsuleAt);
        float paintedLeft = headingAt[0] + heading.getCompoundPaddingLeft() + inkBounds.left;
        float correction = capsuleAt[0] - paintedLeft + dp(density, 2);
        if (Math.abs(correction) >= 0.25f) {
            heading.setTranslationX(heading.getTranslationX() + correction);
        }
        android.util.Log.d("TvHome.QuickSettings", "Wallpaper heading ink-edge correction (+2dp design offset): "
                + correction + "px");
    }

    private static void addFixedVerticalGap(Activity activity, LinearLayout parent, int heightDp, String tag) {
        View spacer = new View(activity);
        spacer.setTag(tag);
        parent.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity.getResources().getDisplayMetrics().density, heightDp)));
    }

    private static int measureNaturalHeight(View content, int widthPx) {
        content.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return content.getMeasuredHeight();
    }

    private static void setBottomMargin(View child, int marginPx) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
        params.bottomMargin = marginPx;
        child.setLayoutParams(params);
    }

    private static View addGridTile(Activity activity, GridLayout grid, int row, int column, int span,
                                    int icon, int titleRes, String titleOverride, String summary, float density,
                                    AlertDialog[] dialogHolder, Runnable action, int tileHeightDp) {
        String title = titleOverride != null ? titleOverride : activity.getString(titleRes);
        TextView tile = createTile(activity, icon, title, summary, tileHeightDp, density);
        bind(tile, dialogHolder, action);
        GridLayout.Spec rowSpec = GridLayout.spec(row, GridLayout.TOP);
        GridLayout.Spec columnSpec = GridLayout.spec(column, span);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(rowSpec, columnSpec);
        lp.width = dp(density, span == 3 ? WIDE_TILE_WIDTH_DP : HALF_TILE_WIDTH_DP);
        lp.height = dp(density, tileHeightDp);
        lp.setMargins(0, 0, 0, row < 2 ? dp(density, CAPSULE_GAP_DP) : 0);
        grid.addView(tile, lp);
        return tile;
    }

    private static void addGridColumnGap(Activity activity, GridLayout grid, int row, float density, int tileHeightDp) {
        View gap = new View(activity);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(row, GridLayout.TOP), GridLayout.spec(1));
        lp.width = dp(density, CAPSULE_GAP_DP);
        lp.height = dp(density, tileHeightDp);
        grid.addView(gap, lp);
    }
    private static TextView createTile(Activity activity, int iconRes, int titleRes,
                                       String summary, int minHeightDp, float density) {
        return createTile(activity, iconRes, activity.getString(titleRes), summary, minHeightDp, density);
    }

    private static TextView createTile(Activity activity, int iconRes, String title,
                                       String summary, int minHeightDp, float density) {
        TextView tile = new TextView(activity);
        tile.setId(View.generateViewId());
        tile.setFocusable(true);
        tile.setFocusableInTouchMode(true);
        tile.setClickable(true);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(density, 8), dp(density, 2), dp(density, 7), dp(density, 2));
        tile.setMinHeight(dp(density, minHeightDp));
        tile.setMaxLines(summary == null || summary.isEmpty() ? 1 : 2);
        tile.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.setTextSize(13f);
        tile.setTypeface(activity.getResources().getFont(R.font.inter), Typeface.NORMAL);
        tile.setTextColor(PANEL_TEXT_PRIMARY);
        tile.setShadowLayer(0.9f * density, 0f, 0.4f * density, 0x66000000);
        String displayTitle = stripDecorativePrefix(title);
        tile.setText(buildLabel(displayTitle, summary));
        tile.setContentDescription(summary == null || summary.isEmpty()
                ? displayTitle : displayTitle + ", " + summary);

        if (iconRes != 0) {
            Drawable icon = activity.getDrawable(iconRes);
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(PANEL_TEXT_PRIMARY);
                int size = dp(density, 16);
                icon.setBounds(0, 0, size, size);
                tile.setCompoundDrawablesRelative(icon, null, null, null);
                tile.setCompoundDrawablePadding(dp(density, 6));
            }
        }
        TvFocusIndicator.applyRoundedTextFocus(tile, density, 10f,
                CAPSULE_IDLE_FILL, CAPSULE_FOCUS_FILL,
                CAPSULE_IDLE_BORDER, CAPSULE_FOCUS_BORDER,
                PANEL_TEXT_PRIMARY, PANEL_TEXT_PRIMARY, TvUiTokens.CARD_FOCUS_SCALE);
        return tile;
    }

    private static TextView createLink(Activity activity, int titleRes, int heightDp, float density) {
        TextView link = new TextView(activity);
        link.setId(View.generateViewId());
        link.setFocusable(true);
        link.setFocusableInTouchMode(true);
        link.setClickable(true);
        link.setGravity(Gravity.CENTER);
        link.setPadding(dp(density, 9), dp(density, 2), dp(density, 9), dp(density, 2));
        link.setMinHeight(dp(density, heightDp));
        link.setText(titleRes);
        link.setTextSize(12f);
        link.setTypeface(activity.getResources().getFont(R.font.inter), Typeface.BOLD);
        link.setTextColor(PANEL_TEXT_PRIMARY);
        link.setShadowLayer(0.85f * density, 0f, 0.35f * density, 0x60000000);
        link.setContentDescription(activity.getString(titleRes));
        TvFocusIndicator.applyRoundedTextFocus(link, density, 10f,
                CAPSULE_IDLE_FILL, CAPSULE_FOCUS_FILL,
                CAPSULE_IDLE_BORDER, CAPSULE_FOCUS_BORDER,
                PANEL_TEXT_PRIMARY, PANEL_TEXT_PRIMARY, TvUiTokens.CARD_FOCUS_SCALE);
        return link;
    }

    private static String stripDecorativePrefix(String value) {
        if (value == null) return "";
        int offset = 0;
        while (offset < value.length()) {
            int codePoint = value.codePointAt(offset);
            int type = Character.getType(codePoint);
            boolean decorative = Character.isWhitespace(codePoint)
                    || type == Character.OTHER_SYMBOL
                    || type == Character.MODIFIER_SYMBOL
                    || type == Character.FORMAT
                    || type == Character.NON_SPACING_MARK
                    || type == Character.ENCLOSING_MARK
                    || codePoint == 0xFE0E || codePoint == 0xFE0F || codePoint == 0x200D;
            if (!decorative) break;
            offset += Character.charCount(codePoint);
        }
        return value.substring(offset).trim();
    }

    private static SpannableStringBuilder buildLabel(String title, String summary) {
        SpannableStringBuilder text = new SpannableStringBuilder(title == null ? "" : title);
        if (summary != null && !summary.isEmpty()) {
            int start = text.length();
            text.append("\n").append(summary);
            text.setSpan(new RelativeSizeSpan(0.75f), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(PANEL_TEXT_SECONDARY), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new StyleSpan(Typeface.NORMAL), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (title != null && !title.isEmpty()) {
            text.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private static void bind(TextView view, AlertDialog[] dialogHolder, Runnable action) {
        view.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            if (action != null) action.run();
        });
    }

        private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    /**
     * Where Quick Settings' left edge falls on screen under this Settings capsule. The popups opened from it
     * (Inputs, Language, Restart, Turn off, Wallpaper) start at the same edge.
     */
    static int panelLeftOnScreen(View settingsAnchor, float density) {
        int[] at = new int[2];
        settingsAnchor.getLocationOnScreen(at);
        return settingsIconCenterX(settingsAnchor, at[0], density) - dp(density, 12) - dp(density, 18) / 2;
    }

    private static int settingsIconCenterX(View anchor, int anchorScreenX, float density) {
        int fallback = anchorScreenX + anchor.getWidth() / 2;
        if (!(anchor instanceof TextView)) return fallback;
        TextView settings = (TextView) anchor;
        Drawable start = settings.getCompoundDrawablesRelative()[0];
        if (start == null) return fallback;
        int iconWidth = start.getBounds().width() > 0 ? start.getBounds().width() : dp(density, 20);
        Layout textLayout = settings.getLayout();
        if (textLayout == null || textLayout.getLineCount() == 0) return fallback;
        int textWidth = (int) Math.ceil(textLayout.getLineWidth(0));
        int contentWidth = settings.getWidth() - settings.getPaddingLeft() - settings.getPaddingRight();
        int groupWidth = iconWidth + settings.getCompoundDrawablePadding() + textWidth;
        int groupStart = settings.getPaddingLeft() + Math.max(0, (contentWidth - groupWidth) / 2);
        return anchorScreenX + groupStart + iconWidth / 2;
    }

    private static int dp(float density, float value) {
        return Math.max(1, Math.round(density * value));
    }

    private static int dp(float density, int value) {
        return dp(density, (float) value);
    }
}
