package io.github.aotlover9baseeth.synergy.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneEqEngineTest {

    private class FakeSessionAdapter(
        override val audioSessionId: Int,
        override val backendKind: PhoneEqBackendKind = PhoneEqBackendKind.DYNAMICS_PROCESSING,
        override val bassBoostSupported: Boolean = true,
        override val virtualizerSupported: Boolean = false,
        private val applyFailure: Throwable? = null,
    ) : AudioEffectSessionAdapter {
        val appliedParameters = mutableListOf<PhoneEqParameters>()
        var isClosed: Boolean = false
            private set

        override fun apply(parameters: PhoneEqParameters): Result<Unit> {
            appliedParameters += parameters
            return if (applyFailure != null) {
                Result.failure(applyFailure)
            } else {
                Result.success(Unit)
            }
        }

        override fun close() {
            isClosed = true
        }
    }

    private class FakeAdapterFactory(
        private val backendKind: PhoneEqBackendKind = PhoneEqBackendKind.DYNAMICS_PROCESSING,
        private val failingSessionIds: Set<Int> = emptySet(),
        private val failureMessage: String = "DSP initialization failed",
    ) : AudioEffectAdapterFactory {
        val createdAdapters = linkedMapOf<Int, FakeSessionAdapter>()

        override fun create(audioSessionId: Int): Result<AudioEffectSessionAdapter> {
            if (audioSessionId in failingSessionIds) {
                return Result.failure(IllegalStateException(failureMessage))
            }
            val adapter = FakeSessionAdapter(
                audioSessionId = audioSessionId,
                backendKind = backendKind,
            )
            createdAdapters[audioSessionId] = adapter
            return Result.success(adapter)
        }
    }

    @Test
    fun parameterUpdatesReachAttachedAppSessions() {
        val factory = FakeAdapterFactory()
        val engine = PhoneEqEngine(adapterFactory = factory)

        val initialParams = PhoneEqParameters(
            gainsDb = listOf(4f, 3f, 2f, 0f, 0f, 0f, 0f, 1f, 2f, 3f),
            preampDb = -4f,
            bassBoostPercent = 35f,
        )
        engine.updateParameters(initialParams)

        engine.onAudioSessionOpened(101, "com.example.player")
        engine.onAudioSessionOpened(202, "com.example.podcast")

        val updatedParams = PhoneEqParameters(
            gainsDb = List(10) { 2f },
            preampDb = -2f,
            bassBoostPercent = 60f,
            virtualizerPercent = 25f,
        )
        engine.updateParameters(updatedParams)

        val adapter101 = factory.createdAdapters.getValue(101)
        val adapter202 = factory.createdAdapters.getValue(202)
        assertEquals(listOf(initialParams, updatedParams), adapter101.appliedParameters)
        assertEquals(listOf(initialParams, updatedParams), adapter202.appliedParameters)

        val caps = engine.capabilities.value
        assertEquals(PhoneEqBackendKind.DYNAMICS_PROCESSING, caps.backend)
        assertEquals(2, caps.activeSessionCount)
        assertFalse(caps.attachedToSessionZero)
        assertTrue(caps.bassBoostSupported)
        assertFalse(caps.virtualizerSupported)
        assertNull(caps.lastError)

        engine.close()
    }

    @Test
    fun closingSessionClosesAdapterAndUpdatesActiveSessionCount() {
        val factory = FakeAdapterFactory()
        val engine = PhoneEqEngine(adapterFactory = factory)

        engine.onAudioSessionOpened(11, "com.example.music")
        engine.onAudioSessionOpened(22, "com.example.radio")
        assertEquals(2, engine.capabilities.value.activeSessionCount)

        engine.onAudioSessionClosed(11)
        assertTrue(factory.createdAdapters.getValue(11).isClosed)
        assertFalse(factory.createdAdapters.getValue(22).isClosed)
        assertEquals(1, engine.capabilities.value.activeSessionCount)
        assertEquals(PhoneEqBackendKind.DYNAMICS_PROCESSING, engine.capabilities.value.backend)

        engine.onAudioSessionClosed(22)
        assertTrue(factory.createdAdapters.getValue(22).isClosed)
        assertEquals(0, engine.capabilities.value.activeSessionCount)
        assertEquals(PhoneEqBackendKind.UNAVAILABLE, engine.capabilities.value.backend)

        engine.close()
    }

    @Test
    fun sessionZeroFallbackLifecycleTracksAppSessionsAndToggle() {
        val factory = FakeAdapterFactory(backendKind = PhoneEqBackendKind.EQUALIZER)
        val engine = PhoneEqEngine(adapterFactory = factory)

        engine.setAllowSessionZeroFallback(true)

        val zeroAdapter = factory.createdAdapters.getValue(0)
        assertFalse(zeroAdapter.isClosed)
        assertTrue(engine.capabilities.value.attachedToSessionZero)
        assertEquals(0, engine.capabilities.value.activeSessionCount)
        assertEquals(PhoneEqBackendKind.EQUALIZER, engine.capabilities.value.backend)
        assertTrue(engine.capabilities.value.statusDetail.contains("session 0", ignoreCase = true))

        // Opening a real app session detaches session 0 fallback.
        engine.onAudioSessionOpened(55, "com.example.stream")
        assertTrue(zeroAdapter.isClosed)
        assertFalse(engine.capabilities.value.attachedToSessionZero)
        assertEquals(1, engine.capabilities.value.activeSessionCount)

        // Closing the app session while fallback remains enabled re-attaches session 0.
        engine.onAudioSessionClosed(55)
        val reattachedZero = factory.createdAdapters.getValue(0)
        assertFalse(reattachedZero.isClosed)
        assertTrue(engine.capabilities.value.attachedToSessionZero)
        assertEquals(0, engine.capabilities.value.activeSessionCount)

        // Disabling fallback closes session 0 cleanly.
        engine.setAllowSessionZeroFallback(false)
        assertTrue(reattachedZero.isClosed)
        assertFalse(engine.capabilities.value.attachedToSessionZero)
        assertEquals(PhoneEqBackendKind.UNAVAILABLE, engine.capabilities.value.backend)

        engine.close()
    }

    @Test
    fun failingAdapterFactorySurfacesUnavailableAndLastErrorWithoutCrashing() {
        val factory = FakeAdapterFactory(
            failingSessionIds = setOf(77, 0),
            failureMessage = "Hardware AudioEffect rejected session",
        )
        val engine = PhoneEqEngine(adapterFactory = factory)

        engine.onAudioSessionOpened(77, "com.example.broken")
        var caps = engine.capabilities.value
        assertEquals(PhoneEqBackendKind.UNAVAILABLE, caps.backend)
        assertEquals(0, caps.activeSessionCount)
        assertFalse(caps.attachedToSessionZero)
        assertNotNull(caps.lastError)
        assertTrue(caps.lastError!!.contains("Hardware AudioEffect rejected session"))

        engine.setAllowSessionZeroFallback(true)
        caps = engine.capabilities.value
        assertEquals(PhoneEqBackendKind.UNAVAILABLE, caps.backend)
        assertFalse(caps.attachedToSessionZero)
        assertNotNull(caps.lastError)

        engine.close()
    }

    @Test
    fun bypassStateAndTestSessionsPropagateCleanly() {
        val factory = FakeAdapterFactory()
        val engine = PhoneEqEngine(adapterFactory = factory)

        engine.attachTestSession(303)
        assertEquals(1, engine.capabilities.value.activeSessionCount)

        val bypassedParams = PhoneEqParameters(
            gainsDb = List(10) { 6f },
            preampDb = -6f,
            bypassed = true,
            bassBoostPercent = 80f,
            virtualizerPercent = 50f,
        )
        engine.updateParameters(bypassedParams)

        val activeParams = bypassedParams.copy(bypassed = false)
        engine.updateParameters(activeParams)

        val testAdapter = factory.createdAdapters.getValue(303)
        assertEquals(3, testAdapter.appliedParameters.size)
        assertFalse(testAdapter.appliedParameters[0].bypassed)
        assertTrue(testAdapter.appliedParameters[1].bypassed)
        assertFalse(testAdapter.appliedParameters[2].bypassed)

        engine.detachTestSession(303)
        assertTrue(testAdapter.isClosed)
        assertEquals(0, engine.capabilities.value.activeSessionCount)

        engine.close()
    }
}
