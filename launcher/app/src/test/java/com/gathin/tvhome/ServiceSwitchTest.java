package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.robolectric.RuntimeEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ServiceSwitchTest {
    private static final String HOME_KEY = "id.dempo.home/com.gathin.tvhome.HomeKeyService";

    @Test public void turningOnKeepsTheServicesAlreadyOn() {
        String command = CacheCleaner.accessibilityCommand("com.other/.Talk:" + HOME_KEY, HOME_KEY);
        assertNotNull(command);
        assertTrue(command, command.contains("'com.other/.Talk:" + HOME_KEY + "'"));
        assertTrue(command, command.contains("settings put secure accessibility_enabled 1"));
        assertEquals("the list starts empty", "settings put secure enabled_accessibility_services '" + HOME_KEY
                + "' && settings put secure accessibility_enabled 1",
                CacheCleaner.typed(CacheCleaner.accessibilityCommand("null", HOME_KEY)));
    }

    @Test public void onlyComponentNamesReachTheShell() {
        assertNull(CacheCleaner.accessibilityCommand("x/y'; reboot", HOME_KEY));
        assertNull(CacheCleaner.accessibilityCommand(null, "bad name"));
        assertNull(CacheCleaner.notificationCommand("a/b; rm -rf"));
        assertEquals("cmd notification allow_listener 'id.dempo.home/com.gathin.tvhome.MediaNotificationListener'",
                CacheCleaner.typed(CacheCleaner.notificationCommand(
                        "id.dempo.home/com.gathin.tvhome.MediaNotificationListener")));
    }

    @Test public void aPageTheTvCannotShowIsNotOffered() {
        Context context = RuntimeEnvironment.getApplication();
        // Nothing here answers the Accessibility page: the sheet must not send anyone there.
        assertNull(SystemSettingsAccess.page(context, ServiceSwitch.pageAction(ServiceSwitch.Kind.ACCESSIBILITY)));
        assertNotNull(ServiceSwitch.command(context, ServiceSwitch.Kind.ACCESSIBILITY, HomeKeyService.class));
        assertNotNull(ServiceSwitch.command(context, ServiceSwitch.Kind.NOTIFICATION, MediaNotificationListener.class));
    }

    @Test public void theWeatherCapsuleAlwaysHasBothHalves() {
        Context context = RuntimeEnvironment.getApplication();
        CharSequence[] halves = SplitPillTextView.halves(WeatherAirQuality.getFormatted(context));
        assertNotNull(halves);
        assertTrue(halves[0].length() > 0);
        assertTrue(String.valueOf(halves[1]), String.valueOf(halves[1]).contains("AQI"));
        assertNull(SplitPillTextView.halves("one piece"));
    }

    @Test public void ramReadsAsTheChipIsSold() {
        assertEquals("2 GB", DeviceInfoSheet.gigabytes(1990L * 1024 * 1024));
        assertEquals("1.5 GB", DeviceInfoSheet.gigabytes(1500L * 1024 * 1024));
        assertEquals("4 GB", DeviceInfoSheet.gigabytes(3800L * 1024 * 1024));
        assertEquals("512 MB", DeviceInfoSheet.gigabytes(512L * 1024 * 1024));
    }

    @Test public void streamingReadinessNeedsBothScreenAndDecoder() {
        java.util.List<DeviceSpecs.Codec> hevc4k = java.util.Arrays.asList(
                new DeviceSpecs.Codec("H.264", true, 2160), new DeviceSpecs.Codec("HEVC", true, 2160));
        java.util.List<DeviceSpecs.Codec> avcOnly = java.util.Arrays.asList(new DeviceSpecs.Codec("H.264", true, 2160));
        DeviceSpecs.Screen fullHd = new DeviceSpecs.Screen(1920, 1080, 60, 60, new java.util.ArrayList<>());
        DeviceSpecs.Screen uhdHdr = new DeviceSpecs.Screen(3840, 2160, 60, 60, java.util.Arrays.asList("HDR10"));
        assertEquals("Full HD", DeviceSpecs.streamingReady(fullHd, hevc4k));
        assertEquals("4K HDR", DeviceSpecs.streamingReady(uhdHdr, hevc4k));
        assertEquals("Full HD", DeviceSpecs.streamingReady(new DeviceSpecs.Screen(3840, 2160, 60, 60,
                new java.util.ArrayList<>()), avcOnly).equals("Full HD") ? "Full HD" : "x");
    }

    @Test public void shortWordsKeepTheirMeaning() {
        for (int code : new int[]{0, 1, 2, 3, 45, 51, 61, 71, 80, 95}) {
            String word = WeatherAirQuality.getShortCondition(code, false);
            assertTrue(code + ": " + word, !word.isEmpty() && word.length() <= 11);
        }
        assertEquals("Baik", WeatherAirQuality.getShortAqiStatus(42, false));
        assertEquals("Kurang sehat", WeatherAirQuality.getShortAqiStatus(120, false));
        assertEquals("Berbahaya", WeatherAirQuality.getShortAqiStatus(400, false));
    }
}
