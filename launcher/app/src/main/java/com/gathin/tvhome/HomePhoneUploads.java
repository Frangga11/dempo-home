package com.gathin.tvhome;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.gathin.tvhome.qrcode.QrBitmapUtil;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * What the phone sends to this TV - wallpapers, standby photos, a profile photo, family members, a settings backup -
 * and the list of the user's own wallpapers. One QR popup and one server at a time. Split out of MainActivity;
 * behaviour unchanged. Home keeps one of these for as long as it lives and stops the server when it closes.
 */
final class HomePhoneUploads {
    private final MainActivity home;
    private Dialog qrUploadDialog;
    private WallpaperUploadServer uploadServer;
    private AvatarUploadServer avatarUploadServer;
    private SettingsBackupServer settingsBackupServer;
    private FamilyFormServer familyFormServer;
    private ImageView qrImageView;
    private TextView qrStatusText;
    private TextView qrUrlText;
    /** Latest-request token: a preview decoded for an older upload or a closed popup is dropped. */
    final java.util.concurrent.atomic.AtomicLong wallpaperThumbnailGeneration = new java.util.concurrent.atomic.AtomicLong();

    HomePhoneUploads(MainActivity home) {
        this.home = home;
    }

    /** The QR popup is on screen. */
    boolean isShowing() {
        return qrUploadDialog != null && qrUploadDialog.isShowing();
    }

    /** Stops whichever phone server (wallpaper, standby, avatar or settings backup) is running. */
    void stopPhoneServers() {
        if (uploadServer != null) {
            uploadServer.stop();
            uploadServer = null;
        }
        if (avatarUploadServer != null) {
            avatarUploadServer.stop();
            avatarUploadServer = null;
        }
        if (settingsBackupServer != null) {
            settingsBackupServer.stop();
            settingsBackupServer = null;
        }
        if (familyFormServer != null) {
            familyFormServer.stop();
            familyFormServer = null;
        }
    }

    /** Loads the QR-upload preview off the UI thread and discards it if the dialog/request is stale. */
    private void queueWallpaperThumbnail(File file) {
        final ImageView target = qrImageView;
        if (file == null || target == null) return;
        final long generation = wallpaperThumbnailGeneration.incrementAndGet();
        try {
            home.wallDecoder.execute(() -> {
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperThumbnailGeneration.get()) return;
                android.graphics.Bitmap thumb = home.decodeWallpaper(file);
                if (thumb == null) return;
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperThumbnailGeneration.get()) {
                    if (!thumb.isRecycled()) thumb.recycle();
                    return;
                }
                boolean posted = home.handler.post(() -> {
                    if (home.isDestroyed() || generation != wallpaperThumbnailGeneration.get()
                            || qrImageView != target || qrUploadDialog == null || !qrUploadDialog.isShowing()) {
                        if (!thumb.isRecycled()) thumb.recycle();
                        return;
                    }
                    target.setImageBitmap(thumb);
                    target.setScaleType(ImageView.ScaleType.CENTER_CROP);
                });
                if (!posted && !thumb.isRecycled()) thumb.recycle();
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            android.util.Log.d("TvHome", "Wallpaper preview skipped because Home is shutting down");
        }
    }

    void showSettingsBackupQrDialog() {
        if (home.isFinishing() || home.isDestroyed()) return;
        if (ChildModeManager.isDefaultPin(home)) {
            openSettingsBackupQr();
            return;
        }
        ChildModeManager.promptPin(home, home.getString(R.string.verify_parent_pin_title),
                home.getString(R.string.backup_pin_subtitle), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() { openSettingsBackupQr(); }
                    @Override public void onCancelled() { }
                });
    }

    private void openSettingsBackupQr() {
        if (home.isFinishing() || home.isDestroyed()) return;
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        stopPhoneServers();
        String ip = LocalNetworkAddress.getActiveLanIpv4(home);
        if (ip == null || "127.0.0.1".equals(ip)) {
            TvFeedback.show(home, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        settingsBackupServer = new SettingsBackupServer(home, home.getAppVersionName(), settings -> home.runOnUiThread(() -> {
            if (home.isFinishing() || home.isDestroyed()) return;
            if (qrStatusText != null) {
                qrStatusText.setText(R.string.backup_restored_tv);
                qrStatusText.setTextColor(0xFF4ADE80);
            }
            TvFeedback.show(home, R.string.backup_restored_tv, Toast.LENGTH_LONG);
            // Every setting is read again from the restored files: start Dempo Home afresh.
            home.handler.postDelayed(() -> {
                Intent restart = Intent.makeRestartActivityTask(new android.content.ComponentName(home, MainActivity.class));
                home.startActivity(restart);
                Runtime.getRuntime().exit(0);
            }, 1800);
        }));
        if (!settingsBackupServer.start()) {
            settingsBackupServer = null;
            TvFeedback.show(home, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        showPhoneUploadQrDialog(home.getString(R.string.backup_qr_title), home.getString(R.string.backup_qr_instructions),
                settingsBackupServer.getUrl());
    }

    /**
     * The phone's page for a family member, on the home network: a new one ({@code memberId} null) or one to
     * change. {@code onSaved} runs on the main thread after each save.
     */
    void showFamilyQrDialog(String memberId, Runnable onSaved) {
        if (home.isFinishing() || home.isDestroyed()) return;
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        stopPhoneServers();
        String ip = LocalNetworkAddress.getActiveLanIpv4(home);
        if (ip == null || "127.0.0.1".equals(ip)) {
            TvFeedback.show(home, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        familyFormServer = new FamilyFormServer(home, memberId, member -> home.runOnUiThread(() -> {
            if (home.isFinishing() || home.isDestroyed()) return;
            if (qrStatusText != null) {
                qrStatusText.setText(home.getString(R.string.family_saved_tv, member.name));
                qrStatusText.setTextColor(0xFF4ADE80);
            }
            TvFeedback.show(home, home.getString(R.string.family_saved_tv, member.name), Toast.LENGTH_LONG);
            if (onSaved != null) onSaved.run();
        }));
        if (!familyFormServer.start()) {
            familyFormServer = null;
            TvFeedback.show(home, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        showPhoneUploadQrDialog(home.getString(memberId == null ? R.string.family_qr_title_add : R.string.family_qr_title_edit),
                home.getString(R.string.family_qr_instructions), familyFormServer.getUrl());
    }

    /** Starts a short-lived, profile-scoped QR upload session for exactly one avatar photo. */
    void showAvatarUploadQrDialog(String profileId, Runnable onUpdated) {
        if (profileId == null || profileId.trim().isEmpty() || home.isFinishing() || home.isDestroyed()) return;
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        stopPhoneServers();

        String ip = AvatarUploadServer.getLocalIpAddress(home);
        if (ip == null || "127.0.0.1".equals(ip)) {
            TvFeedback.show(home, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }

        avatarUploadServer = new AvatarUploadServer(home, profileId, file -> {
            if (home.isFinishing() || home.isDestroyed()) return false;
            boolean saved = ProfileManager.replaceCustomAvatar(home, profileId, file);
            if (saved) home.runOnUiThread(() -> {
                if (home.isFinishing() || home.isDestroyed()) return;
                home.updateTopBarUserIcon();
                if (onUpdated != null) onUpdated.run();
                if (qrStatusText != null) {
                    qrStatusText.setText(R.string.avatar_photo_updated);
                    qrStatusText.setTextColor(0xFF4ADE80);
                }
                if (qrUrlText != null) qrUrlText.setText(R.string.avatar_photo_saved);
                TvFeedback.show(home, R.string.avatar_photo_replaced, Toast.LENGTH_LONG);
            });
            return saved;
        });

        if (!avatarUploadServer.start()) {
            avatarUploadServer = null;
            TvFeedback.show(home, R.string.avatar_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        showPhoneUploadQrDialog(home.getString(R.string.avatar_qr_title),
                home.getString(R.string.avatar_qr_instructions),
                avatarUploadServer.getUrl());
    }

    void showWallpaperUploadQrDialog() {
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        stopPhoneServers();

        String localIp = WallpaperUploadServer.getLocalIpAddress(home);
        if (localIp == null || "127.0.0.1".equals(localIp)) {
            TvFeedback.show(home, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        uploadServer = new WallpaperUploadServer(home, 8080, createUploadListener());
        if (!uploadServer.start()) {
            uploadServer = null;
            TvFeedback.show(home, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        String uploadUrl = "http://" + uploadServer.getBoundIpAddress() + ":" + uploadServer.getPort() + uploadServer.getWallpaperPath();
        showPhoneUploadQrDialog(home.getString(R.string.wallpaper_qr_title),
                home.getString(R.string.wallpaper_qr_instructions),
                uploadUrl);
    }

    void showStandbyUploadQrDialog() {
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        stopPhoneServers();

        String localIp = WallpaperUploadServer.getLocalIpAddress(home);
        if (localIp == null || "127.0.0.1".equals(localIp)) {
            TvFeedback.show(home, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        WallpaperUploadServer.UploadListener listener = new WallpaperUploadServer.UploadListener() {
            @Override public void onUploaded(File imageFile) {
                // Wallpaper uploads are intentionally not handled by the StandBy endpoint.
            }
            @Override public void onStandbyUploaded(File imageFile) {
                onStandbyPhotoUploaded(imageFile);
            }
        };
        uploadServer = new WallpaperUploadServer(home, 8080, listener, true);
        if (!uploadServer.start()) {
            uploadServer = null;
            TvFeedback.show(home, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        String uploadUrl = "http://" + uploadServer.getBoundIpAddress() + ":" + uploadServer.getPort() + uploadServer.getStandbyPath();
        showPhoneUploadQrDialog(home.getString(R.string.standby_qr_title),
                home.getString(R.string.standby_qr_instructions),
                uploadUrl);
    }

    void showPhoneUploadQrDialog(String titleText, String subtitleText, String uploadUrl) {
        Bitmap qrBmp = QrBitmapUtil.createQrBitmap(uploadUrl, Math.round(260 * home.density));
        if (qrBmp == null) {
            stopPhoneServers();
            TvFeedback.show(home, R.string.qr_create_failed, Toast.LENGTH_LONG);
            return;
        }

        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_upload, titleText, null);
        Typeface font = home.getResources().getFont(R.font.inter);
        LinearLayout columns = new LinearLayout(home);
        columns.setGravity(Gravity.CENTER_VERTICAL);

        qrImageView = new ImageView(home);
        qrImageView.setImageBitmap(qrBmp);
        qrImageView.setBackgroundColor(0xFFFFFFFF);
        int quietZone = Math.round(12 * home.density);
        qrImageView.setPadding(quietZone, quietZone, quietZone, quietZone);
        int qrSize = Math.round(200 * home.density);
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(qrSize, qrSize);
        qrLp.setMarginEnd(Math.round(24 * home.density));
        columns.addView(qrImageView, qrLp);

        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView steps = qrLine(font, subtitleText, TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_SECONDARY);
        words.addView(steps);
        qrUrlText = qrLine(font, uploadUrl, TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_PRIMARY);
        qrUrlText.setTypeface(font, Typeface.BOLD);
        words.addView(qrUrlText);
        qrStatusText = qrLine(font, home.getString(R.string.qr_waiting_for_photo),
                TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.ACCENT_SECTION);
        words.addView(qrStatusText);
        columns.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.view(columns);
        sheet.primary(home.getString(R.string.close_label), sheet.dialog::dismiss);

        qrUploadDialog = sheet.dialog;
        final Dialog shownDialog = sheet.dialog;
        qrUploadDialog.setOnDismissListener(dialog -> {
            // Android reports a dismissal a moment later. If another QR sheet opened in the meantime,
            // the running server and the views belong to that sheet: leave them alone.
            if (qrUploadDialog != shownDialog) return;
            wallpaperThumbnailGeneration.incrementAndGet();
            stopPhoneServers();
            qrUploadDialog = null;
            qrImageView = null;
            qrStatusText = null;
            qrUrlText = null;
        });
        sheet.show(560);
    }

    private TextView qrLine(Typeface font, String text, float size, int color) {
        TextView line = new TextView(home);
        line.setText(text);
        line.setTextSize(size);
        line.setTextColor(color);
        line.setTypeface(font, Typeface.NORMAL);
        line.setLineSpacing(0, 1.25f);
        line.setPadding(0, 0, 0, Math.round(14 * home.density));
        return line;
    }

    private WallpaperUploadServer.UploadListener createUploadListener() {
        return new WallpaperUploadServer.UploadListener() {
            @Override
            public void onUploaded(File imageFile) {
                onCustomWallpaperUploaded(imageFile);
            }

            @Override
            public void onDeleted(File file) {
                onCustomWallpaperDeleted(file);
            }

            @Override
            public void onSelected(File file) {
                onCustomWallpaperSelected(file);
            }

            @Override
            public void onSlideshowMode() {
                onCustomWallpaperSlideshow();
            }

            @Override
            public void onCleared() {
                onCustomWallpaperCleared();
            }

            @Override
            public void onClearFailed() {
                onCustomWallpaperDeleteFailed();
            }
        };
    }

    private void onStandbyPhotoUploaded(File file) {
        home.runOnUiThread(() -> {
            if (file == null || !StandbyPhotoStore.getUris(home).contains(Uri.fromFile(file))) {
                if (file != null) file.delete();
                if (qrStatusText != null) qrStatusText.setText(R.string.standby_photo_save_failed);
                return;
            }
            home.standby.standbyPhotoUriShown = "";
            if (home.screensaverActive) home.updateNightstandScreensaver();
            int count = StandbyPhotoStore.getPhotoCount(home);
            if (qrStatusText != null) qrStatusText.setText(home.getString(R.string.standby_photo_saved_count, count));
            if (qrUrlText != null) qrUrlText.setText(home.getString(R.string.standby_collection_count, count, StandbyPhotoStore.MAX_PHOTO_COUNT));
        });
    }

    private void onCustomWallpaperUploaded(File file) {
        home.runOnUiThread(() -> {
            SoundEffects.playSelect();
            TvFeedback.show(home, R.string.wallpaper_uploaded_from_phone, Toast.LENGTH_LONG);

            home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                    .putString("active_category", "Custom")
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();

            if (home.heroShelf != null) {
                home.heroShelf.animate().cancel();
                home.heroShelf.setAlpha(0f);
                home.heroShelf.setVisibility(View.GONE);
            }
            File customDir = new File(home.getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            if (files != null && files.length > 0) {
                Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                home.wallpapers = new ArrayList<>(Arrays.asList(files));
            } else {
                home.wallpapers = Collections.singletonList(file);
            }

            home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().putInt("index", -1).apply();
            home.showNextWallpaper(true);

            if (qrStatusText != null) {
                qrStatusText.setText(R.string.wallpaper_upload_success);
                qrStatusText.setTextColor(0xFF4ADE80);
            }
            if (qrUrlText != null) {
                qrUrlText.setText(R.string.wallpaper_active_file);
                qrUrlText.setTextColor(0xFF4ADE80);
            }
            queueWallpaperThumbnail(file);

            home.handler.postDelayed(() -> {
                if (qrUploadDialog != null && qrUploadDialog.isShowing()) {
                    qrUploadDialog.dismiss();
                }
            }, 3000);
        });
    }

    private void onCustomWallpaperSelected(File file) {
        home.runOnUiThread(() -> {
            SoundEffects.playSelect();
            home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                    .putString("active_category", "Custom")
                    .putBoolean("custom_single_mode", true)
                    .putString("custom_single_file", file.getName())
                    .apply();

            if (home.heroShelf != null) {
                home.heroShelf.animate().cancel();
                home.heroShelf.setAlpha(0f);
                home.heroShelf.setVisibility(View.GONE);
            }
            home.wallpapers = Collections.singletonList(file);
            home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().putInt("index", -1).apply();
            home.showNextWallpaper(true);
            TvFeedback.show(home, home.getString(R.string.wallpaper_pinned), Toast.LENGTH_SHORT);
        });
    }

    private void onCustomWallpaperSlideshow() {
        home.runOnUiThread(() -> {
            SoundEffects.playSelect();
            home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                    .putString("active_category", "Custom")
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();

            if (home.heroShelf != null) {
                home.heroShelf.animate().cancel();
                home.heroShelf.setAlpha(0f);
                home.heroShelf.setVisibility(View.GONE);
            }

            File customDir = new File(home.getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            if (files != null && files.length > 0) {
                Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                home.wallpapers = new ArrayList<>(Arrays.asList(files));
                home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().putInt("index", -1).apply();
                home.showNextWallpaper(true);
                home.startWallpaperRotation();
                TvFeedback.show(home, home.getString(R.string.wallpaper_shuffle_enabled, files.length), Toast.LENGTH_SHORT);
            } else {
                home.switchWallpaperCategory("Natural");
            }
        });
    }

    private void onCustomWallpaperDeleted(File file) {
        home.runOnUiThread(() -> {
            String singleFile = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).getString("custom_single_file", null);
            if (singleFile != null && singleFile.equals(file.getName())) {
                home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                        .putBoolean("custom_single_mode", false)
                        .remove("custom_single_file")
                        .apply();
            }

            File customDir = new File(home.getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            String activeCat = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).getString("active_category", "Natural");

            if ("Custom".equalsIgnoreCase(activeCat)) {
                if (files != null && files.length > 0) {
                    Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                    home.wallpapers = new ArrayList<>(Arrays.asList(files));
                    home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().putInt("index", -1).apply();
                    home.showNextWallpaper(true);
                    TvFeedback.show(home, home.getString(R.string.wallpaper_deleted_remaining, files.length), Toast.LENGTH_SHORT);
                } else {
                    TvFeedback.show(home, R.string.wallpaper_all_deleted_default, Toast.LENGTH_SHORT);
                    home.switchWallpaperCategory("Natural");
                }
            } else {
                TvFeedback.show(home, R.string.wallpaper_removed_storage, Toast.LENGTH_SHORT);
            }
        });
    }

    /** Reconcile the active custom-wallpaper view when a bulk delete only partly succeeds. */
    private void onCustomWallpaperDeleteFailed() {
        home.runOnUiThread(() -> {
            android.content.SharedPreferences prefs = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
            prefs.edit().putBoolean("custom_single_mode", false).remove("custom_single_file").apply();

            String activeCat = prefs.getString("active_category", "Natural");
            if ("Custom".equalsIgnoreCase(activeCat)) {
                File customDir = new File(home.getFilesDir(), "custom_wallpapers");
                File[] remaining = customDir.listFiles(
                        (dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
                if (remaining == null) {
                    home.switchWallpaperCategory("Natural");
                } else if (remaining.length == 0) {
                    onCustomWallpaperCleared();
                    return;
                } else {
                    Arrays.sort(remaining, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                    home.wallpapers = new ArrayList<>(Arrays.asList(remaining));
                    if (home.heroShelf != null) {
                        home.heroShelf.animate().cancel();
                        home.heroShelf.setAlpha(0f);
                        home.heroShelf.setVisibility(View.GONE);
                    }
                    home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().putInt("index", -1).apply();
                    home.showNextWallpaper(true);
                }
            }
            TvFeedback.show(home, R.string.wallpaper_delete_failed, Toast.LENGTH_LONG);
        });
    }

    private void onCustomWallpaperCleared() {
        home.runOnUiThread(() -> {
            home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();

            String activeCat = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).getString("active_category", "Natural");
            if ("Custom".equalsIgnoreCase(activeCat)) {
                home.switchWallpaperCategory("Natural");
            }
            TvFeedback.show(home, R.string.wallpaper_all_uploaded_deleted, Toast.LENGTH_SHORT);
        });
    }

    void showCustomWallpaperManagerDialog(boolean returnToQuickControl) {
        File[] files = home.uploadedWallpapers();
        android.content.SharedPreferences prefs = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
        boolean ownActive = "Custom".equalsIgnoreCase(home.getActiveWallpaperCategory());
        boolean single = prefs.getBoolean("custom_single_mode", false);
        String singleFile = prefs.getString("custom_single_file", "");

        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_upload, home.getString(R.string.wallpaper_manage_title_card),
                files.length == 0 ? home.getString(R.string.wallpaper_manage_empty)
                        : home.getString(R.string.photo_count_value, files.length));
        if (returnToQuickControl) sheet.onBack(home::showWallpaperDialog);
        LinearLayout upload = sheet.row("photos.upload", R.drawable.ic_plus, home.getString(R.string.wallpaper_upload_title),
                home.getString(R.string.avatar_upload_qr_summary), null, () -> {
                    sheet.dialog.dismiss();
                    showWallpaperUploadQrDialog();
                });
        sheet.focus(upload);
        if (files.length == 0) {
            sheet.show(SettingsSheet.LIST_WIDTH_DP);
            return;
        }
        sheet.choice("photos.slideshow", R.drawable.ic_play, home.getString(R.string.wallpaper_slideshow_title),
                home.getString(R.string.wallpaper_slideshow_summary), ownActive && !single, this::onCustomWallpaperSlideshow);
        sheet.row("photos.delete-all", R.drawable.ic_trash, home.getString(R.string.standby_clear_title), null, null,
                () -> SettingsSheet.question(home, R.drawable.ic_trash, home.getString(R.string.delete_all_wallpapers_title),
                        home.getString(R.string.delete_all_wallpapers_message, files.length),
                        home.getString(R.string.standby_clear_confirm_action), () -> {
                            sheet.dialog.dismiss();
                            deleteAllUploadedWallpapers(files);
                        }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));

        sheet.section(home.getString(R.string.wallpaper_photos_section));
        SimpleDateFormat taken = new SimpleDateFormat("d MMM yyyy, HH:mm",
                Locale.forLanguageTag(AppLanguage.getLanguage(home)));
        List<ImageView> previews = new ArrayList<>();
        for (File file : files) {
            boolean pinned = ownActive && single && file.getName().equals(singleFile);
            LinearLayout row = sheet.row("photos.file." + file.getName(), 0, taken.format(new Date(file.lastModified())),
                    android.text.format.Formatter.formatFileSize(home, file.length()),
                    pinned ? () -> home.getString(R.string.wallpaper_pinned_label) : null, () -> {
                        showSingleCustomActionDialog(file, returnToQuickControl, sheet.dialog);
                    });
            ImageView preview = new ImageView(home);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.setBackgroundColor(TvUiTokens.SURFACE_IDLE);
            LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                    Math.round(72 * home.density), Math.round(41 * home.density));
            previewLp.setMarginEnd(Math.round(16 * home.density));
            row.addView(preview, 0, previewLp);
            previews.add(preview);
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
        loadPhotoPreviews(sheet.dialog, files, previews);
    }

    /** Small copies, decoded away from the main thread; the loop ends with the popup. */
    private void loadPhotoPreviews(Dialog owner, File[] files, List<ImageView> previews) {
        int width = Math.round(72 * home.density);
        new Thread(() -> {
            for (int i = 0; i < files.length && owner.isShowing(); i++) {
                android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(files[i].getPath(), options);
                if (options.outWidth <= 0) continue;
                options.inSampleSize = Math.max(1, Integer.highestOneBit(options.outWidth / width));
                options.inJustDecodeBounds = false;
                Bitmap small = android.graphics.BitmapFactory.decodeFile(files[i].getPath(), options);
                ImageView preview = previews.get(i);
                if (small != null) home.handler.post(() -> preview.setImageBitmap(small));
            }
        }, "photo-previews").start();
    }

    private void deleteAllUploadedWallpapers(File[] files) {
        boolean allDeleted = true;
        for (File f : files) {
            if (f.exists() && !f.delete()) allDeleted = false;
        }
        if (allDeleted) onCustomWallpaperCleared();
        else onCustomWallpaperDeleteFailed();
    }

    private void showSingleCustomActionDialog(File file, boolean returnToQuickControl, Dialog photos) {
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_wallpaper, home.getString(R.string.wallpaper_photo_title),
                home.getString(R.string.wallpaper_photo_summary));
        sheet.row("photo.pin", R.drawable.ic_check, home.getString(R.string.wallpaper_pin_title),
                home.getString(R.string.wallpaper_pin_summary), null, () -> {
                    sheet.dialog.dismiss();
                    photos.dismiss();
                    onCustomWallpaperSelected(file);
                });
        sheet.row("photo.delete", R.drawable.ic_trash, home.getString(R.string.wallpaper_delete_title), null, null,
                () -> SettingsSheet.question(home, R.drawable.ic_trash, home.getString(R.string.wallpaper_delete_title),
                        home.getString(R.string.wallpaper_delete_question), home.getString(R.string.delete_action), () -> {
                            sheet.dialog.dismiss();
                            photos.dismiss();
                            deleteUploadedWallpaper(file);
                            showCustomWallpaperManagerDialog(returnToQuickControl);
                        }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));
        sheet.row("photo.keep-only", R.drawable.ic_clean, home.getString(R.string.wallpaper_keep_title),
                home.getString(R.string.wallpaper_keep_summary), null,
                () -> SettingsSheet.question(home, R.drawable.ic_clean, home.getString(R.string.wallpaper_keep_title),
                        home.getString(R.string.wallpaper_keep_question), home.getString(R.string.delete_action), () -> {
                            sheet.dialog.dismiss();
                            photos.dismiss();
                            keepOnlyUploadedWallpaper(file);
                        }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void deleteUploadedWallpaper(File file) {
        if (!file.exists() || file.delete()) {
            onCustomWallpaperDeleted(file);
        } else {
            TvFeedback.show(home, R.string.wallpaper_delete_failed, Toast.LENGTH_LONG);
        }
    }

    private void keepOnlyUploadedWallpaper(File file) {
        boolean allDeleted = true;
        for (File f : home.uploadedWallpapers()) {
            if (!f.getName().equals(file.getName()) && f.exists() && !f.delete()) allDeleted = false;
        }
        onCustomWallpaperSelected(file);
        TvFeedback.show(home, allDeleted
                ? R.string.wallpaper_other_deleted : R.string.wallpaper_delete_failed, Toast.LENGTH_LONG);
    }
}
