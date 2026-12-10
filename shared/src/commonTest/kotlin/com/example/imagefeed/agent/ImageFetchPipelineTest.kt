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
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalEncodingApi::class)
class ImageFetchPipelineTest {
    private fun samplePhoto(id: String = "photo_1"): Photo =
        Photo(
            id = id,
            width = 1200,
            height = 800,
            urls =
                PhotoUrls(
                    raw = "https://images.unsplash.com/photo-1?ixid=ABC123",
                    full = "https://images.unsplash.com/photo-1?ixid=ABC123",
                    regular = "https://images.unsplash.com/photo-1?ixid=ABC123",
                    small = "https://images.unsplash.com/photo-1?ixid=ABC123",
                    thumb = "https://images.unsplash.com/photo-1?ixid=ABC123",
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

    @Test
    fun `buildCdnImageUrl preserves ixid and appends fm=jpg`() {
        val pipeline = ImageFetchPipeline(cdnClientProvider = { HttpClient(MockEngine { error("unused") }) })
        val url = pipeline.buildCdnImageUrl(samplePhoto(), widthPx = 512, quality = 75)

        assertTrue(url.contains("ixid=ABC123"))
        assertTrue(url.contains("w=512"))
        assertTrue(url.contains("q=75"))
        assertTrue(url.contains("fm=jpg"))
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
            val pipeline = ImageFetchPipeline(cdnClientProvider = { HttpClient(engine) })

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
            val pipeline = ImageFetchPipeline(cdnClientProvider = { HttpClient(engine) })

            val result = pipeline.fetchBase64Image(samplePhoto(), widthPx = 512, quality = 75)
            val failure = assertIs<ImageFetchResult.Failure>(result)
            assertTrue(failure.message.contains("non-image"))
        }

    @Test
    fun `fetchBase64Image rejects payload larger than 2 MB`() =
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
            val pipeline = ImageFetchPipeline(cdnClientProvider = { HttpClient(engine) })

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
            val pipeline429 = ImageFetchPipeline(cdnClientProvider = { HttpClient(rateLimitedEngine) })
            val res429 = assertIs<ImageFetchResult.Failure>(pipeline429.fetchBase64Image(samplePhoto(), 512, 75))
            assertEquals(AppError.Server(429), res429.error)

            val notFoundEngine =
                MockEngine {
                    respond(content = "missing", status = HttpStatusCode.NotFound)
                }
            val pipeline404 = ImageFetchPipeline(cdnClientProvider = { HttpClient(notFoundEngine) })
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
            val pipeline = ImageFetchPipeline(cdnClientProvider = { HttpClient(engine) })
            val photo = samplePhoto("same_id")

            val deferred1 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }
            val deferred2 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }
            val deferred3 = async { pipeline.fetchBase64Image(photo, widthPx = 512, quality = 75) }

            gate.complete(Unit)
            val results = awaitAll(deferred1, deferred2, deferred3)

            assertEquals(1, requestCount)
            results.forEach { assertIs<ImageFetchResult.Success>(it) }
            assertFalse(results.isEmpty())
        }
}
