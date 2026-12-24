package com.charm.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Material 3 Expressive level controls:
 * - WaveLine: Pixel-signature animated wavy/squiggly media progress bar with pill thumb & touch scrubbing
 * - PillSlider: chunky full-width Pixel Quick Settings slider with embedded icon & vertical handle
 * - Arc: right-edge curved volume fill / sliding scroll thumb
 */
final class Bars {
    private Bars() {}

    interface OnScrub {
        void onScrub(float fraction, boolean finished);
    }

    /**
     * Pixel / Android 16 Material 3 Expressive media progress bar:
     * Living animated sine-wave fill while playing, flattening smoothly into a rounded capsule bar
     * when paused, anchored by a crisp vertical Material 3 scrubber thumb (zero square-clipped edge).
     */
    static final class WaveLine extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();
        private float level = 0f;
        private boolean playing = false;
        private float phase = 0f;
        private ValueAnimator waveAnim;
        private OnScrub scrub;

        WaveLine(Context c, int trackColor, int accentColor) {
            super(c);
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            trackPaint.setStrokeWidth(Ui.sc(c, 5.5f));
            trackPaint.setColor(trackColor);

            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeCap(Paint.Cap.ROUND);
            wavePaint.setStrokeJoin(Paint.Join.ROUND);
            wavePaint.setStrokeWidth(Ui.sc(c, 5.5f));
            wavePaint.setColor(accentColor);

            thumbPaint.setStyle(Paint.Style.FILL);
            thumbPaint.setColor(accentColor);
            Ui.noFocus(this);
        }

        void setAccent(int color) {
            wavePaint.setColor(color);
            thumbPaint.setColor(color);
            invalidate();
        }

        void setPlaying(boolean isPlaying) {
            if (playing == isPlaying) return;
            playing = isPlaying;
            if (playing) startWave(); else stopWave();
            invalidate();
        }

        void setOnScrub(OnScrub l) { scrub = l; }

        void set(float fraction) {
            float f = Math.max(0f, Math.min(1f, fraction));
            if (f != level) { level = f; invalidate(); }
        }

        private void startWave() {
            stopWave();
            waveAnim = ValueAnimator.ofFloat(0f, (float) (2.0 * Math.PI));
            waveAnim.setDuration(1500L);
            waveAnim.setRepeatCount(ValueAnimator.INFINITE);
            waveAnim.setInterpolator(new LinearInterpolator());
            waveAnim.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
            waveAnim.start();
        }

        private void stopWave() {
            if (waveAnim != null) { waveAnim.cancel(); waveAnim = null; }
        }

        @Override
        protected void onDetachedFromWindow() {
            stopWave();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            float left = getPaddingLeft() + 6f;
            float right = getWidth() - getPaddingRight() - 6f;
            float span = Math.max(1f, right - left);
            float cy = getHeight() / 2f;
            float splitX = left + span * level;

            // Inactive right track (stops cleanly with a 9px gap before the vertical pill thumb)
            if (splitX + 9f < right) {
                c.drawLine(splitX + 9f, cy, right, cy, trackPaint);
            }

            // Active left segment: animated sine wave while playing, crisp straight line while paused
            if (splitX > left + 2f) {
                if (playing) {
                    float amp = 4.2f;
                    float freq = 0.145f;
                    float endX = Math.max(left, splitX - 8f);
                    wavePath.reset();
                    wavePath.moveTo(left, cy + (float) Math.sin(phase) * amp);
                    for (float x = left + 3f; x <= endX; x += 3f) {
                        float y = cy + (float) Math.sin((x - left) * freq - phase) * amp;
                        wavePath.lineTo(x, y);
                    }
                    c.drawPath(wavePath, wavePaint);
                } else {
                    float endX = Math.max(left, splitX - 8f);
                    c.drawLine(left, cy, endX, cy, wavePaint);
                }
            }

            // Crisp Material 3 vertical pill scrubber handle
            float tw = 5.5f, th = 18f;
            c.drawRoundRect(splitX - tw / 2f, cy - th / 2f, splitX + tw / 2f, cy + th / 2f, tw / 2f, tw / 2f, thumbPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (scrub == null) return super.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
                float left = getPaddingLeft() + 6f;
                float span = Math.max(1f, getWidth() - left - getPaddingRight() - 6f);
                float f = Math.max(0f, Math.min(1f, (e.getX() - left) / span));
                set(f);
                scrub.onScrub(f, a == MotionEvent.ACTION_UP);
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    /** Chunky Pixel / Material 3 Expressive full-width solid pill slider. */
    static final class PillSlider extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pctPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final Path clipPath = new Path();
        private final Drawable icon;
        private final String label;
        private final int activeFill, activeInk, idleFill, idleInk;
        private float level = 0.5f;
        private boolean selected = false;

        PillSlider(Context c, int iconRes, String label, int activeFill, int activeInk, int idleFill, int idleInk) {
            super(c);
            this.label = label;
            this.activeFill = activeFill;
            this.activeInk = activeInk;
            this.idleFill = idleFill;
            this.idleInk = idleInk;
            icon = c.getDrawable(iconRes).mutate();
            trackPaint.setColor(Ui.TILE);
            labelPaint.setTypeface(Ui.MEDIUM);
            labelPaint.setTextSize(Ui.sc(c, 20f));
            pctPaint.setTypeface(Ui.MEDIUM);
            pctPaint.setTextSize(Ui.sc(c, 20f));
            pctPaint.setTextAlign(Paint.Align.RIGHT);
            Ui.noFocus(this);
        }

        void setSelectedSlider(boolean sel) {
            if (selected != sel) { selected = sel; invalidate(); }
        }

        void set(float fraction) {
            float f = Math.max(0f, Math.min(1f, fraction));
            if (f != level) { level = f; invalidate(); }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float rad = h / 2f;
            trackRect.set(0, 0, w, h);
            c.drawRoundRect(trackRect, rad, rad, trackPaint);

            float minFill = Math.max(h, w * 0.14f);
            float fillW = level <= 0.005f ? 0f : minFill + (w - minFill) * level;
            int fColor = selected ? activeFill : idleFill;
            int inkOnFill = selected ? activeInk : idleInk;

            c.save();
            clipPath.reset();
            clipPath.addRoundRect(trackRect, rad, rad, Path.Direction.CW);
            c.clipPath(clipPath);

            if (fillW > 0f) {
                fillPaint.setColor(fColor);
                fillRect.set(0, 0, fillW, h);
                c.drawRoundRect(fillRect, rad, rad, fillPaint);
                if (fillW > h + 14f) {
                    handlePaint.setColor(Ui.withAlpha(inkOnFill, selected ? 0.44f : 0.24f));
                    float hx = fillW - 15f;
                    c.drawRoundRect(hx - 2.5f, h * 0.28f, hx + 2.5f, h * 0.72f, 2.5f, 2.5f, handlePaint);
                }
            }

            int iconSz = Math.round(h * 0.40f);
            int iconX = Math.round(h * 0.34f);
            int iconY = Math.round((h - iconSz) / 2f);
            icon.setTint(fillW >= iconX + iconSz * 0.6f ? inkOnFill : Ui.TEXT);
            icon.setBounds(iconX, iconY, iconX + iconSz, iconY + iconSz);
            icon.draw(c);

            float textY = h / 2f - (labelPaint.descent() + labelPaint.ascent()) / 2f;
            float labelX = iconX + iconSz + 14f;
            labelPaint.setColor(fillW >= labelX + labelPaint.measureText(label) * 0.55f ? inkOnFill : Ui.TEXT);
            c.drawText(label, labelX, textY, labelPaint);

            String pct = Math.round(level * 100) + "%";
            float pctX = w - 22f;
            pctPaint.setColor(fillW >= pctX - pctPaint.measureText(pct) * 0.5f ? inkOnFill : Ui.TEXT_SUB);
            c.drawText(pct, pctX, textY, pctPaint);
            c.restore();
        }
    }

    /** Curved track hugging the right edge; supports both volume fill and sliding scroll thumb. */
    static final class Arc extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Path seg = new Path();
        private float level;
        private final boolean thumbMode;
        private OnScrub scrub;

        Arc(Context c) { this(c, false); }

        Arc(Context c, boolean thumbMode) {
            super(c);
            this.thumbMode = thumbMode;
            for (Paint p : new Paint[]{track, fill}) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(5.5f);
                p.setStrokeCap(Paint.Cap.ROUND);
            }
            track.setColor(Ui.withAlpha(Ui.TEXT, 0.16f));
            fill.setColor(Ui.PRIMARY);
        }

        void setAccent(int color) {
            fill.setColor(color);
            invalidate();
        }

        void setOnScrub(OnScrub l) {
            scrub = l;
            Ui.noFocus(this);
        }

        void set(float level) {
            float l = Math.max(0f, Math.min(1f, level));
            if (l != this.level) { this.level = l; invalidate(); }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float right = w - 6f;
            path.reset();
            path.moveTo(right - 8f, 5f);
            path.quadTo(right, h / 2f, right - 8f, h - 5f);
            c.drawPath(path, track);
            PathMeasure pm = new PathMeasure(path, false);
            float len = pm.getLength();
            seg.reset();
            if (thumbMode) {
                float thumb = len * 0.30f;
                float start = (len - thumb) * level;
                pm.getSegment(start, start + thumb, seg, true);
                c.drawPath(seg, fill);
            } else if (level > 0f) {
                pm.getSegment(len * (1f - level), len, seg, true);
                c.drawPath(seg, fill);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (scrub == null) return super.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
                float h = Math.max(1f, getHeight() - 10f);
                float f = Math.max(0f, Math.min(1f, 1f - (e.getY() - 5f) / h));
                set(f);
                scrub.onScrub(f, a == MotionEvent.ACTION_UP);
                return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
