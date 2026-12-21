package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The kab/kota table that ships in the APK, and the whole chain from a TV's place to Kemenag's official times. */
public class KemenagPlacesTest {
    private static List<KemenagPlaces.Point> points;

    @BeforeClass
    public static void load() throws Exception {
        try (InputStream in = new FileInputStream("src/main/assets/" + KemenagPlaces.ASSET)) {
            points = KemenagPlaces.parse(in);
        }
    }

    @Test
    public void everyKabKotaIsThereOnceWithAPlausiblePoint() {
        assertTrue("kab/kota in the table: " + points.size(), points.size() >= 514);
        Set<String> names = new HashSet<>();
        for (KemenagPlaces.Point p : points) {
            assertTrue("listed twice: " + p.name, names.add(p.name + "|" + p.province));
            assertTrue(p.name, p.lat > -11.5 && p.lat < 6.5);
            assertTrue(p.name, p.lon > 94 && p.lon < 142);
            assertTrue(p.name, p.altitude >= 0 && p.altitude < 4500);
            String prov = p.province.toUpperCase();
            double zone = prov.contains("PAPUA") || prov.contains("MALUKU") ? 9
                    : prov.contains("BALI") || prov.contains("NUSA TENGGARA") || prov.contains("SULAWESI")
                    || prov.contains("GORONTALO") || prov.contains("KALIMANTAN SELATAN")
                    || prov.contains("KALIMANTAN TIMUR") || prov.contains("KALIMANTAN UTARA") ? 8 : 7;
            assertEquals(p.name, zone, p.zoneHours, 0);
        }
    }

    @Test
    public void theTownsOnTheLocationListFindTheirOwnKabKota() {
        assertEquals("KOTA PAGAR ALAM", KemenagPlaces.nearest(points, -4.0212, 103.2517).name);
        assertEquals("KOTA PALEMBANG", KemenagPlaces.nearest(points, -2.9761, 104.7754).name);
        assertEquals("KOTA BANDUNG", KemenagPlaces.nearest(points, -6.9175, 107.6191).name);
        assertEquals("KOTA SURABAYA", KemenagPlaces.nearest(points, -7.2575, 112.7521).name);
        assertEquals("KOTA MAKASSAR", KemenagPlaces.nearest(points, -5.1477, 119.4327).name);
        assertEquals("KOTA DENPASAR", KemenagPlaces.nearest(points, -8.6500, 115.2167).name);
    }

    @Test
    public void everyPlaceInIndonesiaHasAKabKotaAndAbroadHasNone() {
        for (double lat = -10.5; lat <= 5.5; lat += 1) {
            for (double lon = 95.5; lon <= 141; lon += 1) {
                KemenagPlaces.Point p = KemenagPlaces.nearest(points, lat, lon);
                if (p != null) assertTrue(KemenagPlaces.km(lat, lon, p.lat, p.lon) <= KemenagPlaces.MAX_KM);
            }
        }
        assertNull("Tokyo", KemenagPlaces.nearest(points, 35.68, 139.69));
    }

    @Test
    public void pagarAlamFromTheTableMatchesKemenagEveryDayOf2026() throws Exception {
        KemenagPlaces.Point p = KemenagPlaces.nearest(points, -4.0212, 103.2517);
        assertNotNull(p);
        int[] column = {2, 3, 5, 6, 7, 8};
        int days = 0;
        for (int month = 1; month <= 12; month++) {
            String file = String.format("kemenag/kota-pagar-alam-2026-%02d.txt", month);
            InputStream in = getClass().getClassLoader().getResourceAsStream(file);
            assertNotNull(file, in);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    if (line.startsWith("#") || line.trim().isEmpty()) continue;
                    String[] row = line.trim().split("\\s+");
                    String[] dmy = row[0].split("/");
                    int[] t = KemenagHisab.minutes(2026, month, Integer.parseInt(dmy[0]), p.lat, p.lon,
                            p.zoneHours, p.altitude, p.twilight);
                    for (int k = 0; k < 6; k++) {
                        int official = Integer.parseInt(row[column[k]].substring(0, 2)) * 60
                                + Integer.parseInt(row[column[k]].substring(3, 5));
                        assertTrue(row[0] + " time " + k, Math.abs(t[k] - official) <= 1);
                    }
                    days++;
                }
            }
        }
        assertEquals(365, days);
    }

    @Test
    public void aDesaNearABorderGetsItsOwnKabKotaFromItsAddress() {
        java.util.List<KemenagPlaces.Point> two = java.util.Arrays.asList(
                new KemenagPlaces.Point("KOTA PAGAR ALAM", "SUMATERA SELATAN", 7, -4.016, 103.255, 796),
                new KemenagPlaces.Point("KAB. LAHAT", "SUMATERA SELATAN", 7, -3.786, 103.543, 120),
                new KemenagPlaces.Point("KOTA BANDUNG", "JAWA BARAT", 7, -6.926, 107.608, 796),
                new KemenagPlaces.Point("KAB. BANDUNG", "JAWA BARAT", 7, -7.025, 107.520, 700));
        // A desa in Kab. Lahat that is closer to Pagar Alam's point: its address decides.
        double lat = -3.98, lon = 103.31;
        assertEquals("KOTA PAGAR ALAM", KemenagPlaces.nearest(two, lat, lon).name);
        assertEquals("KAB. LAHAT", KemenagPlaces.forPlace(two, lat, lon,
                "Desa Contoh, Kecamatan Jarai, Kabupaten Lahat, Sumatera Selatan").name);
        assertEquals("KOTA PAGAR ALAM", KemenagPlaces.forPlace(two, lat, lon,
                "Dempo Makmur, Pagar Alam Utara, Pagar Alam, Sumatera Selatan").name);
        // A plain name that is both a kota and a kab takes the nearer.
        assertEquals("KOTA BANDUNG", KemenagPlaces.forPlace(two, -6.92, 107.61, "Sukajadi, Bandung, Jawa Barat").name);
        // No kab/kota in the address: the nearest point.
        assertEquals("KAB. LAHAT", KemenagPlaces.forPlace(two, -3.79, 103.54, "Somewhere").name);
        // A name far away is not taken.
        assertEquals("KOTA PAGAR ALAM", KemenagPlaces.forPlace(two, -4.02, 103.25, "Bandung").name);
    }

    /** All 517 are in; a longer dawn and dusk only where Kemenag's own schedule has one (Papua's highlands). */
    @Test
    public void theWholeTableAndItsLongerTwilightsAreRead() {
        assertEquals(517, points.size());
        int longer = 0;
        for (KemenagPlaces.Point p : points) {
            if (p.twilight == 0) continue;
            longer++;
            assertEquals(p.name, 1.0, p.twilight, 1e-9);
            assertEquals(p.name + " is in Papua", 9.0, p.zoneHours, 0);
        }
        assertEquals(6, longer);
        assertEquals(0, KemenagPlaces.nearest(points, -4.0212, 103.2517).twilight, 0);
    }

    @Test
    public void namesReadNaturally() {
        assertEquals("Kota Pagar Alam", new KemenagPlaces.Point("KOTA PAGAR ALAM", "", 7, 0, 0, 0).title());
        assertEquals("Kab. Ogan Komering Ulu Selatan",
                new KemenagPlaces.Point("KAB. OGAN KOMERING ULU SELATAN", "", 7, 0, 0, 0).title());
    }
}
