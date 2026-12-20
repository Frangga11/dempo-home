package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

import static com.gathin.tvhome.SettingsRows.*;

/** Settings → Profile → Watch timer: the page, and the popups that open from it. */
final class WatchTimerSettings {
    private WatchTimerSettings() { }

    /** The value on the Profile page's row: what ends next, or that nothing is set. */
    static String summary(MainActivity activity) {
        long now = System.currentTimeMillis();
        WatchTimer.Plan plan = WatchTimer.plan(activity, now);
        if (!plan.active()) return activity.getString(R.string.device_service_disabled);
        return activity.getString(R.string.watch_timer_off_at, WatchTimerActivity.clock(minuteOfDay(plan.deadline)));
    }

    static void addPage(MainActivity activity, LinearLayout page, float density, Typeface font,
                        Runnable back, Runnable refresh) {
        page.addView(pageHeader(activity, density, font, R.drawable.ic_timer,
                activity.getString(R.string.watch_timer_title), activity.getString(R.string.watch_timer_page_summary), back));

        // What happens next, counting down while the page is open.
        LinearLayout status = buildCardRow(activity, density, font, "timer.status",
                activity.getString(R.string.watch_timer_status_title), " ", () -> "", null);
        TextView statusTitle = (TextView) ((LinearLayout) status.getChildAt(1)).getChildAt(0);
        TextView statusLine = (TextView) ((LinearLayout) status.getChildAt(1)).getChildAt(1);
        LinearLayout end = (LinearLayout) status.getChildAt(status.getChildCount() - 1);
        end.removeAllViews();
        TextView left = new TextView(activity);
        left.setTag("timer.left");
        left.setTextSize(22f);
        left.setTypeface(font, Typeface.BOLD);
        left.setTextColor(TvUiTokens.TEXT_PRIMARY);
        end.addView(left);
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            long now = System.currentTimeMillis();
            WatchTimer.Plan plan = WatchTimer.plan(activity, now);
            if (!plan.active()) {
                statusTitle.setText(R.string.watch_timer_none_title);
                statusLine.setText(R.string.watch_timer_none_summary);
                left.setText("");
            } else {
                statusTitle.setText(activity.getString(R.string.watch_timer_off_at,
                        WatchTimerActivity.clock(minuteOfDay(plan.deadline))));
                statusLine.setText(WatchTimerActivity.reason(activity, plan.reason));
                left.setText(countdown(plan.deadline - now));
            }
            if (status.isAttachedToWindow()) status.postDelayed(tick[0], 1000);
        };
        status.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.removeCallbacks(tick[0]);
                tick[0].run();
            }

            @Override public void onViewDetachedFromWindow(View v) {
                v.removeCallbacks(tick[0]);
            }
        });
        tick[0].run();
        page.addView(status);

        if (!WatchTimer.canTurnOff(activity)) {
            page.addView(buildCardRow(activity, density, font, "timer.service",
                    activity.getString(R.string.watch_timer_service_title),
                    activity.getString(R.string.watch_timer_service_summary),
                    () -> activity.getString(R.string.device_service_disabled),
                    () -> ModernSettingsDialog.showHomeService(activity, null)));
        }

        addSectionHeader(page, font, activity.getString(R.string.watch_timer_session_section));
        boolean running = WatchTimer.sessionEnd(activity) > System.currentTimeMillis();
        if (!running) {
            page.addView(buildCardRow(activity, density, font, "timer.start",
                    activity.getString(R.string.watch_timer_start_title),
                    activity.getString(R.string.watch_timer_start_summary),
                    () -> WatchTimerActivity.minutes(activity, WatchTimer.sessionMinutes(activity)),
                    () -> startTimer(activity, refresh)));
        } else {
            page.addView(buildCardRow(activity, density, font, "timer.add",
                    activity.getString(R.string.watch_timer_more, WatchTimer.EXTEND_MINUTES),
                    activity.getString(R.string.watch_timer_add_summary), null,
                    () -> guarded(activity, () -> {
                        WatchTimer.extendSession(activity, WatchTimer.EXTEND_MINUTES);
                        refresh.run();
                    })));
            page.addView(buildCardRow(activity, density, font, "timer.stop",
                    activity.getString(R.string.watch_timer_stop_title),
                    activity.getString(R.string.watch_timer_stop_summary), null,
                    () -> guarded(activity, () -> {
                        WatchTimer.stopSession(activity);
                        refresh.run();
                    })));
        }

        addSectionHeader(page, font, activity.getString(R.string.watch_timer_daily_section));
        page.addView(buildCardRow(activity, density, font, "timer.daily",
                activity.getString(R.string.watch_timer_daily_title),
                activity.getString(R.string.watch_timer_daily_summary),
                () -> WatchTimer.dailyLimit(activity) == 0 ? activity.getString(R.string.device_service_disabled)
                        : WatchTimerActivity.minutes(activity, WatchTimer.dailyLimit(activity)),
                () -> guarded(activity, () -> pickDaily(activity, refresh))));
        page.addView(buildCardRow(activity, density, font, "timer.used",
                activity.getString(R.string.watch_timer_used_title),
                activity.getString(R.string.watch_timer_used_summary),
                () -> WatchTimerActivity.minutes(activity,
                        (int) (WatchTimer.usedToday(activity, System.currentTimeMillis()) / 60_000L)), null));

        addSectionHeader(page, font, activity.getString(R.string.watch_timer_bedtime_section));
        page.addView(buildSwitchRow(activity, density, font, "timer.bedtime",
                activity.getString(R.string.watch_timer_bedtime_title),
                activity.getString(R.string.watch_timer_bedtime_summary),
                WatchTimer.bedtimeOn(activity), on -> {
                    if (on) {
                        WatchTimer.setBedtime(activity, true);
                        refresh.run();
                    } else {
                        guardedOr(activity, () -> WatchTimer.setBedtime(activity, false), refresh);
                    }
                }));
        page.addView(buildCardRow(activity, density, font, "timer.bed-start",
                activity.getString(R.string.watch_timer_bed_start_title),
                activity.getString(R.string.watch_timer_bed_start_summary),
                () -> WatchTimerActivity.clock(WatchTimer.bedStart(activity)),
                () -> guarded(activity, () -> pickClock(activity, R.string.watch_timer_bed_start_title,
                        WatchTimer.bedStart(activity), minute -> {
                            WatchTimer.setBedStart(activity, minute);
                            refresh.run();
                        }))));
        page.addView(buildCardRow(activity, density, font, "timer.bed-end",
                activity.getString(R.string.watch_timer_bed_end_title),
                activity.getString(R.string.watch_timer_bed_end_summary),
                () -> WatchTimerActivity.clock(WatchTimer.bedEnd(activity)),
                () -> guarded(activity, () -> pickClock(activity, R.string.watch_timer_bed_end_title,
                        WatchTimer.bedEnd(activity), minute -> {
                            WatchTimer.setBedEnd(activity, minute);
                            refresh.run();
                        }))));

        addSectionHeader(page, font, activity.getString(R.string.watch_timer_end_section));
        page.addView(buildCardRow(activity, density, font, "timer.warn",
                activity.getString(R.string.watch_timer_warn_title),
                activity.getString(R.string.watch_timer_warn_summary),
                () -> warnLabel(activity, WatchTimer.warnMinutes(activity)),
                () -> guarded(activity, () -> pickWarn(activity, refresh))));
        page.addView(buildCardRow(activity, density, font, "timer.auto-off",
                activity.getString(R.string.watch_timer_auto_off_title),
                activity.getString(R.string.watch_timer_auto_off_summary),
                () -> autoOffLabel(activity, WatchTimer.autoOffMinutes(activity)),
                () -> guarded(activity, () -> pickAutoOff(activity, refresh))));
        page.addView(buildCardRow(activity, density, font, "timer.end",
                activity.getString(R.string.watch_timer_end_title),
                activity.getString(R.string.watch_timer_end_summary),
                () -> activity.getString(WatchTimer.END_POWER_OFF.equals(WatchTimer.endAction(activity))
                        ? R.string.watch_timer_end_off : R.string.watch_timer_end_sleep),
                () -> guarded(activity, () -> pickEnd(activity, refresh))));
        page.addView(buildSwitchRow(activity, density, font, "timer.pin",
                activity.getString(R.string.watch_timer_pin_switch_title),
                activity.getString(R.string.watch_timer_pin_switch_summary),
                WatchTimer.pinProtected(activity), on -> {
                    if (on) {
                        WatchTimer.setPinProtected(activity, true);
                        refresh.run();
                    } else {
                        guardedOr(activity, () -> WatchTimer.setPinProtected(activity, false), refresh);
                    }
                }));
    }

    /** Runs {@code change} at once, or after the parent PIN when the timer is protected. */
    static void guarded(MainActivity activity, Runnable change) {
        if (!WatchTimer.pinProtected(activity)) {
            change.run();
            return;
        }
        ChildModeManager.promptPin(activity, activity.getString(R.string.watch_timer_pin_title),
                activity.getString(R.string.watch_timer_pin_change), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        change.run();
                    }

                    @Override public void onCancelled() { }
                });
    }

    /** As {@link #guarded}, and the page is drawn again either way, so a switch shows what is true. */
    private static void guardedOr(MainActivity activity, Runnable change, Runnable refresh) {
        if (!WatchTimer.pinProtected(activity)) {
            change.run();
            refresh.run();
            return;
        }
        ChildModeManager.promptPin(activity, activity.getString(R.string.watch_timer_pin_title),
                activity.getString(R.string.watch_timer_pin_change), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        change.run();
                        refresh.run();
                    }

                    @Override public void onCancelled() {
                        refresh.run();
                    }
                });
    }

    /** The timer's picker; {@code refresh} may be null. */
    static AlertDialog startTimer(android.app.Activity activity, Runnable refresh) {
        ValuePicker.Spec spec = new ValuePicker.Spec();
        spec.icon = R.drawable.ic_timer;
        spec.title = activity.getString(R.string.watch_timer_start_title);
        spec.summary = activity.getString(R.string.watch_timer_start_summary);
        spec.value = WatchTimer.sessionMinutes(activity);
        spec.min = 5;
        spec.max = 360;
        spec.step = 5;
        spec.quick = new int[]{15, 30, 45, 60, 120};
        spec.label = minutes -> WatchTimerActivity.minutes(activity, minutes);
        spec.hint = minutes -> activity.getString(R.string.watch_timer_off_at,
                WatchTimerActivity.clock(minuteOfDay(System.currentTimeMillis() + minutes * 60_000L)));
        spec.action = activity.getString(R.string.watch_timer_start_action);
        return ValuePicker.show(activity, spec, minutes -> {
            WatchTimer.startSession(activity, minutes, System.currentTimeMillis());
            TvFeedback.show(activity, activity.getString(R.string.watch_timer_started,
                    WatchTimerActivity.minutes(activity, minutes)), android.widget.Toast.LENGTH_LONG);
            if (refresh != null) refresh.run();
        });
    }

    private static void pickDaily(MainActivity activity, Runnable refresh) {
        ValuePicker.Spec spec = new ValuePicker.Spec();
        spec.icon = R.drawable.ic_timer;
        spec.title = activity.getString(R.string.watch_timer_daily_title);
        spec.summary = activity.getString(R.string.watch_timer_daily_summary);
        spec.value = WatchTimer.dailyLimit(activity) == 0 ? 120 : WatchTimer.dailyLimit(activity);
        spec.min = 0;
        spec.max = 12 * 60;
        spec.step = 15;
        spec.quick = new int[]{0, 60, 120, 180, 240};
        spec.label = minutes -> minutes == 0 ? activity.getString(R.string.device_service_disabled)
                : WatchTimerActivity.minutes(activity, minutes);
        spec.hint = minutes -> {
            if (minutes == 0) return activity.getString(R.string.watch_timer_daily_off_hint);
            long used = WatchTimer.usedToday(activity, System.currentTimeMillis()) / 60_000L;
            return activity.getString(R.string.watch_timer_daily_left_hint,
                    WatchTimerActivity.minutes(activity, (int) Math.max(0, minutes - used)));
        };
        spec.action = activity.getString(R.string.save_action);
        ValuePicker.show(activity, spec, minutes -> {
            WatchTimer.setDailyLimit(activity, minutes);
            refresh.run();
        });
    }

    private static void pickClock(MainActivity activity, int title, int current,
                                  java.util.function.IntConsumer chosen) {
        ValuePicker.Spec spec = new ValuePicker.Spec();
        spec.icon = R.drawable.ic_sleep;
        spec.title = activity.getString(title);
        spec.summary = activity.getString(R.string.watch_timer_clock_summary);
        spec.value = current;
        spec.min = 0;
        spec.max = 24 * 60 - 15;
        spec.step = 15;
        spec.wraps = true;
        spec.quick = new int[]{19 * 60, 20 * 60 + 30, 21 * 60, 22 * 60, 5 * 60};
        spec.label = WatchTimerActivity::clock;
        spec.action = activity.getString(R.string.save_action);
        ValuePicker.show(activity, spec, chosen);
    }

    private static void pickWarn(MainActivity activity, Runnable refresh) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_timer,
                activity.getString(R.string.watch_timer_warn_title), activity.getString(R.string.watch_timer_warn_summary));
        int current = WatchTimer.warnMinutes(activity);
        for (int minutes : new int[]{1, 5, 10, 15}) {
            sheet.choice("timer.warn." + minutes, 0, warnLabel(activity, minutes), null, minutes == current, () -> {
                WatchTimer.setWarnMinutes(activity, minutes);
                refresh.run();
            });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void pickEnd(MainActivity activity, Runnable refresh) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_power,
                activity.getString(R.string.watch_timer_end_title), activity.getString(R.string.watch_timer_end_summary));
        String current = WatchTimer.endAction(activity);
        sheet.choice("timer.end.sleep", R.drawable.ic_sleep, activity.getString(R.string.watch_timer_end_sleep),
                activity.getString(R.string.watch_timer_end_sleep_summary), !WatchTimer.END_POWER_OFF.equals(current), () -> {
                    WatchTimer.setEndAction(activity, WatchTimer.END_SLEEP);
                    refresh.run();
                });
        sheet.choice("timer.end.off", R.drawable.ic_power, activity.getString(R.string.watch_timer_end_off),
                activity.getString(R.string.watch_timer_end_off_summary), WatchTimer.END_POWER_OFF.equals(current), () -> {
                    WatchTimer.setEndAction(activity, WatchTimer.END_POWER_OFF);
                    refresh.run();
                });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static void pickAutoOff(MainActivity activity, Runnable refresh) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_sleep,
                activity.getString(R.string.watch_timer_auto_off_title),
                activity.getString(R.string.watch_timer_auto_off_summary));
        int current = WatchTimer.autoOffMinutes(activity);
        for (int minutes : new int[]{0, 5, 10, 30}) {
            sheet.choice("timer.auto-off." + minutes, 0, autoOffLabel(activity, minutes), null, minutes == current, () -> {
                WatchTimer.setAutoOffMinutes(activity, minutes);
                refresh.run();
            });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private static String autoOffLabel(MainActivity activity, int minutes) {
        return minutes == 0 ? activity.getString(R.string.watch_timer_auto_off_never)
                : activity.getString(R.string.watch_timer_auto_off_after, WatchTimerActivity.minutes(activity, minutes));
    }

    private static String warnLabel(MainActivity activity, int minutes) {
        return activity.getString(R.string.watch_timer_warn_value, WatchTimerActivity.minutes(activity, minutes));
    }

    static int minuteOfDay(long when) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(when);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** "1:05:09" or "42:10". */
    static String countdown(long ms) {
        long seconds = Math.max(0L, (ms + 999) / 1000);
        long h = seconds / 3600, m = seconds / 60 % 60, s = seconds % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.ROOT, "%d:%02d", m, s);
    }
}
