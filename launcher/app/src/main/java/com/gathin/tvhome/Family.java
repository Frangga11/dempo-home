package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.UUID;

/**
 * The family, for birthdays: name, what they are called at home, man or woman, where and when born, and the words to show on the day. Apart
 * from the TV profiles (who watches, avatar, settings): a grandmother needs no profile to have her birthday
 * remembered. Kept on this TV only: not in the settings backup, and Android's own backup is off.
 * <p>
 * On a birthday the card shows once each time the TV is turned on, over whatever comes up first: when the TV
 * starts (Home's first moment), when it wakes (the screen coming on, even with another app in front), and, if
 * neither was heard, the first time Home shows that day.
 */
final class Family {
    static final String PREFS = "family_members";
    static final String MAN = "m", WOMAN = "f";
    static final int MAX_MEMBERS = 30, MAX_NAME = 40, MAX_PLACE = 40, MAX_MESSAGE = 240, MAX_RELATION = 24;
    /** The household (father, mother, children), and everyone around it (grandparents, uncles, aunts…). */
    static final String CORE = "core", WIDE = "wide";
    private static final String KEY_LIST = "members", KEY_MUSIC = "music";
    /** This turn-on of the TV, and the one the card last showed in (see {@link #session}). */
    private static final String KEY_ON_BOOT = "on_boot", KEY_ON_SERIAL = "on_serial", KEY_OFF_SEEN = "off_seen";
    private static final String KEY_SHOWN_SESSION = "shown_session", KEY_SHOWN_DAY = "shown_day";
    private static final String TAG = "TvHome.Family";

    private Family() { }

    static final class Member {
        String id, name, relation, group, gender, place, message;
        /** The year may be unknown (0): then no age is shown. */
        int year, month, day;

        boolean isWoman() {
            return WOMAN.equals(gender);
        }

        boolean isWide() {
            return WIDE.equals(group);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("name", name).put("gender", gender)
                    .put("relation", relation == null ? "" : relation).put("group", group)
                    .put("place", place == null ? "" : place).put("message", message == null ? "" : message)
                    .put("year", year).put("month", month).put("day", day);
        }
    }

    // ---- The list --------------------------------------------------------------------------------------------

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Everyone, the oldest first whoever was filled in first; without a birth year, at the end. */
    static synchronized List<Member> all(Context c) {
        List<Member> out = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(prefs(c).getString(KEY_LIST, "[]"));
            for (int i = 0; i < list.length(); i++) {
                Member m = parse(list.optJSONObject(i), Calendar.getInstance());
                if (m != null && m.id != null) out.add(m);
            }
        } catch (JSONException broken) {
            Log.w(TAG, "family list unreadable: " + broken.getMessage());
        }
        out.sort(java.util.Comparator.<Member>comparingInt(m -> m.year > 0 ? m.year : Integer.MAX_VALUE)
                .thenComparingInt(m -> m.month).thenComparingInt(m -> m.day));
        return out;
    }

    static Member get(Context c, String id) {
        if (id == null) return null;
        for (Member m : all(c)) if (id.equals(m.id)) return m;
        return null;
    }

    /** Adds the member, or replaces the one with the same id. False when full or not saved. */
    static synchronized boolean save(Context c, Member member) {
        List<Member> list = all(c);
        if (member.id == null || member.id.isEmpty()) member.id = UUID.randomUUID().toString().substring(0, 12);
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(member.id)) {
                list.set(i, member);
                replaced = true;
            }
        }
        if (!replaced) {
            if (list.size() >= MAX_MEMBERS) return false;
            list.add(member);
        }
        return write(c, list);
    }

    static synchronized boolean remove(Context c, String id) {
        List<Member> list = all(c);
        boolean gone = list.removeIf(m -> m.id.equals(id));
        return gone && write(c, list);
    }

    private static boolean write(Context c, List<Member> list) {
        JSONArray out = new JSONArray();
        try {
            for (Member m : list) out.put(m.json());
        } catch (JSONException e) {
            return false;
        }
        return prefs(c).edit().putString(KEY_LIST, out.toString()).commit();
    }

    /**
     * A member from what a phone sent or the list holds, checked: a name, man or woman, a real date not in the
     * future. Null when anything is missing or wrong. Text is trimmed and kept to its length.
     */
    static Member parse(JSONObject o, Calendar today) {
        if (o == null) return null;
        Member m = new Member();
        m.id = clean(o.optString("id", ""), 40);
        if (m.id != null && !m.id.matches("[A-Za-z0-9-]{1,40}")) m.id = null;
        m.name = clean(o.optString("name", ""), MAX_NAME);
        m.relation = clean(o.optString("relation", "").replace('\n', ' '), MAX_RELATION);
        String group = o.optString("group", "");
        m.group = CORE.equals(group) || WIDE.equals(group) ? group : groupOf(m.relation);
        m.gender = o.optString("gender", "");
        m.place = clean(o.optString("place", ""), MAX_PLACE);
        m.message = clean(o.optString("message", ""), MAX_MESSAGE);
        m.year = o.optInt("year", 0);
        m.month = o.optInt("month", 0);
        m.day = o.optInt("day", 0);
        if (m.name == null || !(MAN.equals(m.gender) || WOMAN.equals(m.gender))) return null;
        if (m.month < 1 || m.month > 12 || m.day < 1) return null;
        int thisYear = today.get(Calendar.YEAR);
        if (m.year != 0 && (m.year < 1900 || m.year > thisYear)) return null;
        Calendar check = Calendar.getInstance();
        check.clear();
        check.set(m.year == 0 ? 2000 : m.year, m.month - 1, 1); // 2000 is a leap year: 29 February is allowed
        if (m.day > check.getActualMaximum(Calendar.DAY_OF_MONTH)) return null;
        if (m.year != 0) {
            check.set(Calendar.DAY_OF_MONTH, m.day);
            if (check.after(today)) return null;
        }
        return m;
    }

    /** What people call the household, and those around it; the phone's page suggests the group with the same words. */
    static final String CORE_WORDS = "ayah|bapak|bapa|papa|papi|abi|abah|buya|ibu|bunda|mama|mami|umi|ummi|emak|mamak|"
            + "suami|istri|anak|putra|putri|kakak|adik|abang|father|dad|mother|mom|mum|husband|wife|son|daughter|child";
    static final String WIDE_WORDS = "kakek|nenek|opa|oma|eyang|mbah|datuk|buyut|om|paman|tante|bibi|pakde|bude|paklik|"
            + "bulik|uwak|sepupu|keponakan|ponakan|cucu|cicit|mertua|menantu|ipar|besan|grandfather|grandmother|grandpa|"
            + "grandma|uncle|aunt|cousin|nephew|niece|grandson|granddaughter|grandchild";

    /** The group a word like "Anak ke-1" or "Ibu mertua" belongs to; nothing written yet: the household. */
    static String groupOf(String relation) {
        if (relation == null || relation.isEmpty()) return CORE;
        if (has(WIDE_WORDS, relation)) return WIDE;
        return has(CORE_WORDS, relation) ? CORE : WIDE;
    }

    private static boolean has(String words, String text) {
        return java.util.regex.Pattern.compile("\\b(" + words + ")\\b", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(text).find();
    }

    private static String clean(String s, int max) {
        if (s == null) return null;
        String t = s.replaceAll("[\\p{Cntrl}&&[^\\n]]", "").trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max).trim() : t;
    }

    // ---- Birthdays -------------------------------------------------------------------------------------------

    /** Whose birthday {@code day} is. Born on 29 February: the 28th in a year without one. */
    static List<Member> birthdaysOn(Context c, Calendar day) {
        List<Member> out = new ArrayList<>();
        int month = day.get(Calendar.MONTH) + 1, date = day.get(Calendar.DAY_OF_MONTH);
        boolean leap = new java.util.GregorianCalendar().isLeapYear(day.get(Calendar.YEAR));
        for (Member m : all(c)) {
            boolean match = m.month == month && m.day == date
                    || !leap && m.month == 2 && m.day == 29 && month == 2 && date == 28;
            if (match) out.add(m);
        }
        return out;
    }

    /** The age reached on {@code day}, or -1 when the year is not known. */
    static int age(Member m, Calendar day) {
        return m.year <= 0 ? -1 : day.get(Calendar.YEAR) - m.year;
    }

    static boolean music(Context c) {
        return prefs(c).getBoolean(KEY_MUSIC, true);
    }

    static void setMusic(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_MUSIC, on).apply();
    }

    /**
     * The screen came on. Only a real wake counts as the TV being turned on again: Android may tell the same
     * moment twice, and a wake without a screen-off before it is not a new one. On a birthday, the card shows.
     */
    static synchronized void screenOn(Context c) {
        SharedPreferences p = prefs(c);
        int boot = bootCount(c);
        if (p.getInt(KEY_ON_BOOT, -1) != boot) {
            // The first screen-on heard since the TV started is the start itself, not a second turn-on.
            p.edit().putInt(KEY_ON_BOOT, boot).putInt(KEY_ON_SERIAL, 0).putBoolean(KEY_OFF_SEEN, false).commit();
        } else if (p.getBoolean(KEY_OFF_SEEN, false)) {
            p.edit().putInt(KEY_ON_SERIAL, p.getInt(KEY_ON_SERIAL, 0) + 1).putBoolean(KEY_OFF_SEEN, false).commit();
        }
        showIfDue(c);
    }

    /** The screen went off: a card still showing goes, with its tune; the next screen-on is a new turn-on. */
    static synchronized void screenOff(Context c) {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit().putBoolean(KEY_OFF_SEEN, true);
        int boot = bootCount(c);
        if (p.getInt(KEY_ON_BOOT, -1) != boot) e.putInt(KEY_ON_BOOT, boot).putInt(KEY_ON_SERIAL, 0);
        e.commit();
        BirthdayCard.dismiss();
    }

    /**
     * This turn-on of the TV: the boot it is in (Android counts them) and the wakes since. A clock that is set
     * after the TV starts cannot make one turn-on look like two.
     */
    static String session(Context c) {
        SharedPreferences p = prefs(c);
        int boot = bootCount(c);
        return boot + "/" + (p.getInt(KEY_ON_BOOT, -1) == boot ? p.getInt(KEY_ON_SERIAL, 0) : 0);
    }

    private static int bootCount(Context c) {
        try {
            return android.provider.Settings.Global.getInt(c.getContentResolver(),
                    android.provider.Settings.Global.BOOT_COUNT, 0);
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }

    /** Whether the card is due {@code now}: someone's birthday today, and not yet shown this turn-on and day. */
    static boolean due(Context c, long now) {
        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(now);
        if (birthdaysOn(c, today).isEmpty()) return false;
        SharedPreferences p = prefs(c);
        return !(session(c).equals(p.getString(KEY_SHOWN_SESSION, null))
                && dayKey(today).equals(p.getString(KEY_SHOWN_DAY, null)));
    }

    private static String dayKey(Calendar day) {
        return day.get(Calendar.YEAR) + "-" + day.get(Calendar.DAY_OF_YEAR);
    }

    /**
     * Shows the card when it is due: at once, over whatever is on screen, so it comes before Home rather than
     * after it. Returns whether it is showing; when it cannot show yet (no permission to show over other apps,
     * and Home not in front), it stays due and Home shows it when it comes up.
     */
    static synchronized boolean showIfDue(Context c) {
        long now = System.currentTimeMillis();
        if (BirthdayCard.showing()) return true;
        if (!due(c, now)) return false;
        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(now);
        if (!BirthdayCard.show(c, birthdaysOn(c, today))) {
            Log.i(TAG, "birthday card waits for Home");
            return false;
        }
        prefs(c).edit().putString(KEY_SHOWN_SESSION, session(c)).putString(KEY_SHOWN_DAY, dayKey(today)).commit();
        Log.i(TAG, "birthday card shown");
        return true;
    }

    /** "22 Desember 1963", or "22 Desember" when the year is not known. */
    static String date(Context c, Member m) {
        java.util.Locale locale = c.getResources().getConfiguration().getLocales().get(0);
        Calendar when = Calendar.getInstance();
        when.clear();
        when.set(2000, m.month - 1, m.day);
        String dayMonth = new java.text.SimpleDateFormat("d MMMM", locale).format(when.getTime());
        return dayMonth + (m.year > 0 ? " " + m.year : "");
    }
}
