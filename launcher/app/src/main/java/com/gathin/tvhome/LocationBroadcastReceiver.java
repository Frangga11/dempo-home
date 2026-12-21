package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Handles location configuration broadcasts (e.g. from AI assistant scripts or adb):
 * adb shell am broadcast -a com.gathin.tvhome.SET_LOCATION -p id.dempo.home --es query "Pagar Alam"
 * adb shell am broadcast -a com.gathin.tvhome.SET_LOCATION -p id.dempo.home --es station_id "CA17W"
 * adb shell am broadcast -a com.gathin.tvhome.SET_LOCATION -p id.dempo.home --ef lat 2.9158 --ef lon 101.6909
 * Trying Ramadan mode out of season, for 24 hours (only adb can send it: the receiver needs DUMP):
 * adb shell am broadcast -a com.gathin.tvhome.RAMADAN_PREVIEW -p id.dempo.home --ez on true
 */
public class LocationBroadcastReceiver extends BroadcastReceiver {
    private static final String TAG = "TvHome.LocationReceiver";
    public static final String ACTION_SET_LOCATION = "com.gathin.tvhome.SET_LOCATION";
    public static final String ACTION_SET_WEATHER = "com.gathin.tvhome.SET_WEATHER";
    public static final String ACTION_RAMADAN_PREVIEW = "com.gathin.tvhome.RAMADAN_PREVIEW";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();

        if (ACTION_RAMADAN_PREVIEW.equals(action)) {
            boolean on = intent.getBooleanExtra("on", true);
            RamadanMode.setPreview(context, on, System.currentTimeMillis());
            Log.i(TAG, "Received RAMADAN_PREVIEW: on=" + on);
            final Context localizedContext = LocaleContext.wrap(context);
            MainActivity main = MainActivity.getInstance();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (main != null) main.onRamadanSettingsChanged();
                TvFeedback.show(localizedContext, localizedContext.getString(R.string.ramadan_preview_status,
                        localizedContext.getString(on ? R.string.ramadan_preview_on : R.string.ramadan_preview_off)),
                        Toast.LENGTH_SHORT);
            });
            return;
        }

        if (ACTION_SET_WEATHER.equals(action)) {
            String cond = intent.getStringExtra("condition");
            if (cond == null) cond = intent.getStringExtra("weather");
            Log.i(TAG, "Received SET_WEATHER: condition=" + cond);
            MainActivity main = MainActivity.getInstance();
            if (main != null) {
                final String finalCond = cond;
                final Context localizedContext = LocaleContext.wrap(context);
                main.runOnUiThread(() -> {
                    main.setTestWeatherOverride(finalCond);
                    TvFeedback.show(localizedContext, localizedContext.getString(R.string.weather_input_status, finalCond != null ? finalCond : localizedContext.getString(R.string.auto_label)), Toast.LENGTH_SHORT);
                });
            }
            return;
        }

        if (!ACTION_SET_LOCATION.equals(action)) return;

        String query = intent.getStringExtra("query");
        if (query == null) query = intent.getStringExtra("location");
        if (query == null) query = intent.getStringExtra("station_name");

        String stationId = intent.getStringExtra("station_id");
        if (stationId == null) stationId = intent.getStringExtra("id");

        double lat = getDoubleExtra(intent, "lat", "latitude", 0.0);
        double lon = getDoubleExtra(intent, "lon", "longitude", 0.0);

        Log.i(TAG, "Received SET_LOCATION: query=" + query + ", stationId=" + stationId + ", lat=" + lat + ", lon=" + lon);

        AppLocationManager.Station matched = null;
        if (stationId != null && !stationId.trim().isEmpty()) {
            matched = AppLocationManager.findStationByQuery(stationId);
        }

        if (matched == null && query != null && !query.trim().isEmpty()) {
            matched = AppLocationManager.findStationByQuery(query);
        }

        if (matched == null && lat != 0.0 && lon != 0.0) {
            matched = AppLocationManager.findNearestStation(lat, lon);
        }

        if (matched != null) {
            PrayerTimes.clearManualZone(context);
            AppLocationManager.setStation(context, matched);
            final String name = matched.getDisplayName();
            final Context localizedContext = LocaleContext.wrap(context);
            new Handler(Looper.getMainLooper()).post(() -> {
                TvFeedback.show(localizedContext, localizedContext.getString(R.string.tv_location_status, name), Toast.LENGTH_LONG);
            });
        } else if (lat != 0.0 && lon != 0.0) {
            PrayerTimes.clearManualZone(context);
            String customName = query != null ? query : LocaleContext.wrap(context).getString(R.string.custom_location_name);
            AppLocationManager.setCustomLocation(context, "CUSTOM", customName, customName, lat, lon);
            new Handler(Looper.getMainLooper()).post(() -> {
                Context localizedContext = LocaleContext.wrap(context);
                TvFeedback.show(localizedContext, localizedContext.getString(R.string.tv_location_status, customName), Toast.LENGTH_LONG);
            });
        } else {
            Log.w(TAG, "No matching station found for: query=" + query + ", stationId=" + stationId);
            return;
        }

        MainActivity main = MainActivity.getInstance();
        if (main != null) {
            main.runOnUiThread(main::refreshLocationDependentData);
        }
    }

    private double getDoubleExtra(Intent intent, String key1, String key2, double def) {
        if (intent.hasExtra(key1)) {
            try {
                return Double.parseDouble(intent.getStringExtra(key1));
            } catch (Exception e) {
                return intent.getDoubleExtra(key1, def);
            }
        }
        if (intent.hasExtra(key2)) {
            try {
                return Double.parseDouble(intent.getStringExtra(key2));
            } catch (Exception e) {
                return intent.getDoubleExtra(key2, def);
            }
        }
        return def;
    }
}
