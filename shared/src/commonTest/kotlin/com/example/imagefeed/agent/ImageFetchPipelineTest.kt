package com.example.imagefeed.agent

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalEncodingApi::class, ExperimentalCoroutinesApi::class)
class ImageFetchPipelineTest {
    private fun samplePhoto(
        id: String = "photo_1",
        rawUrl: String = "https://images.unsplash.com/photo-1?ixid=ABC123",
    ): Photo =
        Photo(
            id = id,
            width = 1200,
            height = 800,
            urls =
                PhotoUrls(
                    raw = rawUrl,
                    full = rawUrl,
                    regular = rawUrl,
                    small = rawUrl,
                    thumb = rawUrl,
                ),
            user =
                User(
                    id = "user_1",
                    username = "jdoe",
                    name = "Jane Doe",
                    profileImage = ProfileImage("s", "m", "l"),
                    links = UserLinks("self", "https://unsplash.com/@jdoe", "photos"),
                ),
            links =
                PhotoLinks(
                    selfLink = "https://api.unsplash.com/photos/$id",
                    html = "https://unsplash.com/photos/$id",
                    download = "https://unsplash.com/photos/$id/download",
                    downloadLocation = "https://api.unsplash.com/photos/$id/download",
                ),
        )

    private fun TestScope.createPipeline(cdnClientProvider: () -> HttpClient): ImageFetchPipeline {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return ImageFetchPipeline(
            cdnClientProvider = cdnClientProvider,
            coordinatorDispatcher = dispatcher,
            encodeDispatcher = dispatcher,
            fetchDispatcher = dispatcher,
        )
    }

    private fun mockEngineWithDispatcher(
        dispatcher: CoroutineDispatcher,
        handler: MockRequestHandler,
    ): MockEngine =
        MockEngine(
            MockEngineConfig().apply {
                this.dispatcher = dispatcher
                addHandler(handler)
            },
        )

    @Test
    fun `buildCdnImageUrl strips auto=format and fm=webp while keeping ixid and adding single fm=jpg`() =
        runTest {
            val pipeline = createPipeline { HttpClient(MockEngine { error("unused") }) }
            val photo = samplePhoto(rawUrl = "https://images.unsplash.com/photo-1?ixid=ABC123&auto=format&fm=webp")
            val url = pipeline.buildCdnImageUrl(photo, widthPx = 512, quality = 75)

            assertTrue(url.contains("ixid=ABC123"))
            assertTrue(url.contains("w=512"))
            assertTrue(url.contains("q=75"))
            assertTrue(url.contains("fm=jpg"))
            assertFalse(url.contains("auto="))
            assertFalse(url.contains("fm=webp"))
            assertEquals(1, Regex("fm=").findAll(url).count())
        }

    @Test
    fun `fetchBase64Image succeeds without Authorization header and encodes Base64`() =
        runTest {
            val rawBytes = byteArrayOf(1, 2, 3, 4, 5)
            var authHeader: String? = "unexpected"
            val engine =
                MockEngine { request ->
                    authHeader = request.headers[HttpHeaders.Authorization]
                    respond(
                        content = rawBytes,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val pipeline = createPipeline { HttpClient(engine) }

            val result = pipeline.fetchBase64Image(samplePhoto(), widthPx = 512, quality = 75)
            val success = assertIs<ImageFetchResult.Success>(result)

            assertNull(authHeader)
            assertEquals(Base64.encode(rawBytes), success.base64Data)
            assertEquals("image/jpeg", success.mimeType)
            assertEquals(rawBytes.size, success.byteCount)
        }

    @Test
    fun `fetchBase64Image rejects non-image Content-Type`() =
        runTest {
            val engine =
                MockEngine {
                    respond(
                        content = "<html>error</html>",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
                    )
                }
            val pipeline = createPipeline { HttpClient(engine) }

            val result = pipeline.fetchBase64Image(samplePhoto(), widthPx = 512, quality = 75)
            val failure = assertIs<ImageFetchResult.Failure>(result)
            assertTrue(failure.message.contains("non-image"))
        }

    @Test
    fun `fetchBase64Image rejects payload larger than 2 MB via Content-Length`() =
        runTest {
            val oversized = ByteArray(ImageFetchPipeline.MAX_IMAGE_BYTES + 1)
            val engine =
                MockEngine {
                    respond(
                        content = oversized,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val pipeline = createPipeline { HttpClient(engine) }

            val result = pipeline.fetchBase64Image(samplePhoto(), widthPx = 512, quality = 75)
            val failure = assertIs<ImageFetchResult.Failure>(result)
            assertTrue(failure.message.contains("exceeds"))
        }

    @Test
    fun `fetchBase64Image rejects chunked stream without Content-Length exceeding MAX_IMAGE_BYTES`() =
        runTest {
            val oversized = ByteArray(ImageFetchPipeline.MAX_IMAGE_BYTES + 1024)
            val engine =
                MockEngine {
                    respond(
                        content = ByteReadChannel(oversized),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val pipeline = createPipeline { HttpClient(engine) }

            val result = pipeline.fetchBase64Image(samplePhoto(), widthPx = 512, quality = 75)
            val failure = assertIs<ImageFetchResult.Failure>(result)
            assertTrue(failure.message.contains("exceeds"))
        }

    @Test
    fun `fetchBase64Image maps 429 and 404 HTTP errors to typed AppError`() =
        runTest {
            val rateLimitedEngine =
                MockEngine {
                    respond(content = "rate limited", status = HttpStatusCode.TooManyRequests)
                }
            val pipeline429 = createPipeline { HttpClient(rateLimitedEngine) }
            val res429 = assertIs<ImageFetchResult.Failure>(pipeline429.fetchBase64Image(samplePhoto(), 512, 75))
            assertEquals(AppError.Server(429), res429.error)

            val notFoundEngine =
                MockEngine {
                    respond(content = "missing", status = HttpStatusCode.NotFound)
                }
            val pipeline404 = createPipeline { HttpClient(notFoundEngine) }
            val res404 = assertIs<ImageFetchResult.Failure>(pipeline404.fetchBase64Image(samplePhoto(), 512, 75))
            assertEquals(AppError.NotFound, res404.error)
        }

    @Test
    fun `fetchBase64Image coalesces concurrent identical requests into one HTTP call`() =
        runTest {
            var requestCount = 0
            val gate = CompletableDeferred<Unit>()
            val engine =
                MockEngine {
                    requestCount++
                    gate.await()
                    respond(
                        content = byteArrayOf(9, 8, 7),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val pipeline = createPipeline { HttpClient(engine) }
            val photo = samplePhoto("same_id")

            val deferred1 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }
            val deferred2 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }
            val deferred3 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }

            testScheduler.runCurrent()
            gate.complete(Unit)
            val results = awaitAll(deferred1, deferred2, deferred3)

            assertEquals(1, requestCount)
            results.forEach { assertIs<ImageFetchResult.Success>(it) }
            assertFalse(results.isEmpty())
        }

    @Test
    fun `cancelling one of two coalesced callers lets second succeed`() =
        runTest {
            var requestCount = 0
            val requestStarted = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val engine =
                MockEngine {
                    requestCount++
                    requestStarted.complete(Unit)
                    gate.await()
                    respond(
                        content = byteArrayOf(4, 5, 6),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val pipeline = createPipeline { HttpClient(engine) }
            val photo = samplePhoto("coalesce_partial_cancel")

            val job1 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }
            val job2 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }

            requestStarted.await()
            testScheduler.runCurrent()
            job1.cancel()
            testScheduler.runCurrent()
            gate.complete(Unit)

            val res2 = assertIs<ImageFetchResult.Success>(job2.await())
            assertEquals(1, requestCount)
            assertEquals(3, res2.byteCount)
        }

    @Test
    fun `cancelling all coalesced callers cancels underlying HTTP request`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            var requestCancelled = false
            val requestStarted = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val engine =
                mockEngineWithDispatcher(dispatcher) {
                    requestStarted.complete(Unit)
                    try {
                        gate.await()
                    } catch (e: CancellationException) {
                        requestCancelled = true
                        throw e
                    }
                    respond(
                        content = byteArrayOf(1),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val pipeline =
                ImageFetchPipeline(
                    cdnClientProvider = { HttpClient(engine) },
                    coordinatorDispatcher = dispatcher,
                    encodeDispatcher = dispatcher,
                    fetchDispatcher = dispatcher,
                )
            val photo = samplePhoto("coalesce_full_cancel")

            val job1 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }
            val job2 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }

            requestStarted.await()
            testScheduler.runCurrent()
            job1.cancel()
            job2.cancel()
            testScheduler.advanceUntilIdle()

            assertTrue(requestCancelled)
        }

    @Test
    fun `close cancels in-flight requests and skips unused cdnClientProvider`() =
        runTest {
            var unusedClientCount = 0
            val unusedPipeline =
                createPipeline {
                    unusedClientCount++
                    HttpClient(MockEngine { error("unused") })
                }
            assertFalse(unusedPipeline.isCdnClientInitialized)
            unusedPipeline.close()
            assertFalse(unusedPipeline.isCdnClientInitialized)
            assertEquals(0, unusedClientCount)
            val afterClose =
                assertIs<ImageFetchResult.Failure>(
                    unusedPipeline.fetchBase64Image(samplePhoto(), widthPx = 512, quality = 75),
                )
            assertTrue(afterClose.message.contains("closed"))

            val dispatcher = StandardTestDispatcher(testScheduler)
            var requestCancelled = false
            val requestStarted = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val engine =
                mockEngineWithDispatcher(dispatcher) {
                    requestStarted.complete(Unit)
                    try {
                        gate.await()
                    } catch (e: CancellationException) {
                        requestCancelled = true
                        throw e
                    }
                    respond(
                        content = byteArrayOf(1),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString()),
                    )
                }
            val activePipeline =
                ImageFetchPipeline(
                    cdnClientProvider = { HttpClient(engine) },
                    coordinatorDispatcher = dispatcher,
                    encodeDispatcher = dispatcher,
                    fetchDispatcher = dispatcher,
                )
            val inFlightJob = async { activePipeline.fetchBase64Image(samplePhoto("in_flight"), widthPx = 512, quality = 75) }

            requestStarted.await()
            assertTrue(activePipeline.isCdnClientInitialized)

            activePipeline.close()
            testScheduler.advanceUntilIdle()

            assertFailsWith<CancellationException> { inFlightJob.await() }
            assertTrue(requestCancelled)
        }
}
