package io.github.aotlover9baseeth.synergy.bluetooth

import android.bluetooth.BluetoothClass
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothClassificationTest {

    @Test
    fun macRedactor_masksValidAddressesAndFallsBackOnInvalidInput() {
        assertEquals("XX:XX:XX:XX:5E:6F", MacRedactor.maskAddress("aa:bb:cc:dd:5e:6f"))
        assertEquals("XX:XX:XX:XX:12:34", MacRedactor.maskAddress("  00-11-22-33-12-34 "))
        assertEquals("XX:XX:XX:XX:XX:XX", MacRedactor.maskAddress(null))
        assertEquals("XX:XX:XX:XX:XX:XX", MacRedactor.maskAddress(""))
        assertEquals("XX:XX:XX:XX:XX:XX", MacRedactor.maskAddress("not-a-mac"))
        assertEquals("XX:XX:XX:XX:XX:XX", MacRedactor.maskAddress("AA:BB:CC:DD:EE"))
        assertEquals(MacRedactor.maskAddress("aa:bb:cc:dd:5e:6f"), MacRedactor.maskedMac("aa:bb:cc:dd:5e:6f"))
    }

    @Test
    fun macRedactor_redactsEmbeddedMacsInLogs() {
        val raw = "Connected device addr=aa:bb:cc:dd:12:34 peer=11-22-33-44-AB-CD seq=00112233445566"
        val redacted = MacRedactor.redactLogs(raw)

        assertEquals(
            "Connected device addr=XX:XX:XX:XX:12:34 peer=XX:XX:XX:XX:AB:CD seq=00112233445566",
            redacted,
        )
        assertFalse(redacted.contains("aa:bb:cc:dd", ignoreCase = true))
        assertFalse(redacted.contains("11-22-33-44", ignoreCase = true))
    }

    @Test
    fun macRedactor_stableDeviceIdIsDeterministicAndRedacted() {
        val macLower = "aa:bb:cc:dd:ee:ff"
        val macUpperHyphen = "AA-BB-CC-DD-EE-FF"
        val otherMac = "aa:bb:cc:dd:ee:00"

        val id1 = MacRedactor.stableDeviceId(macLower)
        val id2 = MacRedactor.stableDeviceId(macUpperHyphen)
        val id3 = MacRedactor.stableDeviceId(otherMac)

        assertEquals(id1, id2)
        assertNotEquals(id1, id3)
        assertTrue(id1.startsWith("bt_"))
        assertFalse(id1.contains("aabbcc", ignoreCase = true))
        assertFalse(id1.contains(":"))
    }

    @Test
    fun uuidDirectory_normalizesAndDescribesStandardAndVendorUuids() {
        assertEquals(UuidDirectory.A2DP_SINK_UUID, UuidDirectory.normalizeUuid("110B"))
        assertEquals(UuidDirectory.A2DP_SINK_UUID, UuidDirectory.normalizeUuid("0x110b"))
        assertEquals(
            UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID,
            UuidDirectory.normalizeUuid("2E73A4AD-332D-41FC-90E2-16BEF06523F2"),
        )

        assertEquals("A2DP Audio Sink", UuidDirectory.describe("0x110B"))
        assertEquals("Hands-Free Profile (HFP)", UuidDirectory.describe(UuidDirectory.HFP_UUID))
        assertEquals("Headset Profile (HSP)", UuidDirectory.describe("1108"))
        assertEquals("Battery Service", UuidDirectory.describe("0x180F"))
        assertEquals("Audio Stream Control (LE Audio)", UuidDirectory.describe("184E"))
        assertEquals("Telephony & Media Audio (LE Audio)", UuidDirectory.describe("1853"))
        assertEquals("Audio Streaming for Hearing Aids (ASHA)", UuidDirectory.describe("0xFDF0"))
        assertEquals("Samsung Galaxy Buds SPP", UuidDirectory.describe(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID))
        assertEquals("Xiaomi / Redmi MiWear", UuidDirectory.describe(UuidDirectory.XIAOMI_MIWEAR_UUID))
        assertEquals("Xiaomi Control / Fast Pair (FD2D)", UuidDirectory.describe(UuidDirectory.XIAOMI_FD2D_UUID))
        assertEquals("Serial Port Profile (SPP)", UuidDirectory.describe(UuidDirectory.SPP_UUID))
        assertNull(UuidDirectory.describe("ffffffff-0000-1000-8000-00805f9b34fb"))
    }

    @Test
    fun deviceClassifier_classifiesAllDeviceKindsByClassUuidAndName() {
        val earbuds = DeviceClassifier.classify(
            name = "Pixel Buds Pro",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        )
        assertEquals(DeviceKind.EARBUDS, earbuds.kind)
        assertTrue(earbuds.isAudioDevice)

        val headphones = DeviceClassifier.classify(
            name = "Sony WH-1000XM5",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        )
        assertEquals(DeviceKind.HEADPHONES, headphones.kind)
        assertEquals("Sony", headphones.brandModelHint)
        assertTrue(headphones.isAudioDevice)

        val speaker = DeviceClassifier.classify(
            name = "Bose SoundLink Flex",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        )
        assertEquals(DeviceKind.SPEAKER, speaker.kind)
        assertEquals("Bose", speaker.brandModelHint)
        assertTrue(speaker.isAudioDevice)

        val portableSpeaker = DeviceClassifier.classify(
            name = "JBL Flip 6",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        )
        assertEquals(DeviceKind.SPEAKER, portableSpeaker.kind)
        assertEquals("JBL", portableSpeaker.brandModelHint)

        val hifiSpeaker = DeviceClassifier.classify(
            name = null,
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
        )
        assertEquals(DeviceKind.SPEAKER, hifiSpeaker.kind)

        val neckband = DeviceClassifier.classify(
            name = "OnePlus Bullets Wireless Z2",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        )
        assertEquals(DeviceKind.NECKBAND, neckband.kind)
        assertEquals("OnePlus", neckband.brandModelHint)

        val car = DeviceClassifier.classify(
            name = "Mazda Connect",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
        )
        assertEquals(DeviceKind.CAR, car.kind)

        val hearingAid = DeviceClassifier.classify(
            name = "BTE Receiver",
            serviceUuids = setOf("0xFDF0"),
        )
        assertEquals(DeviceKind.HEARING_AID, hearingAid.kind)
        assertTrue(hearingAid.isAudioDevice)

        val phone = DeviceClassifier.classify(
            name = "Pixel 9",
            majorClass = BluetoothClass.Device.Major.PHONE,
            deviceClass = BluetoothClass.Device.PHONE_SMART,
        )
        assertEquals(DeviceKind.OTHER, phone.kind)
        assertFalse(phone.isAudioDevice)
    }

    @Test
    fun deviceClassifier_identifiesGalaxyBuds2AndRedmiBuds6AsBetaAndPlannedBrands() {
        val buds2 = DeviceClassifier.classify(
            name = "Galaxy Buds2",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            serviceUuids = setOf(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID, UuidDirectory.A2DP_SINK_UUID),
        )
        assertEquals(DeviceKind.EARBUDS, buds2.kind)
        assertEquals("Samsung · Galaxy Buds2", buds2.brandModelHint)
        assertEquals(SupportStatus.BETA, buds2.supportStatus)
        assertTrue(buds2.isAudioDevice)

        val redmiBuds6 = DeviceClassifier.classify(
            name = "Redmi Buds 6",
            majorClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
            deviceClass = BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            serviceUuids = setOf(UuidDirectory.XIAOMI_MIWEAR_UUID, UuidDirectory.XIAOMI_FD2D_UUID),
        )
        assertEquals(DeviceKind.EARBUDS, redmiBuds6.kind)
        assertEquals("Xiaomi · Redmi Buds 6", redmiBuds6.brandModelHint)
        assertEquals(SupportStatus.BETA, redmiBuds6.supportStatus)
        assertTrue(redmiBuds6.isAudioDevice)

        val plannedModels = listOf(
            "Nothing Ear (a)" to "Nothing",
            "CMF Buds Pro 2" to "CMF by Nothing",
            "OnePlus Buds 3" to "OnePlus",
            "realme Buds Air 6" to "realme",
            "OPPO Enco Air3" to "OPPO",
        )
        for ((name, expectedHint) in plannedModels) {
            val result = DeviceClassifier.classify(name = name)
            assertEquals(DeviceKind.EARBUDS, result.kind)
            assertEquals(expectedHint, result.brandModelHint)
            assertEquals(SupportStatus.PLANNED, result.supportStatus)
            assertTrue(result.isAudioDevice)
        }

        val overridden = DeviceClassifier.classify(
            name = "Redmi Buds 6",
            driverMatchStatus = SupportStatus.VERIFIED,
        )
        assertEquals(SupportStatus.VERIFIED, overridden.supportStatus)
    }

    @Test
    fun deviceClassifier_audioFilterRejectsNonAudioPeripheralsAndPhones() {
        assertTrue(
            DeviceClassifier.isAudioDevice(
                name = null,
                serviceUuids = setOf("0x110B"),
            ),
        )
        assertTrue(
            DeviceClassifier.isAudioDevice(
                name = "Unknown LE Audio",
                serviceUuids = setOf("184E"),
            ),
        )
        assertTrue(DeviceClassifier.isAudioDevice(name = "Airdopes 91"))
        assertEquals(DeviceKind.EARBUDS, DeviceClassifier.classify(name = "Airdopes 91").kind)
        assertTrue(DeviceClassifier.isAudioDevice(name = "Galaxy Buds Core"))
        assertEquals(DeviceKind.EARBUDS, DeviceClassifier.classify(name = "Galaxy Buds Core").kind)
        assertFalse(
            DeviceClassifier.isAudioDevice(
                name = "Keychron K2",
                majorClass = BluetoothClass.Device.Major.PERIPHERAL,
                deviceClass = BluetoothClass.Device.PERIPHERAL_KEYBOARD,
            ),
        )
        assertFalse(
            DeviceClassifier.isAudioDevice(
                name = "My Laptop",
                majorClass = BluetoothClass.Device.Major.COMPUTER,
                deviceClass = BluetoothClass.Device.COMPUTER_LAPTOP,
                serviceUuids = setOf(UuidDirectory.A2DP_SOURCE_UUID),
            ),
        )
    }

    @Test
    fun genericDriver_matchesGenericallyAndOpensReadOnlySession() = runTest {
        val driver = GenericDriver()
        assertEquals("generic", driver.id)
        assertEquals(SupportStatus.PLANNED, driver.status)

        val facts = DeviceFacts(
            id = MacRedactor.stableDeviceId("AA:BB:CC:DD:EE:FF"),
            name = "Generic Headphones",
            kind = DeviceKind.HEADPHONES,
        )
        assertEquals(MatchScore.GENERIC, driver.match(facts))

        var transportClosed = false
        val transport = object : Transport {
            override fun close() {
                transportClosed = true
            }
        }

        val session = driver.open(facts, transport)
        assertTrue(session.state.value.isConnected)
        assertTrue(session.capabilities.value.isEmpty())

        val result = session.send(DeviceCommand.SetNoiseMode(NoiseMode.NOISE_CANCELLING))
        assertTrue(result is CommandResult.Unsupported)

        session.close()
        assertTrue(transportClosed)
        assertFalse(session.state.value.isConnected)
    }
}
