package com.charm.launcher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.TextView;
import android.graphics.Rect;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Global controls for the R1 side button (F12) and scroll wheel.
 *
 * Wheel:  active audio from any app -> volume, even over the launcher
 *         idle launcher -> passed through to the launcher's own screens
 *         recent apps        -> steps between the app cards
 *         anything else      -> a synthetic swipe (the only generic way to scroll another app)
 * Button: hold -> Gemini; 1 press -> the launcher screen's own action (open app, play/pause),
 *         sleep on the watch face, Home elsewhere; with the shade open over the launcher, close the shade;
 *         2 presses -> Control Center; 3 presses -> Back.
 *         While an alarm or timer rings, any press snoozes or stops it instead.
 */
public class LockService extends AccessibilityService {
    private static final String TAG = "CharmKeys";
    private static final long HOLD_MS = 250L;
    private static final long MULTI_TAP_MS = 240L;
    // One detent = a slow drag of 15% of the screen that rests before lifting, so the target
    // scrolls by the drag distance instead of flinging.
    private static final float SCROLL_STEP = 0.15f;
    private static final long SCROLL_MOVE_MS = 220L;
    private static final long SCROLL_HOLD_MS = 60L;
    private static final int SCROLL_MAX_MERGED = 4;
    private static final String SYSTEM_UI = "com.android.systemui";
    /** Android's own launcher: only ever in front as the recent-apps screen. */
    private static final String RECENTS = "com.android.launcher3";
    private static final long RECENTS_SETTLE_MS = 300L;
    private static final long RECENTS_RETRY_MS = 550L;
    private static final long RECENTS_SWIPE_MS = 160L;
    private static final String GEMINI = "com.google.android.apps.bard";
    /** The Google app hosts Gemini's screens. */
    private static final String GEMINI_HOST = "com.google.android.googlequicksearchbox";
    /** LineageOS Aperture camera: single PTT snaps shutter, wheel zooms viewfinder, double-tap exits Home. */
    private static final String CAMERA = "org.lineageos.aperture";
    /** LineageOS Glimpse gallery: wheel pages horizontally in full-screen photo viewer, scrolls vertically in grid. */
    private static final String GLIMPSE = "org.lineageos.glimpse";
    /** A cold start on a slow connection has taken about 6 s. */
    private static final long LIVE_WAIT_MS = 20_000L;
    private static final long MESSAGE_MS = 5000L;
    /** Apps that read the wheel themselves; they get its raw key events. */
    private static final Set<String> WHEEL_APPS = new HashSet<>(Arrays.asList("com.github.itskenny0.r1ha"));
    /**
     * Landscape-friendly apps where 640x480 landscape genuinely improves the UI (widescreen video,
     * landscape photos, wide web pages, week-view calendar). Everywhere else stays portrait-locked
     * so the accelerometer remains idle for battery.
     */
    private static final Set<String> ROTATE_APPS = new HashSet<>(Arrays.asList(
            "com.google.android.youtube",
            "org.lineageos.glimpse",
            "org.lineageos.jelly",
            "org.lineageos.etar",
            "org.videolan.vlc"));

    /** A launcher screen that wants single presses while it is in front (open focused app, play/pause). */
    interface PressTarget {
        /** Return false to fall back: sleep on the watch face, Home elsewhere. */
        boolean onPress();
    }

    /** Arms the 700 ms camera shutter guard when launching Camera directly from the launcher. */
    static void markCameraLaunching() {
        LockService s = instance;
        if (s != null) s.cameraEnteredMs = SystemClock.uptimeMillis();
    }

    static volatile PressTarget pressTarget;
    private static volatile LockService instance;
    /** Set only while the watch face is resumed; runs on the main thread when the service starts or stops. */
    static volatile Runnable observer;
    /** Android ignores a remove and re-add of the service that it sees as one change. */
    private static final long REENABLE_GAP_MS = 700L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> imePackages = new HashSet<>();
    private volatile String foregroundPkg = "";
    private volatile boolean systemUiOnTop = false;
    /** Detents not yet scrolled; positive = down. Touched only on the main thread. */
    private int pendingDetents = 0;
    private boolean scrollInFlight = false;
    /** The app the pending detents were meant for. */
    private String scrollPkg = "";
    private boolean recentsSwiping = false;
    private boolean cameraZooming = false;
    private boolean pagerSwiping = false;
    private SensorManager sensorManager = null;
    private boolean accelListening = false;
    private int appliedRotation = Surface.ROTATION_0;
    private int pendingRotation = -1;
    private long pendingRotationSinceMs = 0L;
    private static final long ROTATE_HOLD_MS = 320L;

    private final SensorEventListener accelListener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent event) { onAccelSample(event.values); }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { stopLiveWait(); stopAccelRotate(); }
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) syncAutoRotate(foregroundPkg);
        }
    };
    private boolean screenReceiverRegistered = false;
    private int centerTries = 0, emptyChecks = 0;
    private int tapCount = 0;
    private boolean f12Held = false;
    private boolean f12StartedInCamera = false;
    private long cameraEnteredMs = 0L;
    private long recentsEnteredMs = 0L;
    private Runnable holdLaunch = null;
    private Runnable tapCommit = null;
    private WindowManager wm = null;
    private View scrollBar = null;
    private Runnable hideScrollBar = null;

    /** Turns the screen off. Returns false if the accessibility service is not running. */
    static boolean sleepNow() {
        LockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    /** Opens the recent-apps screen. Returns false if the accessibility service is not running. */
    static boolean openRecents() {
        LockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    static boolean isRunning() { return instance != null; }

    private static void changed() {
        Runnable r = observer;
        if (r != null) r.run();
    }

    /**
     * Turns this service on in Android's accessibility settings, keeping any other services. One that is listed but
     * not running is taken out first, so Android starts it afresh. Main thread. Returns false without
     * WRITE_SECURE_SETTINGS, which only adb can grant (r1_battery.sh grant).
     */
    static boolean turnOn(Context context) {
        final Context c = context.getApplicationContext();
        if (c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false;
        try {
            setListed(c, false);
            // Always after the gap, so a second press can't put it back early.
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { setListed(c, true); } catch (Exception e) { Log.w(TAG, "could not turn the service on", e); }
            }, REENABLE_GAP_MS);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "could not turn the service on", e);
            return false;
        }
    }

    /** Adds this service to, or takes it out of, the enabled accessibility services. */
    private static void setListed(Context c, boolean on) {
        ContentResolver cr = c.getContentResolver();
        ComponentName me = new ComponentName(c, LockService.class);
        String now = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        StringBuilder list = new StringBuilder();
        boolean listed = false;
        for (String s : (now == null ? "" : now).split(":")) {
            if (s.isEmpty()) continue;
            if (me.equals(ComponentName.unflattenFromString(s))) { listed = true; continue; }
            list.append(list.length() == 0 ? "" : ":").append(s);
        }
        if (on) list.append(list.length() == 0 ? "" : ":").append(me.flattenToString());
        if (on != listed) Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.toString());
        if (on) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.i(TAG, "service connected");
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        sensorManager = getSystemService(SensorManager.class);
        if (!screenReceiverRegistered) {
            IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            sf.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenReceiver, sf);
            screenReceiverRegistered = true;
        }
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) {
            for (InputMethodInfo info : imm.getInputMethodList()) imePackages.add(info.getPackageName());
        }
        // No window event arrives until something changes, so start from whatever is on screen now.
        String pkg = activeWindowPackage();
        if (pkg != null && !imePackages.contains(pkg) && !SYSTEM_UI.equals(pkg)) {
            foregroundPkg = pkg;
            syncAutoRotate(pkg);
        }
        changed();
    }

    private String activeWindowPackage() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            CharSequence p = root == null ? null : root.getPackageName();
            return p == null ? null : p.toString();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        restoreAutoRotate();
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
            screenReceiverRegistered = false;
        }
        stopLiveWait();
        hideMessage();
        changed();
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        systemUiOnTop = SYSTEM_UI.equals(p);
        // Windows that pop up over an app don't change which app is in front:
        // a keyboard, the system volume / shade UI, or this service's own scroll indicator.
        if (imePackages.contains(p) || SYSTEM_UI.equals(p)) return;
        if (getPackageName().equals(p)) {
            CharSequence cls = event.getClassName();
            if (cls == null || !cls.toString().startsWith(getPackageName() + ".")) return;
        }
        boolean wasCamera = CAMERA.equals(foregroundPkg);
        boolean wasRecents = RECENTS.equals(foregroundPkg);
        foregroundPkg = p;
        if (CAMERA.equals(p) && !wasCamera) cameraEnteredMs = SystemClock.uptimeMillis();
        if (RECENTS.equals(p) && !wasRecents) recentsEnteredMs = SystemClock.uptimeMillis();
        syncAutoRotate(p);
        handler.removeCallbacks(centerRecents);
        if (RECENTS.equals(p)) centerRecentsSoon();
    }

    /**
     * Hardware accelerometer auto-rotator for landscape-friendly apps.
     * On the Rabbit R1 GSI, MTK's DEVICE_ORIENTATION sensor (type 27) never emits events, so
     * Android's built-in WindowOrientationListener stays stuck at sensor=-1. Reading the live
     * TYPE_ACCELEROMETER directly and driving USER_ROTATION gives smooth portrait <-> landscape
     * auto-rotate in ROTATE_APPS while keeping the sensor completely off everywhere else.
     */
    private void syncAutoRotate(String pkg) {
        if (!Settings.System.canWrite(this)) return;
        boolean wantRotate = ROTATE_APPS.contains(pkg);
        PowerManager pm = getSystemService(PowerManager.class);
        boolean screenOn = pm == null || pm.isInteractive();
        if (wantRotate && screenOn) {
            startAccelRotate();
        } else {
            restoreAutoRotate();
        }
    }

    private void startAccelRotate() {
        if (accelListening || sensorManager == null) return;
        Sensor accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) return;
        pendingRotation = -1;
        pendingRotationSinceMs = 0L;
        try {
            appliedRotation = Settings.System.getInt(getContentResolver(), Settings.System.USER_ROTATION, Surface.ROTATION_0);
        } catch (Exception ignored) {
            appliedRotation = Surface.ROTATION_0;
        }
        accelListening = sensorManager.registerListener(accelListener, accel, SensorManager.SENSOR_DELAY_UI);
    }

    private void stopAccelRotate() {
        if (!accelListening || sensorManager == null) return;
        sensorManager.unregisterListener(accelListener);
        accelListening = false;
        pendingRotation = -1;
    }

    private void onAccelSample(float[] v) {
        if (v == null || v.length < 3 || !accelListening) return;
        float ax = v[0], ay = v[1], az = v[2];
        // Ignore when device is held nearly flat (prevents erratic flips on a desk).
        if (Math.abs(az) > 7.8f) { pendingRotation = -1; return; }
        int candidate = -1;
        if (ax > 6.2f && ax > Math.abs(ay) * 1.35f) candidate = Surface.ROTATION_90;
        else if (ax < -6.2f && -ax > Math.abs(ay) * 1.35f) candidate = Surface.ROTATION_270;
        else if (ay > 6.2f && ay > Math.abs(ax) * 1.35f) candidate = Surface.ROTATION_0;
        if (candidate < 0 || candidate == appliedRotation) {
            pendingRotation = -1;
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (candidate != pendingRotation) {
            pendingRotation = candidate;
            pendingRotationSinceMs = now;
            return;
        }
        if (now - pendingRotationSinceMs >= ROTATE_HOLD_MS) {
            pendingRotation = -1;
            applyUserRotation(candidate);
        }
    }

    private void applyUserRotation(int rot) {
        if (!Settings.System.canWrite(this)) return;
        appliedRotation = rot;
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, rot);
        } catch (Exception ignored) {}
    }

    private void restoreAutoRotate() {
        stopAccelRotate();
        if (!Settings.System.canWrite(this)) return;
        if (appliedRotation != Surface.ROTATION_0) {
            applyUserRotation(Surface.ROTATION_0);
        } else {
            try {
                if (Settings.System.getInt(getContentResolver(), Settings.System.USER_ROTATION, 0) != 0) {
                    Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, 0);
                }
            } catch (Exception ignored) {}
        }
    }

    @Override public void onInterrupt() {}

    // A registered PressTarget means a launcher screen is resumed, even if no window event said so.
    private boolean launcherInFront() { return getPackageName().equals(foregroundPkg) || pressTarget != null; }

    /** The shade has input focus and the lock screen isn't up. Asks Android directly: no window event may have said so. */
    private boolean shadeOpen() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        return (km == null || !km.isKeyguardLocked()) && SYSTEM_UI.equals(activeWindowPackage());
    }

    /** Shade or keyguard showing: a synthetic swipe would drag them around, so leave the wheel alone. */
    private boolean scrollBlocked() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) return true;
        // The volume panel is systemui too but never takes focus; if it was the last window
        // event, the app underneath is still the active window, so the flag is stale.
        if (systemUiOnTop) {
            String active = activeWindowPackage();
            if (active != null && !SYSTEM_UI.equals(active)) systemUiOnTop = false;
        }
        return systemUiOnTop;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "key " + e + " fg=" + foregroundPkg);
        int dir = Wheel.direction(e);
        boolean up = dir < 0;
        if (dir != 0) {
            // Keep the up event with the original down, including across playback transitions.
            int slot = up ? 0 : 1;
            if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0)
                return wheelConsumed[slot];
            wheelConsumed[slot] = routeWheel(up);
            return wheelConsumed[slot];
        }
        if (code != KeyEvent.KEYCODE_F12) return super.onKeyEvent(e);
        if (e.getRepeatCount() > 0) return true;

        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (tapCommit != null) { handler.removeCallbacks(tapCommit); tapCommit = null; }
            f12Held = false;
            if (tapCount == 0) {
                f12StartedInCamera = cameraInFront() && (SystemClock.uptimeMillis() - cameraEnteredMs >= 700L);
            }
            // The press moves on to something else: drop queued scrolling and a Live launch still waiting for its button.
            pendingDetents = 0;
            stopLiveWait();
            hideMessage();
            holdLaunch = () -> { f12Held = true; tapCount = 0; Haptics.play(this, "ptt_start"); openGeminiLive(); };
            handler.postDelayed(holdLaunch, HOLD_MS);
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (holdLaunch != null) { handler.removeCallbacks(holdLaunch); holdLaunch = null; }
            if (f12Held) { f12Held = false; return true; }
            tapCount++;
            if (tapCount >= 3) {
                tapCount = 0;
                if (silenceAlarm()) return true;
                Haptics.play(this, "tick");
                performGlobalAction(GLOBAL_ACTION_BACK);
            } else {
                final int taps = tapCount;
                final boolean allowShutter = f12StartedInCamera;
                tapCommit = () -> {
                    tapCount = 0;
                    tapCommit = null;
                    if (silenceAlarm()) return;
                    if (taps == 1) singlePress(allowShutter);
                    else if (cameraInFront()) { Haptics.play(this, "tick"); performGlobalAction(GLOBAL_ACTION_HOME); }
                    else { Haptics.play(this, "confirm"); openControlCenter(); }
                };
                handler.postDelayed(tapCommit, MULTI_TAP_MS);
            }
            return true;
        }
        return true;
    }

    /**
     * Opened from the watch face, recents starts on an empty page (the launcher's own, hidden task) with the
     * newest app almost off the left edge. Bring that card to the middle, ready to swipe up. Runs only while
     * recents is in front and the screen is on.
     */
    private final Runnable centerRecents = new Runnable() {
        @Override public void run() {
            PowerManager pm = getSystemService(PowerManager.class);
            if (!RECENTS.equals(foregroundPkg) || pm == null || !pm.isInteractive()) return;
            boolean middle = recentsCard(0), older = recentsCard(-1);
            // A swipe during the opening animation is ignored, so try a few times.
            if (middle) centerTries = 0;
            else if (older && centerTries-- > 0) scrollRecents(true);
            // Closing the last app leaves an empty screen and sends no event: go back to the watch face.
            boolean empty = !middle && !older && !recentsCard(1) && recentsRoot() != null;
            emptyChecks = empty ? emptyChecks + 1 : 0;
            if (emptyChecks >= 2) performGlobalAction(GLOBAL_ACTION_HOME);
            else handler.postDelayed(this, RECENTS_RETRY_MS);
        }
    };

    private void centerRecentsSoon() {
        centerTries = 4;
        emptyChecks = 0;
        handler.removeCallbacks(centerRecents);
        handler.postDelayed(centerRecents, RECENTS_SETTLE_MS);
    }

    /** Wheel down: older app. Wheel up: newer app, returning Home from the newest card (after 450 ms guard). */
    private void stepRecents(boolean older) {
        if (!older && !recentsCard(1)) {
            if (SystemClock.uptimeMillis() - recentsEnteredMs >= 450L) {
                Haptics.play(this, "tick");
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
            return;
        }
        if (!recentsCard(older ? -1 : 1) || !scrollRecents(older)) return;
        Haptics.play(this, "detent");
        centerRecentsSoon();  // in case the swipe still left the empty page in the middle
    }

    /** Opens the centered app card in Android's real Recents screen on single button press. */
    private boolean openCenteredRecentsCard() {
        AccessibilityNodeInfo root = recentsRoot();
        if (root == null) return false;
        int w = getResources().getDisplayMetrics().widthPixels;
        Rect r = new Rect();
        for (AccessibilityNodeInfo card : root.findAccessibilityNodeInfosByViewId(RECENTS + ":id/task")) {
            if (!card.isVisibleToUser()) continue;
            card.getBoundsInScreen(r);
            if (Math.abs(r.centerX() - w / 2) <= w / 4) {
                if (card.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                if (!r.isEmpty()) {
                    Path tap = new Path();
                    tap.moveTo(r.exactCenterX(), r.exactCenterY());
                    return dispatchGesture(new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(tap, 0L, 35L)).build(), null, null);
                }
            }
        }
        return false;
    }

    /** Is an app card in the middle (0), to its left (-1, older) or to its right (1, newer)? */
    private boolean recentsCard(int side) {
        AccessibilityNodeInfo root = recentsRoot();
        if (root == null) return false;
        int w = getResources().getDisplayMetrics().widthPixels;
        Rect r = new Rect();
        for (AccessibilityNodeInfo card : root.findAccessibilityNodeInfosByViewId(RECENTS + ":id/task")) {
            if (!card.isVisibleToUser()) continue;  // the launcher's own hidden task, or a card further away
            card.getBoundsInScreen(r);
            int off = r.centerX() - w / 2;
            if ((Math.abs(off) <= w / 4 ? 0 : off < 0 ? -1 : 1) == side) return true;
        }
        return false;
    }

    /**
     * One card along, by a sideways swipe: the recents list offers accessibility scroll actions but refuses them.
     * Steps that arrive during a swipe are dropped, so a fast spin can't run past the newest card.
     */
    private boolean scrollRecents(boolean older) {
        if (recentsSwiping) return false;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float y = dm.heightPixels * 0.5f, left = dm.widthPixels * 0.3f, right = dm.widthPixels * 0.7f;
        Path p = new Path();
        p.moveTo(older ? left : right, y);
        p.lineTo(older ? right : left, y);
        GestureResultCallback done = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { recentsSwiping = false; }
            @Override public void onCancelled(GestureDescription g) { recentsSwiping = false; }
        };
        final GestureDescription.StrokeDescription drag =
                new GestureDescription.StrokeDescription(p, 0L, RECENTS_SWIPE_MS, true);
        Path rest = new Path();
        rest.moveTo(older ? right : left, y);
        // Rest before lifting: a fling would skip past a card.
        final GestureDescription.StrokeDescription hold = drag.continueStroke(rest, 0L, SCROLL_HOLD_MS, false);
        GestureResultCallback afterDrag = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
                recentsSwiping = dispatchGesture(new GestureDescription.Builder().addStroke(hold).build(), done, null);
            }
            @Override public void onCancelled(GestureDescription g) { recentsSwiping = false; }
        };
        recentsSwiping = dispatchGesture(new GestureDescription.Builder().addStroke(drag).build(), afterDrag, null);
        return recentsSwiping;
    }

    private AccessibilityNodeInfo recentsRoot() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            return root != null && root.getPackageName() != null && RECENTS.contentEquals(root.getPackageName()) ? root : null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean silenceAlarm() {
        if (!MediaListener.silenceAlarm()) return false;
        Haptics.play(this, "confirm");
        return true;
    }

    private boolean cameraInFront() {
        if (launcherInFront() || shadeOpen()) return false;
        return CAMERA.equals(foregroundPkg) || CAMERA.equals(activeWindowPackage());
    }

    /** Triggers Aperture's visible shutter button (photo shot or video start/stop). */
    private boolean triggerCameraShutter() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(CAMERA + ":id/shutterButton");
            if (nodes != null) {
                for (AccessibilityNodeInfo btn : nodes) {
                    if (btn == null || !btn.isVisibleToUser() || !btn.isEnabled()) continue;
                    if (btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        Haptics.play(this, "confirm");
                        return true;
                    }
                    Rect r = new Rect();
                    btn.getBoundsInScreen(r);
                    if (!r.isEmpty()) {
                        Path tap = new Path();
                        tap.moveTo(r.exactCenterX(), r.exactCenterY());
                        dispatchGesture(new GestureDescription.Builder()
                                .addStroke(new GestureDescription.StrokeDescription(tap, 0L, 35L)).build(), null, null);
                        Haptics.play(this, "confirm");
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "camera shutter failed", e);
        }
        return false;
    }

    private void singlePress(boolean allowShutter) {
        if (allowShutter && cameraInFront() && triggerCameraShutter()) return;
        Haptics.play(this, "tick");
        if (RECENTS.equals(foregroundPkg) && openCenteredRecentsCard()) return;
        // The launcher stays resumed under the shade, so its own action would hit a screen the user can't see.
        if (launcherInFront() && shadeOpen()) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            // A dialog opened from the shade (Internet, for one) is Android's too but stays up: Back closes it.
            handler.postDelayed(() -> { if (launcherInFront() && shadeOpen()) performGlobalAction(GLOBAL_ACTION_BACK); }, 500L);
            return;
        }
        PressTarget target = pressTarget;
        if (launcherInFront() && target != null && target.onPress()) return;
        if (launcherInFront() && MainActivity.isWatchFaceInFront()) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    private final boolean[] wheelConsumed = new boolean[2];

    private boolean routeWheel(boolean up) {
        WheelPolicy.Route audio = audioRoute();
        if (audio != WheelPolicy.Route.NAVIGATE) {
            pendingDetents = 0;
            AudioManager am = getSystemService(AudioManager.class);
            if (am != null) {
                int stream = audio == WheelPolicy.Route.VOICE ? AudioManager.STREAM_VOICE_CALL
                        : AudioManager.STREAM_MUSIC;
                am.adjustStreamVolume(stream, up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI);
                Haptics.play(this, "detent");
            }
            return true;
        }
        if (launcherInFront() || WHEEL_APPS.contains(foregroundPkg) || scrollBlocked()) return false;
        if (RECENTS.equals(foregroundPkg)) stepRecents(!up);
        else if (CAMERA.equals(foregroundPkg) && zoomCamera(up)) { /* handled */ }
        else if (GLIMPSE.equals(foregroundPkg) && stepGlimpsePhoto(!up)) { /* handled */ }
        else injectScroll(!up);
        return true;
    }

    // Query the output at each detent. A stale, paused or buffering session is not proof of audio.
    private WheelPolicy.Route audioRoute() {
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return WheelPolicy.Route.NAVIGATE;
        boolean music = false, voice = false, communication = false;
        try {
            music = am.isMusicActive();
            int mode = am.getMode();
            communication = mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL;
            if (!music || communication) {
                for (android.media.AudioPlaybackConfiguration player : am.getActivePlaybackConfigurations()) {
                    switch (player.getAudioAttributes().getUsage()) {
                        case android.media.AudioAttributes.USAGE_MEDIA:
                        case android.media.AudioAttributes.USAGE_GAME:
                        case android.media.AudioAttributes.USAGE_ASSISTANT:
                        case android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE:
                            music = true;
                            break;
                        case android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION:
                            voice = true;
                            break;
                        default: break; // alerts and UI clicks must not capture the wheel
                    }
                }
            }
        } catch (RuntimeException unavailable) { /* retain the stream state if player details are restricted */ }
        return WheelPolicy.route(music, voice, communication, geminiLiveActive());
    }

    /** True while Gemini is in front and actively recording (Live voice session or voice dictation). */
    private boolean geminiLiveActive() {
        if (!GEMINI_HOST.equals(foregroundPkg) && !GEMINI.equals(foregroundPkg)) return false;
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return false;
        try {
            if (am.getMode() == AudioManager.MODE_IN_COMMUNICATION) return true;
            return !am.getActiveRecordingConfigurations().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Pinch-zooms Aperture's live viewfinder with the scroll wheel (up = zoom in, down = zoom out).
     * Returns false when the viewfinder isn't visible (e.g. Aperture Settings), falling back to vertical scroll.
     */
    private boolean zoomCamera(boolean zoomIn) {
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Exception e) { return false; }
        if (root == null) return false;
        List<AccessibilityNodeInfo> vfs = root.findAccessibilityNodeInfosByViewId(CAMERA + ":id/viewFinder");
        if (vfs == null || vfs.isEmpty()) return false;
        Rect vf = new Rect();
        boolean visible = false;
        for (AccessibilityNodeInfo n : vfs) {
            if (n != null && n.isVisibleToUser()) {
                n.getBoundsInScreen(vf);
                if (vf.width() > 120 && vf.height() > 120) { visible = true; break; }
            }
        }
        if (!visible) return false;
        if (cameraZooming) return true;
        float cx = vf.exactCenterX();
        float cy = vf.exactCenterY();
        // CameraX PreviewView doubles pinch scale deltas (scaleFactor = 1 + (f - 1) * 2), and
        // ScaleGestureDetector consumes ~18px spanSlop before onScaleBegin. Keeping both fingers
        // well above minSpan and moving ~24px/finger yields ~1.25x incremental steps (6-7 detents
        // across the R1's 1.0x-4.0x zoom range instead of jumping straight from 1x to 4x).
        float d = getResources().getDisplayMetrics().density;
        float innerHalf = Math.min(vf.width() * 0.24f, 118f * d);
        float stepHalf = Math.max(20f, Math.min(vf.width() * 0.052f, 25f * d));
        float outerHalf = Math.min(vf.width() * 0.44f, innerHalf + stepHalf);
        float startOff = zoomIn ? innerHalf : outerHalf;
        float endOff = zoomIn ? outerHalf : innerHalf;
        Path p1 = new Path();
        p1.moveTo(cx - startOff, cy);
        p1.lineTo(cx - endOff, cy);
        Path p2 = new Path();
        p2.moveTo(cx + startOff, cy);
        p2.lineTo(cx + endOff, cy);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p1, 0L, 100L))
                .addStroke(new GestureDescription.StrokeDescription(p2, 0L, 100L))
                .build();
        GestureResultCallback cb = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { cameraZooming = false; }
            @Override public void onCancelled(GestureDescription d) { cameraZooming = false; }
        };
        cameraZooming = dispatchGesture(g, cb, null);
        if (cameraZooming) Haptics.play(this, "detent");
        return true;
    }

    /**
     * In Glimpse's full-screen photo viewer (horizontal ViewPager), steps next/previous photo on wheel.
     * Returns false in the Reels/Albums thumbnail grid or Settings so normal vertical scrolling runs.
     */
    private boolean stepGlimpsePhoto(boolean next) {
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Exception e) { return false; }
        if (root == null) return false;
        // Grid tabs always host childNavHostFragment / albumsFragment; full-screen viewer hides them and hosts ViewPager.
        List<AccessibilityNodeInfo> gridNav = root.findAccessibilityNodeInfosByViewId(GLIMPSE + ":id/childNavHostFragment");
        if (gridNav != null && !gridNav.isEmpty()) return false;
        if (!hasViewPager(root, 0)) return false;
        if (pagerSwiping) return true;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float y = dm.heightPixels * 0.5f;
        float left = dm.widthPixels * 0.22f;
        float right = dm.widthPixels * 0.78f;
        Path p = new Path();
        p.moveTo(next ? right : left, y);
        p.lineTo(next ? left : right, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0L, 140L))
                .build();
        GestureResultCallback cb = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { pagerSwiping = false; }
            @Override public void onCancelled(GestureDescription d) { pagerSwiping = false; }
        };
        pagerSwiping = dispatchGesture(g, cb, null);
        if (pagerSwiping) Haptics.play(this, "detent");
        return true;
    }

    private static boolean hasViewPager(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 24) return false;
        CharSequence cls = n.getClassName();
        if (cls != null && cls.toString().contains("ViewPager")) return true;
        CharSequence id = n.getViewIdResourceName();
        if (id != null && id.toString().toLowerCase(java.util.Locale.ROOT).contains("viewpager")) return true;
        for (int i = 0; i < n.getChildCount(); i++) {
            if (hasViewPager(n.getChild(i), depth + 1)) return true;
        }
        return false;
    }

    /** Top Y pixel of a visible soft keyboard (IME) window, or -1 if no keyboard is showing. */
    private int imeTopPx() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return -1;
            Rect r = new Rect();
            int bestTop = -1;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                w.getBoundsInScreen(r);
                if (r.height() > 60 && (bestTop < 0 || r.top < bestTop)) bestTop = r.top;
            }
            return bestTop;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Queues one detent; fast spins merge into the next stroke instead of cancelling the running one. */
    private void injectScroll(boolean scrollDown) {
        if (!foregroundPkg.equals(scrollPkg)) pendingDetents = 0;
        scrollPkg = foregroundPkg;
        pendingDetents += scrollDown ? 1 : -1;
        if (!scrollInFlight) dispatchNextScroll();
        flashScrollIndicator();
    }

    private void dispatchNextScroll() {
        int n = Math.max(-SCROLL_MAX_MERGED, Math.min(SCROLL_MAX_MERGED, pendingDetents));
        pendingDetents = 0;
        // Detents queued behind a running stroke must not land on whatever came to the front meanwhile.
        if (n != 0 && (!foregroundPkg.equals(scrollPkg) || launcherInFront() || scrollBlocked()
                || audioRoute() != WheelPolicy.Route.NAVIGATE)) n = 0;
        if (n == 0) { scrollInFlight = false; return; }
        int steps = Math.abs(n);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int imeTop = imeTopPx();
        float x = dm.widthPixels * 0.5f;
        float topBound = dm.heightPixels * 0.14f;
        float bottomBound = imeTop > 0 ? Math.min(dm.heightPixels * 0.90f, imeTop - 24f) : dm.heightPixels * 0.90f;
        if (bottomBound - topBound < 72f) { scrollInFlight = false; return; }
        float maxHalf = (bottomBound - topBound) * 0.45f;
        float half = Math.min(maxHalf, dm.heightPixels * SCROLL_STEP * steps * 0.5f);
        float mid = imeTop > 0 ? (topBound + bottomBound) * 0.5f : dm.heightPixels * 0.5f;
        // Scrolling down drags the content up.
        float startY = n > 0 ? mid + half : mid - half;
        float endY = n > 0 ? mid - half : mid + half;
        Path move = new Path();
        move.moveTo(x, startY);
        move.lineTo(x, endY);
        final GestureDescription.StrokeDescription drag = new GestureDescription.StrokeDescription(
                move, 0L, SCROLL_MOVE_MS + (steps - 1) * (SCROLL_MOVE_MS / 2), true);
        Path rest = new Path();
        rest.moveTo(x, endY);
        final GestureDescription.StrokeDescription hold = drag.continueStroke(rest, 0L, SCROLL_HOLD_MS, false);
        final GestureResultCallback next = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { dispatchNextScroll(); }
            @Override public void onCancelled(GestureDescription g) { dispatchNextScroll(); }
        };
        GestureResultCallback afterDrag = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
                if (!dispatchGesture(new GestureDescription.Builder().addStroke(hold).build(), next, null)) {
                    dispatchNextScroll();
                }
            }
            @Override public void onCancelled(GestureDescription g) { dispatchNextScroll(); }
        };
        scrollInFlight = dispatchGesture(new GestureDescription.Builder().addStroke(drag).build(), afterDrag, null);
        if (!scrollInFlight) pendingDetents = 0;
    }

    private void flashScrollIndicator() {
        if (wm == null) return;
        handler.post(() -> {
            if (scrollBar == null) {
                scrollBar = new View(this);
                scrollBar.setBackground(Ui.rounded(Ui.ACCENT, 3f));
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        6, 90, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
                lp.x = 6;
                try { wm.addView(scrollBar, lp); } catch (Exception ignored) {}
            } else {
                scrollBar.setVisibility(View.VISIBLE);
            }
            if (hideScrollBar != null) handler.removeCallbacks(hideScrollBar);
            hideScrollBar = () -> { if (scrollBar != null) scrollBar.setVisibility(View.GONE); };
            handler.postDelayed(hideScrollBar, 450L);
        });
    }

    private void openControlCenter() {
        Intent i = new Intent(this, ControlCenterActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try { startActivity(i); } catch (Exception ignored) {}
    }

    /** Orb or side-button hold: open Gemini, show a subtle status pill, then press "Open Gemini Live". */
    static boolean openGeminiLive() {
        LockService s = instance;
        if (s == null) return false;
        s.stopLiveWait();
        s.hideMessage();
        s.liveDeadline = SystemClock.uptimeMillis() + LIVE_WAIT_MS;
        s.geminiSeen = false;
        s.keepScreenOn();
        s.showLiveStatus();
        if (!s.launchGemini()) {
            s.stopLiveWait();
            return false;
        }
        s.handler.postDelayed(s.liveTry, 175L);
        return true;
    }

    private long liveDeadline;
    private boolean geminiSeen;
    private final Runnable liveTry = new Runnable() {
        @Override public void run() {
            if (!keepTrying()) stopLiveWait();
        }

        private boolean keepTrying() {
            boolean gemini = GEMINI_HOST.equals(foregroundPkg) || GEMINI.equals(foregroundPkg);
            PowerManager pm = getSystemService(PowerManager.class);
            // The user left Gemini or the screen went off: stop, with nothing to report.
            if ((geminiSeen && !gemini) || pm == null || !pm.isInteractive()) return false;
            geminiSeen |= gemini;
            if (pressLiveButton()) {
                // Android accepts the click before Gemini closes its editor and starts capture.
                liveClickedAt = SystemClock.uptimeMillis();
                handler.postDelayed(revealLive, 160L);
                return true;
            }
            // No button but the microphone is in use: Live (or dictation) is already running.
            AudioManager am = getSystemService(AudioManager.class);
            if (gemini && am != null && !am.getActiveRecordingConfigurations().isEmpty()) return false;
            if (android.os.SystemClock.uptimeMillis() < liveDeadline) { handler.postDelayed(this, SystemClock.uptimeMillis() < liveDeadline - LIVE_WAIT_MS + 2200L ? 100L : 300L); return true; }
            Log.w(TAG, "Gemini Live button not found, fg=" + foregroundPkg);
            Haptics.play(LockService.this, "confirm");
            showMessage(geminiSeen ? "Live didn't start\nTap Gemini's Live button" : "Gemini didn't open\nTry the orb again");
            return false;
        }
    };

    /** Invisible; holds the screen on during the wait, which can outlast the screen-off timer (15 s at its shortest). */
    private View screenKeeper;
    private LiveTransition liveStatus;
    private long liveClickedAt;
    private final Runnable revealLive = new Runnable() {
        @Override public void run() {
            long elapsed = SystemClock.uptimeMillis() - liveClickedAt;
            if (liveStatus == null || !isGemini(foregroundPkg)) { stopLiveWait(); return; }
            if (elapsed < 1700L && (elapsed < 450L || imeTopPx() > 0 || !geminiLiveActive())) {
                handler.postDelayed(this, 85L);
                return;
            }
            fadeStatus();
            stopLiveWait();
        }
    };

    private static boolean isGemini(String pkg) {
        return GEMINI_HOST.equals(pkg) || GEMINI.equals(pkg);
    }
    private final Runnable uncover = this::hideLiveStatus;

    private void stopLiveWait() {
        handler.removeCallbacks(liveTry);
        handler.removeCallbacks(revealLive);
        hideLiveStatus();
        if (screenKeeper == null) return;
        try { wm.removeView(screenKeeper); } catch (Exception ignored) {}
        screenKeeper = null;
    }

    // Cover only the short app/keyboard transition. No touch passes through to hidden UI.
    private void showLiveStatus() {
        if (wm == null) return;
        LiveTransition orb = new LiveTransition(this);
        orb.setBackgroundColor(android.graphics.Color.BLACK);
        orb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        orb.setOnClickListener(v -> stopLiveWait());
        WindowManager.LayoutParams lp = overlay(-1, -1);
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        lp.setFitInsetsTypes(0);
        lp.setTitle("Charm Live transition");
        try {
            wm.addView(orb, lp);
            liveStatus = orb;
            orb.begin();
            handler.postDelayed(uncover, 3500L);
        } catch (RuntimeException e) { hideLiveStatus(); }
    }

    private void fadeStatus() {
        LiveTransition orb = liveStatus;
        if (orb == null) return;
        liveStatus = null;
        handler.removeCallbacks(uncover);
        orb.setClickable(false);
        orb.animate().alpha(0f).setDuration(170L).withEndAction(() -> removeStatus(orb)).start();
    }

    private void removeStatus(LiveTransition orb) {
        orb.stop();
        try { wm.removeView(orb); } catch (RuntimeException ignored) {}
    }

    private void hideLiveStatus() {
        handler.removeCallbacks(uncover);
        if (liveStatus != null) removeStatus(liveStatus);
        liveStatus = null;
    }

    private void keepScreenOn() {
        if (wm == null) return;
        View v = new View(this);
        try { wm.addView(v, overlay(1, 1)); screenKeeper = v; } catch (Exception ignored) {}
    }

    /** Untouchable overlay that keeps the screen on while it is up. */
    private static WindowManager.LayoutParams overlay(int w, int h) {
        return new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
    }

    private TextView message;
    private final Runnable hideMessage = this::hideMessage;

    /**
     * A short message over whatever is in front. Not a Toast: Android drops those from a background app that has no
     * notification permission.
     */
    private void showMessage(String text) {
        hideMessage();
        if (wm == null) return;
        TextView t = Ui.text(this, text, 22f, Ui.BOLD, Ui.ON_AMBER);
        t.setPadding(28, 20, 28, 20);
        t.setLineSpacing(6f, 1f);
        t.setBackground(Ui.rounded(Ui.AMBER_TONAL, 28f));
        WindowManager.LayoutParams lp = overlay(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        try { wm.addView(t, lp); } catch (Exception e) { return; }
        message = t;
        handler.postDelayed(hideMessage, MESSAGE_MS);
    }

    private void hideMessage() {
        handler.removeCallbacks(hideMessage);
        if (message == null) return;
        try { wm.removeView(message); } catch (Exception ignored) {}
        message = null;
    }

    private boolean pressLiveButton() {
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Exception e) { return false; }
        if (root == null || root.getPackageName() == null
                || !isGemini(root.getPackageName().toString())) return false;
        AccessibilityNodeInfo live = findByDescription(root, "Open Gemini Live", 0);
        if (live == null || !live.isVisibleToUser() || !live.isEnabled()) return false;
        for (AccessibilityNodeInfo n = live; n != null; n = n.getParent()) {
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        Rect r = new Rect();
        live.getBoundsInScreen(r);
        if (r.isEmpty()) return false;
        hideLiveStatus();
        Path tap = new Path();
        tap.moveTo(r.exactCenterX(), r.exactCenterY());
        return dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(tap, 0, 60)).build(), null, null);
    }

    private static AccessibilityNodeInfo findByDescription(AccessibilityNodeInfo n, String desc, int depth) {
        if (n == null || depth > 40) return null;
        CharSequence d = n.getContentDescription();
        if (d != null && desc.contentEquals(d)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findByDescription(n.getChild(i), desc, depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private boolean launchGemini() {
        pauseMusicBriefly();
        Intent gemini = getPackageManager().getLaunchIntentForPackage(GEMINI);
        if (gemini != null) {
            gemini.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            try { startActivity(gemini); return true; } catch (Exception ignored) {}
        }
        return false;
    }

    private void pauseMusicBriefly() {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        final AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs).setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(c -> {}).build();
        am.requestAudioFocus(req);
        handler.postDelayed(() -> {
            try { am.abandonAudioFocusRequest(req); } catch (Exception ignored) {}
        }, 1200L);
    }
}
