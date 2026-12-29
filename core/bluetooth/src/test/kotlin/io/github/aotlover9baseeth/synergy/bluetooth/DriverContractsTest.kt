package io.github.aotlover9baseeth.synergy.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverContractsTest {
    @Test
    fun deviceFacts_defaultsServiceUuidsToEmptySet() {
        val facts = DeviceFacts(
            id = "device-1",
            name = null,
            kind = DeviceKind.EARBUDS,
        )

        assertEquals("device-1", facts.id)
        assertNull(facts.name)
        assertEquals(DeviceKind.EARBUDS, facts.kind)
        assertTrue(facts.serviceUuids.isEmpty())
    }

    @Test
    fun matchScore_ordersConfidenceFromNoneToExact() {
        assertEquals(
            listOf(MatchScore.NONE, MatchScore.GENERIC, MatchScore.FAMILY, MatchScore.EXACT),
            MatchScore.entries,
        )
        assertTrue(MatchScore.NONE < MatchScore.GENERIC)
        assertTrue(MatchScore.GENERIC < MatchScore.FAMILY)
        assertTrue(MatchScore.FAMILY < MatchScore.EXACT)
    }

    @Test
    fun deviceState_defaultsToDisconnectedWithNullNoiseMode() {
        val state = DeviceState()

        assertFalse(state.isConnected)
        assertNull(state.noiseMode)
    }
}
