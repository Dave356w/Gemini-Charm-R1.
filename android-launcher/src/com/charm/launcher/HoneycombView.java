package com.charm.launcher;

import android.animation.ValueAnimator;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.ArrayList;
import java.util.List;

/**
 * Gemini Charm v8.0 — Wear OS 6 Material 3 Expressive Transforming Wheel Deck
 * (Replaces the Apple-Watch-style honeycomb cloud):
 * Full-width tactile stadium pills that scale, brighten, and bloom with full-color icons as they
 * glide into the focal center under the physical scroll wheel, while outer rows taper smoothly
 * toward the top and bottom edges. Direct single-tap opens any app immediately.
 */
final class HoneycombView extends View {
    interface Listener {
        void onOpen(ComponentName component);
    }

    static final class App {
        final String label, pkg;
        final ComponentName component;
        final Bitmap mono, color;
        App(String label, ComponentName component, Bitmap mono, Bitmap color) {
            this.label = label; this.component = component; this.pkg = component.getPackageName();
            this.mono = mono; this.color = color;
        }
    }

    static final int ICON_PX = 96;
    static final int GLYPH_TINT = 0xFFE3E3E3;

    private final List<App> apps = new ArrayList<>();
    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint colorPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint topFade = new Paint();
    private final Paint bottomFade = new Paint();
    private final RectF cardRect = new RectF();
    private final RectF iconRect = new RectF();
    private final Path scrollPath = new Path();
    private final Path scrollSeg = new Path();
    private final int touchSlop;
    private final float rowStepPx;
    private final float rowHeightPx;

    private Listener listener;
    private int focus = 0;
    private float scrollPos = 0f;
    private int lastFadeH = -1;
    private ValueAnimator anim;
    private float downY, lastY;
    private boolean dragging;

    HoneycombView(Context c) {
        super(c);
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        rowHeightPx = Ui.sc(c, 80f);
        rowStepPx = Ui.sc(c, 92f);

        labelPaint.setTypeface(Ui.MEDIUM);
        labelPaint.setTextSize(Ui.sc(c, 22f));
        labelPaint.setColor(Ui.TEXT);

        dotPaint.setColor(Ui.PRIMARY);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(5f);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(Ui.withAlpha(Ui.TEXT, 0.14f));
        thumbPaint.set(trackPaint);
        thumbPaint.setColor(Ui.PRIMARY);
        Ui.noFocus(this);
    }

    void setListener(Listener l) { listener = l; }

    void setApps(List<App> list) {
        ComponentName focused = focusedComponent();
        apps.clear();
        apps.addAll(list);
        int keep = 0;
        for (int i = 0; i < apps.size(); i++) if (apps.get(i).component.equals(focused)) keep = i;
        jumpTo(keep);
    }

    ComponentName focusedComponent() { return apps.isEmpty() ? null : apps.get(focus).component; }

    boolean atStart() { return focus <= 0; }

    void reset() { jumpTo(0); }

    boolean step(int dir) {
        if (apps.size() < 2) return false;
        int next = Math.max(0, Math.min(focus + dir, apps.size() - 1));
        if (next == focus) return false;
        focusOn(next, true);
        return true;
    }

    void openFocused() {
        if (!apps.isEmpty() && listener != null) listener.onOpen(apps.get(focus).component);
    }

    private void jumpTo(int i) {
        if (anim != null) anim.cancel();
        focus = Math.max(0, Math.min(i, Math.max(0, apps.size() - 1)));
        scrollPos = focus;
        invalidate();
    }

    private void focusOn(int i, boolean animate) {
        if (i < 0 || i >= apps.size()) return;
        focus = i;
        if (anim != null) anim.cancel();
        if (!animate) { scrollPos = i; invalidate(); return; }
        final float start = scrollPos;
        anim = ValueAnimator.ofFloat(0f, 1f).setDuration(185);
        anim.setInterpolator(Ui.EMPHASIZED);
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            scrollPos = start + (i - start) * t;
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (lastFadeH != h) {
            lastFadeH = h;
            topFade.setShader(new LinearGradient(0f, 0f, 0f, Ui.sc(getContext(), 96f),
                    new int[]{Ui.BG, Ui.BG, Ui.withAlpha(Ui.BG, 0f)},
                    new float[]{0f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            bottomFade.setShader(new LinearGradient(0f, h - Ui.sc(getContext(), 72f), 0f, h,
                    Ui.withAlpha(Ui.BG, 0f), Ui.BG, Shader.TileMode.CLAMP));
        }

        // Smooth top-anchored opening (no blank upper half on rectangular 480x640!), gliding into center-scroll.
        float topAnchor = Ui.sc(getContext(), 138f);
        float midAnchor = h * 0.50f;
        float anchorBlend = Math.max(0f, Math.min(1f, scrollPos / 2.2f));
        float centerY = topAnchor + (midAnchor - topAnchor) * anchorBlend;
        float baseLeft = Ui.sc(getContext(), 22f);
        float baseRight = w - Ui.sc(getContext(), 28f);
        float baseW = baseRight - baseLeft;
        float centerX = (baseLeft + baseRight) / 2f;

        if (apps.isEmpty()) {
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setColor(Ui.GREY);
            c.drawText("Loading apps", centerX, centerY, labelPaint);
            return;
        }
        labelPaint.setTextAlign(Paint.Align.LEFT);

        for (int i = 0; i < apps.size(); i++) {
            float delta = i - scrollPos;
            float absD = Math.abs(delta);
            if (absD > 5.8f) continue;

            // Wear OS 6 TransformingLazyColumn scaling & smooth readability across all visible rows
            float focusAmt = Math.max(0f, 1f - absD);
            float scale = Math.max(0.84f, 1f - absD * 0.042f);
            float alpha = Math.max(0.34f, 1f - Math.max(0f, absD - 0.5f) * 0.14f);

            float y = centerY + delta * rowStepPx * (1f - Math.min(0.06f, absD * 0.015f));
            float pillW = baseW * scale;
            float pillH = rowHeightPx * (0.90f + 0.10f * focusAmt);
            float rad = pillH / 2f;

            cardRect.set(centerX - pillW / 2f, y - pillH / 2f, centerX + pillW / 2f, y + pillH / 2f);

            App app = apps.get(i);
            boolean isGemini = MainActivity.GEMINI.equals(app.pkg);
            int bgColor = focusAmt > 0.5f
                    ? (isGemini ? Ui.PRIMARY_CONTAINER : Ui.TILE_HIGH)
                    : Ui.TILE;
            cardPaint.setColor(bgColor);
            cardPaint.setAlpha(Math.round(alpha * 255));
            c.drawRoundRect(cardRect, rad, rad, cardPaint);

            // Crisp circular icon cleanly inset inside the left stadium curve
            float iconSize = pillH * 0.68f;
            float iconLeft = cardRect.left + (pillH - iconSize) / 2f;
            float iconTop = y - iconSize / 2f;
            iconRect.set(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize);

            float colorT = Math.max(0f, Math.min(1f, 1f - absD * 0.9f));
            if (colorT < 1f || app.mono == app.color) {
                iconPaint.setAlpha(Math.round(alpha * 255));
                c.drawBitmap(app.mono, null, iconRect, iconPaint);
            }
            if (colorT > 0f && app.mono != app.color) {
                colorPaint.setAlpha(Math.round(alpha * colorT * 255));
                c.drawBitmap(app.color, null, iconRect, colorPaint);
            }

            // Full readable app title
            float textX = iconRect.right + Ui.sc(getContext(), 16f) * scale;
            float maxTextW = Math.max(20f, cardRect.right - textX - Ui.sc(getContext(), 34f));
            labelPaint.setTextSize(Ui.sc(getContext(), 21f) * (0.92f + 0.08f * focusAmt));
            labelPaint.setColor(focusAmt > 0.5f && isGemini ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT);
            labelPaint.setAlpha(Math.round(alpha * 255));
            CharSequence shown = TextUtils.ellipsize(app.label, labelPaint, maxTextW, TextUtils.TruncateAt.END);
            float textY = y - (labelPaint.descent() + labelPaint.ascent()) / 2f;
            c.drawText(shown, 0, shown.length(), textX, textY, labelPaint);

            // Subtle tonal dot on the right of the centered focused pill
            if (focusAmt > 0.55f) {
                dotPaint.setColor(isGemini ? Ui.PRIMARY : Ui.PRIMARY);
                dotPaint.setAlpha(Math.round((focusAmt - 0.55f) / 0.45f * 255));
                c.drawCircle(cardRect.right - Ui.sc(getContext(), 24f), y, Ui.sc(getContext(), 4.5f), dotPaint);
            }
        }

        // Top & bottom atmospheric edge fades so rows glide smoothly behind the header
        c.drawRect(0f, 0f, w, Ui.sc(getContext(), 96f), topFade);
        c.drawRect(0f, h - Ui.sc(getContext(), 72f), w, h, bottomFade);

        drawScrollArc(c);
    }

    private void drawScrollArc(Canvas c) {
        if (apps.size() < 2) return;
        float x = getWidth() - 12f;
        float top = getHeight() * 0.34f;
        float h = getHeight() * 0.32f;
        scrollPath.reset();
        scrollPath.moveTo(x, top);
        scrollPath.quadTo(x + 7f, top + h / 2f, x, top + h);
        c.drawPath(scrollPath, trackPaint);
        PathMeasure pm = new PathMeasure(scrollPath, false);
        float len = pm.getLength(), thumb = len * 0.28f;
        float t = Math.max(0f, Math.min(1f, scrollPos / (float) (apps.size() - 1)));
        float start = (len - thumb) * t;
        scrollSeg.reset();
        pm.getSegment(start, start + thumb, scrollSeg, true);
        c.drawPath(scrollSeg, thumbPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (apps.isEmpty()) { dragging = false; return true; }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (anim != null) anim.cancel();
                downY = lastY = e.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(e.getY() - downY) > touchSlop) dragging = true;
                if (dragging) {
                    scrollPos -= (e.getY() - lastY) / rowStepPx;
                    scrollPos = Math.max(-0.35f, Math.min(apps.size() - 0.65f, scrollPos));
                    lastY = e.getY();
                    int nearest = Math.max(0, Math.min(Math.round(scrollPos), apps.size() - 1));
                    if (nearest != focus) {
                        focus = nearest;
                        Haptics.play(getContext(), "detent");
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    focusOn(Math.max(0, Math.min(Math.round(scrollPos), apps.size() - 1)), true);
                    return true;
                }
                // Direct single-tap opens any tapped visible row immediately!
                float topAnchor = Ui.sc(getContext(), 138f);
                float midAnchor = getHeight() * 0.50f;
                float anchorBlend = Math.max(0f, Math.min(1f, scrollPos / 2.2f));
                float centerY = topAnchor + (midAnchor - topAnchor) * anchorBlend;
                int hit = Math.round(scrollPos + (e.getY() - centerY) / rowStepPx);
                if (hit >= 0 && hit < apps.size() && e.getY() > Ui.sc(getContext(), 84f)) {
                    focus = hit;
                    Haptics.play(getContext(), "tick");
                    openFocused();
                } else {
                    focusOn(focus, true);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                focusOn(Math.max(0, Math.min(Math.round(scrollPos), apps.size() - 1)), true);
                return true;
        }
        return super.onTouchEvent(e);
    }

    /** Crisp circular app icon with inset mask to eliminate pale outer anti-aliasing fringes. */
    static Bitmap circleIcon(Drawable d, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float r = px / 2f;
        Path clip = new Path();
        clip.addCircle(r, r, r - 1.5f, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        c.drawColor(Ui.TILE);
        if (d instanceof android.graphics.drawable.AdaptiveIconDrawable) {
            android.graphics.drawable.AdaptiveIconDrawable a = (android.graphics.drawable.AdaptiveIconDrawable) d;
            int pad = Math.round(px * 0.25f);
            for (Drawable layer : new Drawable[]{a.getBackground(), a.getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(-pad, -pad, px + pad, px + pad);
                layer.draw(c);
            }
        } else if (hasTransparentCorners(d)) {
            int inset = Math.round(px * 0.17f);
            d.setBounds(inset, inset, px - inset, px - inset);
            d.draw(c);
        } else {
            d.setBounds(0, 0, px, px);
            d.draw(c);
        }
        c.restore();
        darkenOuterWhite(b);
        return b;
    }

    static Bitmap monoIcon(Drawable icon, Drawable glyph, int px) {
        return monoIcon(icon, glyph, px, Ui.TILE, GLYPH_TINT);
    }

    static Bitmap monoIcon(Drawable icon, Drawable glyph, int px, int tile, int tint) {
        Drawable mono = null;
        if (glyph == null && icon instanceof android.graphics.drawable.AdaptiveIconDrawable) {
            mono = ((android.graphics.drawable.AdaptiveIconDrawable) icon).getMonochrome();
        }
        if (glyph == null && mono == null) return null;
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float r = px / 2f;
        Path clip = new Path();
        clip.addCircle(r, r, r - 1.5f, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        c.drawColor(tile);
        Drawable layer = (glyph != null ? glyph : mono).mutate();
        layer.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
        if (glyph != null) {
            int g = Math.round(px * 0.54f), o = (px - g) / 2;
            layer.setBounds(o, o, o + g, o + g);
        } else {
            int pad = Math.round(px * 0.25f);
            layer.setBounds(-pad, -pad, px + pad, px + pad);
        }
        layer.draw(c);
        c.restore();
        return b;
    }

    static Bitmap grayscale(Bitmap color) {
        Bitmap b = Bitmap.createBitmap(color.getWidth(), color.getHeight(), Bitmap.Config.ARGB_8888);
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0f);
        ColorMatrix lift = new ColorMatrix(new float[]{
                1.10f, 0, 0, 0, 10,
                0, 1.10f, 0, 0, 10,
                0, 0, 1.10f, 0, 10,
                0, 0, 0, 1, 0});
        m.postConcat(lift);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(m));
        new Canvas(b).drawBitmap(color, 0, 0, p);
        return b;
    }

    private static boolean whitish(int p) {
        int R = (p >> 16) & 255, G = (p >> 8) & 255, B = p & 255;
        int max = Math.max(R, Math.max(G, B)), min = Math.min(R, Math.min(G, B));
        return (p >>> 24) > 200 && min > 195 && max - min < 42;
    }

    private static void darkenOuterWhite(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        int head = 0, tail = 0;
        float cx = (w - 1) / 2f, cy = (h - 1) / 2f, edge = w / 2f - 4f;
        for (int i = 0; i < w * h; i++) {
            float dx = i % w - cx, dy = i / w - cy;
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            if (dist >= edge && dist <= edge + 2.5f && whitish(px[i])) { seen[i] = true; queue[tail++] = i; }
        }
        int lit = 0;
        int[] next = new int[4];
        while (head < tail) {
            int i = queue[head++];
            px[i] = Ui.TILE; lit++;
            int x = i % w, y = i / w;
            next[0] = x > 0 ? i - 1 : -1;
            next[1] = x < w - 1 ? i + 1 : -1;
            next[2] = y > 0 ? i - w : -1;
            next[3] = y < h - 1 ? i + w : -1;
            for (int j : next) if (j >= 0 && !seen[j] && whitish(px[j])) { seen[j] = true; queue[tail++] = j; }
        }
        if (lit > 0) for (int i = 0; i < w * h; i++) {
            if (seen[i]) continue;
            int x = i % w, y = i / w;
            boolean nearFill = (x > 0 && seen[i - 1]) || (x < w - 1 && seen[i + 1]) || (y > 0 && seen[i - w]) || (y < h - 1 && seen[i + w]);
            int p = px[i];
            int min = Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255));
            if (nearFill && min > 140) px[i] = blend(p, Ui.TILE, 0.72f);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
    }

    private static int blend(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static boolean hasTransparentCorners(Drawable d) {
        Bitmap t = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 24, 24);
        d.draw(new Canvas(t));
        boolean clear = (t.getPixel(0, 0) >>> 24) < 64 && (t.getPixel(23, 23) >>> 24) < 64;
        t.recycle();
        return clear;
    }
}
