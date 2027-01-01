package com.charm.launcher;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/** Configurable haptics supporting Weak (default subtle), Medium, Strong, and Off. */
public final class Haptics {
    private Haptics() {}

    public static void play(Context ctx, String type) {
        if (ctx == null) return;
        int strength = CharmConfig.getHapticStrength(ctx);
        if (strength == CharmConfig.HAPTIC_OFF) return;
        try {
            VibratorManager vm = ctx.getSystemService(VibratorManager.class);
            if (vm == null) return;
            Vibrator v = vm.getDefaultVibrator();
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(effectFor(type == null ? "" : type, strength));
        } catch (Exception ignored) {}
    }

    private static VibrationEffect effectFor(String type, int strength) {
        if (strength == CharmConfig.HAPTIC_STRONG) {
            switch (type) {
                case "detent":
                case "tick":
                    return VibrationEffect.createOneShot(20, 210);
                case "hold_ready":
                case "ptt_start":
                    return VibrationEffect.createOneShot(46, 255);
                case "confirm":
                    return VibrationEffect.createWaveform(new long[]{0, 32, 32, 42}, new int[]{0, 255, 0, 255}, -1);
                default:
                    return VibrationEffect.createOneShot(30, 220);
            }
        }
        if (strength == CharmConfig.HAPTIC_MEDIUM) {
            switch (type) {
                case "detent":
                case "tick":
                    return VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
                case "hold_ready":
                case "ptt_start":
                    return VibrationEffect.createOneShot(28, 180);
                case "confirm":
                    return VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK);
                default:
                    return VibrationEffect.createOneShot(20, 170);
            }
        }
        // HAPTIC_WEAK (default subtle predefined effects)
        switch (type) {
            case "detent":
            case "tick":
            case "hold_ready":
                return VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK);
            case "ptt_start":
                return VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
            case "confirm":
                return VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK);
            default:
                return VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE);
        }
    }
}
