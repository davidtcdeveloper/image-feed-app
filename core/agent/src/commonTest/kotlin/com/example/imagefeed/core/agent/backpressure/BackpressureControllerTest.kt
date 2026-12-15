package com.example.imagefeed.core.agent.backpressure

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.BackpressurePool
import com.example.imagefeed.model.AppError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class BackpressureControllerTest {
    @Test
    fun `segmented semaphore pools limit concurrency per pool without cross-pool blocking`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            val metadataGates = List(3) { CompletableDeferred<Unit>() }
            val metadataStarted = List(3) { CompletableDeferred<Unit>() }

            val activeMetadata =
                List(3) { idx ->
                    async {
                        controller.submit(BackpressurePool.METADATA) {
                            metadataStarted[idx].complete(Unit)
                            metadataGates[idx].await()
                            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("m$idx")))
                        }
                    }
                }

            metadataStarted.awaitAll()

            // 4th METADATA request must wait because metadataPermits == 3
            val fourthMetadataStarted = CompletableDeferred<Unit>()
            val fourthMetadata =
                async {
                    controller.submit(BackpressurePool.METADATA) {
                        fourthMetadataStarted.complete(Unit)
                        AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("m3")))
                    }
                }

            testScheduler.runCurrent()
            assertFalse(fourthMetadataStarted.isCompleted)

            // LOCAL_FAVORITES is independent of saturated METADATA pool
            val favResponse =
                controller.submit(BackpressurePool.LOCAL_FAVORITES) {
                    AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("fav")))
                }
            assertIs<AgentResponse.ToolSuccess>(favResponse)

            // Release one METADATA permit -> 4th METADATA runs
            metadataGates[0].complete(Unit)
            fourthMetadataStarted.await()
            metadataGates[1].complete(Unit)
            metadataGates[2].complete(Unit)

            activeMetadata.awaitAll()
            assertIs<AgentResponse.ToolSuccess>(fourthMetadata.await())

            controller.close()
            worker.cancelAndJoin()
        }

    @Test
    fun `queue wait timeout fails expired queued request without executing block`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    queueWaitTimeout = 10.seconds,
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            val gates = List(3) { CompletableDeferred<Unit>() }
            val started = List(3) { CompletableDeferred<Unit>() }
            val blockers =
                List(3) { idx ->
                    async {
                        controller.submit(BackpressurePool.METADATA) {
                            started[idx].complete(Unit)
                            gates[idx].await()
                            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("ok")))
                        }
                    }
                }
            started.awaitAll()

            var executedFourth = false
            val queued =
                async {
                    controller.submit(BackpressurePool.METADATA) {
                        executedFourth = true
                        AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("should-not-run")))
                    }
                }
            testScheduler.runCurrent()

            // Advance monotonic clock past 10s queue timeout, then unblock permits
            timeSource += 10.seconds
            gates.forEach { it.complete(Unit) }
            blockers.awaitAll()

            val failure = assertIs<AgentResponse.ToolFailure>(queued.await())
            assertEquals("QUEUE_TIMEOUT", failure.errorCode)
            assertFalse(executedFourth)

            controller.close()
            worker.cancelAndJoin()
        }

    @Test
    fun `bounded inbound queue capacity 32 suspends 33rd request until slot frees`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            val releaseAll = CompletableDeferred<Unit>()
            val firstThreeStarted = List(3) { CompletableDeferred<Unit>() }
            val first32 =
                List(32) { idx ->
                    async {
                        controller.submit(BackpressurePool.METADATA) {
                            if (idx < 3) {
                                firstThreeStarted[idx].complete(Unit)
                            }
                            releaseAll.await()
                            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("ok-$idx")))
                        }
                    }
                }
            firstThreeStarted.awaitAll()
            testScheduler.runCurrent()

            val thirtyThirdEntered = CompletableDeferred<Unit>()
            val thirtyThird =
                async {
                    controller.submit(BackpressurePool.IMAGE_FETCH) {
                        thirtyThirdEntered.complete(Unit)
                        AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("33")))
                    }
                }
            testScheduler.runCurrent()
            // Wait: 32 active slots are full, so 33rd is suspended in inboundQueue / activeSlots!
            assertFalse(thirtyThirdEntered.isCompleted)

            releaseAll.complete(Unit)
            first32.awaitAll()
            thirtyThirdEntered.await()
            assertIs<AgentResponse.ToolSuccess>(thirtyThird.await())

            controller.close()
            worker.cancelAndJoin()
        }

    @Test
    fun `rate limit cooldown opens for 15 seconds on 429 or 403 and recovers after`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    cooldownDuration = 15.seconds,
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            val first =
                controller.submit(BackpressurePool.METADATA) {
                    AgentResponse.fromAppError(AppError.Server(429))
                }
            assertIs<AgentResponse.ToolFailure>(first)
            assertTrue(controller.isCooldownActive())

            var invokedDuringCooldown = false
            val duringCooldown =
                controller.submit(BackpressurePool.METADATA) {
                    invokedDuringCooldown = true
                    AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("nope")))
                }
            val rateLimited = assertIs<AgentResponse.ToolFailure>(duringCooldown)
            assertEquals("RATE_LIMITED", rateLimited.errorCode)
            assertFalse(invokedDuringCooldown)

            timeSource += 15.seconds
            assertFalse(controller.isCooldownActive())

            val afterCooldown =
                controller.submit(BackpressurePool.METADATA) {
                    AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("recovered")))
                }
            assertIs<AgentResponse.ToolSuccess>(afterCooldown)

            // Verify 403 also triggers cooldown
            val forbidden =
                controller.submit(BackpressurePool.METADATA) {
                    AgentResponse.fromAppError(AppError.Server(403))
                }
            assertIs<AgentResponse.ToolFailure>(forbidden)
            assertTrue(controller.isCooldownActive())

            controller.close()
            worker.cancelAndJoin()
        }

    @Test
    fun `local favorites succeeds even while upstream cooldown is active`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    cooldownDuration = 15.seconds,
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            controller.triggerCooldown()
            assertTrue(controller.isCooldownActive())

            val metadataResp =
                controller.submit(BackpressurePool.METADATA) {
                    AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("should-not-run")))
                }
            assertEquals("RATE_LIMITED", assertIs<AgentResponse.ToolFailure>(metadataResp).errorCode)

            val favResp =
                controller.submit(BackpressurePool.LOCAL_FAVORITES) {
                    AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("local-fav")))
                }
            assertIs<AgentResponse.ToolSuccess>(favResp)

            controller.close()
            worker.cancelAndJoin()
        }

    @Test
    fun `zero semaphore permit leaks under queue timeout and cancellation`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    queueWaitTimeout = 5.seconds,
                    poolPermits = BackpressurePoolPermits(metadata = 2),
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            val gates = List(2) { CompletableDeferred<Unit>() }
            val started = List(2) { CompletableDeferred<Unit>() }
            val active =
                List(2) { idx ->
                    async {
                        controller.submit(BackpressurePool.METADATA) {
                            started[idx].complete(Unit)
                            gates[idx].await()
                            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("ok-$idx")))
                        }
                    }
                }
            started.awaitAll()

            val timedOut =
                async {
                    controller.submit(BackpressurePool.METADATA) {
                        AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("timed-out")))
                    }
                }
            val cancelled =
                async {
                    controller.submit(BackpressurePool.METADATA) {
                        AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("cancelled")))
                    }
                }
            testScheduler.runCurrent()

            cancelled.cancelAndJoin()
            timeSource += 5.seconds
            gates.forEach { it.complete(Unit) }
            active.awaitAll()

            assertEquals("QUEUE_TIMEOUT", assertIs<AgentResponse.ToolFailure>(timedOut.await()).errorCode)

            // Both METADATA permits must be available again
            val postGates = List(2) { CompletableDeferred<Unit>() }
            val postStarted = List(2) { CompletableDeferred<Unit>() }
            val postActive =
                List(2) { idx ->
                    async {
                        controller.submit(BackpressurePool.METADATA) {
                            postStarted[idx].complete(Unit)
                            postGates[idx].await()
                            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("post-$idx")))
                        }
                    }
                }
            postStarted.awaitAll()
            postGates.forEach { it.complete(Unit) }
            postActive.awaitAll().forEach { assertIs<AgentResponse.ToolSuccess>(it) }

            controller.close()
            worker.cancelAndJoin()
        }

    @Test
    fun `strict queueCapacity bound rejects excess queued work on timeout without 2x buffering`() =
        runTest {
            val timeSource = TestTimeSource()
            val controller =
                BackpressureController(
                    timeSource = timeSource,
                    queueCapacity = 4,
                    queueWaitTimeout = 5.seconds,
                    poolPermits = BackpressurePoolPermits(metadata = 1, imageFetch = 1),
                    cooldownDispatcher = StandardTestDispatcher(testScheduler),
                )
            val worker = launch { controller.run() }

            val gate = CompletableDeferred<Unit>()
            val firstStarted = CompletableDeferred<Unit>()
            val admitted =
                List(4) { idx ->
                    async {
                        controller.submit(BackpressurePool.METADATA) {
                            if (idx == 0) firstStarted.complete(Unit)
                            gate.await()
                            AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("admitted-$idx")))
                        }
                    }
                }
            firstStarted.await()
            testScheduler.runCurrent()

            // 5th request uses IMAGE_FETCH (which has 1 free permit), so it can only block if all 4 slots are full.
            val fifthEntered = CompletableDeferred<Unit>()
            val fifth =
                async {
                    controller.submit(BackpressurePool.IMAGE_FETCH) {
                        fifthEntered.complete(Unit)
                        AgentResponse.ToolSuccess(listOf(AgentContent.StructuredText("fifth")))
                    }
                }
            testScheduler.runCurrent()
            assertFalse(fifthEntered.isCompleted)

            // Advance time past queueWaitTimeout -> 5th times out cleanly while waiting for admission.
            timeSource += 5.seconds
            val fifthRes = assertIs<AgentResponse.ToolFailure>(fifth.await())
            assertEquals("QUEUE_TIMEOUT", fifthRes.errorCode)
            assertFalse(fifthEntered.isCompleted)

            gate.complete(Unit)
            admitted.awaitAll()

            controller.close()
            worker.cancelAndJoin()
        }
}
