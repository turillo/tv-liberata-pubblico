package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

/** 1.3.0: the friends of Syntax: the signed request, the answer, unlock and lock, the .conf, the secret catalogue. */
public class FriendTest {

    private static final String CODE = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final long DAY = Friend.DAY;

    // A made-up configuration in Proton's format (keys are random test values, not a real account).
    static final String CONF = "[Interface]\n# Key for TV\n# Bouncing = 1\n# NetShield = 2\n# Moderate NAT = off\n"
            + "PrivateKey = oK56DE9Ue9zK76rAc8pBl6opph+1v36lm7cXXsQKrQM=\nAddress = 10.2.0.2/32\nDNS = 10.2.0.1\n\n"
            + "[Peer]\n# CH#12\nPublicKey = GtL7fZc/bLnqZldpVofMCD6hDjrK28SsdLxevJ+qtKU=\nAllowedIPs = 0.0.0.0/0\n"
            + "Endpoint = 192.0.2.10:51820\n";

    @Test
    public void theSignatureIsHmacSha256OfCodeAndTime() {
        // The same value as Python's hmac and as Code.gs (test-code.js checks the receiver against it too).
        assertEquals("259a30cb37c17b18b3906c2cede83ba718509e6c44a11ae7a29dd6f4758f30fe",
                Friend.signature("segreto-di-prova-123456789", CODE, 1764700000L));
        assertFalse(Friend.signature("s", CODE, 1).equals(Friend.signature("s", CODE, 2)));
        assertFalse(Friend.signature("s", CODE, 1).equals(Friend.signature("t", CODE, 1)));
    }

    @Test
    public void theRequestNeverCarriesTheSecret() {
        String body = Friend.request("segreto-di-prova-123456789", CODE, 1764700000L);
        assertFalse(body.contains("segreto-di-prova"));
        assertTrue(body.contains("\"azione\":\"segreto\""));
        assertTrue(body.contains("\"codice\":\"" + CODE + "\""));
        assertTrue(body.contains("\"ora\":1764700000"));
        assertTrue(body.contains("\"firma\":\"" + Friend.signature("segreto-di-prova-123456789", CODE, 1764700000L) + "\""));
    }

    @Test
    public void theAnswer() {
        Friend.Reply yes = Friend.Reply.parse("{\"segreto\":true,\"vpn\":\"[Interface]\\nPrivateKey = x\"}");
        assertNotNull(yes);
        assertTrue(yes.secret);
        assertTrue(yes.vpn.startsWith("[Interface]\n"));
        Friend.Reply no = Friend.Reply.parse("{\"segreto\":false,\"vpn\":\"leaked?\"}");
        assertFalse(no.secret);
        assertNull(no.vpn);   // never kept without the tick
        assertNull(Friend.Reply.parse("{\"segreto\":true,\"vpn\":\"\"}").vpn);
        assertNull(Friend.Reply.parse("errore: non autorizzato"));
        assertNull(Friend.Reply.parse("{\"altro\":1}"));
        assertNull(Friend.Reply.parse("{\"segreto\":\"si\"}"));
        assertNull(Friend.Reply.parse(null));
    }

    @Test
    public void unlockAndLock() {
        long now = 1_800_000_000_000L;
        Friend.Reply yes = new Friend.Reply(true, CONF), no = new Friend.Reply(false, null);
        assertEquals(Friend.SAVE, Friend.decide(yes, 0, now));
        assertEquals(Friend.LOCK, Friend.decide(no, now - DAY, now));   // unticked or row gone: everything goes
        assertEquals(Friend.KEEP, Friend.decide(null, now - 6 * DAY, now));   // no network: the last answer holds
        assertEquals(Friend.LOCK, Friend.decide(null, now - 7 * DAY, now));   // ... for 7 days at most
        assertEquals(Friend.KEEP, Friend.decide(null, 0, now));   // never unlocked: nothing to do
        // A clock behind (a TV booting before NTP, the Sony's 2023): no lock, so no popup again the day after.
        assertEquals(Friend.KEEP, Friend.decide(null, now, now - 365 * DAY));
        assertEquals(Friend.LOCK, Friend.decide(no, now, now - 365 * DAY));   // a real "no" still locks
        assertTrue(Friend.valid(now - 6 * DAY, now));
        assertFalse(Friend.valid(now - 7 * DAY, now));
        assertFalse(Friend.valid(now + 2 * DAY, now));   // a clock set back does not stretch the 7 days
        assertFalse(Friend.valid(0, now));
    }

    @Test
    public void theStoredStateRoundTrips() {
        Friend.State s = new Friend.State(true, CONF, 123456789L);
        Friend.State back = Friend.State.parse(s.json());
        assertTrue(back.secret);
        assertEquals(CONF, back.vpn);
        assertEquals(123456789L, back.ok);
        Friend.State empty = Friend.State.parse(new Friend.State(false, null, 0).json());
        assertFalse(empty.secret);
        assertNull(empty.vpn);
    }

    @Test
    public void protonsConf() {
        WgConf w = WgConf.parse(CONF);
        assertNotNull(w);
        assertEquals("CH#12", w.server);
        assertEquals("CH", w.country);
        assertEquals(2, w.netShield);
        assertEquals("192.0.2.10", w.endpointHost);
        assertEquals("Svizzera · CH#12", w.place(Locale.ITALIAN));
        assertNotNull(WgConf.parse(CONF.replace("\n", "\r\n")));
        // Secure Core: the exit country is the second one.
        assertEquals("IT", WgConf.parse(CONF.replace("# CH#12", "# CH-IT#3")).country);
        // A host name gives the country when the comment is missing.
        WgConf named = WgConf.parse(CONF.replace("# CH#12\n", "").replace("192.0.2.10", "nl-21.protonvpn.net"));
        assertEquals("NL", named.country);
        assertEquals("Paesi Bassi", named.place(Locale.ITALIAN));
        assertEquals("server WireGuard", WgConf.parse(CONF.replace("# CH#12\n", "")).place(Locale.ITALIAN));
    }

    /** The home network stays out of the tunnel: every address outside the local ranges, and none inside. */
    @Test
    public void theHomeNetworkStaysOutside() {
        List<String> r = WgConf.withoutLocal("0.0.0.0/0");
        assertTrue(r.size() > 10 && r.size() < 60);
        assertTrue(inside(r, "8.8.8.8"));
        assertTrue(inside(r, "34.117.59.81"));
        assertTrue(inside(r, "11.0.0.1"));
        assertTrue(inside(r, "172.32.0.1"));
        assertTrue(inside(r, "192.169.0.1"));
        assertFalse(inside(r, "192.168.1.1"));
        assertFalse(inside(r, "10.2.0.1"));   // Proton's DNS gets its own /32 route in DnsVpnService
        assertFalse(inside(r, "172.20.1.1"));
        assertFalse(inside(r, "169.254.1.1"));
        assertFalse(inside(r, "239.255.255.250"));   // SSDP
        long covered = 0;
        for (String c : r) covered += 1L << (32 - WgConf.cidr(c)[1]);
        long local = (1L << 24) + (1L << 20) + (1L << 16) + (1L << 16) + (1L << 28) + (1L << 28) + (1L << 22);
        assertEquals((1L << 32) - local, covered);   // no overlaps, nothing lost
        assertEquals(java.util.Collections.singletonList("8.8.8.0/24"), WgConf.withoutLocal("8.8.8.0/24"));
        assertTrue(WgConf.withoutLocal("192.168.1.0/24").isEmpty());
        assertTrue(WgConf.withoutLocal("x").isEmpty());
    }

    private static boolean inside(List<String> cidrs, String ip) {
        long a = WgConf.cidr(ip + "/32")[0];
        for (String c : cidrs) {
            long[] x = WgConf.cidr(c);
            if (a >= x[0] && a < x[0] + (1L << (32 - x[1]))) return true;
        }
        return false;
    }

    @Test
    public void anIncompleteConfIsRefused() {
        assertNull(WgConf.parse(null));
        assertNull(WgConf.parse(""));
        assertNull(WgConf.parse("ciao"));
        assertNull(WgConf.parse(CONF.replace("PrivateKey = oK56DE9Ue9zK76rAc8pBl6opph+1v36lm7cXXsQKrQM=\n", "")));
        assertNull(WgConf.parse(CONF.replace("oK56DE9Ue9zK76rAc8pBl6opph+1v36lm7cXXsQKrQM=", "corta")));
        assertNull(WgConf.parse(CONF.replace("Endpoint = 192.0.2.10:51820\n", "")));
        assertNull(WgConf.parse(CONF.replace("AllowedIPs = 0.0.0.0/0\n", "")));
        assertNull(WgConf.parse(CONF.replace("Address = 10.2.0.2/32\n", "")));
    }

    @Test
    public void theHandshakeFromWireguardGo() {
        String uapi = "private_key=00\nlisten_port=0\npublic_key=11\nendpoint=192.0.2.10:51820\n"
                + "last_handshake_time_sec=1764700100\nlast_handshake_time_nsec=5\npublic_key=22\nlast_handshake_time_sec=1764700200\n";
        assertEquals(1764700200L, Wg.lastHandshake(uapi));
        assertEquals(0L, Wg.lastHandshake("last_handshake_time_sec=0\n"));
        assertEquals(0L, Wg.lastHandshake((String) null));
    }

    @Test
    public void threeFailuresAndTheFilterIsBack() {
        assertFalse(FriendVpn.giveUp(1));
        assertFalse(FriendVpn.giveUp(2));
        assertTrue(FriendVpn.giveUp(3));
    }

    @Test
    public void secretAppsOnlyForFriends() {
        String json = "{\"versione\":3,\"app\":[{\"id\":\"a\",\"nome\":\"A\",\"pacchetto\":\"p.a\",\"tipo\":\"store\"},"
                + "{\"id\":\"b\",\"nome\":\"B\",\"pacchetto\":\"p.b\",\"tipo\":\"store\",\"segreto\":true,\"piattaforme\":[\"fireos\"]}],"
                + "\"app_amici\":[{\"id\":\"c\",\"nome\":\"C\",\"pacchetto\":\"p.c\",\"tipo\":\"store\",\"nota\":\"n\"}]}";
        List<Catalog.App> all = Catalog.parse(json);
        assertEquals(3, all.size());
        assertFalse(all.get(0).secret);
        assertTrue(all.get(1).secret);
        assertTrue(all.get(2).secret);
        assertEquals("n", all.get(2).note);
        assertEquals(1, Catalog.visible(all, "fireos", false).size());
        assertEquals(3, Catalog.visible(all, "fireos", true).size());
        assertEquals(2, Catalog.visible(all, "androidtv", true).size());
    }

    /** The published catalogue: DarkMate only for friends, out of the list older versions read; Proton VPN for all. */
    @Test
    public void theBundledCatalogue() throws Exception {
        String json = new String(Files.readAllBytes(new File("src/main/res/raw/catalogo.json").toPath()), StandardCharsets.UTF_8);
        List<Catalog.App> all = Catalog.parse(json);
        Catalog.App dark = null, proton = null;
        for (Catalog.App a : all) {
            if ("darkmate".equals(a.id)) dark = a;
            if ("protonvpn".equals(a.id)) proton = a;
        }
        assertNotNull(dark);
        assertTrue(dark.secret);
        assertNotNull(proton);
        assertFalse(proton.secret);
        assertTrue(proton.store());
        assertEquals("ch.protonvpn.android", proton.pkg);
        assertTrue(proton.on("fireos") && proton.on("androidtv"));
        assertTrue(proton.note.contains("filtro di TV Liberata va in pausa"));
        // What 1.2.0 and older read ("app" only) has no DarkMate.
        Object root = MiniJson.parse(json);
        for (Object o : MiniJson.list(root, "app")) assertFalse("darkmate".equals(MiniJson.str(o, "id")));
        assertTrue(Catalog.format(json) >= 3);
    }
}
