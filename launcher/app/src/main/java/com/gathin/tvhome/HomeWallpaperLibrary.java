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

/** Home's wallpaper collections: the built-in Pagar Alam photos, switching collection, and uploaded photos. Split out of MainActivity; behaviour unchanged. */
final class HomeWallpaperLibrary {
    private final MainActivity home;

    HomeWallpaperLibrary(MainActivity home) {
        this.home = home;
    }

    /** Long enough for Home to settle first, and how soon a collection that stayed incomplete is tried again. */
    static final long COMPLETE_AFTER_MS = 10_000, COMPLETE_AGAIN_MS = 30 * 60_000;
    private static String completing;
    private static long completeAgainAt;

    /**
     * The chosen collection has photos this TV has not fetched yet (an update added them): they are downloaded quietly
     * while the ones it has stay on screen. Only while Home is in front.
     */
    void completeCollectionSoon() {
        String category = home.getActiveWallpaperCategory();
        long now = android.os.SystemClock.elapsedRealtime();
        if (category.equals(completing) && now < completeAgainAt) return;
        if ("Default".equalsIgnoreCase(category) || "Custom".equalsIgnoreCase(category)
                || home.wallpapers == null || home.wallpapers.isEmpty()  // the first download has its own thread
                || !OnlineWallpapers.incomplete(home, category)) return;
        completing = category;
        completeAgainAt = now + COMPLETE_AGAIN_MS;
        home.handler.postDelayed(() -> {
            if (home.isFinishing() || home.isDestroyed() || !home.hasWindowFocus()
                    || !category.equals(home.getActiveWallpaperCategory())) {
                completing = null;  // tried again when Home comes back
                return;
            }
            new Thread(() -> {
                boolean fetched = OnlineWallpapers.syncCategory(home.getApplicationContext(), category);
                home.handler.post(() -> {
                    if (!fetched || home.isFinishing() || home.isDestroyed()
                            || !category.equals(home.getActiveWallpaperCategory())) return;
                    List<File> all = OnlineWallpapers.listByCategory(home, category);
                    if (!all.isEmpty()) home.wallpapers = all;
                });
            }, "wall-complete").start();
        }, COMPLETE_AFTER_MS);
    }

    void switchWallpaperCategory(String category) {
        home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit().putString("active_category", category).apply();
        String displayLabel = wallpaperCollectionName(category);
        TvFeedback.show(home, home.getString(R.string.wallpaper_category_selected, displayLabel), Toast.LENGTH_SHORT);
        if ("Default".equalsIgnoreCase(category)) {
            // Keep the existing hero shelf state while the bundled image is re-applied.
            // setPlace() will update it when the metadata changes; hiding it here first
            // can leave the shelf invisible when Default is selected again with the same title.
            List<File> bundled = getBundledDefaultWallpapers();
            if (!bundled.isEmpty()) {
                home.wallpapers = bundled;
                home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().putInt("index", -1).apply();
                home.showNextWallpaper(true);
                home.startWallpaperRotation();
            } else {
                // Do not leave the previous category visible or fall back to a stale image.
                home.root.setBackgroundColor(android.graphics.Color.BLACK);
                if (home.wallView != null) {
                    home.wallView.setImageDrawable(null);
                    home.wallView.setBackgroundColor(android.graphics.Color.BLACK);
                }
                TvFeedback.show(home, R.string.default_wallpaper_missing, Toast.LENGTH_LONG);
                home.handler.removeCallbacks(home.wallEngine.wallTick);
            }
            return;
        }
        if ("Minimalist".equalsIgnoreCase(category)) {
            home.root.setBackgroundColor(android.graphics.Color.BLACK);
            if (home.wallView != null) {
                home.wallView.setImageDrawable(null);
                home.wallView.setBackgroundColor(android.graphics.Color.BLACK);
            }
        }

        if ("Custom".equalsIgnoreCase(category)) {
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
                return;
            }
        } else {
            if (home.heroShelf != null) {
                if (home.isWallpaperDescEnabled()) {
                    home.heroShelf.setVisibility(View.VISIBLE);
                } else {
                    home.heroShelf.setVisibility(View.GONE);
                    home.heroShelf.setAlpha(0f);
                }
            }
        }

        List<File> matching = OnlineWallpapers.listByCategory(home, category);
        if (!matching.isEmpty()) {
            home.wallpapers = matching;
            home.showNextWallpaper(true);
            home.startWallpaperRotation();
        } else {
            TvFeedback.show(home, home.getString(R.string.wallpaper_download_started, displayLabel), Toast.LENGTH_SHORT);
            new Thread(() -> {
                boolean downloaded;
                try {
                    downloaded = OnlineWallpapers.syncCategory(home.getApplicationContext(), category);
                } catch (Exception e) {
                    downloaded = false;
                }
                final boolean syncSucceeded = downloaded;
                home.handler.post(() -> {
                    if (home.isFinishing() || home.isDestroyed()) return;
                    List<File> fresh = OnlineWallpapers.listByCategory(home, category);
                    if (!fresh.isEmpty()) {
                        home.wallpapers = fresh;
                        home.showNextWallpaper(true);
                        home.startWallpaperRotation();
                    }
                    if (syncSucceeded && !fresh.isEmpty()) {
                        TvFeedback.show(home,
                                home.getString(R.string.wallpaper_download_complete, displayLabel, fresh.size()),
                                Toast.LENGTH_LONG);
                    } else {
                        TvFeedback.show(home,
                                home.getString(R.string.wallpaper_download_failed, displayLabel),
                                Toast.LENGTH_LONG);
                    }
                });
            }, "wall-cat-sync").start();
        }
    }

    /** The five Default pictures, copied from the APK when missing or changed, in their order. */
    List<File> getBundledDefaultWallpapers() {
        List<File> pictures = new ArrayList<>();
        for (String[] item : WallpaperMetadata.DEFAULTS) {
            File picture = getBundledDefaultWallpaper(item[0], item[1]);
            if (picture != null) pictures.add(picture);
        }
        return pictures;
    }

    private File getBundledDefaultWallpaper(String asset, String name) {
        // The APK asset is the single source of truth. Never reuse an unverified legacy cache.
        File target = new File(home.getFilesDir(), name);
        try (android.content.res.AssetFileDescriptor fd = home.getAssets().openFd(asset)) {
            // Already copied from this APK: the same length. Saves rewriting five pictures at every start.
            if (target.isFile() && target.length() == fd.getLength()) return target;
        } catch (Exception compressed) {
            // A compressed asset has no length up front: copy it, as before.
        }
        File staged = new File(home.getFilesDir(), name + ".tmp");
        File backup = new File(home.getFilesDir(), name + ".bak");
        try (java.io.InputStream in = home.getAssets().open(asset);             java.io.FileOutputStream out = new java.io.FileOutputStream(staged, false)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.flush();
            out.getFD().sync();
            if (!staged.isFile() || staged.length() == 0) {
                staged.delete();
                return null;
            }

            if (backup.exists() && !backup.delete()) {
                staged.delete();
                android.util.Log.e("TvHome", "Cannot clear previous Default wallpaper backup");
                return null;
            }
            boolean hadTarget = target.isFile();
            if (hadTarget && !target.renameTo(backup)) {
                staged.delete();
                android.util.Log.e("TvHome", "Cannot stage existing Default wallpaper for replacement");
                return null;
            }
            if (!staged.renameTo(target)) {
                staged.delete();
                if (hadTarget) backup.renameTo(target);
                android.util.Log.e("TvHome", "Cannot finalize bundled Default wallpaper asset");
                return null;
            }
            if (backup.exists() && !backup.delete()) {
                android.util.Log.w("TvHome", "Could not remove previous Default wallpaper backup");
            }
            return target;
        } catch (Exception e) {
            android.util.Log.e("TvHome", "Bundled Default wallpaper unavailable", e);
            staged.delete();
            // Do not display an unverified cache: it may contain an obsolete wallpaper.
            return null;
        }
    }

    /** What each collection is called in the app's language; the keys are internal. */
    String wallpaperCollectionName(String category) {
        int name = "Natural".equalsIgnoreCase(category) ? R.string.wallpaper_natural
                : "Skyscraper".equalsIgnoreCase(category) ? R.string.wallpaper_skyscraper
                : "Space".equalsIgnoreCase(category) ? R.string.wallpaper_space
                : "Ocean".equalsIgnoreCase(category) ? R.string.wallpaper_ocean
                : "Minimalist".equalsIgnoreCase(category) ? R.string.wallpaper_minimalist
                : "Custom".equalsIgnoreCase(category) ? R.string.wallpaper_manage_title_card
                : R.string.wallpaper_default;
        return home.getString(name);
    }

    File[] uploadedWallpapers() {
        File[] files = new File(home.getFilesDir(), "custom_wallpapers")
                .listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    void showWallpaperDescription(boolean shown) {
        home.setWallpaperDescEnabled(shown);
        if (home.heroShelf == null) return;
        if (!shown) {
            home.heroShelf.animate().cancel();
            home.heroShelf.setAlpha(0f);
            home.heroShelf.setVisibility(View.GONE);
        } else if (!home.isCustomWallpaper()) {
            home.heroShelf.setVisibility(View.VISIBLE);
            home.heroShelf.setAlpha(1f);
            if (home.wallpapers != null && !home.wallpapers.isEmpty()) {
                int index = home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).getInt("index", 0);
                if (index >= 0 && index < home.wallpapers.size()) home.setPlace(home.wallpapers.get(index));
            }
        }
    }

    /** Keeps retired or unknown wallpaper selections compatible with the current catalog. */
    String getActiveWallpaperCategory() {
        android.content.SharedPreferences prefs = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
        String category = prefs.getString("active_category", "Default");
        if (!isSupportedWallpaperCategory(category)) {
            category = "Default";
            prefs.edit().putString("active_category", category).apply();
        }
        return category;
    }

    /**
     * Reconciles durable Custom-wallpaper preferences with the private files that survived
     * process death or an interrupted delete before the collection is rendered.
     */
    String reconcileActiveWallpaperCategoryForStartup() {
        android.content.SharedPreferences prefs =
                home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
        String category = getActiveWallpaperCategory();
        if (!"Custom".equalsIgnoreCase(category)) return category;

        File customDir = new File(home.getFilesDir(), "custom_wallpapers");
        File[] files = customDir.exists()
                ? customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name))
                : new File[0];
        // A null listing from an existing directory is an I/O/permission error, not proof that
        // the collection is empty. Preserve the user's saved selection until it can be inspected.
        if (customDir.exists() && files == null) return category;

        if (files == null || files.length == 0) {
            prefs.edit().putString("active_category", "Natural")
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();
            return "Natural";
        }

        boolean singleMode = prefs.getBoolean("custom_single_mode", false);
        String singleFile = prefs.getString("custom_single_file", null);
        if (singleMode) {
            File selected = singleFile != null && UploadFilePolicy.isSafeStoredImageName(singleFile)
                    ? new File(customDir, singleFile) : null;
            if (selected == null || !selected.isFile() || selected.length() <= 0) {
                prefs.edit().putBoolean("custom_single_mode", false)
                        .remove("custom_single_file")
                        .apply();
            }
        } else if (singleFile != null) {
            prefs.edit().remove("custom_single_file").apply();
        }
        return category;
    }

    private boolean isSupportedWallpaperCategory(String category) {
        return "Default".equalsIgnoreCase(category)
                || "Natural".equalsIgnoreCase(category)
                || "Skyscraper".equalsIgnoreCase(category)
                || "Space".equalsIgnoreCase(category)
                || "Ocean".equalsIgnoreCase(category)
                || "Minimalist".equalsIgnoreCase(category)
                || "Custom".equalsIgnoreCase(category);
    }

    void showWallpaperCollectionDialog(boolean returnToQuickControl) {
        String current = getActiveWallpaperCategory();
        String[] keys = {"Default", "Natural", "Skyscraper", "Space", "Ocean", "Minimalist"};
        int[] summaries = {R.string.wallpaper_default_summary, R.string.wallpaper_natural_summary,
                R.string.wallpaper_skyscraper_summary, R.string.wallpaper_space_summary,
                R.string.wallpaper_ocean_summary, R.string.wallpaper_minimalist_summary};
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_wallpaper,
                home.getString(R.string.wallpaper_collection_title), home.getString(R.string.wallpaper_collection_sheet_summary));
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            sheet.choice("wallpaper." + key, 0, wallpaperCollectionName(key), home.getString(summaries[i]),
                    key.equalsIgnoreCase(current), () -> switchWallpaperCategory(key));
        }
        LinearLayout own = sheet.row("wallpaper.own", R.drawable.ic_upload, home.getString(R.string.wallpaper_manage_title_card),
                home.getString(R.string.wallpaper_manage_summary_card),
                () -> home.getString(R.string.photo_count_value, uploadedWallpapers().length), () -> {
                    sheet.dialog.dismiss();
                    home.showCustomWallpaperManagerDialog(returnToQuickControl);
                });
        if ("Custom".equalsIgnoreCase(current)) sheet.focus(own);
        sheet.section(home.getString(R.string.wallpaper_display_section));
        sheet.toggle("wallpaper.description", R.drawable.ic_info, home.getString(R.string.wallpaper_description_title),
                home.getString(R.string.wallpaper_description_summary), home.isWallpaperDescEnabled(), this::showWallpaperDescription);
        if (returnToQuickControl) sheet.onBack(home::showWallpaperDialog);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showWallpaperIntervalDialog(boolean returnToQuickControl) {
        SoundEffects.playSelect();
        int current = home.getWallpaperIntervalMinutes();
        SettingsSheet sheet = new SettingsSheet(home, R.drawable.ic_standby_clock,
                home.getString(R.string.wallpaper_interval_title), home.getString(R.string.wallpaper_interval_summary));
        for (int minutes : new int[]{1, 5, 10, 15, 30, 60, 0}) {
            String name = minutes == 0 ? home.getString(R.string.wallpaper_interval_manual)
                    : minutes == 60 ? home.getString(R.string.one_hour_label) : home.getString(R.string.minutes_label, minutes);
            String purpose = minutes == 0 ? home.getString(R.string.wallpaper_interval_manual_summary) : null;
            sheet.choice("wallpaper.interval." + minutes, 0, name, purpose, minutes == current, () -> {
                home.applyWallpaperInterval(minutes);
                if (returnToQuickControl) home.showWallpaperDialog();
            });
        }
        if (returnToQuickControl) sheet.onBack(home::showWallpaperDialog);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }
}
