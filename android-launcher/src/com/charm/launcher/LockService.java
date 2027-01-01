package com.charm.launcher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.TextView;
import android.graphics.Rect;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Global controls for the R1 side button (F12) and scroll wheel.
 *
 * Wheel:  active audio from any app -> volume, even over the launcher
 *         idle launcher -> passed through to the launcher's own screens
 *         recent apps        -> steps between the app cards on demand
 *         anything else      -> a synthetic swipe (the only generic way to scroll another app)
 * Button: hold -> Gemini; 1 press -> the launcher screen's own action (open app, play/pause),
 *         sleep on the watch face, Home elsewhere; with the shade open over the launcher, close the shade;
 *         2 presses -> native Android Quick Settings; 3 presses -> Back.
 *         While an alarm or timer rings, any press snoozes or stops it instead.
 */
public class LockService extends AccessibilityService {
    private static final String TAG = "CharmKeys";
    private static final long HOLD_MS = 250L;
    private static final long MULTI_TAP_MS = 240L;
    // One detent = a slow drag of 15% of the screen that rests before lifting, so the target
    // scrolls by the drag distance instead of flinging.
    private static final float SCROLL_STEP = 0.15f;
    private static final long SCROLL_MOVE_MS = 220L;
    private static final long SCROLL_HOLD_MS = 60L;
    private static final int SCROLL_MAX_MERGED = 4;
    private static final String SYSTEM_UI = "com.android.systemui";
    /** Android's own launcher: only ever in front as the recent-apps screen. */
    private static final String RECENTS = "com.android.launcher3";
    private static final long RECENTS_SETTLE_MS = 320L;
    private static final long RECENTS_RETRY_MS = 450L;
    private static final long RECENTS_SWIPE_MS = 160L;
    private static final String GEMINI = CharmConfig.GEMINI;
    /** Official Meta Muse app (Aura), default side-button long-press target when installed. */
    static final String OFFICIAL_MUSE = CharmConfig.OFFICIAL_MUSE;
    static final String LONG_PRESS_GEMINI_LIVE = CharmConfig.ACT_GEMINI_LIVE;
    /** The Google app hosts Gemini's screens. */
    private static final String GEMINI_HOST = "com.google.android.googlequicksearchbox";
    private static final String GEMINI_LIVE_BTN_ID = GEMINI_HOST + ":id/assistant_robin_input_voice_chat_button_compose";
    private static final String GEMINI_EXTRACT_DONE_ID = GEMINI_HOST + ":id/assistant_robin_extract_mode_input_check_button";
    /** Known camera packages: Open Camera, LineageOS Aperture, and CipherOS CameraX. */
    private static final String CAMERA = CharmConfig.CAMERA_APERTURE;
    private static final Set<String> CAMERA_PKGS = new HashSet<>(Arrays.asList(
            CharmConfig.CAMERA_OPEN, CharmConfig.CAMERA_APERTURE, CharmConfig.CAMERA_CIPHER));
    private static final long STAY_AWAKE_MS = 15 * 60_000L;
    /** LineageOS Glimpse gallery: wheel pages horizontally in full-screen photo viewer, scrolls vertically in grid. */
    private static final String GLIMPSE = "org.lineageos.glimpse";
    /** A cold start on a slow connection has taken about 6 s. */
    private static final long LIVE_WAIT_MS = 20_000L;
    private static final long MESSAGE_MS = 5000L;
    /** Apps that read the wheel themselves; they get its raw key events. */
    private static final Set<String> WHEEL_APPS = new HashSet<>(Arrays.asList("com.github.itskenny0.r1ha"));
    /**
     * Landscape-friendly apps where 640x480 landscape genuinely improves the UI (widescreen video,
     * landscape photos, wide web pages, week-view calendar). Everywhere else stays portrait-locked
     * so the accelerometer remains idle for battery.
     */
    private static final Set<String> ROTATE_APPS = new HashSet<>(Arrays.asList(
            "com.google.android.youtube",
            "org.lineageos.glimpse",
            "org.lineageos.jelly",
            "org.lineageos.etar",
            "org.videolan.vlc"));

    /** A launcher screen that wants single presses while it is in front (open focused app, play/pause). */
    interface PressTarget {
        /** Return false to fall back: sleep on the watch face, Home elsewhere. */
        boolean onPress();
    }

    /** Arms the 700 ms camera shutter guard when launching Camera directly from the launcher. */
    static void markCameraLaunching() {
        LockService s = instance;
        if (s != null) s.cameraEnteredMs = SystemClock.uptimeMillis();
    }

    static volatile PressTarget pressTarget;
    private static volatile LockService instance;
    /** Set only while the watch face is resumed; runs on the main thread when the service starts or stops. */
    static volatile Runnable observer;
    /** Android ignores a remove and re-add of the service that it sees as one change. */
    private static final long REENABLE_GAP_MS = 700L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> imePackages = new HashSet<>();
    private volatile String foregroundPkg = "";
    private volatile boolean systemUiOnTop = false;
    /** Detents not yet scrolled; positive = down. Touched only on the main thread. */
    private int pendingDetents = 0;
    private boolean scrollInFlight = false;
    /** The app the pending detents were meant for. */
    private String scrollPkg = "";
    private boolean recentsSwiping = false;
    private boolean cameraZooming = false;
    private boolean pagerSwiping = false;
    private SensorManager sensorManager = null;
    private boolean accelListening = false;
    private int appliedRotation = Surface.ROTATION_0;
    private int pendingRotation = -1;
    private long pendingRotationSinceMs = 0L;
    private static final long ROTATE_HOLD_MS = 320L;

    private final SensorEventListener accelListener = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent event) { onAccelSample(event.values); }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                stopLiveWait();
                stopAccelRotate();
                cancelCenterRecents();
                clearStayAwakeInternal();
                if (holdLaunch != null) { handler.removeCallbacks(holdLaunch); holdLaunch = null; }
                sideButtonPolicy.reset();
            }
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) syncAutoRotate(foregroundPkg);
        }
    };
    private View stayAwakeKeeper;
    private final Runnable stayAwakeTimeout = () -> {
        clearStayAwakeInternal();
        changed();
    };
    private boolean screenReceiverRegistered = false;
    private int tapCount = 0;
    private final SideButtonPolicy sideButtonPolicy = new SideButtonPolicy();
    private boolean f12StartedInCamera = false;
    private long cameraEnteredMs = 0L;
    private long recentsEnteredMs = 0L;
    private int centerRecentsTries = 0;
    private final Runnable centerRecents = new Runnable() {
        @Override public void run() {
            PowerManager pm = getSystemService(PowerManager.class);
            if (!RECENTS.equals(foregroundPkg) || pm == null || !pm.isInteractive()) {
                centerRecentsTries = 0;
                return;
            }
            if (recentsCard(0)) {
                centerRecentsTries = 0;
                return;
            }
            if (recentsCard(-1) && !recentsSwiping) {
                scrollRecents(true);
            }
            if (--centerRecentsTries > 0) {
                handler.postDelayed(this, RECENTS_RETRY_MS);
            }
        }
    };

    private void scheduleCenterRecents() {
        cancelCenterRecents();
        centerRecentsTries = 3;
        handler.postDelayed(centerRecents, RECENTS_SETTLE_MS);
    }
    private Runnable holdLaunch = null;
    private Runnable tapCommit = null;
    private WindowManager wm = null;

    private void cancelCenterRecents() {
        centerRecentsTries = 0;
        handler.removeCallbacks(centerRecents);
    }

    /** Turns the screen off. Returns false if the accessibility service is not running. */
    static boolean sleepNow() {
        LockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    /** Opens Android's native recent-apps screen. Returns false if the accessibility service is not running. */
    static boolean openRecents() {
        LockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    /** Opens Android's native notification shade. Returns false if the accessibility service is not running. */
    static boolean openNotifications() {
        LockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    /** Opens Android's native Quick Settings shade. Returns false if the accessibility service is not running. */
    static boolean openQuickSettings() {
        LockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
    }

    /** Captures a screenshot via Android's AccessibilityService global action. */
    static boolean takeScreenshot() {
        LockService s = instance;
        if (s == null) return false;
        s.hideMessage();
        return s.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
    }

    static boolean isRunning() { return instance != null; }

    private static void changed() {
        Runnable r = observer;
        if (r != null) r.run();
    }

    /**
     * Turns this service on in Android's accessibility settings, keeping any other services. One that is listed but
     * not running is taken out first, so Android starts it afresh. Main thread. Returns false without
     * WRITE_SECURE_SETTINGS, which only adb can grant (r1_battery.sh grant).
     */
    static boolean turnOn(Context context) {
        final Context c = context.getApplicationContext();
        if (c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false;
        try {
            setListed(c, false);
            // Always after the gap, so a second press can't put it back early.
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { setListed(c, true); } catch (Exception e) { Log.w(TAG, "could not turn the service on", e); }
            }, REENABLE_GAP_MS);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "could not turn the service on", e);
            return false;
        }
    }

    /** Adds this service to, or takes it out of, the enabled accessibility services. */
    private static void setListed(Context c, boolean on) {
        ContentResolver cr = c.getContentResolver();
        ComponentName me = new ComponentName(c, LockService.class);
        String now = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        StringBuilder list = new StringBuilder();
        boolean listed = false;
        for (String s : (now == null ? "" : now).split(":")) {
            if (s.isEmpty()) continue;
            if (me.equals(ComponentName.unflattenFromString(s))) { listed = true; continue; }
            list.append(list.length() == 0 ? "" : ":").append(s);
        }
        if (on) list.append(list.length() == 0 ? "" : ":").append(me.flattenToString());
        if (on != listed) Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.toString());
        if (on) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.i(TAG, "service connected");
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        sensorManager = getSystemService(SensorManager.class);
        if (!screenReceiverRegistered) {
            IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            sf.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenReceiver, sf);
            screenReceiverRegistered = true;
        }
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) {
            for (InputMethodInfo info : imm.getInputMethodList()) imePackages.add(info.getPackageName());
        }
        // No window event arrives until something changes, so start from whatever is on screen now.
        String pkg = activeWindowPackage();
        if (pkg != null && !imePackages.contains(pkg) && !SYSTEM_UI.equals(pkg)) {
            foregroundPkg = pkg;
            syncAutoRotate(pkg);
        }
        if (!isGemini(foregroundPkg)) snapshotNonGeminiRecordings();
        changed();
    }

    private String activeWindowPackage() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            CharSequence p = root == null ? null : root.getPackageName();
            return p == null ? null : p.toString();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onDestroy() {
        liveBg.shutdownNow();
        super.onDestroy();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        restoreAutoRotate();
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
            screenReceiverRegistered = false;
        }
        stopLiveWait();
        cancelCenterRecents();
        clearStayAwakeInternal();
        if (holdLaunch != null) { handler.removeCallbacks(holdLaunch); holdLaunch = null; }
        sideButtonPolicy.reset();
        hideMessage();
        changed();
        return super.onUnbind(intent);
    }

    static boolean isStayAwakeActive() {
        LockService s = instance;
        return s != null && s.stayAwakeKeeper != null;
    }

    static boolean toggleStayAwake() {
        LockService s = instance;
        if (s == null) return false;
        boolean next = s.stayAwakeKeeper == null;
        s.setStayAwakeInternal(next);
        changed();
        return next;
    }

    private void setStayAwakeInternal(boolean on) {
        handler.removeCallbacks(stayAwakeTimeout);
        if (!on) {
            clearStayAwakeInternal();
            return;
        }
        if (wm == null) return;
        if (stayAwakeKeeper == null) {
            View v = new View(this);
            try {
                wm.addView(v, overlay(1, 1));
                stayAwakeKeeper = v;
            } catch (Exception ignored) {
                return;
            }
        }
        handler.postDelayed(stayAwakeTimeout, STAY_AWAKE_MS);
    }

    private void clearStayAwakeInternal() {
        handler.removeCallbacks(stayAwakeTimeout);
        if (stayAwakeKeeper == null) return;
        try { if (wm != null) wm.removeView(stayAwakeKeeper); } catch (Exception ignored) {}
        stayAwakeKeeper = null;
    }

    private boolean isCameraPkg(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (CAMERA_PKGS.contains(pkg)) return true;
        String defCam = CameraLaunch.resolveDefaultCameraPackage(this);
        return pkg.equals(defCam);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        systemUiOnTop = SYSTEM_UI.equals(p);
        // Windows that pop up over an app don't change which app is in front:
        // a keyboard, the system volume / shade UI, or this service's own scroll indicator.
        if (imePackages.contains(p) || SYSTEM_UI.equals(p)) return;
        if (getPackageName().equals(p)) {
            CharSequence cls = event.getClassName();
            if (cls == null || !cls.toString().startsWith(getPackageName() + ".")) return;
        }
        boolean wasCamera = isCameraPkg(foregroundPkg);
        boolean wasRecents = RECENTS.equals(foregroundPkg);
        foregroundPkg = p;
        if (isCameraPkg(p) && !wasCamera) cameraEnteredMs = SystemClock.uptimeMillis();
        if (RECENTS.equals(p) && !wasRecents) {
            recentsEnteredMs = SystemClock.uptimeMillis();
            scheduleCenterRecents();
        } else if (!RECENTS.equals(p) && wasRecents) {
            cancelCenterRecents();
        }
        if (!isGemini(p)) snapshotNonGeminiRecordings();
        syncAutoRotate(p);
    }

    /**
     * Hardware accelerometer auto-rotator for landscape-friendly apps.
     * On the Rabbit R1 GSI, MTK's DEVICE_ORIENTATION sensor (type 27) never emits events, so
     * Android's built-in WindowOrientationListener stays stuck at sensor=-1. Reading the live
     * TYPE_ACCELEROMETER directly and driving USER_ROTATION gives smooth portrait <-> landscape
     * auto-rotate in ROTATE_APPS while keeping the sensor completely off everywhere else.
     */
    private void syncAutoRotate(String pkg) {
        if (!Settings.System.canWrite(this)) return;
        boolean wantRotate = ROTATE_APPS.contains(pkg);
        PowerManager pm = getSystemService(PowerManager.class);
        boolean screenOn = pm == null || pm.isInteractive();
        if (wantRotate && screenOn) {
            startAccelRotate();
        } else {
            restoreAutoRotate();
        }
    }

    private void startAccelRotate() {
        if (accelListening || sensorManager == null) return;
        Sensor accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accel == null) return;
        pendingRotation = -1;
        pendingRotationSinceMs = 0L;
        try {
            appliedRotation = Settings.System.getInt(getContentResolver(), Settings.System.USER_ROTATION, Surface.ROTATION_0);
        } catch (Exception ignored) {
            appliedRotation = Surface.ROTATION_0;
        }
        accelListening = sensorManager.registerListener(accelListener, accel, SensorManager.SENSOR_DELAY_UI);
    }

    private void stopAccelRotate() {
        if (!accelListening || sensorManager == null) return;
        sensorManager.unregisterListener(accelListener);
        accelListening = false;
        pendingRotation = -1;
    }

    private void onAccelSample(float[] v) {
        if (v == null || v.length < 3 || !accelListening) return;
        float ax = v[0], ay = v[1], az = v[2];
        // Ignore when device is held nearly flat (prevents erratic flips on a desk).
        if (Math.abs(az) > 7.8f) { pendingRotation = -1; return; }
        int candidate = -1;
        if (ax > 6.2f && ax > Math.abs(ay) * 1.35f) candidate = Surface.ROTATION_90;
        else if (ax < -6.2f && -ax > Math.abs(ay) * 1.35f) candidate = Surface.ROTATION_270;
        else if (ay > 6.2f && ay > Math.abs(ax) * 1.35f) candidate = Surface.ROTATION_0;
        if (candidate < 0 || candidate == appliedRotation) {
            pendingRotation = -1;
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (candidate != pendingRotation) {
            pendingRotation = candidate;
            pendingRotationSinceMs = now;
            return;
        }
        if (now - pendingRotationSinceMs >= ROTATE_HOLD_MS) {
            pendingRotation = -1;
            applyUserRotation(candidate);
        }
    }

    private void applyUserRotation(int rot) {
        if (!Settings.System.canWrite(this)) return;
        appliedRotation = rot;
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, rot);
        } catch (Exception ignored) {}
    }

    private void restoreAutoRotate() {
        stopAccelRotate();
        if (!Settings.System.canWrite(this)) return;
        if (appliedRotation != Surface.ROTATION_0) {
            applyUserRotation(Surface.ROTATION_0);
        } else {
            try {
                if (Settings.System.getInt(getContentResolver(), Settings.System.USER_ROTATION, 0) != 0) {
                    Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, 0);
                }
            } catch (Exception ignored) {}
        }
    }

    @Override public void onInterrupt() {}

    // A registered PressTarget means a launcher screen is resumed, even if no window event said so.
    private boolean launcherInFront() { return getPackageName().equals(foregroundPkg) || pressTarget != null; }

    /** The shade has input focus and the lock screen isn't up. Asks Android directly: no window event may have said so. */
    private boolean shadeOpen() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        return (km == null || !km.isKeyguardLocked()) && SYSTEM_UI.equals(activeWindowPackage());
    }

    /** Shade or keyguard showing: a synthetic swipe would drag them around, so leave the wheel alone. */
    private boolean scrollBlocked() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) return true;
        // The volume panel is systemui too but never takes focus; if it was the last window
        // event, the app underneath is still the active window, so the flag is stale.
        if (systemUiOnTop) {
            String active = activeWindowPackage();
            if (active != null && !SYSTEM_UI.equals(active)) systemUiOnTop = false;
        }
        return systemUiOnTop;
    }

    /** Side button key codes: remapped F12 or CipherOS/r1-muse PAIRING (scan 116). */
    static boolean isSideButton(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_F12 || keyCode == KeyEvent.KEYCODE_PAIRING;
    }

    /** Returns the configured long-press action/package (delegates to CharmConfig). */
    static String getLongPressTarget(Context context) {
        return CharmConfig.getLongPressAction(context);
    }

    static void setLongPressTarget(Context context, String pkg) {
        CharmConfig.setLongPressAction(context, pkg);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "key " + e + " fg=" + foregroundPkg);
        int dir = Wheel.direction(e);
        boolean up = dir < 0;
        if (dir != 0) {
            // Keep the up event with the original down, including across playback transitions.
            int slot = up ? 0 : 1;
            if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0)
                return wheelConsumed[slot];
            SideButtonPolicy.WheelAction chord =
                    sideButtonPolicy.onWheelDetent(dir, CharmConfig.isHoldOnRelease(this));
            if (chord != SideButtonPolicy.WheelAction.PASS_TO_NORMAL_WHEEL) {
                if (holdLaunch != null) { handler.removeCallbacks(holdLaunch); holdLaunch = null; }
                if (tapCommit != null) { handler.removeCallbacks(tapCommit); tapCommit = null; }
                tapCount = 0;
                pendingDetents = 0;
                if (chord == SideButtonPolicy.WheelAction.FIRE_HOLD_WHEEL_UP) {
                    executeConfiguredAction(CharmConfig.getHoldWheelUpAction(this),
                            MainActivity.PICKER_SLOT_HOLD_WHEEL_UP);
                } else if (chord == SideButtonPolicy.WheelAction.FIRE_HOLD_WHEEL_DOWN) {
                    executeConfiguredAction(CharmConfig.getHoldWheelDownAction(this),
                            MainActivity.PICKER_SLOT_HOLD_WHEEL_DOWN);
                }
                wheelConsumed[slot] = true;
                return true;
            }
            boolean nativeVolumeKey = (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN);
            wheelConsumed[slot] = routeWheel(up, nativeVolumeKey);
            return wheelConsumed[slot];
        }
        if (!isSideButton(code)) return super.onKeyEvent(e);
        if (e.getRepeatCount() > 0) return true;

        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (tapCommit != null) { handler.removeCallbacks(tapCommit); tapCommit = null; }
            if (holdLaunch != null) { handler.removeCallbacks(holdLaunch); holdLaunch = null; }
            sideButtonPolicy.onButtonDown();
            if (tapCount == 0) {
                f12StartedInCamera = cameraInFront() && (SystemClock.uptimeMillis() - cameraEnteredMs >= 700L);
            }
            // The press moves on to something else: drop queued scrolling and a Live launch still waiting for its button.
            pendingDetents = 0;
            cancelCenterRecents();
            stopLiveWait();
            hideMessage();
            final boolean holdOnRelease = CharmConfig.isHoldOnRelease(this);
            holdLaunch = () -> {
                holdLaunch = null;
                SideButtonPolicy.TimeoutAction ta = sideButtonPolicy.onHoldTimeout(holdOnRelease);
                if (ta == SideButtonPolicy.TimeoutAction.ARM_HAPTIC) {
                    tapCount = 0;
                    Haptics.play(this, "hold_ready");
                } else if (ta == SideButtonPolicy.TimeoutAction.FIRE_LONG_PRESS) {
                    tapCount = 0;
                    Haptics.play(this, "ptt_start");
                    executeConfiguredAction(CharmConfig.getLongPressAction(this), MainActivity.PICKER_SLOT_LONG);
                }
            };
            handler.postDelayed(holdLaunch, CharmConfig.getHoldMs(this));
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (holdLaunch != null) { handler.removeCallbacks(holdLaunch); holdLaunch = null; }
            SideButtonPolicy.UpAction ua = sideButtonPolicy.onButtonUp(CharmConfig.isHoldOnRelease(this));
            if (ua == SideButtonPolicy.UpAction.FIRE_LONG_PRESS) {
                tapCount = 0;
                Haptics.play(this, "ptt_start");
                executeConfiguredAction(CharmConfig.getLongPressAction(this), MainActivity.PICKER_SLOT_LONG);
                return true;
            }
            if (ua != SideButtonPolicy.UpAction.COUNT_SHORT_TAP) {
                return true;
            }
            tapCount++;
            if (tapCount >= 3) {
                tapCount = 0;
                if (silenceAlarm()) return true;
                executeConfiguredAction(CharmConfig.getTriplePressAction(this), MainActivity.PICKER_SLOT_TRIPLE);
            } else {
                final int taps = tapCount;
                final boolean allowShutter = f12StartedInCamera;
                tapCommit = () -> {
                    tapCount = 0;
                    tapCommit = null;
                    if (silenceAlarm()) return;
                    if (taps == 1) singlePress(allowShutter);
                    else if (cameraInFront()) { Haptics.play(this, "tick"); performGlobalAction(GLOBAL_ACTION_HOME); }
                    else if (shadeOpen()) { Haptics.play(this, "tick"); performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE); }
                    else executeConfiguredAction(CharmConfig.getDoublePressAction(this), MainActivity.PICKER_SLOT_DOUBLE);
                };
                handler.postDelayed(tapCommit, CharmConfig.getMultiTapMs(this));
            }
            return true;
        }
        return true;
    }

    /** Wheel down: older app. Wheel up: newer app, returning Home from the newest card (after 450 ms guard). */
    private void stepRecents(boolean older) {
        if (!older && !recentsCard(1)) {
            if (SystemClock.uptimeMillis() - recentsEnteredMs >= 450L) {
                Haptics.play(this, "tick");
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
            return;
        }
        if (!recentsCard(older ? -1 : 1) || !scrollRecents(older)) return;
        Haptics.play(this, "detent");
    }

    /** Opens the centered app card in Android's real Recents screen on single button press. */
    private boolean openCenteredRecentsCard() {
        AccessibilityNodeInfo root = recentsRoot();
        if (root == null) return false;
        int w = getResources().getDisplayMetrics().widthPixels;
        Rect r = new Rect();
        for (AccessibilityNodeInfo card : root.findAccessibilityNodeInfosByViewId(RECENTS + ":id/task")) {
            if (!card.isVisibleToUser()) continue;
            card.getBoundsInScreen(r);
            if (Math.abs(r.centerX() - w / 2) <= w / 4) {
                if (card.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                if (!r.isEmpty()) {
                    Path tap = new Path();
                    tap.moveTo(r.exactCenterX(), r.exactCenterY());
                    return dispatchGesture(new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(tap, 0L, 35L)).build(), null, null);
                }
            }
        }
        return false;
    }

    /** Is an app card in the middle (0), to its left (-1, older) or to its right (1, newer)? */
    private boolean recentsCard(int side) {
        AccessibilityNodeInfo root = recentsRoot();
        if (root == null) return false;
        int w = getResources().getDisplayMetrics().widthPixels;
        Rect r = new Rect();
        for (AccessibilityNodeInfo card : root.findAccessibilityNodeInfosByViewId(RECENTS + ":id/task")) {
            if (!card.isVisibleToUser()) continue;  // the launcher's own hidden task, or a card further away
            card.getBoundsInScreen(r);
            int off = r.centerX() - w / 2;
            if ((Math.abs(off) <= w / 4 ? 0 : off < 0 ? -1 : 1) == side) return true;
        }
        return false;
    }

    /**
     * One card along, by a sideways swipe: the recents list offers accessibility scroll actions but refuses them.
     * Steps that arrive during a swipe are dropped, so a fast spin can't run past the newest card.
     */
    private boolean scrollRecents(boolean older) {
        if (recentsSwiping) return false;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float y = dm.heightPixels * 0.5f, left = dm.widthPixels * 0.3f, right = dm.widthPixels * 0.7f;
        Path p = new Path();
        p.moveTo(older ? left : right, y);
        p.lineTo(older ? right : left, y);
        GestureResultCallback done = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { recentsSwiping = false; }
            @Override public void onCancelled(GestureDescription g) { recentsSwiping = false; }
        };
        final GestureDescription.StrokeDescription drag =
                new GestureDescription.StrokeDescription(p, 0L, RECENTS_SWIPE_MS, true);
        Path rest = new Path();
        rest.moveTo(older ? right : left, y);
        // Rest before lifting: a fling would skip past a card.
        final GestureDescription.StrokeDescription hold = drag.continueStroke(rest, 0L, SCROLL_HOLD_MS, false);
        GestureResultCallback afterDrag = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
                recentsSwiping = dispatchGesture(new GestureDescription.Builder().addStroke(hold).build(), done, null);
            }
            @Override public void onCancelled(GestureDescription g) { recentsSwiping = false; }
        };
        recentsSwiping = dispatchGesture(new GestureDescription.Builder().addStroke(drag).build(), afterDrag, null);
        return recentsSwiping;
    }

    private AccessibilityNodeInfo recentsRoot() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            return root != null && root.getPackageName() != null && RECENTS.contentEquals(root.getPackageName()) ? root : null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean silenceAlarm() {
        if (!MediaListener.silenceAlarm()) return false;
        Haptics.play(this, "confirm");
        return true;
    }

    private boolean cameraInFront() {
        if (launcherInFront() || shadeOpen()) return false;
        return isCameraPkg(foregroundPkg) || isCameraPkg(activeWindowPackage());
    }

    /** Triggers Aperture's or CipherOS CameraX's visible shutter button (photo shot or video start/stop). */
    private boolean triggerCameraShutter() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(CAMERA + ":id/shutterButton");
            if (clickVisibleShutter(nodes)) return true;
            AccessibilityNodeInfo fallback = findShutterNode(root, 0);
            if (fallback != null && clickShutterNode(fallback)) return true;
        } catch (Exception e) {
            Log.w(TAG, "camera shutter failed", e);
        }
        return false;
    }

    private boolean clickVisibleShutter(List<AccessibilityNodeInfo> nodes) {
        if (nodes == null) return false;
        for (AccessibilityNodeInfo btn : nodes) {
            if (btn != null && btn.isVisibleToUser() && btn.isEnabled() && clickShutterNode(btn)) return true;
        }
        return false;
    }

    private boolean clickShutterNode(AccessibilityNodeInfo btn) {
        if (btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Haptics.play(this, "confirm");
            return true;
        }
        Rect r = new Rect();
        btn.getBoundsInScreen(r);
        if (!r.isEmpty()) {
            Path tap = new Path();
            tap.moveTo(r.exactCenterX(), r.exactCenterY());
            dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(tap, 0L, 35L)).build(), null, null);
            Haptics.play(this, "confirm");
            return true;
        }
        return false;
    }

    private AccessibilityNodeInfo findShutterNode(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 18) return null;
        if (n.isVisibleToUser() && n.isEnabled() && n.isClickable()) {
            String id = n.getViewIdResourceName();
            if (id != null) {
                String low = id.toLowerCase(java.util.Locale.ROOT);
                if (low.contains("shutter") || low.contains("capture_button")
                        || low.contains("take_picture") || low.contains("take_photo")) return n;
            }
            CharSequence cd = n.getContentDescription();
            if (cd != null) {
                String s = cd.toString();
                String low = s.toLowerCase(java.util.Locale.ROOT);
                if (low.contains("shutter") || low.contains("take photo") || low.contains("capture")
                        || s.contains("シャッター") || s.contains("撮影") || s.contains("写真を撮る")) return n;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findShutterNode(n.getChild(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private void singlePress(boolean allowShutter) {
        if (allowShutter && cameraInFront() && triggerCameraShutter()) return;
        Haptics.play(this, "tick");
        if (RECENTS.equals(foregroundPkg) && openCenteredRecentsCard()) return;
        // The launcher stays resumed under the shade, so its own action would hit a screen the user can't see.
        if (launcherInFront() && shadeOpen()) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            // A dialog opened from the shade (Internet, for one) is Android's too but stays up: Back closes it.
            handler.postDelayed(() -> { if (launcherInFront() && shadeOpen()) performGlobalAction(GLOBAL_ACTION_BACK); }, 500L);
            return;
        }
        PressTarget target = pressTarget;
        if (launcherInFront() && target != null && target.onPress()) return;
        if (launcherInFront() && MainActivity.isWatchFaceInFront()) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    private final boolean[] wheelConsumed = new boolean[2];

    private boolean routeWheel(boolean up, boolean nativeVolumeKey) {
        cancelCenterRecents();
        WheelPolicy.Route audio = audioRoute();
        KeyguardManager km = getSystemService(KeyguardManager.class);
        boolean keyguardLocked = km != null && km.isKeyguardLocked();
        WheelPolicy.WheelAction action = WheelPolicy.decideWheel(
                audio,
                CharmConfig.isWheelVolumeOutside(this),
                nativeVolumeKey,
                launcherInFront(),
                WHEEL_APPS.contains(foregroundPkg),
                keyguardLocked,
                scrollBlocked());
        switch (action) {
            case PASS_THROUGH:
                return false;
            case VOLUME_VOICE:
            case VOLUME_MEDIA:
            case VOLUME_SUGGESTED: {
                pendingDetents = 0;
                AudioManager am = getSystemService(AudioManager.class);
                if (am != null) {
                    int dir = up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                    if (action == WheelPolicy.WheelAction.VOLUME_SUGGESTED) {
                        am.adjustSuggestedStreamVolume(dir, AudioManager.USE_DEFAULT_STREAM_TYPE,
                                AudioManager.FLAG_SHOW_UI);
                    } else {
                        int stream = action == WheelPolicy.WheelAction.VOLUME_VOICE
                                ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC;
                        am.adjustStreamVolume(stream, dir, AudioManager.FLAG_SHOW_UI);
                    }
                    Haptics.play(this, "detent");
                }
                return true;
            }
            case NAVIGATE_OR_SCROLL:
            default:
                if (RECENTS.equals(foregroundPkg)) stepRecents(!up);
                else if (isCameraPkg(foregroundPkg) && zoomCamera(up)) { /* handled */ }
                else if (GLIMPSE.equals(foregroundPkg) && stepGlimpsePhoto(!up)) { /* handled */ }
                else injectScroll(!up);
                return true;
        }
    }

    // Query the output at each detent. A stale, paused or buffering session is not proof of audio.
    private WheelPolicy.Route audioRoute() {
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return WheelPolicy.Route.NAVIGATE;
        boolean music = false, voice = false, communication = false;
        try {
            music = am.isMusicActive();
            int mode = am.getMode();
            communication = mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL;
            if (!music || communication) {
                for (android.media.AudioPlaybackConfiguration player : am.getActivePlaybackConfigurations()) {
                    switch (player.getAudioAttributes().getUsage()) {
                        case android.media.AudioAttributes.USAGE_MEDIA:
                        case android.media.AudioAttributes.USAGE_GAME:
                        case android.media.AudioAttributes.USAGE_ASSISTANT:
                        case android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE:
                            music = true;
                            break;
                        case android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION:
                            voice = true;
                            break;
                        default: break; // alerts and UI clicks must not capture the wheel
                    }
                }
            }
        } catch (RuntimeException unavailable) { /* retain the stream state if player details are restricted */ }
        return WheelPolicy.route(music, voice, communication, geminiLiveActive());
    }

    /** Recording session IDs owned by non-Gemini background apps (e.g. MuseRooms), ignored for Live detection. */
    private volatile Set<Integer> nonGeminiRecordingSessions = new HashSet<>();

    private void snapshotNonGeminiRecordings() {
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return;
        Set<Integer> ids = new HashSet<>();
        try {
            for (android.media.AudioRecordingConfiguration cfg : am.getActiveRecordingConfigurations()) {
                ids.add(cfg.getClientAudioSessionId());
            }
        } catch (Exception ignored) {}
        nonGeminiRecordingSessions = ids;
    }

    /** True while Gemini is in front and actively recording (Live voice session or voice dictation). */
    private boolean geminiLiveActive() {
        if (!GEMINI_HOST.equals(foregroundPkg) && !GEMINI.equals(foregroundPkg)) return false;
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return false;
        try {
            if (am.getMode() == AudioManager.MODE_IN_COMMUNICATION) return true;
            Set<Integer> ignored = nonGeminiRecordingSessions;
            for (android.media.AudioRecordingConfiguration cfg : am.getActiveRecordingConfigurations()) {
                if (!cfg.isClientSilenced() && !ignored.contains(cfg.getClientAudioSessionId())) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Pinch-zooms Aperture's live viewfinder with the scroll wheel (up = zoom in, down = zoom out).
     * Returns false when the viewfinder isn't visible (e.g. Aperture Settings), falling back to vertical scroll.
     */
    private boolean zoomCamera(boolean zoomIn) {
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Exception e) { return false; }
        if (root == null) return false;
        Rect vf = new Rect();
        boolean visible = false;
        List<AccessibilityNodeInfo> vfs = root.findAccessibilityNodeInfosByViewId(CAMERA + ":id/viewFinder");
        if (vfs != null) {
            for (AccessibilityNodeInfo n : vfs) {
                if (n != null && n.isVisibleToUser()) {
                    n.getBoundsInScreen(vf);
                    if (vf.width() > 120 && vf.height() > 120) { visible = true; break; }
                }
            }
        }
        if (!visible && !CAMERA.equals(foregroundPkg)) {
            visible = findCameraPreviewBounds(root, 0, vf);
        }
        if (!visible) return false;
        if (cameraZooming) return true;
        float cx = vf.exactCenterX();
        float cy = vf.exactCenterY();
        // CameraX PreviewView doubles pinch scale deltas (scaleFactor = 1 + (f - 1) * 2), and
        // ScaleGestureDetector consumes ~18px spanSlop before onScaleBegin. Keeping both fingers
        // well above minSpan and moving ~24px/finger yields ~1.25x incremental steps (6-7 detents
        // across the R1's 1.0x-4.0x zoom range instead of jumping straight from 1x to 4x).
        float d = getResources().getDisplayMetrics().density;
        float innerHalf = Math.min(vf.width() * 0.24f, 118f * d);
        float stepHalf = Math.max(20f, Math.min(vf.width() * 0.052f, 25f * d));
        float outerHalf = Math.min(vf.width() * 0.44f, innerHalf + stepHalf);
        float startOff = zoomIn ? innerHalf : outerHalf;
        float endOff = zoomIn ? outerHalf : innerHalf;
        Path p1 = new Path();
        p1.moveTo(cx - startOff, cy);
        p1.lineTo(cx - endOff, cy);
        Path p2 = new Path();
        p2.moveTo(cx + startOff, cy);
        p2.lineTo(cx + endOff, cy);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p1, 0L, 100L))
                .addStroke(new GestureDescription.StrokeDescription(p2, 0L, 100L))
                .build();
        GestureResultCallback cb = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { cameraZooming = false; }
            @Override public void onCancelled(GestureDescription d) { cameraZooming = false; }
        };
        cameraZooming = dispatchGesture(g, cb, null);
        if (cameraZooming) Haptics.play(this, "detent");
        return true;
    }

    private boolean findCameraPreviewBounds(AccessibilityNodeInfo n, int depth, Rect out) {
        if (n == null || depth > 16) return false;
        if (n.isVisibleToUser()) {
            String id = n.getViewIdResourceName();
            String cls = n.getClassName() == null ? "" : n.getClassName().toString();
            boolean looksPreview = (id != null && (id.toLowerCase(java.util.Locale.ROOT).contains("viewfinder")
                    || id.toLowerCase(java.util.Locale.ROOT).contains("preview")))
                    || cls.contains("PreviewView") || cls.contains("SurfaceView") || cls.contains("TextureView");
            if (looksPreview) {
                n.getBoundsInScreen(out);
                if (out.width() > 160 && out.height() > 160) return true;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            if (findCameraPreviewBounds(n.getChild(i), depth + 1, out)) return true;
        }
        return false;
    }

    /**
     * In Glimpse's full-screen photo viewer (horizontal ViewPager), steps next/previous photo on wheel.
     * Returns false in the Reels/Albums thumbnail grid or Settings so normal vertical scrolling runs.
     */
    private boolean stepGlimpsePhoto(boolean next) {
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Exception e) { return false; }
        if (root == null) return false;
        // Grid tabs always host childNavHostFragment / albumsFragment; full-screen viewer hides them and hosts ViewPager.
        List<AccessibilityNodeInfo> gridNav = root.findAccessibilityNodeInfosByViewId(GLIMPSE + ":id/childNavHostFragment");
        if (gridNav != null && !gridNav.isEmpty()) return false;
        if (!hasViewPager(root, 0)) return false;
        if (pagerSwiping) return true;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float y = dm.heightPixels * 0.5f;
        float left = dm.widthPixels * 0.22f;
        float right = dm.widthPixels * 0.78f;
        Path p = new Path();
        p.moveTo(next ? right : left, y);
        p.lineTo(next ? left : right, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0L, 140L))
                .build();
        GestureResultCallback cb = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { pagerSwiping = false; }
            @Override public void onCancelled(GestureDescription d) { pagerSwiping = false; }
        };
        pagerSwiping = dispatchGesture(g, cb, null);
        if (pagerSwiping) Haptics.play(this, "detent");
        return true;
    }

    private static boolean hasViewPager(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 24) return false;
        CharSequence cls = n.getClassName();
        if (cls != null && cls.toString().contains("ViewPager")) return true;
        CharSequence id = n.getViewIdResourceName();
        if (id != null && id.toString().toLowerCase(java.util.Locale.ROOT).contains("viewpager")) return true;
        for (int i = 0; i < n.getChildCount(); i++) {
            if (hasViewPager(n.getChild(i), depth + 1)) return true;
        }
        return false;
    }

    /** Top Y pixel of a visible soft keyboard (IME) window, or -1 if no keyboard is showing. */
    private int imeTopPx() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return -1;
            Rect r = new Rect();
            int bestTop = -1;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                w.getBoundsInScreen(r);
                if (r.height() > 60 && (bestTop < 0 || r.top < bestTop)) bestTop = r.top;
            }
            return bestTop;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Queues one detent; fast spins merge into the next stroke instead of cancelling the running one. */
    private void injectScroll(boolean scrollDown) {
        if (!foregroundPkg.equals(scrollPkg)) pendingDetents = 0;
        scrollPkg = foregroundPkg;
        pendingDetents += scrollDown ? 1 : -1;
        if (!scrollInFlight) dispatchNextScroll();
    }

    private void dispatchNextScroll() {
        int n = Math.max(-SCROLL_MAX_MERGED, Math.min(SCROLL_MAX_MERGED, pendingDetents));
        pendingDetents = 0;
        // Detents queued behind a running stroke must not land on whatever came to the front meanwhile.
        if (n != 0 && (!foregroundPkg.equals(scrollPkg) || launcherInFront() || scrollBlocked()
                || CharmConfig.isWheelVolumeOutside(this)
                || audioRoute() != WheelPolicy.Route.NAVIGATE)) n = 0;
        if (n == 0) { scrollInFlight = false; return; }
        int steps = Math.abs(n);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int imeTop = imeTopPx();
        float x = dm.widthPixels * 0.5f;
        float topBound = dm.heightPixels * 0.14f;
        float bottomBound = imeTop > 0 ? Math.min(dm.heightPixels * 0.90f, imeTop - 24f) : dm.heightPixels * 0.90f;
        if (bottomBound - topBound < 72f) { scrollInFlight = false; return; }
        float maxHalf = (bottomBound - topBound) * 0.45f;
        float half = Math.min(maxHalf, dm.heightPixels * SCROLL_STEP * steps * 0.5f);
        float mid = imeTop > 0 ? (topBound + bottomBound) * 0.5f : dm.heightPixels * 0.5f;
        // Scrolling down drags the content up.
        float startY = n > 0 ? mid + half : mid - half;
        float endY = n > 0 ? mid - half : mid + half;
        Path move = new Path();
        move.moveTo(x, startY);
        move.lineTo(x, endY);
        final GestureDescription.StrokeDescription drag = new GestureDescription.StrokeDescription(
                move, 0L, SCROLL_MOVE_MS + (steps - 1) * (SCROLL_MOVE_MS / 2), true);
        Path rest = new Path();
        rest.moveTo(x, endY);
        final GestureDescription.StrokeDescription hold = drag.continueStroke(rest, 0L, SCROLL_HOLD_MS, false);
        final GestureResultCallback next = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { dispatchNextScroll(); }
            @Override public void onCancelled(GestureDescription g) { dispatchNextScroll(); }
        };
        GestureResultCallback afterDrag = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
                if (!dispatchGesture(new GestureDescription.Builder().addStroke(hold).build(), next, null)) {
                    dispatchNextScroll();
                }
            }
            @Override public void onCancelled(GestureDescription g) { dispatchNextScroll(); }
        };
        scrollInFlight = dispatchGesture(new GestureDescription.Builder().addStroke(drag).build(), afterDrag, null);
        if (!scrollInFlight) pendingDetents = 0;
    }

    /** Executes a configured side-button action (long, double, or triple press). */
    private void executeConfiguredAction(String action, String pickerSlot) {
        if (CharmConfig.ACT_NONE.equals(action)) return;
        if (action == null || action.isEmpty()) {
            openGeminiLive();
            return;
        }
        switch (action) {
            case CharmConfig.ACT_QUICK_SETTINGS:
                Haptics.play(this, "confirm");
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
                return;
            case CharmConfig.ACT_NOTIFICATIONS:
                Haptics.play(this, "tick");
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                return;
            case CharmConfig.ACT_RECENTS:
                Haptics.play(this, "detent");
                performGlobalAction(GLOBAL_ACTION_RECENTS);
                return;
            case CharmConfig.ACT_BACK:
                Haptics.play(this, "tick");
                performGlobalAction(GLOBAL_ACTION_BACK);
                return;
            case CharmConfig.ACT_CAMERA:
                launchCameraFromService();
                return;
            case CharmConfig.ACT_MUSIC:
                launchMusicFromService();
                return;
            case CharmConfig.ACT_STAY_AWAKE: {
                boolean on = toggleStayAwake();
                Haptics.play(this, "confirm");
                showMessage(getString(on ? R.string.msg_stay_awake_on : R.string.msg_stay_awake_off));
                return;
            }
            case CharmConfig.ACT_VOLUME: {
                Haptics.play(this, "tick");
                AudioManager am = getSystemService(AudioManager.class);
                if (am != null) {
                    am.adjustSuggestedStreamVolume(
                            AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE,
                            AudioManager.FLAG_SHOW_UI);
                }
                return;
            }
            case CharmConfig.ACT_SCREENSHOT: {
                Haptics.play(this, "confirm");
                hideMessage();
                handler.post(() -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT));
                return;
            }
            case CharmConfig.ACT_SLEEP: {
                Haptics.play(this, "tick");
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                return;
            }
            default:
                break;
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage(action);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try {
                CharmConfig.recordLaunch(this, action);
                startActivity(launch);
                return;
            } catch (Exception e) {
                Log.w(TAG, "button target failed: " + action, e);
            }
        }
        Haptics.play(this, "confirm");
        showMessage(getString(R.string.msg_long_press_app_missing));
        Intent guide = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PICKER, pickerSlot);
        try { startActivity(guide); } catch (Exception ignored) {}
    }

    private void launchCameraFromService() {
        if (!CameraLaunch.openFromContext(this, false)) {
            showMessage(getString(R.string.toast_camera_unavailable));
        }
    }

    private void launchMusicFromService() {
        Intent m = getPackageManager().getLaunchIntentForPackage(CharmConfig.YT_MUSIC);
        String pkg = CharmConfig.YT_MUSIC;
        if (m == null) {
            m = getPackageManager().getLaunchIntentForPackage(CharmConfig.GRAMOPHONE);
            pkg = CharmConfig.GRAMOPHONE;
        }
        if (m == null) {
            m = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC);
            pkg = null;
        }
        try {
            if (pkg != null) CharmConfig.recordLaunch(this, pkg);
            startActivity(m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {}
    }

    /** Orb or side-button hold: open Gemini behind a seamless pixel-matched Orb veil and click Live off the main thread. */
    static boolean openGeminiLive() { return openGeminiLive(null); }

    static boolean openGeminiLive(Rect anchor) {
        LockService s = instance;
        if (s == null) return false;
        s.stopLiveWait();
        s.hideMessage();
        final int seq = ++s.liveSeq;
        s.liveRetryClicks = 0;
        s.liveImeBackTried = false;
        s.liveActiveSinceMs = 0L;
        s.liveDeadline = SystemClock.uptimeMillis() + LIVE_WAIT_MS;
        s.geminiSeen = false;
        if (!isGemini(s.foregroundPkg)) s.snapshotNonGeminiRecordings();
        s.keepScreenOn();
        s.showLiveStatus(anchor);
        s.pendingLaunch = () -> {
            if (seq != s.liveSeq) return;
            if (!s.launchGemini()) { s.stopLiveWait(); return; }
            s.scheduleLiveTry(seq, 230L);
        };
        s.handler.postDelayed(s.pendingLaunch, 90L);
        return true;
    }

    private final ExecutorService liveBg = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CharmLivePoll");
        t.setDaemon(true);
        return t;
    });
    private volatile int liveSeq = 0;
    private Runnable pendingLaunch;
    private Runnable pendingLiveTry;
    private Runnable pendingRevealLive;
    private long liveDeadline;
    private boolean geminiSeen;
    private boolean liveImeBackTried;
    private int liveRetryClicks = 0;
    private long liveActiveSinceMs = 0L;
    private LiveTransition liveStatus;
    private long liveClickedAt;
    private final Runnable uncover = this::hideLiveStatus;

    private void scheduleLiveTry(final int seq, long delayMs) {
        if (pendingLiveTry != null) handler.removeCallbacks(pendingLiveTry);
        pendingLiveTry = () -> {
            if (seq != liveSeq) return;
            liveBg.execute(() -> runLiveTry(seq));
        };
        handler.postDelayed(pendingLiveTry, delayMs);
    }

    private void scheduleRevealLive(final int seq, long delayMs) {
        if (pendingRevealLive != null) handler.removeCallbacks(pendingRevealLive);
        pendingRevealLive = () -> {
            if (seq != liveSeq) return;
            liveBg.execute(() -> runRevealLive(seq));
        };
        handler.postDelayed(pendingRevealLive, delayMs);
    }

    /**
     * Closes Gemini's in-app extract-mode input editor or LatinIME's fullscreen extract editor
     * so the collapsed input bar (and Live button) returns on screen without leaving Gemini.
     */
    private boolean dismissExtractEditor() {
        try {
            AccessibilityNodeInfo root = geminiRoot();
            if (root != null) {
                Rect r = new Rect();
                List<AccessibilityNodeInfo> checks = root.findAccessibilityNodeInfosByViewId(GEMINI_EXTRACT_DONE_ID);
                if (checks != null) {
                    for (AccessibilityNodeInfo btn : checks) {
                        if (isOnScreen(btn, r) && btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                    }
                }
            }
        } catch (Exception ignored) {}
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return false;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null) continue;
                List<AccessibilityNodeInfo> actions = r.findAccessibilityNodeInfosByViewId("android:id/inputExtractAction");
                if (actions != null) {
                    for (AccessibilityNodeInfo a : actions) {
                        if (a != null && a.isVisibleToUser() && a.isEnabled()
                                && a.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                    }
                }
                for (String doneLabel : new String[]{"Done", "完了"}) {
                    List<AccessibilityNodeInfo> done = r.findAccessibilityNodeInfosByText(doneLabel);
                    if (done != null) {
                        for (AccessibilityNodeInfo d : done) {
                            if (d != null && d.isVisibleToUser() && d.isEnabled() && d.isClickable()
                                    && d.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void runRevealLive(final int seq) {
        if (seq != liveSeq || liveStatus == null || !isGemini(foregroundPkg)) {
            handler.post(() -> { if (seq == liveSeq) stopLiveWait(); });
            return;
        }
        long now = SystemClock.uptimeMillis();
        long elapsed = now - liveClickedAt;
        boolean active = geminiLiveActive();
        int imeTop = imeTopPx();
        if (elapsed >= 650L && !active && liveRetryClicks < 2) {
            liveRetryClicks++;
            liveClickedAt = now;
            liveActiveSinceMs = 0L;
            if (dismissExtractEditor()) {
                handler.post(() -> { if (seq == liveSeq) scheduleRevealLive(seq, 220L); });
                return;
            }
            pressLiveButton(seq);
            handler.post(() -> { if (seq == liveSeq) scheduleRevealLive(seq, 200L); });
            return;
        }
        if (active && imeTop <= 0) {
            if (liveActiveSinceMs == 0L) liveActiveSinceMs = now;
            // Let Gemini's glowing Live bar finish its entrance layout before smoothly fading the veil.
            if (now - liveActiveSinceMs < 260L && elapsed < 2000L) {
                handler.post(() -> { if (seq == liveSeq) scheduleRevealLive(seq, 65L); });
                return;
            }
            handler.post(() -> {
                if (seq != liveSeq) return;
                fadeLiveStatus();
                stopLiveWaitKeepFade();
            });
            return;
        }
        liveActiveSinceMs = 0L;
        if (elapsed < 2000L) {
            handler.post(() -> { if (seq == liveSeq) scheduleRevealLive(seq, 70L); });
            return;
        }
        handler.post(() -> {
            if (seq != liveSeq) return;
            fadeLiveStatus();
            stopLiveWaitKeepFade();
        });
    }

    private void runLiveTry(final int seq) {
        if (seq != liveSeq) return;
        boolean gemini = isGemini(foregroundPkg);
        PowerManager pm = getSystemService(PowerManager.class);
        if ((geminiSeen && !gemini) || pm == null || !pm.isInteractive()) {
            handler.post(() -> { if (seq == liveSeq) stopLiveWait(); });
            return;
        }
        geminiSeen |= gemini;
        if (pressLiveButton(seq)) {
            liveClickedAt = SystemClock.uptimeMillis();
            liveActiveSinceMs = 0L;
            handler.post(() -> { if (seq == liveSeq) scheduleRevealLive(seq, 140L); });
            return;
        }
        if (gemini) {
            if (dismissExtractEditor()) {
                handler.post(() -> { if (seq == liveSeq) scheduleLiveTry(seq, 220L); });
                return;
            }
            if (imeTopPx() > 0 && !liveImeBackTried) {
                liveImeBackTried = true;
                handler.post(() -> {
                    if (seq != liveSeq) return;
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    scheduleLiveTry(seq, 260L);
                });
                return;
            }
            if (geminiLiveActive()) {
                handler.post(() -> {
                    if (seq != liveSeq) return;
                    fadeLiveStatus();
                    stopLiveWaitKeepFade();
                });
                return;
            }
        }
        long now = SystemClock.uptimeMillis();
        if (now < liveDeadline) {
            long delay = now < liveDeadline - LIVE_WAIT_MS + 2500L ? 110L : 260L;
            handler.post(() -> { if (seq == liveSeq) scheduleLiveTry(seq, delay); });
            return;
        }
        Log.w(TAG, "Gemini Live button not found, fg=" + foregroundPkg);
        handler.post(() -> {
            if (seq != liveSeq) return;
            Haptics.play(LockService.this, "confirm");
            showMessage(getString(geminiSeen ? R.string.msg_live_not_started : R.string.msg_gemini_not_opened));
            stopLiveWait();
        });
    }

    /** Invisible; holds the screen on during the wait, which can outlast the screen-off timer (15 s at its shortest). */
    private View screenKeeper;

    private static boolean isGemini(String pkg) {
        return GEMINI_HOST.equals(pkg) || GEMINI.equals(pkg);
    }

    private void stopLiveWaitKeepFade() {
        liveSeq++;
        liveRetryClicks = 0;
        liveActiveSinceMs = 0L;
        if (pendingLaunch != null) { handler.removeCallbacks(pendingLaunch); pendingLaunch = null; }
        if (pendingLiveTry != null) { handler.removeCallbacks(pendingLiveTry); pendingLiveTry = null; }
        if (pendingRevealLive != null) { handler.removeCallbacks(pendingRevealLive); pendingRevealLive = null; }
        if (screenKeeper == null) return;
        try { wm.removeView(screenKeeper); } catch (Exception ignored) {}
        screenKeeper = null;
    }

    private void stopLiveWait() {
        stopLiveWaitKeepFade();
        hideLiveStatus();
    }

    private void showLiveStatus(Rect anchor) {
        if (wm == null) return;
        LiveTransition veil = new LiveTransition(this, anchor);
        veil.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        veil.setOnClickListener(v -> stopLiveWait());
        WindowManager.LayoutParams lp = overlay(-1, -1);
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        lp.setFitInsetsTypes(0);
        lp.setTitle("Charm Live transition");
        try {
            wm.addView(veil, lp);
            liveStatus = veil;
            veil.begin();
            handler.postDelayed(uncover, 3800L);
        } catch (RuntimeException e) {
            hideLiveStatus();
        }
    }

    private void fadeLiveStatus() {
        LiveTransition veil = liveStatus;
        if (veil == null) return;
        liveStatus = null;
        handler.removeCallbacks(uncover);
        veil.setClickable(false);
        veil.animate().cancel();
        veil.animate().alpha(0f).setDuration(240L).setInterpolator(Ui.EMPHASIZED)
                .withLayer().withEndAction(() -> removeLiveStatus(veil)).start();
    }

    private void removeLiveStatus(LiveTransition veil) {
        veil.stop();
        try { wm.removeView(veil); } catch (RuntimeException ignored) {}
    }

    private void hideLiveStatus() {
        handler.removeCallbacks(uncover);
        if (liveStatus != null) removeLiveStatus(liveStatus);
        liveStatus = null;
    }

    private void keepScreenOn() {
        if (wm == null) return;
        View v = new View(this);
        try { wm.addView(v, overlay(1, 1)); screenKeeper = v; } catch (Exception ignored) {}
    }

    /** Untouchable overlay that keeps the screen on while it is up. */
    private static WindowManager.LayoutParams overlay(int w, int h) {
        return new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
    }

    private TextView message;
    private final Runnable hideMessage = this::hideMessage;

    /**
     * A short message over whatever is in front. Not a Toast: Android drops those from a background app that has no
     * notification permission.
     */
    private void showMessage(String text) {
        hideMessage();
        if (wm == null) return;
        TextView t = Ui.text(this, text, Ui.sc(this, 22f), Ui.BOLD, Ui.ON_AMBER);
        t.setPadding(Ui.sc(this, 28), Ui.sc(this, 20), Ui.sc(this, 28), Ui.sc(this, 20));
        t.setLineSpacing(Ui.sc(this, 6f), 1f);
        t.setBackground(Ui.rounded(Ui.AMBER_TONAL, Ui.sc(this, 28f)));
        WindowManager.LayoutParams lp = overlay(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        try { wm.addView(t, lp); } catch (Exception e) { return; }
        message = t;
        handler.postDelayed(hideMessage, MESSAGE_MS);
    }

    private void hideMessage() {
        handler.removeCallbacks(hideMessage);
        if (message == null) return;
        try { wm.removeView(message); } catch (Exception ignored) {}
        message = null;
    }

    private AccessibilityNodeInfo geminiRoot() {
        try {
            AccessibilityNodeInfo active = getRootInActiveWindow();
            if (active != null && active.getPackageName() != null
                    && isGemini(active.getPackageName().toString())) return active;
        } catch (Exception ignored) {}
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return null;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null
                        && isGemini(r.getPackageName().toString())) return r;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean isOnScreen(AccessibilityNodeInfo n, Rect out) {
        if (n == null || !n.isVisibleToUser() || !n.isEnabled()) return false;
        n.getBoundsInScreen(out);
        if (out.width() <= 0 || out.height() <= 0) return false;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return out.right > 0 && out.bottom > 0 && out.left < dm.widthPixels && out.top < dm.heightPixels;
    }

    private boolean pressLiveButton(final int seq) {
        AccessibilityNodeInfo root = geminiRoot();
        if (root == null) return false;
        Rect liveBounds = new Rect();
        AccessibilityNodeInfo live = null;
        boolean byId = false;
        // Fast path: 1 Binder IPC via view ID instead of traversing 400+ nodes.
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(GEMINI_LIVE_BTN_ID);
        if (nodes != null) {
            for (AccessibilityNodeInfo candidate : nodes) {
                if (isOnScreen(candidate, liveBounds)) { live = candidate; byId = true; break; }
            }
        }
        if (live == null) {
            for (String desc : new String[]{"Open Gemini Live", "Gemini Live を開く", "Gemini Liveを開く", "Gemini Live に切り替え"}) {
                live = findByDescription(root, desc, 0, liveBounds);
                if (live != null) break;
            }
        }
        if (live == null) return false;
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "live node found byId=" + byId + " bounds=" + liveBounds);
        }
        // If matched via the ComposeView container, prefer a clickable descendant inside its bounds.
        if (byId) {
            AccessibilityNodeInfo child = findClickableDescendant(live, liveBounds, 0);
            if (child != null && child.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        // Otherwise walk up at most 3 ancestors without climbing into a full-width bar/container.
        int maxW = Math.max(liveBounds.width() * 3, 160);
        int maxH = Math.max(liveBounds.height() * 3, 160);
        Rect pBounds = new Rect();
        AccessibilityNodeInfo cur = live;
        for (int up = 0; up <= 3 && cur != null; up++, cur = cur.getParent()) {
            cur.getBoundsInScreen(pBounds);
            if (pBounds.width() > maxW || pBounds.height() > maxH) break;
            if (cur.isClickable() && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        final float tapX = liveBounds.exactCenterX();
        final float tapY = liveBounds.exactCenterY();
        handler.post(() -> {
            if (seq != liveSeq) return;
            hideLiveStatus();
            Path tap = new Path();
            tap.moveTo(tapX, tapY);
            dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(tap, 0L, 40L)).build(), null, null);
        });
        return true;
    }

    private AccessibilityNodeInfo findClickableDescendant(AccessibilityNodeInfo n, Rect limit, int depth) {
        if (n == null || depth > 8) return null;
        Rect r = new Rect();
        if (n.isClickable() && isOnScreen(n, r)
                && r.left >= limit.left - 8 && r.top >= limit.top - 8
                && r.right <= limit.right + 8 && r.bottom <= limit.bottom + 8) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findClickableDescendant(n.getChild(i), limit, depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private AccessibilityNodeInfo findByDescription(AccessibilityNodeInfo n, String desc, int depth, Rect tmp) {
        if (n == null || depth > 64) return null;
        CharSequence d = n.getContentDescription();
        if (d != null && desc.contentEquals(d) && isOnScreen(n, tmp)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findByDescription(n.getChild(i), desc, depth + 1, tmp);
            if (hit != null) return hit;
        }
        return null;
    }

    private boolean launchGemini() {
        pauseMusicBriefly();
        Intent gemini = getPackageManager().getLaunchIntentForPackage(GEMINI);
        if (gemini != null) {
            gemini.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            try { startActivity(gemini); return true; } catch (Exception ignored) {}
        }
        return false;
    }

    private void pauseMusicBriefly() {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        final AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs).setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(c -> {}).build();
        am.requestAudioFocus(req);
        handler.postDelayed(() -> {
            try { am.abandonAudioFocusRequest(req); } catch (Exception ignored) {}
        }, 1200L);
    }
}
