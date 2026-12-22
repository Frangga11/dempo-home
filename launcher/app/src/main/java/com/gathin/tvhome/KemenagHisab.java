package com.gathin.tvhome;

/**
 * Prayer times by the Kemenag RI method, worked out on the TV for any place: the one source of the times Home shows.
 *
 * <p>Method (Kemenag RI): Subuh when the sun is 20° below the horizon, Isya at 18°, Ashar when a shadow is its
 * object's length plus the noon shadow, Terbit and Maghrib when the sun's upper edge meets the horizon (lower for a
 * place up a mountain). The sun's position follows Meeus' formulas, good to a few seconds. Each time then gets
 * Kemenag's ihtiyat and rounding, read off the official timetables: the constants in {@link #ADD} were fitted to
 * Kemenag's published schedule for Kota Pagar Alam and checked against months and a city they were not fitted to
 * (KemenagHisabTest), where nearly every day matches to the minute and none differs by more than one.
 */
final class KemenagHisab {
    static final int SUBUH = 0, TERBIT = 1, DZUHUR = 2, ASHAR = 3, MAGHRIB = 4, ISYA = 5;

    /** Minutes added before the time is cut to the whole minute: Kemenag's ihtiyat and rounding, per time. */
    private static final double[] ADD = {3.0, -2.32, 4.0, 3.0, 3.24, 3.0};
    /** How far the horizon drops, in degrees per square root of a metre of height. */
    private static final double DIP_PER_ROOT_METRE = 0.039;

    private KemenagHisab() {
    }

    /**
     * The six times of a day as minutes after local midnight: Subuh, Terbit, Dzuhur, Ashar, Maghrib, Isya.
     *
     * @param zoneHours the local clock's offset from UTC (7 for WIB, 8 for WITA, 9 for WIT)
     * @param altitudeMetres the place's height above sea level, 0 when unknown
     */
    static int[] minutes(int year, int month, int day, double lat, double lon, double zoneHours, double altitudeMetres) {
        return minutes(year, month, day, lat, lon, zoneHours, altitudeMetres, 0);
    }

    /**
     * As above, for a place whose Kemenag schedule has a longer dawn and dusk: Subuh and Isya are worked out
     * {@code twilightDegrees} further below the horizon (a few highland kab/kota in Papua; 0 everywhere else).
     */
    static int[] minutes(int year, int month, int day, double lat, double lon, double zoneHours, double altitudeMetres,
                         double twilightDegrees) {
        double[] raw = rawMinutes(year, month, day, lat, lon, zoneHours, altitudeMetres, twilightDegrees);
        int[] result = new int[6];
        for (int i = 0; i < 6; i++) {
            int m = (int) Math.floor(raw[i] + 1e-9);
            result[i] = Math.max(0, Math.min(24 * 60 - 1, m));
        }
        return result;
    }

    /** As {@link #minutes}, before the cut to the whole minute (ihtiyat included): for fitting and tests. */
    static double[] rawMinutes(int year, int month, int day, double lat, double lon, double zoneHours,
                               double altitudeMetres) {
        return rawMinutes(year, month, day, lat, lon, zoneHours, altitudeMetres, 0);
    }

    static double[] rawMinutes(int year, int month, int day, double lat, double lon, double zoneHours,
                               double altitudeMetres, double twilightDegrees) {
        double noon = 12.0;
        for (int i = 0; i < 2; i++) noon = 12 + zoneHours - lon / 15 - equationOfTime(julian(year, month, day, noon - zoneHours)) / 60;
        double declinationAtNoon = declination(julian(year, month, day, noon - zoneHours));
        double horizon = -(0.8333 + DIP_PER_ROOT_METRE * Math.sqrt(Math.max(0, altitudeMetres)));
        double asrAltitude = Math.toDegrees(Math.atan(1.0 / (1.0 + Math.tan(Math.toRadians(Math.abs(lat - declinationAtNoon))))));

        double[] hours = new double[6];
        hours[SUBUH] = event(year, month, day, lat, lon, zoneHours, noon, -20.0 - twilightDegrees, -1);
        hours[TERBIT] = event(year, month, day, lat, lon, zoneHours, noon, horizon, -1);
        hours[DZUHUR] = noon;
        hours[ASHAR] = event(year, month, day, lat, lon, zoneHours, noon, asrAltitude, 1);
        hours[MAGHRIB] = event(year, month, day, lat, lon, zoneHours, noon, horizon, 1);
        hours[ISYA] = event(year, month, day, lat, lon, zoneHours, noon, -18.0 - twilightDegrees, 1);

        double[] raw = new double[6];
        for (int i = 0; i < 6; i++) raw[i] = hours[i] * 60.0 + ADD[i];
        return raw;
    }

    /** When the sun stands {@code altitude} degrees high, before noon ({@code side} -1) or after it (+1), in local hours. */
    private static double event(int y, int m, int d, double lat, double lon, double zone, double noon, double altitude, int side) {
        double t = noon + side * 6;
        for (int i = 0; i < 3; i++) {
            double jd = julian(y, m, d, t - zone);
            double localNoon = 12 + zone - lon / 15 - equationOfTime(jd) / 60;
            t = localNoon + side * hourAngle(altitude, lat, declination(jd));
        }
        return t;
    }

    private static double hourAngle(double altitude, double lat, double dec) {
        double c = (Math.sin(Math.toRadians(altitude)) - Math.sin(Math.toRadians(lat)) * Math.sin(Math.toRadians(dec)))
                / (Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(dec)));
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, c)))) / 15.0;
    }

    static double julian(int y, int m, int d, double utHours) {
        if (m <= 2) {
            y -= 1;
            m += 12;
        }
        int a = y / 100;
        int b = 2 - a + a / 4;
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5 + utHours / 24.0;
    }

    private static double[] sun(double jd) {
        double t = (jd - 2451545.0) / 36525.0;
        double l0 = (280.46646 + t * (36000.76983 + 0.0003032 * t)) % 360.0;
        double mean = 357.52911 + t * (35999.05029 - 0.0001537 * t);
        double e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t);
        double mr = Math.toRadians(mean);
        double center = (1.914602 - t * (0.004817 + 0.000014 * t)) * Math.sin(mr)
                + (0.019993 - 0.000101 * t) * Math.sin(2 * mr) + 0.000289 * Math.sin(3 * mr);
        double omega = Math.toRadians(125.04 - 1934.136 * t);
        double lambda = l0 + center - 0.00569 - 0.00478 * Math.sin(omega);
        double eps0 = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60;
        double eps = eps0 + 0.00256 * Math.cos(omega);
        double dec = Math.toDegrees(Math.asin(Math.sin(Math.toRadians(eps)) * Math.sin(Math.toRadians(lambda))));
        double yy = Math.pow(Math.tan(Math.toRadians(eps / 2)), 2);
        double l = Math.toRadians(l0);
        double eot = 4 * Math.toDegrees(yy * Math.sin(2 * l) - 2 * e * Math.sin(mr) + 4 * e * yy * Math.sin(mr) * Math.cos(2 * l)
                - 0.5 * yy * yy * Math.sin(4 * l) - 1.25 * e * e * Math.sin(2 * mr));
        return new double[]{dec, eot};
    }

    private static double declination(double jd) {
        return sun(jd)[0];
    }

    /** Equation of time in minutes. */
    private static double equationOfTime(double jd) {
        return sun(jd)[1];
    }
}
