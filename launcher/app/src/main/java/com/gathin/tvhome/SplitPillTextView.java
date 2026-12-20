package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.TextView;

/**
 * A capsule of two halves, the divider on its exact centre: weather on the left, air quality on the right.
 * Each half is centred in its own side and shortened only within it, so a long forecast can never push the
 * air quality out of sight. The divider lines up with the one in the location capsule above, which has the
 * same width. Text without a {@link WeatherAirQuality.WeatherDividerSpan} is drawn as an ordinary line.
 */
public class SplitPillTextView extends TextView {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private CharSequence laidOut;
    private int laidWidth = -1;
    private StaticLayout left;
    private StaticLayout right;

    public SplitPillTextView(Context context) {
        this(context, null);
    }

    public SplitPillTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
        line.setColor(0x66FFFFFF);
        line.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
    }

    /** Where the text divides, or -1 when it is one piece. */
    static int dividerIndex(CharSequence text) {
        if (!(text instanceof Spanned)) return -1;
        WeatherAirQuality.WeatherDividerSpan[] spans = ((Spanned) text).getSpans(0, text.length(),
                WeatherAirQuality.WeatherDividerSpan.class);
        return spans.length == 0 ? -1 : ((Spanned) text).getSpanStart(spans[0]);
    }

    /** The left half's text (index 0) and the right half's (index 1), or null when it is one piece. */
    static CharSequence[] halves(CharSequence text) {
        int at = dividerIndex(text);
        if (at < 0) return null;
        return new CharSequence[]{text.subSequence(0, at), text.subSequence(at + 1, text.length())};
    }

    @Override
    protected void onDraw(Canvas canvas) {
        CharSequence text = getText();
        CharSequence[] parts = halves(text);
        if (parts == null) {
            super.onDraw(canvas);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int inner = getWidth() - getPaddingLeft() - getPaddingRight();
        if (inner <= 0) return;
        float centre = getPaddingLeft() + inner / 2f;
        int gap = Math.round(12f * density);
        int halfWidth = Math.max(1, Math.round(inner / 2f) - gap);
        if (text != laidOut || halfWidth != laidWidth) {
            TextPaint paint = getPaint();
            paint.setColor(getCurrentTextColor());
            left = single(parts[0], paint, halfWidth);
            right = single(parts[1], paint, halfWidth);
            laidOut = text;
            laidWidth = halfWidth;
        }
        float middle = getHeight() / 2f;
        draw(canvas, left, getPaddingLeft() + (centre - gap - getPaddingLeft()) / 2f, middle);
        draw(canvas, right, centre + gap + (getWidth() - getPaddingRight() - centre - gap) / 2f, middle);
        float half = Math.min(10f * density, getHeight() / 2f - 4f * density);
        canvas.drawLine(centre, middle - half, centre, middle + half, line);
    }

    private static StaticLayout single(CharSequence text, TextPaint paint, int width) {
        CharSequence fitted = TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END);
        int needed = (int) Math.ceil(Layout.getDesiredWidth(fitted, paint));
        int layoutWidth = Math.max(1, Math.min(width, needed));
        return StaticLayout.Builder.obtain(fitted, 0, fitted.length(), paint, layoutWidth)
                .setMaxLines(1)
                .setIncludePad(false)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();
    }

    private static void draw(Canvas canvas, StaticLayout layout, float centreX, float centreY) {
        canvas.save();
        canvas.translate(centreX - layout.getWidth() / 2f, centreY - layout.getHeight() / 2f);
        layout.draw(canvas);
        canvas.restore();
    }
}
