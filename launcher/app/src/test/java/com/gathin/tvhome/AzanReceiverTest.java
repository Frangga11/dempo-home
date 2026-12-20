package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

/** What the prayer-time alarm does, by what is on screen. Times and the following alarm never depend on it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class AzanReceiverTest {
    private Application app;
    private InputKeyService service;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Azan.schedule(app, "ID_PGA");
        service = Robolectric.setupService(InputKeyService.class);
    }

    @After public void nothingInFront() {
        service.onUnbind(new Intent());
    }

    @Test public void playsOverHomeAndOrdinaryApps() {
        for (String pkg : new String[] {app.getPackageName(), "com.google.android.youtube.tv"}) {
            bringToFront(pkg);
            fire(true);
        }
    }

    @Test public void playsWhenTheForegroundAppIsUnknown() {
        fire(true);
    }

    @Test public void remindsWithoutSoundOverLiveTvAndHdmiInputs() {
        for (String pkg : new String[] {"com.android.tv", "com.mediatek.wwtv.tvcenter", "com.sony.dtv.tvx"}) {
            bringToFront(pkg);
            fire(false);
        }
    }

    @Test public void theSetsOwnLiveTvAppCountsToo() {
        bringToFront("com.vendor.tuner");
        assertFalse(InputKeyService.liveTvInFront(""));
        assertTrue(InputKeyService.liveTvInFront("com.vendor.tuner"));
    }

    @Test public void playsAgainOnceLiveTvIsLeft() {
        bringToFront("com.android.tv");
        bringToFront(app.getPackageName());
        fire(true);
    }

    @Test public void forgetsTheForegroundAppWhenItCanNoLongerSeeIt() {
        bringToFront("com.android.tv");
        service.onUnbind(new Intent());
        fire(true);
    }

    @Test public void backOrOkClosesTheReminderAtOnceAndLeavesNothingBehind() throws Exception {
        NotificationManager notifications = app.getSystemService(NotificationManager.class);
        for (int key : new int[] {KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER}) {
            Intent intent = new Intent(app, AzanActivity.class).putExtra("prayer", 4)
                    .putExtra(AzanActivity.EXTRA_QUIET, true);
            Azan.showFullScreenNotification(app, 4, intent);
            AzanActivity card = Robolectric.buildActivity(AzanActivity.class, intent).setup().get();
            java.lang.reflect.Field player = AzanActivity.class.getDeclaredField("player");
            player.setAccessible(true);
            assertNull("no sound is prepared", player.get(card));
            View window = card.getWindow().getDecorView();
            assertEquals(View.VISIBLE, window.getVisibility());

            card.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            // Gone from sight on the press itself, while the window keeps the remote until the release.
            assertEquals("gone on the press itself", 0f, card.findViewById(android.R.id.content).getAlpha(), 0f);
            assertEquals(View.VISIBLE, window.getVisibility());
            assertFalse("the release must not reach the app underneath", card.isFinishing());
            card.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
            assertTrue(card.isFinishing());
            assertEquals("nothing left that could reopen it", 0, Shadows.shadowOf(notifications).size());
        }
    }

    private void bringToFront(String pkg) {
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(pkg);
        service.onAccessibilityEvent(event);
    }

    /** Fires the Maghrib alarm on time and checks the popup, its sound and that the next alarm is unchanged. */
    private void fire(boolean withSound) {
        ShadowAlarmManager alarms = Shadows.shadowOf(app.getSystemService(AlarmManager.class));
        NotificationManager notifications = app.getSystemService(NotificationManager.class);
        notifications.cancelAll();
        while (Shadows.shadowOf(app).getNextStartedActivity() != null) { }
        long next = alarms.peekNextScheduledAlarm().triggerAtTime;

        new AzanReceiver().onReceive(app, new Intent().putExtra("prayer", 4).putExtra("at", System.currentTimeMillis()));

        Intent started = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull("the reminder must open over " + InputKeyService.front(), started);
        assertEquals(AzanActivity.class.getName(), started.getComponent().getClassName());
        assertEquals(4, started.getIntExtra("prayer", -1));
        assertEquals(!withSound, started.getBooleanExtra(AzanActivity.EXTRA_QUIET, false));
        assertEquals(1, Shadows.shadowOf(notifications).size());
        assertEquals("the next azan keeps its time", next, alarms.peekNextScheduledAlarm().triggerAtTime);
    }
}
