package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * 1.3.0, the friends' VPN: the switch (Home's "VPN" button, Sistema's "VPN Proton"), the tunnel's state for the
 * screens, and the fall-back: after 3 failed attempts in a row the VPN goes off, the DNS filter comes back and Home
 * says so once. It never leaves the TV without internet. The tunnel itself lives in DnsVpnService.
 */
final class FriendVpn {

    static final String PREFS = "amico_vpn";
    static final int MAX_FAILS = 3;
    /** Request code of Android's VPN consent screen (the activity calls set() on RESULT_OK). */
    static final int CONSENT = 0x7A1;
    static final int OFF = 0, CONNECTING = 1, UP = 2, RETRYING = 3, NO_NETWORK = 4;

    private FriendVpn() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The switch. */
    static boolean on(Context c) {
        return prefs(c).getBoolean("on", false);
    }

    /** The tunnel should run: switched on, unlocked, with a usable configuration. */
    static boolean wanted(Context c) {
        return on(c) && Friend.vpnReady(c);
    }

    /** The switch from a screen: Android's VPN consent first if missing (the filter's, usually already there). */
    static void toggle(Activity a) {
        boolean next = !on(a);
        if (next && !Friend.vpnReady(a)) return;
        if (next) {
            Intent consent = FilterSettings.consent(a);
            if (consent != null) {
                try {
                    a.startActivityForResult(consent, CONSENT);
                } catch (RuntimeException ignored) {
                    // no consent screen: nothing to do
                }
                return;
            }
        }
        set(a, next);
    }

    static void set(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).putInt("fails", 0).putInt("state", on ? CONNECTING : OFF).apply();
        DnsVpnService.sync(c);
    }

    /** Lock: the switch off and the state cleared (the service then goes back to the filter). */
    static void forget(Context c) {
        prefs(c).edit().clear().apply();
    }

    // ---- the tunnel's state ------------------------------------------------------------------------------

    static void state(Context c, int state) {
        prefs(c).edit().putInt("state", state).apply();
    }

    static int state(Context c) {
        return wanted(c) ? prefs(c).getInt("state", CONNECTING) : OFF;
    }

    /** The tunnel works: failures forgotten. */
    static void ok(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getInt("fails", 0) != 0 || p.getInt("state", -1) != UP) p.edit().putInt("fails", 0).putInt("state", UP).apply();
    }

    /** One failed attempt; true when it was the last one (then the VPN is off and the alert waits for Home). */
    static boolean failed(Context c) {
        SharedPreferences p = prefs(c);
        int n = p.getInt("fails", 0) + 1;
        if (giveUp(n)) {
            p.edit().putBoolean("on", false).putInt("fails", 0).putInt("state", OFF)
                    .putString("avviso", c.getString(R.string.friend_vpn_gave_up)).apply();
            return true;
        }
        p.edit().putInt("fails", n).putInt("state", RETRYING).apply();
        return false;
    }

    /** Plain Java, tested. */
    static boolean giveUp(int fails) {
        return fails >= MAX_FAILS;
    }

    static int fails(Context c) {
        return prefs(c).getInt("fails", 0);
    }

    /** Home's alert after a fall-back, once. */
    static String takeAlert(Context c) {
        SharedPreferences p = prefs(c);
        String a = p.getString("avviso", null);
        if (a != null) p.edit().remove("avviso").apply();
        return a;
    }

    /** "Svizzera · CH#12" for the screens; null without a configuration. */
    static WgConf conf(Context c) {
        String v = Friend.vpnConf(c);
        return v == null ? null : WgConf.parse(v);
    }

    /** Sistema's status line. */
    static String status(Context c) {
        WgConf w = conf(c);
        String place = w == null ? "" : w.place(java.util.Locale.ITALIAN) + " · ";
        switch (state(c)) {
            case UP:
                return place + c.getString(w != null && w.netShield == 0 ? R.string.friend_vpn_up_plain
                        : w != null && w.netShield == 1 ? R.string.friend_vpn_up_malware : R.string.friend_vpn_up);
            case CONNECTING:
                return place + c.getString(R.string.friend_vpn_connecting);
            case RETRYING:
                return place + c.getString(R.string.friend_vpn_retrying, fails(c), MAX_FAILS);
            case NO_NETWORK:
                return place + c.getString(R.string.friend_vpn_no_network);
            default:
                return place + c.getString(R.string.friend_vpn_off);
        }
    }
}
