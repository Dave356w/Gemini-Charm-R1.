package com.charm.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Accessibility windows on the R1 can use a software canvas. Keep this path shader-safe. */
final class LiveTransition extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path star = new Path();
    private final ValueAnimator animation = ValueAnimator.ofFloat(0f, 1f);
    private final float radius;
    private float phase;

    LiveTransition(Context context) {
        super(context);
        radius = Ui.sc(context, 94);
        star.moveTo(0, -radius);
        for (int i = 0; i < 4; i++) {
            float r = radius;
            float s = .34f * r;
            if (i == 0) star.cubicTo(s, -s, s, -s, r, 0);
            if (i == 1) star.cubicTo(s, s, s, s, 0, r);
            if (i == 2) star.cubicTo(-s, s, -s, s, -r, 0);
            if (i == 3) star.cubicTo(-s, -s, -s, -s, 0, -r);
        }
        star.close();
        paint.setShader(new SweepGradient(0, 0, new int[]{
                0xff4285ff, 0xff19c59d, 0xffffd731, 0xffff4550, 0xff4285ff}, null));
        animation.setDuration(1050);
        animation.setRepeatCount(ValueAnimator.INFINITE);
        animation.addUpdateListener(a -> { phase = (float)a.getAnimatedValue(); invalidate(); });
    }

    void begin() { animation.start(); }
    void stop() { animation.cancel(); }
    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        c.save();
        c.translate(getWidth() * .5f, getHeight() * .52f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setAlpha((int)(130 * (1 - phase)));
        c.drawCircle(0, 0, radius * (.92f + .52f * phase), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        float scale = 1f - .16f * (float)Math.sin(phase * Math.PI);
        c.scale(scale, scale);
        c.drawPath(star, paint);
        c.restore();
    }
}
