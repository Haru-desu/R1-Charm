package com.charm.launcher;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AppOrderingTest {
    public static void main(String[] args) {
        // 1. Clamping bounds for hold & multi-tap windows
        assert AppOrdering.clampHoldMs(50) == AppOrdering.HOLD_MIN_MS;
        assert AppOrdering.clampHoldMs(250) == 250;
        assert AppOrdering.clampHoldMs(500) == 500;
        assert AppOrdering.clampHoldMs(5000) == AppOrdering.HOLD_MAX_MS;
        assert AppOrdering.clampMultiTapMs(100) == AppOrdering.MULTI_TAP_MIN_MS;
        assert AppOrdering.clampMultiTapMs(420) == 420;
        assert AppOrdering.clampMultiTapMs(2000) == AppOrdering.MULTI_TAP_MAX_MS;

        // 2. Ordering: pinned first, hidden excluded, recent-first within groups
        List<AppOrdering.Entry<String>> items = Arrays.asList(
                new AppOrdering.Entry<>("pkg.alpha", "Alpha", "pkg.alpha"),
                new AppOrdering.Entry<>("pkg.muse", "Muse", "pkg.muse"),
                new AppOrdering.Entry<>("pkg.gemini", "Gemini", "pkg.gemini"),
                new AppOrdering.Entry<>("pkg.hidden", "Hidden", "pkg.hidden"),
                new AppOrdering.Entry<>("pkg.zeta", "Zeta", "pkg.zeta")
        );
        Set<String> pinned = new HashSet<>(Collections.singletonList("pkg.zeta"));
        Set<String> hidden = new HashSet<>(Collections.singletonList("pkg.hidden"));
        Map<String, Long> recents = new HashMap<>();
        recents.put("pkg.alpha", 3000L);
        recents.put("pkg.muse", 5000L);
        List<String> priority = Arrays.asList("pkg.gemini", "pkg.muse");

        List<String> recentOrdered = AppOrdering.order(
                items, pinned, hidden, recents, priority, AppOrdering.SORT_RECENT);
        assert recentOrdered.equals(Arrays.asList("pkg.zeta", "pkg.muse", "pkg.alpha", "pkg.gemini"))
                : "Unexpected SORT_RECENT order: " + recentOrdered;

        List<String> nameOrdered = AppOrdering.order(
                items, pinned, hidden, recents, priority, AppOrdering.SORT_NAME);
        assert nameOrdered.equals(Arrays.asList("pkg.zeta", "pkg.gemini", "pkg.muse", "pkg.alpha"))
                : "Unexpected SORT_NAME order: " + nameOrdered;

        // 3. Top recent strip excludes home slots and uninstalled apps
        Set<String> installed = new HashSet<>(Arrays.asList("pkg.alpha", "pkg.muse", "pkg.gemini"));
        Set<String> exclude = new HashSet<>(Collections.singletonList("pkg.muse"));
        recents.put("pkg.uninstalled", 9999L);
        List<String> top = AppOrdering.topRecent(recents, installed, exclude, 3);
        assert top.equals(Collections.singletonList("pkg.alpha")) : "Unexpected topRecent: " + top;

        // 4. Hidden wins over pinned
        Set<String> both = new HashSet<>(Collections.singletonList("pkg.hidden"));
        List<String> hiddenWins = AppOrdering.order(
                items, both, hidden, recents, priority, AppOrdering.SORT_RECENT);
        assert !hiddenWins.contains("pkg.hidden");

        System.out.println("12 AppOrdering assertions passed");
    }
}
