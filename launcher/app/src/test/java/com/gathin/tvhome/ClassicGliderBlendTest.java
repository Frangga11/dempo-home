package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ClassicGliderBlendTest {
    @Test public void blendFollowsTheGlideFromStartToEnd() {
        ClassicGliderBlend blend = new ClassicGliderBlend();
        blend.reset(0f);
        assertEquals(0f, blend.advance(0f), 0.0001f);
        assertEquals(0.5f, blend.advance(0.5f), 0.0001f);
        assertEquals(1f, blend.advance(1f), 0.0001f);
    }

    @Test public void restartedGlideNeverSendsTheBlendBackwards() {
        ClassicGliderBlend blend = new ClassicGliderBlend();
        blend.reset(0f);
        assertEquals(0.6f, blend.advance(0.6f), 0.0001f);
        assertEquals(0.6f, blend.advance(0f), 0.0001f);
        assertEquals(0.8f, blend.advance(0.5f), 0.0001f);
        assertEquals(1f, blend.advance(1f), 0.0001f);
    }

    @Test public void blendJoiningARunningGlideStartsAtZero() {
        ClassicGliderBlend blend = new ClassicGliderBlend();
        blend.reset(0.6f);
        assertEquals(0f, blend.advance(0.6f), 0.0001f);
        assertEquals(0.5f, blend.advance(0.8f), 0.0001f);
        assertEquals(1f, blend.advance(1f), 0.0001f);
    }

    @Test public void interpolationClampsAndUsesMidpoint() {
        assertEquals(20f, ClassicGliderBlend.interpolate(10f, 30f, 0.5f), 0.0001f);
        assertEquals(10f, ClassicGliderBlend.interpolate(10f, 30f, -1f), 0.0001f);
        assertEquals(30f, ClassicGliderBlend.interpolate(10f, 30f, 2f), 0.0001f);
    }
}
