package com.charm.launcher;

import android.app.Notification;
import android.app.NotificationManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Notification access: lets the launcher read media sessions (now playing, play/pause), count
 * waiting notifications for the Home badge, and snooze or stop a ringing alarm from the side button.
 * Enabled with: adb shell cmd notification allow_listener com.charm.launcher/com.charm.launcher.MediaListener
 */
public class MediaListener extends NotificationListenerService {
    private static volatile MediaListener instance;
    /** Set only while the watch face is visible, so nothing is counted with the screen off. Runs on the main thread. */
    static volatile Runnable observer;

    @Override public void onListenerConnected() { instance = this; changed(); }
    @Override public void onListenerDisconnected() { instance = null; changed(); }
    @Override public void onNotificationPosted(StatusBarNotification n) { changed(); }
    @Override public void onNotificationRemoved(StatusBarNotification n) { changed(); }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }

    private static void changed() {
        Runnable r = observer;
        if (r != null) r.run();
    }

    private static StatusBarNotification[] active() {
        MediaListener s = instance;
        try {
            StatusBarNotification[] all = s == null ? null : s.getActiveNotifications();
            return all == null ? new StatusBarNotification[0] : all;
        } catch (Exception e) {
            return new StatusBarNotification[0];
        }
    }

    /**
     * Notifications worth counting: not ongoing, not media controls, not minimised, and a group counts by its
     * children rather than its summary. Call off the main thread.
     */
    private static List<StatusBarNotification> waiting() {
        List<StatusBarNotification> found = new ArrayList<>();
        MediaListener s = instance;
        if (s == null) return found;
        StatusBarNotification[] all = active();
        Set<String> groupsWithChildren = new HashSet<>();
        for (StatusBarNotification n : all) {
            if ((n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) groupsWithChildren.add(n.getGroupKey());
        }
        RankingMap ranks = null;
        try { ranks = s.getCurrentRanking(); } catch (Exception ignored) {}
        Ranking rank = new Ranking();
        for (StatusBarNotification n : all) {
            Notification no = n.getNotification();
            if (n.isOngoing() || Notification.CATEGORY_TRANSPORT.equals(no.category)) continue;
            if ((no.flags & Notification.FLAG_GROUP_SUMMARY) != 0 && groupsWithChildren.contains(n.getGroupKey())) continue;
            if (ranks != null && ranks.getRanking(n.getKey(), rank)
                    && rank.getImportance() <= NotificationManager.IMPORTANCE_MIN) continue;
            found.add(n);
        }
        return found;
    }

    static int count() { return waiting().size(); }

    static boolean isConnected() { return instance != null; }

    /**
     * Presses Snooze on a ringing alarm, or Stop / Dismiss when it has no Snooze (a timer). Button names are matched
     * in English. False when nothing is ringing or no such button exists, so the press keeps its normal meaning.
     */
    static boolean silenceAlarm() {
        MediaListener s = instance;
        if (s == null) return false;
        boolean sounding = alarmSounding(s);
        Notification.Action best = null;
        int bestScore = 0;
        for (StatusBarNotification n : active()) {
            Notification no = n.getNotification();
            if (!Notification.CATEGORY_ALARM.equals(no.category) || no.actions == null) continue;
            // An upcoming or snoozed alarm is in the same category but neither takes over the screen nor sounds.
            if (no.fullScreenIntent == null && !sounding) continue;
            for (Notification.Action a : no.actions) {
                int score = score(a.title) + (no.fullScreenIntent != null ? 10 : 0);
                if (score(a.title) > 0 && a.actionIntent != null && score > bestScore) { bestScore = score; best = a; }
            }
        }
        if (best == null) return false;
        try { best.actionIntent.send(); return true; } catch (Exception e) { return false; }
    }

    private static int score(CharSequence title) {
        String t = title == null ? "" : title.toString().toLowerCase(Locale.ROOT);
        if (t.contains("snooze") || t.contains("スヌーズ")) return 2;
        if (t.contains("stop") || t.contains("dismiss")
                || t.contains("停止") || t.contains("解除") || t.contains("閉じる")) return 1;
        return 0;
    }

    private static boolean alarmSounding(MediaListener s) {
        AudioManager am = s.getSystemService(AudioManager.class);
        if (am == null) return false;
        for (AudioPlaybackConfiguration c : am.getActivePlaybackConfigurations()) {
            if (c.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM) return true;
        }
        return false;
    }
}
