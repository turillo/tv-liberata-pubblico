package com.gathin.tvhome;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 1.4.0, "Da guardare": what is read from TMDB and MDBList, and how it is read. Only parsing and planning here, in
 * plain Java so the JVM tests cover them; the downloads are in WatchStore.
 *
 * TMDB (it-IT, Italy): the week's trends (films and series), recent popular releases in the subscription of a known
 * service (films of the last 12 months, series with new episodes in the last 3 months), "like this one" for the liked
 * titles, then each title's details: Italian title and plot, year, genres, length, classification, images, trailer,
 * IMDb id and where it is in Italy (watch/providers, data by JustWatch). MDBList: Rotten Tomatoes critics and audience,
 * IMDb and TMDB ratings, in batches (one request each, whatever the number of titles), at most once a day per title.
 */
final class WatchData {

    static final String TMDB = "https://api.themoviedb.org/3";
    static final long DAY = 24L * 3600 * 1000;
    /** The list every 6 hours; a title's details and ratings at most once a day. */
    static final long LIST_EVERY = 6L * 3600 * 1000, DETAILS_EVERY = DAY, RATINGS_EVERY = DAY;
    /**
     * At most this many titles kept (and detailed) per refresh: 1.4.2's row holds up to 30 a tab, picked from the 90 most
     * popular that pass the filters, so about 75 films and 75 series (merge keeps the two halves even).
     */
    static final int MAX_TITLES = 150;
    /** discover's pages per refresh: recent (last months) and popular (any year), 20 titles a page. */
    static final int RECENT_PAGES = 2, POPULAR_PAGES = 3;
    /** MDBList's batches: up to 200 ids each. */
    static final int BATCH = 200;

    private WatchData() {
    }

    // ---- TMDB addresses ---------------------------------------------------------------------------------

    static String trending(boolean tv) {
        return TMDB + "/trending/" + (tv ? "tv" : "movie") + "/week?language=it-IT";
    }

    static String recent(boolean tv, LocalDate today) {
        return recent(tv, today, 1, WatchServices.providerFilter());
    }

    /** {@code providers}: "8|119|..." (WatchServices.providerFilter), the services the owner keeps on. */
    static String recent(boolean tv, LocalDate today, int page, String providers) {
        String common = "?language=it-IT&watch_region=IT&with_watch_monetization_types=flatrate&sort_by=popularity.desc"
                + "&page=" + page + "&with_watch_providers=" + providers.replace("|", "%7C");
        if (tv) return TMDB + "/discover/tv" + common + "&air_date.gte=" + today.minusMonths(3);
        return TMDB + "/discover/movie" + common + "&region=IT&primary_release_date.gte=" + today.minusMonths(12)
                + "&primary_release_date.lte=" + today;
    }

    /** The most popular titles in Italy included in the table's services, any year. */
    static String popular(boolean tv, int page) {
        return popular(tv, page, WatchServices.providerFilter());
    }

    static String popular(boolean tv, int page, String providers) {
        return TMDB + "/discover/" + (tv ? "tv" : "movie") + "?language=it-IT&watch_region=IT"
                + "&with_watch_monetization_types=flatrate&sort_by=popularity.desc&page=" + page
                + "&with_watch_providers=" + providers.replace("|", "%7C");
    }

    static String recommendations(boolean tv, int id) {
        return TMDB + "/" + (tv ? "tv" : "movie") + "/" + id + "/recommendations?language=it-IT";
    }

    static String details(boolean tv, int id) {
        return TMDB + "/" + (tv ? "tv" : "movie") + "/" + id + "?language=it-IT&include_video_language=it,en"
                + "&append_to_response=watch/providers,videos,external_ids," + (tv ? "content_ratings" : "release_dates");
    }

    static String image(String size, String path) {
        return path == null || path.isEmpty() ? "" : "https://image.tmdb.org/t/p/" + size + path;
    }

    // ---- TMDB replies -----------------------------------------------------------------------------------

    /** A list reply (trending, discover, recommendations): the titles' ids and popularity, as new WatchTitles. */
    static List<WatchTitle> candidates(String json, boolean tv) {
        List<WatchTitle> out = new ArrayList<>();
        List<?> results = MiniJson.list(MiniJson.parse(json), "results");
        if (results == null) return out;
        for (Object r : results) {
            int id = (int) MiniJson.number(r, "id", 0);
            if (id <= 0) continue;
            String media = MiniJson.str(r, "media_type");
            if (media != null && !media.equals(tv ? "tv" : "movie")) continue;
            if (Boolean.TRUE.equals(r instanceof Map ? ((Map<?, ?>) r).get("adult") : null)) continue;
            WatchTitle t = new WatchTitle();
            t.id = id;
            t.tv = tv;
            t.popularity = MiniJson.number(r, "popularity", 0);
            t.title = nz(MiniJson.str(r, tv ? "name" : "title"));
            out.add(t);
        }
        return out;
    }

    /** Fills {@code t} from its details reply; false when the reply is not one. */
    static boolean applyDetails(WatchTitle t, String json, long now) {
        Object o = MiniJson.parse(json);
        if (!(o instanceof Map) || MiniJson.number(o, "id", 0) != t.id) return false;
        t.title = nz(MiniJson.str(o, t.tv ? "name" : "title"));
        t.overview = nz(MiniJson.str(o, "overview")).trim();
        String date = nz(MiniJson.str(o, t.tv ? "first_air_date" : "release_date"));
        t.year = date.length() >= 4 ? date.substring(0, 4) : "";
        t.length = (int) MiniJson.number(o, t.tv ? "number_of_seasons" : "runtime", 0);
        t.episodes = t.tv ? (int) MiniJson.number(o, "number_of_episodes", 0) : 0;
        String last = t.tv ? nz(MiniJson.str(o, "last_air_date")) : "";
        t.date = last.isEmpty() ? date : last;
        t.backdrop = nz(MiniJson.str(o, "backdrop_path"));
        t.poster = nz(MiniJson.str(o, "poster_path"));
        double vote = MiniJson.number(o, "vote_average", 0);
        if (vote > 0 && t.tmdbScore < 0) t.tmdbScore = (int) Math.round(vote * 10);
        double pop = MiniJson.number(o, "popularity", -1);
        if (pop >= 0) t.popularity = pop;
        t.genres.clear();
        t.genreNames.clear();
        List<?> genres = MiniJson.list(o, "genres");
        if (genres != null) {
            for (Object g : genres) {
                int gid = (int) MiniJson.number(g, "id", 0);
                if (gid <= 0) continue;
                t.genres.add(gid);
                t.genreNames.add(nz(MiniJson.str(g, "name")));
            }
        }
        String imdb = MiniJson.str(MiniJson.obj(o, "external_ids"), "imdb_id");
        if (imdb == null) imdb = MiniJson.str(o, "imdb_id");
        t.imdb = nz(imdb);
        // Where it is in Italy (JustWatch's data through TMDB).
        Map<?, ?> it = MiniJson.obj(MiniJson.obj(MiniJson.obj(o, "watch/providers"), "results"), "IT");
        t.flatrate.clear();
        t.rent.clear();
        providers(MiniJson.list(it, "flatrate"), t.flatrate);
        providers(MiniJson.list(it, "rent"), t.rent);
        providers(MiniJson.list(it, "buy"), t.rent);
        t.cert = t.tv ? tvRating(o) : movieRating(o);
        t.trailer = trailer(MiniJson.list(MiniJson.obj(o, "videos"), "results"));
        t.detailsAt = now;
        return true;
    }

    private static void providers(List<?> l, List<Integer> into) {
        if (l == null) return;
        for (Object p : l) {
            int id = (int) MiniJson.number(p, "provider_id", 0);
            if (id > 0 && !into.contains(id)) into.add(id);
        }
    }

    private static String movieRating(Object o) {
        List<?> results = MiniJson.list(MiniJson.obj(o, "release_dates"), "results");
        if (results == null) return "";
        for (Object r : results) {
            if (!"IT".equals(MiniJson.str(r, "iso_3166_1"))) continue;
            List<?> dates = MiniJson.list(r, "release_dates");
            if (dates == null) continue;
            for (Object d : dates) {
                String c = nz(MiniJson.str(d, "certification")).trim();
                if (!c.isEmpty()) return c;
            }
        }
        return "";
    }

    private static String tvRating(Object o) {
        List<?> results = MiniJson.list(MiniJson.obj(o, "content_ratings"), "results");
        if (results == null) return "";
        for (Object r : results) {
            if ("IT".equals(MiniJson.str(r, "iso_3166_1"))) return nz(MiniJson.str(r, "rating")).trim();
        }
        return "";
    }

    /** The YouTube trailer: Italian first, then English; a Trailer before a Teaser, an official one before others. */
    static String trailer(List<?> videos) {
        if (videos == null) return "";
        String best = "";
        int bestScore = -1;
        for (Object v : videos) {
            if (!"YouTube".equals(MiniJson.str(v, "site"))) continue;
            String key = MiniJson.str(v, "key");
            if (key == null || key.isEmpty()) continue;
            String type = nz(MiniJson.str(v, "type"));
            if (!type.equals("Trailer") && !type.equals("Teaser")) continue;
            String lang = nz(MiniJson.str(v, "iso_639_1"));
            int score = (lang.equals("it") ? 8 : lang.equals("en") ? 4 : 0) + (type.equals("Trailer") ? 2 : 0)
                    + (Boolean.TRUE.equals(v instanceof Map ? ((Map<?, ?>) v).get("official") : null) ? 1 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = key;
            }
        }
        return best;
    }

    /**
     * The candidates merged into one list: one entry per title, its flags (trending, recent, recommended) joined,
     * the highest popularity kept, recommendations first in the list so they survive the cut to {@code max}.
     */
    static List<WatchTitle> merge(List<WatchTitle> recommended, List<WatchTitle> trending, List<WatchTitle> recent, int max) {
        Map<String, WatchTitle> out = new LinkedHashMap<>();
        add(out, recommended, 2);
        add(out, trending, 0);
        add(out, recent, 1);
        List<WatchTitle> l = new ArrayList<>(out.values());
        // The ones already known to be in a subscription in Italy (liked-alike, discover's) before the world's trends
        // that may be in none: the cap keeps the useful ones.
        java.util.Collections.sort(l, (a, b) -> Integer.compare(rank(a), rank(b)));
        if (l.size() <= max) return l;
        // 1.4.2: films and series share the cut evenly (Film and Serie both want 30), the spare room goes in order.
        List<WatchTitle> cut = new ArrayList<>(), rest = new ArrayList<>();
        int films = 0, series = 0, half = max / 2;
        for (WatchTitle t : l) {
            if (t.tv ? series < max - half : films < half) {
                cut.add(t);
                if (t.tv) series++;
                else films++;
            } else {
                rest.add(t);
            }
        }
        for (WatchTitle t : rest) {
            if (cut.size() >= max) break;
            cut.add(t);
        }
        java.util.Collections.sort(cut, (a, b) -> Integer.compare(rank(a), rank(b)));
        return cut;
    }

    private static int rank(WatchTitle t) {
        return t.recommended ? 0 : t.recent ? 1 : 2;
    }

    private static void add(Map<String, WatchTitle> into, List<WatchTitle> list, int flag) {
        for (WatchTitle t : list) {
            WatchTitle have = into.get(t.key());
            if (have == null) {
                into.put(t.key(), t);
                have = t;
            } else {
                have.popularity = Math.max(have.popularity, t.popularity);
            }
            if (flag == 0) have.trending = true;
            else if (flag == 1) have.recent = true;
            else have.recommended = true;
        }
    }

    /** The previous list's details and ratings for the titles still there (fewer calls), when recent enough. */
    static void reuse(List<WatchTitle> fresh, Collection<WatchTitle> old, long now) {
        Map<String, WatchTitle> byKey = new LinkedHashMap<>();
        for (WatchTitle t : old) byKey.put(t.key(), t);
        for (WatchTitle t : fresh) {
            WatchTitle o = byKey.get(t.key());
            if (o == null) continue;
            if (now - o.detailsAt < DETAILS_EVERY && o.detailsAt <= now) {
                double pop = t.popularity;
                boolean tr = t.trending, re = t.recent, rc = t.recommended;
                copyDetails(o, t);
                t.popularity = Math.max(pop, 0);
                t.trending = tr;
                t.recent = re;
                t.recommended = rc;
            }
            t.rtCritic = o.rtCritic;
            t.rtAudience = o.rtAudience;
            t.imdbScore = o.imdbScore;
            if (o.tmdbScore >= 0) t.tmdbScore = o.tmdbScore;
            t.ratingsAt = o.ratingsAt;
        }
    }

    private static void copyDetails(WatchTitle from, WatchTitle to) {
        to.title = from.title;
        to.overview = from.overview;
        to.year = from.year;
        to.cert = from.cert;
        to.backdrop = from.backdrop;
        to.poster = from.poster;
        to.trailer = from.trailer;
        to.imdb = from.imdb;
        to.length = from.length;
        to.episodes = from.episodes;
        to.date = from.date;
        to.genres.clear();
        to.genres.addAll(from.genres);
        to.genreNames.clear();
        to.genreNames.addAll(from.genreNames);
        to.flatrate.clear();
        to.flatrate.addAll(from.flatrate);
        to.rent.clear();
        to.rent.addAll(from.rent);
        to.detailsAt = from.detailsAt;
    }

    static boolean needsDetails(WatchTitle t, long now) {
        return t.detailsAt <= 0 || now - t.detailsAt >= DETAILS_EVERY || t.detailsAt > now;
    }

    // ---- MDBList ----------------------------------------------------------------------------------------

    /** The ids to ask MDBList for: titles with details whose ratings are older than a day, in batches of 200. */
    static List<List<Integer>> ratingBatches(List<WatchTitle> titles, boolean tv, long now) {
        List<List<Integer>> out = new ArrayList<>();
        List<Integer> cur = new ArrayList<>();
        for (WatchTitle t : titles) {
            if (t.tv != tv || t.detailsAt <= 0) continue;
            if (t.ratingsAt > 0 && t.ratingsAt <= now && now - t.ratingsAt < RATINGS_EVERY) continue;
            cur.add(t.id);
            if (cur.size() == BATCH) {
                out.add(cur);
                cur = new ArrayList<>();
            }
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }

    static String ratingBody(List<Integer> ids) {
        StringBuilder b = new StringBuilder("{\"ids\":[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) b.append(',');
            b.append(ids.get(i));
        }
        return b.append("]}").toString();
    }

    /**
     * MDBList's batch reply onto the titles: Rotten Tomatoes ("tomatoes", critics), Popcornmeter ("popcorn",
     * audience), IMDb, TMDB. Every asked id is marked as read now, also when MDBList does not know it (so it is not
     * asked again today); returns how many titles got at least one rating.
     */
    static int applyRatings(List<WatchTitle> titles, boolean tv, List<Integer> asked, String json, long now) {
        Object o = MiniJson.parse(json);
        if (!(o instanceof List)) return -1;
        Map<Integer, WatchTitle> byId = new LinkedHashMap<>();
        for (WatchTitle t : titles) if (t.tv == tv) byId.put(t.id, t);
        int got = 0;
        for (Object item : (List<?>) o) {
            int id = (int) MiniJson.number(MiniJson.obj(item, "ids"), "tmdb", 0);
            WatchTitle t = byId.get(id);
            if (t == null) continue;
            List<?> ratings = MiniJson.list(item, "ratings");
            if (ratings == null) continue;
            boolean any = false;
            for (Object r : ratings) {
                String src = nz(MiniJson.str(r, "source"));
                double v = MiniJson.number(r, "value", -1);
                if (v < 0) continue;
                switch (src) {
                    case "tomatoes": t.rtCritic = (int) Math.round(v); any = true; break;
                    case "popcorn": t.rtAudience = (int) Math.round(v); any = true; break;
                    case "imdb": if (v > 0) { t.imdbScore = v; any = true; } break;
                    case "tmdb": if (v > 0) { t.tmdbScore = (int) Math.round(v); any = true; } break;
                    default: break;
                }
            }
            if (any) got++;
        }
        for (int id : asked) {
            WatchTitle t = byId.get(id);
            if (t != null) t.ratingsAt = now;
        }
        return got;
    }

    /** "8.8" for IMDb. */
    static String imdbText(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
