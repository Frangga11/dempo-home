package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * Going in and out of Home on a slow connection: one question to the weather service at a time, whose answer counts.
 * An answer needs the class's lock to be kept, so holding it here keeps every question open, with or without internet.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class WeatherOneRequestTest {
    private Context context;
    private int heard;

    @Before public void nothingIsAskedYet() throws Exception {
        context = RuntimeEnvironment.getApplication();
        settle();
        cache().edit().clear().commit();
        heard = 0;
    }

    @Test public void reopeningHomeDoesNotAskAgainNorThrowTheAnswerAway() throws Exception {
        synchronized (WeatherAirQuality.class) {
            for (int i = 0; i < 20; i++) WeatherAirQuality.syncIfDue(context, () -> heard++);
            assertEquals(1, asking());
            assertEquals("a second question would void the first one's answer", 1, cache().getLong("request_generation", 0));
        }
        settle();
        assertEquals("everyone who asked hears of it, once", 20, heard);
    }

    @Test public void onceAnsweredItMayAskAgain() throws Exception {
        WeatherAirQuality.syncIfDue(context, () -> heard++);
        settle();
        cache().edit().clear().commit();
        synchronized (WeatherAirQuality.class) {
            WeatherAirQuality.syncIfDue(context, () -> heard++);
            assertEquals(1, asking());
        }
        settle();
        assertEquals(2, heard);
    }

    @Test public void aNewLanguageOrPlaceDoesNotWaitForTheOldAnswer() throws Exception {
        synchronized (WeatherAirQuality.class) {
            WeatherAirQuality.syncIfDue(context, () -> heard++);
            AppLanguage.setLanguage(context, AppLanguage.LANG_EN);
            WeatherAirQuality.syncIfDue(context, () -> heard++);
            assertEquals(2, asking());
            AppLocationManager.setCustomLocation(context, "TEST", "Bandung", "Indonesia", "Bandung", -6.9175, 107.6191);
            assertEquals(3, asking());
            WeatherAirQuality.syncIfDue(context, () -> heard++);
            assertEquals("the new place is being asked for already", 3, asking());
        }
        settle();
        assertEquals(3, heard);
    }

    @Test public void theRefreshButtonAlwaysAsks() throws Exception {
        synchronized (WeatherAirQuality.class) {
            WeatherAirQuality.syncIfDue(context, () -> heard++);
            WeatherAirQuality.sync(context, () -> heard++);
            assertEquals(2, asking());
        }
        settle();
        assertEquals(2, heard);
    }

    private SharedPreferences cache() {
        return context.getSharedPreferences("weather_aqi_cache", Context.MODE_PRIVATE);
    }

    private static int asking() {
        int n = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) if ("weather-aqi-sync".equals(t.getName()) && t.isAlive()) n++;
        return n;
    }

    /** Lets every question be answered, or fail, and its news arrive. */
    private static void settle() throws Exception {
        long end = System.nanoTime() + 90_000_000_000L;
        while (asking() > 0) {
            assertTrue("still asking", System.nanoTime() < end);
            Thread.sleep(20);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
