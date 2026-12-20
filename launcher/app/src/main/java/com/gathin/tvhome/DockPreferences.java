package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persisted Home app-navigation mode and Dock capacity.
 * VERTICAL selects the Home Universal ordered Classic Dock + Grid.
 * HORIZONTAL selects the Home Universal all-app horizontal Carousel Dock.
 * Capacity is the number of apps in one row everywhere: the carousel viewport, the Classic Dock
 * and every Classic Grid row (MainActivity.COLUMNS).
 */
final class DockPreferences {
    enum Orientation { VERTICAL, HORIZONTAL }

    static final int DEFAULT_CAPACITY = 5;
    static final String PREFS = "dock_presentation";
    private static final String KEY_ORIENTATION = "app_mode";
    private static final String KEY_CAPACITY = "capacity";
    private static final String KEY_PINNED_KEYS = "pinned_component_keys";
    private static final String KEY_UNPINNED_KEYS = "unpinned_component_keys";

    final Orientation orientation;
    final int capacity;

    private DockPreferences(Orientation orientation, int capacity) {
        this.orientation = orientation;
        this.capacity = capacity;
    }

    static DockPreferences load(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Orientation orientation = normalizeOrientation(
                preferences.getString(KEY_ORIENTATION, Orientation.VERTICAL.name()));
        int capacity = normalizeCapacity(
                preferences.getInt(KEY_CAPACITY, DEFAULT_CAPACITY));
        return new DockPreferences(orientation, capacity);
    }

    static Orientation normalizeOrientation(String raw) {
        try {
            return Orientation.valueOf(raw);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return Orientation.VERTICAL;
        }
    }

    static int normalizeCapacity(int value) {
        return value == 4 || value == 5 || value == 6 ? value : DEFAULT_CAPACITY;
    }

    static boolean save(Context context, Orientation orientation, int capacity) {
        if (context == null || orientation == null
                || (capacity != 4 && capacity != 5 && capacity != 6)) {
            return false;
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_ORIENTATION, orientation.name())
                .putInt(KEY_CAPACITY, capacity)
                .commit();
    }

    /** Null means no user override exists; an empty list is an explicit empty Dock. */
    static java.util.List<String> loadPinnedKeys(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PINNED_KEYS, null);
        if (raw == null) return null;
        java.util.ArrayList<String> result = new java.util.ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String key : raw.split("\\n")) {
            if (key != null && !key.trim().isEmpty() && seen.add(key.trim())) result.add(key.trim());
        }
        return normalizePinnedKeys(result);
    }

    static java.util.List<String> normalizePinnedKeys(java.util.List<String> keys) {
        java.util.ArrayList<String> clean = new java.util.ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        if (keys != null) {
            for (String key : keys) {
                if (key != null && !key.trim().isEmpty() && seen.add(key.trim())) clean.add(key.trim());
            }
        }
        return java.util.Collections.unmodifiableList(clean);
    }

    static java.util.List<String> loadUnpinnedKeys(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_UNPINNED_KEYS, null);
        if (raw == null) return java.util.Collections.emptyList();
        java.util.ArrayList<String> result = new java.util.ArrayList<>();
        for (String key : raw.split("\\n")) {
            if (key != null && !key.trim().isEmpty()) result.add(key.trim());
        }
        return normalizePinnedKeys(result);
    }

    static boolean savePinnedState(Context context, java.util.List<String> pinned, java.util.List<String> unpinned) {
        if (context == null || pinned == null || unpinned == null) return false;
        java.util.List<String> cleanPinned = normalizePinnedKeys(pinned);
        java.util.List<String> cleanUnpinned = normalizePinnedKeys(unpinned);
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PINNED_KEYS, android.text.TextUtils.join("\n", cleanPinned))
                .putString(KEY_UNPINNED_KEYS, android.text.TextUtils.join("\n", cleanUnpinned))
                .commit();
    }

    static boolean savePinnedKeys(Context context, java.util.List<String> keys) {
        return context != null && keys != null
                && savePinnedState(context, keys, loadUnpinnedKeys(context));
    }

    static boolean isDockPosition(int position, int capacity) {
        return position >= 0 && position < normalizeCapacity(capacity);
    }
}
