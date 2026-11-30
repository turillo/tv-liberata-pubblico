package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** TV Liberata 1.1.5: the Christmas mode turns itself on and off by date; the owner's simulated dates. */
public class ChristmasSeasonTest {

    private static final class MapStore implements SyntaxSettings.Store {
        final Map<String, String> map = new HashMap<>();

        @Override
        public String get(String key) {
            return map.get(key);
        }

        @Override
        public void put(String key, String value) {
            map.put(key, value);
        }
    }

    private static SyntaxSettings at(MapStore store, String date) {
        SyntaxSettings s = new SyntaxSettings(store, new SyntaxSettings.Defaults("clock", true, 70, 60));
        s.setXmasTestDate(date);
        return s;
    }

    @Test
    public void onFromFirstDecemberToEpiphany() {
        MapStore st = new MapStore();
        assertFalse(at(st, "2026-11-30").christmas());
        assertTrue(at(st, "2026-12-01").christmas());
        assertTrue(at(st, "2026-12-24").christmas());
        assertTrue(at(st, "2026-12-25").christmas());
        assertTrue(at(st, "2026-12-26").christmas());
        assertTrue(at(st, "2027-01-01").christmas());
        assertTrue(at(st, "2027-01-06").christmas());
        assertFalse(at(st, "2027-01-07").christmas());
    }

    @Test
    public void theCountdownLine() {
        assertArrayEquals(new int[]{Christmas.COUNTDOWN, 24}, Christmas.greeting(LocalDate.of(2026, 12, 1)));
        assertArrayEquals(new int[]{Christmas.COUNTDOWN, 2}, Christmas.greeting(LocalDate.of(2026, 12, 23)));   // the 24th is the Eve
        assertEquals(Christmas.EVE, Christmas.greeting(LocalDate.of(2026, 12, 24))[0]);
        assertEquals(Christmas.DAY, Christmas.greeting(LocalDate.of(2026, 12, 25))[0]);
        assertEquals(Christmas.HOLIDAYS, Christmas.greeting(LocalDate.of(2026, 12, 26))[0]);
        assertEquals(Christmas.HOLIDAYS, Christmas.greeting(LocalDate.of(2026, 12, 31))[0]);
        assertEquals(Christmas.NEW_YEAR, Christmas.greeting(LocalDate.of(2027, 1, 1))[0]);
        assertEquals(Christmas.NEW_YEAR, Christmas.greeting(LocalDate.of(2027, 1, 6))[0]);
    }

    @Test
    public void theTileFromMidNovemberToTenthOfJanuary() {
        assertFalse(Christmas.tileVisible(LocalDate.of(2026, 11, 14)));
        assertTrue(Christmas.tileVisible(LocalDate.of(2026, 11, 15)));
        assertTrue(Christmas.tileVisible(LocalDate.of(2026, 11, 30)));
        assertTrue(Christmas.tileVisible(LocalDate.of(2026, 12, 25)));
        assertTrue(Christmas.tileVisible(LocalDate.of(2027, 1, 7)));
        assertTrue(Christmas.tileVisible(LocalDate.of(2027, 1, 10)));
        assertFalse(Christmas.tileVisible(LocalDate.of(2027, 1, 11)));
    }

    @Test
    public void offByHandUntilTheEndOfTheseHolidaysOnly() {
        MapStore st = new MapStore();
        SyntaxSettings dec = at(st, "2026-12-10");
        assertTrue(dec.setChristmas(false));
        assertFalse(dec.christmas());
        assertFalse(at(st, "2026-12-25").christmas());
        assertFalse(at(st, "2027-01-03").christmas());   // same holidays (season 2026)
        assertTrue(at(st, "2027-12-01").christmas());    // next year: on by itself
        SyntaxSettings again = at(st, "2026-12-20");
        assertTrue(again.setChristmas(true));             // and back on by hand
        assertTrue(again.christmas());
    }

    @Test
    public void neverOnOutOfSeason() {
        MapStore st = new MapStore();
        SyntaxSettings nov = at(st, "2026-11-30");
        assertFalse(nov.setChristmas(true));
        assertFalse(nov.christmas());
        st.put("xmas", "true");   // the old manual switch of the previous versions is not used any more
        assertFalse(at(st, "2026-11-20").christmas());
    }

    @Test
    public void screensaverStaysAsItIs() {
        MapStore st = new MapStore();
        SyntaxSettings s = at(st, "2026-12-24");
        assertTrue(s.xmas(SyntaxSettings.XMAS_SNOW_HOME));
        assertTrue(s.xmas(SyntaxSettings.XMAS_DOCK));
        assertTrue(s.xmas(SyntaxSettings.XMAS_COUNTDOWN));
        assertTrue(s.xmas(SyntaxSettings.XMAS_WALLPAPERS));
        assertEquals(Features.XMAS_SCENES, s.xmas(SyntaxSettings.XMAS_SNOW_DREAM));
        assertEquals(s.scenes(), s.dreamCandidates());
    }

    @Test
    public void romeDateWithoutSimulation() {
        SyntaxSettings s = at(new MapStore(), "");
        assertEquals(LocalDate.now(SyntaxSettings.ROME), s.xmasToday());
        assertEquals(LocalDate.of(2026, 12, 24), at(new MapStore(), "2026-12-24").xmasToday());
        assertEquals(LocalDate.now(SyntaxSettings.ROME), at(new MapStore(), "domani").xmasToday());   // not a date
        MapStore old = new MapStore();
        old.put("xmas_test_date", "2026-12-24|" + (System.currentTimeMillis() - SyntaxSettings.TEST_DATE_MS - 1000));
        SyntaxSettings expired = new SyntaxSettings(old, new SyntaxSettings.Defaults("clock", true, 70, 60));
        assertEquals(LocalDate.now(SyntaxSettings.ROME), expired.xmasToday());   // 24 hours later: the real date
    }
}
