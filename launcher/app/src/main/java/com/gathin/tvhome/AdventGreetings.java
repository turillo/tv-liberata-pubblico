package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1.1.7, Advent gift 24: Syntax's greetings, written by the owner in auguri.json of the public repository
 * ({"testo": "..."}), fetched at most every 6 hours from 20 December and kept; without the network (or before the
 * first fetch) the default line "Buon Natale da Syntax e da TV Liberata!".
 */
final class AdventGreetings {

    private static final String TAG = "TvHome.Advent";
    private static final String PREFS = "advent_greetings";
    private static final long EVERY_MS = 6 * 60 * 60 * 1000L;
    private static final int MAX = 240;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private AdventGreetings() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String text(Context c) {
        String t = prefs(c).getString("text", "");
        return t == null || t.isEmpty() ? c.getString(R.string.advent_greeting_default) : t;
    }

    /** The "testo" of auguri.json: trimmed, one paragraph, at most 240 characters; null when unusable. Tested. */
    static String parse(String json) {
        try {
            String t = MiniJson.str(MiniJson.parse(json), "testo");
            if (t == null) return null;
            t = t.replaceAll("\\s+", " ").trim();
            if (t.isEmpty()) return null;
            return t.length() > MAX ? t.substring(0, MAX).trim() : t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void refresh(Context context) {
        Context c = context.getApplicationContext();
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (now - p.getLong("checked", 0) < EVERY_MS) return;
        p.edit().putLong("checked", now).apply();
        WORKER.execute(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL("https://raw.githubusercontent.com/"
                        + BuildConfig.UPDATE_REPO + "/main/auguri.json").openConnection();
                h.setConnectTimeout(15_000);
                h.setReadTimeout(20_000);
                h.setRequestProperty("User-Agent", "TVLiberata/" + BuildConfig.VERSION_NAME);
                if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0 && out.size() < 16_000) out.write(buf, 0, n);
                }
                String t = parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
                if (t != null) p.edit().putString("text", t).apply();
            } catch (Exception e) {
                Log.i(TAG, "greetings not fetched: " + e.getMessage());
                p.edit().putLong("checked", now - EVERY_MS + 15 * 60_000L).apply();   // again in 15 minutes
            }
        });
    }
}
