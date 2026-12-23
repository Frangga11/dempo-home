package com.gathin.tvhome;

import android.app.Activity;

/**
 * Tries the corner reminder on this TV and asks whether its words are seen whole. A TV that cuts the edge off the
 * picture gets the reminder lower, and the example shows again there. From Settings and from the first setup.
 */
final class CornerNoticeCheck {
    private CornerNoticeCheck() { }

    static void ask(Activity activity, Runnable done) {
        PrayerSoonReceiver.show(activity, 4, System.currentTimeMillis() + PrayerSoonReceiver.MINUTES * 60_000L);
        boolean lowered = CornerNotice.lowered(activity);
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_layers,
                activity.getString(R.string.corner_check_title), activity.getString(R.string.corner_check_summary));
        sheet.choice("corner.whole", 0, activity.getString(R.string.corner_check_whole), null, true, () -> {
            CornerNotice.setChecked(activity);
            CornerNotice.clear();
            if (done != null) done.run();
        });
        sheet.choice("corner.move", 0,
                activity.getString(lowered ? R.string.corner_check_raise : R.string.corner_check_cut),
                activity.getString(lowered ? R.string.corner_check_raise_summary : R.string.corner_check_cut_summary),
                false, () -> {
                    CornerNotice.setLowered(activity, !lowered);
                    ask(activity, done);
                });
        sheet.show(SettingsSheet.QUESTION_WIDTH_DP);
    }
}
