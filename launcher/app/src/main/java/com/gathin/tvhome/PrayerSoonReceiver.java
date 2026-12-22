package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.util.Log;

import java.util.Locale;

/**
 * Five minutes before a prayer: a small card in the corner, over whatever is on, that leaves by itself. The azan
 * itself comes at its time as before. A TV asleep at that moment gets nothing; a reminder delivered late is dropped.
 */
public class PrayerSoonReceiver extends BroadcastReceiver {
    static final int MINUTES = 5;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        int prayer = intent.getIntExtra("prayer", -1);
        long at = intent.getLongExtra("at", 0);
        long now = System.currentTimeMillis();
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        boolean awake = pm == null || pm.isInteractive();
        boolean onTime = now >= at - MINUTES * 60_000L - Azan.LATE_MS && now < at;
        if (prayer < 0 || !awake || !onTime || !Azan.isMasterEnabled(ctx) || !Azan.on(ctx, prayer)
                || !Azan.soonEnabled(ctx)) {
            Log.i("TvHome.Azan", "reminder skipped: prayer " + prayer + " awake=" + awake + " onTime=" + onTime);
            return;
        }
        show(ctx, prayer, at);
    }

    /** The card for {@code prayer} due at {@code at}; also the Settings test. */
    static boolean show(Context context, int prayer, long at) {
        Context ctx = LocaleContext.wrap(context);
        String[] names = AppLanguage.getPrayerNames(ctx);
        String name = prayer >= 0 && prayer < names.length ? names[prayer] : "";
        java.util.Calendar c = java.util.Calendar.getInstance(PrayerTimes.getPrayerTimeZone(ctx));
        c.setTimeInMillis(at);
        String clock = String.format(Locale.ROOT, "%02d.%02d", c.get(java.util.Calendar.HOUR_OF_DAY),
                c.get(java.util.Calendar.MINUTE));
        String detail = ctx.getString(R.string.prayer_soon_detail, clock, PrayerTimes.sourceLabel(ctx));
        boolean shown = CornerNotice.show(ctx, CornerNotice.PRAYER_SOON, R.drawable.ic_mosque,
                ctx.getString(R.string.prayer_soon_title, name, MINUTES), detail);
        Azan.note(ctx, name + ": reminder " + (shown ? "shown" : "not shown (no permission, Home not in front)"));
        return shown;
    }
}
