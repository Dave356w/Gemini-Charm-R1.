package com.charm.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/**
 * Gemini Charm v8.0 Now Playing — Flagship Pixel Media Experience:
 * Full-bleed blurred album-art atmospheric backdrop, dynamic Material You album-extracted accent
 * color, animated Material 3 Wavy/Squiggly progress bar with pill thumb, optically centered layout,
 * and unified-color shape-morphing Play/Pause (circle paused <-> squircle playing).
 */
public class NowPlayingActivity extends Activity implements LockService.PressTarget {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaSessionManager sessions;
    private AudioManager audio;
    private MediaController mc;
    private MediaMetadata meta;
    private PlaybackState state;
    private FrameLayout playButton;
    private ImageView bgArt, art, playIcon;
    private TextView source, title, subtitle, elapsed, remaining;
    private Bars.WaveLine progress;
    private Bars.Arc volume;
    private int accentColor = Ui.PRIMARY;
    private int onAccentColor = Ui.ON_PRIMARY;
    private boolean resumed;
    private boolean scrubbing;
    private boolean stateShownOnce;
    private float downX, downY;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!scrubbing) showProgress();
            if (Media.isPlaying(state)) handler.postDelayed(this, 1000L);
        }
    };
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { state = s; showState(); }
        @Override public void onMetadataChanged(MediaMetadata m) { meta = m; showMetadata(); }
        @Override public void onSessionDestroyed() { bind(Media.current(NowPlayingActivity.this)); }
    };
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = l -> bind(Media.current(this));

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sessions = getSystemService(MediaSessionManager.class);
        audio = getSystemService(AudioManager.class);
        setContentView(build());
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(screenOff);
        super.onDestroy();
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        // Full-bleed blurred album artwork backdrop + velvety vignette scrim
        bgArt = new ImageView(this);
        bgArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(bgArt, new FrameLayout.LayoutParams(-1, -1));

        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x990C0D10, 0xCC0C0D10, 0xF20C0D10}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        // Optically centered column (symmetric 36px left/right padding!)
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.sc(this, 36), Ui.sc(this, 18), Ui.sc(this, 36), Ui.sc(this, 24));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); finish(); }));

        source = Ui.text(this, "", Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT_SUB);
        source.setSingleLine(true);
        source.setEllipsize(TextUtils.TruncateAt.END);
        source.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        source.setPadding(Ui.sc(this, 12), 0, Ui.sc(this, 8), 0);
        source.setOnClickListener(v -> launchSource());
        Ui.noFocus(source);
        header.addView(source, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));

        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("H:mm");
        time.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 19f));
        time.setTypeface(Ui.MEDIUM);
        time.setTextColor(Ui.TEXT_SUB);
        header.addView(time);
        col.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // Centered rounded album art (tap to open source app)
        int artPx = Ui.sc(this, 214);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 32f)));
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.sc(NowPlayingActivity.this, 32f));
            }
        });
        art.setClipToOutline(true);
        art.setOnClickListener(v -> launchSource());
        Ui.noFocus(art);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(artPx, artPx);
        alp.topMargin = Ui.sc(this, 14);
        col.addView(art, alp);

        title = Ui.text(this, "", Ui.sc(this, 25f), Ui.BOLD, Ui.TEXT);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Ui.sc(this, 18);
        col.addView(title, tlp);

        subtitle = Ui.text(this, "", Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT_SUB);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = Ui.sc(this, 4);
        col.addView(subtitle, slp);

        // Material 3 Expressive Wavy / Squiggly Progress Bar with vertical pill thumb
        progress = new Bars.WaveLine(this, Ui.withAlpha(Ui.TEXT, 0.20f), accentColor);
        progress.setOnScrub((f, finished) -> {
            scrubbing = !finished;
            long d = Media.duration(meta);
            if (d > 0) {
                long target = Math.round(f * d);
                elapsed.setText(Media.clock(target));
                remaining.setText("-" + Media.clock(Math.max(0, d - target)));
                if (finished && mc != null) {
                    mc.getTransportControls().seekTo(target);
                    Haptics.play(this, "tick");
                }
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, Ui.sc(this, 36));
        plp.topMargin = Ui.sc(this, 8);
        col.addView(progress, plp);

        LinearLayout times = new LinearLayout(this);
        elapsed = Ui.text(this, "0:00", Ui.sc(this, 17f), Ui.MEDIUM, Ui.TEXT_SUB);
        elapsed.setFontFeatureSettings("tnum");
        remaining = Ui.text(this, "", Ui.sc(this, 17f), Ui.MEDIUM, Ui.TEXT_SUB);
        remaining.setFontFeatureSettings("tnum");
        times.addView(elapsed);
        times.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        times.addView(remaining);
        col.addView(times, new LinearLayout.LayoutParams(-1, -2));

        // Transport controls (Prev 70px / Unified-Color Morphing Play-Pause 94px / Next 70px)
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.addView(roundButton(R.drawable.ic_prev, Ui.sc(this, 70), Ui.withAlpha(Ui.TILE_HIGH, 0.85f), Ui.TEXT, Ui.sc(this, 28),
                v -> { if (mc != null) mc.getTransportControls().skipToPrevious(); }));

        playButton = roundButton(R.drawable.ic_pause, Ui.sc(this, 94), accentColor, onAccentColor, Ui.sc(this, 36), v -> {
            Ui.markUsed(this, "media");
            Media.playPause(mc);
        });
        playIcon = (ImageView) playButton.getChildAt(0);
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(Ui.sc(this, 94), Ui.sc(this, 94));
        plp2.leftMargin = Ui.sc(this, 26); plp2.rightMargin = Ui.sc(this, 26);
        controls.addView(playButton, plp2);

        controls.addView(roundButton(R.drawable.ic_next, Ui.sc(this, 70), Ui.withAlpha(Ui.TILE_HIGH, 0.85f), Ui.TEXT, Ui.sc(this, 28),
                v -> { if (mc != null) mc.getTransportControls().skipToNext(); }));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Ui.sc(this, 12);
        col.addView(controls, clp);
        col.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // Interactive right-edge volume arc
        volume = new Bars.Arc(this);
        volume.setOnScrub((f, finished) -> {
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int target = Math.round(f * max);
            if (target != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                Haptics.play(this, "detent");
            }
        });
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(Ui.sc(this, 26), Ui.sc(this, 210), Gravity.END | Gravity.TOP);
        vlp.topMargin = Ui.sc(this, 188);
        vlp.rightMargin = Ui.sc(this, 3);
        root.addView(volume, vlp);

        ImageView spk = Ui.icon(this, R.drawable.ic_speaker, Ui.TEXT_SUB, Ui.sc(this, 15));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(Ui.sc(this, 15), Ui.sc(this, 15), Gravity.END | Gravity.TOP);
        sp.topMargin = Ui.sc(this, 166);
        sp.rightMargin = Ui.sc(this, 9);
        root.addView(spk, sp);
        return root;
    }

    private FrameLayout roundButton(int iconRes, int size, int bg, int ink, int iconPx, View.OnClickListener click) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.circle(bg));
        ImageView i = Ui.icon(this, iconRes, ink, iconPx);
        f.addView(i, new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        f.setOnClickListener(v -> { Haptics.play(this, "tick"); click.onClick(v); });
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        Ui.noFocus(f);
        Ui.springTouch(f);
        return f;
    }

    private void launchSource() {
        if (mc == null) return;
        Haptics.play(this, "tick");
        Intent i = getPackageManager().getLaunchIntentForPackage(mc.getPackageName());
        if (i != null) try { startActivity(i); } catch (Exception ignored) {}
    }

    /** Fast 2-pass blur on a tiny 20x20 bitmap for a lush, zero-jank full-bleed atmospheric backdrop. */
    private static Bitmap blurredBackdrop(Bitmap src) {
        if (src == null) return null;
        try {
            int sz = 20;
            Bitmap s = Bitmap.createScaledBitmap(src, sz, sz, true);
            int[] px = new int[sz * sz], tmp = new int[sz * sz];
            s.getPixels(px, 0, sz, 0, 0, sz, sz);
            for (int pass = 0; pass < 2; pass++) {
                for (int y = 0; y < sz; y++) {
                    for (int x = 0; x < sz; x++) {
                        int r = 0, g = 0, b = 0, n = 0;
                        for (int dy = -1; dy <= 1; dy++) {
                            int ny = Math.max(0, Math.min(sz - 1, y + dy));
                            for (int dx = -1; dx <= 1; dx++) {
                                int nx = Math.max(0, Math.min(sz - 1, x + dx));
                                int c = px[ny * sz + nx];
                                r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
                            }
                        }
                        tmp[y * sz + x] = Color.rgb(r / n, g / n, b / n);
                    }
                }
                System.arraycopy(tmp, 0, px, 0, px.length);
            }
            Bitmap out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, sz, 0, 0, sz, sz);
            if (s != src) s.recycle();
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** Extracts the most vibrant color from album artwork and pastelizes it for Material You harmony. */
    private static int extractAccent(Bitmap src) {
        if (src == null) return Ui.PRIMARY;
        try {
            Bitmap s = Bitmap.createScaledBitmap(src, 16, 16, true);
            float bestScore = 0f;
            int bestColor = Ui.PRIMARY;
            float[] hsv = new float[3];
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int p = s.getPixel(x, y);
                    Color.colorToHSV(p, hsv);
                    float score = hsv[1] * hsv[2];
                    if (hsv[2] > 0.25f && hsv[1] > 0.22f && score > bestScore) {
                        bestScore = score;
                        bestColor = p;
                    }
                }
            }
            if (s != src) s.recycle();
            return bestScore > 0.12f ? Ui.pastelize(bestColor) : Ui.PRIMARY;
        } catch (Exception e) {
            return Ui.PRIMARY;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        LockService.pressTarget = this;
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        try { sessions.addOnActiveSessionsChangedListener(sessionsChanged, Media.listener(this)); } catch (SecurityException ignored) {}
        bind(Media.current(this));
        showVolume();
    }

    @Override
    protected void onPause() {
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        try { sessions.removeOnActiveSessionsChangedListener(sessionsChanged); } catch (Exception ignored) {}
        resumed = false;
        if (mc != null) { mc.unregisterCallback(callback); mc = null; }
        handler.removeCallbacks(ticker);
        progress.setPlaying(false);
        super.onPause();
    }

    private void bind(MediaController next) {
        if (mc != null) mc.unregisterCallback(callback);
        mc = next;
        if (mc == null) {
            if (resumed && !isFinishing()) finish();
            return;
        }
        mc.registerCallback(callback, handler);
        meta = mc.getMetadata();
        state = mc.getPlaybackState();
        showMetadata();
        showState();
    }

    private void showMetadata() {
        source.setText(Media.appLabel(this, mc));
        title.setText(Media.text(meta, MediaMetadata.METADATA_KEY_TITLE));
        String artist = Media.text(meta, MediaMetadata.METADATA_KEY_ARTIST);
        String album = Media.text(meta, MediaMetadata.METADATA_KEY_ALBUM);
        subtitle.setText(album.isEmpty() ? artist : artist.isEmpty() ? album : artist + " · " + album);
        Bitmap b = Media.art(meta);
        accentColor = extractAccent(b);
        onAccentColor = Ui.onPastel(accentColor);
        progress.setAccent(accentColor);
        volume.setAccent(accentColor);
        Bitmap blur = blurredBackdrop(b);
        if (blur != null) {
            bgArt.setImageBitmap(blur);
            bgArt.setVisibility(View.VISIBLE);
        } else {
            bgArt.setVisibility(View.GONE);
        }
        if (b != null) { art.setImageBitmap(b); art.setPadding(0, 0, 0, 0); art.setScaleType(ImageView.ScaleType.CENTER_CROP); }
        else {
            art.setImageDrawable(getDrawable(R.drawable.ic_music).mutate());
            art.getDrawable().setTint(Ui.GREY);
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = Ui.sc(this, 70);
            art.setPadding(pad, pad, pad, pad);
        }
        showProgress();
        showState();
    }

    private void showState() {
        boolean playing = Media.isPlaying(state);
        // Smoothly morph Play/Pause squircle <-> circle in unified dynamic album color!
        Ui.morph(playButton, accentColor, Ui.sc(this, playing ? 26f : 47f), stateShownOnce);
        stateShownOnce = true;
        playIcon.setImageDrawable(getDrawable(playing ? R.drawable.ic_pause : R.drawable.ic_play).mutate());
        playIcon.getDrawable().setTint(onAccentColor);
        progress.setPlaying(playing);
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.m3_hold, R.anim.m3_down_out);
    }

    private void showProgress() {
        long d = Media.duration(meta), p = Media.position(state, d);
        progress.set(d > 0 ? p / (float) d : 0f);
        elapsed.setText(Media.clock(p));
        remaining.setText(d > 0 ? "-" + Media.clock(d - p) : "");
    }

    private void showVolume() {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        volume.set(max > 0 ? audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max : 0f);
    }

    @Override
    public boolean onPress() {
        Ui.markUsed(this, "media");
        Media.playPause(mc);
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); }
        if (a == MotionEvent.ACTION_UP && !scrubbing) {
            float dx = e.getX() - downX, dy = Math.abs(e.getY() - downY);
            if (downX < Ui.sc(this, 80f) && dx > Ui.sc(this, 100f) && dx > 1.8f * dy) {
                Haptics.play(this, "tick");
                finish();
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int dir = Wheel.direction(e);
        if (dir == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            Ui.markUsed(this, "media");
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    dir < 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
            showVolume();
            Haptics.play(this, "detent");
        }
        return true;
    }
}
