package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** 1.4.0, "Da guardare": filters, services, storage, TMDB and MDBList replies, the daily ratings rule. */
public class WatchTest {

    private static final long NOW = 1_796_000_000_000L;

    private static WatchTitle title(int id, boolean tv, double popularity, Integer... flatrate) {
        WatchTitle t = new WatchTitle();
        t.id = id;
        t.tv = tv;
        t.title = (tv ? "Serie " : "Film ") + id;
        t.popularity = popularity;
        t.flatrate.addAll(Arrays.asList(flatrate));
        t.genres.add(18);
        t.detailsAt = NOW - 1000;
        return t;
    }

    private static WatchFilter.Choice choice(String... services) {
        WatchFilter.Choice c = new WatchFilter.Choice();
        c.services = new HashSet<>(Arrays.asList(services));
        c.count = 5;
        c.seed = 1;
        return c;
    }

    // ---- services ---------------------------------------------------------------------------------------

    @Test
    public void providersMapToServicesAndApps() {
        assertEquals("netflix", WatchServices.byProvider(8).key);
        assertEquals("prime", WatchServices.byProvider(119).key);
        assertNull("Amazon Channels are extra subscriptions", WatchServices.byProvider(582));
        assertNull("stores are not subscriptions", WatchServices.byProvider(2));
        assertEquals(Arrays.asList("netflix", "prime"),
                keys(WatchServices.of(Arrays.asList(119, 8, 9))));
        List<String> installed = WatchServices.installed(Arrays.asList("com.netflix.ninja", "com.amazon.firebat", "x.y"));
        assertEquals(Arrays.asList("netflix", "prime"), installed);
        assertEquals("com.amazon.amazonvideo.livingroom", WatchServices.installedPackage(WatchServices.byKey("prime"),
                Arrays.asList("com.amazon.amazonvideo.livingroom")));
        assertTrue(WatchServices.providerFilter().startsWith("8|1796|119"));
        assertTrue("DAZN has no TMDB provider", WatchServices.byKey("dazn").providers.isEmpty());
    }

    private static List<String> keys(List<WatchServices.Service> l) {
        List<String> out = new ArrayList<>();
        for (WatchServices.Service s : l) out.add(s.key);
        return out;
    }

    // ---- filter -----------------------------------------------------------------------------------------

    @Test
    public void onlyTitlesIncludedInAServiceThatIsOn() {
        List<WatchTitle> all = Arrays.asList(title(1, false, 50, 8), title(2, false, 40, 337), title(3, true, 30, 8, 119));
        List<WatchTitle> row = WatchFilter.row(all, WatchFilter.FOR_YOU, choice("netflix"));
        assertEquals(new HashSet<>(Arrays.asList(1, 3)), ids(row));
        assertTrue(WatchFilter.row(all, WatchFilter.FOR_YOU, choice()).isEmpty());
        assertEquals(Collections.singleton(3), ids(WatchFilter.row(all, WatchFilter.SERIES, choice("netflix", "prime"))));
        assertEquals(new HashSet<>(Arrays.asList(1, 2)), ids(WatchFilter.row(all, WatchFilter.MOVIES, choice("netflix", "disney"))));
    }

    @Test
    public void hiddenSeenGenresAndFamily() {
        WatchTitle a = title(1, false, 50, 8), b = title(2, false, 40, 8), c = title(3, false, 30, 8), d = title(4, false, 20, 8);
        b.genres.clear();
        b.genres.add(27);   // horror
        c.cert = "T";
        d.genres.clear();
        d.genres.add(16);   // animation, no classification
        List<WatchTitle> all = Arrays.asList(a, b, c, d);
        WatchFilter.Choice ch = choice("netflix");
        ch.hidden.add(a.key());
        assertFalse(ids(WatchFilter.row(all, WatchFilter.MOVIES, ch)).contains(1));
        ch.hidden.clear();
        ch.seen.add(a.key());
        assertFalse(ids(WatchFilter.row(all, WatchFilter.MOVIES, ch)).contains(1));
        ch.seen.clear();
        ch.offGenres.add(27);
        assertFalse("every genre of the title off", ids(WatchFilter.row(all, WatchFilter.MOVIES, ch)).contains(2));
        b.genres.add(18);
        assertTrue("one of its genres still on", ids(WatchFilter.row(all, WatchFilter.MOVIES, ch)).contains(2));
        ch.offGenres.clear();
        ch.family = true;
        assertEquals(new HashSet<>(Arrays.asList(3, 4)), ids(WatchFilter.row(all, WatchFilter.MOVIES, ch)));
        WatchTitle adult = title(5, false, 1, 8);
        adult.cert = "VM18";
        assertFalse(WatchFilter.forEveryone(adult));
    }

    @Test
    public void countAndOrderChangeWithTheRefresh() {
        List<WatchTitle> all = new ArrayList<>();
        for (int i = 1; i <= 30; i++) all.add(title(i, i % 2 == 0, 100 - i, 8));
        WatchFilter.Choice ch = choice("netflix");
        for (int n = 4; n <= 6; n++) {
            ch.count = n;
            assertEquals(n, WatchFilter.row(all, WatchFilter.FOR_YOU, ch).size());
        }
        ch.count = 5;
        List<WatchTitle> one = WatchFilter.row(all, WatchFilter.FOR_YOU, ch);
        assertEquals(one, WatchFilter.row(all, WatchFilter.FOR_YOU, ch));   // same refresh, same row
        boolean differs = false;
        for (long seed = 2; seed < 12 && !differs; seed++) {
            ch.seed = seed;
            differs = !WatchFilter.row(all, WatchFilter.FOR_YOU, ch).equals(one);
        }
        assertTrue(differs);
        // only among the most popular: never the 30th
        for (long seed = 0; seed < 20; seed++) {
            ch.seed = seed;
            for (WatchTitle t : WatchFilter.row(all, WatchFilter.FOR_YOU, ch)) assertTrue(t.id <= 15);
        }
    }

    @Test
    public void forYouPutsTheLikedOnesFirst() {
        List<WatchTitle> all = new ArrayList<>();
        for (int i = 1; i <= 10; i++) all.add(title(i, false, 100 - i, 8));
        WatchTitle rec = title(99, true, 1, 8);
        rec.recommended = true;
        all.add(rec);
        List<WatchTitle> row = WatchFilter.row(all, WatchFilter.FOR_YOU, choice("netflix"));
        assertEquals(99, row.get(0).id);
        assertEquals(5, row.size());
    }

    private static java.util.Set<Integer> ids(List<WatchTitle> l) {
        java.util.Set<Integer> out = new HashSet<>();
        for (WatchTitle t : l) out.add(t.id);
        return out;
    }

    // ---- storage ----------------------------------------------------------------------------------------

    @Test
    public void storedListRoundTrips() {
        WatchTitle t = title(550, false, 61.5, 8, 119);
        t.title = "Fight Club \"1999\" \\ è";
        t.overview = "Riga uno\nriga due";
        t.genreNames.add("Dramma");
        t.rent.add(2);
        t.rtCritic = 79;
        t.rtAudience = 96;
        t.imdbScore = 8.8;
        t.tmdbScore = 84;
        t.recommended = true;
        t.cert = "VM14";
        List<WatchTitle> back = WatchTitle.listFromJson(WatchTitle.listToJson(Arrays.asList(t, title(2, true, 1, 8))));
        assertEquals(2, back.size());
        WatchTitle r = back.get(0);
        assertEquals(t.title, r.title);
        assertEquals(t.overview, r.overview);
        assertEquals(Arrays.asList(8, 119), r.flatrate);
        assertEquals(Collections.singletonList(2), r.rent);
        assertEquals(79, r.rtCritic);
        assertEquals(8.8, r.imdbScore, 1e-9);
        assertTrue(r.recommended);
        assertEquals("movie:550", r.key());
        assertTrue(back.get(1).tv);
        assertTrue(WatchTitle.listFromJson("not json").isEmpty());
        assertTrue(WatchTitle.listFromJson(null).isEmpty());
    }

    @Test
    public void lengthText() {
        WatchTitle f = title(1, false, 1);
        f.length = 124;
        assertEquals("2 h 04", f.lengthText());
        WatchTitle s = title(2, true, 1);
        s.length = 1;
        assertEquals("1 stagione", s.lengthText());
        s.length = 3;
        assertEquals("3 stagioni", s.lengthText());
    }

    // ---- TMDB -------------------------------------------------------------------------------------------

    @Test
    public void detailsReply() {
        String json = "{\"id\":550,\"title\":\"Fight Club\",\"overview\":\" Un uomo... \",\"release_date\":\"1999-10-15\","
                + "\"runtime\":139,\"backdrop_path\":\"/b.jpg\",\"poster_path\":\"/p.jpg\",\"vote_average\":8.4,"
                + "\"popularity\":61.2,\"genres\":[{\"id\":18,\"name\":\"Dramma\"}],\"imdb_id\":\"tt0137523\","
                + "\"watch/providers\":{\"results\":{\"IT\":{\"flatrate\":[{\"provider_id\":8}],\"rent\":[{\"provider_id\":2}],"
                + "\"buy\":[{\"provider_id\":2},{\"provider_id\":35}]},\"US\":{\"flatrate\":[{\"provider_id\":9}]}}},"
                + "\"release_dates\":{\"results\":[{\"iso_3166_1\":\"US\",\"release_dates\":[{\"certification\":\"R\"}]},"
                + "{\"iso_3166_1\":\"IT\",\"release_dates\":[{\"certification\":\"\"},{\"certification\":\"VM14\"}]}]},"
                + "\"videos\":{\"results\":[{\"site\":\"YouTube\",\"type\":\"Trailer\",\"iso_639_1\":\"en\",\"key\":\"EN1\"},"
                + "{\"site\":\"YouTube\",\"type\":\"Teaser\",\"iso_639_1\":\"it\",\"key\":\"IT1\"},"
                + "{\"site\":\"Vimeo\",\"type\":\"Trailer\",\"iso_639_1\":\"it\",\"key\":\"V\"}]}}";
        WatchTitle t = new WatchTitle();
        t.id = 550;
        assertTrue(WatchData.applyDetails(t, json, NOW));
        assertEquals("Fight Club", t.title);
        assertEquals("Un uomo...", t.overview);
        assertEquals("1999", t.year);
        assertEquals(139, t.length);
        assertEquals(84, t.tmdbScore);
        assertEquals(Collections.singletonList(8), t.flatrate);
        assertEquals(Arrays.asList(2, 35), t.rent);
        assertEquals("VM14", t.cert);
        assertEquals("IT1", t.trailer);   // Italian first, even a teaser
        assertEquals("tt0137523", t.imdb);
        assertEquals(NOW, t.detailsAt);
        WatchTitle other = new WatchTitle();
        other.id = 1;
        assertFalse("another title's reply", WatchData.applyDetails(other, json, NOW));
        assertFalse(WatchData.applyDetails(other, "{", NOW));
    }

    @Test
    public void seriesDetailsAndCandidates() {
        String json = "{\"id\":1399,\"name\":\"Il Trono di Spade\",\"first_air_date\":\"2011-04-17\",\"number_of_seasons\":8,"
                + "\"content_ratings\":{\"results\":[{\"iso_3166_1\":\"IT\",\"rating\":\"VM14\"}]},"
                + "\"external_ids\":{\"imdb_id\":\"tt0944947\"}}";
        WatchTitle t = new WatchTitle();
        t.id = 1399;
        t.tv = true;
        assertTrue(WatchData.applyDetails(t, json, NOW));
        assertEquals("Il Trono di Spade", t.title);
        assertEquals("8 stagioni", t.lengthText());
        assertEquals("VM14", t.cert);
        assertEquals("tt0944947", t.imdb);
        List<WatchTitle> c = WatchData.candidates("{\"results\":[{\"id\":1,\"media_type\":\"tv\",\"name\":\"A\",\"popularity\":9},"
                + "{\"id\":2,\"media_type\":\"movie\"},{\"id\":3,\"adult\":true},{\"id\":0}]}", true);
        assertEquals(1, c.size());
        assertEquals("A", c.get(0).title);
        assertTrue(WatchData.candidates("oops", false).isEmpty());
    }

    @Test
    public void addresses() {
        String recent = WatchData.recent(false, LocalDate.of(2026, 12, 9));
        assertTrue(recent.contains("primary_release_date.gte=2025-12-09"));
        assertTrue(recent.contains("watch_region=IT"));
        assertTrue(recent.contains("with_watch_monetization_types=flatrate"));
        assertTrue(WatchData.recent(true, LocalDate.of(2026, 12, 9)).contains("air_date.gte=2026-09-09"));
        assertTrue(WatchData.details(true, 5).contains("content_ratings"));
        assertTrue(WatchData.details(false, 5).contains("release_dates"));
        assertEquals("https://image.tmdb.org/t/p/w780/x.jpg", WatchData.image("w780", "/x.jpg"));
        assertEquals("", WatchData.image("w780", ""));
    }

    @Test
    public void mergeAndReuse() {
        WatchTitle a = title(1, false, 10), b = title(1, false, 30), c = title(2, true, 5), r = title(3, false, 1);
        List<WatchTitle> m = WatchData.merge(Collections.singletonList(r), Arrays.asList(a, c), Collections.singletonList(b), 60);
        assertEquals(3, m.size());
        assertEquals(3, m.get(0).id);   // recommendations first
        assertTrue(m.get(0).recommended);
        WatchTitle one = m.get(1);
        assertTrue(one.trending && one.recent);
        assertEquals(30, one.popularity, 0);
        assertEquals(2, WatchData.merge(Collections.singletonList(r), Arrays.asList(a, c), Collections.emptyList(), 2).size());

        WatchTitle old = title(1, false, 7, 8);
        old.title = "Vecchio";
        old.rtCritic = 90;
        old.ratingsAt = NOW - 1000;
        WatchTitle fresh = title(1, false, 40);
        fresh.detailsAt = 0;
        fresh.trending = true;
        WatchData.reuse(Collections.singletonList(fresh), Collections.singletonList(old), NOW);
        assertEquals("Vecchio", fresh.title);
        assertEquals(Collections.singletonList(8), fresh.flatrate);
        assertEquals(90, fresh.rtCritic);
        assertTrue(fresh.trending);
        assertFalse(WatchData.needsDetails(fresh, NOW));
        old.detailsAt = NOW - WatchData.DAY - 1;
        WatchTitle fresh2 = title(1, false, 40);
        fresh2.detailsAt = 0;
        WatchData.reuse(Collections.singletonList(fresh2), Collections.singletonList(old), NOW);
        assertTrue("details older than a day are read again", WatchData.needsDetails(fresh2, NOW));
        assertEquals("ratings are kept anyway", 90, fresh2.rtCritic);
    }

    // ---- MDBList ----------------------------------------------------------------------------------------

    @Test
    public void ratingsAtMostOnceADayInBatches() {
        List<WatchTitle> l = new ArrayList<>();
        for (int i = 1; i <= 450; i++) l.add(title(i, false, 1, 8));
        WatchTitle series = title(9999, true, 1, 8);
        l.add(series);
        List<List<Integer>> b = WatchData.ratingBatches(l, false, NOW);
        assertEquals(3, b.size());
        assertEquals(200, b.get(0).size());
        assertEquals(50, b.get(2).size());
        assertEquals(1, WatchData.ratingBatches(l, true, NOW).size());
        for (WatchTitle t : l) t.ratingsAt = NOW - 3600_000;
        assertTrue("read an hour ago: not again", WatchData.ratingBatches(l, false, NOW).isEmpty());
        l.get(0).ratingsAt = NOW - WatchData.DAY;
        assertEquals(Collections.singletonList(1), WatchData.ratingBatches(l, false, NOW).get(0));
        WatchTitle noDetails = title(5000, false, 1, 8);
        noDetails.detailsAt = 0;
        assertTrue(WatchData.ratingBatches(Collections.singletonList(noDetails), false, NOW).isEmpty());
        assertEquals("{\"ids\":[1,2]}", WatchData.ratingBody(Arrays.asList(1, 2)));
    }

    @Test
    public void ratingsReply() {
        WatchTitle a = title(550, false, 1, 8), b = title(551, false, 1, 8);
        b.rtCritic = 50;
        List<WatchTitle> l = Arrays.asList(a, b);
        String json = "[{\"ids\":{\"tmdb\":550,\"imdb\":\"tt0137523\"},\"ratings\":[{\"source\":\"imdb\",\"value\":8.8},"
                + "{\"source\":\"tomatoes\",\"value\":81},{\"source\":\"popcorn\",\"value\":96},{\"source\":\"tmdb\",\"value\":84},"
                + "{\"source\":\"letterboxd\",\"value\":null}]}]";
        assertEquals(1, WatchData.applyRatings(l, false, Arrays.asList(550, 551), json, NOW));
        assertEquals(81, a.rtCritic);
        assertEquals(96, a.rtAudience);
        assertEquals(8.8, a.imdbScore, 1e-9);
        assertEquals(84, a.tmdbScore);
        assertEquals(NOW, a.ratingsAt);
        assertEquals("not in the reply: marked read, old rating kept", NOW, b.ratingsAt);
        assertEquals(50, b.rtCritic);
        // quota over or an error page: nothing changes
        WatchTitle c = title(552, false, 1, 8);
        c.rtCritic = 70;
        assertEquals(-1, WatchData.applyRatings(Collections.singletonList(c), false, Collections.singletonList(552),
                "{\"error\":\"API Limit Reached!\"}", NOW));
        assertEquals(70, c.rtCritic);
        assertEquals(0, c.ratingsAt);
        assertEquals("8.8", WatchData.imdbText(8.8));
    }

    @Test
    public void noKeyNoRow() {
        assertFalse(WatchPrefs.present(""));
        assertFalse(WatchPrefs.present("   "));
        assertFalse(WatchPrefs.present(null));
        assertTrue(WatchPrefs.present("abc"));
        assertNotEquals(WatchTitle.key(true, 1), WatchTitle.key(false, 1));
    }
}
