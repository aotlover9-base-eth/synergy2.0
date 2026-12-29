package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Default per-attempt acknowledgment timeout for serialized protocol commands. */
const val DEFAULT_COMMAND_TIMEOUT_MS: Long = 1_500L

/**
 * Exponential reconnect backoff helper with overflow-safe clamping.
 */
object ReconnectBackoff {
    /**
     * Computes `baseDelayMs * 2^attempt` capped safely at [maxDelayMs].
     */
    fun computeDelayMs(
        attempt: Int,
        baseDelayMs: Long = 1_000L,
        maxDelayMs: Long = 30_000L,
    ): Long {
        if (baseDelayMs <= 0L || maxDelayMs <= 0L) return 0L
        if (attempt <= 0) return minOf(baseDelayMs, maxDelayMs)
        var delay = baseDelayMs
        repeat(attempt) {
            if (delay >= maxDelayMs) return maxDelayMs
            delay = if (delay > maxDelayMs / 2L) maxDelayMs else delay * 2L
        }
        return minOf(delay, maxDelayMs)
    }
}

/**
 * Serializes outbound Bluetooth protocol commands over a single control channel, tracking a
 * single active ACK waiter at a time with bounded retry and timeout handling.
 */
class SerializedCommandQueue<K : Any>(
    private val timeoutMs: Long = DEFAULT_COMMAND_TIMEOUT_MS,
    private val maxRetries: Int = 1,
) {
    init {
        require(timeoutMs > 0L) { "timeoutMs must be positive." }
        require(maxRetries >= 0) { "maxRetries must be non-negative." }
    }

    private data class PendingCommand<K : Any>(
        val key: K,
        val deferred: CompletableDeferred<CommandResult>,
    )

    private val sendMutex = Mutex()
    private val pendingLock = Any()
    private var pending: PendingCommand<K>? = null

    /**
     * Acquires the send lock, registers a single-slot waiter for [waitKey], invokes [sendAttempt],
     * and waits up to [timeoutMs] per attempt. Retries up to [maxRetries] times only on timeout,
     * invoking [onRetryExhausted] before returning [CommandResult.Timeout].
     */
    suspend fun execute(
        waitKey: K,
        sendAttempt: suspend (attempt: Int) -> Unit,
        onRetryExhausted: (suspend () -> Unit)? = null,
    ): CommandResult = sendMutex.withLock {
        for (attempt in 0..maxRetries) {
            currentCoroutineContext().ensureActive()
            val deferred = CompletableDeferred<CommandResult>()
            synchronized(pendingLock) {
                pending = PendingCommand(key = waitKey, deferred = deferred)
            }
            val result = try {
                sendAttempt(attempt)
                withTimeoutOrNull(timeoutMs) {
                    deferred.await()
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw e
            } catch (_: IOException) {
                return@withLock CommandResult.NotConnected
            } finally {
                synchronized(pendingLock) {
                    if (pending?.deferred === deferred) {
                        pending = null
                    }
                }
            }

            if (result != null) {
                return@withLock result
            }
        }

        currentCoroutineContext().ensureActive()
        onRetryExhausted?.invoke()
        CommandResult.Timeout
    }

    /**
     * Sends a one-way packet serialized under the same [Mutex] without waiting for a response frame.
     */
    suspend fun executeFireAndForget(
        sendAttempt: suspend () -> Unit,
    ): CommandResult = sendMutex.withLock {
        currentCoroutineContext().ensureActive()
        try {
            sendAttempt()
            CommandResult.Success
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw e
        } catch (_: IOException) {
            CommandResult.NotConnected
        }
    }

    /**
     * Completes the currently pending waiter if its key satisfies [matcher].
     */
    fun completePending(matcher: (K) -> Boolean, result: CommandResult): Boolean {
        val target = synchronized(pendingLock) {
            val current = pending ?: return false
            if (!matcher(current.key)) return false
            pending = null
            current
        }
        return target.deferred.complete(result)
    }

    /**
     * Completes and clears any active waiting command (e.g., when the transport disconnects).
     */
    fun failAll(result: CommandResult) {
        val current = synchronized(pendingLock) {
            pending.also { pending = null }
        }
        current?.deferred?.complete(result)
    }
}
