package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.4.0, "Da guardare": the Italian streaming services, from TMDB's watch providers (region IT, data from JustWatch)
 * to the apps that play them on Fire TV, Android TV and Google TV. A title counts only when it is "flatrate" (in the
 * subscription) on a service whose app is installed and that the owner keeps on (WatchPrefs). Amazon Channels
 * (Paramount+ Amazon Channel and the like) are extra subscriptions inside Prime Video, so they are not Prime Video.
 * DAZN has no provider on TMDB for Italy: it is listed for the apps, and never matches a title.
 */
final class WatchServices {

    static final class Service {
        final String key, name;
        final List<Integer> providers;
        final List<String> packages;

        Service(String key, String name, Integer[] providers, String... packages) {
            this.key = key;
            this.name = name;
            this.providers = Collections.unmodifiableList(Arrays.asList(providers));
            this.packages = Collections.unmodifiableList(Arrays.asList(packages));
        }
    }

    /** In TMDB's display order for Italy. Packages checked on the kitchen Fire TV and the Sony (December 2026). */
    static final List<Service> ALL = Collections.unmodifiableList(Arrays.asList(
            new Service("netflix", "Netflix", new Integer[]{8, 1796}, "com.netflix.ninja"),
            new Service("prime", "Prime Video", new Integer[]{119, 9, 2100},
                    "com.amazon.amazonvideo.livingroom", "com.amazon.firebat"),
            new Service("disney", "Disney+", new Integer[]{337}, "com.disney.disneyplus"),
            new Service("now", "NOW", new Integer[]{39}, "com.nowtv.it"),
            new Service("raiplay", "RaiPlay", new Integer[]{222}, "it.rainet.androidtv"),
            new Service("mediaset", "Mediaset Infinity", new Integer[]{359, 110},
                    "it.mediaset.infinitytv", "it.mediaset.infinitytv1"),
            new Service("paramount", "Paramount+", new Integer[]{531}, "com.cbs.ott", "com.cbs.ca"),
            new Service("appletv", "Apple TV+", new Integer[]{350}, "com.apple.atve.androidtv.appletv",
                    "com.apple.atve.sony.appletv", "com.apple.atve.amazon.appletv"),
            new Service("max", "HBO Max", new Integer[]{1899}, "com.wbd.stream", "com.hbo.hbonow"),
            new Service("discovery", "discovery+", new Integer[]{524},
                    "com.discoveryplus.tv.android", "com.discoveryplus.mitv"),
            new Service("rakuten", "Rakuten TV", new Integer[]{35}, "tv.wuaki.apptv"),
            new Service("pluto", "Pluto TV", new Integer[]{300}, "tv.pluto.android"),
            new Service("crunchyroll", "Crunchyroll", new Integer[]{283}, "com.crunchyroll.crunchyroid"),
            new Service("timvision", "TIMVISION", new Integer[]{109}, "it.tim.timvision", "it.telecomitalia.timvision"),
            new Service("dazn", "DAZN", new Integer[]{}, "com.dazn")));

    private WatchServices() {
    }

    /** 1.4.2: the services the owner can pick in Settings, app or not (DAZN has no titles on TMDB: not listed). */
    static List<Service> selectable() {
        List<Service> out = new ArrayList<>();
        for (Service s : ALL) if (!s.providers.isEmpty()) out.add(s);
        return out;
    }

    /** discover's with_watch_providers for {@code keys} ("8|1796|337"); every service's when none is on. */
    static String providerFilter(Collection<String> keys) {
        StringBuilder b = new StringBuilder();
        for (Service s : ALL) {
            if (!keys.contains(s.key)) continue;
            for (int p : s.providers) {
                if (b.length() > 0) b.append('|');
                b.append(p);
            }
        }
        return b.length() > 0 ? b.toString() : providerFilter();
    }

    static Service byKey(String key) {
        for (Service s : ALL) if (s.key.equals(key)) return s;
        return null;
    }

    /** The service a TMDB provider id belongs to, or null (Amazon Channels, stores, services not in the table). */
    static Service byProvider(int provider) {
        for (Service s : ALL) if (s.providers.contains(provider)) return s;
        return null;
    }

    /** Every provider id the table knows, for discover's with_watch_providers ("8|119|..."). */
    static String providerFilter() {
        StringBuilder b = new StringBuilder();
        for (Service s : ALL) {
            for (int p : s.providers) {
                if (b.length() > 0) b.append('|');
                b.append(p);
            }
        }
        return b.toString();
    }

    /** The services of {@code providers}, without repeats and in the table's order. */
    static List<Service> of(Collection<Integer> providers) {
        Set<Service> out = new LinkedHashSet<>();
        for (Service s : ALL) {
            for (int p : s.providers) if (providers.contains(p)) out.add(s);
        }
        return new ArrayList<>(out);
    }

    /** The first of a service's packages in {@code installed}, or null. */
    static String installedPackage(Service s, Collection<String> installed) {
        for (String p : s.packages) if (installed.contains(p)) return p;
        return null;
    }

    /** The keys of the services with an installed app (enabled), for the settings page and the filter. */
    static List<String> installed(Collection<String> installedPackages) {
        List<String> out = new ArrayList<>();
        for (Service s : ALL) if (installedPackage(s, installedPackages) != null) out.add(s.key);
        return out;
    }

    /** The enabled packages of this device among the table's apps (one PackageManager call each, off the main thread). */
    static Set<String> installedPackages(Context c) {
        Set<String> out = new LinkedHashSet<>();
        PackageManager pm = c.getPackageManager();
        for (Service s : ALL) {
            for (String p : s.packages) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                    if (ai.enabled) out.add(p);
                } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                    // not here
                }
            }
        }
        return out;
    }
}
