package com.charm.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Process;
import android.provider.MediaStore;
import android.widget.Toast;

/**
 * Launches Android's configured default camera app (e.g. Open Camera, Aperture, or CameraX) via
 * MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, falling back to explicit packages only when no
 * default handler is advertised.
 */
final class CameraLaunch {
    private CameraLaunch() {}

    /**
     * Returns the concrete default camera package configured in Android, or null if the system
     * resolver/chooser will handle selection (or no camera app is installed).
     */
    static String resolveDefaultCameraPackage(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            Intent still = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            ResolveInfo ri = pm.resolveActivity(still, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null || ri.activityInfo == null) return null;
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.isEmpty() || "android".equals(pkg)
                    || "com.android.intentresolver".equals(pkg)) {
                return null;
            }
            return pkg;
        } catch (Exception e) {
            return null;
        }
    }

    /** Builds the camera launch Intent preferring Android's default camera handler. */
    static Intent buildDefaultCameraIntent(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent still = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        if (pm.resolveActivity(still, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            return still.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        for (String fallbackPkg : new String[]{
                CharmConfig.CAMERA_OPEN, CharmConfig.CAMERA_APERTURE, CharmConfig.CAMERA_CIPHER}) {
            Intent launch = pm.getLaunchIntentForPackage(fallbackPkg);
            if (launch != null) {
                return launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
        }
        return still.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static boolean openFromContext(Context context, boolean selfie) {
        LockService.markCameraLaunching();
        String defaultPkg = resolveDefaultCameraPackage(context);
        if (selfie) {
            if (CharmConfig.CAMERA_APERTURE.equals(defaultPkg)) {
                LauncherApps launcher = context.getSystemService(LauncherApps.class);
                try {
                    if (launcher != null && launcher.hasShortcutHostPermission()) {
                        launcher.startShortcut(CharmConfig.CAMERA_APERTURE, "shortcut_selfie", null, null,
                                Process.myUserHandle());
                        return true;
                    }
                } catch (RuntimeException unavailable) {
                    // Fall through to default camera launch with hint.
                }
            }
            if (context instanceof Activity) {
                Toast.makeText(context, R.string.toast_selfie_hint, Toast.LENGTH_SHORT).show();
            }
        }
        Intent camera = buildDefaultCameraIntent(context);
        String recordPkg = defaultPkg != null ? defaultPkg : camera.getPackage();
        try {
            if (recordPkg != null) CharmConfig.recordLaunch(context, recordPkg);
            context.startActivity(camera);
            return true;
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            if (context instanceof Activity) {
                Toast.makeText(context, R.string.toast_camera_unavailable, Toast.LENGTH_SHORT).show();
            }
            return false;
        }
    }

    static void open(Activity activity, boolean selfie) {
        openFromContext(activity, selfie);
    }
}
