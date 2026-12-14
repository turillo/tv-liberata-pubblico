package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** 1.5.0: the tabs of "Da guardare" (WatchTabs), with fake titles and simulated dates. */
public class WatchTabsTest {

    private static final int NETFLIX = 8;
    private static final long NOW = 1_800_000_000_000L;

    private static WatchTitle t(int id, boolean tv) {
        WatchTitle t = new WatchTitle();
        t.id = id;
        t.tv = tv;
        t.title = "T" + id;
        t.flatrate.add(NETFLIX);
        t.detailsAt = NOW;
        return t;
    }

    private static WatchFilter.Choice choice() {
        WatchFilter.Choice c = new WatchFilter.Choice();
        c.services.add("netflix");
        c.count = 30;
        return c;
    }

    // ---- seasons -----------------------------------------------------------------------------------------

    @Test
    public void christmasFromFirstDecemberToSixthJanuary() {
        assertFalse(WatchTabs.inSeason(WatchTabs.CHRISTMAS, LocalDate.of(2026, 11, 30)));
        assertTrue(WatchTabs.inSeason(WatchTabs.CHRISTMAS, LocalDate.of(2026, 12, 1)));
        assertTrue(WatchTabs.inSeason(WatchTabs.CHRISTMAS, LocalDate.of(2027, 1, 6)));
        assertFalse(WatchTabs.inSeason(WatchTabs.CHRISTMAS, LocalDate.of(2027, 1, 7)));
    }

    @Test
    public void horrorInOctoberOnly() {
        assertFalse(WatchTabs.inSeason(WatchTabs.HORROR, LocalDate.of(2026, 9, 30)));
        assertTrue(WatchTabs.inSeason(WatchTabs.HORROR, LocalDate.of(2026, 10, 1)));
        assertTrue(WatchTabs.inSeason(WatchTabs.HORROR, LocalDate.of(2026, 10, 31)));
        assertFalse(WatchTabs.inSeason(WatchTabs.HORROR, LocalDate.of(2026, 11, 1)));
    }

    @Test
    public void seasonalTabsExistOnlyInTheirSeason() {
        List<Integer> nov30 = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2026, 11, 30));
        List<Integer> dec1 = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2026, 12, 1));
        List<Integer> jan6 = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2027, 1, 6));
        List<Integer> jan7 = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2027, 1, 7));
        List<Integer> oct1 = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2026, 10, 1));
        List<Integer> nov1 = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2026, 11, 1));
        assertFalse(nov30.contains(WatchTabs.CHRISTMAS));
        assertTrue(dec1.contains(WatchTabs.CHRISTMAS));
        assertTrue(jan6.contains(WatchTabs.CHRISTMAS));
        assertFalse(jan7.contains(WatchTabs.CHRISTMAS));
        assertTrue(oct1.contains(WatchTabs.HORROR));
        assertFalse(oct1.contains(WatchTabs.CHRISTMAS));
        assertFalse(nov1.contains(WatchTabs.HORROR));
        assertEquals(14, nov30.size());   // 16 tabs, none of the 2 seasonal ones
        assertEquals(15, dec1.size());
        assertEquals(WatchTabs.CHRISTMAS, (int) dec1.get(dec1.size() - 1));
    }

    // ---- order and switches ----------------------------------------------------------------------------

    @Test
    public void defaultOrderIsThePromptOne() {
        List<Integer> all = WatchTabs.shown("", Collections.emptySet(), LocalDate.of(2026, 12, 14));
        assertEquals(Arrays.asList(WatchTabs.FOR_YOU, WatchTabs.MOVIES, WatchTabs.SERIES, WatchTabs.NEW,
                WatchTabs.BEST_YEAR, WatchTabs.BEST_LAST_YEAR, WatchTabs.BEST_EVER, WatchTabs.AWARDS, WatchTabs.MINI,
                WatchTabs.GEMS, WatchTabs.SHORT, WatchTabs.ITALIAN, WatchTabs.ANIME, WatchTabs.FAMILY,
                WatchTabs.CHRISTMAS), all);
    }

    @Test
    public void perTeIsAlwaysFirstAndOn() {
        List<Integer> shown = WatchTabs.shown("0,5,1", new HashSet<>(Arrays.asList(0, 1, 2)), LocalDate.of(2026, 12, 14));
        assertEquals(WatchTabs.FOR_YOU, (int) shown.get(0));
        assertFalse(shown.contains(WatchTabs.MOVIES));
        assertFalse(shown.contains(WatchTabs.SERIES));
        assertEquals(WatchTabs.BEST_LAST_YEAR, (int) shown.get(1));
        // Per te cannot be moved
        assertEquals(WatchTabs.save(WatchTabs.order("")), WatchTabs.move("", WatchTabs.FOR_YOU, 1));
    }

    @Test
    public void moveUpAndDown() {
        String s = WatchTabs.move("", WatchTabs.SERIES, -1);
        assertEquals(Arrays.asList(WatchTabs.SERIES, WatchTabs.MOVIES), WatchTabs.order(s).subList(0, 2));
        s = WatchTabs.move(s, WatchTabs.SERIES, -1);   // already first: unchanged
        assertEquals(WatchTabs.SERIES, (int) WatchTabs.order(s).get(0));
        s = WatchTabs.move(s, WatchTabs.HORROR, 1);    // already last: unchanged
        assertEquals(WatchTabs.HORROR, (int) WatchTabs.order(s).get(14));
        s = WatchTabs.move(s, WatchTabs.ANIME, 1);
        List<Integer> o = WatchTabs.order(s);
        assertEquals(o.indexOf(WatchTabs.FAMILY) + 1, o.indexOf(WatchTabs.ANIME));
    }

    @Test
    public void savedOrderIsReadLeniently() {
        // junk, repeats and Per te dropped; tabs missing from an older order come back after their neighbour
        List<Integer> o = WatchTabs.order("13,x,13,0,99,2");
        assertEquals(15, o.size());
        // Film (nothing before it) first; Famiglia, then Natale after it (its neighbour); Serie before Appena arrivati
        assertEquals(WatchTabs.MOVIES, (int) o.get(0));
        assertEquals(WatchTabs.FAMILY, (int) o.get(1));
        assertEquals(WatchTabs.CHRISTMAS, (int) o.get(2));
        assertEquals(o.indexOf(WatchTabs.SERIES) + 1, o.indexOf(WatchTabs.NEW));
        assertEquals(new HashSet<>(o).size(), o.size());
        assertFalse(o.contains(WatchTabs.FOR_YOU));
    }

    // ---- refresh ------------------------------------------------------------------------------------------

    @Test
    public void refreshOncePerDayRankingsPerWeek() {
        LocalDate d = LocalDate.of(2026, 12, 14);
        assertTrue(WatchTabs.due(WatchTabs.NEW, 0, "", "8", 2026, d, NOW));
        assertFalse(WatchTabs.due(WatchTabs.NEW, NOW - WatchTabs.DAY + 1, "8", "8", 2026, d, NOW));
        assertTrue(WatchTabs.due(WatchTabs.NEW, NOW - WatchTabs.DAY, "8", "8", 2026, d, NOW));
        assertFalse(WatchTabs.due(WatchTabs.BEST_EVER, NOW - 3 * WatchTabs.DAY, "8", "8", 2026, d, NOW));
        assertTrue(WatchTabs.due(WatchTabs.BEST_EVER, NOW - WatchTabs.WEEK, "8", "8", 2026, d, NOW));
        // other services, a clock that went back
        assertTrue(WatchTabs.due(WatchTabs.GEMS, NOW - 10, "8", "8|119", 2026, d, NOW));
        assertTrue(WatchTabs.due(WatchTabs.GEMS, NOW + 10, "8", "8", 2026, d, NOW));
    }

    @Test
    public void yearChangeInJanuary() {
        // made on 31 December 2026, opened on 1 January 2027: the "best of the year" tabs are asked again at once
        LocalDate jan1 = LocalDate.of(2027, 1, 1);
        long madeAt = NOW - 3_600_000L;
        assertTrue(WatchTabs.due(WatchTabs.BEST_YEAR, madeAt, "8", "8", 2026, jan1, NOW));
        assertTrue(WatchTabs.due(WatchTabs.BEST_LAST_YEAR, madeAt, "8", "8", 2026, jan1, NOW));
        assertFalse(WatchTabs.due(WatchTabs.BEST_EVER, madeAt, "8", "8", 2026, jan1, NOW));
        assertTrue(url(WatchTabs.BEST_YEAR, jan1, false).contains("primary_release_year=2027"));
        assertTrue(url(WatchTabs.BEST_LAST_YEAR, jan1, false).contains("primary_release_year=2026"));
        assertTrue(url(WatchTabs.BEST_LAST_YEAR, jan1, true).contains("first_air_date_year=2026"));
    }

    // ---- queries --------------------------------------------------------------------------------------------

    private static String url(int tab, LocalDate d, boolean tv) {
        for (WatchTabs.Query q : WatchTabs.queries(tab, d, "8|119")) if (q.tv == tv) return q.url;
        return "";
    }

    @Test
    public void everyQueryIsForTheServicesOnInItaly() {
        LocalDate d = LocalDate.of(2026, 12, 14);
        for (int tab : WatchTabs.ALL) {
            if (!WatchTabs.remote(tab) || tab == WatchTabs.AWARDS) continue;
            List<WatchTabs.Query> q = WatchTabs.queries(tab, d, "8|119");
            assertFalse("tab " + tab, q.isEmpty());
            for (WatchTabs.Query x : q) {
                assertTrue(x.url, x.url.contains("watch_region=IT"));
                assertTrue(x.url, x.url.contains("with_watch_monetization_types=flatrate"));
                assertTrue(x.url, x.url.endsWith("&with_watch_providers=8%7C119"));
                assertTrue(x.url, x.url.contains("language=it-IT"));
            }
        }
        assertTrue(WatchTabs.queries(WatchTabs.AWARDS, d, "8").isEmpty());
        assertTrue(WatchTabs.queries(WatchTabs.FOR_YOU, d, "8").isEmpty());
    }

    @Test
    public void queriesOfEachTab() {
        LocalDate d = LocalDate.of(2026, 12, 14);
        assertTrue(url(WatchTabs.NEW, d, false).contains("primary_release_date.gte=2026-09-14"));
        assertTrue(url(WatchTabs.NEW, d, false).contains("sort_by=primary_release_date.desc"));
        assertTrue(url(WatchTabs.NEW, d, true).contains("air_date.gte=2026-10-14"));
        assertTrue(url(WatchTabs.BEST_YEAR, d, false).contains("vote_count.gte=300"));    // December
        assertTrue(url(WatchTabs.BEST_YEAR, d, true).contains("vote_count.gte=150"));
        assertTrue(url(WatchTabs.BEST_YEAR, LocalDate.of(2026, 2, 1), false).contains("vote_count.gte=50"));
        assertTrue(url(WatchTabs.BEST_LAST_YEAR, d, false).contains("vote_count.gte=300"));
        assertTrue(url(WatchTabs.BEST_LAST_YEAR, d, true).contains("vote_count.gte=150"));
        assertTrue(url(WatchTabs.BEST_EVER, d, false).contains("sort_by=vote_average.desc"));
        assertTrue(url(WatchTabs.MINI, d, true).contains("with_type=2"));
        assertEquals("", url(WatchTabs.MINI, d, false));
        assertTrue(url(WatchTabs.GEMS, d, false).contains("vote_average.gte=7.5"));
        assertTrue(url(WatchTabs.GEMS, d, false).contains("vote_count.lte="));
        assertTrue(url(WatchTabs.SHORT, d, false).contains("with_runtime.lte=99"));
        assertEquals("", url(WatchTabs.SHORT, d, true));
        assertTrue(url(WatchTabs.ITALIAN, d, false).contains("with_origin_country=IT"));
        assertTrue(url(WatchTabs.ANIME, d, true).contains("with_genres=16&with_origin_country=JP"));
        assertTrue(url(WatchTabs.FAMILY, d, false).contains("with_genres=10751"));
        assertTrue(url(WatchTabs.CHRISTMAS, d, false).contains("with_keywords=207317"));
        assertTrue(url(WatchTabs.HORROR, d, false).contains("with_genres=27"));
    }

    // ---- titles of each tab -------------------------------------------------------------------------------

    @Test
    public void miniseriesOneSeasonUpToTenEpisodes() {
        WatchTitle ok = t(1, true);
        ok.length = 1;
        ok.episodes = 8;
        WatchTitle two = t(2, true);
        two.length = 2;
        two.episodes = 8;
        WatchTitle longOne = t(3, true);
        longOne.length = 1;
        longOne.episodes = 13;
        WatchTitle film = t(4, false);
        assertTrue(WatchTabs.fits(WatchTabs.MINI, ok));
        assertFalse(WatchTabs.fits(WatchTabs.MINI, two));
        assertFalse(WatchTabs.fits(WatchTabs.MINI, longOne));
        assertFalse(WatchTabs.fits(WatchTabs.MINI, film));
    }

    @Test
    public void shortFilmsUnderHundredMinutes() {
        WatchTitle a = t(1, false);
        a.length = 99;
        WatchTitle b = t(2, false);
        b.length = 100;
        WatchTitle unknown = t(3, false);
        assertTrue(WatchTabs.fits(WatchTabs.SHORT, a));
        assertFalse(WatchTabs.fits(WatchTabs.SHORT, b));
        assertFalse(WatchTabs.fits(WatchTabs.SHORT, unknown));
    }

    @Test
    public void familyAndAnimeChecks() {
        WatchTitle kids = t(1, false);
        kids.cert = "T";
        WatchTitle adult = t(2, false);
        adult.cert = "VM14";
        assertTrue(WatchTabs.fits(WatchTabs.FAMILY, kids));
        assertFalse(WatchTabs.fits(WatchTabs.FAMILY, adult));
        WatchTitle anime = t(3, true);
        anime.genres.add(16);
        WatchTitle drama = t(4, true);
        drama.genres.add(18);
        assertTrue(WatchTabs.fits(WatchTabs.ANIME, anime));
        assertFalse(WatchTabs.fits(WatchTabs.ANIME, drama));
        assertTrue(WatchTabs.fits(WatchTabs.GEMS, drama));
    }

    @Test
    public void newestFirstInJustArrived() {
        WatchTitle a = t(1, false);
        a.date = "2026-10-01";
        WatchTitle b = t(2, true);
        b.date = "2026-12-10";
        WatchTitle c = t(3, false);
        c.date = "2026-11-20";
        List<WatchTitle> s = WatchTabs.sort(WatchTabs.NEW, Arrays.asList(a, b, c));
        assertEquals(Arrays.asList(2, 3, 1), Arrays.asList(s.get(0).id, s.get(1).id, s.get(2).id));
        // other tabs keep TMDB's ranking
        assertEquals(1, WatchTabs.sort(WatchTabs.GEMS, Arrays.asList(a, b, c)).get(0).id);
    }

    @Test
    public void rowShowsOnlyServicesOnWithoutHiddenAndSeen() {
        List<WatchTitle> stored = new ArrayList<>();
        for (int i = 1; i <= 40; i++) stored.add(t(i, i % 2 == 0));
        WatchTitle other = t(100, false);
        other.flatrate.clear();
        other.flatrate.add(337);   // Disney+, off
        stored.add(0, other);
        WatchFilter.Choice c = choice();
        c.hidden.add("movie:1");
        c.seen.add("tv:2");
        List<WatchTitle> row = WatchTabs.row(WatchTabs.GEMS, stored, c, WatchTabs.KIND_ALL);
        assertEquals(30, row.size());
        for (WatchTitle x : row) {
            assertTrue(x.id != 100 && x.id != 1 && x.id != 2);
        }
        c.count = 12;
        assertEquals(12, WatchTabs.row(WatchTabs.GEMS, stored, c, WatchTabs.KIND_ALL).size());
    }

    @Test
    public void menuFilterAllFilmsSeries() {
        assertEquals(WatchTabs.KIND_MOVIES, WatchTabs.nextKind(WatchTabs.KIND_ALL));
        assertEquals(WatchTabs.KIND_SERIES, WatchTabs.nextKind(WatchTabs.KIND_MOVIES));
        assertEquals(WatchTabs.KIND_ALL, WatchTabs.nextKind(WatchTabs.KIND_SERIES));
        assertFalse(WatchTabs.hasKinds(WatchTabs.MOVIES));
        assertFalse(WatchTabs.hasKinds(WatchTabs.SERIES));
        assertTrue(WatchTabs.hasKinds(WatchTabs.FOR_YOU));
        assertTrue(WatchTabs.hasKinds(WatchTabs.AWARDS));
        List<WatchTitle> stored = new ArrayList<>();
        for (int i = 1; i <= 60; i++) stored.add(t(i, i > 40));   // 40 films, 20 series
        WatchFilter.Choice c = choice();
        List<WatchTitle> films = WatchTabs.row(WatchTabs.BEST_EVER, stored, c, WatchTabs.KIND_MOVIES);
        List<WatchTitle> series = WatchTabs.row(WatchTabs.BEST_EVER, stored, c, WatchTabs.KIND_SERIES);
        assertEquals(30, films.size());
        assertEquals(20, series.size());
        for (WatchTitle x : films) assertFalse(x.tv);
        for (WatchTitle x : series) assertTrue(x.tv);
        // Per te narrowed before its pick, so Film alone fills the row
        List<WatchTitle> forYou = WatchFilter.row(WatchTabs.narrow(stored, WatchTabs.KIND_MOVIES), WatchTabs.FOR_YOU, c);
        assertEquals(30, forYou.size());
        for (WatchTitle x : forYou) assertFalse(x.tv);
        assertEquals(stored, WatchTabs.narrow(stored, WatchTabs.KIND_ALL));
    }

    @Test
    public void keepUpToThirtyOfEachKindWithServicesAndDetails() {
        List<WatchTitle> detailed = new ArrayList<>();
        for (int i = 1; i <= 50; i++) detailed.add(t(i, false));
        for (int i = 51; i <= 60; i++) detailed.add(t(i, true));
        WatchTitle none = t(99, true);
        none.flatrate.clear();
        detailed.add(none);
        WatchTitle noDetails = t(98, true);
        noDetails.detailsAt = 0;
        detailed.add(noDetails);
        List<WatchTitle> kept = WatchTabs.keep(WatchTabs.GEMS, detailed);
        assertEquals(40, kept.size());
        assertFalse(WatchTabs.enough(kept, true, true));
        assertTrue(WatchTabs.enough(kept, true, false));
    }

    @Test
    public void awardsListInOrderAlternating() {
        List<WatchTitle> a = WatchTabs.awards("{\"versione\":1,\"film\":[1064213,872585,872585,\"x\",-1],\"serie\":[250307]}");
        assertEquals(3, a.size());
        assertEquals("movie:1064213", a.get(0).key());
        assertEquals("tv:250307", a.get(1).key());
        assertEquals("movie:872585", a.get(2).key());
        assertTrue(WatchTabs.awards("not json").isEmpty());
    }

    @Test
    public void bundledAwardsFileIsValid() throws Exception {
        java.io.File f = new java.io.File("src/main/res/raw/premiati.json");
        String json = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        List<WatchTitle> a = WatchTabs.awards(json);
        assertTrue(a.size() > 100);
        int films = 0;
        for (WatchTitle x : a) if (!x.tv) films++;
        assertTrue(films > 60 && a.size() - films > 40);
    }

    @Test
    public void titleKeepsEpisodesAndDate() {
        WatchTitle x = t(7, true);
        x.episodes = 9;
        x.date = "2026-11-20";
        WatchTitle back = WatchTitle.listFromJson(WatchTitle.listToJson(Collections.singletonList(x))).get(0);
        assertEquals(9, back.episodes);
        assertEquals("2026-11-20", back.date);
        String details = "{\"id\":7,\"name\":\"Mini\",\"first_air_date\":\"2026-01-01\",\"last_air_date\":\"2026-02-01\","
                + "\"number_of_seasons\":1,\"number_of_episodes\":6}";
        WatchTitle y = t(7, true);
        assertTrue(WatchData.applyDetails(y, details, NOW));
        assertEquals(6, y.episodes);
        assertEquals("2026-02-01", y.date);
        assertEquals("2026", y.year);
    }

    @Test
    public void byKeysKeepsTheOrder() {
        Map<String, WatchTitle> pool = new HashMap<>();
        pool.put("movie:1", t(1, false));
        pool.put("tv:2", t(2, true));
        List<WatchTitle> l = WatchTabs.byKeys(Arrays.asList("tv:2", "movie:3", "movie:1"), pool);
        assertEquals(2, l.size());
        assertEquals("tv:2", l.get(0).key());
    }
}
