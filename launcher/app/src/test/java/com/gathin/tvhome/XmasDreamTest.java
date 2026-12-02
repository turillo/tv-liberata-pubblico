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
import java.util.List;
import java.util.Map;
import java.util.Random;

/** TV Liberata 1.2.0: the Christmas screensaver's rules. */
public class XmasDreamTest {

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    @Test
    public void theSeasonAndTheDownloads() {
        assertFalse(XmasDream.active(d(2026, 11, 30)));
        assertTrue(XmasDream.active(d(2026, 12, 1)));
        assertTrue(XmasDream.active(d(2027, 1, 6)));
        assertFalse(XmasDream.active(d(2027, 1, 7)));
        assertFalse(XmasDream.downloadWindow(d(2026, 11, 24)));
        assertTrue(XmasDream.downloadWindow(d(2026, 11, 25)));
        assertTrue(XmasDream.downloadWindow(d(2026, 11, 30)));
        assertTrue(XmasDream.downloadWindow(d(2027, 1, 6)));
        assertFalse(XmasDream.downloadWindow(d(2027, 1, 7)));
        assertFalse(XmasDream.downloadWindow(d(2027, 6, 1)));
    }

    private static final String JSON = "{\"video\":["
            + "{\"id\":\"camino\",\"file\":\"camino.mp4\",\"sha256\":\"" + hex('a') + "\",\"peso\":400,\"durata\":1980,\"priorita\":0,"
            + "\"autore\":\"Mount Rainier National Park, NPS\"},"
            + "{\"id\":\"04\",\"file\":\"scena-04.mp4\",\"sha256\":\"" + hex('b') + "\",\"peso\":100,\"durata\":80,\"priorita\":1},"
            + "{\"id\":\"02\",\"file\":\"scena-02.mp4\",\"sha256\":\"" + hex('c') + "\",\"peso\":50,\"durata\":15.5,\"priorita\":5},"
            + "{\"id\":\"bad\",\"file\":\"../../x.mp4\",\"sha256\":\"" + hex('d') + "\",\"peso\":1,\"priorita\":9},"
            + "{\"id\":\"nohash\",\"file\":\"y.mp4\",\"sha256\":\"zz\",\"peso\":1,\"priorita\":9}]}";

    private static String hex(char c) {
        char[] a = new char[64];
        Arrays.fill(a, c);
        return new String(a);
    }

    @Test
    public void theListIsReadSafely() {
        List<XmasDream.Video> v = XmasDream.parse(JSON);
        assertEquals(3, v.size());   // a path out of the folder and a bad hash are refused
        assertTrue(v.get(0).fire());
        assertEquals(400, v.get(0).size);
        assertEquals(15.5, v.get(2).seconds, 0.001);
        assertTrue(XmasDream.parse("non json").isEmpty());
        assertTrue(XmasDream.parse("{\"video\":3}").isEmpty());
    }

    @Test
    public void atLeastOneGigabyteStaysFree() {
        List<XmasDream.Video> all = XmasDream.parse(JSON);
        long gb = XmasDream.RESERVE;
        assertEquals(3, XmasDream.plan(all, gb + 550, gb, Collections.emptySet()).size());
        // room for the fireplace and the first scene only, by priority
        List<XmasDream.Video> some = XmasDream.plan(all, gb + 520, gb, Collections.emptySet());
        assertEquals(Arrays.asList("camino", "04"), ids(some));
        // a smaller one still fits after a bigger one is skipped
        assertEquals(Arrays.asList("02"), ids(XmasDream.plan(all, gb + 60, gb, Collections.emptySet())));
        // what is already there takes no new space
        assertEquals(3, XmasDream.plan(all, gb + 50, gb, Arrays.asList("camino", "04")).size());
        assertTrue(XmasDream.plan(all, gb - 1, gb, Collections.emptySet()).isEmpty());
    }

    private static List<String> ids(List<XmasDream.Video> v) {
        List<String> out = new ArrayList<>();
        for (XmasDream.Video x : v) out.add(x.id);
        return out;
    }

    @Test
    public void januarySeventhPutsBackWhatWasThere() {
        String ours = "com.gathin.tvhome.liberata/com.gathin.tvhome.ClockDream";
        assertEquals(XmasDream.AERIAL, XmasDream.restoreTo(XmasDream.AERIAL, false, ours));
        assertEquals("com.other/.Dream", XmasDream.restoreTo("com.other/.Dream", true, ours));
        assertEquals(ours, XmasDream.restoreTo(ours, true, ours));   // it was ours already: ours again
        assertEquals(XmasDream.AERIAL, XmasDream.restoreTo(null, true, ours));
        assertEquals(XmasDream.AERIAL, XmasDream.restoreTo("null", true, ours));
        assertEquals(ours, XmasDream.restoreTo("", false, ours));
    }

    @Test
    public void theFireplaceComesEveryThreeOrFourScenes() {
        Random r = new Random(7);
        for (int i = 0; i < 200; i++) {
            assertFalse(XmasDream.fireNext(2, r));
            assertTrue(XmasDream.fireNext(4, r));
        }
        assertEquals(240_000, XmasDream.FIRE_MS);
        long from = XmasDream.fireStartMillis(1982, new Random(1));
        assertTrue(from >= 0 && from <= 1982_000 - XmasDream.FIRE_MS);
        assertEquals(0, XmasDream.fireStartMillis(100, new Random(1)));
    }

    @Test
    public void shortScenesLoopLongOnesAreTrimmed() {
        assertEquals(46_500, XmasDream.sceneMillis(15.5));   // three whole loops
        assertEquals(43_000, XmasDream.sceneMillis(43));
        assertEquals(75_000, XmasDream.sceneMillis(80));
        assertEquals(45_000, XmasDream.sceneMillis(0));
    }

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

    @Test
    public void theSwitchStaysOffForOneSeasonOnly() {
        MapStore st = new MapStore();
        SyntaxSettings s = new SyntaxSettings(st, new SyntaxSettings.Defaults("clock", true, 70, 60));
        s.setXmasTestDate("2026-12-10");
        assertTrue(s.xmasDreamOn());
        s.setXmasDreamOn(false);
        assertFalse(s.xmasDreamOn());
        s.setXmasTestDate("2027-01-05");
        assertFalse(s.xmasDreamOn());   // same holidays
        s.setXmasTestDate("2027-12-01");
        assertTrue(s.xmasDreamOn());    // next December: on again
    }
}
