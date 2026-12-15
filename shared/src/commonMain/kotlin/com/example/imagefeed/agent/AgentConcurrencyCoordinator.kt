package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.backpressure.BackpressureController
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.AppError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class AgentRateLimitedException(
    message: String,
) : Exception(message)

@OptIn(ExperimentalCoroutinesApi::class)
internal class AgentConcurrencyCoordinator(
    metadataPermits: Int = BackpressureController.DEFAULT_METADATA_PERMITS,
    imageFetchPermits: Int = BackpressureController.DEFAULT_IMAGE_FETCH_PERMITS,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val cooldownDuration: Duration = BackpressureController.DEFAULT_COOLDOWN_DURATION,
    private val stateDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    private sealed interface CooldownState {
        data object Inactive : CooldownState

        data class Active(
            val until: ComparableTimeMark,
        ) : CooldownState
    }

    private sealed interface AttachedController {
        data object None : AttachedController

        data class Active(
            val controller: BackpressureController,
        ) : AttachedController
    }

    private val metadataSemaphore = Semaphore(permits = metadataPermits)
    private val imageFetchSemaphore = Semaphore(permits = imageFetchPermits)
    private val attachedController = MutableStateFlow<AttachedController>(AttachedController.None)
    private var cooldownState: CooldownState = CooldownState.Inactive

    fun attachBackpressureController(controller: BackpressureController) {
        attachedController.value = AttachedController.Active(controller)
    }

    suspend fun isCooldownActive(): Boolean {
        val localActive =
            withContext(stateDispatcher) {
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
        if (localActive) return true

        return when (val attached = attachedController.value) {
            is AttachedController.None -> false
            is AttachedController.Active -> attached.controller.isCooldownActive()
        }
    }

    suspend fun triggerCooldown(duration: Duration = cooldownDuration) {
        withContext(stateDispatcher) {
            cooldownState = CooldownState.Active(timeSource.markNow() + duration)
        }
        when (val attached = attachedController.value) {
            is AttachedController.None -> Unit
            is AttachedController.Active -> attached.controller.triggerCooldown(duration)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    suspend fun <T> runMetadataCall(block: suspend () -> T): T {
        ensureNoCooldown()
        metadataSemaphore.acquire()
        return try {
            ensureNoCooldown()
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t.toAppError().isRateLimitError()) {
                    triggerCooldown()
                }
                throw t
            }
        } finally {
            metadataSemaphore.release()
        }
    }

    private suspend fun ensureNoCooldown() {
        if (isCooldownActive()) {
            throw AgentRateLimitedException(RATE_LIMITED_MESSAGE)
        }
    }

    suspend fun runImageFetch(block: suspend () -> ImageFetchResult): ImageFetchResult {
        if (isCooldownActive()) {
            return rateLimitedImageResult()
        }
        imageFetchSemaphore.acquire()
        return try {
            if (isCooldownActive()) {
                rateLimitedImageResult()
            } else {
                val result = block()
                if (result is ImageFetchResult.Failure && result.error.isRateLimitError()) {
                    triggerCooldown()
                }
                result
            }
        } finally {
            imageFetchSemaphore.release()
        }
    }

    private fun AppError.isRateLimitError(): Boolean = this is AppError.Server && code in RATE_LIMIT_CODES

    private fun rateLimitedImageResult(): ImageFetchResult.Failure =
        ImageFetchResult.Failure(
            error = AppError.Server(HTTP_TOO_MANY_REQUESTS),
            message = RATE_LIMITED_MESSAGE,
        )

    private companion object {
        const val HTTP_FORBIDDEN: Int = 403
        const val HTTP_TOO_MANY_REQUESTS: Int = 429
        val RATE_LIMIT_CODES: Set<Int> = setOf(HTTP_FORBIDDEN, HTTP_TOO_MANY_REQUESTS)
        const val RATE_LIMITED_MESSAGE: String =
            "Upstream rate-limit cooldown active; please retry shortly."
    }
}
