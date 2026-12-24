package com.charm.launcher;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gemini Charm v8.1 Home — Zero Dead Space, Full-Canvas Proportion:
 * Sculptural 114px centered Pixel display clock, full-width living 4-color Gemini light stage,
 * full-width Live Media Mini-Player (with album art, untruncated title & inline album-tinted
 * play/pause button — morphing into a Music + Camera quick row when idle), and an adaptive
 * 3-pill bottom rail (Notifications/Audio · Apps · Controls).
 */
public class MainActivity extends Activity implements HoneycombView.Listener, LockService.PressTarget {
    static final String GEMINI = "com.google.android.apps.bard";
    static final String YT_MUSIC = "com.google.android.apps.youtube.music";
    static final String YOUTUBE = "com.google.android.youtube";
    static final String G_CLOCK = "com.google.android.deskclock";
    static final String G_CALENDAR = "com.google.android.calendar";
    static final String ETAR = "org.lineageos.etar";
    static final String CAMERA = "org.lineageos.aperture";
    private static final String TAG = "CharmHome";
    private static final long REFRESH_MS = 30_000L;

    private static volatile boolean resumed = false;
    private static volatile boolean gridShowing = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private HorizonBackdrop backdrop;
    private View watchFace;
    private FrameLayout gridLayer, standLayer;
    private HoneycombView honeycomb;
    private OrbView orb, standOrb;
    private TextView batteryText, eventText, alarmText, offline, standStatus;
    private LinearLayout mediaCard, idleQuickRow, leftRailPill, batteryTap;
    private ImageView mediaArt, mediaFallbackIcon, mediaPlayIcon, leftRailIcon;
    private FrameLayout mediaPlayBtn;
    private TextView mediaTitle, mediaSub, leftRailText;
    private BatteryGlyph batteryGlyph;
    private boolean appsDirty = false;
    private boolean standShowing = false;
    private boolean mediaShownOnce = false;
    private MediaSessionManager sessions;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private int appsGeneration = 0;
    private final Map<ComponentName, CachedIcon> iconCache = new HashMap<>();
    private String lastEvent, lastAlarm;
    private boolean alarmSilent = false;
    private boolean isCharging = false;
    private String standBatteryLabel = "Charging";
    private int noticeCount = 0;
    private String headphoneLabel = null;
    private boolean glancePending = false;

    private static final String BROWSER = "org.lineageos.jelly";
    private static final java.util.Set<String> HIDDEN = java.util.Set.of("com.android.calculator2", "com.android.documentsui");
    private static final Map<String, Integer> GLYPHS = new HashMap<>();
    static {
        GLYPHS.put(BROWSER, R.drawable.ic_globe);
        GLYPHS.put("com.android.settings", R.drawable.ic_settings);
        GLYPHS.put("com.android.documentsui", R.drawable.ic_folder);
        GLYPHS.put("com.android.calculator2", R.drawable.ic_calculator);
        GLYPHS.put(CAMERA, R.drawable.ic_camera);
        GLYPHS.put(ETAR, R.drawable.ic_calendar);
        GLYPHS.put("com.android.vending", R.drawable.ic_store);
    }

    private static final class CachedIcon {
        final long updated;
        final Bitmap mono, color;
        CachedIcon(long updated, Bitmap mono, Bitmap color) { this.updated = updated; this.mono = mono; this.color = color; }
    }

    /**
     * Full-screen unclipped atmospheric canvas: paints both the bottom horizon glow and the wide
     * mid-screen ambient light field across all 480x640 pixels with subtle time-of-day mood
     * shifts (zero child-view clipping seams!).
     */
    private static final class HorizonBackdrop extends View {
        private final Paint midWash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint horizon = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean charging;
        private int lastHour = -1;

        HorizonBackdrop(Context c) { super(c); }

        void setMood(boolean isCharging) {
            int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            if (isCharging == charging && hour == lastHour) return;
            charging = isCharging;
            lastHour = hour;
            rebuild(getWidth(), getHeight());
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            rebuild(w, h);
        }

        private void rebuild(int w, int h) {
            if (w <= 0 || h <= 0) return;
            int hour = lastHour >= 0 ? lastHour : java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            int primaryMood, secondaryMood;
            if (charging) {
                primaryMood = 0x10188038;   // whisper-soft charging emerald on pure black
                secondaryMood = 0x141A56DB;
            } else if (hour >= 6 && hour < 12) {
                primaryMood = 0x101A56DB;   // deep midnight sapphire
                secondaryMood = 0x0E38BDF8;
            } else if (hour >= 12 && hour < 18) {
                primaryMood = 0x141A56DB;   // crisp Google midnight sapphire
                secondaryMood = 0x102563EB;
            } else if (hour >= 18 && hour < 22) {
                primaryMood = 0x103B2866;   // evening deep indigo
                secondaryMood = 0x121D4ED8;
            } else {
                primaryMood = 0x0E1E1B4B;   // tranquil night indigo
                secondaryMood = 0x101A56DB;
            }
            // Subtle midnight aura centered behind the Gemini Charm (keeps top & edges pure #000000)
            midWash.setShader(new RadialGradient(w * 0.5f, h * 0.49f, Math.max(w, h) * 0.42f,
                    new int[]{primaryMood, Ui.withAlpha(secondaryMood, 0.03f), 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            // Whisper-soft sapphire horizon rim along bottom dock
            horizon.setShader(new RadialGradient(w * 0.5f, h * 1.12f, Math.max(w, h) * 0.48f,
                    new int[]{secondaryMood, Ui.withAlpha(primaryMood, 0.03f), 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawColor(Ui.BG);
        }
    }

    static boolean isWatchFaceInFront() { return resumed && !gridShowing; }

    private final Runnable refresher = new Runnable() {
        @Override public void run() { refreshGlance(); handler.postDelayed(this, REFRESH_MS); }
    };
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { showBattery(i); }
    };
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (gridShowing) showGrid(false); }
    };
    private final Runnable reloadApps = () -> { if (resumed) loadApps(); else appsDirty = true; };
    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()) && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            handler.removeCallbacks(reloadApps);
            handler.postDelayed(reloadApps, 500);
        }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = l -> refreshMedia();

    private static final long OFFLINE_GRACE_MS = 2500L;
    private final Runnable showOffline = () -> offline.setVisibility(View.VISIBLE);
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { online(true); }
        @Override public void onLost(Network n) { online(false); }
    };
    private final Runnable countNotices = () -> bg.execute(() -> {
        int n = MediaListener.count();
        handler.post(() -> { noticeCount = n; refreshLeftRail(); });
    });

    private static final long SERVICE_WAIT_MS = 6000L;
    private final Runnable serviceStillOff = () -> { if (resumed && !LockService.isRunning()) openAccessibilitySettings(); };
    private final Runnable resetOrbConnecting = this::syncOrbState;
    private final Runnable restoreStandStatus = () -> {
        if (standStatus != null) standStatus.setText(standBatteryLabel);
    };

    private MediaController watched;
    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(android.media.session.PlaybackState s) { refreshMedia(); }
        @Override public void onMetadataChanged(MediaMetadata m) { refreshMedia(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        backdrop = new HorizonBackdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        watchFace = buildWatchFace();
        gridLayer = buildGrid();
        standLayer = buildDeskStand();
        root.addView(watchFace);
        root.addView(gridLayer);
        root.addView(standLayer);
        setContentView(root);
        showGrid(false);
        showStand(false);
        sessions = getSystemService(MediaSessionManager.class);

        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(packageReceiver, pf);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        loadApps();
        setObsidianWallpaperOnce();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        resetWatchFacePull(false);
        LockService.pressTarget = this;
        hideSystemBars();
        handler.removeCallbacks(resetOrbConnecting);
        showBattery(registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        syncOrbState();
        if (!gridShowing && !standShowing) { orb.setActive(true); orb.pulseOnWake(); }
        if (standShowing && standOrb != null) { standOrb.setActive(true); standOrb.pulseOnWake(); }
        try { sessions.addOnActiveSessionsChangedListener(sessionsChanged, Media.listener(this)); } catch (SecurityException ignored) {}
        if (appsDirty) loadApps();
        refreshLeftRail();
        LockService.observer = this::refreshLeftRail;
        MediaListener.observer = () -> {
            handler.removeCallbacks(countNotices);
            handler.postDelayed(countNotices, 200);
        };
        handler.post(countNotices);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        online(cm.getActiveNetwork() != null);
        cm.registerDefaultNetworkCallback(network, handler);
        refreshMedia();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (orb != null) orb.setActive(false);
        if (standOrb != null) standOrb.setActive(false);
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        handler.removeCallbacks(refresher);
        handler.removeCallbacks(resetOrbConnecting);
        handler.removeCallbacks(restoreStandStatus);
        MediaListener.observer = null;
        LockService.observer = null;
        handler.removeCallbacks(serviceStillOff);
        handler.removeCallbacks(countNotices);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
        handler.removeCallbacks(showOffline);
        unregisterReceiver(batteryReceiver);
        try { sessions.removeOnActiveSessionsChangedListener(sessionsChanged); } catch (Exception ignored) {}
        watch(null);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packageReceiver);
        unregisterReceiver(screenOff);
        handler.removeCallbacks(reloadApps);
        bg.shutdownNow();
        super.onDestroy();
    }

    private void syncOrbState() {
        if (orb != null) orb.setState(isCharging ? OrbView.State.CHARGING : OrbView.State.IDLE);
        if (standOrb != null) standOrb.setState(OrbView.State.CHARGING);
        if (backdrop != null) backdrop.setMood(isCharging);
        if (!isCharging && standShowing) showStand(false);
    }

    private void online(boolean yes) {
        handler.removeCallbacks(showOffline);
        if (yes) offline.setVisibility(View.GONE);
        else if (offline.getVisibility() != View.VISIBLE) handler.postDelayed(showOffline, OFFLINE_GRACE_MS);
    }

    /**
     * Left pill in the bottom action bar adapts to the single most useful live state:
     * 1. Buttons off (Amber restore pill)
     * 2. Waiting notifications (Sapphire tonal pill with unread sky dot)
     * 3. Connected headphones (Charcoal pill with sage icon + battery)
     * 4. Quiet fallback (Aperture shortcut when media is active, or "Notices")
     */
    private void refreshLeftRail() {
        leftRailPill.setOnLongClickListener(null);
        leftRailPill.setLongClickable(false);
        int rad = Ui.sc(this, 31);
        if (!LockService.isRunning()) {
            Ui.morph(leftRailPill, Ui.AMBER_TONAL, rad, true);
            leftRailIcon.setVisibility(View.GONE);
            leftRailText.setText("Buttons off");
            leftRailText.setTextColor(Ui.ON_AMBER);
            leftRailPill.setOnClickListener(v -> turnOnButtonService());
            return;
        }
        if (noticeCount > 0) {
            Ui.morph(leftRailPill, Ui.PRIMARY_CONTAINER, rad, true);
            leftRailIcon.setVisibility(View.VISIBLE);
            leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_bell).mutate());
            leftRailIcon.getDrawable().setTint(Ui.PRIMARY);
            leftRailText.setText(noticeCount == 1 ? "1 new" : noticeCount + " new");
            leftRailText.setTextColor(Ui.ON_PRIMARY_CONTAINER);
            leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openNotices(); });
            return;
        }
        if (headphoneLabel != null) {
            Ui.morph(leftRailPill, Ui.TILE, rad, true);
            leftRailIcon.setVisibility(View.VISIBLE);
            leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_headphones).mutate());
            leftRailIcon.getDrawable().setTint(Ui.SECONDARY);
            leftRailText.setText(headphoneLabel);
            leftRailText.setTextColor(Ui.TEXT);
            leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openControlCenter(); });
            return;
        }
        if (watched == null) {
            // idleQuickRow already shows Camera, so bottom-left opens Notifications cleanly.
            Ui.morph(leftRailPill, Ui.TILE, rad, true);
            leftRailIcon.setVisibility(View.VISIBLE);
            leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_bell).mutate());
            leftRailIcon.getDrawable().setTint(Ui.TEXT_SUB);
            leftRailText.setText("Inbox");
            leftRailText.setTextColor(Ui.TEXT);
            leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openNotices(); });
            return;
        }
        Ui.morph(leftRailPill, Ui.TILE, rad, true);
        leftRailIcon.setVisibility(View.VISIBLE);
        leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_camera).mutate());
        leftRailIcon.getDrawable().setTint(Ui.PRIMARY);
        leftRailText.setText("Camera");
        leftRailPill.setOnLongClickListener(this::openSelfie);
        leftRailText.setTextColor(Ui.TEXT);
        leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openCamera(); });
    }

    private boolean openSelfie(View v) {
        CameraLaunch.open(this, true);
        return true;
    }

    private void openCamera() {
        CameraLaunch.open(this, false);
    }

    private boolean openCompact(String pkg) {
        if (CAMERA.equals(pkg)) { openCamera(); return true; }
        if (!ETAR.equals(pkg) && !G_CALENDAR.equals(pkg) && !G_CLOCK.equals(pkg)
                && !"com.android.deskclock".equals(pkg)) return false;
        startSafely(new Intent(this, PocketActivity.class).putExtra("source", pkg));
        return true;
    }

    private void turnOnButtonService() {
        handler.removeCallbacks(serviceStillOff);
        if (LockService.isRunning()) { refreshLeftRail(); return; }
        if (!LockService.turnOn(this)) { openAccessibilitySettings(); return; }
        Haptics.play(this, "confirm");
        handler.postDelayed(serviceStillOff, SERVICE_WAIT_MS);
    }

    private void openAccessibilitySettings() {
        startSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showGrid(false);
    }

    @Override
    public void onBackPressed() {
        if (standShowing) { showStand(false); return; }
        if (gridShowing) showGrid(false);
    }

    @Override
    public boolean onPress() {
        if (standShowing) { showStand(false); return true; }
        if (!gridShowing) return false;
        honeycomb.openFocused();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_F12 && !LockService.isRunning()) {
            if (e.getAction() == KeyEvent.ACTION_UP) { if (gridShowing) honeycomb.openFocused(); else turnOnButtonService(); }
            return true;
        }
        int dir = Wheel.direction(e);
        if (dir == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (standShowing) {
            stepStandBrightness(dir);
            return true;
        }
        if (!gridShowing) {
            if (dir > 0) {
                showGrid(true);
                Haptics.play(this, "detent");
            } else if (Media.current(this) != null) {
                openNowPlaying();
            } else if (noticeCount > 0) {
                openNotices();
            } else if (LockService.openRecents()) {
                Haptics.play(this, "detent");
            } else {
                Haptics.play(this, "detent");
                openNotices();
            }
            return true;
        }
        if (dir < 0 && honeycomb.atStart()) {
            showGrid(false);
            Haptics.play(this, "tick");
            return true;
        }
        if (honeycomb.step(dir)) Haptics.play(this, "detent");
        return true;
    }

    private static final float SWIPE_UP_PX = 78f;
    private float touchX, touchY;
    private boolean swipeTracking = false, swipeTaken = false, pullPreviewing = false;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchX = e.getX(); touchY = e.getY();
            swipeTracking = !gridShowing && !standShowing;
            swipeTaken = false;
            pullPreviewing = false;
        }
        if (swipeTaken) return true;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            swipeTracking = false;
            if (pullPreviewing) { pullPreviewing = false; resetWatchFacePull(true); }
        }
        if (swipeTracking && action == MotionEvent.ACTION_MOVE) {
            float up = touchY - e.getY();
            float down = e.getY() - touchY;
            float dx = Math.abs(e.getX() - touchX);
            float thresh = Ui.sc(this, SWIPE_UP_PX);
            if (up > Ui.sc(this, 16f) && up > 1.35f * dx) {
                pullPreviewing = true;
                float frac = Math.min(1f, up / Math.max(1f, thresh));
                watchFace.animate().cancel();
                watchFace.setTranslationY(-Ui.sc(this, 36f) * frac);
                float sc = 1f - 0.055f * frac;
                watchFace.setScaleX(sc);
                watchFace.setScaleY(sc);
                watchFace.setAlpha(1f - 0.22f * frac);
                if (up > thresh) {
                    swipeTaken = true;
                    pullPreviewing = false;
                    cancelTouch(e);
                    Haptics.play(this, "detent");
                    openRecents();
                    return true;
                }
            } else if (pullPreviewing) {
                pullPreviewing = false;
                resetWatchFacePull(true);
            }
            if (touchY < Ui.sc(this, 120f) && down > thresh && down > 1.5f * dx) {
                swipeTaken = true;
                cancelTouch(e);
                Haptics.play(this, "tick");
                openControlCenter();
                return true;
            }
        }
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && pullPreviewing) {
            pullPreviewing = false;
            resetWatchFacePull(true);
        }
        return super.dispatchTouchEvent(e);
    }

    private void resetWatchFacePull(boolean animate) {
        if (watchFace == null) return;
        watchFace.animate().cancel();
        if (animate) {
            watchFace.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(240L).setInterpolator(Ui.SPRING).start();
        } else {
            watchFace.setTranslationY(0f);
            watchFace.setScaleX(1f);
            watchFace.setScaleY(1f);
            watchFace.setAlpha(1f);
        }
    }

    private void cancelTouch(MotionEvent e) {
        MotionEvent cancel = MotionEvent.obtain(e);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    @Override public void onOpen(ComponentName component) { launch(component); }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    private void showGrid(boolean show) {
        if (show && standShowing) showStand(false);
        gridShowing = show;
        gridLayer.animate().cancel();
        watchFace.animate().cancel();
        if (show) {
            if (orb != null) orb.setActive(false);
            gridLayer.setVisibility(View.VISIBLE);
            gridLayer.setAlpha(0f);
            gridLayer.setTranslationY(Ui.sc(this, 24f));
            gridLayer.animate().alpha(1f).translationY(0f).setDuration(200L).setInterpolator(Ui.EMPHASIZED).start();
            watchFace.setVisibility(View.GONE);
        } else {
            watchFace.setVisibility(View.VISIBLE);
            watchFace.setAlpha(0f);
            watchFace.animate().alpha(1f).setDuration(180L).setInterpolator(Ui.EMPHASIZED).start();
            gridLayer.setVisibility(View.GONE);
            honeycomb.reset();
            if (orb != null && resumed && !standShowing) { orb.setActive(true); orb.pulseOnWake(); }
        }
    }

    private void showStand(boolean show) {
        standShowing = show;
        standLayer.animate().cancel();
        if (show) {
            if (orb != null) orb.setActive(false);
            standLayer.setVisibility(View.VISIBLE);
            standLayer.setAlpha(0f);
            standLayer.animate().alpha(1f).setDuration(260L).setInterpolator(Ui.EMPHASIZED).start();
            if (standOrb != null) { standOrb.setActive(true); standOrb.pulseOnWake(); }
        } else {
            handler.removeCallbacks(restoreStandStatus);
            if (standOrb != null) standOrb.setActive(false);
            standLayer.setVisibility(View.GONE);
            if (orb != null && resumed && !gridShowing) orb.setActive(true);
        }
    }

    /** Adjusts display brightness smoothly with the physical wheel while in Desk Stand mode. */
    private void stepStandBrightness(int dir) {
        if (!Settings.System.canWrite(this)) return;
        try {
            if (Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            }
            int cur = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 100);
            int next = Math.max(10, Math.min(255, cur - dir * 15));
            if (next != cur) Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, next);
            Haptics.play(this, "detent");
            if (standStatus != null) {
                int pct = Math.round(next * 100f / 255f);
                standStatus.setText("Brightness · " + pct + "%");
                handler.removeCallbacks(restoreStandStatus);
                handler.postDelayed(restoreStandStatus, 1800L);
            }
        } catch (Exception ignored) {}
    }

    private void hideSystemBars() {
        WindowInsetsController ctrl = getWindow().getInsetsController();
        if (ctrl != null) {
            ctrl.hide(WindowInsets.Type.systemBars());
            ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    private void triggerGeminiLive() {
        Haptics.play(this, "ptt_start");
        orb.setState(OrbView.State.CONNECTING);
        handler.removeCallbacks(resetOrbConnecting);
        handler.postDelayed(resetOrbConnecting, 5000L);
        if (!LockService.openGeminiLive()) launch(GEMINI);
    }

    // ---- Zero-Dead-Space Flagship Home -------------------------------------------------------

    private View buildWatchFace() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, Ui.sc(this, 18), 0, Ui.sc(this, 22));

        // 1. Clean Top Status Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Ui.sc(this, 26), 0, Ui.sc(this, 26), 0);
        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEE, MMM d");
        date.setFormat24Hour("EEE, MMM d");
        date.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 19f));
        date.setTypeface(Ui.MEDIUM);
        date.setTextColor(Ui.TEXT_SUB);
        topBar.addView(date, new LinearLayout.LayoutParams(0, -2, 1f));

        offline = Ui.text(this, "Offline", Ui.sc(this, 16f), Ui.BOLD, Ui.ON_AMBER);
        offline.setBackground(Ui.rounded(Ui.AMBER_TONAL, Ui.sc(this, 16f)));
        offline.setPadding(Ui.sc(this, 12), Ui.sc(this, 5), Ui.sc(this, 12), Ui.sc(this, 5));
        offline.setOnClickListener(v -> startSafely(new Intent(Settings.Panel.ACTION_WIFI)));
        Ui.noFocus(offline);
        offline.setVisibility(View.GONE);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, -2);
        olp.rightMargin = Ui.sc(this, 10);
        topBar.addView(offline, olp);

        batteryTap = new LinearLayout(this);
        batteryTap.setOrientation(LinearLayout.HORIZONTAL);
        batteryTap.setGravity(Gravity.CENTER_VERTICAL);
        batteryTap.setPadding(Ui.sc(this, 8), Ui.sc(this, 4), 0, Ui.sc(this, 4));
        batteryGlyph = new BatteryGlyph(this);
        batteryTap.addView(batteryGlyph, new LinearLayout.LayoutParams(Ui.sc(this, 25), Ui.sc(this, 13)));
        batteryText = Ui.text(this, "", Ui.sc(this, 18f), Ui.MEDIUM, Ui.SECONDARY);
        batteryText.setPadding(Ui.sc(this, 6), 0, 0, 0);
        batteryTap.addView(batteryText);
        batteryTap.setOnClickListener(v -> {
            if (isCharging) { Haptics.play(this, "tick"); showStand(true); }
        });
        Ui.noFocus(batteryTap);
        topBar.addView(batteryTap);
        col.addView(topBar, new LinearLayout.LayoutParams(-1, Ui.sc(this, 36)));

        // 2. Sculptural Oversized 114px Centered Clock
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("H:mm");
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 114f));
        clock.setTypeface(Ui.REGULAR);
        clock.setLetterSpacing(-0.04f);
        clock.setFontFeatureSettings("tnum");
        clock.setIncludeFontPadding(false);
        clock.setTextColor(Ui.TEXT);
        clock.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Ui.sc(this, 4);
        col.addView(clock, clp);

        // 3. Optional Inline At-a-Glance Chips (Calendar + Alarm)
        eventText = Ui.text(this, "", Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        eventText.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 20f)));
        eventText.setPadding(Ui.sc(this, 18), Ui.sc(this, 8), Ui.sc(this, 18), Ui.sc(this, 8));
        eventText.setMinHeight(Ui.sc(this, 38));
        eventText.setSingleLine(true);
        eventText.setEllipsize(TextUtils.TruncateAt.END);
        eventText.setOnClickListener(v -> openCompact(
                getPackageManager().getLaunchIntentForPackage(G_CALENDAR) != null ? G_CALENDAR : ETAR));
        Ui.noFocus(eventText);
        eventText.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2, -2);
        elp.topMargin = Ui.sc(this, 6);
        elp.leftMargin = Ui.sc(this, 24);
        elp.rightMargin = Ui.sc(this, 24);
        col.addView(eventText, elp);

        alarmText = Ui.text(this, "", Ui.sc(this, 17f), Ui.MEDIUM, Ui.TEXT_SUB);
        alarmText.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 18f)));
        alarmText.setPadding(Ui.sc(this, 14), Ui.sc(this, 6), Ui.sc(this, 14), Ui.sc(this, 6));
        alarmText.setMinHeight(Ui.sc(this, 34));
        alarmText.setSingleLine(true);
        alarmText.setEllipsize(TextUtils.TruncateAt.END);
        alarmText.setOnClickListener(v -> {
            if (alarmSilent) startSafely(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, G_CLOCK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else launch(G_CLOCK);
        });
        Ui.noFocus(alarmText);
        alarmText.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
        alp.topMargin = Ui.sc(this, 4);
        col.addView(alarmText, alp);

        // 4. Full-Width Living GPU AGSL Vega Hero Stage (80px core inside ~3.08x oversized bleed)
        orb = new OrbView(this, Ui.sc(this, 80f));
        orb.setOnClickListener(v -> triggerGeminiLive());
        orb.setContentDescription("Open Gemini Live");
        Ui.noFocus(orb);
        col.addView(orb, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 5. Two-Row Zero-Truncation Expressive Bento Dock
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(Ui.sc(this, 22), 0, Ui.sc(this, 22), 0);

        // Row A1: Full-Width Pixel Live Media Mini-Player (shown whenever a media session exists)
        int cardH = Ui.sc(this, 78);
        mediaCard = new LinearLayout(this);
        mediaCard.setOrientation(LinearLayout.HORIZONTAL);
        mediaCard.setGravity(Gravity.CENTER_VERTICAL);
        mediaCard.setPadding(Ui.sc(this, 12), 0, Ui.sc(this, 14), 0);
        mediaCard.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));

        int artSz = Ui.sc(this, 54);
        FrameLayout artWrap = new FrameLayout(this);
        artWrap.setBackground(Ui.rounded(Ui.TILE_HIGH, Ui.sc(this, 18f)));
        mediaArt = new ImageView(this);
        mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mediaArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.sc(MainActivity.this, 18f));
            }
        });
        mediaArt.setClipToOutline(true);
        mediaArt.setVisibility(View.GONE);
        artWrap.addView(mediaArt, new FrameLayout.LayoutParams(-1, -1));
        mediaFallbackIcon = Ui.icon(this, R.drawable.ic_music, Ui.PRIMARY, Ui.sc(this, 24));
        artWrap.addView(mediaFallbackIcon, new FrameLayout.LayoutParams(Ui.sc(this, 24), Ui.sc(this, 24), Gravity.CENTER));
        mediaCard.addView(artWrap, new LinearLayout.LayoutParams(artSz, artSz));

        LinearLayout mTexts = new LinearLayout(this);
        mTexts.setOrientation(LinearLayout.VERTICAL);
        mTexts.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 10), 0);
        mediaTitle = Ui.text(this, "", Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT);
        mediaTitle.setGravity(Gravity.START);
        mediaTitle.setSingleLine(true);
        mediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        mediaSub = Ui.text(this, "", Ui.sc(this, 16f), Ui.REGULAR, Ui.TEXT_SUB);
        mediaSub.setGravity(Gravity.START);
        mediaSub.setSingleLine(true);
        mediaSub.setEllipsize(TextUtils.TruncateAt.END);
        mediaSub.setPadding(0, Ui.sc(this, 2), 0, 0);
        mTexts.addView(mediaTitle);
        mTexts.addView(mediaSub);
        mediaCard.addView(mTexts, new LinearLayout.LayoutParams(0, -2, 1f));

        // Inline play/pause tonal button right on Home!
        int playSz = Ui.sc(this, 48);
        mediaPlayBtn = new FrameLayout(this);
        mediaPlayBtn.setBackground(Ui.circle(Ui.PRIMARY));
        mediaPlayIcon = Ui.icon(this, R.drawable.ic_play, Ui.ON_PRIMARY, Ui.sc(this, 22));
        mediaPlayBtn.addView(mediaPlayIcon, new FrameLayout.LayoutParams(Ui.sc(this, 22), Ui.sc(this, 22), Gravity.CENTER));
        mediaPlayBtn.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            Media.playPause(watched);
        });
        Ui.noFocus(mediaPlayBtn);
        Ui.springTouch(mediaPlayBtn);
        mediaCard.addView(mediaPlayBtn, new LinearLayout.LayoutParams(playSz, playSz));
        mediaCard.setOnClickListener(v -> { Haptics.play(this, "tick"); openNowPlaying(); });
        Ui.noFocus(mediaCard);
        Ui.springTouch(mediaCard);
        mediaCard.setVisibility(View.GONE);
        dock.addView(mediaCard, new LinearLayout.LayoutParams(-1, cardH));

        // Row A2: Idle Quick Duo (Music + Camera — shown cleanly when no media session is active)
        idleQuickRow = new LinearLayout(this);
        idleQuickRow.setOrientation(LinearLayout.HORIZONTAL);
        View musicQuick = quickDockTile(R.drawable.ic_music, Ui.PRIMARY, "Music", "YT Music", () -> launch(YT_MUSIC));
        View camQuick = quickDockTile(R.drawable.ic_camera, Ui.TERTIARY, "Camera", "Hold for selfie", this::openCamera);
        camQuick.setOnLongClickListener(this::openSelfie);
        idleQuickRow.addView(musicQuick, new LinearLayout.LayoutParams(0, cardH, 1f));
        LinearLayout.LayoutParams cqLp = new LinearLayout.LayoutParams(0, cardH, 1f);
        cqLp.leftMargin = Ui.sc(this, 10);
        idleQuickRow.addView(camQuick, cqLp);
        dock.addView(idleQuickRow, new LinearLayout.LayoutParams(-1, -2));

        // Row B: Adaptive 3-Pill Bottom Rail ([ Notices / Audio / Camera ] · [ Apps ] · [ Controls ])
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.HORIZONTAL);
        rail.setGravity(Gravity.CENTER_VERTICAL);
        int railH = Ui.sc(this, 62);

        leftRailPill = new LinearLayout(this);
        leftRailPill.setOrientation(LinearLayout.HORIZONTAL);
        leftRailPill.setGravity(Gravity.CENTER);
        leftRailPill.setPadding(Ui.sc(this, 16), 0, Ui.sc(this, 16), 0);
        leftRailIcon = Ui.icon(this, R.drawable.ic_bell, Ui.PRIMARY, Ui.sc(this, 20));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.sc(this, 20), Ui.sc(this, 20));
        ilp.rightMargin = Ui.sc(this, 8);
        leftRailPill.addView(leftRailIcon, ilp);
        leftRailText = Ui.text(this, "", Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        leftRailText.setSingleLine(true);
        leftRailText.setEllipsize(TextUtils.TruncateAt.END);
        leftRailPill.addView(leftRailText);
        Ui.noFocus(leftRailPill);
        Ui.springTouch(leftRailPill);
        rail.addView(leftRailPill, new LinearLayout.LayoutParams(0, railH, 1.35f));

        LinearLayout appsPill = new LinearLayout(this);
        appsPill.setOrientation(LinearLayout.HORIZONTAL);
        appsPill.setGravity(Gravity.CENTER);
        appsPill.setBackground(Ui.rounded(Ui.TILE, railH / 2f));
        appsPill.addView(Ui.icon(this, R.drawable.ic_apps, Ui.SECONDARY, Ui.sc(this, 21)));
        TextView appsTxt = Ui.text(this, "Apps", Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        appsTxt.setPadding(Ui.sc(this, 8), 0, 0, 0);
        appsPill.addView(appsTxt);
        appsPill.setOnClickListener(v -> { Haptics.play(this, "tick"); showGrid(true); });
        Ui.noFocus(appsPill);
        Ui.springTouch(appsPill);
        LinearLayout.LayoutParams appsLp = new LinearLayout.LayoutParams(0, railH, 1.0f);
        appsLp.leftMargin = Ui.sc(this, 10);
        rail.addView(appsPill, appsLp);

        FrameLayout ctrlBtn = new FrameLayout(this);
        ctrlBtn.setBackground(Ui.circle(Ui.TILE));
        ctrlBtn.addView(Ui.icon(this, R.drawable.ic_controls, Ui.PRIMARY, Ui.sc(this, 23)),
                new FrameLayout.LayoutParams(Ui.sc(this, 23), Ui.sc(this, 23), Gravity.CENTER));
        ctrlBtn.setOnClickListener(v -> { Haptics.play(this, "tick"); openControlCenter(); });
        Ui.noFocus(ctrlBtn);
        Ui.springTouch(ctrlBtn);
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(railH, railH);
        ctrlLp.leftMargin = Ui.sc(this, 10);
        rail.addView(ctrlBtn, ctrlLp);

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
        rLp.topMargin = Ui.sc(this, 10);
        dock.addView(rail, rLp);

        col.addView(dock, new LinearLayout.LayoutParams(-1, -2));
        return col;
    }

    private View quickDockTile(int iconRes, int tint, String title, String sub, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.sc(this, 18), 0, Ui.sc(this, 16), 0);
        box.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));
        box.addView(Ui.icon(this, iconRes, tint, Ui.sc(this, 24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 12), 0, 0, 0);
        TextView t = Ui.text(this, title, Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        TextView s = Ui.text(this, sub, Ui.sc(this, 15f), Ui.REGULAR, Ui.GREY);
        s.setGravity(Gravity.START);
        texts.addView(t);
        texts.addView(s);
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        box.setOnClickListener(v -> { Haptics.play(this, "tick"); action.run(); });
        Ui.noFocus(box);
        Ui.springTouch(box);
        return box;
    }

    /** Ambient Desk / Charging Stand mode (tap charging battery to enter, tap anywhere to exit). */
    private FrameLayout buildDeskStand() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.sc(this, 28), Ui.sc(this, 36), Ui.sc(this, 28), Ui.sc(this, 36));

        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, MMM d");
        date.setFormat24Hour("EEEE, MMM d");
        date.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 20f));
        date.setTypeface(Ui.MEDIUM);
        date.setTextColor(Ui.TEXT_SUB);
        date.setGravity(Gravity.CENTER);
        col.addView(date, new LinearLayout.LayoutParams(-2, -2));

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("H:mm");
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 134f));
        clock.setTypeface(Ui.REGULAR);
        clock.setLetterSpacing(-0.04f);
        clock.setFontFeatureSettings("tnum");
        clock.setIncludeFontPadding(false);
        clock.setTextColor(Ui.TEXT);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Ui.sc(this, 8);
        col.addView(clock, clp);

        standOrb = new OrbView(this, Ui.sc(this, 78f));
        standOrb.setState(OrbView.State.CHARGING);
        standOrb.setOnClickListener(v -> { showStand(false); triggerGeminiLive(); });
        Ui.noFocus(standOrb);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, Ui.sc(this, 300));
        olp.topMargin = Ui.sc(this, 2);
        col.addView(standOrb, olp);

        standStatus = Ui.text(this, "Charging", Ui.sc(this, 19f), Ui.MEDIUM, Ui.SECONDARY);
        standStatus.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 22f)));
        standStatus.setPadding(Ui.sc(this, 22), Ui.sc(this, 10), Ui.sc(this, 22), Ui.sc(this, 10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.topMargin = Ui.sc(this, 12);
        col.addView(standStatus, slp);

        layer.addView(col, new FrameLayout.LayoutParams(-1, -1));
        layer.setOnClickListener(v -> { Haptics.play(this, "tick"); showStand(false); });
        Ui.noFocus(layer);
        layer.setVisibility(View.GONE);
        return layer;
    }

    private void refreshGlance() {
        refreshMediaCard();
        if (glancePending) return;
        glancePending = true;
        bg.execute(() -> {
            String ev = Glance.nextEvent(this);
            String alarm = Glance.nextAlarm(this);
            boolean silent = alarm != null && Glance.alarmIsSilent(this);
            String al = silent ? alarm + " · may not ring" : alarm;
            Object[] hp = Glance.headphones(this);
            String hpText = null;
            if (hp != null) {
                int level = (Integer) hp[1];
                hpText = level >= 0 ? hp[0] + " · " + level + "%" : (String) hp[0];
            }
            final String nextHp = hpText;
            handler.post(() -> {
                glancePending = false;
                if (!resumed) return;
                if (!Objects.equals(ev, lastEvent)) {
                    lastEvent = ev;
                    eventText.setText(ev == null ? "" : ev);
                    eventText.setVisibility(ev == null ? View.GONE : View.VISIBLE);
                }
                if (!Objects.equals(al, lastAlarm)) {
                    lastAlarm = al;
                    alarmSilent = silent;
                    alarmText.setTextColor(silent ? Ui.ON_AMBER : Ui.TEXT_SUB);
                    alarmText.setBackground(Ui.rounded(silent ? Ui.AMBER_TONAL : Ui.TILE, Ui.sc(this, 18f)));
                    alarmText.setText(al == null ? "" : al);
                    alarmText.setVisibility(al == null ? View.GONE : View.VISIBLE);
                }
                if (!Objects.equals(nextHp, headphoneLabel)) {
                    headphoneLabel = nextHp;
                    refreshLeftRail();
                }
            });
        });
    }

    private void refreshMedia() {
        watch(Media.current(this));
        refreshMediaCard();
        refreshLeftRail();
    }

    private void watch(MediaController mc) {
        if (watched != null && (mc == null || !watched.getSessionToken().equals(mc.getSessionToken()))) {
            watched.unregisterCallback(mediaCallback);
            watched = null;
        }
        if (mc != null && watched == null) { watched = mc; mc.registerCallback(mediaCallback, handler); }
    }

    private void refreshMediaCard() {
        MediaController mc = watched;
        if (mc == null) {
            mediaCard.setVisibility(View.GONE);
            idleQuickRow.setVisibility(View.VISIBLE);
            return;
        }
        mediaCard.setVisibility(View.VISIBLE);
        idleQuickRow.setVisibility(View.GONE);

        boolean playing = Media.isPlaying(mc);
        MediaMetadata md = mc.getMetadata();
        Bitmap b = Media.art(md);
        int accent = sampleAccent(b);
        int onAccent = Ui.onPastel(accent);

        if (b != null) {
            mediaArt.setImageBitmap(b);
            mediaArt.setVisibility(View.VISIBLE);
            mediaFallbackIcon.setVisibility(View.GONE);
        } else {
            mediaArt.setVisibility(View.GONE);
            mediaFallbackIcon.setVisibility(View.VISIBLE);
            mediaFallbackIcon.getDrawable().setTint(accent);
        }

        // Smoothly morph warm album tint & inline Play/Pause squircle <-> circle
        int cardBg = playing ? blendDark(accent, 0.20f) : Ui.TILE;
        Ui.morph(mediaCard, cardBg, Ui.sc(this, 28f), mediaShownOnce);

        String track = Media.text(md, MediaMetadata.METADATA_KEY_TITLE);
        String artist = Media.text(md, MediaMetadata.METADATA_KEY_ARTIST);
        mediaTitle.setText(track.isEmpty() ? Media.appLabel(this, mc) : track);
        mediaSub.setText(artist.isEmpty() ? (playing ? "Playing" : "Paused") : artist + " · " + (playing ? "Playing" : "Paused"));

        Ui.morph(mediaPlayBtn, accent, Ui.sc(this, playing ? 15f : 24f), mediaShownOnce);
        mediaPlayIcon.setImageDrawable(getDrawable(playing ? R.drawable.ic_pause : R.drawable.ic_play).mutate());
        mediaPlayIcon.getDrawable().setTint(onAccent);
        mediaShownOnce = true;
    }

    private static int sampleAccent(Bitmap src) {
        if (src == null) return Ui.PRIMARY;
        try {
            Bitmap s = Bitmap.createScaledBitmap(src, 12, 12, true);
            float best = 0f;
            int bestC = Ui.PRIMARY;
            float[] hsv = new float[3];
            for (int y = 0; y < 12; y++) {
                for (int x = 0; x < 12; x++) {
                    int p = s.getPixel(x, y);
                    Color.colorToHSV(p, hsv);
                    float sc = hsv[1] * hsv[2];
                    if (hsv[2] > 0.25f && hsv[1] > 0.22f && sc > best) { best = sc; bestC = p; }
                }
            }
            if (s != src) s.recycle();
            return best > 0.12f ? Ui.pastelize(bestC) : Ui.PRIMARY;
        } catch (Exception e) {
            return Ui.PRIMARY;
        }
    }

    private static int blendDark(int accent, float t) {
        int r = Math.round(Color.red(Ui.TILE) * (1f - t) + Color.red(accent) * t);
        int g = Math.round(Color.green(Ui.TILE) * (1f - t) + Color.green(accent) * t);
        int b = Math.round(Color.blue(Ui.TILE) * (1f - t) + Color.blue(accent) * t);
        return Color.rgb(r, g, b);
    }

    private void showBattery(Intent bi) {
        if (bi == null) return;
        int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        if (lvl < 0 || sc <= 0) return;
        int pct = lvl * 100 / sc;
        isCharging = charging;
        int color = pct <= 15 && !charging ? Ui.ERROR_TONAL : Ui.SECONDARY;
        batteryText.setText(pct + "%");
        batteryText.setTextColor(color);
        batteryGlyph.set(pct / 100f, color, charging);
        standBatteryLabel = pct >= 100 ? "Charged · 100%" : "Charging · " + pct + "%";
        if (standStatus != null) {
            standStatus.setText(standBatteryLabel);
        }
        syncOrbState();
    }

    // ---- Wear OS 6 Transforming App Wheel ----------------------------------------------------

    private FrameLayout buildGrid() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Ui.BG);
        honeycomb = new HoneycombView(this);
        honeycomb.setListener(this);
        layer.addView(honeycomb, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.sc(this, 18), Ui.sc(this, 16), Ui.sc(this, 24), Ui.sc(this, 10));
        top.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); showGrid(false); }));

        TextView title = Ui.text(this, "Apps", Ui.sc(this, 24f), Ui.MEDIUM, Ui.TEXT);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.sc(this, 14), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));

        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("H:mm");
        time.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 19f));
        time.setTypeface(Ui.MEDIUM);
        time.setTextColor(Ui.TEXT_SUB);
        top.addView(time);
        layer.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        return layer;
    }

    private void loadApps() {
        appsDirty = false;
        final int gen = ++appsGeneration;
        bg.execute(() -> {
            List<HoneycombView.App> list;
            try { list = buildApps(); } catch (Exception e) {
                Log.w(TAG, "app list not loaded", e);
                handler.post(() -> appsDirty = true);
                return;
            }
            handler.post(() -> { if (gen == appsGeneration && !isDestroyed()) honeycomb.setApps(list); });
        });
    }

    private List<HoneycombView.App> buildApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<HoneycombView.App> first = new ArrayList<>(), rest = new ArrayList<>();
        List<String> pinned = java.util.Arrays.asList(GEMINI, YT_MUSIC, YOUTUBE, CAMERA, G_CALENDAR, ETAR, G_CLOCK);
        Map<ComponentName, CachedIcon> fresh = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (getPackageName().equals(pkg) || HIDDEN.contains(pkg)) continue;
            ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
            long updated;
            try { updated = pm.getPackageInfo(pkg, 0).lastUpdateTime; } catch (PackageManager.NameNotFoundException e) { continue; }
            CachedIcon ci = iconCache.get(cn);
            if (ci == null || ci.updated != updated) ci = safeIcon(pm, ri, updated);
            fresh.put(cn, ci);
            HoneycombView.App app = new HoneycombView.App(safeLabel(pm, ri), cn, ci.mono, ci.color);
            (pinned.contains(pkg) ? first : rest).add(app);
        }
        iconCache.clear();
        iconCache.putAll(fresh);
        java.text.Collator collator = java.text.Collator.getInstance();
        rest.sort((a, b) -> collator.compare(a.label, b.label));
        first.sort((a, b) -> pinned.indexOf(a.pkg) - pinned.indexOf(b.pkg));
        first.addAll(rest);
        return first;
    }

    private CachedIcon safeIcon(PackageManager pm, ResolveInfo ri, long updated) {
        String pkg = ri.activityInfo.packageName;
        try {
            return renderIcon(pkg, ri.loadIcon(pm), updated);
        } catch (Exception | OutOfMemoryError | StackOverflowError e) {
            Log.w(TAG, "icon failed: " + pkg, e);
            Bitmap color = HoneycombView.circleIcon(pm.getDefaultActivityIcon(), HoneycombView.ICON_PX);
            return new CachedIcon(updated, HoneycombView.grayscale(color), color);
        }
    }

    private static String safeLabel(PackageManager pm, ResolveInfo ri) {
        try { return ri.loadLabel(pm).toString(); } catch (Exception e) { return ri.activityInfo.packageName; }
    }

    private CachedIcon renderIcon(String pkg, android.graphics.drawable.Drawable icon, long updated) {
        int px = HoneycombView.ICON_PX;
        Bitmap color = BROWSER.equals(pkg)
                ? HoneycombView.monoIcon(null, getDrawable(GLYPHS.get(BROWSER)), px, Ui.PRIMARY, Ui.ON_PRIMARY)
                : HoneycombView.circleIcon(icon, px);
        if (GEMINI.equals(pkg)) return new CachedIcon(updated, color, color);
        Integer res = GLYPHS.get(pkg);
        boolean hasMono = icon instanceof android.graphics.drawable.AdaptiveIconDrawable
                && ((android.graphics.drawable.AdaptiveIconDrawable) icon).getMonochrome() != null;
        android.graphics.drawable.Drawable glyph = res != null && (BROWSER.equals(pkg) || !hasMono) ? getDrawable(res) : null;
        Bitmap mono = HoneycombView.monoIcon(icon, glyph, px);
        if (mono == null) mono = HoneycombView.grayscale(color);
        return new CachedIcon(updated, mono, color);
    }

    private void openNowPlaying() {
        startActivity(new Intent(this, NowPlayingActivity.class));
        overridePendingTransition(R.anim.m3_up_in, R.anim.m3_hold);
    }

    private void openNotices() {
        startActivity(new Intent(this, NotificationsActivity.class));
        overridePendingTransition(R.anim.m3_up_in, R.anim.m3_hold);
    }

    private void openRecents() {
        resetWatchFacePull(false);
        LockService.openRecents();
    }

    private void openControlCenter() {
        startActivity(new Intent(this, ControlCenterActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
        overridePendingTransition(R.anim.m3_down_in, R.anim.m3_hold);
    }

    private void launch(String pkg) {
        if (openCompact(pkg)) return;
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) {
            startActivity(i);
        }
    }

    private void launch(ComponentName component) {
        if (component == null || openCompact(component.getPackageName())) return;
        startSafely(Intent.makeMainActivity(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    }

    private void startSafely(Intent i) {
        try { startActivity(i); } catch (Exception ignored) {}
    }

    private void setObsidianWallpaperOnce() {
        final android.content.SharedPreferences prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        if (prefs.getBoolean("v96BlackWallpaperSet", false)) return;
        new Thread(() -> {
            try {
                Bitmap bg = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
                bg.eraseColor(Ui.BG);
                WallpaperManager.getInstance(this).setBitmap(bg, null, true,
                        WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                prefs.edit().putBoolean("v96BlackWallpaperSet", true).apply();
            } catch (Exception ignored) {}
        }, "wallpaper").start();
    }
}
