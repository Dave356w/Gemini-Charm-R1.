package com.charm.launcher;

public final class WheelPolicyTest {
    public static void main(String[] args) {
        // All combinations of media, voice, communication mode and Gemini Live.
        WheelPolicy.Route N = WheelPolicy.Route.NAVIGATE;
        WheelPolicy.Route M = WheelPolicy.Route.MEDIA;
        WheelPolicy.Route V = WheelPolicy.Route.VOICE;
        WheelPolicy.Route[] expected = {
            N, M, V, V, N, M, V, V, M, M, V, V, V, V, V, V
        };
        for (int flags = 0; flags < 16; flags++) {
            assert WheelPolicy.route((flags & 1) != 0, (flags & 2) != 0,
                    (flags & 4) != 0, (flags & 8) != 0) == expected[flags] : flags;
        }
        assert WheelPolicy.index(0, -1, 9) == 8;
        assert WheelPolicy.index(8, 1, 9) == 0;
        assert WheelPolicy.index(23, 1, 24) == 0;
        assert WheelPolicy.index(0, -1, 60) == 59;
        assert WheelPolicy.timerMinutes(1, -1) == 1;
        assert WheelPolicy.timerMinutes(180, 1) == 180;
        assert WheelPolicy.timerMinutes(5, 1) == 6;
        System.out.println("23 wheel policy assertions passed");
    }
}
