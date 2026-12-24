package com.charm.launcher;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/** Short predefined haptics; predefined effects are cheaper than long one-shot buzzes. */
public final class Haptics {
    private Haptics() {}

    public static void play(Context ctx, String type) {
        try {
            VibratorManager vm = ctx.getSystemService(VibratorManager.class);
            if (vm == null) return;
            Vibrator v = vm.getDefaultVibrator();
            if (v == null || !v.hasVibrator()) return;
            VibrationEffect e;
            switch (type == null ? "" : type) {
                case "detent": case "tick": e = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK); break;
                case "ptt_start": e = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK); break;
                case "confirm": e = VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK); break;
                default: e = VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE); break;
            }
            v.vibrate(e);
        } catch (Exception ignored) {}
    }
}
