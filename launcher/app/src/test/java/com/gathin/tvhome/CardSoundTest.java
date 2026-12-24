package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.media.MediaPlayer;
import android.view.KeyEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowMediaPlayer;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** On a TV whose media service is slow to open or let go of a sound, the cards and Home do not wait for it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class CardSoundTest {
    private Application app;
    private final CountDownLatch opening = new CountDownLatch(1), leaving = new CountDownLatch(1);
    private final CountDownLatch tv = new CountDownLatch(1), released = new CountDownLatch(1);
    private final AtomicInteger starts = new AtomicInteger();
    private volatile boolean slowToOpen;
    private volatile String releasedOn;

    /** A player as slow as the TV that froze: it answers only when the test lets it. */
    private final class Slow extends MediaPlayer {
        @Override public void prepare() throws java.io.IOException {
            opening.countDown();
            if (slowToOpen) await(tv);
            super.prepare();
        }

        @Override public void start() {
            starts.incrementAndGet();
            super.start();
        }

        @Override public void release() {
            releasedOn = Thread.currentThread().getName();
            leaving.countDown();
            await(tv);
            super.release();
            released.countDown();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue("in time", latch.await(20, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(8_370, 0));
        Azan.setSoundChoice(app, Azan.SOUND_CHIME);
        CardSound.players = Slow::new;
    }

    @After public void tearDown() {
        tv.countDown();
        CardSound.players = MediaPlayer::new;
    }

    @Test public void okRightAfterTheAzanBeginsNeverWaitsForThePlayer() {
        ActivityController<AzanActivity> azan = Robolectric.buildActivity(AzanActivity.class,
                new Intent(app, AzanActivity.class).putExtra("prayer", 4)).setup();
        await(opening);
        closeWithOk(azan);
        await(leaving);
        assertEquals("the TV still holds the player, and the card is long gone", 1, released.getCount());
        assertEquals("card-sound", releasedOn);
        tv.countDown();
        await(released);
    }

    @Test public void okWhileTheAzanIsStillOpeningIsNeverHeard() {
        slowToOpen = true;
        ActivityController<AzanActivity> azan = Robolectric.buildActivity(AzanActivity.class,
                new Intent(app, AzanActivity.class).putExtra("prayer", 4)).setup();
        await(opening);
        closeWithOk(azan);
        tv.countDown();
        await(released);
        assertEquals("closed before it began: not a sound", 0, starts.get());
    }

    @Test public void thePrayersCardDoesNotWaitEither() {
        ActivityController<IftarDuaActivity> dua = Robolectric.buildActivity(IftarDuaActivity.class).setup();
        await(opening);
        closeWithOk(dua);
        await(leaving);
        assertEquals("card-sound", releasedOn);
        tv.countDown();
        await(released);
    }

    /** The birthday card lives in Home's own time: letting go of its tune froze Home the same way. */
    @Test public void theBirthdayCardDoesNotWaitForItsTune() throws Exception {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        Family.Member who = Family.parse(new org.json.JSONObject().put("name", "Aisyah").put("relation", "Anak")
                .put("gender", Family.WOMAN).put("year", 2012).put("month", 5).put("day", 17), java.util.Calendar.getInstance());
        assertTrue(BirthdayCard.preview(app, who));
        await(opening);
        long from = System.nanoTime();
        BirthdayCard.dismiss();
        assertTrue("without waiting", System.nanoTime() - from < 5_000_000_000L);
        assertFalse(BirthdayCard.showing());
        await(leaving);
        assertEquals("card-sound", releasedOn);
        tv.countDown();
        await(released);
    }

    private static void closeWithOk(ActivityController<? extends Activity> card) {
        long from = System.nanoTime();
        card.get().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
        assertFalse(card.get().isFinishing());
        card.get().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
        assertTrue(card.get().isFinishing());
        card.pause().stop().destroy();
        assertTrue("without waiting", System.nanoTime() - from < 5_000_000_000L);
    }
}
