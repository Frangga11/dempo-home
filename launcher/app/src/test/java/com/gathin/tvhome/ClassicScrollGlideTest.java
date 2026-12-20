package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClassicScrollGlideTest {
    @Test public void undisturbedGlideMatchesTheEasedFractionInBothDirections() {
        for (int[] run : new int[][] {{0, 400}, {400, 0}}) {
            ClassicScrollGlide glide = new ClassicScrollGlide(run[0], run[1]);
            int y = run[0];
            for (int i = 0; i <= 20; i++) {
                float fraction = i / 20f;
                y = glide.step(fraction, y);
                assertEquals(run[0] + (run[1] - run[0]) * fraction, y, 1f);
            }
            assertEquals(run[1], y);
        }
    }

    @Test public void layoutNudgeMidFlightStillLandsExactlyOnTarget() {
        ClassicScrollGlide glide = new ClassicScrollGlide(0, 300);
        int y = glide.step(0.5f, 0);
        y = glide.step(0.6f, y - 40);
        assertTrue(y > 110 && y < 300);
        assertEquals(300, glide.step(1f, y));
    }

    @Test public void retargetMidFlightStartsWhereTheContentIs() {
        ClassicScrollGlide first = new ClassicScrollGlide(0, 200);
        int y = first.step(0.4f, 0);
        ClassicScrollGlide second = new ClassicScrollGlide(y, 400);
        assertEquals(y, second.step(0f, y));
        assertEquals(400, second.step(1f, y));
    }
}
