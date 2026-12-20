package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import java.util.WeakHashMap;

/**
 * Clear frosted glass for the standby widgets: the picture behind the widget, softly blurred, a thin
 * tint that follows how bright that picture is, a sheen at the top and a fine white rim. It takes its
 * colour from whatever photo is showing, so it suits every picture. The blur is a small copy of the
 * picture made once per picture and stretched smoothly; nothing is recomputed while it is shown.
 */
final class StandbyGlass extends Drawable {
    /** The picture is copied at 1/24 of its size: stretched back with filtering, that is the blur. */
    private static final int SHRINK = 24;
    private static final WeakHashMap<Drawable, Bitmap> BLURRED = new WeakHashMap<>();
    private static final WeakHashMap<Bitmap, Float> BRIGHTNESS = new WeakHashMap<>();

    private final View owner;
    private final float radius;
    private final float density;
    private final boolean inner;
    private boolean night;
    private final Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Matrix matrix = new Matrix();
    private final int[] ownerAt = new int[2];
    private final int[] pictureAt = new int[2];

    /** {@code inner}: a lighter pane inside a widget's glass (a capsule, a highlighted prayer). */
    StandbyGlass(View owner, float radiusPx, float density, boolean inner) {
        this.owner = owner;
        this.radius = radiusPx;
        this.density = density;
        this.inner = inner;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, (inner ? 1f : 1.2f) * density));
        if (!inner) followPicture();
    }

    /**
     * The glass shows what is behind it, so it is drawn again when the widget moves (the position editor,
     * the drift) or the photo changes. Checked before each frame; nothing is drawn when nothing changed.
     */
    private void followPicture() {
        int[] seenAt = {Integer.MIN_VALUE, Integer.MIN_VALUE};
        Object[] seenPicture = {null};
        int[] here = new int[2];
        android.view.ViewTreeObserver.OnPreDrawListener watch = () -> {
            owner.getLocationInWindow(here);
            ImageView picture = picture();
            Object shown = picture == null ? null : picture.getDrawable();
            if (here[0] != seenAt[0] || here[1] != seenAt[1] || shown != seenPicture[0]) {
                seenAt[0] = here[0];
                seenAt[1] = here[1];
                seenPicture[0] = shown;
                owner.invalidate();
            }
            return true;
        };
        owner.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnPreDrawListener(watch);
            }

            @Override public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnPreDrawListener(watch);
            }
        });
        if (owner.isAttachedToWindow()) owner.getViewTreeObserver().addOnPreDrawListener(watch);
    }

    void setNight(boolean night) {
        if (this.night == night) return;
        this.night = night;
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        box.set(getBounds());
        if (box.isEmpty()) return;
        float half = rim.getStrokeWidth() / 2f;
        float r = Math.min(radius, box.height() / 2f);
        float brightness = 0.5f;
        if (!inner) {
            Bitmap blurred = blurredPicture();
            if (blurred != null) {
                brightness = BRIGHTNESS.containsKey(blurred) ? BRIGHTNESS.get(blurred) : 0.5f;
                ImageView picture = picture();
                picture.getLocationInWindow(pictureAt);
                owner.getLocationInWindow(ownerAt);
                matrix.setScale(picture.getWidth() / (float) blurred.getWidth(),
                        picture.getHeight() / (float) blurred.getHeight());
                matrix.postTranslate(pictureAt[0] - ownerAt[0], pictureAt[1] - ownerAt[1]);
                BitmapShader shader = new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shader.setLocalMatrix(matrix);
                frost.setShader(shader);
                canvas.drawRoundRect(box, r, r, frost);
            }
            // A light picture gets a little more smoke, a dark one almost none: the words stay clear on both.
            float smoke = Math.max(0.10f, Math.min(0.40f, 0.10f + 0.45f * (brightness - 0.35f)));
            if (night) smoke = Math.min(0.72f, smoke + 0.32f);
            fill.setShader(null);
            fill.setColor(Color.argb(Math.round(smoke * 255), 8, 14, 22));
            canvas.drawRoundRect(box, r, r, fill);
            // A soft sheen across the top, as light on glass.
            fill.setShader(new LinearGradient(0, box.top, 0, box.top + box.height() * 0.55f,
                    night ? 0x0DFFFFFF : 0x24FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(box, r, r, fill);
        } else {
            fill.setShader(null);
            fill.setColor(night ? 0x14FFFFFF : 0x24FFFFFF);
            canvas.drawRoundRect(box, r, r, fill);
        }
        box.inset(half, half);
        int top = inner ? (night ? 0x59FFFFFF : 0xB3FFFFFF) : (night ? 0x40FFFFFF : 0x99FFFFFF);
        int bottom = inner ? (night ? 0x26FFFFFF : 0x4DFFFFFF) : (night ? 0x14FFFFFF : 0x2EFFFFFF);
        rim.setShader(new LinearGradient(0, box.top, 0, box.bottom, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(box, Math.max(0f, r - half), Math.max(0f, r - half), rim);
    }

    /** The photo when one is showing, otherwise the standby background. */
    private ImageView picture() {
        View root = owner.getRootView();
        View stand = root == null ? null : root.findViewById(R.id.nightstandRoot);
        if (stand == null) return null;
        ImageView photo = stand.findViewById(R.id.nightstandPhoto);
        if (photo != null && photo.getVisibility() == View.VISIBLE && photo.getDrawable() != null) return photo;
        ImageView background = stand.findViewById(R.id.nightstandWallpaper);
        return background != null && background.getDrawable() != null ? background : null;
    }

    private Bitmap blurredPicture() {
        ImageView picture = picture();
        if (picture == null || picture.getWidth() <= 0 || picture.getHeight() <= 0) return null;
        Drawable shown = picture.getDrawable();
        Bitmap blurred = BLURRED.get(shown);
        int w = Math.max(1, picture.getWidth() / SHRINK), h = Math.max(1, picture.getHeight() / SHRINK);
        if (blurred != null && blurred.getWidth() == Math.max(1, w * 6) && blurred.getHeight() == Math.max(1, h * 6)) {
            return blurred;
        }
        // Drawn at a sixth of its size, then halved twice: each halving averages, so the result is smooth.
        int w6 = Math.max(1, w * 4), h6 = Math.max(1, h * 4);
        Bitmap start = Bitmap.createBitmap(w6, h6, Bitmap.Config.ARGB_8888);
        Canvas small = new Canvas(start);
        small.scale(w6 / (float) picture.getWidth(), h6 / (float) picture.getHeight());
        picture.draw(small);
        Bitmap half = Bitmap.createScaledBitmap(start, Math.max(1, w * 2), Math.max(1, h * 2), true);
        Bitmap tiny = Bitmap.createScaledBitmap(half, w, h, true);
        // Stretched back to a quarter of the screen here, smoothly, so drawing it never shows its pixels.
        blurred = Bitmap.createScaledBitmap(tiny, Math.max(1, w * 6), Math.max(1, h * 6), true);
        if (half != start) start.recycle();
        if (tiny != half) half.recycle();
        if (blurred != tiny) tiny.recycle();
        BLURRED.put(shown, blurred);
        BRIGHTNESS.put(blurred, brightness(blurred));
        return blurred;
    }

    private static float brightness(Bitmap small) {
        int[] pixels = new int[small.getWidth() * small.getHeight()];
        small.getPixels(pixels, 0, small.getWidth(), 0, 0, small.getWidth(), small.getHeight());
        double sum = 0;
        for (int p : pixels) {
            sum += (0.2126 * Color.red(p) + 0.7152 * Color.green(p) + 0.0722 * Color.blue(p)) / 255.0;
        }
        return pixels.length == 0 ? 0.5f : (float) (sum / pixels.length);
    }

    @Override public void getOutline(Outline outline) {
        if (getBounds().isEmpty()) return;
        outline.setRoundRect(getBounds(), Math.min(radius, getBounds().height() / 2f));
        outline.setAlpha(inner ? 0f : 0.35f);
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(ColorFilter colorFilter) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
