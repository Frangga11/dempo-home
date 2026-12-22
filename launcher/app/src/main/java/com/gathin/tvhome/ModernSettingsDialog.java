package com.gathin.tvhome;

import static com.gathin.tvhome.SettingsRows.*;

import android.app.AlertDialog;
import android.content.Context;
import android.view.WindowManager;
import android.view.Window;
import android.widget.TextClock;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * The launcher's own settings: categories on the left, the controls of one category on the right.
 *
 * Every control is built by {@link #buildRow}, so all capsules share one height, padding and type
 * scale (the SETTINGS_ tokens). A row carries its search id as its tag, and shows its current value on
 * the right whenever there is one.
 */
public final class ModernSettingsDialog {

    private static final int TAB_PROFILE = NavigationState.TAB_PROFILE;
    private static final int TAB_HOME_SCREEN = NavigationState.TAB_HOME_SCREEN;
    private static final int TAB_APPEARANCE = NavigationState.TAB_APPEARANCE;
    private static final int TAB_PRAYER = NavigationState.TAB_PRAYER;
    private static final int TAB_GENERAL = NavigationState.TAB_GENERAL;
    private static final int TAB_STANDBY = NavigationState.TAB_STANDBY;
    private static final int TAB_DEVICE_SETTINGS = NavigationState.TAB_DEVICE_SETTINGS;

    private static final int STANDBY_GENERAL = 0;
    private static final int STANDBY_PHOTOS = 1;
    private static final int STANDBY_LAYOUT = 2;
    private static final int STANDBY_ANDROID = 3;

    /** The Profile category is a front page with three pages behind it; Back returns to the front. */
    private static final int PROFILE_MAIN = 0;
    private static final int PROFILE_AVATAR = 1;
    private static final int PROFILE_LIST = 2;
    private static final int PROFILE_PARENTAL = 3;
    private static final int PROFILE_TIMER = 4;
    /** Not a page of its own: Daftar profil opened on its "Anggota keluarga" subtab (search results use it). */
    private static final int PROFILE_FAMILY = 5;
    /** Daftar profil's two subtabs: the TV's profiles, and the family (birthdays). */
    static final int PROFILE_SUBTAB_TV = 0, PROFILE_SUBTAB_FAMILY = 1;
    /** The front-page row that leads to each page. */
    static final String[] PROFILE_PAGE_ROWS = {null, "profile.avatars", "profile.list", "profile.parental", "profile.timer"};
    /** The Home screen tab's two subtabs. */
    static final int HOME_SUBTAB_SCREEN = 0, HOME_SUBTAB_APPS = 1;

    private static WeakReference<MainActivity> sSettingsHost;
    private static WeakReference<AlertDialog> sSettingsDialog;
    private static WeakReference<TextView> sSettingsNetworkStatus;
    private static WeakReference<View> sSettingsPage;
    private static WeakReference<LinearLayout> sSettingsRightContent;
    private static WeakReference<ScrollView> sSettingsRightScroll;
    private static WeakReference<Runnable> sSettingsPaneRefresh;
    private static WeakReference<int[]> sSettingsActiveTab;
    private static WeakReference<View[]> sSettingsActiveSidebarView;
    private static final String PREF_SETTINGS_LEFT_SCROLL = "settings_left_scroll";

    private static boolean isDescendantOf(ViewGroup ancestor, View view) {
        if (ancestor == null || view == null) return false;
        View current = view;
        while (current != null) {
            if (current == ancestor) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static void collectFocusableAfter(ViewGroup parent, View after, List<View> result) {
        if (parent == null || after == null || result == null) return;
        boolean pastAnchor = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child == after) { pastAnchor = true; continue; }
            if (pastAnchor) collectFocusable(child, result);
        }
    }

    private static void collectFocusable(View view, List<View> result) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) return;
        if (view.isFocusable()) { result.add(view); return; }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectFocusable(group.getChildAt(i), result);
            }
        }
    }

    private static View findFirstFocusableAfter(ViewGroup parent, View after) {
        if (parent == null || after == null) return null;
        boolean pastAnchor = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child == after) { pastAnchor = true; continue; }
            if (!pastAnchor) continue;
            View found = findFirstFocusable(child);
            if (found != null) return found;
        }
        return null;
    }

    private static View findFirstFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) return null;
        if (view.isFocusable()) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findFirstFocusable(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void applyPopupTextShadow(View view, float density) {
        if (view instanceof EditText) return;
        if (view instanceof TextView) {
            ((TextView) view).setShadowLayer(0.85f * density, 0f,
                    0.35f * density, 0x60000000);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyPopupTextShadow(group.getChildAt(i), density);
            }
        }
    }

    public static void show(MainActivity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SoundEffects.playSelect();
        // Holding Home while the popup is already open starts it afresh instead of stacking a second one.
        AlertDialog open = sSettingsDialog == null ? null : sSettingsDialog.get();
        if (open != null && open.isShowing()) open.dismiss();

        float density = activity.getResources().getDisplayMetrics().density;
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        Typeface outfit = activity.getResources().getFont(R.font.inter);

        AlertDialog[] dialogHolder = new AlertDialog[1];
        android.content.SharedPreferences navigationPrefs = activity.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE);
        int[] activeTab = new int[]{NavigationState.normalizeSettingsTab(navigationPrefs.getInt(NavigationState.SETTINGS_TAB, TAB_PROFILE))};
        int[] homeSubtab = new int[]{navigationPrefs.getInt("home_subtab", HOME_SUBTAB_SCREEN)};
        int[] profileSubtab = new int[]{PROFILE_SUBTAB_TV};
        int[] standbySubtab = new int[]{activity.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE)
                .getInt("settings_subtab", 0)};

        // Main Horizontal Container (2 Columns)
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int edge = (int) (TvUiTokens.SETTINGS_POPUP_PADDING_DP * density);
        root.setPadding(edge, edge, edge, (int) (14 * density));

        // One sheet of glass: nothing inside it draws a second panel.
        root.setBackground(SettingsRows.panel(activity, root, density));
        root.setClipToOutline(true);
        // Short pages must not shorten the popup.
        root.setMinimumHeight(TvDialogStyle.resolveHeightPx(dm.heightPixels, density,
                TvUiTokens.SETTINGS_POPUP_HEIGHT_DP));

        // --- LEFT COLUMN: Sidebar ---
        LinearLayout leftCol = new LinearLayout(activity);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        int leftWidth = (int) (TvUiTokens.SETTINGS_SIDEBAR_WIDTH_DP * density);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(leftWidth, ViewGroup.LayoutParams.MATCH_PARENT);
        leftCol.setLayoutParams(leftLp);
        leftCol.setClipChildren(false);
        leftCol.setClipToPadding(false);

        final LinearLayout profileCard = new LinearLayout(activity);
        final LinearLayout rightContent = new LinearLayout(activity);
        LinearLayout header = new LinearLayout(activity);

        // 1. The header's two capsules, shaped like the ones on the home screen
        LinearLayout searchBox = headerCapsule(activity, density, "settings.search",
                activity.getString(R.string.settings_search_title), R.drawable.ic_search);
        TextView searchPrompt = capsuleText(activity, outfit, TvUiTokens.TEXT_SECONDARY);
        searchPrompt.setText(R.string.settings_search_prompt);
        searchBox.addView(searchPrompt);
        LinearLayout wifiBox = headerCapsule(activity, density, "settings.wifi",
                activity.getString(R.string.wifi), R.drawable.ic_wifi);

        // The real search action is attached after the settings tabs are registered.

        // Search and Wi-Fi lead down to the categories, and to each other.
        View.OnKeyListener headerKeys = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int direction = focusDirection(keyCode);
            if (direction == View.FOCUS_DOWN) profileCard.requestFocus();
            // Search is the header's one control: Left and Right stay on it.
            return direction != 0;
        };
        searchBox.setOnKeyListener(headerKeys);
        wifiBox.setOnKeyListener(headerKeys);

        // --- RIGHT COLUMN: Content Area ---
        FrameLayout rightCol = new FrameLayout(activity);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rightLp.setMarginStart((int) (TvUiTokens.SETTINGS_COLUMN_GAP_DP * density));
        rightCol.setLayoutParams(rightLp);
        // A scrolled page ends at its own edges, and fades where there is more of it.
        rightCol.setClipChildren(true);
        rightCol.setClipToPadding(false);

        ScrollView rightScroll = new ScrollView(activity);
        rightScroll.setFillViewport(true);
        rightScroll.setVerticalScrollBarEnabled(false);
        rightScroll.setVerticalFadingEdgeEnabled(true);
        rightScroll.setFadingEdgeLength((int) (20 * density));
        rightScroll.setClipChildren(false);
        rightScroll.setClipToPadding(false);
        rightScroll.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rightContent.setOrientation(LinearLayout.VERTICAL);
        rightContent.setClipChildren(false);
        rightContent.setClipToPadding(false);
        rightScroll.addView(rightContent, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rightCol.addView(rightScroll);

        // Sidebar Navigation Items
        ScrollView leftScroll = new ScrollView(activity);
        leftScroll.setVerticalScrollBarEnabled(false);
        leftScroll.setClipChildren(false);
        leftScroll.setClipToPadding(false);
        LinearLayout menuList = new LinearLayout(activity);
        menuList.setOrientation(LinearLayout.VERTICAL);
        menuList.setClipChildren(false);
        menuList.setClipToPadding(false);
        leftScroll.addView(menuList);
        // Search heads the categories, under the brand; the categories follow, Profile's top level with the
        // top of the page's first box (the profile card), measured once the page is laid out.
        leftCol.addView(searchBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density)));
        View categoriesTop = new View(activity);
        categoriesTop.setTag("settings.categories-top");
        leftCol.addView(categoriesTop, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (10 * density)));
        leftCol.addView(leftScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        class NavItem {
            final int tabId;
            final String label;
            final int iconRes;
            View rowView;

            NavItem(int tabId, String label, int iconRes) {
                this.tabId = tabId;
                this.label = label;
                this.iconRes = iconRes;
            }
        }

        List<NavItem> navItems = new ArrayList<>();
        navItems.add(new NavItem(TAB_PROFILE, activity.getString(R.string.settings_tab_profile), R.drawable.ic_person));
        navItems.add(new NavItem(TAB_HOME_SCREEN, activity.getString(R.string.settings_tab_home), R.drawable.ic_header_home));
        navItems.add(new NavItem(TAB_APPEARANCE, activity.getString(R.string.settings_tab_appearance), R.drawable.ic_appearance));
        navItems.add(new NavItem(TAB_STANDBY, activity.getString(R.string.settings_tab_standby), R.drawable.ic_standby_clock));
        navItems.add(new NavItem(TAB_DEVICE_SETTINGS, activity.getString(R.string.settings_tab_device), R.drawable.ic_tv_display));
        String generalLabel = activity.getString(R.string.settings_tab_general);
        // A mark only until Settings → Umum has been opened once with this version in view; never again for it.
        if (AppUpdateManager.hasUnseenUpdate(activity)) generalLabel += "  ●";
        navItems.add(new NavItem(TAB_GENERAL, generalLabel, R.drawable.ic_settings));

        Runnable[] renderRightPane = new Runnable[1];
        int[] profilePage = new int[]{PROFILE_MAIN};
        // Measured once, on Profile's own page, and then fixed: the categories never move again while the popup
        // is open, whichever page or sub-page is shown beside them.
        boolean[] categoriesPlaced = {false};
        rightContent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (categoriesPlaced[0]) return;
            if (NavigationState.normalizeSettingsTab(activeTab[0]) != TAB_PROFILE || profilePage[0] != PROFILE_MAIN
                    || rightContent.getChildCount() < 2 || menuList.getChildCount() == 0) return;
            // Search is centred on the page's title beside it (icon, title and line under it); Profile's top is
            // level with the page's first box.
            View pageTitle = rightContent.getChildAt(0);
            View firstBox = rightContent.getChildAt(1);
            View firstTab = menuList.getChildAt(0);
            int[] title = new int[2], box = new int[2], tabAt = new int[2], searchAt = new int[2];
            pageTitle.getLocationInWindow(title);
            firstBox.getLocationInWindow(box);
            firstTab.getLocationInWindow(tabAt);
            searchBox.getLocationInWindow(searchAt);
            int searchShift = (title[1] + pageTitle.getHeight() / 2) - (searchAt[1] + searchBox.getHeight() / 2);
            int tabShift = box[1] - tabAt[1];
            if (Math.abs(searchShift) < 1 && Math.abs(tabShift) < 1) {
                categoriesPlaced[0] = true;
                return;
            }
            LinearLayout.LayoutParams searchLp = (LinearLayout.LayoutParams) searchBox.getLayoutParams();
            ViewGroup.LayoutParams gap = categoriesTop.getLayoutParams();
            // Moving search moves the categories with it, so the gap takes the rest of Profile's move.
            int newTop = Math.max(0, searchLp.topMargin + searchShift);
            int moved = newTop - searchLp.topMargin;
            int height = Math.max(0, gap.height + tabShift - moved);
            if (newTop == searchLp.topMargin && height == gap.height) {
                categoriesPlaced[0] = true;
                return;
            }
            searchLp.topMargin = newTop;
            gap.height = height;
            categoriesTop.post(() -> {
                searchBox.setLayoutParams(searchLp);
                categoriesTop.setLayoutParams(gap);
                categoriesPlaced[0] = true;  // laid out again before the next frame is drawn
            });
        });
        // No frame is drawn until search and the categories are in their places, so they appear there instead of
        // sliding down into them as the popup opens (a few frames at most).
        int[] heldFrames = {0};
        rightContent.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (categoriesPlaced[0] || ++heldFrames[0] > 6
                        || NavigationState.normalizeSettingsTab(activeTab[0]) != TAB_PROFILE) {
                    if (rightContent.getViewTreeObserver().isAlive()) {
                        rightContent.getViewTreeObserver().removeOnPreDrawListener(this);
                    }
                    return true;
                }
                return false;
            }
        });
        int[] lastRenderedPage = new int[]{PROFILE_MAIN};
        int[] lastRenderedTab = new int[]{activeTab[0]};

        // The page of the category the cursor rests on; posted, and replaced while the cursor keeps moving.
        Runnable[] pendingPage = new Runnable[1];
        boolean[] pageWaiting = {false};
        pendingPage[0] = () -> {
            pageWaiting[0] = false;
            if (renderRightPane[0] != null) renderRightPane[0].run();
        };

        Runnable updateSidebarSelection = () -> {
            navigationPrefs.edit().putInt(NavigationState.SETTINGS_TAB, NavigationState.normalizeSettingsTab(activeTab[0])).apply();
            for (NavItem item : navItems) {
                if (item.rowView == null) continue;
                boolean isSelected = (activeTab[0] == item.tabId);
                GradientDrawable rbg = new GradientDrawable();
                rbg.setColor(isSelected ? TvUiTokens.SETTINGS_SELECTED : Color.TRANSPARENT);
                rbg.setCornerRadius(TvUiTokens.NAV_ROW_RADIUS_DP * density);
                item.rowView.setBackground(rbg);
            }
        };

        View[] activeSidebarView = new View[]{profileCard};

        for (int i = 0; i < navItems.size(); i++) {
            NavItem item = navItems.get(i);
            final int itemIndex = i;
            LinearLayout row = item.tabId == TAB_PROFILE ? profileCard : new LinearLayout(activity);
            row.setContentDescription(item.label);
            row.setTag("settings.tab." + item.tabId);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (14 * density), 0, (int) (12 * density), 0);
            row.setFocusable(true);
            row.setClickable(true);

            ImageView iv = glyph(activity, item.iconRes);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams((int) (TvUiTokens.NAV_ICON_GLYPH_DP * density), (int) (TvUiTokens.NAV_ICON_GLYPH_DP * density));
            ivLp.setMarginEnd((int) (14 * density));
            row.addView(iv, ivLp);

            // Label
            TextView lbl = new TextView(activity);
            lbl.setText(item.label);
            lbl.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
            lbl.setSingleLine(true);
            lbl.setTextColor(TvUiTokens.NAV_ITEM_TEXT);
            lbl.setTypeface(outfit, Typeface.NORMAL);
            row.addView(lbl);

            row.setDefaultFocusHighlightEnabled(false);
            row.setForeground(new SettingsFocusCursorDrawable(density, TvUiTokens.NAV_ROW_RADIUS_DP));
            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    activeSidebarView[0] = row;
                    boolean changed = activeTab[0] != item.tabId || profilePage[0] != PROFILE_MAIN;
                    if (activeTab[0] != item.tabId) SoundEffects.playTab();
                    activeTab[0] = item.tabId;
                    profilePage[0] = PROFILE_MAIN;
                    updateSidebarSelection.run();
                    // The cursor moves at once; the page beside it is built once the cursor rests, so a run of
                    // Up/Down through the categories is never held back by pages that would be thrown away.
                    rightContent.removeCallbacks(pendingPage[0]);
                    if (changed && renderRightPane[0] != null) {
                        pageWaiting[0] = true;
                        rightContent.postDelayed(pendingPage[0], 90);
                    }
                }
            });

            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP && itemIndex == 0) {
                        searchBox.requestFocus();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (pageWaiting[0]) {
                            rightContent.removeCallbacks(pendingPage[0]);
                            pendingPage[0].run();
                        }
                        enterPage(rightContent);
                        return true;
                    }
                }
                return false;
            });

            row.setOnClickListener(v -> {
                rightContent.removeCallbacks(pendingPage[0]);
                pageWaiting[0] = false;
                SoundEffects.playSelect();
                activeSidebarView[0] = row;
                activeTab[0] = item.tabId;
                updateSidebarSelection.run();
                if (renderRightPane[0] != null) renderRightPane[0].run();
                enterPage(rightContent);
            });

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.SETTINGS_NAV_ROW_HEIGHT_DP * density));
            if (i > 0) rLp.topMargin = (int) (TvUiTokens.SETTINGS_NAV_ROW_GAP_DP * density);
            menuList.addView(row, rLp);
            item.rowView = row;
        }

        for (NavItem item : navItems) {
            if (item.tabId == activeTab[0]) activeSidebarView[0] = item.rowView;
        }

        IntConsumer openProfilePage = page -> {
            int from = profilePage[0];
            if (page == PROFILE_LIST) profileSubtab[0] = PROFILE_SUBTAB_TV;
            profilePage[0] = page;
            renderRightPane[0].run();
            View target = page == PROFILE_MAIN ? rightContent.findViewWithTag(PROFILE_PAGE_ROWS[from])
                    : findFirstFocusableAfter(rightContent, rightContent.getChildAt(0));
            if (target != null) target.requestFocus();
        };

        // --- RENDER RIGHT CONTENT PANE ---
        renderRightPane[0] = () -> {
            int previousScroll = rightScroll.getScrollY();
            int tab = NavigationState.normalizeSettingsTab(activeTab[0]);
            activeTab[0] = tab;
            if (tab != TAB_PROFILE) profilePage[0] = PROFILE_MAIN;
            int page = profilePage[0];
            boolean samePage = lastRenderedTab[0] == tab && lastRenderedPage[0] == page;
            // Rebuilding the pane drops its views; the cursor goes back to the control it was on.
            View focusedControl = samePage ? rightContent.findFocus() : null;
            String focusedDescription = focusedControl == null || focusedControl.getContentDescription() == null
                    ? null : focusedControl.getContentDescription().toString();
            lastRenderedTab[0] = tab;
            lastRenderedPage[0] = page;
            rightContent.removeAllViews();
            // A category opens at its top, with its title in view.
            rightScroll.post(() -> rightScroll.scrollTo(0, samePage ? previousScroll : 0));

            if (tab == TAB_PROFILE) {
                // === TAB 0: PROFILES & MULTI-USER MANAGEMENT ===
                ProfileManager.UserProfile activeP = ProfileManager.getActiveProfile(activity);
                boolean activeChildMode = ChildModeManager.isChildModeEnabled(activity, activeP.id);
                List<ProfileManager.UserProfile> allProfiles = ProfileManager.getAllProfiles(activity);
                Runnable avatarChanged = () -> {
                    activity.updateTopBarUserIcon();
                    updateSidebarSelection.run();
                    if (renderRightPane[0] != null) renderRightPane[0].run();
                };
                Runnable back = () -> {
                    SoundEffects.playSelect();
                    openProfilePage.accept(PROFILE_MAIN);
                };

                if (page == PROFILE_AVATAR) {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_wallpaper,
                            activity.getString(R.string.profile_avatars_title),
                            activity.getString(R.string.active_profile_avatar_header, activeP.name), back));

                    LinearLayout avatarRow = new LinearLayout(activity);
                    avatarRow.setOrientation(LinearLayout.HORIZONTAL);
                    avatarRow.setGravity(Gravity.CENTER_VERTICAL);
                    avatarRow.setPadding(0, (int) (4 * density), 0, (int) (14 * density));
                    avatarRow.setClipChildren(false);
                    avatarRow.setClipToPadding(false);
                    // The uploaded photo, kept at the left of the row to come back to after trying another.
                    if (activeP.photoPath != null && new java.io.File(activeP.photoPath).isFile()) {
                        FrameLayout photo = new FrameLayout(activity);
                        photo.setFocusable(true);
                        photo.setClickable(true);
                        photo.setContentDescription(activity.getString(R.string.avatar_photo_choice));
                        photo.setTag("profile.avatar.photo");
                        int dim = (int) (56 * density);
                        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dim, dim);
                        pLp.setMarginEnd((int) (12 * density));
                        photo.setLayoutParams(pLp);
                        View chosen = new View(activity);
                        GradientDrawable chosenBg = new GradientDrawable();
                        chosenBg.setShape(GradientDrawable.OVAL);
                        chosenBg.setColor(Color.TRANSPARENT);
                        chosenBg.setStroke((int) (3f * density), TvUiTokens.NAV_SELECTION_BORDER);
                        chosen.setBackground(chosenBg);
                        chosen.setVisibility(activeP.customAvatarPath != null ? View.VISIBLE : View.GONE);
                        photo.addView(chosen, new FrameLayout.LayoutParams(dim, dim));
                        ProfileManager.UserProfile asPhoto = new ProfileManager.UserProfile(activeP.id, activeP.name,
                                activeP.avatarIndex, false, activeP.photoPath);
                        ImageView face = new ImageView(activity);
                        face.setImageDrawable(ProfileManager.getAvatarDrawable(activity, asPhoto, (int) (46 * density), false));
                        photo.addView(face, new FrameLayout.LayoutParams((int) (46 * density), (int) (46 * density), Gravity.CENTER));
                        TvFocusIndicator.attachAvatarFocusRing(photo, dim, density);
                        photo.setOnClickListener(v -> {
                            SoundEffects.playSelect();
                            if (!ProfileManager.selectPhotoAvatar(activity, activeP.id)) {
                                TvFeedback.show(activity, R.string.avatar_delete_failed, Toast.LENGTH_LONG);
                                return;
                            }
                            avatarChanged.run();
                        });
                        avatarRow.addView(photo);
                    }
                    for (int i = 0; i < 7; i++) {
                        final int idx = i;
                        FrameLayout frame = new FrameLayout(activity);
                        frame.setFocusable(true);
                        frame.setClickable(true);
                        frame.setContentDescription(ProfileManager.AVATAR_NAMES[idx]);
                        frame.setTag("profile.avatar.builtin." + idx);

                        int frameDim = (int) (56 * density);
                        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(frameDim, frameDim);
                        fLp.setMarginEnd((int) (12 * density));
                        frame.setLayoutParams(fLp);

                        // Outer White Ring for Selected Avatar
                        View ring = new View(activity);
                        GradientDrawable ringBg = new GradientDrawable();
                        ringBg.setShape(GradientDrawable.OVAL);
                        ringBg.setColor(Color.TRANSPARENT);
                        ringBg.setStroke((int) (3f * density), TvUiTokens.NAV_SELECTION_BORDER);
                        ring.setBackground(ringBg);
                        ring.setVisibility(ProfileManager.isBuiltInAvatarSelected(activeP, idx) ? View.VISIBLE : View.GONE);
                        frame.addView(ring, new FrameLayout.LayoutParams(frameDim, frameDim));
                        // Inner Avatar Circle ImageView
                        ImageView img = new ImageView(activity);
                        img.setImageResource(ProfileManager.getAvatarResId(idx));
                        int innerDim = (int) (46 * density);
                        FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(innerDim, innerDim, Gravity.CENTER);
                        frame.addView(img, imgLp);
                        // Draw above the avatar image so the focus ring cannot be clipped by it.
                        TvFocusIndicator.attachAvatarFocusRing(frame, frameDim, density);

                        frame.setOnClickListener(v -> {
                            SoundEffects.playSelect();
                            // Commit the built-in index and custom-photo reset as one profile transaction.
                            if (!ProfileManager.selectBuiltInAvatar(activity, activeP.id, idx)) {
                                TvFeedback.show(activity, R.string.avatar_delete_failed, Toast.LENGTH_LONG);
                                return;
                            }
                            avatarChanged.run();
                            TvFeedback.show(activity, activity.getString(R.string.avatar_selected_toast, ProfileManager.AVATAR_NAMES[idx]), Toast.LENGTH_SHORT);
                        });

                        avatarRow.addView(frame);
                    }
                    rightContent.addView(avatarRow);

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.avatar.upload",
                            activity.getString(R.string.avatar_upload_qr_action),
                            activity.getString(R.string.avatar_upload_qr_summary), null,
                            () -> activity.showAvatarUploadQrDialog(activeP.id, avatarChanged)));
                    if (hasAvatarPhoto(activeP)) rightContent.addView(buildCardRow(activity, density, outfit, "profile.avatar.default",
                            activity.getString(R.string.avatar_use_default_action),
                            activity.getString(R.string.avatar_use_default_summary), null, () -> {
                        if (!ProfileManager.clearCustomAvatar(activity, activeP.id)) {
                            TvFeedback.show(activity, R.string.avatar_delete_failed, Toast.LENGTH_LONG);
                            return;
                        }
                        avatarChanged.run();
                        TvFeedback.show(activity, R.string.avatar_default_restored, Toast.LENGTH_SHORT);
                    }));
                } else if (page == PROFILE_LIST && profileSubtab[0] == PROFILE_SUBTAB_FAMILY) {
                    // The family: kept apart from the TV's profiles, under its own subtab.
                    TextView[] tabs = profileListHeader(activity, density, outfit, rightContent, back, profileSubtab,
                            renderRightPane);
                    FamilySettings.addRows(activity, rightContent, density, outfit, () -> {
                        if (renderRightPane[0] != null) renderRightPane[0].run();
                    });
                    chainBelowSubtabs(rightContent, (View) tabs[0].getParent(), tabs[PROFILE_SUBTAB_FAMILY]);
                } else if (page == PROFILE_LIST) {
                    TextView[] tabs = profileListHeader(activity, density, outfit, rightContent, back, profileSubtab,
                            renderRightPane);

                    for (ProfileManager.UserProfile p : allProfiles) {
                        boolean isCur = p.id.equals(activeP.id);

                        LinearLayout pRow = new LinearLayout(activity);
                        pRow.setOrientation(LinearLayout.HORIZONTAL);
                        pRow.setGravity(Gravity.CENTER_VERTICAL);
                        pRow.setPadding((int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density), (int) (8 * density), (int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density), (int) (8 * density));
                        pRow.setMinimumHeight((int) (TvUiTokens.SETTINGS_ROW_MIN_HEIGHT_DP * density));
                        pRow.setFocusable(true);
                        pRow.setClickable(true);
                        pRow.setContentDescription(p.name);
                        pRow.setTag("profile.profile." + p.id);

                        boolean profileChildMode = ChildModeManager.isChildModeEnabled(activity, p.id);
                        ImageView ivP = new ImageView(activity);
                        ivP.setImageDrawable(ProfileManager.getAvatarDrawable(activity, p,
                                Math.round(32 * density), profileChildMode));
                        LinearLayout.LayoutParams ivpLp2 = new LinearLayout.LayoutParams((int) (32 * density), (int) (32 * density));
                        ivpLp2.setMarginEnd((int) (12 * density));
                        pRow.addView(ivP, ivpLp2);

                        TextView tvPName = new TextView(activity);
                        tvPName.setText(p.name + (profileChildMode ? activity.getString(R.string.child_mode_suffix) : ""));
                        tvPName.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
                        tvPName.setTextColor(TvUiTokens.TEXT_PRIMARY);
                        tvPName.setTypeface(outfit, isCur ? Typeface.BOLD : Typeface.NORMAL);
                        pRow.addView(tvPName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        if (isCur) {
                            TextView tvTag = new TextView(activity);
                            tvTag.setText(R.string.active_label);
                            tvTag.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                            tvTag.setTextColor(TvUiTokens.ACCENT_SECTION);
                            tvTag.setTypeface(outfit, Typeface.BOLD);
                            pRow.addView(tvTag);
                        } else if (allProfiles.size() > 1) {
                            TextView tvDel = new TextView(activity);
                            tvDel.setText(R.string.profile_row_options);
                            tvDel.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                            tvDel.setTextColor(TvUiTokens.TEXT_SECONDARY);
                            tvDel.setTypeface(outfit, Typeface.NORMAL);
                            pRow.addView(tvDel);
                        }

                        pRow.setSelected(isCur);
                        pRow.setBackground(capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
                        pRow.setOnClickListener(v -> {
                            SoundEffects.playSelect();
                            if (isCur) {
                                TvFeedback.show(activity, activity.getString(R.string.profile_already_active, p.name), Toast.LENGTH_SHORT);
                            } else {
                                showProfileOptions(activity, p, () -> {
                                    updateSidebarSelection.run();
                                    if (renderRightPane[0] != null) renderRightPane[0].run();
                                });
                            }
                        });

                        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        prLp.bottomMargin = (int) (TvUiTokens.SETTINGS_ROW_GAP_DP * density);
                        rightContent.addView(pRow, prLp);
                    }

                    // Add User Button
                    LinearLayout addUserBtn = buildCardRow(activity, density, outfit, "profile.add", activity.getString(R.string.add_profile_card_title), activity.getString(R.string.add_profile_card_summary), null, () -> {
                        UserSwitchDialog.showAddProfileDialog(activity, density, () -> {
                            updateSidebarSelection.run();
                            if (renderRightPane[0] != null) renderRightPane[0].run();
                        });
                    });
                    rightContent.addView(addUserBtn);
                    chainBelowSubtabs(rightContent, (View) tabs[0].getParent(), tabs[PROFILE_SUBTAB_TV]);

                } else if (page == PROFILE_PARENTAL) {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_shield_child,
                            activity.getString(R.string.parent_controls_section),
                            activity.getString(R.string.profile_user_title, activeP.name), back));

                    boolean isChildOn = ChildModeManager.isChildModeEnabled(activity);
                    Set<String> lockedSet = ChildModeManager.getLockedApps(activity);
                    Set<String> hiddenSet = ChildModeManager.getHiddenApps(activity);

                    rightContent.addView(buildSwitchRow(activity, density, outfit, "profile.child-mode",
                            activity.getString(R.string.child_mode_switch_title),
                            activity.getString(R.string.child_mode_switch_description),
                            isChildOn, isChecked -> {
                                ChildModeManager.promptPin(activity, activity.getString(R.string.child_mode_pin_confirm_title), activity.getString(R.string.child_mode_pin_confirm_message), new ChildModeManager.PinCallback() {
                                    @Override
                                    public void onSuccess() {
                                        // Everyone knows the default; a lock that opens with it protects nothing.
                                        if (isChecked && ChildModeManager.isDefaultPin(activity)) {
                                            showNewPinDialog(activity, R.string.new_pin_required_message,
                                                    this::apply, this::onCancelled);
                                        } else {
                                            apply();
                                        }
                                    }

                                    private void apply() {
                                        if (!ChildModeManager.setChildModeEnabled(activity, isChecked)) {
                                            TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                                            if (renderRightPane[0] != null) renderRightPane[0].run();
                                            return;
                                        }
                                        activity.reloadTiles();
                                        activity.updateTopBarUserIcon();
                                        updateSidebarSelection.run();
                                        TvFeedback.show(activity, isChecked ? R.string.child_mode_enabled : R.string.child_mode_disabled, Toast.LENGTH_SHORT);
                                        if (renderRightPane[0] != null) renderRightPane[0].run();
                                    }

                                    @Override
                                    public void onCancelled() {
                                        if (renderRightPane[0] != null) renderRightPane[0].run();
                                    }
                                });
                            }));

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.lock-apps",
                            activity.getString(R.string.lock_apps_row_title),
                            activity.getString(R.string.lock_apps_row_summary),
                            () -> activity.getString(R.string.app_count_value, lockedSet.size()),
                            () -> showAppLockPicker(activity, density, outfit, false, () -> {
                                if (renderRightPane[0] != null) renderRightPane[0].run();
                            })));

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.hide-apps",
                            activity.getString(R.string.hide_apps_row_title),
                            activity.getString(R.string.hide_apps_row_summary),
                            () -> activity.getString(R.string.app_count_value, hiddenSet.size()),
                            () -> showAppLockPicker(activity, density, outfit, true, () -> {
                                if (renderRightPane[0] != null) renderRightPane[0].run();
                            })));

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.pin",
                            activity.getString(R.string.change_pin_title),
                            activity.getString(R.string.change_pin_summary),
                            () -> ChildModeManager.isDefaultPin(activity) ? activity.getString(R.string.default_pin_label) : "••••",
                            () -> showChangePinDialog(activity, density, outfit)));
                } else if (page == PROFILE_TIMER) {
                    WatchTimerSettings.addPage(activity, rightContent, density, outfit, back, () -> {
                        if (renderRightPane[0] != null) renderRightPane[0].run();
                    });
                } else {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_person,
                            activity.getString(R.string.settings_tab_profile),
                            activity.getString(R.string.profile_page_summary), null));

                    // Who is active on the left, what can be changed on the right. No scrolling.
                    LinearLayout front = new LinearLayout(activity);
                    front.setOrientation(LinearLayout.HORIZONTAL);
                    front.setClipChildren(false);
                    LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                            (int) (176 * density), ViewGroup.LayoutParams.MATCH_PARENT);
                    heroLp.setMarginEnd((int) (12 * density));
                    heroLp.bottomMargin = (int) (TvUiTokens.SETTINGS_FRONT_ROW_GAP_DP * density);
                    front.addView(profileHero(activity, density, outfit, activeP, activeChildMode), heroLp);

                    LinearLayout frontRows = new LinearLayout(activity);
                    frontRows.setOrientation(LinearLayout.VERTICAL);
                    frontRows.setClipChildren(false);
                    front.addView(frontRows, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_AVATAR],
                            activity.getString(R.string.profile_avatars_title),
                            avatarSamples(activity, density, activeP, activeChildMode),
                            () -> openProfilePage.accept(PROFILE_AVATAR)));
                    frontRows.addView(frontRow(activity, density, outfit, "profile.rename",
                            activity.getString(R.string.profile_rename_title),
                            valueLabel(activity, outfit, () -> activeP.name), () -> {
                        SoundEffects.playSelect();
                        showEditNameDialog(activity, newName -> {
                            if (!ProfileManager.setProfileName(activity, newName)) {
                                TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                                return;
                            }
                            activity.updateTopBarUserIcon();
                            updateSidebarSelection.run();
                            if (renderRightPane[0] != null) renderRightPane[0].run();
                        });
                    }));
                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_LIST],
                            activity.getString(R.string.profile_list_title),
                            valueLabel(activity, outfit, () -> profileListValue(activity, allProfiles.size())),
                            () -> openProfilePage.accept(PROFILE_LIST)));
                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_PARENTAL],
                            activity.getString(R.string.parent_controls_section),
                            valueLabel(activity, outfit, () -> serviceState(activity, activeChildMode)),
                            () -> openProfilePage.accept(PROFILE_PARENTAL)));
                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_TIMER],
                            activity.getString(R.string.watch_timer_title),
                            valueLabel(activity, outfit, () -> WatchTimerSettings.summary(activity)),
                            () -> openProfilePage.accept(PROFILE_TIMER)));
                    rightContent.addView(front);
                }

            } else if (tab == TAB_HOME_SCREEN) {
                // === TAB 1: HOME SCREEN ===
                rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_header_home,
                        activity.getString(R.string.settings_tab_home), activity.getString(R.string.settings_page_home), null));
                if (homeSubtab[0] != HOME_SUBTAB_APPS) homeSubtab[0] = HOME_SUBTAB_SCREEN;
                TextView[] homeTabs = addSubtabs(activity, density, outfit, rightContent, new String[]{
                        activity.getString(R.string.home_subtab_screen), activity.getString(R.string.home_subtab_apps)},
                        homeSubtab[0], target -> {
                            homeSubtab[0] = target;
                            navigationPrefs.edit().putInt("home_subtab", target).apply();
                            if (renderRightPane[0] != null) renderRightPane[0].run();
                        });
                View homeStrip = homeTabs[0].getParent() instanceof View ? (View) homeTabs[0].getParent() : null;
                if (homeSubtab[0] == HOME_SUBTAB_APPS) {
                    addSectionHeader(rightContent, outfit, activity.getString(R.string.home_apps_on_home_section));
                    rightContent.addView(buildCardRow(activity, density, outfit, "home.apps-order",
                            activity.getString(R.string.home_apps_order_title),
                            activity.getString(R.string.home_apps_order_summary),
                            () -> activity.getString(R.string.app_count_value, activity.homeAppsInOrder().size()),
                            () -> HomeAppsSettings.showOrder(activity)));
                    rightContent.addView(buildCardRow(activity, density, outfit, "home.apps-hide",
                            activity.getString(R.string.home_apps_hide_title),
                            activity.getString(R.string.home_apps_hide_summary),
                            () -> activity.getString(R.string.home_apps_hidden_value, HomeApps.hidden(activity).size()),
                            () -> HomeAppsSettings.showHidden(activity)));
                    addSectionHeader(rightContent, outfit, activity.getString(R.string.home_apps_installed_section));
                    rightContent.addView(buildCardRow(activity, density, outfit, "home.apps-remove",
                            activity.getString(R.string.home_apps_remove_title),
                            activity.getString(R.string.home_apps_remove_summary),
                            () -> activity.getString(R.string.app_count_value, HomeAppsSettings.removableCount(activity)),
                            () -> HomeAppsSettings.showRemove(activity)));
                    chainBelowSubtabs(rightContent, homeStrip, homeTabs[homeSubtab[0]]);
                } else {

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_dock));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.dock-orientation",
                        activity.getString(R.string.dock_orientation_title),
                        activity.getString(R.string.dock_orientation_summary),
                        () -> activity.getString(DockPreferences.load(activity).orientation == DockPreferences.Orientation.VERTICAL
                                ? R.string.dock_orientation_vertical : R.string.dock_orientation_horizontal),
                        activity::showDockOrientationDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.dock-capacity",
                        activity.getString(R.string.dock_capacity_title),
                        activity.getString(R.string.dock_capacity_summary),
                        () -> activity.getString(R.string.app_count_value, DockPreferences.load(activity).capacity),
                        activity::showDockCapacityDialog));

                // What shows on the home screen, by where it sits: the capsules along the top, then prayer.
                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_top_capsules));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "home.location-pill",
                        activity.getString(R.string.location_pill_title),
                        activity.getString(R.string.location_pill_summary),
                        activity.isLocationPillEnabled(), activity::setLocationPillEnabled));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "home.weather",
                        activity.getString(R.string.weather_widget_title),
                        activity.getString(R.string.weather_widget_summary),
                        activity.isWeatherWidgetEnabled(), activity::setWeatherWidgetEnabled));
                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_home_prayer));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "prayer.panel",
                        activity.getString(R.string.prayer_panel_title), activity.getString(R.string.prayer_panel_summary),
                        activity.isIslamicShelfEnabled(), activity::setIslamicShelfEnabled));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "prayer.daily-ayah",
                        activity.getString(R.string.daily_ayah_switch_title), activity.getString(R.string.daily_ayah_switch_summary),
                        WeeklyAyah.shown(activity), isChecked -> {
                            WeeklyAyah.setShown(activity, isChecked);
                            activity.showAyah(WeeklyAyah.last(activity));
                            if (isChecked) activity.updateAyah();
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "prayer.ramadan",
                        activity.getString(R.string.ramadan_switch_title), activity.getString(R.string.ramadan_switch_summary),
                        activity.isRamadanModeEnabled(), activity::setRamadanModeEnabled));
                rightContent.addView(buildCardRow(activity, density, outfit, "prayer.azan",
                        activity.getString(R.string.azan_settings_row_title),
                        activity.getString(R.string.azan_settings_row_summary), null,
                        activity::showAzanSettingsDialog));

                chainBelowSubtabs(rightContent, homeStrip, homeTabs[homeSubtab[0]]);
                }

            } else if (tab == TAB_APPEARANCE) {
                // === TAB 2: APPEARANCE ===
                rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_appearance,
                        activity.getString(R.string.settings_tab_appearance), activity.getString(R.string.settings_page_appearance), null));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_wallpaper));
                rightContent.addView(buildCardRow(activity, density, outfit, "appearance.wallpaper-collection",
                        activity.getString(R.string.wallpaper_collection_title),
                        activity.getString(R.string.wallpaper_collection_summary),
                        activity::getWallpaperCollectionSummary,
                        activity::showWallpaperCollectionManagementDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "appearance.wallpaper-interval",
                        activity.getString(R.string.wallpaper_interval_title),
                        activity.getString(R.string.wallpaper_interval_summary),
                        activity::getWallpaperIntervalSummary,
                        activity::showWallpaperIntervalManagementDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "appearance.custom-wallpaper",
                        activity.getString(R.string.wallpaper_manage_title_card),
                        activity.getString(R.string.wallpaper_manage_summary_card), null,
                        activity::showCustomWallpaperManagerManagementDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_effects));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.glass",
                        activity.getString(R.string.glass_effect_setting_title),
                        activity.getString(R.string.glass_effect_setting_description),
                        activity.isGlassEffectsEnabled(), isChecked -> {
                            activity.setGlassEffectsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.glass_effect_enabled : R.string.glass_effect_disabled, Toast.LENGTH_SHORT);
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.icon-animation",
                        activity.getString(R.string.icon_animation_setting_title),
                        activity.getString(R.string.icon_animation_setting_description),
                        activity.isIconAnimationsEnabled(), isChecked -> {
                            activity.setIconAnimationsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.icon_animation_enabled : R.string.icon_animation_disabled, Toast.LENGTH_SHORT);
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.icon-glow",
                        activity.getString(R.string.icon_glow_setting_title),
                        activity.getString(R.string.icon_glow_setting_description),
                        activity.isIconGlowEffectsEnabled(), isChecked -> {
                            activity.setIconGlowEffectsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.icon_glow_enabled : R.string.icon_glow_disabled, Toast.LENGTH_SHORT);
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.weather",
                        activity.getString(R.string.weather_animation_setting_title),
                        activity.getString(R.string.weather_animation_setting_description),
                        activity.isDynamicWeatherEffectsEnabled(), isChecked -> {
                            activity.setDynamicWeatherEffectsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.weather_animation_enabled : R.string.weather_animation_disabled, Toast.LENGTH_SHORT);
                        }));

            } else if (tab == TAB_STANDBY) {
                rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_standby_clock,
                        activity.getString(R.string.settings_tab_standby), activity.getString(R.string.settings_page_standby), null));

                LinearLayout subtabBar = new LinearLayout(activity);
                subtabBar.setOrientation(LinearLayout.HORIZONTAL);
                subtabBar.setGravity(Gravity.CENTER_VERTICAL);
                subtabBar.setPadding(0, (int) (4 * density), 0, (int) (10 * density));
                subtabBar.setClipChildren(false);
                subtabBar.setClipToPadding(false);
                String[] subtabLabels = {
                        activity.getString(R.string.standby_subtab_general), activity.getString(R.string.standby_subtab_photos),
                        activity.getString(R.string.standby_subtab_layout), activity.getString(R.string.standby_subtab_android)};
                if (standbySubtab[0] < 0 || standbySubtab[0] >= subtabLabels.length) standbySubtab[0] = 0;
                FrameLayout tabStrip = new FrameLayout(activity);
                TextView[] subtabViews = new TextView[subtabLabels.length];
                for (int i = 0; i < subtabLabels.length; i++) {
                    final int target = i;
                    TextView tabView = new TextView(activity);
                    subtabViews[i] = tabView;
                    tabView.setText(subtabLabels[i]);
                    tabView.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                    tabView.setTypeface(outfit, Typeface.BOLD);
                    tabView.setGravity(Gravity.CENTER);
                    tabView.setSingleLine(true);
                    tabView.setFocusable(true);
                    tabView.setClickable(true);
                    tabView.setPadding((int) (8 * density), 0, (int) (8 * density), 0);
                    tabView.setContentDescription(subtabLabels[i]);
                    tabView.setId(View.generateViewId());
                    tabView.setSelected(standbySubtab[0] == i);
                    tabView.setTag("settings.subtab");
                    tabView.setDefaultFocusHighlightEnabled(false);
                    tabView.setBackground(capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
                    tabView.setTextColor(standbySubtab[0] == i
                            ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
                    LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                            0, (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density), 1f);
                    if (i > 0) tabLp.setMarginStart((int) (6 * density));
                    subtabBar.addView(tabView, tabLp);
                    tabView.setOnFocusChangeListener((v, hasFocus) -> {
                        tabView.setTextColor(hasFocus || standbySubtab[0] == target
                                ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
                    });
                    tabView.setOnClickListener(v -> {
                        standbySubtab[0] = target;
                        activity.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).edit()
                                .putInt("settings_subtab", target).apply();
                        if (renderRightPane[0] != null) renderRightPane[0].run();
                        rightContent.post(() -> {
                            View currentStrip = rightContent.getChildAt(1);
                            if (currentStrip instanceof ViewGroup) {
                                View currentTabs = ((ViewGroup) currentStrip).getChildAt(0);
                                if (currentTabs instanceof ViewGroup) {
                                    View selected = ((ViewGroup) currentTabs).getChildAt(target);
                                    if (selected != null) selected.requestFocus();
                                }
                            }
                        });
                    });
                }
                tabStrip.setClipChildren(false);
                tabStrip.addView(subtabBar, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                rightContent.addView(tabStrip);
                int photoCount = activity.getStandbyPhotoCount();
                boolean photoMode = activity.isStandbyPhotoMode();
                android.content.SharedPreferences standbyPrefs = activity.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE);
                boolean standbyEnabled = standbyPrefs.getBoolean("standby_enabled", true);
                if (standbySubtab[0] == STANDBY_GENERAL) {
                    rightContent.addView(buildSwitchRow(activity, density, outfit, "standby.enabled",
                            activity.getString(R.string.standby_enable_title),
                            activity.getString(R.string.standby_enable_summary),
                            standbyEnabled, checked -> {
                                standbyPrefs.edit().putBoolean("standby_enabled", checked).commit();
                                activity.onStandbyEnabledChanged();
                            }));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.preview",
                            activity.getString(R.string.standby_preview_title),
                            activity.getString(R.string.standby_preview_summary), null,
                            activity::showStandbyPreviewWindow));
                } else if (standbySubtab[0] == STANDBY_PHOTOS) {
                    rightContent.addView(buildSwitchRow(activity, density, outfit, "standby.use-photos",
                            activity.getString(R.string.standby_use_photos_title),
                            activity.getString(R.string.standby_use_photos_summary),
                            photoMode, checked -> {
                                if (checked && activity.getStandbyPhotoCount() == 0) {
                                    // Nothing to show yet: the switch leads to the upload instead of doing nothing.
                                    TvFeedback.show(activity, R.string.standby_photos_needed, Toast.LENGTH_LONG);
                                    activity.showStandbyUploadQrDialog();
                                } else {
                                    activity.setStandbyPhotoMode(checked);
                                }
                                if (renderRightPane[0] != null) renderRightPane[0].run();
                            }));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.upload",
                            activity.getString(R.string.standby_upload_title),
                            activity.getString(R.string.standby_upload_summary),
                            () -> activity.getString(R.string.photo_count_value, activity.getStandbyPhotoCount()),
                            activity::showStandbyUploadQrDialog));
                    if (photoCount > 0) {
                        rightContent.addView(buildCardRow(activity, density, outfit, "standby.clear-photos",
                                activity.getString(R.string.standby_clear_title),
                                activity.getString(R.string.standby_clear_summary), null, () -> {
                                    SettingsSheet.question(activity, R.drawable.ic_trash,
                                            activity.getString(R.string.standby_clear_confirm_title),
                                            activity.getString(R.string.standby_clear_summary),
                                            activity.getString(R.string.standby_clear_confirm_action), () -> {
                                                activity.clearStandbyPhotos();
                                                if (renderRightPane[0] != null) renderRightPane[0].run();
                                            }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP);
                                }));
                    }
                } else if (standbySubtab[0] == STANDBY_LAYOUT) {
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.position",
                            activity.getString(R.string.standby_position_title),
                            activity.getString(R.string.standby_position_summary), null,
                            activity::showStandbyWidgetEditor));
                    String[] widgetValues = {"linear", "column", "bentang", "compact"};
                    String[] widgetNames = {
                            activity.getString(R.string.standby_shape_linear), activity.getString(R.string.standby_shape_column),
                            activity.getString(R.string.standby_shape_wide), activity.getString(R.string.standby_shape_compact)};
                    int selectedWidget = Math.max(0, java.util.Arrays.asList(widgetValues)
                            .indexOf(standbyPrefs.getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE)));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.shape",
                            activity.getString(R.string.standby_shape_title),
                            activity.getString(R.string.standby_shape_summary),
                            () -> widgetNames[selectedWidget], () -> {
                                SettingsSheet shapes = new SettingsSheet(activity, R.drawable.ic_grid,
                                        activity.getString(R.string.standby_shape_title),
                                        activity.getString(R.string.standby_shape_summary));
                                for (int i = 0; i < widgetValues.length; i++) {
                                    String shape = widgetValues[i];
                                    shapes.choice("standby.shape." + shape, 0, widgetNames[i], null, i == selectedWidget, () -> {
                                        standbyPrefs.edit().putString("widget_layout", shape).apply();
                                        if (renderRightPane[0] != null) renderRightPane[0].run();
                                    });
                                }
                                shapes.show(SettingsSheet.LIST_WIDTH_DP);
                            }));
                } else {
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.android-screensaver",
                            activity.getString(R.string.screensaver_settings_title),
                            activity.getString(R.string.screensaver_settings_summary), null,
                            () -> openDeviceSettingsOrFeedback(activity, SettingsPages.screensaver(activity))));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.screen-off",
                            activity.getString(R.string.display_timeout_title),
                            activity.getString(R.string.display_timeout_summary), null,
                            () -> openDeviceSettingsOrFeedback(activity, SettingsPages.screenOff(activity))));
                    addSectionHeader(rightContent, outfit, activity.getString(R.string.android_screensaver_status_title));
                    rightContent.addView(buildStandbyDiagnosticsCard(activity, density, outfit));
                }
                int selectedIndex = standbySubtab[0] >= 0 && standbySubtab[0] < subtabViews.length
                        ? standbySubtab[0] : 0;
                ArrayList<View> standbyControls = new ArrayList<>();
                collectFocusableAfter(rightContent, tabStrip, standbyControls);
                if (!standbyControls.isEmpty()) {
                    subtabViews[selectedIndex].setNextFocusDownId(standbyControls.get(0).getId());
                    for (int i = 0; i < standbyControls.size(); i++) {
                        View control = standbyControls.get(i);
                        if (i > 0) control.setNextFocusUpId(standbyControls.get(i - 1).getId());
                        else control.setNextFocusUpId(subtabViews[selectedIndex].getId());
                        if (i + 1 < standbyControls.size()) {
                            control.setNextFocusDownId(standbyControls.get(i + 1).getId());
                        }
                    }
                }

            } else if (tab == TAB_DEVICE_SETTINGS) {
                // === TAB: DEVICE SETTINGS (GENERAL + REMOTE + ACCESSIBILITY + TV) ===
                rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_tv_display,
                        activity.getString(R.string.settings_tab_device), activity.getString(R.string.settings_page_device), null));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.device_accessibility_section));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.default-launcher",
                        activity.getString(R.string.default_launcher_status_title),
                        activity.getString(R.string.default_launcher_status_summary), () -> currentLauncherLabel(activity),
                        () -> showDefaultLauncherDialog(activity)));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.home-key",
                        activity.getString(R.string.home_key_status_title),
                        activity.getString(R.string.home_key_status_summary),
                        () -> serviceState(activity, DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class)),
                        () -> showHomeButtonDialog(activity)));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.input-key",
                        activity.getString(R.string.input_key_status_title),
                        activity.getString(R.string.input_key_status_summary),
                        () -> serviceState(activity, DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, InputKeyService.class)),
                        () -> ServiceSwitch.show(activity, ServiceSwitch.Kind.ACCESSIBILITY, InputKeyService.class,
                                R.drawable.ic_input, R.string.input_key_status_title, R.string.input_key_purpose,
                                R.string.input_key_page, ModernSettingsDialog::refreshPane)));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.notification-access",
                        activity.getString(R.string.notification_access_title),
                        activity.getString(R.string.notification_access_summary),
                        () -> serviceState(activity, DeviceSettingsStatus.isNotificationListenerEnabled(activity, MediaNotificationListener.class)),
                        () -> ServiceSwitch.show(activity, ServiceSwitch.Kind.NOTIFICATION, MediaNotificationListener.class,
                                R.drawable.ic_music, R.string.notification_access_title,
                                R.string.notification_access_purpose, R.string.notification_access_page,
                                ModernSettingsDialog::refreshPane)));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_sound));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.interface-sound",
                        activity.getString(R.string.interface_sound_title),
                        activity.getString(R.string.interface_sound_summary),
                        () -> SoundEffects.getThemeDisplayName(SoundEffects.getActiveTheme(activity), activity),
                        activity::showSoundEffectsDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.interface-sound-volume",
                        activity.getString(R.string.sound_volume_title),
                        activity.getString(R.string.sound_volume_summary),
                        () -> activity.getString(R.string.sound_volume_value, SoundEffects.volume(activity)),
                        () -> activity.showSoundVolumeDialog(null)));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.power_maintenance_section));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.power",
                        activity.getString(R.string.power_tv_title), activity.getString(R.string.power_tv_summary), null,
                        activity::showTurnOffDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.restart",
                        activity.getString(R.string.restart_tv_title), activity.getString(R.string.restart_tv_summary), null,
                        activity::showRestartDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.clear-cache",
                        activity.getString(R.string.clear_tv_cache_title), activity.getString(R.string.clear_tv_cache_summary), null,
                        activity::showCleanTvCacheDialog));


            } else if (tab == TAB_GENERAL) {
                // === TAB: LANGUAGE, UPDATES, HELP ===
                rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_settings,
                        activity.getString(R.string.settings_tab_general), activity.getString(R.string.settings_page_general), null));

                // Where the TV is: prayer times, weather and air quality follow it.
                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_location));
                rightContent.addView(buildCardRow(activity, density, outfit, "prayer.location",
                        activity.getString(R.string.location_prayer_title),
                        activity.getString(R.string.location_prayer_summary), () -> {
                            Location.Zone place = Location.chosen(activity);
                            return place == null || place.town == null ? "" : place.town;
                        },
                        () -> activity.startActivity(new Intent(activity, LocationActivity.class))));
                // Where the times come from: the Kemenag method worked out on the TV, the one source.
                rightContent.addView(buildCardRow(activity, density, outfit, "prayer.source",
                        activity.getString(R.string.prayer_source_title),
                        activity.getString(R.string.prayer_source_summary),
                        () -> PrayerTimes.sourceLabel(activity),
                        () -> TvFeedback.show(activity, R.string.prayer_source_detail, Toast.LENGTH_LONG)));

                // The Hijri date follows the sidang isbat: a day either way, for the prayer heading and Ramadan.
                rightContent.addView(buildCardRow(activity, density, outfit, "prayer.hijri-offset",
                        activity.getString(R.string.hijri_offset_title),
                        activity.getString(R.string.hijri_offset_summary), () -> {
                            int offset = RamadanMode.hijriOffset(activity);
                            return activity.getString(R.string.hijri_offset_value, (offset > 0 ? "+" : "") + offset);
                        },
                        activity::showHijriOffsetDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_app));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.language",
                        activity.getString(R.string.app_language_title), activity.getString(R.string.app_language_summary),
                        () -> AppLanguage.LANG_EN.equals(AppLanguage.getLanguage(activity)) ? "English" : "Bahasa Indonesia",
                        activity::showLanguageDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.setup",
                        activity.getString(R.string.setup_settings_title), activity.getString(R.string.setup_settings_summary),
                        null, activity::openSetupFromSettings));
                boolean hasUpdate = AppUpdateManager.isUpdateAvailable(activity);
                if (hasUpdate) AppUpdateManager.markSeen(activity);
                rightContent.addView(buildCardRow(activity, density, outfit, "general.updates",
                        activity.getString(hasUpdate ? R.string.update_available_title : R.string.check_updates_title),
                        hasUpdate ? activity.getString(R.string.update_available_summary, AppUpdateManager.getNewVersionName(activity))
                                : activity.getString(R.string.check_updates_summary),
                        () -> activity.getString(R.string.version_value, activity.getAppVersionName()),
                        () -> {
                            if (hasUpdate) AppUpdateManager.checkForUpdates(activity, true);
                            else activity.showManualUpdateDialog();
                        }));

                rightContent.addView(buildCardRow(activity, density, outfit, "general.backup",
                        activity.getString(R.string.backup_row_title), activity.getString(R.string.backup_row_summary),
                        null, activity::showSettingsBackupQrDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_help));
                // Everything about this TV in one popup of tiles, read from Android when it opens.
                rightContent.addView(buildCardRow(activity, density, outfit, "device.information",
                        activity.getString(R.string.device_specs_title), activity.getString(R.string.device_specs_row_summary),
                        DeviceInfoSheet::model, () -> DeviceInfoSheet.show(activity)));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.info-actions",
                        activity.getString(R.string.info_actions_title_card), activity.getString(R.string.info_actions_summary_card), null,
                        activity::showInfoActionsDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.android-settings",
                        activity.getString(R.string.android_settings_title), activity.getString(R.string.android_settings_summary), null,
                        () -> {
                            if (!openDeviceSettings(activity, activity.systemIntent(Settings.ACTION_SETTINGS))) {
                                TvFeedback.show(activity, R.string.android_settings_unavailable, Toast.LENGTH_SHORT);
                            }
                        }));
            }

            if (focusedDescription != null) {
                View same = findControlByDescription(rightContent, focusedDescription);
                if (same != null && same.isFocusable()) same.requestFocus();
                else if (page != PROFILE_MAIN) {
                    View first = findFirstFocusableAfter(rightContent, rightContent.getChildAt(0));
                    if (first != null) first.requestFocus();
                } else if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
            }
            applyPopupTextShadow(rightContent, density);
        };

        searchBox.setOnClickListener(v -> {
            SoundEffects.playSelect();
            SettingsSheet searchSheet = new SettingsSheet(activity, R.drawable.ic_search,
                    activity.getString(R.string.settings_search_title), null);
            EditText searchInput = searchSheet.input(activity.getString(R.string.settings_search_hint), null, 0);
            searchSheet.cancel(activity.getString(R.string.cancel_action));
            searchSheet.primary(activity.getString(R.string.search_action), () -> {
                String query = searchInput.getText().toString().trim();
                if (query.isEmpty()) {
                    searchInput.setError(activity.getString(R.string.search_keyword_required));
                    searchInput.requestFocus();
                    return;
                }
                List<SearchEntry> matches = new ArrayList<>();
                for (SearchEntry entry : buildSearchEntries(activity)) {
                    if (SettingsSearchIndex.matches(query, entry.title, entry.summary)) matches.add(entry);
                }
                if (matches.isEmpty()) {
                    TvFeedback.show(activity, R.string.settings_search_not_found, Toast.LENGTH_LONG);
                    searchInput.requestFocus();
                    return;
                }
                searchSheet.dialog.dismiss();
                SettingsSheet results = new SettingsSheet(activity, R.drawable.ic_search,
                        activity.getString(R.string.settings_search_results), query);
                for (SearchEntry match : matches) {
                    results.row("search." + match.id, iconFor(match.id), match.title,
                            settingsCategoryLabel(activity, match.tabId), null, () -> {
                                results.dialog.dismiss();
                                activeTab[0] = match.tabId;
                                if (match.tabId == TAB_STANDBY) standbySubtab[0] = match.page;
                                if (match.tabId == TAB_HOME_SCREEN) homeSubtab[0] = match.page;
                                profilePage[0] = match.tabId == TAB_PROFILE ? match.page : PROFILE_MAIN;
                                if (profilePage[0] == PROFILE_FAMILY) {
                                    profilePage[0] = PROFILE_LIST;
                                    profileSubtab[0] = PROFILE_SUBTAB_FAMILY;
                                } else if (profilePage[0] == PROFILE_LIST) {
                                    profileSubtab[0] = PROFILE_SUBTAB_TV;
                                }
                                for (NavItem item : navItems) {
                                    if (item.tabId == match.tabId) activeSidebarView[0] = item.rowView;
                                }
                                updateSidebarSelection.run();
                                renderRightPane[0].run();
                                rightContent.post(() -> {
                                    View target = findControlBySearchEntry(rightContent, match);
                                    if (target != null && target.isFocusable() && target.requestFocus()) return;
                                    if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
                                });
                            });
                }
                results.show(SettingsSheet.LIST_WIDTH_DP);
            });
            searchSheet.show(SettingsSheet.LIST_WIDTH_DP);
        });

        // Initial render of Tab 0 (Profile)
        updateSidebarSelection.run();
        renderRightPane[0].run();

        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brandBlock = new LinearLayout(activity);
        brandBlock.setGravity(Gravity.CENTER_VERTICAL);
        brandBlock.setPadding((int) (4 * density), 0, 0, 0);
        ImageView brandIcon = new ImageView(activity);
        // The round mark alone, no square behind it, so it sits on the glass like the wordmark beside it.
        brandIcon.setImageResource(R.drawable.logo_dempo);
        brandIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams brandIconLp = new LinearLayout.LayoutParams((int) (38 * density), (int) (38 * density));
        brandIconLp.setMarginEnd((int) (10 * density));
        brandBlock.addView(brandIcon, brandIconLp);
        LinearLayout brandWords = new LinearLayout(activity);
        brandWords.setOrientation(LinearLayout.VERTICAL);
        brandWords.setGravity(Gravity.CENTER_VERTICAL);
        // The name first, as a wordmark: "Dempo" carries the weight, "Home" steps back.
        TextView brandTitle = new TextView(activity);
        brandTitle.setText(wordmark(activity.getString(R.string.app_name)));
        brandTitle.setTextSize(TvUiTokens.SETTINGS_WORDMARK_SP);
        brandTitle.setSingleLine(true);
        brandTitle.setIncludeFontPadding(false);
        brandTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        brandTitle.setTypeface(outfit, Typeface.NORMAL);
        brandTitle.setContentDescription(activity.getString(R.string.settings_brand));
        brandWords.addView(brandTitle);
        // Then where you are, spaced out in small capitals.
        TextView popupTitle = new TextView(activity);
        popupTitle.setText(activity.getString(R.string.settings_popup_title).toUpperCase(java.util.Locale.getDefault()));
        popupTitle.setTextSize(TvUiTokens.SETTINGS_EYEBROW_SP);
        popupTitle.setLetterSpacing(0.24f);
        popupTitle.setSingleLine(true);
        popupTitle.setIncludeFontPadding(false);
        popupTitle.setTextColor(TvUiTokens.TEXT_SECONDARY);
        popupTitle.setTypeface(outfit, Typeface.BOLD);
        // A short accent stroke leads into it, tying the two lines into one mark.
        LinearLayout eyebrow = new LinearLayout(activity);
        eyebrow.setGravity(Gravity.CENTER_VERTICAL);
        eyebrow.setPadding(0, (int) (6 * density), 0, 0);
        View stroke = new View(activity);
        GradientDrawable strokeShape = new GradientDrawable();
        strokeShape.setCornerRadius(density);
        strokeShape.setColor(TvUiTokens.ACCENT_BLUE);
        stroke.setBackground(strokeShape);
        stroke.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams strokeLp = new LinearLayout.LayoutParams((int) (14 * density), Math.max(2, (int) (2 * density)));
        strokeLp.setMarginEnd((int) (7 * density));
        eyebrow.addView(stroke, strokeLp);
        eyebrow.addView(popupTitle);
        brandWords.addView(eyebrow);
        brandBlock.addView(brandWords);
        // The brand is as wide as the categories, so search begins on the page's left edge.
        header.addView(brandBlock, new LinearLayout.LayoutParams(leftWidth, ViewGroup.LayoutParams.MATCH_PARENT));
        // Search heads the categories, under the brand; the middle of the header is left open.
        android.widget.FrameLayout middle = new android.widget.FrameLayout(activity);
        header.addView(middle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // The connection MainActivity already watches. OK opens the same Wi-Fi panel as on the home screen.
        TextView wifiStatus = capsuleText(activity, outfit, TvUiTokens.TEXT_PRIMARY);
        wifiStatus.setMaxWidth((int) (150 * density));
        wifiStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        wifiBox.addView(wifiStatus);
        showNetwork(activity, wifiBox, wifiStatus);
        wifiBox.setOnClickListener(v -> activity.showWifiPopup(() -> wifiBox.post(wifiBox::requestFocus)));
        // Wi-Fi is not in this header: it is one press away on the home screen, and the header stays calm.

        // The time large, a hairline, then the day over the date: the popup covers the home screen's clock.
        LinearLayout when = new LinearLayout(activity);
        when.setTag("settings.header-clock");
        when.setGravity(Gravity.CENTER_VERTICAL);
        TextClock clock = new TextClock(activity);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(TvUiTokens.SETTINGS_WORDMARK_SP + 7);
        clock.setTextColor(TvUiTokens.TEXT_PRIMARY);
        clock.setTypeface(outfit, Typeface.BOLD);
        clock.setLetterSpacing(0.02f);
        clock.setIncludeFontPadding(false);
        when.addView(clock);
        View hairline = new View(activity);
        hairline.setBackgroundColor(0x40FFFFFF);
        hairline.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams hairLp = new LinearLayout.LayoutParams(Math.max(1, (int) density), (int) (26 * density));
        hairLp.setMarginStart((int) (12 * density));
        hairLp.setMarginEnd((int) (12 * density));
        when.addView(hairline, hairLp);
        LinearLayout date = new LinearLayout(activity);
        date.setOrientation(LinearLayout.VERTICAL);
        // The day and date in the launcher's own language (a TextClock would use the TV's).
        java.util.Locale language = activity.getResources().getConfiguration().getLocales().get(0);
        java.util.Date today = new java.util.Date();
        TextView weekday = new TextView(activity);
        weekday.setText(new java.text.SimpleDateFormat("EEEE", language).format(today));
        weekday.setTextSize(TvUiTokens.SETTINGS_EYEBROW_SP + 1.5f);
        weekday.setTextColor(TvUiTokens.TEXT_PRIMARY);
        weekday.setTypeface(outfit, Typeface.BOLD);
        weekday.setIncludeFontPadding(false);
        date.addView(weekday);
        TextView day = new TextView(activity);
        day.setText(new java.text.SimpleDateFormat("d MMMM yyyy", language).format(today));
        day.setTextSize(TvUiTokens.SETTINGS_EYEBROW_SP);
        day.setTextColor(TvUiTokens.TEXT_SECONDARY);
        day.setTypeface(outfit, Typeface.NORMAL);
        day.setIncludeFontPadding(false);
        day.setPadding(0, (int) (4 * density), 0, 0);
        date.addView(day);
        when.addView(date);
        LinearLayout.LayoutParams clockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clockLp.setMarginStart((int) (16 * density));
        clockLp.setMarginEnd((int) (6 * density));
        header.addView(when, clockLp);

        // The footer says what the remote does from here.
        LinearLayout footer = new LinearLayout(activity);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout hints = new LinearLayout(activity);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(hints, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView version = new TextView(activity);
        version.setText(activity.getString(R.string.version_value, activity.getAppVersionName()));
        version.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
        version.setTextColor(TvUiTokens.TEXT_SECONDARY);
        version.setTypeface(outfit, Typeface.NORMAL);
        version.setPadding(0, 0, (int) (4 * density), 0);
        footer.addView(version);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER);
        // A page that scrolls must end at the header, not slide over the search box.
        body.setClipChildren(true);
        body.setClipToPadding(false);
        body.addView(leftCol, leftLp);
        body.addView(rightCol, rightLp);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.SETTINGS_HEADER_HEIGHT_DP * density)));
        // A fine line under the header that fades out at both ends.
        View rule = new View(activity);
        rule.setTag("settings.rule");
        rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        rule.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00FFFFFF, 0x33FFFFFF, 0x33FFFFFF, 0x00FFFFFF}));
        LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, (int) density));
        ruleLp.topMargin = (int) (7 * density);
        ruleLp.bottomMargin = (int) (8 * density);
        root.addView(rule, ruleLp);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.bottomMargin = (int) (10 * density);
        root.addView(body, bodyLp);
        root.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.SETTINGS_FOOTER_HEIGHT_DP * density)));

        WeakReference<View> originFocus = new WeakReference<>(activity.getCurrentFocus());
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        builder.setView(root);
        AlertDialog dialog = builder.create();
        dialogHolder[0] = dialog;
        // Three places, with clear edges: search, the categories, and the page. Up and Down stay where
        // they are; OK or Right enters the page; Left or Back goes up one level, and only from the
        // categories does Back close the popup.
        boolean[] backIsOurs = new boolean[1];
        boolean[] movedByRemote = new boolean[1];
        Runnable upOneLevel = () -> {
            if (profilePage[0] != PROFILE_MAIN) openProfilePage.accept(PROFILE_MAIN);
            else if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
        };
        dialog.setOnKeyListener((d, keyCode, event) -> {
            View focused = root.findFocus();
            boolean inPage = focused != null && isDescendantOf(rightContent, focused);
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                // The level changes on release; the press is ours too, or the popup would close with it.
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) backIsOurs[0] = inPage;
                    return backIsOurs[0];
                }
                if (!backIsOurs[0]) return false;
                backIsOurs[0] = false;
                if (!event.isCanceled()) {
                    SoundEffects.playBack();  // out of the page, the panel stays
                    upOneLevel.run();
                }
                return true;
            }
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int direction = focusDirection(keyCode);
            movedByRemote[0] = direction != 0;
            if (direction == 0) return false;
            ViewGroup area = inPage ? rightContent
                    : focused != null && isDescendantOf(leftCol, focused) ? leftCol : null;
            if (area == null) return false;
            View next = focused.focusSearch(direction);
            if (next != null && next != focused && isDescendantOf(area, next)) return false;
            if (inPage && direction != View.FOCUS_LEFT) {
                // The nearest control may be outside the page; the next one inside it still comes first.
                View inside = FocusFinder.getInstance().findNextFocus(rightContent, focused, direction);
                if (inside != null && inside != focused && inside.requestFocus(direction)) return true;
            }
            if (!inPage) {
                // The first category's way to search and every category's way into its page.
                return direction == View.FOCUS_DOWN || direction == View.FOCUS_LEFT;
            }
            if (direction == View.FOCUS_LEFT) upOneLevel.run();
            else if (direction == View.FOCUS_UP) rightScroll.smoothScrollTo(0, 0);
            else if (direction == View.FOCUS_DOWN) rightScroll.smoothScrollTo(0, rightContent.getHeight());
            return true;
        });
        sSettingsHost = new WeakReference<>(activity);
        sSettingsDialog = new WeakReference<>(dialog);
        sSettingsNetworkStatus = new WeakReference<>(wifiStatus);
        sSettingsPage = new WeakReference<>(rightCol);
        sSettingsRightContent = new WeakReference<>(rightContent);
        sSettingsRightScroll = new WeakReference<>(rightScroll);
        sSettingsPaneRefresh = new WeakReference<>(renderRightPane[0]);
        sSettingsActiveTab = new WeakReference<>(activeTab);
        sSettingsActiveSidebarView = new WeakReference<>(activeSidebarView);
        final ViewTreeObserver.OnGlobalFocusChangeListener[] focusListener =
                new ViewTreeObserver.OnGlobalFocusChangeListener[1];
        // Home is not darkened: the popup's own glass carries it, with the wallpaper bright around it.
        dialog.setOnDismissListener(d -> {
            if (focusListener[0] != null && root.getViewTreeObserver().isAlive()) {
                root.getViewTreeObserver().removeOnGlobalFocusChangeListener(focusListener[0]);
            }
            // Told late: by now a newer popup may have taken its place.
            if (sSettingsDialog != null && sSettingsDialog.get() == dialog) clearHostReferences(activity);
            View origin = originFocus.get();
            if (origin != null && origin.isFocusable() && origin.isShown()) {
                origin.post(origin::requestFocus);
            }
        });
        // A choice dialog, or a trip to another screen, may have changed what the rows say.
        root.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (hasFocus) refreshValues(rightContent);
        });
        applyPopupTextShadow(root, density);
        // The theme's 70% dimming is switched off before the first frame: it flashed the screen black
        // for a moment before the lighter veil above took over.
        android.view.Window settingsWindow = dialog.getWindow();
        if (settingsWindow != null) {
            settingsWindow.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            settingsWindow.setDimAmount(0f);
        }
        dialog.show();
        SoundEffects.attach(dialog, true);

        // Every move of the cursor is heard here too, as it is on the home screen.
        focusListener[0] = (oldFocus, newFocus) -> {
            if (movedByRemote[0] && oldFocus != null && newFocus != null) SoundEffects.playNav();
            movedByRemote[0] = false;
            if (newFocus != null) {
                showHints(activity, density, outfit, hints, isDescendantOf(rightContent, newFocus) ? 2
                        : isDescendantOf(leftCol, newFocus) ? 1 : 0);
            }
            if (isDescendantOf(leftCol, newFocus)) {
                navigationPrefs.edit().putInt(PREF_SETTINGS_LEFT_SCROLL, leftScroll.getScrollY()).apply();
            }
        };
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(focusListener[0]);

        TvDialogStyle.applyCustom(dialog, activity, TvUiTokens.SETTINGS_POPUP_WIDTH_DP,
                TvUiTokens.SETTINGS_POPUP_HEIGHT_DP, 0f);

        leftScroll.post(() -> leftScroll.scrollTo(0,
                Math.max(0, navigationPrefs.getInt(PREF_SETTINGS_LEFT_SCROLL, 0))));
        root.post(() -> {
            if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
        });
    }

    /** A rounded capsule of the header, like the home screen's: an icon, then whatever is added to it. */
    /** "Dempo" in bold, the rest lighter: the name as a wordmark. */
    static CharSequence wordmark(String name) {
        android.text.SpannableString mark = new android.text.SpannableString(name);
        int space = name.indexOf(' ');
        int end = space < 0 ? name.length() : space;
        mark.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, end, 0);
        if (space >= 0) {
            mark.setSpan(new android.text.style.ForegroundColorSpan(0xC8FFFFFF), space, name.length(), 0);
        }
        return mark;
    }


    private static LinearLayout headerCapsule(Context ctx, float density, String tag, String description, int icon) {
        LinearLayout capsule = new LinearLayout(ctx);
        capsule.setTag(tag);
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        capsule.setPadding((int) (14 * density), 0, (int) (16 * density), 0);
        capsule.setContentDescription(description);
        capsule.setFocusable(true);
        capsule.setClickable(true);
        capsule.setDefaultFocusHighlightEnabled(false);
        capsule.setBackground(capsule(ctx, density, TvUiTokens.SETTINGS_HEADER_HEIGHT_DP / 2f));
        ImageView glyph = glyph(ctx, icon);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (18 * density), (int) (18 * density));
        lp.setMarginEnd((int) (10 * density));
        capsule.addView(glyph, lp);
        return capsule;
    }

    private static TextView capsuleText(Context ctx, Typeface font, int color) {
        TextView text = new TextView(ctx);
        text.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        text.setSingleLine(true);
        text.setTextColor(color);
        text.setTypeface(font, Typeface.NORMAL);
        return text;
    }

    /** The network's own name when Android shares it, with the icon of how the TV is connected. */
    private static void showNetwork(MainActivity activity, View capsule, TextView label) {
        String network = activity.getGlobalSettingsNetworkSummary();
        boolean cable = activity.getString(R.string.ethernet).equals(network);
        boolean offline = activity.getString(R.string.offline).equals(network);
        label.setText(activity.getString(R.string.connected).equals(network)
                ? activity.getString(R.string.wifi_connected_label) : network);
        ImageView icon = (ImageView) ((ViewGroup) capsule).getChildAt(0);
        icon.setImageResource(cable ? R.drawable.ic_ethernet : R.drawable.ic_wifi);
        icon.setAlpha(offline ? 0.45f : 1f);
        capsule.setContentDescription(activity.getString(R.string.wifi) + ", " + label.getText());
    }

    /** {@code place}: 0 the header, 1 the categories, 2 a page. */
    private static void showHints(Context ctx, float density, Typeface font, LinearLayout hints, int place) {
        if (Integer.valueOf(place).equals(hints.getTag())) return;
        hints.setTag(place);
        hints.removeAllViews();
        int[][] texts = place == 2 ? new int[][]{{R.string.key_up_down, R.string.hint_choose},
                {R.string.key_ok, R.string.hint_open}, {R.string.key_left_back, R.string.hint_back}}
                : place == 1 ? new int[][]{{R.string.key_up_down, R.string.hint_category},
                {R.string.key_ok_right, R.string.hint_enter}, {R.string.key_back, R.string.hint_close}}
                : new int[][]{{R.string.key_ok, R.string.hint_open}, {R.string.key_down, R.string.hint_to_categories},
                {R.string.key_back, R.string.hint_close}};
        for (int[] pair : texts) {
            TextView key = capsuleText(ctx, font, TvUiTokens.TEXT_PRIMARY);
            key.setText(pair[0]);
            key.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
            key.setIncludeFontPadding(false);
            key.setPadding((int) (7 * density), (int) (3 * density), (int) (7 * density), (int) (3 * density));
            GradientDrawable cap = new GradientDrawable();
            cap.setCornerRadius(6 * density);
            cap.setColor(TvUiTokens.SETTINGS_SELECTED);
            key.setBackground(cap);
            LinearLayout.LayoutParams keyLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            keyLp.setMarginStart((int) ((hints.getChildCount() == 0 ? 4 : 18) * density));
            hints.addView(key, keyLp);
            TextView meaning = capsuleText(ctx, font, TvUiTokens.TEXT_SECONDARY);
            meaning.setText(pair[1]);
            meaning.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
            meaning.setPadding((int) (7 * density), 0, 0, 0);
            hints.addView(meaning);
        }
    }

    /** A popup opened from a page stands in the middle of that page, so the categories stay in view. */
    static void centreOnPage(Dialog popup) {
        AlertDialog settings = sSettingsDialog == null ? null : sSettingsDialog.get();
        View page = sSettingsPage == null ? null : sSettingsPage.get();
        Window window = popup.getWindow();
        if (settings == null || !settings.isShowing() || page == null || page.getWidth() == 0 || window == null) return;
        int[] at = new int[2];
        page.getLocationInWindow(at);
        View popupRoot = page.getRootView();
        WindowManager.LayoutParams place = window.getAttributes();
        place.gravity = Gravity.CENTER;
        place.x = at[0] + page.getWidth() / 2 - popupRoot.getWidth() / 2;
        place.width = Math.min(place.width, page.getWidth());
        window.setAttributes(place);
    }

    private static int focusDirection(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: return View.FOCUS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return View.FOCUS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return View.FOCUS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return View.FOCUS_RIGHT;
            default: return 0;
        }
    }

    /** A strip of subtabs under a page's title, styled as the StandBy tab's. {@code choose} draws the page again. */
    private static TextView[] addSubtabs(MainActivity activity, float density, Typeface font, LinearLayout page,
                                         String[] labels, int selected, IntConsumer choose) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, (int) (4 * density), 0, (int) (10 * density));
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        TextView[] tabs = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int target = i;
            TextView tab = new TextView(activity);
            tabs[i] = tab;
            tab.setText(labels[i]);
            tab.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            tab.setTypeface(font, Typeface.BOLD);
            tab.setGravity(Gravity.CENTER);
            tab.setSingleLine(true);
            tab.setFocusable(true);
            tab.setClickable(true);
            tab.setPadding((int) (8 * density), 0, (int) (8 * density), 0);
            tab.setContentDescription(labels[i]);
            tab.setId(View.generateViewId());
            tab.setSelected(selected == i);
            tab.setTag("settings.subtab");
            tab.setDefaultFocusHighlightEnabled(false);
            tab.setBackground(capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
            tab.setTextColor(selected == i ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density), 1f);
            if (i > 0) lp.setMarginStart((int) (6 * density));
            bar.addView(tab, lp);
            tab.setOnFocusChangeListener((v, hasFocus) -> tab.setTextColor(hasFocus || selected == target
                    ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY));
            tab.setOnClickListener(v -> {
                SoundEffects.playSelect();
                choose.accept(target);
                page.post(() -> {
                    ArrayList<View> strip = new ArrayList<>();
                    collectFocusable(page, strip);
                    int seen = 0;
                    for (View control : strip) {
                        if (!"settings.subtab".equals(control.getTag())) continue;
                        if (seen++ == target) {
                            control.requestFocus();
                            return;
                        }
                    }
                });
            });
        }
        page.addView(bar);
        return tabs;
    }

    /** Down from the shown subtab leads to the page's first control, and Up from that one back to it. */
    private static void chainBelowSubtabs(LinearLayout page, View strip, TextView shown) {
        if (strip == null || shown == null) return;
        ArrayList<View> controls = new ArrayList<>();
        collectFocusableAfter(page, strip, controls);
        if (controls.isEmpty()) return;
        shown.setNextFocusDownId(controls.get(0).getId());
        for (int i = 0; i < controls.size(); i++) {
            View control = controls.get(i);
            control.setNextFocusUpId(i > 0 ? controls.get(i - 1).getId() : shown.getId());
            if (i + 1 < controls.size()) control.setNextFocusDownId(controls.get(i + 1).getId());
        }
    }

    /** Into the page, on its first control; on a page with subtabs, on the one that is showing. */
    private static void enterPage(ViewGroup page) {
        ArrayList<View> controls = new ArrayList<>();
        collectFocusable(page, controls);
        for (View control : controls) {
            if (control.isSelected() && "settings.subtab".equals(control.getTag()) && control.requestFocus()) return;
        }
        if (!controls.isEmpty()) controls.get(0).requestFocus();
    }

    private static void clearHostReferences(MainActivity activity) {
        if (sSettingsHost == null || sSettingsHost.get() != activity) return;
        sSettingsHost = null;
        sSettingsDialog = null;
        sSettingsNetworkStatus = null;
        sSettingsPage = null;
        sSettingsRightContent = null;
        sSettingsRightScroll = null;
        sSettingsPaneRefresh = null;
        sSettingsActiveTab = null;
        sSettingsActiveSidebarView = null;
    }

    /** Called from the existing host network-state path; no second connectivity callback is added. */
    static void refreshNetworkStatus(MainActivity activity) {
        if (activity == null || sSettingsHost == null || sSettingsHost.get() != activity) return;
        TextView status = sSettingsNetworkStatus == null ? null : sSettingsNetworkStatus.get();
        if (status == null) return;
        showNetwork(activity, (View) status.getParent(), status);
    }

    /** Refresh external Android device state on return without discarding the focused Settings control. */
    static void onHostResumed(MainActivity activity) {
        if (activity == null || sSettingsHost == null || sSettingsHost.get() != activity) return;
        AlertDialog dialog = sSettingsDialog == null ? null : sSettingsDialog.get();
        if (dialog == null || !dialog.isShowing()) return;
        refreshNetworkStatus(activity);

        int[] activeTab = sSettingsActiveTab == null ? null : sSettingsActiveTab.get();
        if (activeTab == null || NavigationState.normalizeSettingsTab(activeTab[0]) != TAB_DEVICE_SETTINGS) return;
        LinearLayout content = sSettingsRightContent == null ? null : sSettingsRightContent.get();
        ScrollView scroll = sSettingsRightScroll == null ? null : sSettingsRightScroll.get();
        Runnable refresh = sSettingsPaneRefresh == null ? null : sSettingsPaneRefresh.get();
        View[] sidebar = sSettingsActiveSidebarView == null ? null : sSettingsActiveSidebarView.get();
        if (content == null || scroll == null || refresh == null) return;

        View focused = content.findFocus();
        boolean restoreRight = focused != null;
        String focusedDescription = focused != null && focused.getContentDescription() != null
                ? focused.getContentDescription().toString() : null;
        int previousScroll = scroll.getScrollY();
        refresh.run();
        scroll.post(() -> {
            scroll.scrollTo(0, previousScroll);
            if (restoreRight && focusedDescription != null) {
                View target = findControlByDescription(content, focusedDescription);
                if (target != null && target.isFocusable() && target.requestFocus()) return;
            }
            if (sidebar != null && sidebar.length > 0 && sidebar[0] != null) {
                sidebar[0].requestFocus();
            }
        });
    }

    /** Builds the open page again, for a change made outside the popup. */
    static void refreshPane() {
        Runnable refresh = sSettingsPaneRefresh == null ? null : sSettingsPaneRefresh.get();
        if (refresh != null) refresh.run();
    }

    static void onHostDestroyed(MainActivity activity) {
        clearHostReferences(activity);
    }

    /** The active profile at a glance. It shows; the rows beside it change. */
    private static LinearLayout profileHero(Context ctx, float density, Typeface font,
                                            ProfileManager.UserProfile profile, boolean childMode) {
        LinearLayout hero = new LinearLayout(ctx);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding((int) (12 * density), (int) (12 * density), (int) (12 * density), (int) (12 * density));
        hero.setBackground(UniversalGlassMaterial.controlIdle(ctx, density, TvUiTokens.NAV_ROW_RADIUS_DP,
                TvUiTokens.SURFACE_IDLE, TvUiTokens.DISABLED_BORDER));

        int avatar = Math.round(96 * density);
        ImageView picture = new ImageView(ctx);
        picture.setImageDrawable(ProfileManager.getAvatarDrawable(ctx, profile, avatar, childMode));
        hero.addView(picture, new LinearLayout.LayoutParams(avatar, avatar));

        TextView name = new TextView(ctx);
        name.setText(profile.name);
        name.setTextSize(TvUiTokens.SETTINGS_BRAND_SP);
        name.setTextColor(TvUiTokens.TEXT_PRIMARY);
        name.setTypeface(font, Typeface.BOLD);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, (int) (12 * density), 0, (int) (4 * density));
        hero.addView(name);

        TextView state = new TextView(ctx);
        state.setText("●  " + ctx.getString(childMode ? R.string.child_mode_switch_title : R.string.active_label));
        state.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        state.setTextColor(childMode ? TvUiTokens.WARNING : TvUiTokens.SUCCESS);
        state.setTypeface(font, Typeface.BOLD);
        state.setGravity(Gravity.CENTER);
        hero.addView(state);
        return hero;
    }

    /** The picture in use and a few others: what the avatar row leads to. */
    private static LinearLayout avatarSamples(Context ctx, float density, ProfileManager.UserProfile profile,
                                              boolean childMode) {
        LinearLayout samples = new LinearLayout(ctx);
        int size = Math.round(28 * density);
        int shown = 0;
        for (int i = -1; i < ProfileManager.AVATAR_NAMES.length && shown < 4; i++) {
            if (i >= 0 && ProfileManager.isBuiltInAvatarSelected(profile, i)) continue;
            ImageView sample = new ImageView(ctx);
            if (i < 0) sample.setImageDrawable(ProfileManager.getAvatarDrawable(ctx, profile, size, childMode));
            else sample.setImageResource(ProfileManager.getAvatarResId(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            if (shown++ > 0) lp.setMarginStart((int) (8 * density));
            samples.addView(sample, lp);
        }
        return samples;
    }

    /** Daftar profil's heading and its two subtabs, Profil TV and Anggota keluarga. */
    private static TextView[] profileListHeader(MainActivity activity, float density, Typeface font, LinearLayout page,
                                                Runnable back, int[] subtab, Runnable[] render) {
        page.addView(pageHeader(activity, density, font, R.drawable.ic_people,
                activity.getString(R.string.profile_list_title),
                activity.getString(R.string.profile_list_summary), back));
        return addSubtabs(activity, density, font, page, new String[]{
                activity.getString(R.string.profile_subtab_tv), activity.getString(R.string.family_title)},
                subtab[0], target -> {
                    subtab[0] = target;
                    if (render[0] != null) render[0].run();
                });
    }

    /** "2 profil · 3 keluarga": the front row says what is behind both subtabs. */
    static String profileListValue(MainActivity activity, int profiles) {
        String value = activity.getResources().getQuantityString(R.plurals.profile_count_value, profiles, profiles);
        int family = Family.all(activity).size();
        return family == 0 ? value : value + " · "
                + activity.getResources().getQuantityString(R.plurals.family_count_short, family, family);
    }

    /** A front-page row: what it is, how it stands, and an arrow because it opens something. */
    private static LinearLayout frontRow(Context ctx, float density, Typeface font, String id,
                                         String title, View value, Runnable action) {
        LinearLayout row = buildRow(ctx, density, font, id, title, null, withArrow(ctx, density, value));
        row.setMinimumHeight((int) (TvUiTokens.SETTINGS_FRONT_ROW_HEIGHT_DP * density));
        ((LinearLayout.LayoutParams) row.getLayoutParams()).bottomMargin =
                (int) (TvUiTokens.SETTINGS_FRONT_ROW_GAP_DP * density);
        row.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        return row;
    }

    /** With a photo of its own, a profile uses none of the built-in pictures. */
    private static boolean hasAvatarPhoto(ProfileManager.UserProfile profile) {
        for (int i = 0; i < ProfileManager.AVATAR_NAMES.length; i++) {
            if (ProfileManager.isBuiltInAvatarSelected(profile, i)) return false;
        }
        return true;
    }

    private static String serviceState(Context ctx, boolean enabled) {
        return ctx.getString(enabled ? R.string.device_service_enabled : R.string.device_service_disabled);
    }

    static final class SearchEntry {
        final String id;
        final int tabId;
        /** The StandBy subtab or Profile page that holds the control; 0 elsewhere. */
        final int page;
        final String title;
        final String summary;

        SearchEntry(String id, int tabId, int page, String title, String summary) {
            this.id = id;
            this.tabId = tabId;
            this.page = page;
            this.title = title;
            this.summary = summary == null ? "" : summary;
        }
    }

    private static void addSearchEntry(List<SearchEntry> entries, String id, int tabId,
                                       String title, String summary) {
        addSearchEntry(entries, id, tabId, 0, title, summary);
    }

    private static void addSearchEntry(List<SearchEntry> entries, String id, int tabId, int page,
                                       String title, String summary) {
        entries.add(new SearchEntry(id, tabId, page, title, summary));
    }

    /** Every control the search can open: same id, title and summary as the row itself. */
    static List<SearchEntry> buildSearchEntries(MainActivity activity) {
        ArrayList<SearchEntry> entries = new ArrayList<>();
        addSearchEntry(entries, "profile.avatar.upload", TAB_PROFILE, PROFILE_AVATAR,
                activity.getString(R.string.avatar_upload_qr_action), activity.getString(R.string.avatar_upload_qr_summary));
        if (hasAvatarPhoto(ProfileManager.getActiveProfile(activity))) {
            addSearchEntry(entries, "profile.avatar.default", TAB_PROFILE, PROFILE_AVATAR,
                    activity.getString(R.string.avatar_use_default_action), activity.getString(R.string.avatar_use_default_summary));
        }
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_AVATAR], TAB_PROFILE,
                activity.getString(R.string.profile_avatars_title), activity.getString(R.string.avatar_upload_qr_summary));
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_LIST], TAB_PROFILE,
                activity.getString(R.string.profile_list_title), activity.getString(R.string.profile_list_summary));
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_PARENTAL], TAB_PROFILE,
                activity.getString(R.string.parent_controls_section), activity.getString(R.string.child_mode_switch_description));
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_TIMER], TAB_PROFILE,
                activity.getString(R.string.watch_timer_title), activity.getString(R.string.watch_timer_page_summary));
        addSearchEntry(entries, "profile.family", TAB_PROFILE, PROFILE_FAMILY,
                activity.getString(R.string.family_title), activity.getString(R.string.family_page_summary));
        addSearchEntry(entries, "family.add", TAB_PROFILE, PROFILE_FAMILY,
                activity.getString(R.string.family_add_title), activity.getString(R.string.family_add_summary));
        addSearchEntry(entries, "timer.start", TAB_PROFILE, PROFILE_TIMER,
                activity.getString(R.string.watch_timer_start_title), activity.getString(R.string.watch_timer_start_summary));
        addSearchEntry(entries, "timer.daily", TAB_PROFILE, PROFILE_TIMER,
                activity.getString(R.string.watch_timer_daily_title), activity.getString(R.string.watch_timer_daily_summary));
        addSearchEntry(entries, "timer.bedtime", TAB_PROFILE, PROFILE_TIMER,
                activity.getString(R.string.watch_timer_bedtime_title), activity.getString(R.string.watch_timer_bedtime_summary));
        addSearchEntry(entries, "profile.rename", TAB_PROFILE,
                activity.getString(R.string.profile_rename_title), activity.getString(R.string.profile_rename_summary));
        ProfileManager.UserProfile activeProfile = ProfileManager.getActiveProfile(activity);
        for (int i = 0; i < ProfileManager.AVATAR_NAMES.length; i++) {
            addSearchEntry(entries, "profile.avatar.builtin." + i, TAB_PROFILE, PROFILE_AVATAR,
                    ProfileManager.AVATAR_NAMES[i],
                    activity.getString(R.string.active_profile_avatar_header, activeProfile.name));
        }
        for (ProfileManager.UserProfile profile : ProfileManager.getAllProfiles(activity)) {
            addSearchEntry(entries, "profile.profile." + profile.id, TAB_PROFILE, PROFILE_LIST,
                    profile.name, activity.getString(R.string.profile_user_title, profile.name));
        }
        addSearchEntry(entries, "profile.add", TAB_PROFILE, PROFILE_LIST,
                activity.getString(R.string.add_profile_card_title), activity.getString(R.string.add_profile_card_summary));
        addSearchEntry(entries, "profile.child-mode", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.child_mode_switch_title), activity.getString(R.string.child_mode_switch_description));
        addSearchEntry(entries, "profile.lock-apps", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.lock_apps_row_title), activity.getString(R.string.lock_apps_row_summary));
        addSearchEntry(entries, "profile.hide-apps", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.hide_apps_row_title), activity.getString(R.string.hide_apps_row_summary));
        addSearchEntry(entries, "profile.pin", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.change_pin_title), activity.getString(R.string.change_pin_summary));

        addSearchEntry(entries, "home.dock-orientation", TAB_HOME_SCREEN,
                activity.getString(R.string.dock_orientation_title), activity.getString(R.string.dock_orientation_summary));
        addSearchEntry(entries, "home.dock-capacity", TAB_HOME_SCREEN,
                activity.getString(R.string.dock_capacity_title), activity.getString(R.string.dock_capacity_summary));
        addSearchEntry(entries, "home.location-pill", TAB_HOME_SCREEN,
                activity.getString(R.string.location_pill_title), activity.getString(R.string.location_pill_summary));
        addSearchEntry(entries, "home.weather", TAB_HOME_SCREEN,
                activity.getString(R.string.weather_widget_title), activity.getString(R.string.weather_widget_summary));
        addSearchEntry(entries, "home.interface-sound", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.interface_sound_title), activity.getString(R.string.interface_sound_summary));
        addSearchEntry(entries, "home.apps-order", TAB_HOME_SCREEN, HOME_SUBTAB_APPS,
                activity.getString(R.string.home_apps_order_title), activity.getString(R.string.home_apps_order_summary));
        addSearchEntry(entries, "home.apps-hide", TAB_HOME_SCREEN, HOME_SUBTAB_APPS,
                activity.getString(R.string.home_apps_hide_title), activity.getString(R.string.home_apps_hide_summary));
        addSearchEntry(entries, "home.apps-remove", TAB_HOME_SCREEN, HOME_SUBTAB_APPS,
                activity.getString(R.string.home_apps_remove_title), activity.getString(R.string.home_apps_remove_summary));

        addSearchEntry(entries, "appearance.wallpaper-collection", TAB_APPEARANCE,
                activity.getString(R.string.wallpaper_collection_title), activity.getString(R.string.wallpaper_collection_summary));
        addSearchEntry(entries, "appearance.wallpaper-interval", TAB_APPEARANCE,
                activity.getString(R.string.wallpaper_interval_title), activity.getString(R.string.wallpaper_interval_summary));
        addSearchEntry(entries, "appearance.custom-wallpaper", TAB_APPEARANCE,
                activity.getString(R.string.wallpaper_manage_title_card), activity.getString(R.string.wallpaper_manage_summary_card));
        addSearchEntry(entries, "effects.glass", TAB_APPEARANCE,
                activity.getString(R.string.glass_effect_setting_title), activity.getString(R.string.glass_effect_setting_description));
        addSearchEntry(entries, "effects.icon-animation", TAB_APPEARANCE,
                activity.getString(R.string.icon_animation_setting_title), activity.getString(R.string.icon_animation_setting_description));
        addSearchEntry(entries, "effects.icon-glow", TAB_APPEARANCE,
                activity.getString(R.string.icon_glow_setting_title), activity.getString(R.string.icon_glow_setting_description));
        addSearchEntry(entries, "effects.weather", TAB_APPEARANCE,
                activity.getString(R.string.weather_animation_setting_title), activity.getString(R.string.weather_animation_setting_description));

        addSearchEntry(entries, "prayer.location", TAB_GENERAL,
                activity.getString(R.string.location_prayer_title), activity.getString(R.string.location_prayer_summary));
        addSearchEntry(entries, "general.backup", TAB_GENERAL,
                activity.getString(R.string.backup_row_title), activity.getString(R.string.backup_row_summary));
        addSearchEntry(entries, "prayer.source", TAB_GENERAL,
                activity.getString(R.string.prayer_source_title), activity.getString(R.string.prayer_source_summary));
        addSearchEntry(entries, "prayer.azan", TAB_HOME_SCREEN,
                activity.getString(R.string.azan_settings_row_title), activity.getString(R.string.azan_settings_row_summary));
        addSearchEntry(entries, "prayer.panel", TAB_HOME_SCREEN,
                activity.getString(R.string.prayer_panel_title), activity.getString(R.string.prayer_panel_summary));
        addSearchEntry(entries, "prayer.daily-ayah", TAB_HOME_SCREEN,
                activity.getString(R.string.daily_ayah_switch_title), activity.getString(R.string.daily_ayah_switch_summary));
        addSearchEntry(entries, "prayer.ramadan", TAB_HOME_SCREEN,
                activity.getString(R.string.ramadan_switch_title), activity.getString(R.string.ramadan_switch_summary));
        addSearchEntry(entries, "prayer.hijri-offset", TAB_GENERAL,
                activity.getString(R.string.hijri_offset_title), activity.getString(R.string.hijri_offset_summary));

        addSearchEntry(entries, "standby.enabled", TAB_STANDBY, STANDBY_GENERAL,
                activity.getString(R.string.standby_enable_title), activity.getString(R.string.standby_enable_summary));
        addSearchEntry(entries, "standby.preview", TAB_STANDBY, STANDBY_GENERAL,
                activity.getString(R.string.standby_preview_title), activity.getString(R.string.standby_preview_summary));
        addSearchEntry(entries, "standby.use-photos", TAB_STANDBY, STANDBY_PHOTOS,
                activity.getString(R.string.standby_use_photos_title), activity.getString(R.string.standby_use_photos_summary));
        addSearchEntry(entries, "standby.upload", TAB_STANDBY, STANDBY_PHOTOS,
                activity.getString(R.string.standby_upload_title), activity.getString(R.string.standby_upload_summary));
        if (activity.getStandbyPhotoCount() > 0) {
            addSearchEntry(entries, "standby.clear-photos", TAB_STANDBY, STANDBY_PHOTOS,
                    activity.getString(R.string.standby_clear_title), activity.getString(R.string.standby_clear_summary));
        }
        addSearchEntry(entries, "standby.position", TAB_STANDBY, STANDBY_LAYOUT,
                activity.getString(R.string.standby_position_title), activity.getString(R.string.standby_position_summary));
        addSearchEntry(entries, "standby.shape", TAB_STANDBY, STANDBY_LAYOUT,
                activity.getString(R.string.standby_shape_title), activity.getString(R.string.standby_shape_summary));
        addSearchEntry(entries, "standby.android-screensaver", TAB_STANDBY, STANDBY_ANDROID,
                activity.getString(R.string.screensaver_settings_title), activity.getString(R.string.screensaver_settings_summary));
        addSearchEntry(entries, "standby.screen-off", TAB_STANDBY, STANDBY_ANDROID,
                activity.getString(R.string.display_timeout_title), activity.getString(R.string.display_timeout_summary));

        addSearchEntry(entries, "device.default-launcher", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.default_launcher_status_title), activity.getString(R.string.default_launcher_status_summary));
        addSearchEntry(entries, "device.home-key", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.home_key_status_title), activity.getString(R.string.home_key_status_summary));
        addSearchEntry(entries, "device.input-key", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.input_key_status_title), activity.getString(R.string.input_key_status_summary));
        addSearchEntry(entries, "device.notification-access", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.notification_access_title), activity.getString(R.string.notification_access_summary));
        addSearchEntry(entries, "device.power", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.power_tv_title), activity.getString(R.string.power_tv_summary));
        addSearchEntry(entries, "device.restart", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.restart_tv_title), activity.getString(R.string.restart_tv_summary));
        addSearchEntry(entries, "device.clear-cache", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.clear_tv_cache_title), activity.getString(R.string.clear_tv_cache_summary));
        addSearchEntry(entries, "device.information", TAB_GENERAL,
                activity.getString(R.string.device_specs_title), activity.getString(R.string.device_information_keywords));

        addSearchEntry(entries, "general.setup", TAB_GENERAL,
                activity.getString(R.string.setup_settings_title), activity.getString(R.string.setup_settings_summary));
        addSearchEntry(entries, "general.language", TAB_GENERAL,
                activity.getString(R.string.app_language_title), activity.getString(R.string.app_language_summary));
        addSearchEntry(entries, "general.updates", TAB_GENERAL,
                activity.getString(R.string.check_updates_title), activity.getString(R.string.check_updates_summary));
        addSearchEntry(entries, "general.info-actions", TAB_GENERAL,
                activity.getString(R.string.info_actions_title_card), activity.getString(R.string.info_actions_summary_card));
        addSearchEntry(entries, "general.android-settings", TAB_GENERAL,
                activity.getString(R.string.android_settings_title), activity.getString(R.string.android_settings_summary));
        return entries;
    }

    private static String settingsCategoryLabel(MainActivity activity, int tabId) {
        switch (NavigationState.normalizeSettingsTab(tabId)) {
            case TAB_PROFILE: return activity.getString(R.string.settings_tab_profile);
            case TAB_HOME_SCREEN: return activity.getString(R.string.settings_tab_home);
            case TAB_APPEARANCE: return activity.getString(R.string.settings_tab_appearance);
            case TAB_PRAYER: return activity.getString(R.string.settings_tab_prayer);
            case TAB_STANDBY: return activity.getString(R.string.settings_tab_standby);
            case TAB_DEVICE_SETTINGS: return activity.getString(R.string.settings_tab_device);
            case TAB_GENERAL: return activity.getString(R.string.settings_tab_general);
            default: return activity.getString(R.string.settings_tab_profile);
        }
    }

    private static View findControlBySearchEntry(View root, SearchEntry entry) {
        if (root == null || entry == null) return null;
        Object stableId = root.getTag();
        if (entry.id.equals(stableId)) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findControlBySearchEntry(group.getChildAt(i), entry);
                if (found != null) return found;
            }
        }
        CharSequence description = root.getContentDescription();
        if (description != null && entry.title.contentEquals(description) && root.isFocusable()) {
            root.setTag(entry.id);
            return root;
        }
        return null;
    }

    private static View findControlByDescription(View root, String description) {
        if (root == null || description == null) return null;
        CharSequence current = root.getContentDescription();
        if (current != null && description.contentEquals(current)) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findControlByDescription(group.getChildAt(i), description);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** What Android itself reports about its screensaver. Some TVs refuse to say. */
    private static LinearLayout buildStandbyDiagnosticsCard(Context ctx, float density, Typeface font) {
        String components = readSetting(ctx, true, "screensaver_components");
        String chosen;
        if (components == null) chosen = ctx.getString(R.string.android_state_unreadable);
        else if (components.contains(ctx.getPackageName())) chosen = ctx.getString(R.string.app_name);
        else if (components.contains("com.google.android.backdrop")) chosen = "Google Backdrop";
        else if (components.trim().isEmpty()) chosen = ctx.getString(R.string.android_state_none);
        else chosen = components;
        return buildInfoList(ctx, density, font, "standby.android-status",
                ctx.getString(R.string.android_screensaver_status_title), new String[][] {
                {ctx.getString(R.string.android_screensaver_state), settingState(ctx, readSetting(ctx, true, "screensaver_enabled"))},
                {ctx.getString(R.string.android_screensaver_chosen), chosen},
                {ctx.getString(R.string.android_screensaver_on_sleep), settingState(ctx, readSetting(ctx, true, "screensaver_activate_on_sleep"))},
                {ctx.getString(R.string.android_screen_off_after), formatTimeout(ctx, readSetting(ctx, false, Settings.System.SCREEN_OFF_TIMEOUT))},
                {ctx.getString(R.string.android_sleep_after), formatTimeout(ctx, readSetting(ctx, true, "sleep_timeout"))},
        });
    }

    private static String readSetting(Context ctx, boolean secure, String key) {
        try {
            return secure
                    ? Settings.Secure.getString(ctx.getContentResolver(), key)
                    : Settings.System.getString(ctx.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String settingState(Context ctx, String value) {
        if (value == null) return ctx.getString(R.string.android_state_unreadable);
        if ("1".equals(value) || "true".equalsIgnoreCase(value)) return ctx.getString(R.string.device_service_enabled);
        if ("0".equals(value) || "false".equalsIgnoreCase(value)) return ctx.getString(R.string.device_service_disabled);
        return value;
    }

    private static String formatTimeout(Context ctx, String value) {
        if (value == null) return ctx.getString(R.string.android_state_unreadable);
        try {
            long millis = Long.parseLong(value);
            if (millis <= 0 || millis >= Integer.MAX_VALUE) return ctx.getString(R.string.android_state_never);
            return ctx.getString(R.string.minutes_label, (int) (millis / 60000L));
        } catch (NumberFormatException e) {
            return value;
        }
    }

    private static void showProfileOptions(MainActivity activity, ProfileManager.UserProfile profile, Runnable changed) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_person, profile.name,
                activity.getString(R.string.profile_options_summary));
        sheet.row("profile.option.switch", R.drawable.ic_people, activity.getString(R.string.switch_profile_action),
                null, null, () -> {
                    sheet.dialog.dismiss();
                    UserSwitchDialog.requestProfileSwitch(activity, profile, null, changed);
                });
        sheet.row("profile.option.delete", R.drawable.ic_trash, activity.getString(R.string.delete_user_action),
                activity.getString(R.string.profile_delete_summary), null, () -> {
                    sheet.dialog.dismiss();
                    UserSwitchDialog.requestDeleteProfile(activity, profile.id, profile.name, changed);
                });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void showEditNameDialog(MainActivity activity, EditNameCallback callback) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_pencil,
                activity.getString(R.string.profile_rename_title), null);
        EditText name = sheet.input(activity.getString(R.string.add_user_name_hint),
                ProfileManager.getProfileName(activity), 0);
        sheet.cancel(activity.getString(R.string.cancel_action));
        sheet.primary(activity.getString(R.string.save_action), () -> {
            String newName = name.getText().toString().trim();
            if (newName.isEmpty()) {
                name.setError(activity.getString(R.string.user_name_required));
                name.requestFocus();
                return;
            }
            sheet.dialog.dismiss();
            if (callback != null) callback.onSave(newName);
        });
        sheet.show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    private static void showChangePinDialog(MainActivity activity, float density, Typeface font) {
        ChildModeManager.promptPin(activity, activity.getString(R.string.verify_current_pin_title),
                activity.getString(R.string.verify_current_pin_message), new ChildModeManager.PinCallback() {
            @Override
            public void onSuccess() {
                showNewPinDialog(activity, R.string.new_pin_message, null, null);
            }
            @Override
            public void onCancelled() {}
        });
    }

    /** Asks for a new PIN twice. Exactly one of the two actions runs when the dialog has gone. */
    static void showNewPinDialog(MainActivity activity, int message, Runnable onSaved, Runnable onAbandoned) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_key, activity.getString(R.string.new_pin_title), null);
        sheet.note(activity.getString(message));
        int digits = android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        EditText newPin = sheet.input(activity.getString(R.string.new_pin_hint), null, digits);
        EditText confirmPin = sheet.input(activity.getString(R.string.confirm_pin_hint), null, digits);
        newPin.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        for (EditText field : new EditText[]{newPin, confirmPin}) {
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        }
        final boolean[] done = {false};
        sheet.cancel(activity.getString(R.string.cancel_action));
        View[] save = new View[1];
        save[0] = sheet.primary(activity.getString(R.string.save_action), () -> {
            String first = newPin.getText().toString();
            String second = confirmPin.getText().toString();
            if (!first.matches("[0-9]{4}")) {
                newPin.setError(activity.getString(R.string.pin_exactly_four_digits));
                newPin.requestFocus();
                return;
            }
            if (first.equals("0000")) {
                newPin.setError(activity.getString(R.string.pin_default_not_allowed));
                newPin.requestFocus();
                return;
            }
            if (!first.equals(second)) {
                confirmPin.setError(activity.getString(R.string.pin_mismatch));
                confirmPin.requestFocus();
                return;
            }
            save[0].setEnabled(false);
            ChildModeManager.setPinAsync(activity, first, saved -> {
                if (!sheet.dialog.isShowing()) return;
                save[0].setEnabled(true);
                if (saved) {
                    done[0] = true;
                    sheet.dialog.dismiss();
                    TvFeedback.show(activity, R.string.pin_updated, Toast.LENGTH_SHORT);
                } else {
                    TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                }
            });
        });
        sheet.dialog.setOnDismissListener(d -> {
            Runnable next = done[0] ? onSaved : onAbandoned;
            if (next != null && !activity.isFinishing() && !activity.isDestroyed()) next.run();
        });
        sheet.show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    /** Require parent PIN before changing either the locked-app or hidden-app policy. */
    private static void showAppLockPicker(MainActivity activity, float density, Typeface font, boolean isHideMode, Runnable onFinished) {
        ChildModeManager.promptPin(activity, activity.getString(R.string.verify_parent_pin_title),
                activity.getString(R.string.verify_parent_pin_message, activity.getString(isHideMode ? R.string.hidden_apps_label : R.string.locked_apps_label)),
                new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        showAppLockPickerAuthorized(activity, density, font, isHideMode, onFinished);
                    }
                    @Override public void onCancelled() { }
                });
    }

    static void showAppLockPickerAuthorized(MainActivity activity, float density, Typeface font, boolean isHideMode, Runnable onFinished) {
        PackageManager pm = activity.getPackageManager();
        // Merge both TV and generic launcher entry points. Some TV apps expose only one
        // category, so falling back only when Leanback is empty silently omits valid apps.
        List<ResolveInfo> apps = new ArrayList<>();
        Intent leanbackIntent = new Intent(Intent.ACTION_MAIN, null);
        leanbackIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> leanbackApps = pm.queryIntentActivities(leanbackIntent, 0);
        if (leanbackApps != null) apps.addAll(leanbackApps);

        Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> launcherApps = pm.queryIntentActivities(launcherIntent, 0);
        if (launcherApps != null) apps.addAll(launcherApps);

        String selfPkg = activity.getPackageName();
        class AppEntry {
            final String pkg;
            final String label;
            final android.graphics.drawable.Drawable icon;
            AppEntry(String pkg, String label, android.graphics.drawable.Drawable icon) {
                this.pkg = pkg;
                this.label = label;
                this.icon = icon;
            }
        }

        List<AppEntry> entryList = new ArrayList<>();
        Set<String> seenPackages = new HashSet<>();
        if (apps != null) {
            for (ResolveInfo ri : apps) {
                if (ri == null || ri.activityInfo == null) continue;
                String p = ri.activityInfo.packageName;
                // Policy is package-scoped: merge Leanback + Launcher entries and show each app once.
                if (!ChildModeManager.addAppPolicyPackage(seenPackages, p, selfPkg)) continue;
                CharSequence loadedLabel = ri.loadLabel(pm);
                String label = loadedLabel != null ? loadedLabel.toString() : p;
                android.graphics.drawable.Drawable icon = ri.loadIcon(pm);
                if (icon == null) icon = pm.getDefaultActivityIcon();
                entryList.add(new AppEntry(p, label, icon));
            }
        }
        Collections.sort(entryList, (a, b) -> a.label.compareToIgnoreCase(b.label));

        ProfileManager.UserProfile targetProfile = ProfileManager.getActiveProfile(activity);
        if (targetProfile == null) return;
        final String targetProfileId = targetProfile.id;
        final Set<String> targetSet = isHideMode
                ? ChildModeManager.getHiddenApps(activity, targetProfileId)
                : ChildModeManager.getLockedApps(activity, targetProfileId);
        final Set<String> selectedPackages = new HashSet<>(targetSet);
        // New apps are locked until a parent has been here: show them as they are, ready to be unticked.
        if (!isHideMode) for (AppEntry app : entryList) {
            if (ChildModeManager.isAwaitingApproval(activity, targetProfileId, app.pkg)) selectedPackages.add(app.pkg);
        }

        SettingsSheet sheet = new SettingsSheet(activity, isHideMode ? R.drawable.ic_eye_off : R.drawable.ic_lock,
                activity.getString(isHideMode ? R.string.hide_apps_row_title : R.string.lock_apps_row_title),
                activity.getString(R.string.app_policy_selected_count, selectedPackages.size()));
        sheet.note(activity.getString(entryList.isEmpty() ? R.string.app_picker_empty
                : isHideMode ? R.string.hide_apps_description : R.string.lock_apps_description));
        LinearLayout firstRow = null;
        for (AppEntry app : entryList) {
            LinearLayout row = sheet.toggle("app." + app.pkg, 0, app.label, null, selectedPackages.contains(app.pkg), chosen -> {
                if (chosen) selectedPackages.add(app.pkg);
                else selectedPackages.remove(app.pkg);
                sheet.setSummary(activity.getString(R.string.app_policy_selected_count, selectedPackages.size()));
            });
            ImageView picture = new ImageView(activity);
            picture.setImageDrawable(app.icon);
            LinearLayout.LayoutParams pictureLp = new LinearLayout.LayoutParams((int) (28 * density), (int) (28 * density));
            pictureLp.setMarginEnd((int) (14 * density));
            row.addView(picture, 0, pictureLp);
            if (firstRow == null) firstRow = row;
        }
        if (firstRow != null) sheet.focus(firstRow);

        sheet.cancel(activity.getString(R.string.cancel_action));
        sheet.primary(activity.getString(R.string.save_action), () -> {
            if (!ChildModeManager.replaceAppPolicyPackages(activity, targetProfileId, isHideMode, selectedPackages)) {
                TvFeedback.show(activity, R.string.app_policy_save_failed, Toast.LENGTH_LONG);
                return;
            }
            if (!isHideMode) ChildModeManager.markAppsReviewed(activity, targetProfileId, seenPackages);
            sheet.dialog.dismiss();
            activity.reloadTiles();
            if (onFinished != null) onFinished.run();
        });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static String currentLauncherLabel(Context context) {
        return HomeChoice.labelOf(context, HomeChoice.effectivePackage(context));
    }

    /** The installed launchers. Choosing one makes it the main launcher, by whichever way this TV allows. */
    static void showDefaultLauncherDialog(MainActivity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_header_home,
                activity.getString(R.string.default_launcher_status_title),
                activity.getString(R.string.default_launcher_status_summary));
        float density = activity.getResources().getDisplayMetrics().density;
        String current = HomeChoice.effectivePackage(activity);
        for (ResolveInfo home : DeviceSettingsStatus.getHomeActivities(activity)) {
            String packageName = home.activityInfo.packageName;
            boolean inUse = packageName.equals(current);
            LinearLayout row = sheet.choice("launcher.app." + packageName, 0,
                    DeviceSettingsStatus.getDisplayLabel(activity.getPackageManager(), home),
                    inUse ? activity.getString(R.string.launcher_in_use) : packageName, inUse,
                    () -> SystemSettingsAccess.authorize(activity, () -> chooseLauncher(activity, home)));
            ImageView picture = new ImageView(activity);
            picture.setImageDrawable(home.loadIcon(activity.getPackageManager()));
            LinearLayout.LayoutParams pictureLp = new LinearLayout.LayoutParams((int) (32 * density), (int) (32 * density));
            pictureLp.setMarginEnd((int) (14 * density));
            row.addView(picture, 0, pictureLp);
        }
        sheet.section(activity.getString(R.string.launcher_still_old_section));
        sheet.row("launcher.service", R.drawable.ic_remote, activity.getString(R.string.home_key_status_title),
                activity.getString(R.string.launcher_service_summary),
                () -> serviceState(activity, DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class)),
                () -> showHomeButtonDialog(activity));
        sheet.row("launcher.adb", R.drawable.ic_tv_display, activity.getString(R.string.set_home_adb_title),
                activity.getString(R.string.adb_command_guidance), null, () -> {
                    SettingsSheet command = new SettingsSheet(activity, R.drawable.ic_tv_display,
                            activity.getString(R.string.set_home_adb_title), activity.getString(R.string.adb_command_steps));
                    TextView words = command.note(
                            "adb shell cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity");
                    words.setTypeface(Typeface.MONOSPACE);
                    words.setTextColor(TvUiTokens.TEXT_PRIMARY);
                    command.show(SettingsSheet.LIST_WIDTH_DP);
                });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void chooseLauncher(MainActivity activity, ResolveInfo home) {
        String packageName = home.activityInfo.packageName;
        String label = DeviceSettingsStatus.getDisplayLabel(activity.getPackageManager(), home);
        // The Home button service follows this choice even on a TV that keeps its own launcher.
        HomeChoice.setLauncher(activity, packageName);
        if (packageName.equals(HomeChoice.systemPackage(activity))) {
            TvFeedback.show(activity, activity.getString(R.string.main_launcher_now, label), Toast.LENGTH_LONG);
            refreshPane();
            return;
        }
        if (packageName.equals(activity.getPackageName())) {
            // Android asks the person to confirm; an app can only ask this for itself.
            openHomeSettings(activity, true);
            return;
        }
        TvFeedback.show(activity, activity.getString(R.string.launcher_changing, label), Toast.LENGTH_LONG);
        CacheCleaner.setHome(activity, new android.content.ComponentName(packageName, home.activityInfo.name), result -> {
            if (!SettingsSheet.usable(activity)) return;
            if (result == CacheCleaner.HomeResult.DONE && packageName.equals(HomeChoice.systemPackage(activity))) {
                TvFeedback.show(activity, activity.getString(R.string.main_launcher_now, label), Toast.LENGTH_LONG);
                refreshPane();
            } else {
                TvFeedback.show(activity, activity.getString(R.string.launcher_pick_in_list, label), Toast.LENGTH_LONG);
                openHomeSettings(activity, false);
            }
        });
    }

    private static void openHomeSettings(MainActivity activity, boolean ask) {
        activity.startActivity(HomeSettingsActivity.intent(activity, ask).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** What the Home button does, and the service that makes it so. */
    static void showHomeButtonDialog(MainActivity activity) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_remote,
                activity.getString(R.string.home_key_status_title), activity.getString(R.string.home_button_summary));
        boolean enabled = DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class);
        sheet.row("homekey.service", R.drawable.ic_settings,
                activity.getString(enabled ? R.string.home_service_on_title : R.string.home_service_off_title),
                activity.getString(enabled ? R.string.home_service_on_summary : R.string.home_service_off_summary), null,
                () -> showHomeService(activity, sheet));
        sheet.section(activity.getString(R.string.home_button_actions_section));
        sheet.row("homekey.single", R.drawable.ic_header_home, activity.getString(R.string.home_single_title), null,
                () -> HomeChoice.labelOf(activity, HomeChoice.launcher(activity)), () -> showDefaultLauncherDialog(activity));
        sheet.row("homekey.double", R.drawable.ic_layers, activity.getString(R.string.home_double_title), null,
                () -> homeActionLabel(activity, HomeChoice.doublePress(activity)),
                () -> showHomeActionDialog(activity, R.string.home_double_title, HomeChoice.doublePress(activity),
                        action -> HomeChoice.setDoublePress(activity, action)));
        sheet.row("homekey.hold", R.drawable.ic_standby_clock, activity.getString(R.string.home_hold_title), null,
                () -> homeActionLabel(activity, HomeChoice.hold(activity)),
                () -> showHomeActionDialog(activity, R.string.home_hold_title, HomeChoice.hold(activity),
                        action -> HomeChoice.setHold(activity, action)));
        sheet.toggle("homekey.replace", R.drawable.ic_restart, activity.getString(R.string.home_replace_title),
                activity.getString(R.string.home_replace_summary), HomeChoice.replacesStock(activity),
                on -> HomeChoice.setReplacesStock(activity, on));
        sheet.dialog.setOnShowListener(d -> sheet.dialog.getWindow().getDecorView().getViewTreeObserver()
                .addOnWindowFocusChangeListener(hasFocus -> {
                    // Back from Android's page: say at once whether the service is on now.
                    if (!hasFocus || !sheet.dialog.isShowing() || enabled
                            == DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class)) return;
                    sheet.dialog.dismiss();
                    showHomeButtonDialog(activity);
                }));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** Turns the Home button service on, then shows the Home button page again with its new state. */
    static void showHomeService(MainActivity activity, SettingsSheet from) {
        ServiceSwitch.show(activity, ServiceSwitch.Kind.ACCESSIBILITY, HomeKeyService.class, R.drawable.ic_remote,
                R.string.home_key_status_title, R.string.home_key_purpose, R.string.home_key_steps, () -> {
                    if (from != null && from.dialog.isShowing()) {
                        from.dialog.dismiss();
                        showHomeButtonDialog(activity);
                    }
                    refreshPane();
                });
    }

    private static void showHomeActionDialog(MainActivity activity, int title, String current,
                                             java.util.function.Consumer<String> chosen) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_remote, activity.getString(title),
                activity.getString(R.string.home_action_summary));
        for (String action : HomeChoice.ACTIONS) {
            sheet.choice("homekey.action." + action, 0, homeActionLabel(activity, action), null,
                    action.equals(current), () -> chosen.accept(action));
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static String homeActionLabel(Context context, String action) {
        switch (action) {
            case HomeChoice.LAUNCHER_SETTINGS: return context.getString(R.string.home_action_launcher_settings);
            case HomeChoice.RECENT_APPS: return context.getString(R.string.home_action_recent);
            case HomeChoice.ANDROID_SETTINGS: return context.getString(R.string.android_settings_title);
            case HomeChoice.SLEEP: return context.getString(R.string.power_sleep_title);
            default: return context.getString(R.string.home_action_nothing);
        }
    }

    private static void openDeviceSettingsOrFeedback(Context context, Intent... intents) {
        if (!openDeviceSettings(context, intents)) {
            TvFeedback.show(context, R.string.android_settings_unavailable, Toast.LENGTH_LONG);
        }
    }

    private static boolean openDeviceSettings(Context context, Intent... intents) {
        return SystemSettingsAccess.open(context, intents);
    }

    interface EditNameCallback {
        void onSave(String name);
    }
}
