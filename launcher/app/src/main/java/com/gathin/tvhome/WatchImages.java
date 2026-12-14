package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1.4.0, the pictures of "Da guardare": TMDB's posters (w342) and scenes (w780), downloaded once into the cache folder
 * (Android may clear it; they come back) and decoded off the main thread in RGB_565, half the memory of a full colour
 * bitmap, which is plenty for a scene behind text. A small memory cache (an eighth of the app's heap at most) keeps
 * the row's pictures while the focus moves; old files over 40 MB are removed.
 */
final class WatchImages {

    static final String POSTER = "w342", BACKDROP = "w780";
    private static final ExecutorService loader = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "watch-img");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(
            (int) Math.min(16L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8)) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private static final long DISK_LIMIT = 40L * 1024 * 1024;

    private WatchImages() {
    }

    /** Shows {@code path} at {@code size} in {@code view} (nothing when the path is empty); the latest call wins. */
    static void load(ImageView view, String size, String path) {
        String key = size + path;
        view.setTag(R.id.watch_image_key, key);
        if (path == null || path.isEmpty()) {
            view.setImageDrawable(null);
            return;
        }
        Bitmap b = memory.get(key);
        if (b != null) {
            view.setImageBitmap(b);
            return;
        }
        view.setImageDrawable(null);
        Context c = view.getContext().getApplicationContext();
        loader.execute(() -> {
            Bitmap bmp = get(c, size, path);
            if (bmp == null) return;
            memory.put(key, bmp);
            main.post(() -> {
                if (key.equals(view.getTag(R.id.watch_image_key))) view.setImageBitmap(bmp);
            });
        });
    }

    /** Downloads the next pictures ahead (the row's titles), without showing them. */
    static void prefetch(Context context, String size, String path) {
        if (path == null || path.isEmpty() || memory.get(size + path) != null) return;
        Context c = context.getApplicationContext();
        loader.execute(() -> {
            Bitmap b = get(c, size, path);
            if (b != null) memory.put(size + path, b);
        });
    }

    private static File dir(Context c) {
        File d = new File(c.getCacheDir(), "watch-img");
        if (!d.isDirectory()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    private static Bitmap get(Context c, String size, String path) {
        File f = new File(dir(c), size + "_" + path.replaceAll("[^A-Za-z0-9._-]", ""));
        if (!f.isFile() || f.length() == 0) {
            if (!download(WatchData.image(size, path), f)) return null;
            trim(c);
        } else {
            //noinspection ResultOfMethodCallIgnored
            f.setLastModified(System.currentTimeMillis());
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError e) {
            memory.evictAll();
            return null;
        }
    }

    private static boolean download(String url, File to) {
        File tmp = new File(to.getPath() + ".tmp");
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(15_000);
            h.setReadTimeout(20_000);
            if (h.getResponseCode() != 200) return false;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    total += n;
                    if (total > 3_000_000) return false;
                }
            }
            return tmp.renameTo(to);
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            if (h != null) h.disconnect();
            if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
        }
    }

    /** Over 40 MB: the files used least recently go first. */
    private static void trim(Context c) {
        File[] files = dir(c).listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_LIMIT) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= DISK_LIMIT * 3 / 4) break;
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
