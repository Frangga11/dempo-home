package com.gathin.tvhome;

import android.graphics.Typeface;
import android.widget.LinearLayout;

import java.util.Calendar;
import java.util.List;

import static com.gathin.tvhome.SettingsRows.*;

/**
 * Settings → Profile → Family: the people whose birthdays the TV remembers. Apart from the TV profiles above it
 * (who watches, avatar, settings). Added and changed from a phone on the home network; kept on this TV only.
 */
final class FamilySettings {
    private FamilySettings() { }

    /** The Profile page's row value: how many, or none yet. */
    static String summary(MainActivity activity) {
        int n = Family.all(activity).size();
        return n == 0 ? activity.getString(R.string.family_none)
                : activity.getResources().getQuantityString(R.plurals.family_count, n, n);
    }

    static void addPage(MainActivity activity, LinearLayout page, float density, Typeface font,
                        Runnable back, Runnable refresh) {
        page.addView(pageHeader(activity, density, font, R.drawable.ic_cake,
                activity.getString(R.string.family_title), activity.getString(R.string.family_page_summary), back));

        List<Family.Member> members = Family.all(activity);
        page.addView(buildCardRow(activity, density, font, "family.add",
                activity.getString(R.string.family_add_title), activity.getString(R.string.family_add_summary),
                null, () -> {
                    if (members.size() >= Family.MAX_MEMBERS) {
                        TvFeedback.show(activity, R.string.family_full, android.widget.Toast.LENGTH_LONG);
                        return;
                    }
                    activity.showFamilyQrDialog(null, refresh);
                }));

        if (!members.isEmpty()) addSectionHeader(page, font, activity.getString(R.string.family_members_section));
        Calendar today = Calendar.getInstance();
        for (Family.Member m : members) {
            String line = (m.place != null ? m.place + " · " : "") + Family.date(activity, m);
            LinearLayout row = buildCardRow(activity, density, font, "family.member." + m.id, m.name, line,
                    () -> {
                        int age = Family.age(m, today);
                        return Family.birthdaysOn(activity, today).stream().anyMatch(b -> b.id.equals(m.id))
                                ? activity.getString(R.string.family_today)
                                : age > 0 ? activity.getString(R.string.birthday_age, age) : "";
                    },
                    () -> memberSheet(activity, m, refresh));
            // The member's figure, in its own colours, where a row has its icon.
            android.widget.ImageView figure = new android.widget.ImageView(activity);
            figure.setImageResource(m.isWoman() ? R.drawable.ic_family_woman : R.drawable.ic_family_man);
            figure.setContentDescription(activity.getString(m.isWoman() ? R.string.family_woman : R.string.family_man));
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams((int) (30 * density), (int) (30 * density));
            flp.setMarginEnd((int) (12 * density));
            row.addView(figure, 0, flp);
            page.addView(row);
        }

        addSectionHeader(page, font, activity.getString(R.string.family_card_section));
        page.addView(buildSwitchRow(activity, density, font, "family.music",
                activity.getString(R.string.family_music_title), activity.getString(R.string.family_music_summary),
                Family.music(activity), on -> Family.setMusic(activity, on)));
    }

    /** One member: change from the phone, see the card, or remove. */
    private static void memberSheet(MainActivity activity, Family.Member m, Runnable refresh) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_cake, m.name,
                (m.place != null ? m.place + " · " : "") + Family.date(activity, m));
        sheet.row("family.edit", R.drawable.ic_upload, activity.getString(R.string.family_edit_title),
                activity.getString(R.string.family_edit_summary), null, () -> {
                    sheet.dialog.dismiss();
                    activity.showFamilyQrDialog(m.id, refresh);
                });
        sheet.row("family.preview", R.drawable.ic_play, activity.getString(R.string.family_preview_title),
                activity.getString(R.string.family_preview_summary), null, () -> {
                    sheet.dialog.dismiss();
                    activity.startActivity(new android.content.Intent(activity, BirthdayActivity.class)
                            .putExtra(BirthdayActivity.EXTRA_PREVIEW, m.id));
                });
        sheet.row("family.remove", R.drawable.ic_trash, activity.getString(R.string.family_remove_title), null, null,
                () -> {
                    sheet.dialog.dismiss();
                    SettingsSheet.question(activity, R.drawable.ic_trash,
                            activity.getString(R.string.family_remove_question, m.name),
                            activity.getString(R.string.family_remove_message),
                            activity.getString(R.string.family_remove_title), () -> {
                                Family.remove(activity, m.id);
                                if (refresh != null) refresh.run();
                            }).show(SettingsSheet.LIST_WIDTH_DP);
                });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }
}
