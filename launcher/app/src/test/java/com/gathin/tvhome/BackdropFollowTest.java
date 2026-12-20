package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Glass shows the wallpaper behind it, so a panel that slides must be redrawn where it comes to rest. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class BackdropFollowTest {
    @Test public void aSlidingPanelIsRedrawnUntilItHasArrived() {
        List<Float> redrawnAt = new ArrayList<>();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View panel = new View(activity) {
            @Override public void invalidate() {
                super.invalidate();
                redrawnAt.add(getTranslationX());
            }
        };
        activity.setContentView(panel);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertEquals("left to itself, the last picture is from the start of the slide", 16f,
                lastRedraw(panel, redrawnAt, false), 0f);
        assertEquals("followed, it is from where the panel stopped", 0f,
                lastRedraw(panel, redrawnAt, true), 0f);
        assertTrue(redrawnAt.size() > 2);
    }

    private static float lastRedraw(View panel, List<Float> redrawnAt, boolean follow) {
        panel.setTranslationX(16f);
        redrawnAt.clear();
        panel.invalidate();
        (follow ? Backdrop.follow(panel) : panel.animate()).translationX(0f).setDuration(190).start();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(0f, panel.getTranslationX(), 0f);
        return redrawnAt.get(redrawnAt.size() - 1);
    }
}
