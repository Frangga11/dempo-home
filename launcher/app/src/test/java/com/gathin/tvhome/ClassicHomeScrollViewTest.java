package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Looper;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;

import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class ClassicHomeScrollViewTest {
    private ClassicHomeScrollView scroll;
    private int ends;

    @Before public void setUp() {
        // Real 16 ms frames tied to the clock; by default one idle() plays an animation to its end.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        scroll = new ClassicHomeScrollView(RuntimeEnvironment.getApplication());
        View content = new View(RuntimeEnvironment.getApplication());
        content.setMinimumHeight(3000);
        scroll.addView(content, new android.widget.FrameLayout.LayoutParams(1000, 3000));
        scroll.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY));
        scroll.layout(0, 0, 1000, 500);
        scroll.setGlideListener(new ClassicHomeScrollView.GlideListener() {
            @Override public void onGlideFrame(float progress) { }
            @Override public void onGlideEnd() { ends++; }
        });
    }

    private void advance(long ms) {
        // A single long idleFor() is one clock jump, hence one frame; step frame by frame instead.
        for (long t = 0; t < ms; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    @Test public void repeatedRequestsForOneTargetDoNotJump() {
        scroll.glideTo(400, false);
        scroll.glideTo(400, false);
        assertTrue(scroll.getScrollY() < 400);
        advance(500);
        assertEquals(400, scroll.getScrollY());
        assertFalse(scroll.isGliding());
        assertEquals(1, ends);
    }

    @Test public void fastRetargetContinuesFromTheCurrentOffset() {
        scroll.glideTo(400, false);
        advance(64);
        int mid = scroll.getScrollY();
        assertTrue("must still be mid-flight, was at " + mid, scroll.isGliding() && mid > 0 && mid < 400);
        assertEquals(0, ends);
        scroll.glideTo(800, false);
        // It sets off from the current offset, one frame of travel in, never from 0 or 400.
        int firstStep = scroll.getScrollY() - mid;
        assertTrue("first step was " + firstStep, firstStep > 0 && firstStep < (800 - mid) * 0.25f);
        advance(500);
        assertEquals(800, scroll.getScrollY());
        assertEquals(1, ends);
    }

    @Test public void jumpStopsTheGlide() {
        scroll.glideTo(400, false);
        scroll.jumpTo(0);
        advance(500);
        assertEquals(0, scroll.getScrollY());
    }
}
