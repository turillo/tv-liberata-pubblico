package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 1.1.7, the Advent calendar full screen: a night sky with light snow, "Calendario dell'Avvento", the countdown and
 * the gifts opened, and 24 boxes in 4 rows of 6. Opened boxes show their gift's icon and a tick (OK shows the card
 * again); today's glows ("OGGI · premi OK"); the ones not opened from the days before wait in the same warm colour;
 * future ones are wrapped, with a lock ("Si apre tra N giorni"). Opening plays a short lid-and-sparkles animation,
 * then the gift's card: its icon, "GIORNO N · IL TUO REGALO", its name and what it does, the day's Italian
 * tradition, "Usalo ora" (focused) and "Più tardi". Light on a Fire TV: plain views, one small animation at a time.
 */
public final class AdventActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Box[] boxes = new Box[24];
    private TextView sub, hint;
    private FrameLayout root, cardLayer;
    private Advent advent;
    private LocalDate today;
    private int cardDay = -1;
    private boolean cardFresh;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        advent = AdventPrefs.get(this);
        today = SyntaxPrefs.get(this).xmasToday();
        root = new FrameLayout(this);
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF0B1630, 0xFF132448, 0xFF0A1226});
        root.setBackground(sky);
        root.addView(new SnowView(this, 40, 0.9f), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        int side = SyntaxUi.dp(this, 64);
        column.setPadding(side, SyntaxUi.dp(this, 34), side, SyntaxUi.dp(this, 18));
        ScreenMargin.pad(column, ScreenMargin.percent(this));
        root.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = SyntaxUi.text(this, 32, R.string.font_medium, 0xFFFFFFFF);
        title.setText(R.string.advent_calendar);
        titles.addView(title);
        sub = SyntaxUi.text(this, 16, R.string.font_light, 0xD9FFFFFF);
        sub.setPadding(0, SyntaxUi.dp(this, 4), 0, 0);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView after = SyntaxUi.text(this, 13, R.string.font_light, 0x99FFFFFF);
        after.setText(R.string.advent_after);
        head.addView(after);
        column.addView(head);

        // The grid: six boxes a row, as wide as the room allows and short enough for four rows.
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int margin = ScreenMargin.x(this, ScreenMargin.percent(this)), marginY = ScreenMargin.y(this, ScreenMargin.percent(this));
        int room = m.widthPixels - 2 * (side + margin);
        int gap = SyntaxUi.dp(this, 14);
        int w = (room - 5 * gap) / 6;
        int roomH = m.heightPixels - 2 * marginY - SyntaxUi.dp(this, 34 + 18 + 96 + 40);
        int h = Math.min(Math.round(w * 0.62f), (roomH - 3 * gap) / 4);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        grid.setPadding(0, SyntaxUi.dp(this, 20), 0, 0);
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            for (int k = 0; k < 6; k++) {
                int day = r * 6 + k + 1;
                Box b = new Box(this, day);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
                if (k > 0) lp.setMarginStart(gap);
                row.addView(b, lp);
                b.setOnClickListener(v -> press(day));
                boxes[day - 1] = b;
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r > 0) rl.topMargin = gap;
            grid.addView(row, rl);
        }
        column.addView(grid);
        hint = SyntaxUi.text(this, 13, R.string.font_light, 0xB3FFFFFF);
        hint.setPadding(0, SyntaxUi.dp(this, 18), 0, 0);
        hint.setText(R.string.advent_legend);
        column.addView(hint);

        cardLayer = new FrameLayout(this);
        cardLayer.setBackgroundColor(0xD9050302);
        cardLayer.setVisibility(View.GONE);
        cardLayer.setClickable(true);
        root.addView(cardLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        refresh();
        // The focus: the oldest box waiting to be opened, else today's, else the first.
        List<Integer> waiting = advent.waiting(today);
        int focus = !waiting.isEmpty() ? waiting.get(0) : Math.max(1, Math.min(24, Advent.unlocked(today)));
        boxes[focus - 1].requestFocus();
        // Opened from Home's band ("Hai N regali da aprire") or a day given: that box at once.
        int open = getIntent().getIntExtra("day", -1);
        if (open >= 1 && open <= 24) handler.post(() -> press(open));
    }

    private void refresh() {
        Set<Integer> opened = advent.opened(today);
        String line = ChristmasHome.lineFor(this, today);
        String count = getResources().getQuantityString(R.plurals.advent_opened, opened.size(), opened.size());
        sub.setText(getString(R.string.advent_sub, line, count));
        int unlocked = Advent.unlocked(today);
        int dayNow = today.getMonthValue() == 12 ? today.getDayOfMonth() : 0;
        for (Box b : boxes) b.set(opened.contains(b.day), b.day <= unlocked, b.day == dayNow);
    }

    private void press(int day) {
        Box b = boxes[day - 1];
        if (b.open) {
            showCard(day, false);
        } else if (b.ready) {
            b.unwrap(() -> {
                advent.open(day, today);
                refresh();
                showCard(day, true);
            });
        } else {
            int n = Advent.daysToOpen(day, today);
            hint.setText(getResources().getQuantityString(R.plurals.advent_opens_in, n, n));
            handler.removeCallbacksAndMessages("hint");
            handler.postAtTime(() -> hint.setText(R.string.advent_legend), "hint", SystemClock.uptimeMillis() + 2500);
        }
    }

    // ---- the gift's card ------------------------------------------------------------------------------------

    private void showCard(int day, boolean fresh) {
        cardDay = day;
        cardFresh = fresh;
        Advent.Gift g = Advent.gift(day);
        cardLayer.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1E1709, 0xFF0F0C07});
        bg.setCornerRadius(SyntaxUi.dp(this, 28));
        bg.setStroke(SyntaxUi.dp(this, 2), 0xFFD4A62A);
        card.setBackground(bg);
        int pad = SyntaxUi.dp(this, 30);
        card.setPadding(pad, SyntaxUi.dp(this, 26), pad, SyntaxUi.dp(this, 26));

        View icon = new GiftIcon(this, g.kind);
        int is = SyntaxUi.dp(this, 92);
        card.addView(icon, new LinearLayout.LayoutParams(is, is));
        TextView kicker = SyntaxUi.text(this, 13, R.string.font_medium, 0xFFE8B84A);
        kicker.setText(getString(R.string.advent_kicker, day));
        kicker.setLetterSpacing(0.16f);
        kicker.setGravity(Gravity.CENTER);
        kicker.setPadding(0, SyntaxUi.dp(this, 14), 0, 0);
        card.addView(kicker);
        TextView name = SyntaxUi.text(this, 28, R.string.font_medium, 0xFFFFFFFF);
        name.setText(getResources().getStringArray(R.array.advent_gift_names)[day - 1]);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, SyntaxUi.dp(this, 4), 0, 0);
        card.addView(name);
        TextView what = SyntaxUi.text(this, 16, R.string.font_light, 0xD9FFFFFF);
        what.setText(getResources().getStringArray(R.array.advent_gift_text)[day - 1]);
        what.setGravity(Gravity.CENTER);
        what.setPadding(0, SyntaxUi.dp(this, 6), 0, 0);
        what.setMaxWidth(SyntaxUi.dp(this, 520));
        card.addView(what);
        if (g.kind == Advent.GREETING) {
            TextView wishes = SyntaxUi.text(this, 20, R.string.font_medium, 0xFFFFE3A0);
            wishes.setText(AdventGreetings.text(this));
            wishes.setGravity(Gravity.CENTER);
            wishes.setPadding(0, SyntaxUi.dp(this, 12), 0, 0);
            wishes.setMaxWidth(SyntaxUi.dp(this, 560));
            card.addView(wishes);
        }
        View rule = new View(this);
        rule.setBackgroundColor(0x40D4A62A);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(SyntaxUi.dp(this, 460), Math.max(1, SyntaxUi.dp(this, 1)));
        rl.topMargin = SyntaxUi.dp(this, 16);
        card.addView(rule, rl);
        TextView tradLabel = SyntaxUi.text(this, 13, R.string.font_medium, 0xFFE8B84A);
        tradLabel.setText(R.string.advent_tradition);
        tradLabel.setLetterSpacing(0.16f);
        tradLabel.setGravity(Gravity.CENTER);
        tradLabel.setPadding(0, SyntaxUi.dp(this, 14), 0, 0);
        card.addView(tradLabel);
        TextView trad = SyntaxUi.text(this, 15, R.string.font_light, 0xE6FFFFFF);
        trad.setText(getResources().getStringArray(R.array.xmas_advent_facts)[day - 1]);
        trad.setGravity(Gravity.CENTER);
        trad.setMaxWidth(SyntaxUi.dp(this, 520));
        trad.setPadding(0, SyntaxUi.dp(this, 6), 0, 0);
        card.addView(trad);

        TextView note = SyntaxUi.text(this, 13, R.string.font_light, 0xFFE8B84A);
        note.setGravity(Gravity.CENTER);
        note.setVisibility(View.GONE);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_HORIZONTAL);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        buttons.setPadding(0, SyntaxUi.dp(this, 22), 0, 0);
        boolean using = !fresh && AdventGifts.inUse(this, g);
        TextView use = button(getString(using ? R.string.advent_in_use : R.string.advent_use), true);
        TextView later = button(getString(fresh ? R.string.advent_later : R.string.advent_close), false);
        use.setOnClickListener(v -> {
            boolean home = AdventGifts.use(this, g);
            boolean xmasOff = AdventGifts.needsChristmas(g) && !SyntaxPrefs.get(this).christmas();
            if (xmasOff) {
                note.setText(R.string.advent_needs_xmas);
                note.setVisibility(View.VISIBLE);
                return;
            }
            if (g.kind == Advent.WALLPAPER) {
                note.setText(R.string.advent_downloading);
                note.setVisibility(View.VISIBLE);
                handler.postDelayed(() -> AdventGifts.goHome(this), 1800);
                return;
            }
            if (home) {
                AdventGifts.goHome(this);
                return;
            }
            // Temi's gifts: shown on the spot, the page drawn again in the new colour, style or background.
            closeCard(false);
            recreate();
        });
        later.setOnClickListener(v -> closeCard(true));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(SyntaxUi.dp(this, 200), SyntaxUi.dp(this, 52));
        buttons.addView(use, bl);
        LinearLayout.LayoutParams bl2 = new LinearLayout.LayoutParams(SyntaxUi.dp(this, 200), SyntaxUi.dp(this, 52));
        bl2.setMarginStart(SyntaxUi.dp(this, 18));
        buttons.addView(later, bl2);
        card.addView(buttons);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = SyntaxUi.dp(this, 12);
        card.addView(note, nl);

        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(SyntaxUi.dp(this, 640),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cardLayer.addView(card, cl);
        cardLayer.setAlpha(0f);
        cardLayer.setVisibility(View.VISIBLE);
        cardLayer.animate().alpha(1f).setDuration(220).start();
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate().scaleX(1f).scaleY(1f).setDuration(260).start();
        use.requestFocus();
    }

    private TextView button(String label, boolean gold) {
        TextView t = SyntaxUi.text(this, 18, R.string.font_medium, gold ? 0xFF2A1C05 : 0xFFFFFFFF);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = gold ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFD978, 0xFFD9A33A}) : new GradientDrawable();
        if (!gold) on.setColor(0xFF3A342A);
        on.setCornerRadius(SyntaxUi.dp(this, 16));
        on.setStroke(SyntaxUi.dp(this, 3), 0xFFFFFFFF);
        GradientDrawable off = gold ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFEBC562, 0xFFC08A2A}) : new GradientDrawable();
        if (!gold) off.setColor(0xFF26221C);
        off.setCornerRadius(SyntaxUi.dp(this, 16));
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[0], off);
        t.setBackground(s);
        t.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f)
                .setDuration(120).start());
        return t;
    }

    private void closeCard(boolean later) {
        if (cardDay < 0) return;
        if (later && cardFresh) AdventGifts.later(this, Advent.gift(cardDay));
        int day = cardDay;
        cardDay = -1;
        cardLayer.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            cardLayer.setVisibility(View.GONE);
            cardLayer.removeAllViews();
        }).start();
        boxes[day - 1].requestFocus();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && cardDay >= 0) {
            closeCard(true);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---- a box ----------------------------------------------------------------------------------------------

    private static final class Box extends View {
        final int day;
        boolean open, ready, today;
        private final float dp;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float unwrap = -1f;
        private static android.graphics.Bitmap sleighIcon;

        Box(Context c, int day) {
            super(c);
            this.day = day;
            dp = c.getResources().getDisplayMetrics().density;
            setFocusable(true);
            setClickable(true);
            num.setColor(0xFFFFFFFF);
            num.setTextSize(17 * dp);
            small.setColor(0xFFFFFFFF);
            small.setTextSize(11.5f * dp);
            small.setTextAlign(Paint.Align.CENTER);
            try {
                num.setTypeface(UiFont.get(c, R.string.font_medium));
                small.setTypeface(UiFont.get(c, R.string.font_medium));
            } catch (RuntimeException ignored) {
                // the system font
            }
            line.setStyle(Paint.Style.STROKE);
            setOnFocusChangeListener((v, has) -> {
                v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start();
                v.setZ(has ? 8 * dp : 0);
                invalidate();
            });
        }

        void set(boolean open, boolean ready, boolean today) {
            this.open = open;
            this.ready = ready;
            this.today = today;
            invalidate();
        }

        /** The lid lifts and sparkles fly out (about half a second), then {@code done}. */
        void unwrap(Runnable done) {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(560);
            a.addUpdateListener(x -> {
                unwrap = (float) x.getAnimatedValue();
                invalidate();
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    unwrap = -1f;
                    done.run();
                }
            });
            a.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = 12 * dp;
            r.set(0, 0, w, h);
            boolean focused = isFocused();
            if (open) {
                fill.setShader(null);
                fill.setColor(0xFF1C2638);
                c.drawRoundRect(r, rad, rad, fill);
                line.setStrokeWidth(dp);
                line.setColor(0x40FFFFFF);
                c.drawRoundRect(r, rad, rad, line);
                float s = Math.min(w, h) * 0.42f;
                c.save();
                c.translate((w - s) / 2, (h - s) / 2 + 4 * dp);
                Advent.Gift g = Advent.gift(day);
                if (Advent.SLEIGH.equals(g.key)) {
                    if (sleighIcon == null) sleighIcon = AdventArt.sleighBitmap(Math.round(s * 1.5f));
                    c.drawBitmap(sleighIcon, (s - sleighIcon.getWidth()) / 2f, (s - sleighIcon.getHeight()) / 2f, null);
                } else if (g.kind == Advent.COLOR) {
                    int idx = 0;
                    for (int i = 0; i < Advent.COLOR_KEYS.length; i++) if (Advent.COLOR_KEYS[i].equals(g.key)) idx = i;
                    fill.setColor(Advent.COLORS[idx]);
                    c.drawCircle(s / 2, s / 2, s * 0.42f, fill);
                } else {
                    AdventArt.kind(c, s, g.kind, 0xFFF2C14E);
                }
                c.restore();
                float t = 12 * dp;
                c.save();
                c.translate(w - t - 8 * dp, 8 * dp);
                AdventArt.tick(c, t, 0xFF4CD787);
                c.restore();
            } else if (ready) {
                long now = SystemClock.uptimeMillis();
                float pulse = today ? 0.5f + 0.5f * (float) Math.sin(now / 420.0) : 0f;
                fill.setShader(new LinearGradient(0, 0, w, h, 0xFFFF6A3D, 0xFFC8102E, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, rad, rad, fill);
                if (today) {
                    line.setStrokeWidth(3 * dp);
                    line.setColor(0xFFFFD27A);
                    line.setAlpha(Math.round(120 + 135 * pulse));
                    c.drawRoundRect(r, rad, rad, line);
                }
                float s = Math.min(w, h) * 0.4f;
                float lift = unwrap > 0 ? unwrap : 0f;
                c.save();
                c.translate((w - s) / 2, (h - s) / 2 - 2 * dp - lift * 10 * dp);
                AdventArt.gift(c, s, 0xFFFFD27A, 0xFFC8102E);
                c.restore();
                if (unwrap > 0) sparkles(c, w / 2, h / 2, unwrap);
                c.drawText(getContext().getString(today ? R.string.advent_today : R.string.advent_press_ok),
                        w / 2, h - 9 * dp, small);
                // A gold dot: a gift is waiting here.
                fill.setShader(null);
                fill.setColor(0xFFFFD27A);
                c.drawCircle(w - 12 * dp, 12 * dp, 4.5f * dp, fill);
                if (today && unwrap < 0) postInvalidateDelayed(60);
            } else {
                fill.setShader(null);
                fill.setColor(0xFF4A1020);
                c.drawRoundRect(r, rad, rad, fill);
                // The ribbon across: the box is wrapped.
                fill.setColor(0x80D4A62A);
                c.drawRect(w * 0.47f, 0, w * 0.53f, h, fill);
                c.drawRect(0, h * 0.46f, w, h * 0.54f, fill);
                float s = 13 * dp;
                c.save();
                c.translate(w - s - 8 * dp, h - s - 7 * dp);
                AdventArt.lock(c, s, 0xCCF2C14E);
                c.restore();
            }
            num.setAlpha(open ? 230 : 255);
            c.drawText(String.valueOf(day), 10 * dp, 22 * dp, num);
            if (focused) {
                line.setStrokeWidth(3 * dp);
                line.setColor(0xFFFFFFFF);
                c.drawRoundRect(r, rad, rad, line);
            }
        }

        private void sparkles(Canvas c, float cx, float cy, float t) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int i = 0; i < 10; i++) {
                double a = Math.PI * 2 * i / 10 + 0.3;
                float d = t * Math.min(getWidth(), getHeight()) * 0.6f;
                p.setColor(i % 2 == 0 ? 0xFFFFE6A8 : 0xFFFFFFFF);
                p.setAlpha(Math.round(255 * (1 - t)));
                c.drawCircle(cx + (float) Math.cos(a) * d, cy + (float) Math.sin(a) * d, (2.5f - t) * dp, p);
            }
        }
    }

    /** The card's big icon: a glowing gold disc with the gift's kind on it. */
    private static final class GiftIcon extends View {
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GiftIcon(Context c, int kind) {
            super(c);
            this.kind = kind;
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            paint.setShader(new RadialGradient(s / 2, s / 2, s / 2, new int[]{0xFFFFE08A, 0xFFE2A93B, 0x00E2A93B},
                    new float[]{0f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(s / 2, s / 2, s / 2, paint);
            float i = s * 0.5f;
            c.save();
            c.translate((s - i) / 2, (s - i) / 2);
            AdventArt.kind(c, i, kind, 0xFF5A3A08);
            c.restore();
        }
    }
}
