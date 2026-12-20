package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;

import org.robolectric.RuntimeEnvironment;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class PlaceSearchTest {

    private static final String ANSWER = "["
            + "{\"name\":\"Dempo Makmur\",\"lat\":\"-4.0301\",\"lon\":\"103.2104\",\"address\":{"
            + "\"village\":\"Dempo Makmur\",\"city_district\":\"Pagar Alam Utara\",\"city\":\"Kota Pagar Alam\","
            + "\"state\":\"Sumatera Selatan\",\"country\":\"Indonesia\"}},"
            + "{\"name\":\"Dempo Makmur\",\"lat\":\"-4.0302\",\"lon\":\"103.2105\",\"address\":{"
            + "\"village\":\"Dempo Makmur\",\"city_district\":\"Pagar Alam Utara\",\"city\":\"Kota Pagar Alam\","
            + "\"state\":\"Sumatera Selatan\"}},"
            + "{\"display_name\":\"Cibubur, Ciracas, Jakarta Timur\",\"lat\":\"-6.36\",\"lon\":\"106.89\",\"address\":{"
            + "\"suburb\":\"Cibubur\",\"city_district\":\"Ciracas\",\"city\":\"Jakarta Timur\",\"state\":\"DKI Jakarta\"}}"
            + "]";

    @Test
    public void readsVillagesWithTheirKecamatanTownAndProvinceOnce() throws Exception {
        List<Location.Zone> places = PlaceSearch.parse(ANSWER);
        assertEquals(2, places.size());
        Location.Zone first = places.get(0);
        assertEquals("Dempo Makmur", first.town);
        assertEquals("Pagar Alam Utara, Kota Pagar Alam, Sumatera Selatan", first.districts);
        assertEquals("Indonesia: Sumatera Selatan", first.state);
        assertEquals(-4.0301, first.lat, 1e-6);
        assertEquals(Location.CUSTOM, first.code);
        assertEquals("Cibubur", places.get(1).town);
        assertEquals("Ciracas, Jakarta Timur, DKI Jakarta", places.get(1).districts);
    }

    @Test
    public void aSearchedPlaceIsKeptWithItsAltitude() {
        Context ctx = RuntimeEnvironment.getApplication();
        Location.choose(ctx, Location.custom("Dempo Makmur", "Indonesia: Sumatera Selatan",
                "Pagar Alam Utara, Kota Pagar Alam", -4.0301, 103.2104, 812));
        Location.Zone back = Location.chosen(ctx);
        assertEquals("Dempo Makmur", back.town);
        assertEquals(Integer.valueOf(812), back.altitudeMeters);
        assertEquals(103.2104, back.lon, 1e-6);

        Location.choose(ctx, Location.custom("Cibubur", "Indonesia: DKI Jakarta", "Ciracas", -6.36, 106.89, null));
        assertNull(Location.chosen(ctx).altitudeMeters);

        Location.choose(ctx, Location.byCode("ID_JKT"));
        assertEquals("ID_JKT", Location.chosen(ctx).code);
    }
}
