package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;

/** Who on this TV answers one way of asking for voice search. */
final class VoiceSearch {
    private VoiceSearch() { }

    /**
     * The app that would open, or null when nobody listens. A TV with two assistants answers with its "choose an app"
     * sheet; then the first assistant that is really there is taken, pinned in {@code way}, instead of none.
     */
    static String target(Context context, Intent way) {
        PackageManager pm = context.getPackageManager();
        List<ResolveInfo> candidates = new ArrayList<>();
        ResolveInfo chosen = pm.resolveActivity(way, 0);
        if (chosen == null || chosen.activityInfo == null) return null;
        candidates.add(chosen);
        candidates.addAll(pm.queryIntentActivities(way, PackageManager.MATCH_DEFAULT_ONLY));
        for (ResolveInfo candidate : candidates) {
            if (candidate.activityInfo == null) continue;
            String pkg = candidate.activityInfo.packageName;
            // Home itself, or the "choose an app" sheet, is not a voice search.
            if (context.getPackageName().equals(pkg) || "android".equals(pkg)) continue;
            if (candidate != chosen) {
                if (!candidate.activityInfo.exported) continue;
                way.setClassName(pkg, candidate.activityInfo.name);
            }
            return pkg;
        }
        return null;
    }
}
