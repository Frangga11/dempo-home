package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AppLocationManager {
    private static final String TAG = "TvHome.Location";
    public static final String PREFS_NAME = "app_location_prefs";

    public static final String KEY_REGION = "region_name";
    public static final String KEY_STATION_ID = "station_id";
    public static final String KEY_LOCATION_NAME = "location_name";
    public static final String KEY_STATION_PLACE = "station_place";
    public static final String KEY_LATITUDE = "latitude";
    public static final String KEY_LONGITUDE = "longitude";

    // Indonesia-first default: Pagar Alam, South Sumatra.
    public static final String DEFAULT_REGION = "Indonesia";
    public static final String DEFAULT_STATION_ID = "ID_PGA";
    public static final String DEFAULT_LOCATION_NAME = "Pagar Alam";
    public static final String DEFAULT_STATION_PLACE = "Kota Pagar Alam, Sumatera Selatan";
    public static final double DEFAULT_LATITUDE = -4.0212;
    public static final double DEFAULT_LONGITUDE = 103.2517;

    public static class Station {
        public final String id;
        public final String name;
        public final String state;
        public final String country;
        public final String place;
        public final double lat;
        public final double lon;

        public Station(String id, String name, String state, String country, String place, double lat, double lon) {
            this.id = id;
            this.name = name;
            this.state = state != null ? state : "";
            this.country = country != null ? country : "Indonesia";
            this.place = place != null ? place : "";
            this.lat = lat;
            this.lon = lon;
        }

        public String getDisplayName() {
            if (state.isEmpty() || state.equalsIgnoreCase(country)) {
                return name + " (" + country + ")";
            }
            return name + " (" + state + ", " + country + ")";
        }
    }

    private static final Map<String, List<Station>> REGION_STATIONS = new LinkedHashMap<>();
    private static final List<Station> ALL_STATIONS = new ArrayList<>();

    static {
        // --- 🇮🇩 Indonesia ---
        List<Station> idStations = new ArrayList<>();
        idStations.add(new Station("ID01", "Jakarta", "DKI Jakarta", "Indonesia", "Monas / Gambir, Jakarta Pusat", -6.2088, 106.8456));
        idStations.add(new Station("ID02", "Surabaya", "Jawa Timur", "Indonesia", "Pusat Kota Surabaya", -7.2575, 112.7521));
        idStations.add(new Station("ID03", "Bandung", "Jawa Barat", "Indonesia", "Gedung Sate / Alun-alun", -6.9175, 107.6191));
        idStations.add(new Station("ID04", "Medan", "Sumatera Utara", "Indonesia", "Pusat Pasar, Medan", 3.5952, 98.6722));
        idStations.add(new Station("ID05", "Denpasar (Bali)", "Bali", "Indonesia", "Kuta / Denpasar", -8.6705, 115.2126));
        idStations.add(new Station("ID06", "Batam", "Kepulauan Riau", "Indonesia", "Batam Centre", 1.1301, 104.0529));
        idStations.add(new Station("ID07", "Yogyakarta", "D.I. Yogyakarta", "Indonesia", "Malioboro", -7.7956, 110.3695));
        idStations.add(new Station("ID08", "Makassar", "Sulawesi Selatan", "Indonesia", "Pantai Losari", -5.1477, 119.4327));
        REGION_STATIONS.put("Indonesia", idStations);
        ALL_STATIONS.addAll(idStations);

    }

    public static List<String> getAvailableRegions() {
        return new ArrayList<>(REGION_STATIONS.keySet());
    }

    public static List<Station> getStationsForRegion(String region) {
        if (region == null || !REGION_STATIONS.containsKey(region)) {
            return REGION_STATIONS.get(DEFAULT_REGION);
        }
        return Collections.unmodifiableList(REGION_STATIONS.get(region));
    }

    public static List<Station> getPresetStations() {
        return Collections.unmodifiableList(ALL_STATIONS);
    }

    public static String getActiveRegion(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_REGION, DEFAULT_REGION);
    }

    public static void setActiveRegion(Context context, String region) {
        if (region == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_REGION, region).apply();
    }

    public static String getStationId(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_STATION_ID, DEFAULT_STATION_ID);
    }

    public static String getLocationName(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LOCATION_NAME, DEFAULT_LOCATION_NAME);
    }

    public static String getStationPlace(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_STATION_PLACE, DEFAULT_STATION_PLACE);
    }

    public static double getLatitude(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        try {
            return Double.parseDouble(prefs.getString(KEY_LATITUDE, String.valueOf(DEFAULT_LATITUDE)));
        } catch (Exception ignored) {
            return DEFAULT_LATITUDE;
        }
    }

    public static double getLongitude(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        try {
            return Double.parseDouble(prefs.getString(KEY_LONGITUDE, String.valueOf(DEFAULT_LONGITUDE)));
        } catch (Exception ignored) {
            return DEFAULT_LONGITUDE;
        }
    }

    public static void setStation(Context context, Station s) {
        if (s == null) return;
        setCustomLocation(context, s.id, s.name, s.country, s.place, s.lat, s.lon);
    }

    public static void setCustomLocation(Context context, String stationId, String locationName, String place, double lat, double lon) {
        setCustomLocation(context, stationId, locationName, DEFAULT_REGION, place, lat, lon);
    }

    public static void setCustomLocation(Context context, String stationId, String locationName, String country, String place, double lat, double lon) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_STATION_ID, stationId)
                .putString(KEY_LOCATION_NAME, locationName)
                .putString(KEY_REGION, country != null ? country : DEFAULT_REGION)
                .putString(KEY_STATION_PLACE, place)
                .putString(KEY_LATITUDE, String.valueOf(lat))
                .putString(KEY_LONGITUDE, String.valueOf(lon))
                .apply();

        Log.i(TAG, "Location set to: " + locationName + " (" + country + ") [" + lat + ", " + lon + "]");

        // Trigger immediate sync for Weather & Prayer Times
        WeatherAirQuality.sync(context, null);
        PrayerTimes.sync(context, null);
    }

    public static Station findStationByQuery(String query) {
        if (query == null || query.trim().isEmpty()) return null;
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (Station s : ALL_STATIONS) {
            if (s.id.equalsIgnoreCase(q) || s.name.toLowerCase(Locale.ROOT).contains(q) || s.state.toLowerCase(Locale.ROOT).contains(q) || s.country.toLowerCase(Locale.ROOT).contains(q)) {
                return s;
            }
        }
        return null;
    }

    public static Station findNearestStation(double lat, double lon) {
        Station best = null;
        double minDistance = Double.MAX_VALUE;
        for (Station s : ALL_STATIONS) {
            double dLat = s.lat - lat;
            double dLon = s.lon - lon;
            double dist = dLat * dLat + dLon * dLon;
            if (dist < minDistance) {
                minDistance = dist;
                best = s;
            }
        }
        return best != null ? best : new Station(DEFAULT_STATION_ID, DEFAULT_LOCATION_NAME, "Sumatera Selatan", "Indonesia", DEFAULT_STATION_PLACE, DEFAULT_LATITUDE, DEFAULT_LONGITUDE);
    }
}
