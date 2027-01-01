package com.charm.launcher;

public final class SideButtonPolicyTest {
    public static void main(String[] args) {
        SideButtonPolicy p = new SideButtonPolicy();

        // 1. Short press (release before holdMs) with holdOnRelease=true -> COUNT_SHORT_TAP
        p.onButtonDown();
        assert p.onButtonUp(true) == SideButtonPolicy.UpAction.COUNT_SHORT_TAP;

        // 2. Short press with holdOnRelease=false -> COUNT_SHORT_TAP
        p.onButtonDown();
        assert p.onButtonUp(false) == SideButtonPolicy.UpAction.COUNT_SHORT_TAP;

        // 3. Long press alone with holdOnRelease=true: timeout -> ARM_HAPTIC, release -> FIRE_LONG_PRESS
        p.onButtonDown();
        assert p.onHoldTimeout(true) == SideButtonPolicy.TimeoutAction.ARM_HAPTIC;
        assert p.onButtonUp(true) == SideButtonPolicy.UpAction.FIRE_LONG_PRESS;

        // 4. Long press alone with holdOnRelease=false (legacy): timeout -> FIRE_LONG_PRESS, release -> SWALLOW
        p.onButtonDown();
        assert p.onHoldTimeout(false) == SideButtonPolicy.TimeoutAction.FIRE_LONG_PRESS;
        assert p.onButtonUp(false) == SideButtonPolicy.UpAction.SWALLOW_RELEASE;

        // 5. Hold + Wheel Up AFTER 250ms timeout: cancels armed long press, fires UP once, swallows extra & release
        p.onButtonDown();
        assert p.onHoldTimeout(true) == SideButtonPolicy.TimeoutAction.ARM_HAPTIC;
        assert p.onWheelDetent(-1, true) == SideButtonPolicy.WheelAction.FIRE_HOLD_WHEEL_UP;
        assert p.onWheelDetent(-1, true) == SideButtonPolicy.WheelAction.CONSUME_ONLY;
        assert p.onWheelDetent(1, true) == SideButtonPolicy.WheelAction.CONSUME_ONLY;
        assert p.onButtonUp(true) == SideButtonPolicy.UpAction.SWALLOW_RELEASE;

        // 6. Hold + Wheel Down BEFORE 250ms timeout (quick chord): fires DOWN immediately, timeout=NO_OP, release=SWALLOW
        p.onButtonDown();
        assert p.onWheelDetent(1, true) == SideButtonPolicy.WheelAction.FIRE_HOLD_WHEEL_DOWN;
        assert p.onHoldTimeout(true) == SideButtonPolicy.TimeoutAction.NO_OP;
        assert p.onWheelDetent(1, true) == SideButtonPolicy.WheelAction.CONSUME_ONLY;
        assert p.onButtonUp(true) == SideButtonPolicy.UpAction.SWALLOW_RELEASE;

        // 7. Wheel when button is NOT held -> PASS_TO_NORMAL_WHEEL
        assert p.onWheelDetent(-1, true) == SideButtonPolicy.WheelAction.PASS_TO_NORMAL_WHEEL;
        assert p.onWheelDetent(1, true) == SideButtonPolicy.WheelAction.PASS_TO_NORMAL_WHEEL;

        // 8. Wheel while button IS held, but holdOnRelease=false -> PASS_TO_NORMAL_WHEEL (chord disabled)
        p.onButtonDown();
        assert p.onWheelDetent(-1, false) == SideButtonPolicy.WheelAction.PASS_TO_NORMAL_WHEEL;
        assert p.onHoldTimeout(false) == SideButtonPolicy.TimeoutAction.FIRE_LONG_PRESS;
        assert p.onButtonUp(false) == SideButtonPolicy.UpAction.SWALLOW_RELEASE;

        // 9. Reset (e.g. screen off while held) clears state cleanly
        p.onButtonDown();
        assert p.isButtonDown();
        p.reset();
        assert !p.isButtonDown();
        assert p.onHoldTimeout(true) == SideButtonPolicy.TimeoutAction.NO_OP;
        assert p.onButtonUp(true) == SideButtonPolicy.UpAction.NO_OP;

        System.out.println("22 SideButtonPolicy assertions passed");
    }
}
