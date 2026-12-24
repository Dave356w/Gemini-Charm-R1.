package com.charm.launcher;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Gemini Charm v9.0 Control Center — Pixel Quick Settings with Motion & Native Radio Drawers:
 * Smooth animated shape-morphing tiles, tactile spring press feedback, zero kiosk tutorial text,
 * and native in-Charm Bluetooth Audio & Wi-Fi sheets so routine checks stay inside Charm UI.
 */
public class ControlCenterActivity extends Activity implements LockService.PressTarget {
    private static final int[] TIMEOUTS_MS = {15_000, 30_000, 60_000, 120_000};

    private AudioManager am;
    private Level volume, brightness, selected;
    private TextView timeoutPillText, batteryText, accountSub;
    private BatteryGlyph batteryGlyph;
    private View wifiTile, btTile;
    private FrameLayout accountBadge;
    private ImageView accountIcon;
    private FrameLayout sheetScrim;
    private LinearLayout sheetCard;
    private ScrollView sheetScroll;
    private TextView sheetDoneBtn;
    private final List<TextView> sheetActionBtns = new ArrayList<>();
    private final List<Runnable> sheetActionRuns = new ArrayList<>();
    private int sheetFocus = 0;
    private String googleAccount = null;
    private boolean askedWriteSettings;
    private boolean tilesShownOnce;

    private final BroadcastReceiver radioReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refreshTiles(); }
    };
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateBattery(i); }
    };

    private final java.util.Set<Network> wifiNetworks = new java.util.HashSet<>();
    private ConnectivityManager.NetworkCallback wifiCallback;

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        am = getSystemService(AudioManager.class);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));

        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.sc(this, 24), Ui.sc(this, 20), Ui.sc(this, 24), Ui.sc(this, 24));
        root.setOnClickListener(v -> finish());
        Ui.noFocus(root);

        // Header: Sentence-case Controls + 44px timeout pill + vector battery
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = Ui.text(this, "Controls", Ui.sc(this, 26f), Ui.MEDIUM, Ui.TEXT);
        h.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 14), 0);
        h.setMinimumHeight(Ui.sc(this, 44));
        header.addView(h);
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout timeoutPill = new LinearLayout(this);
        timeoutPill.setOrientation(LinearLayout.HORIZONTAL);
        timeoutPill.setGravity(Gravity.CENTER_VERTICAL);
        timeoutPill.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 22f)));
        timeoutPill.setPadding(Ui.sc(this, 14), Ui.sc(this, 10), Ui.sc(this, 16), Ui.sc(this, 10));
        timeoutPill.setMinimumHeight(Ui.sc(this, 44));
        timeoutPill.addView(Ui.icon(this, R.drawable.ic_timer, Ui.TEXT_SUB, Ui.sc(this, 18)));
        timeoutPillText = Ui.text(this, shortTimeout(currentTimeout()), Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        timeoutPillText.setPadding(Ui.sc(this, 6), 0, 0, 0);
        timeoutPill.addView(timeoutPillText);
        timeoutPill.setOnClickListener(v -> { Haptics.play(this, "tick"); cycleTimeout(); });
        Ui.noFocus(timeoutPill);
        Ui.springTouch(timeoutPill);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.rightMargin = Ui.sc(this, 12);
        header.addView(timeoutPill, tlp);

        batteryGlyph = new BatteryGlyph(this);
        header.addView(batteryGlyph, new LinearLayout.LayoutParams(Ui.sc(this, 24), Ui.sc(this, 13)));
        batteryText = Ui.text(this, "", Ui.sc(this, 19f), Ui.MEDIUM, Ui.SECONDARY);
        batteryText.setPadding(Ui.sc(this, 6), 0, 0, 0);
        header.addView(batteryText);
        root.addView(header, new LinearLayout.LayoutParams(-1, Ui.sc(this, 48)));

        LinearLayout stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setClickable(true);
        Ui.noFocus(stack);

        // Row 1: Shape-Morphing Wi-Fi & Bluetooth tiles (open native in-Charm sheets!)
        LinearLayout radios = new LinearLayout(this);
        radios.setOrientation(LinearLayout.HORIZONTAL);
        wifiTile = quickTile(R.drawable.ic_wifi, "Wi-Fi", "", this::showWifiSheet);
        btTile = quickTile(R.drawable.ic_headphones, "Bluetooth", "", this::showBluetoothSheet);
        radios.addView(wifiTile, new LinearLayout.LayoutParams(0, Ui.sc(this, 114), 1f));
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(0, Ui.sc(this, 114), 1f);
        btlp.leftMargin = Ui.sc(this, 14);
        radios.addView(btTile, btlp);
        stack.addView(radios, new LinearLayout.LayoutParams(-1, -2));

        // Row 2 & 3: Chunky Full-Width Pixel Pill Sliders
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        volume = new Level(R.drawable.ic_speaker, "Volume", Ui.PRIMARY, Ui.ON_PRIMARY, Ui.SLIDER_IDLE, Ui.TEXT, max) {
            @Override int read() { return am.getStreamVolume(AudioManager.STREAM_MUSIC); }
            @Override int target(float f) { return Math.round(f * max); }
            @Override void write(int v) { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); }
            @Override void step(int dir) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir < 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
            }
        };
        brightness = new Level(R.drawable.ic_sun, "Brightness", Ui.AMBER_TONAL, Ui.ON_AMBER, Ui.SLIDER_IDLE, Ui.TEXT, 255) {
            @Override int read() {
                return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 100);
            }
            @Override int target(float f) { return Math.max(10, Math.round(f * 255)); }
            @Override boolean begin() {
                if (!canWriteSettings()) return false;
                manualBrightness();
                return true;
            }
            @Override void write(int v) {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, v);
            }
            @Override void step(int dir) {
                if (!canWriteSettings()) return;
                if (Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                    manualBrightness();
                }
                int cur = read();
                int next = Math.max(10, Math.min(255, cur - dir * 15));
                if (next != cur) write(next);
            }
        };

        LinearLayout.LayoutParams slp1 = new LinearLayout.LayoutParams(-1, Ui.sc(this, 70));
        slp1.topMargin = Ui.sc(this, 14);
        stack.addView(volume.slider, slp1);

        LinearLayout.LayoutParams slp2 = new LinearLayout.LayoutParams(-1, Ui.sc(this, 70));
        slp2.topMargin = Ui.sc(this, 12);
        stack.addView(brightness.slider, slp2);

        // Row 4: Utility Squircles (Camera + Sleep)
        LinearLayout utils = new LinearLayout(this);
        utils.setOrientation(LinearLayout.HORIZONTAL);
        View camTile = utilityTile(R.drawable.ic_camera, Ui.PRIMARY_CONTAINER, Ui.ON_PRIMARY_CONTAINER,
                "Camera", "Hold for selfie", () -> {
                    CameraLaunch.open(this, false);
                    finish();
                });
        camTile.setOnLongClickListener(v -> {
            CameraLaunch.open(this, true);
            finish();
            return true;
        });
        View sleepTile = utilityTile(R.drawable.ic_moon, Ui.TERTIARY_CONTAINER, Ui.TERTIARY,
                "Sleep", "Screen off", () -> {
                    finish();
                    if (!LockService.sleepNow()) startSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                });
        utils.addView(camTile, new LinearLayout.LayoutParams(0, Ui.sc(this, 108), 1f));
        LinearLayout.LayoutParams utlp = new LinearLayout.LayoutParams(0, Ui.sc(this, 108), 1f);
        utlp.leftMargin = Ui.sc(this, 14);
        utils.addView(sleepTile, utlp);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
        ulp.topMargin = Ui.sc(this, 14);
        stack.addView(utils, ulp);

        // Row 5: Unified Google Account Pill (sign-in / sign-out across Gemini, YouTube, YT Music, Play & Calendar)
        View accountTile = buildAccountTile();
        LinearLayout.LayoutParams aclp = new LinearLayout.LayoutParams(-1, Ui.sc(this, 74));
        aclp.topMargin = Ui.sc(this, 14);
        stack.addView(accountTile, aclp);

        // Clean architectural vertical balance (zero kiosk instruction footer!)
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 0.7f));
        root.addView(stack, new LinearLayout.LayoutParams(-1, -2));
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1.0f));
        outer.addView(root, new FrameLayout.LayoutParams(-1, -1));

        // Native In-Charm Bottom Sheet Overlay (Bluetooth Audio & Wi-Fi)
        sheetScrim = new FrameLayout(this);
        sheetScrim.setBackgroundColor(0xA6000000);
        sheetScrim.setVisibility(View.GONE);
        sheetScrim.setOnClickListener(v -> hideSheet());
        Ui.noFocus(sheetScrim);

        sheetCard = new LinearLayout(this);
        sheetCard.setOrientation(LinearLayout.VERTICAL);
        sheetCard.setBackground(Ui.rounded(Ui.BG_SURFACE, Ui.sc(this, 32f)));
        sheetCard.setPadding(Ui.sc(this, 22), Ui.sc(this, 20), Ui.sc(this, 22), Ui.sc(this, 22));
        sheetCard.setClickable(true);
        Ui.noFocus(sheetCard);
        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        shLp.leftMargin = Ui.sc(this, 14);
        shLp.rightMargin = Ui.sc(this, 14);
        shLp.bottomMargin = Ui.sc(this, 18);
        sheetScrim.addView(sheetCard, shLp);
        outer.addView(sheetScrim, new FrameLayout.LayoutParams(-1, -1));

        setContentView(outer);
        h.setText("‹ Controls");
        h.setOnClickListener(v -> finish());
        targets = new View[]{h, timeoutPill, wifiTile, btTile, volume.slider,
                brightness.slider, camTile, sleepTile, accountTile};
        focusTile(0);
        WindowInsetsController ctrl = getWindow().getInsetsController();
        if (ctrl != null) ctrl.hide(WindowInsets.Type.systemBars());
    }

    // ---- Native In-Charm Sheets (Wi-Fi, Bluetooth Audio & Unified Google Account) -------------

    private View buildAccountTile() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.sc(this, 18), 0, Ui.sc(this, 20), 0);
        box.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));

        int badgeSz = Ui.sc(this, 44);
        accountBadge = new FrameLayout(this);
        accountBadge.setBackground(Ui.circle(Ui.PRIMARY_CONTAINER));
        accountIcon = Ui.icon(this, R.drawable.ic_account, Ui.ON_PRIMARY_CONTAINER, Ui.sc(this, 22));
        accountBadge.addView(accountIcon, new FrameLayout.LayoutParams(Ui.sc(this, 22), Ui.sc(this, 22), Gravity.CENTER));
        box.addView(accountBadge, new LinearLayout.LayoutParams(badgeSz, badgeSz));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, 0, 0);
        TextView t = Ui.text(this, "Google Account", Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        accountSub = Ui.text(this, "Sign in or manage", Ui.sc(this, 15f), Ui.REGULAR, Ui.GREY);
        accountSub.setGravity(Gravity.START);
        accountSub.setSingleLine(true);
        accountSub.setEllipsize(TextUtils.TruncateAt.END);
        accountSub.setPadding(0, Ui.sc(this, 2), 0, 0);
        texts.addView(t);
        texts.addView(accountSub);
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        box.setOnClickListener(v -> { Haptics.play(this, "tick"); showAccountSheet(); });
        Ui.noFocus(box);
        Ui.springTouch(box);
        return box;
    }

    /** Detects the active Google account via AccountManager or synced CalendarContract (READ_CALENDAR). */
    private String detectGoogleAccount() {
        try {
            AccountManager mgr = AccountManager.get(this);
            if (mgr != null) {
                Account[] accs = mgr.getAccountsByType("com.google");
                if (accs != null && accs.length > 0 && accs[0].name != null && !accs[0].name.isEmpty()) {
                    return accs[0].name;
                }
            }
        } catch (Exception ignored) {}
        if (checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            try (Cursor cur = getContentResolver().query(
                    CalendarContract.Calendars.CONTENT_URI,
                    new String[]{CalendarContract.Calendars.ACCOUNT_NAME},
                    CalendarContract.Calendars.ACCOUNT_TYPE + "=?",
                    new String[]{"com.google"}, null)) {
                if (cur != null && cur.moveToFirst()) {
                    String name = cur.getString(0);
                    if (name != null && !name.isEmpty()) return name;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private void refreshAccountTile() {
        googleAccount = detectGoogleAccount();

        boolean signedIn = googleAccount != null && !googleAccount.isEmpty();
        if (accountBadge != null) {
            accountBadge.setBackground(Ui.circle(signedIn ? Ui.PRIMARY_CONTAINER : Ui.TILE_HIGH));
        }
        if (accountIcon != null) {
            accountIcon.getDrawable().setTint(signedIn ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB);
        }
        if (accountSub != null) {
            accountSub.setText(signedIn ? googleAccount : "Sign in or manage");
            accountSub.setTextColor(signedIn ? Ui.SECONDARY : Ui.GREY);
        }
    }

    private void showAccountSheet() {
        resetSheetState();
        addSheetHeader("Google Account");

        boolean signedIn = googleAccount != null && !googleAccount.isEmpty();
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setBackground(Ui.rounded(signedIn ? Ui.PRIMARY_CONTAINER : Ui.TILE, Ui.sc(this, 22f)));
        info.setPadding(Ui.sc(this, 18), Ui.sc(this, 16), Ui.sc(this, 18), Ui.sc(this, 16));
        info.addView(Ui.icon(this, R.drawable.ic_account,
                signedIn ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB, Ui.sc(this, 26)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, 0, 0);
        TextView st = Ui.text(this, signedIn ? googleAccount : "Not signed in",
                Ui.sc(this, 18f), Ui.MEDIUM, signedIn ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT);
        st.setGravity(Gravity.START);
        st.setSingleLine(true);
        st.setEllipsize(TextUtils.TruncateAt.END);
        TextView sub = Ui.text(this, "Gemini · YouTube · YT Music · Play · Calendar",
                Ui.sc(this, 14f), Ui.REGULAR, signedIn ? Ui.withAlpha(Ui.ON_PRIMARY_CONTAINER, 0.80f) : Ui.GREY);
        sub.setGravity(Gravity.START);
        sub.setPadding(0, Ui.sc(this, 3), 0, 0);
        texts.addView(st);
        texts.addView(sub);
        info.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
        ilp.topMargin = Ui.sc(this, 14);
        sheetCard.addView(info, ilp);

        addSheetButton(signedIn ? "Add another Google account" : "Sign in with Google", () -> {
            hideSheet();
            Intent add = new Intent(Settings.ACTION_ADD_ACCOUNT);
            add.putExtra(Settings.EXTRA_ACCOUNT_TYPES, new String[]{"com.google"});
            startSafely(add);
        });
        addSheetButton(signedIn ? "Sign out / Manage account" : "Manage device accounts", () -> {
            hideSheet();
            startSafely(new Intent(Settings.ACTION_SYNC_SETTINGS));
        });
        openSheet();
    }

    private void resetSheetState() {
        sheetCard.removeAllViews();
        sheetScroll = null;
        sheetDoneBtn = null;
        sheetActionBtns.clear();
        sheetActionRuns.clear();
        sheetFocus = 0;
    }

    private void showBluetoothSheet() {
        resetSheetState();
        addSheetHeader("Bluetooth Audio");

        BluetoothAdapter bt = bluetoothAdapter();
        boolean btOn = false;
        try { btOn = bt != null && bt.isEnabled(); } catch (Exception ignored) {}

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int found = 0;
        if (btOn && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            try {
                for (BluetoothDevice d : bt.getBondedDevices()) {
                    BluetoothClass bc = d.getBluetoothClass();
                    if (bc == null || bc.getMajorDeviceClass() != BluetoothClass.Device.Major.AUDIO_VIDEO) continue;
                    boolean conn = false;
                    int lvl = -1;
                    try {
                        conn = (boolean) BluetoothDevice.class.getMethod("isConnected").invoke(d);
                        lvl = (int) BluetoothDevice.class.getMethod("getBatteryLevel").invoke(d);
                    } catch (Exception ignored) {}
                    String name = d.getAlias();
                    if (name == null || name.isEmpty()) name = d.getName();
                    if (name == null || name.isEmpty()) name = "Audio device";
                    String sub = conn ? (lvl >= 0 ? "Connected · " + lvl + "%" : "Connected") : "Paired";
                    list.addView(sheetDeviceRow(name, sub, conn));
                    found++;
                }
            } catch (Exception ignored) {}
        }

        if (found == 0) {
            TextView msg = Ui.text(this, btOn ? "No paired headphones yet" : "Bluetooth is off",
                    Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT_SUB);
            msg.setPadding(0, Ui.sc(this, 18), 0, Ui.sc(this, 18));
            list.addView(msg);
        }

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(list);
        sheetScroll = sc;
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(-1, -2);
        sclp.topMargin = Ui.sc(this, 12);
        sheetCard.addView(sc, sclp);

        addSheetButton("Pair or manage in Settings", () -> {
            hideSheet();
            startSafely(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        });
        openSheet();
    }

    private void showWifiSheet() {
        resetSheetState();
        addSheetHeader("Wi-Fi");

        WifiManager wifi = getSystemService(WifiManager.class);
        boolean wifiOn = false;
        try { wifiOn = wifi != null && wifi.isWifiEnabled(); } catch (SecurityException ignored) {}
        boolean connected = wifiOn && !wifiNetworks.isEmpty();

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setBackground(Ui.rounded(connected ? Ui.PRIMARY_CONTAINER : Ui.TILE, Ui.sc(this, 22f)));
        info.setPadding(Ui.sc(this, 18), Ui.sc(this, 16), Ui.sc(this, 18), Ui.sc(this, 16));
        info.addView(Ui.icon(this, R.drawable.ic_wifi, connected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB, Ui.sc(this, 26)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, 0, 0);
        TextView st = Ui.text(this, connected ? "Connected" : wifiOn ? "Not connected" : "Wi-Fi is off",
                Ui.sc(this, 19f), Ui.MEDIUM, connected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT);
        st.setGravity(Gravity.START);
        TextView sub = Ui.text(this, connected ? "Online & ready for Gemini Live" : "Tap below to choose a network",
                Ui.sc(this, 15f), Ui.REGULAR, connected ? Ui.withAlpha(Ui.ON_PRIMARY_CONTAINER, 0.80f) : Ui.GREY);
        sub.setGravity(Gravity.START);
        sub.setPadding(0, Ui.sc(this, 2), 0, 0);
        texts.addView(st);
        texts.addView(sub);
        info.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
        ilp.topMargin = Ui.sc(this, 14);
        sheetCard.addView(info, ilp);

        addSheetButton("Switch network", () -> {
            hideSheet();
            startSafely(new Intent(Settings.Panel.ACTION_WIFI));
        });
        openSheet();
    }

    private void addSheetHeader(String title) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, title, Ui.sc(this, 22f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = Ui.text(this, "Done", Ui.sc(this, 17f), Ui.MEDIUM, Ui.PRIMARY);
        close.setPadding(Ui.sc(this, 14), Ui.sc(this, 8), Ui.sc(this, 14), Ui.sc(this, 8));
        close.setOnClickListener(v -> { Haptics.play(this, "tick"); hideSheet(); });
        Ui.noFocus(close);
        sheetDoneBtn = close;
        row.addView(close);
        sheetCard.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private View sheetDeviceRow(String name, String sub, boolean connected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(connected ? Ui.PRIMARY_CONTAINER : Ui.TILE, Ui.sc(this, 20f)));
        row.setPadding(Ui.sc(this, 16), Ui.sc(this, 14), Ui.sc(this, 16), Ui.sc(this, 14));
        row.addView(Ui.icon(this, R.drawable.ic_headphones,
                connected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB, Ui.sc(this, 22)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 12), 0, 0, 0);
        TextView n = Ui.text(this, name, Ui.sc(this, 18f), Ui.MEDIUM,
                connected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT);
        n.setGravity(Gravity.START);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        TextView s = Ui.text(this, sub, Ui.sc(this, 15f), Ui.REGULAR,
                connected ? Ui.SECONDARY : Ui.GREY);
        s.setGravity(Gravity.START);
        texts.addView(n);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.sc(this, 10);
        row.setLayoutParams(lp);
        return row;
    }

    private void addSheetButton(String label, Runnable action) {
        TextView b = Ui.text(this, label, Ui.sc(this, 18f), Ui.BOLD, Ui.ON_PRIMARY);
        b.setBackground(Ui.rounded(Ui.PRIMARY, Ui.sc(this, 26f)));
        b.setOnClickListener(v -> { Haptics.play(this, "tick"); action.run(); });
        Ui.noFocus(b);
        Ui.springTouch(b);
        sheetActionBtns.add(b);
        sheetActionRuns.add(action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.sc(this, 52));
        lp.topMargin = Ui.sc(this, sheetActionBtns.size() == 1 ? 14 : 10);
        sheetCard.addView(b, lp);
    }

    private void openSheet() {
        sheetFocus = 0;
        styleSheetFocus();
        sheetScrim.setVisibility(View.VISIBLE);
        sheetScrim.setAlpha(0f);
        sheetScrim.animate().alpha(1f).setDuration(180L).start();
        sheetCard.setTranslationY(Ui.sc(this, 120f));
        sheetCard.animate().translationY(0f).setDuration(240L).setInterpolator(Ui.EMPHASIZED).start();
    }

    private void styleSheetFocus() {
        if (sheetDoneBtn != null) {
            boolean onDone = sheetFocus == 0;
            sheetDoneBtn.setBackground(onDone ? Ui.rounded(Ui.PRIMARY_CONTAINER, Ui.sc(this, 16f)) : null);
            sheetDoneBtn.setTextColor(onDone ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB);
            sheetDoneBtn.setTypeface(onDone ? Ui.BOLD : Ui.MEDIUM);
        }
        for (int i = 0; i < sheetActionBtns.size(); i++) {
            TextView b = sheetActionBtns.get(i);
            boolean onAct = sheetFocus == i + 1;
            b.setBackground(Ui.rounded(onAct ? Ui.PRIMARY : Ui.TILE_HIGHEST, Ui.sc(this, 26f)));
            b.setTextColor(onAct ? Ui.ON_PRIMARY : Ui.TEXT);
            b.setTypeface(onAct ? Ui.BOLD : Ui.MEDIUM);
        }
    }

    private boolean isSheetOpen() { return sheetScrim != null && sheetScrim.getVisibility() == View.VISIBLE; }

    private void hideSheet() {
        if (!isSheetOpen()) return;
        sheetScroll = null;
        sheetDoneBtn = null;
        sheetActionBtns.clear();
        sheetActionRuns.clear();
        sheetFocus = 0;
        sheetScrim.animate().alpha(0f).setDuration(150L).withEndAction(() -> sheetScrim.setVisibility(View.GONE)).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        LockService.pressTarget = this;
        askedWriteSettings = false;
        volume.refresh();
        brightness.refresh();
        refreshTiles();
        refreshAccountTile();
        updateBattery(registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        IntentFilter f = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        registerReceiver(radioReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        wifiCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { wifiNetworks.add(n); refreshTiles(); }
            @Override public void onLost(Network n) { wifiNetworks.remove(n); refreshTiles(); }
        };
        getSystemService(ConnectivityManager.class).registerNetworkCallback(
                new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                wifiCallback, new Handler(Looper.getMainLooper()));
    }

    @Override
    protected void onPause() {
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        super.onPause();
        unregisterReceiver(batteryReceiver);
        unregisterReceiver(radioReceiver);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(wifiCallback);
        wifiNetworks.clear();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(screenOff);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (isSheetOpen()) hideSheet(); else super.onBackPressed();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.m3_hold, R.anim.m3_up_out);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (isSheetOpen()) {
            hideSheet();
            return;
        }
        if (selected != null) focusTile(tile);
        else finish();
    }

    @Override
    public boolean onPress() {
        if (isSheetOpen()) {
            int idx = sheetFocus - 1;
            if (idx >= 0 && idx < sheetActionRuns.size()) sheetActionRuns.get(idx).run();
            else hideSheet();
            return true;
        }
        if (selected != null) focusTile(tile);
        else if (targets[tile] == volume.slider) select(volume, true);
        else if (targets[tile] == brightness.slider) select(brightness, true);
        else targets[tile].performClick();
        return true;
    }

    private void refreshTiles() {
        WifiManager wifi = getSystemService(WifiManager.class);
        boolean wifiOn;
        try { wifiOn = wifi != null && wifi.isWifiEnabled(); } catch (SecurityException e) { wifiOn = false; }
        boolean connected = wifiOn && !wifiNetworks.isEmpty();
        styleQuickTile(wifiTile,
                connected ? Ui.PRIMARY_CONTAINER : Ui.TILE,
                connected ? Ui.sc(this, 48f) : Ui.sc(this, 28f),
                connected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT,
                connected ? Ui.withAlpha(Ui.ON_PRIMARY_CONTAINER, 0.80f) : wifiOn ? Ui.AMBER_TONAL : Ui.GREY,
                connected ? "Connected" : wifiOn ? "Not connected" : "Off");

        BluetoothAdapter bt = bluetoothAdapter();
        boolean btOn;
        try { btOn = bt != null && bt.isEnabled(); } catch (Exception e) { btOn = false; }
        boolean btConn = btOn && bluetoothConnected(bt);
        styleQuickTile(btTile,
                btOn ? Ui.PRIMARY_CONTAINER : Ui.TILE,
                btOn ? Ui.sc(this, 48f) : Ui.sc(this, 28f),
                btOn ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT,
                btOn ? Ui.withAlpha(Ui.ON_PRIMARY_CONTAINER, 0.80f) : Ui.GREY,
                btOn ? (btConn ? "Connected" : "On") : "Off");
        tilesShownOnce = true;
    }

    private void styleQuickTile(View tile, int bg, float radius, int ink, int subInk, String sub) {
        LinearLayout box = (LinearLayout) tile;
        Ui.morph(box, bg, radius, tilesShownOnce);
        ((ImageView) box.getChildAt(0)).getDrawable().setTint(ink);
        LinearLayout texts = (LinearLayout) box.getChildAt(1);
        ((TextView) texts.getChildAt(0)).setTextColor(ink);
        TextView s = (TextView) texts.getChildAt(1);
        s.setText(sub);
        s.setTextColor(subInk);
    }

    private void updateBattery(Intent bi) {
        if (bi == null) return;
        int pct = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                / Math.max(1, bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        int st = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        int color = pct <= 15 && !charging ? Ui.ERROR_TONAL : Ui.SECONDARY;
        batteryText.setText(pct + "%");
        batteryText.setTextColor(color);
        batteryGlyph.set(pct / 100f, color, charging);
    }

    private BluetoothAdapter bluetoothAdapter() {
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        return bm != null ? bm.getAdapter() : null;
    }

    private static boolean bluetoothConnected(BluetoothAdapter bt) {
        try {
            for (int p : new int[]{BluetoothProfile.A2DP, BluetoothProfile.HEADSET, BluetoothProfile.LE_AUDIO}) {
                if (bt.getProfileConnectionState(p) == BluetoothProfile.STATE_CONNECTED) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void manualBrightness() {
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int dir = Wheel.direction(e);
        if (dir == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (isSheetOpen()) {
                if (sheetScroll != null && sheetScroll.canScrollVertically(dir)) {
                    sheetScroll.smoothScrollBy(0, dir * Ui.sc(this, 84));
                    Haptics.play(this, "detent");
                } else if (!sheetActionBtns.isEmpty()) {
                    int maxFocus = sheetActionBtns.size();
                    int next = Math.max(0, Math.min(maxFocus, sheetFocus + (dir > 0 ? 1 : -1)));
                    if (next != sheetFocus) {
                        sheetFocus = next;
                        styleSheetFocus();
                        Haptics.play(this, "detent");
                    }
                }
            } else if (selected != null) {
                selected.step(dir);
                selected.refresh();
                Haptics.play(this, "detent");
            } else {
                focusTile(WheelPolicy.index(tile, dir, targets.length));
                Haptics.play(this, "detent");
            }
        }
        return true;
    }

    private View quickTile(int iconRes, String title, String sub, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.sc(this, 26), 0, Ui.sc(this, 20), 0);
        box.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));
        box.addView(Ui.icon(this, iconRes, Ui.TEXT, Ui.sc(this, 28)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, 0, 0);
        TextView t = Ui.text(this, title, Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        TextView s = Ui.text(this, sub, Ui.sc(this, 16f), Ui.REGULAR, Ui.GREY);
        s.setGravity(Gravity.START);
        s.setSingleLine(true);
        s.setPadding(0, Ui.sc(this, 2), 0, 0);
        texts.addView(t);
        texts.addView(s);
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        box.setOnClickListener(v -> { Haptics.play(this, "tick"); action.run(); });
        Ui.noFocus(box);
        Ui.springTouch(box);
        return box;
    }

    private View utilityTile(int iconRes, int badgeBg, int iconTint, String title, String sub, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.sc(this, 18), 0, Ui.sc(this, 16), 0);
        box.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));

        int badgeSz = Ui.sc(this, 46);
        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(Ui.circle(badgeBg));
        ImageView iv = Ui.icon(this, iconRes, iconTint, Ui.sc(this, 22));
        badge.addView(iv, new FrameLayout.LayoutParams(Ui.sc(this, 22), Ui.sc(this, 22), Gravity.CENTER));
        box.addView(badge, new LinearLayout.LayoutParams(badgeSz, badgeSz));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 12), 0, 0, 0);
        TextView t = Ui.text(this, title, Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        TextView s = Ui.text(this, sub, Ui.sc(this, 15f), Ui.REGULAR, Ui.GREY);
        s.setGravity(Gravity.START);
        s.setSingleLine(true);
        s.setPadding(0, Ui.sc(this, 2), 0, 0);
        texts.addView(t);
        texts.addView(s);
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        box.setOnClickListener(v -> { Haptics.play(this, "tick"); action.run(); });
        Ui.noFocus(box);
        Ui.springTouch(box);
        return box;
    }

    private abstract class Level {
        final Bars.PillSlider slider;
        final int max;
        boolean dragging, active;
        float downX, anchorX, startFraction;
        int last;

        Level(int iconRes, String title, int activeFill, int activeInk, int idleFill, int idleInk, int max) {
            this.max = max;
            slider = new Bars.PillSlider(ControlCenterActivity.this, iconRes, title, activeFill, activeInk, idleFill, idleInk);
            final int slop = ViewConfiguration.get(ControlCenterActivity.this).getScaledTouchSlop();
            slider.setOnTouchListener((v, e) -> {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = e.getX();
                    dragging = active = false;
                }
                if (action == MotionEvent.ACTION_UP && !dragging) select(this, true);
                if (action == MotionEvent.ACTION_MOVE && !dragging && Math.abs(e.getX() - downX) > slop) {
                    dragging = true;
                    select(this, true);
                    active = begin();
                    last = read();
                    startFraction = max > 0 ? last / (float) max : 0f;
                    anchorX = e.getX();
                }
                if (action == MotionEvent.ACTION_MOVE && active) {
                    float f = startFraction + (e.getX() - anchorX) / Math.max(1f, v.getWidth() - v.getHeight());
                    int next = target(Math.max(0f, Math.min(1f, f)));
                    if (next != last) {
                        write(next);
                        last = next;
                        show(next);
                    }
                }
                return true;
            });
        }

        abstract int read();
        abstract int target(float f);
        abstract void write(int v);
        abstract void step(int dir);
        boolean begin() { return true; }

        void refresh() { show(read()); }

        void show(int v) {
            float f = max > 0 ? Math.max(0f, Math.min(1f, v / (float) max)) : 0f;
            slider.set(f);
        }
    }

    private View[] targets;
    private int tile;

    private void focusTile(int index) {
        selected = null;
        volume.slider.setSelectedSlider(false);
        brightness.slider.setSelectedSlider(false);
        targets[tile].setForeground(null);
        tile = index;
        android.graphics.drawable.GradientDrawable outline = Ui.rounded(0, Ui.sc(this, index < 2 ? 14 : 28));
        outline.setStroke(Ui.sc(this, 3), Ui.PRIMARY);
        targets[tile].setForeground(outline);
    }

    private void select(Level l, boolean haptic) {
        targets[tile].setForeground(null);
        tile = java.util.Arrays.asList(targets).indexOf(l.slider);
        if (selected == l) return;
        for (Level x : new Level[]{volume, brightness}) x.slider.setSelectedSlider(x == l);
        selected = l;
        if (haptic) Haptics.play(this, "tick");
    }

    private int currentTimeout() {
        return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 30_000);
    }

    private static String shortTimeout(int ms) {
        return ms < 60_000 ? (ms / 1000) + "s" : (ms / 60_000) + "m";
    }

    private void cycleTimeout() {
        if (!canWriteSettings()) return;
        int cur = currentTimeout();
        int next = TIMEOUTS_MS[0];
        for (int t : TIMEOUTS_MS) { if (t > cur) { next = t; break; } }
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, next);
        timeoutPillText.setText(shortTimeout(next));
    }

    private boolean canWriteSettings() {
        if (Settings.System.canWrite(this)) return true;
        if (!askedWriteSettings) {
            askedWriteSettings = true;
            startSafely(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
        return false;
    }

    private void startSafely(Intent i) {
        try { startActivity(i); } catch (Exception ignored) {}
    }
}
