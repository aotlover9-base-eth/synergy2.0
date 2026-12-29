/*
 * Copyright (C) 2026 Synergy contributors
 *
 * Based on Xefise/redmi-buds-bar (commit 85d5211, AGPL-3.0-or-later),
 * which is a port of Gadgetbridge's Xiaomi/Redmi Buds protocol implementation (AGPL-3.0-or-later).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License / GNU Affero General
 * Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiAmbientSoundMode
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiAuth
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiBatteryStatus
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiCommand
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiCommandBuilder
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiConfigCode
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiConfigUpdate
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiDeviceInfo
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiEqualizerCurve
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiEqualizerPreset
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiFindTarget
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiFrame
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiMessage
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiMessageType
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiNoiseCancellingStrength
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiOpcode
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiRunInfo
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiStatusUpdate
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiStreamDecoder
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiTransparencyStrength
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * [VendorDriver] for Xiaomi / Redmi Buds 6 family earbuds over RFCOMM SPP/MiWear.
 *
 * Marked [SupportStatus.BETA] because the underlying `Xefise/redmi-buds-bar` protocol
 * implementation has not yet been verified on Redmi Buds 6 hardware.
 */
class RedmiBuds6Driver(
    private val logSink: ProtocolLogSink = ProtocolLogSink { _, _, _, _ -> },
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val randomChallenge: () -> ByteArray = {
        ByteArray(RedmiAuth.BLOCK_SIZE).also { SecureRandom().nextBytes(it) }
    },
) : VendorDriver {

    override val id: String = DRIVER_ID

    override val status: SupportStatus = SupportStatus.BETA

    override fun match(device: DeviceFacts): MatchScore {
        val loweredName = device.name?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val normalizedUuids = UuidDirectory.normalizeAll(device.serviceUuids)

        if (loweredName.contains("redmi buds 6")) {
            return MatchScore.EXACT
        }
        if (loweredName.contains("redmi buds") ||
            loweredName.contains("xiaomi buds") ||
            UuidDirectory.XIAOMI_MIWEAR_UUID in normalizedUuids ||
            UuidDirectory.XIAOMI_FD2D_UUID in normalizedUuids
        ) {
            return MatchScore.FAMILY
        }
        return MatchScore.NONE
    }

    override suspend fun open(device: DeviceFacts, transport: Transport): DeviceSession {
        if (transport !is ByteStreamTransport) {
            return ClosedErrorRedmiSession(
                transport = transport,
                errorMessage = "Redmi Buds 6 driver requires a ByteStreamTransport.",
            )
        }
        return RedmiBuds6Session(
            deviceFacts = device,
            transport = transport,
            logSink = logSink,
            dispatcher = dispatcher,
            randomChallenge = randomChallenge,
        )
    }

    companion object {
        const val DRIVER_ID: String = "redmi-buds6"

        /** RFCOMM service UUIDs tried in order per §15.1. */
        val CANDIDATE_SERVICE_UUIDS: List<String> = listOf(
            UuidDirectory.XIAOMI_MIWEAR_UUID,
            UuidDirectory.XIAOMI_FD2D_UUID,
            UuidDirectory.SPP_UUID,
        )
    }
}

private class ClosedErrorRedmiSession(
    private val transport: Transport,
    errorMessage: String,
) : DeviceSession {
    private val _state = MutableStateFlow(
        DeviceState(
            isConnected = false,
            lastError = errorMessage,
        ),
    )
    override val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _capabilities = MutableStateFlow<Set<Capability>>(emptySet())
    override val capabilities: StateFlow<Set<Capability>> = _capabilities.asStateFlow()

    override suspend fun send(command: DeviceCommand): CommandResult = CommandResult.NotConnected

    override fun close() {
        try {
            transport.close()
        } catch (_: Exception) {
            // Ignore close errors on teardown.
        }
    }
}

/**
 * Active RFCOMM protocol [DeviceSession] for Redmi Buds 6 earbuds.
 *
 * Manages the 4-step SAFER+ handshake, initial state queries, immediate ACKs on unsolicited
 * earbud requests/notifications, serialized command dispatch with 1 timeout retry, and
 * reactive state/capability updates.
 */
class RedmiBuds6Session(
    private val deviceFacts: DeviceFacts,
    private val transport: ByteStreamTransport,
    private val logSink: ProtocolLogSink = ProtocolLogSink { _, _, _, _ -> },
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val commandTimeoutMs: Long = 2_000L,
    private val randomChallenge: () -> ByteArray = {
        ByteArray(RedmiAuth.BLOCK_SIZE).also { SecureRandom().nextBytes(it) }
    },
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : DeviceSession {

    private enum class HandshakeStage {
        AWAITING_CHALLENGE_RESPONSE,
        AWAITING_EARBUDS_CHALLENGE,
        AWAITING_EARBUDS_CONFIRM,
        COMPLETE,
    }

    private data class WaiterKey(
        val opcodeByte: Byte,
        val sequenceByte: Byte,
    )

    private val sessionScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val closed = AtomicBoolean(false)
    private val commandMutex = Mutex()
    private val writeMutex = Mutex()
    private val builder = RedmiCommandBuilder()
    private val decoder = RedmiStreamDecoder()
    private val waiters = ConcurrentHashMap<WaiterKey, CompletableDeferred<Int>>()
    private val handshakeDeferred = CompletableDeferred<Unit>()

    @Volatile
    private var handshakeStage = HandshakeStage.AWAITING_CHALLENGE_RESPONSE
    @Volatile
    private var disconnected = false
    private var rawBuffer = ByteArray(0)

    private val _state = MutableStateFlow(
        DeviceState(
            isConnected = transport.isOpen,
            activeServiceUuid = transport.serviceUuid,
        ),
    )
    override val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _capabilities = MutableStateFlow<Set<Capability>>(emptySet())
    override val capabilities: StateFlow<Set<Capability>> = _capabilities.asStateFlow()

    init {
        if (transport.isOpen) {
            sessionScope.launch {
                readLoop()
            }
        } else {
            handshakeDeferred.cancel()
        }
    }

    override suspend fun send(command: DeviceCommand): CommandResult {
        if (closed.get() || disconnected || !transport.isOpen) {
            return CommandResult.NotConnected
        }

        // Fast-fail unsupported commands without waiting on transport or handshake.
        when (command) {
            is DeviceCommand.SetAmbientVolume ->
                return CommandResult.Unsupported("Redmi Buds 6 does not support ambient volume.")
            is DeviceCommand.SetTouchLock ->
                return CommandResult.Unsupported("Redmi Buds 6 does not support touch lock.")
            is DeviceCommand.SetNoiseMode -> if (command.mode == NoiseMode.ADAPTIVE) {
                return CommandResult.Unsupported("Redmi Buds 6 does not support adaptive noise mode.")
            }
            is DeviceCommand.SetAncStrength -> if (mapAncStrength(command.level) == null) {
                return CommandResult.Unsupported("Unsupported ANC strength level: ${command.level}.")
            }
            is DeviceCommand.SetTransparencyStrength -> if (mapTransparencyStrength(command.level) == null) {
                return CommandResult.Unsupported("Unsupported transparency strength level: ${command.level}.")
            }
            is DeviceCommand.SetDeviceEq -> if (command.enabled &&
                command.presetId != BUILTIN_FLAT_PRESET_ID &&
                mapPresetIdToFirmware(command.presetId) == null &&
                command.gainsDb.size != RedmiEqualizerCurve.BAND_FREQUENCIES.size
            ) {
                return CommandResult.Rejected(
                    "Custom equalizer requires ${RedmiEqualizerCurve.BAND_FREQUENCIES.size} bands.",
                )
            }
            is DeviceCommand.SetFindDevice,
            is DeviceCommand.SetWearingDetection,
            -> Unit
        }

        return commandMutex.withLock {
            if (closed.get() || disconnected || !transport.isOpen) {
                return@withLock CommandResult.NotConnected
            }
            if (!handshakeDeferred.isCompleted) {
                val ready = try {
                    withTimeoutOrNull(commandTimeoutMs) {
                        handshakeDeferred.await()
                        true
                    }
                } catch (ce: CancellationException) {
                    if (closed.get() || disconnected || !transport.isOpen) {
                        return@withLock CommandResult.NotConnected
                    }
                    throw ce
                }
                if (ready != true) {
                    return@withLock if (closed.get() || disconnected || !transport.isOpen) {
                        CommandResult.NotConnected
                    } else {
                        CommandResult.Timeout
                    }
                }
            }
            dispatchCommandLocked(command)
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        for (waiter in waiters.values) {
            waiter.cancel()
        }
        waiters.clear()
        handshakeDeferred.cancel()
        sessionScope.cancel()
        try {
            transport.close()
        } catch (_: Exception) {
            // Ignore close errors on teardown.
        }
        _state.update { it.copy(isConnected = false, isFindDeviceActive = false) }
    }

    private suspend fun dispatchCommandLocked(command: DeviceCommand): CommandResult = when (command) {
        is DeviceCommand.SetNoiseMode -> {
            val mode = mapNoiseModeToWire(command.mode)
                ?: return CommandResult.Unsupported("Unsupported noise mode: ${command.mode}.")
            val result = sendWithRetry { it.setNoiseMode(mode) }
            if (result is CommandResult.Success) {
                _state.update { it.copy(noiseMode = command.mode) }
                addCapabilities(Capability.NOISE_CONTROL)
            }
            result
        }

        is DeviceCommand.SetAncStrength -> {
            val strength = mapAncStrength(command.level)
                ?: return CommandResult.Unsupported("Unsupported ANC strength level: ${command.level}.")
            val result = sendWithRetry { it.setAncStrength(strength) }
            if (result is CommandResult.Success) {
                _state.update { it.copy(ancStrength = command.level) }
                addCapabilities(Capability.ANC_STRENGTH)
            }
            result
        }

        is DeviceCommand.SetTransparencyStrength -> {
            val strength = mapTransparencyStrength(command.level)
                ?: return CommandResult.Unsupported("Unsupported transparency strength level: ${command.level}.")
            val result = sendWithRetry { it.setTransparencyStrength(strength) }
            if (result is CommandResult.Success) {
                _state.update { it.copy(transparencyStrength = command.level) }
                addCapabilities(Capability.TRANSPARENCY_STRENGTH)
            }
            result
        }

        is DeviceCommand.SetWearingDetection -> {
            val result = sendWithRetry { it.setWearingDetection(command.enabled) }
            if (result is CommandResult.Success) {
                _state.update { it.copy(wearDetectionEnabled = command.enabled) }
                addCapabilities(Capability.WEAR_DETECTION)
            }
            result
        }

        is DeviceCommand.SetFindDevice -> {
            if (command.active) {
                val stopResult = sendWithRetry { it.stopFindEarbuds() }
                if (stopResult !is CommandResult.Success) {
                    return stopResult
                }
                val startResult = sendWithRetry {
                    it.message(
                        RedmiOpcode.SetConfig,
                        byteArrayOf(0x04, 0x00, 0x09, 0x01, RedmiFindTarget.BOTH.rawValue),
                    ).encode()
                }
                if (startResult is CommandResult.Success) {
                    _state.update { it.copy(isFindDeviceActive = true) }
                    addCapabilities(Capability.FIND_DEVICE)
                }
                startResult
            } else {
                val stopResult = sendWithRetry { it.stopFindEarbuds() }
                if (stopResult is CommandResult.Success) {
                    _state.update { it.copy(isFindDeviceActive = false) }
                    addCapabilities(Capability.FIND_DEVICE)
                }
                stopResult
            }
        }

        is DeviceCommand.SetDeviceEq -> dispatchSetDeviceEq(command)

        is DeviceCommand.SetAmbientVolume ->
            CommandResult.Unsupported("Redmi Buds 6 does not support ambient volume.")

        is DeviceCommand.SetTouchLock ->
            CommandResult.Unsupported("Redmi Buds 6 does not support touch lock.")
    }

    private suspend fun dispatchSetDeviceEq(command: DeviceCommand.SetDeviceEq): CommandResult {
        if (!command.enabled || command.presetId == BUILTIN_FLAT_PRESET_ID) {
            val result = sendWithRetry { it.setEqualizerPreset(RedmiEqualizerPreset.STANDARD) }
            if (result is CommandResult.Success) {
                _state.update {
                    it.copy(
                        deviceEqPresetId = BUILTIN_FLAT_PRESET_ID,
                        deviceEqPresetCode = RedmiEqualizerPreset.STANDARD.rawValue.toInt() and 0xFF,
                        deviceEqEnabled = false,
                    )
                }
                addCapabilities(Capability.DEVICE_EQ_PRESETS)
            }
            return result
        }

        val firmwarePreset = mapPresetIdToFirmware(command.presetId)
        if (firmwarePreset != null) {
            val result = sendWithRetry { it.setEqualizerPreset(firmwarePreset) }
            if (result is CommandResult.Success) {
                _state.update {
                    it.copy(
                        deviceEqPresetId = command.presetId,
                        deviceEqPresetCode = firmwarePreset.rawValue.toInt() and 0xFF,
                        deviceEqEnabled = true,
                    )
                }
                addCapabilities(Capability.DEVICE_EQ_PRESETS)
            }
            return result
        }

        val roundedGains = command.gainsDb.map { it.roundToInt().coerceIn(-6, 6) }
        val curve = RedmiEqualizerCurve.fromGains(roundedGains)
            ?: return CommandResult.Rejected(
                "Custom equalizer requires ${RedmiEqualizerCurve.BAND_FREQUENCIES.size} bands.",
            )

        val curveResult = sendWithRetry { it.setCustomEqualizer(curve) }
        if (curveResult !is CommandResult.Success) {
            return curveResult
        }

        val selectCustomResult = sendWithRetry { it.setEqualizerPreset(RedmiEqualizerPreset.CUSTOM) }
        if (selectCustomResult is CommandResult.Success) {
            _state.update {
                it.copy(
                    deviceEqPresetId = command.presetId ?: CUSTOM_PRESET_ID,
                    deviceEqPresetCode = RedmiEqualizerPreset.CUSTOM.rawValue.toInt() and 0xFF,
                    deviceEqCustomGainsDb = curve.gains.map { gain -> gain.toFloat() },
                    deviceEqEnabled = true,
                )
            }
            addCapabilities(Capability.DEVICE_EQ_PRESETS, Capability.DEVICE_EQ_CUSTOM)
        }
        return selectCustomResult
    }

    private suspend fun sendWithRetry(buildFrame: (RedmiCommandBuilder) -> ByteArray): CommandResult {
        for (attempt in 0..1) {
            if (closed.get() || disconnected || !transport.isOpen) {
                return CommandResult.NotConnected
            }

            lateinit var waiterKey: WaiterKey
            lateinit var deferred: CompletableDeferred<Int>

            val writeSucceeded = writeMutex.withLock {
                if (closed.get() || disconnected || !transport.isOpen) {
                    return@withLock false
                }
                val frame = buildFrame(builder)
                waiterKey = WaiterKey(opcodeByte = frame[4], sequenceByte = frame[7])
                deferred = CompletableDeferred()
                waiters[waiterKey] = deferred
                try {
                    logTx(frame)
                    transport.write(frame)
                    true
                } catch (ce: CancellationException) {
                    waiters.remove(waiterKey, deferred)
                    throw ce
                } catch (t: Throwable) {
                    waiters.remove(waiterKey, deferred)
                    handleTransportError("Write failed", t)
                    false
                }
            }

            if (!writeSucceeded) {
                return CommandResult.NotConnected
            }

            val status = try {
                withTimeoutOrNull(commandTimeoutMs) {
                    deferred.await()
                }
            } catch (ce: CancellationException) {
                if (closed.get() || disconnected || !transport.isOpen) {
                    return CommandResult.NotConnected
                }
                throw ce
            } finally {
                waiters.remove(waiterKey, deferred)
            }

            if (status == null) {
                if (attempt == 0) continue
                return CommandResult.Timeout
            }
            if (status == STATUS_SUCCESS) {
                return CommandResult.Success
            }
            return CommandResult.Rejected(
                String.format(
                    Locale.ROOT,
                    "Device rejected command (opcode=0x%02X, status=0x%02X)",
                    waiterKey.opcodeByte.toInt() and 0xFF,
                    status,
                ),
            )
        }
        return CommandResult.Timeout
    }

    private suspend fun readLoop() {
        try {
            sendStartupChallenge()
            val buffer = ByteArray(READ_BUFFER_SIZE)
            while (sessionScope.isActive && !closed.get() && transport.isOpen) {
                val readCount = transport.read(buffer)
                if (readCount < 0) {
                    if (!closed.get()) {
                        logSink.log(DiagnosticLevel.INFO, TAG, "RFCOMM stream ended (EOF)", deviceFacts.id)
                        onDisconnected(error = null)
                    }
                    break
                }
                if (readCount == 0) {
                    yield()
                    continue
                }
                val chunk = buffer.copyOf(readCount)
                logRx(chunk)
                rawBuffer += chunk
                val messages = decoder.feed(chunk)
                for (message in messages) {
                    val status = consumeRawFrameAndReadStatus(message)
                    handleMessage(message, status)
                }
                if (messages.isEmpty()) {
                    trimRawBufferToCandidateHeader()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!closed.get()) {
                handleTransportError("Read failed", t)
            }
        }
    }

    private suspend fun sendStartupChallenge() {
        val challenge = randomChallenge()
        writeSerializedFrame { it.phoneAuthChallenge(challenge) }
    }

    private suspend fun sendInitialQueries() {
        if (closed.get() || !transport.isOpen) return
        val queries = listOf(
            RedmiCommand.RequestDeviceInfo,
            RedmiCommand.RequestRunInfo,
            RedmiCommand.RequestConfig(INITIAL_CONFIG_CODES),
        )
        for (query in queries) {
            val frames = writeMutex.withLock {
                if (closed.get() || !transport.isOpen) return@withLock emptyList()
                builder.frames(query)
            }
            for (frame in frames) {
                if (closed.get() || !transport.isOpen) return
                writeRawFrameLocked(frame)
            }
        }
    }

    private suspend fun writeSerializedFrame(buildFrame: (RedmiCommandBuilder) -> ByteArray) {
        writeMutex.withLock {
            if (closed.get() || !transport.isOpen) return
            val frame = buildFrame(builder)
            logTx(frame)
            transport.write(frame)
        }
    }

    private suspend fun writeRawFrameLocked(frame: ByteArray) {
        writeMutex.withLock {
            if (closed.get() || !transport.isOpen) return
            logTx(frame)
            transport.write(frame)
        }
    }

    private suspend fun handleMessage(message: RedmiMessage, status: Int) {
        when (message.type) {
            RedmiMessageType.EarbudsRequest -> {
                if (message.opcode == RedmiOpcode.AuthChallenge) {
                    handleEarbudsAuthChallenge(message)
                    return
                }
                if (message.opcode == RedmiOpcode.AuthConfirm) {
                    handleEarbudsAuthConfirm(message)
                    return
                }
                // Non-handshake EarbudsRequest: ACK immediately before updating state.
                writeRawFrameLocked(RedmiFrame.acknowledge(message.opcode, message.sequence))
                processInboundPayload(message)
            }

            RedmiMessageType.EarbudsNotify -> {
                // EarbudsNotify: ACK immediately before updating state.
                writeRawFrameLocked(RedmiFrame.acknowledge(message.opcode, message.sequence))
                processInboundPayload(message)
            }

            RedmiMessageType.Response -> {
                val waiter = waiters.remove(WaiterKey(message.opcode.code, message.sequence))
                waiter?.complete(status)

                if (message.opcode == RedmiOpcode.AuthChallenge &&
                    handshakeStage == HandshakeStage.AWAITING_CHALLENGE_RESPONSE
                ) {
                    if (status == STATUS_SUCCESS) {
                        handshakeStage = HandshakeStage.AWAITING_EARBUDS_CHALLENGE
                        writeSerializedFrame { it.phoneAuthConfirm() }
                    } else {
                        val msg = String.format(
                            Locale.ROOT,
                            "Handshake auth response rejected (status=0x%02X)",
                            status,
                        )
                        logSink.log(DiagnosticLevel.WARN, TAG, msg, deviceFacts.id)
                        _state.update { it.copy(lastError = msg) }
                    }
                    return
                }

                if (status == STATUS_SUCCESS) {
                    processInboundPayload(message)
                }
            }

            RedmiMessageType.PhoneRequest,
            is RedmiMessageType.Unknown,
            -> Unit
        }
    }

    private suspend fun handleEarbudsAuthChallenge(message: RedmiMessage) {
        if (message.payload.size < 1 + RedmiAuth.BLOCK_SIZE || message.payload[0] != 0x01.toByte()) {
            logSink.log(
                DiagnosticLevel.WARN,
                TAG,
                "Malformed earbuds auth challenge payload (${message.payload.size}B)",
                deviceFacts.id,
            )
            return
        }
        val challenge = message.payload.copyOfRange(1, 1 + RedmiAuth.BLOCK_SIZE)
        val response = RedmiAuth.computeResponse(challenge)
        if (response.size != RedmiAuth.BLOCK_SIZE) return
        writeRawFrameLocked(builder.phoneAuthAnswer(message.sequence, response))
        if (handshakeStage != HandshakeStage.COMPLETE) {
            handshakeStage = HandshakeStage.AWAITING_EARBUDS_CONFIRM
        }
    }

    private suspend fun handleEarbudsAuthConfirm(message: RedmiMessage) {
        writeRawFrameLocked(builder.phoneAuthConfirmReply(message.sequence))
        if (handshakeStage != HandshakeStage.COMPLETE) {
            handshakeStage = HandshakeStage.COMPLETE
            handshakeDeferred.complete(Unit)
            sessionScope.launch {
                try {
                    sendInitialQueries()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    if (!closed.get()) {
                        handleTransportError("Initial query failed", t)
                    }
                }
            }
        }
    }

    private fun processInboundPayload(message: RedmiMessage) {
        when (message.opcode) {
            RedmiOpcode.GetDeviceInfo -> applyDeviceInfo(RedmiDeviceInfo.parse(message.payload))
            RedmiOpcode.GetDeviceRunInfo -> applyRunInfo(RedmiRunInfo.parse(message.payload))
            RedmiOpcode.ReportStatus -> {
                for (update in RedmiStatusUpdate.parse(message.payload)) {
                    when (update) {
                        is RedmiStatusUpdate.Battery -> applyBattery(update.status)
                        is RedmiStatusUpdate.NoiseMode -> {
                            val mode = update.mode?.let(::mapWireToNoiseMode)
                            if (mode != null) {
                                _state.update { it.copy(noiseMode = mode) }
                                addCapabilities(Capability.NOISE_CONTROL)
                            }
                        }
                        is RedmiStatusUpdate.Unknown -> Unit
                    }
                }
            }
            RedmiOpcode.GetConfig -> {
                val updates = RedmiConfigUpdate.parse(message.payload, isNotification = false)
                applyConfigUpdates(updates)
            }
            RedmiOpcode.NotifyConfig -> {
                val updates = RedmiConfigUpdate.parse(message.payload, isNotification = true)
                applyConfigUpdates(updates)
            }
            else -> Unit
        }
    }

    private fun applyDeviceInfo(info: RedmiDeviceInfo) {
        val firmware = info.firmware?.takeIf { it.isNotBlank() }
        if (firmware != null) {
            _state.update { it.copy(firmwareVersion = firmware) }
            addCapabilities(Capability.FIRMWARE_VERSION)
        }
        applyBattery(info.battery)
        addCapabilities(Capability.FIND_DEVICE)
    }

    private fun applyRunInfo(runInfo: RedmiRunInfo) {
        val mode = runInfo.noiseMode?.let(::mapWireToNoiseMode)
        if (mode != null) {
            _state.update { it.copy(noiseMode = mode) }
            addCapabilities(Capability.NOISE_CONTROL)
        }
        val wearingEnabled = runInfo.wearingDetectionEnabled
        if (wearingEnabled != null) {
            _state.update { it.copy(wearDetectionEnabled = wearingEnabled) }
            addCapabilities(Capability.WEAR_DETECTION)
        }
        addCapabilities(Capability.FIND_DEVICE)
    }

    private fun applyBattery(redmiBattery: RedmiBatteryStatus) {
        val hasLeftOrRight = redmiBattery.left != null || redmiBattery.right != null
        val hasCase = redmiBattery.case != null
        if (!hasLeftOrRight && !hasCase) return

        val now = clockEpochMs()
        _state.update { current ->
            current.copy(
                battery = current.battery.copy(
                    leftPercent = redmiBattery.left?.percent,
                    rightPercent = redmiBattery.right?.percent,
                    casePercent = redmiBattery.case?.percent,
                    isChargingLeft = redmiBattery.left?.isCharging,
                    isChargingRight = redmiBattery.right?.isCharging,
                    isChargingCase = redmiBattery.case?.isCharging,
                    updatedAtEpochMs = now,
                ),
            )
        }
        if (hasLeftOrRight) {
            addCapabilities(Capability.BATTERY_LEFT_RIGHT, Capability.CHARGING_STATE)
        }
        if (hasCase) {
            addCapabilities(Capability.BATTERY_CASE, Capability.CHARGING_STATE)
        }
    }

    private fun applyConfigUpdates(updates: List<RedmiConfigUpdate>) {
        for (update in updates) {
            when (update) {
                is RedmiConfigUpdate.NoiseCancellingStrength -> {
                    val level = update.strength?.let(::mapWireAncStrength)
                    if (level != null) {
                        _state.update { it.copy(ancStrength = level) }
                        addCapabilities(Capability.ANC_STRENGTH)
                    }
                }

                is RedmiConfigUpdate.TransparencyStrength -> {
                    val level = update.strength?.let(::mapWireTransparencyStrength)
                    if (level != null) {
                        _state.update { it.copy(transparencyStrength = level) }
                        addCapabilities(Capability.TRANSPARENCY_STRENGTH)
                    }
                }

                is RedmiConfigUpdate.NoiseModeChanged -> {
                    val mode = update.mode?.let(::mapWireToNoiseMode)
                    if (mode != null) {
                        _state.update { it.copy(noiseMode = mode) }
                        addCapabilities(Capability.NOISE_CONTROL)
                    }
                    when (update.mode) {
                        RedmiAmbientSoundMode.NOISE_CANCELLING -> {
                            val level = RedmiNoiseCancellingStrength.fromRaw(update.strength)
                                ?.let(::mapWireAncStrength)
                            if (level != null) {
                                _state.update { it.copy(ancStrength = level) }
                                addCapabilities(Capability.ANC_STRENGTH)
                            }
                        }
                        RedmiAmbientSoundMode.TRANSPARENCY -> {
                            val level = RedmiTransparencyStrength.fromRaw(update.strength)
                                ?.let(::mapWireTransparencyStrength)
                            if (level != null) {
                                _state.update { it.copy(transparencyStrength = level) }
                                addCapabilities(Capability.TRANSPARENCY_STRENGTH)
                            }
                        }
                        RedmiAmbientSoundMode.OFF,
                        null,
                        -> Unit
                    }
                }

                is RedmiConfigUpdate.WearingDetection -> {
                    _state.update { it.copy(wearDetectionEnabled = update.enabled) }
                    addCapabilities(Capability.WEAR_DETECTION)
                }

                is RedmiConfigUpdate.EarbudsPosition -> {
                    val worn = update.flags.leftWorn || update.flags.rightWorn
                    _state.update { it.copy(wearDetected = worn) }
                    addCapabilities(Capability.WEAR_DETECTION)
                }

                is RedmiConfigUpdate.EqualizerPreset -> {
                    val preset = update.preset ?: continue
                    val presetId = mapFirmwarePresetToId(preset)
                    val enabled = preset != RedmiEqualizerPreset.STANDARD
                    _state.update {
                        it.copy(
                            deviceEqPresetId = presetId,
                            deviceEqPresetCode = preset.rawValue.toInt() and 0xFF,
                            deviceEqEnabled = enabled,
                        )
                    }
                    addCapabilities(Capability.DEVICE_EQ_PRESETS)
                    if (preset == RedmiEqualizerPreset.CUSTOM) {
                        addCapabilities(Capability.DEVICE_EQ_CUSTOM)
                    }
                }

                is RedmiConfigUpdate.EqualizerCurve -> {
                    val curve = RedmiEqualizerCurve.fromLevelCodes(update.levels) ?: continue
                    _state.update {
                        it.copy(deviceEqCustomGainsDb = curve.gains.map { gain -> gain.toFloat() })
                    }
                    addCapabilities(Capability.DEVICE_EQ_CUSTOM)
                }

                is RedmiConfigUpdate.Gestures,
                is RedmiConfigUpdate.AmbientSoundCycle,
                is RedmiConfigUpdate.AutoAnswer,
                is RedmiConfigUpdate.DoubleConnection,
                is RedmiConfigUpdate.AdaptiveNoiseCancelling,
                is RedmiConfigUpdate.AdaptiveSound,
                is RedmiConfigUpdate.SpatialAudio,
                is RedmiConfigUpdate.Unknown,
                -> Unit
            }
        }
    }

    private fun consumeRawFrameAndReadStatus(message: RedmiMessage): Int {
        val extra = if (message.type.isRequest) 1 else 2
        val expectedLength = message.payload.size + extra
        val total = FIXED_PREFIX_SIZE + expectedLength + 1
        if (rawBuffer.size < total) return STATUS_SUCCESS

        for (i in 0..(rawBuffer.size - total)) {
            if (rawBuffer[i] != RedmiMessage.HEADER[0] ||
                rawBuffer[i + 1] != RedmiMessage.HEADER[1] ||
                rawBuffer[i + 2] != RedmiMessage.HEADER[2]
            ) {
                continue
            }
            if (rawBuffer[i + 3] != message.type.code ||
                rawBuffer[i + 4] != message.opcode.code
            ) {
                continue
            }
            val len = ((rawBuffer[i + 5].toInt() and 0xFF) shl 8) or
                (rawBuffer[i + 6].toInt() and 0xFF)
            if (len != expectedLength || rawBuffer[i + total - 1] != RedmiMessage.TRAILER) {
                continue
            }
            val bodyStart = i + FIXED_PREFIX_SIZE + if (message.type.isRequest) 0 else 1
            if (rawBuffer[bodyStart] != message.sequence) {
                continue
            }
            val candidatePayload = rawBuffer.copyOfRange(bodyStart + 1, i + total - 1)
            if (!candidatePayload.contentEquals(message.payload)) {
                continue
            }
            val status = if (message.type.isRequest) {
                STATUS_SUCCESS
            } else {
                rawBuffer[i + FIXED_PREFIX_SIZE].toInt() and 0xFF
            }
            rawBuffer = rawBuffer.copyOfRange(i + total, rawBuffer.size)
            return status
        }
        return STATUS_SUCCESS
    }

    private fun trimRawBufferToCandidateHeader() {
        if (rawBuffer.size < 3) return
        val h0 = RedmiMessage.HEADER[0]
        val h1 = RedmiMessage.HEADER[1]
        val h2 = RedmiMessage.HEADER[2]
        for (i in 0..(rawBuffer.size - 3)) {
            if (rawBuffer[i] == h0 && rawBuffer[i + 1] == h1 && rawBuffer[i + 2] == h2) {
                if (i > 0) {
                    rawBuffer = rawBuffer.copyOfRange(i, rawBuffer.size)
                }
                return
            }
        }
        val keep = minOf(rawBuffer.size, RedmiMessage.HEADER.size - 1)
        rawBuffer = rawBuffer.copyOfRange(rawBuffer.size - keep, rawBuffer.size)
    }

    private fun handleTransportError(prefix: String, throwable: Throwable) {
        val redacted = MacRedactor.redactLogs(throwable.message.orEmpty())
        val message = if (redacted.isBlank()) prefix else "$prefix: $redacted"
        logSink.log(DiagnosticLevel.WARN, TAG, message, deviceFacts.id)
        onDisconnected(error = message)
    }

    private fun onDisconnected(error: String?) {
        disconnected = true
        for (waiter in waiters.values) {
            waiter.cancel()
        }
        waiters.clear()
        if (!handshakeDeferred.isCompleted) {
            handshakeDeferred.cancel()
        }
        _state.update {
            it.copy(
                isConnected = false,
                isFindDeviceActive = false,
                lastError = error ?: it.lastError,
            )
        }
    }

    private fun addCapabilities(vararg added: Capability) {
        _capabilities.update { current -> current + added }
    }

    private fun logTx(bytes: ByteArray) {
        logSink.log(DiagnosticLevel.DEBUG, TAG, "TX ${ProtocolHex.format(bytes)}", deviceFacts.id)
    }

    private fun logRx(bytes: ByteArray) {
        logSink.log(DiagnosticLevel.DEBUG, TAG, "RX ${ProtocolHex.format(bytes)}", deviceFacts.id)
    }

    private fun mapNoiseModeToWire(mode: NoiseMode): RedmiAmbientSoundMode? = when (mode) {
        NoiseMode.OFF -> RedmiAmbientSoundMode.OFF
        NoiseMode.NOISE_CANCELLING -> RedmiAmbientSoundMode.NOISE_CANCELLING
        NoiseMode.TRANSPARENCY -> RedmiAmbientSoundMode.TRANSPARENCY
        NoiseMode.ADAPTIVE -> null
    }

    private fun mapWireToNoiseMode(mode: RedmiAmbientSoundMode): NoiseMode = when (mode) {
        RedmiAmbientSoundMode.OFF -> NoiseMode.OFF
        RedmiAmbientSoundMode.NOISE_CANCELLING -> NoiseMode.NOISE_CANCELLING
        RedmiAmbientSoundMode.TRANSPARENCY -> NoiseMode.TRANSPARENCY
    }

    private fun mapAncStrength(level: Int): RedmiNoiseCancellingStrength? = when (level) {
        0 -> RedmiNoiseCancellingStrength.BALANCED
        1 -> RedmiNoiseCancellingStrength.LIGHT
        2 -> RedmiNoiseCancellingStrength.DEEP
        else -> null
    }

    private fun mapWireAncStrength(strength: RedmiNoiseCancellingStrength): Int? = when (strength) {
        RedmiNoiseCancellingStrength.BALANCED -> 0
        RedmiNoiseCancellingStrength.LIGHT -> 1
        RedmiNoiseCancellingStrength.DEEP -> 2
        RedmiNoiseCancellingStrength.ADAPTIVE -> null
    }

    private fun mapTransparencyStrength(level: Int): RedmiTransparencyStrength? = when (level) {
        0 -> RedmiTransparencyStrength.REGULAR
        1 -> RedmiTransparencyStrength.VOICE
        2 -> RedmiTransparencyStrength.AMBIENT
        else -> null
    }

    private fun mapWireTransparencyStrength(strength: RedmiTransparencyStrength): Int = when (strength) {
        RedmiTransparencyStrength.REGULAR -> 0
        RedmiTransparencyStrength.VOICE -> 1
        RedmiTransparencyStrength.AMBIENT -> 2
    }

    private fun mapPresetIdToFirmware(presetId: String?): RedmiEqualizerPreset? = when (presetId) {
        BUILTIN_FLAT_PRESET_ID -> RedmiEqualizerPreset.STANDARD
        BUILTIN_BASS_BOOST_PRESET_ID, BUILTIN_DEEP_BASS_PRESET_ID -> RedmiEqualizerPreset.BASS
        BUILTIN_TREBLE_BOOST_PRESET_ID -> RedmiEqualizerPreset.TREBLE
        BUILTIN_VOCAL_PRESET_ID -> RedmiEqualizerPreset.VOICE
        BUILTIN_BALANCED_PRESET_ID -> RedmiEqualizerPreset.BALANCED
        BUILTIN_VOLUME_PRESET_ID -> RedmiEqualizerPreset.VOLUME
        else -> null
    }

    private fun mapFirmwarePresetToId(preset: RedmiEqualizerPreset): String = when (preset) {
        RedmiEqualizerPreset.STANDARD -> BUILTIN_FLAT_PRESET_ID
        RedmiEqualizerPreset.BASS -> BUILTIN_BASS_BOOST_PRESET_ID
        RedmiEqualizerPreset.TREBLE -> BUILTIN_TREBLE_BOOST_PRESET_ID
        RedmiEqualizerPreset.VOICE -> BUILTIN_VOCAL_PRESET_ID
        RedmiEqualizerPreset.BALANCED -> BUILTIN_BALANCED_PRESET_ID
        RedmiEqualizerPreset.VOLUME -> BUILTIN_VOLUME_PRESET_ID
        RedmiEqualizerPreset.CUSTOM -> CUSTOM_PRESET_ID
    }

    companion object {
        private const val TAG: String = "RedmiBuds6"
        private const val READ_BUFFER_SIZE: Int = 1024
        private const val FIXED_PREFIX_SIZE: Int = 7
        private const val STATUS_SUCCESS: Int = 0x00

        private const val BUILTIN_FLAT_PRESET_ID: String = "builtin_flat"
        private const val BUILTIN_BASS_BOOST_PRESET_ID: String = "builtin_bass_boost"
        private const val BUILTIN_DEEP_BASS_PRESET_ID: String = "builtin_deep_bass"
        private const val BUILTIN_TREBLE_BOOST_PRESET_ID: String = "builtin_treble_boost"
        private const val BUILTIN_VOCAL_PRESET_ID: String = "builtin_vocal"
        private const val BUILTIN_BALANCED_PRESET_ID: String = "builtin_balanced"
        private const val BUILTIN_VOLUME_PRESET_ID: String = "builtin_volume"
        private const val CUSTOM_PRESET_ID: String = "custom"

        private val INITIAL_CONFIG_CODES: List<RedmiConfigCode> = listOf(
            RedmiConfigCode.EQUALIZER_PRESET,
            RedmiConfigCode.EFFECT_STRENGTH,
            RedmiConfigCode.EAR_DETECTION,
            RedmiConfigCode.EQUALIZER_CURVE,
        )
    }
}
