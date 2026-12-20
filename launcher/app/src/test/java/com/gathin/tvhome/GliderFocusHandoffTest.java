package com.gathin.tvhome;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 34)
public class GliderFocusHandoffTest {
    @Test
    public void absoluteHeaderHandoffClearsPreviousRecyclerScrollCompensation() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        Glider glider = new Glider(context, false);

        // Simulate the legacy RecyclerView scroll owner having moved the Glider.
        glider.scrolled(96f);
        assertEquals(-96f, scrollShift(glider), 0.001f);

        // Header coordinates are absolute window/root coordinates, not scroll-relative.
        glider.appearAt(120f, 40f, 260f, 100f, 20f);

        assertEquals(0f, scrollShift(glider), 0.001f);
    }

    /**
     * The Dock paints the cursor inside its own picture. Once the cursor is gone, that picture must
     * be redrawn, even when the Dock itself was scrolled away in the same frame.
     */
    @Test
    public void companionIsRedrawnOnceMoreAfterTheCursorLeavesIt() {
        Context context = RuntimeEnvironment.getApplication();
        Glider glider = new Glider(context, true);
        android.graphics.RectF dockArea = new android.graphics.RectF(0f, 0f, 400f, 100f);
        boolean[] painted = {false};
        android.view.View dock = new android.view.View(context) {
            @Override public void invalidate() {
                super.invalidate();
                float[] shape = new float[5];
                if (glider == null || dockArea == null) return;
                painted[0] = glider.copyVisualBounds(shape) && android.graphics.RectF.intersects(
                        dockArea, new android.graphics.RectF(shape[0], shape[1], shape[2], shape[3]));
            }
        };
        glider.addCompanion(dock, dockArea);
        glider.appearAt(20f, 20f, 120f, 80f, 10f);
        org.junit.Assert.assertTrue("the Dock shows the cursor while it is there", painted[0]);

        dockArea.offset(0f, -600f);
        glider.moveToVisualImmediately(20f, 300f, 120f, 360f, 10f);
        org.junit.Assert.assertFalse("no piece of the cursor may stay behind in the Dock", painted[0]);
    }

    /**
     * After the Grid has scrolled, a Dock card or a header capsule is given in screen coordinates and
     * the cursor must be drawn exactly there, not as far above it as the Grid had scrolled.
     */
    @Test
    public void screenTargetsIgnoreTheGridsEarlierScrolling() {
        Context context = RuntimeEnvironment.getApplication();
        Glider glider = new Glider(context, false);
        glider.appearAt(100f, 200f, 220f, 320f, 20f);
        glider.scrolled(300f);  // the Grid scrolled a row and a half while a tile had focus
        float[] shape = new float[5];

        glider.moveToScreenImmediately(400f, 900f, 520f, 1020f, 20f);
        glider.copyVisualBounds(shape);
        assertEquals("a Dock card's cursor sits on the card", 900f, shape[1], 0.001f);
        assertEquals(1020f, shape[3], 0.001f);

        glider.moveToVisualImmediately(100f, 500f, 220f, 620f, 20f);
        glider.copyVisualBounds(shape);
        assertEquals("back in the Grid it still lands on the tile", 500f, shape[1], 0.001f);
    }

    private static float scrollShift(Glider glider) throws Exception {
        Field field = Glider.class.getDeclaredField("yShift");
        field.setAccessible(true);
        return field.getFloat(glider);
    }
}
