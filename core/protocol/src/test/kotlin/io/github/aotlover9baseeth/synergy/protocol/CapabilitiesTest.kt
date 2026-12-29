package io.github.aotlover9baseeth.synergy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CapabilitiesTest {

    @Test
    fun capabilityContainsAllExpectedValues() {
        val expected = listOf(
            Capability.BATTERY_SINGLE,
            Capability.BATTERY_LEFT_RIGHT,
            Capability.BATTERY_CASE,
            Capability.CHARGING_STATE,
            Capability.NOISE_CONTROL,
            Capability.ANC_STRENGTH,
            Capability.TRANSPARENCY_STRENGTH,
            Capability.AMBIENT_VOLUME,
            Capability.DEVICE_EQ_PRESETS,
            Capability.DEVICE_EQ_CUSTOM,
            Capability.WEAR_DETECTION,
            Capability.TOUCH_LOCK,
            Capability.FIND_DEVICE,
            Capability.FIRMWARE_VERSION,
        )

        assertEquals(expected, Capability.entries)
        assertEquals(14, Capability.entries.size)
    }

    @Test
    fun noiseModeContainsAllExpectedValues() {
        val expected = listOf(
            NoiseMode.OFF,
            NoiseMode.NOISE_CANCELLING,
            NoiseMode.TRANSPARENCY,
            NoiseMode.ADAPTIVE,
        )

        assertEquals(expected, NoiseMode.entries)
        assertEquals(4, NoiseMode.entries.size)
    }

    @Test
    fun supportStatusContainsAllExpectedValues() {
        val expected = listOf(
            SupportStatus.VERIFIED,
            SupportStatus.BETA,
            SupportStatus.PLANNED,
        )

        assertEquals(expected, SupportStatus.entries)
        assertEquals(3, SupportStatus.entries.size)
    }

    @Test
    fun commandResultSupportsExhaustiveWhenAndEquality() {
        val results: List<CommandResult> = listOf(
            CommandResult.Success,
            CommandResult.Unsupported("missing ANC"),
            CommandResult.Timeout,
            CommandResult.NotConnected,
            CommandResult.Rejected("invalid payload"),
        )

        val labels = results.map { result ->
            when (result) {
                CommandResult.Success -> "success"
                is CommandResult.Unsupported -> "unsupported:${result.reason}"
                CommandResult.Timeout -> "timeout"
                CommandResult.NotConnected -> "not_connected"
                is CommandResult.Rejected -> "rejected:${result.reason}"
            }
        }

        assertEquals(
            listOf(
                "success",
                "unsupported:missing ANC",
                "timeout",
                "not_connected",
                "rejected:invalid payload",
            ),
            labels,
        )
        assertEquals(
            CommandResult.Unsupported("missing ANC"),
            CommandResult.Unsupported("missing ANC"),
        )
        assertNotEquals(
            CommandResult.Rejected("a"),
            CommandResult.Rejected("b"),
        )
    }
}
