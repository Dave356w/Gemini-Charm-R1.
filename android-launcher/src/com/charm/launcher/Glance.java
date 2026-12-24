package com.charm.launcher;

import android.app.AlarmManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.text.format.DateFormat;
import java.util.Calendar;
import java.util.Date;

/** Small reads for the watch face. Called off the main thread, only while the watch face is visible. */
final class Glance {
    private Glance() {}

    private static final long ONGOING_GRACE_MS = 30 * 60_000L;

    /**
     * "Now · Team sync", "In 49 min · Team sync", "12:30 PM · Lunch", "Tomorrow 9:30 AM · Standup", or null
     * when nothing in the next 12 h. Time first, so ellipsizing cuts the title.
     */
    static String nextEvent(Context c) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null;
        long now = System.currentTimeMillis();
        String[] cols = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY};
        Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(ub, now);
        ContentUris.appendId(ub, now + 12 * 3600_000L);
        String sel = "(" + CalendarContract.Instances.STATUS + " IS NULL OR " + CalendarContract.Instances.STATUS + "!="
                + CalendarContract.Events.STATUS_CANCELED + ") AND (" + CalendarContract.Instances.SELF_ATTENDEE_STATUS
                + " IS NULL OR " + CalendarContract.Instances.SELF_ATTENDEE_STATUS + "!="
                + CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED + ")"
                + " AND " + CalendarContract.Instances.VISIBLE + "=1"
                + " AND " + CalendarContract.Instances.ALL_DAY + "=0";  // all-day events don't need a countdown
        try (Cursor cur = c.getContentResolver().query(ub.build(), cols, sel, null, CalendarContract.Instances.BEGIN + " ASC")) {
            String nowTitle = null, nextTitle = null;
            long nowBegin = Long.MIN_VALUE, nextBegin = Long.MAX_VALUE;
            while (cur != null && cur.moveToNext()) {
                long begin = cur.getLong(1), end = cur.getLong(2);
                if (end <= now) continue;
                String title = cur.getString(0) == null ? "Event" : cur.getString(0);
                if (begin <= now) { if (begin > nowBegin) { nowBegin = begin; nowTitle = title; } }
                else if (begin < nextBegin) { nextBegin = begin; nextTitle = title; }
            }
            // A long-running event (an all-afternoon block) shouldn't hide the next meeting.
            if (nowTitle != null && (nextTitle == null || now - nowBegin <= ONGOING_GRACE_MS)) return "Now · " + nowTitle;
            if (nextTitle == null) return null;
            long mins = (nextBegin - now) / 60_000L;
            if (mins < 60) return "In " + Math.max(1, mins) + " min · " + nextTitle;
            return dayPrefix(now, nextBegin) + DateFormat.getTimeFormat(c).format(new Date(nextBegin)) + " · " + nextTitle;
        } catch (Exception e) {
            return null;
        }
    }

    /** "Alarm 6:30 AM" when one is set for the next 24 h (so no day is needed), else null. */
    static String nextAlarm(Context c) {
        try {
            AlarmManager.AlarmClockInfo a = c.getSystemService(AlarmManager.class).getNextAlarmClock();
            if (a == null) return null;
            long in = a.getTriggerTime() - System.currentTimeMillis();
            if (in < 0 || in >= 24 * 3600_000L) return null;
            return "Alarm " + DateFormat.getTimeFormat(c).format(new Date(a.getTriggerTime()));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * True when the next alarm is Google Clock's and Clock may not post notifications: it would then come due with
     * no sound, screen or message.
     */
    static boolean alarmIsSilent(Context c) {
        try {
            AlarmManager.AlarmClockInfo a = c.getSystemService(AlarmManager.class).getNextAlarmClock();
            if (a == null || a.getShowIntent() == null
                    || !MainActivity.G_CLOCK.equals(a.getShowIntent().getCreatorPackage())) return false;
            return c.getPackageManager().checkPermission(android.Manifest.permission.POST_NOTIFICATIONS, MainActivity.G_CLOCK)
                    != PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    /** "" for today, "Tomorrow " for tomorrow, else the short weekday. */
    private static String dayPrefix(long now, long when) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        a.setTimeInMillis(now);
        b.setTimeInMillis(when);
        if (a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)) return "";
        a.add(Calendar.DAY_OF_YEAR, 1);
        if (a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)) return "Tomorrow ";
        return DateFormat.format("EEE", when) + " ";
    }

    /**
     * {name, percent} of a connected Bluetooth audio device, percent -1 when it doesn't report battery;
     * null when none is connected. A device with a battery level wins over one without.
     */
    static Object[] headphones(Context c) {
        if (c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null;
        Object[] found = null;
        try {
            BluetoothManager bm = c.getSystemService(BluetoothManager.class);
            BluetoothAdapter a = bm == null ? null : bm.getAdapter();
            if (a == null || !a.isEnabled()) return null;
            for (BluetoothDevice d : a.getBondedDevices()) {
                try {
                    BluetoothClass bc = d.getBluetoothClass();
                    if (bc == null || bc.getMajorDeviceClass() != BluetoothClass.Device.Major.AUDIO_VIDEO) continue;
                    // isConnected and getBatteryLevel are hidden but allowed for apps; level is -1 when unknown.
                    if (!(boolean) BluetoothDevice.class.getMethod("isConnected").invoke(d)) continue;
                    int level = (int) BluetoothDevice.class.getMethod("getBatteryLevel").invoke(d);
                    String name = d.getAlias();
                    if (name == null) name = d.getName();
                    if (name == null) name = "Headphones";
                    if (level >= 0) return new Object[]{name, level};
                    if (found == null) found = new Object[]{name, -1};
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return found;
    }
}
