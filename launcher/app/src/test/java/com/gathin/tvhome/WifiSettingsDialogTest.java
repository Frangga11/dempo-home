package com.gathin.tvhome;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WifiSettingsDialogTest {
    @Test public void popupUsesCompactTopRightGeometryAndLowBackdropDim() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AlertDialog dialog = WifiSettingsDialog.show(activity, () -> { }, () -> { });
        assertNotNull(dialog);
        android.view.Window window = dialog.getWindow();
        assertNotNull(window);
        android.view.WindowManager.LayoutParams params = window.getAttributes();
        assertEquals(Gravity.TOP | Gravity.RIGHT, WifiSettingsDialog.anchoredWindowGravity());
        assertTrue(WifiSettingsDialog.popupDimAmount() <= 0.10f);
        View networkList = window.getDecorView().findViewWithTag("wifi_network_list");
        assertNotNull(networkList);
        assertTrue(networkList instanceof android.widget.ScrollView);
        assertTrue(((android.widget.ScrollView) networkList).isVerticalScrollBarEnabled());
        // The scrollbar draws in its own 8dp gutter, outside the capsules, which keep the buttons' width.
        assertEquals(View.SCROLLBARS_OUTSIDE_OVERLAY, ((android.widget.ScrollView) networkList).getScrollBarStyle());
        int gutter = Math.round(8 * activity.getResources().getDisplayMetrics().density);
        assertEquals(gutter, networkList.getPaddingRight());
        assertEquals(-gutter, ((android.widget.LinearLayout.LayoutParams) networkList.getLayoutParams()).rightMargin);
        assertEquals(Math.round(WifiSettingsDialog.networkViewportHeightDp()
                        * activity.getResources().getDisplayMetrics().density),
                networkList.getLayoutParams().height);
        assertEquals(0f, ((android.widget.LinearLayout.LayoutParams) networkList.getLayoutParams()).weight, 0.001f);
        View root = window.getDecorView().findViewWithTag("wifi_popup_root");
        View header = window.getDecorView().findViewWithTag("wifi_popup_header");
        View footer = window.getDecorView().findViewWithTag("wifi_popup_footer");
        assertNotNull(root);
        assertNotNull(header);
        assertEquals(Math.round(12 * activity.getResources().getDisplayMetrics().density), root.getPaddingLeft());
        assertEquals(Math.round(12 * activity.getResources().getDisplayMetrics().density), root.getPaddingRight());
        assertEquals(Math.round(5 * activity.getResources().getDisplayMetrics().density), root.getPaddingTop());
        assertEquals(0, WifiSettingsDialog.networkRowRightBleedDp());
        assertEquals(Math.round(14 * activity.getResources().getDisplayMetrics().density), root.getPaddingBottom());
        assertEquals(Math.round(26 * activity.getResources().getDisplayMetrics().density), header.getLayoutParams().height);
        assertNotNull(footer);
        assertEquals(android.widget.LinearLayout.VERTICAL, ((android.widget.LinearLayout) footer).getOrientation());
        View rescan = window.getDecorView().findViewWithTag("wifi_rescan");
        View settings = window.getDecorView().findViewWithTag("wifi_open_settings");
        assertNotNull(rescan);
        assertNotNull(settings);
        assertEquals(rescan.getLayoutParams().height, settings.getLayoutParams().height);
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, rescan.getLayoutParams().width);
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, settings.getLayoutParams().width);
        dialog.dismiss();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void popupUsesConstrainedWidthAndVerticalFirstLayout() {
        assertEquals(180, WifiSettingsDialog.popupWidthDp());
        assertEquals(11f, WifiSettingsDialog.networkTextSizeSp(), 0.001f);
        assertEquals(13, WifiSettingsDialog.networkStatusIconSizeDp());
        assertTrue(WifiSettingsDialog.networkStatusIconColor() != 0);
        assertEquals(12f, WifiSettingsDialog.popupTitleSizeSp(), 0.001f);
        assertEquals(12, WifiSettingsDialog.popupTitleIconSizeDp());
        assertEquals(8, WifiSettingsDialog.networkScrollRightInsetDp());
        assertEquals(14f, WifiSettingsDialog.capsuleRadiusDp("wifi_toggle"), 0.001f);
        assertEquals(12f, WifiSettingsDialog.capsuleRadiusDp("wifi_rescan"), 0.001f);
        assertEquals(11f, WifiSettingsDialog.popupSectionSizeSp(), 0.001f);
        assertEquals(10f, WifiSettingsDialog.popupMetaSizeSp(), 0.001f);
        assertEquals(11f, WifiSettingsDialog.popupFooterSizeSp(), 0.001f);
        assertEquals(12f, WifiSettingsDialog.permissionTextSizeSp(), 0.001f);
        assertEquals(12f, WifiSettingsDialog.locationTextSizeSp(), 0.001f);
        assertEquals(11f, WifiSettingsDialog.rescanTextSizeSp(), 0.001f);
        assertEquals(11f, WifiSettingsDialog.androidSettingsTextSizeSp(), 0.001f);
        assertEquals(11f, WifiSettingsDialog.toggleTextSizeSp(), 0.001f);
        assertEquals(2, WifiSettingsDialog.visibleNetworkRowCount());
        assertEquals(24, WifiSettingsDialog.networkRowHeightDp());
        assertEquals(4, WifiSettingsDialog.networkRowGapDp());
        assertEquals(52, WifiSettingsDialog.networkViewportHeightDp());
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AlertDialog dialog = WifiSettingsDialog.show(activity, () -> { }, () -> { });
        View toggle = dialog.getWindow().getDecorView().findViewWithTag("wifi_toggle");
        assertNotNull(toggle);
        assertEquals(11f, ((android.widget.TextView) toggle).getTextSize()
                / activity.getResources().getDisplayMetrics().scaledDensity, 0.1f);
        assertEquals(Math.round(41 * activity.getResources().getDisplayMetrics().density),
                toggle.getLayoutParams().width);
        assertEquals(Math.round(20 * activity.getResources().getDisplayMetrics().density),
                toggle.getLayoutParams().height);
        assertEquals(0, toggle.getPaddingTop());
        assertEquals(0, toggle.getPaddingBottom());
        View permission = dialog.getWindow().getDecorView().findViewWithTag("wifi_permission");
        assertNotNull(permission);
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, permission.getLayoutParams().height);
        assertEquals(2, ((android.widget.TextView) permission).getMaxLines());
        View location = dialog.getWindow().getDecorView().findViewWithTag("wifi_location_settings");
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, location.getLayoutParams().height);
        assertEquals(2, ((android.widget.TextView) location).getMaxLines());
        assertEquals(12f, ((android.widget.TextView) permission).getTextSize()
                / activity.getResources().getDisplayMetrics().scaledDensity, 0.1f);
        assertEquals(12f, ((android.widget.TextView) location).getTextSize()
                / activity.getResources().getDisplayMetrics().scaledDensity, 0.1f);
        View rescan = dialog.getWindow().getDecorView().findViewWithTag("wifi_rescan");
        assertEquals(Math.round(24 * activity.getResources().getDisplayMetrics().density),
                rescan.getLayoutParams().height);
        assertEquals(Math.round(24 * activity.getResources().getDisplayMetrics().density),
                dialog.getWindow().getDecorView().findViewWithTag("wifi_open_settings").getLayoutParams().height);
        View settings = dialog.getWindow().getDecorView().findViewWithTag("wifi_open_settings");
        assertNotNull(settings);
        assertEquals(permission.getParent(), settings.getParent());
        assertEquals(Math.round(4 * activity.getResources().getDisplayMetrics().density),
                ((android.widget.LinearLayout.LayoutParams) permission.getLayoutParams()).bottomMargin);
        dialog.dismiss();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void dialogProvidesPermissionGuidanceAndDpadControls() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        // Revoke the permission for the Activity's actual process identity. This mirrors
        // Context.checkSelfPermission(pid, uid) instead of changing only Application shadow state.
        Shadows.shadowOf(activity).denyPermissions(
                android.os.Process.myPid(), android.os.Process.myUid(),
                Manifest.permission.ACCESS_FINE_LOCATION);
        assertEquals(PackageManager.PERMISSION_DENIED,
                activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION));
        final int[] returns = {0};
        AlertDialog dialog = WifiSettingsDialog.show(activity, () -> { }, () -> returns[0]++);
        assertNotNull(dialog);
        assertFalse(activity.isFinishing());
        assertFalse(activity.isDestroyed());
        View permission = dialog.getWindow().getDecorView().findViewWithTag("wifi_permission");
        View rescan = dialog.getWindow().getDecorView().findViewWithTag("wifi_rescan");
        View settings = dialog.getWindow().getDecorView().findViewWithTag("wifi_open_settings");
        View close = dialog.getWindow().getDecorView().findViewWithTag("wifi_close");
        assertNotNull(permission);
        assertNotNull(rescan);
        assertNotNull(settings);
        assertNotNull(close);
        View networkList = dialog.getWindow().getDecorView().findViewWithTag("wifi_network_list");
        assertNotNull(networkList);
        // Initial visibility must already be correct before the queued onShow callback runs.
        assertEquals(View.VISIBLE, permission.getVisibility());
        assertEquals(View.GONE, rescan.getVisibility());
        assertEquals(View.GONE, networkList.getVisibility());

        // Drain Dialog's posted onShow callback and layout work; the state must remain gated.
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, permission.getVisibility());
        assertEquals(View.GONE, rescan.getVisibility());
        assertEquals(View.GONE, networkList.getVisibility());
        assertTrue(rescan.isFocusable());
        assertTrue(settings.isClickable());
        assertNotEquals(View.NO_ID, rescan.getId());
        assertNotEquals(View.NO_ID, settings.getId());
        assertEquals(settings.getId(), permission.getNextFocusDownId());
        assertTrue(settings.getNextFocusDownId() != 0);
        // Permission state hides rescan; no DPAD edge may target that hidden control.
        assertEquals(settings.getId(), settings.getNextFocusLeftId());
        assertEquals(settings.getId(), settings.getNextFocusRightId());
        // UP must lead back: pointing at itself left the remote stuck on this control.
        assertEquals(permission.getId(), settings.getNextFocusUpId());
        assertEquals(settings.getId(), settings.getNextFocusDownId());
        dialog.cancel();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertTrue(returns[0] == 1);
    }
    @Test public void androidSettingsHandoffRestoresQuickSettingsAfterHostResume() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final int[] launched = {0};
        final int[] returned = {0};
        AlertDialog dialog = WifiSettingsDialog.show(activity,
                () -> launched[0]++, () -> returned[0]++);
        assertNotNull(dialog);
        View settings = dialog.getWindow().getDecorView().findViewWithTag("wifi_open_settings");
        assertNotNull(settings);
        assertTrue(settings.performClick());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertEquals(1, launched[0]);
        assertEquals(0, returned[0]);
        WifiSettingsDialog.onHostResumed();
        assertEquals(1, returned[0]);
    }

    @Test public void unavailableAndroidSettingsRestoresParentWithoutWaitingForResume() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final int[] returned = {0};
        AlertDialog dialog = WifiSettingsDialog.show(activity,
                WifiSettingsDialog::onExternalSettingsUnavailable, () -> returned[0]++);
        assertNotNull(dialog);
        View settings = dialog.getWindow().getDecorView().findViewWithTag("wifi_open_settings");
        assertNotNull(settings);
        assertTrue(settings.performClick());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(dialog.isShowing());
        assertEquals(1, returned[0]);
    }

}
