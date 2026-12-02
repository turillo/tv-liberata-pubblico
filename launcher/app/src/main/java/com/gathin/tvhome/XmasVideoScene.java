package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * TV Liberata 1.2.0, the scene "Natale" of the screensaver: real Christmas videos (markets, lit trees, snowy
 * villages) in random order, with a 1 s fade through black between them, and every 3 or 4 scenes the fireplace for
 * four minutes with its quiet crackle. A small clock in a corner, and the credit of what is showing. The videos on
 * the TV are played from the app's folder; the ones that did not fit (or are not downloaded yet) stream from the
 * Release. No key is caught: any key wakes the TV as with the other scenes.
 */
final class XmasVideoScene implements DreamScene, TextureView.SurfaceTextureListener {

    private static final String TAG = "TvHome.XmasVideo";
    private static final float FIRE_VOLUME = 0.3f;

    private final Context context;
    private final TextureView video;
    private final View black;
    private final TextView credit, note;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final List<XmasDream.Video> scenes = new ArrayList<>();
    private XmasDream.Video fire;
    private MediaPlayer player;
    private Surface surface;
    private boolean running;
    private int sinceFire, index, failures;

    XmasVideoScene(Context c, FrameLayout root) {
        context = c;
        root.setBackgroundColor(Color.BLACK);
        video = new TextureView(c);
        video.setSurfaceTextureListener(this);
        root.addView(video, ChristmasScenes.full());
        black = new View(c);
        black.setBackgroundColor(Color.BLACK);
        root.addView(black, ChristmasScenes.full());

        Typeface light = font(c);
        int pad = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 28, c.getResources().getDisplayMetrics());
        TextClock clock = new TextClock(c);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm");
        clock.setTextColor(0xD9FFFFFF);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        clock.setShadowLayer(12, 0, 2, 0xAA000000);
        if (light != null) clock.setTypeface(light);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lp.setMargins(pad, pad, pad, pad);
        root.addView(clock, lp);

        credit = new TextView(c);
        credit.setTextColor(0x99FFFFFF);
        credit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        credit.setShadowLayer(8, 0, 1, 0xAA000000);
        if (light != null) credit.setTypeface(light);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        cp.setMargins(pad, pad, pad, pad + DreamInset.bottom);
        root.addView(credit, cp);

        note = new TextView(c);
        note.setTextColor(0xB3FFFFFF);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        if (light != null) note.setTypeface(light);
        note.setGravity(Gravity.CENTER);
        root.addView(note, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        for (XmasDream.Video v : XmasVideos.list(c)) {
            if (v.fire()) fire = v;
            else scenes.add(v);
        }
        Collections.shuffle(scenes, random);
        if (scenes.isEmpty() && fire == null) note.setText(R.string.xmas_dream_preparing);
    }

    private static Typeface font(Context c) {
        try {
            return c.getResources().getFont(R.font.outfit_light);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public void start() {
        running = true;
        if (surface != null) next();
    }

    @Override
    public void stop() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        release();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        surface = new Surface(st);
        if (running) next();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        release();
        if (surface != null) surface.release();
        surface = null;
        return true;
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }

    /** The next video: the fireplace every 3 or 4 scenes, otherwise the next scene of the shuffled list. */
    private void next() {
        if (!running || surface == null) return;
        XmasDream.Video v;
        boolean isFire = fire != null && (scenes.isEmpty() || XmasDream.fireNext(sinceFire, random));
        if (isFire) {
            v = fire;
            sinceFire = 0;
        } else if (!scenes.isEmpty()) {
            if (index >= scenes.size()) {
                index = 0;
                Collections.shuffle(scenes, random);
            }
            v = scenes.get(index++);
            sinceFire++;
        } else {
            return;
        }
        play(v);
    }

    private void play(XmasDream.Video v) {
        release();
        File local = new File(XmasVideos.dir(context), v.file);
        boolean here = local.length() == v.size;
        MediaPlayer mp = new MediaPlayer();
        player = mp;
        try {
            if (here) mp.setDataSource(local.getPath());
            else mp.setDataSource(XmasVideos.BASE + v.file);   // not on the TV (yet): straight from the Release
            mp.setSurface(surface);
            mp.setLooping(!v.fire());
            mp.setVolume(v.fire() ? FIRE_VOLUME : 0f, v.fire() ? FIRE_VOLUME : 0f);
            mp.setOnPreparedListener(p -> {
                if (p != player || !running) return;
                failures = 0;
                note.setText("");
                long show;
                if (v.fire()) {
                    long from = XmasDream.fireStartMillis(v.seconds, random);
                    if (from > 0) p.seekTo((int) from);
                    show = XmasDream.FIRE_MS;
                } else {
                    show = XmasDream.sceneMillis(p.getDuration() > 0 ? p.getDuration() / 1000.0 : v.seconds);
                }
                credit.setText(creditOf(v));
                p.start();
                black.animate().alpha(0f).setDuration(1000).start();
                handler.postDelayed(this::fadeToNext, Math.max(5_000, show - 1000));
            });
            mp.setOnCompletionListener(p -> {
                if (p == player) fadeToNext();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                Log.w(TAG, v.file + ": error " + what + "/" + extra);
                if (p == player) skip(v);
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, v.file + ": " + e.getMessage());
            skip(v);
        }
    }

    /** A video that would not play: the next one, and after too many in a row a quiet line on black. */
    private void skip(XmasDream.Video v) {
        release();
        if (++failures > Math.max(3, scenes.size() + 1)) {
            note.setText(R.string.xmas_dream_preparing);
            handler.postDelayed(() -> {
                failures = 0;
                next();
            }, 60_000);
            return;
        }
        handler.post(this::next);
    }

    private void fadeToNext() {
        handler.removeCallbacksAndMessages(null);
        if (!running) return;
        black.animate().alpha(1f).setDuration(1000).withEndAction(this::next).start();
    }

    private String creditOf(XmasDream.Video v) {
        if (v.fire()) return "Camino: " + (v.author == null ? "Mount Rainier National Park, NPS" : v.author) + " · CC BY 3.0";
        return "Video: " + (v.author == null ? "" : v.author + ", ") + "Pixabay";
    }

    private void release() {
        MediaPlayer mp = player;
        player = null;
        if (mp == null) return;
        try {
            mp.setOnPreparedListener(null);
            mp.setOnCompletionListener(null);
            mp.setOnErrorListener(null);
            mp.reset();
            mp.release();
        } catch (RuntimeException ignored) {
            // already gone
        }
    }
}
