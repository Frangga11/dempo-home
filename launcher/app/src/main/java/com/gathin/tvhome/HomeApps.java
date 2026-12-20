package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Apps someone chose not to see on Home. They stay installed and open from Android's own app list; this is
 * separate from Child Mode's hidden apps, which apply only while Child Mode is on.
 */
final class HomeApps {
    private static final String PREFS = "home_apps", HIDDEN = "hidden";

    private HomeApps() { }

    static Set<String> hidden(Context ctx) {
        if (ctx == null) return Collections.emptySet();
        Set<String> saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(HIDDEN, null);
        return saved == null ? Collections.emptySet() : new HashSet<>(saved);
    }

    static boolean setHidden(Context ctx, Set<String> packages) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.edit().putStringSet(HIDDEN, new HashSet<>(packages)).commit();
    }
}
