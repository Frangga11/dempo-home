package com.gathin.tvhome;

/**
 * Focus-neighbour rules from Home Universal's Classic vertical Dock/Grid layout.
 * Indices are local to their respective adapter; a negative dock index means Grid.
 *
 * Source: https://github.com/destradess/tv-home-universal
 * Original focus graph: MainActivity.wireFocus().
 * Copyright (c) 2026 Mihir Gupta. Licensed under the MIT License.
 */
final class ClassicGridNavigationPolicy {
    static final class Target {
        final boolean dock;
        final int position;
        Target(boolean dock, int position) { this.dock = dock; this.position = position; }
    }

    private ClassicGridNavigationPolicy() {}

    static Target fromGrid(int position, int keyCode, int columns, int gridCount, int dockCount) {
        if (position < 0 || position >= gridCount || columns < 1) return new Target(false, position);
        int row = position / columns;
        int column = position % columns;
        int lastRow = (gridCount - 1) / columns;
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                return new Target(false, column == 0 ? position : position - 1);
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                return new Target(false, column == columns - 1 || position == gridCount - 1
                        ? position : position + 1);
            case android.view.KeyEvent.KEYCODE_DPAD_UP:
                if (row == 0) return dockCount > 0
                        ? new Target(true, Math.min(column, dockCount - 1))
                        : new Target(false, position);
                return new Target(false, position - columns);
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                if (position + columns < gridCount) return new Target(false, position + columns);
                if (row < lastRow) return new Target(false, gridCount - 1);
                return new Target(false, position);
            default:
                return new Target(false, position);
        }
    }

    /** Width of one Dock slot in Grid columns. */
    private static float slotInColumns(int capacity, int columns) {
        return columns / (float) Math.max(1, capacity);
    }

    /** The Grid column under a Dock slot. The Dock is centred, so this follows position, not index. */
    static int gridColumnForDockSlot(int slot, int dockCount, int capacity, int columns) {
        float x = columns / 2f + (slot + 0.5f - dockCount / 2f) * slotInColumns(capacity, columns);
        return Math.max(0, Math.min(columns - 1, (int) Math.ceil(x - 0.001f) - 1));
    }

    /** The Dock slot above a Grid column; the counterpart of {@link #gridColumnForDockSlot}. */
    static int dockSlotForGridColumn(int column, int dockCount, int capacity, int columns) {
        float x = (column + 0.5f - columns / 2f) / slotInColumns(capacity, columns) + dockCount / 2f;
        return Math.max(0, Math.min(dockCount - 1, (int) Math.floor(x + 0.001f)));
    }

    /** As the five-argument rule, for a Dock whose capacity differs from the Grid's column count. */
    static Target fromGrid(int position, int keyCode, int columns, int gridCount, int dockCount, int capacity) {
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && columns > 0 && dockCount > 0
                && position >= 0 && position < Math.min(columns, gridCount)) {
            return new Target(true, dockSlotForGridColumn(position, dockCount, capacity, columns));
        }
        return fromGrid(position, keyCode, columns, gridCount, dockCount);
    }

    static Target fromDock(int position, int keyCode, int dockCount, int gridCount, int topTarget,
                           int capacity, int columns) {
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN && gridCount > 0 && columns > 0
                && position >= 0 && position < dockCount) {
            return new Target(false, Math.min(gridCount - 1,
                    gridColumnForDockSlot(position, dockCount, capacity, columns)));
        }
        return fromDock(position, keyCode, dockCount, gridCount, topTarget);
    }

    /** Adapter positions are local: every Grid target changes region even when its index matches Dock. */
    static boolean transfersOutOfDock(Target target, int currentDockPosition) {
        return target != null && (!target.dock || target.position != currentDockPosition);
    }

    static Target fromDock(int position, int keyCode, int dockCount, int gridCount, int topTarget) {
        if (position < 0 || position >= dockCount) return new Target(true, position);
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                return new Target(true, position == 0 ? position : position - 1);
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                return new Target(true, position == dockCount - 1 ? position : position + 1);
            case android.view.KeyEvent.KEYCODE_DPAD_UP:
                return new Target(true, topTarget);
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                return gridCount > 0 ? new Target(false, Math.min(position, gridCount - 1))
                        : new Target(true, position);
            default:
                return new Target(true, position);
        }
    }
}
