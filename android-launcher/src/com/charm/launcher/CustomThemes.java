package com.charm.launcher;

import android.content.Context;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages imported external JSON themes in private app storage (files/custom_themes/<id>.json).
 * Requires zero storage permissions: imports/exports via Android's standard SAF document picker.
 */
final class CustomThemes {
    private CustomThemes() {}

    private static final String DIR_NAME = "custom_themes";
    private static final int MAX_BYTES = 64 * 1024;

    static final class Entry {
        final String id;
        final ThemeSpec spec;
        Entry(String id, ThemeSpec spec) {
            this.id = id;
            this.spec = spec;
        }
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR_NAME);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File fileFor(Context c, String id) {
        String safe = (id == null ? "theme" : id).replaceAll("[^a-zA-Z0-9._-]", "_");
        return new File(dir(c), safe + ".json");
    }

    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        File d = new File(c.getFilesDir(), DIR_NAME);
        if (!d.exists()) return out;
        File[] files = d.listFiles((f, name) -> name.endsWith(".json"));
        if (files == null) return out;
        for (File f : files) {
            String raw = readFileUtf8(f);
            ThemeSpec spec = ThemeSpec.parseJson(raw);
            if (spec != null) {
                String name = f.getName();
                String id = name.substring(0, name.length() - 5);
                out.add(new Entry(id, spec));
            }
        }
        java.text.Collator collator = java.text.Collator.getInstance();
        out.sort((a, b) -> collator.compare(a.spec.name, b.spec.name));
        return out;
    }

    static ThemeSpec loadById(Context c, String id) {
        if (id == null || id.isEmpty()) return null;
        File f = fileFor(c, id);
        if (!f.exists() || f.length() <= 0 || f.length() > MAX_BYTES) return null;
        return ThemeSpec.parseJson(readFileUtf8(f));
    }

    static Entry importFromUri(Context c, Uri uri) {
        if (uri == null) return null;
        try (InputStream is = c.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = is.read(buf)) != -1) {
                total += n;
                if (total > MAX_BYTES) return null;
                bos.write(buf, 0, n);
            }
            String raw = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            ThemeSpec spec = ThemeSpec.parseJson(raw);
            if (spec == null) return null;
            String id = makeSafeId(spec.name);
            File out = fileFor(c, id);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(spec.toJson().getBytes(StandardCharsets.UTF_8));
            }
            return new Entry(id, spec);
        } catch (Exception e) {
            return null;
        }
    }

    static boolean exportToUri(Context c, ThemeSpec spec, Uri uri) {
        if (spec == null || uri == null) return false;
        try (OutputStream os = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (os == null) return false;
            os.write(spec.toJson().getBytes(StandardCharsets.UTF_8));
            os.flush();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean delete(Context c, String id) {
        if (id == null || id.isEmpty()) return false;
        File f = fileFor(c, id);
        return !f.exists() || f.delete();
    }

    private static String makeSafeId(String name) {
        String ascii = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        ascii = ascii.replaceAll("^_+|_+$", "");
        if (ascii.length() > 24) ascii = ascii.substring(0, 24);
        if (ascii.isEmpty()) {
            // Deterministic short hash for non-ASCII names (e.g. Japanese) so re-importing updates cleanly
            int h = name == null ? 0 : name.hashCode();
            ascii = "theme_" + Integer.toHexString(h & 0xFFFFFF);
        }
        return ascii;
    }

    private static String readFileUtf8(File f) {
        try (FileInputStream fis = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = fis.read(buf)) != -1) {
                total += n;
                if (total > MAX_BYTES) return null;
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
