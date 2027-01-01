package com.charm.launcher;

/**
 * Pure-Java state machine for R1 side-button hold-on-release and hold+wheel chord gestures.
 * Kept free of Android framework dependencies so host JVM tests can verify every edge case.
 */
final class SideButtonPolicy {
    enum TimeoutAction { NO_OP, ARM_HAPTIC, FIRE_LONG_PRESS }
    enum WheelAction { PASS_TO_NORMAL_WHEEL, CONSUME_ONLY, FIRE_HOLD_WHEEL_UP, FIRE_HOLD_WHEEL_DOWN }
    enum UpAction { NO_OP, COUNT_SHORT_TAP, FIRE_LONG_PRESS, SWALLOW_RELEASE }

    private boolean buttonDown = false;
    private boolean holdArmed = false;
    private boolean wheelChordFired = false;

    void reset() {
        buttonDown = false;
        holdArmed = false;
        wheelChordFired = false;
    }

    boolean isButtonDown() {
        return buttonDown;
    }

    void onButtonDown() {
        buttonDown = true;
        holdArmed = false;
        wheelChordFired = false;
    }

    /** Called when the hold delay timer (e.g. 250 ms) elapses. */
    TimeoutAction onHoldTimeout(boolean holdOnRelease) {
        if (!buttonDown || wheelChordFired) return TimeoutAction.NO_OP;
        holdArmed = true;
        return holdOnRelease ? TimeoutAction.ARM_HAPTIC : TimeoutAction.FIRE_LONG_PRESS;
    }

    /**
     * Called on a wheel ACTION_DOWN detent (dir < 0 = up, dir > 0 = down).
     * When holdOnRelease is enabled and the side button is currently held down, the first detent
     * immediately cancels any pending short/long press and fires the directional chord once per hold;
     * subsequent detents during the same hold are consumed to prevent duplicate triggers or volume drift.
     */
    WheelAction onWheelDetent(int dir, boolean holdOnRelease) {
        if (dir == 0 || !holdOnRelease || !buttonDown) return WheelAction.PASS_TO_NORMAL_WHEEL;
        if (wheelChordFired) return WheelAction.CONSUME_ONLY;
        wheelChordFired = true;
        holdArmed = false;
        return dir < 0 ? WheelAction.FIRE_HOLD_WHEEL_UP : WheelAction.FIRE_HOLD_WHEEL_DOWN;
    }

    /** Called when the side button is released (ACTION_UP). */
    UpAction onButtonUp(boolean holdOnRelease) {
        boolean wasDown = buttonDown;
        boolean wasArmed = holdArmed;
        boolean wasChord = wheelChordFired;
        reset();
        if (!wasDown) return UpAction.NO_OP;
        if (wasChord) return UpAction.SWALLOW_RELEASE;
        if (wasArmed) {
            return holdOnRelease ? UpAction.FIRE_LONG_PRESS : UpAction.SWALLOW_RELEASE;
        }
        return UpAction.COUNT_SHORT_TAP;
    }
}
