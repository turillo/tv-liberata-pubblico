package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.IBinder;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import java.time.LocalDate;

/**
 * The Christmas mode on Home: light snow and slowly twinkling lights along the dock's top edge, in a full-screen
 * window of their own over Home that takes no keys and no touches (so drawing them never redraws Home's wallpaper
 * and tiles, and the dock's focus moves as before), and the countdown line under the date and weather. Everything
 * follows Syntax TV's switches at each return to Home; with the mode off nothing is added.
 */
final class ChristmasHome {

    private static final String TAG = "TvHome.ChristmasHome";

    private final Activity activity;
    private final RecyclerView grid;
    private final int dockSize;
    private Overlay overlay;
    private boolean attached;
    private TextView countdown;

    ChristmasHome(Activity activity, RecyclerView grid, int dockSize) {
        this.activity = activity;
        this.grid = grid;
        this.dockSize = dockSize;
    }

    /** Home is in front: show what the switches ask for. */
    void resume() {
        try {
            SyntaxSettings s = SyntaxPrefs.get(activity);
            boolean snow = s.xmas(SyntaxSettings.XMAS_SNOW_HOME), lights = s.xmas(SyntaxSettings.XMAS_DOCK);
            // 1.1.7: the Advent gifts on Home (with the Christmas mode on).
            Advent advent = AdventPrefs.get(activity);
            boolean on = s.christmas();
            boolean garland = on && advent.on(Advent.GARLAND), hat = on && advent.on(Advent.HAT);
            int amount = advent.on(Advent.SNOW_AMOUNT) ? advent.choice(Advent.SNOW_AMOUNT, Advent.SNOW_NORMAL)
                    : Advent.SNOW_NORMAL;
            if (overlay != null && overlay.amount != amount) {
                hide();
                overlay = null;   // a new number of flakes: a new view
            }
            if (snow || lights || garland || hat) {
                if (overlay == null) overlay = new Overlay(amount);
                overlay.setSnow(snow);
                overlay.lights = lights;
                overlay.garland = garland;
                overlay.hat = hat;
                overlay.setCrystals(snow && advent.on(Advent.CRYSTALS));
                overlay.colors = advent.on(Advent.LIGHT_COLORS)
                        ? Advent.LIGHT_PALETTES[Math.max(0, Math.min(3, advent.choice(Advent.LIGHT_COLORS, 0)))]
                        : Advent.LIGHT_PALETTES[Advent.LIGHTS_WARM];
                resumed = true;
                attach();
                overlay.setVisibility(View.VISIBLE);
                overlay.setAlpha(1f);
                overlay.start();
            } else {
                hide();
            }
            showCountdown(s.xmas(SyntaxSettings.XMAS_COUNTDOWN), s.xmasToday());
            handler.removeCallbacks(minute);
            if (countdown != null && countdown.getVisibility() == View.VISIBLE) handler.postDelayed(minute, 30_000);
            firstPhotos(s);
        } catch (RuntimeException e) {
            Log.w(TAG, "Christmas decorations skipped: " + e.getMessage());
            hide();
        }
    }

    private boolean resumed;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    /** The countdown follows the clock (hours and minutes on the Eve, with the Advent gift 24). */
    private final Runnable minute = new Runnable() {
        @Override
        public void run() {
            if (!resumed || countdown == null) return;
            SyntaxSettings s = SyntaxPrefs.get(activity);
            countdown.setText(lineNow(activity, s));
            handler.postDelayed(this, 30_000);
        }
    };

    /**
     * 1.1.5: the snow and lights stay on while the remote is in use (until 1.1.0 they hid at each key and came back
     * after 2.5 s). Kept as a no-op for the key path in MainActivity.
     */
    void userActive() {
    }

    /** Home is covered: the snow and lights stop moving. */
    void pause() {
        resumed = false;
        handler.removeCallbacks(minute);
        if (overlay != null) overlay.stop();
    }

    /** Home is gone: the window goes too. */
    void hide() {
        pause();
        detach();
    }

    private void detach() {
        if (attached && overlay != null) {
            try {
                activity.getWindowManager().removeViewImmediate(overlay);
            } catch (RuntimeException ignored) {
                // gone with Home's window
            }
        }
        attached = false;
    }

    private void attach() {
        if (attached) return;
        IBinder token = activity.getWindow().getDecorView().getWindowToken();
        if (token == null) {
            grid.post(() -> {
                if (!attached && overlay != null && !activity.isFinishing() && SyntaxPrefs.get(activity).christmas()) {
                    attach();
                    overlay.start();
                }
            });
            return;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.token = token;
        lp.windowAnimations = 0;
        lp.setTitle("TvHome Christmas");
        try {
            activity.getWindowManager().addView(overlay, lp);
            attached = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Christmas window refused: " + e.getMessage());
        }
    }

    /** The line under the date and weather; gone with the switch off. */
    private void showCountdown(boolean on, LocalDate today) {
        View weather = activity.findViewById(R.id.weather);
        if (countdown == null && on && weather != null && weather.getParent() instanceof LinearLayout) {
            countdown = new TextView(activity);
            countdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            countdown.setTextColor(0xFFFFD9A0);
            countdown.setSingleLine(true);
            try {
                countdown.setTypeface(UiFont.get(activity, R.string.font_regular));
            } catch (RuntimeException ignored) {
                // the system font is fine
            }
            countdown.setPadding(0, Math.round(6 * activity.getResources().getDisplayMetrics().density), 0, 0);
            LinearLayout parent = (LinearLayout) weather.getParent();
            parent.addView(countdown, parent.indexOfChild(weather) + 1);
        }
        if (countdown == null) return;
        countdown.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) countdown.setText(lineNow(activity, SyntaxPrefs.get(activity)));
    }

    private static final java.util.concurrent.ExecutorService FETCH = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final long FIRST_RETRY_MS = 30 * 60_000L;

    /**
     * The mode's first day: with the Christmas archive still empty, a first group of Christmas photos comes down now,
     * in the background (Home keeps the usual photos meanwhile), at most one try every 30 minutes.
     */
    private void firstPhotos(SyntaxSettings s) {
        if (!s.xmas(SyntaxSettings.XMAS_WALLPAPERS)) return;
        if (WallpaperLibrary.photos(activity, true).length > 0) return;
        android.content.SharedPreferences p = activity.getSharedPreferences("xmas_home", android.content.Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - p.getLong("first_try", 0) < FIRST_RETRY_MS) return;
        p.edit().putLong("first_try", now).apply();
        android.content.Context app = activity.getApplicationContext();
        java.io.File archive = WallpaperLibrary.archive(app);
        FETCH.execute(() -> {
            int added = 0;
            for (WallpaperSources.Result r : new WallpaperFetcher(app, archive).runChristmas(true)) added += r.added;
            Log.i(TAG, "first Christmas photos: " + added);
        });
    }

    /**
     * The countdown now: on 24 December, with the Advent gift 24, the hours and minutes to midnight ("Mancano 5 ore
     * e 30 minuti a Natale"); otherwise the day's line.
     */
    static String lineNow(android.content.Context a, SyntaxSettings s) {
        java.time.LocalDateTime now = s.xmasNow();
        int[] hm = AdventPrefs.get(a).on(Advent.GREETINGS) ? Advent.toChristmas(now) : null;
        if (hm == null) return lineFor(a, now.toLocalDate());
        android.content.res.Resources r = a.getResources();
        String hours = r.getQuantityString(R.plurals.advent_hours, hm[0], hm[0]);
        String minutes = r.getQuantityString(R.plurals.advent_minutes, hm[1], hm[1]);
        String left = hm[0] == 0 ? minutes : hm[1] == 0 ? hours : hours + " e " + minutes;
        return a.getString(R.string.advent_to_xmas, left);
    }

    static String lineFor(android.content.Context a, LocalDate d) {
        int[] g = Christmas.greeting(d);
        switch (g[0]) {
            case Christmas.EVE: return a.getString(R.string.xmas_eve);
            case Christmas.DAY: return a.getString(R.string.xmas_day);
            case Christmas.HOLIDAYS: return a.getString(R.string.xmas_holidays);
            case Christmas.NEW_YEAR: return a.getString(R.string.xmas_new_year);
            default: return a.getResources().getQuantityString(R.plurals.xmas_days, g[1], g[1]);
        }
    }

    /** The window's view: SnowView's snow, plus the dock's lights. */
    private final class Overlay extends SnowView {
        private static final int BULBS = 22;
        int[] colors = Advent.LIGHT_PALETTES[Advent.LIGHTS_WARM];
        final int amount;
        boolean garland, hat;
        private android.graphics.Bitmap hatSprite;
        private final RectF tvTile = new RectF(), clockAt = new RectF();
        private long placesAt;
        private final Paint bulb = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wire = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF band = new RectF();
        private final int[] at = new int[2];
        private final float density;
        boolean lights;

        Overlay(int amount) {
            super(activity, Advent.flakes(57, amount), 1f);   // 42 until 11 November 2026: about a third more
            this.amount = amount;
            density = getResources().getDisplayMetrics().density;
            wire.setStyle(Paint.Style.STROKE);
            wire.setStrokeWidth(density);
            wire.setColor(0x33FFE6B0);
            // 1.1.5: the glow is drawn once into a small bitmap; each frame only stamps it (no gradient per bulb).
            int gs = Math.round(18 * density);
            glowSprite = android.graphics.Bitmap.createBitmap(gs, gs, android.graphics.Bitmap.Config.ARGB_8888);
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setShader(new RadialGradient(gs / 2f, gs / 2f, gs / 2f, 0x66FFD27A, 0x00FFD27A, Shader.TileMode.CLAMP));
            new Canvas(glowSprite).drawCircle(gs / 2f, gs / 2f, gs / 2f, g);
            glow.setFilterBitmap(true);
        }

        private final android.graphics.Bitmap glowSprite;
        private final RectF lastBand = new RectF();
        private long bandAt;

        @Override
        void drawExtra(Canvas canvas, float t) {
            if (garland || hat) places();
            if (garland && !tvTile.isEmpty()) {
                RectF g = new RectF(tvTile);
                g.inset(-7 * density, -7 * density);
                AdventArt.garland(canvas, g, density, t);
            }
            if (hat && !clockAt.isEmpty()) {
                // Small and tilted, resting on the first digit, under the greeting above the clock.
                if (hatSprite == null) hatSprite = AdventArt.hatBitmap(Math.round(36 * density));
                canvas.save();
                canvas.rotate(-14, clockAt.left, clockAt.top);
                canvas.drawBitmap(hatSprite, clockAt.left - 6 * density, clockAt.top - hatSprite.getHeight() * 0.42f, null);
                canvas.restore();
            }
            if (!lights) return;
            // The dock's place on screen, measured at most every half second (it only moves with the row).
            long now = android.os.SystemClock.uptimeMillis();
            if (now - bandAt > 500) {
                bandAt = now;
                if (!dockBand(band)) band.setEmpty();
                lastBand.set(band);
            }
            if (lastBand.isEmpty()) return;
            band.set(lastBand);
            float left = band.left + 30 * density, right = band.right - 30 * density, y = band.top;
            // A gently sagging wire, with bulbs that brighten and fade slowly, out of step.
            for (int i = 0; i < BULBS; i++) {
                float f = i / (float) (BULBS - 1);
                float bx = left + f * (right - left);
                float by = y + 3 * density * (float) Math.sin(f * Math.PI * 6);
                float lit = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(t * 0.9f + i * 1.7f));
                glow.setAlpha(Math.round(255 * lit));
                glow.setColorFilter(new android.graphics.PorterDuffColorFilter(colors[i % colors.length],
                        android.graphics.PorterDuff.Mode.SRC_IN));
                canvas.drawBitmap(glowSprite, bx - glowSprite.getWidth() / 2f, by - glowSprite.getHeight() / 2f, glow);
                bulb.setColor(colors[i % colors.length]);
                bulb.setAlpha(Math.round(110 + 145 * lit));
                canvas.drawCircle(bx, by, 2.6f * density, bulb);
            }
        }

        /** Where the TV Liberata tile and the clock are, measured at most every half second. */
        private void places() {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - placesAt < 500) return;
            placesAt = now;
            tvTile.setEmpty();
            for (int i = 0; i < grid.getChildCount(); i++) {
                View child = grid.getChildAt(i);
                int pos = grid.getChildAdapterPosition(child);
                if (pos < 0 || !(grid.getAdapter() instanceof AppAdapter)
                        || !((AppAdapter) grid.getAdapter()).isSettingsTile(pos)) continue;
                View card = child.findViewById(R.id.card);
                if (card == null) card = child;
                card.getLocationOnScreen(at);
                tvTile.set(at[0], at[1], at[0] + card.getWidth() * card.getScaleX(), at[1] + card.getHeight() * card.getScaleY());
            }
            clockAt.setEmpty();
            View clock = activity.findViewById(R.id.clock);
            if (clock != null && clock.isShown() && clock instanceof TextView) {
                clock.getLocationOnScreen(at);
                TextView t = (TextView) clock;
                // The first digits: the top of the glyphs, not of the view's padding.
                float top = at[1] + t.getBaseline() + t.getPaint().ascent() * 0.72f;
                clockAt.set(at[0] + t.getPaddingLeft(), top, at[0] + t.getWidth(), top + 1);
            }
        }

        /** The dock band on screen, like DockDecoration draws it; false when the dock is not in view. */
        private boolean dockBand(RectF out) {
            boolean any = false;
            for (int i = 0; i < grid.getChildCount(); i++) {
                View child = grid.getChildAt(i);
                int pos = grid.getChildAdapterPosition(child);
                if (pos < 0 || pos >= dockSize) continue;
                View card = child.findViewById(R.id.card);
                if (card == null) card = child;
                card.getLocationOnScreen(at);
                float l = at[0], tp = at[1];
                if (!any) {
                    out.set(l, tp, l + card.getWidth(), tp + card.getHeight());
                    any = true;
                } else {
                    out.union(l, tp, l + card.getWidth(), tp + card.getHeight());
                }
            }
            if (!any) return false;
            out.inset(-22 * density, -14 * density);
            return out.top > 0;
        }
    }
}
