package com.voiceflow.ai.voiceflow_ai.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeTrialManagerTest {

    @Test
    fun disabledDemoLeavesFreeUnlimitedDays() {
        val status = FreeTrialManager.evaluate(
            isPro = false,
            demoEnabled = false,
            demoDays = 1.0,
            trialStartedAtMs = 1_000_000L,
            nowMs = 9_999_999_999L
        )
        assertFalse(status.isScheduleActive)
        assertFalse(status.isExpired)
        assertFalse(status.isLocked)
        assertEquals(-1L, status.remainingMs)
    }

    @Test
    fun proUserNeverLockedEvenWhenDemoEnabledAndExpired() {
        val status = FreeTrialManager.evaluate(
            isPro = true,
            demoEnabled = true,
            demoDays = 1.0,
            trialStartedAtMs = 1_000_000L,
            nowMs = 1_000_000L + 5L * 86_400_000L
        )
        assertFalse(status.isScheduleActive)
        assertFalse(status.isLocked)
    }

    @Test
    fun enabledDemoExpiresAfterConfiguredDays() {
        val startMs = 1_796_000_000_000L
        val halfDayLater = startMs + 12L * 3_600_000L
        val afterOneDay = startMs + 24L * 3_600_000L + 1000L

        val active = FreeTrialManager.evaluate(
            isPro = false,
            demoEnabled = true,
            demoDays = 1.0,
            trialStartedAtMs = startMs,
            nowMs = halfDayLater
        )
        assertTrue(active.isScheduleActive)
        assertFalse(active.isExpired)
        assertFalse(active.isLocked)
        assertEquals(12L * 3_600_000L, active.remainingMs)

        val expired = FreeTrialManager.evaluate(
            isPro = false,
            demoEnabled = true,
            demoDays = 1.0,
            trialStartedAtMs = startMs,
            nowMs = afterOneDay
        )
        assertTrue(expired.isScheduleActive)
        assertTrue(expired.isExpired)
        assertTrue(expired.isLocked)
        assertEquals(0L, expired.remainingMs)
    }

    @Test
    fun hoursAndFixedWindowOverrideWorkAsExpected() {
        val startMs = 1_796_000_000_000L
        val fixedEndMs = startMs + 2L * 3_600_000L

        val beforeStart = FreeTrialManager.evaluate(
            isPro = false,
            demoEnabled = true,
            demoDays = 7.0,
            demoStartAtMs = startMs + 10_000L,
            demoEndAtMs = fixedEndMs,
            trialStartedAtMs = startMs,
            nowMs = startMs
        )
        assertTrue(beforeStart.isBeforeWindow)
        assertTrue(beforeStart.isLocked)

        val cappedByEnd = FreeTrialManager.evaluate(
            isPro = false,
            demoEnabled = true,
            demoDays = 7.0,
            demoStartAtMs = startMs,
            demoEndAtMs = fixedEndMs,
            trialStartedAtMs = startMs,
            nowMs = fixedEndMs + 1L
        )
        assertTrue(cappedByEnd.isExpired)
        assertTrue(cappedByEnd.isLocked)
    }

    @Test
    fun trustedClockPreventsBackwardRollback() {
        val maxSeen = 1_796_296_387_000L
        val tamperedDeviceMs = maxSeen - 5L * 86_400_000L
        val trusted = FreeTrialManager.computeTrustedNowMs(
            deviceNowMs = tamperedDeviceMs,
            serverClockOffsetMs = 0L,
            maxSeenTimeMs = maxSeen
        )
        assertEquals(maxSeen, trusted)
    }

    @Test
    fun epochParserHandlesSecondsAndMillis() {
        assertEquals(1_796_296_387_000L, FreeTrialManager.parseAnyEpochMs(1_796_296_387L))
        assertEquals(1_796_296_387_500L, FreeTrialManager.parseAnyEpochMs(1_796_296_387_500L))
        assertEquals(0L, FreeTrialManager.parseAnyEpochMs(0L))
    }
}
