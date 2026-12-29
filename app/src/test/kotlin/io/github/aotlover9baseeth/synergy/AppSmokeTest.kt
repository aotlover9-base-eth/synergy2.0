package io.github.aotlover9baseeth.synergy

import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.protocol.Capability
import org.junit.Assert.assertNotNull
import org.junit.Test

class AppSmokeTest {
    @Test
    fun coreModulesAreWiredForM0() {
        assertNotNull(Capability.NOISE_CONTROL)
        assertNotNull(DeviceKind.EARBUDS)
    }
}
