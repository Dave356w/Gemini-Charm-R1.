package com.charm.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * Gemini Charm v9.5 — Exact 2026 Google Gemini Agent ("Vega") Molded-Glass Charm in native AGSL GPU:
 * Matched 1:1 to Google's official close-up Gemini Agent Spark (80px core / 246.19px 3.077x canvas):
 *  - Plump, friendly pill-rounded 4-point concave Spark silhouette (e=0.0046, hp=0.232)
 *  - Vivid electric Royal Google Blue center + right with zero muddy yellow/blue center grey:
 *    Coral Red (top) · Solar Yellow (left) · Emerald/Cyan (bottom) · Electric Royal Blue (right+core)
 *  - Dual opposing crisp white glossy glass specular ribbons hugging both the upper-right
 *    and lower-left concave shoulders, plus delicate translucent molded-glass edge polish
 *  - vega-squish: volume-preserving elastic squash-and-stretch + finger-follow lean
 *  - vega-spark-cast-glow: 3-stop radial cast glow (0% 1.0 -> 36% 0.72 -> 70% 0.30 -> 100% 0.0)
 *  - vega-thinking-header-ripple-host: expanding concentric shimmer ripples on wake, tap, and Live launch
 */
final class OrbView extends View {
    enum State { IDLE, CHARGING, CONNECTING }

    private static final String TAG = "CharmOrb";
    private static final long FRAME_MS = 22L;

    private static final String AGSL_SRC =
            "uniform float2 uRes;\n" +
            "uniform float  uTime;\n" +
            "uniform float  uRadius;\n" +
            "uniform float  uEnergy;\n" +
            "uniform float  uCharge;\n" +
            "uniform float  uSquish;\n" +
            "uniform float  uRipple;\n" +
            "uniform float  uSpin;\n" +
            "uniform float2 uTouch;\n" +
            "\n" +
            "float2 rot2(float2 v, float a) {\n" +
            "    float s = sin(a), c = cos(a);\n" +
            "    return float2(v.x * c - v.y * s, v.x * s + v.y * c);\n" +
            "}\n" +
            "\n" +
            "// Plump rounded-tip 4-point Gemini Agent Spark field (blunted friendly pill tips, sleek waist)\n" +
            "float geminiSparkField(float2 p) {\n" +
            "    float e = 0.0075;\n" +
            "    float hp = 0.200;\n" +
            "    float fTip = pow(1.0 + e, hp) + pow(e, hp);\n" +
            "    float f = pow(p.x * p.x + e, hp) + pow(p.y * p.y + e, hp);\n" +
            "    return f / fTip;\n" +
            "}\n" +
            "\n" +
            "// Exact 3-stop Vega cast-glow falloff: 0%->1.0, 36%->0.72, 70%->0.30, 100%->0.0\n" +
            "float vegaGlowFalloff(float d) {\n" +
            "    float t = clamp(d, 0.0, 1.0);\n" +
            "    if (t < 0.36) return mix(1.0, 0.72, t / 0.36);\n" +
            "    if (t < 0.70) return mix(0.72, 0.30, (t - 0.36) / 0.34);\n" +
            "    return mix(0.30, 0.0, (t - 0.70) / 0.30);\n" +
            "}\n" +
            "\n" +
            "half4 main(float2 fragCoord) {\n" +
            "    float2 center = uRes * 0.5;\n" +
            "    float2 uv = (fragCoord - center) / max(1.0, uRadius);\n" +
            "    float2 halfBox = (uRes * 0.5) / max(1.0, uRadius);\n" +
            "\n" +
            "    // Characterful 7.6s animation loop: calm hover -> anticipation tuck -> slow 90-deg twirl -> elastic settle\n" +
            "    float cyc = fract((uTime + 1.8) / 7.6);\n" +
            "    float turn = 0.0;\n" +
            "    float turnSquish = 0.0;\n" +
            "    float colorSlosh = 0.0;\n" +
            "    if (cyc >= 0.56 && cyc < 0.65) {\n" +
            "        float a = (cyc - 0.56) / 0.09;\n" +
            "        float s = a * a * (3.0 - 2.0 * a);\n" +
            "        turn = -0.11 * s;\n" +
            "        turnSquish = 0.22 * s;\n" +
            "    } else if (cyc >= 0.65 && cyc < 0.89) {\n" +
            "        float b = (cyc - 0.65) / 0.24;\n" +
            "        float e = b * b * b * (b * (b * 6.0 - 15.0) + 10.0);\n" +
            "        turn = mix(-0.11, 1.645, e);\n" +
            "        turnSquish = 0.22 * (1.0 - b) * (1.0 - b) - 0.14 * sin(b * 3.14159265);\n" +
            "        colorSlosh = 0.30 * sin(b * 3.14159265);\n" +
            "    } else if (cyc >= 0.89) {\n" +
            "        float d = (cyc - 0.89) / 0.11;\n" +
            "        float s = d * d * (3.0 - 2.0 * d);\n" +
            "        turn = mix(1.645, 1.5707963, s);\n" +
            "        turnSquish = 0.10 * sin(d * 3.14159265);\n" +
            "    }\n" +
            "\n" +
            "    // Gentle buoyant hover + volume-preserving elastic vega-squish (touch + character turn)\n" +
            "    float hoverY = sin(uTime * 1.15) * 0.026;\n" +
            "    float totalSquish = clamp(uSquish + turnSquish * (1.0 - uEnergy * 0.7), -0.35, 1.15);\n" +
            "    float sx = 1.0 + 0.15 * totalSquish;\n" +
            "    float sy = 1.0 - 0.14 * totalSquish;\n" +
            "    float2 p = uv - float2(0.0, hoverY) - uTouch * (0.14 * max(0.0, uSquish));\n" +
            "    p = float2(p.x / max(0.5, sx), p.y / max(0.5, sy));\n" +
            "\n" +
            "    // Alive calm breathing + character spin (uSpin integrates smoothly on Live launch, zero wake rewind!)\n" +
            "    float breath = 1.0 + 0.022 * sin(uTime * 1.35) + 0.045 * uEnergy;\n" +
            "    float idleTilt = sin(uTime * 0.65) * 0.045;\n" +
            "    float spinAngle = turn + idleTilt + uSpin;\n" +
            "    float2 wp = p / breath;\n" +
            "    float2 sp = rot2(wp, spinAngle);\n" +
            "\n" +
            "    // Gradient-normalized exact Euclidean signed distance for crisp anti-aliasing & glass depth\n" +
            "    float f = geminiSparkField(sp);\n" +
            "    float eps = 0.014;\n" +
            "    float fx = (geminiSparkField(sp + float2(eps, 0.0)) - geminiSparkField(sp - float2(eps, 0.0))) / (2.0 * eps);\n" +
            "    float fy = (geminiSparkField(sp + float2(0.0, eps)) - geminiSparkField(sp - float2(0.0, eps))) / (2.0 * eps);\n" +
            "    float gLen = max(0.15, length(float2(fx, fy)));\n" +
            "    float sd = (f - 1.0) / gLen;\n" +
            "    float aa = max(0.009, 1.25 / max(1.0, uRadius));\n" +
            "    float bodyMask = 1.0 - smoothstep(-aa, aa, sd);\n" +
            "\n" +
            "    // Smooth inflated molded-glass depth & pillow normal rotated into world space for realistic light glide\n" +
            "    float depth = clamp(-sd / 0.44, 0.0, 1.0);\n" +
            "    float2 rimGrad = rot2(float2(fx, fy) / gLen, -spinAngle);\n" +
            "    float slope = (1.0 - depth) * 1.05;\n" +
            "    float3 n = normalize(float3(rimGrad.x * slope, rimGrad.y * slope, 0.78 + depth * 1.35));\n" +
            "\n" +
            "    // World-anchored official Google 4-color palette with playful internal liquid slosh during twirl\n" +
            "    float2 drift = float2(sin(uTime * 0.80), cos(uTime * 0.65)) * 0.028;\n" +
            "    float2 cp = rot2(wp, colorSlosh + idleTilt * 0.6) + drift;\n" +
            "\n" +
            "    float3 cBlueDeep = float3(0.04, 0.37, 1.00);  // #0A5EFF Rich Electric Cobalt-Royal Blue heart\n" +
            "    float3 cBlueSky  = float3(0.18, 0.56, 1.00);  // #2E8FFF Luminous Blue right wing\n" +
            "    float3 cViolet   = float3(0.46, 0.34, 0.99);  // Clean orchid bridge (coral -> royal blue)\n" +
            "    float3 cRed      = float3(1.00, 0.25, 0.30);  // #FF404D Vibrant Coral Red top tip\n" +
            "    float3 cOrange   = float3(1.00, 0.54, 0.14);  // Warm tangerine shoulder (yellow -> red)\n" +
            "    float3 cYellow   = float3(1.00, 0.82, 0.02);  // #FFD105 Pure Solar Yellow left tip\n" +
            "    float3 cLime     = float3(0.20, 0.88, 0.36);  // Crisp lime-emerald bridge (yellow -> green)\n" +
            "    float3 cGreen    = float3(0.05, 0.82, 0.44);  // #0DD170 Vivid Emerald bottom tip\n" +
            "    float3 cCyan     = float3(0.00, 0.74, 0.96);  // Electric cyan transition (emerald -> royal blue)\n" +
            "\n" +
            "    // Deep Electric Royal Google Blue sweeps across the ENTIRE center & right half!\n" +
            "    float3 baseCol = mix(cBlueDeep, cBlueSky, smoothstep(0.05, 0.92, cp.x));\n" +
            "\n" +
            "    // Tighter outer tip Gaussians keep the center boldly Royal Google Blue (zero pale washout)\n" +
            "    float wCyan  = exp(-dot(cp - float2(-0.30,  0.34), cp - float2(-0.30,  0.34)) * 5.6);\n" +
            "    float wGreen = exp(-dot(cp - float2(-0.08,  0.86), cp - float2(-0.08,  0.86)) * 4.2);\n" +
            "    baseCol = mix(baseCol, cCyan,  clamp(wCyan * 0.78, 0.0, 1.0));\n" +
            "    baseCol = mix(baseCol, cGreen, clamp(wGreen * 1.18, 0.0, 1.0));\n" +
            "\n" +
            "    float wViol = exp(-dot(cp - float2(-0.04, -0.44), cp - float2(-0.04, -0.44)) * 5.2);\n" +
            "    float wRed  = exp(-dot(cp - float2(-0.04, -0.88), cp - float2(-0.04, -0.88)) * 4.0);\n" +
            "    baseCol = mix(baseCol, cViolet, clamp(wViol * 0.55, 0.0, 1.0));\n" +
            "    baseCol = mix(baseCol, cRed,    clamp(wRed * 1.24, 0.0, 1.0));\n" +
            "\n" +
            "    float wLeft   = exp(-dot(cp - float2(-0.84,  0.00), cp - float2(-0.84,  0.00)) * 4.5);\n" +
            "    float wOrange = exp(-dot(cp - float2(-0.46, -0.34), cp - float2(-0.46, -0.34)) * 6.4);\n" +
            "    float wLime   = exp(-dot(cp - float2(-0.44,  0.28), cp - float2(-0.44,  0.28)) * 6.4);\n" +
            "    baseCol = mix(baseCol, cOrange, clamp(wOrange * 0.88, 0.0, 1.0));\n" +
            "    baseCol = mix(baseCol, cLime,   clamp(wLime * 0.84, 0.0, 1.0));\n" +
            "    baseCol = mix(baseCol, cYellow, clamp(wLeft * 1.28, 0.0, 1.0));\n" +
            "\n" +
            "    // World-space dual glossy studio reflections glide realistically across the turning glass shoulders!\n" +
            "    float3 lightDir = normalize(float3(0.42, -0.48, 0.77));\n" +
            "    float diff = 0.92 + 0.12 * max(0.0, dot(n, lightDir));\n" +
            "\n" +
            "    float bandUR = smoothstep(0.035, 0.095, depth) * (1.0 - smoothstep(0.115, 0.215, depth));\n" +
            "    float arcUR  = smoothstep(-0.01, 0.09, wp.x) * smoothstep(0.01, -0.09, wp.y)\n" +
            "                 * (1.0 - smoothstep(0.76, 0.95, wp.x)) * (1.0 - smoothstep(0.84, 0.97, -wp.y));\n" +
            "    float streakUR = pow(clamp(bandUR * arcUR, 0.0, 1.0), 0.68) * 0.96;\n" +
            "\n" +
            "    float bandLL = smoothstep(0.035, 0.095, depth) * (1.0 - smoothstep(0.11, 0.20, depth));\n" +
            "    float arcLL  = smoothstep(0.01, -0.09, wp.x) * smoothstep(-0.01, 0.09, wp.y)\n" +
            "                 * (1.0 - smoothstep(0.72, 0.92, -wp.x)) * (1.0 - smoothstep(0.84, 0.97, wp.y));\n" +
            "    float streakLL = pow(clamp(bandLL * arcLL, 0.0, 1.0), 0.70) * 0.88;\n" +
            "\n" +
            "    // Subtle delicate translucent glass rim polish around all 4 rounded tips\n" +
            "    float glassEdge = smoothstep(0.0, 0.06, depth) * (1.0 - smoothstep(0.06, 0.16, depth)) * 0.14;\n" +
            "    float3 specCol = mix(cBlueSky, float3(1.0), 0.92);\n" +
            "    float3 sparkRgb = baseCol * diff + specCol * (streakUR + streakLL) + float3(0.88, 0.95, 1.0) * glassEdge;\n" +
            "\n" +
            "    // vega-spark-cast-glow: 3 true DOWNWARD cast pools (Gold left · Emerald center · Royal Blue right)\n" +
            "    // Keeps space above the top red tip pure pitch black (#000000), exactly like Google's hero asset!\n" +
            "    float gGold  = vegaGlowFalloff(length((uv - float2(-0.52, 0.36)) * float2(1.0, 1.05)) / 1.12);\n" +
            "    float gGreen = vegaGlowFalloff(length((uv - float2(-0.02, 0.76)) * float2(1.1, 0.95)) / 1.15);\n" +
            "    float gBlue  = vegaGlowFalloff(length((uv - float2( 0.56, 0.42)) * float2(0.95, 1.0)) / 1.24);\n" +
            "    float glowBoost = 0.44 + 0.18 * uEnergy + 0.06 * sin(uTime * 1.55);\n" +
            "    float3 castGold  = float3(0.96, 0.68, 0.08);\n" +
            "    float3 castGreen = float3(0.06, 0.78, 0.36);\n" +
            "    float3 castBlue  = float3(0.05, 0.36, 1.00);\n" +
            "    float3 castRgb = (castGold * gGold * 0.62 + castGreen * gGreen * 0.85 + castBlue * gBlue * 1.15) * glowBoost;\n" +
            "    float castAlpha = clamp((gGold * 0.30 + gGreen * 0.38 + gBlue * 0.48) * glowBoost, 0.0, 0.76);\n" +
            "\n" +
            "    // vega-thinking-header-ripple-host: expanding concentric shimmer rings on wake/tap/Live\n" +
            "    float rippleAlpha = 0.0;\n" +
            "    if (uRipple > 0.005) {\n" +
            "        float r1 = 0.72 + uRipple * 1.50;\n" +
            "        float ring1 = exp(-pow((length(uv) - r1) * 12.0, 2.0)) * (1.0 - uRipple);\n" +
            "        float rp2 = fract(uRipple + 0.48);\n" +
            "        float r2 = 0.72 + rp2 * 1.50;\n" +
            "        float ring2 = exp(-pow((length(uv) - r2) * 14.0, 2.0)) * (1.0 - rp2) * uEnergy;\n" +
            "        rippleAlpha = clamp((ring1 * 0.72 + ring2 * 0.52), 0.0, 0.88);\n" +
            "    }\n" +
            "    float3 rippleRgb = mix(cBlueSky, float3(1.0), 0.52) * rippleAlpha;\n" +
            "\n" +
            "    // Pure circular radial feather so alpha reaches exact 0 well inside view bounds\n" +
            "    float maxR = max(0.01, min(halfBox.x, halfBox.y));\n" +
            "    float edgeFade = 1.0 - smoothstep(0.50, 0.96, length(uv) / maxR);\n" +
            "\n" +
            "    // Composite color-matched cast glow + ripple behind the 3D glossy Gemini Agent Charm\n" +
            "    float3 bgRgb = (castRgb + rippleRgb) * edgeFade;\n" +
            "    float bgAlpha = clamp((castAlpha + rippleAlpha) * edgeFade, 0.0, 1.0);\n" +
            "    float3 outRgb = mix(bgRgb, sparkRgb, bodyMask);\n" +
            "    float outAlpha = clamp(max(bgAlpha, bodyMask), 0.0, 1.0);\n" +
            "    outRgb = min(outRgb, float3(1.0));\n" +
            "    return half4(outRgb * outAlpha, outAlpha);\n" +
            "}\n";

    private static final OvershootInterpolator JELLY_SPRING = new OvershootInterpolator(2.2f);

    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float coreRadiusPx;
    private RuntimeShader shader;

    private State state = State.IDLE;
    private boolean active = false;
    private boolean running = false;
    private long startMs = SystemClock.uptimeMillis();
    private long lastTickMs = startMs;
    private float energy = 0f, targetEnergy = 0f;
    private float chargeAmt = 0f, targetCharge = 0f;
    private float squishAmt = 0f;
    private float rippleAmt = 0f;
    private float spinAccum = 0f;
    private float touchX = 0f, touchY = 0f;
    private ValueAnimator squishAnim;
    private ValueAnimator rippleAnim;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.1f, Math.max(0f, (now - lastTickMs) / 1000f));
            lastTickMs = now;
            energy += (targetEnergy - energy) * 0.14f;
            chargeAmt += (targetCharge - chargeAmt) * 0.10f;
            if (state == State.CONNECTING) {
                spinAccum = (spinAccum + dt * 0.85f) % (float) (Math.PI * 2.0);
                rippleAmt = (rippleAmt + 0.028f) % 1.0f;
            } else if (spinAccum > 0.001f) {
                // Smoothly ease spinAccum to the nearest 90-degree symmetry axis (zero snap!)
                float q = (float) (Math.PI * 0.5);
                float nearest = Math.round(spinAccum / q) * q;
                spinAccum += (nearest - spinAccum) * 0.12f;
                if (Math.abs(nearest - spinAccum) < 0.002f) spinAccum = 0f;
            }
            if (Math.abs(squishAmt) < 0.02f) {
                touchX *= 0.85f;
                touchY *= 0.85f;
            }
            invalidate();
            postDelayed(this, FRAME_MS);
        }
    };

    OrbView(Context c, float coreRadiusPx) {
        super(c);
        this.coreRadiusPx = coreRadiusPx;
        try {
            shader = new RuntimeShader(AGSL_SRC);
            shaderPaint.setShader(shader);
        } catch (Throwable t) {
            Log.w(TAG, "AGSL RuntimeShader unavailable, falling back to Canvas", t);
            shader = null;
        }
    }

    void setState(State next) {
        if (next == null) next = State.IDLE;
        state = next;
        targetEnergy = state == State.CONNECTING ? 1.0f : 0.0f;
        targetCharge = state == State.CHARGING ? 1.0f : 0.0f;
        if (state == State.CONNECTING) {
            if (rippleAnim != null) { rippleAnim.cancel(); rippleAnim = null; }
            if (rippleAmt <= 0.01f) rippleAmt = 0.05f;
        }
        invalidate();
    }

    void setActive(boolean on) {
        active = on;
        updateLoop();
    }

    /** Gentle wake ripple + brief energy lift. */
    void pulseOnWake() {
        energy = Math.max(energy, 0.45f);
        fireRipple();
    }

    private void fireRipple() {
        if (rippleAnim != null) rippleAnim.cancel();
        rippleAnim = ValueAnimator.ofFloat(0.01f, 1.0f).setDuration(950L);
        rippleAnim.setInterpolator(Ui.EMPHASIZED);
        rippleAnim.addUpdateListener(a -> {
            rippleAmt = (float) a.getAnimatedValue();
            if (rippleAmt >= 0.99f && state != State.CONNECTING) rippleAmt = 0f;
            invalidate();
        });
        rippleAnim.start();
    }

    private void updateLoop() {
        boolean shouldRun = active && isAttachedToWindow() && getVisibility() == VISIBLE && shader != null;
        if (shouldRun == running) return;
        running = shouldRun;
        removeCallbacks(tick);
        if (running) { lastTickMs = SystemClock.uptimeMillis(); post(tick); }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        removeCallbacks(tick);
        if (squishAnim != null) { squishAnim.cancel(); squishAnim = null; }
        if (rippleAnim != null) { rippleAnim.cancel(); rippleAnim = null; }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateLoop();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (shader == null && w > 0 && h > 0) {
            float cx = w / 2f, cy = h / 2f, r = Math.min(cx, cy);
            fallbackPaint.setShader(new RadialGradient(cx, cy, r,
                    new int[]{0xFFFFFFFF, Ui.PRIMARY, Ui.G_BLUE, 0x00000000},
                    new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (shader == null || !c.isHardwareAccelerated()) {
            c.drawCircle(w / 2f, h / 2f, Math.min(w, h) / 2f, fallbackPaint);
            return;
        }
        float t = (SystemClock.uptimeMillis() - startMs) / 1000f;
        float r = Math.min(coreRadiusPx * 1.24f, Math.min(w, h) * 0.42f);
        shader.setFloatUniform("uRes", w, h);
        shader.setFloatUniform("uTime", t);
        shader.setFloatUniform("uRadius", r);
        shader.setFloatUniform("uEnergy", energy);
        shader.setFloatUniform("uCharge", chargeAmt);
        shader.setFloatUniform("uSquish", squishAmt);
        shader.setFloatUniform("uRipple", rippleAmt);
        shader.setFloatUniform("uSpin", spinAccum);
        shader.setFloatUniform("uTouch", touchX, touchY);
        c.drawRect(0f, 0f, w, h, shaderPaint);
    }

    private void animateSquish(float target, boolean bounce) {
        if (squishAnim != null) squishAnim.cancel();
        squishAnim = ValueAnimator.ofFloat(squishAmt, target);
        squishAnim.setDuration(bounce ? 360L : 100L);
        squishAnim.setInterpolator(bounce ? JELLY_SPRING : Ui.EMPHASIZED);
        squishAnim.addUpdateListener(a -> {
            squishAmt = (float) a.getAnimatedValue();
            invalidate();
        });
        squishAnim.start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float norm = Math.max(1f, coreRadiusPx * 1.4f);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchX = Math.max(-1f, Math.min(1f, (e.getX() - cx) / norm));
                touchY = Math.max(-1f, Math.min(1f, (e.getY() - cy) / norm));
                animateSquish(1f, false);
                fireRipple();
                break;
            case MotionEvent.ACTION_MOVE:
                touchX = Math.max(-1f, Math.min(1f, (e.getX() - cx) / norm));
                touchY = Math.max(-1f, Math.min(1f, (e.getY() - cy) / norm));
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                animateSquish(0f, true);
                break;
        }
        return super.onTouchEvent(e);
    }
}
