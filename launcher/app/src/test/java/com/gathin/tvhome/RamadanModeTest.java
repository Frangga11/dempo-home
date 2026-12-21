package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.Test;

/** The Ramadan rule by itself: phases, days, the Hijri correction and the countdown. 1 Ramadan 1448 = 8 Feb 2027. */
public class RamadanModeTest {
    private static long at(String date, String time) {
        return LocalDateTime.parse(date + "T" + time).atZone(ZoneId.of("Asia/Jakarta")).toInstant().toEpochMilli();
    }

    private static long[] day(String date) {
        return new long[]{at(date, "04:50"), at(date, "06:05"), at(date, "12:14"), at(date, "15:24"),
                at(date, "18:21"), at(date, "19:31")};
    }

    private static RamadanMode.State state(String date, String time, int offset, boolean preview) {
        LocalDate d = LocalDate.parse(date);
        return RamadanMode.compute(d, at(date, time), day(date), day(d.plusDays(1).toString()), offset, preview);
    }

    @Test public void beforeImsakCountsDownToImsakTenMinutesBeforeSubuh() {
        RamadanMode.State s = state("2027-02-08", "03:58", 0, false);
        assertNotNull(s);
        assertEquals(RamadanMode.Phase.SAHUR, s.phase);
        assertEquals(1, s.day);
        assertEquals(1448, s.hijriYear);
        assertEquals(at("2027-02-08", "04:40"), s.targetMs);
        assertEquals("00:42:00", RamadanMode.countdown(at("2027-02-08", "03:58"), s.targetMs));
    }

    @Test public void duringTheFastCountsDownToMaghribWithProgress() {
        RamadanMode.State s = state("2027-02-08", "10:00", 0, false);
        assertEquals(RamadanMode.Phase.FASTING, s.phase);
        assertEquals(at("2027-02-08", "18:21"), s.targetMs);
        float p = s.fastProgress(at("2027-02-08", "10:00"));
        assertTrue(p > 0.38f && p < 0.40f);
    }

    @Test public void theEveningBeforeTheFirstFastCountsToItsImsakAfterIsyaOnly() {
        assertNull("Maghrib to Isya on the last day of Sya'ban is not Ramadan yet", state("2027-02-07", "18:30", 0, false));
        RamadanMode.State s = state("2027-02-07", "20:00", 0, false);
        assertEquals(RamadanMode.Phase.SAHUR, s.phase);
        assertEquals(1, s.day);
        assertEquals(at("2027-02-08", "04:40"), s.targetMs);
    }

    @Test public void theLastDayEndsAtIsya() {
        RamadanMode.State s = state("2027-03-08", "18:30", 0, false);
        assertEquals(RamadanMode.Phase.BERBUKA, s.phase);
        assertEquals(29, s.day);
        assertEquals(at("2027-03-08", "19:31"), s.phaseEndMs);
        assertNull("after Isya the next day is Syawal", state("2027-03-08", "20:00", 0, false));
    }

    @Test public void theCorrectionMovesTheFirstDay() {
        assertNull(state("2027-02-08", "10:00", -1, false));
        RamadanMode.State s = state("2027-02-07", "10:00", 1, false);
        assertEquals(RamadanMode.Phase.FASTING, s.phase);
        assertEquals(1, s.day);
        assertEquals(-1, RamadanMode.clampOffset(-5));
        assertEquals(1, RamadanMode.clampOffset(3));
    }

    @Test public void previewShowsOutOfSeasonAndSaysSo() {
        assertNull(state("2026-12-21", "15:08", 0, false));
        RamadanMode.State s = state("2026-12-21", "15:08", 0, true);
        assertNotNull(s);
        assertTrue(s.preview);
        assertFalse(state("2027-02-08", "10:00", 0, true).preview);
    }

    @Test public void countdownNeverGoesBelowZero() {
        assertEquals("00:00:00", RamadanMode.countdown(10_000L, 5_000L));
        assertEquals("03:13:00", RamadanMode.countdown(0L, (3 * 3600 + 13 * 60) * 1000L));
    }
}
