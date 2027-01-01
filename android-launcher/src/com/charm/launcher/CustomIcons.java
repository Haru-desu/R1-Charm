package com.charm.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;

/**
 * Stores user-selected custom app icons locally in private app storage (files/custom_icons/<pkg>.png).
 * Automatically center-crops any gallery image or screenshot into a crisp 192x192 square PNG.
 */
final class CustomIcons {
    private CustomIcons() {}

    private static final String DIR_NAME = "custom_icons";
    private static final int SAVED_PX = 192;

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR_NAME);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File fileFor(Context c, String pkg) {
        String safe = (pkg == null ? "unknown" : pkg).replaceAll("[^a-zA-Z0-9._-]", "_");
        return new File(dir(c), safe + ".png");
    }

    static boolean hasCustom(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        File f = fileFor(c, pkg);
        return f.exists() && f.length() > 0;
    }

    static long lastModified(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return 0L;
        File f = fileFor(c, pkg);
        return f.exists() ? f.lastModified() : 0L;
    }

    static int count(Context c) {
        File d = new File(c.getFilesDir(), DIR_NAME);
        if (!d.exists()) return 0;
        File[] files = d.listFiles((dir1, name) -> name.endsWith(".png"));
        return files == null ? 0 : files.length;
    }

    static Bitmap loadRaw(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        File f = fileFor(c, pkg);
        if (!f.exists() || f.length() <= 0) return null;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    static boolean saveFromUri(Context c, String pkg, Uri uri) {
        if (pkg == null || pkg.isEmpty() || uri == null) return false;
        Bitmap decoded = null;
        Bitmap cropped = null;
        Bitmap scaled = null;
        try {
            ImageDecoder.Source src = ImageDecoder.createSource(c.getContentResolver(), uri);
            decoded = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int w = info.getSize().getWidth();
                int h = info.getSize().getHeight();
                int min = Math.min(w, h);
                if (min > 384) {
                    float scale = 384f / min;
                    decoder.setTargetSize(
                            Math.max(1, Math.round(w * scale)),
                            Math.max(1, Math.round(h * scale)));
                }
            });
            if (decoded == null) return false;
            int w = decoded.getWidth();
            int h = decoded.getHeight();
            int side = Math.min(w, h);
            if (side <= 0) return false;
            int x = (w - side) / 2;
            int y = (h - side) / 2;
            cropped = Bitmap.createBitmap(decoded, x, y, side, side);
            scaled = side == SAVED_PX
                    ? cropped
                    : Bitmap.createScaledBitmap(cropped, SAVED_PX, SAVED_PX, true);
            File out = fileFor(c, pkg);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                return scaled.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        } catch (Exception | OutOfMemoryError e) {
            return false;
        } finally {
            if (scaled != null && scaled != cropped && scaled != decoded) scaled.recycle();
            if (cropped != null && cropped != decoded) cropped.recycle();
            if (decoded != null) decoded.recycle();
        }
    }

    static boolean remove(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        File f = fileFor(c, pkg);
        return !f.exists() || f.delete();
    }
}
