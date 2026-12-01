package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Random;

/**
 * 1.1.7, the Advent calendar on Home: the "Avvento · N" tile in the apps row (AppAdapter), the small band under the
 * countdown ("Oggi c'è un regalo per te", "Hai N regali da aprire") while gifts wait, the saying of the day, Syntax's
 * greetings on 24 and 25 December, and the passages in the sky (the comet, the sleigh) behind the clock and the row.
 * No popup ever opens by itself.
 */
final class AdventHome {

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private LinearLayout box;
    private TextView band, phrase, greeting;
    private Passages sky;
    private boolean resumed;
    private long lastKey = SystemClock.uptimeMillis();
    private long nextPassage;

    AdventHome(Activity activity) {
        this.activity = activity;
    }

    /** What the tile shows: rebuilt when it changes (visible, day, gifts waiting). */
    static String tileKey(Context c) {
        LocalDate d = SyntaxPrefs.get(c).xmasToday();
        if (!Advent.tileVisible(d)) return "";
        return d.getDayOfMonth() + "/" + d.getMonthValue() + (AdventPrefs.get(c).waiting(d).isEmpty() ? "" : "*");
    }

    void resume() {
        resumed = true;
        SyntaxSettings s = SyntaxPrefs.get(activity);
        LocalDateTime now = s.xmasNow();
        LocalDate today = now.toLocalDate();
        Advent advent = AdventPrefs.get(activity);
        ensureViews();
        if (box == null) return;
        // The band: only while gifts wait, and only in the Advent days.
        List<Integer> waiting = Advent.tileVisible(today) ? advent.waiting(today) : java.util.Collections.emptyList();
        int dayNow = today.getMonthValue() == 12 ? today.getDayOfMonth() : 0;
        if (waiting.isEmpty()) {
            band.setVisibility(View.GONE);
        } else {
            band.setText(waiting.size() == 1 && waiting.get(0) == dayNow
                    ? activity.getString(R.string.advent_band_today)
                    : activity.getResources().getQuantityString(R.plurals.advent_band_many, waiting.size(), waiting.size()));
            band.setVisibility(View.VISIBLE);
        }
        // The saying of the day (gift 11) and the greetings (gift 24), with the Christmas mode on.
        boolean on = s.christmas();
        String[] phrases = activity.getResources().getStringArray(R.array.advent_phrases);
        int pi = Advent.phraseIndex(today, phrases.length);
        if (on && advent.on(Advent.PHRASE) && pi >= 0) {
            phrase.setText("«" + phrases[pi] + "»");
            phrase.setVisibility(View.VISIBLE);
        } else {
            phrase.setVisibility(View.GONE);
        }
        if (advent.on(Advent.GREETINGS) && Advent.greetingsDay(today)) {
            greeting.setText("✦  " + AdventGreetings.text(activity));
            greeting.setVisibility(View.VISIBLE);
        } else {
            greeting.setVisibility(View.GONE);
        }
        if (Advent.greetingsDay(today) || (today.getMonthValue() == 12 && today.getDayOfMonth() >= 20)) {
            AdventGreetings.refresh(activity);   // the owner's text, from the public repository, cached
        }
        // Passages: scheduled while Home is in front; a gift just opened flies at once.
        if (sky != null) {
            if (AdventGifts.passageNow != null) {
                String key = AdventGifts.passageNow;
                AdventGifts.passageNow = null;
                handler.postDelayed(() -> fly(key), 1500);
            }
            schedule(false);
        }
    }

    void pause() {
        resumed = false;
        handler.removeCallbacksAndMessages(null);
        if (sky != null) sky.stop();
    }

    /** A key was pressed: passages wait for Home to be still for 20 s. */
    void userActive() {
        lastKey = SystemClock.uptimeMillis();
    }

    private void ensureViews() {
        if (box != null) return;
        View weather = activity.findViewById(R.id.weather);
        if (weather == null || !(weather.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) weather.getParent();
        float dp = activity.getResources().getDisplayMetrics().density;
        box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        phrase = text(14, R.string.font_light, 0xDDFFFFFF);
        phrase.setPadding(0, Math.round(4 * dp), 0, 0);
        box.addView(phrase);
        greeting = text(17, R.string.font_medium, 0xFFFFE3A0);
        greeting.setPadding(0, Math.round(6 * dp), 0, 0);
        greeting.setShadowLayer(8 * dp, 0, 0, 0x99D4A62A);
        box.addView(greeting);
        band = text(13, R.string.font_medium, 0xFFFFFFFF);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xE6B3122A);
        pill.setCornerRadius(14 * dp);
        band.setBackground(pill);
        band.setPadding(Math.round(12 * dp), Math.round(4 * dp), Math.round(14 * dp), Math.round(5 * dp));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFFFFD27A);
        int ds = Math.round(8 * dp);
        dot.setBounds(0, 0, ds, ds);
        band.setCompoundDrawablesRelative(dot, null, null, null);
        band.setCompoundDrawablePadding(Math.round(8 * dp));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Math.round(8 * dp);
        box.addView(band, bl);
        // After the weather and Christmas' countdown line (ChristmasHome adds it right after the weather).
        int at = Math.min(parent.getChildCount(), parent.indexOfChild(weather) + 2);
        parent.addView(box, at);
        // The sky's passages: above the wallpaper, under the clock, the texts and the apps row.
        View content = activity.findViewById(R.id.homeContent);
        if (content != null && content.getParent() instanceof FrameLayout) {
            FrameLayout root = (FrameLayout) content.getParent();
            sky = new Passages(activity);
            root.addView(sky, root.indexOfChild(content), new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
    }

    private TextView text(float sp, int font, int color) {
        TextView t = new TextView(activity);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        try {
            t.setTypeface(UiFont.get(activity, font));
        } catch (RuntimeException ignored) {
            // the system font
        }
        t.setVisibility(View.GONE);
        return t;
    }

    // ---- passages -------------------------------------------------------------------------------------------

    /** The passages this TV has and wants (Natale, "Passaggi nel cielo"), in the Christmas days. */
    private String[] passages(LocalDateTime now) {
        Advent a = AdventPrefs.get(activity);
        // "Passaggi nel cielo" (Natale): on by default; only in the Christmas days.
        if (!Christmas.inSeason(now.toLocalDate()) || a.choice(Advent.PASSAGES, 1) == 0) return new String[0];
        java.util.List<String> out = new java.util.ArrayList<>();
        if (a.on(Advent.COMET)) out.add(Advent.COMET);
        if (a.on(Advent.SLEIGH)) out.add(Advent.SLEIGH);
        return out.toArray(new String[0]);
    }

    private void schedule(boolean after) {
        handler.removeCallbacks(tick);
        LocalDateTime now = SyntaxPrefs.get(activity).xmasNow();
        if (passages(now).length == 0) return;
        if (after || nextPassage == 0) {
            int[] gap = Advent.passageGap(now);
            nextPassage = SystemClock.uptimeMillis() + 60_000L * (gap[0] + random.nextInt(gap[1] - gap[0] + 1));
        }
        handler.postDelayed(tick, 5_000);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            long t = SystemClock.uptimeMillis();
            if (t >= nextPassage && t - lastKey >= 20_000 && (sky == null || !sky.flying())) {
                LocalDateTime now = SyntaxPrefs.get(activity).xmasNow();
                String[] can = passages(now);
                if (can.length > 0) {
                    boolean sleigh = java.util.Arrays.asList(can).contains(Advent.SLEIGH);
                    fly(Advent.sleighNight(now) && sleigh ? Advent.SLEIGH : can[random.nextInt(can.length)]);
                }
                schedule(true);
                return;
            }
            handler.postDelayed(this, 5_000);
        }
    };

    private void fly(String key) {
        if (sky != null && resumed) sky.fly(key);
    }

    /** The open calendar (from Impostazioni, Natale, or the tile). */
    static void openCalendar(Context c) {
        c.startActivity(new Intent(c, AdventActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /**
     * One element crossing the sky now and then: drawn from a pre-rendered bitmap, about 30 frames a second while it
     * flies (8-10 s), nothing at all the rest of the time.
     */
    static final class Passages extends View {
        private static final long FRAME_MS = 33;
        private final float dp;
        private android.graphics.Bitmap comet, sleigh, sprite;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long start;
        private long duration;
        private boolean rightToLeft, sparkles;
        private float y0, y1;

        Passages(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            setWillNotDraw(false);
            spark.setColor(0xFFFFE6A8);
        }

        boolean flying() {
            return sprite != null;
        }

        void stop() {
            sprite = null;
            invalidate();
        }

        void fly(String key) {
            if (getWidth() == 0) return;
            int h = getHeight();
            if (Advent.SLEIGH.equals(key)) {
                if (sleigh == null) sleigh = AdventArt.sleighBitmap(Math.round(260 * dp));
                sprite = sleigh;
                rightToLeft = true;
                sparkles = true;
                duration = 10_000;
                y0 = h * 0.30f;
                y1 = h * 0.18f;
            } else {
                if (comet == null) comet = AdventArt.cometBitmap(Math.round(220 * dp), Math.round(28 * dp));
                sprite = comet;
                rightToLeft = false;
                sparkles = false;
                duration = 8_000;
                y0 = h * 0.08f;   // a diagonal, high in the sky
                y1 = h * 0.42f;
            }
            start = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (sprite == null) return;
            float f = (SystemClock.uptimeMillis() - start) / (float) duration;
            if (f >= 1f) {
                sprite = null;
                return;
            }
            float w = getWidth(), sw = sprite.getWidth();
            float x = rightToLeft ? w + sw * 0.2f - f * (w + sw * 1.4f) : -sw + f * (w + sw * 1.2f);
            float y = y0 + (y1 - y0) * f;
            // Fades in and out at the edges of its flight.
            float a = Math.min(1f, Math.min(f, 1f - f) * 6f);
            paint.setAlpha(Math.round(255 * a));
            c.save();
            if (!rightToLeft) c.rotate(18, x + sw / 2, y);   // the comet falls gently
            c.drawBitmap(sprite, x, y, paint);
            c.restore();
            if (sparkles) {
                // A short trail of sparkles behind the sleigh.
                for (int i = 1; i <= 8; i++) {
                    float sx = x + sw + i * 14 * dp, sy = y + sprite.getHeight() * 0.55f + (float) Math.sin(f * 40 + i) * 4 * dp;
                    spark.setAlpha(Math.round(255 * a * (1f - i / 9f)));
                    c.drawCircle(sx, sy, (2.4f - i * 0.2f) * dp, spark);
                }
            }
            postInvalidateDelayed(FRAME_MS);
        }

        @Override
        public boolean hasOverlappingRendering() {
            return false;
        }
    }

    /** The "Avvento · N" tile in the apps row: Christmas red, a gift, and a gold dot while a gift waits. */
    static Drawable tile(Context c) {
        LocalDate d = SyntaxPrefs.get(c).xmasToday();
        boolean waiting = !AdventPrefs.get(c).waiting(d).isEmpty();
        String label = d.getMonthValue() == 12 && d.getDayOfMonth() <= 24
                ? c.getString(R.string.advent_tile, d.getDayOfMonth()) : c.getString(R.string.advent_tile_plain);
        return new TileArtwork(c, label, waiting);
    }

    private static final class TileArtwork extends Drawable {
        private final String label;
        private final boolean dot;
        private final float dp;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);

        TileArtwork(Context c, String label, boolean dot) {
            this.label = label;
            this.dot = dot;
            dp = c.getResources().getDisplayMetrics().density;
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            try {
                text.setTypeface(UiFont.get(c, R.string.font_medium));
            } catch (RuntimeException ignored) {
                // the system font
            }
        }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            paint.setShader(new LinearGradient(0, 0, w, h, 0xFFD9142F, 0xFF7A0B1C, Shader.TileMode.CLAMP));
            c.drawRect(b, paint);
            paint.setShader(null);
            float s = h * 0.42f;
            c.save();
            c.translate(b.left + (w - s) / 2, b.top + h * 0.1f);
            AdventArt.gift(c, s, 0xFFFFD27A, 0xFFC8102E);
            c.restore();
            text.setTextSize(h * 0.17f);
            c.drawText(label, b.left + w / 2, b.top + h * 0.83f, text);
            if (dot) {
                paint.setColor(0xFFFFD27A);
                c.drawCircle(b.right - h * 0.11f, b.top + h * 0.11f, h * 0.055f, paint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.OPAQUE;
        }

        @Override
        public int getIntrinsicWidth() {
            return Math.round(320 * dp);
        }

        @Override
        public int getIntrinsicHeight() {
            return Math.round(180 * dp);
        }
    }
}
