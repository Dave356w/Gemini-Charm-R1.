package com.charm.launcher;

import android.view.InputDevice;
import android.view.KeyEvent;

/** The R1 wheel: a hall sensor reporting KEY_UP / KEY_DOWN. */
final class Wheel {
    private Wheel() {}
    static final int SCAN_UP = 103;
    static final int SCAN_DOWN = 108;

    /**
     * +1 for down (forward), -1 for up, 0 for any other key. Android rotates arrow keys with the
     * screen (landscape video turns them into left/right), so the scan code wins over the key code.
     */
    static int direction(KeyEvent e) {
        int scan = e.getScanCode(), code = e.getKeyCode();
        if (scan == SCAN_DOWN) return 1;
        if (scan == SCAN_UP) return -1;
        // Volume / D-pad keys from other devices (headsets, keyboards) must reach Android untouched.
        if (!fromWheel(e)) return 0;
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_DPAD_DOWN) return 1;
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_DPAD_UP) return -1;
        return 0;
    }

    private static boolean fromWheel(KeyEvent e) {
        InputDevice dev = e.getDevice();
        String name = dev == null ? null : dev.getName();
        return name != null && name.contains("holl");
    }
}
