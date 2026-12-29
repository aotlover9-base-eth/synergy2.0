package io.github.aotlover9baseeth.synergy.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Active Android DSP backend attached to an audio session.
 */
enum class PhoneEqBackendKind {
    DYNAMICS_PROCESSING,
    EQUALIZER,
    UNAVAILABLE,
}

/**
 * User-configured parameters for the phone-side equalizer processor.
 *
 * @property gainsDb 10-band gain curve in dB matching [EqBuiltInPresets.bandsHz].
 * @property preampDb Pre-amplification / headroom gain in dB.
 * @property bypassed Whether processing is bypassed while keeping state preserved.
 * @property bassBoostPercent Bass boost strength in `0f..100f`.
 * @property virtualizerPercent Virtualizer strength in `0f..100f`.
 */
data class PhoneEqParameters(
    val gainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
    val preampDb: Float = 0f,
    val bypassed: Boolean = false,
    val bassBoostPercent: Float = 0f,
    val virtualizerPercent: Float = 0f,
)

/**
 * Observed capabilities and session attachment status of [PhoneEqEngine].
 */
data class PhoneAudioFxCapabilities(
    val backend: PhoneEqBackendKind = PhoneEqBackendKind.UNAVAILABLE,
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val activeSessionCount: Int = 0,
    val attachedToSessionZero: Boolean = false,
    val statusDetail: String = "",
    val lastError: String? = null,
)

/**
 * Abstraction over Android audio effects attached to a single audio session ID.
 */
interface AudioEffectSessionAdapter : AutoCloseable {
    val audioSessionId: Int
    val backendKind: PhoneEqBackendKind
    val bassBoostSupported: Boolean
    val virtualizerSupported: Boolean

    fun apply(parameters: PhoneEqParameters): Result<Unit>
}

/**
 * Factory creating [AudioEffectSessionAdapter] instances for an audio session ID.
 */
fun interface AudioEffectAdapterFactory {
    fun create(audioSessionId: Int): Result<AudioEffectSessionAdapter>
}

/**
 * Real Android implementation of [AudioEffectSessionAdapter] using [DynamicsProcessing] as
 * the primary 10-band DSP path with automatic fallback to legacy [Equalizer], plus optional
 * [BassBoost] and [Virtualizer] auxiliary effects when supported by the device.
 */
class AndroidAudioEffectSessionAdapter private constructor(
    override val audioSessionId: Int,
    override val backendKind: PhoneEqBackendKind,
    private val dynamicsProcessing: DynamicsProcessing?,
    private val equalizer: Equalizer?,
    private val bassBoost: BassBoost?,
    @Suppress("DEPRECATION")
    private val virtualizer: Virtualizer?,
) : AudioEffectSessionAdapter {

    override val bassBoostSupported: Boolean = bassBoost != null
    override val virtualizerSupported: Boolean = virtualizer != null

    private var closed = false

    override fun apply(parameters: PhoneEqParameters): Result<Unit> = runCatching {
        check(!closed) { "AudioEffectSessionAdapter for session $audioSessionId is closed." }

        val normalizedGains = normalizeGains(parameters.gainsDb)
        val preampDb = if (parameters.preampDb.isFinite()) {
            parameters.preampDb.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB)
        } else {
            0f
        }
        val enabled = !parameters.bypassed

        when (backendKind) {
            PhoneEqBackendKind.DYNAMICS_PROCESSING -> {
                val dp = requireNotNull(dynamicsProcessing) {
                    "DynamicsProcessing instance is missing."
                }
                dp.setInputGainAllChannelsTo(preampDb)
                val bandsHz = EqBuiltInPresets.bandsHz
                val preEq = DynamicsProcessing.Eq(true, enabled, bandsHz.size)
                bandsHz.forEachIndexed { index, cutoffHz ->
                    preEq.setBand(
                        index,
                        DynamicsProcessing.EqBand(enabled, cutoffHz.toFloat(), normalizedGains[index]),
                    )
                }
                dp.setPreEqAllChannelsTo(preEq)
                val status = dp.setEnabled(enabled)
                check(status == AudioEffect.SUCCESS) {
                    "DynamicsProcessing.setEnabled($enabled) returned error $status."
                }
            }

            PhoneEqBackendKind.EQUALIZER -> {
                val eq = requireNotNull(equalizer) {
                    "Equalizer instance is missing."
                }
                val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
                if (bandCount > 0) {
                    val range = eq.bandLevelRange
                    val minMb = range.getOrElse(0) { -1500 }.toInt()
                    val maxMb = range.getOrElse(1) { 1500 }.toInt()
                    val centerFreqsHz = List(bandCount) { index ->
                        eq.getCenterFreq(index.toShort()) / 1000
                    }
                    val mappedGains = mapGainsToEqualizerBands(
                        sourceGainsDb = normalizedGains,
                        centerFreqsHz = centerFreqsHz,
                    )
                    mappedGains.forEachIndexed { bandIndex, gainDb ->
                        val effectiveDb = gainDb + preampDb
                        val millibels = (effectiveDb * 100f).roundToInt()
                            .coerceIn(minMb, maxMb)
                            .toShort()
                        eq.setBandLevel(bandIndex.toShort(), millibels)
                    }
                }
                val status = eq.setEnabled(enabled)
                check(status == AudioEffect.SUCCESS) {
                    "Equalizer.setEnabled($enabled) returned error $status."
                }
            }

            PhoneEqBackendKind.UNAVAILABLE -> {
                error("No audio effect backend is available for session $audioSessionId.")
            }
        }

        applyBassBoost(parameters.bassBoostPercent, enabled)
        applyVirtualizer(parameters.virtualizerPercent, enabled)
    }

    private fun applyBassBoost(percent: Float, effectEnabled: Boolean) {
        val effect = bassBoost ?: return
        try {
            val strength = percentToStrength(percent)
            effect.setStrength(strength)
            effect.setEnabled(effectEnabled && strength > 0)
        } catch (_: RuntimeException) {
            // Optional vendor effect failed; keep primary EQ active.
        }
    }

    @Suppress("DEPRECATION")
    private fun applyVirtualizer(percent: Float, effectEnabled: Boolean) {
        val effect = virtualizer ?: return
        try {
            val strength = percentToStrength(percent)
            effect.setStrength(strength)
            effect.setEnabled(effectEnabled && strength > 0)
        } catch (_: RuntimeException) {
            // Optional vendor effect failed; keep primary EQ active.
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            dynamicsProcessing?.release()
        } catch (_: RuntimeException) {
            // Best-effort release on close.
        }
        try {
            equalizer?.release()
        } catch (_: RuntimeException) {
            // Best-effort release on close.
        }
        try {
            bassBoost?.release()
        } catch (_: RuntimeException) {
            // Best-effort release on close.
        }
        @Suppress("DEPRECATION")
        try {
            virtualizer?.release()
        } catch (_: RuntimeException) {
            // Best-effort release on close.
        }
    }

    companion object {
        private const val STEREO_CHANNEL_COUNT = 2
        private const val MIN_PREAMP_DB = -24f
        private const val MAX_PREAMP_DB = 12f

        internal fun create(audioSessionId: Int): Result<AndroidAudioEffectSessionAdapter> {
            var dp: DynamicsProcessing? = null
            var eq: Equalizer? = null
            var backend = PhoneEqBackendKind.UNAVAILABLE

            var dpFailure: Throwable? = null
            try {
                val bandsHz = EqBuiltInPresets.bandsHz
                val preEq = DynamicsProcessing.Eq(true, true, bandsHz.size).apply {
                    bandsHz.forEachIndexed { index, cutoffHz ->
                        setBand(index, DynamicsProcessing.EqBand(true, cutoffHz.toFloat(), 0f))
                    }
                }
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    STEREO_CHANNEL_COUNT,
                    true,
                    bandsHz.size,
                    false,
                    0,
                    false,
                    0,
                    false,
                )
                    .setPreEqAllChannelsTo(preEq)
                    .setInputGainAllChannelsTo(0f)
                    .build()
                dp = DynamicsProcessing(0, audioSessionId, config)
                backend = PhoneEqBackendKind.DYNAMICS_PROCESSING
            } catch (e: RuntimeException) {
                dpFailure = e
                try {
                    dp?.release()
                } catch (_: RuntimeException) {
                    // Best-effort cleanup after failure.
                }
                dp = null
            }

            if (dp == null) {
                try {
                    eq = Equalizer(0, audioSessionId)
                    backend = PhoneEqBackendKind.EQUALIZER
                } catch (e: RuntimeException) {
                    try {
                        eq?.release()
                    } catch (_: RuntimeException) {
                        // Best-effort cleanup after failure.
                    }
                    val message = buildString {
                        append("Failed to attach DynamicsProcessing")
                        dpFailure?.message?.let { append(" ($it)") }
                        append(" and Equalizer (${e.message ?: e::class.simpleName}) to session $audioSessionId.")
                    }
                    return Result.failure(IllegalStateException(message, e))
                }
            }

            val bassBoost = createBassBoost(audioSessionId)
            val virtualizer = createVirtualizer(audioSessionId)

            return Result.success(
                AndroidAudioEffectSessionAdapter(
                    audioSessionId = audioSessionId,
                    backendKind = backend,
                    dynamicsProcessing = dp,
                    equalizer = eq,
                    bassBoost = bassBoost,
                    virtualizer = virtualizer,
                ),
            )
        }

        private fun createBassBoost(audioSessionId: Int): BassBoost? {
            var effect: BassBoost? = null
            return try {
                effect = BassBoost(0, audioSessionId)
                if (effect.strengthSupported) {
                    effect
                } else {
                    try {
                        effect.release()
                    } catch (_: RuntimeException) {
                        // Best-effort release when unsupported.
                    }
                    null
                }
            } catch (_: RuntimeException) {
                try {
                    effect?.release()
                } catch (_: RuntimeException) {
                    // Best-effort cleanup after constructor failure.
                }
                null
            }
        }

        @Suppress("DEPRECATION")
        private fun createVirtualizer(audioSessionId: Int): Virtualizer? {
            var effect: Virtualizer? = null
            return try {
                effect = Virtualizer(0, audioSessionId)
                if (effect.strengthSupported) {
                    effect
                } else {
                    try {
                        effect.release()
                    } catch (_: RuntimeException) {
                        // Best-effort release when unsupported.
                    }
                    null
                }
            } catch (_: RuntimeException) {
                try {
                    effect?.release()
                } catch (_: RuntimeException) {
                    // Best-effort cleanup after constructor failure.
                }
                null
            }
        }

        private fun percentToStrength(percent: Float): Short {
            val clamped = if (percent.isFinite()) percent.coerceIn(0f, 100f) else 0f
            return (clamped / 100f * 1000f).toInt().coerceIn(0, 1000).toShort()
        }

        private fun normalizeGains(gainsDb: List<Float>): List<Float> {
            val bandCount = EqBuiltInPresets.bandsHz.size
            return List(bandCount) { index ->
                val raw = gainsDb.getOrElse(index) { 0f }
                if (raw.isFinite()) {
                    raw.coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB)
                } else {
                    0f
                }
            }
        }

        private fun mapGainsToEqualizerBands(
            sourceGainsDb: List<Float>,
            centerFreqsHz: List<Int>,
        ): List<Float> {
            if (centerFreqsHz.isEmpty()) return emptyList()
            val sourceFreqs = EqBuiltInPresets.bandsHz
            if (sourceFreqs.size != sourceGainsDb.size || centerFreqsHz.any { it <= 0 }) {
                return EqBuiltInPresets.interpolateToBands(sourceGainsDb, centerFreqsHz.size)
            }
            return centerFreqsHz.map { targetHz ->
                interpolateAtFrequencyHz(targetHz, sourceFreqs, sourceGainsDb)
            }
        }

        private fun interpolateAtFrequencyHz(
            targetHz: Int,
            sourceFreqsHz: List<Int>,
            sourceGainsDb: List<Float>,
        ): Float {
            if (targetHz <= sourceFreqsHz.first()) return sourceGainsDb.first()
            if (targetHz >= sourceFreqsHz.last()) return sourceGainsDb.last()

            val targetLog = ln(targetHz.toDouble())
            for (i in 0 until sourceFreqsHz.lastIndex) {
                val lowerHz = sourceFreqsHz[i]
                val upperHz = sourceFreqsHz[i + 1]
                if (targetHz in lowerHz..upperHz) {
                    val lowerLog = ln(lowerHz.toDouble())
                    val upperLog = ln(upperHz.toDouble())
                    val span = upperLog - lowerLog
                    val fraction = if (span > 0.0) ((targetLog - lowerLog) / span).toFloat() else 0f
                    return sourceGainsDb[i] + (sourceGainsDb[i + 1] - sourceGainsDb[i]) * fraction
                }
            }
            return sourceGainsDb.last()
        }
    }
}

/**
 * Default [AudioEffectAdapterFactory] backed by Android's [DynamicsProcessing] and [Equalizer].
 */
class AndroidAudioEffectFactory : AudioEffectAdapterFactory {
    override fun create(audioSessionId: Int): Result<AudioEffectSessionAdapter> =
        AndroidAudioEffectSessionAdapter.create(audioSessionId)
}

/**
 * Coordinates phone-side DSP attachment across Android audio playback sessions, built-in test
 * sessions, and an explicit opt-in session-0 global output mix fallback.
 */
class PhoneEqEngine(
    private val context: Context? = null,
    private val adapterFactory: AudioEffectAdapterFactory = AndroidAudioEffectFactory(),
) : AutoCloseable {

    private data class SessionEntry(
        val adapter: AudioEffectSessionAdapter,
        val packageName: String?,
        val isTestSession: Boolean,
    )

    private val lock = Any()
    private val activeSessions = linkedMapOf<Int, SessionEntry>()
    private var sessionZeroAdapter: AudioEffectSessionAdapter? = null
    private var currentParameters = PhoneEqParameters()
    private var allowSessionZeroFallback = false
    private var receiverRegistered = false
    private var started = false
    private var closed = false
    private var lastError: String? = null

    private val _capabilities = MutableStateFlow(
        PhoneAudioFxCapabilities(
            statusDetail = WAITING_FOR_SESSION_DETAIL,
        ),
    )

    /** Live DSP backend and session attachment capabilities. */
    val capabilities: StateFlow<PhoneAudioFxCapabilities> = _capabilities.asStateFlow()

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            if (sessionId <= 0) return
            when (action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    val packageName = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
                    onAudioSessionOpened(sessionId, packageName)
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    onAudioSessionClosed(sessionId)
                }
            }
        }
    }

    /**
     * Starts listening for Android audio effect session broadcasts and attaches session 0 if
     * fallback is enabled and no app session is currently active.
     */
    fun start() {
        synchronized(lock) {
            if (closed) return
            started = true
            registerReceiverLocked()
            if (activeSessions.isEmpty() && allowSessionZeroFallback && sessionZeroAdapter == null) {
                attachSessionZeroLocked()
            }
            publishCapabilitiesLocked()
        }
    }

    /**
     * Stops broadcast listening and releases all attached audio effect adapters.
     */
    fun stop() {
        synchronized(lock) {
            started = false
            unregisterReceiverLocked()
            closeAllAdaptersLocked()
            lastError = null
            publishCapabilitiesLocked()
        }
    }

    /**
     * Attaches DSP processing to an opened app audio playback session ([sessionId] > 0).
     */
    fun onAudioSessionOpened(sessionId: Int, packageName: String? = null) {
        synchronized(lock) {
            if (closed || sessionId <= 0) return
            openSessionLocked(
                sessionId = sessionId,
                packageName = packageName,
                isTestSession = false,
            )
        }
    }

    /**
     * Detaches and releases DSP processing for a closed app audio playback session.
     */
    fun onAudioSessionClosed(sessionId: Int) {
        synchronized(lock) {
            if (closed || sessionId <= 0) return
            closeSessionLocked(sessionId)
        }
    }

    /**
     * Updates EQ, preamp, bypass, bass boost, and virtualizer parameters on all active sessions.
     */
    fun updateParameters(params: PhoneEqParameters) {
        synchronized(lock) {
            if (closed) return
            currentParameters = params
            var errorMessage: String? = null
            activeSessions.values.forEach { entry ->
                entry.adapter.apply(params).onFailure { error ->
                    errorMessage = error.message ?: "Failed to apply phone EQ parameters."
                }
            }
            sessionZeroAdapter?.let { zeroAdapter ->
                zeroAdapter.apply(params).onFailure { error ->
                    errorMessage = error.message ?: "Failed to apply phone EQ parameters to session 0."
                }
            }
            lastError = errorMessage
            publishCapabilitiesLocked()
        }
    }

    /**
     * Attaches DSP processing to an internal built-in test playback session ([sessionId] > 0).
     */
    fun attachTestSession(sessionId: Int) {
        synchronized(lock) {
            if (closed || sessionId <= 0) return
            openSessionLocked(
                sessionId = sessionId,
                packageName = TEST_SESSION_PACKAGE,
                isTestSession = true,
            )
        }
    }

    /**
     * Detaches and releases DSP processing from a built-in test playback session.
     */
    fun detachTestSession(sessionId: Int) {
        synchronized(lock) {
            if (closed || sessionId <= 0) return
            closeSessionLocked(sessionId)
        }
    }

    /**
     * Enables or disables attaching to Android global output mix session `0` when no real or test
     * audio session is open.
     */
    fun setAllowSessionZeroFallback(enabled: Boolean) {
        synchronized(lock) {
            if (closed) return
            allowSessionZeroFallback = enabled
            if (enabled) {
                if (activeSessions.isEmpty() && sessionZeroAdapter == null) {
                    attachSessionZeroLocked()
                }
            } else {
                detachSessionZeroLocked()
                if (activeSessions.isEmpty()) {
                    lastError = null
                }
            }
            publishCapabilitiesLocked()
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            started = false
            unregisterReceiverLocked()
            closeAllAdaptersLocked()
            lastError = null
            publishCapabilitiesLocked()
        }
    }

    private fun openSessionLocked(
        sessionId: Int,
        packageName: String?,
        isTestSession: Boolean,
    ) {
        detachSessionZeroLocked()

        val existing = activeSessions[sessionId]
        if (existing != null) {
            val applyResult = existing.adapter.apply(currentParameters)
            activeSessions[sessionId] = existing.copy(
                packageName = packageName ?: existing.packageName,
                isTestSession = existing.isTestSession || isTestSession,
            )
            lastError = applyResult.exceptionOrNull()?.message
            publishCapabilitiesLocked()
            return
        }

        val createResult = adapterFactory.create(sessionId)
        createResult.fold(
            onSuccess = { adapter ->
                val applyResult = adapter.apply(currentParameters)
                activeSessions[sessionId] = SessionEntry(
                    adapter = adapter,
                    packageName = packageName,
                    isTestSession = isTestSession,
                )
                lastError = applyResult.exceptionOrNull()?.message
            },
            onFailure = { error ->
                lastError = error.message ?: "Unable to attach audio effects to session $sessionId."
            },
        )
        publishCapabilitiesLocked()
    }

    private fun closeSessionLocked(sessionId: Int) {
        val removed = activeSessions.remove(sessionId)
        if (removed != null) {
            closeAdapterQuietly(removed.adapter)
        }
        if (activeSessions.isEmpty()) {
            if (allowSessionZeroFallback) {
                attachSessionZeroLocked()
            } else {
                lastError = null
            }
        }
        publishCapabilitiesLocked()
    }

    private fun attachSessionZeroLocked() {
        if (sessionZeroAdapter != null) return
        adapterFactory.create(SESSION_ZERO_ID).fold(
            onSuccess = { adapter ->
                val applyResult = adapter.apply(currentParameters)
                sessionZeroAdapter = adapter
                lastError = applyResult.exceptionOrNull()?.message
            },
            onFailure = { error ->
                sessionZeroAdapter = null
                lastError = error.message ?: "Unable to attach audio effects to session 0 fallback."
            },
        )
    }

    private fun detachSessionZeroLocked() {
        val zero = sessionZeroAdapter ?: return
        sessionZeroAdapter = null
        closeAdapterQuietly(zero)
    }

    private fun closeAllAdaptersLocked() {
        activeSessions.values.forEach { entry ->
            closeAdapterQuietly(entry.adapter)
        }
        activeSessions.clear()
        detachSessionZeroLocked()
    }

    private fun closeAdapterQuietly(adapter: AudioEffectSessionAdapter) {
        try {
            adapter.close()
        } catch (_: Exception) {
            // Best-effort adapter cleanup.
        }
    }

    private fun registerReceiverLocked() {
        if (receiverRegistered) return
        val appContext = context?.applicationContext ?: context ?: return
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(
            appContext,
            sessionReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun unregisterReceiverLocked() {
        if (!receiverRegistered) return
        val appContext = context?.applicationContext ?: context
        if (appContext != null) {
            try {
                appContext.unregisterReceiver(sessionReceiver)
            } catch (_: IllegalArgumentException) {
                // Receiver already unregistered.
            }
        }
        receiverRegistered = false
    }

    private fun publishCapabilitiesLocked() {
        val adapters = buildList {
            activeSessions.values.forEach { add(it.adapter) }
            sessionZeroAdapter?.let { add(it) }
        }
        val resolvedBackend = when {
            adapters.any { it.backendKind == PhoneEqBackendKind.DYNAMICS_PROCESSING } ->
                PhoneEqBackendKind.DYNAMICS_PROCESSING
            adapters.any { it.backendKind == PhoneEqBackendKind.EQUALIZER } ->
                PhoneEqBackendKind.EQUALIZER
            else -> PhoneEqBackendKind.UNAVAILABLE
        }
        val attachedZero = sessionZeroAdapter != null
        val sessionCount = activeSessions.size
        val detail = when {
            attachedZero ->
                "Attached to global session 0 fallback (${resolvedBackend.name}). OEM firmware may ignore or restrict session 0 effects."
            sessionCount > 0 ->
                "Attached to $sessionCount active audio session(s) via ${resolvedBackend.name}."
            lastError != null ->
                "Audio effect unavailable: $lastError"
            else -> WAITING_FOR_SESSION_DETAIL
        }

        _capabilities.value = PhoneAudioFxCapabilities(
            backend = resolvedBackend,
            bassBoostSupported = adapters.any { it.bassBoostSupported },
            virtualizerSupported = adapters.any { it.virtualizerSupported },
            activeSessionCount = sessionCount,
            attachedToSessionZero = attachedZero,
            statusDetail = detail,
            lastError = lastError,
        )
    }

    private companion object {
        const val SESSION_ZERO_ID = 0
        const val TEST_SESSION_PACKAGE = "io.github.aotlover9baseeth.synergy.testtone"
        const val WAITING_FOR_SESSION_DETAIL =
            "Waiting for an active audio playback session (player broadcast or built-in test tone)."
    }
}

/**
 * Safe built-in test audio generator playing a gentle low-volume warm triad chord
 * (`220 Hz + 330 Hz + 440 Hz`) through an Android [AudioTrack] so users can verify EQ
 * changes without opening an external music app.
 */
class EqTestAudioPlayer : AutoCloseable {

    private val lock = Any()
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var _audioSessionId: Int = 0

    @Volatile
    private var _isPlaying: Boolean = false

    /** Android audio session ID of the active test [AudioTrack], or `0` when stopped. */
    val audioSessionId: Int
        get() = _audioSessionId

    /** Whether the test triad chord is currently playing. */
    val isPlaying: Boolean
        get() = _isPlaying

    /**
     * Starts looping the low-volume `220 Hz + 330 Hz + 440 Hz` test chord.
     */
    fun start() {
        synchronized(lock) {
            if (_isPlaying && audioTrack != null) return
            stopLocked()
            try {
                val samples = generateTriadSamples()
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE_HZ)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                val written = track.write(samples, 0, samples.size)
                if (written <= 0) {
                    try {
                        track.release()
                    } catch (_: RuntimeException) {
                        // Best-effort release on write failure.
                    }
                    return
                }
                track.setLoopPoints(0, samples.size, -1)
                track.play()
                audioTrack = track
                _audioSessionId = track.audioSessionId.coerceAtLeast(0)
                _isPlaying = true
            } catch (_: Throwable) {
                stopLocked()
            }
        }
    }

    /**
     * Stops playback and releases the underlying [AudioTrack].
     */
    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    override fun close() {
        stop()
    }

    private fun stopLocked() {
        val track = audioTrack
        audioTrack = null
        _audioSessionId = 0
        _isPlaying = false
        if (track != null) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
                track.stop()
            } catch (_: Throwable) {
                // Ignore AudioTrack stop errors during teardown.
            }
            try {
                track.release()
            } catch (_: Throwable) {
                // Ignore AudioTrack release errors during teardown.
            }
        }
    }

    private fun generateTriadSamples(): ShortArray {
        val totalSamples = SAMPLE_RATE_HZ
        val samples = ShortArray(totalSamples)
        val twoPi = 2.0 * PI
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE_HZ
            val triad = (
                sin(twoPi * FREQ_ROOT_HZ * t) +
                    sin(twoPi * FREQ_FIFTH_HZ * t) +
                    sin(twoPi * FREQ_OCTAVE_HZ * t)
                ) / 3.0
            val scaled = (triad * AMPLITUDE * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            samples[i] = scaled.toShort()
        }
        return samples
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 44_100
        const val FREQ_ROOT_HZ = 220.0
        const val FREQ_FIFTH_HZ = 330.0
        const val FREQ_OCTAVE_HZ = 440.0
        const val AMPLITUDE = 0.18
    }
}
