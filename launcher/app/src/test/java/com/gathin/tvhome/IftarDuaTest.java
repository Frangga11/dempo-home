package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowInstrumentation;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

/** The prayer for breaking the fast: after the Maghrib azan on Ramadan days only, whole on its card. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class IftarDuaTest {
    private Context context;

    @Before public void setUp() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        context = RuntimeEnvironment.getApplication();
        AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
        Azan.setSoundChoice(context, Azan.SOUND_SILENT);
        RamadanMode.setPreview(context, true, System.currentTimeMillis());
        drain();
    }

    @After public void tearDown() {
        RamadanMode.setPreview(context, false, System.currentTimeMillis());
    }

    @Test public void maghribAzanHandsOverToThePrayer() {
        assertEquals(IftarDuaActivity.class.getName(), afterAzan(4));
    }

    @Test public void otherPrayersAndOtherDaysDoNot() {
        assertNull("Isya", afterAzan(5));
        IftarDua.setEnabled(context, false);
        assertNull("switched off", afterAzan(4));
        IftarDua.setEnabled(context, true);
        RamadanMode.setPreview(context, false, System.currentTimeMillis());
        long december = 1_798_020_000_000L;  // 23 December 2026: Rajab
        assertFalse("not Ramadan", IftarDua.due(context, december));
        assertTrue("10 February 2027 is", IftarDua.due(context, december + 49L * 86_400_000L));
    }

    @Test public void withTheMaghribAzanOffTheAlarmOpensIt() {
        Intent now = new Intent(context, IftarDua.class).putExtra("at", System.currentTimeMillis());
        new IftarDua().onReceive(context, now);
        assertNull("the azan comes first when it is on", started());
        Azan.set(context, 4, false);
        try {
            new IftarDua().onReceive(context, now);
            assertEquals(IftarDuaActivity.class.getName(), started());
            new IftarDua().onReceive(context, new Intent(context, IftarDua.class)
                    .putExtra("at", System.currentTimeMillis() - 10 * 60_000L));
            assertNull("late: dropped", started());
        } finally {
            Azan.set(context, 4, true);
        }
    }

    @Test public void theCardIsWholeAndTheRemoteClosesIt() throws Exception {
        for (String language : new String[]{AppLanguage.LANG_EN, AppLanguage.LANG_ID}) {
            AppLanguage.setLanguage(context, language);
            ActivityController<IftarDuaActivity> c = Robolectric.buildActivity(IftarDuaActivity.class).setup();
            IftarDuaActivity a = c.get();
            idle(400);
            float d = context.getResources().getDisplayMetrics().density;
            View card = a.getWindow().getDecorView().findViewWithTag("iftar.card");
            assertNotNull(card);
            int w = Math.round(IftarDuaActivity.WIDTH_DP * d), h = Math.round(IftarDuaActivity.HEIGHT_DP * d);
            card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            card.layout(0, 0, w, h);
            picture(card, "iftar-" + language);
            whole((ViewGroup) card, h);

            View close = card.findViewWithTag("iftar.close");
            assertTrue("opens with no cursor", card.isFocused());
            a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
            assertFalse("the release of the OK that closed the azan does not close this too", a.isFinishing());
            key(a, KeyEvent.KEYCODE_DPAD_DOWN);
            assertTrue(close.isFocused());
            key(a, KeyEvent.KEYCODE_DPAD_CENTER);
            assertTrue("OK closes", a.isFinishing());
            c.pause().stop().destroy();
        }
    }

    /** Every line is drawn in full, inside the card, and TUTUP is on it. */
    private static void whole(ViewGroup card, int height) {
        for (int i = 0; i < card.getChildCount(); i++) {
            View v = card.getChildAt(i);
            assertTrue("inside the card: " + v.getBottom() + " of " + height, v.getBottom() <= height);
            assertTrue("has room", v.getHeight() > 0);
            if (v instanceof TextView) {
                TextView t = (TextView) v;
                assertNotNull(t.getLayout());
                assertEquals("one line: " + t.getText(), 1, t.getLayout().getLineCount());
            }
        }
        TextView arabic = card.findViewWithTag("iftar.arabic");
        assertEquals("the Arabic on one line", 1, arabic.getLayout().getLineCount());
        assertEquals(0, arabic.getLayout().getEllipsisCount(0));
        assertTrue("and large", arabic.getTextSize() >= 26 * card.getResources().getDisplayMetrics().scaledDensity);
    }

    private String afterAzan(int prayer) {
        drain();
        ActivityController<AzanActivity> azan = Robolectric.buildActivity(AzanActivity.class,
                new Intent(context, AzanActivity.class).putExtra("prayer", prayer)).setup();
        idle(200);
        azan.get().finish();
        azan.get().finish();
        String next = started();
        assertNull("only once", started());
        azan.pause().stop().destroy();
        return next;
    }

    private String started() {
        Intent i = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        return i == null || i.getComponent() == null ? null : i.getComponent().getClassName();
    }

    private void drain() {
        while (shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity() != null) { }
    }

    private static void key(IftarDuaActivity a, int code) {
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void picture(View card, String name) throws Exception {
        File dir = new File("build/test-results/testReleaseUnitTest/setup");
        dir.mkdirs();
        Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        canvas.drawColor(0xFF22303C);
        canvas.translate((1920 - card.getWidth()) / 2f, (1080 - card.getHeight()) / 2f);
        card.draw(canvas);
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        screen.recycle();
    }
}
