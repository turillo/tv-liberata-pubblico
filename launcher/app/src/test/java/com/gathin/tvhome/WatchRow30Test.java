package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.4.2, "Da guardare": every service can be picked (app or not), the page's "Apri in" only where the app is, a row of
 * up to 30 titles that scrolls, the list big enough for 30 a tab, and Home starting again at "Per te".
 */
public class WatchRow30Test {

    private static WatchTitle title(int id, boolean tv, double popularity, Integer... flatrate) {
        WatchTitle t = new WatchTitle();
        t.id = id;
        t.tv = tv;
        t.title = (tv ? "Serie " : "Film ") + id;
        t.popularity = popularity;
        t.flatrate.addAll(Arrays.asList(flatrate));
        t.genres.add(18);
        return t;
    }

    private static Set<String> set(String... s) {
        return new HashSet<>(Arrays.asList(s));
    }

    @Test
    public void everyServiceOfTheTableIsSelectableButDazn() {
        List<String> keys = new ArrayList<>();
        for (WatchServices.Service s : WatchServices.selectable()) keys.add(s.key);
        assertEquals(Arrays.asList("netflix", "prime", "disney", "now", "raiplay", "mediaset", "paramount", "appletv",
                "max", "discovery", "rakuten", "pluto", "crunchyroll", "timvision"), keys);
        assertEquals("HBO Max", WatchServices.byKey("max").name);
    }

    @Test
    public void servicesWithoutTheAppStartOffAndCanBeSwitchedOn() {
        List<String> installed = Arrays.asList("netflix", "prime", "now");
        // Never touched: the installed ones on, the others off.
        assertEquals(set("netflix", "prime", "now"), WatchPrefs.services(installed, set(), set()));
        // 1.4.0's choices stay: Prime switched off is still off.
        assertEquals(set("netflix", "now"), WatchPrefs.services(installed, set(), set("prime")));
        // Disney+ switched on without its app (an IPTV): on.
        assertEquals(set("netflix", "now", "disney"), WatchPrefs.services(installed, set("disney"), set("prime")));
        // An unknown key in the sets is ignored; DAZN is never a choice.
        assertEquals(set("netflix", "prime", "now"), WatchPrefs.services(installed, set("dazn", "nope"), set()));
    }

    @Test
    public void titlesOfServicesWithoutTheAppShowInTheRow() {
        WatchTitle disneyOnly = title(1, false, 50, 337);
        WatchFilter.Choice c = new WatchFilter.Choice();
        c.services = WatchPrefs.services(Collections.singletonList("netflix"), set("disney"), set());
        assertTrue(WatchFilter.passes(disneyOnly, c));
        assertEquals("Disney+", WatchFilter.included(disneyOnly, c.services).get(0).name);
    }

    @Test
    public void openInOnlyForServicesWithTheirAppHere() {
        Set<String> on = set("netflix", "disney", "prime");
        Set<String> pkgs = set("com.netflix.ninja", "com.amazon.firebat");
        // Only on Disney+ (no app): no "Apri in" at all.
        assertTrue(WatchFilter.openable(title(1, false, 1, 337), on, pkgs).isEmpty());
        // Netflix and Disney+: only Netflix, with its package.
        List<String[]> both = WatchFilter.openable(title(2, false, 1, 337, 8), on, pkgs);
        assertEquals(1, both.size());
        assertEquals("netflix", both.get(0)[0]);
        assertEquals("com.netflix.ninja", both.get(0)[1]);
        // Prime on the Fire TV's package; a service switched off gets no button even with its app.
        assertEquals("com.amazon.firebat", WatchFilter.openable(title(3, true, 1, 119), on, pkgs).get(0)[1]);
        assertTrue(WatchFilter.openable(title(4, true, 1, 8), set("disney"), pkgs).isEmpty());
    }

    @Test
    public void theRowHoldsUpTo30TitlesATab() {
        List<WatchTitle> all = new ArrayList<>();
        for (int i = 0; i < 75; i++) all.add(title(i, false, 1000 - i, 8));
        for (int i = 0; i < 75; i++) all.add(title(1000 + i, true, 1000 - i, 119));
        WatchFilter.Choice c = new WatchFilter.Choice();
        c.services = set("netflix", "prime");
        c.count = WatchPrefs.DEFAULT_COUNT;
        assertEquals(30, c.count);
        assertEquals(30, WatchFilter.row(all, WatchFilter.MOVIES, c).size());
        assertEquals(30, WatchFilter.row(all, WatchFilter.SERIES, c).size());
        assertEquals(30, WatchFilter.row(all, WatchFilter.FOR_YOU, c).size());
        Set<String> keys = new HashSet<>();
        for (WatchTitle t : WatchFilter.row(all, WatchFilter.FOR_YOU, c)) assertTrue(keys.add(t.key()));
        c.count = 12;
        assertEquals(12, WatchFilter.row(all, WatchFilter.MOVIES, c).size());
    }

    @Test
    public void rowLengthChoices() {
        assertEquals(30, WatchPrefs.validCount(30));
        assertEquals(6, WatchPrefs.validCount(6));
        assertEquals(20, WatchPrefs.validCount(20));
        // 1.4.0's 4-6 lived under another key; anything else is the default.
        assertEquals(30, WatchPrefs.validCount(5));
        assertEquals(30, WatchPrefs.validCount(0));
    }

    @Test
    public void theListKeepsFilmsAndSeriesEvenForThe30() {
        List<WatchTitle> films = new ArrayList<>(), series = new ArrayList<>();
        for (int i = 0; i < 120; i++) films.add(title(i, false, 500 - i, 8));
        for (int i = 0; i < 120; i++) series.add(title(i, true, 500 - i, 8));
        List<WatchTitle> recent = new ArrayList<>(films);
        recent.addAll(series);   // films first: without the even cut, the series would be cut off
        List<WatchTitle> m = WatchData.merge(Collections.emptyList(), Collections.emptyList(), recent, WatchData.MAX_TITLES);
        assertEquals(WatchData.MAX_TITLES, m.size());
        int f = 0;
        for (WatchTitle t : m) if (!t.tv) f++;
        assertEquals(WatchData.MAX_TITLES / 2, f);
        // Enough for 30 a tab even with a third of the titles filtered away (pick draws from 3 x 30).
        assertTrue(WatchData.MAX_TITLES / 2 * 2 / 3 >= 30);
        // Few series: the films take the spare room.
        List<WatchTitle> fewSeries = new ArrayList<>(films);
        for (int i = 0; i < 10; i++) fewSeries.add(series.get(i));
        for (int i = 120; i < 160; i++) fewSeries.add(title(i, false, 100, 8));
        List<WatchTitle> m2 = WatchData.merge(Collections.emptyList(), Collections.emptyList(), fewSeries, WatchData.MAX_TITLES);
        assertEquals(WatchData.MAX_TITLES, m2.size());
        int s2 = 0;
        for (WatchTitle t : m2) if (t.tv) s2++;
        assertEquals(10, s2);
    }

    @Test
    public void discoverAsksForTheServicesOnAndMorePages() {
        String url = WatchData.popular(true, 3, WatchServices.providerFilter(set("disney", "netflix")));
        assertTrue(url.contains("page=3"));
        assertTrue(url.contains("with_watch_providers=8%7C1796%7C337"));
        // None on: every service of the table (the row is empty anyway, the list stays useful).
        assertEquals(WatchServices.providerFilter(), WatchServices.providerFilter(set()));
        assertTrue(WatchData.recent(false, java.time.LocalDate.of(2026, 12, 14), 2, "8").contains("page=2"));
        // MDBList: the whole list in one batch a kind (75 < 200): 2 requests a rating round.
        List<WatchTitle> list = new ArrayList<>();
        for (int i = 0; i < 75; i++) {
            WatchTitle t = title(i, false, 1, 8);
            t.detailsAt = 1;
            list.add(t);
        }
        assertEquals(1, WatchData.ratingBatches(list, false, 2).size());
    }

    @Test
    public void theRowScrollsKeepingTheFocusedCardSecond() {
        int poster = 200, wide = 533, gap = 28, view = 1656, step = 228;
        assertEquals(0, WatchSpace.cardLeft(0, 30, poster, wide, gap, view));
        assertEquals(step, WatchSpace.cardLeft(1, 30, poster, wide, gap, view));
        assertEquals(step, WatchSpace.cardLeft(10, 30, poster, wide, gap, view));
        // The last card ends on the right edge: never cut off, never empty room after it.
        assertEquals(view - wide, WatchSpace.cardLeft(29, 30, poster, wide, gap, view));
        assertEquals(view - wide - step, WatchSpace.cardLeft(28, 30, poster, wide, gap, view));
        // A short row that fits stays put (each card where it is).
        assertEquals(5 * step, WatchSpace.cardLeft(5, 6, poster, wide, gap, 1700));
        assertEquals(2 * step, WatchSpace.cardLeft(2, 6, poster, wide, gap, 1700));
    }

    @Test
    public void homeStartsAgainAtPerTe() {
        assertTrue(WatchRow.keepsPlace(true, false));    // Back from a title's page
        assertFalse(WatchRow.keepsPlace(true, true));    // Home key on the page
        assertFalse(WatchRow.keepsPlace(false, false));  // another app, Settings, the screensaver (focus left on Serie)
        assertFalse(WatchRow.keepsPlace(false, true));
    }
}
