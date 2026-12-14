package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 1.4.0, one film or series of "Da guardare", as TMDB describes it for Italy, with MDBList's ratings. Stored on the TV
 * only (files/watch/list.json), written and read here with MiniJson, so the format is tested on the JVM.
 */
final class WatchTitle {

    int id;
    boolean tv;
    String title = "", overview = "", year = "", cert = "", backdrop = "", poster = "", trailer = "", imdb = "";
    /** Minutes for a film, seasons for a series (0: unknown). */
    int length;
    /** 1.5.0: a series' episodes (0: unknown or a film); the date it came out or last aired ("2026-11-20"; "" unknown). */
    int episodes;
    String date = "";
    final List<Integer> genres = new ArrayList<>();
    final List<String> genreNames = new ArrayList<>();
    /** TMDB provider ids in Italy: in the subscription, and to rent or buy. */
    final List<Integer> flatrate = new ArrayList<>(), rent = new ArrayList<>();
    double popularity;
    /** Where it came from: the week's trends, the recent releases, or "like this one" (the TV's own likes). */
    boolean trending, recent, recommended;
    /** Ratings: Rotten Tomatoes critics and audience (%), IMDb (0-10), TMDB (%); -1 = not known. */
    int rtCritic = -1, rtAudience = -1, tmdbScore = -1;
    double imdbScore = -1;
    /** When TMDB's details and MDBList's ratings were last read (ms). */
    long detailsAt, ratingsAt;

    /** "tv:1399", "movie:550": the key of likes, hidden and seen titles. */
    String key() {
        return key(tv, id);
    }

    static String key(boolean tv, int id) {
        return (tv ? "tv:" : "movie:") + id;
    }

    boolean hasRatings() {
        return rtCritic >= 0 || rtAudience >= 0 || imdbScore >= 0 || tmdbScore >= 0;
    }

    /** "2 h 04", "3 stagioni", "1 stagione" or "" (Italian: the row is for Italian services). */
    String lengthText() {
        if (length <= 0) return "";
        if (tv) return length == 1 ? "1 stagione" : length + " stagioni";
        int h = length / 60, m = length % 60;
        if (h == 0) return m + " min";
        return String.format(Locale.ROOT, "%d h %02d", h, m);
    }

    // ---- storage --------------------------------------------------------------------------------------

    String toJson() {
        StringBuilder b = new StringBuilder("{");
        num(b, "id", id);
        b.append(",\"tv\":").append(tv);
        str(b, "title", title);
        str(b, "overview", overview);
        str(b, "year", year);
        str(b, "cert", cert);
        str(b, "backdrop", backdrop);
        str(b, "poster", poster);
        str(b, "trailer", trailer);
        str(b, "imdb", imdb);
        num(b, "length", length);
        num(b, "episodes", episodes);
        str(b, "date", date);
        ints(b, "genres", genres);
        b.append(",\"genreNames\":[");
        for (int i = 0; i < genreNames.size(); i++) {
            if (i > 0) b.append(',');
            quote(b, genreNames.get(i));
        }
        b.append(']');
        ints(b, "flatrate", flatrate);
        ints(b, "rent", rent);
        b.append(",\"popularity\":").append(popularity);
        b.append(",\"trending\":").append(trending);
        b.append(",\"recent\":").append(recent);
        b.append(",\"recommended\":").append(recommended);
        num(b, "rtCritic", rtCritic);
        num(b, "rtAudience", rtAudience);
        num(b, "tmdbScore", tmdbScore);
        b.append(",\"imdbScore\":").append(imdbScore);
        b.append(",\"detailsAt\":").append(detailsAt);
        b.append(",\"ratingsAt\":").append(ratingsAt);
        return b.append('}').toString();
    }

    static WatchTitle fromJson(Object o) {
        if (!(o instanceof Map)) return null;
        WatchTitle t = new WatchTitle();
        t.id = (int) MiniJson.number(o, "id", 0);
        if (t.id <= 0) return null;
        t.tv = Boolean.TRUE.equals(((Map<?, ?>) o).get("tv"));
        t.title = nz(MiniJson.str(o, "title"));
        t.overview = nz(MiniJson.str(o, "overview"));
        t.year = nz(MiniJson.str(o, "year"));
        t.cert = nz(MiniJson.str(o, "cert"));
        t.backdrop = nz(MiniJson.str(o, "backdrop"));
        t.poster = nz(MiniJson.str(o, "poster"));
        t.trailer = nz(MiniJson.str(o, "trailer"));
        t.imdb = nz(MiniJson.str(o, "imdb"));
        t.length = (int) MiniJson.number(o, "length", 0);
        t.episodes = (int) MiniJson.number(o, "episodes", 0);
        t.date = nz(MiniJson.str(o, "date"));
        readInts(MiniJson.list(o, "genres"), t.genres);
        List<?> names = MiniJson.list(o, "genreNames");
        if (names != null) for (Object n : names) if (n instanceof String) t.genreNames.add((String) n);
        readInts(MiniJson.list(o, "flatrate"), t.flatrate);
        readInts(MiniJson.list(o, "rent"), t.rent);
        t.popularity = MiniJson.number(o, "popularity", 0);
        t.trending = Boolean.TRUE.equals(((Map<?, ?>) o).get("trending"));
        t.recent = Boolean.TRUE.equals(((Map<?, ?>) o).get("recent"));
        t.recommended = Boolean.TRUE.equals(((Map<?, ?>) o).get("recommended"));
        t.rtCritic = (int) MiniJson.number(o, "rtCritic", -1);
        t.rtAudience = (int) MiniJson.number(o, "rtAudience", -1);
        t.tmdbScore = (int) MiniJson.number(o, "tmdbScore", -1);
        t.imdbScore = MiniJson.number(o, "imdbScore", -1);
        t.detailsAt = (long) MiniJson.number(o, "detailsAt", 0);
        t.ratingsAt = (long) MiniJson.number(o, "ratingsAt", 0);
        return t;
    }

    static String listToJson(List<WatchTitle> list) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) b.append(",\n");
            b.append(list.get(i).toJson());
        }
        return b.append(']').toString();
    }

    static List<WatchTitle> listFromJson(String text) {
        List<WatchTitle> out = new ArrayList<>();
        Object o = MiniJson.parse(text);
        if (!(o instanceof List)) return out;
        for (Object e : (List<?>) o) {
            WatchTitle t = fromJson(e);
            if (t != null) out.add(t);
        }
        return out;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static void readInts(List<?> l, List<Integer> into) {
        if (l == null) return;
        for (Object v : l) if (v instanceof Double) into.add(((Double) v).intValue());
    }

    private static void num(StringBuilder b, String k, long v) {
        if (b.length() > 1) b.append(',');
        b.append('"').append(k).append("\":").append(v);
    }

    private static void str(StringBuilder b, String k, String v) {
        b.append(",\"").append(k).append("\":");
        quote(b, v);
    }

    private static void ints(StringBuilder b, String k, List<Integer> v) {
        b.append(",\"").append(k).append("\":[");
        for (int i = 0; i < v.size(); i++) {
            if (i > 0) b.append(',');
            b.append(v.get(i));
        }
        b.append(']');
    }

    static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (ch < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    else b.append(ch);
            }
        }
        b.append('"');
    }
}
