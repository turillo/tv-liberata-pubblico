package com.gathin.tvhome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** TV Liberata 1.2.0: when Home says the internet cannot be reached. */
public class NetRetryTest {

    private static final long T = 1_800_000_000_000L;

    @Test
    public void onlyAFailureThatLasts() {
        assertFalse(NetRetry.offline(T, 0, 0, T + 600_000));                 // the last check worked
        assertFalse(NetRetry.offline(T, T + 1000, T + 1000, T + 60_000));    // failing for one minute: a blip
        assertTrue(NetRetry.offline(T, T + 1000, T + 1000, T + 200_000));    // failing for over two minutes
        assertTrue(NetRetry.offline(0, T, 0, T + 180_000));                  // never worked, no start recorded
        assertFalse(NetRetry.offline(T + 5000, T, T, T + 900_000));          // back since
    }
}
