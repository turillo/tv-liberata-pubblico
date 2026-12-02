package com.gathin.tvhome;

import android.content.Context;

import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.util.SharedLibraryLoader;

import java.lang.reflect.Method;

/**
 * 1.3.0: wireguard-go, the userspace WireGuard of the official library (com.wireguard.android:tunnel, Apache 2.0),
 * driven directly so that it runs inside our own VpnService (DnsVpnService) instead of the library's: one VPN at a
 * time, the filter and the tunnel never together. The library's GoBackend does the same four calls; they are its
 * private natives, reached here by reflection (proguard-rules.pro keeps them).
 */
final class Wg {

    private static Method turnOn, turnOff, socketV4, socketV6, getConfig;

    private Wg() {
    }

    private static synchronized void init(Context c) throws ReflectiveOperationException {
        if (turnOn != null) return;
        SharedLibraryLoader.loadSharedLibrary(c.getApplicationContext(), "wg-go");
        Class<?> k = GoBackend.class;
        turnOn = k.getDeclaredMethod("wgTurnOn", String.class, int.class, String.class);
        turnOff = k.getDeclaredMethod("wgTurnOff", int.class);
        socketV4 = k.getDeclaredMethod("wgGetSocketV4", int.class);
        socketV6 = k.getDeclaredMethod("wgGetSocketV6", int.class);
        getConfig = k.getDeclaredMethod("wgGetConfig", int.class);
        for (Method m : new Method[]{turnOn, turnOff, socketV4, socketV6, getConfig}) m.setAccessible(true);
    }

    /** Starts the tunnel on a detached tun fd (wireguard-go owns it from here); the handle, or negative. */
    static int turnOn(Context c, String name, int fd, String userspaceConfig) throws ReflectiveOperationException {
        init(c);
        return (Integer) turnOn.invoke(null, name, fd, userspaceConfig);
    }

    static void turnOff(int handle) {
        try {
            if (turnOff != null) turnOff.invoke(null, handle);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // already gone
        }
    }

    /** wireguard-go's own UDP sockets, to protect them from the tunnel. -1 when none. */
    static int socket(int handle, boolean v6) {
        try {
            return (Integer) (v6 ? socketV6 : socketV4).invoke(null, handle);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    /** The newest handshake of any peer, in seconds since 1970; 0: none yet. */
    static long lastHandshake(int handle) {
        try {
            return lastHandshake((String) getConfig.invoke(null, handle));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    /** From wireguard-go's UAPI dump ("last_handshake_time_sec=…" per peer). Plain Java, tested. */
    static long lastHandshake(String uapi) {
        long best = 0;
        if (uapi == null) return 0;
        for (String line : uapi.split("\n")) {
            if (!line.startsWith("last_handshake_time_sec=")) continue;
            try {
                best = Math.max(best, Long.parseLong(line.substring(24).trim()));
            } catch (NumberFormatException ignored) {
                // skipped
            }
        }
        return best;
    }
}
