package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.Window;
import android.view.WindowManager;

import java.util.List;

/**
 * Fast floating TV popup for switching user profiles and managing Child Mode.
 * Triggered from top bar Candy/User button.
 */
public final class UserSwitchDialog {

    public static void show(MainActivity activity) {
        show(activity, null);
    }

    public static void show(MainActivity activity, Runnable onDismiss) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        AlertDialog[] dialogHolder = new AlertDialog[1];

        // Built as Quick Settings is under Settings: its glass, its type sizes, its cursor.
        LinearLayout root = HomePopupStyle.panel(activity, "profile.popup");
        root.setMinimumWidth(px(density, 268));  // "Batas waktu menonton" and its value fit
        HomePopupStyle.title(activity, root, R.drawable.ic_person, activity.getString(R.string.switch_user_title));

        LinearLayout profRow = new LinearLayout(activity);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        List<View> controls = new java.util.ArrayList<>();
        List<ProfileManager.UserProfile> profiles = ProfileManager.getAllProfiles(activity);
        ProfileManager.UserProfile activeProfile = ProfileManager.getActiveProfile(activity);
        for (ProfileManager.UserProfile prof : profiles) {
            boolean isActive = prof.id.equals(activeProfile.id);
            boolean profileChildMode = ChildModeManager.isChildModeEnabled(activity, prof.id);
            ImageView aImg = new ImageView(activity);
            aImg.setImageDrawable(ProfileManager.getAvatarDrawable(activity, prof,
                    Math.round(30 * density), profileChildMode));
            LinearLayout itemCol = tile(activity, density, "profile.switch." + prof.id, aImg, prof.name, isActive);
            itemCol.setContentDescription(prof.name + (profileChildMode ? activity.getString(R.string.child_mode_suffix) : "")
                    + (isActive ? ", " + activity.getString(R.string.active_label) : ""));
            if (isActive) {
                // The profile in use says so under its name; the moving glass is only the cursor.
                TextView activeLabel = HomePopupStyle.text(activity, activity.getString(R.string.active_label),
                        9f, TvUiTokens.TEXT_SECONDARY, android.graphics.Typeface.BOLD);
                activeLabel.setTextColor(TvUiTokens.ACCENT_SECTION);
                activeLabel.setPadding(0, px(density, 1), 0, 0);
                LinearLayout.LayoutParams activeLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                activeLp.gravity = Gravity.CENTER_HORIZONTAL;
                itemCol.addView(activeLabel, activeLp);
            }
            itemCol.setSelected(isActive);
            itemCol.setOnClickListener(v -> {
                SoundEffects.playSelect();
                if (isActive) {
                    TvFeedback.show(activity, activity.getString(R.string.profile_already_active, prof.name), Toast.LENGTH_SHORT);
                    return;
                }
                requestProfileSwitch(activity, prof, dialogHolder[0], null);
            });
            profRow.addView(itemCol, tileLp(density, profRow));
            controls.add(itemCol);
        }

        ImageView plus = new ImageView(activity);
        plus.setImageResource(R.drawable.ic_plus);
        plus.setColorFilter(TvUiTokens.TEXT_PRIMARY);
        plus.setPadding(px(density, 6), px(density, 6), px(density, 6), px(density, 6));
        LinearLayout addCol = tile(activity, density, "profile.switch.add", plus,
                activity.getString(R.string.add_user_label), false);
        TextView addLabel = (TextView) addCol.getChildAt(1);  // "Tambah Profil" on two lines
        addLabel.setSingleLine(false);
        addLabel.setMaxLines(2);
        addLabel.setEllipsize(null);
        addCol.setOnClickListener(v -> {
            SoundEffects.playSelect();
            showAddProfileDialog(activity, density, () -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                show(activity, onDismiss);
            });
        });
        profRow.addView(addCol, tileLp(density, profRow));
        controls.add(addCol);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = px(density, HomePopupStyle.GAP_DP);
        rowLp.gravity = Gravity.START;  // the profiles start at the left edge, like the rows under them
        root.addView(profRow, rowLp);

        // Under the profiles: the watch timer, with what it is set to.
        LinearLayout timer = HomePopupStyle.capsule(activity, "profile.watch-timer", R.drawable.ic_timer,
                activity.getString(R.string.watch_timer_title), WatchTimerSettings.summary(activity));
        // The timer takes the Profile popup's place, under the Profile capsule; leaving it (Back, Cancel, Start)
        // puts the cursor back on the Profile capsule, without the Profile popup.
        timer.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            HomeTimerPopup.show(activity, null, null, () -> {
                View profile = activity.findViewById(R.id.btnCandyBox);
                if (profile != null) profile.requestFocus();
            });
        });
        root.addView(timer, HomePopupStyle.below(density));
        controls.add(timer);

        int activeIndex = ProfileManager.indexOfProfile(profiles, activeProfile.id);
        View first = profRow.getChildAt(Math.max(0, activeIndex));
        dialogHolder[0] = HomePopupStyle.show(activity, root, controls.toArray(new View[0]), first, onDismiss);
    }

    /** As far under Profile as Quick Settings is under Settings. */
    static final int GAP_UNDER_NAVIGATION_DP = 5;

    /** Right under the Profile capsule and centred on it, as Quick Settings sits under Settings. */
    static void anchorUnderProfile(MainActivity activity, android.app.Dialog dialog, View content) {
        anchorUnder(activity, dialog, content, R.id.btnCandyBox);
    }

    /** Centred under the navigation capsule {@code anchorId}, 5dp below it, kept inside the screen. */
    static void anchorUnder(MainActivity activity, android.app.Dialog dialog, View content, int anchorId) {
        View anchor = activity.findViewById(anchorId);
        Window window = dialog.getWindow();
        if (anchor == null || window == null || !anchor.isShown()) return;
        float density = activity.getResources().getDisplayMetrics().density;
        int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        int centre = at[0] + anchor.getWidth() / 2;
        View decor = window.getDecorView();
        int width = decor.getWidth();
        if (content != null && anchorId == R.id.btnSettings) {
            // The content as it is now (a panel may just have opened beside it), not the window's last size.
            content.measure(View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (content.getMeasuredWidth() > 0) width = content.getMeasuredWidth();
        }
        if (width <= 0) {
            View measured = content != null ? content : decor;
            measured.measure(View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            width = window.getAttributes().width > 0 ? window.getAttributes().width : measured.getMeasuredWidth();
            // Once laid out, centre again on the window's real width.
            decor.post(() -> {
                if (decor.getWidth() > 0 && dialog.isShowing()) anchorUnder(activity, dialog, content, anchorId);
            });
        }
        int edge = px(density, 24);
        // Under Settings, a popup starts at Quick Settings' left edge, as if it took its place; elsewhere it is
        // centred under its capsule.
        int wanted = anchorId == R.id.btnSettings
                ? QuickSettingsDialog.panelLeftOnScreen(anchor, density) - leftShift(dialog, content)
                : centre - width / 2;
        int left = Math.max(edge, Math.min(screenWidth - edge - width, wanted));
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = left;
        params.y = at[1] + anchor.getHeight() + px(density, GAP_UNDER_NAVIGATION_DP);
        window.setAttributes(params);
    }

    /** How far a popup reaches left of its usual edge (the wallpaper popup's open collections panel). */
    static int leftShift(android.app.Dialog dialog, View content) {
        Object shift = content == null ? null : content.getTag(R.id.popup_left_shift);
        return shift instanceof Integer ? (Integer) shift : 0;
    }

    /**
     * Just under the popup {@code above}, sharing its centre, as far below it as it is below the navigation;
     * kept on the screen.
     */
    static void placeUnder(MainActivity activity, android.app.Dialog dialog, View content, android.app.Dialog above) {
        Window window = dialog.getWindow();
        View top = above.getWindow() == null ? null : above.getWindow().getDecorView();
        if (window == null || top == null || top.getWidth() == 0) {
            anchorUnder(activity, dialog, content, R.id.btnCandyBox);
            return;
        }
        float density = activity.getResources().getDisplayMetrics().density;
        android.util.DisplayMetrics screen = activity.getResources().getDisplayMetrics();
        int[] at = new int[2];
        top.getLocationOnScreen(at);
        View measured = content != null ? content : window.getDecorView();
        measured.measure(View.MeasureSpec.makeMeasureSpec(screen.widthPixels, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int width = measured.getMeasuredWidth(), height = measured.getMeasuredHeight();
        int edge = px(density, 24);
        int centre = at[0] + top.getWidth() / 2;
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Math.max(edge, Math.min(screen.widthPixels - edge - width, centre - width / 2));
        params.y = Math.max(0, Math.min(screen.heightPixels - edge - height,
                at[1] + top.getHeight() + px(density, GAP_UNDER_NAVIGATION_DP)));
        window.setAttributes(params);
    }

    /** A profile or Add profile: a 36dp picture over its name, 72dp wide, in Quick Settings' capsule. */
    private static LinearLayout tile(MainActivity activity, float density, String tag,
                                     ImageView picture, String name, boolean active) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setTag(tag);
        tile.setId(View.generateViewId());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setDefaultFocusHighlightEnabled(false);
        tile.setPadding(px(density, 4), px(density, 6), px(density, 4), px(density, 5));
        tile.setMinimumHeight(px(density, 66));
        tile.addView(picture, new LinearLayout.LayoutParams(px(density, 30), px(density, 30)));
        TextView label = HomePopupStyle.text(activity, name, 11f, TvUiTokens.TEXT_PRIMARY,
                active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setPadding(0, px(density, 4), 0, 0);
        tile.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return tile;
    }

    private static LinearLayout.LayoutParams tileLp(float density, LinearLayout row) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(density, 70), ViewGroup.LayoutParams.MATCH_PARENT);
        if (row.getChildCount() > 0) lp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
        return lp;
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }

    /** Centralized profile-switch policy shared by every profile entry point. */
    static void requestProfileSwitch(MainActivity activity, ProfileManager.UserProfile target,
                                     AlertDialog dialog, Runnable afterSwitch) {
        if (activity == null || target == null) return;
        ProfileManager.UserProfile current = ProfileManager.getActiveProfile(activity);
        if (current == null || target.id.equals(current.id)) return;

        boolean currentChildMode = ChildModeManager.isChildModeEnabled(activity, current.id);
        Runnable commitSwitch = () -> {
            switchProfile(activity, target, dialog);
            if (afterSwitch != null) afterSwitch.run();
        };
        if (ChildModeManager.requiresParentPinToSwitch(currentChildMode)) {
            ChildModeManager.promptPin(activity, activity.getString(R.string.verify_parent_pin_title),
                    activity.getString(R.string.switch_from_child_pin_prompt, target.name),
                    new ChildModeManager.PinCallback() {
                        @Override public void onSuccess() { commitSwitch.run(); }
                        @Override public void onCancelled() { }
                    });
        } else {
            commitSwitch.run();
        }
    }

    /** Parent PIN is required before any profile can be deleted. */
    static void requestDeleteProfile(MainActivity activity, String profileId, String profileName,
                                     Runnable afterDelete) {
        if (activity == null || profileId == null) return;
        ChildModeManager.promptPin(activity, activity.getString(R.string.parent_pin_delete_title),
                activity.getString(R.string.parent_pin_delete_message, profileName),
                new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        SettingsSheet.question(activity, R.drawable.ic_trash,
                                activity.getString(R.string.delete_profile_title, profileName),
                                activity.getString(R.string.delete_profile_message),
                                activity.getString(R.string.delete_action), () -> {
                                    if (!ProfileManager.deleteProfile(activity, profileId)) {
                                        TvFeedback.show(activity, R.string.profile_delete_failed, Toast.LENGTH_LONG);
                                        return;
                                    }
                                    TvFeedback.show(activity, activity.getString(R.string.profile_deleted, profileName), Toast.LENGTH_SHORT);
                                    if (afterDelete != null) afterDelete.run();
                                    activity.reloadTiles();
                                    activity.updateTopBarUserIcon();
                                }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP);
                    }
                    @Override public void onCancelled() { }
                });
    }

    static void switchProfile(MainActivity activity, ProfileManager.UserProfile prof, AlertDialog dialog) {
        if (activity == null || prof == null) return;
        if (!ProfileManager.setActiveProfile(activity, prof.id)) {
            TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
            return;
        }
        activity.reloadTiles();
        activity.updateTopBarUserIcon();
        TvFeedback.show(activity, activity.getString(R.string.profile_active_message, prof.name,
                ChildModeManager.isChildModeEnabled(activity, prof.id) ? activity.getString(R.string.child_mode_suffix) : ""),
                Toast.LENGTH_SHORT);
        if (dialog != null) dialog.dismiss();
    }

    public static void showAddProfileDialog(MainActivity activity, float density, Runnable onAdded) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_plus, activity.getString(R.string.add_user_title),
                activity.getString(R.string.add_user_subtitle));
        EditText name = sheet.input(activity.getString(R.string.add_user_name_hint), null, 0);

        sheet.section(activity.getString(R.string.choose_avatar_label));
        LinearLayout avatars = new LinearLayout(activity);
        avatars.setPadding((int) (4 * density), (int) (2 * density), 0, (int) (12 * density));
        avatars.setClipChildren(false);
        avatars.setClipToPadding(false);
        int[] chosenAvatar = {0};
        View[] rings = new View[ProfileManager.AVATAR_NAMES.length];
        int frameSize = (int) (52 * density);
        int pictureSize = (int) (42 * density);
        for (int i = 0; i < rings.length; i++) {
            final int index = i;
            FrameLayout frame = new FrameLayout(activity);
            frame.setFocusable(true);
            frame.setClickable(true);
            frame.setContentDescription(ProfileManager.AVATAR_NAMES[index]);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setStroke((int) (2.5f * density), TvUiTokens.NAV_SELECTION_BORDER);
            rings[index] = new View(activity);
            rings[index].setBackground(ring);
            rings[index].setVisibility(index == 0 ? View.VISIBLE : View.GONE);
            frame.addView(rings[index], new FrameLayout.LayoutParams(frameSize, frameSize));
            ImageView picture = new ImageView(activity);
            picture.setImageResource(ProfileManager.getAvatarResId(index));
            frame.addView(picture, new FrameLayout.LayoutParams(pictureSize, pictureSize, Gravity.CENTER));
            // Draw above the avatar image so the focus ring remains visible at every edge.
            TvFocusIndicator.attachAvatarFocusRing(frame, frameSize, density);
            frame.setOnClickListener(v -> {
                SoundEffects.playSelect();
                chosenAvatar[0] = index;
                for (int k = 0; k < rings.length; k++) rings[k].setVisibility(k == index ? View.VISIBLE : View.GONE);
            });
            LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(frameSize, frameSize);
            frameLp.setMarginEnd((int) (12 * density));
            avatars.addView(frame, frameLp);
        }
        sheet.view(avatars);

        boolean[] child = {false};
        sheet.toggle("profile.new.child", R.drawable.ic_shield_child, activity.getString(R.string.child_profile_checkbox),
                activity.getString(R.string.child_profile_summary), false, on -> child[0] = on);

        sheet.cancel(activity.getString(R.string.cancel_action));
        sheet.primary(activity.getString(R.string.save_action), () -> {
            String newName = name.getText().toString().trim();
            if (newName.isEmpty()) {
                name.setError(activity.getString(R.string.user_name_required));
                name.requestFocus();
                return;
            }
            if (ProfileManager.addProfile(activity, newName, chosenAvatar[0], child[0]) == null) {
                TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                return;
            }
            TvFeedback.show(activity, activity.getString(R.string.profile_created, newName), Toast.LENGTH_SHORT);
            sheet.dialog.dismiss();
            if (onAdded != null) onAdded.run();
            if (child[0] && ChildModeManager.isDefaultPin(activity)) {
                ModernSettingsDialog.showNewPinDialog(activity, R.string.new_pin_required_message, null, null);
            }
        });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }
}
