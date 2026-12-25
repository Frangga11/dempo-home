package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Manages OTA in-app update checks, changelog display, and seamless APK downloading
 * for Dempo Home directly on Android TV.
 */
public final class AppUpdateManager {
    private static final String TAG = "AppUpdateManager";
    /**
     * On since Dempo Home publishes signed releases. release/version.json on main names the newest one; an
     * update installs over this app only when it is signed with the same release key.
     */
    static final boolean UPDATE_CHANNEL_ENABLED = true;
    /** The quiet check runs at most this often, only when Home comes to the front. */
    static final long QUIET_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L;
    /** The newest versionCode the person has already been told about once, and has seen in Settings. */
    private static final String KEY_ANNOUNCED_CODE = "announced_version_code";
    private static final String KEY_SEEN_CODE = "seen_version_code";
    private static final String VERSION_URL = "https://raw.githubusercontent.com/Frangga11/dempo-home/main/release/version.json";
    private static final String PREFS_NAME = "update_prefs";
    private static final String KEY_LAST_CHECK = "last_check_timestamp";
    public static final String KEY_UPDATE_AVAILABLE = "update_available";
    public static final String KEY_NEW_VERSION_NAME = "new_version_name";
    public static final String KEY_NEW_VERSION_CODE = "new_version_code";
    public static final String KEY_NEW_CHANGELOG = "new_changelog";
    public static final String KEY_NEW_APK_URL = "new_apk_url";

    // Check requests are deliberately shorter than APK downloads; do not alter OTA policy intervals.
    private static final int CHECK_CONNECT_TIMEOUT_MS = 6000;
    private static final int CHECK_READ_TIMEOUT_MS = 6000;
    private static final int DOWNLOAD_CONNECT_TIMEOUT_MS = 10000;
    private static final int DOWNLOAD_READ_TIMEOUT_MS = 15000;

    private static final String DOWNLOAD = "dempo-home-update.apk";
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private AppUpdateManager() {
    }

    public static boolean isUpdateAvailable(Context context) {
        // Also ignores an offer stored earlier from the upstream channel.
        if (!UPDATE_CHANNEL_ENABLED || context == null) return false;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_UPDATE_AVAILABLE, false);
    }

    public static String getNewVersionName(Context context) {
        if (context == null) return "";
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getString(KEY_NEW_VERSION_NAME, "");
    }

    public static String getNewChangelog(Context context) {
        if (context == null) return "";
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getString(KEY_NEW_CHANGELOG, "");
    }

    public static String getNewApkUrl(Context context) {
        if (context == null) return "";
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getString(KEY_NEW_APK_URL, "");
    }

    public static void clearUpdateState(Context context) {
        if (context == null) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        sp.edit()
                .putBoolean(KEY_UPDATE_AVAILABLE, false)
                .remove(KEY_NEW_VERSION_NAME)
                .remove(KEY_NEW_VERSION_CODE)
                .remove(KEY_NEW_CHANGELOG)
                .remove(KEY_NEW_APK_URL)
                .apply();
    }

    public interface CheckCallback {
        void onResult(boolean hasUpdate, String newVersionName, String changelog, String apkUrl);
    }

    /**
     * Checks for updates. If manualCheck is true, shows feedback toasts even when up-to-date.
     */
    private static boolean isActivityUsable(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    /**
     * The quiet check Home runs when it comes to the front: at most once a day, nothing on screen unless a new
     * version appeared that the person has not been told about yet. It never downloads or installs anything.
     */
    public static void checkQuietlyIfDue(Activity activity) {
        if (!UPDATE_CHANNEL_ENABLED || !isActivityUsable(activity)) return;
        SharedPreferences sp = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long last = sp.getLong(KEY_LAST_CHECK, 0L);
        long now = System.currentTimeMillis();
        if (last > 0L && now >= last && now - last < QUIET_CHECK_INTERVAL_MS) return;
        checkForUpdates(activity, false);
    }

    /** True while a new version is known and the person has not yet seen it in Settings → Umum. */
    public static boolean hasUnseenUpdate(Context context) {
        if (!isUpdateAvailable(context)) return false;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getInt(KEY_SEEN_CODE, 0) < sp.getInt(KEY_NEW_VERSION_CODE, 0);
    }

    /** Settings → Umum was opened with the update in view: its mark goes away for this version for good. */
    public static void markSeen(Context context) {
        if (context == null) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int code = sp.getInt(KEY_NEW_VERSION_CODE, 0);
        if (code > sp.getInt(KEY_SEEN_CODE, 0)) sp.edit().putInt(KEY_SEEN_CODE, code).apply();
    }

    public static void checkForUpdates(Activity activity, boolean manualCheck) {
        if (!isActivityUsable(activity)) return;
        if (!UPDATE_CHANNEL_ENABLED) {
            clearUpdateState(activity);
            if (manualCheck) {
                TvFeedback.show(activity, activity.getString(R.string.update_channel_disabled), Toast.LENGTH_LONG);
            }
            return;
        }

        if (manualCheck) {
            TvFeedback.show(activity, activity.getString(R.string.update_checking), Toast.LENGTH_SHORT);
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(VERSION_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CHECK_CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(CHECK_READ_TIMEOUT_MS);
                conn.setUseCaches(false);

                int responseCode = conn.getResponseCode();
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    if (manualCheck) {
                        mainHandler.post(() -> {
                            if (isActivityUsable(activity)) TvFeedback.show(activity, activity.getString(R.string.update_http_failure, responseCode), Toast.LENGTH_SHORT);
                        });
                    }
                    conn.disconnect();
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                }

                JSONObject json = new JSONObject(sb.toString());
                int remoteVersionCode = json.optInt("versionCode", 0);
                String remoteVersionName = json.optString("versionName", "");
                String apkUrl = json.optString("apkUrl", "");
                String sha256 = json.optString("sha256", "");
                String changelog = json.optString("changelog", activity.getString(R.string.update_default_changelog));

                PackageManager pm = activity.getPackageManager();
                PackageInfo pInfo = pm.getPackageInfo(activity.getPackageName(), 0);
                int currentVersionCode = pInfo.versionCode;
                String currentVersionName = pInfo.versionName;

                // Save timestamp
                SharedPreferences sp = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                sp.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();

                mainHandler.post(() -> {
                    if (!isActivityUsable(activity)) return;

                    if (remoteVersionCode > currentVersionCode) {
                        sp.edit()
                                .putBoolean(KEY_UPDATE_AVAILABLE, true)
                                .putString(KEY_NEW_VERSION_NAME, remoteVersionName)
                                .putInt(KEY_NEW_VERSION_CODE, remoteVersionCode)
                                .putString(KEY_NEW_CHANGELOG, changelog)
                                .putString(KEY_NEW_APK_URL, apkUrl)
                                .apply();

                        if (manualCheck) {
                            markSeen(activity);
                            showUpdateDialog(activity, remoteVersionName, currentVersionName, changelog, apkUrl,
                                    remoteVersionCode, sha256);
                        } else if (sp.getInt(KEY_ANNOUNCED_CODE, 0) < remoteVersionCode) {
                            // Told once per version, quietly; never again for the same one.
                            sp.edit().putInt(KEY_ANNOUNCED_CODE, remoteVersionCode).apply();
                            TvFeedback.show(activity, activity.getString(R.string.update_quiet_notice, remoteVersionName),
                                    Toast.LENGTH_LONG);
                        }
                    } else {
                        clearUpdateState(activity);
                        if (manualCheck) {
                            TvFeedback.show(activity, activity.getString(R.string.update_latest_version, currentVersionName), Toast.LENGTH_LONG);
                        }
                    }
                });

            } catch (Exception e) {
                Log.e(TAG, "Error checking updates: " + e.getMessage());
                if (manualCheck) {
                    mainHandler.post(() -> {
                        if (isActivityUsable(activity)) TvFeedback.show(activity, activity.getString(R.string.update_check_error), Toast.LENGTH_SHORT);
                    });
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void showUpdateDialog(Activity activity, String newVersionName, String currentVersionName, String changelog, String apkUrl,
            int versionCode, String sha256) {
        if (activity == null || activity.isFinishing()) return;
        SoundEffects.playSelect();

        AlertDialog.Builder builder = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        builder.setTitle(activity.getString(R.string.update_dialog_title, newVersionName));

        String message = activity.getString(R.string.update_dialog_message, currentVersionName, newVersionName, changelog);
        builder.setMessage(message);

        builder.setPositiveButton(R.string.update_now_action, (dialog, which) -> {
            SoundEffects.playSelect();
            dialog.dismiss();
            downloadAndInstallApk(activity, apkUrl, newVersionName, versionCode, sha256);
        });

        builder.setNegativeButton(R.string.update_later_action, (dialog, which) -> {
            SoundEffects.playSelect();
            dialog.dismiss();
            TvFeedback.show(activity, activity.getString(R.string.update_deferred), Toast.LENGTH_SHORT);
        });

        AlertDialog dialog = builder.create();
        dialog.show();
        TvDialogStyle.apply(dialog, activity, 600, 0);
    }

    @SuppressWarnings("deprecation")
    private static void downloadAndInstallApk(Activity activity, String apkUrl, String versionName, int versionCode,
            String sha256) {
        // Check install permission on Android 8.0+ (Oreo, API 26+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                AlertDialog.Builder permDialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
                permDialog.setTitle(R.string.install_permission_title);
                permDialog.setMessage(R.string.install_permission_message);
                permDialog.setPositiveButton(R.string.open_settings_action, (d, w) -> {
                    try {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivity(intent);
                    } catch (Exception e) {
                        TvFeedback.show(activity, R.string.install_unknown_apps_hint, Toast.LENGTH_LONG);
                    }
                });
                permDialog.setNegativeButton(R.string.cancel_action, (d, w) -> d.dismiss());
                AlertDialog permissionDialog = permDialog.create();
                permissionDialog.show();
                TvDialogStyle.apply(permissionDialog, activity, 560, 0);
                return;
            }
        }

        ProgressDialog progressDialog = new ProgressDialog(activity, R.style.Theme_TvHome_GlassDialog);
        progressDialog.setTitle(activity.getString(R.string.download_update_title, versionName));
        progressDialog.setMessage(activity.getString(R.string.download_update_message));
        progressDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progressDialog.setIndeterminate(true); // Remains indeterminate until the server supplies a usable content length.
        progressDialog.setMax(100);
        progressDialog.setProgress(0);
        progressDialog.setCancelable(false);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicReference<HttpURLConnection> activeConnection = new AtomicReference<>();
        progressDialog.setButton(DialogInterface.BUTTON_NEGATIVE, activity.getString(R.string.cancel_action), (dialog, which) -> {
            cancelled.set(true);
            HttpURLConnection active = activeConnection.get();
            if (active != null) active.disconnect();
        });
        progressDialog.show();
        TvDialogStyle.apply(progressDialog, activity, 560, 0);

        executor.execute(() -> {
            File cacheDir = activity.getExternalCacheDir() != null ? activity.getExternalCacheDir() : activity.getCacheDir();
            File apkFile = new File(cacheDir, DOWNLOAD);

            InputStream is = null;
            FileOutputStream fos = null;
            HttpURLConnection conn = null;

            try {
                if (cancelled.get()) throw new java.io.InterruptedIOException("Unduhan dibatalkan");
                if (apkFile.exists() && !apkFile.delete()) throw new java.io.IOException("Tidak dapat menyiapkan file pembaruan");
                URL url = new URL(apkUrl);
                conn = (HttpURLConnection) url.openConnection();
                activeConnection.set(conn);
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(DOWNLOAD_CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(DOWNLOAD_READ_TIMEOUT_MS);
                if (cancelled.get()) throw new java.io.InterruptedIOException("Unduhan dibatalkan");
                conn.connect();

                int responseCode = conn.getResponseCode();
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    throw new java.io.IOException("HTTP " + responseCode);
                }
                long fileLength = conn.getContentLengthLong();
                if (fileLength > 0) {
                    mainHandler.post(() -> {
                        if (isActivityUsable(activity) && progressDialog.isShowing()) progressDialog.setIndeterminate(false);
                    });
                }
                is = conn.getInputStream();
                fos = new FileOutputStream(apkFile);

                java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[8192];
                long total = 0;
                int count;

                while ((count = is.read(buffer)) != -1) {
                    if (cancelled.get()) throw new java.io.InterruptedIOException("Unduhan dibatalkan");
                    total += count;
                    fos.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                    if (fileLength > 0) {
                        int progress = (int) Math.min(100L, (total * 100L) / fileLength);
                        mainHandler.post(() -> {
                            if (isActivityUsable(activity) && progressDialog.isShowing()) progressDialog.setProgress(progress);
                        });
                    }
                }
                fos.flush();
                fos.getFD().sync();
                if (!NetworkFeedbackPolicy.isCompleteDownload(total, fileLength)) {
                    throw new java.io.IOException("Unduhan APK tidak lengkap");
                }
                // Do not let the installer race the worker's still-open file descriptors.
                fos.close();
                fos = null;
                is.close();
                is = null;
                conn.disconnect();
                conn = null;
                activeConnection.set(null);
                PackageInfo inside = activity.getPackageManager().getPackageArchiveInfo(apkFile.getPath(), 0);
                if (!isTheUpdate(inside, activity.getPackageName(), versionCode, hex(digest.digest()), sha256)) {
                    throw new java.io.IOException(activity.getString(R.string.update_wrong_file));
                }

                mainHandler.post(() -> {
                    if (!isActivityUsable(activity)) return;
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    if (cancelled.get()) {
                        if (apkFile.exists() && !apkFile.delete()) Log.w(TAG, "Could not remove cancelled update APK");
                        return;
                    }
                    installApk(activity, apkFile);
                });

            } catch (Exception e) {
                if (apkFile.exists() && !apkFile.delete()) Log.w(TAG, "Could not remove incomplete update APK");
                if (!cancelled.get()) Log.e(TAG, "Download error: " + e.getMessage());
                mainHandler.post(() -> {
                    if (isActivityUsable(activity) && progressDialog.isShowing()) progressDialog.dismiss();
                    if (!cancelled.get() && isActivityUsable(activity)) TvFeedback.show(activity, activity.getString(R.string.download_update_error, e.getMessage()), Toast.LENGTH_LONG);
                });
            } finally {
                try {
                    if (fos != null) fos.close();
                    if (is != null) is.close();
                    if (conn != null) conn.disconnect();
                    activeConnection.set(null);
                } catch (Exception ignored) {
                }
            }
        });
    }

    /** The downloaded installer, once it has done its work; returns the bytes freed. */
    static long removeDownload(File cacheDir) {
        File apk = new File(cacheDir, DOWNLOAD);
        long size = apk.length();
        return apk.delete() ? size : 0;
    }

    /**
     * Whether the downloaded file is the update that was offered: an app that can be read, this one, of the version
     * version.json announced (or the TV would offer the same update for ever), and byte for byte the released file when
     * version.json carries its SHA-256. Who signed it is Android's own check, at the install.
     */
    static boolean isTheUpdate(PackageInfo inside, String ownPackage, int versionCode, String sha256, String released) {
        if (inside == null || !ownPackage.equals(inside.packageName) || inside.versionCode != versionCode) return false;
        return released == null || released.trim().isEmpty() || released.trim().equalsIgnoreCase(sha256);
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        return out.toString();
    }

    private static void installApk(Activity activity, File apkFile) {
        if (!isActivityUsable(activity)) return;
        if (!apkFile.exists() || !apkFile.isFile() || apkFile.length() <= 0) {
            TvFeedback.show(activity, R.string.update_apk_missing, Toast.LENGTH_SHORT);
            return;
        }

        try {
            Uri apkUri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Install error: " + e.getMessage());
            TvFeedback.show(activity, activity.getString(R.string.install_update_error, e.getMessage()), Toast.LENGTH_LONG);
        }
    }
}
