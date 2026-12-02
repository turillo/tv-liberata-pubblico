package com.gathin.tvhome;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * TV Liberata 1.2.0, the Christmas screensaver's rules in plain Java (tested): the season, which videos fit on the
 * TV, what to put back on 7 January, and the order of the scenes. XmasVideos does the downloading and the settings,
 * XmasVideoScene the playing.
 */
final class XmasDream {

    private XmasDream() {
    }

    /** DreamStage's name for the scene. */
    static final String SCENE = "natale-video";
    /** The fireplace's id in the list. */
    static final String FIRE = "camino";
    /** Aerial Views' screensaver, put back on 7 January when nothing was saved. */
    static final String AERIAL = "com.neilturner.aerialviews/.ui.screensaver.DreamActivity";
    /** At least this much stays free on the TV. */
    static final long RESERVE = 1024L * 1024 * 1024;

    /** The screensaver is the Christmas one: the Christmas mode's season, 1 December to 6 January (Rome). */
    static boolean active(LocalDate d) {
        return Christmas.inSeason(d);
    }

    /** The videos are fetched from 25 November (ready on the 1st) to 6 January; after that they are deleted. */
    static boolean downloadWindow(LocalDate d) {
        return active(d) || (d.getMonthValue() == 11 && d.getDayOfMonth() >= 25);
    }

    /** One video of natale-video.json. */
    static final class Video {
        String id, file, sha256, title, author, source, licence;
        long size;
        double seconds;
        int priority;

        boolean fire() {
            return FIRE.equals(id);
        }
    }

    /** natale-video.json, or an empty list when it is not one. */
    static List<Video> parse(String json) {
        List<Video> out = new ArrayList<>();
        Object root;
        try {
            root = MiniJson.parse(json);
        } catch (RuntimeException e) {
            return out;
        }
        if (!(root instanceof Map)) return out;
        Object list = ((Map<?, ?>) root).get("video");
        if (!(list instanceof List)) return out;
        for (Object o : (List<?>) list) {
            if (!(o instanceof Map)) continue;
            Video v = new Video();
            v.id = MiniJson.str(o, "id");
            v.file = MiniJson.str(o, "file");
            v.sha256 = MiniJson.str(o, "sha256");
            v.title = MiniJson.str(o, "nome");
            v.author = MiniJson.str(o, "autore");
            v.source = MiniJson.str(o, "fonte");
            v.licence = MiniJson.str(o, "licenza");
            v.size = (long) num(((Map<?, ?>) o).get("peso"));
            v.seconds = num(((Map<?, ?>) o).get("durata"));
            v.priority = (int) num(((Map<?, ?>) o).get("priorita"));
            // a file name only: never a path out of the app's folder
            if (v.id == null || v.file == null || v.sha256 == null || v.size <= 0
                    || !v.file.matches("[a-z0-9-]+\\.mp4") || !v.sha256.matches("[0-9a-f]{64}")) continue;
            out.add(v);
        }
        return out;
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    /**
     * The videos to keep on the TV, by priority (the fireplace first, then the list's order), while at least
     * {@code reserve} bytes stay free. {@code have} are already downloaded (they take no new space).
     */
    static List<Video> plan(List<Video> all, long free, long reserve, Collection<String> have) {
        List<Video> sorted = new ArrayList<>(all);
        Collections.sort(sorted, Comparator.comparingInt((Video v) -> v.priority));
        List<Video> keep = new ArrayList<>();
        long left = free;
        for (Video v : sorted) {
            long need = have.contains(v.id) ? 0 : v.size;
            if (left - need >= reserve) {
                keep.add(v);
                left -= need;
            }
        }
        return keep;
    }

    /**
     * What goes back on 7 January: the saved screensaver as it was; with none saved, Aerial Views when installed,
     * otherwise TV Liberata's own.
     */
    static String restoreTo(String saved, boolean aerialInstalled, String ours) {
        if (saved != null && !saved.trim().isEmpty() && !"null".equals(saved.trim())) return saved.trim();
        return aerialInstalled ? AERIAL : ours;
    }

    /** The fireplace comes back every 3 or 4 scenes. */
    static boolean fireNext(int scenesSinceFire, Random random) {
        return scenesSinceFire >= 3 + random.nextInt(2);
    }

    /** How long a scene stays: at least 40 s (a short clip loops), at most 75 s. */
    static long sceneMillis(double seconds) {
        long ms = Math.round(seconds * 1000);
        if (ms <= 0) return 45_000;
        if (ms < 40_000) return ((40_000 + ms - 1) / ms) * ms;   // whole loops, so it never cuts mid-loop
        return Math.min(ms, 75_000);
    }

    /** The fireplace plays four minutes from a random point (never the last four minutes). */
    static long fireStartMillis(double seconds, Random random) {
        long span = Math.round(seconds * 1000) - FIRE_MS;
        return span <= 0 ? 0 : (long) (random.nextDouble() * span);
    }

    static final long FIRE_MS = 4 * 60_000L;
}
