package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/**
 * A plain TV remote for the guided setup, drawn here: the keys Dempo Home uses stand out, the rest stay quiet, and the
 * key last pressed is lit. With one {@link Key} it draws only that key, as the sign in front of its explanation.
 */
final class SetupRemoteView extends View {
    enum Key { ARROWS, OK, HOLD, BACK, HOME }

    private static final int LIT = 0xFF7FD0E6, INK = 0xFF14202A, FACE = 0xFFFFFFFF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Key only;
    private final float density;
    private Key lit;

    SetupRemoteView(Context context) {
        this(context, null);
    }

    SetupRemoteView(Context context, Key only) {
        super(context);
        this.only = only;
        density = getResources().getDisplayMetrics().density;
        paint.setTypeface(Typeface.create(getResources().getFont(R.font.inter), Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void light(Key key) {
        if (lit == key) return;
        lit = key;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (only != null) {
            sign(canvas, w / 2f, h / 2f, Math.min(w, h) / 2f);
            return;
        }
        // The body, a little lighter at the top as if lit from there.
        float inset = dp(4), cx = w / 2f;
        box.set(inset, inset, w - inset, h - inset);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h, 0xFF46525E, 0xFF1B232B, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(box, dp(34), dp(34), paint);
        paint.setShader(null);
        ring(canvas, box, dp(34), 0x66DCE5ED);

        quiet(canvas, cx, dp(26), dp(8));
        float ring = dp(43), y = dp(92);
        boolean arrows = lit == Key.ARROWS, ok = lit == Key.OK || lit == Key.HOLD;
        glow(canvas, cx, y, ring, arrows || ok);
        disc(canvas, cx, y, ring, arrows ? LIT : 0xFF11181F, 0x99DCE5ED);
        arrows(canvas, cx, y, dp(31), dp(6), arrows ? INK : FACE);
        disc(canvas, cx, y, dp(19), ok ? LIT : 0xFF5A6875, 0x99DCE5ED);
        word(canvas, "OK", cx, y, dp(13), ok ? INK : FACE);
        if (lit == Key.HOLD) hold(canvas, cx, y, dp(24), LIT);

        float side = dp(25), row = dp(164);
        glow(canvas, cx - side, row, dp(17), lit == Key.BACK);
        disc(canvas, cx - side, row, dp(17), lit == Key.BACK ? LIT : 0xFF11181F, 0x99DCE5ED);
        back(canvas, cx - side, row, dp(8), lit == Key.BACK ? INK : FACE);
        glow(canvas, cx + side, row, dp(17), lit == Key.HOME);
        disc(canvas, cx + side, row, dp(17), lit == Key.HOME ? LIT : 0xFF11181F, 0x99DCE5ED);
        house(canvas, cx + side, row, dp(8), lit == Key.HOME ? INK : FACE);

        // Volume and the rest: there on most remotes, not Dempo Home's.
        box.set(cx - side - dp(13), dp(200), cx - side + dp(13), dp(262));
        paint.setColor(0x1FFFFFFF);
        canvas.drawRoundRect(box, dp(13), dp(13), paint);
        box.offset(side * 2, 0);
        canvas.drawRoundRect(box, dp(13), dp(13), paint);
        for (int i = -1; i <= 1; i++) quiet(canvas, cx + i * dp(20), dp(290), dp(5));
    }

    /** The one key of an explanation, large enough to match with the picture. */
    private void sign(Canvas canvas, float x, float y, float r) {
        disc(canvas, x, y, r - dp(1), 0xFF11181F, 0x99DCE5ED);
        switch (only) {
            case ARROWS: arrows(canvas, x, y, r * 0.58f, dp(4), FACE); break;
            case BACK: back(canvas, x, y, r * 0.44f, FACE); break;
            case HOME: house(canvas, x, y, r * 0.44f, FACE); break;
            case HOLD: hold(canvas, x, y, r - dp(4), LIT);
            // Falls through: the same key, held.
            default: word(canvas, "OK", x, y, r * 0.66f, FACE); break;
        }
    }

    private void disc(Canvas canvas, float x, float y, float r, int fill, int edge) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawCircle(x, y, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(edge);
        canvas.drawCircle(x, y, r, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void ring(Canvas canvas, RectF at, float radius, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.5f));
        paint.setColor(color);
        canvas.drawRoundRect(at, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void glow(Canvas canvas, float x, float y, float r, boolean on) {
        if (!on) return;
        paint.setColor(0x267FD0E6);
        canvas.drawCircle(x, y, r + dp(6), paint);
        paint.setColor(0x337FD0E6);
        canvas.drawCircle(x, y, r + dp(3), paint);
    }

    private void quiet(Canvas canvas, float x, float y, float r) {
        paint.setColor(0x2BFFFFFF);
        canvas.drawCircle(x, y, r, paint);
    }

    private void arrows(Canvas canvas, float x, float y, float far, float size, int color) {
        paint.setColor(color);
        for (int i = 0; i < 4; i++) {
            canvas.save();
            canvas.rotate(90f * i, x, y);
            path.reset();
            path.moveTo(x, y - far - size * 0.7f);
            path.lineTo(x + size, y - far + size * 0.5f);
            path.lineTo(x - size, y - far + size * 0.5f);
            path.close();
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }

    /** Three quarters of a turn around OK: kept down, not tapped. */
    private void hold(Canvas canvas, float x, float y, float r, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(2.5f));
        paint.setColor(color);
        box.set(x - r, y - r, x + r, y + r);
        canvas.drawArc(box, -90, 270, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void word(Canvas canvas, String s, float x, float y, float size, int color) {
        paint.setColor(color);
        paint.setTextSize(size);
        canvas.drawText(s, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    private void back(Canvas canvas, float x, float y, float r, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(dp(2));
        path.reset();
        path.moveTo(x, y - r * 0.8f);
        path.lineTo(x - r * 0.85f, y);
        path.lineTo(x, y + r * 0.8f);
        path.moveTo(x - r * 0.8f, y);
        path.lineTo(x + r * 0.95f, y);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void house(Canvas canvas, float x, float y, float r, int color) {
        paint.setColor(color);
        path.reset();
        path.moveTo(x, y - r);
        path.lineTo(x + r * 1.1f, y);
        path.lineTo(x + r * 0.75f, y);
        path.lineTo(x + r * 0.75f, y + r * 0.9f);
        path.lineTo(x - r * 0.75f, y + r * 0.9f);
        path.lineTo(x - r * 0.75f, y);
        path.lineTo(x - r * 1.1f, y);
        path.close();
        canvas.drawPath(path, paint);
    }

    private float dp(float v) {
        return v * density;
    }
}
