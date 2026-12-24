package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Calendar;

/** The family list behind the birthday card: what is accepted, whose day it is, and when the card is due. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class FamilyTest {
    private Context context;

    @Before
    public void clean() {
        context = RuntimeEnvironment.getApplication();
        Family.prefs(context).edit().clear().commit();
    }

    @org.junit.After
    public void noCardLeft() {
        BirthdayCard.dismiss();
        idle();
    }

    private static Calendar day(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, 12, 0);
        return c;
    }

    private static JSONObject person(String name, String gender, int y, int m, int d) throws Exception {
        return new JSONObject().put("name", name).put("gender", gender).put("place", " Pagar Alam ")
                .put("year", y).put("month", m).put("day", d).put("message", "Sehat selalu");
    }

    @Test
    public void onlyARealPersonWithARealDateIsAccepted() throws Exception {
        Calendar today = day(2026, 12, 22);
        Family.Member ok = Family.parse(person("Ibu Siti", Family.WOMAN, 1963, 12, 22), today);
        assertNotNull(ok);
        assertEquals("Pagar Alam", ok.place);
        assertNull("no name", Family.parse(person("  ", Family.WOMAN, 1963, 12, 22), today));
        assertNull("man or woman", Family.parse(person("Andi", "x", 1990, 1, 1), today));
        assertNull("30 February", Family.parse(person("Andi", Family.MAN, 1990, 2, 30), today));
        assertNotNull("29 February of a leap year", Family.parse(person("Andi", Family.MAN, 1960, 2, 29), today));
        assertNull("29 February of another year", Family.parse(person("Andi", Family.MAN, 1961, 2, 29), today));
        assertNull("not born yet", Family.parse(person("Bayi", Family.MAN, 2026, 12, 23), today));
        assertNull("too old to be true", Family.parse(person("Andi", Family.MAN, 1850, 1, 1), today));
        String longName = new String(new char[80]).replace('\0', 'a');
        assertEquals(Family.MAX_NAME, Family.parse(person(longName, Family.MAN, 1990, 1, 1), today).name.length());
    }

    @Test
    public void bornOnLeapDayIsRememberedEveryYear() throws Exception {
        Family.Member m = Family.parse(person("Kakek", Family.MAN, 1952, 2, 29), day(2026, 12, 22));
        assertTrue(Family.save(context, m));
        assertEquals("28 February in a year without a 29th", 1, Family.birthdaysOn(context, day(2027, 2, 28)).size());
        assertEquals(1, Family.birthdaysOn(context, day(2028, 2, 29)).size());
        assertEquals("not both days of a leap year", 0, Family.birthdaysOn(context, day(2028, 2, 28)).size());
        assertEquals(76, Family.age(m, day(2028, 2, 29)));
    }

    @Test
    public void savingKeepsTheIdChangingReplacesRemovingForgets() throws Exception {
        Family.Member m = Family.parse(person("Ibu Siti", Family.WOMAN, 1963, 12, 22), day(2026, 12, 22));
        assertTrue(Family.save(context, m));
        assertNotNull(m.id);
        Family.Member changed = Family.parse(person("Ibu Siti Aminah", Family.WOMAN, 1963, 12, 22), day(2026, 12, 22));
        changed.id = m.id;
        assertTrue(Family.save(context, changed));
        assertEquals(1, Family.all(context).size());
        assertEquals("Ibu Siti Aminah", Family.get(context, m.id).name);
        assertTrue(Family.remove(context, m.id));
        assertTrue(Family.all(context).isEmpty());
    }

    @Test
    public void theOldestComesFirstWhoeverWasFilledInFirst() throws Exception {
        Calendar today = day(2026, 12, 22);
        Family.save(context, Family.parse(person("Anak kedua", Family.WOMAN, 2015, 3, 1), today));
        Family.save(context, Family.parse(person("Tanpa tahun", Family.MAN, 0, 1, 1), today));
        Family.save(context, Family.parse(person("Ayah", Family.MAN, 1985, 6, 2), today));
        Family.save(context, Family.parse(person("Kembar kecil", Family.MAN, 2012, 8, 9), today));
        Family.save(context, Family.parse(person("Kakek", Family.MAN, 1950, 9, 9), today));
        Family.save(context, Family.parse(person("Kembar besar", Family.MAN, 2012, 8, 8), today));
        StringBuilder order = new StringBuilder();
        for (Family.Member m : Family.all(context)) order.append(m.name).append('|');
        assertEquals("Kakek|Ayah|Kembar besar|Kembar kecil|Anak kedua|Tanpa tahun|", order.toString());
    }

    @Test
    public void whatSomeoneIsCalledPicksTheGroupAndTheirOwnChoiceWins() throws Exception {
        for (String s : new String[]{"Ayah", "ibu", "Anak ke 1", "Anak ke-2", "Kakak", "Istri", ""}) {
            assertEquals(s, Family.CORE, Family.groupOf(s));
        }
        for (String s : new String[]{"Kakek", "Nenek", "Om", "Bibi", "Ibu mertua", "Anak om Budi", "Kakak ipar", "Pengasuh"}) {
            assertEquals(s, Family.WIDE, Family.groupOf(s));
        }
        Calendar today = day(2026, 12, 22);
        Family.Member m = Family.parse(person("Siti", Family.WOMAN, 1963, 12, 22).put("relation", " Nenek "), today);
        assertEquals("Nenek", m.relation);
        assertTrue(m.isWide());
        assertTrue(Family.save(context, m));
        assertTrue("kept", Family.get(context, m.id).isWide());
        Family.Member chosen = Family.parse(person("Siti", Family.WOMAN, 1963, 12, 22).put("relation", "Nenek")
                .put("group", Family.CORE), today);
        assertFalse("a grandmother of the household, when they say so", chosen.isWide());
        assertFalse("someone saved before there were groups", Family.parse(person("Andi", Family.MAN, 1990, 1, 1), today).isWide());
    }

    @Test
    public void theCardShowsOncePerTurningOnEvenWhenAndroidSaysItTwice() throws Exception {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        Calendar now = Calendar.getInstance();
        assertFalse("nobody", Family.due(context, now.getTimeInMillis()));
        Family.Member m = Family.parse(person("Ibu", Family.WOMAN, 1960, now.get(Calendar.MONTH) + 1,
                now.get(Calendar.DAY_OF_MONTH)), Calendar.getInstance());
        assertNotNull(m);
        Family.save(context, m);
        long t = now.getTimeInMillis();
        assertTrue("today, not yet shown", Family.due(context, t));
        assertTrue(Family.showIfDue(context));
        assertTrue(BirthdayCard.showing());
        BirthdayCard.dismiss();
        idle();
        assertFalse("shown this turn-on", Family.due(context, t + 1000));
        // Android may report the same wake twice, or a boot as well as a wake: one turn-on, one card.
        Family.screenOn(context);
        Family.screenOn(context);
        assertFalse("no screen-off between them: the same turn-on", BirthdayCard.showing());
        assertFalse(Family.due(context, t + 2000));
        // Turned off and on again: a new turn-on.
        Family.screenOff(context);
        Family.screenOn(context);
        assertTrue("turned on again: the card again", BirthdayCard.showing());
        BirthdayCard.dismiss();
        idle();
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
    }

    @Test
    public void withoutAWindowForItTheCardWaitsForHome() throws Exception {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        Calendar now = Calendar.getInstance();
        Family.save(context, Family.parse(person("Ibu", Family.WOMAN, 1960, now.get(Calendar.MONTH) + 1,
                now.get(Calendar.DAY_OF_MONTH)), Calendar.getInstance()));
        assertFalse("no permission and Home not in front", Family.showIfDue(context));
        assertTrue("still due: Home shows it when it comes up", Family.due(context, now.getTimeInMillis()));
    }

    @Test
    public void theFamilyStaysOnThisTv() {
        assertFalse("not in the settings backup", SettingsBackup.stores().contains(Family.PREFS));
    }

    @Test
    public void thePhonePageAddsOrChangesOneMemberAndEscapesWhatItShows() throws Exception {
        FamilyFormServer add = new FamilyFormServer(context, null, null);
        Family.Member first = add.save(person("Rina", Family.WOMAN, 1990, 5, 1));
        assertNotNull(first);
        assertNotNull(add.save(person("Andi", Family.MAN, 1988, 6, 2)));
        assertEquals("a new member each time", 2, Family.all(context).size());
        FamilyFormServer edit = new FamilyFormServer(context, first.id, null);
        Family.Member changed = edit.save(person("Rina Putri", Family.WOMAN, 1990, 5, 1));
        assertEquals(first.id, changed.id);
        assertEquals(2, Family.all(context).size());
        assertNull("a bad date is refused", add.save(person("X", Family.MAN, 1990, 13, 1)));

        Family.Member odd = Family.parse(person("<script>alert(1)</script>", Family.MAN, 1990, 1, 1),
                day(2026, 12, 22));
        String page = FamilyFormPage.html(context, "/keluarga-save/t", odd);
        assertFalse(page.contains("<script>alert"));
        assertTrue(page.contains("&lt;script&gt;"));
        assertTrue(FamilyFormServer.isPagePath("/keluarga/" + add.token(), add.token()));
        assertFalse(FamilyFormServer.isPagePath("/keluarga/other", add.token()));
    }

    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
}
