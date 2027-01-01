package com.charm.launcher;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java external theme model + lightweight JSON parser/serializer with automatic contrast derivation.
 * Supports minimal JSONs (even just {"name": "...", "bg": "#...", "primary": "#..."}) as well as full palettes.
 * Kept free of Android framework dependencies so host JVM tests can verify parsing & contrast rules.
 */
final class ThemeSpec {
    final String name;
    final boolean isLight;
    final int bg;
    final int tile;
    final int tileHigh;
    final int tileHighest;
    final int border;
    final int primary;
    final int onPrimary;
    final int primaryContainer;
    final int onPrimaryContainer;
    final int secondary;
    final int tertiary;
    final int amberTonal;
    final int onAmber;
    final int text;
    final int textSub;
    final int grey;

    ThemeSpec(
            String name, boolean isLight,
            int bg, int tile, int tileHigh, int tileHighest, int border,
            int primary, int onPrimary, int primaryContainer, int onPrimaryContainer,
            int secondary, int tertiary, int amberTonal, int onAmber,
            int text, int textSub, int grey) {
        this.name = (name == null || name.trim().isEmpty()) ? "Custom" : name.trim();
        this.isLight = isLight;
        this.bg = bg;
        this.tile = tile;
        this.tileHigh = tileHigh;
        this.tileHighest = tileHighest;
        this.border = border;
        this.primary = primary;
        this.onPrimary = onPrimary;
        this.primaryContainer = primaryContainer;
        this.onPrimaryContainer = onPrimaryContainer;
        this.secondary = secondary;
        this.tertiary = tertiary;
        this.amberTonal = amberTonal;
        this.onAmber = onAmber;
        this.text = text;
        this.textSub = textSub;
        this.grey = grey;
    }

    /** Parses a flat JSON object into a ThemeSpec; returns null if malformed or missing bg/primary. */
    static ThemeSpec parseJson(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("\uFEFF")) s = s.substring(1).trim();
        if (s.length() < 2 || s.charAt(0) != '{' || s.charAt(s.length() - 1) != '}') return null;

        Map<String, String> strFields = new HashMap<>();
        Map<String, Boolean> boolFields = new HashMap<>();
        if (!parseFlatObject(s, strFields, boolFields)) return null;

        Integer bg = parseColor(strFields.get("bg"));
        Integer primary = parseColor(strFields.get("primary"));
        if (bg == null || primary == null) return null;

        Boolean explicitLight = boolFields.get("light");
        boolean light = explicitLight != null ? explicitLight : isBrightColor(bg);

        String name = strFields.get("name");
        if (name == null || name.trim().isEmpty()) name = "Custom Theme";
        if (name.length() > 32) name = name.substring(0, 32);

        int tile = orElse(parseColor(strFields.get("tile")),
                light ? blend(bg, 0xFFFFFFFF, 0.72f) : blend(bg, 0xFFFFFFFF, 0.09f));
        int tileHigh = orElse(parseColor(strFields.get("tileHigh")),
                light ? blend(bg, primary, 0.10f) : blend(tile, 0xFFFFFFFF, 0.08f));
        int tileHighest = orElse(parseColor(strFields.get("tileHighest")),
                light ? blend(bg, primary, 0.18f) : blend(tileHigh, 0xFFFFFFFF, 0.09f));
        int border = orElse(parseColor(strFields.get("border")),
                light ? blend(bg, 0xFF000000, 0.18f) : blend(tileHigh, 0xFFFFFFFF, 0.16f));

        int onPrimary = orElse(parseColor(strFields.get("onPrimary")),
                isBrightColor(primary) ? 0xFF101318 : 0xFFFFFFFF);
        int primaryContainer = orElse(parseColor(strFields.get("primaryContainer")),
                light ? blend(0xFFFFFFFF, primary, 0.22f) : blend(bg, primary, 0.28f));
        int onPrimaryContainer = orElse(parseColor(strFields.get("onPrimaryContainer")),
                light ? blend(primary, 0xFF000000, 0.55f) : blend(primary, 0xFFFFFFFF, 0.65f));

        int secondary = orElse(parseColor(strFields.get("secondary")),
                light ? 0xFF2E7D4F : 0xFFC4EED0);
        int tertiary = orElse(parseColor(strFields.get("tertiary")),
                light ? 0xFF6B4EA0 : blend(primary, 0xFFFFFFFF, 0.45f));
        int amberTonal = orElse(parseColor(strFields.get("amberTonal")),
                light ? 0xFFFFE082 : 0xFFFDE293);
        int onAmber = orElse(parseColor(strFields.get("onAmber")), 0xFF3F2E00);

        int text = orElse(parseColor(strFields.get("text")),
                light ? 0xFF13161C : 0xFFF1F3F4);
        int textSub = orElse(parseColor(strFields.get("textSub")),
                blend(text, bg, 0.28f));
        int grey = orElse(parseColor(strFields.get("grey")),
                blend(text, bg, 0.46f));

        return new ThemeSpec(
                name, light,
                bg, tile, tileHigh, tileHighest, border,
                primary, onPrimary, primaryContainer, onPrimaryContainer,
                secondary, tertiary, amberTonal, onAmber,
                text, textSub, grey);
    }

    /** Serializes this ThemeSpec into pretty-printed JSON suitable for sharing and editing. */
    String toJson() {
        StringBuilder sb = new StringBuilder(512);
        sb.append("{\n");
        appendStr(sb, "name", name, true);
        sb.append("  \"light\": ").append(isLight).append(",\n");
        appendHex(sb, "bg", bg, true);
        appendHex(sb, "tile", tile, true);
        appendHex(sb, "tileHigh", tileHigh, true);
        appendHex(sb, "tileHighest", tileHighest, true);
        appendHex(sb, "border", border, true);
        appendHex(sb, "primary", primary, true);
        appendHex(sb, "onPrimary", onPrimary, true);
        appendHex(sb, "primaryContainer", primaryContainer, true);
        appendHex(sb, "onPrimaryContainer", onPrimaryContainer, true);
        appendHex(sb, "secondary", secondary, true);
        appendHex(sb, "tertiary", tertiary, true);
        appendHex(sb, "amberTonal", amberTonal, true);
        appendHex(sb, "onAmber", onAmber, true);
        appendHex(sb, "text", text, true);
        appendHex(sb, "textSub", textSub, true);
        appendHex(sb, "grey", grey, false);
        sb.append("}\n");
        return sb.toString();
    }

    static String hexOf(int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    static Integer parseColor(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (!t.startsWith("#")) return null;
        String hex = t.substring(1);
        try {
            if (hex.length() == 3) {
                int r = Integer.parseInt(hex.substring(0, 1), 16) * 17;
                int g = Integer.parseInt(hex.substring(1, 2), 16) * 17;
                int b = Integer.parseInt(hex.substring(2, 3), 16) * 17;
                return 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            if (hex.length() == 6) {
                return 0xFF000000 | Integer.parseInt(hex, 16);
            }
            if (hex.length() == 8) {
                return (int) Long.parseLong(hex, 16);
            }
        } catch (NumberFormatException ignored) {}
        return null;
    }

    static boolean isBrightColor(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        // Perceptual luma (Rec. 709)
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) >= 145.0;
    }

    static int blend(int a, int b, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 0xFF) * (1f - clamped) + ((b >> 16) & 0xFF) * clamped);
        int g = Math.round(((a >> 8) & 0xFF) * (1f - clamped) + ((b >> 8) & 0xFF) * clamped);
        int bl = Math.round((a & 0xFF) * (1f - clamped) + (b & 0xFF) * clamped);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int orElse(Integer v, int fallback) {
        return v != null ? v : fallback;
    }

    private static void appendStr(StringBuilder sb, String key, String val, boolean comma) {
        sb.append("  \"").append(key).append("\": \"");
        for (int i = 0; i < val.length(); i++) {
            char ch = val.charAt(i);
            if (ch == '"' || ch == '\\') sb.append('\\').append(ch);
            else if (ch >= 0x20) sb.append(ch);
        }
        sb.append(comma ? "\",\n" : "\"\n");
    }

    private static void appendHex(StringBuilder sb, String key, int color, boolean comma) {
        sb.append("  \"").append(key).append("\": \"").append(hexOf(color))
                .append(comma ? "\",\n" : "\"\n");
    }

    /** Minimal strict flat JSON object parser (string & boolean values; ignores whitespace). */
    private static boolean parseFlatObject(String s, Map<String, String> strings, Map<String, Boolean> bools) {
        int n = s.length();
        int[] idx = {1}; // skip opening '{'
        skipWs(s, idx, n);
        if (idx[0] < n && s.charAt(idx[0]) == '}') return idx[0] == n - 1;
        while (idx[0] < n) {
            skipWs(s, idx, n);
            String key = readJsonString(s, idx, n);
            if (key == null) return false;
            skipWs(s, idx, n);
            if (idx[0] >= n || s.charAt(idx[0]) != ':') return false;
            idx[0]++;
            skipWs(s, idx, n);
            if (idx[0] >= n) return false;
            char ch = s.charAt(idx[0]);
            if (ch == '"') {
                String val = readJsonString(s, idx, n);
                if (val == null) return false;
                strings.put(key, val);
            } else if (s.startsWith("true", idx[0])) {
                bools.put(key, Boolean.TRUE);
                idx[0] += 4;
            } else if (s.startsWith("false", idx[0])) {
                bools.put(key, Boolean.FALSE);
                idx[0] += 5;
            } else if (s.startsWith("null", idx[0])) {
                idx[0] += 4;
            } else {
                // Skip simple numeric value if present (e.g. "version": 1)
                int start = idx[0];
                while (idx[0] < n && "0123456789.-+eE".indexOf(s.charAt(idx[0])) >= 0) idx[0]++;
                if (idx[0] == start) return false;
            }
            skipWs(s, idx, n);
            if (idx[0] >= n) return false;
            char sep = s.charAt(idx[0]);
            if (sep == ',') {
                idx[0]++;
                continue;
            }
            if (sep == '}') {
                idx[0]++;
                skipWs(s, idx, n);
                return idx[0] == n;
            }
            return false;
        }
        return false;
    }

    private static void skipWs(String s, int[] idx, int n) {
        while (idx[0] < n && Character.isWhitespace(s.charAt(idx[0]))) idx[0]++;
    }

    private static String readJsonString(String s, int[] idx, int n) {
        if (idx[0] >= n || s.charAt(idx[0]) != '"') return null;
        idx[0]++;
        StringBuilder out = new StringBuilder();
        while (idx[0] < n) {
            char c = s.charAt(idx[0]++);
            if (c == '"') return out.toString();
            if (c == '\\') {
                if (idx[0] >= n) return null;
                char esc = s.charAt(idx[0]++);
                switch (esc) {
                    case '"': case '\\': case '/': out.append(esc); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'u':
                        if (idx[0] + 4 > n) return null;
                        try {
                            out.append((char) Integer.parseInt(s.substring(idx[0], idx[0] + 4), 16));
                            idx[0] += 4;
                        } catch (NumberFormatException e) { return null; }
                        break;
                    default: return null;
                }
            } else {
                out.append(c);
            }
        }
        return null;
    }
}
