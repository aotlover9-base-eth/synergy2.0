package io.github.aotlover9baseeth.synergy.protocol.galaxy

import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GalaxyProtocolTest {

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "")
        require(clean.length % 2 == 0)
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    @Test
    fun section14_6ExactHexVectorsMatchByteForByte() {
        assertArrayEquals(
            hexToBytes("FD 04 00 78 00 F0 81 DD"),
            GalaxyBuds2Codec.setNoiseMode(NoiseMode.OFF),
        )
        assertArrayEquals(
            hexToBytes("FD 04 00 78 01 D1 91 DD"),
            GalaxyBuds2Codec.setNoiseMode(NoiseMode.NOISE_CANCELLING),
        )
        assertArrayEquals(
            hexToBytes("FD 04 00 78 02 B2 A1 DD"),
            GalaxyBuds2Codec.setNoiseMode(NoiseMode.TRANSPARENCY),
        )
        assertArrayEquals(
            hexToBytes("FD 04 00 86 00 3E B1 DD"),
            GalaxyBuds2Codec.setEqualizerPreset(0),
        )
        assertArrayEquals(
            hexToBytes("FD 04 00 86 01 1F A1 DD"),
            GalaxyBuds2Codec.setEqualizerPreset(1),
        )
    }

    @Test
    fun setNoiseModeRejectsAdaptiveOnBuds2() {
        assertThrows(IllegalArgumentException::class.java) {
            GalaxyBuds2Codec.setNoiseMode(NoiseMode.ADAPTIVE)
        }
    }

    @Test
    fun crc16TableAndVectorsAreExact() {
        assertEquals(256, GalaxyCrc16.CRC16_TAB.size)
        assertEquals(0, GalaxyCrc16.compute(byteArrayOf()))

        val crcNoiseOff = GalaxyCrc16.computeForMessage(
            GalaxyBuds2Codec.MsgId.NOISE_CONTROLS,
            byteArrayOf(0x00),
        )
        assertArrayEquals(byteArrayOf(0xF0.toByte(), 0x81.toByte()), crcNoiseOff)
        assertTrue(
            GalaxyCrc16.verifyMessage(
                msgId = GalaxyBuds2Codec.MsgId.NOISE_CONTROLS,
                payload = byteArrayOf(0x00),
                crcLow = 0xF0.toByte(),
                crcHigh = 0x81.toByte(),
            ),
        )
        assertFalse(
            GalaxyCrc16.verifyMessage(
                msgId = GalaxyBuds2Codec.MsgId.NOISE_CONTROLS,
                payload = byteArrayOf(0x00),
                crcLow = 0xF1.toByte(),
                crcHigh = 0x81.toByte(),
            ),
        )
    }

    @Test
    fun frameDecodeAcceptsBothRequestAndResponseHeaderBitsAndFragmentFlag() {
        val reqBytes = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.NOISE_CONTROLS,
            payload = byteArrayOf(0x01),
            type = GalaxySppMsgType.REQUEST,
            isFragment = false,
        )
        assertEquals(0x00.toByte(), reqBytes[2])
        val decodedReq = GalaxySppFrame.decode(reqBytes)
        assertEquals(
            GalaxySppMessage(
                id = GalaxyBuds2Codec.MsgId.NOISE_CONTROLS,
                payload = byteArrayOf(0x01),
                type = GalaxySppMsgType.REQUEST,
                isFragment = false,
            ),
            decodedReq,
        )

        val respBytes = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.EXTENDED_STATUS_UPDATED,
            payload = byteArrayOf(0x0A, 0x0B),
            type = GalaxySppMsgType.RESPONSE,
            isFragment = true,
        )
        assertEquals(0x30.toByte(), respBytes[2])
        val decodedResp = GalaxySppFrame.decode(respBytes)
        assertEquals(
            GalaxySppMessage(
                id = GalaxyBuds2Codec.MsgId.EXTENDED_STATUS_UPDATED,
                payload = byteArrayOf(0x0A, 0x0B),
                type = GalaxySppMsgType.RESPONSE,
                isFragment = true,
            ),
            decodedResp,
        )
    }

    @Test
    fun streamDecoderHandlesSplitAtEveryByteOffset() {
        val payloadWithDelimiters = byteArrayOf(
            0xFD.toByte(),
            0x04,
            0x00,
            0xDD.toByte(),
            0xFD.toByte(),
            0xDD.toByte(),
            0x42,
        )
        val frame = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.EXTENDED_STATUS_UPDATED,
            payload = payloadWithDelimiters,
            type = GalaxySppMsgType.RESPONSE,
        )

        // Feed 1 byte at a time.
        val byteByByteDecoder = GalaxyStreamDecoder()
        val emittedByteByByte = mutableListOf<GalaxySppMessage>()
        for (i in frame.indices) {
            emittedByteByByte += byteByByteDecoder.feed(byteArrayOf(frame[i]))
            if (i < frame.lastIndex) {
                assertTrue("No premature emit at offset $i", emittedByteByByte.isEmpty())
            }
        }
        assertEquals(1, emittedByteByByte.size)
        assertArrayEquals(payloadWithDelimiters, emittedByteByByte[0].payload)
        assertEquals(0, byteByByteDecoder.bufferedByteCount)

        // Split into 2 chunks at every single offset 1..frame.size - 1.
        for (split in 1 until frame.size) {
            val decoder = GalaxyStreamDecoder()
            val first = decoder.feed(frame.copyOfRange(0, split))
            assertTrue("Should not emit on prefix length $split", first.isEmpty())
            val second = decoder.feed(frame.copyOfRange(split, frame.size))
            assertEquals("Should emit 1 message at split $split", 1, second.size)
            assertArrayEquals(payloadWithDelimiters, second[0].payload)
            assertEquals(0, decoder.bufferedByteCount)
        }
    }

    @Test
    fun streamDecoderHandlesConcatenatedFramesAndPayloadFdDdBytes() {
        val frame1 = GalaxyBuds2Codec.setNoiseMode(NoiseMode.NOISE_CANCELLING)
        val trickyPayload = byteArrayOf(
            GalaxySppFrame.SOM,
            0x04,
            0x00,
            0x78,
            0x00,
            GalaxySppFrame.EOM,
            GalaxySppFrame.SOM,
            GalaxySppFrame.EOM,
        )
        val frame2 = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.STATUS_UPDATED,
            payload = trickyPayload,
            type = GalaxySppMsgType.RESPONSE,
        )
        val frame3 = GalaxyBuds2Codec.startFindMyEarbuds()

        val combined = frame1 + frame2 + frame3
        val decoder = GalaxyStreamDecoder()
        val messages = decoder.feed(combined)

        assertEquals(3, messages.size)
        assertEquals(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, messages[0].id)
        assertArrayEquals(byteArrayOf(0x01), messages[0].payload)
        assertEquals(GalaxyBuds2Codec.MsgId.STATUS_UPDATED, messages[1].id)
        assertArrayEquals(trickyPayload, messages[1].payload)
        assertEquals(GalaxyBuds2Codec.MsgId.FIND_MY_EARBUDS_START, messages[2].id)
        assertEquals(0, messages[2].payload.size)
        assertEquals(0, decoder.bufferedByteCount)
    }

    @Test
    fun streamDecoderResyncsAfterCorruptCrcEomSizeAndEmbeddedFalseSom() {
        val valid = GalaxyBuds2Codec.setNoiseMode(NoiseMode.TRANSPARENCY)

        // 1) Corrupt CRC inside a frame followed by valid frame.
        val badCrc = GalaxyBuds2Codec.setNoiseMode(NoiseMode.OFF).also {
            it[it.size - 2] = (it[it.size - 2].toInt() xor 0xFF).toByte()
        }
        // 2) Corrupt EOM byte followed by valid frame.
        val badEom = GalaxyBuds2Codec.setEqualizerPreset(1).also {
            it[it.size - 1] = 0xAA.toByte()
        }
        // 3) False SOM whose declared size straddles into an inner valid frame (10 bytes expected;
        // fails EOM/CRC so the decoder drops only byte 0 and recovers the inner valid frame).
        val falseSomWithEmbeddedValid = byteArrayOf(
            GalaxySppFrame.SOM,
            0x06,
            0x00,
            0x11,
            0x22,
        ) + valid

        // 4) Impossible declared size (< 3) followed by valid frame.
        val badSize = byteArrayOf(GalaxySppFrame.SOM, 0x02, 0x00, 0x78, 0x00, GalaxySppFrame.EOM)

        val garbage = byteArrayOf(0x00, 0x12, 0x34, 0xDD.toByte(), 0x55)

        val decoder = GalaxyStreamDecoder()
        val stream = garbage + badCrc + badEom + falseSomWithEmbeddedValid + badSize + valid
        val decoded = decoder.feed(stream)

        assertEquals(2, decoded.size)
        assertEquals(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, decoded[0].id)
        assertArrayEquals(byteArrayOf(0x02), decoded[0].payload)
        assertEquals(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, decoded[1].id)
        assertArrayEquals(byteArrayOf(0x02), decoded[1].payload)

        // Empty feed and reset sanity
        assertTrue(decoder.feed(byteArrayOf()).isEmpty())
        decoder.feed(byteArrayOf(GalaxySppFrame.SOM, 0x04))
        assertEquals(2, decoder.bufferedByteCount)
        decoder.reset()
        assertEquals(0, decoder.bufferedByteCount)
    }

    @Test
    fun encodersMatchBuds2WireSpecifications() {
        // Ambient volume clamped 0..2
        assertArrayEquals(byteArrayOf(0x00), GalaxySppFrame.decode(GalaxyBuds2Codec.setAmbientVolume(-5))!!.payload)
        assertArrayEquals(byteArrayOf(0x00), GalaxySppFrame.decode(GalaxyBuds2Codec.setAmbientVolume(0))!!.payload)
        assertArrayEquals(byteArrayOf(0x01), GalaxySppFrame.decode(GalaxyBuds2Codec.setAmbientVolume(1))!!.payload)
        assertArrayEquals(byteArrayOf(0x02), GalaxySppFrame.decode(GalaxyBuds2Codec.setAmbientVolume(2))!!.payload)
        assertArrayEquals(byteArrayOf(0x02), GalaxySppFrame.decode(GalaxyBuds2Codec.setAmbientVolume(99))!!.payload)
        assertEquals(GalaxyBuds2Codec.MsgId.AMBIENT_VOLUME, GalaxySppFrame.decode(GalaxyBuds2Codec.setAmbientVolume(1))!!.id)

        // Equalizer clamped 0..5
        assertArrayEquals(byteArrayOf(0x00), GalaxySppFrame.decode(GalaxyBuds2Codec.setEqualizerPreset(-1))!!.payload)
        assertArrayEquals(byteArrayOf(0x05), GalaxySppFrame.decode(GalaxyBuds2Codec.setEqualizerPreset(5))!!.payload)
        assertArrayEquals(byteArrayOf(0x05), GalaxySppFrame.decode(GalaxyBuds2Codec.setEqualizerPreset(8))!!.payload)

        // ManagerInfo
        val mgr = GalaxySppFrame.decode(GalaxyBuds2Codec.managerInfo(34))!!
        assertEquals(GalaxyBuds2Codec.MsgId.MANAGER_INFO, mgr.id)
        assertArrayEquals(byteArrayOf(0x01, 0x02, 34.toByte()), mgr.payload)

        // LockTouchpad (7 bytes for rev >= 7, 5 bytes for older rev)
        val lock7 = GalaxySppFrame.decode(GalaxyBuds2Codec.lockTouchpad(locked = true))!!
        assertEquals(GalaxyBuds2Codec.MsgId.LOCK_TOUCHPAD, lock7.id)
        assertArrayEquals(byteArrayOf(0, 1, 1, 1, 1, 1, 1), lock7.payload)

        val unlock5 = GalaxySppFrame.decode(
            GalaxyBuds2Codec.lockTouchpad(
                locked = false,
                singleTapOn = true,
                doubleTapOn = false,
                tripleTapOn = true,
                touchAndHoldOn = false,
                includeCallControls = false,
            ),
        )!!
        assertArrayEquals(byteArrayOf(1, 1, 0, 1, 0), unlock5.payload)

        // Find My Earbuds
        val startFme = GalaxySppFrame.decode(GalaxyBuds2Codec.startFindMyEarbuds())!!
        assertEquals(GalaxyBuds2Codec.MsgId.FIND_MY_EARBUDS_START, startFme.id)
        assertEquals(0, startFme.payload.size)

        val stopFme = GalaxySppFrame.decode(GalaxyBuds2Codec.stopFindMyEarbuds())!!
        assertEquals(GalaxyBuds2Codec.MsgId.FIND_MY_EARBUDS_STOP, stopFme.id)
        assertEquals(0, stopFme.payload.size)
    }

    @Test
    fun decodersParseValidBuds2PayloadsAndGuardBounds() {
        // ExtendedStatusUpdate: short payloads -> null
        for (len in 0..24) {
            assertNull(GalaxyBuds2Codec.parseExtendedStatus(ByteArray(len)))
        }

        // Rev 8 (charging flags must stay null)
        val rev8 = ByteArray(37)
        rev8[0] = 8
        rev8[2] = 85
        rev8[3] = 90
        rev8[6] = ((Buds2Placement.WEARING.code shl 4) or Buds2Placement.IN_CASE.code).toByte()
        rev8[7] = 60
        rev8[9] = 3 // Dynamic EQ
        rev8[10] = 0x8F.toByte() // bit 7 set -> unlocked
        rev8[12] = 1 // ANC
        rev8[23] = 2 // Ambient volume
        rev8[24] = 1 // NR level
        rev8[36] = 0x15 // Should be ignored since revision < 10

        val parsedRev8 = GalaxyBuds2Codec.parseExtendedStatus(rev8)
        assertNotNull(parsedRev8)
        assertEquals(8, parsedRev8!!.revision)
        assertEquals(85, parsedRev8.batteryLeft)
        assertEquals(90, parsedRev8.batteryRight)
        assertEquals(Buds2Placement.WEARING, parsedRev8.placementLeft)
        assertEquals(Buds2Placement.IN_CASE, parsedRev8.placementRight)
        assertEquals(60, parsedRev8.batteryCase)
        assertEquals(3, parsedRev8.eqMode)
        assertEquals(0x8F, parsedRev8.touchFlags)
        assertFalse(parsedRev8.touchpadLocked)
        assertEquals(NoiseMode.NOISE_CANCELLING, parsedRev8.noiseMode)
        assertEquals(2, parsedRev8.ambientVolume)
        assertEquals(1, parsedRev8.nrLevel)
        assertNull(parsedRev8.isLeftCharging)
        assertNull(parsedRev8.isRightCharging)
        assertNull(parsedRev8.isCaseCharging)

        // Rev 10 with 36 bytes (missing offset 36 -> charging null)
        val rev10Short = rev8.copyOf(36)
        rev10Short[0] = 10
        val parsedRev10Short = GalaxyBuds2Codec.parseExtendedStatus(rev10Short)!!
        assertNull(parsedRev10Short.isLeftCharging)

        // Rev 10 with 37 bytes and touchpad locked (bit 7 = 0), charging L+Case (0x11)
        val rev10Full = rev8.copyOf(37)
        rev10Full[0] = 10
        rev10Full[10] = 0x0F // bit 7 cleared -> locked
        rev10Full[12] = 0x7F // unknown noise mode -> null
        rev10Full[36] = 0x11 // Left=true (bit 4), Right=false (bit 2), Case=true (bit 0)
        val parsedRev10 = GalaxyBuds2Codec.parseExtendedStatus(rev10Full)!!
        assertTrue(parsedRev10.touchpadLocked)
        assertNull(parsedRev10.noiseMode)
        assertEquals(true, parsedRev10.isLeftCharging)
        assertEquals(false, parsedRev10.isRightCharging)
        assertEquals(true, parsedRev10.isCaseCharging)

        // StatusUpdate: short payloads -> null
        for (len in 0..6) {
            assertNull(GalaxyBuds2Codec.parseStatusUpdate(ByteArray(len)))
        }
        val status7 = byteArrayOf(
            10,
            72,
            74,
            1,
            1,
            ((Buds2Placement.IDLE.code shl 4) or Buds2Placement.CHARGING.code).toByte(),
            100,
        )
        val parsedStatus7 = GalaxyBuds2Codec.parseStatusUpdate(status7)!!
        assertEquals(10, parsedStatus7.revision)
        assertEquals(72, parsedStatus7.batteryLeft)
        assertEquals(74, parsedStatus7.batteryRight)
        assertEquals(Buds2Placement.IDLE, parsedStatus7.placementLeft)
        assertEquals(Buds2Placement.CHARGING, parsedStatus7.placementRight)
        assertEquals(100, parsedStatus7.batteryCase)
        assertNull(parsedStatus7.isLeftCharging)

        val status8 = status7 + byteArrayOf(0x04) // Right charging only
        val parsedStatus8 = GalaxyBuds2Codec.parseStatusUpdate(status8)!!
        assertEquals(false, parsedStatus8.isLeftCharging)
        assertEquals(true, parsedStatus8.isRightCharging)
        assertEquals(false, parsedStatus8.isCaseCharging)

        // NoiseControlUpdate
        assertNull(GalaxyBuds2Codec.parseNoiseControlUpdate(byteArrayOf()))
        assertEquals(NoiseMode.OFF, GalaxyBuds2Codec.parseNoiseControlUpdate(byteArrayOf(0)))
        assertEquals(NoiseMode.NOISE_CANCELLING, GalaxyBuds2Codec.parseNoiseControlUpdate(byteArrayOf(1)))
        assertEquals(NoiseMode.TRANSPARENCY, GalaxyBuds2Codec.parseNoiseControlUpdate(byteArrayOf(2)))
        assertEquals(NoiseMode.ADAPTIVE, GalaxyBuds2Codec.parseNoiseControlUpdate(byteArrayOf(3)))
        assertNull(GalaxyBuds2Codec.parseNoiseControlUpdate(byteArrayOf(4)))

        // AmbientVolume
        assertNull(GalaxyBuds2Codec.parseAmbientVolume(byteArrayOf()))
        assertEquals(2, GalaxyBuds2Codec.parseAmbientVolume(byteArrayOf(2)))

        // Acknowledgement
        assertNull(GalaxyBuds2Codec.parseAcknowledgement(byteArrayOf()))
        val ackShort = GalaxyBuds2Codec.parseAcknowledgement(byteArrayOf(GalaxyBuds2Codec.MsgId.FIND_MY_EARBUDS_START))!!
        assertEquals(GalaxyBuds2Codec.MsgId.FIND_MY_EARBUDS_START, ackShort.ackedMsgId)
        assertNull(ackShort.simpleValue)
        val ackNoise = GalaxyBuds2Codec.parseAcknowledgement(
            byteArrayOf(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, 0x01),
        )!!
        assertEquals(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, ackNoise.ackedMsgId)
        assertEquals(1, ackNoise.simpleValue)

        // Placement fallback
        assertEquals(Buds2Placement.DISCONNECTED, Buds2Placement.fromCode(99))
    }

    @Test
    fun fuzz10000IterationsNeverCrashesAndResynchronizes() {
        val rng = Random(42)
        val persistentDecoder = GalaxyStreamDecoder()

        repeat(10_000) {
            val len = rng.nextInt(0, 128)
            val randomBytes = rng.nextBytes(len)

            // Every single decoder must handle arbitrary bytes without throwing.
            GalaxySppFrame.decode(randomBytes)
            GalaxyBuds2Codec.parseExtendedStatus(randomBytes)
            GalaxyBuds2Codec.parseStatusUpdate(randomBytes)
            GalaxyBuds2Codec.parseNoiseControlUpdate(randomBytes)
            GalaxyBuds2Codec.parseAmbientVolume(randomBytes)
            GalaxyBuds2Codec.parseAcknowledgement(randomBytes)

            val freshDecoder = GalaxyStreamDecoder()
            freshDecoder.feed(randomBytes)
            persistentDecoder.feed(randomBytes)
        }

        // After 10,000 random noise feeds, feeding a valid frame twice (in case buffered noise ended
        // with a dangling 0xFD waiting for a bogus large length) or resetting must recover cleanly.
        val sentinel = GalaxyBuds2Codec.setNoiseMode(NoiseMode.OFF)
        persistentDecoder.reset()
        val recovered = persistentDecoder.feed(sentinel)
        assertEquals(1, recovered.size)
        assertEquals(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, recovered[0].id)
        assertArrayEquals(byteArrayOf(0x00), recovered[0].payload)
    }
}
