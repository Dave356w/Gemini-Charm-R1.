package com.charm.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.*;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Compact entry points. Android Clock owns scheduled alarms/timers, including after reboot. */
public final class PocketActivity extends Activity implements LockService.PressTarget {
    private String source;
    private boolean agenda;
    private ScrollView scroll;
    private LinearLayout list;
    private final ArrayList<TextView> rows = new ArrayList<>();
    private int focus, generation, minutes = 5, hour = 7, minute;
    private long started, elapsed;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        source = getIntent().getStringExtra("source");
        agenda = MainActivity.ETAR.equals(source) || MainActivity.G_CALENDAR.equals(source);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int p = Ui.sc(this, 20);
        root.setPadding(p, p, p, p);
        TextView title = Ui.text(this, agenda ? "‹  Agenda" : "‹  Clock", Ui.sc(this, 32), Ui.MEDIUM, Ui.TEXT);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setOnClickListener(v -> finish());
        root.addView(title, -1, Ui.sc(this, 62));
        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, -1, -1);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
        LockService.pressTarget = this;
        if (agenda) agenda(); else clock();
    }

    @Override protected void onPause() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        super.onPause();
    }

    private void clear() {
        handler.removeCallbacksAndMessages(null);
        list.removeAllViews();
        rows.clear();
        scroll.scrollTo(0, 0);
        focus = 0;
    }

    private TextView row(String label, Runnable action) {
        TextView v = Ui.text(this, label, Ui.sc(this, 25), Ui.MEDIUM, Ui.TEXT);
        v.setSingleLine(false);
        v.setMaxLines(4);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int p = Ui.sc(this, 19);
        v.setPadding(p, p, p, p);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setMinHeight(Ui.sc(this, 78));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.sc(this, 10);
        list.addView(v, lp);
        if (action != null) {
            rows.add(v);
            v.setOnClickListener(x -> { Haptics.play(this, "tick"); action.run(); });
            v.setBackground(Ui.rounded(rows.size() == 1 ? Ui.PRIMARY_CONTAINER : Ui.TILE, p));
        } else v.setTextColor(Ui.TEXT_SUB);
        return v;
    }

    private void focus(int i) {
        if (rows.isEmpty()) return;
        focus = Math.floorMod(i, rows.size());
        for (int k = 0; k < rows.size(); k++)
            rows.get(k).setBackground(Ui.rounded(k == focus ? Ui.PRIMARY_CONTAINER : Ui.TILE, Ui.sc(this, 19)));
        TextView v = rows.get(focus);
        v.post(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Haptics.play(this, "detent");
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int d = Wheel.direction(e);
        if (d == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (edit != 0) adjust(d);
            else focus(focus + d);
        }
        return true;
    }
    @Override public boolean onPress() {
        if (!rows.isEmpty()) rows.get(focus).performClick();
        return true;
    }

    private void open(Intent i) {
        try {
            if (i == null) throw new ActivityNotFoundException();
            startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "Unavailable · open the full app", Toast.LENGTH_SHORT).show();
        }
    }
    private void original() { open(getPackageManager().getLaunchIntentForPackage(source)); }

    @Override public void onBackPressed() {
        if (!agenda && subpage) clock();
        else super.onBackPressed();
    }

    private boolean subpage;
    private int edit; // 1 hour, 2 minute, 3 duration
    private TextView value;
    private void clock() {
        subpage = false;
        clear();
        edit = 0;
        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm a");
        time.setFormat24Hour("HH:mm");
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 62));
        time.setTextColor(Ui.TEXT);
        time.setTypeface(Ui.REGULAR);
        time.setGravity(Gravity.CENTER);
        list.addView(time, -1, Ui.sc(this, 96));
        String next = Glance.nextAlarm(this);
        row(next == null ? "Set alarm" : "Set alarm   ·   " + next, () -> editor(1));
        row("Timer", () -> editor(3));
        row("Stopwatch", this::stopwatch);
        row("All alarms & clocks  ›", this::original);
        row("Done", this::finish);
    }

    private void editor(int field) {
        subpage = true;
        clear();
        edit = field;
        row(field == 3 ? "Timer  ·  minutes" : field == 1 ? "Alarm  ·  hour (24h)" : "Alarm  ·  minute", null);
        value = row("", this::advance);
        value.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 48));
        value.setGravity(Gravity.CENTER);
        adjust(0);
        LinearLayout buttons = new LinearLayout(this);
        for (int d : new int[]{-1, 1}) {
            Button b = new Button(this);
            b.setText(d < 0 ? "−" : "+");
            b.setOnClickListener(v -> adjust(d));
            buttons.addView(b, new LinearLayout.LayoutParams(0, Ui.sc(this, 78), 1));
        }
        list.addView(buttons, -1, -2);
        row("Turn to adjust  ·  press to continue", null);
        row("Cancel", this::clock);
    }
    private void adjust(int d) {
        if (edit == 1) hour = WheelPolicy.index(hour, d, 24);
        if (edit == 2) minute = WheelPolicy.index(minute, d, 60);
        if (edit == 3) minutes = WheelPolicy.timerMinutes(minutes, d);
        value.setText(edit == 3 ? minutes + " min" : String.format(Locale.US, "%02d:%02d", hour, minute));
        if (d != 0) Haptics.play(this, "detent");
    }
    private void advance() {
        if (edit == 1) { editor(2); return; }
        boolean timer = edit == 3;
        String label = value.getText().toString();
        edit = 0;
        clear();
        row("Cancel", this::clock);
        row((timer ? "Start timer  ·  " : "Set alarm  ·  ") + label, () -> {
            Intent i = timer ? new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
                    : new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour)
                            .putExtra(AlarmClock.EXTRA_MINUTES, minute);
            open(i.setPackage(source).putExtra(AlarmClock.EXTRA_SKIP_UI, false));
        });
    }

    private void stopwatch() {
        subpage = true;
        clear();
        TextView reading = row("", null);
        reading.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 48));
        reading.setGravity(Gravity.CENTER);
        row(started == 0 ? "Start" : "Pause", () -> {
            if (started == 0) started = SystemClock.elapsedRealtime();
            else { elapsed += SystemClock.elapsedRealtime() - started; started = 0; }
            stopwatch();
        });
        row("Reset", () -> { started = elapsed = 0; stopwatch(); });
        row("Clock", this::clock);
        handler.post(new Runnable() {
            public void run() {
                long t = (elapsed + (started == 0 ? 0 : SystemClock.elapsedRealtime() - started)) / 100;
                reading.setText(String.format(Locale.US, "%02d:%02d.%d", t / 600, t / 10 % 60, t % 10));
                if (started != 0) handler.postDelayed(this, 100);
            }
        });
    }

    private void agenda() {
        clear();
        if (checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            row("Allow calendar access", () -> requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, 1));
            agendaFooter();
            return;
        }
        row("Loading agenda…", null);
        int token = ++generation;
        new Thread(() -> {
            ArrayList<Runnable> cards = new ArrayList<>();
            long now = System.currentTimeMillis(), day = 86400000L;
            String[] fields = {Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY};
            SimpleDateFormat date = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());
            SimpleDateFormat utc = (SimpleDateFormat) date.clone();
            utc.setTimeZone(TimeZone.getTimeZone("UTC"));
            java.text.DateFormat time = android.text.format.DateFormat.getTimeFormat(this);
            try (Cursor c = Instances.query(getContentResolver(), fields, now - day, now + 30 * day)) {
                if (c == null) throw new IllegalStateException();
                while (cards.size() < 80 && c.moveToNext()) {
                    long id = c.getLong(0), from = c.getLong(2), to = c.getLong(3);
                    boolean all = c.getInt(4) != 0;
                    if (to <= now + (all ? TimeZone.getDefault().getOffset(now) : 0)) continue;
                    String when = all ? utc.format(new Date(from)) + "  ·  All day"
                            : date.format(new Date(from)) + "  ·  " + time.format(new Date(from));
                    String label = when + "\n" + (c.isNull(1) ? "Untitled event" : c.getString(1));
                    cards.add(() -> row(label, () -> open(new Intent(Intent.ACTION_VIEW,
                            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
                            .setPackage(source).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from)
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, to))));
                }
            } catch (RuntimeException error) {
                cards.clear();
                cards.add(() -> row("Calendar unavailable", null));
            }
            runOnUiThread(() -> {
                if (token != generation || isFinishing()) return;
                clear();
                if (cards.isEmpty()) row("No upcoming events in 30 days", null);
                for (Runnable card : cards) card.run();
                agendaFooter();
            });
        }, "CharmAgenda").start();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
        super.onRequestPermissionsResult(code, names, grants);
        if (code == 1 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED && hasWindowFocus()) agenda();
    }

    private void agendaFooter() {
        row("Full calendar  ›", this::original);
        row("Done", this::finish);
    }
}
