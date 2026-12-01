package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** TV Liberata 1.1.7: the Advent calendar's rules (unlocking by date, waiting boxes, gifts kept, tiles, passages). */
public class AdventTest {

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

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    @Test
    public void twentyFourGiftsOnePerDay() {
        assertEquals(24, Advent.GIFTS.size());
        for (int i = 0; i < 24; i++) assertEquals(i + 1, Advent.GIFTS.get(i).day);
        assertEquals(Advent.COLOR_RED, Advent.gift(1).key);
        assertEquals(Advent.COLOR_GOLD, Advent.gift(7).key);
        assertEquals(Advent.COMET, Advent.gift(18).key);
        assertEquals(Advent.SLEIGH, Advent.gift(23).key);
        assertEquals(Advent.GREETINGS, Advent.gift(24).key);
        assertEquals(Advent.COLOR_KEYS.length, Advent.COLORS.length);
        for (Advent.Gift g : Advent.GIFTS) {
            if (g.kind == Advent.WALLPAPER) assertTrue(g.key, Christmas.ALL_THEMES.contains(Advent.wallpaperTheme(g.key)));
        }
        assertEquals(Christmas.ALL_THEMES.size(), Christmas.WIKIMEDIA_QUERIES.size());
        assertEquals(Christmas.ALL_THEMES.size(), Christmas.UNSPLASH_QUERIES.size());
    }

    @Test
    public void unlockedByTheDateOnly() {
        assertEquals(0, Advent.unlocked(d(2026, 11, 30)));
        assertEquals(1, Advent.unlocked(d(2026, 12, 1)));
        assertEquals(7, Advent.unlocked(d(2026, 12, 7)));
        assertEquals(18, Advent.unlocked(d(2026, 12, 18)));
        assertEquals(24, Advent.unlocked(d(2026, 12, 24)));
        assertEquals(24, Advent.unlocked(d(2026, 12, 25)));
        assertEquals(24, Advent.unlocked(d(2027, 1, 2)));
        assertEquals(1, Advent.daysToOpen(8, d(2026, 12, 7)));
        assertEquals(17, Advent.daysToOpen(24, d(2026, 12, 7)));
        assertEquals(0, Advent.daysToOpen(3, d(2026, 12, 7)));
    }

    @Test
    public void waitingBoxesOpenOneByOne() {
        Advent a = new Advent(new MapStore());
        LocalDate mid = d(2026, 12, 15);   // installed in the middle of December
        assertEquals(15, a.waiting(mid).size());
        assertEquals(Integer.valueOf(1), a.waiting(mid).get(0));
        assertTrue(a.open(1, mid));
        assertTrue(a.open(15, mid));
        assertEquals(13, a.waiting(mid).size());
        assertEquals(Integer.valueOf(2), a.waiting(mid).get(0));
        assertFalse(a.open(16, mid));   // tomorrow's stays closed
        assertFalse(a.open(0, mid));
    }

    @Test
    public void giftsStayAfterTheHolidays() {
        MapStore st = new MapStore();
        Advent a = new Advent(st);
        a.open(7, d(2026, 12, 7));
        assertTrue(a.owns(Advent.COLOR_GOLD));
        assertTrue(a.on(Advent.COLOR_GOLD));
        Advent later = new Advent(st);
        assertTrue(later.owns(Advent.COLOR_GOLD));            // February: still there
        assertTrue(later.opened(d(2027, 1, 5)).contains(7));  // same holidays: still opened
        assertTrue(later.opened(d(2027, 12, 1)).isEmpty());   // next December: a new calendar
        assertTrue(later.owns(Advent.COLOR_GOLD));            // and the gift kept
        later.setOn(Advent.COLOR_GOLD, false);                // "Piu tardi"
        assertFalse(later.on(Advent.COLOR_GOLD));
        assertTrue(later.owns(Advent.COLOR_GOLD));
        assertFalse(later.on(Advent.HAT));                    // not opened: never on
    }

    @Test
    public void theTileAndTheCalendarShow() {
        assertFalse(Advent.tileVisible(d(2026, 11, 30)));
        assertTrue(Advent.tileVisible(d(2026, 12, 1)));
        assertTrue(Advent.tileVisible(d(2026, 12, 25)));
        assertTrue(Advent.tileVisible(d(2027, 1, 2)));
        assertTrue(Advent.tileVisible(d(2027, 1, 6)));
        assertFalse(Advent.tileVisible(d(2027, 1, 7)));
        assertFalse(Advent.calendarOpen(d(2026, 11, 20)));
        assertTrue(Advent.calendarOpen(d(2026, 12, 1)));
        assertTrue(Advent.calendarOpen(d(2027, 1, 7)));    // Impostazioni, Natale, until 10 January
        assertFalse(Advent.calendarOpen(d(2027, 1, 11)));
    }

    @Test
    public void sayingOfTheDay() {
        assertEquals(-1, Advent.phraseIndex(d(2026, 12, 10), 27));
        assertEquals(0, Advent.phraseIndex(d(2026, 12, 11), 27));
        assertEquals(13, Advent.phraseIndex(d(2026, 12, 24), 27));
        assertEquals(20, Advent.phraseIndex(d(2026, 12, 31), 27));
        assertEquals(21, Advent.phraseIndex(d(2027, 1, 1), 27));
        assertEquals(26, Advent.phraseIndex(d(2027, 1, 6), 27));
        assertEquals(-1, Advent.phraseIndex(d(2027, 1, 7), 27));
    }

    @Test
    public void hoursAndMinutesOnTheEve() {
        assertArrayEquals(new int[]{5, 30}, Advent.toChristmas(LocalDateTime.of(2026, 12, 24, 18, 30)));
        assertArrayEquals(new int[]{0, 10}, Advent.toChristmas(LocalDateTime.of(2026, 12, 24, 23, 50)));
        assertNull(Advent.toChristmas(LocalDateTime.of(2026, 12, 23, 18, 30)));
        assertNull(Advent.toChristmas(LocalDateTime.of(2026, 12, 25, 0, 5)));   // then "Buon Natale!"
        assertTrue(Advent.greetingsDay(d(2026, 12, 24)));
        assertTrue(Advent.greetingsDay(d(2026, 12, 25)));
        assertFalse(Advent.greetingsDay(d(2026, 12, 26)));
    }

    @Test
    public void passagesMoreOftenOnChristmasNight() {
        assertArrayEquals(new int[]{10, 15}, Advent.passageGap(LocalDateTime.of(2026, 12, 18, 21, 0)));
        assertArrayEquals(new int[]{10, 15}, Advent.passageGap(LocalDateTime.of(2026, 12, 24, 17, 59)));
        assertArrayEquals(new int[]{4, 6}, Advent.passageGap(LocalDateTime.of(2026, 12, 24, 18, 30)));
        assertArrayEquals(new int[]{4, 6}, Advent.passageGap(LocalDateTime.of(2026, 12, 25, 10, 0)));
        assertFalse(Advent.sleighNight(LocalDateTime.of(2026, 12, 26, 20, 0)));
    }

    @Test
    public void snowAndLights() {
        assertEquals(34, Advent.flakes(57, Advent.SNOW_LIGHT));
        assertEquals(57, Advent.flakes(57, Advent.SNOW_NORMAL));
        assertEquals(103, Advent.flakes(57, Advent.SNOW_STORM));
        assertEquals(4, Advent.LIGHT_PALETTES.length);
    }

    @Test
    public void greetingsFile() {
        assertEquals("Buon Natale a tutti!", AdventGreetings.parse("{\"testo\":\"  Buon   Natale\\na tutti! \"}"));
        assertNull(AdventGreetings.parse("{\"testo\":\"\"}"));
        assertNull(AdventGreetings.parse("non json"));
        char[] longText = new char[400];
        Arrays.fill(longText, 'a');
        assertEquals(240, AdventGreetings.parse("{\"testo\":\"" + new String(longText) + "\"}").length());
    }

    @Test
    public void christmasStyleAndBackdrop() {
        assertEquals(Theme.XMAS, Theme.clampStyle(Theme.XMAS));
        assertEquals(Theme.BALLOONS, Theme.clampStyle(4));   // the old tiles style never comes back as Christmas
        assertEquals(5, Theme.BACKDROPS);
    }

    @Test
    public void simulatedTimeGoesOn() {
        MapStore st = new MapStore();
        SyntaxSettings s = new SyntaxSettings(st, new SyntaxSettings.Defaults("clock", true, 70, 60));
        s.setXmasTestDate("2026-12-24T18:30");
        LocalDateTime now = s.xmasNow();
        assertEquals(d(2026, 12, 24), now.toLocalDate());
        assertEquals(18, now.getHour());
        assertTrue(now.getMinute() >= 30 && now.getMinute() <= 31);
    }
}
