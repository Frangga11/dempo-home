package com.gathin.tvhome;

import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class WeatherV4LayoutContractTest {
    public static class TestActivity extends Activity {
        @Override
        protected void onCreate(Bundle savedInstanceState) {
            setTheme(android.R.style.Theme_Material);
            super.onCreate(savedInstanceState);
        }
    }

    @Test
    public void weatherIsOnePanelWithEveryApprovedSurfaceAndNoScrolling() {
        Activity activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        View root = LayoutInflater.from(activity).inflate(R.layout.activity_weather, null, false);

        for (int id : new int[]{R.id.weatherBgView, R.id.weatherMainCard, R.id.weatherLocation, R.id.weatherTicker,
                R.id.weatherUpdated, R.id.weatherRefresh, R.id.weatherClock, R.id.weatherDate, R.id.weatherMainIcon,
                R.id.weatherMainTemp, R.id.weatherFeelsLike, R.id.weatherMainCondition, R.id.weatherHigh,
                R.id.weatherLow, R.id.weatherHumidity, R.id.weatherWind, R.id.weatherWindArrow, R.id.weatherGust,
                R.id.weatherDew, R.id.weatherPressure, R.id.weatherUv, R.id.weatherAqiValue, R.id.weatherNo2,
                R.id.weatherO3, R.id.weatherSo2, R.id.weatherCo, R.id.weatherPm25, R.id.weatherPm10,
                R.id.hourlyContainer, R.id.dailyContainer}) {
            assertNotNull(root.findViewById(id));
        }
        assertNoScroller(root);

        // All of it fits the TV's 540dp height, as the weather screen itself lays it out.
        Activity weather = Robolectric.buildActivity(WeatherActivity.class).setup().get();
        View panel = weather.findViewById(R.id.weatherPanel);
        float density = weather.getResources().getDisplayMetrics().density;
        panel.measure(View.MeasureSpec.makeMeasureSpec(Math.round(900 * density), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        org.junit.Assert.assertTrue("panel is " + panel.getMeasuredHeight() / density + "dp tall",
                panel.getMeasuredHeight() <= 510 * density);
    }

    private static void assertNoScroller(View view) {
        org.junit.Assert.assertFalse(view instanceof android.widget.ScrollView
                || view instanceof android.widget.HorizontalScrollView);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) assertNoScroller(group.getChildAt(i));
        }
    }
}
