package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Dempo Home's own standby screen over Home: opening and closing it, its photos, night colours, preview and widget
 * editor. Split out of MainActivity; behaviour unchanged. When it opens by itself is StandbyCoordinator's business,
 * and Android's screensaver is ClockDream's. Whether it is open stays in Home, which asks at every key.
 */
final class HomeStandby {
    private final MainActivity home;
    private View screensaverView;
    String standbyPhotoUriShown = "";
    private String standbyPhotoUriLoading = "";
    private final Runnable standbyPhotoTick = new Runnable() {
        @Override public void run() {
            if (home.screensaverActive) {
                updateNightstandPhoto();
                home.handler.postDelayed(this, StandbyPhotoStore.ROTATION_INTERVAL_MS);
            }
        }
    };

    HomeStandby(MainActivity home) {
        this.home = home;
    }

    boolean setStandbyPhotoMode(boolean enabled) {
        if (enabled && home.getStandbyPhotoCount() == 0) {
            TvFeedback.show(home, R.string.standby_photo_required, Toast.LENGTH_LONG);
            return false;
        }
        if (!StandbyPhotoStore.setPhotoMode(home, enabled)) {
            TvFeedback.show(home, R.string.standby_mode_save_failed, Toast.LENGTH_LONG);
            return false;        }
        standbyPhotoUriShown = "";        updateNightstandScreensaver();
        TvFeedback.show(home, enabled ? R.string.standby_photo_mode_enabled : R.string.standby_clock_mode_enabled, Toast.LENGTH_SHORT);
        return true;
    }

    void clearStandbyPhotos() {
        List<Uri> selectedUris = StandbyPhotoStore.clearCollectionAndMode(home);
        if (selectedUris == null) {
            TvFeedback.show(home, R.string.standby_clear_failed, Toast.LENGTH_LONG);
            return;
        }
        for (Uri uri : selectedUris) {
            // Managed QR photos are file:// URIs and their files were removed by the store.
            if ("file".equalsIgnoreCase(uri.getScheme())) continue;
            try {
                home.getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }
        standbyPhotoUriShown = "";
        updateNightstandScreensaver();
        TvFeedback.show(home, R.string.standby_list_cleared, Toast.LENGTH_SHORT);
    }

    private void applyStandbyPanelPreferences() {
        if (screensaverView == null) return;
        View content = screensaverView.findViewById(R.id.nightstandContent);
        if (content == null) return;
        android.content.SharedPreferences prefs = home.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE);
        String widgetLayout = prefs.getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE);
        if (content.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) content.getLayoutParams();
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.leftMargin = 0;
            lp.topMargin = 0;
            lp.rightMargin = 0;
            lp.bottomMargin = 0;
            content.setLayoutParams(lp);
        }
        // The layout controller changes only the widget composition. The same live TextViews
        // remain bound to PrayerTimes and WeatherAirQuality; Compact restores the original tree.
        StandbyWidgetLayoutController.apply(home, (LinearLayout) content, home.density, widgetLayout);
        // Where it was saved, or where its shape belongs (Linear low in the middle, Column at the right).
        if (content.getParent() != null) {
            StandbyWidgetLayoutController.placeSettled(content, prefs, widgetLayout, home.density);
        }
    }

    void showStandbyPreviewWindow() {
        if (home.isFinishing() || home.isDestroyed()) return;
        if (!home.screensaverActive) showNightstandScreensaver();
        if (screensaverView == null || !(screensaverView.getParent() instanceof ViewGroup)) return;
        StandbyPreviewWindow.show(home, screensaverView, this::dismissScreensaver);
    }

    void showStandbyWidgetEditor() {
        if (home.isFinishing() || home.isDestroyed()) return;
        if (!home.screensaverActive) showNightstandScreensaver();
        if (screensaverView == null) return;
        View content = screensaverView.findViewById(R.id.nightstandContent);
        if (content == null) return;
        StandbyWidgetEditor.show(home, (FrameLayout) screensaverView, content, home.density,
                () -> applyStandbyPanelPreferences(), this::dismissScreensaver);
    }

    /** Refreshes only the manually opened in-launcher nightstand; Android owns idle transitions. */
    void refreshManualNightstand() {
        if (home.screensaverActive && screensaverView != null && !home.isFinishing() && !home.isDestroyed()) {
            updateNightstandScreensaver();
        }
    }

    void showNightstandScreensaver() {
        if (home.screensaverActive || home.isFinishing() || home.isDestroyed()) return;
        if (home.wallpaperFullscreen) {
            home.setWallpaperFullscreen(false);
        }
        home.screensaverActive = true;
        if (home.standbyCoordinator != null) home.standbyCoordinator.onManualStandbyStarted();
        home.updateHomeTabIndicator();
        if (screensaverView == null) {
            screensaverView = home.getLayoutInflater().inflate(R.layout.view_nightstand, home.root, false);
            screensaverView.setFocusable(true);
            screensaverView.setFocusableInTouchMode(true);
            screensaverView.setOnClickListener(v -> dismissScreensaver());
            screensaverView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                        || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                        || keyCode == KeyEvent.KEYCODE_DPAD_UP
                        || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    dismissScreensaver();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                    dismissScreensaver();
                    return true;
                }
                return false;
            });
            home.root.addView(screensaverView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        applyStandbyPanelPreferences();
        updateNightstandScreensaver();
        home.handler.removeCallbacks(standbyPhotoTick);
        home.handler.postDelayed(standbyPhotoTick, StandbyPhotoStore.ROTATION_INTERVAL_MS);

        screensaverView.setVisibility(View.VISIBLE);
        screensaverView.setAlpha(0f);
        screensaverView.animate().alpha(1f).setDuration(500).start();
        screensaverView.requestFocus();
        android.util.Log.i("TvHome", "Nightstand screensaver activated");
    }

    void updateNightstandScreensaver() {
        if (screensaverView == null) return;
        updateNightstandPhoto();
        TextView hijri = screensaverView.findViewById(R.id.nightstandHijri);
        if (hijri != null) hijri.setText("🌙 " + PrayerTimes.getHijriDate(home));

        TextView prayer = screensaverView.findViewById(R.id.nightstandPrayer);
        if (prayer != null) prayer.setText("🕌 " + PrayerTimes.getNextPrayerSummary(home));

        // Preserve the persisted widget position. Refreshing clock/prayer metrics must
        // never force the dashboard back to the origin or interrupt an active editor.

        // iPhone StandBy Wind Down Mode: 10:00 PM (22:00) to 6:00 AM (06:00) -> Red Monochrome
        java.util.Calendar cal = PrayerTimes.calendar(home);
        int hour = cal.get(java.util.Calendar.HOUR_OF_DAY);
        boolean isNightMode = (hour >= 22 || hour < 6);
        StandbyDashboardBinder.updateMetrics(home, screensaverView, isNightMode);

        TextView clock = screensaverView.findViewById(R.id.nightstandClock);
        TextView ampm = screensaverView.findViewById(R.id.nightstandAmPm);
        TextView date = screensaverView.findViewById(R.id.nightstandDate);
        TextView hint = screensaverView.findViewById(R.id.nightstandHint);

        if (isNightMode) {
            int red = 0xFFFF453A;
            if (clock != null) clock.setTextColor(red);
            if (ampm != null) ampm.setTextColor(0xCCFF453A);
            if (date != null) date.setTextColor(0xE6FF453A);
            if (hijri != null) hijri.setTextColor(0xE6FF453A);
            if (prayer != null) {
                prayer.setTextColor(red);
                android.graphics.drawable.GradientDrawable redPill = new android.graphics.drawable.GradientDrawable();
                redPill.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                redPill.setColor(0x26FF453A);
                redPill.setStroke((int) (1 * home.density), 0x59FF453A);
                redPill.setCornerRadius(21 * home.density);
                prayer.setBackground(redPill);
            }
            if (hint != null) hint.setTextColor(0x55FF453A);
        } else {
            if (clock != null) clock.setTextColor(0xFF172334);
            if (ampm != null) ampm.setTextColor(0xCC475569);
            if (date != null) date.setTextColor(0xFF475569);
            if (hijri != null) hijri.setTextColor(TvUiTokens.TEXT_SECONDARY);
            if (prayer != null) {
                prayer.setTextColor(0xFF172334);
                prayer.setBackgroundResource(R.drawable.bg_standby_metric);
            }
            if (hint != null) hint.setTextColor(0x66475569);
        }
        String widgetLayout = home.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE)
                .getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE);
        StandbyWidgetLayoutController.refreshPalette(screensaverView, widgetLayout, home.density);
    }

    private void updateNightstandPhoto() {
        if (screensaverView == null) return;
        ImageView photo = screensaverView.findViewById(R.id.nightstandPhoto);
        View scrim = screensaverView.findViewById(R.id.nightstandPhotoScrim);
        if (photo == null || scrim == null) return;

        List<Uri> uris = StandbyPhotoStore.getUris(home);
        if (!StandbyPhotoStore.isPhotoMode(home) || uris.isEmpty()) {
            photo.setImageDrawable(null);
            photo.setVisibility(View.GONE);
            scrim.setVisibility(View.GONE);
            standbyPhotoUriShown = "";
            return;
        }

        int index = StandbyPhotoStore.getCurrentPhotoIndex(uris.size());
        if (index < 0 || index >= uris.size()) return;
        Uri uri = uris.get(index);
        photo.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        final String requestedUri = uri.toString();
        boolean imageMissing = photo.getDrawable() == null;
        if (!requestedUri.equals(standbyPhotoUriShown)) {
            standbyPhotoUriShown = requestedUri;
            photo.setImageDrawable(null);
            imageMissing = true;
        }
        if (imageMissing && !requestedUri.equals(standbyPhotoUriLoading)) {
            standbyPhotoUriLoading = requestedUri;
            StandbyPhotoStore.loadBitmapAsync(home, uri, bitmap -> {
                if (requestedUri.equals(standbyPhotoUriLoading)) standbyPhotoUriLoading = "";
                // The editor/preview may be dismissed while decoding. Keep the successfully
                // decoded image on the retained standby view so the next opening is not blank.
                boolean stillCurrent = screensaverView != null
                        && photo.getParent() != null
                        && StandbyPhotoStore.isPhotoMode(home)
                        && requestedUri.equals(standbyPhotoUriShown);
                if (bitmap == null) {
                    if (stillCurrent) {
                        standbyPhotoUriShown = "";
                        photo.setImageDrawable(null);
                        photo.setVisibility(View.GONE);
                        scrim.setVisibility(View.GONE);
                        android.util.Log.w("TvHome.StandBy", "Skipping unreadable StandBy photo: " + uri);
                    }
                    return;
                }
                if (!stillCurrent) {
                    bitmap.recycle();
                    return;
                }
                photo.setImageBitmap(bitmap);
                photo.setVisibility(View.VISIBLE);
                scrim.setVisibility(View.VISIBLE);
            });
        }
    }

    void dismissScreensaver() {
        if (!home.screensaverActive || screensaverView == null) return;
        home.screensaverActive = false;
        if (home.standbyCoordinator != null) home.standbyCoordinator.onManualStandbyDismissed();
        home.updateHomeTabIndicator();
        home.handler.removeCallbacks(standbyPhotoTick);
        screensaverView.animate().alpha(0f).setDuration(350).withEndAction(() -> {
            if (!home.screensaverActive && screensaverView != null) {
                screensaverView.setVisibility(View.GONE);
            }
        }).start();
        android.util.Log.i("TvHome", "Nightstand screensaver dismissed");
    }
}
