package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransportAndQueueTest {

    @Test
    fun queue_serializesConcurrentCommands_secondWaitsUntilFirstAcks() = runTest {
        val queue = SerializedCommandQueue<String>(timeoutMs = 1_000L, maxRetries = 1)
        val sendOrder = mutableListOf<String>()

        val first = async {
            queue.execute(
                waitKey = "cmd-1",
                sendAttempt = { sendOrder.add("send-1") },
            )
        }
        runCurrent()

        val second = async {
            queue.execute(
                waitKey = "cmd-2",
                sendAttempt = { sendOrder.add("send-2") },
            )
        }
        runCurrent()

        assertEquals(listOf("send-1"), sendOrder)

        assertTrue(queue.completePending({ it == "cmd-1" }, CommandResult.Success))
        runCurrent()

        assertEquals(listOf("send-1", "send-2"), sendOrder)
        assertEquals(CommandResult.Success, first.await())

        assertTrue(queue.completePending({ it == "cmd-2" }, CommandResult.Success))
        assertEquals(CommandResult.Success, second.await())
    }

    @Test
    fun queue_timeoutTriggersSingleRetryAndSucceedsOnSecondAttempt() = runTest {
        val queue = SerializedCommandQueue<Int>(timeoutMs = 500L, maxRetries = 1)
        val attempts = mutableListOf<Int>()
        var retryExhaustedCalled = false

        val deferred = async {
            queue.execute(
                waitKey = 42,
                sendAttempt = { attempt -> attempts.add(attempt) },
                onRetryExhausted = { retryExhaustedCalled = true },
            )
        }

        runCurrent()
        assertEquals(listOf(0), attempts)

        advanceTimeBy(500L)
        runCurrent()
        assertEquals(listOf(0, 1), attempts)

        assertTrue(queue.completePending({ it == 42 }, CommandResult.Success))
        assertEquals(CommandResult.Success, deferred.await())
        assertFalse(retryExhaustedCalled)
    }

    @Test
    fun queue_timeoutOnBothAttemptsInvokesOnRetryExhaustedAndReturnsTimeout() = runTest {
        val queue = SerializedCommandQueue<Int>(timeoutMs = 500L, maxRetries = 1)
        val attempts = mutableListOf<Int>()
        var retryExhaustedCount = 0

        val result = queue.execute(
            waitKey = 7,
            sendAttempt = { attempt -> attempts.add(attempt) },
            onRetryExhausted = { retryExhaustedCount++ },
        )

        assertEquals(CommandResult.Timeout, result)
        assertEquals(listOf(0, 1), attempts)
        assertEquals(1, retryExhaustedCount)
    }

    @Test
    fun queue_immediateRejectedReturnsImmediatelyWithoutRetrying() = runTest {
        val queue = SerializedCommandQueue<String>(timeoutMs = 500L, maxRetries = 1)
        val attempts = mutableListOf<Int>()
        var retryExhaustedCalled = false

        val deferred = async {
            queue.execute(
                waitKey = "cmd-rej",
                sendAttempt = { attempt -> attempts.add(attempt) },
                onRetryExhausted = { retryExhaustedCalled = true },
            )
        }
        runCurrent()

        assertTrue(queue.completePending({ it == "cmd-rej" }, CommandResult.Rejected("busy")))
        assertEquals(CommandResult.Rejected("busy"), deferred.await())
        assertEquals(listOf(0), attempts)
        assertFalse(retryExhaustedCalled)
    }

    @Test
    fun queue_failAllNotConnectedUnblocksWaitingCommandCleanly() = runTest {
        val queue = SerializedCommandQueue<String>(timeoutMs = 5_000L, maxRetries = 1)

        val deferred = async {
            queue.execute(
                waitKey = "cmd-wait",
                sendAttempt = {},
            )
        }
        runCurrent()

        queue.failAll(CommandResult.NotConnected)

        assertEquals(CommandResult.NotConnected, deferred.await())
        assertFalse(queue.completePending({ it == "cmd-wait" }, CommandResult.Success))
    }

    @Test
    fun queue_executeFireAndForget_serializesWithExecuteAndMapsIoException() = runTest {
        val queue = SerializedCommandQueue<String>(timeoutMs = 1_000L, maxRetries = 1)
        val events = mutableListOf<String>()

        val acked = async {
            queue.execute(
                waitKey = "cmd-ack",
                sendAttempt = { events.add("ack") },
            )
        }
        runCurrent()

        val fireAndForget = async {
            queue.executeFireAndForget {
                events.add("fire-and-forget")
            }
        }
        runCurrent()
        assertEquals(listOf("ack"), events)

        assertTrue(queue.completePending({ it == "cmd-ack" }, CommandResult.Success))
        runCurrent()

        assertEquals(listOf("ack", "fire-and-forget"), events)
        assertEquals(CommandResult.Success, acked.await())
        assertEquals(CommandResult.Success, fireAndForget.await())

        val failed = queue.executeFireAndForget {
            throw IOException("socket closed")
        }
        assertEquals(CommandResult.NotConnected, failed)
    }

    @Test
    fun reconnectBackoff_doublesPerAttemptAndCapsAtMaxDelay() {
        assertEquals(1_000L, ReconnectBackoff.computeDelayMs(attempt = -1))
        assertEquals(1_000L, ReconnectBackoff.computeDelayMs(attempt = 0))
        assertEquals(2_000L, ReconnectBackoff.computeDelayMs(attempt = 1))
        assertEquals(4_000L, ReconnectBackoff.computeDelayMs(attempt = 2))
        assertEquals(8_000L, ReconnectBackoff.computeDelayMs(attempt = 3))
        assertEquals(16_000L, ReconnectBackoff.computeDelayMs(attempt = 4))
        assertEquals(30_000L, ReconnectBackoff.computeDelayMs(attempt = 5))
        assertEquals(30_000L, ReconnectBackoff.computeDelayMs(attempt = 10))
        assertEquals(30_000L, ReconnectBackoff.computeDelayMs(attempt = 1_000_000))

        assertEquals(
            500L,
            ReconnectBackoff.computeDelayMs(attempt = 0, baseDelayMs = 500L, maxDelayMs = 3_000L),
        )
        assertEquals(
            3_000L,
            ReconnectBackoff.computeDelayMs(attempt = 4, baseDelayMs = 500L, maxDelayMs = 3_000L),
        )
    }

    @Test
    fun companionConflictMarkerDetection_matchesContentionMessagesOnly() {
        assertTrue(
            AndroidRfcommConnector.isLikelyCompanionConflictMessage(
                "read failed, socket might closed or timeout, read ret: -1",
            ),
        )
        assertTrue(AndroidRfcommConnector.isLikelyCompanionConflictMessage("Device or resource busy"))
        assertTrue(AndroidRfcommConnector.isLikelyCompanionConflictMessage("Service discovery failed"))
        assertTrue(AndroidRfcommConnector.isLikelyCompanionConflictMessage("Connection refused"))
        assertTrue(AndroidRfcommConnector.isLikelyCompanionConflictMessage("Socket closed"))

        assertFalse(AndroidRfcommConnector.isLikelyCompanionConflictMessage(null))
        assertFalse(AndroidRfcommConnector.isLikelyCompanionConflictMessage(""))
        assertFalse(AndroidRfcommConnector.isLikelyCompanionConflictMessage("Permission denied"))
    }
}
