package com.gathin.tvhome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.util.Calendar;

/**
 * The prayer for breaking the fast, on Ramadan days, right at Maghrib. It comes before the azan: once it is said,
 * the azan's card opens above it, and it stays until the remote closes it. With the Maghrib azan switched off, an
 * alarm of its own opens it alone.
 */
public class IftarDua extends BroadcastReceiver {
    static final String KEY_ENABLED = "iftar_dua";
    static final int MAGHRIB = 4;
    private static final int REQUEST = 2;
    static final long NOT_SHOWN_MS = 4_000L;

    static boolean enabled(Context context) {
        return context.getSharedPreferences(RamadanMode.PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true);
    }

    static void setEnabled(Context context, boolean on) {
        context.getSharedPreferences(RamadanMode.PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    /** Whether the fast broken on the day of {@code atMs} is a Ramadan one (or the preview is on). */
    static boolean due(Context context, long atMs) {
        return enabled(context) && RamadanMode.fastingDay(context, atMs);
    }

    /** The prayer alone. {@code quiet}: without the recitation, over a broadcast that cannot be paused. */
    static void open(Context context, boolean quiet) {
        start(context, quiet, false);
    }

    /** The prayer, then the azan. Should Android hold the prayer's card back, the azan comes without it. */
    static void openThenAzan(Context context, boolean quiet) {
        Context app = context.getApplicationContext();
        start(app, quiet, true);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!IftarDuaActivity.tookTheAzan()) AzanReceiver.open(app, MAGHRIB, quiet);
        }, NOT_SHOWN_MS);
    }

    private static void start(Context context, boolean quiet, boolean thenAzan) {
        IftarDuaActivity.expect();
        try {
            context.startActivity(new Intent(context, IftarDuaActivity.class)
                    .putExtra(AzanActivity.EXTRA_QUIET, quiet)
                    .putExtra(IftarDuaActivity.EXTRA_THEN_AZAN, thenAzan)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (RuntimeException refused) {
            Log.w("TvHome.Iftar", "not shown: " + refused.getMessage());
        }
    }

    /** The alarm for the next Maghrib. It is set all year; the day itself decides whether anything shows. */
    static void schedule(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        long now = System.currentTimeMillis();
        for (int d = 0; d < 2; d++) {
            Calendar day = PrayerTimes.calendar(context);
            day.add(Calendar.DAY_OF_MONTH, d);
            long[] times = PrayerTimes.timesFor(context, day);
            if (times == null || times.length <= MAGHRIB || times[MAGHRIB] <= now + 5000) continue;
            Intent intent = new Intent(context, IftarDua.class).putExtra("at", times[MAGHRIB]);
            try {
                // RTC, not RTC_WAKEUP: a TV in standby stays asleep.
                alarms.setExact(AlarmManager.RTC, times[MAGHRIB], PendingIntent.getBroadcast(context, REQUEST, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            } catch (SecurityException refused) {
                Log.w("TvHome.Iftar", "exact alarms not allowed: " + refused.getMessage());
            }
            return;
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        long at = intent.getLongExtra("at", 0);
        PowerManager pm = context.getSystemService(PowerManager.class);
        boolean awake = pm == null || pm.isInteractive();
        boolean onTime = Math.abs(System.currentTimeMillis() - at) <= Azan.LATE_MS;
        boolean azanFirst = Azan.isMasterEnabled(context) && Azan.on(context, MAGHRIB);
        if (awake && onTime && !azanFirst && due(context, at)) {
            open(context, InputKeyService.liveTvInFront(Config.load(context).liveTvPackage));
        }
        schedule(context);
    }
}
