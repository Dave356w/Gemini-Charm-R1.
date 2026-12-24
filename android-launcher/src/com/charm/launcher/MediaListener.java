package com.charm.launcher;

import android.app.Notification;
import android.app.ActivityOptions;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Notification access: lets the launcher read media sessions (now playing, play/pause), count and list
 * waiting notifications, and snooze or stop a ringing alarm from the side button.
 * Enabled with: adb shell cmd notification allow_listener com.charm.launcher/com.charm.launcher.MediaListener
 */
public class MediaListener extends NotificationListenerService {
    private static volatile MediaListener instance;
    /** Set only while the watch face or the notification list is visible, so nothing is counted with the screen off. Runs on the main thread. */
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
     * Notifications worth looking at: not ongoing, not media controls, not minimised, and a group counts by its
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

    /** What the notification list shows of one notification. */
    static final class Notice {
        final String key, group, pkg, title, text;
        final long when;
        final boolean clearable, autoCancel;
        final PendingIntent open;

        Notice(StatusBarNotification s) {
            Notification no = s.getNotification();
            key = s.getKey();
            group = s.getGroupKey();
            pkg = s.getPackageName();
            title = plain(no.extras, Notification.EXTRA_TITLE);
            text = body(no.extras);
            when = no.when > 0 ? no.when : s.getPostTime();
            clearable = s.isClearable();
            autoCancel = (no.flags & Notification.FLAG_AUTO_CANCEL) != 0;
            open = no.contentIntent;
        }
    }

    private static final int MAX_TEXT = 1000, MAX_MESSAGES = 5;

    private static String plain(Bundle extras, String key) {
        return clean(extras == null ? null : extras.getCharSequence(key));
    }

    /** Without the app's own styling, and cut: other apps decide how long it is. */
    private static String clean(CharSequence c) {
        if (c == null) return "";
        return (c.length() > MAX_TEXT ? c.subSequence(0, MAX_TEXT) : c).toString().trim();
    }

    /** The fullest text there is: a chat's last messages, newest first so a cut loses the oldest, else the long text, else the lines, else the short text. */
    private static String body(Bundle extras) {
        if (extras == null) return "";
        try {
            Parcelable[] raw = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (raw != null) {
                List<Notification.MessagingStyle.Message> all = Notification.MessagingStyle.Message.getMessagesFromBundleArray(raw);
                List<String> lines = new ArrayList<>();
                for (int i = all.size() - 1; i >= Math.max(0, all.size() - MAX_MESSAGES); i--) {
                    Notification.MessagingStyle.Message m = all.get(i);
                    CharSequence who = m.getSenderPerson() == null ? null : m.getSenderPerson().getName();
                    String said = clean(m.getText());
                    if (!said.isEmpty()) lines.add(who == null ? said : who + ": " + said);
                }
                if (!lines.isEmpty()) return clean(String.join("\n", lines));
            }
        } catch (Exception ignored) {}  // a malformed one still has its plain text
        String big = plain(extras, Notification.EXTRA_BIG_TEXT);
        if (!big.isEmpty()) return big;
        CharSequence[] rows = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (rows != null && rows.length > 0) {
            List<String> lines = new ArrayList<>();
            for (CharSequence r : rows) if (r != null) lines.add(clean(r));
            return clean(String.join("\n", lines));
        }
        return plain(extras, Notification.EXTRA_TEXT);
    }

    /** The counted notifications, in Android's own order. Call off the main thread. */
    static List<Notice> notices() {
        List<Notice> found = new ArrayList<>();
        for (StatusBarNotification s : waiting()) {
            try { found.add(new Notice(s)); } catch (Exception ignored) {}  // unreadable extras: skip that one
        }
        return found;
    }

    /** Opens what a tap on it in the shade would. False when that isn't possible any more. */
    static boolean open(Context c, Notice n) {
        try {
            // Since Android 14 the sender has to pass on its own right to start an activity.
            Bundle options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            n.open.send(c, 0, null, null, null, null, options);
        } catch (Exception e) {
            return false;
        }
        // Only the shade does this by itself.
        if (n.autoCancel && n.clearable) dismiss(java.util.Collections.singletonList(n));
        return true;
    }

    /** Dismisses them, along with any group header left without notifications (it would show up as one itself). */
    static void dismiss(List<Notice> gone) {
        MediaListener s = instance;
        if (s == null) return;
        Set<String> keys = new HashSet<>(), groups = new HashSet<>();
        for (Notice n : gone) { keys.add(n.key); groups.add(n.group); }
        StatusBarNotification[] all = active();
        for (StatusBarNotification n : all) {
            if (!keys.contains(n.getKey()) && (n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) groups.remove(n.getGroupKey());
        }
        for (StatusBarNotification n : all) {
            if (groups.contains(n.getGroupKey()) && n.isClearable()) keys.add(n.getKey());
        }
        try { s.cancelNotifications(keys.toArray(new String[0])); } catch (Exception ignored) {}
    }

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
        return t.contains("snooze") ? 2 : t.contains("stop") || t.contains("dismiss") ? 1 : 0;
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
