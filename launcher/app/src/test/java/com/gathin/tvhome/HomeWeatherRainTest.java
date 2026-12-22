package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Home's rain animation follows Open-Meteo's weather code, so it is the same in Indonesian and English. */
public class HomeWeatherRainTest {
    @Test
    public void everyWetSkyAnimatesAndEveryDryOneDoesNot() {
        for (int code : new int[]{0, 1, 2, 3, 45, 48}) assertEquals("code " + code, 0, HomeWeather.rain(code));
        for (int code : new int[]{51, 53, 55, 56, 57, 61, 80}) assertEquals("drizzle " + code, 1, HomeWeather.rain(code));
        for (int code : new int[]{63, 65, 66, 67, 81, 82}) assertEquals("rain " + code, 2, HomeWeather.rain(code));
        for (int code : new int[]{95, 96, 99}) assertEquals("storm " + code, 3, HomeWeather.rain(code));
    }

    /** Gerimis was never animated: the words were matched, and "gerimis" was not one of them. */
    @Test
    public void drizzleIsWetInBothLanguages() {
        assertEquals("Gerimis", HomeWeather.describe(53, false));
        assertEquals(1, HomeWeather.rain(53));
    }
}
