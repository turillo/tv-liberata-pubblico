package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1.1.7: what "Usalo ora" and "Più tardi" do with an Advent gift. Colours, the menus' background and the menu style
 * go to Temi at once; a wallpaper theme joins the Christmas themes and a few photos come down now (the first one is
 * put on Home as soon as it is there); Home's effects and passages turn on and Home comes back to show them.
 */
final class AdventGifts {

    private static final String TAG = "TvHome.Advent";
    private static final ExecutorService FETCH = Executors.newSingleThreadExecutor();
    /** A passage to fly at Home's next return (the gift just opened), read once by Home. */
    static volatile String passageNow;

    private AdventGifts() {
    }

    /** Whether the gift is in use now (the card then says "Già attivo"). */
    static boolean inUse(Context c, Advent.Gift g) {
        Advent a = AdventPrefs.get(c);
        switch (g.kind) {
            case Advent.COLOR:
                return Theme.color(c) == Advent.COLORS[indexOfColor(g.key)];
            case Advent.BACKDROP:
                return Theme.backdrop(c) == Theme.BG_SNOWFLAKE;
            case Advent.STYLE:
                return Theme.savedStyle(c) == Theme.XMAS;
            case Advent.WALLPAPER: {
                String theme = Advent.wallpaperTheme(g.key);
                return theme != null && SyntaxPrefs.get(c).xmasThemes().contains(theme) && a.on(g.key);
            }
            default:
                return a.on(g.key);
        }
    }

    private static int indexOfColor(String key) {
        for (int i = 0; i < Advent.COLOR_KEYS.length; i++) if (Advent.COLOR_KEYS[i].equals(key)) return i;
        return 0;
    }

    /** Whether a gift is only seen on Home with the Christmas mode on (snow, lights, the garland ...). */
    static boolean needsChristmas(Advent.Gift g) {
        return g.kind == Advent.EFFECT || g.kind == Advent.WALLPAPER;
    }

    /**
     * "Usalo ora". Returns true when Home should come forward to show it (effects, passages, greetings, wallpapers).
     */
    static boolean use(Activity a, Advent.Gift g) {
        Advent advent = AdventPrefs.get(a);
        advent.setOn(g.key, true);
        switch (g.kind) {
            case Advent.COLOR:
                Theme.setColor(a, Advent.COLORS[indexOfColor(g.key)]);
                return false;
            case Advent.BACKDROP:
                Theme.setBackdrop(a, Theme.BG_SNOWFLAKE);
                return false;
            case Advent.STYLE:
                Theme.setStyle(a, Theme.XMAS);
                return false;
            case Advent.WALLPAPER:
                wallpapers(a, Advent.wallpaperTheme(g.key));
                return true;
            case Advent.PASSAGE:
                passageNow = g.key;
                return true;
            default:
                return true;
        }
    }

    /** "Più tardi": the gift stays, off, in its menu (Natale, Temi, Sfondi natalizi). */
    static void later(Context c, Advent.Gift g) {
        if (g.kind == Advent.EFFECT || g.kind == Advent.PASSAGE || g.kind == Advent.WALLPAPER) {
            AdventPrefs.get(c).setOn(g.key, false);
        }
        // Colours, the menus' background and the style are simply added to Temi, not chosen.
    }

    /** A wallpaper theme: ticked among the Christmas themes, a few photos now, the first put on Home. */
    private static void wallpapers(Context context, String theme) {
        if (theme == null) return;
        Context c = context.getApplicationContext();
        SyntaxSettings s = SyntaxPrefs.get(c);
        s.setXmasTheme(theme, true);
        s.setXmasSwitch(SyntaxSettings.XMAS_WALLPAPERS, true);
        File archive = WallpaperLibrary.archive(c);
        FETCH.execute(() -> {
            String first = new WallpaperFetcher(c, archive).runChristmasTheme(theme);
            Log.i(TAG, "Advent wallpapers (" + theme + "): first " + first);
            // Home shows this photo at its next turn (WallpaperPlayer.showNext), with the Christmas mode on.
            if (first != null) WallpaperPlayer.showNext = first;
        });
    }

    /** Home, now (to show an effect just turned on). */
    static void goHome(Activity a) {
        a.startActivity(new Intent(a, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        a.finish();
    }
}
