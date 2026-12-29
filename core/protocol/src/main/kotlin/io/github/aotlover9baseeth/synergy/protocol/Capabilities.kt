package io.github.aotlover9baseeth.synergy.protocol

/**
 * Hardware and protocol features a Bluetooth audio device adapter may expose.
 */
enum class Capability {
    /** Single combined battery percentage (e.g., over-ear headphones or Standard HFP/GATT). */
    BATTERY_SINGLE,

    /** Independent left and right earbud battery percentages. */
    BATTERY_LEFT_RIGHT,

    /** Charging case battery percentage. */
    BATTERY_CASE,

    /** Real-time charging state for earbuds, headband, or case. */
    CHARGING_STATE,

    /** Active noise control mode switching (off, ANC, transparency, adaptive). */
    NOISE_CONTROL,

    /** Adjustable active noise cancellation intensity level. */
    ANC_STRENGTH,

    /** Adjustable transparency / ambient pass-through intensity level. */
    TRANSPARENCY_STRENGTH,

    /** Adjustable ambient sound volume level. */
    AMBIENT_VOLUME,

    /** Device-resident equalizer preset selection. */
    DEVICE_EQ_PRESETS,

    /** Device-resident custom multiband equalizer configuration. */
    DEVICE_EQ_CUSTOM,

    /** In-ear or on-head wear detection state. */
    WEAR_DETECTION,

    /** Toggle for disabling capacitive touch or physical button gestures. */
    TOUCH_LOCK,

    /** Ring / locate device tone trigger. */
    FIND_DEVICE,

    /** Reported device firmware version string. */
    FIRMWARE_VERSION,
}

/**
 * Noise control operating modes supported across audio device adapters.
 */
enum class NoiseMode {
    /** Noise control disabled (passive isolation only). */
    OFF,

    /** Active noise cancellation enabled. */
    NOISE_CANCELLING,

    /** Ambient sound pass-through enabled. */
    TRANSPARENCY,

    /** Automatic adaptive noise control managed by the device. */
    ADAPTIVE,
}

/**
 * Verification level for a device protocol adapter.
 */
enum class SupportStatus {
    /** Verified against real target hardware. */
    VERIFIED,

    /** Implemented from protocol specification; limited or partial hardware testing. */
    BETA,

    /** Planned adapter stub; not yet implemented for end-user use. */
    PLANNED,
}

/**
 * Outcome of dispatching a control command to a connected device adapter.
 */
sealed interface CommandResult {
    /** The command was accepted and acknowledged by the device. */
    data object Success : CommandResult

    /** The target device or adapter does not support the requested operation. */
    data class Unsupported(val reason: String) : CommandResult

    /** The device did not acknowledge the command within the protocol timeout. */
    data object Timeout : CommandResult

    /** No active protocol transport connection is available to send the command. */
    data object NotConnected : CommandResult

    /** The device explicitly rejected or returned an error for the command. */
    data class Rejected(val reason: String) : CommandResult
}
