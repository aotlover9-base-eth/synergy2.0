package io.github.aotlover9baseeth.synergy.bluetooth

import java.security.MessageDigest
import java.util.Locale

/**
 * Utilities for masking Bluetooth MAC addresses, redacting diagnostic logs,
 * and deriving deterministic non-reversible device IDs.
 *
 * Raw MAC addresses must remain strictly in-memory for Android `BluetoothDevice`
 * operations and must never be persisted to logs, routes, or copied diagnostics.
 */
object MacRedactor {

    private const val MASKED_FALLBACK = "XX:XX:XX:XX:XX:XX"
    private const val STABLE_ID_PREFIX = "bt_"
    private const val STABLE_ID_HEX_LENGTH = 24

    private val fullMacRegex = Regex(
        """^([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})$""",
    )

    private val embeddedMacRegex = Regex(
        """(?<![0-9A-Fa-f])(?:[0-9A-Fa-f]{2}[:-]){4}([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})(?![0-9A-Fa-f])""",
    )

    /**
     * Masks [address] to `"XX:XX:XX:XX:AB:CD"`, preserving only the last four
     * hexadecimal characters when [address] is a valid 6-octet MAC address.
     * Returns `"XX:XX:XX:XX:XX:XX"` when [address] is null or invalid.
     */
    fun maskAddress(address: String?): String {
        val candidate = address?.trim().orEmpty()
        val match = fullMacRegex.matchEntire(candidate) ?: return MASKED_FALLBACK
        val octet5 = match.groupValues[5].uppercase(Locale.ROOT)
        val octet6 = match.groupValues[6].uppercase(Locale.ROOT)
        return "XX:XX:XX:XX:$octet5:$octet6"
    }

    /** Convenience alias for [maskAddress]. */
    fun maskedMac(address: String?): String = maskAddress(address)

    /**
     * Redacts any Bluetooth MAC address occurrences inside [text] to `"XX:XX:XX:XX:AB:CD"`.
     */
    fun redactLogs(text: String): String =
        embeddedMacRegex.replace(text) { match ->
            val octet5 = match.groupValues[1].uppercase(Locale.ROOT)
            val octet6 = match.groupValues[2].uppercase(Locale.ROOT)
            "XX:XX:XX:XX:$octet5:$octet6"
        }

    /**
     * Computes a deterministic, irreversible device identifier from [address]
     * using a SHA-256 hex prefix (`"bt_<24-hex-chars>"`).
     */
    fun stableDeviceId(address: String): String {
        val normalized = address.trim().uppercase(Locale.ROOT).replace('-', ':')
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xFF
                append(HEX_CHARS[value ushr 4])
                append(HEX_CHARS[value and 0x0F])
            }
        }
        return STABLE_ID_PREFIX + hex.take(STABLE_ID_HEX_LENGTH)
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
