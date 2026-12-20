package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Contract tests ported from Home Universal Classic Move Mode policy. */
public class ClassicAppMovePolicyTest {
    @Test public void horizontalMovementStopsAtRowEdges() {
        assertEquals(4, ClassicAppMovePolicy.target(4, 10, 4, -1, 0));
        assertEquals(5, ClassicAppMovePolicy.target(4, 10, 4, 1, 0));
        assertEquals(7, ClassicAppMovePolicy.target(7, 10, 4, 1, 0));
    }

    @Test public void verticalMovementPreservesColumnAndHandlesIncompleteRows() {
        assertEquals(1, ClassicAppMovePolicy.target(5, 10, 4, 0, -1));
        assertEquals(9, ClassicAppMovePolicy.target(5, 10, 4, 0, 1));
        assertEquals(9, ClassicAppMovePolicy.target(9, 10, 4, 0, 1));
    }

    @Test public void invalidPositionsAndColumnsAreStable() {
        assertEquals(-1, ClassicAppMovePolicy.target(-1, 10, 4, 1, 0));
        assertEquals(3, ClassicAppMovePolicy.target(3, 10, 0, 0, 1));
    }
    @Test public void bumpOnlyPlaysWhenValidMoveTargetsCurrentSlot() {
        org.junit.Assert.assertTrue(ClassicAppMovePolicy.isBoundaryBump(4, 4));
        org.junit.Assert.assertFalse(ClassicAppMovePolicy.isBoundaryBump(4, 5));
        org.junit.Assert.assertFalse(ClassicAppMovePolicy.isBoundaryBump(-1, -1));
    }

    @Test public void pauseCancelsClassicPreviewOnlyWhenNoInternalOverlayIsShowing() {
        org.junit.Assert.assertTrue(ClassicAppMovePolicy.shouldCancelOnPause(true, false));
        org.junit.Assert.assertFalse(ClassicAppMovePolicy.shouldCancelOnPause(true, true));
        org.junit.Assert.assertFalse(ClassicAppMovePolicy.shouldCancelOnPause(false, false));
    }

    @Test public void classicChromeFollowsGridFocusAndStaysStableDuringMove() {
        org.junit.Assert.assertTrue(
                ClassicAppMovePolicy.shouldHideClassicChrome(true, true, false, false));
        org.junit.Assert.assertFalse(
                ClassicAppMovePolicy.shouldHideClassicChrome(true, false, false, true));
        org.junit.Assert.assertTrue(
                ClassicAppMovePolicy.shouldHideClassicChrome(true, false, true, true));
        org.junit.Assert.assertFalse(
                ClassicAppMovePolicy.shouldHideClassicChrome(true, true, true, false));
        org.junit.Assert.assertFalse(
                ClassicAppMovePolicy.shouldHideClassicChrome(false, true, false, false));
    }

    @Test public void classicGridFocusWaitsForScrollToSettle() {
        org.junit.Assert.assertTrue(ClassicAppMovePolicy.isScrollSettled(100, 102));
        org.junit.Assert.assertTrue(ClassicAppMovePolicy.isScrollSettled(102, 100));
        org.junit.Assert.assertFalse(ClassicAppMovePolicy.isScrollSettled(100, 103));
        org.junit.Assert.assertFalse(ClassicAppMovePolicy.isScrollSettled(100, 140));
    }

    @Test public void dockAndGridRowsMayHaveDifferentLengths() {
        // Dock of four, then Grid rows of five: 0-3 | 4-8 | 9-11
        assertEquals(3, ClassicAppMovePolicy.target(3, 12, 4, 5, 1, 0));
        assertEquals(4, ClassicAppMovePolicy.target(0, 12, 4, 5, 0, 1));
        assertEquals(0, ClassicAppMovePolicy.target(4, 12, 4, 5, 0, -1));
        assertEquals(9, ClassicAppMovePolicy.target(4, 12, 4, 5, 0, 1));
        assertEquals(8, ClassicAppMovePolicy.target(8, 12, 4, 5, 1, 0));
        // Dock of six, then rows of five: 0-5 | 6-10 | 11
        assertEquals(5, ClassicAppMovePolicy.target(4, 12, 6, 5, 1, 0));
        assertEquals(10, ClassicAppMovePolicy.target(5, 12, 6, 5, 0, 1));
        assertEquals(5, ClassicAppMovePolicy.target(10, 12, 6, 5, 0, -1));
    }

    @Test public void equalLengthsKeepTheOriginalClassicRule() {
        int[][] steps = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int i = 0; i < 13; i++) for (int[] d : steps) {
            assertEquals(ClassicAppMovePolicy.target(i, 13, 5, d[0], d[1]),
                    ClassicAppMovePolicy.target(i, 13, 5, 5, d[0], d[1]));
        }
    }
}
