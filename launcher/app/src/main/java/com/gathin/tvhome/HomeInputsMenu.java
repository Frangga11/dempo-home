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

/** The Inputs menu: TV tuner, HDMI ports and the system source picker. Split out of MainActivity; behaviour unchanged. */
final class HomeInputsMenu {
    private final MainActivity home;

    HomeInputsMenu(MainActivity home) {
        this.home = home;
    }

    /**
     * Menu under the Inputs pill: HDMI ports (with connection state), AV and Live TV. It is drawn in
     * Home's own window rather than a popup window of its own: a new window takes about a quarter of
     * a second to reach the screen on this TV, so the selection could not glide out of the pill into
     * it. Here Home's own focus shape glides from the pill to the first row, the way it glides into
     * the dock's tray, and the menu's glass paints it over itself.
     */
    void showInputs() {
        if (home.openMenu != null) return;
        SoundEffects.playSelect();
        View anchor = home.btnInputs;
        if (anchor == null || !anchor.isShown() || anchor.getWidth() == 0 || anchor.getHeight() == 0) {
            // Streaming sticks may expose no local TV inputs, so the header Input pill is hidden.
            // Keep the Quick Settings tile and remote shortcut useful by anchoring to Settings.
            View settingsAnchor = home.findViewById(R.id.btnSettings);
            if (settingsAnchor != null && settingsAnchor.isShown()
                    && settingsAnchor.getWidth() > 0 && settingsAnchor.getHeight() > 0) {
                anchor = settingsAnchor;
            } else {
                anchor = home.findViewById(R.id.btnHome);
            }
        }
        if (anchor == null || !anchor.isShown()) {
            TvFeedback.show(home, R.string.not_available, Toast.LENGTH_SHORT);
            return;
        }
        // The rows are gathered first, then shown as the home popups are: Quick Settings' glass and cursor.
        LinearLayout rows = new LinearLayout(home);
        rows.setOrientation(LinearLayout.VERTICAL);
        AlertDialog[] inputsDialog = new AlertDialog[1];
        Runnable close = () -> {
            if (inputsDialog[0] != null) inputsDialog[0].dismiss();
        };
        TvInputManager tim = (TvInputManager) home.getSystemService(Context.TV_INPUT_SERVICE);
        boolean sawNonHdmi = false;
        String tunerId = null;
        boolean tunerIsHw = false;
        if (tim != null) {
            List<TvInputInfo> inputs = new ArrayList<>(tim.getTvInputList());
            // HDMI ports first in port order, then AV and the rest.
            Collections.sort(inputs, (a, b) -> {
                boolean ha = a.getType() == TvInputInfo.TYPE_HDMI, hb = b.getType() == TvInputInfo.TYPE_HDMI;
                if (ha != hb) return ha ? -1 : 1;
                return String.valueOf(a.loadLabel(home)).compareToIgnoreCase(String.valueOf(b.loadLabel(home)));
            });
            // Some TVs (Sony) report every HDMI port as connected whether or not anything is plugged in,
            // so drop the HDMI status then. A TV with every port really in use loses it too.
            int hdmiPorts = 0, hdmiConnected = 0;
            for (TvInputInfo info : inputs) {
                if (!info.isPassthroughInput() || info.getType() != TvInputInfo.TYPE_HDMI) continue;
                hdmiPorts++;
                if (tim.getInputState(info.getId()) == TvInputManager.INPUT_STATE_CONNECTED) hdmiConnected++;
            }
            boolean hdmiStateBogus = hdmiPorts > 1 && hdmiConnected == hdmiPorts;
            for (TvInputInfo info : inputs) {
                if (info.getType() == TvInputInfo.TYPE_TUNER
                        && (info.getServiceInfo().applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    // Prefer a hardware tuner: the framework names those ".../HW<n>". System apps such as
                    // AirPlay also register software inputs of type TUNER and may sort first (seen on TCL G05).
                    boolean hw = info.getId().matches(".*/HW\\d+$");
                    if (tunerId == null || (hw && !tunerIsHw) || (hw == tunerIsHw && info.getId().compareTo(tunerId) < 0)) {
                        tunerId = info.getId();
                        tunerIsHw = hw;
                    }
                }
                if (!info.isPassthroughInput()) continue;
                CharSequence l = info.loadLabel(home);
                String label = l == null ? info.getId() : l.toString();
                boolean hdmi = info.getType() == TvInputInfo.TYPE_HDMI;
                if (hdmi && !label.toUpperCase(Locale.ROOT).contains("HDMI")) label = "HDMI " + label;
                final String id = info.getId();
                int state = hdmi && hdmiStateBogus ? -1 : tim.getInputState(id);
                if (!hdmi && rows.getChildCount() > 0 && !sawNonHdmi) addSeparator(rows);
                if (!hdmi) sawNonHdmi = true;
                addInputRow(rows, close, hdmi ? R.drawable.ic_hdmi : R.drawable.ic_av, label, state,
                        () -> openInput(id));
            }
        }
        // Use the TV platform's source chooser only when this device actually declares a handler.
        // A Mi TV Stick may not expose TV inputs at all; its HDMI ports belong to the external TV.
        if (rows.getChildCount() == 0 && !home.sourcePanelService.isEmpty()) {
            addInputRow(rows, close, R.drawable.ic_input, home.getString(R.string.inputs), -1, home::openSourcePanel);
        }
        if (rows.getChildCount() == 0) {
            Intent systemInputPicker = new Intent("com.android.tv.action.VIEW_INPUTS");
            if (home.getPackageManager().resolveActivity(systemInputPicker, 0) != null) {
                addInputRow(rows, close, R.drawable.ic_input,
                        home.getString(R.string.input_system_picker_title), -1,
                        () -> home.open(systemInputPicker));
            }
        }
        Intent liveTv = home.liveTvIntent();
        if (liveTv != null && tunerId != null) {
            liveTv = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(TvContract.buildChannelUriForPassthroughInput(tunerId), "vnd.android.cursor.item/channel")
                    .setPackage(home.liveTvPkg);
        }
        if (liveTv != null && home.config.showLiveTv) {
            if (rows.getChildCount() > 0) addSeparator(rows);
            final Intent liveTvIntent = liveTv;
            addInputRow(rows, close, R.drawable.ic_livetv, home.getString(R.string.live_tv), -1, () -> home.open(liveTvIntent));
        }
        if (rows.getChildCount() == 0) {
            // The Stick is an HDMI playback source; HDMI 1/2 ports are owned by the external TV.
            // Offer actual TV settings and honest guidance instead of fabricating source entries.
            addInputRow(rows, close, R.drawable.ic_tv_display,
                    home.getString(R.string.input_hdmi_cec_settings_title), -1,
                    () -> home.openSystemSettings(home.systemIntent(Settings.ACTION_SETTINGS)));
            addInputRow(rows, close, R.drawable.ic_input,
                    home.getString(R.string.input_external_tv_title), -1,
                    () -> TvFeedback.show(home, R.string.input_external_tv_hint, Toast.LENGTH_LONG));
        }

        inputsDialog[0] = showInputsPopup(rows, anchor.getId());
    }

    void addInputRow(LinearLayout rows, Runnable close, int iconRes, String title, int state, Runnable action) {
        View row = home.getLayoutInflater().inflate(R.layout.item_input, rows, false);
        row.setTag(R.id.icon, iconRes);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        TextView status = row.findViewById(R.id.status);
        View dot = row.findViewById(R.id.dot);
        // This TV reports "standby" for every port whether or not something is plugged in, so only
        // definite states are shown.
        if (state == TvInputManager.INPUT_STATE_CONNECTED) {
            status.setText(R.string.connected);
            dot.setVisibility(View.VISIBLE);
        } else if (state == TvInputManager.INPUT_STATE_DISCONNECTED) {
            status.setText(R.string.not_connected);
            dot.setVisibility(View.GONE);
        } else {
            status.setVisibility(View.GONE);
            dot.setVisibility(View.GONE);
        }
        row.setOnClickListener(v -> {
            close.run();
            action.run();
        });
        rows.addView(row);
    }

    private void addSeparator(LinearLayout rows) {
        View line = new View(home);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) home.density);
        int m = (int) (6 * home.density), h = (int) (12 * home.density);
        lp.setMargins(h, m, h, m);
        rows.addView(line, lp);
    }

    /** The Inputs rows as capsules under {@code anchorId}, each with its icon and, when known, its state. */
    private AlertDialog showInputsPopup(LinearLayout rows, int anchorId) {
        LinearLayout panel = HomePopupStyle.panel(home, "inputs.popup");
        panel.setMinimumWidth(Math.round(240 * home.density));
        HomePopupStyle.title(home, panel, R.drawable.ic_input, home.getString(R.string.inputs));
        List<View> controls = new ArrayList<>();
        boolean gap = false;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) {  // a separator: a little more room before the next group
                gap = true;
                continue;
            }
            Object icon = row.getTag(R.id.icon);
            TextView status = row.findViewById(R.id.status);
            CharSequence state = status != null && status.getVisibility() == View.VISIBLE ? status.getText() : null;
            LinearLayout capsule = HomePopupStyle.capsule(home, "inputs.row." + i, icon instanceof Integer ? (Integer) icon : 0,
                    ((TextView) row.findViewById(R.id.title)).getText(), state);
            capsule.setOnClickListener(v -> {
                SoundEffects.playSelect();
                row.performClick();
            });
            LinearLayout.LayoutParams lp = HomePopupStyle.below(home.density);
            if (gap) lp.topMargin = Math.round(10 * home.density);
            gap = false;
            panel.addView(capsule, lp);
            controls.add(capsule);
        }
        return HomePopupStyle.show(home, panel, controls.toArray(new View[0]),
                controls.isEmpty() ? null : controls.get(0), null, anchorId);
    }

    /** Switches to a passthrough input (HDMI, AV). The standard way is ACTION_VIEW on its channel URI,
     *  which the Live TV app handles; where nothing takes that, the configured `input_action` is sent
     *  with the same URI instead (XGIMI's HDMI player only answers com.xgimi.action.hdmiPlayer). */
    private void openInput(String inputId) {
        Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "vnd.android.cursor.item/channel")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            home.startActivity(view);
            return;
        } catch (ActivityNotFoundException e) {
            if (home.inputAction.isEmpty()) {
                TvFeedback.show(home, R.string.not_available, Toast.LENGTH_SHORT);
                return;
            }
        }
        home.open(new Intent(home.inputAction).setDataAndType(uri, "vnd.android.cursor.item/channel"));
    }
}
