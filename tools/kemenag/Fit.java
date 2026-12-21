package com.gathin.tvhome;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Works out, for every kab/kota, the point Kemenag calculates its schedule for: latitude, longitude and height.
 * It uses the app's own formula (KemenagHisab), so the point reproduces Kemenag's times on the TV, and then checks
 * every day of the year: a kab/kota passes only if no time is ever more than one minute from Kemenag's.
 *
 * Usage: java -cp out com.gathin.tvhome.Fit <dir of fetch.py files> <table.tsv> <report.tsv>
 */
public final class Fit {
    /** Order of the six times in KemenagHisab, and their column in a fetch.py row (date imsak subuh terbit dhuha dzuhur ashar maghrib isya). */
    private static final int[] COLUMN = {2, 3, 5, 6, 7, 8};
    private static final String[] NAMES = {"subuh", "terbit", "dzuhur", "ashar", "maghrib", "isya"};

    static final class Place {
        String id, name, prov;
        double zone;
        int[] y, m, d;
        int[][] official; // [day][6] minutes after midnight
    }

    public static void main(String[] args) throws IOException {
        List<Place> places = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(Paths.get(args[0]), "*.txt")) {
            for (Path f : files) places.add(read(f));
        }
        places.sort((a, b) -> (a.prov + a.name).compareTo(b.prov + b.name));
        int failed = 0;
        try (PrintWriter table = new PrintWriter(Files.newBufferedWriter(Paths.get(args[1]), StandardCharsets.UTF_8));
             PrintWriter report = new PrintWriter(Files.newBufferedWriter(Paths.get(args[2]), StandardCharsets.UTF_8))) {
            table.println("# Kab/kota\tprovinsi\tzona (jam dari UTC)\tlintang\tbujur\tketinggian (m)");
            table.println("# The point Kemenag RI calculates each schedule for, worked out from its own times (tools/kemenag).");
            report.println("kabkota\tprov\tzone\tlat\tlon\talt\texact\ttotal\tmaxErr\tearly\t"
                    + String.join("\t", NAMES));
            for (Place p : places) {
                double[] fit = fit(p);
                int[] s = score(p, fit[0], fit[1], fit[2], true);
                // s: exact, total, maxErr, early, then exact per time
                boolean ok = s[2] <= 1;
                if (!ok) failed++;
                StringBuilder per = new StringBuilder();
                for (int k = 0; k < 6; k++) per.append('\t').append(s[4 + k]);
                report.printf(Locale.ROOT, "%s\t%s\t%.0f\t%.4f\t%.4f\t%.0f\t%d\t%d\t%d\t%d%s%n", p.name, p.prov, p.zone,
                        fit[0], fit[1], fit[2], s[0], s[1], s[2], s[3], per);
                if (ok) table.printf(Locale.ROOT, "%s\t%s\t%.0f\t%.4f\t%.4f\t%.0f%n", p.name, p.prov, p.zone,
                        fit[0], fit[1], fit[2]);
                System.out.printf(Locale.ROOT, "%-40s %s lat %.4f lon %.4f alt %4.0f exact %d/%d max %d%n",
                        p.name, ok ? "OK  " : "FAIL", fit[0], fit[1], fit[2], s[0], s[1], s[2]);
                if (!ok) explain(p, fit);
            }
        }
        System.out.println(places.size() + " kab/kota, " + failed + " failed");
        if (failed > 0) System.exit(2);
    }

    static Place read(Path f) throws IOException {
        Place p = new Place();
        List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
        String[] head = lines.get(0).substring(2).split("\t");
        p.id = head[0];
        p.name = head[1].trim();
        p.prov = head.length > 2 ? head[2].trim() : "";
        p.zone = zone(p.prov);
        int n = lines.size() - 1;
        p.y = new int[n];
        p.m = new int[n];
        p.d = new int[n];
        p.official = new int[n][6];
        for (int i = 0; i < n; i++) {
            String[] r = lines.get(i + 1).trim().split("\\s+");
            p.y[i] = Integer.parseInt(r[0].substring(0, 4));
            p.m[i] = Integer.parseInt(r[0].substring(5, 7));
            p.d[i] = Integer.parseInt(r[0].substring(8, 10));
            for (int k = 0; k < 6; k++) p.official[i][k] = clock(r[COLUMN[k]]);
        }
        return p;
    }

    /** WIB, WITA or WIT, by province as the law sets it. */
    static double zone(String prov) {
        String s = prov.toUpperCase(Locale.ROOT);
        if (s.contains("PAPUA") || s.contains("MALUKU")) return 9;
        if (s.contains("BALI") || s.contains("NUSA TENGGARA") || s.contains("SULAWESI") || s.contains("GORONTALO")
                || s.contains("KALIMANTAN SELATAN") || s.contains("KALIMANTAN TIMUR")
                || s.contains("KALIMANTAN UTARA")) return 8;
        return 7;
    }

    static int clock(String hhmm) {
        return Integer.parseInt(hhmm.substring(0, 2)) * 60 + Integer.parseInt(hhmm.substring(3, 5));
    }

    /** How far the unrounded times sit outside the minute Kemenag printed, summed over the chosen times. */
    static double cost(Place p, double lat, double lon, double alt, int[] which, int stride) {
        double c = 0;
        for (int i = 0; i < p.y.length; i += stride) {
            double[] raw = KemenagHisab.rawMinutes(p.y[i], p.m[i], p.d[i], lat, lon, p.zone, alt);
            for (int k : which) {
                double lo = p.official[i][k], v = raw[k];
                if (v < lo) c += lo - v;
                else if (v >= lo + 1) c += v - (lo + 1) + 1e-6;
            }
        }
        return c;
    }

    interface Cost {
        double at(double x);
    }

    /** The middle of the best stretch of x in [from, to], searched at {@code step}. */
    static double best(Cost f, double from, double to, double step) {
        double bestCost = Double.MAX_VALUE, first = from, last = from;
        for (double x = from; x <= to + 1e-12; x += step) {
            double c = f.at(x);
            if (c < bestCost - 1e-9) {
                bestCost = c;
                first = last = x;
            } else if (Math.abs(c - bestCost) <= 1e-9) {
                last = x;
            }
        }
        return (first + last) / 2;
    }

    static final int[] NOON = {KemenagHisab.DZUHUR};
    static final int[] DARK = {KemenagHisab.SUBUH, KemenagHisab.ASHAR, KemenagHisab.ISYA};
    static final int[] HORIZON = {KemenagHisab.TERBIT, KemenagHisab.MAGHRIB};

    static double[] fit(Place p) {
        final int stride = 3;
        // Longitude from Dzuhur alone: Dzuhur does not depend on latitude or height.
        double lon = best(x -> cost(p, 0, x, 0, NOON, stride), 94, 142, 0.25);
        double lonFinal = lon;
        lon = best(x -> cost(p, 0, x, 0, NOON, stride), lonFinal - 0.5, lonFinal + 0.5, 0.01);
        lonFinal = lon;
        lon = best(x -> cost(p, 0, x, 0, NOON, 1), lonFinal - 0.02, lonFinal + 0.02, 0.0005);
        final double lonF = lon;
        // Latitude from Subuh, Ashar and Isya, which do not depend on height.
        double lat = best(x -> cost(p, x, lonF, 0, DARK, stride), -11.5, 6.5, 0.1);
        double latA = lat;
        lat = best(x -> cost(p, x, lonF, 0, DARK, stride), latA - 0.2, latA + 0.2, 0.005);
        double latB = lat;
        lat = best(x -> cost(p, x, lonF, 0, DARK, 1), latB - 0.01, latB + 0.01, 0.0005);
        final double latF = lat;
        // Height from sunrise and Maghrib.
        double alt = best(x -> cost(p, latF, lonF, x, HORIZON, stride), 0, 3500, 25);
        double altA = alt;
        alt = best(x -> cost(p, latF, lonF, x, HORIZON, 1), Math.max(0, altA - 50), altA + 50, 1);
        return new double[]{lat, lon, Math.round(alt)};
    }

    /** Where a failing kab/kota misses: per time, the smallest and largest error, and the worst days. */
    static void explain(Place p, double[] fit) {
        int[] lo = new int[6], hi = new int[6], worst = new int[6];
        String[] when = new String[6];
        for (int i = 0; i < p.y.length; i++) {
            int[] t = KemenagHisab.minutes(p.y[i], p.m[i], p.d[i], fit[0], fit[1], p.zone, fit[2]);
            for (int k = 0; k < 6; k++) {
                int e = t[k] - p.official[i][k];
                lo[k] = Math.min(lo[k], e);
                hi[k] = Math.max(hi[k], e);
                if (Math.abs(e) > worst[k]) {
                    worst[k] = Math.abs(e);
                    when[k] = String.format(Locale.ROOT, "%04d-%02d-%02d", p.y[i], p.m[i], p.d[i]);
                }
            }
        }
        StringBuilder b = new StringBuilder("    ").append(p.prov).append(" zone ").append(p.zone).append(':');
        for (int k = 0; k < 6; k++) {
            b.append(' ').append(NAMES[k]).append(" [").append(lo[k]).append(',').append(hi[k]).append(']');
            if (when[k] != null) b.append('@').append(when[k]);
        }
        System.out.println(b);
    }

    /** exact, total, max |error|, prayer times early, then exact per time. */
    static int[] score(Place p, double lat, double lon, double alt, boolean all) {
        int[] s = new int[10];
        for (int i = 0; i < p.y.length; i++) {
            int[] t = KemenagHisab.minutes(p.y[i], p.m[i], p.d[i], lat, lon, p.zone, alt);
            for (int k = 0; k < 6; k++) {
                int e = t[k] - p.official[i][k];
                s[1]++;
                if (e == 0) {
                    s[0]++;
                    s[4 + k]++;
                }
                s[2] = Math.max(s[2], Math.abs(e));
                if (e < 0 && k != KemenagHisab.TERBIT) s[3]++;
            }
        }
        return s;
    }
}
