package com.gathin.tvhome;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * The Ramadan capsule's words, measured with the real Inter font at Home's 14sp semibold, on the narrowest
 * capsule Home makes (30% of a 960dp screen less its margins): nothing is cut to "…" in any phase or language.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RamadanPillTextFitTest {
    private static long at(String date, String time) {
        return LocalDateTime.parse(date + "T" + time).atZone(ZoneId.of("Asia/Jakarta")).toInstant().toEpochMilli();
    }

    private static long[] day(String date) {
        return new long[]{at(date, "04:50"), at(date, "06:05"), at(date, "12:14"), at(date, "15:24"),
                at(date, "18:21"), at(date, "19:31")};
    }

    private static SplitPillTextView capsule(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        SplitPillTextView pill = new SplitPillTextView(context);
        pill.setTextSize(14f);
        pill.setTypeface(context.getResources().getFont(R.font.inter));
        pill.setFontVariationSettings("'wght' 600");
        pill.setSingleLine(true);
        int pad = Math.round(12f * density);
        pill.setPadding(pad, 0, pad, 0);
        int width = Math.round((960f - 60f) * 0.30f * density);
        int height = Math.round(30f * density);
        pill.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        pill.layout(0, 0, width, height);
        return pill;
    }

    @Test public void indonesian() {
        check(RuntimeEnvironment.getApplication());
    }

    @Test public void english() {
        Context app = RuntimeEnvironment.getApplication();
        android.content.res.Configuration config = new android.content.res.Configuration(app.getResources().getConfiguration());
        config.setLocale(java.util.Locale.ENGLISH);
        check(app.createConfigurationContext(config));
    }

    private void check(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        SplitPillTextView pill = capsule(context);
        int inner = pill.getWidth() - pill.getPaddingLeft() - pill.getPaddingRight();
        int half = Math.round(inner / 2f) - Math.round(12f * density);
        int glyph = Math.round(22f * density);
        String[][] moments = {{"2027-02-08", "03:58"}, {"2027-02-08", "10:00"}, {"2027-02-08", "18:30"}};
        for (String[] m : moments) {
            LocalDate d = LocalDate.parse(m[0]);
            RamadanMode.State s = RamadanMode.compute(d, at(m[0], m[1]), day(m[0]), day(d.plusDays(1).toString()), 0, false);
            CharSequence text = HomeRamadan.text(context, s, at(m[0], m[1]), pill);
            CharSequence[] parts = SplitPillTextView.halves(text);
            if (parts == null) {
                float width = pill.getPaint().measureText(text.toString().substring(1)) + glyph;
                assertTrue(m[1] + ": \"" + text + "\" " + width + "px in " + inner, width <= inner);
            } else {
                float left = pill.getPaint().measureText(parts[0].toString().substring(1)) + glyph;
                float right = pill.getPaint().measureText(parts[1].toString());
                assertTrue(m[1] + ": left \"" + parts[0] + "\" " + left + "px in " + half, left <= half);
                assertTrue(m[1] + ": right \"" + parts[1] + "\" " + right + "px in " + half, right <= half);
            }
        }
    }
}
