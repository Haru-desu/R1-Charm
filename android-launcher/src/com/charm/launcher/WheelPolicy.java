package com.charm.launcher;

/** Device-independent decisions exercised by tests/WheelPolicyTest.java. */
final class WheelPolicy {
    private WheelPolicy() {}

    enum Route { NAVIGATE, MEDIA, VOICE }

    /**
     * Decision for a wheel detent arriving in LockService.
     * - PASS_THROUGH: return false so the foreground app (or Android's native volume/launcher) handles it.
     * - VOLUME_VOICE / VOLUME_MEDIA / VOLUME_SUGGESTED: adjust volume via AudioManager and consume.
     * - NAVIGATE_OR_SCROLL: run legacy outside-launcher scroll / Recents / camera zoom / Glimpse paging.
     */
    enum WheelAction { PASS_THROUGH, VOLUME_VOICE, VOLUME_MEDIA, VOLUME_SUGGESTED, NAVIGATE_OR_SCROLL }

    static Route route(boolean music, boolean voice, boolean communicationMode, boolean geminiLive) {
        if (voice || (communicationMode && geminiLive)) return Route.VOICE;
        if (music || geminiLive) return Route.MEDIA;
        return Route.NAVIGATE;
    }

    static WheelAction decideWheel(
            Route audio,
            boolean volumeModeOutside,
            boolean nativeVolumeKey,
            boolean launcherInFront,
            boolean wheelApp,
            boolean keyguardLocked,
            boolean scrollBlocked) {
        if (launcherInFront) {
            if (audio == Route.VOICE) return WheelAction.VOLUME_VOICE;
            if (audio == Route.MEDIA) return WheelAction.VOLUME_MEDIA;
            return WheelAction.PASS_THROUGH;
        }
        if (wheelApp) return WheelAction.PASS_THROUGH;
        if (volumeModeOutside) {
            // If the hardware wheel already emits KEYCODE_VOLUME_UP/DOWN, pass it straight through
            // so foreground apps (e.g. Open Camera shutter/zoom) and Android volume both work natively.
            if (nativeVolumeKey) return WheelAction.PASS_THROUGH;
            if (audio == Route.VOICE) return WheelAction.VOLUME_VOICE;
            if (audio == Route.MEDIA) return WheelAction.VOLUME_MEDIA;
            if (keyguardLocked) return WheelAction.PASS_THROUGH;
            return WheelAction.VOLUME_SUGGESTED;
        }
        if (audio == Route.VOICE) return WheelAction.VOLUME_VOICE;
        if (audio == Route.MEDIA) return WheelAction.VOLUME_MEDIA;
        if (scrollBlocked) return WheelAction.PASS_THROUGH;
        return WheelAction.NAVIGATE_OR_SCROLL;
    }

    static int index(int current, int direction, int count) {
        return count < 1 ? 0 : Math.floorMod(current + direction, count);
    }

    static int timerMinutes(int current, int direction) {
        return Math.max(1, Math.min(180, current + direction));
    }
}
