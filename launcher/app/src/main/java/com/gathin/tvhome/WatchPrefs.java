package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * 1.4.0, "Da guardare"'s choices, on this TV only (SharedPreferences "watch"): never sent anywhere, the cartolina
 * included. Services and genres are stored as what is switched OFF, so a new service or genre starts on.
 */
final class WatchPrefs {

    private static final String FILE = "watch";
    /** 1.4.2: how many titles the row holds ("Titoli nella riga"); how many are on screen at once comes from the room. */
    static final int[] COUNTS = {6, 12, 20, 30};
    static final int DEFAULT_COUNT = 30;

    private WatchPrefs() {
    }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The keys are built in (BuildConfig): without them the row never shows and nothing is downloaded. */
    static boolean keysPresent() {
        return present(BuildConfig.TMDB_TOKEN);
    }

    /** A usable key: not empty, not blank. */
    static boolean present(String key) {
        return key != null && !key.trim().isEmpty();
    }

    static boolean on(Context c) {
        return p(c).getBoolean("on", true);
    }

    static void setOn(Context c, boolean on) {
        p(c).edit().putBoolean("on", on).apply();
    }

    static boolean family(Context c) {
        return p(c).getBoolean("family", false);
    }

    static void setFamily(Context c, boolean on) {
        p(c).edit().putBoolean("family", on).apply();
    }

    /** A new key: 1.4.0's "count" (4 to 6) was what the screen showed, not the row's length. */
    static int count(Context c) {
        return validCount(p(c).getInt("rowCount", DEFAULT_COUNT));
    }

    static void setCount(Context c, int n) {
        p(c).edit().putInt("rowCount", validCount(n)).apply();
    }

    // ---- 1.5.0: the tabs ---------------------------------------------------------------------------------

    /** The tabs' order (WatchTabs.order), "" = the default. */
    static String tabOrder(Context c) {
        return p(c).getString("tabOrder", "");
    }

    static void setTabOrder(Context c, String order) {
        p(c).edit().putString("tabOrder", order).apply();
    }

    /** The switched-off tabs (Per te cannot be). */
    static Set<Integer> offTabs(Context c) {
        Set<Integer> out = new java.util.HashSet<>();
        for (String s : set(c, "offTabs")) {
            try {
                out.add(Integer.parseInt(s));
            } catch (NumberFormatException ignored) {
                // not a tab
            }
        }
        out.remove(WatchTabs.FOR_YOU);
        return out;
    }

    static void toggleTab(Context c, int tab) {
        if (tab == WatchTabs.FOR_YOU) return;
        String k = String.valueOf(tab);
        if (set(c, "offTabs").contains(k)) remove(c, "offTabs", k);
        else add(c, "offTabs", k);
    }

    /** The Menu key's choice in a tab (WatchTabs.KIND_*), remembered per tab. */
    static int kind(Context c, int tab) {
        if (!WatchTabs.hasKinds(tab)) return WatchTabs.KIND_ALL;
        int k = p(c).getInt("kind" + tab, WatchTabs.KIND_ALL);
        return k < 0 || k > 2 ? WatchTabs.KIND_ALL : k;
    }

    static void setKind(Context c, int tab, int kind) {
        p(c).edit().putInt("kind" + tab, kind).apply();
    }

    static int validCount(int n) {
        for (int k : COUNTS) if (k == n) return n;
        return DEFAULT_COUNT;
    }

    /** The tab the row was left on (WatchFilter.FOR_YOU, MOVIES, SERIES). */
    static Set<String> set(Context c, String name) {
        return new HashSet<>(p(c).getStringSet(name, new HashSet<>()));
    }

    static void put(Context c, String name, Set<String> values) {
        p(c).edit().putStringSet(name, new HashSet<>(values)).apply();
    }

    static void add(Context c, String name, String value) {
        Set<String> s = set(c, name);
        if (s.add(value)) put(c, name, s);
    }

    static void remove(Context c, String name, String value) {
        Set<String> s = set(c, name);
        if (s.remove(value)) put(c, name, s);
    }

    static final String ON_SERVICES = "onServices", OFF_SERVICES = "offServices", OFF_GENRES = "offGenres", LIKED = "liked", HIDDEN = "hidden",
            SEEN = "seen";

    /**
     * 1.4.2: the services the owner keeps on, app or not (titles show for an IPTV too). Switched off stays off,
     * switched on stays on; a service never touched is on when its app is installed. 1.4.0's choices (off only) stay.
     */
    static Set<String> services(Context c, Collection<String> installed) {
        return services(installed, set(c, ON_SERVICES), set(c, OFF_SERVICES));
    }

    static Set<String> services(Collection<String> installed, Set<String> on, Set<String> off) {
        Set<String> out = new HashSet<>();
        for (WatchServices.Service s : WatchServices.selectable()) {
            if (off.contains(s.key)) continue;
            if (on.contains(s.key) || installed.contains(s.key)) out.add(s.key);
        }
        return out;
    }

    /** A press on a service's chip: on becomes off and the other way round, remembered either way. */
    static void toggleService(Context c, String key, Collection<String> installed) {
        boolean wasOn = services(c, installed).contains(key);
        Set<String> on = set(c, ON_SERVICES), off = set(c, OFF_SERVICES);
        if (wasOn) {
            on.remove(key);
            off.add(key);
        } else {
            off.remove(key);
            on.add(key);
        }
        p(c).edit().putStringSet(ON_SERVICES, on).putStringSet(OFF_SERVICES, off).apply();
    }

    static Set<Integer> offGenres(Context c) {
        Set<Integer> out = new HashSet<>();
        for (String g : set(c, OFF_GENRES)) {
            try {
                out.add(Integer.parseInt(g));
            } catch (NumberFormatException ignored) {
                // not a genre id
            }
        }
        return out;
    }

    /** Adds a title to Mi piace, Non mi interessa or Gia' visto, keeping its name for the "Titoli nascosti" list. */
    static void mark(Context c, String name, WatchTitle t) {
        add(c, name, t.key());
        p(c).edit().putString("n_" + t.key(), t.title).apply();
    }

    /** The name a hidden or seen title had ("" if not kept). */
    static String nameOf(Context c, String key) {
        return p(c).getString("n_" + key, "");
    }

    /** Everything WatchFilter needs, as it is now. */
    static WatchFilter.Choice choice(Context c, Collection<String> installedServices, long seed) {
        WatchFilter.Choice ch = new WatchFilter.Choice();
        ch.services = services(c, installedServices);
        ch.offGenres = offGenres(c);
        ch.family = family(c);
        ch.hidden = set(c, HIDDEN);
        ch.seen = set(c, SEEN);
        ch.liked = set(c, LIKED);
        ch.count = count(c);
        ch.seed = seed;
        return ch;
    }
}
