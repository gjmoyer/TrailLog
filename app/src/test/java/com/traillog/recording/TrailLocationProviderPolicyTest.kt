package com.traillog.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailLocationProviderPolicyTest {

    private val now = 1_000_000L
    private val maxAge = 5 * 60 * 1_000L

    @Test
    fun freshFixWithinWindowIsFresh() {
        assertTrue(isFreshFix(now - 1_000L, now, maxAge))
        assertTrue(isFreshFix(now - maxAge, now, maxAge))
    }

    @Test
    fun staleFixOutsideWindowIsNotFresh() {
        // The idle-emulator case: a static fix timestamped minutes ago.
        // currentLocation must still fall back to it (newest candidate)
        // instead of returning null and stranding the map at (0, 0).
        assertFalse(isFreshFix(now - maxAge - 1L, now, maxAge))
        assertFalse(isFreshFix(0L, now, maxAge))
    }
}
