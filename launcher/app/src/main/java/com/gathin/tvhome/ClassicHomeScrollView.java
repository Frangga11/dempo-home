package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;

/**
 * Home Universal Classic scroll host.
 *
 * Focus does not trigger Android's automatic rectangle scroll; MainActivity applies the
 * Classic row-centering policy after resolving the focused app.
 *
 * Use {@link #glideTo}, never smoothScrollTo: the framework method jumps without animating when it
 * is called twice within 250 ms, which is every fast or held DPAD press.
 */
final class ClassicHomeScrollView extends ScrollView {
    private static final long GLIDE_MS = 220L;
    /** Started one frame in, so the first frame after a key press already shows movement. */
    private static final long FIRST_FRAME_MS = 16L;
    private static final long REDUCED_GLIDE_MS = 120L;

    /** Follows a glide frame by frame, after the content has moved. */
    interface GlideListener {
        void onGlideFrame(float progress);

        void onGlideEnd();
    }

    private GlideListener glideListener;
    private ValueAnimator glideAnimator;
    private ClassicScrollGlide glide;

    ClassicHomeScrollView(Context context) {
        super(context);
        initialize();
    }

    ClassicHomeScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize();
    }

    private void initialize() {
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
        setFillViewport(true);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        return 0;
    }

    void setGlideListener(GlideListener listener) {
        glideListener = listener;
    }

    boolean isGliding() {
        return glideAnimator != null;
    }

    /** Progress of the glide under way, or 0 at rest. */
    float glideProgress() {
        return isGliding() ? glide.progress() : 0f;
    }

    /** Animate to an offset. A new destination continues from the current one; the same one is kept. */
    void glideTo(int targetY, boolean reducedMotion) {
        int target = Math.max(0, targetY);
        if (glideAnimator != null && glide.target() == target) return;
        stopGlide();
        if (getScrollY() == target) {
            if (glideListener != null) glideListener.onGlideEnd();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(reducedMotion ? REDUCED_GLIDE_MS : GLIDE_MS);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(a -> {
            if (a != glideAnimator) return;
            scrollTo(0, glide.step((float) a.getAnimatedValue(), getScrollY()));
            if (a == glideAnimator && glideListener != null) glideListener.onGlideFrame(glide.progress());
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (a != glideAnimator) return;
                glideAnimator = null;
                if (glideListener != null) glideListener.onGlideEnd();
            }
        });
        glide = new ClassicScrollGlide(getScrollY(), target);
        glideAnimator = animator;
        animator.setCurrentPlayTime(FIRST_FRAME_MS);
        animator.start();
    }

    /** Move at once, dropping any glide under way. */
    void jumpTo(int y) {
        boolean wasGliding = isGliding();
        stopGlide();
        scrollTo(0, y);
        if (wasGliding && glideListener != null) glideListener.onGlideEnd();
    }

    private void stopGlide() {
        ValueAnimator running = glideAnimator;
        glideAnimator = null; // First, so the cancelled animator's end is not reported.
        if (running != null) running.cancel();
    }

    @Override
    protected void onDetachedFromWindow() {
        boolean wasGliding = isGliding();
        stopGlide();
        if (wasGliding && glideListener != null) glideListener.onGlideEnd();
        super.onDetachedFromWindow();
    }
}
