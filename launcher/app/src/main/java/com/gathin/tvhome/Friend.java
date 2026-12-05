package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 1.3.0, the friends of Syntax: a TV whose row in the cartolina's Sheet has "Segreto" ticked is unlocked (secret apps
 * in the catalogue and, with a WireGuard configuration in the "VPN" column, the VPN on Home). Asked at boot and once
 * a day, only with the cartolina on; the request is signed (HMAC of the TV's code and the time with the cartolina's
 * secret, which never travels) and the receiver answers only {segreto, vpn}. The answer is kept encrypted
 * (FriendStore). Unticked, or the row gone: everything goes at the next check (configuration wiped, VPN off, secret
 * apps hidden). Without the network the last answer holds for at most 7 days. Nothing of it is ever logged.
 * <p>
 * Nobody who is not unlocked sees any of this: no line, no menu, no word.
 */
final class Friend {

    private static final String TAG = "TvHome.Friend";
    static final String PREFS = "amico";
    static final long DAY = 24L * 60 * 60 * 1000, KEEP_MS = 7 * DAY, RETRY_MS = 15 * 60 * 1000L;
    static final int SAVE = 1, KEEP = 0, LOCK = -1;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    /** The decrypted state, in memory once read: {secret, vpn, ok}. Null: not read yet. */
    private static volatile State cache;

    private Friend() {
    }

    /** The stored answer. */
    static final class State {
        final boolean secret;
        final String vpn;
        final long ok;

        State(boolean secret, String vpn, long ok) {
            this.secret = secret;
            this.vpn = vpn;
            this.ok = ok;
        }

        String json() {
            return "{\"segreto\":" + secret + ",\"vpn\":\"" + Cartolina.escape(vpn == null ? "" : vpn) + "\",\"ok\":" + ok + "}";
        }

        static State parse(String json) {
            Object o = MiniJson.parse(json);
            if (!(o instanceof java.util.Map)) return null;
            Object s = ((java.util.Map<?, ?>) o).get("segreto");
            String vpn = MiniJson.str(o, "vpn");
            return new State(Boolean.TRUE.equals(s), vpn == null || vpn.trim().isEmpty() ? null : vpn,
                    (long) MiniJson.number(o, "ok", 0));
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static State state(Context c) {
        State s = cache;
        if (s == null) {
            String t = FriendStore.read(c);
            s = t == null ? null : State.parse(t);
            if (s == null) s = new State(false, null, 0);
            cache = s;
        }
        return s;
    }

    /** The owner's test over adb: "si", "no" or "" (the Sheet decides). */
    static String forced(Context c) {
        return prefs(c).getString("forza", "");
    }

    /** Unlocked now: forced by the owner's test, or a ticked row confirmed within the last 7 days. */
    static boolean unlocked(Context c) {
        String f = forced(c);
        if ("si".equals(f)) return true;
        if ("no".equals(f)) return false;
        State s = state(c);
        return s.secret && valid(s.ok, System.currentTimeMillis());
    }

    /** A confirmation still good: less than 7 days old (and not from the future: a clock set back). Tested. */
    static boolean valid(long ok, long now) {
        return ok > 0 && now - ok < KEEP_MS && ok - now < DAY;
    }

    /** The WireGuard configuration, only while unlocked; null otherwise. Never log it. */
    static String vpnConf(Context c) {
        if (!unlocked(c)) return null;
        String v = state(c).vpn;
        return v == null || WgConf.parse(v) == null ? null : v;
    }

    static boolean vpnReady(Context c) {
        return vpnConf(c) != null;
    }

    // ---- the check -----------------------------------------------------------------------------------------

    /** Boot ({@code force}) and Home's return (at most once a day; after a failure, again in 15 minutes). */
    static void check(Context context, boolean force) {
        Context c = context.getApplicationContext();
        if (!forced(c).isEmpty()) return;   // the owner's test holds until "--es segreto auto"
        if (!Cartolina.enabled() || !Cartolina.on(c)) {
            if (FriendStore.exists(c) || cache != null && cache.secret) lock(c, "cartolina spenta");
            return;
        }
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        long wait = p.getBoolean("fallito", false) ? RETRY_MS : DAY;
        if (!force && Math.abs(now - p.getLong("tentato", 0)) < wait) return;
        p.edit().putLong("tentato", now).apply();
        WORKER.execute(() -> run(c));
    }

    private static void run(Context c) {
        long now = System.currentTimeMillis();
        Reply r = null;
        try {
            String body = request(BuildConfig.CARTOLINA_SECRET, Cartolina.code(c), now / 1000);
            r = Reply.parse(Cartolina.post(BuildConfig.CARTOLINA_URL, body));
        } catch (Exception e) {
            Log.i(TAG, "check not done: " + e.getClass().getSimpleName());
        }
        prefs(c).edit().putBoolean("fallito", r == null).apply();
        State s = state(c);
        switch (decide(r, s.ok, now)) {
            case SAVE:
                boolean was = unlocked(c), hadVpn = vpnReady(c);
                State n = new State(true, r.vpn, now);
                if (FriendStore.write(c, n.json())) cache = n;
                if (was != unlocked(c) || hadVpn != vpnReady(c) || !java.util.Objects.equals(s.vpn, n.vpn)) changed(c);
                break;
            case LOCK:
                // Only a real "no" from the Sheet means a new unlock later shows the popup again: 7 days without an
                // answer (network, a wrong clock) lock too, but the TV is still the same friend.
                if (r == null) lock(c, "nessuna conferma da 7 giorni", false);
                else lock(c, "non sbloccata");
                break;
            default:
                break;
        }
    }

    /** What a check leads to. Plain Java, tested. */
    static int decide(Reply r, long lastOk, long now) {
        if (r != null) return r.secret ? SAVE : LOCK;
        if (lastOk > 0 && lastOk - now >= DAY) return KEEP;   // the clock is behind (boot before NTP): wait for it
        return lastOk > 0 && !valid(lastOk, now) ? LOCK : KEEP;
    }

    /** Everything goes: configuration and key wiped, the VPN off (the filter back), secret apps hidden. */
    static void lock(Context context, String why) {
        lock(context, why, true);
    }

    /** {@code again}: the next unlock shows the popup again (the Sheet said no, the cartolina off, the owner's test). */
    static void lock(Context context, String why, boolean again) {
        Context c = context.getApplicationContext();
        boolean had = FriendStore.exists(c) || cache != null && cache.secret;
        FriendStore.wipe(c);
        cache = new State(false, null, 0);
        if (again) prefs(c).edit().remove("popup").apply();
        FriendVpn.forget(c);
        if (had) Log.i(TAG, "locked: " + why);
        changed(c);
    }

    /** The state changed: the VPN service follows (VPN or filter). */
    static void changed(Context c) {
        DnsVpnService.sync(c);
    }

    /** The owner's test: "si", "no" (also wipes, like a real lock) or "" (back to the Sheet, checked now). */
    static void force(Context context, String value) {
        Context c = context.getApplicationContext();
        prefs(c).edit().putString("forza", value).apply();
        if ("no".equals(value)) lock(c, "prova");
        else if (value.isEmpty()) {
            prefs(c).edit().putLong("tentato", 0).apply();
            check(c, true);
        } else changed(c);
    }

    // ---- Home's popup, once --------------------------------------------------------------------------------

    /** "Sei un amico di Syntax…": once, the first time Home sees this TV unlocked. */
    static void popupOnce(Activity a) {
        if (!unlocked(a) || prefs(a).getBoolean("popup", false)) return;
        prefs(a).edit().putBoolean("popup", true).apply();
        SyntaxDialog.message(a, a.getString(R.string.friend_title), a.getString(vpnReady(a) ? R.string.friend_popup
                : R.string.friend_popup_novpn));
    }

    // ---- the request and the answer ----------------------------------------------------------------------

    /** {"azione":"segreto","codice":…,"ora":…,"firma":…}. Plain Java, tested. */
    static String request(String secret, String code, long seconds) {
        return "{\"azione\":\"segreto\",\"codice\":\"" + Cartolina.escape(code) + "\",\"ora\":" + seconds
                + ",\"firma\":\"" + signature(secret, code, seconds) + "\"}";
    }

    /** HMAC-SHA256 of "code|seconds" with the cartolina's secret, lower-case hex. Plain Java, tested. */
    static String signature(String secret, String code, long seconds) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] h = mac.doFinal((code + "|" + seconds).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : h) b.append(String.format(Locale.ROOT, "%02x", x & 0xff));
            return b.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** The receiver's answer. */
    static final class Reply {
        final boolean secret;
        final String vpn;

        Reply(boolean secret, String vpn) {
            this.secret = secret;
            this.vpn = vpn;
        }

        /** {"segreto":true,"vpn":"…"}; anything else (an error text, no "segreto") is null. Tested. */
        static Reply parse(String text) {
            if (text == null) return null;
            Object o = MiniJson.parse(text.trim());
            if (!(o instanceof java.util.Map)) return null;
            Object s = ((java.util.Map<?, ?>) o).get("segreto");
            if (!(s instanceof Boolean)) return null;
            String vpn = MiniJson.str(o, "vpn");
            boolean on = (Boolean) s;
            return new Reply(on, on && vpn != null && !vpn.trim().isEmpty() && vpn.length() <= 8000 ? vpn : null);
        }
    }

    /** For the adb test's answer: never the configuration itself. */
    static String describe(Context c) {
        State s = state(c);
        String f = forced(c);
        return (unlocked(c) ? "sbloccata" : "bloccata") + (f.isEmpty() ? "" : " (forzata: " + f + ")")
                + ", configurazione VPN: " + (vpnReady(c) ? "presente" : s.vpn != null ? "non valida" : "assente")
                + ", ultima conferma: " + (s.ok > 0 ? new java.util.Date(s.ok) : "mai")
                + ", cartolina: " + (Cartolina.on(c) ? "accesa" : "spenta");
    }
}
