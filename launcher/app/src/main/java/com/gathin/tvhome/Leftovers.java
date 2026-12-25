package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;

import java.io.File;

/**
 * What an update leaves behind on the TV: the installer it was downloaded as, and online photos the new version no
 * longer offers. Taken away once after each update, in the background; nothing the person chose or sent is touched.
 */
final class Leftovers {
    private static final String KEY = "tidied_after";

    private Leftovers() { }

    /** {@code catalogueOnly}: no theme brings photos of its own, so every online photo comes from the catalogue. */
    static void afterUpdate(Context context, boolean catalogueOnly) {
        Context app = context.getApplicationContext();
        SharedPreferences launch = app.getSharedPreferences("launch", Context.MODE_PRIVATE);
        long updated = updatedAt(app);
        if (updated == 0 || launch.getLong(KEY, 0) == updated) return;
        Thread tidy = new Thread(() -> {
            long freed = tidy(app, catalogueOnly);
            launch.edit().putLong(KEY, updated).apply();
            if (freed > 0) Log.i("TvHome.Leftovers", "freed " + freed / 1024 + " KB after the update");
        }, "after-update");
        tidy.setPriority(Thread.MIN_PRIORITY);
        tidy.start();
    }

    static long tidy(Context app, boolean catalogueOnly) {
        long freed = 0;
        for (File dir : new File[]{app.getExternalCacheDir(), app.getCacheDir()}) {
            if (dir != null) freed += AppUpdateManager.removeDownload(dir);
        }
        return catalogueOnly ? freed + OnlineWallpapers.removeRetired(app) : freed;
    }

    private static long updatedAt(Context app) {
        try {
            return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }
}
