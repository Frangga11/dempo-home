package com.gathin.tvhome;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Finds an Indonesian place by name, down to a kelurahan or desa, and looks up its altitude.
 *
 * <p>Names come from OpenStreetMap through its Nominatim service. Its usage policy asks for an app that
 * names itself, at most one search a second, no search-as-you-type and credit to OpenStreetMap; the
 * Location screen searches only when OK is pressed, and {@link #find} keeps the pace. Altitude comes from
 * Open-Meteo, which already serves the weather. Both run off the main thread; nothing runs in the
 * background afterwards.
 */
final class PlaceSearch {
    private static final String TAG = "PlaceSearch";
    private static final String AGENT = "DempoHome/1.0 (Android TV launcher; https://github.com/Frangga11/dempo-home)";
    private static long lastSearch;

    /** Address parts, smallest first, that tell the place apart: desa or kelurahan, kecamatan, kota or kabupaten. */
    private static final String[] PARTS = {"village", "suburb", "hamlet", "neighbourhood", "quarter",
            "city_district", "district", "subdistrict", "municipality", "town", "city", "county", "regency",
            "state_district"};

    private PlaceSearch() {
    }

    /** Up to ten places for {@code words}; empty when none, null when the search could not be made. */
    static List<Location.Zone> find(String words, String language) {
        try {
            synchronized (PlaceSearch.class) {
                long wait = lastSearch + 1100 - System.currentTimeMillis();
                if (wait > 0) Thread.sleep(wait);
                lastSearch = System.currentTimeMillis();
            }
            String url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=10"
                    + "&countrycodes=id&featureType=settlement&accept-language="
                    + (AppLanguage.LANG_EN.equals(language) ? "en,id" : "id")
                    + "&q=" + URLEncoder.encode(words, "UTF-8");
            return parse(get(url));
        } catch (Exception e) {
            Log.w(TAG, "search: " + e.getMessage());
            return null;
        }
    }

    /** Reads a Nominatim answer into zones; kept apart so it can be tested without the network. */
    static List<Location.Zone> parse(String json) throws Exception {
        JSONArray found = new JSONArray(json);
        List<Location.Zone> places = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < found.length(); i++) {
            JSONObject r = found.getJSONObject(i);
            JSONObject a = r.optJSONObject("address");
            if (a == null) a = new JSONObject();
            String name = r.optString("name", "").trim();
            if (name.isEmpty()) {
                String shown = r.optString("display_name", "");
                int cut = shown.indexOf(',');
                name = (cut > 0 ? shown.substring(0, cut) : shown).trim();
            }
            if (name.isEmpty()) continue;
            List<String> where = new ArrayList<>();
            for (String key : PARTS) {
                String part = a.optString(key, "").trim();
                if (!part.isEmpty() && !part.equalsIgnoreCase(name) && !where.contains(part)) where.add(part);
            }
            String province = a.optString("state", "").trim();
            if (!province.isEmpty() && !province.equalsIgnoreCase(name)) where.add(province);
            String districts = String.join(", ", where);
            if (!seen.add((name + "|" + districts).toLowerCase(Locale.ROOT))) continue;
            double lat = Double.parseDouble(r.getString("lat"));
            double lon = Double.parseDouble(r.getString("lon"));
            String state = "Indonesia: " + (province.isEmpty() ? "Indonesia" : province);
            places.add(Location.custom(name, state, districts, lat, lon, null));
        }
        return places;
    }

    /** The ground's height in whole metres at that point, or null when it can't be had. */
    static Integer altitude(double lat, double lon) {
        try {
            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/elevation?latitude=%.5f&longitude=%.5f", lat, lon);
            JSONArray heights = new JSONObject(get(url)).getJSONArray("elevation");
            double metres = heights.getDouble(0);
            return Double.isNaN(metres) ? null : (int) Math.round(metres);
        } catch (Exception e) {
            Log.w(TAG, "altitude: " + e.getMessage());
            return null;
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", AGENT);
        try {
            if (c.getResponseCode() != 200) throw new IllegalStateException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) {
                    out.write(buf, 0, r);
                    if (out.size() > 512 * 1024) throw new IllegalStateException("response too large");
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
