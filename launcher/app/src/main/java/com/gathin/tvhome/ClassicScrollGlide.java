package com.gathin.tvhome;

/**
 * Pure position math for one Classic scroll glide. Each step covers a share of the distance that is
 * left, so a layout pass that nudges the content mid-flight bends the motion instead of fighting it.
 */
final class ClassicScrollGlide {
    private final int target;
    private float position;
    private float progress;

    ClassicScrollGlide(int start, int target) {
        this.position = start;
        this.target = target;
    }

    int target() {
        return target;
    }

    float progress() {
        return progress;
    }

    /** The scroll offset for an eased fraction, given where the content really is now. */
    int step(float fraction, int actual) {
        float next = Math.max(progress, Math.min(1f, fraction));
        if (Math.round(position) != actual) position = actual;
        float share = progress >= 1f ? 1f : (next - progress) / (1f - progress);
        position += (target - position) * share;
        progress = next;
        return Math.round(position);
    }
}
