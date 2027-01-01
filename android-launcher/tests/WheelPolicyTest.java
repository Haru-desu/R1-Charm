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

        // Outside-launcher wheel policy (volume-button mode vs legacy scroll mode)
        // 1. Inside launcher, idle -> pass through to launcher UI even in volume mode
        assert WheelPolicy.decideWheel(N, true, false, true, false, false, false)
                == WheelPolicy.WheelAction.PASS_THROUGH;
        assert WheelPolicy.decideWheel(N, true, true, true, false, false, false)
                == WheelPolicy.WheelAction.PASS_THROUGH;
        // 2. Inside launcher while media/voice plays -> adjust volume
        assert WheelPolicy.decideWheel(M, true, false, true, false, false, false)
                == WheelPolicy.WheelAction.VOLUME_MEDIA;
        assert WheelPolicy.decideWheel(V, true, false, true, false, false, false)
                == WheelPolicy.WheelAction.VOLUME_VOICE;
        // 3. Outside launcher in volume mode with native VOLUME_UP/DOWN key -> pass through to foreground app & Android
        assert WheelPolicy.decideWheel(N, true, true, false, false, false, false)
                == WheelPolicy.WheelAction.PASS_THROUGH;
        assert WheelPolicy.decideWheel(M, true, true, false, false, false, false)
                == WheelPolicy.WheelAction.PASS_THROUGH;
        // 4. Outside launcher in volume mode with DPAD/hall scan key -> adjust suggested/media/voice stream
        assert WheelPolicy.decideWheel(N, true, false, false, false, false, false)
                == WheelPolicy.WheelAction.VOLUME_SUGGESTED;
        assert WheelPolicy.decideWheel(M, true, false, false, false, false, false)
                == WheelPolicy.WheelAction.VOLUME_MEDIA;
        assert WheelPolicy.decideWheel(V, true, false, false, false, false, false)
                == WheelPolicy.WheelAction.VOLUME_VOICE;
        // 5. Keyguard locked while idle in volume mode -> pass through (avoid pocket volume changes)
        assert WheelPolicy.decideWheel(N, true, false, false, false, true, true)
                == WheelPolicy.WheelAction.PASS_THROUGH;
        // 6. Legacy scroll mode outside launcher -> scroll/navigate when idle, volume when audio active
        assert WheelPolicy.decideWheel(N, false, false, false, false, false, false)
                == WheelPolicy.WheelAction.NAVIGATE_OR_SCROLL;
        assert WheelPolicy.decideWheel(N, false, false, false, false, false, true)
                == WheelPolicy.WheelAction.PASS_THROUGH;
        assert WheelPolicy.decideWheel(M, false, false, false, false, false, false)
                == WheelPolicy.WheelAction.VOLUME_MEDIA;

        System.out.println("36 wheel policy assertions passed");
    }
}
