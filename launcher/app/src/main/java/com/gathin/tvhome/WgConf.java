package com.gathin.tvhome;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.3.0: what the Sistema page and Home show about a WireGuard configuration (a Proton VPN .conf), read without the
 * WireGuard library so it can be tested on the JVM: whether it has what a tunnel needs, the server ("CH#12", from the
 * comment Proton writes under [Peer]), its country and the NetShield level. The tunnel itself is built by the
 * library's own parser (DnsVpnService). Never logs, never keeps the private key.
 */
final class WgConf {

    private static final Pattern SERVER = Pattern.compile("^#\\s*([A-Z]{2})(?:-([A-Z]{2}))?#(\\d+)\\s*$");
    private static final Pattern NETSHIELD = Pattern.compile("^#\\s*NetShield\\s*=\\s*(\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9+/]{42}[AEIMQUYcgkosw480]=$");

    /** "CH#12", or null. */
    final String server;
    /** ISO country of the exit server ("CH"), or null. */
    final String country;
    /** The endpoint's host (an address or a name). */
    final String endpointHost;
    /** Proton's NetShield: 0 off, 1 malware, 2 ads, trackers and malware; -1 not said. */
    final int netShield;

    private WgConf(String server, String country, String endpointHost, int netShield) {
        this.server = server;
        this.country = country;
        this.endpointHost = endpointHost;
        this.netShield = netShield;
    }

    /** The configuration's summary, or null when it lacks what a tunnel needs. Plain Java, tested. */
    static WgConf parse(String conf) {
        if (conf == null || conf.length() > 8000) return null;
        String section = "", server = null, country = null, host = null;
        int shield = -1;
        boolean privateKey = false, address = false, publicKey = false, allowed = false, endpoint = false;
        for (String raw : conf.replace("\r", "").split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("[")) {
                section = line.toLowerCase(Locale.ROOT);
                continue;
            }
            if (line.startsWith("#")) {
                Matcher m = NETSHIELD.matcher(line);
                if (m.find()) shield = Integer.parseInt(m.group(1));
                m = SERVER.matcher(line);
                if ("[peer]".equals(section) && server == null && m.matches()) {
                    server = line.substring(1).trim();
                    country = m.group(2) != null ? m.group(2) : m.group(1);
                }
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim().toLowerCase(Locale.ROOT), v = line.substring(eq + 1).trim();
            if ("[interface]".equals(section)) {
                if ("privatekey".equals(k)) privateKey = KEY.matcher(v).matches();
                if ("address".equals(k)) address = !v.isEmpty();
            } else if ("[peer]".equals(section)) {
                if ("publickey".equals(k)) publicKey = KEY.matcher(v).matches();
                if ("allowedips".equals(k)) allowed = !v.isEmpty();
                if ("endpoint".equals(k)) {
                    int colon = v.lastIndexOf(':');
                    if (colon > 0) {
                        host = v.substring(0, colon).replace("[", "").replace("]", "");
                        endpoint = !host.isEmpty();
                    }
                }
            }
        }
        if (!privateKey || !address || !publicKey || !allowed || !endpoint) return null;
        if (country == null) {   // "ch-12.protonvpn.net" and the like
            Matcher m = Pattern.compile("^([a-z]{2})-\\d+\\.").matcher(host.toLowerCase(Locale.ROOT));
            if (m.find()) country = m.group(1).toUpperCase(Locale.ROOT);
        }
        return new WgConf(server, country, host, shield);
    }

    /**
     * What stays out of the tunnel: the home network (router, the other TVs sharing wallpapers, casting, a NAS),
     * link-local and multicast (mDNS, SSDP). The same idea as the WireGuard app's "Exclude private IPs".
     */
    static final String[] LOCAL = {"10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16", "224.0.0.0/4",
            "240.0.0.0/4", "100.64.0.0/10"};

    /**
     * An IPv4 route ("a.b.c.d/n") minus the LOCAL ranges, as the smallest list of CIDRs; the configuration's DNS servers
     * (Proton's 10.2.0.1, inside 10/8) are routed into the tunnel separately. Plain Java, tested.
     */
    static java.util.List<String> withoutLocal(String cidr) {
        java.util.List<String> out = new java.util.ArrayList<>();
        long[][] ex = new long[LOCAL.length][];
        for (int i = 0; i < LOCAL.length; i++) ex[i] = cidr(LOCAL[i]);
        long[] c = cidr(cidr);
        if (c == null) return out;
        split(c[0], (int) c[1], ex, out);
        return out;
    }

    private static void split(long base, int len, long[][] ex, java.util.List<String> out) {
        long size = 1L << (32 - len), end = base + size - 1;
        boolean overlap = false;
        for (long[] e : ex) {
            long es = e[0], ee = e[0] + (1L << (32 - e[1])) - 1;
            if (es <= base && end <= ee) return;   // wholly local
            if (es <= end && base <= ee) overlap = true;
        }
        if (!overlap) {
            out.add(((base >> 24) & 255) + "." + ((base >> 16) & 255) + "." + ((base >> 8) & 255) + "." + (base & 255) + "/" + len);
            return;
        }
        split(base, len + 1, ex, out);
        split(base + size / 2, len + 1, ex, out);
    }

    /** {base, length} of an IPv4 CIDR, or null. */
    static long[] cidr(String s) {
        try {
            String[] p = s.trim().split("/");
            String[] q = p[0].split("\\.");
            if (q.length != 4) return null;
            long a = 0;
            for (String x : q) {
                int v = Integer.parseInt(x);
                if (v < 0 || v > 255) return null;
                a = a << 8 | v;
            }
            int len = p.length > 1 ? Integer.parseInt(p[1]) : 32;
            if (len < 0 || len > 32) return null;
            long mask = len == 0 ? 0 : (0xFFFFFFFFL << (32 - len)) & 0xFFFFFFFFL;
            return new long[]{a & mask, len};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** "Svizzera · CH#12", "Svizzera", "CH#12" or "server WireGuard". */
    String place(Locale lang) {
        String name = country == null ? null : new Locale("", country).getDisplayCountry(lang);
        if (name != null && (name.isEmpty() || name.equalsIgnoreCase(country))) name = null;
        if (name != null && server != null) return name + " · " + server;
        if (name != null) return name;
        if (server != null) return server;
        return "server WireGuard";
    }
}
