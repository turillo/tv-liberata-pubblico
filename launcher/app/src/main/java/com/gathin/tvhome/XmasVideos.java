package com.gathin.tvhome;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.StatFs;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TV Liberata 1.2.0, the Christmas screensaver's background work:
 * <ul>
 * <li>from 25 November to 6 January it fetches the videos listed in natale-video.json (a Release of the public
 * repository that never becomes the latest), into the app's private folder, resuming a broken download and
 * keeping a file only when its SHA-256 matches; at least 1 GB stays free on the TV (fewer scenes otherwise, by
 * priority); on 7 January they are deleted;</li>
 * <li>from 1 December, with the switch on, the system screensaver becomes TV Liberata's (its scene "Natale"),
 * after saving the one in use; on 7 January, or when the switch is turned off, the saved one goes back exactly as
 * it was (if the owner changed it meanwhile, it is left alone).</li>
 * </ul>
 * {@link #tick} runs it all on a background thread, once at a time: from Home, at boot and when the screensaver
 * starts. Nothing here throws.
 */
final class XmasVideos {

    private static final String TAG = "TvHome.XmasVideos";
    static final String BASE = "https://github.com/turillo/tv-liberata-pubblico/releases/download/natale-video/";
    static final String MANIFEST = BASE + "natale-video.json";
    private static final String PREFS = "xmas_dream";
    private static final String APPLIED = "applied", SAVED = "saved_components", SAVED_ENABLED = "saved_enabled",
            STATUS = "status", LAST_CHECK = "last_check", VERIFIED = "verified_", NO_PERMISSION = "no_permission";
    private static final long CHECK_EVERY_MS = 30 * 60_000L;
    private static final AtomicBoolean running = new AtomicBoolean();

    private XmasVideos() {
    }

    static File dir(Context c) {
        return new File(c.getFilesDir(), "natale-video");
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The scene "Natale" plays now: the season and the switch (independent of the Christmas mode's master). */
    static boolean sceneOn(Context c) {
        SyntaxSettings s = SyntaxPrefs.get(c);
        return Features.CHRISTMAS && XmasDream.active(s.xmasToday()) && s.xmasDreamOn();
    }

    /** Status line for Impostazioni, Natale. */
    static String status(Context c) {
        return prefs(c).getString(STATUS, "");
    }

    /** Whether TV Liberata lacks the permission to change the system screensaver (Sistema shows it). */
    static boolean missingPermission(Context c) {
        return prefs(c).getBoolean(NO_PERMISSION, false);
    }

    /** The videos on the TV, verified, from the last list read. */
    static List<XmasDream.Video> local(Context c) {
        List<XmasDream.Video> out = new ArrayList<>();
        for (XmasDream.Video v : list(c)) {
            File f = new File(dir(c), v.file);
            if (f.length() == v.size && verified(c, v, f)) out.add(v);
        }
        return out;
    }

    /** The last natale-video.json read (kept on the TV), or an empty list. */
    static List<XmasDream.Video> list(Context c) {
        File f = new File(dir(c), "natale-video.json");
        try (InputStream in = new FileInputStream(f)) {
            return XmasDream.parse(new String(readAll(in), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** Everything, on a background thread; {@code force} skips the half-hour pause between list checks. */
    static void tick(Context context, boolean force) {
        Context c = context.getApplicationContext();
        if (!running.compareAndSet(false, true)) return;
        new Thread(() -> {
            try {
                work(c, force);
            } catch (RuntimeException e) {
                Log.w(TAG, "christmas screensaver: " + e);
            } finally {
                running.set(false);
            }
        }, "natale-video").start();
    }

    /** The settings part only, right now (the owner's test date, the switch in Impostazioni). */
    static void settingsNow(Context context) {
        Context c = context.getApplicationContext();
        settings(c, SyntaxPrefs.get(c));
    }

    private static void work(Context c, boolean force) {
        if (!Features.CHRISTMAS) return;
        SyntaxSettings s = SyntaxPrefs.get(c);
        LocalDate today = s.xmasToday();
        settings(c, s);
        if (!XmasDream.downloadWindow(today)) {
            deleteAll(c);
            return;
        }
        if (!s.xmasDreamOn()) return;   // turned off: nothing more is fetched (what is there stays until January)
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (!force && now - p.getLong(LAST_CHECK, 0) < CHECK_EVERY_MS) return;
        p.edit().putLong(LAST_CHECK, now).apply();
        File dir = dir(c);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        List<XmasDream.Video> all;
        try {
            byte[] json = fetch(MANIFEST, 1 << 20);
            all = XmasDream.parse(new String(json, StandardCharsets.UTF_8));
            if (!all.isEmpty()) write(new File(dir, "natale-video.json"), json);
        } catch (IOException e) {
            all = list(c);   // offline: the list from last time
            if (all.isEmpty()) {
                status(c, "Lista dei video non letta: " + ServiceHealth.reason(e) + ". Riprovo tra poco.");
                return;
            }
        }
        Set<String> have = new HashSet<>();
        for (XmasDream.Video v : all) if (new File(dir, v.file).length() == v.size) have.add(v.id);
        long free = new StatFs(c.getFilesDir().getPath()).getAvailableBytes();
        List<XmasDream.Video> keep = XmasDream.plan(all, free, XmasDream.RESERVE, have);
        // what does not fit any more (or left the list) goes away
        Set<String> wanted = new HashSet<>();
        for (XmasDream.Video v : keep) wanted.add(v.file);
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) {
            String n = f.getName();
            if (n.equals("natale-video.json")) continue;
            String base = n.endsWith(".part") ? n.substring(0, n.length() - 5) : n;
            if (!wanted.contains(base) && f.delete()) Log.i(TAG, "removed " + n);
        }
        int ready = 0;
        for (XmasDream.Video v : keep) {
            if (!XmasDream.downloadWindow(SyntaxPrefs.get(c).xmasToday())) break;
            status(c, "Scarico i video di Natale: " + ready + " di " + keep.size() + " pronti");
            if (download(c, v)) ready++;
        }
        String line = ready + " di " + all.size() + " video pronti";
        if (keep.size() < all.size()) line += " (spazio limitato: gli altri si vedono da internet)";
        status(c, line);
    }

    /** One video: resumed from its .part file, then checked against its SHA-256. True when it is ready. */
    private static boolean download(Context c, XmasDream.Video v) {
        File done = new File(dir(c), v.file);
        if (done.length() == v.size && verified(c, v, done)) return true;
        File part = new File(dir(c), v.file + ".part");
        if (done.exists() && done.length() != v.size) done.delete();
        if (done.exists()) done.renameTo(part);   // the right size but a bad hash: fetched again from scratch below
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                long have = part.length();
                if (have > v.size) {
                    part.delete();
                    have = 0;
                }
                if (have < v.size) {
                    HttpURLConnection h = open(BASE + v.file);
                    if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
                    int code = h.getResponseCode();
                    if (code == 200 && have > 0) have = 0;   // the server sent it all: start over
                    else if (code != 200 && code != 206) throw new IOException("HTTP " + code);
                    try (InputStream in = h.getInputStream(); RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                        out.setLength(have);
                        out.seek(have);
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            have += n;
                            if (have > v.size) throw new IOException("file troppo grande");
                        }
                    } finally {
                        h.disconnect();
                    }
                }
                if (part.length() == v.size && v.sha256.equals(sha256(part))) {
                    if (!part.renameTo(done)) throw new IOException("rinomina non riuscita");
                    markVerified(c, v, done);
                    Log.i(TAG, "ready " + v.file);
                    return true;
                }
                part.delete();   // complete but wrong: from scratch
            } catch (IOException e) {
                Log.w(TAG, v.file + ": " + e.getMessage());
                try {
                    Thread.sleep(5_000L * (attempt + 1));
                } catch (InterruptedException ie) {
                    return false;
                }
            }
        }
        return false;
    }

    private static boolean verified(Context c, XmasDream.Video v, File f) {
        return (v.sha256 + "|" + f.length() + "|" + f.lastModified()).equals(prefs(c).getString(VERIFIED + v.id, ""));
    }

    private static void markVerified(Context c, XmasDream.Video v, File f) {
        prefs(c).edit().putString(VERIFIED + v.id, v.sha256 + "|" + f.length() + "|" + f.lastModified()).apply();
    }

    static void deleteAll(Context c) {
        File[] files = dir(c).listFiles();
        if (files == null || files.length == 0) return;
        for (File f : files) f.delete();
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : prefs(c).getAll().keySet()) if (k.startsWith(VERIFIED)) e.remove(k);
        e.putString(STATUS, "").apply();
        Log.i(TAG, "videos deleted (next year they come back)");
    }

    // ---- the system screensaver ---------------------------------------------------------------------------------

    private static String ours(Context c) {
        return c.getPackageName() + "/" + ClockDream.class.getName();
    }

    /** Ours in either spelling ("pkg/.ClockDream" or "pkg/pkg.ClockDream"). */
    private static boolean isOurs(Context c, String components) {
        if (components == null) return false;
        for (String one : components.split(",")) {
            String t = one.trim();
            if (t.equals(ours(c)) || t.equals(c.getPackageName() + "/.ClockDream")) return true;
        }
        return false;
    }

    private static synchronized void settings(Context c, SyntaxSettings s) {
        SharedPreferences p = prefs(c);
        boolean want = Features.CHRISTMAS && XmasDream.active(s.xmasToday()) && s.xmasDreamOn();
        boolean applied = p.getBoolean(APPLIED, false);
        if (want == applied) return;
        if (c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
            p.edit().putBoolean(NO_PERMISSION, true).apply();
            status(c, "Manca il permesso per cambiare lo screensaver: rilancia il programma di configurazione.");
            return;
        }
        ContentResolver cr = c.getContentResolver();
        try {
            if (want) {
                String now = Settings.Secure.getString(cr, "screensaver_components");
                String enabled = Settings.Secure.getString(cr, "screensaver_enabled");
                p.edit().putString(SAVED, now == null ? "" : now).putString(SAVED_ENABLED, enabled == null ? "" : enabled)
                        .putBoolean(APPLIED, true).putBoolean(NO_PERMISSION, false).apply();
                Settings.Secure.putString(cr, "screensaver_components", ours(c));
                Settings.Secure.putString(cr, "screensaver_enabled", "1");
                Log.i(TAG, "screensaver: Christmas (was " + now + ")");
            } else {
                String current = Settings.Secure.getString(cr, "screensaver_components");
                if (isOurs(c, current)) {   // changed by the owner meanwhile: left alone
                    String back = XmasDream.restoreTo(p.getString(SAVED, ""), installed(c, "com.neilturner.aerialviews"),
                            ours(c));
                    Settings.Secure.putString(cr, "screensaver_components", back);
                    String enabled = p.getString(SAVED_ENABLED, "");
                    if (!enabled.isEmpty()) Settings.Secure.putString(cr, "screensaver_enabled", enabled);
                    Log.i(TAG, "screensaver back: " + back);
                }
                p.edit().putBoolean(APPLIED, false).remove(SAVED).remove(SAVED_ENABLED).apply();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "screensaver setting: " + e.getMessage());
        }
    }

    private static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    private static void status(Context c, String line) {
        prefs(c).edit().putString(STATUS, line).apply();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(60_000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "TVLiberata/" + BuildConfig.VERSION_NAME);
        return h;
    }

    private static byte[] fetch(String url, int max) throws IOException {
        HttpURLConnection h = open(url);
        try {
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                byte[] b = readAll(in);
                if (b.length > max) throw new IOException("troppo grande");
                return b;
            }
        } finally {
            h.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static void write(File f, byte[] data) throws IOException {
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
            out.write(data);
        }
    }

    static String sha256(File f) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 non disponibile");
        }
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format(java.util.Locale.ROOT, "%02x", b));
        return sb.toString();
    }
}
