package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.ArrayList;
import java.util.List;

/**
 * The focus: one rounded shape that glides from whatever had focus to whatever has it now,
 * changing only its size and corners on the way. Between apps it is a pane of glass; on the top
 * menu, and travelling between the dock and the top menu, it is dark. It switches look at once,
 * never blending, and the Inputs list has a dark one of its own.
 *
 * <p>The root Glider remains behind app content and owns the one shared animated shape. Home header
 * capsules use {@link GliderFocusDrawable} to repaint that same shape above their glass surface but
 * below their own icon and label. The Dock keeps its companion drawing path. Glass that covers the
 * root shape gets out of the way (see {@link #coverage}) where appropriate. Moving it only redraws
 * a round rect; it never asks for a new layout.
 */
final class Glider extends View {

    /** The shared premium silver-glass DPAD focus treatment. */
    static final int DARK = 0;
    /** Between apps: a pane of glass, the same as the pills and the tray. */
    static final int GLASS = 1;

    private static final class Edge extends FloatPropertyCompat<Glider> {
        private final int which;

        Edge(String name, int which) {
            super(name);
            this.which = which;
        }

        @Override
        public float getValue(Glider g) {
            return g.edges[which];
        }

        @Override
        public void setValue(Glider g, float value) {
            g.edges[which] = value;
            g.changed();
        }
    }

    private static final int LEFT = 0, TOP = 1, RIGHT = 2, BOTTOM = 3, RADIUS = 4;

    /** Left, top, right, bottom (top and bottom in scroll-free space) and corner radius. */
    private final float[] edges = new float[5];
    private final SpringAnimation[] springs = new SpringAnimation[5];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Backdrop.Fill glass = new Backdrop.Fill();
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GlassRim rim;
    private final android.graphics.RectF shape = new android.graphics.RectF();
    private int style = DARK;
    private boolean paneHidden;
    /**
     * Paint only through clipped companion surfaces when the root layer would bleed through
     * transparent Home overlays. The geometry and animation remain owned by this one Glider.
     */
    private boolean companionOnly;
    /** A capsule gets one glass rim, not a second cyan focus stroke stacked on top. */
    private boolean singleGlassRim;
    /** The Glider owns one glass body and one rim; app cards do not add a second cursor. */
    private final List<View> companions = new ArrayList<>();
    /** Per companion, the part of it the shape matters to (in its own coordinates), or null for all of it. */
    private final List<RectF> companionAreas = new ArrayList<>();
    /** Per companion, whether its picture may still hold the shape from its last redraw. */
    private final List<Boolean> companionHolds = new ArrayList<>();
    /** Where the shape was last drawn and where it is now, in this view's coordinates. */
    private final RectF drawn = new RectF(), dirty = new RectF(), area = new RectF();
    private final int[] gliderAt = new int[2], companionAt = new int[2];
    private final float[] target = new float[5];
    private final boolean reducedMotion;
    /** How far a scrolling list has carried the shape since its target was set. */
    private float yShift;
    private float opacity;
    private boolean shown;
    private ValueAnimator fade;
    /** Run once the shape has come to rest after a glide (see {@link #onArrive}). */
    private Runnable arrival;

    Glider(Context context, boolean reducedMotion) {
        super(context);
        this.reducedMotion = reducedMotion;
        float density = context.getResources().getDisplayMetrics().density;
        veil.setColor(0x14FFFFFF);
        focusStroke.setStyle(Paint.Style.STROKE);
        focusStroke.setStrokeWidth(2f * density);
        focusStroke.setColor(TvUiTokens.FOCUS_BORDER);
        rim = new GlassRim(1.5f * density, 0xD9FFFFFF, 0x1AFFFFFF);
        Backdrop.watch(this);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        String[] names = {"left", "top", "right", "bottom", "radius"};
        for (int i = 0; i < springs.length; i++) {
            springs[i] = new SpringAnimation(this, new Edge(names[i], i));
            // The same feel as the tiles have always had: critically damped, so it glides onto its
            // target and stops there; stiffer on GPUs that cannot afford long animations.
            if (reducedMotion) {
                springs[i].setSpring(new SpringForce().setStiffness(1400f).setDampingRatio(0.95f));
                springs[i].setMinimumVisibleChange(1.5f);
            } else {
                springs[i].setSpring(new SpringForce().setStiffness(900f).setDampingRatio(1.0f));
            }
            springs[i].addEndListener((anim, canceled, value, velocity) -> {
                if (!canceled) arriveIfResting();
            });
        }
    }

    /**
     * Shows the shape at once on a rectangle, at full strength and with no fade, so it can glide on
     * from there: the Inputs menu's selection handing over to the top menu as the menu closes.
     */
    void appearAt(float l, float t, float r, float b, float radius) {
        // This is a coordinate-owner handoff (for example, app/Dock to the fixed Home header).
        // Any prior RecyclerView scroll compensation belongs to the old owner and must not
        // leak into later Dock/Grid focus targets after the Classic ScrollView takes ownership.
        yShift = 0f;
        float[] to = aim(l, t, r, b, radius);
        for (int i = 0; i < springs.length; i++) {
            springs[i].cancel();
            edges[i] = to[i];
        }
        if (fade != null) fade.cancel();
        shown = true;
        opacity = 1f;
        changed();
    }

    /** Runs {@code then} once the shape comes to rest from the glide now under way. */
    void onArrive(Runnable then) {
        arrival = then;
        // Nothing may be moving at all (already in place): settle on the next frame.
        post(this::arriveIfResting);
    }

    private void arriveIfResting() {
        if (arrival == null) return;
        for (SpringAnimation sp : springs) if (sp.isRunning()) return;
        Runnable then = arrival;
        arrival = null;
        then.run();
    }

    /** Something that paints part of the shape itself, or fades for it, and so redraws as it moves. */
    void addCompanion(View v) {
        addCompanion(v, null);
    }

    /**
     * As {@link #addCompanion(View)}, for a view where only {@code area} (in its own coordinates, kept
     * up to date by its owner) shows the shape: it redraws only when the shape is, or was, over that area.
     */
    void addCompanion(View v, RectF area) {
        companions.add(v);
        companionAreas.add(area);
        companionHolds.add(false);
    }

    void removeCompanion(View v) {
        int i = companions.indexOf(v);
        if (i < 0) return;
        companions.remove(i);
        companionAreas.remove(i);
        companionHolds.remove(i);
    }

    /** The target edges, in scroll-free space, in one reused array. */
    private float[] aim(float l, float t, float r, float b, float radius) {
        target[LEFT] = l;
        target[TOP] = t - yShift;
        target[RIGHT] = r;
        target[BOTTOM] = b - yShift;
        target[RADIUS] = radius;
        return target;
    }

    /**
     * Sends the shape to the rectangle (in this view's coordinates as they are now) with the given
     * corner radius: a glide when it is showing, an appearance in place when it is not.
     */
    void moveTo(float l, float t, float r, float b, float radius) {
        float[] to = aim(l, t, r, b, radius);
        if (!shown) {
            for (int i = 0; i < springs.length; i++) {
                springs[i].cancel();
                edges[i] = to[i];
            }
            shown = true;
            fadeTo(1f, reducedMotion ? 100 : 180);
            changed();
            return;
        }
        for (int i = 0; i < springs.length; i++) springs[i].animateToFinalPosition(to[i]);
    }

    /**
     * Sends the target in visual parent coordinates while preserving the scroll compensation
     * used by Grid-focused tiles. Dock cards do not participate in Grid scrolling.
     */
    void moveToScreen(float l, float t, float r, float b, float radius) {
        // Screen coordinates are where the shape is drawn: aim() takes the Grid's earlier scrolling
        // out once. Adding it back drew a Dock card's or a header capsule's shape as far above it as
        // the Grid had been scrolled, so after scrolling the cursor showed in the middle of the screen.
        moveTo(l, t, r, b, radius);
    }

    /**
     * Hard-syncs the focus shape to a translated Dock card during a coordinated frame animation.
     * Retargeting springs on every animation frame causes lag; the Dock itself supplies the motion.
     */
    void moveToScreenImmediately(float l, float t, float r, float b, float radius) {
        float[] to = aim(l, t, r, b, radius);
        for (int i = 0; i < springs.length; i++) {
            springs[i].cancel();
            edges[i] = to[i];
        }
        if (!shown) {
            shown = true;
            fadeTo(1f, reducedMotion ? 100 : 180);
        }
        changed();
    }

    /** Hard-sync to visual Grid coordinates; aim() applies the Grid's accumulated yShift once. */
    void moveToVisualImmediately(float l, float t, float r, float b, float radius) {
        float[] to = aim(l, t, r, b, radius);
        for (int i = 0; i < springs.length; i++) {
            springs[i].cancel();
            edges[i] = to[i];
        }
        if (!shown) {
            shown = true;
            fadeTo(1f, reducedMotion ? 100 : 180);
        }
        changed();
    }

    /** Copies left, top, right, bottom and radius as drawn now, mid-glide included; false if unseen. */
    boolean copyVisualBounds(float[] out) {
        if (!isShowing()) return false;
        out[LEFT] = edges[LEFT];
        out[TOP] = edges[TOP] + yShift;
        out[RIGHT] = edges[RIGHT];
        out[BOTTOM] = edges[BOTTOM] + yShift;
        out[RADIUS] = edges[RADIUS];
        return true;
    }

    /**
     * Allows a caller to suppress the glass fill while retaining the focus perimeter.
     * Move Mode does not use this path; its one Glider body and Rim remain visible.
     */
    void setPaneHidden(boolean hidden) {
        if (paneHidden == hidden) return;
        paneHidden = hidden;
        changed();
    }

    /**
     * Move Mode keeps the same single Glider and Rim visible across Dock/Grid hand-off.
     * It never creates a second black shadow or hides the glass body.
     */
    void setMoveModeActive(boolean active, boolean glassEnabled) {
        paneHidden = false;
        style = active || glassEnabled ? GLASS : DARK;
        changed();
    }

    /** Restricts painting to registered, clipped companions without creating another cursor. */
    void setCompanionOnly(boolean companionOnly) {
        if (this.companionOnly == companionOnly) return;
        this.companionOnly = companionOnly;
        invalidate();
        for (View companion : companions) companion.invalidate();
    }

    /** Uses the silver/cyan glass rim as the only perimeter for capsule focus. */
    void setSingleGlassRim(boolean singleGlassRim) {
        if (this.singleGlassRim == singleGlassRim) return;
        this.singleGlassRim = singleGlassRim;
        changed();
    }

    /** Sets the popup-only rim thickness without changing the Home app/dock Glider. */
    void setGlassRimStrokeWidth(float widthPx) {
        float width = Math.max(1f, widthPx);
        rim.paint.setStrokeWidth(width);
        rim.windowLightPaint.setStrokeWidth(Math.max(1f, width * 0.9f));
        changed();
    }

    /** Switches the Glider material without adding a second shadow layer. */
    void setFocusStrokeWidth(float widthPx) {
        focusStroke.setStrokeWidth(Math.max(1f, widthPx));
        changed();
    }

    void setStyle(int style) {
        if (this.style == style) return;
        this.style = style;
        paneHidden = false;
        changed();
    }

    void hide() {
        arrival = null;
        if (!shown) return;
        shown = false;
        fadeTo(0f, reducedMotion ? 100 : 160);
    }

    /** Gone at once, for when the screen is rebuilt underneath it. */
    void hideNow() {
        arrival = null;
        shown = false;
        if (fade != null) fade.cancel();
        opacity = 0f;
        changed();
    }

    /** A list scrolled by {@code dy}: the shape rides along with what it marks. */
    void scrolled(float dy) {
        yShift -= dy;
        changed();
    }

    boolean isShowing() {
        return opacity > 0f && edges[RIGHT] > edges[LEFT];
    }

    /**
     * How much of a {@code w} by {@code h} area the shape covers, 0 to 1, for an area whose origin is
     * (dx, dy) from this view's own. Fading in or out counts for less.
     */
    float coverage(float dx, float dy, float w, float h) {
        if (!isShowing() || w <= 0f || h <= 0f) return 0f;
        float ox = Math.min(edges[RIGHT] + dx, w) - Math.max(edges[LEFT] + dx, 0f);
        float oy = Math.min(edges[BOTTOM] + yShift + dy, h) - Math.max(edges[TOP] + yShift + dy, 0f);
        if (ox <= 0f || oy <= 0f) return 0f;
        return Math.min(1f, (ox * oy) / (w * h)) * opacity;
    }

    /**
     * Draws the shape on {@code canvas}, whose origin sits at (dx, dy) from this view's own.
     * {@code canvasOwner} is the view the canvas belongs to, which the glass needs to line up the
     * picture behind it.
     */
    void drawShape(Canvas canvas, float dx, float dy, View canvasOwner) {
        if (!isShowing()) return;
        float t = edges[TOP] + yShift, b = edges[BOTTOM] + yShift;
        // Never rounder than the shape allows: a pill's ends stay round as it shrinks to a circle.
        float r = Math.min(edges[RADIUS], Math.min(b - t, edges[RIGHT] - edges[LEFT]) / 2f);
        shape.set(edges[LEFT] + dx, t + dy, edges[RIGHT] + dx, b + dy);
        if (style == DARK) {
            // Focus is an overlay only: translucent silver-glass fill plus a cool silver rim.
            // It never scales or changes the focused component's measured bounds.
            paint.setColor(TvUiTokens.FOCUS_HALO);
            paint.setAlpha(Math.round(((TvUiTokens.FOCUS_HALO >>> 24) & 0xFF) * opacity));
            canvas.drawRoundRect(shape, r, r, paint);
            float half = focusStroke.getStrokeWidth() / 2f;
            shape.inset(half, half);
            focusStroke.setAlpha(Math.round(255 * opacity));
            canvas.drawRoundRect(shape, Math.max(0f, r - half), Math.max(0f, r - half), focusStroke);
            return;
        }
        // Glass: what is behind it softened, an even veil, and the shining edge.
        if (paneHidden) return;
        glass.draw(canvas, canvasOwner, shape, r, opacity);
        veil.setAlpha(Math.round(0x14 * opacity));
        canvas.drawRoundRect(shape, r, r, veil);
        float half = rim.paint.getStrokeWidth() / 2f;
        shape.inset(half, half);
        rim.fit(shape);
        rim.paint.setAlpha(Math.round(255 * opacity));
        canvas.drawRoundRect(shape, r - half, r - half, rim.paint);
        rim.drawWindowLight(canvas, shape, r - half, opacity);
        if (!singleGlassRim) {
            float focusHalf = focusStroke.getStrokeWidth() / 2f;
            shape.inset(focusHalf, focusHalf);
            focusStroke.setAlpha(Math.round(220 * opacity));
            canvas.drawRoundRect(shape, Math.max(0f, r - half - focusHalf),
                    Math.max(0f, r - half - focusHalf), focusStroke);
        }
    }

    /** Draws only the focus rim in front of Grid children; never paints glass over app artwork. */
    void drawFocusOutline(Canvas canvas, float dx, float dy) {
        if (!isShowing() || singleGlassRim) return;
        float t = edges[TOP] + yShift, b = edges[BOTTOM] + yShift;
        float r = Math.min(edges[RADIUS], Math.min(b - t, edges[RIGHT] - edges[LEFT]) / 2f);
        shape.set(edges[LEFT] + dx, t + dy, edges[RIGHT] + dx, b + dy);
        float half = focusStroke.getStrokeWidth() / 2f;
        focusStroke.setAlpha(Math.round(255 * opacity));
        canvas.drawRoundRect(shape, Math.max(0f, r - half), Math.max(0f, r - half), focusStroke);
    }

    private void fadeTo(float to, long ms) {
        if (fade != null) fade.cancel();
        fade = ValueAnimator.ofFloat(opacity, to);
        fade.setDuration(ms);
        fade.addUpdateListener(a -> {
            opacity = (float) a.getAnimatedValue();
            changed();
        });
        fade.start();
    }

    /** Whether the shape is still gliding to its target. */
    boolean moving() {
        for (SpringAnimation sp : springs) if (sp.isRunning()) return true;
        return false;
    }

    /**
     * Redraws the shape, and each companion it is over or has just left: a glide among the lower
     * rows of apps leaves the tray and the top-bar pills alone.
     */
    private void changed() {
        invalidate();
        if (companions.isEmpty()) return;
        dirty.set(drawn);
        if (isShowing()) {
            float reach = Math.max(4f, focusStroke.getStrokeWidth() + rim.paint.getStrokeWidth());
            drawn.set(edges[LEFT] - reach, edges[TOP] + yShift - reach,
                    edges[RIGHT] + reach, edges[BOTTOM] + yShift + reach);
            dirty.union(drawn);
        } else {
            drawn.setEmpty();
        }
        if (dirty.isEmpty() && !companionHolds.contains(true)) return;
        getLocationInWindow(gliderAt);
        for (int i = 0; i < companions.size(); i++) {
            View v = companions.get(i);
            RectF only = companionAreas.get(i);
            v.getLocationInWindow(companionAt);
            float dx = companionAt[0] - gliderAt[0], dy = companionAt[1] - gliderAt[1];
            if (only == null || only.isEmpty()) area.set(0, 0, v.getWidth(), v.getHeight());
            else area.set(only);
            area.offset(dx, dy);
            // A companion that scrolls carries its old picture along, so comparing positions alone
            // can miss it: whoever held the shape is always redrawn once after it has gone.
            boolean held = companionHolds.get(i);
            companionHolds.set(i, RectF.intersects(area, drawn));
            if (held || RectF.intersects(area, dirty)) v.invalidate();
        }
    }

    /**
     * Takes no room of its own: in a list that sizes itself to its rows (the Inputs list), filling
     * whatever height was offered made the list stretch down the screen. Given an exact size, as in
     * Home's full-screen root, it takes that.
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(exactOrNothing(widthSpec), exactOrNothing(heightSpec));
    }

    private static int exactOrNothing(int spec) {
        return MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(spec) : 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (companionOnly) return;
        drawShape(canvas, 0f, 0f, this);
    }
}
