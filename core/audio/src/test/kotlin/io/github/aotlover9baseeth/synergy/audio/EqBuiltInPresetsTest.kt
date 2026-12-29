package io.github.aotlover9baseeth.synergy.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqBuiltInPresetsTest {

    @Test
    fun bandsHz_hasCanonicalTenFrequencies() {
        assertEquals(
            listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000),
            EqBuiltInPresets.bandsHz,
        )
    }

    @Test
    fun allPresets_containAll16BuiltInPresetsWithExactGains() {
        val all = EqBuiltInPresets.all
        assertEquals(16, all.size)
        assertTrue(all.all { it.isBuiltIn })
        assertEquals(16, all.map { it.id }.toSet().size)
        assertEquals(16, all.map { it.name }.toSet().size)
        assertTrue(all.all { it.gainsDb.size == 10 })

        val byName = all.associateBy { it.name }
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), byName.getValue("Flat").gainsDb)
        assertEquals(listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f), byName.getValue("Bass Boost").gainsDb)
        assertEquals(listOf(7f, 6f, 3f, 1f, 0f, -1f, -1f, 0f, 0f, 0f), byName.getValue("Deep Bass").gainsDb)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f, 0f, 2f, 4f, 5f, 5f), byName.getValue("Treble Boost").gainsDb)
        assertEquals(listOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f), byName.getValue("Vocal").gainsDb)
        assertEquals(listOf(-4f, -3f, -1f, 1f, 3f, 4f, 3f, 2f, 0f, -2f), byName.getValue("Podcast").gainsDb)
        assertEquals(listOf(4f, 3f, 2f, 0f, -1f, 0f, 2f, 3f, 4f, 4f), byName.getValue("Rock").gainsDb)
        assertEquals(listOf(-1f, 0f, 2f, 3f, 4f, 3f, 1f, 0f, -1f, -1f), byName.getValue("Pop").gainsDb)
        assertEquals(listOf(5f, 4f, 2f, 3f, -1f, -1f, 1f, 0f, 2f, 3f), byName.getValue("Hip-Hop").gainsDb)
        assertEquals(listOf(5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f), byName.getValue("Electronic").gainsDb)
        assertEquals(listOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f), byName.getValue("Classical").gainsDb)
        assertEquals(listOf(3f, 2f, 1f, 2f, -2f, -2f, 0f, 1f, 2f, 3f), byName.getValue("Jazz").gainsDb)
        assertEquals(listOf(4f, 3f, 2f, 1f, 2f, 1f, 2f, 3f, 2f, 1f), byName.getValue("Acoustic").gainsDb)
        assertEquals(listOf(2f, 2f, 1f, 0f, 0f, -1f, -2f, -3f, -4f, -5f), byName.getValue("Night").gainsDb)
        assertEquals(listOf(3f, 2f, 0f, -1f, 0f, 2f, 4f, 4f, 3f, 2f), byName.getValue("Gaming").gainsDb)
        assertEquals(listOf(6f, 4f, 1f, 0f, -1f, 0f, 0f, 2f, 5f, 4f), byName.getValue("Loudness").gainsDb)
    }

    @Test
    fun computeAutoHeadroomDb_returnsExpectedAttenuation() {
        assertEquals(0f, EqBuiltInPresets.computeAutoHeadroomDb(emptyList()), 0.0001f)
        assertEquals(0f, EqBuiltInPresets.computeAutoHeadroomDb(listOf(0f, -2f, -5f)), 0.0001f)
        assertEquals(-6f, EqBuiltInPresets.computeAutoHeadroomDb(listOf(6f, 5f, 4f, -1f)), 0.0001f)
        assertEquals(-12f, EqBuiltInPresets.computeAutoHeadroomDb(listOf(15f, 3f)), 0.0001f)
    }

    @Test
    fun interpolateToBands_mapsTenBandsToTargetCounts() {
        val tenBand = listOf(0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f)
        assertEquals(tenBand, EqBuiltInPresets.interpolateToBands(tenBand, 10))

        val fiveBand = EqBuiltInPresets.interpolateToBands(tenBand, 5)
        assertEquals(5, fiveBand.size)
        assertEquals(0f, fiveBand[0], 0.0001f)
        assertEquals(2.25f, fiveBand[1], 0.0001f)
        assertEquals(4.5f, fiveBand[2], 0.0001f)
        assertEquals(6.75f, fiveBand[3], 0.0001f)
        assertEquals(9f, fiveBand[4], 0.0001f)

        assertTrue(EqBuiltInPresets.interpolateToBands(tenBand, 0).isEmpty())
        assertEquals(listOf(0f, 0f, 0f), EqBuiltInPresets.interpolateToBands(emptyList(), 3))
        assertEquals(listOf(4f, 4f, 4f), EqBuiltInPresets.interpolateToBands(listOf(4f), 3))
        assertEquals(listOf(0f), EqBuiltInPresets.interpolateToBands(tenBand, 1))
    }

    @Test
    fun exportAndImportPresetsJson_roundTripsAndValidates() {
        val custom = EqPreset(
            id = "user_warm",
            name = "Warm",
            gainsDb = listOf(3f, 2f, 1f, 0f, 0f, -1f, -1f, -2f, -2f, -3f),
            isBuiltIn = false,
        )
        val json = EqBuiltInPresets.exportPresetsJson(listOf(custom))
        val imported = EqBuiltInPresets.importPresetsJson(json)
        assertTrue(imported.isSuccess)
        assertEquals(listOf(custom), imported.getOrThrow())
    }

    @Test
    fun importPresetsJson_clampsOutOfRangeGainsAndIgnoresUnknownKeys() {
        val raw = """
            [
              {
                "id": "custom_1",
                "name": "Extreme",
                "gainsDb": [18.0, -20.0, 0.0, 1.0, 2.0, -3.0, 4.0, 5.0, -6.0, 12.5],
                "unknownField": "ignored"
              }
            ]
        """.trimIndent()

        val result = EqBuiltInPresets.importPresetsJson(raw)
        assertTrue(result.isSuccess)
        val preset = result.getOrThrow().single()
        assertEquals(
            listOf(12f, -12f, 0f, 1f, 2f, -3f, 4f, 5f, -6f, 12f),
            preset.gainsDb,
        )
    }

    @Test
    fun importPresetsJson_rejectsInvalidInputs() {
        val blankName = """
            [{"id":"bad","name":"   ","gainsDb":[0,0,0,0,0,0,0,0,0,0]}]
        """.trimIndent()
        assertTrue(EqBuiltInPresets.importPresetsJson(blankName).isFailure)

        val wrongBandCount = """
            [{"id":"bad","name":"Short","gainsDb":[0,0,0,0,0]}]
        """.trimIndent()
        assertTrue(EqBuiltInPresets.importPresetsJson(wrongBandCount).isFailure)

        assertTrue(EqBuiltInPresets.importPresetsJson("{not-json}").isFailure)
    }
}
