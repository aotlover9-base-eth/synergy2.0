package io.github.aotlover9baseeth.synergy.bluetooth

import android.bluetooth.BluetoothClass
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import java.util.Locale

/**
 * Directory of standard Bluetooth SIG and vendor service/characteristic UUIDs
 * mapped to human-readable protocol names for UI and diagnostics.
 */
object UuidDirectory {

    private const val BT_BASE_UUID_PREFIX = "0000"
    private const val BT_BASE_UUID_SUFFIX = "-0000-1000-8000-00805f9b34fb"

    const val SPP_UUID = "00001101-0000-1000-8000-00805f9b34fb"
    const val HSP_UUID = "00001108-0000-1000-8000-00805f9b34fb"
    const val A2DP_SOURCE_UUID = "0000110a-0000-1000-8000-00805f9b34fb"
    const val A2DP_SINK_UUID = "0000110b-0000-1000-8000-00805f9b34fb"
    const val AVRCP_TARGET_UUID = "0000110c-0000-1000-8000-00805f9b34fb"
    const val ADVANCED_AUDIO_UUID = "0000110d-0000-1000-8000-00805f9b34fb"
    const val AVRCP_CONTROLLER_UUID = "0000110e-0000-1000-8000-00805f9b34fb"
    const val HFP_UUID = "0000111e-0000-1000-8000-00805f9b34fb"

    const val BATTERY_SERVICE_UUID = "0000180f-0000-1000-8000-00805f9b34fb"
    const val BATTERY_LEVEL_CHARACTERISTIC_UUID = "00002a19-0000-1000-8000-00805f9b34fb"

    const val LE_AUDIO_VCS_UUID = "00001844-0000-1000-8000-00805f9b34fb"
    const val LE_AUDIO_MICS_UUID = "0000184d-0000-1000-8000-00805f9b34fb"
    const val LE_AUDIO_ASCS_UUID = "0000184e-0000-1000-8000-00805f9b34fb"
    const val LE_AUDIO_PACS_UUID = "00001850-0000-1000-8000-00805f9b34fb"
    const val LE_AUDIO_TMAP_UUID = "00001853-0000-1000-8000-00805f9b34fb"
    const val HEARING_ACCESS_UUID = "00001854-0000-1000-8000-00805f9b34fb"
    const val LE_AUDIO_CAS_UUID = "00001855-0000-1000-8000-00805f9b34fb"
    const val ASHA_UUID = "0000fdf0-0000-1000-8000-00805f9b34fb"

    const val SAMSUNG_GALAXY_BUDS2_SPP_UUID = "2e73a4ad-332d-41fc-90e2-16bef06523f2"
    const val XIAOMI_MIWEAR_UUID = "df21fe2c-2515-4fdb-8886-f12c4d67927c"
    const val XIAOMI_FD2D_UUID = "0000fd2d-0000-1000-8000-00805f9b34fb"

    private val short16Regex = Regex("^(?:0x)?([0-9a-f]{4})$")
    private val short32Regex = Regex("^(?:0x)?([0-9a-f]{8})$")

    private val uuidDescriptions: Map<String, String> = mapOf(
        SPP_UUID to "Serial Port Profile (SPP)",
        HSP_UUID to "Headset Profile (HSP)",
        A2DP_SOURCE_UUID to "A2DP Audio Source",
        A2DP_SINK_UUID to "A2DP Audio Sink",
        AVRCP_TARGET_UUID to "AVRCP Remote Control Target",
        ADVANCED_AUDIO_UUID to "Advanced Audio Distribution",
        AVRCP_CONTROLLER_UUID to "AVRCP Remote Control",
        HFP_UUID to "Hands-Free Profile (HFP)",
        BATTERY_SERVICE_UUID to "Battery Service",
        BATTERY_LEVEL_CHARACTERISTIC_UUID to "Battery Level Characteristic",
        LE_AUDIO_VCS_UUID to "Volume Control Service (LE Audio)",
        LE_AUDIO_MICS_UUID to "Microphone Control Service (LE Audio)",
        LE_AUDIO_ASCS_UUID to "Audio Stream Control (LE Audio)",
        LE_AUDIO_PACS_UUID to "Published Audio Capabilities (LE Audio)",
        LE_AUDIO_TMAP_UUID to "Telephony & Media Audio (LE Audio)",
        HEARING_ACCESS_UUID to "Hearing Access Service (HAS)",
        LE_AUDIO_CAS_UUID to "Common Audio Service (LE Audio)",
        ASHA_UUID to "Audio Streaming for Hearing Aids (ASHA)",
        SAMSUNG_GALAXY_BUDS2_SPP_UUID to "Samsung Galaxy Buds SPP",
        XIAOMI_MIWEAR_UUID to "Xiaomi / Redmi MiWear",
        XIAOMI_FD2D_UUID to "Xiaomi Control / Fast Pair (FD2D)",
    )

    /**
     * Normalizes a 16-bit, 32-bit, or 128-bit UUID string to lowercase canonical 128-bit form.
     */
    fun normalizeUuid(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.ROOT)
        short16Regex.matchEntire(cleaned)?.let { match ->
            return "$BT_BASE_UUID_PREFIX${match.groupValues[1]}$BT_BASE_UUID_SUFFIX"
        }
        short32Regex.matchEntire(cleaned)?.let { match ->
            return "${match.groupValues[1]}$BT_BASE_UUID_SUFFIX"
        }
        return cleaned
    }

    /**
     * Normalizes every UUID in [uuids] to lowercase canonical 128-bit form.
     */
    fun normalizeAll(uuids: Iterable<String>): Set<String> =
        uuids.asSequence()
            .filter { it.isNotBlank() }
            .map(::normalizeUuid)
            .toSet()

    /**
     * Returns a friendly protocol name for [uuid], or `null` if unknown.
     */
    fun describe(uuid: String): String? = uuidDescriptions[normalizeUuid(uuid)]

    /**
     * Returns a friendly protocol name for [uuid], falling back to the normalized UUID string.
     */
    fun describeOrRaw(uuid: String): String {
        val normalized = normalizeUuid(uuid)
        return uuidDescriptions[normalized] ?: normalized
    }
}

/**
 * Result of classifying a Bluetooth device from its adapter metadata and advertised UUIDs.
 */
data class ClassificationResult(
    val kind: DeviceKind,
    val brandModelHint: String?,
    val supportStatus: SupportStatus,
    val isAudioDevice: Boolean,
)

/**
 * Classifies Bluetooth devices by hardware form factor ([DeviceKind]), vendor/model hint,
 * protocol [SupportStatus], and audio-output eligibility.
 */
object DeviceClassifier {

    private val audioSinkAndControlUuids = setOf(
        UuidDirectory.A2DP_SINK_UUID,
        UuidDirectory.ADVANCED_AUDIO_UUID,
        UuidDirectory.HFP_UUID,
        UuidDirectory.HSP_UUID,
        UuidDirectory.LE_AUDIO_ASCS_UUID,
        UuidDirectory.LE_AUDIO_TMAP_UUID,
        UuidDirectory.LE_AUDIO_PACS_UUID,
        UuidDirectory.LE_AUDIO_CAS_UUID,
        UuidDirectory.HEARING_ACCESS_UUID,
        UuidDirectory.ASHA_UUID,
        UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID,
        UuidDirectory.XIAOMI_MIWEAR_UUID,
        UuidDirectory.XIAOMI_FD2D_UUID,
    )

    private val audioDeviceClasses = setOf(
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_MICROPHONE,
        BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
    )

    private val nonAudioMajorClasses = setOf(
        BluetoothClass.Device.Major.COMPUTER,
        BluetoothClass.Device.Major.PHONE,
        BluetoothClass.Device.Major.PERIPHERAL,
        BluetoothClass.Device.Major.IMAGING,
        BluetoothClass.Device.Major.NETWORKING,
        BluetoothClass.Device.Major.TOY,
    )

    private val hearingAidNameRegex = Regex("""\b(bte|hearing\s*aid|phonak|oticon|resound|signia|starkey|widex)\b""")
    private val neckbandNameRegex = Regex("""\b(neckband|bullets|wi-[a-z0-9]+|level\s*u)\b""")
    private val earbudsNameRegex = Regex("""(?:\b(?:buds\d*|airpods|airdopes|tws|earbuds?|freebuds|earfun|wf-[a-z0-9]+|enco|pods|linkbuds|tune\s*\d+)\b|\bear\s*\(?[a0-9]+\b\)?)""")
    private val headphonesNameRegex = Regex("""\b(headphones?|headset|wh-[a-z0-9]+|quietcomfort|qc\s*\d+|over-?ear|on-?ear|momentum|studio\s*\d+|rockerz|nirvana)\b""")
    private val speakerNameRegex = Regex("""\b(speaker|soundlink|soundbar|soundcore|jbl|flip\s*\d*|charge\s*\d*|boombox|megaboom|roam|move)\b""")
    private val carNameRegex = Regex("""\b(car|auto|handsfree|uconnect|sync\s*\d*|mazda|toyota|honda|ford|bmw|mercedes|audi|carplay)\b""")
    private val generalAudioNameRegex = Regex("""\b(audio|earphone|ear\s*stick)\b""")

    /**
     * Classifies a Bluetooth device from observed metadata.
     */
    fun classify(
        name: String?,
        majorClass: Int? = null,
        deviceClass: Int? = null,
        serviceUuids: Set<String> = emptySet(),
        driverMatchStatus: SupportStatus? = null,
    ): ClassificationResult {
        val normalizedUuids = UuidDirectory.normalizeAll(serviceUuids)
        val loweredName = name?.trim()?.lowercase(Locale.ROOT).orEmpty()

        val audioDevice = isAudioDeviceNormalized(
            loweredName = loweredName,
            majorClass = majorClass,
            deviceClass = deviceClass,
            normalizedUuids = normalizedUuids,
        )

        val kind = classifyKind(
            loweredName = loweredName,
            deviceClass = deviceClass,
            normalizedUuids = normalizedUuids,
            isAudioDevice = audioDevice,
        )

        val brandModelHint = detectBrandModelHint(
            loweredName = loweredName,
            normalizedUuids = normalizedUuids,
        )

        val supportStatus = driverMatchStatus ?: inferSupportStatus(
            loweredName = loweredName,
            normalizedUuids = normalizedUuids,
        )

        return ClassificationResult(
            kind = kind,
            brandModelHint = brandModelHint,
            supportStatus = supportStatus,
            isAudioDevice = audioDevice,
        )
    }

    /**
     * Returns `true` when the device represents an audio output or hearing-aid accessory
     * suitable for display when the Scan & Pair "Audio devices only" filter is enabled.
     */
    fun isAudioDevice(
        name: String?,
        majorClass: Int? = null,
        deviceClass: Int? = null,
        serviceUuids: Set<String> = emptySet(),
    ): Boolean = isAudioDeviceNormalized(
        loweredName = name?.trim()?.lowercase(Locale.ROOT).orEmpty(),
        majorClass = majorClass,
        deviceClass = deviceClass,
        normalizedUuids = UuidDirectory.normalizeAll(serviceUuids),
    )

    private fun isAudioDeviceNormalized(
        loweredName: String,
        majorClass: Int?,
        deviceClass: Int?,
        normalizedUuids: Set<String>,
    ): Boolean {
        if (normalizedUuids.any { it in audioSinkAndControlUuids }) {
            return true
        }
        if (majorClass == BluetoothClass.Device.Major.AUDIO_VIDEO) {
            return true
        }
        if (deviceClass != null && deviceClass in audioDeviceClasses) {
            return true
        }
        if (majorClass != null && majorClass in nonAudioMajorClasses) {
            return false
        }
        return matchesAudioName(loweredName)
    }

    private fun matchesAudioName(loweredName: String): Boolean {
        if (loweredName.isBlank()) return false
        return hearingAidNameRegex.containsMatchIn(loweredName) ||
            neckbandNameRegex.containsMatchIn(loweredName) ||
            earbudsNameRegex.containsMatchIn(loweredName) ||
            headphonesNameRegex.containsMatchIn(loweredName) ||
            speakerNameRegex.containsMatchIn(loweredName) ||
            carNameRegex.containsMatchIn(loweredName) ||
            generalAudioNameRegex.containsMatchIn(loweredName)
    }

    private fun classifyKind(
        loweredName: String,
        deviceClass: Int?,
        normalizedUuids: Set<String>,
        isAudioDevice: Boolean,
    ): DeviceKind {
        if (!isAudioDevice) return DeviceKind.OTHER

        if (UuidDirectory.ASHA_UUID in normalizedUuids ||
            UuidDirectory.HEARING_ACCESS_UUID in normalizedUuids ||
            hearingAidNameRegex.containsMatchIn(loweredName)
        ) {
            return DeviceKind.HEARING_AID
        }

        if (carNameRegex.containsMatchIn(loweredName) ||
            deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
        ) {
            return DeviceKind.CAR
        }

        if (neckbandNameRegex.containsMatchIn(loweredName)) {
            return DeviceKind.NECKBAND
        }

        if (earbudsNameRegex.containsMatchIn(loweredName) ||
            UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID in normalizedUuids ||
            UuidDirectory.XIAOMI_MIWEAR_UUID in normalizedUuids
        ) {
            return DeviceKind.EARBUDS
        }

        if (headphonesNameRegex.containsMatchIn(loweredName)) {
            return DeviceKind.HEADPHONES
        }

        if (speakerNameRegex.containsMatchIn(loweredName)) {
            return DeviceKind.SPEAKER
        }

        return when (deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> DeviceKind.EARBUDS
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> DeviceKind.HEADPHONES
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
            -> DeviceKind.SPEAKER
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> DeviceKind.CAR
            else -> DeviceKind.OTHER
        }
    }

    private fun detectBrandModelHint(
        loweredName: String,
        normalizedUuids: Set<String>,
    ): String? = when {
        isGalaxyBuds2(loweredName, normalizedUuids) -> "Samsung · Galaxy Buds2"
        loweredName.contains("galaxy buds") -> "Samsung · Galaxy Buds"
        isRedmiBuds6(loweredName) -> "Xiaomi · Redmi Buds 6"
        loweredName.contains("redmi buds") -> "Xiaomi · Redmi Buds"
        loweredName.contains("xiaomi buds") -> "Xiaomi · Xiaomi Buds"
        loweredName.contains("poco pods") -> "Xiaomi · POCO Pods"
        UuidDirectory.XIAOMI_MIWEAR_UUID in normalizedUuids ||
            UuidDirectory.XIAOMI_FD2D_UUID in normalizedUuids -> "Xiaomi"
        loweredName.contains("cmf") -> "CMF by Nothing"
        loweredName.contains("nothing") || loweredName.startsWith("ear (") || loweredName.startsWith("ear(") -> "Nothing"
        loweredName.contains("oneplus") || loweredName.contains("nord buds") -> "OnePlus"
        loweredName.contains("realme") -> "realme"
        loweredName.contains("oppo") || loweredName.contains("enco") -> "OPPO"
        loweredName.contains("airpods") -> "Apple · AirPods"
        loweredName.contains("wh-") || loweredName.contains("wf-") || loweredName.contains("linkbuds") || loweredName.contains("sony") -> "Sony"
        loweredName.contains("bose") || loweredName.contains("quietcomfort") || loweredName.contains("soundlink") -> "Bose"
        loweredName.contains("jbl") -> "JBL"
        else -> null
    }

    private fun inferSupportStatus(
        loweredName: String,
        normalizedUuids: Set<String>,
    ): SupportStatus =
        if (isGalaxyBuds2(loweredName, normalizedUuids) || isRedmiBuds6(loweredName)) {
            SupportStatus.BETA
        } else {
            SupportStatus.PLANNED
        }

    private fun isGalaxyBuds2(loweredName: String, normalizedUuids: Set<String>): Boolean {
        if (loweredName.contains("galaxy buds2") || loweredName.contains("galaxy buds 2")) {
            return true
        }
        return UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID in normalizedUuids &&
            (loweredName.contains("buds2") || loweredName.contains("buds 2"))
    }

    private fun isRedmiBuds6(loweredName: String): Boolean =
        loweredName.contains("redmi buds 6")
}
