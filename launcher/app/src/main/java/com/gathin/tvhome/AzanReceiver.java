package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/**
 * The prayer-time alarm. Opens the azan (AzanActivity) when the TV is on, the prayer is still switched on and
 * the alarm is on time; then sets the next prayer's alarm. Over Live TV or an HDMI input it is a reminder
 * without sound, as those cannot be paused.
 * Dempo Home may open the azan over another app because its remote-key service is bound.
 */
public class AzanReceiver extends BroadcastReceiver {
    /** Opens the azan's card over whatever is on. */
    static void open(Context ctx, int prayer, boolean quiet) {
        Intent azanIntent = new Intent(ctx, AzanActivity.class)
                .putExtra("prayer", prayer)
                .putExtra(AzanActivity.EXTRA_QUIET, quiet)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);

        try {
            ctx.startActivity(azanIntent);
        } catch (Exception e) {
            Azan.note(ctx, "Direct launch error: " + e.getMessage());
        }

        // Also trigger via high-priority FullScreenIntent notification so system guarantees overlay on all Android versions
        Azan.showFullScreenNotification(ctx, prayer, azanIntent);
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        int prayer = intent.getIntExtra("prayer", -1);
        long at = intent.getLongExtra("at", 0);
        String zone = Azan.prefs(ctx).getString("zone", "");
        try {
            PowerManager pm = ctx.getSystemService(PowerManager.class);
            boolean awake = pm == null || pm.isInteractive();
            boolean onTime = Math.abs(System.currentTimeMillis() - at) <= Azan.LATE_MS;
            boolean masterOn = Azan.isMasterEnabled(ctx);
            boolean prayerOn = prayer >= 0 && Azan.on(ctx, prayer);
            // Known only while the remote-key service is on; otherwise the azan sounds as it always has.
            boolean liveTv = InputKeyService.liveTvInFront(Config.load(ctx).liveTvPackage);
            String name = prayer >= 0 && prayer < PrayerTimes.NAMES.length ? PrayerTimes.NAMES[prayer] : "?";
            if (masterOn && prayerOn && awake && onTime) {
                // Wake the TV out of its screensaver first.
                if (pm != null) {
                    @SuppressWarnings("deprecation")
                    PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                            | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "TvHome:azan");
                    wl.acquire(15_000);
                }
                // On a Ramadan day the prayer for breaking the fast opens first and calls the azan when it is said.
                if (prayer == IftarDua.MAGHRIB && IftarDua.due(ctx, at)) IftarDua.openThenAzan(ctx, liveTv);
                else open(ctx, prayer, liveTv);

                Azan.note(ctx, name + ": azan popup played, quiet=" + liveTv + " (in front: " + InputKeyService.front() + ")");
            } else {
                Azan.note(ctx, name + ": skipped, masterOn=" + masterOn + " prayerOn=" + prayerOn
                        + " tvAwake=" + awake + " onTime=" + onTime + " (in front: " + InputKeyService.front() + ")");
            }
        } finally {
            // The next prayer's alarm (this one is now in the past, so it is skipped).
            Azan.schedule(ctx, zone);
        }
    }
}
