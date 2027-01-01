package com.charm.launcher;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java ordering and clamping helpers for R1 Charm.
 * Kept free of Android framework dependencies so host JVM tests can verify every rule.
 */
final class AppOrdering {
    private AppOrdering() {}

    static final int HOLD_MIN_MS = 180;
    static final int HOLD_MAX_MS = 800;
    static final int HOLD_DEFAULT_MS = 250;

    static final int MULTI_TAP_MIN_MS = 180;
    static final int MULTI_TAP_MAX_MS = 700;
    static final int MULTI_TAP_DEFAULT_MS = 240;

    static final int SORT_RECENT = 0;
    static final int SORT_NAME = 1;

    static final class Entry<T> {
        final String pkg;
        final String label;
        final T payload;

        Entry(String pkg, String label, T payload) {
            this.pkg = pkg;
            this.label = label == null ? "" : label;
            this.payload = payload;
        }
    }

    static int clampHoldMs(int ms) {
        return Math.max(HOLD_MIN_MS, Math.min(HOLD_MAX_MS, ms));
    }

    static int clampMultiTapMs(int ms) {
        return Math.max(MULTI_TAP_MIN_MS, Math.min(MULTI_TAP_MAX_MS, ms));
    }

    /**
     * Orders apps for the Apps wheel:
     * 1. Excludes packages in [hidden].
     * 2. User-pinned favorites ([pinned]) come first (sorted by recency in SORT_RECENT, else name).
     * 3. Remaining apps:
     *    - SORT_RECENT: recently launched apps (newest first), then priority packages, then name.
     *    - SORT_NAME: priority packages first, then name.
     */
    static <T> List<T> order(
            List<Entry<T>> items,
            Set<String> pinned,
            Set<String> hidden,
            Map<String, Long> recentMs,
            List<String> priorityOrder,
            int sortMode) {
        List<Entry<T>> favs = new ArrayList<>();
        List<Entry<T>> rest = new ArrayList<>();
        for (Entry<T> e : items) {
            if (hidden != null && hidden.contains(e.pkg)) continue;
            if (pinned != null && pinned.contains(e.pkg)) favs.add(e);
            else rest.add(e);
        }
        Collator collator = Collator.getInstance();
        favs.sort((a, b) -> compareEntries(a, b, recentMs, priorityOrder, sortMode, collator));
        rest.sort((a, b) -> compareEntries(a, b, recentMs, priorityOrder, sortMode, collator));

        List<T> out = new ArrayList<>(favs.size() + rest.size());
        for (Entry<T> e : favs) out.add(e.payload);
        for (Entry<T> e : rest) out.add(e.payload);
        return out;
    }

    private static <T> int compareEntries(
            Entry<T> a,
            Entry<T> b,
            Map<String, Long> recentMs,
            List<String> priorityOrder,
            int sortMode,
            Collator collator) {
        if (sortMode == SORT_RECENT && recentMs != null) {
            long ta = recentMs.getOrDefault(a.pkg, 0L);
            long tb = recentMs.getOrDefault(b.pkg, 0L);
            if (ta != tb) return Long.compare(tb, ta);
        }
        if (priorityOrder != null) {
            int ia = priorityOrder.indexOf(a.pkg);
            int ib = priorityOrder.indexOf(b.pkg);
            if (ia >= 0 && ib >= 0 && ia != ib) return Integer.compare(ia, ib);
            if (ia >= 0 && ib < 0) return -1;
            if (ib >= 0 && ia < 0) return 1;
        }
        int cmp = collator.compare(a.label, b.label);
        return cmp != 0 ? cmp : a.pkg.compareTo(b.pkg);
    }

    /**
     * Picks up to [limit] most recently launched packages that exist in [installedPkgs],
     * optionally excluding packages already placed in [excludePkgs].
     */
    static List<String> topRecent(
            Map<String, Long> recentMs,
            Collection<String> installedPkgs,
            Set<String> excludePkgs,
            int limit) {
        if (recentMs == null || recentMs.isEmpty() || limit <= 0) return new ArrayList<>();
        List<Map.Entry<String, Long>> list = new ArrayList<>();
        for (Map.Entry<String, Long> e : recentMs.entrySet()) {
            if (e.getValue() == null || e.getValue() <= 0L) continue;
            if (installedPkgs != null && !installedPkgs.contains(e.getKey())) continue;
            if (excludePkgs != null && excludePkgs.contains(e.getKey())) continue;
            list.add(e);
        }
        list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<String> out = new ArrayList<>(Math.min(limit, list.size()));
        for (int i = 0; i < list.size() && out.size() < limit; i++) {
            out.add(list.get(i).getKey());
        }
        return out;
    }
}
