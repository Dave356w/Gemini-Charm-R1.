package com.charm.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Battery outline with level fill, terminal nub, and crisp charging bolt. */
final class BatteryGlyph extends View {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bolt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path boltPath = new Path();
    private float level = 0f;
    private boolean charging;

    BatteryGlyph(Context c) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.6f);
        bolt.setStyle(Paint.Style.FILL);
        bolt.setColor(Ui.BG);
    }

    void set(float level, int color, boolean charging) {
        this.level = level;
        this.charging = charging;
        stroke.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        r.set(1, 1, w - 4, h - 1);
        c.drawRoundRect(r, 3.5f, 3.5f, stroke);
        float inner = (w - 4 - 5) * Math.max(0.06f, level);
        r.set(3.5f, 3.5f, 3.5f + inner, h - 3.5f);
        c.drawRoundRect(r, 1.5f, 1.5f, fill);
        r.set(w - 2.5f, h * 0.32f, w - 0.7f, h * 0.68f);
        c.drawRoundRect(r, 0.9f, 0.9f, fill);
        if (charging) {
            float cx = (w - 4) / 2f, cy = h / 2f;
            boltPath.reset();
            boltPath.moveTo(cx + 1.4f, cy - 4.5f);
            boltPath.lineTo(cx - 2.4f, cy + 0.4f);
            boltPath.lineTo(cx + 0.2f, cy + 0.4f);
            boltPath.lineTo(cx - 1.4f, cy + 4.5f);
            boltPath.lineTo(cx + 2.4f, cy - 0.4f);
            boltPath.lineTo(cx - 0.2f, cy - 0.4f);
            boltPath.close();
            c.drawPath(boltPath, bolt);
        }
    }
}
