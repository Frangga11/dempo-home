package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The TV's own prayer times against Kemenag RI's published timetable (test/resources/kemenag, copied from
 * bimasislam.kemenag.go.id): every day of 2026 for Kota Pagar Alam. The constants were fitted to its December and
 * March only; the other ten months and Palembang are days the fit never saw. Pagar Alam is given exactly as Home has it (Location.java).
 */
public class KemenagHisabTest {
    private static final String[] NAMES = {"Subuh", "Terbit", "Dzuhur", "Ashar", "Maghrib", "Isya"};
    /** Column of each time in a timetable row: date imsak subuh terbit dhuha dzuhur ashar maghrib isya. */
    private static final int[] COLUMN = {2, 3, 5, 6, 7, 8};

    @Test
    public void pagarAlamMatchesKemenagWithinAMinuteEveryDay() throws Exception {
        for (int month = 1; month <= 12; month++) {
            check(String.format("kota-pagar-alam-2026-%02d.txt", month), -4.0212, 103.2517, 800);
        }
    }

    @Test
    public void theMethodHoldsForACityItWasNotFittedTo() throws Exception {
        // Palembang at Kemenag's own point for the city (2°59'16.45"S 104°45'37.27"E, the city sits ~8 m up).
        check("kota-palembang-2026-09.txt", -2.987903, 104.760353, 8);
    }

    @Test
    public void pagarAlamOnTheDayTheOldFormulaWasFiveMinutesEarly() {
        // 21 December 2026, Kemenag: 04:32 05:47 12:08 15:34 18:23 19:34. The old formula said Maghrib 18:18.
        int[] t = KemenagHisab.minutes(2026, 12, 21, -4.0212, 103.2517, 7, 800);
        assertEquals(clock("04:32"), t[0]);
        assertEquals(clock("05:47"), t[1]);
        assertEquals(clock("12:08"), t[2]);
        assertEquals(clock("15:34"), t[3]);
        assertEquals(clock("18:23"), t[4]);
        assertEquals(clock("19:34"), t[5]);
    }

    @Test
    public void timesKeepTheirOrderAllYearInEveryTimeZone() {
        double[][] places = {{-4.0212, 103.2517, 7, 800}, {-6.2088, 106.8456, 7, 0},
                {-8.65, 115.2167, 8, 0}, {5.55, 95.3167, 7, 0}, {-2.5333, 140.7167, 9, 0}};
        for (double[] p : places) {
            java.time.LocalDate d = java.time.LocalDate.of(2027, 1, 1);
            for (int i = 0; i < 365; i++, d = d.plusDays(1)) {
                int[] t = KemenagHisab.minutes(d.getYear(), d.getMonthValue(), d.getDayOfMonth(), p[0], p[1], p[2], p[3]);
                for (int k = 1; k < 6; k++) assertTrue(d + " " + p[0] + "," + p[1], t[k] > t[k - 1]);
                assertTrue("Subuh after 03:30", t[0] > 210);
                assertTrue("Isya before 20:30", t[5] < 1230);
            }
        }
    }

    private static void check(String file, double lat, double lon, double altitude) throws Exception {
        int days = 0, exact = 0;
        StringBuilder misses = new StringBuilder();
        for (String[] row : rows(file)) {
            String[] dmy = row[0].split("/");
            int[] t = KemenagHisab.minutes(Integer.parseInt(dmy[2]), Integer.parseInt(dmy[1]), Integer.parseInt(dmy[0]),
                    lat, lon, 7, altitude);
            for (int k = 0; k < 6; k++) {
                int official = clock(row[COLUMN[k]]);
                int diff = t[k] - official;
                assertTrue(file + " " + row[0] + " " + NAMES[k] + ": TV " + t[k] + " vs Kemenag " + official,
                        Math.abs(diff) <= 1);
                if (diff == 0) exact++;
                else misses.append(row[0]).append(' ').append(NAMES[k]).append(diff > 0 ? " +1" : " -1").append("; ");
            }
            days++;
        }
        assertTrue(file + " has a month of days", days >= 28);
        // Nearly every time to the minute: a one-minute difference stays rare.
        assertTrue(file + " exact " + exact + "/" + days * 6 + ": " + misses, exact >= days * 6 * 90 / 100);
    }

    private static List<String[]> rows(String file) throws Exception {
        InputStream in = KemenagHisabTest.class.getClassLoader().getResourceAsStream("kemenag/" + file);
        assertNotNull(file, in);
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                rows.add(line.split("\\s+"));
            }
        }
        return rows;
    }

    private static int clock(String hhmm) {
        return Integer.parseInt(hhmm.substring(0, 2)) * 60 + Integer.parseInt(hhmm.substring(3, 5));
    }
}
