package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 1.3.0, the owner's tests only (like XmasDate): the friends' mode over adb; the receiver needs
 * WRITE_SECURE_SETTINGS, which only the adb shell has.
 * <pre>
 * am broadcast -f 0x20 -n com.gathin.tvhome.liberata/com.gathin.tvhome.FriendReceiver -a com.gathin.tvhome.AMICO --es segreto si
 *   --es segreto si|no|auto   forced unlocked / locked (wipes, like a real lock) / back to the Sheet (checked now)
 *   --ez controlla true       asks the Sheet now
 *   --ez vpn true|false       the friends' VPN switch
 *   --ez dove true            country and provider the internet sees (never the IP)
 * </pre>
 * The answer says the state; never the configuration.
 */
public final class FriendReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        String s = intent.getStringExtra("segreto");
        if (s != null) {
            s = s.trim().toLowerCase(java.util.Locale.ROOT);
            Friend.force(c, "si".equals(s) || "true".equals(s) ? "si" : "no".equals(s) || "false".equals(s) ? "no" : "");
        }
        if (intent.getBooleanExtra("controlla", false)) {
            Friend.prefs(c).edit().putLong("tentato", 0).apply();
            Friend.check(c, true);
        }
        if (intent.hasExtra("vpn")) {
            boolean on = intent.getBooleanExtra("vpn", false);
            if (on && FilterSettings.consent(c) != null) {
                setResultData("consenso VPN mancante: appops set " + c.getPackageName() + " ACTIVATE_VPN allow");
                return;
            }
            if (on && !Friend.vpnReady(c)) {
                setResultData("VPN non disponibile: " + Friend.describe(c));
                return;
            }
            FriendVpn.set(c, on);
        }
        if (intent.getBooleanExtra("dove", false)) {   // where the internet sees this TV: country and provider, never the IP
            PendingResult pending = goAsync();
            new Thread(() -> {
                String where;
                try {
                    java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://ipinfo.io/json").openConnection();
                    h.setConnectTimeout(10_000);
                    h.setReadTimeout(10_000);
                    h.setRequestProperty("User-Agent", "TVLiberata/" + BuildConfig.VERSION_NAME);
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = h.getInputStream()) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) > 0 && out.size() < 8000) out.write(buf, 0, n);
                    }
                    Object o = MiniJson.parse(out.toString("UTF-8"));
                    where = "visto da internet: " + MiniJson.str(o, "country") + ", " + MiniJson.str(o, "org");
                } catch (Exception e) {
                    where = "visto da internet: non raggiungibile (" + e.getClass().getSimpleName() + ")";
                }
                pending.setResultData(where + ", servizio: " + (DnsVpnService.vpnRunning() ? "tunnel" : DnsVpnService.isRunning() ? "filtro" : "fermo"));
                pending.finish();
            }).start();
            return;
        }
        setResultData(Friend.describe(c) + ", VPN: " + (FriendVpn.on(c) ? "accesa" : "spenta")
                + " (" + FriendVpn.status(c) + ")" + ", servizio: "
                + (DnsVpnService.vpnRunning() ? "tunnel" : DnsVpnService.isRunning() ? "filtro" : "fermo"));
    }
}
