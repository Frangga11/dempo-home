package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

/** The watch timer's plan: which limit ends first, and its steps. Plain JVM, no clock. */
public class WatchTimerTest {
    private static final long MIN = 60_000L;

    private static Calendar clock() {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"));
        c.clear();
        return c;
    }

    private static long at(int hour, int minute) {
        Calendar c = clock();
        c.set(2026, Calendar.DECEMBER, 18, hour, minute, 0);
        return c.getTimeInMillis();
    }

    @Test public void nothingSetNothingEnds() {
        WatchTimer.Plan plan = WatchTimer.plan(at(19, 0), 0, 0, 0, 0, false, 21 * 60, 5 * 60, 0, clock());
        assertFalse(plan.active());
        assertNull(WatchTimer.nextStage(at(19, 0), plan.deadline, 5 * MIN));
    }

    @Test public void theEarliestLimitWins() {
        long now = at(19, 0);
        // A 60-minute timer, 30 minutes of a 2-hour day left, bedtime at 21.00: the day ends first.
        WatchTimer.Plan plan = WatchTimer.plan(now, now + 60 * MIN, 120, 90 * MIN, 0, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(WatchTimer.REASON_DAILY, plan.reason);
        assertEquals(now + 30 * MIN, plan.deadline);
        // Fifteen minutes more for the day: now the sitting's timer is first.
        plan = WatchTimer.plan(now, now + 40 * MIN, 120, 90 * MIN, 15 * MIN, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(WatchTimer.REASON_SESSION, plan.reason);
    }

    @Test public void bedtimeAppliesAtOnceInsideItsHoursAndAcrossMidnight() {
        assertTrue(WatchTimer.inWindow(23 * 60, 21 * 60, 5 * 60));
        assertTrue(WatchTimer.inWindow(2 * 60, 21 * 60, 5 * 60));
        assertFalse(WatchTimer.inWindow(12 * 60, 21 * 60, 5 * 60));
        long late = at(22, 10);
        WatchTimer.Plan plan = WatchTimer.plan(late, 0, 0, 0, 0, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(WatchTimer.REASON_BEDTIME, plan.reason);
        assertEquals(late, plan.deadline);
        // Put off by a parent: until then.
        plan = WatchTimer.plan(late, 0, 0, 0, 0, true, 21 * 60, 5 * 60, late + 15 * MIN, clock());
        assertEquals(late + 15 * MIN, plan.deadline);
        // Before it: at its start, today.
        plan = WatchTimer.plan(at(20, 0), 0, 0, 0, 0, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(at(21, 0), plan.deadline);
    }

    @Test public void warningThenTimeIsUpAndNeverOffUnlessChosen() {
        long now = at(19, 0);
        long end = now + 20 * MIN;
        assertArrayEquals(new long[]{WatchTimer.STAGE_WARN, end - 5 * MIN}, WatchTimer.nextStage(now, end, 5 * MIN));
        assertArrayEquals(new long[]{WatchTimer.STAGE_TIME_UP, end}, WatchTimer.nextStage(end - 5 * MIN, end, 5 * MIN));
        // Time already up when the TV is turned on: the screen shows at once.
        assertArrayEquals(new long[]{WatchTimer.STAGE_TIME_UP, now + 1000}, WatchTimer.afterTimeUp(now, 0, 0));
        // Once it showed, the TV stays on until someone chooses...
        assertNull(WatchTimer.afterTimeUp(now + MIN, now, 0));
        // ...unless standby after a wait without an answer was chosen.
        assertArrayEquals(new long[]{WatchTimer.STAGE_AUTO_OFF, now + 10 * MIN},
                WatchTimer.afterTimeUp(now + MIN, now, 10 * MIN));
    }

    @Test public void moreTimeCoversWhicheverLimitRanOut() {
        long late = at(22, 10);
        // Bedtime, with thirty minutes given by a parent: until then, and then time is up again.
        WatchTimer.Plan plan = WatchTimer.plan(late, 0, 120, 200 * MIN, 0, true, 21 * 60, 5 * 60, 0,
                late + 30 * MIN, clock());
        assertEquals(late + 30 * MIN, plan.deadline);
        plan = WatchTimer.plan(late + 31 * MIN, 0, 120, 231 * MIN, 0, true, 21 * 60, 5 * 60, 0,
                late + 30 * MIN, clock());
        assertEquals(late + 31 * MIN, plan.deadline);
    }

    @Test public void countdownTextAndClock() {
        assertEquals("42:10", WatchTimerSettings.countdown(42 * MIN + 10_000L));
        assertEquals("1:05:09", WatchTimerSettings.countdown(65 * MIN + 9_000L));
        assertEquals("21.00", WatchTimerActivity.clock(21 * 60));
        assertEquals("05.30", WatchTimerActivity.clock(5 * 60 + 30));
    }
}
