package com.gathin.tvhome;

import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

import static com.gathin.tvhome.SettingsRows.*;

/**
 * Settings → Profile → Family: the people whose birthdays the TV remembers. Apart from the TV profiles above it
 * (who watches, avatar, settings). Added and changed from a phone on the home network; kept on this TV only.
 */
final class FamilySettings {
    private FamilySettings() { }

    /** Whether the wider family's subtab is the one showing; only while it has someone in it. */
    private static boolean showWide;

    /**
     * The "Anggota keluarga" subtab of Profil › Daftar profil: add, the members, and the card's music. The household
     * comes alone until someone outside it is added; then the two groups each have a subtab.
     */
    static void addRows(MainActivity activity, LinearLayout page, float density, Typeface font, Runnable refresh) {
        List<Family.Member> members = Family.all(activity);
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Family.Member m : members) known.add(m.id);
        page.addView(buildCardRow(activity, density, font, "family.add",
                activity.getString(R.string.family_add_title), activity.getString(R.string.family_add_summary),
                null, () -> {
                    if (members.size() >= Family.MAX_MEMBERS) {
                        TvFeedback.show(activity, R.string.family_full, android.widget.Toast.LENGTH_LONG);
                        return;
                    }
                    activity.showFamilyQrDialog(null, () -> {
                        // The page opens on whoever was just added.
                        for (Family.Member now : Family.all(activity)) {
                            if (known.add(now.id)) showWide = now.isWide();
                        }
                        refresh.run();
                    });
                }));

        boolean anyWide = members.stream().anyMatch(Family.Member::isWide);
        if (!anyWide) showWide = false;
        if (anyWide) {
            TextView[] groups = ModernSettingsDialog.addSubtabs(activity, density, font, page, new String[]{
                    activity.getString(R.string.family_group_core), activity.getString(R.string.family_group_wide)},
                    showWide ? 1 : 0, target -> { });
            for (int i = 0; i < groups.length; i++) {
                String tag = GROUP_TAB + i;
                boolean wide = i == 1;
                groups[i].setTag(tag);
                groups[i].setOnClickListener(v -> {
                    SoundEffects.playSelect();
                    showWide = wide;
                    refresh.run();
                    page.post(() -> {
                        View again = page.findViewWithTag(tag);
                        if (again != null) again.requestFocus();
                    });
                });
            }
        } else if (!members.isEmpty()) {
            addSectionHeader(page, font, activity.getString(R.string.family_group_core));
        }
        boolean none = true;
        Calendar today = Calendar.getInstance();
        for (Family.Member m : members) {
            if (m.isWide() != showWide) continue;
            none = false;
            String line = about(activity, m);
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
            // Drawn far smaller than on the birthday card: averaged down, or its edges go rough.
            if (figure.getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
                ((android.graphics.drawable.BitmapDrawable) figure.getDrawable()).setMipMap(true);
            }
            figure.setContentDescription(activity.getString(m.isWoman() ? R.string.family_woman : R.string.family_man));
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams((int) (30 * density), (int) (30 * density));
            flp.setMarginEnd((int) (12 * density));
            row.addView(figure, 0, flp);
            page.addView(row);
        }

        if (none && anyWide) page.addView(caption(activity, density, font, activity.getString(R.string.family_group_empty)));

        addSectionHeader(page, font, activity.getString(R.string.family_card_section));
        page.addView(buildSwitchRow(activity, density, font, "family.music",
                activity.getString(R.string.family_music_title), activity.getString(R.string.family_music_summary),
                Family.music(activity), on -> Family.setMusic(activity, on)));
    }

    static final String GROUP_TAB = "family.group.";

    /**
     * Up and down past the two groups' subtabs, which stand side by side: down from Add reaches the one showing,
     * down from either its first member, and up goes back the same way.
     */
    static void chainGroups(LinearLayout page) {
        View add = page.findViewWithTag("family.add"), core = page.findViewWithTag(GROUP_TAB + 0);
        View wide = page.findViewWithTag(GROUP_TAB + 1);
        if (add == null || core == null || wide == null) return;
        View shown = showWide ? wide : core;
        View first = page.findViewById(wide.getNextFocusDownId());
        add.setNextFocusDownId(shown.getId());
        for (View tab : new View[]{core, wide}) {
            tab.setNextFocusUpId(add.getId());
            if (first != null) tab.setNextFocusDownId(first.getId());
        }
        if (first != null) first.setNextFocusUpId(shown.getId());
    }

    /** "Ayah · Pagar Alam · 22 Desember 1963". */
    private static String about(MainActivity activity, Family.Member m) {
        return (m.relation != null ? m.relation + " · " : "") + (m.place != null ? m.place + " · " : "")
                + Family.date(activity, m);
    }

    private static TextView caption(MainActivity activity, float density, Typeface font, String words) {
        TextView t = new TextView(activity);
        t.setText(words);
        t.setTypeface(font);
        t.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        t.setTextColor(TvUiTokens.TEXT_SECONDARY);
        t.setPadding((int) (8 * density), (int) (8 * density), (int) (8 * density), (int) (8 * density));
        return t;
    }

    /** One member: change from the phone, see the card, or remove. */
    private static void memberSheet(MainActivity activity, Family.Member m, Runnable refresh) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_cake, m.name,
                about(activity, m));
        sheet.row("family.edit", R.drawable.ic_upload, activity.getString(R.string.family_edit_title),
                activity.getString(R.string.family_edit_summary), null, () -> {
                    sheet.dialog.dismiss();
                    activity.showFamilyQrDialog(m.id, refresh);
                });
        sheet.row("family.preview", R.drawable.ic_play, activity.getString(R.string.family_preview_title),
                activity.getString(R.string.family_preview_summary), null, () -> {
                    sheet.dialog.dismiss();
                    BirthdayCard.preview(activity, m);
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
