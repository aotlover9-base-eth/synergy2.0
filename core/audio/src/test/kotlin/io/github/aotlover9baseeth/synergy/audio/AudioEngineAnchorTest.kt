package io.github.aotlover9baseeth.synergy.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioEngineAnchorTest {

    @Test
    fun eqEngineTargetEntriesMatchExpectedOrder() {
        assertEquals(
            listOf(EqEngineTarget.DEVICE, EqEngineTarget.PHONE),
            EqEngineTarget.entries,
        )
    }
}
