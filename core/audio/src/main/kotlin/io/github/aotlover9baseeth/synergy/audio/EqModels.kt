package io.github.aotlover9baseeth.synergy.audio

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Serializable 10-band equalizer preset configuration.
 *
 * @property id Stable unique identifier for the preset.
 * @property name User-visible preset title.
 * @property gainsDb Per-band gain values in decibels (typically clamped to `-12f..12f`).
 * @property isBuiltIn Whether this preset ships built-in with Synergy (read-only).
 */
@Serializable
data class EqPreset(
    val id: String,
    val name: String,
    val gainsDb: List<Float>,
    val isBuiltIn: Boolean = false,
)

/**
 * Built-in 10-band equalizer presets and utility functions for headroom calculation,
 * band interpolation, and JSON preset import/export.
 */
object EqBuiltInPresets {

    /** Minimum allowed per-band gain in dB. */
    const val MIN_GAIN_DB: Float = -12f

    /** Maximum allowed per-band gain in dB. */
    const val MAX_GAIN_DB: Float = 12f

    /** Center frequencies in Hz for Synergy's canonical 10-band equalizer. */
    val bandsHz: List<Int> = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    private val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    /** All 16 built-in equalizer presets matching the §17.4 specification. */
    val all: List<EqPreset> = listOf(
        builtIn("flat", "Flat", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        builtIn("bass_boost", "Bass Boost", 6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        builtIn("deep_bass", "Deep Bass", 7f, 6f, 3f, 1f, 0f, -1f, -1f, 0f, 0f, 0f),
        builtIn("treble_boost", "Treble Boost", 0f, 0f, 0f, 0f, 0f, 0f, 2f, 4f, 5f, 5f),
        builtIn("vocal", "Vocal", -2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
        builtIn("podcast", "Podcast", -4f, -3f, -1f, 1f, 3f, 4f, 3f, 2f, 0f, -2f),
        builtIn("rock", "Rock", 4f, 3f, 2f, 0f, -1f, 0f, 2f, 3f, 4f, 4f),
        builtIn("pop", "Pop", -1f, 0f, 2f, 3f, 4f, 3f, 1f, 0f, -1f, -1f),
        builtIn("hip_hop", "Hip-Hop", 5f, 4f, 2f, 3f, -1f, -1f, 1f, 0f, 2f, 3f),
        builtIn("electronic", "Electronic", 5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f),
        builtIn("classical", "Classical", 4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f),
        builtIn("jazz", "Jazz", 3f, 2f, 1f, 2f, -2f, -2f, 0f, 1f, 2f, 3f),
        builtIn("acoustic", "Acoustic", 4f, 3f, 2f, 1f, 2f, 1f, 2f, 3f, 2f, 1f),
        builtIn("night", "Night", 2f, 2f, 1f, 0f, 0f, -1f, -2f, -3f, -4f, -5f),
        builtIn("gaming", "Gaming", 3f, 2f, 0f, -1f, 0f, 2f, 4f, 4f, 3f, 2f),
        builtIn("loudness", "Loudness", 6f, 4f, 1f, 0f, -1f, 0f, 0f, 2f, 5f, 4f),
    )

    /**
     * Computes automatic pre-amp headroom attenuation in dB to prevent digital clipping.
     *
     * Returns `-maxPositiveGain` clamped to `[-12f, 0f]`, or `0f` when no band is boosted.
     */
    fun computeAutoHeadroomDb(gainsDb: List<Float>): Float {
        val maxGain = gainsDb.asSequence()
            .filter { it.isFinite() }
            .maxOrNull() ?: return 0f
        if (maxGain <= 0f) return 0f
        return (-maxGain).coerceIn(MIN_GAIN_DB, 0f)
    }

    /**
     * Linearly interpolates [sourceGainsDb] onto [targetCount] evenly spaced bands so that
     * the canonical 10-band UI curve can be mapped onto hardware or phone DSP band counts.
     */
    fun interpolateToBands(sourceGainsDb: List<Float>, targetCount: Int): List<Float> {
        if (targetCount <= 0) return emptyList()
        if (sourceGainsDb.isEmpty()) return List(targetCount) { 0f }
        if (sourceGainsDb.size == 1) return List(targetCount) { sourceGainsDb[0] }
        if (targetCount == 1) return listOf(sourceGainsDb[0])

        val lastSourceIndex = sourceGainsDb.lastIndex
        val lastTargetIndex = targetCount - 1
        return List(targetCount) { targetIndex ->
            val position = targetIndex.toFloat() * lastSourceIndex / lastTargetIndex
            val lowerIndex = position.toInt().coerceIn(0, lastSourceIndex)
            val upperIndex = (lowerIndex + 1).coerceAtMost(lastSourceIndex)
            val fraction = position - lowerIndex
            val lower = sourceGainsDb[lowerIndex]
            val upper = sourceGainsDb[upperIndex]
            lower + (upper - lower) * fraction
        }
    }

    /**
     * Serializes [presets] as pretty-printed JSON.
     */
    fun exportPresetsJson(presets: List<EqPreset>): String = json.encodeToString(presets)

    /**
     * Parses and validates a JSON list of [EqPreset] entries.
     *
     * Each preset must have a non-blank name and exactly 10 finite gain values, which are
     * clamped to `-12f..12f`.
     */
    fun importPresetsJson(raw: String): Result<List<EqPreset>> = runCatching {
        val decoded = json.decodeFromString<List<EqPreset>>(raw)
        decoded.mapIndexed { index, preset ->
            require(preset.name.isNotBlank()) {
                "Preset at index $index must have a non-blank name."
            }
            require(preset.gainsDb.size == bandsHz.size) {
                "Preset '${preset.name}' must have ${bandsHz.size} bands, got ${preset.gainsDb.size}."
            }
            require(preset.gainsDb.all { it.isFinite() }) {
                "Preset '${preset.name}' contains non-finite gain values."
            }
            preset.copy(
                gainsDb = preset.gainsDb.map { it.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) },
            )
        }
    }

    private fun builtIn(slug: String, name: String, vararg gains: Float): EqPreset = EqPreset(
        id = "builtin_$slug",
        name = name,
        gainsDb = gains.toList(),
        isBuiltIn = true,
    )
}
