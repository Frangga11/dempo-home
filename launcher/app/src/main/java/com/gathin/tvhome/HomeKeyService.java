package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.app.LocaleManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Queue;

public class HomeKeyService extends AccessibilityService {

    private static final String TAG = "TvHome.HomeKey";
    private static HomeKeyService instance;
    private final Handler homeHandler = new Handler(Looper.getMainLooper());
    // Isolate force-stop queue timeouts from Home-key and power-action gesture callbacks.
    private final Handler forceStopHandler = new Handler(Looper.getMainLooper());

    private String targetForceStopPackage = null;
    private final Queue<String> forceStopQueue = new LinkedList<>();
    private boolean isProcessingForceStop = false;
    private boolean isWaitingForConfirmDialog = false;

    private static final int POWER_ACTION_NONE = 0;
    private static final int POWER_ACTION_RESTART = 1;
    private static final int POWER_ACTION_OFF = 2;
    private int pendingPowerAction = POWER_ACTION_NONE;
    private final Runnable powerActionTimeout = () -> {
        if (pendingPowerAction != POWER_ACTION_NONE) {
            Log.w(TAG, "System power menu did not expose a recognized action; leaving it for manual selection");
            TvFeedback.show(LocaleContext.wrap(this), R.string.power_menu_not_recognised, android.widget.Toast.LENGTH_LONG);
            pendingPowerAction = POWER_ACTION_NONE;
        }
    };
    /** Android waits 5 s for its own menu before it draws a plain one; after this none is coming. */
    private static final long POWER_MENU_WAIT_MS = 7000;
    /** Whether another window came up since the power menu was asked for: Android itself never says it did not. */
    private boolean powerMenuSeen;
    /** The app in front when the menu was asked for; its buttons are not the menu's. */
    private String powerActionFrom;
    private final Runnable powerMenuCheck = () -> {
        if (pendingPowerAction == POWER_ACTION_NONE || powerMenuSeen) return;
        boolean restart = pendingPowerAction == POWER_ACTION_RESTART;
        endPowerAction();
        TvPower.menuNeverCame(this, restart);
    };

    /** Long enough for every row of the menu to be there. */
    private static final long POWER_MENU_ROWS_MS = 1500;
    /**
     * The menu is open with a restart in it and no Off, as on many TV sticks: the maker left it out, so there is nothing
     * to press. It is closed, and the TV is turned off the other way. A menu that cannot be read is left to the person.
     */
    private final Runnable menuWithoutOff = this::lookForMenuWithoutOff;

    private void lookForMenuWithoutOff() {
        if (pendingPowerAction != POWER_ACTION_OFF || pressInPowerMenu()) return;
        List<String> rows = new java.util.ArrayList<>();
        for (AccessibilityNodeInfo root : powerMenuRoots()) collectTexts(root, rows, 0);
        boolean restart = false;
        for (String row : rows) restart |= isPowerLabel(row, POWER_ACTION_RESTART);
        if (!restart) {
            homeHandler.postDelayed(menuWithoutOff, POWER_MENU_ROWS_MS);
            return;
        }
        endPowerAction();
        performGlobalAction(GLOBAL_ACTION_BACK);
        homeHandler.postDelayed(() -> TvPower.noOffInMenu(this, android.text.TextUtils.join(", ", rows)), 300);
    }

    private static void collectTexts(AccessibilityNodeInfo node, List<String> texts, int depth) {
        if (node == null || depth > 10) return;
        CharSequence text = node.getText() != null ? node.getText() : node.getContentDescription();
        if (text != null && text.length() > 0 && !texts.contains(text.toString())) texts.add(text.toString());
        for (int i = 0; i < node.getChildCount(); i++) collectTexts(node.getChild(i), texts, depth + 1);
    }

    /** Scancodes of remote buttons that should open Settings (config.xml, settings_key_scancodes). */
    private int[] settingsScancodes = new int[0];

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        // The service runs all day, so the watch timer hears the screen go on and off through it.
        WatchTimer.listen(this);
        instance = this;
        settingsScancodes = getResources().getIntArray(R.array.settings_key_scancodes);
        Log.i(TAG, "HomeKeyService connected");
    }

    @Override
    public void onDestroy() {
        homeHandler.removeCallbacks(longPressHomeRunnable);
        homeHandler.removeCallbacks(powerActionTimeout);
        homeHandler.removeCallbacks(powerMenuCheck);
        homeHandler.removeCallbacks(menuWithoutOff);
        forceStopHandler.removeCallbacksAndMessages(null);
        cancelPendingSingleHomeAction();
        homePressTracker.cancel();
        secondHomeTapInProgress = false;
        CornerNotice.hostGone(getApplicationContext());
        if (instance == this) instance = null;
        super.onDestroy();
    }

    /** The running service, whose windows may show over other apps; null while it is off. */
    static HomeKeyService host() {
        return instance;
    }

    /** False when the service is off, or on Android 8, which has no such action. */
    public static boolean sleepScreen() {
        if (instance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Log.i(TAG, "Executing GLOBAL_ACTION_LOCK_SCREEN to turn off TV display");
            return instance.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        }
        return false;
    }

    public static boolean restartTv(Context context) {
        HomeKeyService service = instance;
        if (service == null) {
            Log.e(TAG, "Restart unavailable: accessibility service is not enabled");
            return false;
        }
        Log.i(TAG, "Requesting Android TV restart");
        // Accessibility global-action ID 12 is not a reboot action; on Android 12+ it is the
        // accessibility-button chooser. Use the visible system power menu on every supported TV.
        return service.openPowerDialogAndSelect(POWER_ACTION_RESTART);
    }

    public static boolean turnOffTv(Context context) {
        HomeKeyService service = instance;
        if (service == null) {
            Log.e(TAG, "Power off unavailable: accessibility service is not enabled");
            return false;
        }
        Log.i(TAG, "Opening Android TV power menu and selecting a supported power-off option");
        return service.openPowerDialogAndSelect(POWER_ACTION_OFF);
    }

    private boolean openPowerDialogAndSelect(int action) {
        endPowerAction();
        AccessibilityNodeInfo front = getRootInActiveWindow();
        CharSequence from = front == null ? null : front.getPackageName();
        // Android's own windows are where the menu comes up, whatever was in front.
        powerActionFrom = from == null || "android".contentEquals(from) || "com.android.systemui".contentEquals(from)
                ? null : from.toString();
        powerMenuSeen = false;
        pendingPowerAction = action;
        boolean opened = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        if (!opened) {
            endPowerAction();
            return false;
        }
        homeHandler.postDelayed(powerActionTimeout, 12000);
        homeHandler.postDelayed(powerMenuCheck, POWER_MENU_WAIT_MS);
        return true;
    }

    private void endPowerAction() {
        pendingPowerAction = POWER_ACTION_NONE;
        homeHandler.removeCallbacks(menuWithoutOff);
        homeHandler.removeCallbacks(powerActionTimeout);
        homeHandler.removeCallbacks(powerMenuCheck);
    }

    /** The words Android itself puts on its power menu, in the TV's language, which Dempo Home's own may differ from. */
    private String systemPowerLabel(String name) {
        try {
            Resources system = Resources.getSystem();
            int id = system.getIdentifier(name, "string", "android");
            if (id == 0) return "";
            Configuration tv = new Configuration(system.getConfiguration());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                tv.setLocales(getSystemService(LocaleManager.class).getSystemLocales());
            }
            return normalizePowerLabel(createConfigurationContext(tv).getText(id));
        } catch (RuntimeException unavailable) {
            return "";
        }
    }

    private static String normalizePowerLabel(CharSequence value) {
        if (value == null) return "";
        return value.toString().trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private boolean isRequestedPowerLabel(CharSequence value) {
        return isPowerLabel(value, pendingPowerAction);
    }

    private boolean isPowerLabel(CharSequence value, int action) {
        String label = normalizePowerLabel(value);
        if (label.isEmpty()) return false;
        if (action == POWER_ACTION_RESTART) {
            return label.equals(systemPowerLabel("global_action_restart"))
                    || label.equals("restart") || label.equals("reboot") || label.equals("restart tv")
                    || label.equals("reboot system") || label.equals("mulai ulang")
                    || label.equals("mulai ulang tv") || label.equals("mulakan semula");
        }
        if (action == POWER_ACTION_OFF) {
            // "Matikan daya" and "Matikan perangkat" are Android 8 to 10 in Indonesian. Standby is not off, and
            // "Power" is only the menu's heading: neither is pressed for it.
            return label.equals(systemPowerLabel("global_action_power_off"))
                    || label.equals("matikan daya") || label.equals("matikan perangkat")
                    || label.equals("power off") || label.equals("turn off") || label.equals("turn tv off")
                    || label.equals("turn off tv") || label.equals("shut down") || label.equals("shutdown")
                    || label.equals("power down") || label.equals("matikan") || label.equals("matikan tv")
                    || label.equals("nonaktifkan") || label.equals("nonaktifkan tv");
        }
        return false;
    }

    private boolean selectPowerAction(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 10 || pendingPowerAction == POWER_ACTION_NONE) return false;
        if (isRequestedPowerLabel(node.getText()) || isRequestedPowerLabel(node.getContentDescription())) {
            if (clickNodeOrAncestor(node)) {
                Log.i(TAG, "Selected system power action: " + normalizePowerLabel(node.getText()));
                endPowerAction();
                return true;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (selectPowerAction(child, depth + 1)) return true;
        }
        return false;
    }

    public static void forceStopApp(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(context.getPackageName())) return;
        
        // 1. Send MEDIA_STOP to release audio/video playback locks
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP));
            }
        } catch (Exception ignored) {}

        // 2. Kill background processes
        try {
            ActivityManager actMgr = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (actMgr != null) {
                actMgr.killBackgroundProcesses(pkg);
            }
        } catch (Exception ignored) {}

        // 3. Automated force-stop via accessibility if available
        if (instance != null) {
            instance.queueForceStop(pkg);
        }
    }

    public static void forceStopAll(Context context, List<String> packages) {
        if (packages == null) return;
        // Stop media and kill background for all
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP));
            }
            ActivityManager actMgr = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (actMgr != null) {
                for (String pkg : packages) {
                    actMgr.killBackgroundProcesses(pkg);
                }
            }
        } catch (Exception ignored) {}

        if (instance != null) {
            for (String pkg : packages) {
                if (!pkg.equals(context.getPackageName()) && !pkg.contains("com.android.tv.settings")) {
                    instance.queueForceStop(pkg);
                }
            }
        }
    }

    private synchronized void queueForceStop(String pkg) {
        forceStopQueue.offer(pkg);
        if (!isProcessingForceStop) {
            processNextForceStop();
        }
    }

    private synchronized void processNextForceStop() {
        if (forceStopQueue.isEmpty()) {
            isProcessingForceStop = false;
            isWaitingForConfirmDialog = false;
            targetForceStopPackage = null;
            return;
        }
        isProcessingForceStop = true;
        isWaitingForConfirmDialog = false;
        targetForceStopPackage = forceStopQueue.poll();
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + targetForceStopPackage));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(intent);

            // Safety timeout: if window doesn't respond or already stopped within 400ms, proceed to next
            forceStopHandler.removeCallbacksAndMessages(null);
            forceStopHandler.postDelayed(() -> {
                if (isProcessingForceStop) {
                    isProcessingForceStop = false;
                    isWaitingForConfirmDialog = false;
                    targetForceStopPackage = null;
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    forceStopHandler.postDelayed(this::processNextForceStop, 80);
                }
            }, 400);
        } catch (Exception e) {
            processNextForceStop();
        }
    }

    private boolean clickNodeOrAncestor(AccessibilityNodeInfo node) {
        if (node == null) return false;
        AccessibilityNodeInfo cur = node;
        for (int i = 0; i < 4; i++) {
            if (cur.isClickable() && cur.isEnabled()) {
                boolean res = cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                Log.d(TAG, "Clicked ancestor node: " + cur.getClassName() + " -> " + res);
                return res;
            }
            AccessibilityNodeInfo parent = cur.getParent();
            if (parent == null) break;
            cur = parent;
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /** Presses the row that was asked for, if the menu on screen has it. */
    private boolean pressInPowerMenu() {
        for (AccessibilityNodeInfo root : powerMenuRoots()) if (selectPowerAction(root, 0)) return true;
        return false;
    }

    /** What is on screen that may be the menu; some makers show theirs in a system window that is not the active one. */
    private List<AccessibilityNodeInfo> powerMenuRoots() {
        List<AccessibilityNodeInfo> roots = new java.util.ArrayList<>();
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && mayBePowerMenu(active.getPackageName())) roots.add(active);
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    AccessibilityNodeInfo root = window == null ? null : window.getRoot();
                    if (root != null && mayBePowerMenu(root.getPackageName())) roots.add(root);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to inspect interactive power-menu windows", e);
        }
        return roots;
    }

    /** Dempo Home's own rows say "Mulai ulang TV" and "Matikan TV" too, and must never be pressed in the menu's place. */
    private boolean mayBePowerMenu(CharSequence pkg) {
        return pkg == null || !getPackageName().contentEquals(pkg) && !pkg.toString().equals(powerActionFrom);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            replaceUnwantedLauncher(event.getPackageName());
        }
        if (pendingPowerAction != POWER_ACTION_NONE) {
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && event.getPackageName() != null && mayBePowerMenu(event.getPackageName())) {
                if (!powerMenuSeen && pendingPowerAction == POWER_ACTION_OFF) {
                    homeHandler.postDelayed(menuWithoutOff, POWER_MENU_ROWS_MS);
                }
                powerMenuSeen = true;
            }
            if (pressInPowerMenu()) return;
        }
        if (!isProcessingForceStop || targetForceStopPackage == null) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        try {
            // Step 1: Check for "OK" confirmation button (if dialog is visible)
            List<AccessibilityNodeInfo> okNodes = root.findAccessibilityNodeInfosByText("OK");
            if (okNodes.isEmpty()) {
                okNodes = root.findAccessibilityNodeInfosByViewId("com.android.tv.settings:id/guidedactions_item_title");
            }
            if (okNodes.isEmpty()) {
                okNodes = root.findAccessibilityNodeInfosByViewId("android:id/button1");
            }

            for (AccessibilityNodeInfo ok : okNodes) {
                CharSequence text = ok.getText();
                if (text != null && text.toString().equalsIgnoreCase("OK")) {
                    Log.i(TAG, "Confirming Force Stop OK for: " + targetForceStopPackage);
                    clickNodeOrAncestor(ok);
                    isProcessingForceStop = false;
                    isWaitingForConfirmDialog = false;
                    targetForceStopPackage = null;
                    forceStopHandler.removeCallbacksAndMessages(null);
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    forceStopHandler.postDelayed(this::processNextForceStop, 80);
                    return;
                }
            }

            if (isWaitingForConfirmDialog) return;

            // Step 2: Check for "Force stop" / "Paksa henti" button
            List<AccessibilityNodeInfo> forceStopButtons = root.findAccessibilityNodeInfosByText("Force stop");
            if (forceStopButtons.isEmpty()) {
                forceStopButtons = root.findAccessibilityNodeInfosByText("Paksa henti");
            }
            if (forceStopButtons.isEmpty()) {
                forceStopButtons = root.findAccessibilityNodeInfosByViewId("com.android.tv.settings:id/force_stop");
            }
            if (forceStopButtons.isEmpty()) {
                forceStopButtons = root.findAccessibilityNodeInfosByViewId("com.android.settings:id/force_stop_button");
            }

            for (AccessibilityNodeInfo btn : forceStopButtons) {
                CharSequence text = btn.getText();
                String t = text != null ? text.toString().toLowerCase(Locale.ROOT) : "";
                if (t.contains("force stop") || t.contains("paksa henti")) {
                    if (btn.isEnabled()) {
                        Log.i(TAG, "Clicking Force Stop button for: " + targetForceStopPackage);
                        isWaitingForConfirmDialog = true;
                        clickNodeOrAncestor(btn);
                        return;
                    } else {
                        // Already force stopped
                        Log.i(TAG, "Force Stop button already disabled for: " + targetForceStopPackage);
                        isProcessingForceStop = false;
                        isWaitingForConfirmDialog = false;
                        targetForceStopPackage = null;
                        forceStopHandler.removeCallbacksAndMessages(null);
                        performGlobalAction(GLOBAL_ACTION_BACK);
                        forceStopHandler.postDelayed(this::processNextForceStop, 80);
                        return;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error during accessibility force stop", e);
        }
    }

    private boolean isHomeLongPressed = false;
    private boolean secondHomeTapInProgress = false;
    private final HomeKeyPressTracker homePressTracker = new HomeKeyPressTracker();
    private Runnable pendingSingleHomeAction;

    private final Runnable longPressHomeRunnable = new Runnable() {
        @Override
        public void run() {
            isHomeLongPressed = true;
            secondHomeTapInProgress = false;
            homePressTracker.cancel();
            cancelPendingSingleHomeAction();
            perform(HomeChoice.hold(HomeKeyService.this));
        }
    };

    private void cancelPendingSingleHomeAction() {
        if (pendingSingleHomeAction != null) {
            homeHandler.removeCallbacks(pendingSingleHomeAction);
            pendingSingleHomeAction = null;
        }
    }

    private void schedulePendingSingleHomeAction(long delayMs) {
        cancelPendingSingleHomeAction();
        pendingSingleHomeAction = () -> {
            pendingSingleHomeAction = null;
            long now = SystemClock.uptimeMillis();
            if (homePressTracker.consumeExpiredSingle(now)) {
                performSingleHomeAction();
            } else if (homePressTracker.hasPendingPress()) {
                schedulePendingSingleHomeAction(homePressTracker.remainingSingleDelay(now));
            }
        };
        homeHandler.postDelayed(pendingSingleHomeAction, Math.max(1L, delayMs));
    }

    private void performSingleHomeAction() {
        // The guided setup is waiting for this press to prove the Home button works: it stays on screen.
        if (SetupActivity.catchHomeTest(this)) return;
        if (RecentAppsActivity.isForeground()) {
            RecentAppsActivity.dismissFromGlobal();
            return;
        }
        try {
            // ACTION_MAIN with Intent.CATEGORY_HOME, for the launcher the person chose.
            startActivity(HomeChoice.openLauncher(this));
        } catch (Exception e) {
            Log.w(TAG, "Failed to return to Home after a single press", e);
        }
    }

    private void performDoubleHomeAction() {
        if (RecentAppsActivity.isForeground()) {
            RecentAppsActivity.triggerCloseAllFromGlobal();
            return;
        }
        perform(HomeChoice.doublePress(this));
    }

    /** One of the actions a person can give to a double press or a hold. */
    private void perform(String action) {
        Log.i(TAG, "Home button action: " + action);
        switch (action) {
            case HomeChoice.LAUNCHER_SETTINGS:
                openSettingsPopupGlobal();
                break;
            case HomeChoice.RECENT_APPS:
                openRecentApps();
                break;
            case HomeChoice.ANDROID_SETTINGS:
                openAndroidSettings();
                break;
            case HomeChoice.SLEEP:
                TvPower.sleep(this);
                break;
            default:
                break;
        }
    }

    private void openAndroidSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "Android settings unavailable", unavailable);
        }
    }

    private long replacedAt;
    private int replacedInARow;

    /**
     * Some TVs show their own launcher after waking up, or whatever Android's choice says. Put the
     * chosen one in front, but never fight a TV that keeps bringing its own back.
     */
    private void replaceUnwantedLauncher(CharSequence front) {
        if (front == null || !HomeChoice.replacesStock(this)
                || !HomeChoice.isUnwanted(front.toString(), HomeChoice.systemPackage(this), HomeChoice.launcher(this))) return;
        long now = SystemClock.uptimeMillis();
        if (now - replacedAt < 1000) return;
        replacedInARow = now - replacedAt < 5000 ? replacedInARow + 1 : 1;
        replacedAt = now;
        if (replacedInARow > 3) return;
        performSingleHomeAction();
    }

    private void openRecentApps() {
        Intent recentApps = new Intent(this, RecentAppsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(recentApps);
        } catch (Exception e) {
            Log.w(TAG, "Failed to open Recent Apps after a double Home press", e);
        }
    }

    public static void openSettingsPopupGlobal() {
        if (instance == null) return;
        if (MainActivity.isForeground()) {
            MainActivity.openSettingsFromGlobal();
        } else {
            Intent intent = new Intent(instance, MainActivity.class)
                    .putExtra("open_settings", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                instance.startActivity(intent);
            } catch (Exception e) {
                Log.w(TAG, "Failed to launch MainActivity for settings", e);
            }
        }
    }

    private boolean isSettingsKey(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_SETTINGS) return true;
        for (int code : settingsScancodes) if (event.getScanCode() == code) return true;
        return false;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        // The guided setup keeps the remote until it is finished: only its own keys work.
        if (SetupActivity.keepsRemoteFrom(event)) {
            onInterrupt();
            isHomeLongPressed = false;
            boolean home = event.getKeyCode() == KeyEvent.KEYCODE_HOME || event.getKeyCode() == KeyEvent.KEYCODE_ALL_APPS;
            if (home && event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) SetupActivity.catchHomeTest(this);
            return true;
        }

        if (isSettingsKey(event)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                homeHandler.removeCallbacks(longPressHomeRunnable);
                cancelPendingSingleHomeAction();
                homePressTracker.cancel();
                secondHomeTapInProgress = false;
                isHomeLongPressed = false;
            }
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) openAndroidSettings();
            return true;
        }

        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_APP_SWITCH) {
            return true; // Live apps disabled per request; double Home remains the supported Recent Apps gesture.
        }
        if (keyCode != KeyEvent.KEYCODE_ALL_APPS && keyCode != KeyEvent.KEYCODE_HOME) return false;

        long now = SystemClock.uptimeMillis();
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.isLongPress() || (event.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0 || event.getRepeatCount() > 0) {
                if (!isHomeLongPressed) {
                    isHomeLongPressed = true;
                    secondHomeTapInProgress = false;
                    homeHandler.removeCallbacks(longPressHomeRunnable);
                    homePressTracker.cancel();
                    cancelPendingSingleHomeAction();
                    perform(HomeChoice.hold(this));
                }
                return true;
            }
            if (event.getRepeatCount() == 0) {
                isHomeLongPressed = false;
                homeHandler.removeCallbacks(longPressHomeRunnable);
                secondHomeTapInProgress = homePressTracker.isSecondPressCandidate(now);
                if (secondHomeTapInProgress) {
                    // Hold the first single-press action until this candidate is released or long-pressed.
                    cancelPendingSingleHomeAction();
                }
                homeHandler.postDelayed(longPressHomeRunnable, 450);
            }
            return true;
        }

        if (event.getAction() == KeyEvent.ACTION_UP) {
            homeHandler.removeCallbacks(longPressHomeRunnable);
            if (isHomeLongPressed) {
                isHomeLongPressed = false;
                secondHomeTapInProgress = false;
                homePressTracker.cancel();
                cancelPendingSingleHomeAction();
                return true;
            }
            if (event.isCanceled()) {
                if (secondHomeTapInProgress) {
                    secondHomeTapInProgress = false;
                    schedulePendingSingleHomeAction(homePressTracker.remainingSingleDelay(now));
                }
                return true;
            }

            secondHomeTapInProgress = false;
            if (HomeChoice.NOTHING.equals(HomeChoice.doublePress(this)) && !RecentAppsActivity.isForeground()) {
                // No second press to wait for: Home answers at once.
                homePressTracker.cancel();
                cancelPendingSingleHomeAction();
                performSingleHomeAction();
                return true;
            }
            HomeKeyPressTracker.ReleaseResult result = homePressTracker.registerShortRelease(now);
            if (result == HomeKeyPressTracker.ReleaseResult.DOUBLE_PRESS) {
                cancelPendingSingleHomeAction();
                performDoubleHomeAction();
            } else {
                if (result == HomeKeyPressTracker.ReleaseResult.EXPIRED_SINGLE_AND_PENDING) {
                    // The previous press exceeded the double-press window; resolve it before queuing this one.
                    performSingleHomeAction();
                }
                schedulePendingSingleHomeAction(HomeKeyPressTracker.SINGLE_PRESS_DELAY_MS);
            }
            return true;
        }
        return true;
    }
    @Override
    public void onInterrupt() {
        homeHandler.removeCallbacks(longPressHomeRunnable);
        cancelPendingSingleHomeAction();
        homePressTracker.cancel();
        secondHomeTapInProgress = false;
    }
}
