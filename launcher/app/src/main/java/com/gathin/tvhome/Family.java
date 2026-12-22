package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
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
 * The family, for birthdays: name, man or woman, where and when born, and the words to show on the day. Apart
 * from the TV profiles (who watches, avatar, settings): a grandmother needs no profile to have her birthday
 * remembered. Kept on this TV only: not in the settings backup, and Android's own backup is off.
 * <p>
 * On a birthday the card shows each time the TV is turned on, before Home: when the TV starts, when it wakes
 * (the Home button service hears the screen come on, even with another app in front), and, if neither was
 * heard, the first time Home shows that day.
 */
final class Family {
    static final String PREFS = "family_members";
    static final String MAN = "m", WOMAN = "f";
    static final int MAX_MEMBERS = 30, MAX_NAME = 40, MAX_PLACE = 40, MAX_MESSAGE = 240;
    private static final String KEY_LIST = "members", KEY_MUSIC = "music";
    private static final String KEY_SCREEN_ON = "screen_on_at", KEY_SHOWN = "shown_at";
    private static final String TAG = "TvHome.Family";

    private Family() { }

    static final class Member {
        String id, name, gender, place, message;
        /** The year may be unknown (0): then no age is shown. */
        int year, month, day;

        boolean isWoman() {
            return WOMAN.equals(gender);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("name", name).put("gender", gender)
                    .put("place", place == null ? "" : place).put("message", message == null ? "" : message)
                    .put("year", year).put("month", month).put("day", day);
        }
    }

    // ---- The list --------------------------------------------------------------------------------------------

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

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

    /** The TV was turned on or woke: on a birthday, the card shows. */
    static void screenOn(Context c) {
        prefs(c).edit().putLong(KEY_SCREEN_ON, System.currentTimeMillis()).apply();
        showIfDue(c);
    }

    /**
     * Whether the card is due {@code now}: someone's birthday today, and not yet shown since the TV was last
     * turned on (or, when that was never heard, not yet today).
     */
    static boolean due(Context c, long now) {
        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(now);
        if (birthdaysOn(c, today).isEmpty()) return false;
        Calendar midnight = (Calendar) today.clone();
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        long turnedOn = Math.max(prefs(c).getLong(KEY_SCREEN_ON, 0), midnight.getTimeInMillis());
        return prefs(c).getLong(KEY_SHOWN, 0) < turnedOn;
    }

    /** Shows the card when it is due. Returns whether it was started. */
    static synchronized boolean showIfDue(Context c) {
        long now = System.currentTimeMillis();
        if (!due(c, now)) return false;
        prefs(c).edit().putLong(KEY_SHOWN, now).apply();
        try {
            c.startActivity(new Intent(c, BirthdayActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            Log.i(TAG, "birthday card shown");
            return true;
        } catch (RuntimeException blocked) {
            // Android refused a start from the background; Home shows it when it comes up.
            prefs(c).edit().putLong(KEY_SHOWN, 0).apply();
            Log.w(TAG, "birthday card not shown: " + blocked.getMessage());
            return false;
        }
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
