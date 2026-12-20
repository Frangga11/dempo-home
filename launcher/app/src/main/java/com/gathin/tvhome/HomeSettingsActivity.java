package com.gathin.tvhome;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Where the main launcher is chosen. Android's own list of launchers has no background of its own on
 * many TVs, so it would be drawn straight over Home and its popups; this screen is the plain surface
 * behind it. It closes by itself when the person comes back.
 */
public class HomeSettingsActivity extends Activity {
    /** Ask Android to make Dempo Home the main launcher, before falling back to the list. */
    static final String EXTRA_ASK = "ask_for_home";
    private static final int REQUEST_ROLE = 1;
    private static final int REQUEST_LIST = 2;
    /** Android answers by itself, without showing anything, when it was told not to ask again. */
    private static final long UNSEEN_MS = 700;

    private long askedAt;
    /** Something of Android's has been in front of this screen. */
    private boolean covered;

    static Intent intent(Context context, boolean ask) {
        return new Intent(Settings.ACTION_HOME_SETTINGS)
                .setClass(context, HomeSettingsActivity.class)
                .putExtra(EXTRA_ASK, ask);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return; // Android's screen is already in front; onResume closes this one.
        if (getIntent().getBooleanExtra(EXTRA_ASK, false) && ask()) return;
        openList();
    }

    private boolean ask() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        Intent request = roleRequest();
        if (request == null) return false;
        try {
            askedAt = SystemClock.uptimeMillis();
            startActivityForResult(request, REQUEST_ROLE);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private Intent roleRequest() {
        RoleManager roles = getSystemService(RoleManager.class);
        if (roles == null || !roles.isRoleAvailable(RoleManager.ROLE_HOME)
                || roles.isRoleHeld(RoleManager.ROLE_HOME)) return null;
        return roles.createRequestRoleIntent(RoleManager.ROLE_HOME);
    }

    private void openList() {
        covered = false;
        for (String action : new String[]{Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS}) {
            try {
                startActivityForResult(new Intent(action), REQUEST_LIST);
                TvFeedback.show(this, R.string.home_settings_help, Toast.LENGTH_LONG);
                return;
            } catch (RuntimeException unavailable) {
                // Try the next screen this firmware may have.
            }
        }
        TvFeedback.show(this, R.string.home_picker_unavailable, Toast.LENGTH_LONG);
        finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_ROLE && result != RESULT_OK
                && SystemClock.uptimeMillis() - askedAt < UNSEEN_MS) openList();
    }

    @Override
    protected void onPause() {
        super.onPause();
        covered = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!covered || isFinishing()) return;
        finish();
        // Android records the choice a moment after its screen closes.
        Context app = LocaleContext.wrap(getApplicationContext());
        new Handler(Looper.getMainLooper()).postDelayed(() -> TvFeedback.show(app,
                app.getString(R.string.main_launcher_now, HomeChoice.systemLabel(app)), Toast.LENGTH_LONG), 500);
    }
}
