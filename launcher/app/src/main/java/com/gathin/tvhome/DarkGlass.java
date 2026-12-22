package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Home's surface with the glass switched off: dark glass, not a solid slab. A deep tint the wallpaper still shows
 * through, a faint light along the top and a thin bright edge. No blur, so it costs nothing on a weak TV, and the
 * white text on it reads as clearly as on the solid surface it replaces. Popups use a denser tint of the same
 * glass ({@link #POPUP_TINT}): they hold more words, often over a bright picture.
 */
final class DarkGlass extends Drawable {
    /** About 72% of a deep blue-grey: dark enough for any wallpaper, light enough to see the picture. */
    static final int TINT = 0xB8141C24;
    /** About 84%, for popups and the corner cards. */
    static final int POPUP_TINT = 0xD6141C24;
    static final int EDGE = 0x66DCE5ED;
    private static final int TOP_LIGHT = 0x1CFFFFFF;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float radius;
    private float lightFor = -1;
    private int alpha = 255;

    private final int tint;

    DarkGlass(float density, float radiusDp) {
        this(density, radiusDp, TINT);
    }

    DarkGlass(float density, float radiusDp, int tint) {
        this.tint = tint;
        radius = radiusDp * density;
        fill.setColor(tint);
        edge.setColor(EDGE);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, 1.25f * density));
    }

    /** Draws dark glass into {@code r}; {@code fade} 0..1 as the glass surfaces do. */
    void draw(Canvas canvas, RectF r, float cornerRadius, float fade) {
        if (r.height() != lightFor) {
            lightFor = r.height();
            light.setShader(new LinearGradient(0, 0, 0, r.height() * 0.55f,
                    TOP_LIGHT, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }
        matrix.setTranslate(0, r.top);
        light.getShader().setLocalMatrix(matrix);
        int a = Math.round(alpha * Math.max(0f, Math.min(1f, fade)));
        fill.setAlpha(Math.round(Color.alpha(tint) * a / 255f));
        light.setAlpha(a);
        edge.setAlpha(Math.round(Color.alpha(EDGE) * a / 255f));
        canvas.drawRoundRect(r, cornerRadius, cornerRadius, fill);
        canvas.drawRoundRect(r, cornerRadius, cornerRadius, light);
        float inset = edge.getStrokeWidth() / 2f;
        rect.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset);
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, edge);
    }

    private final android.graphics.Matrix matrix = new android.graphics.Matrix();

    @Override
    public void draw(Canvas canvas) {
        rect.set(getBounds());
        RectF r = new RectF(rect);
        draw(canvas, r, radius, 1f);
    }

    @Override public void setAlpha(int a) {
        alpha = a;
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter colorFilter) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    private static final class Color {
        static int alpha(int c) {
            return c >>> 24;
        }
    }
}
