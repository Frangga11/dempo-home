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

/** The prayer for breaking the fast: at Maghrib on Ramadan days only, before the azan, whole on its card. */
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

    @Test public void atMaghribThePrayerComesFirstThenTheAzan() {
        maghrib(4);
        assertEquals("the prayer, not yet the azan", IftarDuaActivity.class.getName(), started());
        assertNull(started());
        ActivityController<IftarDuaActivity> dua = dua(true);
        idle(IftarDua.NOT_SHOWN_MS + 500);
        assertNull("still being read", started());
        idle(IftarDuaActivity.READING_MS);
        assertEquals("the azan follows", AzanActivity.class.getName(), started());
        assertFalse("and the prayer stays", dua.get().isFinishing());
        idle(60_000);
        assertNull("only once", started());

        // Both on screen: the first press closes the azan, the prayer stays; the second closes the prayer.
        ActivityController<AzanActivity> azan = Robolectric.buildActivity(AzanActivity.class,
                new Intent(context, AzanActivity.class).putExtra("prayer", 4)).setup();
        press(azan.get());
        assertTrue("the azan first", azan.get().isFinishing());
        assertFalse("the prayer stays", dua.get().isFinishing());
        azan.pause().stop().destroy();
        dua.get().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
        assertFalse("nor does that press's release close it", dua.get().isFinishing());
        press(dua.get());
        assertTrue("then the prayer", dua.get().isFinishing());
        dua.pause().stop().destroy();
        assertNull("closing calls no second azan", started());
    }

    @Test public void theAzanEndsAndThePrayerStaysUntilTheRemote() {
        ActivityController<IftarDuaActivity> dua = dua(true);
        ActivityController<AzanActivity> azan = Robolectric.buildActivity(AzanActivity.class,
                new Intent(context, AzanActivity.class).putExtra("prayer", 4)).setup();
        azan.get().finish();
        azan.pause().stop().destroy();
        int awake = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        assertTrue((dua.get().getWindow().getAttributes().flags & awake) != 0);
        idle(IftarDuaActivity.AWAKE_MS + 60 * 60_000L);
        assertFalse("still there an hour later", dua.get().isFinishing());
        assertEquals("the TV may rest", 0, dua.get().getWindow().getAttributes().flags & awake);
        press(dua.get());
        assertTrue("TUTUP closes it", dua.get().isFinishing());
        dua.pause().stop().destroy();
    }

    @Test public void theRecitationIsHeardInFullBeforeTheAzan() {
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider(
                source -> new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(8_370, 0));
        drain();
        ActivityController<IftarDuaActivity> dua = dua(true);
        idle(8_000);
        assertNull("still reciting", started());
        idle(370 + IftarDuaActivity.BREATH_MS + 200);
        assertEquals("the azan right after", AzanActivity.class.getName(), started());
        assertFalse("and the card stays", dua.get().isFinishing());
        dua.pause().stop().destroy();

        // Over a broadcast that cannot be paused it stays silent, and the time to read is kept.
        drain();
        ActivityController<IftarDuaActivity> quiet = Robolectric.buildActivity(IftarDuaActivity.class,
                new Intent(context, IftarDuaActivity.class).putExtra(IftarDuaActivity.EXTRA_THEN_AZAN, true)
                        .putExtra(AzanActivity.EXTRA_QUIET, true)).setup();
        idle(12_000);
        assertNull(started());
        idle(IftarDuaActivity.READING_MS);
        assertEquals(AzanActivity.class.getName(), started());
        quiet.pause().stop().destroy();
    }

    @Test public void closedEarlyTheAzanComesAtOnce() {
        ActivityController<IftarDuaActivity> dua = dua(true);
        drain();
        dua.get().finish();
        assertEquals(AzanActivity.class.getName(), started());
        dua.pause().stop().destroy();
        assertNull("once", started());
    }

    @Test public void heldBackByAndroidTheAzanStillComes() {
        maghrib(4);
        assertEquals(IftarDuaActivity.class.getName(), started());
        idle(IftarDua.NOT_SHOWN_MS + 500);
        assertEquals(AzanActivity.class.getName(), started());
    }

    @Test public void theTwoCardsDoNotTouch() throws Exception {
        ActivityController<AzanActivity> azan = Robolectric.buildActivity(AzanActivity.class,
                new Intent(context, AzanActivity.class).putExtra("prayer", 4)).setup();
        idle(200);
        View card = ((ViewGroup) azan.get().findViewById(android.R.id.content)).getChildAt(0);
        card.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        float d = context.getResources().getDisplayMetrics().density;
        float bottom = azan.get().getWindow().getAttributes().y / d + card.getMeasuredHeight() / d;
        System.out.println("RAMADAN azan card ends at " + bottom + "dp, the prayer starts at " + IftarDuaActivity.TOP_DP);
        assertTrue("8dp or more between them: " + bottom, bottom + 8 <= IftarDuaActivity.TOP_DP);
        assertTrue("and the prayer ends on the screen", IftarDuaActivity.TOP_DP + IftarDuaActivity.HEIGHT_DP <= 540 - 24);
        both(azan.get(), card, d);
        azan.pause().stop().destroy();
    }

    /** Both cards where the TV puts them, for review. */
    private void both(AzanActivity azan, View azanCard, float d) throws Exception {
        ActivityController<IftarDuaActivity> dua = dua(true);
        View card = dua.get().getWindow().getDecorView().findViewWithTag("iftar.card");
        int w = Math.round(IftarDuaActivity.WIDTH_DP * d), h = Math.round(IftarDuaActivity.HEIGHT_DP * d);
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        card.layout(0, 0, w, h);
        azanCard.layout(0, 0, azanCard.getMeasuredWidth(), azanCard.getMeasuredHeight());
        Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        canvas.drawColor(0xFF22303C);
        canvas.save();
        canvas.translate((1920 - w) / 2f, dua.get().getWindow().getAttributes().y);
        card.draw(canvas);
        canvas.restore();
        canvas.translate((1920 - azanCard.getWidth()) / 2f, azan.getWindow().getAttributes().y);
        azanCard.draw(canvas);
        File dir = new File("build/test-results/testReleaseUnitTest/setup");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "iftar-both.png"))) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        screen.recycle();
        dua.pause().stop().destroy();
    }

    @Test public void otherPrayersAndOtherDaysHaveOnlyTheAzan() {
        maghrib(5);
        assertEquals("Isya", AzanActivity.class.getName(), started());
        IftarDua.setEnabled(context, false);
        maghrib(4);
        assertEquals("switched off", AzanActivity.class.getName(), started());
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
            ActivityController<IftarDuaActivity> c = dua(true);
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

    /** The prayer time's alarm, now. */
    private void maghrib(int prayer) {
        drain();
        new AzanReceiver().onReceive(context, new Intent(context, AzanReceiver.class)
                .putExtra("prayer", prayer).putExtra("at", System.currentTimeMillis()));
    }

    private ActivityController<IftarDuaActivity> dua(boolean thenAzan) {
        ActivityController<IftarDuaActivity> c = Robolectric.buildActivity(IftarDuaActivity.class,
                new Intent(context, IftarDuaActivity.class).putExtra(IftarDuaActivity.EXTRA_THEN_AZAN, thenAzan)).setup();
        return c;
    }

    private static void press(android.app.Activity a) {
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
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

    /** Time passes, for the card's sound on its own thread too. */
    private static void idle(long ms) {
        for (long left = ms; left > 0; left -= 500) {
            sounds();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Math.min(500, left)));
        }
        sounds();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void sounds() {
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if (!t.getName().equals("card-sound") || !(t instanceof android.os.HandlerThread)) continue;
            Looper looper = ((android.os.HandlerThread) t).getLooper();
            try {
                if (looper != null) shadowOf(looper).idle();
            } catch (RuntimeException ended) {
                // The sound was let go meanwhile.
            }
        }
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
