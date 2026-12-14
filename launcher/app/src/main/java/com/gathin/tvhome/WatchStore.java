package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 1.4.0, "Da guardare"'s list on the TV (files/watch/list.json) and its refresh: the list every 6 hours, ratings once a
 * day per title, one background thread, started when Home comes to the front and the list is old. Without the keys,
 * or with the row off, nothing is downloaded. Errors and an exhausted MDBList quota keep what is there (titles without
 * ratings simply show none). Nothing about the owner's taste leaves the TV: "like this one" asks TMDB for the
 * recommendations of a public title id, the same request for anyone. Logs never carry a key or an address with one.
 */
final class WatchStore {

    private static final String TAG = "TvHome.Watch";
    /** How the list is made: a new app that makes it another way makes it again at once (2: Italy's popular too). */
    private static final int LIST_FORMAT = 3;   // 3: 1.4.2, more pages, the services on
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "watch");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final AtomicBoolean running = new AtomicBoolean();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();
    private static List<WatchTitle> cache;
    private static Runnable onChange;

    private WatchStore() {
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "watch");
        if (!d.isDirectory()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    private static SharedPreferences meta(Context c) {
        return c.getSharedPreferences("watch_meta", Context.MODE_PRIVATE);
    }

    /** When the list was last rebuilt (ms; 0 never). The row's order changes with it. */
    static long refreshedAt(Context c) {
        return meta(c).getLong("listAt", 0);
    }

    /** The stored titles (read once, then kept in memory; small: about 60 titles). */
    static List<WatchTitle> titles(Context c) {
        synchronized (LOCK) {
            if (cache == null) {
                try {
                    File f = new File(dir(c), "list.json");
                    cache = f.isFile() ? WatchTitle.listFromJson(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))
                            : new ArrayList<>();
                } catch (IOException | RuntimeException e) {
                    cache = new ArrayList<>();
                }
            }
            return Collections.unmodifiableList(new ArrayList<>(cache));
        }
    }

    static WatchTitle find(Context c, String key) {
        for (WatchTitle t : titles(c)) if (t.key().equals(key)) return t;
        return pool(c).get(key);   // 1.5.0: a title of another tab
    }

    private static void save(Context c, List<WatchTitle> list) throws IOException {
        File f = new File(dir(c), "list.json"), tmp = new File(dir(c), "list.json.tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(WatchTitle.listToJson(list).getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) throw new IOException("rename");
        synchronized (LOCK) {
            cache = new ArrayList<>(list);
        }
    }

    /** Home's row listens here: called on the main thread when the list changed. */
    static void setOnChange(Runnable r) {
        onChange = r;
    }

    /** Starts a refresh when the list (6 h) or some ratings (1 day) are due; does nothing while one runs. */
    static void refreshIfDue(Context context) {
        if (!WatchPrefs.keysPresent() || !WatchPrefs.on(context)) return;
        Context c = context.getApplicationContext();
        long now = System.currentTimeMillis();
        long listAt = refreshedAt(c), ratingsAt = meta(c).getLong("ratingsAt", 0);
        long failedAt = meta(c).getLong("failedAt", 0);
        boolean listDue = listAt <= 0 || now - listAt >= WatchData.LIST_EVERY || listAt > now
                || meta(c).getInt("format", 0) != LIST_FORMAT;
        boolean ratingsDue = ratingsAt <= 0 || now - ratingsAt >= WatchData.RATINGS_EVERY || ratingsAt > now;
        // After a failure (offline, TMDB down), not again for 15 minutes.
        if (failedAt > 0 && now - failedAt < 15 * 60_000L && failedAt <= now) return;
        if (!listDue && !ratingsDue) return;
        Log.i(TAG, "refresh: list " + listDue + ", ratings " + ratingsDue);
        start(c, listDue);
    }

    /** Settings changed (likes, "Azzera"): the list is rebuilt now. */
    static void refreshNow(Context context) {
        if (!WatchPrefs.keysPresent() || !WatchPrefs.on(context)) return;
        start(context.getApplicationContext(), true);
    }

    private static void start(Context c, boolean list) {
        if (!running.compareAndSet(false, true)) return;
        worker.execute(() -> {
            boolean changed = false;
            try {
                changed = list ? rebuild(c) : rate(c, new ArrayList<>(titles(c)));
                meta(c).edit().remove("failedAt").apply();
            } catch (IOException | RuntimeException e) {
                meta(c).edit().putLong("failedAt", System.currentTimeMillis()).apply();
                Log.w(TAG, "Da guardare not refreshed: " + e.getClass().getSimpleName());
            } finally {
                running.set(false);
            }
            if (changed) {
                main.post(() -> {
                    Runnable r = onChange;
                    if (r != null) r.run();
                });
            }
        });
    }

    /** 1.4.2: discover asks for the services on (app or not); Settings makes the list again when they change. */
    static String providers(Context c) {
        return WatchServices.providerFilter(WatchPrefs.services(c, WatchServices.installed(WatchServices.installedPackages(c))));
    }

    /** The whole list again: candidates, details (reusing the last day's), then the ratings that are due. */
    private static boolean rebuild(Context c) throws IOException {
        long now = System.currentTimeMillis();
        LocalDate today = LocalDate.now();
        String providers = providers(c);
        List<WatchTitle> trending = new ArrayList<>(), recent = new ArrayList<>(), recommended = new ArrayList<>();
        trending.addAll(WatchData.candidates(tmdb(WatchData.trending(false)), false));
        trending.addAll(WatchData.candidates(tmdb(WatchData.trending(true)), true));
        // 1.4.2: enough for 30 a tab after the filters: 2 pages of recent and 3 of popular, films and series
        // (16 TMDB list requests per refresh, every 6 hours; a page that fails is skipped).
        for (boolean tv : new boolean[]{false, true}) {
            for (int page = 1; page <= WatchData.RECENT_PAGES; page++) {
                recent.addAll(optional(WatchData.recent(tv, today, page, providers), tv, page));
            }
            // Evergreen titles of the services: so the row is full even when the world's trends are elsewhere.
            for (int page = 1; page <= WatchData.POPULAR_PAGES; page++) {
                recent.addAll(optional(WatchData.popular(tv, page, providers), tv, page));
            }
        }
        // "Like this one": up to 4 liked titles, 6 recommendations each.
        List<String> liked = new ArrayList<>(WatchPrefs.set(c, WatchPrefs.LIKED));
        Collections.sort(liked);
        Collections.shuffle(liked, new java.util.Random(now / WatchData.DAY));
        for (String key : liked.subList(0, Math.min(4, liked.size()))) {
            boolean tv = key.startsWith("tv:");
            int id;
            try {
                id = Integer.parseInt(key.substring(key.indexOf(':') + 1));
            } catch (NumberFormatException e) {
                continue;
            }
            try {
                List<WatchTitle> rec = WatchData.candidates(tmdb(WatchData.recommendations(tv, id)), tv);
                recommended.addAll(rec.subList(0, Math.min(6, rec.size())));
            } catch (IOException e) {
                // one liked title without recommendations is not a failure
            }
        }
        List<WatchTitle> fresh = WatchData.merge(recommended, trending, recent, WatchData.MAX_TITLES);
        WatchData.reuse(fresh, titles(c), now);
        Set<String> hidden = WatchPrefs.set(c, WatchPrefs.HIDDEN);
        hidden.addAll(WatchPrefs.set(c, WatchPrefs.SEEN));
        List<WatchTitle> kept = new ArrayList<>();
        for (WatchTitle t : fresh) {
            if (hidden.contains(t.key())) continue;   // never downloaded again
            if (WatchData.needsDetails(t, now)) {
                try {
                    if (!WatchData.applyDetails(t, tmdb(WatchData.details(t.tv, t.id)), now)) continue;
                } catch (IOException e) {
                    continue;
                }
            }
            // Only titles in the subscription of a service of the table: the others can never show.
            if (WatchServices.of(t.flatrate).isEmpty()) continue;
            kept.add(t);
        }
        if (kept.isEmpty() && !titles(c).isEmpty()) throw new IOException("empty");
        rateInto(c, kept, now);
        save(c, kept);
        meta(c).edit().putLong("listAt", now).putInt("format", LIST_FORMAT).putString("providers", providers).apply();
        int films = 0;
        for (WatchTitle t : kept) if (!t.tv) films++;
        Log.i(TAG, "list: " + fresh.size() + " candidates, " + kept.size() + " kept (" + films + " films, "
                + (kept.size() - films) + " series)");
        return true;
    }

    /** A discover page: the first one must answer (else the refresh failed), a later one may be missing. */
    private static List<WatchTitle> optional(String url, boolean tv, int page) throws IOException {
        try {
            return WatchData.candidates(tmdb(url), tv);
        } catch (IOException e) {
            if (page == 1) throw e;
            return new ArrayList<>();
        }
    }

    private static boolean rate(Context c, List<WatchTitle> list) throws IOException {
        long now = System.currentTimeMillis();
        boolean any = rateInto(c, list, now);
        if (any) save(c, list);
        // 1.5.0: the tabs' titles in the same daily round (one batch of up to 200 a kind).
        List<WatchTitle> pool = new ArrayList<>(pool(c).values());
        if (!pool.isEmpty() && rateInto(c, pool, now, false)) {
            savePool(c, pool);
            any = true;
        }
        return any;
    }

    /** MDBList's ratings for the titles that are due; a failure (quota, offline) keeps the old ones. */
    static boolean rateInto(Context c, List<WatchTitle> list, long now) {
        return rateInto(c, list, now, true);
    }

    /** {@code main}: the main list's daily round (it marks the day done); a tab's or the pool's does not. */
    static boolean rateInto(Context c, List<WatchTitle> list, long now, boolean main) {
        if (BuildConfig.MDBLIST_KEY.isEmpty()) return false;
        boolean any = false, failed = false;
        for (boolean tv : new boolean[]{false, true}) {
            for (List<Integer> batch : WatchData.ratingBatches(list, tv, now)) {
                try {
                    String reply = post("https://api.mdblist.com/tmdb/" + (tv ? "show" : "movie") + "?apikey="
                            + BuildConfig.MDBLIST_KEY, WatchData.ratingBody(batch));
                    if (WatchData.applyRatings(list, tv, batch, reply, now) >= 0) any = true;
                } catch (IOException e) {
                    failed = true;   // quota or network: what is there stays
                    Log.w(TAG, "ratings not read: " + e.getClass().getSimpleName());
                }
            }
        }
        if (!failed && main) meta(c).edit().putLong("ratingsAt", now).apply();
        return any;
    }

    // ---- 1.5.0: the tabs with their own list ---------------------------------------------------------------

    private static final Object POOL_LOCK = new Object();
    /** The tabs' titles with their details, shared by all tabs (files/watch/pool.json), read once. */
    private static java.util.Map<String, WatchTitle> poolCache;
    private static final Set<Integer> loading = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    static java.util.Map<String, WatchTitle> pool(Context c) {
        synchronized (POOL_LOCK) {
            if (poolCache == null) {
                poolCache = new java.util.LinkedHashMap<>();
                try {
                    File f = new File(dir(c), "pool.json");
                    if (f.isFile()) {
                        for (WatchTitle t : WatchTitle.listFromJson(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))) {
                            poolCache.put(t.key(), t);
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    poolCache.clear();
                }
            }
            return new java.util.LinkedHashMap<>(poolCache);
        }
    }

    private static void savePool(Context c, List<WatchTitle> list) throws IOException {
        writeAtomic(new File(dir(c), "pool.json"), WatchTitle.listToJson(list));
        synchronized (POOL_LOCK) {
            poolCache = new java.util.LinkedHashMap<>();
            for (WatchTitle t : list) poolCache.put(t.key(), t);
        }
    }

    private static void writeAtomic(File f, String text) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) throw new IOException("rename");
    }

    private static File tabFile(Context c, int tab) {
        return new File(dir(c), "tab-" + tab + ".json");
    }

    /** A tab's stored list: when, for which services and year, and the keys in order. */
    static final class TabList {
        long at;
        String providers = "";
        int year;
        final List<String> keys = new ArrayList<>();
    }

    static TabList tabList(Context c, int tab) {
        TabList l = new TabList();
        try {
            File f = tabFile(c, tab);
            if (!f.isFile()) return l;
            Object o = MiniJson.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            l.at = (long) MiniJson.number(o, "at", 0);
            String p = MiniJson.str(o, "providers");
            l.providers = p == null ? "" : p;
            l.year = (int) MiniJson.number(o, "year", 0);
            List<?> keys = MiniJson.list(o, "keys");
            if (keys != null) for (Object k : keys) if (k instanceof String) l.keys.add((String) k);
        } catch (IOException | RuntimeException ignored) {
            // no list yet
        }
        return l;
    }

    /** The stored titles of a remote tab, in its order (empty before its first download). */
    static List<WatchTitle> tabTitles(Context c, int tab) {
        return WatchTabs.byKeys(tabList(c, tab).keys, pool(c));
    }

    /** Never downloaded yet (the row says "Caricamento..." while it is). */
    static boolean tabMissing(Context c, int tab) {
        return !tabFile(c, tab).isFile();
    }

    static boolean tabLoading(int tab) {
        return loading.contains(tab);
    }

    /** Opened on Home: the tab's list is downloaded if it never was or is due (WatchTabs.due); one at a time. */
    static void refreshTabIfDue(Context context, int tab) {
        if (!WatchPrefs.keysPresent() || !WatchPrefs.on(context) || !WatchTabs.remote(tab)) return;
        Context c = context.getApplicationContext();
        if (loading.contains(tab)) return;
        long now = System.currentTimeMillis();
        long failedAt = meta(c).getLong("tabFailedAt" + tab, 0);
        if (failedAt > 0 && failedAt <= now && now - failedAt < 15 * 60_000L) return;
        worker.execute(() -> {
            if (!loading.add(tab)) return;
            boolean changed = false;
            try {
                TabList l = tabList(c, tab);
                String providers = providers(c);
                if (WatchTabs.due(tab, l.at, l.providers, providers, l.year, LocalDate.now(), System.currentTimeMillis())) {
                    changed = refreshTab(c, tab, providers);
                }
                meta(c).edit().remove("tabFailedAt" + tab).apply();
            } catch (IOException | RuntimeException e) {
                meta(c).edit().putLong("tabFailedAt" + tab, System.currentTimeMillis()).apply();
                Log.w(TAG, "tab " + tab + " not refreshed: " + e.getClass().getSimpleName());
                changed = true;   // the row stops saying "Caricamento..."
            } finally {
                loading.remove(tab);
            }
            if (changed) {
                main.post(() -> {
                    Runnable r = onChange;
                    if (r != null) r.run();
                });
            }
        });
        main.post(() -> {
            Runnable r = onChange;
            if (r != null && loading.contains(tab)) r.run();
        });
    }

    /** One tab: its candidates, their details (shared with the main list and the other tabs), ratings, saved. */
    private static boolean refreshTab(Context c, int tab, String providers) throws IOException {
        long now = System.currentTimeMillis();
        LocalDate today = LocalDate.now();
        List<WatchTitle> films = new ArrayList<>(), series = new ArrayList<>();
        boolean wantsFilms = tab == WatchTabs.AWARDS, wantsSeries = tab == WatchTabs.AWARDS;
        if (tab == WatchTabs.AWARDS) {
            for (WatchTitle t : WatchTabs.awards(awardsJson(c))) (t.tv ? series : films).add(t);
        } else {
            boolean first = true;
            for (WatchTabs.Query q : WatchTabs.queries(tab, today, providers)) {
                if (q.tv) wantsSeries = true;
                else wantsFilms = true;
                try {
                    (q.tv ? series : films).addAll(WatchData.candidates(tmdb(q.url), q.tv));
                } catch (IOException e) {
                    if (first) throw e;   // the first page must answer; a later one may be missing
                }
                first = false;
            }
        }
        List<WatchTitle> candidates = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (WatchTitle t : WatchTabs.interleave(films, series)) if (seen.add(t.key())) candidates.add(t);
        // Details already read today (main list or another tab) are reused, not asked again.
        List<WatchTitle> known = new ArrayList<>(pool(c).values());
        known.addAll(titles(c));
        WatchData.reuse(candidates, known, now);
        Set<String> hidden = WatchPrefs.set(c, WatchPrefs.HIDDEN);
        hidden.addAll(WatchPrefs.set(c, WatchPrefs.SEEN));
        List<WatchTitle> detailed = new ArrayList<>();
        int asked = 0;
        for (WatchTitle t : candidates) {
            if (hidden.contains(t.key())) continue;
            if (WatchTabs.enough(WatchTabs.keep(tab, detailed), wantsFilms, wantsSeries)) break;
            if (WatchData.needsDetails(t, now)) {
                try {
                    asked++;
                    if (!WatchData.applyDetails(t, tmdb(WatchData.details(t.tv, t.id)), now)) continue;
                } catch (IOException e) {
                    continue;
                }
            }
            detailed.add(t);
        }
        List<WatchTitle> kept = WatchTabs.sort(tab, WatchTabs.keep(tab, detailed));
        // Ratings now only for the titles that never had them; the others are renewed by the daily round (rate).
        List<WatchTitle> unrated = new ArrayList<>();
        for (WatchTitle t : kept) if (t.ratingsAt <= 0) unrated.add(t);
        if (!unrated.isEmpty()) rateInto(c, unrated, now, false);
        // The pool: these titles, plus the other tabs' (titles no tab lists any more are dropped).
        java.util.Map<String, WatchTitle> pool = pool(c);
        for (WatchTitle t : kept) pool.put(t.key(), t);
        Set<String> used = new java.util.HashSet<>();
        for (WatchTitle t : kept) used.add(t.key());
        for (int other : WatchTabs.ALL) if (other != tab && WatchTabs.remote(other)) used.addAll(tabList(c, other).keys);
        List<WatchTitle> keepPool = new ArrayList<>();
        for (WatchTitle t : pool.values()) if (used.contains(t.key())) keepPool.add(t);
        savePool(c, keepPool);
        StringBuilder b = new StringBuilder("{\"at\":").append(now).append(",\"year\":").append(today.getYear())
                .append(",\"providers\":\"").append(providers).append("\",\"keys\":[");
        for (int i = 0; i < kept.size(); i++) {
            if (i > 0) b.append(',');
            b.append('"').append(kept.get(i).key()).append('"');
        }
        writeAtomic(tabFile(c, tab), b.append("]}").toString());
        Log.i(TAG, "tab " + tab + ": " + candidates.size() + " candidates, " + asked + " details asked, " + kept.size() + " kept");
        return true;
    }

    /** premiati.json: the public repository's (the owner keeps it up to date), else the copy in the app. */
    private static String awardsJson(Context c) {
        try {
            String remote = get("https://raw.githubusercontent.com/" + BuildConfig.UPDATE_REPO + "/main/premiati.json");
            if (!WatchTabs.awards(remote).isEmpty()) return remote;
        } catch (IOException ignored) {
            // not published yet, or offline: the app's copy
        }
        try (InputStream in = c.getResources().openRawResource(R.raw.premiati)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return "{}";
        }
    }

    private static String get(String url) throws IOException {
        return read(open(url));
    }

    // ---- HTTP -------------------------------------------------------------------------------------------

    private static String tmdb(String url) throws IOException {
        HttpURLConnection h = open(url);
        h.setRequestProperty("Authorization", "Bearer " + BuildConfig.TMDB_TOKEN);
        h.setRequestProperty("Accept", "application/json");
        return read(h);
    }

    private static String post(String url, String body) throws IOException {
        HttpURLConnection h = open(url);
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream out = h.getOutputStream()) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
        return read(h);
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(20_000);
        // MDBList refuses clients without one.
        h.setRequestProperty("User-Agent", "TVLiberata/" + BuildConfig.VERSION_NAME);
        return h;
    }

    /** The body of a 200 reply; anything else is an IOException that carries the status only (never the address). */
    private static String read(HttpURLConnection h) throws IOException {
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    b.write(buf, 0, n);
                    if (b.size() > 4_000_000) throw new IOException("too big");
                }
                return new String(b.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            // HttpURLConnection's own messages can quote the address, and MDBList's carries the key.
            throw new IOException(e.getMessage() != null && e.getMessage().startsWith("HTTP ") ? e.getMessage()
                    : e.getClass().getSimpleName());
        } finally {
            h.disconnect();
        }
    }
}
