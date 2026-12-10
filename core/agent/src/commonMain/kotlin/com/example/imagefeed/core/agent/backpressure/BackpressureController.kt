package com.example.imagefeed.core.agent.backpressure

import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.model.AppError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

data class BackpressurePoolPermits(
    val metadata: Int = BackpressureController.DEFAULT_METADATA_PERMITS,
    val imageFetch: Int = BackpressureController.DEFAULT_IMAGE_FETCH_PERMITS,
    val localFavorites: Int = BackpressureController.DEFAULT_LOCAL_FAVORITES_PERMITS,
)

@OptIn(ExperimentalCoroutinesApi::class)
class BackpressureController(
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val queueCapacity: Int = DEFAULT_QUEUE_CAPACITY,
    private val queueWaitTimeout: Duration = DEFAULT_QUEUE_WAIT_TIMEOUT,
    private val cooldownDuration: Duration = DEFAULT_COOLDOWN_DURATION,
    poolPermits: BackpressurePoolPermits = BackpressurePoolPermits(),
    private val cooldownDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    private sealed interface CooldownState {
        data object Inactive : CooldownState

        data class Active(
            val until: ComparableTimeMark,
        ) : CooldownState
    }

    private class QueuedTicket(
        val enqueuedAt: ComparableTimeMark,
        val ready: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    private val inboundQueue =
        Channel<QueuedTicket>(
            capacity = queueCapacity,
            onBufferOverflow = BufferOverflow.SUSPEND,
        )
    private val activeSlots = Semaphore(permits = queueCapacity)

    private val metadataSemaphore = Semaphore(permits = poolPermits.metadata)
    private val imageFetchSemaphore = Semaphore(permits = poolPermits.imageFetch)
    private val localFavoritesSemaphore = Semaphore(permits = poolPermits.localFavorites)

    private var cooldownState: CooldownState = CooldownState.Inactive

    suspend fun run() {
        for (ticket in inboundQueue) {
            activeSlots.acquire()
            if (!ticket.ready.complete(Unit)) {
                activeSlots.release()
            }
        }
    }

    fun close() {
        inboundQueue.close()
    }

    suspend fun isCooldownActive(): Boolean =
        withContext(cooldownDispatcher) {
            when (val current = cooldownState) {
                is CooldownState.Inactive -> false
                is CooldownState.Active -> {
                    if (current.until.hasNotPassedNow()) {
                        true
                    } else {
                        cooldownState = CooldownState.Inactive
                        false
                    }
                }
            }
        }

    suspend fun triggerCooldown(duration: Duration = cooldownDuration) {
        withContext(cooldownDispatcher) {
            cooldownState = CooldownState.Active(timeSource.markNow() + duration)
        }
    }

    suspend fun reportAppError(error: AppError) {
        if (error is AppError.Server &&
            (
                error.code == AgentResponse.HTTP_TOO_MANY_REQUESTS ||
                    error.code == AgentResponse.HTTP_FORBIDDEN
            )
        ) {
            triggerCooldown()
        }
    }

    suspend fun submit(
        pool: BackpressurePool,
        block: suspend () -> AgentResponse,
    ): AgentResponse {
        if (isCooldownActive()) {
            return rateLimitedResponse()
        }

        val ticket = QueuedTicket(enqueuedAt = timeSource.markNow())
        inboundQueue.send(ticket)

        var slotAcquired = false
        return try {
            ticket.ready.await()
            slotAcquired = true
            executeWithinPool(pool = pool, enqueuedAt = ticket.enqueuedAt, block = block)
        } finally {
            if (slotAcquired) {
                activeSlots.release()
            } else {
                ticket.ready.cancel()
                if (ticket.ready.isCompleted && !ticket.ready.isCancelled) {
                    activeSlots.release()
                }
            }
        }
    }

    private suspend fun executeWithinPool(
        pool: BackpressurePool,
        enqueuedAt: ComparableTimeMark,
        block: suspend () -> AgentResponse,
    ): AgentResponse {
        val remainingBeforeAcquire = queueWaitTimeout - enqueuedAt.elapsedNow()
        val semaphore = semaphoreFor(pool)
        val acquired =
            if (remainingBeforeAcquire > Duration.ZERO) {
                withTimeoutOrNull(remainingBeforeAcquire) {
                    semaphore.acquire()
                    true
                } ?: false
            } else {
                false
            }

        return if (!acquired) {
            queueTimeoutResponse()
        } else {
            try {
                if (enqueuedAt.elapsedNow() >= queueWaitTimeout) {
                    queueTimeoutResponse()
                } else if (isCooldownActive()) {
                    rateLimitedResponse()
                } else {
                    val response = block()
                    if (response is AgentResponse.ToolFailure &&
                        response.triggersRateLimitCooldown
                    ) {
                        triggerCooldown()
                    }
                    response
                }
            } finally {
                semaphore.release()
            }
        }
    }

    private fun semaphoreFor(pool: BackpressurePool): Semaphore =
        when (pool) {
            BackpressurePool.METADATA -> metadataSemaphore
            BackpressurePool.IMAGE_FETCH -> imageFetchSemaphore
            BackpressurePool.LOCAL_FAVORITES -> localFavoritesSemaphore
        }

    private fun queueTimeoutResponse(): AgentResponse.ToolFailure =
        AgentResponse.ToolFailure(
            message = "Request timed out waiting in queue; please retry.",
            errorCode = "QUEUE_TIMEOUT",
        )

    private fun rateLimitedResponse(): AgentResponse.ToolFailure =
        AgentResponse.ToolFailure(
            message = "Upstream rate-limit cooldown active; please retry shortly.",
            errorCode = "RATE_LIMITED",
        )

    companion object {
        const val DEFAULT_QUEUE_CAPACITY: Int = 32
        val DEFAULT_QUEUE_WAIT_TIMEOUT: Duration = 10.seconds
        val DEFAULT_COOLDOWN_DURATION: Duration = 15.seconds
        const val DEFAULT_METADATA_PERMITS: Int = 3
        const val DEFAULT_IMAGE_FETCH_PERMITS: Int = 2
        const val DEFAULT_LOCAL_FAVORITES_PERMITS: Int = 2
    }
}
