package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumePrerollGuardTest {
    @Test
    fun allowsOnlyOneConcurrentPrerollAndEnforcesTenMinuteCooldown() {
        var fakeNow = 1_000_000L
        val guard = ResumePrerollGuard(
            cooldownMs = 10L * 60L * 1000L,
            clockMs = { fakeNow },
        )

        // Acquire first item
        assertTrue(guard.tryAcquire("91616"))
        assertEquals("91616", guard.currentActiveItemId())

        // Second concurrent preroll must be rejected while first is active
        assertFalse(guard.tryAcquire("93715"))

        // Releasing first item frees active slot
        guard.release("91616")
        assertNull(guard.currentActiveItemId())

        // Different item can now acquire
        assertTrue(guard.tryAcquire("93715"))
        guard.release("93715")

        // Same item within 10 minutes must be blocked by cooldown
        fakeNow += 9L * 60L * 1000L
        assertFalse(guard.tryAcquire("91616"))

        // After 10 minutes cooldown passes, same item can preroll again
        fakeNow += 2L * 60L * 1000L
        assertTrue(guard.tryAcquire("91616"))
        guard.release("91616")
    }
}
