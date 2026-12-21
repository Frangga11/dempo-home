package com.gathin.tvhome;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Every kabupaten/kota in Indonesia with the point Kemenag RI calculates its prayer schedule for (assets
 * kemenag-kabkota.tsv, built by tools/kemenag from Kemenag's own times and checked against every day of the year).
 * The TV's place is matched to the nearest of these points, so its times are that kab/kota's official times.
 */
final class KemenagPlaces {
    static final String ASSET = "kemenag-kabkota.tsv";
    /** Further than this from every point, the place is not in Indonesia and is calculated where it is. */
    static final double MAX_KM = 150;

    static final class Point {
        final String name, province;
        final double zoneHours, lat, lon, altitude;

        Point(String name, String province, double zoneHours, double lat, double lon, double altitude) {
            this.name = name;
            this.province = province;
            this.zoneHours = zoneHours;
            this.lat = lat;
            this.lon = lon;
            this.altitude = altitude;
        }

        /** "Kota Pagar Alam" from "KOTA PAGAR ALAM", "Kab. Lahat" from "KAB. LAHAT". */
        String title() {
            StringBuilder b = new StringBuilder(name.length());
            boolean start = true;
            for (char c : name.toCharArray()) {
                b.append(start ? Character.toUpperCase(c) : Character.toLowerCase(c));
                start = c == ' ' || c == '.' || c == '-' || c == '(';
            }
            return b.toString();
        }
    }

    private static volatile List<Point> points;

    private KemenagPlaces() {
    }

    static List<Point> all(Context context) {
        List<Point> known = points;
        if (known != null) return known;
        synchronized (KemenagPlaces.class) {
            if (points == null) {
                try (InputStream in = context.getAssets().open(ASSET)) {
                    points = parse(in);
                } catch (IOException e) {
                    points = Collections.emptyList();
                }
            }
            return points;
        }
    }

    static List<Point> parse(InputStream in) throws IOException {
        List<Point> list = new ArrayList<>(520);
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        for (String line; (line = r.readLine()) != null; ) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\t");
            if (f.length < 6) continue;
            try {
                list.add(new Point(f[0], f[1], Double.parseDouble(f[2]), Double.parseDouble(f[3]),
                        Double.parseDouble(f[4]), Double.parseDouble(f[5])));
            } catch (NumberFormatException ignored) {
                // A damaged line is skipped; the tests keep the file whole.
            }
        }
        return Collections.unmodifiableList(list);
    }

    /** The kab/kota point nearest to the place, or null when none is within {@link #MAX_KM}. */
    static Point nearest(List<Point> list, double lat, double lon) {
        Point best = null;
        double bestKm = MAX_KM;
        for (Point p : list) {
            double km = km(lat, lon, p.lat, p.lon);
            if (km <= bestKm) {
                bestKm = km;
                best = p;
            }
        }
        return best;
    }

    static Point nearest(Context context, double lat, double lon) {
        return nearest(all(context), lat, lon);
    }

    static double km(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    static String key(Point p) {
        return p == null ? "" : String.format(Locale.ROOT, "%s|%.4f|%.4f|%.0f", p.name, p.lat, p.lon, p.altitude);
    }
}
