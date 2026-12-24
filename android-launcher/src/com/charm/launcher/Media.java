package com.charm.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import java.util.List;

/** Reads the active media session: the one playing, else the most recent one. */
final class Media {
    private Media() {}

    static ComponentName listener(Context c) { return new ComponentName(c, MediaListener.class); }

    /** Null when nothing is playing/paused or notification access hasn't been granted. */
    static MediaController current(Context c) {
        try {
            MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
            List<MediaController> list = m.getActiveSessions(listener(c));
            if (list.isEmpty()) return null;
            for (MediaController mc : list) if (isPlaying(mc)) return mc;
            for (MediaController mc : list) if (isLivePaused(mc)) return mc;
            return null;
        } catch (SecurityException e) {
            return null;
        }
    }

    /** True for a paused session that still holds real track metadata (excludes STOPPED / NONE / cleared sessions). */
    private static boolean isLivePaused(MediaController mc) {
        if (mc == null) return false;
        PlaybackState s = mc.getPlaybackState();
        if (s == null || s.getState() != PlaybackState.STATE_PAUSED) return false;
        return !text(mc.getMetadata(), MediaMetadata.METADATA_KEY_TITLE).isEmpty();
    }

    static boolean isPlaying(MediaController mc) {
        return isPlaying(mc == null ? null : mc.getPlaybackState());
    }

    static boolean isPlaying(PlaybackState s) {
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    static long duration(MediaController mc) {
        return duration(mc == null ? null : mc.getMetadata());
    }

    static long duration(MediaMetadata md) {
        return md == null ? 0 : Math.max(0, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
    }

    /** Current position, extrapolated from the last state update while playing. d: track length, 0 if unknown. */
    static long position(PlaybackState s, long d) {
        if (s == null) return 0;
        long pos = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) {
            pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        }
        return d > 0 ? Math.min(Math.max(0, pos), d) : Math.max(0, pos);
    }

    static float progress(MediaController mc) {
        long d = duration(mc);
        return d > 0 ? position(mc.getPlaybackState(), d) / (float) d : 0f;
    }

    static String text(MediaMetadata md, String key) {
        CharSequence t = md == null ? null : md.getText(key);
        return t == null ? "" : t.toString();
    }

    static Bitmap art(MediaMetadata md) {
        if (md == null) return null;
        for (String k : new String[]{MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            Bitmap b = md.getBitmap(k);
            if (b != null) return b;
        }
        return null;
    }

    static String appLabel(Context c, MediaController mc) {
        if (mc == null) return "";
        String pkg = mc.getPackageName();
        if ("com.google.android.apps.youtube.music".equals(pkg)) return "YT Music";
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    static void playPause(MediaController mc) {
        if (mc == null) return;
        if (isPlaying(mc)) mc.getTransportControls().pause(); else mc.getTransportControls().play();
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }
}
