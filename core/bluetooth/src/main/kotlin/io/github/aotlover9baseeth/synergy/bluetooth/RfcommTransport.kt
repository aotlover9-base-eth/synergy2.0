package io.github.aotlover9baseeth.synergy.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Default per-UUID RFCOMM socket connection timeout in milliseconds. */
const val DEFAULT_CONNECT_TIMEOUT_MS: Long = 8_000L

/**
 * [ByteStreamTransport] backed by an open Android [BluetoothSocket].
 *
 * Outbound writes are serialized and executed on [ioDispatcher], while [close] is idempotent
 * and thread-safe so blocked reads/writes unblock without throwing during teardown.
 */
class RfcommTransport(
    private val socket: BluetoothSocket,
    override val serviceUuid: String?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ByteStreamTransport {

    private val closed = AtomicBoolean(false)
    private val writeMutex = Mutex()

    override val isOpen: Boolean
        get() = !closed.get() && socket.isConnected

    override suspend fun write(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        if (closed.get()) {
            throw IOException("RFCOMM transport is closed.")
        }
        writeMutex.withLock {
            if (closed.get()) {
                throw IOException("RFCOMM transport is closed.")
            }
            withContext(ioDispatcher) {
                try {
                    val stream: OutputStream = socket.outputStream
                    stream.write(bytes)
                    stream.flush()
                } catch (e: IOException) {
                    if (closed.get()) {
                        throw IOException("RFCOMM transport closed during write.", e)
                    }
                    throw e
                }
            }
        }
    }

    override suspend fun read(buffer: ByteArray): Int {
        if (buffer.isEmpty()) return 0
        if (closed.get()) return -1
        return withContext(ioDispatcher) {
            try {
                val stream: InputStream = socket.inputStream
                val count = stream.read(buffer)
                if (count < 0) -1 else count
            } catch (e: IOException) {
                if (closed.get()) -1 else throw e
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        closeStreamQuietly { socket.inputStream }
        closeStreamQuietly { socket.outputStream }
        closeQuietly(socket)
    }

    private inline fun closeStreamQuietly(provider: () -> Closeable?) {
        val stream = try {
            provider()
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
        closeQuietly(stream)
    }
}

/**
 * Contract for opening an RFCOMM [ByteStreamTransport] to a target [BluetoothDevice].
 */
interface RfcommConnector {
    suspend fun open(
        device: BluetoothDevice,
        candidateUuids: List<String>,
        hasConnectPermission: () -> Boolean,
        isDiscoveryActive: () -> Boolean,
        cancelDiscovery: () -> Unit,
        logSink: ProtocolLogSink,
        deviceId: String,
        connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    ): ByteStreamTransport
}

/**
 * Public-API Android RFCOMM connector that probes [candidateUuids] in exact priority order
 * using `BluetoothDevice.createRfcommSocketToServiceRecord`.
 */
class AndroidRfcommConnector(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RfcommConnector {

    @SuppressLint("MissingPermission")
    override suspend fun open(
        device: BluetoothDevice,
        candidateUuids: List<String>,
        hasConnectPermission: () -> Boolean,
        isDiscoveryActive: () -> Boolean,
        cancelDiscovery: () -> Unit,
        logSink: ProtocolLogSink,
        deviceId: String,
        connectTimeoutMs: Long,
    ): ByteStreamTransport {
        if (!hasConnectPermission()) {
            throw TransportConnectException(
                message = "BLUETOOTH_CONNECT permission is required.",
                likelyCompanionConflict = false,
            )
        }
        if (candidateUuids.isEmpty()) {
            throw TransportConnectException(
                message = "No RFCOMM service UUIDs configured for this device.",
                likelyCompanionConflict = false,
            )
        }

        val effectiveTimeoutMs = connectTimeoutMs.coerceAtLeast(1L)
        if (isDiscoveryActive()) {
            cancelDiscovery()
            logSink.log(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Cancelled active Bluetooth discovery before RFCOMM connect",
                deviceId = deviceId,
            )
        }

        var lastFailure: Throwable? = null
        var hadCompanionConflictSignal = false
        var hadTimeout = false

        for (rawUuid in candidateUuids) {
            currentCoroutineContext().ensureActive()
            val normalizedUuid = rawUuid.trim()
            val parsedUuid = try {
                UUID.fromString(normalizedUuid)
            } catch (e: IllegalArgumentException) {
                lastFailure = e
                val safeMessage = MacRedactor.redactLogs(e.message ?: "invalid UUID")
                logSink.log(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "Skipping invalid RFCOMM service UUID $normalizedUuid: $safeMessage",
                    deviceId = deviceId,
                )
                continue
            }

            logSink.log(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Attempting RFCOMM connect via UUID $normalizedUuid",
                deviceId = deviceId,
            )

            val socket = try {
                device.createRfcommSocketToServiceRecord(parsedUuid)
            } catch (e: SecurityException) {
                throw TransportConnectException(
                    message = "BLUETOOTH_CONNECT permission is required.",
                    likelyCompanionConflict = false,
                    cause = e,
                )
            } catch (e: IOException) {
                lastFailure = e
                if (isLikelyCompanionConflictMessage(e.message)) {
                    hadCompanionConflictSignal = true
                }
                val safeMessage = MacRedactor.redactLogs(e.message ?: e::class.java.simpleName)
                logSink.log(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "Failed creating RFCOMM socket for UUID $normalizedUuid: $safeMessage",
                    deviceId = deviceId,
                )
                continue
            }

            try {
                val connected = connectWithTimeout(socket, effectiveTimeoutMs)
                if (connected) {
                    logSink.log(
                        level = DiagnosticLevel.INFO,
                        tag = TAG,
                        message = "Connected RFCOMM channel via UUID $normalizedUuid",
                        deviceId = deviceId,
                    )
                    return RfcommTransport(
                        socket = socket,
                        serviceUuid = normalizedUuid,
                        ioDispatcher = ioDispatcher,
                    )
                }

                hadTimeout = true
                closeQuietly(socket)
                logSink.log(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "RFCOMM connect timed out after ${effectiveTimeoutMs}ms for UUID $normalizedUuid",
                    deviceId = deviceId,
                )
            } catch (e: CancellationException) {
                closeQuietly(socket)
                throw e
            } catch (e: SecurityException) {
                closeQuietly(socket)
                throw TransportConnectException(
                    message = "BLUETOOTH_CONNECT permission is required.",
                    likelyCompanionConflict = false,
                    cause = e,
                )
            } catch (e: IOException) {
                closeQuietly(socket)
                lastFailure = e
                if (isLikelyCompanionConflictMessage(e.message)) {
                    hadCompanionConflictSignal = true
                }
                val safeMessage = MacRedactor.redactLogs(e.message ?: e::class.java.simpleName)
                logSink.log(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "RFCOMM connect failed for UUID $normalizedUuid: $safeMessage",
                    deviceId = deviceId,
                )
            }
        }

        if (hadCompanionConflictSignal || hadTimeout) {
            throw TransportConnectException(
                message = COMPANION_CONFLICT_MESSAGE,
                likelyCompanionConflict = true,
                cause = lastFailure,
            )
        }

        val fallbackReason = MacRedactor.redactLogs(
            lastFailure?.message ?: "All RFCOMM service UUIDs failed.",
        )
        throw TransportConnectException(
            message = "Could not open RFCOMM control channel ($fallbackReason).",
            likelyCompanionConflict = false,
            cause = lastFailure,
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectWithTimeout(
        socket: BluetoothSocket,
        timeoutMs: Long,
    ): Boolean {
        val result = withTimeoutOrNull(timeoutMs) {
            val job = currentCoroutineContext().job
            val handle = job.invokeOnCompletion { cause ->
                if (cause != null) {
                    closeQuietly(socket)
                }
            }
            try {
                withContext(ioDispatcher) {
                    socket.connect()
                }
                currentCoroutineContext().ensureActive()
                true
            } catch (e: IOException) {
                if (!job.isActive) {
                    currentCoroutineContext().ensureActive()
                }
                throw e
            } finally {
                handle.dispose()
            }
        }
        return result == true
    }

    internal companion object {
        private const val TAG = "AndroidRfcommConnector"
        internal const val COMPANION_CONFLICT_MESSAGE =
            "Could not open control channel; close Samsung Wearable / Xiaomi Earbuds if running and retry."

        private val COMPANION_CONFLICT_MARKERS = listOf(
            "busy",
            "read failed",
            "timeout",
            "service discovery",
            "refused",
            "socket closed",
        )

        internal fun isLikelyCompanionConflictMessage(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            val normalized = message.lowercase(Locale.ROOT)
            return COMPANION_CONFLICT_MARKERS.any { marker -> normalized.contains(marker) }
        }
    }
}

private fun closeQuietly(closeable: Closeable?) {
    if (closeable == null) return
    try {
        closeable.close()
    } catch (_: IOException) {
        // Best-effort close on teardown.
    } catch (_: RuntimeException) {
        // Some Android socket implementations throw RuntimeException on duplicate close.
    }
}
