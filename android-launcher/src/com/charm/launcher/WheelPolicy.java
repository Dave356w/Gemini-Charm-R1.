package com.charm.launcher;

/** Device-independent decisions exercised by tests/WheelPolicyTest.java. */
final class WheelPolicy {
    private WheelPolicy() {}

    enum Route { NAVIGATE, MEDIA, VOICE }

    static Route route(boolean music, boolean voice, boolean communicationMode, boolean geminiLive) {
        if (voice || (communicationMode && geminiLive)) return Route.VOICE;
        if (music || geminiLive) return Route.MEDIA;
        return Route.NAVIGATE;
    }

    static int index(int current, int direction, int count) {
        return count < 1 ? 0 : Math.floorMod(current + direction, count);
    }

    static int timerMinutes(int current, int direction) {
        return Math.max(1, Math.min(180, current + direction));
    }
}
