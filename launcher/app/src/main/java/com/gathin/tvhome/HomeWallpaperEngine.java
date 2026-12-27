package com.gathin.tvhome;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * The picture behind Home: reading it off the main thread, showing it, and changing it every interval while Home is in
 * front. Split out of MainActivity; behaviour unchanged. The list of pictures, the view and the reading thread stay in
 * Home, which its other parts share; which collection is chosen is HomeWallpaperLibrary's business.
 */
final class HomeWallpaperEngine {
    private final MainActivity home;
    long wallpaperIntervalMs;
    /** Latest-request token prevents stale wallpaper decodes from replacing newer selections. */
    final java.util.concurrent.atomic.AtomicLong wallpaperRequestGeneration = new java.util.concurrent.atomic.AtomicLong();
    private long wallShownAt;
    android.graphics.Bitmap wallBitmap;
    private boolean onlineRefreshRunning;
    private static final long RETURN_SETTLE_MS = 6000;

    HomeWallpaperEngine(MainActivity home) {
        this.home = home;
    }

    /**
     * A theme's full-screen picture behind everything. Decoded once, downsampled to the screen so a 4K
     * JPEG costs a 1080p bitmap at most (about 8 MB), which is the price of a wallpaper on a 1 GB TV.
     */
    android.graphics.Bitmap decodeWallpaper(File file) {
        try {
            android.util.DisplayMetrics dm = home.getResources().getDisplayMetrics();
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(), opts);
            int sample = 1;
            while (opts.outWidth / (sample * 2) >= dm.widthPixels && opts.outHeight / (sample * 2) >= dm.heightPixels) sample *= 2;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
            return android.graphics.BitmapFactory.decodeFile(file.getPath(), opts);
        } catch (Exception | OutOfMemoryError e) {
            // A bad or huge picture must never take the home screen down; the plain colour stays.
            return null;
        }
    }

    /**
     * Decode and optionally blur away from the UI thread. A generation token coalesces rapid
     * selection changes: stale queued work exits before decoding and stale completed bitmaps are
     * released rather than being posted to a destroyed or superseded Home screen.
     */
    void queueWallpaperDecode(File file, boolean fade, boolean prepareBlur, boolean updatePlace) {
        if (file == null) return;
        final long generation = wallpaperRequestGeneration.incrementAndGet();
        final android.util.DisplayMetrics metrics = home.getResources().getDisplayMetrics();
        final int screenW = metrics.widthPixels;
        final int screenH = metrics.heightPixels;
        final int multiply = 0;
        try {
            home.wallDecoder.execute(() -> {
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperRequestGeneration.get()) return;
                android.graphics.Bitmap bmp = decodeWallpaper(file);
                if (bmp == null) {
                    android.util.Log.w("TvHome", "Wallpaper decode failed: " + file.getName());
                    return;
                }
                android.graphics.Bitmap blur = null;
                if (prepareBlur && home.isGlassEffectsEnabled()) {
                    blur = Backdrop.blur(bmp, screenW, screenH, multiply);
                }
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperRequestGeneration.get()) {
                    if (!bmp.isRecycled()) bmp.recycle();
                    if (blur != null && !blur.isRecycled()) blur.recycle();
                    return;
                }
                final android.graphics.Bitmap readyBitmap = bmp;
                final android.graphics.Bitmap readyBlur = blur;
                boolean posted = home.handler.post(() -> {
                    if (home.isDestroyed() || generation != wallpaperRequestGeneration.get()) {
                        if (!readyBitmap.isRecycled()) readyBitmap.recycle();
                        if (readyBlur != null && !readyBlur.isRecycled()) readyBlur.recycle();
                        return;
                    }
                    setWallpaper(readyBitmap, fade, readyBlur);
                    if (updatePlace) home.setPlace(file);
                });
                if (!posted) {
                    if (!readyBitmap.isRecycled()) readyBitmap.recycle();
                    if (readyBlur != null && !readyBlur.isRecycled()) readyBlur.recycle();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            android.util.Log.w("TvHome", "Wallpaper decode skipped because Home is shutting down", e);
        }
    }

    /** Puts a picture behind everything, cross-fading from the previous one when asked. */
    private void setWallpaper(android.graphics.Bitmap bmp, boolean fade) {
        setWallpaper(bmp, fade, null);
    }

    /** With {@code blur} made in advance, the glass changes in step with the picture. */
    private void setWallpaper(android.graphics.Bitmap bmp, boolean fade, android.graphics.Bitmap blur) {
        if (bmp == null) return;
        if (home.wallView == null) {
            home.wallView = new android.widget.ImageView(home);
            home.wallView.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            home.root.addView(home.wallView, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            home.ensureWeatherOverlayView();
        }
        android.graphics.Bitmap old = wallBitmap;
        wallBitmap = bmp;
        if (fade && old != null && !home.reducedMotion) {
            android.graphics.drawable.TransitionDrawable t = new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.BitmapDrawable(home.getResources(), old),
                    new android.graphics.drawable.BitmapDrawable(home.getResources(), bmp)});
            t.setCrossFadeEnabled(true);
            home.wallView.setImageDrawable(t);
            t.startTransition(800);
            // The glass fades to the new picture over the same 800 ms as the wallpaper itself.
            if (blur != null) Backdrop.present(blur, 800);
            else blurBackdrop(bmp);
            // Drop the old picture once the fade is done, so only one 1080p bitmap stays in memory.
            home.handler.postDelayed(() -> {
                if (wallBitmap == bmp) home.wallView.setImageBitmap(bmp);
            }, 900);
        } else {
            home.wallView.setImageBitmap(bmp);
            if (blur != null) Backdrop.present(blur, 0);
            else blurBackdrop(bmp);
        }
        // An opaque picture covers the whole screen, so the black window and the plain background
        // under it are never seen. Painting them anyway cost two full-screen passes on every frame,
        // and this TV's graphics chip, not the app, is what holds each frame back.
        if (!bmp.hasAlpha()) {
            home.root.setBackground(null);
            home.getWindow().setBackgroundDrawable(null);
        }
    }

    /** Hands the picture now on screen to the glass, which blurs it once, off the main thread. */
    void blurBackdrop(android.graphics.Bitmap bmp) {
        if (!home.isGlassEffectsEnabled()) return;
        android.util.DisplayMetrics dm = home.getResources().getDisplayMetrics();
        Backdrop.update(bmp, dm.widthPixels, dm.heightPixels, 0, home.wallDecoder, home.handler);
    }

    int getWallpaperIntervalMinutes() {
        return home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).getInt("wallpaper_interval_minutes", 5);
    }

    String getWallpaperIntervalSummary() {
        int min = getWallpaperIntervalMinutes();
        if (min == 0) return home.getString(R.string.wallpaper_interval_manual);
        return min == 60 ? home.getString(R.string.one_hour_label) : home.getString(R.string.minutes_label, min);
    }

    long getWallpaperIntervalMs() {
        int min = getWallpaperIntervalMinutes();
        if (min <= 0) return 0;
        return min * 60_000L;
    }

    /** Shows the next picture from the wallpapers folder; the position survives restarts. */
    void showNextWallpaper(boolean fade) {
        if (home.wallpapers == null || home.wallpapers.isEmpty()) return;
        android.content.SharedPreferences prefs = home.getSharedPreferences("wallpaper", Context.MODE_PRIVATE);
        int last = prefs.getInt("index", -1);
        boolean shuffle = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).getBoolean("shuffle_mode", true);
        int next;
        String selectedFileName;
        if (shuffle && home.wallpapers.size() > 1) {
            List<String> fileNames = new ArrayList<>();
            for (File wallpaper : home.wallpapers) fileNames.add(wallpaper.getName());

            android.content.SharedPreferences shufflePrefs = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
            String previousFile = shufflePrefs.getString("shuffle_last_file", "");
            List<String> cycle = new ArrayList<>();
            int position = 0;
            boolean validCycle = false;
            String storedCycle = shufflePrefs.getString("shuffle_cycle", null);
            if (storedCycle != null) {
                try {
                    org.json.JSONArray json = new org.json.JSONArray(storedCycle);
                    for (int i = 0; i < json.length(); i++) cycle.add(json.getString(i));
                    position = shufflePrefs.getInt("shuffle_position", 0);
                    validCycle = cycle.size() == fileNames.size()
                            && new HashSet<>(cycle).size() == fileNames.size()
                            && new HashSet<>(cycle).equals(new HashSet<>(fileNames))
                            && position >= 0 && position < cycle.size();
                } catch (org.json.JSONException ignored) {
                    validCycle = false;
                }
            }

            if (!validCycle) {
                cycle = WallpaperShuffle.newCycle(fileNames, previousFile, new java.util.Random());
                org.json.JSONArray json = new org.json.JSONArray();
                for (String name : cycle) json.put(name);
                shufflePrefs.edit().putString("shuffle_cycle", json.toString())
                        .putInt("shuffle_position", 0).apply();
                position = 0;
            }

            selectedFileName = cycle.get(position);
            next = fileNames.indexOf(selectedFileName);
            if (next < 0) {
                // A file changed while the list was being refreshed; rebuild once from the live list.
                cycle = WallpaperShuffle.newCycle(fileNames, previousFile, new java.util.Random());
                selectedFileName = cycle.get(0);
                next = fileNames.indexOf(selectedFileName);
                org.json.JSONArray json = new org.json.JSONArray();
                for (String name : cycle) json.put(name);
                shufflePrefs.edit().putString("shuffle_cycle", json.toString())
                        .putInt("shuffle_position", 1).apply();
            } else {
                shufflePrefs.edit().putInt("shuffle_position", position + 1).apply();
            }
        } else {
            next = (last + 1) % home.wallpapers.size();
            selectedFileName = home.wallpapers.get(next).getName();
        }
        prefs.edit().putInt("index", next).apply();
        home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                .putString("shuffle_last_file", selectedFileName).apply();
        wallShownAt = android.os.SystemClock.elapsedRealtime();
        final File file = home.wallpapers.get(next);
        // On a cold start, name the place straight away: waiting for the decode showed the app's name
        // at full size and shrank it a moment later. After that the name changes with the picture,
        // or it would name the next place over the last one's picture while that one decodes.
        if (home.placeName == null) home.setPlace(file);
        final boolean firstPicture = wallBitmap == null;
        queueWallpaperDecode(file, fade, !firstPicture, true);
    }

    /** Switches to the next picture every wallpaper interval while Home is in front. */
    final Runnable wallTick = new Runnable() {
        @Override
        public void run() {
            if (home.wallpapers != null && home.wallpapers.size() >= 2 && wallpaperIntervalMs > 0) {
                showNextWallpaper(true);
            }
            if (wallpaperIntervalMs > 0) {
                home.handler.postDelayed(this, wallpaperIntervalMs);
            }
        }
    };

    /** Fetches fresh 4K online wallpapers in the background when due. */
    void refreshOnlineWallpapersIfDue() {
        if (home.config == null || !home.config.wallpaperOnline || onlineRefreshRunning || !OnlineWallpapers.due(home)) return;
        onlineRefreshRunning = true;
        new Thread(() -> {
            boolean changed = OnlineWallpapers.sync(home.getApplicationContext(), home.config.wallpaperFeed);
            home.handler.post(() -> {
                onlineRefreshRunning = false;
                if (!changed || home.isDestroyed()) return;
                List<File> fresh = OnlineWallpapers.list(home);
                if (fresh.isEmpty()) return;
                List<File> combined = new ArrayList<>(home.config.wallpapers);
                for (File f : fresh) {
                    if (!combined.contains(f)) combined.add(f);
                }
                home.wallpapers = combined;
                if (wallBitmap == null) showNextWallpaper(false);
                if (!home.isFinishing() && home.hasWindowFocus()) startWallpaperRotation();
            });
        }, "online-wallpapers").start();
    }

    /** Whenever Home comes back: picks the rotation up where the interval left it. */
    void startWallpaperRotation() {
        refreshOnlineWallpapersIfDue();
        new HomeWallpaperLibrary(home).completeCollectionSoon();
        home.handler.removeCallbacks(wallTick);
        wallpaperIntervalMs = getWallpaperIntervalMs();
        if (home.wallpapers == null || home.wallpapers.size() < 2 || wallpaperIntervalMs <= 0) return;
        long waited = android.os.SystemClock.elapsedRealtime() - wallShownAt;
        // A picture that fell due while you were in an app waits a few seconds: decoding, blurring
        // and fading it the moment you come back competed with Home for the TV's slow CPU.
        home.handler.postDelayed(wallTick, Math.max(RETURN_SETTLE_MS, wallpaperIntervalMs - waited));
    }

    void toggleWallpaperShuffleFromSettings() {
        android.content.SharedPreferences prefs = home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
        boolean enabled = !prefs.getBoolean("shuffle_mode", true);
        prefs.edit().putBoolean("shuffle_mode", enabled).remove("shuffle_cycle")
                .remove("shuffle_position").apply();
        TvFeedback.show(home, enabled ? R.string.wallpaper_shuffle_random : R.string.wallpaper_shuffle_ordered,
                Toast.LENGTH_SHORT);
    }

    void showNextWallpaperFromSettings() {
        if (home.wallpapers == null || home.wallpapers.isEmpty()) {
            TvFeedback.show(home, R.string.default_wallpaper_missing, Toast.LENGTH_SHORT);
            return;
        }
        if (home.wallpapers.size() < 2) {
            String language = AppLanguage.getLanguage(home);
            String message = AppLanguage.LANG_EN.equals(language) ? "Only one wallpaper is available in this collection."
                    : AppLanguage.LANG_ID.equals(language) ? "Koleksi ini hanya memiliki satu wallpaper."
                    : "Koleksi ini hanya mempunyai satu wallpaper.";
            TvFeedback.show(home, message, Toast.LENGTH_SHORT);
            return;
        }
        showNextWallpaper(true);
        if (wallpaperIntervalMs > 0 && home.wallpapers.size() >= 2) {
            home.handler.removeCallbacks(wallTick);
            home.handler.postDelayed(wallTick, wallpaperIntervalMs);
        }
        TvFeedback.show(home, R.string.next_wallpaper_toast, Toast.LENGTH_SHORT);
    }

    void applyWallpaperInterval(int minutes) {
        home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                .putInt("wallpaper_interval_minutes", minutes)
                .apply();
        wallpaperIntervalMs = getWallpaperIntervalMs();
        home.handler.removeCallbacks(wallTick);
        if (wallpaperIntervalMs > 0 && home.wallpapers != null && home.wallpapers.size() >= 2) {
            wallShownAt = android.os.SystemClock.elapsedRealtime();
            home.handler.postDelayed(wallTick, wallpaperIntervalMs);
        }
        TvFeedback.show(home, minutes == 0 ? home.getString(R.string.wallpaper_auto_change_off)
                : home.getString(R.string.wallpaper_auto_change_interval, getWallpaperIntervalSummary()), Toast.LENGTH_SHORT);
    }
}
