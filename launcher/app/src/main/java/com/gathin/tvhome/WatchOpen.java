package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.util.Arrays;
import java.util.List;

/**
 * 1.4.0: "Apri in [servizio]" and "Trailer" of a title's page. TMDB gives no service's own id for a title, so an app
 * is opened on its search for the title where it accepts one (tried app by app on the kitchen Fire TV and the Sony,
 * see MODIFICHE.md), and on its home otherwise. The trailer opens in SmartTube when it is installed, else in YouTube;
 * with neither, the page offers SmartTube from the Catalogo.
 */
final class WatchOpen {

    /** SmartTube first (no ads), then YouTube for Android TV / Google TV and for Fire TV. */
    static final List<String> TRAILER_APPS = Arrays.asList("org.smarttube.stable", "org.smarttube.beta",
            "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta",
            "com.google.android.youtube.tv", "com.amazon.firetv.youtube");

    private WatchOpen() {
    }

    /** The app's search for {@code title}, where it is known to work; null to open the app itself. */
    static Intent search(String pkg, String title) {
        String q = Uri.encode(title);
        switch (pkg) {
            case "com.netflix.ninja":
                return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.netflix.com/search?q=" + q)).setPackage(pkg);
            default:
                return null;
        }
    }

    /** Opens {@code pkg} on the title (search) or on its home; false when nothing could be opened. */
    static boolean openIn(Activity a, String pkg, String title) {
        Intent s = search(pkg, title);
        if (s != null) {
            try {
                a.startActivity(s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // the app's home below
            }
        }
        return launch(a, pkg);
    }

    static boolean launch(Activity a, String pkg) {
        PackageManager pm = a.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        try {
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    /** The installed app the trailer opens in, or null. */
    static String trailerApp(PackageManager pm) {
        for (String p : TRAILER_APPS) {
            try {
                if (pm.getApplicationInfo(p, 0).enabled) return p;
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                // next
            }
        }
        return null;
    }

    /** Plays the YouTube video {@code key} in {@code pkg}; false when the app refused it. */
    static boolean trailer(Activity a, String pkg, String key) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + key)).setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
