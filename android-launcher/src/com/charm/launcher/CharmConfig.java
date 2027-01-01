package com.charm.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Shared local preferences for R1 Charm (button bindings, timings, home slots, pins, hidden apps, recents).
 * Stored only on-device in MODE_PRIVATE SharedPreferences ("launcher"); contains no credentials or tokens.
 */
final class CharmConfig {
    private CharmConfig() {}

    static final String PREFS_NAME = "launcher";

    // Built-in action tokens (prefixed with "@", never colliding with Android package names)
    static final String ACT_GEMINI_LIVE = "";
    static final String ACT_QUICK_SETTINGS = "@quick_settings";
    static final String ACT_NOTIFICATIONS = "@notifications";
    static final String ACT_RECENTS = "@recents";
    static final String ACT_BACK = "@back";
    static final String ACT_CAMERA = "@camera";
    static final String ACT_MUSIC = "@music";
    static final String ACT_STAY_AWAKE = "@stay_awake";
    static final String ACT_VOLUME = "@volume";
    static final String ACT_SCREENSHOT = "@screenshot";
    static final String ACT_SLEEP = "@sleep";
    static final String ACT_NONE = "@none";

    // Known app packages
    static final String OFFICIAL_MUSE = "com.facebook.aura";
    static final String MUSE_ROOMS = "io.github.muserooms";
    static final String R1_MUSE = "dev.cameronpak.muser1";
    static final String GEMINI = "com.google.android.apps.bard";
    static final String YT_MUSIC = "com.google.android.apps.youtube.music";
    static final String GRAMOPHONE = "org.akanework.gramophone";
    static final String CAMERA_OPEN = "net.sourceforge.opencamera";
    static final String CAMERA_APERTURE = "org.lineageos.aperture";
    static final String CAMERA_CIPHER = "com.cipheros.camerax";
    static final String WEATHER_BREEZY = "org.breezyweather";
    static final String ANDROID_SETTINGS = "com.android.settings";
    static final String GALLERY_DOT = "com.dot.gallery";
    static final String GALLERY_GLIMPSE = "org.lineageos.glimpse";
    static final String BROWSER_PAGES = "com.techyminati.pages";
    static final String BROWSER_JELLY = "org.lineageos.jelly";
    static final String MESSAGING_CIPHER = "com.cipheros.messaging";
    static final String CALENDAR_AOSP = "com.android.calendar";
    static final String CALENDAR_ETAR = "org.lineageos.etar";
    static final String CLOCK_AOSP = "com.android.deskclock";

    // Preference keys (keep long_press_pkg compatible with previous build!)
    static final String KEY_LONG_PRESS = "long_press_pkg";
    static final String KEY_DOUBLE_PRESS = "double_press_action";
    static final String KEY_TRIPLE_PRESS = "triple_press_action";
    static final String KEY_HOLD_ON_RELEASE = "hold_on_release";
    static final String KEY_HOLD_WHEEL_UP = "hold_wheel_up_action";
    static final String KEY_HOLD_WHEEL_DOWN = "hold_wheel_down_action";
    static final String KEY_HOLD_MS = "hold_ms";
    static final String KEY_MULTI_TAP_MS = "multi_tap_ms";
    static final String KEY_WHEEL_OUTSIDE_MODE = "wheel_outside_mode";
    static final String KEY_HAPTIC_STRENGTH = "haptic_strength";
    static final String KEY_SORT_MODE = "app_sort_mode";
    static final String KEY_PINNED_PKGS = "pinned_pkgs";
    static final String KEY_HIDDEN_PKGS = "hidden_pkgs";
    static final String KEY_HOME_HERO = "home_hero_slot";
    static final String KEY_HOME_SLOT_PREFIX = "home_slot_";
    static final String KEY_HOME_LOCKED = "home_layout_locked";
    static final String KEY_THEME = "ui_theme";
    static final String KEY_CUSTOM_THEME_ID = "ui_custom_theme_id";
    static final String KEY_RECENT_PREFIX = "recent_ts_";

    static final int WHEEL_MODE_VOLUME = 0;
    static final int WHEEL_MODE_SCROLL = 1;

    static final int HAPTIC_WEAK = 0;
    static final int HAPTIC_MEDIUM = 1;
    static final int HAPTIC_STRONG = 2;
    static final int HAPTIC_OFF = 3;
    static final int HAPTIC_COUNT = 4;

    static final int THEME_DARK = 0;
    static final int THEME_LIGHT = 1;
    static final int THEME_MIDNIGHT = 2;
    static final int THEME_WARM = 3;
    static final int THEME_RABBIT = 4;
    static final int THEME_COUNT = 5;

    static final int SLOT_HERO = -1;
    static final int HOME_SLOT_COUNT = 9;

    static final int[] HOLD_PRESETS = {200, 250, 350, 500};
    static final int[] MULTI_TAP_PRESETS = {240, 320, 420, 550};

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static boolean isInstalled(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.startsWith("@")) return false;
        try {
            return c.getPackageManager().getLaunchIntentForPackage(pkg) != null;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isBuiltInAction(String target) {
        return target == null || target.isEmpty() || target.startsWith("@");
    }

    // ---- Button actions ---------------------------------------------------------------------

    static String getLongPressAction(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains(KEY_LONG_PRESS)) {
            return isInstalled(c, OFFICIAL_MUSE) ? OFFICIAL_MUSE : ACT_GEMINI_LIVE;
        }
        String v = p.getString(KEY_LONG_PRESS, ACT_GEMINI_LIVE);
        return v == null ? ACT_GEMINI_LIVE : v;
    }

    static void setLongPressAction(Context c, String action) {
        prefs(c).edit().putString(KEY_LONG_PRESS, action == null ? ACT_GEMINI_LIVE : action).apply();
    }

    static String getDoublePressAction(Context c) {
        String v = prefs(c).getString(KEY_DOUBLE_PRESS, ACT_QUICK_SETTINGS);
        return v == null ? ACT_QUICK_SETTINGS : v;
    }

    static void setDoublePressAction(Context c, String action) {
        prefs(c).edit().putString(KEY_DOUBLE_PRESS, action == null ? ACT_QUICK_SETTINGS : action).apply();
    }

    static String getTriplePressAction(Context c) {
        String v = prefs(c).getString(KEY_TRIPLE_PRESS, ACT_BACK);
        return v == null ? ACT_BACK : v;
    }

    static void setTriplePressAction(Context c, String action) {
        prefs(c).edit().putString(KEY_TRIPLE_PRESS, action == null ? ACT_BACK : action).apply();
    }

    /** Default ON so hold+wheel chord and release-confirmed long press work out of the box. */
    static boolean isHoldOnRelease(Context c) {
        return prefs(c).getBoolean(KEY_HOLD_ON_RELEASE, true);
    }

    static void setHoldOnRelease(Context c, boolean enabled) {
        prefs(c).edit().putBoolean(KEY_HOLD_ON_RELEASE, enabled).apply();
    }

    static String getHoldWheelUpAction(Context c) {
        String v = prefs(c).getString(KEY_HOLD_WHEEL_UP, ACT_SCREENSHOT);
        return v == null ? ACT_SCREENSHOT : v;
    }

    static void setHoldWheelUpAction(Context c, String action) {
        prefs(c).edit().putString(KEY_HOLD_WHEEL_UP, action == null ? ACT_NONE : action).apply();
    }

    static String getHoldWheelDownAction(Context c) {
        String v = prefs(c).getString(KEY_HOLD_WHEEL_DOWN, ACT_RECENTS);
        return v == null ? ACT_RECENTS : v;
    }

    static void setHoldWheelDownAction(Context c, String action) {
        prefs(c).edit().putString(KEY_HOLD_WHEEL_DOWN, action == null ? ACT_NONE : action).apply();
    }

    // ---- Button timings ---------------------------------------------------------------------

    static int getHoldMs(Context c) {
        return AppOrdering.clampHoldMs(prefs(c).getInt(KEY_HOLD_MS, AppOrdering.HOLD_DEFAULT_MS));
    }

    static void setHoldMs(Context c, int ms) {
        prefs(c).edit().putInt(KEY_HOLD_MS, AppOrdering.clampHoldMs(ms)).apply();
    }

    static int getMultiTapMs(Context c) {
        return AppOrdering.clampMultiTapMs(prefs(c).getInt(KEY_MULTI_TAP_MS, AppOrdering.MULTI_TAP_DEFAULT_MS));
    }

    static void setMultiTapMs(Context c, int ms) {
        prefs(c).edit().putInt(KEY_MULTI_TAP_MS, AppOrdering.clampMultiTapMs(ms)).apply();
    }

    // ---- Wheel behavior outside launcher ----------------------------------------------------

    static int getWheelOutsideMode(Context c) {
        int m = prefs(c).getInt(KEY_WHEEL_OUTSIDE_MODE, WHEEL_MODE_VOLUME);
        return m == WHEEL_MODE_SCROLL ? WHEEL_MODE_SCROLL : WHEEL_MODE_VOLUME;
    }

    static void setWheelOutsideMode(Context c, int mode) {
        prefs(c).edit().putInt(KEY_WHEEL_OUTSIDE_MODE,
                mode == WHEEL_MODE_SCROLL ? WHEEL_MODE_SCROLL : WHEEL_MODE_VOLUME).apply();
    }

    static boolean isWheelVolumeOutside(Context c) {
        return getWheelOutsideMode(c) == WHEEL_MODE_VOLUME;
    }

    // ---- Haptic strength --------------------------------------------------------------------

    static int getHapticStrength(Context c) {
        int s = prefs(c).getInt(KEY_HAPTIC_STRENGTH, HAPTIC_WEAK);
        return (s >= 0 && s < HAPTIC_COUNT) ? s : HAPTIC_WEAK;
    }

    static void setHapticStrength(Context c, int strength) {
        int clamped = (strength >= 0 && strength < HAPTIC_COUNT) ? strength : HAPTIC_WEAK;
        prefs(c).edit().putInt(KEY_HAPTIC_STRENGTH, clamped).apply();
    }

    // ---- Theme & Home layout lock -----------------------------------------------------------

    static int getTheme(Context c) {
        int t = prefs(c).getInt(KEY_THEME, THEME_DARK);
        return (t >= 0 && t < THEME_COUNT) ? t : THEME_DARK;
    }

    static void setTheme(Context c, int theme) {
        int clamped = (theme >= 0 && theme < THEME_COUNT) ? theme : THEME_DARK;
        prefs(c).edit()
                .putInt(KEY_THEME, clamped)
                .putString(KEY_CUSTOM_THEME_ID, "")
                .apply();
    }

    static String getCustomThemeId(Context c) {
        String id = prefs(c).getString(KEY_CUSTOM_THEME_ID, "");
        return id == null ? "" : id;
    }

    static void setCustomThemeId(Context c, String id) {
        prefs(c).edit().putString(KEY_CUSTOM_THEME_ID, id == null ? "" : id).apply();
    }

    static boolean isHomeLocked(Context c) {
        return prefs(c).getBoolean(KEY_HOME_LOCKED, false);
    }

    static void setHomeLocked(Context c, boolean locked) {
        prefs(c).edit().putBoolean(KEY_HOME_LOCKED, locked).apply();
    }

    // ---- Home Hero + 3x3 shortcut slots -----------------------------------------------------

    static String getHomeHero(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains(KEY_HOME_HERO)) {
            String v = p.getString(KEY_HOME_HERO, null);
            if (v != null) return v;
        }
        if (isInstalled(c, OFFICIAL_MUSE)) return OFFICIAL_MUSE;
        if (isInstalled(c, MUSE_ROOMS)) return MUSE_ROOMS;
        return ACT_GEMINI_LIVE;
    }

    static void setHomeHero(Context c, String target) {
        prefs(c).edit().putString(KEY_HOME_HERO, target == null ? ACT_NONE : target).apply();
    }

    static String getHomeSlot(Context c, int index) {
        if (index == SLOT_HERO) return getHomeHero(c);
        String key = KEY_HOME_SLOT_PREFIX + index;
        SharedPreferences p = prefs(c);
        if (p.contains(key)) {
            String v = p.getString(key, null);
            if (v != null) return v;
        }
        switch (index) {
            case 0:
                if (isInstalled(c, MUSE_ROOMS)) return MUSE_ROOMS;
                if (isInstalled(c, OFFICIAL_MUSE)) return OFFICIAL_MUSE;
                return ACT_MUSIC;
            case 1:
                return ACT_GEMINI_LIVE;
            case 2:
                return ACT_CAMERA;
            case 3:
                if (isInstalled(c, YT_MUSIC)) return YT_MUSIC;
                if (isInstalled(c, GRAMOPHONE)) return GRAMOPHONE;
                return ACT_MUSIC;
            case 4:
                if (isInstalled(c, WEATHER_BREEZY)) return WEATHER_BREEZY;
                if (isInstalled(c, CALENDAR_AOSP)) return CALENDAR_AOSP;
                if (isInstalled(c, CALENDAR_ETAR)) return CALENDAR_ETAR;
                return ACT_STAY_AWAKE;
            case 5:
                return ANDROID_SETTINGS;
            case 6:
                if (isInstalled(c, GALLERY_DOT)) return GALLERY_DOT;
                if (isInstalled(c, GALLERY_GLIMPSE)) return GALLERY_GLIMPSE;
                return CLOCK_AOSP;
            case 7:
                if (isInstalled(c, BROWSER_PAGES)) return BROWSER_PAGES;
                if (isInstalled(c, BROWSER_JELLY)) return BROWSER_JELLY;
                return CLOCK_AOSP;
            case 8:
            default:
                if (isInstalled(c, MESSAGING_CIPHER)) return MESSAGING_CIPHER;
                if (isInstalled(c, CLOCK_AOSP)) return CLOCK_AOSP;
                return ACT_NOTIFICATIONS;
        }
    }

    static void setHomeSlot(Context c, int index, String target) {
        if (index == SLOT_HERO) { setHomeHero(c, target); return; }
        if (index < 0 || index >= HOME_SLOT_COUNT) return;
        prefs(c).edit().putString(KEY_HOME_SLOT_PREFIX + index, target == null ? ACT_NONE : target).apply();
    }

    /** Swaps any two Home slots (supports Hero SLOT_HERO and 3x3 indices 0..8). */
    static void swapHomeSlots(Context c, int slotA, int slotB) {
        if (slotA == slotB) return;
        String valA = getHomeSlot(c, slotA);
        String valB = getHomeSlot(c, slotB);
        SharedPreferences.Editor ed = prefs(c).edit();
        ed.putString(slotA == SLOT_HERO ? KEY_HOME_HERO : (KEY_HOME_SLOT_PREFIX + slotA), valB);
        ed.putString(slotB == SLOT_HERO ? KEY_HOME_HERO : (KEY_HOME_SLOT_PREFIX + slotB), valA);
        ed.apply();
    }

    // ---- Apps wheel sort, pins, hidden, recents ---------------------------------------------

    static int getSortMode(Context c) {
        int m = prefs(c).getInt(KEY_SORT_MODE, AppOrdering.SORT_RECENT);
        return m == AppOrdering.SORT_NAME ? AppOrdering.SORT_NAME : AppOrdering.SORT_RECENT;
    }

    static void setSortMode(Context c, int mode) {
        prefs(c).edit().putInt(KEY_SORT_MODE,
                mode == AppOrdering.SORT_NAME ? AppOrdering.SORT_NAME : AppOrdering.SORT_RECENT).apply();
    }

    static Set<String> getPinned(Context c) {
        Set<String> s = prefs(c).getStringSet(KEY_PINNED_PKGS, null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    static boolean togglePinned(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        Set<String> next = getPinned(c);
        boolean added;
        if (next.contains(pkg)) { next.remove(pkg); added = false; }
        else { next.add(pkg); added = true; }
        prefs(c).edit().putStringSet(KEY_PINNED_PKGS, next).apply();
        return added;
    }

    static Set<String> getHidden(Context c) {
        Set<String> s = prefs(c).getStringSet(KEY_HIDDEN_PKGS, null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    static boolean toggleHidden(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        Set<String> next = getHidden(c);
        boolean added;
        if (next.contains(pkg)) { next.remove(pkg); added = false; }
        else { next.add(pkg); added = true; }
        prefs(c).edit().putStringSet(KEY_HIDDEN_PKGS, next).apply();
        return added;
    }

    static void recordLaunch(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.startsWith("@")) return;
        if (c.getPackageName().equals(pkg)) return;
        prefs(c).edit().putLong(KEY_RECENT_PREFIX + pkg, System.currentTimeMillis()).apply();
    }

    static Map<String, Long> getRecentMap(Context c) {
        Map<String, ?> all = prefs(c).getAll();
        if (all == null || all.isEmpty()) return Collections.emptyMap();
        Map<String, Long> out = new HashMap<>();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            if (k != null && k.startsWith(KEY_RECENT_PREFIX) && e.getValue() instanceof Long) {
                out.put(k.substring(KEY_RECENT_PREFIX.length()), (Long) e.getValue());
            }
        }
        return out;
    }

    /** Human-readable label for a built-in action token or package name. */
    static String actionLabel(Context c, String action) {
        if (action == null || action.isEmpty()) return c.getString(R.string.long_press_gemini_live);
        switch (action) {
            case ACT_QUICK_SETTINGS: return c.getString(R.string.action_quick_settings);
            case ACT_NOTIFICATIONS: return c.getString(R.string.action_notifications);
            case ACT_RECENTS: return c.getString(R.string.action_recents);
            case ACT_BACK: return c.getString(R.string.action_back);
            case ACT_CAMERA: return c.getString(R.string.camera);
            case ACT_MUSIC: return c.getString(R.string.music);
            case ACT_STAY_AWAKE: return c.getString(R.string.stay_awake);
            case ACT_VOLUME: return c.getString(R.string.action_volume);
            case ACT_SCREENSHOT: return c.getString(R.string.action_screenshot);
            case ACT_SLEEP: return c.getString(R.string.action_sleep);
            case ACT_NONE: return c.getString(R.string.action_none);
            default:
                try {
                    PackageManager pm = c.getPackageManager();
                    return pm.getApplicationLabel(pm.getApplicationInfo(action, 0)).toString();
                } catch (Exception e) {
                    return action;
                }
        }
    }
}
