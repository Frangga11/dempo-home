package com.gathin.tvhome;

/** Pure progress and interpolation math for the Classic vertical focus-glider handoff. */
final class ClassicGliderBlend {
    private float lastGlide;
    private float progress;

    /** Start a blend; {@code glideProgress} is non-zero when it joins a glide already under way. */
    void reset(float glideProgress) {
        lastGlide = clamp(glideProgress);
        progress = 0f;
    }

    /**
     * Blend progress for the scroll host's glide progress. When the host restarts its glide for the
     * same destination (a late layout pass moved it), the blend carries on from where it was.
     */
    float advance(float glideProgress) {
        float glide = clamp(glideProgress);
        if (glide < lastGlide) lastGlide = 0f;
        float share = glide >= 1f ? 1f : (glide - lastGlide) / (1f - lastGlide);
        progress += (1f - progress) * share;
        lastGlide = glide;
        return progress;
    }

    static float interpolate(float from, float to, float progress) {
        return from + (to - from) * clamp(progress);
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
