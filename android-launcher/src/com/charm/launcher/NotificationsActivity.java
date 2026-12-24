package com.charm.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gemini Charm v7.0 Notifications — Material 3 Expressive:
 * Borderless tonal cards (#1E1F20 -> #282A2C when focused, zero sci-fi outlines), circular back
 * button, sentence-case header, right-edge sliding thumb, and M3 pastel primary action pills.
 */
public class NotificationsActivity extends Activity implements LockService.PressTarget {
    private static final String TAG = "CharmNotices";
    private static final String CLEAR_ALL = "";
    private static final int ICON_PX = 44;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Map<String, Object[]> appCache = new HashMap<>();
    private final List<Card> cards = new ArrayList<>();
    private final List<RowHolder> holders = new ArrayList<>();
    private ScrollView scroll;
    private LinearLayout list, emptyWrap;
    private TextView empty;
    private Bars.Arc scrollArc;
    private int focus = 0;
    private String openKey = null;
    private int action = 0;
    private boolean resumed = false, hadCards = false, leaving = false;
    private long resumedAtMs = 0L;
    private String lastListSig = null;
    private boolean fingerScrolled = false;
    private float downX, downY;

    private static final class Card {
        final MediaListener.Notice n;
        final String app;
        final Bitmap icon;
        Card(MediaListener.Notice n, String app, Bitmap icon) { this.n = n; this.app = app; this.icon = icon; }
    }

    private final class RowHolder {
        final String key;
        final boolean isClearAll;
        final LinearLayout root;
        final View focusRail;
        final ImageView icon;
        final TextView meta, title, body;
        final LinearLayout actionsRow;

        RowHolder(Card c) {
            key = c.n.key;
            isClearAll = false;
            root = new LinearLayout(NotificationsActivity.this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(Ui.sc(NotificationsActivity.this, 16), Ui.sc(NotificationsActivity.this, 16),
                    Ui.sc(NotificationsActivity.this, 20), Ui.sc(NotificationsActivity.this, 16));

            LinearLayout top = new LinearLayout(NotificationsActivity.this);
            top.setGravity(Gravity.CENTER_VERTICAL);

            // Icon-matched 44px vertical focus rail pill (exact symmetry with 44x44 app icon)
            focusRail = new View(NotificationsActivity.this);
            focusRail.setBackground(Ui.rounded(Ui.PRIMARY, Ui.sc(NotificationsActivity.this, 2f)));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Ui.sc(NotificationsActivity.this, 4), Ui.sc(NotificationsActivity.this, 44));
            rlp.rightMargin = Ui.sc(NotificationsActivity.this, 12);
            top.addView(focusRail, rlp);

            icon = new ImageView(NotificationsActivity.this);
            icon.setImageBitmap(c.icon);
            int iconSz = Ui.sc(NotificationsActivity.this, ICON_PX);
            top.addView(icon, new LinearLayout.LayoutParams(iconSz, iconSz));

            LinearLayout head = new LinearLayout(NotificationsActivity.this);
            head.setOrientation(LinearLayout.VERTICAL);
            head.setPadding(Ui.sc(NotificationsActivity.this, 14), 0, 0, 0);
            meta = line("", Ui.sc(NotificationsActivity.this, 17f), Ui.MEDIUM, Ui.GREY, 1);
            title = line("", Ui.sc(NotificationsActivity.this, 21f), Ui.MEDIUM, Ui.TEXT, 1);
            title.setPadding(0, Ui.sc(NotificationsActivity.this, 3), 0, 0);
            head.addView(meta);
            head.addView(title);
            top.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));

            root.addView(top);

            body = line("", Ui.sc(NotificationsActivity.this, 19f), Ui.REGULAR, Ui.TEXT_SUB, 2);
            body.setPadding(Ui.sc(NotificationsActivity.this, 16), Ui.sc(NotificationsActivity.this, 10), 0, 0);
            root.addView(body);

            actionsRow = new LinearLayout(NotificationsActivity.this);
            actionsRow.setPadding(Ui.sc(NotificationsActivity.this, 4), Ui.sc(NotificationsActivity.this, 14), 0, 0);
            actionsRow.setVisibility(View.GONE);
            root.addView(actionsRow);

            root.setOnClickListener(v -> tapRow(key));
            Ui.noFocus(root);
        }

        RowHolder() {
            key = CLEAR_ALL;
            isClearAll = true;
            icon = null;
            meta = null;
            body = null;
            focusRail = null;
            root = new LinearLayout(NotificationsActivity.this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(Ui.sc(NotificationsActivity.this, 20), Ui.sc(NotificationsActivity.this, 16),
                    Ui.sc(NotificationsActivity.this, 20), Ui.sc(NotificationsActivity.this, 16));
            title = Ui.text(NotificationsActivity.this, "Clear all", Ui.sc(NotificationsActivity.this, 20f), Ui.MEDIUM, Ui.TEXT);
            root.addView(title, new LinearLayout.LayoutParams(-1, -2));
            actionsRow = new LinearLayout(NotificationsActivity.this);
            actionsRow.setPadding(0, Ui.sc(NotificationsActivity.this, 14), 0, 0);
            actionsRow.setVisibility(View.GONE);
            root.addView(actionsRow);
            root.setOnClickListener(v -> tapRow(CLEAR_ALL));
            Ui.noFocus(root);
        }

        void bind(int index, boolean focused, boolean open) {
            root.setBackground(cardBackground(focused, open));
            if (focusRail != null) focusRail.setVisibility(focused ? View.VISIBLE : View.INVISIBLE);
            if (!isClearAll) {
                Card c = cards.get(index);
                meta.setText(c.app + " · " + age(c.n.when));
                title.setText(c.n.title.isEmpty() ? c.app : c.n.title);
                title.setMaxLines(open ? 3 : 1);
                if (c.n.text.isEmpty()) {
                    body.setVisibility(View.GONE);
                } else {
                    body.setVisibility(View.VISIBLE);
                    body.setText(c.n.text);
                    body.setTextColor(open ? Ui.TEXT : Ui.TEXT_SUB);
                    body.setMaxLines(open ? 9 : 2);
                }
            }
            if (open) {
                actionsRow.setVisibility(View.VISIBLE);
                populateButtons(actionsRow);
            } else {
                actionsRow.setVisibility(View.GONE);
            }
        }
    }

    private final Runnable load = () -> bg.execute(() -> {
        List<Card> next = new ArrayList<>();
        try {
            for (MediaListener.Notice n : MediaListener.notices()) {
                Object[] app = app(n.pkg);
                next.add(new Card(n, (String) app[0], (Bitmap) app[1]));
            }
        } catch (Exception e) {
            Log.w(TAG, "notifications not read", e);
            return;
        }
        handler.post(() -> { if (!isDestroyed()) show(next); });
    });
    private final Runnable changed = () -> {
        handler.removeCallbacks(load);
        handler.postDelayed(load, 200);
    };
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(build());
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(screenOff);
        handler.removeCallbacks(load);
        bg.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        resumedAtMs = SystemClock.uptimeMillis();
        leaving = false;
        LockService.pressTarget = this;
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        MediaListener.observer = changed;
        handler.post(load);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (LockService.pressTarget == this) LockService.pressTarget = null;
        if (MediaListener.observer == changed) MediaListener.observer = null;
        handler.removeCallbacks(load);
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (leaving) finish();
    }

    private Object[] app(String pkg) {
        Object[] known = appCache.get(pkg);
        if (known != null) return known;
        PackageManager pm = getPackageManager();
        String label = pkg;
        Bitmap icon;
        try { label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); } catch (Exception ignored) {}
        try {
            icon = HoneycombView.circleIcon(pm.getApplicationIcon(pkg), ICON_PX * 2);
        } catch (Exception | OutOfMemoryError | StackOverflowError e) {
            Log.w(TAG, "icon failed: " + pkg, e);
            icon = HoneycombView.circleIcon(pm.getDefaultActivityIcon(), ICON_PX * 2);
        }
        Object[] made = {label, icon};
        appCache.put(pkg, made);
        return made;
    }

    // ---- Views ------------------------------------------------------------------------------

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.sc(this, 18), Ui.sc(this, 18), Ui.sc(this, 24), 0);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.backCircle(this, v -> { Haptics.play(this, "tick"); finish(); }));

        TextView title = Ui.text(this, "Notifications", Ui.sc(this, 24f), Ui.MEDIUM, Ui.TEXT);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.sc(this, 12), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, Ui.sc(this, 52), 1f));

        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("H:mm");
        time.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sc(this, 19f));
        time.setTypeface(Ui.MEDIUM);
        time.setTextColor(Ui.TEXT_SUB);
        header.addView(time);
        col.addView(header, new LinearLayout.LayoutParams(-1, -2));

        emptyWrap = new LinearLayout(this);
        emptyWrap.setOrientation(LinearLayout.VERTICAL);
        emptyWrap.setGravity(Gravity.CENTER);
        emptyWrap.setVisibility(View.GONE);
        ImageView emptySpark = Ui.icon(this, R.drawable.ic_sparkle, Ui.withAlpha(Ui.PRIMARY, 0.55f), Ui.sc(this, 44));
        emptyWrap.addView(emptySpark, new LinearLayout.LayoutParams(Ui.sc(this, 44), Ui.sc(this, 44)));
        empty = Ui.text(this, "", Ui.sc(this, 21f), Ui.MEDIUM, Ui.TEXT_SUB);
        empty.setPadding(0, Ui.sc(this, 16), 0, 0);
        emptyWrap.addView(empty);
        col.addView(emptyWrap, new LinearLayout.LayoutParams(-1, 0, 1f));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        Ui.noFocus(scroll);
        scroll.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) fingerScrolled = true;
            return false;
        });
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.sc(this, 14), 0, Ui.sc(this, 44));
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        scrollArc = new Bars.Arc(this, true);
        scrollArc.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(Ui.sc(this, 16), Ui.sc(this, 200), Gravity.END | Gravity.CENTER_VERTICAL);
        slp.rightMargin = Ui.sc(this, 4);
        root.addView(scrollArc, slp);
        return root;
    }

    private void show(List<Card> next) {
        if (!resumed) return;
        if (next.isEmpty() && hadCards) { finish(); return; }
        String focused = keyAt(focus);
        List<String> before = actions();
        String chosen = action < before.size() ? before.get(action) : null;
        if (CLEAR_ALL.equals(openKey) && hasNews(next)) openKey = null;
        cards.clear();
        cards.addAll(next);
        hadCards |= !cards.isEmpty();
        int at = indexOf(focused);
        focus = Math.max(0, Math.min(at >= 0 ? at : focus, rows() - 1));
        if (openKey != null && !openKey.equals(keyAt(focus))) openKey = null;
        if (openKey != null && !CLEAR_ALL.equals(openKey)) {
            action = chosen == null ? 0 : actions().indexOf(chosen);
            if (action < 0) openKey = null;
        }
        if (openKey == null) action = 0;
        empty.setText(MediaListener.isConnected() ? "All caught up" : "Notification access is off");
        emptyWrap.setVisibility(cards.isEmpty() ? View.VISIBLE : View.GONE);
        scroll.setVisibility(cards.isEmpty() ? View.GONE : View.VISIBLE);
        rebuildRowsIfChanged();
        updateRowsInPlace(false);
    }

    private boolean hasNews(List<Card> next) {
        for (Card c : next) {
            if (!c.n.clearable) continue;
            boolean seen = false;
            for (Card old : cards) {
                if (old.n.key.equals(c.n.key)) seen = old.n.clearable && old.n.title.equals(c.n.title) && old.n.text.equals(c.n.text);
            }
            if (!seen) return true;
        }
        return false;
    }

    private int clearable() {
        int n = 0;
        for (Card c : cards) if (c.n.clearable) n++;
        return n;
    }

    private int rows() { return cards.size() + (clearable() > 1 ? 1 : 0); }

    private String keyAt(int i) {
        return i < 0 || i >= rows() ? null : i < cards.size() ? cards.get(i).n.key : CLEAR_ALL;
    }

    private int indexOf(String key) {
        if (key == null) return -1;
        for (int i = 0; i < rows(); i++) if (key.equals(keyAt(i))) return i;
        return -1;
    }

    private List<String> actions() {
        List<String> a = new ArrayList<>();
        if (openKey == null) return a;
        if (focus >= cards.size()) { a.add("Clear " + clearable()); return a; }
        MediaListener.Notice n = cards.get(focus).n;
        if (n.open != null) a.add("Open");
        a.add("Gemini");
        if (n.clearable) a.add("Dismiss");
        return a;
    }

    private void rebuildRowsIfChanged() {
        StringBuilder sig = new StringBuilder();
        for (int i = 0; i < rows(); i++) sig.append(keyAt(i)).append('\n');
        String nextSig = sig.toString();
        if (nextSig.equals(lastListSig)) return;
        lastListSig = nextSig;
        list.removeAllViews();
        holders.clear();
        for (int i = 0; i < rows(); i++) {
            RowHolder h = i < cards.size() ? new RowHolder(cards.get(i)) : new RowHolder();
            holders.add(h);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.sc(this, 12);
            list.addView(h.root, lp);
        }
    }

    private void updateRowsInPlace(boolean animate) {
        View target = null;
        for (int i = 0; i < holders.size(); i++) {
            RowHolder h = holders.get(i);
            boolean focused = i == focus;
            boolean open = focused && h.key.equals(openKey);
            h.bind(i, focused, open);
            if (focused) target = h.root;
        }
        int total = rows();
        if (total > 1) {
            scrollArc.setVisibility(View.VISIBLE);
            scrollArc.set(focus / (float) (total - 1));
        } else {
            scrollArc.setVisibility(View.GONE);
        }
        final View scrollTarget = target;
        if (scrollTarget != null && !fingerScrolled) scroll.post(() -> {
            int y = scrollTarget.getTop() - Math.max(0, (scroll.getHeight() - scrollTarget.getHeight()) / 2);
            if (animate) scroll.smoothScrollTo(0, y); else scroll.scrollTo(0, y);
        });
    }

    /** Borderless Material 3 tonal surface lift (zero outlines). */
    private GradientDrawable cardBackground(boolean focused, boolean open) {
        int color = open ? Ui.TILE_HIGH : focused ? Ui.TILE_HIGH : Ui.TILE;
        return Ui.rounded(color, Ui.sc(this, open ? 30f : 26f));
    }

    private void populateButtons(LinearLayout row) {
        row.removeAllViews();
        List<String> names = actions();
        for (int i = 0; i < names.size(); i++) {
            final int which = i;
            String name = names.get(i);
            boolean on = i == action;
            int ink = on ? Ui.ON_PRIMARY : Ui.TEXT;
            LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(Ui.rounded(on ? Ui.PRIMARY : Ui.TILE_HIGHEST, Ui.sc(this, 27f)));
            if ("Gemini".equals(name)) {
                ImageView sp = Ui.icon(this, R.drawable.ic_sparkle, on ? Ui.ON_PRIMARY : Ui.PRIMARY, Ui.sc(this, 18));
                LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(Ui.sc(this, 18), Ui.sc(this, 18));
                spLp.rightMargin = Ui.sc(this, 6);
                pill.addView(sp, spLp);
            }
            TextView b = Ui.text(this, name, Ui.sc(this, 18f), on ? Ui.BOLD : Ui.MEDIUM, ink);
            pill.addView(b);
            pill.setOnClickListener(v -> { Haptics.play(this, "tick"); action = which; act(); });
            Ui.noFocus(pill);
            Ui.springTouch(pill);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.sc(this, 54), 1f);
            if (i > 0) lp.leftMargin = Ui.sc(this, 10);
            row.addView(pill, lp);
        }
    }

    private TextView line(String s, float px, android.graphics.Typeface tf, int color, int maxLines) {
        TextView t = Ui.text(this, s, px, tf, color);
        t.setGravity(Gravity.START);
        t.setMaxLines(maxLines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (maxLines > 1) t.setLineSpacing(4f, 1f);
        return t;
    }

    private static String age(long when) {
        long diff = Math.max(0, System.currentTimeMillis() - when);
        if (diff < DateUtils.MINUTE_IN_MILLIS) return "now";
        if (diff < DateUtils.HOUR_IN_MILLIS) return (diff / DateUtils.MINUTE_IN_MILLIS) + "m";
        if (diff < DateUtils.DAY_IN_MILLIS) return (diff / DateUtils.HOUR_IN_MILLIS) + "h";
        return (diff / DateUtils.DAY_IN_MILLIS) + "d";
    }

    // ---- Controls ---------------------------------------------------------------------------

    private void openRow() {
        openKey = keyAt(focus);
        action = 0;
        fingerScrolled = false;
        updateRowsInPlace(true);
    }

    private void closeRow() {
        openKey = null;
        action = 0;
        fingerScrolled = false;
        updateRowsInPlace(true);
    }

    private void tapRow(String key) {
        int i = indexOf(key);
        if (i < 0) return;
        Haptics.play(this, "tick");
        if (key.equals(openKey)) { closeRow(); return; }
        focus = i;
        openRow();
    }

    private void act() {
        List<String> names = actions();
        if (action < 0 || action >= names.size()) { closeRow(); return; }
        if (focus >= cards.size()) {
            List<MediaListener.Notice> all = new ArrayList<>();
            for (Card c : cards) if (c.n.clearable) all.add(c.n);
            MediaListener.dismiss(all);
            removeCards(all);
            return;
        }
        Card card = cards.get(focus);
        MediaListener.Notice n = card.n;
        String chosen = names.get(action);
        if ("Open".equals(chosen)) {
            leaving = MediaListener.open(this, n);
            if (!leaving) closeRow();
        } else if ("Gemini".equals(chosen)) {
            askGeminiAbout(card);
        } else {
            List<MediaListener.Notice> one = java.util.Collections.singletonList(n);
            MediaListener.dismiss(one);
            removeCards(one);
        }
    }

    private void askGeminiAbout(Card card) {
        StringBuilder prompt = new StringBuilder("Notification from ").append(card.app);
        if (!card.n.title.isEmpty()) prompt.append(" (").append(card.n.title).append(")");
        if (!card.n.text.isEmpty()) prompt.append(": ").append(card.n.text);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.setPackage(MainActivity.GEMINI);
        share.putExtra(Intent.EXTRA_TEXT, prompt.toString());
        share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (share.resolveActivity(getPackageManager()) != null) {
                leaving = true;
                startActivity(share);
                return;
            }
        } catch (Exception ignored) {}
        leaving = LockService.openGeminiLive();
        if (!leaving) closeRow();
    }

    private void removeCards(List<MediaListener.Notice> gone) {
        openKey = null;
        action = 0;
        List<Card> left = new ArrayList<>();
        for (Card c : cards) if (!gone.contains(c.n)) left.add(c);
        show(left);
    }

    @Override
    public boolean onPress() {
        if (cards.isEmpty()) return false;
        if (openKey == null) openRow(); else act();
        return true;
    }

    @Override
    public void onBackPressed() {
        if (openKey != null) closeRow(); else super.onBackPressed();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.m3_hold, R.anim.m3_down_out);
    }

    private void step(int dir) {
        if (cards.isEmpty()) {
            if (dir < 0 && SystemClock.uptimeMillis() - resumedAtMs >= 350L) {
                Haptics.play(this, "tick");
                finish();
            }
            return;
        }
        if (openKey != null) {
            int next = action + dir;
            if (next >= 0 && next < actions().size()) {
                action = next;
                updateRowsInPlace(true);
                Haptics.play(this, "detent");
                return;
            }
        }
        if (dir < 0 && focus == 0 && openKey == null) {
            if (SystemClock.uptimeMillis() - resumedAtMs >= 350L) {
                Haptics.play(this, "tick");
                finish();
            }
            return;
        }
        int to = Math.max(0, Math.min(focus + dir, rows() - 1));
        if (to == focus && openKey == null) return;
        focus = to;
        closeRow();
        Haptics.play(this, "detent");
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); }
        if (a == MotionEvent.ACTION_UP) {
            float dx = e.getX() - downX, dy = Math.abs(e.getY() - downY);
            if (downX < Ui.sc(this, 80f) && dx > Ui.sc(this, 100f) && dx > 1.8f * dy) {
                Haptics.play(this, "tick");
                finish();
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int dir = Wheel.direction(e);
        if (dir == 0) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) step(dir);
        return true;
    }
}
