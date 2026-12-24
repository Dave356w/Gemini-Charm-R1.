package com.charm.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A refined obsidian complication ring: subtle glass disc, slate track, and rounded arc from 12 o'clock. */
final class RingView extends View {
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float fraction = 0f;

    RingView(Context c, float strokePx) {
        super(c);
        surface.setStyle(Paint.Style.FILL);
        surface.setColor(Ui.TILE);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f);
        rim.setColor(0x00000000);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(strokePx);
        track.setColor(Ui.TRACK);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(strokePx);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Ui.ACCENT);
    }

    void set(float fraction, int color) {
        float f = Math.max(0f, Math.min(1f, fraction));
        if (f == this.fraction && arc.getColor() == color) return;
        this.fraction = f;
        arc.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float outerR = Math.min(cx, cy) - 1f;
        c.drawCircle(cx, cy, outerR, surface);
        c.drawCircle(cx, cy, outerR, rim);
        float inset = track.getStrokeWidth() / 2f + 2.5f;
        box.set(inset, inset, getWidth() - inset, getHeight() - inset);
        c.drawOval(box, track);
        if (fraction > 0f) c.drawArc(box, -90f, 360f * fraction, false, arc);
    }
}
