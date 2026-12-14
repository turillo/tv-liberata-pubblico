package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 1.4.0: which titles the "Da guardare" row shows, from the stored list and the owner's choices. Plain Java, tested on
 * the JVM. A title shows when it is in the subscription of at least one service that is installed and kept on, is not
 * hidden ("Non mi interessa") or seen ("Gia' visto"), has at least one ticked genre, and passes the family mode. The
 * tabs: Film, Serie, and Per te (titles like the liked ones first, then the rest). Among the most popular, the order
 * changes at every refresh (the seed is the time of the list), so the row is not the same every day.
 */
final class WatchFilter {

    static final int FOR_YOU = 0, MOVIES = 1, SERIES = 2;

    /** The owner's choices, as WatchPrefs keeps them (plain fields, for the tests). */
    static final class Choice {
        Set<String> services = new HashSet<>();    // installed and switched on (WatchServices keys)
        Set<Integer> offGenres = new HashSet<>();  // unticked genres
        boolean family;
        Set<String> hidden = new HashSet<>(), seen = new HashSet<>(), liked = new HashSet<>();
        int count = 30;
        long seed;
    }

    /** Italian classification "for everyone": T (tutti); without one, only Animation and Family titles. */
    static boolean forEveryone(WatchTitle t) {
        String c = t.cert == null ? "" : t.cert.trim().toUpperCase(java.util.Locale.ROOT);
        if (!c.isEmpty()) return c.equals("T") || c.equals("TUTTI") || c.equals("0") || c.equals("0+");
        return t.genres.contains(16) || t.genres.contains(10751) || t.genres.contains(10762);
    }

    /** The services of this title the owner can watch now (installed and on), in the table's order. */
    static List<WatchServices.Service> included(WatchTitle t, Collection<String> services) {
        List<WatchServices.Service> out = new ArrayList<>();
        for (WatchServices.Service s : WatchServices.of(t.flatrate)) if (services.contains(s.key)) out.add(s);
        return out;
    }

    /** 1.4.2, the page's "Apri in" buttons: the services on that include the title AND have their app here. */
    static List<String[]> openable(WatchTitle t, Collection<String> services, Collection<String> installedPackages) {
        List<String[]> out = new ArrayList<>();
        for (WatchServices.Service s : included(t, services)) {
            String pkg = WatchServices.installedPackage(s, installedPackages);
            if (pkg != null) out.add(new String[]{s.key, pkg});
        }
        return out;
    }

    static boolean passes(WatchTitle t, Choice c) {
        if (t.title.isEmpty()) return false;
        String k = t.key();
        if (c.hidden.contains(k) || c.seen.contains(k)) return false;
        if (included(t, c.services).isEmpty()) return false;
        if (c.family && !forEveryone(t)) return false;
        if (!c.offGenres.isEmpty() && !t.genres.isEmpty()) {
            boolean any = false;
            for (int g : t.genres) if (!c.offGenres.contains(g)) { any = true; break; }
            if (!any) return false;
        }
        return true;
    }

    /** The row for {@code tab}: {@code c.count} titles (fewer when there are not enough). */
    static List<WatchTitle> row(List<WatchTitle> all, int tab, Choice c) {
        List<WatchTitle> ok = new ArrayList<>();
        for (WatchTitle t : all) {
            if (!passes(t, c)) continue;
            if (tab == MOVIES && t.tv) continue;
            if (tab == SERIES && !t.tv) continue;
            ok.add(t);
        }
        int n = Math.max(1, c.count);
        if (tab == FOR_YOU) {
            // Like the liked ones first (their own popularity order, shuffled among the first ones), then the trends.
            List<WatchTitle> rec = new ArrayList<>(), rest = new ArrayList<>();
            for (WatchTitle t : ok) (t.recommended ? rec : rest).add(t);
            List<WatchTitle> out = new ArrayList<>(pick(rec, Math.min(rec.size(), (n + 1) / 2), c.seed));
            Set<String> taken = new HashSet<>();
            for (WatchTitle t : out) taken.add(t.key());
            for (WatchTitle t : pick(rest, n, c.seed + 1)) {
                if (out.size() >= n) break;
                if (taken.add(t.key())) out.add(t);
            }
            return out;
        }
        return pick(ok, n, c.seed);
    }

    /** The {@code n} to show: from the 3n most popular, in an order that changes with {@code seed}. */
    static List<WatchTitle> pick(List<WatchTitle> list, int n, long seed) {
        List<WatchTitle> sorted = new ArrayList<>(list);
        sorted.sort(Comparator.comparingDouble((WatchTitle t) -> -t.popularity).thenComparingInt(t -> t.id));
        List<WatchTitle> pool = new ArrayList<>(sorted.subList(0, Math.min(sorted.size(), n * 3)));
        Collections.shuffle(pool, new Random(seed));
        return new ArrayList<>(pool.subList(0, Math.min(pool.size(), n)));
    }

    private WatchFilter() {
    }
}
