package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.util.Log;

/**
 * One step of the watch timer: the warning, "time is up", or standby when nobody answered it. Each step looks at the plan again
 * first, because more time may have been given or a limit changed since the alarm was set.
 * After a restart the screen is on: the sitting starts counting, and bedtime applies at once.
 */
public class WatchTimerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (ctx == null || intent == null) return;
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            WatchTimer.onProcessStart(ctx);
            return;
        }
        if (!WatchTimer.ACTION_ALARM.equals(intent.getAction())) return;
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) return;
        long now = System.currentTimeMillis();
        WatchTimer.Plan plan = WatchTimer.plan(ctx, now);
        if (!plan.active()) return;
        int stage = intent.getIntExtra("stage", 0);
        if (WatchTimer.timeIsUp(ctx, now)) {
            if (stage == WatchTimer.STAGE_AUTO_OFF) {
                // Nobody answered the "time is up" screen for as long as was chosen.
                WatchTimer.turnOff(ctx);
                return;
            }
            WatchTimer.markTimeUp(ctx, now);
            show(ctx, WatchTimerActivity.MODE_TIME_UP);
        } else if (stage == WatchTimer.STAGE_WARN) {
            warn(ctx, plan, now);
        }
        WatchTimer.reschedule(ctx);
    }

    /** The screen can come back after Home or a restart: the launcher asks this whenever it is shown. */
    static void showIfTimeIsUp(Context ctx) {
        long now = System.currentTimeMillis();
        if (!WatchTimer.timeIsUp(ctx, now)) return;
        WatchTimer.markTimeUp(ctx, now);
        WatchTimer.reschedule(ctx);
        show(ctx, WatchTimerActivity.MODE_TIME_UP);
    }

    /**
     * "Almost time": a corner card that leaves the remote with the show and goes after ten seconds. Without the
     * permission to show over other apps, and Home not in front, the warning card of old takes its place.
     */
    static void warn(Context context, WatchTimer.Plan plan, long now) {
        Context ctx = LocaleContext.wrap(context);
        long minutes = Math.max(1L, (plan.deadline - now + 59_999) / 60_000);
        String detail = ctx.getResources().getQuantityString(R.plurals.watch_timer_minutes_left, (int) minutes,
                (int) minutes) + " · " + WatchTimerActivity.reason(ctx, plan.reason);
        if (!CornerNotice.show(ctx, CornerNotice.WATCH_TIMER, R.drawable.ic_timer,
                ctx.getString(R.string.watch_timer_soon), detail)) {
            show(context, WatchTimerActivity.MODE_WARN);
        }
    }

    /** The card over whatever is on screen. Without it, the end still comes at its time. */
    static void show(Context ctx, int mode) {
        try {
            ctx.startActivity(new Intent(ctx, WatchTimerActivity.class)
                    .putExtra(WatchTimerActivity.EXTRA_MODE, mode)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException blocked) {
            Log.w("TvHome.WatchTimer", "card not shown: " + blocked.getMessage());
        }
    }
}
