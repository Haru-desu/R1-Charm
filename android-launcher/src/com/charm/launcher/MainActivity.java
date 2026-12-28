package com.charm.launcher;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gemini Charm Home — Native-First 480x640 Launcher:
 * Keeps Android's real status bar visible edge-to-edge and delegates Quick Settings, Notifications,
 * and Recents directly to Android SystemUI while owning the watch face, Gemini Live hero,
 * live media mini-player, and wheel-driven app deck.
 */
public class MainActivity extends Activity implements HoneycombView.Listener, LockService.PressTarget {
    static final String GEMINI = "com.google.android.apps.bard";
    static final String YT_MUSIC = "com.google.android.apps.youtube.music";
    static final String YOUTUBE = "com.google.android.youtube";
    static final String G_CLOCK = "com.google.android.deskclock";
    static final String G_CALENDAR = "com.google.android.calendar";
    static final String ETAR = "org.lineageos.etar";
    static final String CAMERA = "org.lineageos.aperture";
    private static final String TAG = "CharmHome";
    private static final long REFRESH_MS = 30_000L;

    private static volatile boolean resumed = false;
    private static volatile boolean gridShowing = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View watchFace;
    private FrameLayout gridLayer;
    private HoneycombView honeycomb;
    private OrbView orb;
    private TextView eventText, alarmText, offline;
    private LinearLayout mediaCard, idleQuickRow, leftRailPill;
    private ImageView mediaArt, mediaFallbackIcon, mediaPlayIcon, leftRailIcon;
    private FrameLayout mediaPlayBtn;
    private TextView mediaTitle, mediaSub, leftRailText;
    private boolean appsDirty = false;
    private boolean mediaShownOnce = false;
    private MediaSessionManager sessions;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private int appsGeneration = 0;
    private final Map<ComponentName, CachedIcon> iconCache = new HashMap<>();
    private String lastEvent, lastAlarm;
    private boolean alarmSilent = false;
    private boolean isCharging = false;
    private int noticeCount = 0;
    private String headphoneLabel = null;
    private boolean glancePending = false;
    private Bitmap lastMediaArt = null;
    private int lastMediaAccent = Ui.PRIMARY;

    private static final String BROWSER = "org.lineageos.jelly";
    private static final java.util.Set<String> HIDDEN = java.util.Set.of("com.android.calculator2", "com.android.documentsui");
    private static final Map<String, Integer> GLYPHS = new HashMap<>();
    static {
        GLYPHS.put(BROWSER, R.drawable.ic_globe);
        GLYPHS.put("com.android.settings", R.drawable.ic_settings);
        GLYPHS.put("com.android.documentsui", R.drawable.ic_folder);
        GLYPHS.put("com.android.calculator2", R.drawable.ic_calculator);
        GLYPHS.put(CAMERA, R.drawable.ic_camera);
        GLYPHS.put(ETAR, R.drawable.ic_calendar);
        GLYPHS.put("com.android.vending", R.drawable.ic_store);
    }

    private static final class CachedIcon {
        final long updated;
        final Bitmap mono, color;
        CachedIcon(long updated, Bitmap mono, Bitmap color) { this.updated = updated; this.mono = mono; this.color = color; }
    }

    static boolean isWatchFaceInFront() { return resumed && !gridShowing; }

    private final Runnable refresher = new Runnable() {
        @Override public void run() { refreshGlance(); handler.postDelayed(this, REFRESH_MS); }
    };
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { showBattery(i); }
    };
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (gridShowing) showGrid(false); }
    };
    private final Runnable reloadApps = () -> { if (resumed) loadApps(); else appsDirty = true; };
    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()) && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            handler.removeCallbacks(reloadApps);
            handler.postDelayed(reloadApps, 500);
        }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = l -> refreshMedia();

    private static final long OFFLINE_GRACE_MS = 2500L;
    private final Runnable showOffline = () -> offline.setVisibility(View.VISIBLE);
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { online(true); }
        @Override public void onLost(Network n) { online(false); }
    };
    private final Runnable countNotices = () -> bg.execute(() -> {
        int n = MediaListener.count();
        handler.post(() -> { noticeCount = n; refreshLeftRail(); });
    });

    private static final long SERVICE_WAIT_MS = 6000L;
    private final Runnable serviceStillOff = () -> { if (resumed && !LockService.isRunning()) openAccessibilitySettings(); };
    private final Runnable resetOrbConnecting = this::syncOrbState;

    private MediaController watched;
    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(android.media.session.PlaybackState s) { refreshMedia(); }
        @Override public void onMetadataChanged(MediaMetadata m) { refreshMedia(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        watchFace = buildWatchFace();
        gridLayer = buildGrid();
        root.addView(watchFace);
        root.addView(gridLayer);
        setContentView(root);
        Ui.edgeToEdge(this, watchFace, gridLayer);
        showGrid(false);
        sessions = getSystemService(MediaSessionManager.class);

        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(packageReceiver, pf);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        loadApps();
        setObsidianWallpaperOnce();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        LockService.pressTarget = this;
        handler.removeCallbacks(resetOrbConnecting);
        showBattery(registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        syncOrbState();
        if (!gridShowing) { orb.setActive(true); orb.pulseOnWake(); }
        try { sessions.addOnActiveSessionsChangedListener(sessionsChanged, Media.listener(this)); } catch (SecurityException ignored) {}
        if (appsDirty) loadApps();
        refreshLeftRail();
        LockService.observer = this::refreshLeftRail;
        MediaListener.observer = () -> {
            handler.removeCallbacks(countNotices);
            handler.postDelayed(countNotices, 200);
        };
        handler.post(countNotices);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        online(cm.getActiveNetwork() != null);
        cm.registerDefaultNetworkCallback(network, handler);
        refreshMedia();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (orb != null) orb.setActive(false);
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        handler.removeCallbacks(refresher);
        handler.removeCallbacks(resetOrbConnecting);
        MediaListener.observer = null;
        LockService.observer = null;
        handler.removeCallbacks(serviceStillOff);
        handler.removeCallbacks(countNotices);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
        handler.removeCallbacks(showOffline);
        unregisterReceiver(batteryReceiver);
        try { sessions.removeOnActiveSessionsChangedListener(sessionsChanged); } catch (Exception ignored) {}
        watch(null);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packageReceiver);
        unregisterReceiver(screenOff);
        handler.removeCallbacks(reloadApps);
        bg.shutdownNow();
        super.onDestroy();
    }

    private void syncOrbState() {
        if (orb != null) orb.setState(isCharging ? OrbView.State.CHARGING : OrbView.State.IDLE);
    }

    private void online(boolean yes) {
        handler.removeCallbacks(showOffline);
        if (yes) offline.setVisibility(View.GONE);
        else if (offline.getVisibility() != View.VISIBLE) handler.postDelayed(showOffline, OFFLINE_GRACE_MS);
    }

    /**
     * Left pill in the bottom action bar adapts to the single most useful live state:
     * 1. Buttons off (Amber restore pill)
     * 2. Waiting notifications (Sapphire tonal pill with unread sky dot)
     * 3. Connected headphones (Charcoal pill with sage icon + battery)
     * 4. Quiet fallback (Aperture shortcut when media is active, or "Notices")
     */
    private void refreshLeftRail() {
        leftRailPill.setOnLongClickListener(null);
        leftRailPill.setLongClickable(false);
        int rad = Ui.sc(this, 31);
        if (!LockService.isRunning()) {
            Ui.morph(leftRailPill, Ui.AMBER_TONAL, rad, true);
            leftRailIcon.setVisibility(View.GONE);
            leftRailText.setText("Buttons off");
            leftRailText.setTextColor(Ui.ON_AMBER);
            leftRailPill.setContentDescription("Buttons off, tap to turn on");
            leftRailPill.setOnClickListener(v -> turnOnButtonService());
            return;
        }
        if (noticeCount > 0) {
            Ui.morph(leftRailPill, Ui.PRIMARY_CONTAINER, rad, true);
            leftRailIcon.setVisibility(View.VISIBLE);
            leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_bell).mutate());
            leftRailIcon.getDrawable().setTint(Ui.PRIMARY);
            leftRailText.setText(noticeCount == 1 ? "1 new" : noticeCount + " new");
            leftRailText.setTextColor(Ui.ON_PRIMARY_CONTAINER);
            leftRailPill.setContentDescription(noticeCount == 1 ? "1 new notification" : noticeCount + " new notifications");
            leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openNotifications(); });
            return;
        }
        if (headphoneLabel != null) {
            Ui.morph(leftRailPill, Ui.TILE, rad, true);
            leftRailIcon.setVisibility(View.VISIBLE);
            leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_headphones).mutate());
            leftRailIcon.getDrawable().setTint(Ui.SECONDARY);
            leftRailText.setText(headphoneLabel);
            leftRailText.setTextColor(Ui.TEXT);
            leftRailPill.setContentDescription("Bluetooth audio: " + headphoneLabel);
            leftRailPill.setOnClickListener(v -> {
                Haptics.play(this, "tick");
                startSafely(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            });
            return;
        }
        if (watched == null) {
            // idleQuickRow already shows Camera, so bottom-left pulls down Android's native notification shade.
            Ui.morph(leftRailPill, Ui.TILE, rad, true);
            leftRailIcon.setVisibility(View.VISIBLE);
            leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_bell).mutate());
            leftRailIcon.getDrawable().setTint(Ui.TEXT_SUB);
            leftRailText.setText("Alerts");
            leftRailText.setTextColor(Ui.TEXT);
            leftRailPill.setContentDescription("Notifications");
            leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openNotifications(); });
            return;
        }
        Ui.morph(leftRailPill, Ui.TILE, rad, true);
        leftRailIcon.setVisibility(View.VISIBLE);
        leftRailIcon.setImageDrawable(getDrawable(R.drawable.ic_camera).mutate());
        leftRailIcon.getDrawable().setTint(Ui.PRIMARY);
        leftRailText.setText("Camera");
        leftRailPill.setContentDescription("Camera, hold for selfie");
        leftRailPill.setOnLongClickListener(this::openSelfie);
        leftRailText.setTextColor(Ui.TEXT);
        leftRailPill.setOnClickListener(v -> { Haptics.play(this, "tick"); openCamera(); });
    }

    private boolean openSelfie(View v) {
        CameraLaunch.open(this, true);
        return true;
    }

    private void openCamera() {
        CameraLaunch.open(this, false);
    }

    private void turnOnButtonService() {
        handler.removeCallbacks(serviceStillOff);
        if (LockService.isRunning()) { refreshLeftRail(); return; }
        if (!LockService.turnOn(this)) { openAccessibilitySettings(); return; }
        Haptics.play(this, "confirm");
        handler.postDelayed(serviceStillOff, SERVICE_WAIT_MS);
    }

    private void openAccessibilitySettings() {
        startSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showGrid(false);
    }

    @Override
    public void onBackPressed() {
        if (gridShowing) showGrid(false);
    }

    @Override
    public boolean onPress() {
        if (!gridShowing) return false;
        honeycomb.openFocused();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_F12 && !LockService.isRunning()) {
            if (e.getAction() == KeyEvent.ACTION_UP) { if (gridShowing) honeycomb.openFocused(); else turnOnButtonService(); }
            return true;
        }
        int dir = Wheel.direction(e);
        if (dir == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (!gridShowing) {
            if (dir > 0) {
                showGrid(true);
                Haptics.play(this, "detent");
            } else if ((Media.current(this) != null || noticeCount > 0) && LockService.openNotifications()) {
                Haptics.play(this, "detent");
            } else if (LockService.openRecents()) {
                Haptics.play(this, "detent");
            }
            return true;
        }
        if (dir < 0 && honeycomb.atStart()) {
            showGrid(false);
            Haptics.play(this, "tick");
            return true;
        }
        if (honeycomb.step(dir)) Haptics.play(this, "detent");
        return true;
    }

    private static final float SWIPE_UP_PX = 78f;
    private float touchX, touchY;
    private boolean swipeTracking = false, swipeTaken = false;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchX = e.getX(); touchY = e.getY();
            swipeTracking = !gridShowing;
            swipeTaken = false;
        }
        if (swipeTaken) return true;
        if (action == MotionEvent.ACTION_POINTER_DOWN) swipeTracking = false;
        if (swipeTracking && action == MotionEvent.ACTION_MOVE) {
            float up = touchY - e.getY();
            float dx = Math.abs(e.getX() - touchX);
            float thresh = Ui.sc(this, SWIPE_UP_PX);
            if (up > thresh && up > 1.35f * dx) {
                swipeTaken = true;
                cancelTouch(e);
                Haptics.play(this, "detent");
                LockService.openRecents();
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private void cancelTouch(MotionEvent e) {
        MotionEvent cancel = MotionEvent.obtain(e);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    @Override public void onOpen(ComponentName component) { launch(component); }

    private void showGrid(boolean show) {
        gridShowing = show;
        gridLayer.animate().cancel();
        watchFace.animate().cancel();
        if (show) {
            if (orb != null) orb.setActive(false);
            gridLayer.setVisibility(View.VISIBLE);
            gridLayer.setAlpha(0f);
            gridLayer.setTranslationY(Ui.sc(this, 24f));
            gridLayer.animate().alpha(1f).translationY(0f).setDuration(200L).setInterpolator(Ui.EMPHASIZED).start();
            watchFace.setVisibility(View.GONE);
        } else {
            watchFace.setVisibility(View.VISIBLE);
            watchFace.setAlpha(0f);
            watchFace.animate().alpha(1f).setDuration(180L).setInterpolator(Ui.EMPHASIZED).start();
            gridLayer.setVisibility(View.GONE);
            honeycomb.reset();
            if (orb != null && resumed) { orb.setActive(true); orb.pulseOnWake(); }
        }
    }

    private void triggerGeminiLive() {
        Haptics.play(this, "ptt_start");
        Rect anchor = null;
        if (orb != null && orb.getWidth() > 0 && orb.getHeight() > 0) {
            int[] loc = new int[2];
            orb.getLocationOnScreen(loc);
            anchor = new Rect(loc[0], loc[1], loc[0] + orb.getWidth(), loc[1] + orb.getHeight());
        }
        orb.setState(OrbView.State.CONNECTING);
        handler.removeCallbacks(resetOrbConnecting);
        handler.postDelayed(resetOrbConnecting, 5000L);
        if (!LockService.openGeminiLive(anchor)) launch(GEMINI);
    }

    // ---- Zero-Dead-Space Flagship Home -------------------------------------------------------

    private View buildWatchFace() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, Ui.sc(this, 8), 0, Ui.sc(this, 16));

        // 1. Sub-header below Android's real status bar (date + Offline/Charging pills only)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Ui.sc(this, 26), 0, Ui.sc(this, 26), 0);
        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEE, MMM d");
        date.setFormat24Hour("EEE, MMM d");
        date.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 18f));
        date.setTypeface(Ui.MEDIUM);
        date.setTextColor(Ui.TEXT_SUB);
        topBar.addView(date, new LinearLayout.LayoutParams(0, -2, 1f));

        offline = Ui.text(this, "Offline", Ui.sc(this, 16f), Ui.BOLD, Ui.ON_AMBER);
        offline.setBackground(Ui.rounded(Ui.AMBER_TONAL, Ui.sc(this, 16f)));
        offline.setPadding(Ui.sc(this, 12), Ui.sc(this, 5), Ui.sc(this, 12), Ui.sc(this, 5));
        offline.setOnClickListener(v -> startSafely(new Intent(Settings.Panel.ACTION_WIFI)));
        Ui.noFocus(offline);
        offline.setVisibility(View.GONE);
        topBar.addView(offline, new LinearLayout.LayoutParams(-2, -2));
        col.addView(topBar, new LinearLayout.LayoutParams(-1, Ui.sc(this, 34)));

        // 2. Sculptural Oversized 114px Centered Clock
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("H:mm");
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 114f));
        clock.setTypeface(Ui.REGULAR);
        clock.setLetterSpacing(-0.04f);
        clock.setFontFeatureSettings("tnum");
        clock.setIncludeFontPadding(false);
        clock.setTextColor(Ui.TEXT);
        clock.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Ui.sc(this, 4);
        col.addView(clock, clp);

        // 3. Optional Inline At-a-Glance Chips (Calendar + Alarm)
        eventText = Ui.text(this, "", Ui.sc(this, 17f), Ui.MEDIUM, Ui.TEXT);
        eventText.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 18f)));
        eventText.setPadding(Ui.sc(this, 16), Ui.sc(this, 6), Ui.sc(this, 16), Ui.sc(this, 6));
        eventText.setMinHeight(Ui.sc(this, 34));
        eventText.setSingleLine(true);
        eventText.setEllipsize(TextUtils.TruncateAt.END);
        eventText.setContentDescription("Next calendar event");
        eventText.setOnClickListener(v -> launch(
                getPackageManager().getLaunchIntentForPackage(G_CALENDAR) != null ? G_CALENDAR : ETAR));
        Ui.noFocus(eventText);
        eventText.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2, -2);
        elp.topMargin = Ui.sc(this, 4);
        elp.leftMargin = Ui.sc(this, 24);
        elp.rightMargin = Ui.sc(this, 24);
        col.addView(eventText, elp);

        alarmText = Ui.text(this, "", Ui.sc(this, 16f), Ui.MEDIUM, Ui.TEXT_SUB);
        alarmText.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 16f)));
        alarmText.setPadding(Ui.sc(this, 14), Ui.sc(this, 5), Ui.sc(this, 14), Ui.sc(this, 5));
        alarmText.setMinHeight(Ui.sc(this, 30));
        alarmText.setSingleLine(true);
        alarmText.setEllipsize(TextUtils.TruncateAt.END);
        alarmText.setContentDescription("Next alarm");
        alarmText.setOnClickListener(v -> {
            if (alarmSilent) startSafely(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, G_CLOCK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else launch(G_CLOCK);
        });
        Ui.noFocus(alarmText);
        alarmText.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
        alp.topMargin = Ui.sc(this, 4);
        alp.leftMargin = Ui.sc(this, 24);
        alp.rightMargin = Ui.sc(this, 24);
        col.addView(alarmText, alp);

        // 4. Full-Width Living GPU AGSL Vega Hero Stage (80px core inside ~3.08x oversized bleed)
        orb = new OrbView(this, Ui.sc(this, 80f));
        orb.setOnClickListener(v -> triggerGeminiLive());
        orb.setContentDescription("Open Gemini Live");
        Ui.noFocus(orb);
        col.addView(orb, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 5. Two-Row Zero-Truncation Expressive Bento Dock
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(Ui.sc(this, 22), 0, Ui.sc(this, 22), 0);

        // Row A1: Full-Width Pixel Live Media Mini-Player (shown whenever a media session exists)
        int cardH = Ui.sc(this, 78);
        mediaCard = new LinearLayout(this);
        mediaCard.setOrientation(LinearLayout.HORIZONTAL);
        mediaCard.setGravity(Gravity.CENTER_VERTICAL);
        mediaCard.setPadding(Ui.sc(this, 12), 0, Ui.sc(this, 14), 0);
        mediaCard.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));

        int artSz = Ui.sc(this, 54);
        FrameLayout artWrap = new FrameLayout(this);
        artWrap.setBackground(Ui.rounded(Ui.TILE_HIGH, Ui.sc(this, 18f)));
        mediaArt = new ImageView(this);
        mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mediaArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.sc(MainActivity.this, 18f));
            }
        });
        mediaArt.setClipToOutline(true);
        mediaArt.setVisibility(View.GONE);
        artWrap.addView(mediaArt, new FrameLayout.LayoutParams(-1, -1));
        mediaFallbackIcon = Ui.icon(this, R.drawable.ic_music, Ui.PRIMARY, Ui.sc(this, 24));
        artWrap.addView(mediaFallbackIcon, new FrameLayout.LayoutParams(Ui.sc(this, 24), Ui.sc(this, 24), Gravity.CENTER));
        mediaCard.addView(artWrap, new LinearLayout.LayoutParams(artSz, artSz));

        LinearLayout mTexts = new LinearLayout(this);
        mTexts.setOrientation(LinearLayout.VERTICAL);
        mTexts.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 10), 0);
        mediaTitle = Ui.text(this, "", Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT);
        mediaTitle.setGravity(Gravity.START);
        mediaTitle.setSingleLine(true);
        mediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        mediaSub = Ui.text(this, "", Ui.sc(this, 16f), Ui.REGULAR, Ui.TEXT_SUB);
        mediaSub.setGravity(Gravity.START);
        mediaSub.setSingleLine(true);
        mediaSub.setEllipsize(TextUtils.TruncateAt.END);
        mediaSub.setPadding(0, Ui.sc(this, 2), 0, 0);
        mTexts.addView(mediaTitle);
        mTexts.addView(mediaSub);
        mediaCard.addView(mTexts, new LinearLayout.LayoutParams(0, -2, 1f));

        // Inline play/pause tonal button right on Home!
        int playSz = Ui.sc(this, 48);
        mediaPlayBtn = new FrameLayout(this);
        mediaPlayBtn.setBackground(Ui.circle(Ui.PRIMARY));
        mediaPlayIcon = Ui.icon(this, R.drawable.ic_play, Ui.ON_PRIMARY, Ui.sc(this, 22));
        mediaPlayBtn.addView(mediaPlayIcon, new FrameLayout.LayoutParams(Ui.sc(this, 22), Ui.sc(this, 22), Gravity.CENTER));
        mediaPlayBtn.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            Media.playPause(watched);
        });
        mediaPlayBtn.setContentDescription("Play or pause");
        Ui.noFocus(mediaPlayBtn);
        Ui.springTouch(mediaPlayBtn);
        mediaCard.addView(mediaPlayBtn, new LinearLayout.LayoutParams(playSz, playSz));
        mediaCard.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            if (watched != null) launch(watched.getPackageName());
        });
        Ui.noFocus(mediaCard);
        Ui.springTouch(mediaCard);
        mediaCard.setVisibility(View.GONE);
        dock.addView(mediaCard, new LinearLayout.LayoutParams(-1, cardH));

        // Row A2: Idle Quick Duo (Music + Camera — shown cleanly when no media session is active)
        idleQuickRow = new LinearLayout(this);
        idleQuickRow.setOrientation(LinearLayout.HORIZONTAL);
        boolean hasYtMusic = getPackageManager().getLaunchIntentForPackage(YT_MUSIC) != null;
        View musicQuick = quickDockTile(R.drawable.ic_music, Ui.PRIMARY, "Music",
                hasYtMusic ? "YT Music" : "Audio",
                hasYtMusic ? () -> launch(YT_MUSIC)
                        : () -> startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        View camQuick = quickDockTile(R.drawable.ic_camera, Ui.TERTIARY, "Camera", "Hold for selfie", this::openCamera);
        camQuick.setOnLongClickListener(this::openSelfie);
        idleQuickRow.addView(musicQuick, new LinearLayout.LayoutParams(0, cardH, 1f));
        LinearLayout.LayoutParams cqLp = new LinearLayout.LayoutParams(0, cardH, 1f);
        cqLp.leftMargin = Ui.sc(this, 10);
        idleQuickRow.addView(camQuick, cqLp);
        dock.addView(idleQuickRow, new LinearLayout.LayoutParams(-1, -2));

        // Row B: Adaptive 3-Pill Bottom Rail ([ Notices / Audio / Camera ] · [ Apps ] · [ Controls ])
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.HORIZONTAL);
        rail.setGravity(Gravity.CENTER_VERTICAL);
        int railH = Ui.sc(this, 62);

        leftRailPill = new LinearLayout(this);
        leftRailPill.setOrientation(LinearLayout.HORIZONTAL);
        leftRailPill.setGravity(Gravity.CENTER);
        leftRailPill.setPadding(Ui.sc(this, 16), 0, Ui.sc(this, 16), 0);
        leftRailIcon = Ui.icon(this, R.drawable.ic_bell, Ui.PRIMARY, Ui.sc(this, 20));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.sc(this, 20), Ui.sc(this, 20));
        ilp.rightMargin = Ui.sc(this, 8);
        leftRailPill.addView(leftRailIcon, ilp);
        leftRailText = Ui.text(this, "", Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        leftRailText.setSingleLine(true);
        leftRailText.setEllipsize(TextUtils.TruncateAt.END);
        leftRailPill.addView(leftRailText);
        Ui.noFocus(leftRailPill);
        Ui.springTouch(leftRailPill);
        rail.addView(leftRailPill, new LinearLayout.LayoutParams(0, railH, 1.35f));

        LinearLayout appsPill = new LinearLayout(this);
        appsPill.setOrientation(LinearLayout.HORIZONTAL);
        appsPill.setGravity(Gravity.CENTER);
        appsPill.setBackground(Ui.rounded(Ui.TILE, railH / 2f));
        appsPill.addView(Ui.icon(this, R.drawable.ic_apps, Ui.SECONDARY, Ui.sc(this, 21)));
        TextView appsTxt = Ui.text(this, "Apps", Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        appsTxt.setPadding(Ui.sc(this, 8), 0, 0, 0);
        appsPill.addView(appsTxt);
        appsPill.setOnClickListener(v -> { Haptics.play(this, "tick"); showGrid(true); });
        appsPill.setContentDescription("Apps");
        Ui.noFocus(appsPill);
        Ui.springTouch(appsPill);
        LinearLayout.LayoutParams appsLp = new LinearLayout.LayoutParams(0, railH, 1.0f);
        appsLp.leftMargin = Ui.sc(this, 10);
        rail.addView(appsPill, appsLp);

        FrameLayout ctrlBtn = new FrameLayout(this);
        ctrlBtn.setBackground(Ui.circle(Ui.TILE));
        ctrlBtn.setContentDescription("Quick Settings");
        ctrlBtn.addView(Ui.icon(this, R.drawable.ic_controls, Ui.PRIMARY, Ui.sc(this, 23)),
                new FrameLayout.LayoutParams(Ui.sc(this, 23), Ui.sc(this, 23), Gravity.CENTER));
        ctrlBtn.setOnClickListener(v -> { Haptics.play(this, "tick"); openQuickSettings(); });
        Ui.noFocus(ctrlBtn);
        Ui.springTouch(ctrlBtn);
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(railH, railH);
        ctrlLp.leftMargin = Ui.sc(this, 10);
        rail.addView(ctrlBtn, ctrlLp);

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
        rLp.topMargin = Ui.sc(this, 10);
        dock.addView(rail, rLp);

        col.addView(dock, new LinearLayout.LayoutParams(-1, -2));
        return col;
    }

    private View quickDockTile(int iconRes, int tint, String title, String sub, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.sc(this, 18), 0, Ui.sc(this, 16), 0);
        box.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 28f)));
        box.addView(Ui.icon(this, iconRes, tint, Ui.sc(this, 24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 12), 0, 0, 0);
        TextView t = Ui.text(this, title, Ui.sc(this, 18f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        TextView s = Ui.text(this, sub, Ui.sc(this, 15f), Ui.REGULAR, Ui.GREY);
        s.setGravity(Gravity.START);
        texts.addView(t);
        texts.addView(s);
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        box.setOnClickListener(v -> { Haptics.play(this, "tick"); action.run(); });
        Ui.noFocus(box);
        Ui.springTouch(box);
        return box;
    }

    private void refreshGlance() {
        refreshMediaCard();
        if (glancePending) return;
        glancePending = true;
        bg.execute(() -> {
            String ev = Glance.nextEvent(this);
            String alarm = Glance.nextAlarm(this);
            boolean silent = alarm != null && Glance.alarmIsSilent(this);
            String al = silent ? alarm + " · may not ring" : alarm;
            Object[] hp = Glance.headphones(this);
            String hpText = null;
            if (hp != null) {
                int level = (Integer) hp[1];
                hpText = level >= 0 ? hp[0] + " · " + level + "%" : (String) hp[0];
            }
            final String nextHp = hpText;
            handler.post(() -> {
                glancePending = false;
                if (!resumed) return;
                if (!Objects.equals(ev, lastEvent)) {
                    lastEvent = ev;
                    eventText.setText(ev == null ? "" : ev);
                    eventText.setVisibility(ev == null ? View.GONE : View.VISIBLE);
                }
                if (!Objects.equals(al, lastAlarm)) {
                    lastAlarm = al;
                    alarmSilent = silent;
                    alarmText.setTextColor(silent ? Ui.ON_AMBER : Ui.TEXT_SUB);
                    alarmText.setBackground(Ui.rounded(silent ? Ui.AMBER_TONAL : Ui.TILE, Ui.sc(this, 18f)));
                    alarmText.setText(al == null ? "" : al);
                    alarmText.setVisibility(al == null ? View.GONE : View.VISIBLE);
                }
                if (!Objects.equals(nextHp, headphoneLabel)) {
                    headphoneLabel = nextHp;
                    refreshLeftRail();
                }
            });
        });
    }

    private void refreshMedia() {
        watch(Media.current(this));
        refreshMediaCard();
        refreshLeftRail();
    }

    private void watch(MediaController mc) {
        if (watched != null && (mc == null || !watched.getSessionToken().equals(mc.getSessionToken()))) {
            watched.unregisterCallback(mediaCallback);
            watched = null;
        }
        if (mc != null && watched == null) { watched = mc; mc.registerCallback(mediaCallback, handler); }
    }

    private void refreshMediaCard() {
        MediaController mc = watched;
        if (mc == null) {
            mediaCard.setVisibility(View.GONE);
            idleQuickRow.setVisibility(View.VISIBLE);
            return;
        }
        mediaCard.setVisibility(View.VISIBLE);
        idleQuickRow.setVisibility(View.GONE);

        boolean playing = Media.isPlaying(mc);
        MediaMetadata md = mc.getMetadata();
        Bitmap b = Media.art(md);
        if (b != lastMediaArt) {
            lastMediaArt = b;
            lastMediaAccent = Ui.sampleAccent(b);
        }
        int accent = lastMediaAccent;
        int onAccent = Ui.onPastel(accent);

        if (b != null) {
            mediaArt.setImageBitmap(b);
            mediaArt.setVisibility(View.VISIBLE);
            mediaFallbackIcon.setVisibility(View.GONE);
        } else {
            mediaArt.setVisibility(View.GONE);
            mediaFallbackIcon.setVisibility(View.VISIBLE);
            mediaFallbackIcon.getDrawable().setTint(accent);
        }

        // Smoothly morph warm album tint & inline Play/Pause squircle <-> circle
        int cardBg = playing ? blendDark(accent, 0.20f) : Ui.TILE;
        Ui.morph(mediaCard, cardBg, Ui.sc(this, 28f), mediaShownOnce);

        String track = Media.text(md, MediaMetadata.METADATA_KEY_TITLE);
        String artist = Media.text(md, MediaMetadata.METADATA_KEY_ARTIST);
        mediaTitle.setText(track.isEmpty() ? Media.appLabel(this, mc) : track);
        mediaSub.setText(artist.isEmpty() ? (playing ? "Playing" : "Paused") : artist + " · " + (playing ? "Playing" : "Paused"));

        Ui.morph(mediaPlayBtn, accent, Ui.sc(this, playing ? 15f : 24f), mediaShownOnce);
        mediaPlayIcon.setImageDrawable(getDrawable(playing ? R.drawable.ic_pause : R.drawable.ic_play).mutate());
        mediaPlayIcon.getDrawable().setTint(onAccent);
        mediaPlayBtn.setContentDescription(playing ? "Pause" : "Play");
        mediaShownOnce = true;
    }

    private static int blendDark(int accent, float t) {
        int r = Math.round(Color.red(Ui.TILE) * (1f - t) + Color.red(accent) * t);
        int g = Math.round(Color.green(Ui.TILE) * (1f - t) + Color.green(accent) * t);
        int b = Math.round(Color.blue(Ui.TILE) * (1f - t) + Color.blue(accent) * t);
        return Color.rgb(r, g, b);
    }

    private void showBattery(Intent bi) {
        if (bi == null) return;
        int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        syncOrbState();
    }

    // ---- Wear OS 6 Transforming App Wheel ----------------------------------------------------

    private FrameLayout buildGrid() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Ui.BG);
        honeycomb = new HoneycombView(this);
        honeycomb.setListener(this);
        layer.addView(honeycomb, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.sc(this, 18), Ui.sc(this, 10), Ui.sc(this, 24), Ui.sc(this, 10));
        top.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); showGrid(false); }));

        TextView title = Ui.text(this, "Apps", Ui.sc(this, 24f), Ui.MEDIUM, Ui.TEXT);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.sc(this, 14), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));
        layer.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        return layer;
    }

    private void loadApps() {
        appsDirty = false;
        final int gen = ++appsGeneration;
        bg.execute(() -> {
            List<HoneycombView.App> list;
            try { list = buildApps(); } catch (Exception e) {
                Log.w(TAG, "app list not loaded", e);
                handler.post(() -> appsDirty = true);
                return;
            }
            handler.post(() -> { if (gen == appsGeneration && !isDestroyed()) honeycomb.setApps(list); });
        });
    }

    private List<HoneycombView.App> buildApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<HoneycombView.App> first = new ArrayList<>(), rest = new ArrayList<>();
        List<String> pinned = java.util.Arrays.asList(GEMINI, YT_MUSIC, YOUTUBE, CAMERA, G_CALENDAR, ETAR, G_CLOCK);
        Map<ComponentName, CachedIcon> fresh = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (getPackageName().equals(pkg) || HIDDEN.contains(pkg)) continue;
            ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
            long updated;
            try { updated = pm.getPackageInfo(pkg, 0).lastUpdateTime; } catch (PackageManager.NameNotFoundException e) { continue; }
            CachedIcon ci = iconCache.get(cn);
            if (ci == null || ci.updated != updated) ci = safeIcon(pm, ri, updated);
            fresh.put(cn, ci);
            HoneycombView.App app = new HoneycombView.App(safeLabel(pm, ri), cn, ci.mono, ci.color);
            (pinned.contains(pkg) ? first : rest).add(app);
        }
        iconCache.clear();
        iconCache.putAll(fresh);
        java.text.Collator collator = java.text.Collator.getInstance();
        rest.sort((a, b) -> collator.compare(a.label, b.label));
        first.sort((a, b) -> pinned.indexOf(a.pkg) - pinned.indexOf(b.pkg));
        first.addAll(rest);
        return first;
    }

    private CachedIcon safeIcon(PackageManager pm, ResolveInfo ri, long updated) {
        String pkg = ri.activityInfo.packageName;
        try {
            return renderIcon(pkg, ri.loadIcon(pm), updated);
        } catch (Exception | OutOfMemoryError | StackOverflowError e) {
            Log.w(TAG, "icon failed: " + pkg, e);
            Bitmap color = HoneycombView.circleIcon(pm.getDefaultActivityIcon(), HoneycombView.ICON_PX);
            return new CachedIcon(updated, HoneycombView.grayscale(color), color);
        }
    }

    private static String safeLabel(PackageManager pm, ResolveInfo ri) {
        try { return ri.loadLabel(pm).toString(); } catch (Exception e) { return ri.activityInfo.packageName; }
    }

    private CachedIcon renderIcon(String pkg, android.graphics.drawable.Drawable icon, long updated) {
        int px = HoneycombView.ICON_PX;
        Bitmap color = BROWSER.equals(pkg)
                ? HoneycombView.monoIcon(null, getDrawable(GLYPHS.get(BROWSER)), px, Ui.PRIMARY, Ui.ON_PRIMARY)
                : HoneycombView.circleIcon(icon, px);
        if (GEMINI.equals(pkg)) return new CachedIcon(updated, color, color);
        Integer res = GLYPHS.get(pkg);
        boolean hasMono = icon instanceof android.graphics.drawable.AdaptiveIconDrawable
                && ((android.graphics.drawable.AdaptiveIconDrawable) icon).getMonochrome() != null;
        android.graphics.drawable.Drawable glyph = res != null && (BROWSER.equals(pkg) || !hasMono) ? getDrawable(res) : null;
        Bitmap mono = HoneycombView.monoIcon(icon, glyph, px);
        if (mono == null) mono = HoneycombView.grayscale(color);
        return new CachedIcon(updated, mono, color);
    }

    private void openNotifications() {
        if (!LockService.openNotifications()) {
            startSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private void openQuickSettings() {
        if (!LockService.openQuickSettings()) {
            startSafely(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private void launch(String pkg) {
        if (CAMERA.equals(pkg)) { openCamera(); return; }
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) startSafely(i);
    }

    private void launch(ComponentName component) {
        if (component == null) return;
        if (CAMERA.equals(component.getPackageName())) { openCamera(); return; }
        startSafely(Intent.makeMainActivity(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    }

    private void startSafely(Intent i) {
        try { startActivity(i); } catch (Exception ignored) {}
    }

    private void setObsidianWallpaperOnce() {
        final android.content.SharedPreferences prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        if (prefs.getBoolean("v96BlackWallpaperSet", false)) return;
        new Thread(() -> {
            try {
                Bitmap bg = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
                bg.eraseColor(Ui.BG);
                WallpaperManager.getInstance(this).setBitmap(bg, null, true,
                        WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                prefs.edit().putBoolean("v96BlackWallpaperSet", true).apply();
            } catch (Exception ignored) {}
        }, "wallpaper").start();
    }
}
