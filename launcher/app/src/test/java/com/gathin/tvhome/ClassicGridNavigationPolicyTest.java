package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClassicGridNavigationPolicyTest {
    @Test public void firstGridRowUpReturnsToDockAtSameColumn() {
        ClassicGridNavigationPolicy.Target target =
                ClassicGridNavigationPolicy.fromGrid(2, android.view.KeyEvent.KEYCODE_DPAD_UP, 4, 9, 3);
        assertTrue(target.dock);
        assertEquals(2, target.position);
    }

    @Test public void gridHorizontalEdgesDoNotWrap() {
        ClassicGridNavigationPolicy.Target left =
                ClassicGridNavigationPolicy.fromGrid(4, android.view.KeyEvent.KEYCODE_DPAD_LEFT, 4, 9, 4);
        ClassicGridNavigationPolicy.Target right =
                ClassicGridNavigationPolicy.fromGrid(8, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, 4, 9, 4);
        assertFalse(left.dock);
        assertEquals(4, left.position);
        assertEquals(8, right.position);
    }

    @Test public void gridDownPreservesColumnAndUsesClassicIncompleteRowFallback() {
        ClassicGridNavigationPolicy.Target normal =
                ClassicGridNavigationPolicy.fromGrid(5, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 4, 10, 4);
        ClassicGridNavigationPolicy.Target incomplete =
                ClassicGridNavigationPolicy.fromGrid(3, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 4, 6, 4);
        assertEquals(9, normal.position);
        assertEquals(5, incomplete.position);
    }

    @Test public void finalGridRowDownIsAStableBoundary() {
        ClassicGridNavigationPolicy.Target target =
                ClassicGridNavigationPolicy.fromGrid(8, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 4, 9, 4);
        assertEquals(8, target.position);
    }

    @Test public void changingColumnCountRecomputesVerticalFocusForThreeAndFiveColumns() {
        ClassicGridNavigationPolicy.Target threeColumns =
                ClassicGridNavigationPolicy.fromGrid(2, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 3, 8, 3);
        assertFalse(threeColumns.dock);
        assertEquals(5, threeColumns.position);

        ClassicGridNavigationPolicy.Target fiveColumns =
                ClassicGridNavigationPolicy.fromGrid(4, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 5, 12, 5);
        assertFalse(fiveColumns.dock);
        assertEquals(9, fiveColumns.position);

        ClassicGridNavigationPolicy.Target fiveColumnUp =
                ClassicGridNavigationPolicy.fromGrid(4, android.view.KeyEvent.KEYCODE_DPAD_UP, 5, 12, 5);
        assertTrue(fiveColumnUp.dock);
        assertEquals(4, fiveColumnUp.position);
    }

    @Test public void dockDownMapsToGridAtSameSlot() {
        ClassicGridNavigationPolicy.Target target =
                ClassicGridNavigationPolicy.fromDock(2, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 4, 7, 0);
        assertFalse(target.dock);
        assertEquals(2, target.position);
    }

    @Test public void dockDownIntoGridAtSameNumericPositionStillTransfersRegion() {
        ClassicGridNavigationPolicy.Target target =
                ClassicGridNavigationPolicy.fromDock(0, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 5, 12, -1);
        assertFalse(target.dock);
        assertEquals(0, target.position);
        assertTrue(ClassicGridNavigationPolicy.transfersOutOfDock(target, 0));
    }

    @Test public void unchangedDockTargetDoesNotRequestRedundantTransfer() {
        ClassicGridNavigationPolicy.Target target =
                ClassicGridNavigationPolicy.fromDock(0, android.view.KeyEvent.KEYCODE_DPAD_LEFT, 5, 12, -1);
        assertFalse(ClassicGridNavigationPolicy.transfersOutOfDock(target, 0));
    }

    @Test public void dockUpUsesTheSingleTopShelfExitTarget() {
        ClassicGridNavigationPolicy.Target target =
                ClassicGridNavigationPolicy.fromDock(1, android.view.KeyEvent.KEYCODE_DPAD_UP, 4, 7, -1);
        assertTrue(target.dock);
        assertEquals(-1, target.position);
    }

    @Test public void dockLeftAndRightStayInsideTheDockRow() {
        ClassicGridNavigationPolicy.Target left =
                ClassicGridNavigationPolicy.fromDock(0, android.view.KeyEvent.KEYCODE_DPAD_LEFT, 4, 7, -1);
        ClassicGridNavigationPolicy.Target right =
                ClassicGridNavigationPolicy.fromDock(3, android.view.KeyEvent.KEYCODE_DPAD_RIGHT, 4, 7, -1);
        assertTrue(left.dock);
        assertTrue(right.dock);
        assertEquals(0, left.position);
        assertEquals(3, right.position);
    }

    @Test public void everyCapacityReachesTheGridAndReturnsToItsOwnSideOfTheDock() {
        for (int capacity : new int[] {4, 5, 6}) {
            int previous = -1;
            for (int slot = 0; slot < capacity; slot++) {
                ClassicGridNavigationPolicy.Target down = ClassicGridNavigationPolicy.fromDock(
                        slot, android.view.KeyEvent.KEYCODE_DPAD_DOWN, capacity, 12, -1, capacity, 5);
                assertFalse(down.dock);
                assertTrue("must land in the first row", down.position >= 0 && down.position < 5);
                assertTrue("columns must not cross", down.position >= previous);
                previous = down.position;
                ClassicGridNavigationPolicy.Target up = ClassicGridNavigationPolicy.fromGrid(
                        down.position, android.view.KeyEvent.KEYCODE_DPAD_UP, 5, 12, capacity, capacity);
                assertTrue(up.dock);
                assertTrue(Math.abs(up.position - slot) <= (capacity == 6 ? 1 : 0));
            }
        }
    }

    @Test public void aShortGridStillReceivesFocusFromTheLastDockSlot() {
        assertEquals(1, ClassicGridNavigationPolicy.fromDock(
                5, android.view.KeyEvent.KEYCODE_DPAD_DOWN, 6, 2, -1, 6, 5).position);
    }
}
