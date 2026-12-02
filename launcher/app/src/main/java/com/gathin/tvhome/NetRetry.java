package com.gathin.tvhome;

import android.content.Context;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TV Liberata 1.2.0: when TV Liberata cannot reach the internet (updates, wallpapers, catalogue, the Christmas
 * videos), it tries again every minute for a quarter of an hour instead of waiting for each download's own long
 * pause, and says so on Home. Seen on the Sony after a set-up: for some minutes after a boot nothing downloaded,
 * then everything came back by itself, hours later. GitHub stands for "the internet" (the updates' own check, which
 * records its result in Sistema, Servizi). Once it answers, the wallpapers and the Christmas videos are asked again
 * at once. Started at boot and from Home; only one run at a time. Nothing here throws.
 */
final class NetRetry {

    private static final String TAG = "TvHome.NetRetry";
    static final int TRIES = 15;
    static final long EVERY_MS = 60_000L;
    /** Home's note shows once a failure has lasted this long (a single blip says nothing). */
    static final long WARN_AFTER = 2 * 60_000L;
    private static final AtomicBoolean running = new AtomicBoolean();

    private NetRetry() {
    }

    /** The last check failed, and it has been failing for at least {@link #WARN_AFTER}. Plain Java, tested. */
    static boolean offline(long lastOk, long lastErr, long errSince, long now) {
        if (lastErr <= lastOk) return false;
        long since = errSince > 0 ? errSince : lastErr;
        return now - since >= WARN_AFTER;
    }

    static boolean offline(Context c) {
        ServiceStatus.Entry e = ServiceStatus.get(c, ServiceStatus.GITHUB);
        return offline(e.lastOk, e.lastErr, e.errSince, System.currentTimeMillis());
    }

    /** Whether the last check failed at all (then a retry run is worth starting). */
    static boolean lastFailed(Context c) {
        ServiceStatus.Entry e = ServiceStatus.get(c, ServiceStatus.GITHUB);
        return e.lastErr > e.lastOk;
    }

    /** After a boot (always) or from Home (when the last check failed): up to 15 tries, a minute apart. */
    static void start(Context context, boolean boot) {
        Context c = context.getApplicationContext();
        if (!boot && !lastFailed(c)) return;
        if (!running.compareAndSet(false, true)) return;
        new Thread(() -> {
            try {
                for (int i = 0; i < TRIES; i++) {
                    if (i > 0 || boot) Thread.sleep(i == 0 ? 20_000 : EVERY_MS);   // after a boot the Wi-Fi needs a moment
                    ServiceStatus.retry(c, ServiceStatus.GITHUB);
                    if (!lastFailed(c)) {
                        Log.i(TAG, "internet back after " + (i + 1) + " tries");
                        catchUp(c);
                        return;
                    }
                }
                Log.w(TAG, "still no internet after " + TRIES + " tries");
            } catch (InterruptedException ignored) {
                // stopped
            } catch (RuntimeException e) {
                Log.w(TAG, "retry: " + e);
            } finally {
                running.set(false);
            }
        }, "net-retry").start();
    }

    /** Internet is back: what waited for it, now. */
    private static void catchUp(Context c) {
        for (String id : new String[]{ServiceStatus.BING, ServiceStatus.WIKIMEDIA}) {
            ServiceStatus.Entry e = ServiceStatus.get(c, id);
            if (e.lastErr > e.lastOk) ServiceStatus.retry(c, id);
        }
        XmasVideos.tick(c, true);
    }
}
