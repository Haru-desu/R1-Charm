package com.charm.launcher;

import android.app.Activity;
import android.app.LocaleManager;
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
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * R1 Charm — Icon-First 480x640 Launcher for Rabbit R1:
 * Top clock + date + battery % paired with a right-aligned Hero Favorite square icon,
 * 3x3 rounded-square icon grid with drag-and-drop swap & lock protection,
 * 5-button outlined dock (Volume sidebar, R1 Charm Settings, Notifications, Android Settings,
 * large Apps grid button), switchable Dark/Light/Midnight/Warm themes, and wheel-driven Apps deck.
 */
public class MainActivity extends Activity implements HoneycombView.Listener, LockService.PressTarget {
    static final String GEMINI = CharmConfig.GEMINI;
    static final String YT_MUSIC = CharmConfig.YT_MUSIC;
    static final String YOUTUBE = "com.google.android.youtube";
    static final String G_CLOCK = CharmConfig.CLOCK_AOSP;
    static final String G_CALENDAR = "com.google.android.calendar";
    static final String ETAR = CharmConfig.CALENDAR_ETAR;
    static final String CAMERA = CharmConfig.CAMERA_APERTURE;

    static final String EXTRA_OPEN_PICKER = "open_picker_slot";
    static final String PICKER_SLOT_LONG = "long";
    static final String PICKER_SLOT_DOUBLE = "double";
    static final String PICKER_SLOT_TRIPLE = "triple";
    static final String PICKER_SLOT_HOLD_WHEEL_UP = "hold_wheel_up";
    static final String PICKER_SLOT_HOLD_WHEEL_DOWN = "hold_wheel_down";
    static final String PICKER_SLOT_HERO = "hero";
    static final String PICKER_SLOT_HOME_PREFIX = "home_";
    static final String PICKER_SLOT_PINS = "pins";
    static final String PICKER_SLOT_HIDDEN = "hidden";
    static final String PICKER_SLOT_CUSTOM_ICONS = "custom_icons";
    static final String PICKER_SLOT_THEME = "theme";

    private static final int REQ_PICK_CUSTOM_ICON = 4101;
    private static final int REQ_IMPORT_THEME = 4102;
    private static final int REQ_EXPORT_THEME = 4103;
    private static final int SETTINGS_ROOT = 0;
    private static final int SETTINGS_HOME = 1;
    private static final int SETTINGS_BUTTONS = 2;
    private static final int SETTINGS_APPS = 3;

    private static final String STATE_SETTINGS_OPEN = "state_settings_open";
    private static final String STATE_SETTINGS_SECTION = "state_settings_section";
    private static final String STATE_THEME_PICKER_OPEN = "state_theme_picker_open";
    private static final String TAG = "CharmHome";
    private static final long REFRESH_MS = 30_000L;

    private static volatile boolean resumed = false;
    private static volatile boolean gridShowing = false;
    private static volatile boolean settingsShowing = false;
    private static volatile boolean pickerShowing = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View watchFace;
    private FrameLayout gridLayer;
    private FrameLayout settingsLayer;
    private FrameLayout pickerLayer;
    private ScrollView settingsScroll, pickerScroll;
    private LinearLayout settingsList, pickerList;
    private TextView settingsTitle, pickerTitle, pickerCurrent, sortToggleBtn;
    private HoneycombView honeycomb;
    private int settingsSection = SETTINGS_ROOT;
    private String pendingCustomIconPkg = null;
    private String pendingCustomIconLabel = null;

    private TextView eventText, alarmText, offline, batteryPill, stayAwakePill;
    private FrameLayout heroSlotContainer;
    private final LinearLayout[] homeGridRows = new LinearLayout[3];
    private FrameLayout dockNoticeBtn;
    private ImageView dockNoticeIcon;
    private TextView dockNoticeBadge;

    private AudioManager audioManager;
    private int lastNonZeroVol = -1;

    private int dragSourceSlot = Integer.MIN_VALUE;
    private boolean dragSwapped = false;
    private boolean dragDroppedOnSelf = false;
    private final Map<Integer, View> slotGuideViews = new HashMap<>();

    private final List<HoneycombView.App> allInstalledApps = new ArrayList<>();
    private final Map<String, HoneycombView.App> appByPkg = new HashMap<>();
    private Bitmap geminiLiveSquare;
    private boolean appsDirty = false;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private int appsGeneration = 0;
    private final Map<ComponentName, CachedIcon> iconCache = new HashMap<>();
    private String lastEvent, lastAlarm;
    private boolean alarmSilent = false;
    private boolean isCharging = false;
    private int batteryPct = -1;
    private int noticeCount = 0;
    private boolean glancePending = false;

    private String activePickerSlot = PICKER_SLOT_LONG;
    private boolean pickerReturnToSettings = false;

    private static final String BROWSER = CharmConfig.BROWSER_JELLY;
    private static final Set<String> DEFAULT_HIDDEN = Set.of("com.android.calculator2", "com.android.documentsui");
    private static final List<String> PRIORITY_PKGS = Arrays.asList(
            CharmConfig.OFFICIAL_MUSE, GEMINI, CharmConfig.MUSE_ROOMS, CharmConfig.R1_MUSE,
            YT_MUSIC, CharmConfig.GRAMOPHONE, YOUTUBE, CharmConfig.CAMERA_OPEN, CAMERA,
            CharmConfig.CAMERA_CIPHER, CharmConfig.WEATHER_BREEZY, CharmConfig.GALLERY_DOT,
            CharmConfig.BROWSER_PAGES, G_CALENDAR, ETAR, G_CLOCK);
    private static final Map<String, Integer> GLYPHS = new HashMap<>();
    static {
        GLYPHS.put(BROWSER, R.drawable.ic_globe);
        GLYPHS.put("com.android.settings", R.drawable.ic_settings);
        GLYPHS.put("com.android.documentsui", R.drawable.ic_folder);
        GLYPHS.put("com.android.calculator2", R.drawable.ic_calculator);
        GLYPHS.put(CharmConfig.CAMERA_OPEN, R.drawable.ic_camera);
        GLYPHS.put(CAMERA, R.drawable.ic_camera);
        GLYPHS.put(CharmConfig.CAMERA_CIPHER, R.drawable.ic_camera);
        GLYPHS.put(ETAR, R.drawable.ic_calendar);
        GLYPHS.put("com.android.vending", R.drawable.ic_store);
    }

    private static final class CachedIcon {
        final long updated;
        final Bitmap mono, color, square;
        CachedIcon(long updated, Bitmap mono, Bitmap color, Bitmap square) {
            this.updated = updated; this.mono = mono; this.color = color; this.square = square;
        }
    }

    static boolean isWatchFaceInFront() { return resumed && !gridShowing && !settingsShowing && !pickerShowing; }

    private final Runnable refresher = new Runnable() {
        @Override public void run() { refreshGlance(); handler.postDelayed(this, REFRESH_MS); }
    };
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { showBattery(i); }
    };
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (pickerShowing) showPicker(false);
            if (settingsShowing) showSettings(false);
            if (gridShowing) showGrid(false);
        }
    };
    private final Runnable reloadApps = () -> { if (resumed) loadApps(); else appsDirty = true; };
    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()) && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            handler.removeCallbacks(reloadApps);
            handler.postDelayed(reloadApps, 500);
        }
    };

    private static final long OFFLINE_GRACE_MS = 2500L;
    private final Runnable showOffline = () -> offline.setVisibility(View.VISIBLE);
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { online(true); }
        @Override public void onLost(Network n) { online(false); }
    };
    private final Runnable countNotices = () -> bg.execute(() -> {
        int n = MediaListener.count();
        handler.post(() -> { noticeCount = n; refreshNoticeDock(); });
    });

    private static final long SERVICE_WAIT_MS = 6000L;
    private final Runnable serviceStillOff = () -> { if (resumed && !LockService.isRunning()) openAccessibilitySettings(); };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applyConfiguredTheme(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        watchFace = buildWatchFace();
        gridLayer = buildGrid();
        settingsLayer = buildSettingsLayer();
        pickerLayer = buildPickerLayer();
        root.addView(watchFace);
        root.addView(gridLayer);
        root.addView(settingsLayer);
        root.addView(pickerLayer);
        setContentView(root);
        Ui.edgeToEdge(this, watchFace, gridLayer, settingsLayer, pickerLayer);

        boolean reopenSettings = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SETTINGS_OPEN, false);
        boolean reopenThemePicker = savedInstanceState != null && savedInstanceState.getBoolean(STATE_THEME_PICKER_OPEN, false);
        settingsSection = savedInstanceState != null
                ? savedInstanceState.getInt(STATE_SETTINGS_SECTION, SETTINGS_ROOT) : SETTINGS_ROOT;
        showGrid(false);
        showSettings(reopenSettings);
        if (reopenThemePicker) {
            openPickerFor(PICKER_SLOT_THEME, reopenSettings);
        } else {
            showPicker(false);
        }

        audioManager = getSystemService(AudioManager.class);

        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(packageReceiver, pf);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        loadApps();
        setObsidianWallpaperOnce();
        handleOpenPickerIntent(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_SETTINGS_OPEN, settingsShowing);
        outState.putInt(STATE_SETTINGS_SECTION, settingsSection);
        outState.putBoolean(STATE_THEME_PICKER_OPEN, pickerShowing && PICKER_SLOT_THEME.equals(activePickerSlot));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_CUSTOM_ICON && resultCode == RESULT_OK
                && data != null && data.getData() != null && pendingCustomIconPkg != null) {
            final String pkg = pendingCustomIconPkg;
            final String label = pendingCustomIconLabel != null ? pendingCustomIconLabel : pkg;
            final Uri uri = data.getData();
            pendingCustomIconPkg = null;
            pendingCustomIconLabel = null;
            bg.execute(() -> {
                boolean ok = CustomIcons.saveFromUri(this, pkg, uri);
                handler.post(() -> {
                    if (isDestroyed()) return;
                    if (ok) {
                        Haptics.play(this, "confirm");
                        Toast.makeText(this, getString(R.string.toast_custom_icon_saved, label),
                                Toast.LENGTH_SHORT).show();
                        loadApps();
                    } else {
                        Toast.makeText(this, R.string.toast_custom_icon_failed, Toast.LENGTH_SHORT).show();
                    }
                });
            });
            return;
        }
        if (requestCode == REQ_IMPORT_THEME && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            bg.execute(() -> {
                CustomThemes.Entry imported = CustomThemes.importFromUri(this, uri);
                handler.post(() -> {
                    if (isDestroyed()) return;
                    if (imported != null) {
                        CharmConfig.setCustomThemeId(this, imported.id);
                        Haptics.play(this, "confirm");
                        Toast.makeText(this, getString(R.string.toast_theme_imported, imported.spec.name),
                                Toast.LENGTH_SHORT).show();
                        recreate();
                    } else {
                        Toast.makeText(this, R.string.toast_theme_import_failed, Toast.LENGTH_SHORT).show();
                    }
                });
            });
            return;
        }
        if (requestCode == REQ_EXPORT_THEME && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            final ThemeSpec snap = Ui.snapshotCurrentTheme(activeThemeLabel());
            bg.execute(() -> {
                boolean ok = CustomThemes.exportToUri(this, snap, uri);
                handler.post(() -> {
                    if (isDestroyed()) return;
                    if (ok) {
                        Haptics.play(this, "confirm");
                        Toast.makeText(this, R.string.toast_theme_exported, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, R.string.toast_theme_export_failed, Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        LockService.pressTarget = this;
        showBattery(registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        if (appsDirty) loadApps();
        else applyAppListToViews();
        refreshHomeDynamic();
        refreshNoticeDock();
        LockService.observer = () -> handler.post(() -> {
            if (!resumed) return;
            refreshNoticeDock();
            refreshStayAwakeUi();
            if (settingsShowing) populateSettings();
        });
        MediaListener.observer = () -> {
            handler.removeCallbacks(countNotices);
            handler.postDelayed(countNotices, 200);
        };
        handler.post(countNotices);
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        online(cm.getActiveNetwork() != null);
        cm.registerDefaultNetworkCallback(network, handler);
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        handler.removeCallbacks(refresher);
        MediaListener.observer = null;
        LockService.observer = null;
        handler.removeCallbacks(serviceStillOff);
        handler.removeCallbacks(countNotices);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
        handler.removeCallbacks(showOffline);
        unregisterReceiver(batteryReceiver);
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

    private void online(boolean yes) {
        handler.removeCallbacks(showOffline);
        if (yes) offline.setVisibility(View.GONE);
        else if (offline.getVisibility() != View.VISIBLE) handler.postDelayed(showOffline, OFFLINE_GRACE_MS);
    }

    private void refreshNoticeDock() {
        if (dockNoticeBtn == null || dockNoticeIcon == null || dockNoticeBadge == null) return;
        int stroke = Math.max(1, Ui.sc(this, 1.5f));
        if (!LockService.isRunning()) {
            dockNoticeBtn.setBackground(Ui.outlinedCircle(Ui.AMBER_TONAL, Ui.AMBER_TONAL, stroke));
            dockNoticeIcon.getDrawable().setTint(Ui.ON_AMBER);
            dockNoticeBadge.setVisibility(View.GONE);
            dockNoticeBtn.setContentDescription(getString(R.string.cd_buttons_off));
            dockNoticeBtn.setOnClickListener(v -> turnOnButtonService());
            return;
        }
        if (noticeCount > 0) {
            dockNoticeBtn.setBackground(Ui.outlinedCircle(Ui.PRIMARY_CONTAINER, Ui.PRIMARY, stroke));
            dockNoticeIcon.getDrawable().setTint(Ui.PRIMARY);
            dockNoticeBadge.setText(noticeCount > 9 ? "9+" : String.valueOf(noticeCount));
            dockNoticeBadge.setVisibility(View.VISIBLE);
            dockNoticeBtn.setContentDescription(noticeCount == 1 ? getString(R.string.cd_notice_one)
                    : getString(R.string.cd_notice_many, noticeCount));
        } else {
            dockNoticeBtn.setBackground(Ui.outlinedCircle(Ui.TILE, Ui.BORDER, stroke));
            dockNoticeIcon.getDrawable().setTint(Ui.TEXT);
            dockNoticeBadge.setVisibility(View.GONE);
            dockNoticeBtn.setContentDescription(getString(R.string.cd_notifications));
        }
        dockNoticeBtn.setOnClickListener(v -> { Haptics.play(this, "tick"); openNotifications(); });
    }

    private void openCamera() {
        CameraLaunch.open(this, false);
    }

    private void openMusic() {
        if (CharmConfig.isInstalled(this, YT_MUSIC)) {
            launch(YT_MUSIC);
        } else if (CharmConfig.isInstalled(this, CharmConfig.GRAMOPHONE)) {
            launch(CharmConfig.GRAMOPHONE);
        } else {
            startSafely(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private void turnOnButtonService() {
        handler.removeCallbacks(serviceStillOff);
        if (LockService.isRunning()) { refreshNoticeDock(); return; }
        if (!LockService.turnOn(this)) { openAccessibilitySettings(); return; }
        Haptics.play(this, "confirm");
        handler.postDelayed(serviceStillOff, SERVICE_WAIT_MS);
    }

    private void openAccessibilitySettings() {
        startSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void handleOpenPickerIntent(Intent intent) {
        if (intent == null) return;
        String slot = intent.getStringExtra(EXTRA_OPEN_PICKER);
        if (slot != null && !slot.isEmpty()) {
            intent.removeExtra(EXTRA_OPEN_PICKER);
            openPickerFor(slot, false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_OPEN_PICKER)) {
            handleOpenPickerIntent(intent);
            return;
        }
        showPicker(false);
        showSettings(false);
        showGrid(false);
    }

    private void navigateBackInSettings() {
        if (settingsSection != SETTINGS_ROOT) {
            settingsSection = SETTINGS_ROOT;
            populateSettings();
            settingsScroll.scrollTo(0, 0);
        } else {
            showSettings(false);
        }
    }

    @Override
    public void onBackPressed() {
        if (pickerShowing) closePicker();
        else if (settingsShowing) navigateBackInSettings();
        else if (gridShowing) showGrid(false);
    }

    @Override
    public boolean onPress() {
        if (pickerShowing) { closePicker(); return true; }
        if (settingsShowing) { navigateBackInSettings(); return true; }
        if (!gridShowing) return false;
        honeycomb.openFocused();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (LockService.isSideButton(e.getKeyCode()) && !LockService.isRunning()) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (pickerShowing) closePicker();
                else if (settingsShowing) showSettings(false);
                else if (gridShowing) honeycomb.openFocused();
                else turnOnButtonService();
            }
            return true;
        }
        int dir = Wheel.direction(e);
        if (dir == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (pickerShowing) {
            pickerScroll.smoothScrollBy(0, dir * Ui.sc(this, 88));
            Haptics.play(this, "detent");
            return true;
        }
        if (settingsShowing) {
            settingsScroll.smoothScrollBy(0, dir * Ui.sc(this, 88));
            Haptics.play(this, "detent");
            return true;
        }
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
            swipeTracking = !gridShowing && !settingsShowing && !pickerShowing && dragSourceSlot == Integer.MIN_VALUE;
            swipeTaken = false;
        }
        if (swipeTaken) return true;
        if (action == MotionEvent.ACTION_POINTER_DOWN || dragSourceSlot != Integer.MIN_VALUE) swipeTracking = false;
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

    private void syncLayerVisibility() {
        watchFace.setVisibility(!gridShowing && !settingsShowing && !pickerShowing ? View.VISIBLE : View.GONE);
        gridLayer.setVisibility(gridShowing && !settingsShowing && !pickerShowing ? View.VISIBLE : View.GONE);
        settingsLayer.setVisibility(settingsShowing && !pickerShowing ? View.VISIBLE : View.GONE);
        pickerLayer.setVisibility(pickerShowing ? View.VISIBLE : View.GONE);
    }

    private void showGrid(boolean show) {
        gridShowing = show;
        gridLayer.animate().cancel();
        watchFace.animate().cancel();
        if (show) {
            updateSortButtonLabel();
            syncLayerVisibility();
            gridLayer.setAlpha(0f);
            gridLayer.setTranslationY(Ui.sc(this, 24f));
            gridLayer.animate().alpha(1f).translationY(0f).setDuration(200L).setInterpolator(Ui.EMPHASIZED).start();
        } else {
            syncLayerVisibility();
            watchFace.setAlpha(0f);
            watchFace.animate().alpha(1f).setDuration(180L).setInterpolator(Ui.EMPHASIZED).start();
            honeycomb.reset();
            refreshHomeDynamic();
        }
    }

    private void showSettings(boolean show) {
        settingsShowing = show;
        settingsLayer.animate().cancel();
        if (show) {
            populateSettings();
            settingsScroll.scrollTo(0, 0);
            syncLayerVisibility();
            settingsLayer.setAlpha(0f);
            settingsLayer.animate().alpha(1f).setDuration(180L).setInterpolator(Ui.EMPHASIZED).start();
        } else {
            settingsSection = SETTINGS_ROOT;
            syncLayerVisibility();
            refreshHomeDynamic();
        }
    }

    private void openPickerFor(String slot, boolean returnToSettings) {
        activePickerSlot = slot;
        pickerReturnToSettings = returnToSettings;
        showPicker(true);
    }

    private void closePicker() {
        showPicker(false);
        if (pickerReturnToSettings) {
            showSettings(true);
        } else {
            refreshHomeDynamic();
        }
    }

    private void showPicker(boolean show) {
        pickerShowing = show;
        pickerLayer.animate().cancel();
        if (show) {
            populatePicker();
            pickerScroll.scrollTo(0, 0);
            syncLayerVisibility();
            pickerLayer.setAlpha(0f);
            pickerLayer.animate().alpha(1f).setDuration(180L).setInterpolator(Ui.EMPHASIZED).start();
        } else {
            syncLayerVisibility();
        }
    }

    private void triggerGeminiLive(View anchorView) {
        Haptics.play(this, "ptt_start");
        Rect anchor = null;
        if (anchorView != null && anchorView.getWidth() > 0 && anchorView.getHeight() > 0) {
            int[] loc = new int[2];
            anchorView.getLocationOnScreen(loc);
            anchor = new Rect(loc[0], loc[1], loc[0] + anchorView.getWidth(), loc[1] + anchorView.getHeight());
        }
        CharmConfig.recordLaunch(this, GEMINI);
        if (!LockService.openGeminiLive(anchor)) launch(GEMINI);
    }

    private void runHomeAction(String target, View anchorView) {
        if (CharmConfig.ACT_NONE.equals(target)) return;
        if (target == null || target.isEmpty()) {
            triggerGeminiLive(anchorView);
            return;
        }
        switch (target) {
            case CharmConfig.ACT_CAMERA:
                openCamera();
                return;
            case CharmConfig.ACT_MUSIC:
                openMusic();
                return;
            case CharmConfig.ACT_QUICK_SETTINGS:
                openQuickSettings();
                return;
            case CharmConfig.ACT_NOTIFICATIONS:
                openNotifications();
                return;
            case CharmConfig.ACT_RECENTS:
                LockService.openRecents();
                return;
            case CharmConfig.ACT_BACK:
                onBackPressed();
                return;
            case CharmConfig.ACT_STAY_AWAKE: {
                if (!LockService.isRunning()) {
                    turnOnButtonService();
                    return;
                }
                boolean on = LockService.toggleStayAwake();
                Toast.makeText(this, getString(on ? R.string.msg_stay_awake_on : R.string.msg_stay_awake_off),
                        Toast.LENGTH_SHORT).show();
                refreshStayAwakeUi();
                return;
            }
            case CharmConfig.ACT_VOLUME:
                openVolumePanel();
                return;
            case CharmConfig.ACT_SCREENSHOT:
                if (!LockService.isRunning()) {
                    turnOnButtonService();
                    return;
                }
                LockService.takeScreenshot();
                return;
            case CharmConfig.ACT_SLEEP:
                if (!LockService.isRunning()) {
                    turnOnButtonService();
                    return;
                }
                LockService.sleepNow();
                return;
            default:
                launch(target);
        }
    }

    private void openVolumePanel() {
        if (audioManager == null) return;
        Haptics.play(this, "tick");
        try {
            audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
        } catch (Exception ignored) {}
    }

    private void toggleMuteVolume() {
        if (audioManager == null) return;
        Haptics.play(this, "confirm");
        try {
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (cur > 0) {
                lastNonZeroVol = cur;
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI);
            } else {
                int restore = lastNonZeroVol > 0 ? Math.min(lastNonZeroVol, max) : Math.max(1, max / 3);
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, AudioManager.FLAG_SHOW_UI);
            }
        } catch (Exception ignored) {}
    }

    // ---- R1 Charm 3x3 Icon-First Launcher Home ----------------------------------------------

    private View buildWatchFace() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.sc(this, 8), 0, Ui.sc(this, 14));

        int gridPadH = Ui.sc(this, 24);

        // 1. Top Header: Left (Date + Battery % + Large Clock) | Right (Hero Favorite aligned to Col 3)
        LinearLayout topHeader = new LinearLayout(this);
        topHeader.setOrientation(LinearLayout.HORIZONTAL);
        topHeader.setGravity(Gravity.CENTER_VERTICAL);
        topHeader.setPadding(gridPadH, Ui.sc(this, 4), gridPadH, Ui.sc(this, 4));

        LinearLayout clockCol = new LinearLayout(this);
        clockCol.setOrientation(LinearLayout.VERTICAL);
        clockCol.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        clockCol.setPadding(Ui.sc(this, 10), 0, Ui.sc(this, 6), 0);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);

        TextClock date = new TextClock(this);
        String dateFmt = getString(R.string.date_format);
        date.setFormat12Hour(dateFmt);
        date.setFormat24Hour(dateFmt);
        date.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 20f));
        date.setTypeface(Ui.MEDIUM);
        date.setTextColor(Ui.TEXT_SUB);
        date.setSingleLine(true);
        statusRow.addView(date);

        batteryPill = Ui.text(this, "", Ui.sc(this, 13f), Ui.MEDIUM, Ui.TEXT_SUB);
        batteryPill.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 10f)));
        batteryPill.setPadding(Ui.sc(this, 7), Ui.sc(this, 2), Ui.sc(this, 7), Ui.sc(this, 2));
        batteryPill.setVisibility(View.GONE);
        Ui.noFocus(batteryPill);
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(-2, -2);
        batLp.leftMargin = Ui.sc(this, 8);
        statusRow.addView(batteryPill, batLp);

        stayAwakePill = Ui.text(this, getString(R.string.stay_awake), Ui.sc(this, 12f), Ui.BOLD, Ui.ON_PRIMARY);
        stayAwakePill.setBackground(Ui.rounded(Ui.SECONDARY, Ui.sc(this, 12f)));
        stayAwakePill.setPadding(Ui.sc(this, 7), Ui.sc(this, 2), Ui.sc(this, 7), Ui.sc(this, 2));
        stayAwakePill.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            boolean on = LockService.toggleStayAwake();
            Toast.makeText(this, getString(on ? R.string.msg_stay_awake_on : R.string.msg_stay_awake_off),
                    Toast.LENGTH_SHORT).show();
            refreshStayAwakeUi();
        });
        Ui.noFocus(stayAwakePill);
        stayAwakePill.setVisibility(View.GONE);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, -2);
        swLp.leftMargin = Ui.sc(this, 6);
        statusRow.addView(stayAwakePill, swLp);

        offline = Ui.text(this, getString(R.string.offline), Ui.sc(this, 12f), Ui.BOLD, Ui.ON_AMBER);
        offline.setBackground(Ui.rounded(Ui.AMBER_TONAL, Ui.sc(this, 12f)));
        offline.setPadding(Ui.sc(this, 7), Ui.sc(this, 2), Ui.sc(this, 7), Ui.sc(this, 2));
        offline.setOnClickListener(v -> startSafely(new Intent(Settings.Panel.ACTION_WIFI)));
        Ui.noFocus(offline);
        offline.setVisibility(View.GONE);
        LinearLayout.LayoutParams offLp = new LinearLayout.LayoutParams(-2, -2);
        offLp.leftMargin = Ui.sc(this, 6);
        statusRow.addView(offline, offLp);

        clockCol.addView(statusRow, new LinearLayout.LayoutParams(-1, -2));

        // Dual-weight clock with theme-accent colon (Medium hours : Primary colon : Regular minutes)
        LinearLayout clockRow = new LinearLayout(this);
        clockRow.setOrientation(LinearLayout.HORIZONTAL);
        clockRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

        TextClock clockHour = new TextClock(this);
        clockHour.setFormat12Hour("h");
        clockHour.setFormat24Hour("H");
        clockHour.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 80f));
        clockHour.setTypeface(Ui.MEDIUM);
        clockHour.setLetterSpacing(-0.04f);
        clockHour.setFontFeatureSettings("tnum");
        clockHour.setIncludeFontPadding(false);
        clockHour.setTextColor(Ui.TEXT);
        clockRow.addView(clockHour);

        TextView colon = Ui.text(this, ":", Ui.sc(this, 74f), Ui.MEDIUM, Ui.PRIMARY);
        colon.setPadding(Ui.sc(this, 2), 0, Ui.sc(this, 2), Ui.sc(this, 6));
        clockRow.addView(colon);

        TextClock clockMin = new TextClock(this);
        clockMin.setFormat12Hour("mm");
        clockMin.setFormat24Hour("mm");
        clockMin.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 80f));
        clockMin.setTypeface(Ui.REGULAR);
        clockMin.setLetterSpacing(-0.04f);
        clockMin.setFontFeatureSettings("tnum");
        clockMin.setIncludeFontPadding(false);
        clockMin.setTextColor(Ui.TEXT);
        clockRow.addView(clockMin);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Ui.sc(this, 2);
        clockCol.addView(clockRow, clp);

        // Optional compact At-a-Glance chips (only shown when upcoming event / alarm exists)
        eventText = Ui.text(this, "", Ui.sc(this, 13f), Ui.MEDIUM, Ui.TEXT);
        eventText.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 12f)));
        eventText.setPadding(Ui.sc(this, 10), Ui.sc(this, 3), Ui.sc(this, 10), Ui.sc(this, 3));
        eventText.setSingleLine(true);
        eventText.setEllipsize(TextUtils.TruncateAt.END);
        eventText.setContentDescription(getString(R.string.cd_next_event));
        eventText.setOnClickListener(v -> launch(
                getPackageManager().getLaunchIntentForPackage(G_CALENDAR) != null ? G_CALENDAR : ETAR));
        Ui.noFocus(eventText);
        eventText.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2, -2);
        elp.topMargin = Ui.sc(this, 3);
        clockCol.addView(eventText, elp);

        alarmText = Ui.text(this, "", Ui.sc(this, 13f), Ui.MEDIUM, Ui.TEXT_SUB);
        alarmText.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 12f)));
        alarmText.setPadding(Ui.sc(this, 10), Ui.sc(this, 3), Ui.sc(this, 10), Ui.sc(this, 3));
        alarmText.setSingleLine(true);
        alarmText.setEllipsize(TextUtils.TruncateAt.END);
        alarmText.setContentDescription(getString(R.string.cd_next_alarm));
        alarmText.setOnClickListener(v -> {
            if (alarmSilent) startSafely(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, G_CLOCK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else launch(G_CLOCK);
        });
        Ui.noFocus(alarmText);
        alarmText.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
        alp.topMargin = Ui.sc(this, 3);
        clockCol.addView(alarmText, alp);

        topHeader.addView(clockCol, new LinearLayout.LayoutParams(0, -2, 2f));

        // Right 1/3 column: Hero Favorite slot aligned vertically with Column 3 of the 3x3 grid
        heroSlotContainer = new FrameLayout(this);
        topHeader.addView(heroSlotContainer, new LinearLayout.LayoutParams(0, -2, 1f));

        col.addView(topHeader, new LinearLayout.LayoutParams(-1, -2));

        // 2. Center Stage: 3x3 Square Rounded-Corner Icon Grid (no text labels; drag to swap)
        LinearLayout gridStage = new LinearLayout(this);
        gridStage.setOrientation(LinearLayout.VERTICAL);
        gridStage.setGravity(Gravity.CENTER);
        gridStage.setPadding(gridPadH, Ui.sc(this, 4), gridPadH, Ui.sc(this, 4));

        int rowH = Ui.sc(this, 94);
        int rowGap = Ui.sc(this, 14);
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            homeGridRows[r] = row;
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, rowH);
            if (r > 0) rlp.topMargin = rowGap;
            gridStage.addView(row, rlp);
        }
        col.addView(gridStage, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 3. Bottom 5-Button Outlined Dock:
        //    [ Volume ] [ R1 Settings ] [ Notifications ] [ Android Settings ]   [  Apps Grid  ]
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(Ui.sc(this, 20), 0, Ui.sc(this, 20), 0);

        int btnSz = Ui.sc(this, 56);
        int gap = Ui.sc(this, 10);
        int stroke = Math.max(1, Ui.sc(this, 1.5f));

        // (1) Volume Sidebar button
        FrameLayout volBtn = makeDockCircle(R.drawable.ic_volume, Ui.sc(this, 24),
                getString(R.string.cd_volume_panel), btnSz, stroke);
        volBtn.setOnClickListener(v -> openVolumePanel());
        volBtn.setOnLongClickListener(v -> { toggleMuteVolume(); return true; });
        dock.addView(volBtn, new LinearLayout.LayoutParams(btnSz, btnSz));

        // (2) R1 Charm Launcher Settings button
        FrameLayout charmSetBtn = makeDockCircle(R.drawable.ic_controls, Ui.sc(this, 24),
                getString(R.string.settings_title), btnSz, stroke);
        charmSetBtn.setOnClickListener(v -> { Haptics.play(this, "tick"); settingsSection = SETTINGS_ROOT; showSettings(true); });
        charmSetBtn.setOnLongClickListener(v -> { Haptics.play(this, "confirm"); openQuickSettings(); return true; });
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(btnSz, btnSz);
        csLp.leftMargin = gap;
        dock.addView(charmSetBtn, csLp);

        // (3) Notifications button (with unread badge / Accessibility off warning)
        dockNoticeBtn = new FrameLayout(this);
        dockNoticeBtn.setBackground(Ui.outlinedCircle(Ui.TILE, Ui.BORDER, stroke));
        dockNoticeIcon = Ui.icon(this, R.drawable.ic_bell, Ui.TEXT, Ui.sc(this, 24));
        dockNoticeBtn.addView(dockNoticeIcon, new FrameLayout.LayoutParams(Ui.sc(this, 24), Ui.sc(this, 24), Gravity.CENTER));
        dockNoticeBadge = Ui.text(this, "", Ui.sc(this, 11f), Ui.BOLD, Ui.ON_PRIMARY);
        dockNoticeBadge.setBackground(Ui.circle(Ui.PRIMARY));
        int bSz = Ui.sc(this, 20);
        FrameLayout.LayoutParams nbLp = new FrameLayout.LayoutParams(bSz, bSz, Gravity.TOP | Gravity.END);
        nbLp.topMargin = Ui.sc(this, 3);
        nbLp.rightMargin = Ui.sc(this, 3);
        dockNoticeBadge.setVisibility(View.GONE);
        dockNoticeBtn.addView(dockNoticeBadge, nbLp);
        Ui.noFocus(dockNoticeBtn);
        Ui.springTouch(dockNoticeBtn);
        LinearLayout.LayoutParams dnLp = new LinearLayout.LayoutParams(btnSz, btnSz);
        dnLp.leftMargin = gap;
        dock.addView(dockNoticeBtn, dnLp);

        // (4) Android System Settings button
        FrameLayout androidBtn = makeDockCircle(R.drawable.ic_android, Ui.sc(this, 26),
                getString(R.string.cd_android_settings), btnSz, stroke);
        androidBtn.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            startSafely(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        LinearLayout.LayoutParams anLp = new LinearLayout.LayoutParams(btnSz, btnSz);
        anLp.leftMargin = gap;
        dock.addView(androidBtn, anLp);

        // (5) Large Apps Grid Button (emphasized with elevated surface + accent border & icon)
        int appsH = Ui.sc(this, 58);
        FrameLayout appsBtn = new FrameLayout(this);
        int appsBorder = Ui.withAlpha(Ui.PRIMARY, Ui.IS_LIGHT ? 0.45f : 0.55f);
        appsBtn.setBackground(Ui.outlinedPill(Ui.TILE_HIGH, appsBorder, stroke, appsH / 2f));
        appsBtn.setContentDescription(getString(R.string.apps));
        appsBtn.addView(Ui.icon(this, R.drawable.ic_apps_grid, Ui.PRIMARY, Ui.sc(this, 28)),
                new FrameLayout.LayoutParams(Ui.sc(this, 28), Ui.sc(this, 28), Gravity.CENTER));
        appsBtn.setOnClickListener(v -> { Haptics.play(this, "tick"); showGrid(true); });
        Ui.noFocus(appsBtn);
        Ui.springTouch(appsBtn);
        LinearLayout.LayoutParams appsLp = new LinearLayout.LayoutParams(0, appsH, 1f);
        appsLp.leftMargin = Ui.sc(this, 14);
        dock.addView(appsBtn, appsLp);

        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
        dLp.topMargin = Ui.sc(this, 4);
        col.addView(dock, dLp);

        return col;
    }

    private FrameLayout makeDockCircle(int iconRes, int iconPx, String cd, int sizePx, int strokePx) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.outlinedCircle(Ui.TILE, Ui.BORDER, strokePx));
        f.setContentDescription(cd);
        f.addView(Ui.icon(this, iconRes, Ui.TEXT, iconPx),
                new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        Ui.noFocus(f);
        Ui.springTouch(f);
        return f;
    }

    private void refreshHomeDynamic() {
        refreshStayAwakeUi();
        refreshHomeGrid();
    }

    private void refreshStayAwakeUi() {
        if (stayAwakePill != null) {
            stayAwakePill.setVisibility(LockService.isStayAwakeActive() ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshHomeGrid() {
        if (heroSlotContainer == null) return;
        slotGuideViews.clear();
        heroSlotContainer.removeAllViews();
        int heroSz = Ui.sc(this, 94);
        int heroWrapSz = heroSz + Ui.sc(this, 12);
        View heroView = buildSquareHomeSlot(CharmConfig.SLOT_HERO, CharmConfig.getHomeHero(this), heroSz, true);
        heroSlotContainer.addView(heroView, new FrameLayout.LayoutParams(heroWrapSz, heroWrapSz, Gravity.CENTER));

        int cellIconSz = Ui.sc(this, 82);
        int cellWrapSz = cellIconSz + Ui.sc(this, 10);
        for (int r = 0; r < 3; r++) {
            LinearLayout row = homeGridRows[r];
            if (row == null) continue;
            row.removeAllViews();
            for (int c = 0; c < 3; c++) {
                int slotIdx = r * 3 + c;
                FrameLayout cell = new FrameLayout(this);
                View iconView = buildSquareHomeSlot(slotIdx, CharmConfig.getHomeSlot(this, slotIdx), cellIconSz, false);
                cell.addView(iconView, new FrameLayout.LayoutParams(cellWrapSz, cellWrapSz, Gravity.CENTER));
                row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
            }
        }
    }

    private View buildSquareHomeSlot(final int slotId, final String target, int sizePx, boolean isHero) {
        int wrapSz = sizePx + Ui.sc(this, isHero ? 12 : 10);
        float radius = sizePx * 0.24f;

        FrameLayout wrap = new FrameLayout(this);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);

        // Hero slot gets a subtle permanent accent ring so it reads immediately as the #1 favorite slot
        if (isHero) {
            View ring = new View(this);
            int ringStroke = Math.max(2, Ui.sc(this, 2f));
            int ringCol = Ui.withAlpha(Ui.PRIMARY, Ui.IS_LIGHT ? 0.55f : 0.65f);
            ring.setBackground(Ui.outlinedPill(Color.TRANSPARENT, ringCol, ringStroke, radius + Ui.sc(this, 5f)));
            wrap.addView(ring, new FrameLayout.LayoutParams(wrapSz, wrapSz, Gravity.CENTER));
        }

        // Dashed drop-target guide (hidden until a drag starts)
        View guide = new View(this);
        int gStroke = Math.max(2, Ui.sc(this, 2f));
        guide.setBackground(Ui.dashedOutline(
                Ui.withAlpha(Ui.PRIMARY, 0.55f), gStroke, radius + Ui.sc(this, 4f),
                Ui.sc(this, 8f), Ui.sc(this, 6f)));
        guide.setVisibility(View.INVISIBLE);
        wrap.addView(guide, new FrameLayout.LayoutParams(wrapSz, wrapSz, Gravity.CENTER));
        slotGuideViews.put(slotId, guide);

        FrameLayout box = new FrameLayout(this);
        Bitmap sq = squareIconForAction(target);
        if (sq != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(sq);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            int fill = CharmConfig.ACT_NONE.equals(target) ? Ui.TILE
                    : target.isEmpty() ? Ui.PRIMARY_CONTAINER : Ui.TILE_HIGH;
            int stroke = Math.max(1, Ui.sc(this, 1.5f));
            box.setBackground(Ui.outlinedPill(fill, Ui.BORDER, stroke, radius));
            if (!CharmConfig.ACT_NONE.equals(target)) {
                int glyphSz = Math.round(sizePx * 0.48f);
                int tint = CharmConfig.ACT_CAMERA.equals(target) ? Ui.TEXT
                        : CharmConfig.ACT_STAY_AWAKE.equals(target) ? Ui.SECONDARY : Ui.PRIMARY;
                box.addView(Ui.icon(this, glyphForAction(target), tint, glyphSz),
                        new FrameLayout.LayoutParams(glyphSz, glyphSz, Gravity.CENTER));
            }
        }
        if (Ui.IS_LIGHT) {
            box.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
                }
            });
            box.setElevation(Ui.sc(this, 3f));
        }

        box.setContentDescription(CharmConfig.actionLabel(this, target));
        box.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            runHomeAction(target, box);
        });
        box.setOnLongClickListener(v -> {
            if (CharmConfig.isHomeLocked(this)) {
                Haptics.play(this, "tick");
                Toast.makeText(this, R.string.toast_home_locked, Toast.LENGTH_SHORT).show();
                return true;
            }
            Haptics.play(this, "confirm");
            dragSourceSlot = slotId;
            dragSwapped = false;
            dragDroppedOnSelf = false;
            v.setAlpha(0.35f);
            boolean started = v.startDragAndDrop(null, new View.DragShadowBuilder(v), Integer.valueOf(slotId), 0);
            if (!started) {
                v.setAlpha(1f);
                dragSourceSlot = Integer.MIN_VALUE;
                openPickerFor(pickerSlotKey(slotId), false);
            }
            return true;
        });
        box.setOnDragListener((v, event) -> handleSlotDrag(slotId, v, radius, event));
        Ui.noFocus(box);
        Ui.springTouch(box);
        wrap.addView(box, new FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER));
        return wrap;
    }

    private boolean handleSlotDrag(int targetSlot, View v, float radius, DragEvent event) {
        View guide = slotGuideViews.get(targetSlot);
        int gStroke = Math.max(2, Ui.sc(this, 2f));
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                if (guide != null && targetSlot != dragSourceSlot) {
                    guide.setBackground(Ui.dashedOutline(
                            Ui.withAlpha(Ui.PRIMARY, 0.55f), gStroke, radius + Ui.sc(this, 4f),
                            Ui.sc(this, 8f), Ui.sc(this, 6f)));
                    guide.setVisibility(View.VISIBLE);
                }
                return true;
            case DragEvent.ACTION_DRAG_ENTERED:
                if (targetSlot != dragSourceSlot) {
                    v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(110L).setInterpolator(Ui.EMPHASIZED).start();
                    if (guide != null) {
                        guide.setBackground(Ui.outlinedPill(
                                Ui.withAlpha(Ui.PRIMARY, 0.14f), Ui.PRIMARY, gStroke, radius + Ui.sc(this, 4f)));
                    }
                }
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                v.animate().scaleX(1f).scaleY(1f).setDuration(110L).setInterpolator(Ui.EMPHASIZED).start();
                if (guide != null && targetSlot != dragSourceSlot) {
                    guide.setBackground(Ui.dashedOutline(
                            Ui.withAlpha(Ui.PRIMARY, 0.55f), gStroke, radius + Ui.sc(this, 4f),
                            Ui.sc(this, 8f), Ui.sc(this, 6f)));
                }
                return true;
            case DragEvent.ACTION_DROP:
                v.animate().scaleX(1f).scaleY(1f).setDuration(110L).setInterpolator(Ui.EMPHASIZED).start();
                if (dragSourceSlot != Integer.MIN_VALUE) {
                    if (targetSlot != dragSourceSlot) {
                        CharmConfig.swapHomeSlots(this, dragSourceSlot, targetSlot);
                        dragSwapped = true;
                        Haptics.play(this, "confirm");
                    } else {
                        dragDroppedOnSelf = true;
                    }
                }
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                v.setScaleX(1f);
                v.setScaleY(1f);
                if (guide != null) guide.setVisibility(View.INVISIBLE);
                if (targetSlot == dragSourceSlot) {
                    v.setAlpha(1f);
                    final int finished = dragSourceSlot;
                    final boolean swapped = dragSwapped;
                    final boolean selfDrop = dragDroppedOnSelf;
                    dragSourceSlot = Integer.MIN_VALUE;
                    dragSwapped = false;
                    dragDroppedOnSelf = false;
                    if (swapped) {
                        refreshHomeGrid();
                    } else if (selfDrop) {
                        openPickerFor(pickerSlotKey(finished), false);
                    }
                }
                return true;
            default:
                return true;
        }
    }

    private static String pickerSlotKey(int slotId) {
        return slotId == CharmConfig.SLOT_HERO ? PICKER_SLOT_HERO : (PICKER_SLOT_HOME_PREFIX + slotId);
    }

    private Bitmap squareIconForAction(String target) {
        if (target == null) return null;
        if (target.isEmpty()) {
            if (geminiLiveSquare != null) return geminiLiveSquare;
            HoneycombView.App gem = appByPkg.get(GEMINI);
            if (gem == null) return null;
            geminiLiveSquare = HoneycombView.withLiveBadge(gem.square);
            return geminiLiveSquare;
        }
        if (CharmConfig.ACT_CAMERA.equals(target)) {
            String defCam = CameraLaunch.resolveDefaultCameraPackage(this);
            if (defCam != null) {
                HoneycombView.App cam = appByPkg.get(defCam);
                if (cam != null) return cam.square;
            }
            for (String p : new String[]{CharmConfig.CAMERA_OPEN, CAMERA, CharmConfig.CAMERA_CIPHER}) {
                HoneycombView.App cam = appByPkg.get(p);
                if (cam != null) return cam.square;
            }
            return null;
        }
        if (CharmConfig.ACT_MUSIC.equals(target)) {
            for (String p : new String[]{YT_MUSIC, CharmConfig.GRAMOPHONE}) {
                HoneycombView.App m = appByPkg.get(p);
                if (m != null) return m.square;
            }
            return null;
        }
        if (target.startsWith("@")) return null;
        HoneycombView.App app = appByPkg.get(target);
        return app != null ? app.square : null;
    }

    private Bitmap iconForAction(String target) {
        if (target == null) return null;
        if (target.isEmpty()) {
            HoneycombView.App gem = appByPkg.get(GEMINI);
            return gem != null ? gem.color : null;
        }
        if (target.startsWith("@")) return null;
        HoneycombView.App app = appByPkg.get(target);
        return app != null ? app.color : null;
    }

    private int glyphForAction(String target) {
        if (target == null || target.isEmpty()) return R.drawable.ic_controls;
        switch (target) {
            case CharmConfig.ACT_CAMERA: return R.drawable.ic_camera;
            case CharmConfig.ACT_MUSIC: return R.drawable.ic_music;
            case CharmConfig.ACT_NOTIFICATIONS: return R.drawable.ic_bell;
            case CharmConfig.ACT_BACK: return R.drawable.ic_back;
            case CharmConfig.ACT_RECENTS: return R.drawable.ic_apps_grid;
            case CharmConfig.ACT_VOLUME: return R.drawable.ic_volume;
            case CharmConfig.ACT_SCREENSHOT: return R.drawable.ic_screenshot;
            case CharmConfig.ACT_SLEEP: return R.drawable.ic_sleep;
            case CharmConfig.ACT_QUICK_SETTINGS:
            case CharmConfig.ACT_STAY_AWAKE:
            default: return R.drawable.ic_controls;
        }
    }

    private void refreshGlance() {
        if (glancePending) return;
        glancePending = true;
        bg.execute(() -> {
            String ev = Glance.nextEvent(this);
            String alarm = Glance.nextAlarm(this);
            boolean silent = alarm != null && Glance.alarmIsSilent(this);
            String al = silent ? getString(R.string.alarm_may_not_ring, alarm) : alarm;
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
                    alarmText.setBackground(Ui.rounded(silent ? Ui.AMBER_TONAL : Ui.TILE, Ui.sc(this, 12f)));
                    alarmText.setText(al == null ? "" : al);
                    alarmText.setVisibility(al == null ? View.GONE : View.VISIBLE);
                }
            });
        });
    }

    private void showBattery(Intent bi) {
        if (bi == null) return;
        int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        int level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level >= 0 && scale > 0) {
            batteryPct = Math.round((level * 100f) / scale);
            String label = isCharging ? "⚡" + batteryPct + "%" : batteryPct + "%";
            batteryPill.setText(label);
            if (isCharging) {
                batteryPill.setTextColor(Ui.ON_PRIMARY);
                batteryPill.setBackground(Ui.rounded(Ui.SECONDARY, Ui.sc(this, 12f)));
            } else if (batteryPct <= 20) {
                batteryPill.setTextColor(Ui.ON_AMBER);
                batteryPill.setBackground(Ui.rounded(Ui.AMBER_TONAL, Ui.sc(this, 12f)));
            } else {
                batteryPill.setTextColor(Ui.TEXT_SUB);
                batteryPill.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 12f)));
            }
            batteryPill.setVisibility(View.VISIBLE);
        }
    }

    // ---- Wear OS 6 Transforming App Wheel (with full text labels) ---------------------------

    private FrameLayout buildGrid() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Ui.BG);
        honeycomb = new HoneycombView(this);
        honeycomb.setListener(this);
        layer.addView(honeycomb, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.sc(this, 16), Ui.sc(this, 10), Ui.sc(this, 16), Ui.sc(this, 10));
        top.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); showGrid(false); }));

        TextView title = Ui.text(this, getString(R.string.apps), Ui.sc(this, 22f), Ui.MEDIUM, Ui.TEXT);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.sc(this, 12), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));

        sortToggleBtn = Ui.text(this, "", Ui.sc(this, 14f), Ui.MEDIUM, Ui.TEXT_SUB);
        sortToggleBtn.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 19f)));
        sortToggleBtn.setPadding(Ui.sc(this, 12), 0, Ui.sc(this, 12), 0);
        sortToggleBtn.setMinHeight(Ui.sc(this, 38));
        sortToggleBtn.setOnClickListener(v -> {
            Haptics.play(this, "tick");
            int next = CharmConfig.getSortMode(this) == AppOrdering.SORT_RECENT
                    ? AppOrdering.SORT_NAME : AppOrdering.SORT_RECENT;
            CharmConfig.setSortMode(this, next);
            updateSortButtonLabel();
            applyAppListToViews();
        });
        Ui.noFocus(sortToggleBtn);
        Ui.springTouch(sortToggleBtn);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(-2, Ui.sc(this, 38));
        stLp.rightMargin = Ui.sc(this, 8);
        top.addView(sortToggleBtn, stLp);

        TextView settingsBtn = Ui.text(this, getString(R.string.settings_btn), Ui.sc(this, 15f), Ui.MEDIUM, Ui.PRIMARY);
        settingsBtn.setBackground(Ui.rounded(Ui.TILE_HIGH, Ui.sc(this, 19f)));
        settingsBtn.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 14), 0);
        settingsBtn.setMinHeight(Ui.sc(this, 38));
        settingsBtn.setOnClickListener(v -> { Haptics.play(this, "tick"); settingsSection = SETTINGS_ROOT; showSettings(true); });
        Ui.noFocus(settingsBtn);
        Ui.springTouch(settingsBtn);
        top.addView(settingsBtn, new LinearLayout.LayoutParams(-2, Ui.sc(this, 38)));

        layer.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        updateSortButtonLabel();
        return layer;
    }

    private void updateSortButtonLabel() {
        if (sortToggleBtn == null) return;
        boolean recent = CharmConfig.getSortMode(this) == AppOrdering.SORT_RECENT;
        sortToggleBtn.setText(recent ? R.string.sort_chip_recent : R.string.sort_chip_name);
    }

    // ---- 2-Level R1 Charm Settings Hub -------------------------------------------------------

    private FrameLayout buildSettingsLayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Ui.BG);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.sc(this, 18), Ui.sc(this, 10), Ui.sc(this, 24), Ui.sc(this, 8));
        top.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); navigateBackInSettings(); }));

        settingsTitle = Ui.text(this, getString(R.string.settings_title), Ui.sc(this, 21f), Ui.MEDIUM, Ui.TEXT);
        settingsTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        settingsTitle.setPadding(Ui.sc(this, 14), 0, 0, 0);
        top.addView(settingsTitle, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        settingsScroll = new ScrollView(this);
        settingsScroll.setVerticalScrollBarEnabled(false);
        settingsList = new LinearLayout(this);
        settingsList.setOrientation(LinearLayout.VERTICAL);
        settingsList.setPadding(Ui.sc(this, 20), Ui.sc(this, 6), Ui.sc(this, 20), Ui.sc(this, 28));
        settingsScroll.addView(settingsList, new FrameLayout.LayoutParams(-1, -2));
        col.addView(settingsScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        layer.addView(col, new FrameLayout.LayoutParams(-1, -1));
        layer.setVisibility(View.GONE);
        return layer;
    }

    private String themeLabel(int theme) {
        switch (theme) {
            case CharmConfig.THEME_LIGHT: return getString(R.string.theme_light);
            case CharmConfig.THEME_MIDNIGHT: return getString(R.string.theme_midnight);
            case CharmConfig.THEME_WARM: return getString(R.string.theme_warm);
            case CharmConfig.THEME_RABBIT: return getString(R.string.theme_rabbit);
            case CharmConfig.THEME_DARK:
            default: return getString(R.string.theme_dark);
        }
    }

    private String activeThemeLabel() {
        String customId = CharmConfig.getCustomThemeId(this);
        if (!customId.isEmpty()) {
            ThemeSpec custom = CustomThemes.loadById(this, customId);
            if (custom != null) return custom.name;
        }
        return themeLabel(CharmConfig.getTheme(this));
    }

    private String hapticLabel(int strength) {
        switch (strength) {
            case CharmConfig.HAPTIC_MEDIUM: return getString(R.string.haptic_medium);
            case CharmConfig.HAPTIC_STRONG: return getString(R.string.haptic_strong);
            case CharmConfig.HAPTIC_OFF: return getString(R.string.state_off);
            case CharmConfig.HAPTIC_WEAK:
            default: return getString(R.string.haptic_weak);
        }
    }

    private void openSettingsSection(int section) {
        settingsSection = section;
        populateSettings();
        settingsScroll.scrollTo(0, 0);
    }

    private void populateSettings() {
        settingsList.removeAllViews();
        if (settingsSection == SETTINGS_HOME) {
            settingsTitle.setText(R.string.cat_home_title);
            populateHomeSettings();
            return;
        }
        if (settingsSection == SETTINGS_BUTTONS) {
            settingsTitle.setText(R.string.cat_buttons_title);
            populateButtonSettings();
            return;
        }
        if (settingsSection == SETTINGS_APPS) {
            settingsTitle.setText(R.string.cat_apps_title);
            populateAppsSettings();
            return;
        }

        // Top-level Settings Menu (3 clean category cards fitting on one 480x640 screen)
        settingsTitle.setText(R.string.settings_title);

        String homeSub = activeThemeLabel() + " · "
                + getString(CharmConfig.isHomeLocked(this) ? R.string.summary_lock_on : R.string.summary_lock_off);
        addCategoryCard(settingsList, R.drawable.ic_apps_grid,
                getString(R.string.cat_home_title), homeSub,
                () -> openSettingsSection(SETTINGS_HOME));

        String btnSub = CharmConfig.actionLabel(this, CharmConfig.getLongPressAction(this)) + " · "
                + getString(R.string.summary_haptic_fmt, hapticLabel(CharmConfig.getHapticStrength(this)));
        addCategoryCard(settingsList, R.drawable.ic_controls,
                getString(R.string.cat_buttons_title), btnSub,
                () -> openSettingsSection(SETTINGS_BUTTONS));

        String sortStr = getString(CharmConfig.getSortMode(this) == AppOrdering.SORT_RECENT
                ? R.string.sort_chip_recent : R.string.sort_chip_name);
        String appsSub = sortStr + " · " + getString(R.string.summary_custom_icons_fmt, CustomIcons.count(this));
        addCategoryCard(settingsList, R.drawable.ic_settings,
                getString(R.string.cat_apps_title), appsSub,
                () -> openSettingsSection(SETTINGS_APPS));
    }

    private void addCategoryCard(LinearLayout parent, int iconRes, String title, String summary, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int cardH = Ui.sc(this, 86);
        card.setPadding(Ui.sc(this, 16), 0, Ui.sc(this, 18), 0);
        int stroke = Math.max(1, Ui.sc(this, 1.5f));
        card.setBackground(Ui.outlinedPill(Ui.TILE, Ui.BORDER, stroke, Ui.sc(this, 26f)));

        int badgeSz = Ui.sc(this, 48);
        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(Ui.circle(Ui.PRIMARY_CONTAINER));
        badge.addView(Ui.icon(this, iconRes, Ui.PRIMARY, Ui.sc(this, 24)),
                new FrameLayout.LayoutParams(Ui.sc(this, 24), Ui.sc(this, 24), Gravity.CENTER));
        card.addView(badge, new LinearLayout.LayoutParams(badgeSz, badgeSz));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 8), 0);
        TextView t = Ui.text(this, title, Ui.sc(this, 19f), Ui.MEDIUM, Ui.TEXT);
        t.setGravity(Gravity.START);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);

        TextView s = Ui.text(this, summary, Ui.sc(this, 14f), Ui.REGULAR, Ui.TEXT_SUB);
        s.setGravity(Gravity.START);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        s.setPadding(0, Ui.sc(this, 4), 0, 0);
        texts.addView(s);
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView chev = Ui.text(this, "›", Ui.sc(this, 26f), Ui.REGULAR, Ui.GREY);
        card.addView(chev, new LinearLayout.LayoutParams(-2, -2));

        card.setOnClickListener(v -> { Haptics.play(this, "tick"); onClick.run(); });
        Ui.noFocus(card);
        Ui.springTouch(card);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, cardH);
        lp.bottomMargin = Ui.sc(this, 12);
        parent.addView(card, lp);
    }

    private String currentAppLanguageTag() {
        try {
            LocaleManager lm = getSystemService(LocaleManager.class);
            if (lm != null) {
                LocaleList list = lm.getApplicationLocales();
                if (list != null && !list.isEmpty()) {
                    String lang = list.get(0).getLanguage();
                    if ("ja".equalsIgnoreCase(lang)) return "ja";
                    if ("en".equalsIgnoreCase(lang)) return "en";
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private String languageLabel(String tag) {
        if ("ja".equals(tag)) return getString(R.string.lang_ja);
        if ("en".equals(tag)) return getString(R.string.lang_en);
        return getString(R.string.lang_system);
    }

    private void cycleAppLanguage() {
        String cur = currentAppLanguageTag();
        String nextTag = cur.isEmpty() ? "ja" : "ja".equals(cur) ? "en" : "";
        try {
            LocaleManager lm = getSystemService(LocaleManager.class);
            if (lm != null) {
                LocaleList nextList = nextTag.isEmpty()
                        ? LocaleList.getEmptyLocaleList()
                        : LocaleList.forLanguageTags(nextTag);
                lm.setApplicationLocales(nextList);
                Haptics.play(this, "confirm");
                return;
            }
        } catch (Exception ignored) {}
        Toast.makeText(this, R.string.toast_lang_unavailable, Toast.LENGTH_SHORT).show();
    }

    private void populateHomeSettings() {
        addSettingRow(settingsList, getString(R.string.setting_theme),
                activeThemeLabel(), () -> openPickerFor(PICKER_SLOT_THEME, true));

        addSettingRow(settingsList, getString(R.string.setting_language),
                languageLabel(currentAppLanguageTag()), this::cycleAppLanguage);

        boolean locked = CharmConfig.isHomeLocked(this);
        addSettingRow(settingsList, getString(R.string.setting_home_lock),
                getString(locked ? R.string.state_on : R.string.state_off), () -> {
                    CharmConfig.setHomeLocked(this, !locked);
                    Haptics.play(this, "confirm");
                    populateSettings();
                });

        addSettingRow(settingsList, getString(R.string.setting_home_hero),
                CharmConfig.actionLabel(this, CharmConfig.getHomeHero(this)),
                () -> openPickerFor(PICKER_SLOT_HERO, true));

        boolean awakeOn = LockService.isStayAwakeActive();
        addSettingRow(settingsList, getString(R.string.setting_stay_awake),
                getString(awakeOn ? R.string.state_on : R.string.state_off), () -> {
                    if (!LockService.isRunning()) {
                        turnOnButtonService();
                        return;
                    }
                    boolean next = LockService.toggleStayAwake();
                    Haptics.play(this, "confirm");
                    Toast.makeText(this, getString(next ? R.string.msg_stay_awake_on : R.string.msg_stay_awake_off),
                            Toast.LENGTH_SHORT).show();
                    refreshStayAwakeUi();
                    populateSettings();
                });

        addSectionHeader(settingsList, getString(R.string.section_grid_slots));
        for (int i = 0; i < CharmConfig.HOME_SLOT_COUNT; i++) {
            final int slot = i;
            addSettingRow(settingsList, getString(R.string.setting_home_slot, i + 1),
                    CharmConfig.actionLabel(this, CharmConfig.getHomeSlot(this, i)),
                    () -> openPickerFor(PICKER_SLOT_HOME_PREFIX + slot, true));
        }
    }

    private void populateButtonSettings() {
        addSettingRow(settingsList, getString(R.string.setting_long_press),
                CharmConfig.actionLabel(this, CharmConfig.getLongPressAction(this)),
                () -> openPickerFor(PICKER_SLOT_LONG, true));
        addSettingRow(settingsList, getString(R.string.setting_double_press),
                CharmConfig.actionLabel(this, CharmConfig.getDoublePressAction(this)),
                () -> openPickerFor(PICKER_SLOT_DOUBLE, true));
        addSettingRow(settingsList, getString(R.string.setting_triple_press),
                CharmConfig.actionLabel(this, CharmConfig.getTriplePressAction(this)),
                () -> openPickerFor(PICKER_SLOT_TRIPLE, true));

        boolean holdOnRel = CharmConfig.isHoldOnRelease(this);
        addSettingRow(settingsList, getString(R.string.setting_hold_on_release),
                getString(holdOnRel ? R.string.state_on : R.string.state_off), () -> {
                    CharmConfig.setHoldOnRelease(this, !holdOnRel);
                    Haptics.play(this, "confirm");
                    populateSettings();
                });

        String upLabel = CharmConfig.actionLabel(this, CharmConfig.getHoldWheelUpAction(this));
        addSettingRow(settingsList, getString(R.string.setting_hold_wheel_up),
                holdOnRel ? upLabel : getString(R.string.value_disabled_fmt, upLabel),
                () -> openPickerFor(PICKER_SLOT_HOLD_WHEEL_UP, true));

        String downLabel = CharmConfig.actionLabel(this, CharmConfig.getHoldWheelDownAction(this));
        addSettingRow(settingsList, getString(R.string.setting_hold_wheel_down),
                holdOnRel ? downLabel : getString(R.string.value_disabled_fmt, downLabel),
                () -> openPickerFor(PICKER_SLOT_HOLD_WHEEL_DOWN, true));

        int curHold = CharmConfig.getHoldMs(this);
        addSettingRow(settingsList, getString(R.string.setting_hold_ms),
                getString(R.string.ms_unit, curHold), () -> {
                    int next = nextPreset(CharmConfig.HOLD_PRESETS, curHold);
                    CharmConfig.setHoldMs(this, next);
                    Haptics.play(this, "confirm");
                    populateSettings();
                });

        int curMulti = CharmConfig.getMultiTapMs(this);
        addSettingRow(settingsList, getString(R.string.setting_multi_tap_ms),
                getString(R.string.ms_unit, curMulti), () -> {
                    int next = nextPreset(CharmConfig.MULTI_TAP_PRESETS, curMulti);
                    CharmConfig.setMultiTapMs(this, next);
                    Haptics.play(this, "confirm");
                    populateSettings();
                });

        boolean wheelVol = CharmConfig.isWheelVolumeOutside(this);
        addSettingRow(settingsList, getString(R.string.setting_wheel_mode),
                getString(wheelVol ? R.string.wheel_mode_volume : R.string.wheel_mode_scroll), () -> {
                    CharmConfig.setWheelOutsideMode(this,
                            wheelVol ? CharmConfig.WHEEL_MODE_SCROLL : CharmConfig.WHEEL_MODE_VOLUME);
                    Haptics.play(this, "confirm");
                    populateSettings();
                });

        int curHaptic = CharmConfig.getHapticStrength(this);
        addSettingRow(settingsList, getString(R.string.setting_haptic_strength),
                hapticLabel(curHaptic), () -> {
                    int next = (curHaptic + 1) % CharmConfig.HAPTIC_COUNT;
                    CharmConfig.setHapticStrength(this, next);
                    Haptics.play(this, "hold_ready");
                    populateSettings();
                });
    }

    private void populateAppsSettings() {
        boolean recent = CharmConfig.getSortMode(this) == AppOrdering.SORT_RECENT;
        addSettingRow(settingsList, getString(R.string.setting_sort_mode),
                getString(recent ? R.string.sort_recent : R.string.sort_name), () -> {
                    CharmConfig.setSortMode(this, recent ? AppOrdering.SORT_NAME : AppOrdering.SORT_RECENT);
                    Haptics.play(this, "confirm");
                    updateSortButtonLabel();
                    applyAppListToViews();
                    populateSettings();
                });
        addSettingRow(settingsList, getString(R.string.setting_pins),
                getString(R.string.count_items, CharmConfig.getPinned(this).size()),
                () -> openPickerFor(PICKER_SLOT_PINS, true));
        addSettingRow(settingsList, getString(R.string.setting_hidden),
                getString(R.string.count_items, CharmConfig.getHidden(this).size()),
                () -> openPickerFor(PICKER_SLOT_HIDDEN, true));
        addSettingRow(settingsList, getString(R.string.setting_custom_icons),
                getString(R.string.count_items, CustomIcons.count(this)),
                () -> openPickerFor(PICKER_SLOT_CUSTOM_ICONS, true));
    }

    private void addSectionHeader(LinearLayout parent, String text) {
        TextView h = Ui.text(this, text, Ui.sc(this, 14f), Ui.BOLD, Ui.PRIMARY);
        h.setGravity(Gravity.START);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.sc(this, parent.getChildCount() == 0 ? 4 : 14);
        lp.bottomMargin = Ui.sc(this, 8);
        h.setPadding(Ui.sc(this, 6), 0, 0, 0);
        parent.addView(h, lp);
    }

    private void addSettingRow(LinearLayout parent, String label, String value, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int rowH = Ui.sc(this, 56);
        row.setPadding(Ui.sc(this, 16), 0, Ui.sc(this, 16), 0);
        row.setBackground(Ui.rounded(Ui.TILE, Ui.sc(this, 22f)));

        TextView left = Ui.text(this, label, Ui.sc(this, 17f), Ui.MEDIUM, Ui.TEXT);
        left.setGravity(Gravity.START);
        left.setSingleLine(true);
        left.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView right = Ui.text(this, value, Ui.sc(this, 15f), Ui.MEDIUM, Ui.PRIMARY);
        right.setGravity(Gravity.END);
        right.setSingleLine(true);
        right.setEllipsize(TextUtils.TruncateAt.END);
        right.setPadding(Ui.sc(this, 10), 0, 0, 0);
        row.addView(right, new LinearLayout.LayoutParams(-2, -2));

        row.setOnClickListener(v -> { Haptics.play(this, "tick"); onClick.run(); });
        Ui.noFocus(row);
        Ui.springTouch(row);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, rowH);
        lp.bottomMargin = Ui.sc(this, 8);
        parent.addView(row, lp);
    }

    private static int nextPreset(int[] presets, int current) {
        for (int i = 0; i < presets.length; i++) {
            if (presets[i] == current) return presets[(i + 1) % presets.length];
        }
        return presets[0];
    }

    // ---- Target Picker & Pin / Hidden Multi-Toggle Checklists --------------------------------

    private FrameLayout buildPickerLayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Ui.BG);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.sc(this, 18), Ui.sc(this, 10), Ui.sc(this, 24), Ui.sc(this, 6));
        top.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); closePicker(); }));

        pickerTitle = Ui.text(this, "", Ui.sc(this, 21f), Ui.MEDIUM, Ui.TEXT);
        pickerTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        pickerTitle.setPadding(Ui.sc(this, 14), 0, 0, 0);
        top.addView(pickerTitle, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        pickerCurrent = Ui.text(this, "", Ui.sc(this, 14f), Ui.REGULAR, Ui.TEXT_SUB);
        pickerCurrent.setGravity(Gravity.START);
        pickerCurrent.setSingleLine(true);
        pickerCurrent.setEllipsize(TextUtils.TruncateAt.END);
        pickerCurrent.setPadding(Ui.sc(this, 24), Ui.sc(this, 2), Ui.sc(this, 24), Ui.sc(this, 8));
        col.addView(pickerCurrent, new LinearLayout.LayoutParams(-1, -2));

        pickerScroll = new ScrollView(this);
        pickerScroll.setVerticalScrollBarEnabled(false);
        pickerList = new LinearLayout(this);
        pickerList.setOrientation(LinearLayout.VERTICAL);
        pickerList.setPadding(Ui.sc(this, 20), Ui.sc(this, 4), Ui.sc(this, 20), Ui.sc(this, 28));
        pickerScroll.addView(pickerList, new FrameLayout.LayoutParams(-1, -2));
        col.addView(pickerScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        layer.addView(col, new FrameLayout.LayoutParams(-1, -1));
        layer.setVisibility(View.GONE);
        return layer;
    }

    private void populatePicker() {
        pickerList.removeAllViews();
        if (PICKER_SLOT_PINS.equals(activePickerSlot)) {
            populateMultiTogglePicker(true);
            return;
        }
        if (PICKER_SLOT_HIDDEN.equals(activePickerSlot)) {
            populateMultiTogglePicker(false);
            return;
        }
        if (PICKER_SLOT_CUSTOM_ICONS.equals(activePickerSlot)) {
            populateCustomIconPicker();
            return;
        }
        if (PICKER_SLOT_THEME.equals(activePickerSlot)) {
            populateThemePicker();
            return;
        }

        String currentTarget;
        if (PICKER_SLOT_LONG.equals(activePickerSlot)) {
            pickerTitle.setText(R.string.long_press_title);
            currentTarget = CharmConfig.getLongPressAction(this);
        } else if (PICKER_SLOT_DOUBLE.equals(activePickerSlot)) {
            pickerTitle.setText(R.string.picker_title_double);
            currentTarget = CharmConfig.getDoublePressAction(this);
        } else if (PICKER_SLOT_TRIPLE.equals(activePickerSlot)) {
            pickerTitle.setText(R.string.picker_title_triple);
            currentTarget = CharmConfig.getTriplePressAction(this);
        } else if (PICKER_SLOT_HOLD_WHEEL_UP.equals(activePickerSlot)) {
            pickerTitle.setText(R.string.setting_hold_wheel_up);
            currentTarget = CharmConfig.getHoldWheelUpAction(this);
        } else if (PICKER_SLOT_HOLD_WHEEL_DOWN.equals(activePickerSlot)) {
            pickerTitle.setText(R.string.setting_hold_wheel_down);
            currentTarget = CharmConfig.getHoldWheelDownAction(this);
        } else if (PICKER_SLOT_HERO.equals(activePickerSlot)) {
            pickerTitle.setText(R.string.setting_home_hero);
            currentTarget = CharmConfig.getHomeHero(this);
        } else {
            int idx = parseHomeSlotIndex(activePickerSlot);
            pickerTitle.setText(getString(R.string.picker_title_slot, idx + 1));
            currentTarget = CharmConfig.getHomeSlot(this, idx);
        }
        pickerCurrent.setText(getString(R.string.long_press_current, CharmConfig.actionLabel(this, currentTarget)));

        // 1. Official Muse first if installed
        HoneycombView.App officialMuse = appByPkg.get(CharmConfig.OFFICIAL_MUSE);
        if (officialMuse != null) {
            pickerList.addView(buildActionRow(
                    officialMuse.label, officialMuse.pkg, officialMuse.color,
                    CharmConfig.OFFICIAL_MUSE.equals(currentTarget), null));
        }
        // 2. Gemini Live auto-handoff
        pickerList.addView(buildActionRow(
                getString(R.string.long_press_gemini_live),
                CharmConfig.ACT_GEMINI_LIVE,
                iconForAction(CharmConfig.ACT_GEMINI_LIVE),
                currentTarget.isEmpty(),
                getString(R.string.long_press_gemini_live_sub)));

        // 3. Built-in actions
        boolean isHomeTile = PICKER_SLOT_HERO.equals(activePickerSlot)
                || activePickerSlot.startsWith(PICKER_SLOT_HOME_PREFIX);
        String[] builtins = isHomeTile
                ? new String[]{CharmConfig.ACT_CAMERA, CharmConfig.ACT_SCREENSHOT, CharmConfig.ACT_MUSIC,
                        CharmConfig.ACT_VOLUME, CharmConfig.ACT_STAY_AWAKE, CharmConfig.ACT_QUICK_SETTINGS,
                        CharmConfig.ACT_NOTIFICATIONS, CharmConfig.ACT_RECENTS, CharmConfig.ACT_SLEEP}
                : new String[]{CharmConfig.ACT_SCREENSHOT, CharmConfig.ACT_QUICK_SETTINGS,
                        CharmConfig.ACT_NOTIFICATIONS, CharmConfig.ACT_RECENTS, CharmConfig.ACT_BACK,
                        CharmConfig.ACT_CAMERA, CharmConfig.ACT_VOLUME, CharmConfig.ACT_SLEEP,
                        CharmConfig.ACT_MUSIC, CharmConfig.ACT_STAY_AWAKE, CharmConfig.ACT_NONE};
        for (String act : builtins) {
            pickerList.addView(buildActionRow(
                    CharmConfig.actionLabel(this, act), act, null, act.equals(currentTarget), null));
        }

        // 4. All installed launcher apps
        Set<String> seen = new HashSet<>();
        seen.add(CharmConfig.OFFICIAL_MUSE);
        for (HoneycombView.App app : allInstalledApps) {
            if (!seen.add(app.pkg)) continue;
            pickerList.addView(buildActionRow(
                    app.label, app.pkg, app.color, app.pkg.equals(currentTarget), null));
        }
    }

    private void populateMultiTogglePicker(boolean isPins) {
        pickerTitle.setText(isPins ? R.string.setting_pins : R.string.setting_hidden);
        Set<String> active = isPins ? CharmConfig.getPinned(this) : CharmConfig.getHidden(this);
        pickerCurrent.setText(getString(R.string.count_items, active.size()));

        Set<String> seen = new HashSet<>();
        for (HoneycombView.App app : allInstalledApps) {
            if (!seen.add(app.pkg)) continue;
            boolean checked = active.contains(app.pkg);
            LinearLayout row = buildBaseRow(
                    app.label, app.color, null, checked, null,
                    checked ? (isPins ? "★" : "✓") : "");
            row.setOnClickListener(v -> {
                Haptics.play(this, "confirm");
                boolean added = isPins
                        ? CharmConfig.togglePinned(this, app.pkg)
                        : CharmConfig.toggleHidden(this, app.pkg);
                int toastRes = isPins
                        ? (added ? R.string.toast_pin_added : R.string.toast_pin_removed)
                        : (added ? R.string.toast_hidden_added : R.string.toast_hidden_removed);
                Toast.makeText(this, getString(toastRes, app.label), Toast.LENGTH_SHORT).show();
                applyAppListToViews();
                populateMultiTogglePicker(isPins);
            });
            pickerList.addView(row);
        }
    }

    private void populateThemePicker() {
        pickerTitle.setText(R.string.setting_theme);
        pickerCurrent.setText(R.string.theme_picker_hint);

        String activeCustomId = CharmConfig.getCustomThemeId(this);
        int activeBuiltIn = CharmConfig.getTheme(this);

        // 1. Built-in themes
        for (int t = 0; t < CharmConfig.THEME_COUNT; t++) {
            final int themeId = t;
            boolean selected = activeCustomId.isEmpty() && activeBuiltIn == t;
            int[] sw = Ui.builtInSwatch(t);
            pickerList.addView(buildThemeRow(themeLabel(t), sw[0], sw[1], selected, null, () -> {
                CharmConfig.setTheme(this, themeId);
                Haptics.play(this, "confirm");
                recreate();
            }, null));
        }

        // 2. Imported external JSON themes
        List<CustomThemes.Entry> customList = CustomThemes.list(this);
        if (!customList.isEmpty()) {
            addSectionHeader(pickerList, getString(R.string.section_external_themes));
            for (CustomThemes.Entry entry : customList) {
                boolean selected = entry.id.equals(activeCustomId);
                pickerList.addView(buildThemeRow(
                        entry.spec.name, entry.spec.bg, entry.spec.primary, selected,
                        getString(R.string.theme_external_sub),
                        () -> {
                            CharmConfig.setCustomThemeId(this, entry.id);
                            Haptics.play(this, "confirm");
                            recreate();
                        },
                        () -> {
                            Haptics.play(this, "confirm");
                            CustomThemes.delete(this, entry.id);
                            boolean wasActive = entry.id.equals(CharmConfig.getCustomThemeId(this));
                            if (wasActive) CharmConfig.setCustomThemeId(this, "");
                            Toast.makeText(this, getString(R.string.toast_theme_deleted, entry.spec.name),
                                    Toast.LENGTH_SHORT).show();
                            if (wasActive) recreate();
                            else populateThemePicker();
                        }));
            }
        }

        // 3. Import / Export JSON actions
        addSectionHeader(pickerList, getString(R.string.section_theme_io));
        addSettingRow(pickerList, getString(R.string.action_import_theme), "JSON", () -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES,
                            new String[]{"application/json", "text/plain", "application/octet-stream"});
            try {
                startActivityForResult(pick, REQ_IMPORT_THEME);
            } catch (Exception e) {
                Toast.makeText(this, R.string.toast_theme_import_failed, Toast.LENGTH_SHORT).show();
            }
        });
        addSettingRow(pickerList, getString(R.string.action_export_theme), "JSON", () -> {
            Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "r1-charm-theme.json");
            try {
                startActivityForResult(create, REQ_EXPORT_THEME);
            } catch (Exception e) {
                Toast.makeText(this, R.string.toast_theme_export_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private LinearLayout buildThemeRow(
            String label, int bgCol, int accentCol, boolean selected, String sub,
            Runnable onClick, Runnable onLongClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int rowH = Ui.sc(this, 64);
        row.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 16), 0);
        row.setBackground(Ui.rounded(selected ? Ui.PRIMARY_CONTAINER : Ui.TILE, rowH / 2f));

        // Dual-tone color swatch circle (outer ring = bg, inner dot = primary accent)
        int swSz = Ui.sc(this, 40);
        int stroke = Math.max(2, Ui.sc(this, 2f));
        FrameLayout swatch = new FrameLayout(this);
        swatch.setBackground(Ui.outlinedCircle(bgCol, accentCol, stroke));
        View dot = new View(this);
        dot.setBackground(Ui.circle(accentCol));
        int dotSz = Ui.sc(this, 16);
        swatch.addView(dot, new FrameLayout.LayoutParams(dotSz, dotSz, Gravity.CENTER));
        row.addView(swatch, new LinearLayout.LayoutParams(swSz, swSz));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 10), 0);
        TextView title = Ui.text(this, label, Ui.sc(this, 18f), Ui.MEDIUM,
                selected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);
        if (sub != null && !sub.isEmpty()) {
            TextView subTv = Ui.text(this, sub, Ui.sc(this, 13f), Ui.REGULAR,
                    selected ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB);
            subTv.setGravity(Gravity.START);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(subTv);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        if (selected) {
            TextView mark = Ui.text(this, "✓", Ui.sc(this, 19f), Ui.BOLD, Ui.PRIMARY);
            row.addView(mark, new LinearLayout.LayoutParams(-2, -2));
        }

        row.setOnClickListener(v -> onClick.run());
        if (onLongClick != null) {
            row.setOnLongClickListener(v -> { onLongClick.run(); return true; });
        }
        Ui.noFocus(row);
        Ui.springTouch(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, rowH);
        lp.bottomMargin = Ui.sc(this, 9);
        row.setLayoutParams(lp);
        return row;
    }

    private void populateCustomIconPicker() {
        pickerTitle.setText(R.string.setting_custom_icons);
        pickerCurrent.setText(R.string.custom_icon_hint);

        Set<String> seen = new HashSet<>();
        for (HoneycombView.App app : allInstalledApps) {
            if (!seen.add(app.pkg)) continue;
            boolean hasCustom = CustomIcons.hasCustom(this, app.pkg);
            LinearLayout row = buildBaseRow(
                    app.label, app.square, null, hasCustom,
                    hasCustom ? getString(R.string.custom_icon_active_sub) : null,
                    hasCustom ? "✓" : "");
            row.setOnClickListener(v -> {
                Haptics.play(this, "tick");
                pendingCustomIconPkg = app.pkg;
                pendingCustomIconLabel = app.label;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("image/*");
                try {
                    startActivityForResult(pick, REQ_PICK_CUSTOM_ICON);
                } catch (Exception e) {
                    Toast.makeText(this, R.string.toast_custom_icon_failed, Toast.LENGTH_SHORT).show();
                }
            });
            row.setOnLongClickListener(v -> {
                if (!CustomIcons.hasCustom(this, app.pkg)) return false;
                Haptics.play(this, "confirm");
                CustomIcons.remove(this, app.pkg);
                Toast.makeText(this, getString(R.string.toast_custom_icon_reset, app.label),
                        Toast.LENGTH_SHORT).show();
                loadApps();
                return true;
            });
            pickerList.addView(row);
        }
    }

    private View buildActionRow(String label, String action, Bitmap iconBmp, boolean selected, String sub) {
        LinearLayout row = buildBaseRow(label, iconBmp, action, selected, sub, selected ? "✓" : "");
        row.setOnClickListener(v -> {
            savePickerSelection(activePickerSlot, action);
            Haptics.play(this, "confirm");
            Toast.makeText(this, getString(R.string.toast_saved, label), Toast.LENGTH_SHORT).show();
            applyAppListToViews();
            refreshHomeDynamic();
            closePicker();
        });
        return row;
    }

    private LinearLayout buildBaseRow(
            String label, Bitmap iconBmp, String actionForGlyph, boolean highlighted, String sub, String trailing) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int rowH = Ui.sc(this, 64);
        row.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 16), 0);
        row.setBackground(Ui.rounded(highlighted ? Ui.PRIMARY_CONTAINER : Ui.TILE, rowH / 2f));

        int iconSz = Ui.sc(this, 40);
        if (iconBmp != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(iconBmp);
            row.addView(iv, new LinearLayout.LayoutParams(iconSz, iconSz));
        } else {
            FrameLayout badge = new FrameLayout(this);
            badge.setBackground(Ui.circle(highlighted ? Ui.PRIMARY : Ui.TILE_HIGH));
            badge.addView(Ui.icon(this, glyphForAction(actionForGlyph),
                    highlighted ? Ui.ON_PRIMARY : Ui.PRIMARY, Ui.sc(this, 20)),
                    new FrameLayout.LayoutParams(Ui.sc(this, 20), Ui.sc(this, 20), Gravity.CENTER));
            row.addView(badge, new LinearLayout.LayoutParams(iconSz, iconSz));
        }

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.sc(this, 14), 0, Ui.sc(this, 10), 0);
        TextView title = Ui.text(this, label, Ui.sc(this, 18f), Ui.MEDIUM,
                highlighted ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT);
        title.setGravity(Gravity.START);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);
        if (sub != null && !sub.isEmpty()) {
            TextView subTv = Ui.text(this, sub, Ui.sc(this, 13f), Ui.REGULAR,
                    highlighted ? Ui.ON_PRIMARY_CONTAINER : Ui.TEXT_SUB);
            subTv.setGravity(Gravity.START);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(subTv);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        if (trailing != null && !trailing.isEmpty()) {
            int trailingColor = "★".equals(trailing)
                    ? (Ui.IS_LIGHT ? 0xFFD98600 : Ui.AMBER_TONAL)
                    : Ui.PRIMARY;
            TextView mark = Ui.text(this, trailing, Ui.sc(this, 19f), Ui.BOLD, trailingColor);
            row.addView(mark, new LinearLayout.LayoutParams(-2, -2));
        }

        Ui.noFocus(row);
        Ui.springTouch(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, rowH);
        lp.bottomMargin = Ui.sc(this, 9);
        row.setLayoutParams(lp);
        return row;
    }

    private void savePickerSelection(String slot, String action) {
        if (PICKER_SLOT_LONG.equals(slot)) CharmConfig.setLongPressAction(this, action);
        else if (PICKER_SLOT_DOUBLE.equals(slot)) CharmConfig.setDoublePressAction(this, action);
        else if (PICKER_SLOT_TRIPLE.equals(slot)) CharmConfig.setTriplePressAction(this, action);
        else if (PICKER_SLOT_HOLD_WHEEL_UP.equals(slot)) CharmConfig.setHoldWheelUpAction(this, action);
        else if (PICKER_SLOT_HOLD_WHEEL_DOWN.equals(slot)) CharmConfig.setHoldWheelDownAction(this, action);
        else if (PICKER_SLOT_HERO.equals(slot)) CharmConfig.setHomeHero(this, action);
        else if (slot != null && slot.startsWith(PICKER_SLOT_HOME_PREFIX)) {
            CharmConfig.setHomeSlot(this, parseHomeSlotIndex(slot), action);
        }
    }

    private static int parseHomeSlotIndex(String slot) {
        try {
            int idx = Integer.parseInt(slot.substring(PICKER_SLOT_HOME_PREFIX.length()));
            return Math.max(0, Math.min(CharmConfig.HOME_SLOT_COUNT - 1, idx));
        } catch (Exception e) {
            return 0;
        }
    }

    // ---- App Discovery, Sorting, Badges ------------------------------------------------------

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
            handler.post(() -> {
                if (gen == appsGeneration && !isDestroyed()) {
                    allInstalledApps.clear();
                    allInstalledApps.addAll(list);
                    appByPkg.clear();
                    geminiLiveSquare = null;
                    for (HoneycombView.App a : list) {
                        if (!appByPkg.containsKey(a.pkg)) appByPkg.put(a.pkg, a);
                    }
                    applyAppListToViews();
                    refreshHomeDynamic();
                    if (pickerShowing) populatePicker();
                    if (settingsShowing) populateSettings();
                }
            });
        });
    }

    private void applyAppListToViews() {
        Set<String> pinned = CharmConfig.getPinned(this);
        Set<String> hidden = CharmConfig.getHidden(this);
        Map<String, Long> recents = CharmConfig.getRecentMap(this);
        int sortMode = CharmConfig.getSortMode(this);

        List<AppOrdering.Entry<HoneycombView.App>> entries = new ArrayList<>(allInstalledApps.size());
        for (HoneycombView.App a : allInstalledApps) {
            entries.add(new AppOrdering.Entry<>(a.pkg, a.label, a));
        }
        List<HoneycombView.App> visible = AppOrdering.order(
                entries, pinned, hidden, recents, PRIORITY_PKGS, sortMode);
        honeycomb.setBadges(pinned, CharmConfig.getLongPressAction(this));
        honeycomb.setApps(visible);
    }

    private List<HoneycombView.App> buildApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<HoneycombView.App> out = new ArrayList<>();
        Map<ComponentName, CachedIcon> fresh = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (getPackageName().equals(pkg) || DEFAULT_HIDDEN.contains(pkg)) continue;
            ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
            long updated;
            try { updated = pm.getPackageInfo(pkg, 0).lastUpdateTime; } catch (PackageManager.NameNotFoundException e) { continue; }
            long cacheStamp = updated ^ (CustomIcons.lastModified(this, pkg) * 31L);
            CachedIcon ci = iconCache.get(cn);
            if (ci == null || ci.updated != cacheStamp) ci = safeIcon(pm, ri, cacheStamp);
            fresh.put(cn, ci);
            out.add(new HoneycombView.App(safeLabel(pm, ri), cn, ci.mono, ci.color, ci.square));
        }
        iconCache.clear();
        iconCache.putAll(fresh);
        java.text.Collator collator = java.text.Collator.getInstance();
        out.sort((a, b) -> collator.compare(a.label, b.label));
        return out;
    }

    private CachedIcon safeIcon(PackageManager pm, ResolveInfo ri, long updated) {
        String pkg = ri.activityInfo.packageName;
        try {
            return renderIcon(pkg, ri.loadIcon(pm), updated);
        } catch (Exception | OutOfMemoryError | StackOverflowError e) {
            Log.w(TAG, "icon failed: " + pkg, e);
            android.graphics.drawable.Drawable def = pm.getDefaultActivityIcon();
            Bitmap color = HoneycombView.circleIcon(def, HoneycombView.ICON_PX);
            Bitmap square = HoneycombView.squareIcon(def, HoneycombView.SQUARE_ICON_PX);
            return new CachedIcon(updated, HoneycombView.grayscale(color), color, square);
        }
    }

    private static String safeLabel(PackageManager pm, ResolveInfo ri) {
        try { return ri.loadLabel(pm).toString(); } catch (Exception e) { return ri.activityInfo.packageName; }
    }

    private CachedIcon renderIcon(String pkg, android.graphics.drawable.Drawable icon, long updated) {
        int px = HoneycombView.ICON_PX;
        Bitmap customRaw = CustomIcons.loadRaw(this, pkg);
        if (customRaw != null) {
            Bitmap square = HoneycombView.squareFromBitmap(customRaw, HoneycombView.SQUARE_ICON_PX);
            Bitmap color = HoneycombView.circleFromBitmap(customRaw, px);
            customRaw.recycle();
            return new CachedIcon(updated, HoneycombView.grayscale(color), color, square);
        }
        Bitmap square = HoneycombView.squareIcon(icon, HoneycombView.SQUARE_ICON_PX);
        Bitmap color = BROWSER.equals(pkg)
                ? HoneycombView.monoIcon(null, getDrawable(GLYPHS.get(BROWSER)), px, Ui.PRIMARY, Ui.ON_PRIMARY)
                : HoneycombView.circleIcon(icon, px);
        if (GEMINI.equals(pkg) || CharmConfig.OFFICIAL_MUSE.equals(pkg)) {
            return new CachedIcon(updated, color, color, square);
        }
        Integer res = GLYPHS.get(pkg);
        boolean hasMono = icon instanceof android.graphics.drawable.AdaptiveIconDrawable
                && ((android.graphics.drawable.AdaptiveIconDrawable) icon).getMonochrome() != null;
        android.graphics.drawable.Drawable glyph = res != null && (BROWSER.equals(pkg) || !hasMono) ? getDrawable(res) : null;
        Bitmap mono = HoneycombView.monoIcon(icon, glyph, px);
        if (mono == null) mono = HoneycombView.grayscale(color);
        return new CachedIcon(updated, mono, color, square);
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
        if (CAMERA.equals(pkg) || CharmConfig.CAMERA_CIPHER.equals(pkg) || CharmConfig.CAMERA_OPEN.equals(pkg)) {
            LockService.markCameraLaunching();
        }
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) {
            CharmConfig.recordLaunch(this, pkg);
            startSafely(i);
        }
    }

    private void launch(ComponentName component) {
        if (component == null) return;
        String pkg = component.getPackageName();
        if (CAMERA.equals(pkg) || CharmConfig.CAMERA_CIPHER.equals(pkg) || CharmConfig.CAMERA_OPEN.equals(pkg)) {
            LockService.markCameraLaunching();
        }
        CharmConfig.recordLaunch(this, pkg);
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
                bg.eraseColor(0xFF000000);
                WallpaperManager.getInstance(this).setBitmap(bg, null, true,
                        WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                prefs.edit().putBoolean("v96BlackWallpaperSet", true).apply();
            } catch (Exception ignored) {}
        }, "wallpaper").start();
    }
}
