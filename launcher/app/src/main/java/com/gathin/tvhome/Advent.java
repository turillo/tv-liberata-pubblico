package com.gathin.tvhome;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * TV Liberata 1.1.7, the Advent calendar: 24 boxes, 1 to 24 December, one gift each. A box unlocks at midnight (Rome)
 * of its day, from the date alone (everything is in the APK); it is opened with the remote, and its gift stays for
 * good, after the holidays too. Boxes not opened yet pile up ("Hai N regali da aprire"). Plain Java, tested; the
 * state lives in a {@link SyntaxSettings.Store} (AdventPrefs on the TV).
 */
final class Advent {

    // ---- the gifts ------------------------------------------------------------------------------------------

    static final int COLOR = 0, WALLPAPER = 1, EFFECT = 2, BACKDROP = 3, STYLE = 4, PASSAGE = 5, GREETING = 6;

    /** One box's gift: its day, kind and key (the key names what it turns on). */
    static final class Gift {
        final int day, kind;
        final String key;

        Gift(int day, int kind, String key) {
            this.day = day;
            this.kind = kind;
            this.key = key;
        }
    }

    static final String COLOR_RED = "color_red", COLOR_GOLD = "color_gold", COLOR_ICE = "color_ice",
            COLOR_FIR = "color_fir", COLOR_NIGHT = "color_night";
    static final String WP_MARKET = "wp_market", WP_CRIB = "wp_crib", WP_SNOW = "wp_snow", WP_SQUARES = "wp_squares",
            WP_WORLD = "wp_world", WP_AURORA = "wp_aurora", WP_REINDEER = "wp_reindeer", WP_TREE = "wp_tree";
    static final String GARLAND = "garland", CRYSTALS = "crystals", HAT = "hat", LIGHT_COLORS = "light_colors",
            PHRASE = "phrase", SNOW_AMOUNT = "snow_amount";
    static final String BG_SNOWFLAKE = "bg_snowflake", STYLE_XMAS = "style_xmas";
    static final String COMET = "comet", SLEIGH = "sleigh", GREETINGS = "greetings";
    /** The "Passaggi nel cielo" switch (a choice: 1 on, 0 off), for all the passages at once. */
    static final String PASSAGES = "passages";

    static final List<Gift> GIFTS = Collections.unmodifiableList(Arrays.asList(
            new Gift(1, COLOR, COLOR_RED),
            new Gift(2, WALLPAPER, WP_MARKET),
            new Gift(3, EFFECT, GARLAND),
            new Gift(4, WALLPAPER, WP_CRIB),
            new Gift(5, WALLPAPER, WP_SNOW),
            new Gift(6, EFFECT, CRYSTALS),
            new Gift(7, COLOR, COLOR_GOLD),
            new Gift(8, EFFECT, HAT),
            new Gift(9, WALLPAPER, WP_SQUARES),
            new Gift(10, EFFECT, LIGHT_COLORS),
            new Gift(11, EFFECT, PHRASE),
            new Gift(12, BACKDROP, BG_SNOWFLAKE),
            new Gift(13, COLOR, COLOR_ICE),
            new Gift(14, WALLPAPER, WP_WORLD),
            new Gift(15, EFFECT, SNOW_AMOUNT),
            new Gift(16, WALLPAPER, WP_AURORA),
            new Gift(17, COLOR, COLOR_FIR),
            new Gift(18, PASSAGE, COMET),
            new Gift(19, WALLPAPER, WP_REINDEER),
            new Gift(20, WALLPAPER, WP_TREE),
            new Gift(21, COLOR, COLOR_NIGHT),
            new Gift(22, STYLE, STYLE_XMAS),
            new Gift(23, PASSAGE, SLEIGH),
            new Gift(24, GREETING, GREETINGS)));

    static Gift gift(int day) {
        return GIFTS.get(Math.max(1, Math.min(24, day)) - 1);
    }

    static Gift gift(String key) {
        for (Gift g : GIFTS) if (g.key.equals(key)) return g;
        return null;
    }

    /** The theme colours the gifts add to Temi (Rosso Natale, Oro, Argento ghiaccio, Verde abete, Blu notte). */
    static final String[] COLOR_KEYS = {COLOR_RED, COLOR_GOLD, COLOR_ICE, COLOR_FIR, COLOR_NIGHT};
    static final int[] COLORS = {0xFFC8102E, 0xFFD4A62A, 0xFFB9D7E8, 0xFF2E8B57, 0xFF2F4F9E};

    /** The Christmas wallpaper theme a gift unlocks (Christmas.THEMES), or null. */
    static String wallpaperTheme(String key) {
        switch (key) {
            case WP_MARKET: return Christmas.THEME_MARKET;
            case WP_CRIB: return Christmas.THEME_CRIB;
            case WP_SNOW: return Christmas.THEME_SNOW;
            case WP_SQUARES: return Christmas.THEME_SQUARES;
            case WP_WORLD: return Christmas.THEME_WORLD;
            case WP_AURORA: return Christmas.THEME_AURORA;
            case WP_REINDEER: return Christmas.THEME_REINDEER;
            case WP_TREE: return Christmas.THEME_TREE;
            default: return null;
        }
    }

    // ---- dates ----------------------------------------------------------------------------------------------

    /** How many boxes can be opened on {@code d}: the day in December (at most 24), all 24 in January, none else. */
    static int unlocked(LocalDate d) {
        int m = d.getMonthValue();
        if (m == 12) return Math.min(24, d.getDayOfMonth());
        if (m == 1) return 24;
        return 0;
    }

    /** Days until box {@code day} opens (0 when it is open already). */
    static int daysToOpen(int day, LocalDate d) {
        if (day <= unlocked(d)) return 0;
        LocalDate open = LocalDate.of(Christmas.season(d), 12, day);
        return (int) Math.max(1, ChronoUnit.DAYS.between(d, open));
    }

    /** The Avvento tile on Home and its band: 1 December to 6 January. */
    static boolean tileVisible(LocalDate d) {
        return Christmas.inSeason(d);
    }

    /** The calendar can be opened (Impostazioni, Natale): while the Natale tile is there, from December. */
    static boolean calendarOpen(LocalDate d) {
        return unlocked(d) > 0 && Christmas.tileVisible(d);
    }

    // ---- the state ------------------------------------------------------------------------------------------

    private final SyntaxSettings.Store store;

    Advent(SyntaxSettings.Store store) {
        this.store = store;
    }

    /** The boxes opened this season (a new calendar each December). */
    Set<Integer> opened(LocalDate d) {
        Set<Integer> out = new LinkedHashSet<>();
        String v = store.get("opened_" + Christmas.season(d));
        if (v == null || v.isEmpty()) return out;
        for (String s : v.split(",")) {
            try {
                int n = Integer.parseInt(s.trim());
                if (n >= 1 && n <= 24) out.add(n);
            } catch (NumberFormatException ignored) {
                // skipped
            }
        }
        return out;
    }

    /** Boxes open to the date but not opened yet, oldest first. */
    List<Integer> waiting(LocalDate d) {
        Set<Integer> done = opened(d);
        List<Integer> out = new ArrayList<>();
        for (int day = 1; day <= unlocked(d); day++) if (!done.contains(day)) out.add(day);
        return out;
    }

    /**
     * Opens box {@code day}: false if it is still closed. Its gift becomes the TV's for good (owned does not depend
     * on the season).
     */
    boolean open(int day, LocalDate d) {
        if (day < 1 || day > unlocked(d)) return false;
        Set<Integer> done = opened(d);
        if (done.add(day)) {
            List<String> parts = new ArrayList<>();
            for (int n : done) parts.add(String.valueOf(n));
            store.put("opened_" + Christmas.season(d), String.join(",", parts));
        }
        Set<String> own = owned();
        if (own.add(gift(day).key)) store.put("owned", String.join(",", own));
        return true;
    }

    /** The gifts this TV has, by key. */
    Set<String> owned() {
        Set<String> out = new LinkedHashSet<>();
        String v = store.get("owned");
        if (v != null && !v.isEmpty()) out.addAll(Arrays.asList(v.split(",")));
        return out;
    }

    boolean owns(String key) {
        return owned().contains(key);
    }

    /** A gift's own switch: on by default once owned ("Più tardi" leaves it off). */
    boolean on(String key) {
        if (!owns(key)) return false;
        String v = store.get("on_" + key);
        return v == null || Boolean.parseBoolean(v);
    }

    void setOn(String key, boolean on) {
        store.put("on_" + key, String.valueOf(on));
    }

    /** A gift's chosen option (lights' colours, snow amount), or {@code fallback}. */
    int choice(String key, int fallback) {
        String v = store.get("choice_" + key);
        try {
            return v == null ? fallback : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    void setChoice(String key, int value) {
        store.put("choice_" + key, String.valueOf(value));
    }

    // ---- gift 10, 15: lights' colours and snow amount ---------------------------------------------------------

    static final int LIGHTS_WARM = 0, LIGHTS_MULTI = 1, LIGHTS_WHITE = 2, LIGHTS_BLUE = 3;
    static final int[][] LIGHT_PALETTES = {
            {0xFFFFD27A, 0xFFFFF1D6, 0xFFFFB36B, 0xFFFFE6A8},
            {0xFFFF4D5E, 0xFF4CD787, 0xFFFFD23F, 0xFF5CA8FF},
            {0xFFFFFFFF, 0xFFF2F6FF, 0xFFE8EEFF, 0xFFFFFFFF},
            {0xFF5CA8FF, 0xFF8EC5FF, 0xFF3D7BFF, 0xFFB5DAFF}};

    static final int SNOW_LIGHT = 0, SNOW_NORMAL = 1, SNOW_STORM = 2;

    /** Flakes for a snow amount: light 60%, normal as before, blizzard 180% (fewer on a small TV, see SnowView). */
    static int flakes(int base, int amount) {
        if (amount == SNOW_LIGHT) return Math.max(1, Math.round(base * 0.6f));
        if (amount == SNOW_STORM) return Math.round(base * 1.8f);
        return base;
    }

    // ---- gift 11: a Christmas saying a day, 11 December to 6 January ------------------------------------------

    /** The saying's index for a date (one a day, in order), or -1 outside 11 December - 6 January. */
    static int phraseIndex(LocalDate d, int count) {
        int m = d.getMonthValue(), day = d.getDayOfMonth();
        int n;
        if (m == 12 && day >= 11) n = day - 11;
        else if (m == 1 && day <= 6) n = 21 + day - 1;
        else return -1;
        return count <= 0 ? -1 : n % count;
    }

    // ---- gift 24: hours and minutes to Christmas, 24 December -----------------------------------------------

    /** {hours, minutes} to midnight of the Eve on 24 December, null on any other day. */
    static int[] toChristmas(java.time.LocalDateTime now) {
        if (now.getMonthValue() != 12 || now.getDayOfMonth() != 24) return null;
        long minutes = ChronoUnit.MINUTES.between(now, now.toLocalDate().plusDays(1).atStartOfDay());
        minutes = Math.max(0, minutes);
        return new int[]{(int) (minutes / 60), (int) (minutes % 60)};
    }

    /** The greetings are shown on Home on 24 and 25 December. */
    static boolean greetingsDay(LocalDate d) {
        return d.getMonthValue() == 12 && (d.getDayOfMonth() == 24 || d.getDayOfMonth() == 25);
    }

    // ---- passages in Home's sky -----------------------------------------------------------------------------

    /** Minutes to the next passage: 10-15 (random), 4-6 for the sleigh on 24 December 18-24 and on the 25th. */
    static int[] passageGap(java.time.LocalDateTime now) {
        boolean night = now.getMonthValue() == 12 && ((now.getDayOfMonth() == 24 && now.getHour() >= 18)
                || now.getDayOfMonth() == 25);
        return night ? new int[]{4, 6} : new int[]{10, 15};
    }

    /** The sleigh's busy hours (it then goes more often than the comet). */
    static boolean sleighNight(java.time.LocalDateTime now) {
        return passageGap(now)[0] == 4;
    }
}
