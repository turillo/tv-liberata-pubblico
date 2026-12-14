package com.gathin.tvhome;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1.5.0, "Da guardare"'s tabs as plain Java (WatchTabsTest): which there are, in which order, when the seasonal ones
 * show, what TMDB is asked for each, which titles fit, and the Tutto / Film / Serie choice of the Menu key.
 * Per te, Film and Serie are made on the TV from the main list (WatchFilter); every other tab has its own list from
 * TMDB (WatchStore.refreshTab), downloaded the first time it is opened and then at most once a day (the rankings once a
 * week). Every tab shows only titles in the subscription of the services switched on (with_watch_providers, then
 * WatchFilter.passes), without "Non mi interessa" and "Gia' visto".
 */
final class WatchTabs {

    static final int FOR_YOU = WatchFilter.FOR_YOU, MOVIES = WatchFilter.MOVIES, SERIES = WatchFilter.SERIES,
            NEW = 3, BEST_YEAR = 4, BEST_LAST_YEAR = 5, BEST_EVER = 6, AWARDS = 7, MINI = 8, GEMS = 9, SHORT = 10,
            ITALIAN = 11, ANIME = 12, FAMILY = 13, CHRISTMAS = 14, HORROR = 15;

    /** The default order. */
    static final int[] ALL = {FOR_YOU, MOVIES, SERIES, NEW, BEST_YEAR, BEST_LAST_YEAR, BEST_EVER, AWARDS, MINI, GEMS,
            SHORT, ITALIAN, ANIME, FAMILY, CHRISTMAS, HORROR};

    /** The Menu key's choice in a tab. */
    static final int KIND_ALL = 0, KIND_MOVIES = 1, KIND_SERIES = 2;

    static final long DAY = WatchData.DAY, WEEK = 7 * DAY;
    /** At most this many titles of each kind kept per tab (Film or Serie alone can fill the 30). */
    static final int PER_KIND = 30;
    /** The christmas keyword on TMDB (checked: 207317 "christmas"). */
    static final int KEYWORD_CHRISTMAS = 207317;

    private WatchTabs() {
    }

    static boolean known(int tab) {
        for (int t : ALL) if (t == tab) return true;
        return false;
    }

    /** Made from TMDB lists of its own (not from the main list). */
    static boolean remote(int tab) {
        return tab >= NEW && known(tab);
    }

    static boolean seasonal(int tab) {
        return tab == CHRISTMAS || tab == HORROR;
    }

    /** "Film di Natale" from 1 December to 6 January, "Horror" in October; the others always. */
    static boolean inSeason(int tab, LocalDate d) {
        if (tab == CHRISTMAS) return d.getMonthValue() == 12 || (d.getMonthValue() == 1 && d.getDayOfMonth() <= 6);
        if (tab == HORROR) return d.getMonthValue() == 10;
        return true;
    }

    /** The rankings change slowly: once a week. The others at most once a day. */
    static long every(int tab) {
        return tab == BEST_YEAR || tab == BEST_LAST_YEAR || tab == BEST_EVER || tab == AWARDS || tab == GEMS ? WEEK : DAY;
    }

    /**
     * A tab's list must be asked again: never made, old, made for other services, a "best of the year" made in another
     * year (January changes the year at once), or a clock that went back.
     */
    static boolean due(int tab, long madeAt, String madeFor, String providers, int madeYear, LocalDate today, long now) {
        if (madeAt <= 0 || madeAt > now || now - madeAt >= every(tab)) return true;
        if (!providers.equals(madeFor)) return true;
        return (tab == BEST_YEAR || tab == BEST_LAST_YEAR) && madeYear != today.getYear();
    }

    /** The Menu key works in every tab but Film and Serie (they are one kind already). */
    static boolean hasKinds(int tab) {
        return tab != MOVIES && tab != SERIES;
    }

    /** Tutto, then Film, then Serie, then Tutto again. */
    static int nextKind(int kind) {
        return (kind + 1) % 3;
    }

    static boolean kindFits(int kind, WatchTitle t) {
        return kind == KIND_ALL || (kind == KIND_MOVIES) != t.tv;
    }

    // ---- order and switches -----------------------------------------------------------------------------

    /** The saved order ("3,4,1,...") read leniently: unknown or repeated ids dropped, missing ones added in place. */
    static List<Integer> order(String saved) {
        Set<Integer> out = new LinkedHashSet<>();
        if (saved != null) {
            for (String p : saved.split(",")) {
                try {
                    int t = Integer.parseInt(p.trim());
                    if (known(t) && t != FOR_YOU) out.add(t);
                } catch (NumberFormatException ignored) {
                    // not a tab
                }
            }
        }
        // A tab the saved order does not know yet (a newer app) goes after the one before it in the default order.
        List<Integer> list = new ArrayList<>(out);
        for (int i = 0; i < ALL.length; i++) {
            int t = ALL[i];
            if (t == FOR_YOU || list.contains(t)) continue;
            int after = -1;
            for (int k = i - 1; k >= 0 && after < 0; k--) after = list.indexOf(ALL[k]);
            list.add(after + 1, t);
        }
        return list;
    }

    static String save(List<Integer> order) {
        StringBuilder b = new StringBuilder();
        for (int t : order) {
            if (t == FOR_YOU) continue;
            if (b.length() > 0) b.append(',');
            b.append(t);
        }
        return b.toString();
    }

    /** Settings' Su / Giu': {@code tab} one place earlier ({@code delta} -1) or later (+1); Per te never moves. */
    static String move(String saved, int tab, int delta) {
        List<Integer> list = order(saved);
        int i = list.indexOf(tab), j = i + delta;
        if (i < 0 || j < 0 || j >= list.size()) return save(list);
        list.set(i, list.get(j));
        list.set(j, tab);
        return save(list);
    }

    /** The tabs on Home today: Per te first, then the saved order without the switched-off and out-of-season ones. */
    static List<Integer> shown(String saved, Collection<Integer> off, LocalDate today) {
        List<Integer> out = new ArrayList<>();
        out.add(FOR_YOU);
        for (int t : order(saved)) {
            if (off.contains(t) || !inSeason(t, today)) continue;
            out.add(t);
        }
        return out;
    }

    // ---- what TMDB is asked -------------------------------------------------------------------------------

    /** One TMDB list request of a tab. */
    static final class Query {
        final String url;
        final boolean tv;

        Query(String url, boolean tv) {
            this.url = url;
            this.tv = tv;
        }
    }

    /**
     * The requests of a remote tab ({@code providers}: "8|119|...", the services on). AWARDS has none here: its ids
     * come from premiati.json. Two pages a kind where both kinds are wanted, three where only one is.
     */
    static List<Query> queries(int tab, LocalDate today, String providers) {
        List<Query> q = new ArrayList<>();
        int year = today.getYear(), month = today.getMonthValue();
        switch (tab) {
            case NEW:
                // Films out in the last 3 months by date; series with an episode in the last 2 months.
                add(q, false, 2, "&primary_release_date.gte=" + today.minusMonths(3) + "&primary_release_date.lte=" + today
                        + "&sort_by=primary_release_date.desc&vote_count.gte=5");
                add(q, true, 2, "&air_date.gte=" + today.minusMonths(2) + "&air_date.lte=" + today
                        + "&sort_by=popularity.desc&vote_count.gte=5");
                break;
            case BEST_YEAR:
                // The year so far: the minimum of votes grows with the months (300 films / 150 series by December).
                add(q, false, 2, "&primary_release_year=" + year + "&vote_count.gte=" + Math.max(50, 25 * month)
                        + "&sort_by=vote_average.desc");
                add(q, true, 2, "&first_air_date_year=" + year + "&vote_count.gte=" + Math.max(25, 12 * month + 6)
                        + "&sort_by=vote_average.desc");
                break;
            case BEST_LAST_YEAR:
                add(q, false, 2, "&primary_release_year=" + (year - 1) + "&vote_count.gte=300&sort_by=vote_average.desc");
                add(q, true, 2, "&first_air_date_year=" + (year - 1) + "&vote_count.gte=150&sort_by=vote_average.desc");
                break;
            case BEST_EVER:
                add(q, false, 2, "&vote_count.gte=5000&sort_by=vote_average.desc");
                add(q, true, 2, "&vote_count.gte=2000&sort_by=vote_average.desc");
                break;
            case MINI:
                // TMDB's type 2 = Miniseries; one season and at most 10 episodes are checked on the details (fits).
                add(q, true, 3, "&with_type=2&vote_average.gte=7&vote_count.gte=100&sort_by=vote_average.desc");
                break;
            case GEMS:
                add(q, false, 2, "&vote_average.gte=7.5&vote_count.gte=150&vote_count.lte=1500&sort_by=vote_average.desc");
                add(q, true, 2, "&vote_average.gte=7.5&vote_count.gte=50&vote_count.lte=400&sort_by=vote_average.desc");
                break;
            case SHORT:
                add(q, false, 3, "&with_runtime.gte=60&with_runtime.lte=99&vote_average.gte=6.8&vote_count.gte=300"
                        + "&sort_by=popularity.desc");
                break;
            case ITALIAN:
                add(q, false, 2, "&with_origin_country=IT&vote_count.gte=20&sort_by=popularity.desc");
                add(q, true, 2, "&with_origin_country=IT&vote_count.gte=10&sort_by=popularity.desc");
                break;
            case ANIME:
                add(q, false, 2, "&with_genres=16&with_origin_country=JP&vote_count.gte=20&sort_by=popularity.desc");
                add(q, true, 2, "&with_genres=16&with_origin_country=JP&vote_count.gte=20&sort_by=popularity.desc");
                break;
            case FAMILY:
                add(q, false, 2, "&with_genres=10751&vote_count.gte=100&sort_by=popularity.desc");
                add(q, true, 2, "&with_genres=10751%7C10762&vote_count.gte=20&sort_by=popularity.desc");
                break;
            case CHRISTMAS:
                add(q, false, 2, "&with_keywords=" + KEYWORD_CHRISTMAS + "&vote_count.gte=20&sort_by=popularity.desc");
                add(q, true, 1, "&with_keywords=" + KEYWORD_CHRISTMAS + "&vote_count.gte=5&sort_by=popularity.desc");
                break;
            case HORROR:
                add(q, false, 3, "&with_genres=27&vote_count.gte=200&sort_by=popularity.desc");
                break;
            default:
                break;
        }
        List<Query> out = new ArrayList<>();
        for (Query x : q) out.add(new Query(x.url + "&with_watch_providers=" + providers.replace("|", "%7C"), x.tv));
        return out;
    }

    private static void add(List<Query> q, boolean tv, int pages, String params) {
        for (int p = 1; p <= pages; p++) {
            q.add(new Query(WatchData.TMDB + "/discover/" + (tv ? "tv" : "movie") + "?language=it-IT&watch_region=IT"
                    + "&with_watch_monetization_types=flatrate&include_adult=false&page=" + p + params, tv));
        }
    }

    /** premiati.json ({"film":[ids],"serie":[ids]}) as candidates in its order, films and series alternating. */
    static List<WatchTitle> awards(String json) {
        Object o = MiniJson.parse(json);
        List<WatchTitle> films = new ArrayList<>(), series = new ArrayList<>();
        ids(MiniJson.list(o, "film"), false, films);
        ids(MiniJson.list(o, "serie"), true, series);
        return interleave(films, series);
    }

    private static void ids(List<?> l, boolean tv, List<WatchTitle> into) {
        if (l == null) return;
        Set<Integer> seen = new LinkedHashSet<>();
        for (Object v : l) {
            if (!(v instanceof Number)) continue;
            int id = ((Number) v).intValue();
            if (id <= 0 || !seen.add(id)) continue;
            WatchTitle t = new WatchTitle();
            t.id = id;
            t.tv = tv;
            into.add(t);
        }
    }

    // ---- which titles, in which order -----------------------------------------------------------------------

    /** Beyond the services: the checks the details answer (a miniseries' length, a short film, for everyone, anime). */
    static boolean fits(int tab, WatchTitle t) {
        switch (tab) {
            case MINI:
                return t.tv && t.length == 1 && t.episodes > 0 && t.episodes <= 10;
            case SHORT:
                return !t.tv && t.length > 0 && t.length < 100;
            case FAMILY:
                return WatchFilter.forEveryone(t);
            case ANIME:
                return t.genres.isEmpty() || t.genres.contains(16);
            default:
                return true;
        }
    }

    /** Films and series one each, in their own orders. */
    static List<WatchTitle> interleave(List<WatchTitle> films, List<WatchTitle> series) {
        List<WatchTitle> out = new ArrayList<>();
        for (int i = 0; i < Math.max(films.size(), series.size()); i++) {
            if (i < films.size()) out.add(films.get(i));
            if (i < series.size()) out.add(series.get(i));
        }
        return out;
    }

    /** The tab's stored order: "Appena arrivati" newest first (date), the others as TMDB ranked them. */
    static List<WatchTitle> sort(int tab, List<WatchTitle> list) {
        List<WatchTitle> out = new ArrayList<>(list);
        if (tab == NEW) out.sort(Comparator.comparing((WatchTitle t) -> t.date).reversed());
        return out;
    }

    /**
     * The row of a remote tab: its titles that pass the owner's choices (services on, not hidden or seen, genres,
     * family mode) and the tab's own check, of the kind the Menu key chose, at most {@code c.count}.
     */
    static List<WatchTitle> row(int tab, List<WatchTitle> stored, WatchFilter.Choice c, int kind) {
        List<WatchTitle> out = new ArrayList<>();
        for (WatchTitle t : stored) {
            if (out.size() >= Math.max(1, c.count)) break;
            if (!kindFits(kind, t) || !fits(tab, t) || !WatchFilter.passes(t, c)) continue;
            out.add(t);
        }
        return out;
    }

    /** Per te with the Menu key's kind: the main list narrowed first, so Film alone can still fill the row. */
    static List<WatchTitle> narrow(List<WatchTitle> all, int kind) {
        if (kind == KIND_ALL) return all;
        List<WatchTitle> out = new ArrayList<>();
        for (WatchTitle t : all) if (kindFits(kind, t)) out.add(t);
        return out;
    }

    /** Which candidates to keep after their details: in order, at most PER_KIND of each kind that can ever show. */
    static List<WatchTitle> keep(int tab, List<WatchTitle> detailed) {
        List<WatchTitle> out = new ArrayList<>();
        int films = 0, series = 0;
        for (WatchTitle t : detailed) {
            if (t.detailsAt <= 0 || t.title.isEmpty() || WatchServices.of(t.flatrate).isEmpty() || !fits(tab, t)) continue;
            if (t.tv ? series >= PER_KIND : films >= PER_KIND) continue;
            out.add(t);
            if (t.tv) series++;
            else films++;
        }
        return out;
    }

    /** Whether enough are kept already (the details of the rest are not needed). */
    static boolean enough(List<WatchTitle> kept, boolean wantsFilms, boolean wantsSeries) {
        int films = 0, series = 0;
        for (WatchTitle t : kept) {
            if (t.tv) series++;
            else films++;
        }
        return (!wantsFilms || films >= PER_KIND) && (!wantsSeries || series >= PER_KIND);
    }

    /** Keys to look a title up in a map of the stored ones. */
    static List<WatchTitle> byKeys(List<String> keys, Map<String, WatchTitle> pool) {
        List<WatchTitle> out = new ArrayList<>();
        for (String k : keys) {
            WatchTitle t = pool.get(k);
            if (t != null) out.add(t);
        }
        return out;
    }
}
