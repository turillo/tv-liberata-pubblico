package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** TV Liberata 1.1.9: the Home guardian's plain parts. */
public class HomeWatchTest {

    private static final String PKG = "com.gathin.tvhome.liberata";

    @Test
    public void onlyOurHomeServiceLeaves() {
        assertEquals("", HomeWatch.withoutGuard(PKG + "/com.gathin.tvhome.FireHomeGuard", PKG));
        assertEquals("", HomeWatch.withoutGuard(PKG + "/.FireHomeGuard", PKG));
        assertEquals("a.b/.Talk", HomeWatch.withoutGuard("a.b/.Talk:" + PKG + "/com.gathin.tvhome.FireHomeGuard", PKG));
        // the old app's guard is not ours to remove here
        assertEquals("com.gathin.tvhome/com.gathin.tvhome.FireHomeGuard",
                HomeWatch.withoutGuard("com.gathin.tvhome/com.gathin.tvhome.FireHomeGuard", PKG));
        assertEquals("", HomeWatch.withoutGuard(null, PKG));
        assertEquals("", HomeWatch.withoutGuard("null", PKG));
    }

    @Test
    public void secondsStayReasonable() {
        assertEquals(30, HomeWatch.clampSeconds(1));
        assertEquals(150, HomeWatch.clampSeconds(150));
        assertEquals(900, HomeWatch.clampSeconds(100000));
    }
}
