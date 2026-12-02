package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TV Liberata's DNS filter: a local VPN that carries only DNS. The VPN gives Android one DNS server, an address
 * that exists only inside the tunnel; every lookup arrives here, blocked names get "no such domain", the others go
 * to the network's own DNS servers (through a socket outside the tunnel) and their answers come back. No other
 * traffic enters the tunnel, so streaming is untouched. Lists: the bundled base and OTA lists (dumbtv's), HaGeZi's
 * Amazon native tracker list refreshed weekly, and the exceptions set in Impostazioni TV Liberata, Sistema, Filtro.
 * Started by FilterSettings (the switch), at boot (HomeRestore's boot broadcast) and by Android's always-on VPN.
 * <p>
 * 1.3.0: the same service carries the friends' WireGuard tunnel (Friend, FriendVpn, Wg) instead of the filter while
 * that VPN is on: one VPN at a time. Then all traffic goes through the tunnel, the DNS is the configuration's (Proton
 * NetShield) and the filter pauses; with the VPN off the filter comes back by itself.
 */
public final class DnsVpnService extends VpnService {

    private static final String TAG = "TvHome.DnsFilter";
    static final String ACTION_STOP = "com.gathin.tvhome.DNS_STOP";
    private static final String TUN_IP = "10.111.222.1", DNS_IP = "10.111.222.2";
    static final String HAGEZI_URL = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/native.amazon-onlydomains.txt";
    static final long LIST_EVERY = 7 * 24 * 3_600_000L;
    /** Always resolving, whatever a list says: the TV needs them (dumbtv's notes) and Prime Video, Alexa, the Appstore. */
    static final List<String> KEEP = Collections.unmodifiableList(Arrays.asList(
            "atv-ext.amazon.com", "ktpx.amazon.com", "a4k.amazon.com", "m.media-amazon.com", "ecx.images-amazon.com",
            "appstore-tv-prod-na.amazon.com", "mas-ext.amazon.com", "mas-sdk.amazon.com", "aiv-delivery.net",
            "aiv-cdn.net", "device-messaging-na.amazon.com", "amazonalexa.com", "api.amazon.com", "www.amazon.com",
            "googlevideo.com", "youtube.com", "ytimg.com", "github.com", "objects.githubusercontent.com",
            "api.github.com", "release-assets.githubusercontent.com"));

    private static volatile DnsVpnService running;
    /** 1.3.0: what the service runs now: nothing, the DNS filter or the friends' WireGuard tunnel. */
    static final int NONE = 0, FILTER = 1, VPN = 2;
    private static volatile int mode = NONE;
    static final String ACTION_SYNC = "com.gathin.tvhome.DNS_SYNC";
    private int wg = -1;   // wireguard-go's handle, -1: no tunnel
    private String wgConf;   // the configuration the tunnel runs with (never logged)
    private long wgStarted;
    private boolean retryPending;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ScheduledExecutorService watch =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
    private java.util.concurrent.ScheduledFuture<?> watching;
    private ParcelFileDescriptor tun;
    private Thread reader;
    private final ExecutorService forward = Executors.newFixedThreadPool(4);
    private volatile DnsFilter filter = new DnsFilter();
    private volatile InetAddress[] upstream = new InetAddress[0];
    private final Object statsLock = new Object();
    private long blockedCount, totalCount, lastFlush;
    private final LinkedHashMap<String, Integer> top = new LinkedHashMap<>();
    private final List<String> recent = new ArrayList<>();

    /** The DNS filter runs (not the friends' VPN). */
    static boolean isRunning() {
        return running != null && mode == FILTER;
    }

    /** 1.3.0: the friends' WireGuard tunnel runs. */
    static boolean vpnRunning() {
        return running != null && mode == VPN;
    }

    /** 1.3.0: the service follows the settings (the friends' VPN, else the filter, else nothing). Never throws. */
    static void sync(Context c) {
        try {
            if (!FriendVpn.wanted(c) && !FilterSettings.on(c) && running == null) return;
            if (FilterSettings.consent(c) != null) return;   // no VPN consent: nothing can start
            c.startService(new Intent(c, DnsVpnService.class).setAction(ACTION_SYNC));
        } catch (RuntimeException e) {
            Log.w(TAG, "VPN service not reached: " + e.getMessage());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        PowerOnOpen.listen(this);   // "Apri TV Liberata all'accensione" needs a living process: this one
        apply();   // ACTION_STOP (the filter's switch off), ACTION_SYNC and Android's own start alike
        return running == null && !retryPending ? START_NOT_STICKY : START_STICKY;
    }

    /** What should run, from the settings; switched over when it is not what runs. */
    private synchronized void apply() {
        int want = FriendVpn.wanted(this) ? VPN : FilterSettings.on(this) ? FILTER : NONE;
        if (want == mode && running == this
                && (want != VPN || java.util.Objects.equals(wgConf, Friend.vpnConf(this)))) return;
        stop();
        if (want == VPN) {
            if (startWg()) return;
            boolean last = FriendVpn.failed(this);
            Log.w(TAG, "VPN not started" + (last ? ", back to the filter" : ", again in a minute"));
            if (!last) retryLater();
            want = FilterSettings.on(this) ? FILTER : NONE;
        }
        if (want == FILTER) start();
        if (running == null && !retryPending) stopSelf();
    }

    private void retryLater() {
        retryPending = true;
        main.postDelayed(() -> {
            retryPending = false;
            apply();
        }, 60_000);
    }

    // ---- the friends' WireGuard tunnel (1.3.0) -------------------------------------------------------------

    /** Brings the tunnel up from the stored configuration; false when it cannot (counted as a failure). */
    private boolean startWg() {
        String conf = Friend.vpnConf(this);
        if (conf == null) return false;
        ParcelFileDescriptor fd = null;
        try {
            com.wireguard.config.Config cfg = com.wireguard.config.Config.parse(
                    new java.io.BufferedReader(new java.io.StringReader(conf)));
            com.wireguard.config.Interface in = cfg.getInterface();
            Builder b = new Builder().setSession(getString(R.string.friend_vpn_title))
                    .setMtu(in.getMtu().orElse(1280)).setBlocking(true);
            for (com.wireguard.config.InetNetwork a : in.getAddresses()) b.addAddress(a.getAddress(), a.getMask());
            for (InetAddress d : in.getDnsServers()) {
                b.addDnsServer(d);
                b.addRoute(d, d instanceof Inet4Address ? 32 : 128);   // Proton's DNS (10.2.0.1) always in the tunnel
            }
            // The home network stays outside (router, the other TVs, casting, NAS): IPv4 routes minus the local ranges.
            for (com.wireguard.config.Peer p : cfg.getPeers()) {
                for (com.wireguard.config.InetNetwork r : p.getAllowedIps()) {
                    if (r.getAddress() instanceof Inet4Address) {
                        for (String part : WgConf.withoutLocal(r.getAddress().getHostAddress() + "/" + r.getMask())) {
                            String[] x = part.split("/");
                            b.addRoute(x[0], Integer.parseInt(x[1]));
                        }
                    } else {
                        b.addRoute(r.getAddress(), r.getMask());
                    }
                }
            }
            if (!Device.isFireOs()) b.allowBypass();   // the clock's own lookup, as for the filter (1.1.8)
            fd = b.establish();
            if (fd == null) return false;
            int h = Wg.turnOn(this, "tvliberata", fd.detachFd(), cfg.toWgUserspaceString());
            fd = null;   // wireguard-go owns it now
            if (h < 0) return false;
            wg = h;
            wgConf = conf;
            wgStarted = System.currentTimeMillis();
            int v4 = Wg.socket(h, false), v6 = Wg.socket(h, true);
            if (v4 >= 0) protect(v4);
            if (v6 >= 0) protect(v6);
            running = this;
            mode = VPN;
            FriendVpn.state(this, FriendVpn.CONNECTING);
            watching = watch.scheduleWithFixedDelay(this::health, 20, 60, java.util.concurrent.TimeUnit.SECONDS);
            Log.i(TAG, "friends' VPN on");
            return true;
        } catch (Exception e) {
            // never the message: it may quote the configuration
            Log.w(TAG, "VPN tunnel failed: " + e.getClass().getSimpleName());
            return false;
        } finally {
            if (fd != null) try {
                fd.close();
            } catch (IOException ignored) {
                // closed
            }
        }
    }

    /**
     * Once a minute while the tunnel runs: a recent handshake means it works; otherwise a connection through it.
     * When that fails but the network under it works, the tunnel is broken: started again, and after 3 failures the
     * VPN goes off and the filter comes back. Without any network nothing is counted.
     */
    private void health() {
        int h = wg;
        if (h < 0 || mode != VPN) return;
        long now = System.currentTimeMillis();
        long hs = Wg.lastHandshake(h);
        if (hs > 0 && now / 1000 - hs < 150) {
            FriendVpn.ok(this);
            return;
        }
        if (reaches(false)) {
            FriendVpn.ok(this);
            return;
        }
        if (now - wgStarted < 15_000) return;
        if (!reaches(true)) {
            FriendVpn.state(this, FriendVpn.NO_NETWORK);
            return;
        }
        boolean last = FriendVpn.failed(this);
        Log.w(TAG, "VPN tunnel not answering" + (last ? ", back to the filter" : ", restarting it"));
        main.post(() -> {
            stop();
            apply();
        });
    }

    /** A TCP connection to a public resolver: through the tunnel, or ({@code outside}) around it. */
    private boolean reaches(boolean outside) {
        for (String ip : new String[]{"1.1.1.1", "9.9.9.9"}) {
            try (java.net.Socket s = new java.net.Socket()) {
                if (outside && !protect(s)) continue;
                s.connect(new java.net.InetSocketAddress(InetAddress.getByName(ip), 443), 6000);
                return true;
            } catch (IOException | RuntimeException ignored) {
                // next
            }
        }
        return false;
    }

    /** Another app's VPN is up (Proton VPN and the like): the filter waits, paused, instead of taking it over. */
    static boolean otherVpn(Context c) {
        if (running != null) return false;
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            if (cm == null) return false;
            for (Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (RuntimeException ignored) {
            // none seen
        }
        return false;
    }

    // ---- the DNS filter ------------------------------------------------------------------------------------

    private void start() {
        upstream = upstreamServers(this);
        filter = load(this);
        try {
            Builder b = new Builder().setSession(getString(R.string.filter_title)).setMtu(1500)
                    .addAddress(TUN_IP, 32).addDnsServer(DNS_IP).addRoute(DNS_IP, 32).setBlocking(true);
            try {
                b.addDisallowedApplication(getPackageName());   // our own lookups (Updater, lists) go direct
            } catch (Exception ignored) {
                // still fine: the filter forwards them
            }
            // Android TV: the system clock (SntpClient) looks up time.android.com on the Wi-Fi network itself. A VPN
            // that cannot be bypassed forbids that, so after a reboot without the time the TV stayed in the build's
            // year and every HTTPS download failed (Sony, 1 December 2026). Ordinary lookups still go through the
            // filter; only code that picks a network on purpose goes around it. Fire OS keeps its clock another way.
            if (!Device.isFireOs()) b.allowBypass();
            tun = b.establish();
        } catch (RuntimeException e) {
            Log.w(TAG, "VPN not started: " + e.getMessage());
        }
        if (tun == null) {
            Log.w(TAG, "VPN not allowed yet: consent missing");
            return;
        }
        running = this;
        mode = FILTER;
        reader = new Thread(this::loop, "dns-filter");
        reader.start();
        Log.i(TAG, "filter on: " + filter.size() + " domains, upstream " + Arrays.toString(upstream));
        forward.execute(this::refreshLists);
    }

    private void loop() {
        byte[] buf = new byte[32767];
        try (FileInputStream in = new FileInputStream(tun.getFileDescriptor());
             FileOutputStream out = new FileOutputStream(tun.getFileDescriptor())) {
            while (!Thread.currentThread().isInterrupted()) {
                int n = in.read(buf);
                if (n <= 0) continue;
                DnsFilter.Query q = DnsFilter.parse(buf, n);
                if (q == null) continue;
                boolean block = filter.blocks(q.name);
                count(q.name, block);
                if (block) {
                    byte[] nx = DnsFilter.nxdomain(q.dns);
                    if (nx != null) write(out, DnsFilter.reply(q, nx, nx.length));
                } else {
                    forward.execute(() -> resolve(out, q));
                }
            }
        } catch (IOException e) {
            if (running == this) Log.w(TAG, "tunnel closed: " + e.getMessage());
        }
    }

    private void resolve(FileOutputStream out, DnsFilter.Query q) {
        InetAddress[] servers = upstream;
        if (servers.length == 0) servers = fallback();
        for (InetAddress server : servers) {
            try (DatagramSocket s = new DatagramSocket()) {
                protect(s);   // outside the tunnel
                s.setSoTimeout(4000);
                s.send(new DatagramPacket(q.dns, q.dns.length, server, 53));
                byte[] r = new byte[4096];
                DatagramPacket p = new DatagramPacket(r, r.length);
                s.receive(p);
                write(out, DnsFilter.reply(q, r, p.getLength()));
                return;
            } catch (IOException e) {
                // next server
            }
        }
    }

    private static synchronized void write(FileOutputStream out, byte[] packet) {
        try {
            out.write(packet);
        } catch (IOException ignored) {
            // tunnel gone
        }
    }

    private synchronized void stop() {
        if (watching != null) watching.cancel(false);
        watching = null;
        if (wg >= 0) {
            Wg.turnOff(wg);   // closes the tun it owns
            wg = -1;
            wgConf = null;
        }
        boolean wasFilter = mode == FILTER && running == this;
        running = null;
        mode = NONE;
        if (!wasFilter && tun == null) return;
        if (reader != null) reader.interrupt();
        try {
            if (tun != null) tun.close();
        } catch (IOException ignored) {
            // closed
        }
        tun = null;
        flush(true);
    }

    @Override
    public void onRevoke() {
        // 1.3.0: another VPN took over (Proton VPN, say): the filter and the friends' VPN pause with their switches
        // as they are, and come back at Home's next return once that VPN is off (FilterSettings.resume).
        main.removeCallbacksAndMessages(null);
        retryPending = false;
        stop();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        PowerOnOpen.stop(this);
        main.removeCallbacksAndMessages(null);
        stop();
        forward.shutdownNow();
        watch.shutdownNow();
        super.onDestroy();
    }

    // ---- lists ------------------------------------------------------------------------------------------------

    /** The filter as the settings say: base list, OTA list when blocked, HaGeZi's, minus KEEP and the exceptions. */
    static DnsFilter load(Context c) {
        DnsFilter f = new DnsFilter();
        f.addList(raw(c, R.raw.dns_base));
        if (FilterSettings.ota(c)) f.addList(raw(c, R.raw.dns_ota));
        f.addList(read(new File(c.getFilesDir(), "dns_hagezi.txt")));
        Set<String> allow = new HashSet<>(KEEP);
        allow.addAll(FilterSettings.exceptions(c));
        f.setAllowed(allow);
        return f;
    }

    /** Settings changed (Filtro screen): the running filter takes the new lists at once. */
    static void reload(Context c) {
        DnsVpnService s = running;
        if (s != null) s.filter = load(c);
    }

    /** Sistema, Servizi, "Riprova": the lists again now (the running filter takes them; without it, next start). */
    static void refreshNow(Context c) {
        FilterSettings.prefs(c).edit().putLong("lists_updated", 0).apply();
        DnsVpnService s = running;
        if (s != null) s.refreshLists();
        else ServiceStatus.fail(c, ServiceStatus.FILTER_LISTS, "filtro spento");
    }

    private void refreshLists() {
        SharedPreferences p = FilterSettings.prefs(this);
        if (System.currentTimeMillis() - p.getLong("lists_updated", 0) < LIST_EVERY) return;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(HAGEZI_URL).openConnection();
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            c.setRequestProperty("User-Agent", "TVLiberata/" + BuildConfig.VERSION_NAME);
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            String text;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (out.size() > 4_000_000) throw new IOException("lista troppo grande");
                    out.write(buf, 0, n);
                }
                text = new String(out.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                c.disconnect();
            }
            DnsFilter check = new DnsFilter();
            check.addList(text);
            if (check.size() < 10) throw new IOException("lista vuota");
            File f = new File(getFilesDir(), "dns_hagezi.txt"), tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(text.getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) throw new IOException("lista non salvata");
            p.edit().putLong("lists_updated", System.currentTimeMillis()).apply();
            filter = load(this);
            Log.i(TAG, "lists updated: " + filter.size() + " domains");
            ServiceStatus.ok(this, ServiceStatus.FILTER_LISTS);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "lists not updated: " + e.getMessage());
            ServiceStatus.fail(this, ServiceStatus.FILTER_LISTS, e.getMessage() == null ? "errore" : e.getMessage());
        }
    }

    static String raw(Context c, int id) {
        try (InputStream in = c.getResources().openRawResource(id)) {
            return readAll(in);
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static String read(File f) {
        if (!f.isFile()) return "";
        try (InputStream in = new FileInputStream(f)) {
            return readAll(in);
        } catch (IOException e) {
            return "";
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    // ---- upstream ---------------------------------------------------------------------------------------------

    /** The network's own DNS servers (IPv4), read before the VPN is up; none if Android will not say. */
    private static InetAddress[] upstreamServers(Context c) {
        List<InetAddress> out = new ArrayList<>();
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            Network n = cm == null ? null : cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp != null) for (InetAddress a : lp.getDnsServers()) {
                if (a instanceof Inet4Address && !a.getHostAddress().equals(DNS_IP)) out.add(a);
            }
        } catch (RuntimeException ignored) {
            // fallback below
        }
        return out.toArray(new InetAddress[0]);
    }

    private static InetAddress[] fallback() {
        try {
            return new InetAddress[]{InetAddress.getByName("1.1.1.1"), InetAddress.getByName("9.9.9.9")};
        } catch (IOException e) {
            return new InetAddress[0];
        }
    }

    // ---- statistics -------------------------------------------------------------------------------------------

    private void count(String name, boolean blocked) {
        synchronized (statsLock) {
            totalCount++;
            if (blocked) {
                blockedCount++;
                String n = name.toLowerCase(java.util.Locale.ROOT);
                Integer v = top.get(n);
                top.put(n, v == null ? 1 : v + 1);
                recent.remove(n);
                recent.add(0, n);
                if (recent.size() > 30) recent.remove(recent.size() - 1);
                if (top.size() > 200) top.remove(top.keySet().iterator().next());
            }
        }
        flush(false);
    }

    private void flush(boolean now) {
        long t = System.currentTimeMillis();
        if (!now && t - lastFlush < 30_000) return;
        lastFlush = t;
        Map<String, Integer> snapshot;
        List<String> rec;
        long b, all;
        synchronized (statsLock) {
            snapshot = new LinkedHashMap<>(top);
            rec = new ArrayList<>(recent);
            b = blockedCount;
            all = totalCount;
            blockedCount = 0;
            totalCount = 0;
        }
        FilterSettings.addStats(this, b, all, snapshot, rec);
        synchronized (statsLock) {
            top.clear();
        }
    }
}
