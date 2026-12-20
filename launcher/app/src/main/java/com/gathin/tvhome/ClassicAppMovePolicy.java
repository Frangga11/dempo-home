package com.gathin.tvhome;

/**
 * Classic Home Universal grid move policy.
 *
 * Source: https://github.com/destradess/tv-home-universal
 * Original file: launcher/src/io/github/tvhome/universal/AppMovePolicy.java
 * Copyright (c) 2026 Mihir Gupta. Licensed under the MIT License.
 */
final class ClassicAppMovePolicy {
    private ClassicAppMovePolicy() {}

    static int target(int index, int count, int columns, int dx, int dy) {
        if (index < 0 || index >= count || columns < 1) return index;
        if (dx < 0) return index % columns > 0 ? index - 1 : index;
        if (dx > 0) return index % columns < columns - 1 && index + 1 < count ? index + 1 : index;
        if (dy < 0) return index >= columns ? index - columns : index;
        if (dy > 0) {
            int nextRow = (index / columns + 1) * columns;
            return nextRow < count ? Math.min(index + columns, count - 1) : index;
        }
        return index;
    }

    /**
     * The same step for one ordered list shown as a Dock of {@code capacity} slots followed by Grid
     * rows of {@code columns}. The two lengths are independent settings.
     */
    static int target(int index, int count, int capacity, int columns, int dx, int dy) {
        if (index < 0 || index >= count || columns < 1 || capacity < 1) return index;
        int dock = Math.min(capacity, count), gridCount = count - dock;
        if (index < dock) {
            if (dx < 0) return Math.max(0, index - 1);
            if (dx > 0) return Math.min(dock - 1, index + 1);
            if (dy <= 0 || gridCount == 0) return index;
            return dock + Math.min(gridCount - 1,
                    ClassicGridNavigationPolicy.gridColumnForDockSlot(index, dock, capacity, columns));
        }
        int cell = index - dock;
        if (dy < 0 && cell < columns) {
            return ClassicGridNavigationPolicy.dockSlotForGridColumn(cell, dock, capacity, columns);
        }
        return dock + target(cell, gridCount, columns, dx, dy);
    }

    /** A bump is emitted only for a valid selection whose requested target is its current slot. */
    static boolean isBoundaryBump(int currentIndex, int targetIndex) {
        return currentIndex >= 0 && targetIndex == currentIndex;
    }

    /** Classic chrome follows normal Grid/Dock focus, but stays steady during a move hand-off. */
    static boolean shouldHideClassicChrome(boolean classicHostActive, boolean gridFocused,
                                            boolean moveActive, boolean wasHidden) {
        if (!classicHostActive) return false;
        return moveActive ? wasHidden : gridFocused;
    }

    /** Focus may transfer only after the Classic ScrollView reaches its measured target. */
    static boolean isScrollSettled(int currentY, int targetY) {
        return Math.abs(currentY - targetY) <= 2;
    }

    /** Internal launcher overlays must not cancel an in-progress Classic preview on pause. */
    static boolean shouldCancelOnPause(boolean moveTransactionActive, boolean internalOverlayShowing) {
        return moveTransactionActive && !internalOverlayShowing;
    }
}
