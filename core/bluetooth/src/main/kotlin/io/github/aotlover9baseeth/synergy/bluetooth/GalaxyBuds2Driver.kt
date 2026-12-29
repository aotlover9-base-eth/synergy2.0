/*
 * Copyright (C) 2026 Synergy Contributors
 *
 * This file is part of Synergy.
 *
 * Synergy is free software: you can redistribute it and/or modify it under the terms of
 * the GNU Affero General Public License as published by the Free Software Foundation,
 * either version 3 of the License, or (at your option) any later version.
 *
 * Attribution: Protocol ported from timschneeb/GalaxyBudsClient (GPL-3.0, commit b5906c4).
 */
package io.github.aotlover9baseeth.synergy.bluetooth

import android.os.Build
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.protocol.galaxy.Buds2Ack
import io.github.aotlover9baseeth.synergy.protocol.galaxy.Buds2Placement
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxyBuds2Codec
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxySppMessage
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxyStreamDecoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

/**
 * [VendorDriver] for Samsung Galaxy Buds2 (`SM-R177`) over Classic SPP/RFCOMM.
 *
 * Marked [SupportStatus.BETA] until verified against physical hardware.
 */
class GalaxyBuds2Driver(
    private val logSink: ProtocolLogSink = ProtocolLogSink { _, _, _, _ -> },
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val commandTimeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val androidSdkInt: Int = Build.VERSION.SDK_INT,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : VendorDriver {

    override val id: String = DRIVER_ID

    override val status: SupportStatus = SupportStatus.BETA

    override fun match(device: DeviceFacts): MatchScore {
        val loweredName = device.name?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (loweredName.contains("pro")) {
            return MatchScore.NONE
        }

        val normalizedUuids = UuidDirectory.normalizeAll(device.serviceUuids)
        val hasBuds2Uuid = UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID in normalizedUuids

        val matchesModelName = loweredName.contains("galaxy buds2") ||
            loweredName.contains("galaxy buds 2") ||
            loweredName == "buds2" ||
            loweredName.contains("sm-r177")

        val matchesUuidAndBuds2Hint = hasBuds2Uuid &&
            (loweredName.contains("buds2") || loweredName.contains("buds 2") || loweredName.contains("sm-r177"))

        return if (matchesModelName || matchesUuidAndBuds2Hint) {
            MatchScore.EXACT
        } else {
            MatchScore.NONE
        }
    }

    override suspend fun open(device: DeviceFacts, transport: Transport): DeviceSession {
        if (transport !is ByteStreamTransport) {
            logSink.log(
                DiagnosticLevel.WARN,
                LOG_TAG,
                "Rejected incompatible transport for Galaxy Buds2",
                device.id,
            )
            return ClosedFailedSession(
                transport = transport,
                error = "Galaxy Buds2 requires a ByteStreamTransport.",
            )
        }

        val session = GalaxyBuds2Session(
            deviceFacts = device,
            transport = transport,
            logSink = logSink,
            dispatcher = dispatcher,
            commandTimeoutMs = commandTimeoutMs,
            androidSdkInt = androidSdkInt,
            clockEpochMs = clockEpochMs,
        )
        session.start()
        return session
    }

    companion object {
        const val DRIVER_ID = "galaxy-buds2"
        const val DEFAULT_COMMAND_TIMEOUT_MS = 1_500L
        private const val LOG_TAG = "GalaxyBuds2"

        val CANDIDATE_SERVICE_UUIDS = listOf(
            UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID,
            UuidDirectory.SPP_UUID,
        )
    }
}

private class ClosedFailedSession(
    private val transport: Transport,
    error: String,
) : DeviceSession {

    private val _state = MutableStateFlow(
        DeviceState(
            isConnected = false,
            lastError = error,
        ),
    )
    override val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _capabilities = MutableStateFlow<Set<Capability>>(emptySet())
    override val capabilities: StateFlow<Set<Capability>> = _capabilities.asStateFlow()

    init {
        close()
    }

    override suspend fun send(command: DeviceCommand): CommandResult = CommandResult.NotConnected

    override fun close() {
        try {
            transport.close()
        } catch (_: Exception) {
            // Ignore close errors on incompatible transport cleanup.
        }
    }
}

/**
 * Active [DeviceSession] communicating with Samsung Galaxy Buds2 over an RFCOMM [ByteStreamTransport].
 */
class GalaxyBuds2Session(
    private val deviceFacts: DeviceFacts,
    private val transport: ByteStreamTransport,
    private val logSink: ProtocolLogSink = ProtocolLogSink { _, _, _, _ -> },
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val commandTimeoutMs: Long = GalaxyBuds2Driver.DEFAULT_COMMAND_TIMEOUT_MS,
    private val androidSdkInt: Int = Build.VERSION.SDK_INT,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : DeviceSession {

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val commandMutex = Mutex()
    private val pendingLock = Any()

    private var readerJob: Job? = null
    private var pendingAckMsgId: Byte? = null
    private var pendingAckDeferred: CompletableDeferred<Buds2Ack?>? = null
    private var lastRevision: Int? = null

    private val _state = MutableStateFlow(
        DeviceState(
            isConnected = transport.isOpen,
            activeServiceUuid = transport.serviceUuid,
        ),
    )
    override val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _capabilities = MutableStateFlow<Set<Capability>>(emptySet())
    override val capabilities: StateFlow<Set<Capability>> = _capabilities.asStateFlow()

    /**
     * Starts the background SPP frame reader and sends the `MANAGER_INFO` handshake.
     * Safe to invoke multiple times; subsequent calls are no-ops.
     */
    suspend fun start() {
        if (closed.get()) return
        if (!started.compareAndSet(false, true)) return

        if (!transport.isOpen) {
            handleDisconnect("Bluetooth transport is closed.")
            return
        }

        ensureReaderStarted()
        commandMutex.withLock {
            if (!isSessionConnected()) return@withLock
            try {
                writeFrame(GalaxyBuds2Codec.managerInfo(androidSdkInt))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                handleDisconnect(MacRedactor.redactLogs(e.message ?: "Failed to send MANAGER_INFO."))
            }
        }
    }

    override suspend fun send(command: DeviceCommand): CommandResult {
        val spec = buildCommandSpec(command)
            ?: return CommandResult.Unsupported(unsupportedReason(command))

        if (closed.get() || !transport.isOpen || !_state.value.isConnected) {
            return CommandResult.NotConnected
        }

        ensureReaderStarted()

        return commandMutex.withLock {
            if (!isSessionConnected()) {
                return@withLock CommandResult.NotConnected
            }

            val expectedAckMsgId = spec.expectedAckMsgId
            if (expectedAckMsgId == null) {
                try {
                    writeFrame(spec.frame)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    handleDisconnect(MacRedactor.redactLogs(e.message ?: "Failed to write command frame."))
                    return@withLock CommandResult.NotConnected
                }
                _state.update { current -> spec.applySuccess(current) }
                return@withLock CommandResult.Success
            }

            for (attempt in 0..MAX_COMMAND_RETRIES) {
                if (!isSessionConnected()) {
                    return@withLock CommandResult.NotConnected
                }

                val deferred = CompletableDeferred<Buds2Ack?>()
                synchronized(pendingLock) {
                    pendingAckMsgId = expectedAckMsgId
                    pendingAckDeferred = deferred
                }

                try {
                    writeFrame(spec.frame)
                } catch (e: CancellationException) {
                    clearPendingAck(deferred)
                    throw e
                } catch (e: Throwable) {
                    clearPendingAck(deferred)
                    handleDisconnect(MacRedactor.redactLogs(e.message ?: "Failed to write command frame."))
                    return@withLock CommandResult.NotConnected
                }

                val ack = try {
                    withTimeoutOrNull(commandTimeoutMs) {
                        deferred.await()
                    }
                } finally {
                    clearPendingAck(deferred)
                }

                if (ack != null) {
                    _state.update { current -> spec.applySuccess(current) }
                    return@withLock CommandResult.Success
                }

                if (!isSessionConnected()) {
                    return@withLock CommandResult.NotConnected
                }

                if (attempt < MAX_COMMAND_RETRIES) {
                    logSink.log(
                        DiagnosticLevel.DEBUG,
                        LOG_TAG,
                        "Timed out waiting for ACK 0x${(expectedAckMsgId.toInt() and 0xFF).toString(16)}; retrying once",
                        deviceFacts.id,
                    )
                }
            }

            logSink.log(
                DiagnosticLevel.WARN,
                LOG_TAG,
                "Command 0x${(expectedAckMsgId.toInt() and 0xFF).toString(16)} timed out after retry",
                deviceFacts.id,
            )
            CommandResult.Timeout
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        cancelPendingAck()
        readerJob?.cancel()
        scope.cancel()
        try {
            transport.close()
        } catch (_: Exception) {
            // Ignore close errors on teardown.
        }
        _state.update { it.copy(isConnected = false) }
    }

    private fun ensureReaderStarted() {
        if (closed.get() || readerJob != null) return
        readerJob = scope.launch {
            readLoop()
        }
    }

    private suspend fun readLoop() {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        val decoder = GalaxyStreamDecoder()

        try {
            while (currentCoroutineContext().isActive && !closed.get() && transport.isOpen) {
                val bytesRead = transport.read(buffer)
                if (bytesRead < 0) {
                    handleDisconnect(errorMessage = null)
                    break
                }
                if (bytesRead == 0) {
                    yield()
                    continue
                }

                val chunk = buffer.copyOf(bytesRead)
                logSink.log(
                    DiagnosticLevel.DEBUG,
                    LOG_TAG,
                    "RX ${ProtocolHex.format(chunk)}",
                    deviceFacts.id,
                )

                val messages = decoder.feed(chunk)
                for (message in messages) {
                    handleMessage(message)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!closed.get()) {
                handleDisconnect(MacRedactor.redactLogs(e.message ?: "Bluetooth stream read failed."))
            }
        }
    }

    private fun handleMessage(message: GalaxySppMessage) {
        when (message.id) {
            GalaxyBuds2Codec.MsgId.EXTENDED_STATUS_UPDATED -> handleExtendedStatus(message.payload)
            GalaxyBuds2Codec.MsgId.STATUS_UPDATED -> handleStatusUpdate(message.payload)
            GalaxyBuds2Codec.MsgId.NOISE_CONTROLS_UPDATE -> handleNoiseControlsUpdate(message.payload)
            GalaxyBuds2Codec.MsgId.AMBIENT_VOLUME -> handleAmbientVolume(message.payload)
            GalaxyBuds2Codec.MsgId.FOTA_SW_VERSION -> handleFirmwareVersion(message.payload)
            GalaxyBuds2Codec.MsgId.UNIVERSAL_ACK -> handleUniversalAck(message.payload)
        }
    }

    private fun handleExtendedStatus(payload: ByteArray) {
        val status = GalaxyBuds2Codec.parseExtendedStatus(payload) ?: run {
            logSink.log(
                DiagnosticLevel.WARN,
                LOG_TAG,
                "Ignored truncated EXTENDED_STATUS_UPDATED (${payload.size}B)",
                deviceFacts.id,
            )
            return
        }

        lastRevision = status.revision
        val batteryLeft = normalizeBattery(status.batteryLeft)
        val batteryRight = normalizeBattery(status.batteryRight)
        val batteryCase = normalizeBattery(status.batteryCase)
        val wearDetected = resolveWearDetected(status.placementLeft, status.placementRight)
        val noiseMode = status.noiseMode?.takeIf { it != NoiseMode.ADAPTIVE }
        val ambientVolume = status.ambientVolume.takeIf { it in 0..MAX_AMBIENT_VOLUME }
        val eqCode = status.eqMode
        val eqPresetId = mapBuds2CodeToPresetId(eqCode)
        val eqEnabled = eqCode != 0
        val hasChargingState = status.isLeftCharging != null ||
            status.isRightCharging != null ||
            status.isCaseCharging != null

        _state.update { current ->
            current.copy(
                isConnected = !closed.get() && transport.isOpen,
                battery = current.battery.copy(
                    leftPercent = batteryLeft,
                    rightPercent = batteryRight,
                    casePercent = batteryCase,
                    isChargingLeft = status.isLeftCharging,
                    isChargingRight = status.isRightCharging,
                    isChargingCase = status.isCaseCharging,
                    updatedAtEpochMs = clockEpochMs(),
                ),
                noiseMode = noiseMode ?: current.noiseMode,
                ambientVolume = ambientVolume ?: current.ambientVolume,
                transparencyStrength = ambientVolume ?: current.transparencyStrength,
                wearDetected = wearDetected,
                touchLocked = status.touchpadLocked,
                deviceEqPresetId = eqPresetId,
                deviceEqPresetCode = eqCode,
                deviceEqCustomGainsDb = null,
                deviceEqEnabled = eqEnabled,
            )
        }

        _capabilities.update { current ->
            val updated = current + BASE_CONFIRMED_CAPABILITIES
            if (hasChargingState) updated + Capability.CHARGING_STATE else updated
        }
    }

    private fun handleStatusUpdate(payload: ByteArray) {
        val status = GalaxyBuds2Codec.parseStatusUpdate(payload) ?: run {
            logSink.log(
                DiagnosticLevel.WARN,
                LOG_TAG,
                "Ignored truncated STATUS_UPDATED (${payload.size}B)",
                deviceFacts.id,
            )
            return
        }

        lastRevision = status.revision
        val batteryLeft = normalizeBattery(status.batteryLeft)
        val batteryRight = normalizeBattery(status.batteryRight)
        val batteryCase = normalizeBattery(status.batteryCase)
        val wearDetected = resolveWearDetected(status.placementLeft, status.placementRight)
        val hasChargingState = status.isLeftCharging != null ||
            status.isRightCharging != null ||
            status.isCaseCharging != null

        _state.update { current ->
            current.copy(
                isConnected = !closed.get() && transport.isOpen,
                battery = current.battery.copy(
                    leftPercent = batteryLeft,
                    rightPercent = batteryRight,
                    casePercent = batteryCase,
                    isChargingLeft = status.isLeftCharging ?: current.battery.isChargingLeft,
                    isChargingRight = status.isRightCharging ?: current.battery.isChargingRight,
                    isChargingCase = status.isCaseCharging ?: current.battery.isChargingCase,
                    updatedAtEpochMs = clockEpochMs(),
                ),
                wearDetected = wearDetected,
            )
        }

        _capabilities.update { current ->
            val updated = current +
                Capability.BATTERY_LEFT_RIGHT +
                Capability.BATTERY_CASE +
                Capability.WEAR_DETECTION
            if (hasChargingState) updated + Capability.CHARGING_STATE else updated
        }
    }

    private fun handleNoiseControlsUpdate(payload: ByteArray) {
        val mode = GalaxyBuds2Codec.parseNoiseControlUpdate(payload)
            ?.takeIf { it != NoiseMode.ADAPTIVE }
            ?: return

        _state.update { it.copy(noiseMode = mode) }
        _capabilities.update { it + Capability.NOISE_CONTROL }
    }

    private fun handleAmbientVolume(payload: ByteArray) {
        val volume = GalaxyBuds2Codec.parseAmbientVolume(payload)
            ?.takeIf { it in 0..MAX_AMBIENT_VOLUME }
            ?: return

        _state.update {
            it.copy(
                ambientVolume = volume,
                transparencyStrength = volume,
            )
        }
        _capabilities.update {
            it + Capability.AMBIENT_VOLUME + Capability.TRANSPARENCY_STRENGTH
        }
    }

    private fun handleFirmwareVersion(payload: ByteArray) {
        val version = payload
            .toString(Charsets.US_ASCII)
            .replace("\u0000", "")
            .trim()
        if (version.isBlank()) return

        _state.update { it.copy(firmwareVersion = version) }
        _capabilities.update { it + Capability.FIRMWARE_VERSION }
    }

    private fun handleUniversalAck(payload: ByteArray) {
        val ack = GalaxyBuds2Codec.parseAcknowledgement(payload) ?: return
        val waiterToComplete = synchronized(pendingLock) {
            if (pendingAckMsgId == ack.ackedMsgId) {
                val waiter = pendingAckDeferred
                pendingAckMsgId = null
                pendingAckDeferred = null
                waiter
            } else {
                null
            }
        }
        waiterToComplete?.complete(ack)
    }

    private suspend fun writeFrame(frame: ByteArray) {
        logSink.log(
            DiagnosticLevel.DEBUG,
            LOG_TAG,
            "TX ${ProtocolHex.format(frame)}",
            deviceFacts.id,
        )
        transport.write(frame)
    }

    private fun handleDisconnect(errorMessage: String?) {
        cancelPendingAck()
        _state.update { current ->
            current.copy(
                isConnected = false,
                lastError = errorMessage ?: current.lastError,
            )
        }
    }

    private fun cancelPendingAck() {
        val waiter = synchronized(pendingLock) {
            val current = pendingAckDeferred
            pendingAckMsgId = null
            pendingAckDeferred = null
            current
        }
        waiter?.complete(null)
    }

    private fun clearPendingAck(expected: CompletableDeferred<Buds2Ack?>) {
        synchronized(pendingLock) {
            if (pendingAckDeferred === expected) {
                pendingAckMsgId = null
                pendingAckDeferred = null
            }
        }
    }

    private fun isSessionConnected(): Boolean =
        !closed.get() && transport.isOpen && _state.value.isConnected

    private fun buildCommandSpec(command: DeviceCommand): CommandSpec? = when (command) {
        is DeviceCommand.SetNoiseMode -> {
            if (command.mode == NoiseMode.ADAPTIVE) {
                null
            } else {
                CommandSpec(
                    frame = GalaxyBuds2Codec.setNoiseMode(command.mode),
                    expectedAckMsgId = GalaxyBuds2Codec.MsgId.NOISE_CONTROLS,
                    applySuccess = { it.copy(noiseMode = command.mode, lastError = null) },
                )
            }
        }

        is DeviceCommand.SetAncStrength -> null

        is DeviceCommand.SetAmbientVolume -> {
            val clamped = command.level.coerceIn(0, MAX_AMBIENT_VOLUME)
            CommandSpec(
                frame = GalaxyBuds2Codec.setAmbientVolume(clamped),
                expectedAckMsgId = GalaxyBuds2Codec.MsgId.AMBIENT_VOLUME,
                applySuccess = {
                    it.copy(
                        ambientVolume = clamped,
                        transparencyStrength = clamped,
                        lastError = null,
                    )
                },
            )
        }

        is DeviceCommand.SetTransparencyStrength -> {
            val clamped = command.level.coerceIn(0, MAX_AMBIENT_VOLUME)
            CommandSpec(
                frame = GalaxyBuds2Codec.setAmbientVolume(clamped),
                expectedAckMsgId = GalaxyBuds2Codec.MsgId.AMBIENT_VOLUME,
                applySuccess = {
                    it.copy(
                        ambientVolume = clamped,
                        transparencyStrength = clamped,
                        lastError = null,
                    )
                },
            )
        }

        is DeviceCommand.SetTouchLock -> {
            val includeCallControls = lastRevision?.let { it >= MIN_CALL_CONTROLS_REVISION } ?: true
            CommandSpec(
                frame = GalaxyBuds2Codec.lockTouchpad(
                    locked = command.locked,
                    includeCallControls = includeCallControls,
                ),
                expectedAckMsgId = GalaxyBuds2Codec.MsgId.LOCK_TOUCHPAD,
                applySuccess = { it.copy(touchLocked = command.locked, lastError = null) },
            )
        }

        is DeviceCommand.SetFindDevice -> {
            val frame = if (command.active) {
                GalaxyBuds2Codec.startFindMyEarbuds()
            } else {
                GalaxyBuds2Codec.stopFindMyEarbuds()
            }
            CommandSpec(
                frame = frame,
                expectedAckMsgId = null,
                applySuccess = { it.copy(isFindDeviceActive = command.active, lastError = null) },
            )
        }

        is DeviceCommand.SetWearingDetection -> null

        is DeviceCommand.SetDeviceEq -> {
            val mappedCode = mapPresetIdToBuds2Code(command.presetId) ?: return null
            val targetCode = if (command.enabled) mappedCode else 0
            val targetPresetId = mapBuds2CodeToPresetId(targetCode)
            val targetEnabled = targetCode != 0
            CommandSpec(
                frame = GalaxyBuds2Codec.setEqualizerPreset(targetCode),
                expectedAckMsgId = GalaxyBuds2Codec.MsgId.EQUALIZER,
                applySuccess = {
                    it.copy(
                        deviceEqPresetId = targetPresetId,
                        deviceEqPresetCode = targetCode,
                        deviceEqCustomGainsDb = null,
                        deviceEqEnabled = targetEnabled,
                        lastError = null,
                    )
                },
            )
        }
    }

    private fun unsupportedReason(command: DeviceCommand): String = when (command) {
        is DeviceCommand.SetNoiseMode ->
            "Galaxy Buds2 does not support ${command.mode} noise mode."
        is DeviceCommand.SetAncStrength ->
            "Galaxy Buds2 does not support adjustable ANC strength."
        is DeviceCommand.SetWearingDetection ->
            "Galaxy Buds2 does not support toggling wear detection."
        is DeviceCommand.SetDeviceEq ->
            "Galaxy Buds2 does not support EQ preset '${command.presetId ?: "custom"}'."
        else ->
            "Unsupported command ${command::class.simpleName} for Galaxy Buds2."
    }

    private class CommandSpec(
        val frame: ByteArray,
        val expectedAckMsgId: Byte?,
        val applySuccess: (DeviceState) -> DeviceState,
    )

    companion object {
        private const val LOG_TAG = "GalaxyBuds2"
        private const val READ_BUFFER_SIZE = 1024
        private const val MAX_COMMAND_RETRIES = 1
        private const val MAX_AMBIENT_VOLUME = 2
        private const val MIN_CALL_CONTROLS_REVISION = 7

        private val BASE_CONFIRMED_CAPABILITIES: Set<Capability> = setOf(
            Capability.BATTERY_LEFT_RIGHT,
            Capability.BATTERY_CASE,
            Capability.NOISE_CONTROL,
            Capability.AMBIENT_VOLUME,
            Capability.TRANSPARENCY_STRENGTH,
            Capability.DEVICE_EQ_PRESETS,
            Capability.WEAR_DETECTION,
            Capability.TOUCH_LOCK,
            Capability.FIND_DEVICE,
        )

        private fun normalizeBattery(raw: Int): Int? = raw.takeIf { it in 0..100 }

        private fun resolveWearDetected(
            left: Buds2Placement,
            right: Buds2Placement,
        ): Boolean? = when {
            left == Buds2Placement.WEARING || right == Buds2Placement.WEARING -> true
            left == Buds2Placement.DISCONNECTED && right == Buds2Placement.DISCONNECTED -> null
            else -> false
        }

        internal fun mapPresetIdToBuds2Code(presetId: String?): Int? = when (presetId) {
            "builtin_flat" -> 0
            "builtin_bass_boost", "builtin_deep_bass" -> 1
            "builtin_vocal", "builtin_acoustic" -> 2
            "builtin_rock", "builtin_pop", "builtin_electronic" -> 3
            "builtin_podcast", "builtin_classical", "builtin_jazz" -> 4
            "builtin_treble_boost" -> 5
            else -> null
        }

        internal fun mapBuds2CodeToPresetId(code: Int): String? = when (code) {
            0 -> "builtin_flat"
            1 -> "builtin_bass_boost"
            2 -> "builtin_vocal"
            3 -> "builtin_rock"
            4 -> "builtin_podcast"
            5 -> "builtin_treble_boost"
            else -> null
        }
    }
}
