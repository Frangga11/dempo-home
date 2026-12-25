package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.provider.Settings;

import org.robolectric.Shadows;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A TV with debugging on: it does what the commands say to this process's Android settings. */
final class FakeTv implements CacheCleaner.Shell {
    static final ComponentName STOCK =
            new ComponentName("com.google.android.apps.tv.dreamx", "com.google.android.apps.tv.dreamx.service.Backdrop");
    private static final Pattern PUT = Pattern.compile("settings put (secure|system) ([a-z_]+) '?([^' ]+)'?");
    private static final Pattern DELETE = Pattern.compile("settings delete (secure|system) ([a-z_]+)");

    final List<String> commands = new ArrayList<>();
    CacheCleaner.HomeResult answer = CacheCleaner.HomeResult.DONE;
    /** A maker's firmware that says yes and keeps its own times. */
    boolean stubborn;

    static FakeTv plugIn(Context c) {
        FakeTv tv = new FakeTv();
        CacheCleaner.tv = tv;
        Settings.Global.putInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 1);
        return tv;
    }

    static void unplug(Context c, CacheCleaner.Shell before) {
        CacheCleaner.tv = before;
        Settings.Global.putInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0);
    }

    /** The TV's own screensaver, on or disabled as a debloat leaves it. */
    static void stockScreensaver(Context c, boolean enabled) throws Exception {
        ServiceInfo s = Shadows.shadowOf(c.getPackageManager()).addServiceIfNotPresent(STOCK);
        s.exported = true;
        s.permission = "android.permission.BIND_DREAM_SERVICE";
        s.enabled = enabled;
        s.nonLocalizedLabel = "Ambient";
        if (s.applicationInfo == null) s.applicationInfo = new ApplicationInfo();
        s.applicationInfo.packageName = STOCK.getPackageName();
        s.applicationInfo.targetSdkVersion = 30;
        s.applicationInfo.enabled = enabled;
        Shadows.shadowOf(c.getPackageManager()).addOrUpdateService(s);
        IntentFilter filter = new IntentFilter("android.service.dreams.DreamService");
        Shadows.shadowOf(c.getPackageManager()).addIntentFilterForService(STOCK, filter);
    }

    static void set(Context c, String key, String value) {
        String name = key.substring(key.indexOf(' ') + 1);
        if (key.startsWith("system")) Settings.System.putString(c.getContentResolver(), name, value);
        else Settings.Secure.putString(c.getContentResolver(), name, value);
    }

    static String get(Context c, String key) {
        String name = key.substring(key.indexOf(' ') + 1);
        return key.startsWith("system") ? Settings.System.getString(c.getContentResolver(), name)
                : Settings.Secure.getString(c.getContentResolver(), name);
    }

    @Override public void run(Context c, String command, CacheCleaner.HomeCallback callback) {
        commands.add(command);
        if (command != null && answer == CacheCleaner.HomeResult.DONE && !stubborn) {
            for (Matcher m = PUT.matcher(command); m.find(); ) set(c, m.group(1) + " " + m.group(2), m.group(3));
            for (Matcher m = DELETE.matcher(command); m.find(); ) set(c, m.group(1) + " " + m.group(2), null);
        }
        callback.onResult(command == null ? CacheCleaner.HomeResult.NOT_ALLOWED : answer);
    }
}
