package com.example.imagefeed.details.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class PhotoDetailsRepositoryImplTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    @Test
    fun repositoryDelegatesToApiClient() =
        runTest {
            val photoJson =
                """
                {
                    "id": "photo-test",
                    "width": 100,
                    "height": 100,
                    "urls": {
                        "raw": "raw", "full": "full", "regular": "regular", "small": "small", "thumb": "thumb"
                    },
                    "links": {
                        "self": "self", "html": "html", "download": "download", "download_location": "location"
                    },
                    "user": {
                        "id": "u1", "username": "u1", "name": "User 1",
                        "profile_image": { "small": "s", "medium": "m", "large": "l" },
                        "links": { "self": "s", "html": "h", "photos": "p" }
                    }
                }
                """.trimIndent()

            val statsJson =
                """
                {
                    "id": "photo-test",
                    "downloads": { "total": 99 },
                    "views": { "total": 999 }
                }
                """.trimIndent()

            val mockEngine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/photos/photo-test" ->
                            respond(photoJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                        "/photos/photo-test/statistics" ->
                            respond(statsJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                        else ->
                            respond("Not found", HttpStatusCode.NotFound)
                    }
                }

            val repository = createRepository(mockEngine)

            val photo = repository.getPhotoDetails("photo-test")
            val stats = repository.getPhotoStats("photo-test")

            assertEquals("photo-test", photo.id)
            assertEquals(99, stats.downloads.total)
            assertEquals(999, stats.views.total)
        }

    @Test
    fun secondCallWithinTtlPerformsZeroNetworkCallsAndExpiresAfterTtlWithoutExtending() =
        runTest {
            var detailsCalls = 0
            var statsCalls = 0
            val mockEngine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/photos/photo-1" -> {
                            detailsCalls++
                            respond(
                                content = photoJson("photo-1", description = "v$detailsCalls"),
                                status = HttpStatusCode.OK,
                                headers =
                                    headersOf(
                                        HttpHeaders.ContentType to listOf("application/json"),
                                        HttpHeaders.CacheControl to listOf("max-age=120"),
                                    ),
                            )
                        }
                        "/photos/photo-1/statistics" -> {
                            statsCalls++
                            respond(
                                content = statsJson("photo-1", downloads = statsCalls * 10),
                                status = HttpStatusCode.OK,
                                headers =
                                    headersOf(
                                        HttpHeaders.ContentType to listOf("application/json"),
                                        HttpHeaders.CacheControl to listOf("max-age=90"),
                                    ),
                            )
                        }
                        else -> respond("Not found", HttpStatusCode.NotFound)
                    }
                }

            val timeSource = TestTimeSource()
            val repository = createRepository(mockEngine, timeSource)

            val firstDetails = repository.getPhotoDetails("photo-1")
            val firstStats = repository.getPhotoStats("photo-1")
            assertEquals("v1", firstDetails.description)
            assertEquals(10, firstStats.downloads.total)
            assertEquals(1, detailsCalls)
            assertEquals(1, statsCalls)

            // Hit within TTL (at +80s) -> zero network calls, does NOT extend TTL
            timeSource += 80.seconds
            assertEquals("v1", repository.getPhotoDetails("photo-1").description)
            assertEquals(10, repository.getPhotoStats("photo-1").downloads.total)
            assertEquals(1, detailsCalls)
            assertEquals(1, statsCalls)

            // Advance +15s (total +95s): stats (90s TTL) expired, details (120s TTL) still cached
            timeSource += 15.seconds
            assertEquals("v1", repository.getPhotoDetails("photo-1").description)
            assertEquals(20, repository.getPhotoStats("photo-1").downloads.total)
            assertEquals(1, detailsCalls)
            assertEquals(2, statsCalls)

            // Advance +30s (total +125s): details (120s TTL) expired despite hit at +80s and +95s
            timeSource += 30.seconds
            assertEquals("v2", repository.getPhotoDetails("photo-1").description)
            assertEquals(2, detailsCalls)
        }

    @Test
    fun accessOrderPromotionAndLruEvictionAt33rdEntry() =
        runTest {
            val detailsCalls = mutableMapOf<String, Int>()
            val statsCalls = mutableMapOf<String, Int>()
            val mockEngine =
                MockEngine { request ->
                    val path = request.url.encodedPath
                    if (path.endsWith("/statistics")) {
                        val id = path.removePrefix("/photos/").removeSuffix("/statistics")
                        statsCalls[id] = (statsCalls[id] ?: 0) + 1
                        respond(
                            content = statsJson(id, downloads = statsCalls[id] ?: 0),
                            status = HttpStatusCode.OK,
                            headers =
                                headersOf(
                                    HttpHeaders.ContentType to listOf("application/json"),
                                    HttpHeaders.CacheControl to listOf("max-age=300"),
                                ),
                        )
                    } else {
                        val id = path.removePrefix("/photos/")
                        detailsCalls[id] = (detailsCalls[id] ?: 0) + 1
                        respond(
                            content = photoJson(id),
                            status = HttpStatusCode.OK,
                            headers =
                                headersOf(
                                    HttpHeaders.ContentType to listOf("application/json"),
                                    HttpHeaders.CacheControl to listOf("max-age=300"),
                                ),
                        )
                    }
                }

            val timeSource = TestTimeSource()
            val repository = createRepository(mockEngine, timeSource)

            for (i in 1..32) {
                repository.getPhotoDetails("p-$i")
                repository.getPhotoStats("p-$i")
            }
            assertEquals(1, detailsCalls["p-1"])
            assertEquals(1, detailsCalls["p-2"])
            assertEquals(1, statsCalls["p-1"])
            assertEquals(1, statsCalls["p-2"])

            // Promote p-1 to MRU in both caches (0 network calls)
            repository.getPhotoDetails("p-1")
            repository.getPhotoStats("p-1")
            assertEquals(1, detailsCalls["p-1"])
            assertEquals(1, statsCalls["p-1"])

            // Insert 33rd unique key -> evicts eldest (p-2), keeps p-1
            repository.getPhotoDetails("p-33")
            repository.getPhotoStats("p-33")
            assertEquals(1, detailsCalls["p-33"])
            assertEquals(1, statsCalls["p-33"])

            // p-1 is still cached
            repository.getPhotoDetails("p-1")
            repository.getPhotoStats("p-1")
            assertEquals(1, detailsCalls["p-1"])
            assertEquals(1, statsCalls["p-1"])

            // p-2 was evicted -> re-fetches
            repository.getPhotoDetails("p-2")
            repository.getPhotoStats("p-2")
            assertEquals(2, detailsCalls["p-2"])
            assertEquals(2, statsCalls["p-2"])
        }

    @Test
    fun exceptionsAreNeverCachedAndForceRefreshBypassesAndOverwritesCache() =
        runTest {
            var shouldFail = true
            var detailsCalls = 0
            var statsCalls = 0

            val mockEngine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/photos/p-err" -> {
                            detailsCalls++
                            if (shouldFail) {
                                respond("Server Error", HttpStatusCode.InternalServerError)
                            } else {
                                respond(
                                    content = photoJson("p-err", description = "fresh-$detailsCalls"),
                                    status = HttpStatusCode.OK,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType to listOf("application/json"),
                                            HttpHeaders.CacheControl to listOf("max-age=300"),
                                        ),
                                )
                            }
                        }
                        "/photos/p-err/statistics" -> {
                            statsCalls++
                            if (shouldFail) {
                                respond("Server Error", HttpStatusCode.InternalServerError)
                            } else {
                                respond(
                                    content = statsJson("p-err", downloads = statsCalls * 100),
                                    status = HttpStatusCode.OK,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType to listOf("application/json"),
                                            HttpHeaders.CacheControl to listOf("max-age=300"),
                                        ),
                                )
                            }
                        }
                        else -> respond("Not found", HttpStatusCode.NotFound)
                    }
                }

            val timeSource = TestTimeSource()
            val repository = createRepository(mockEngine, timeSource)

            assertFailsWith<Exception> { repository.getPhotoDetails("p-err") }
            assertFailsWith<Exception> { repository.getPhotoStats("p-err") }
            assertEquals(1, detailsCalls)
            assertEquals(1, statsCalls)

            // Subsequent call after failure hits network (failures were not cached)
            shouldFail = false
            assertEquals("fresh-2", repository.getPhotoDetails("p-err").description)
            assertEquals(200, repository.getPhotoStats("p-err").downloads.total)
            assertEquals(2, detailsCalls)
            assertEquals(2, statsCalls)

            // Normal call within TTL hits cache
            assertEquals("fresh-2", repository.getPhotoDetails("p-err").description)
            assertEquals(200, repository.getPhotoStats("p-err").downloads.total)
            assertEquals(2, detailsCalls)
            assertEquals(2, statsCalls)

            // forceRefresh = true bypasses cache and overwrites cached entry
            assertEquals("fresh-3", repository.getPhotoDetails("p-err", forceRefresh = true).description)
            assertEquals(300, repository.getPhotoStats("p-err", forceRefresh = true).downloads.total)
            assertEquals(3, detailsCalls)
            assertEquals(3, statsCalls)

            // Subsequent normal call sees overwritten value without network call
            assertEquals("fresh-3", repository.getPhotoDetails("p-err").description)
            assertEquals(300, repository.getPhotoStats("p-err").downloads.total)
            assertEquals(3, detailsCalls)
            assertEquals(3, statsCalls)
        }

    @Test
    fun concurrentFetchesDoNotSerializeAcrossMutex() =
        runTest {
            val detailsStarted = CompletableDeferred<Unit>()
            val statsStarted = CompletableDeferred<Unit>()
            val releaseBoth = CompletableDeferred<Unit>()

            val mockEngine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/photos/p-concurrent" -> {
                            detailsStarted.complete(Unit)
                            releaseBoth.await()
                            respond(
                                content = photoJson("p-concurrent"),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }
                        "/photos/p-concurrent/statistics" -> {
                            statsStarted.complete(Unit)
                            releaseBoth.await()
                            respond(
                                content = statsJson("p-concurrent", downloads = 7),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }
                        else -> respond("Not found", HttpStatusCode.NotFound)
                    }
                }

            val repository = createRepository(mockEngine)

            coroutineScope {
                val detailsDeferred = async { repository.getPhotoDetails("p-concurrent") }
                val statsDeferred = async { repository.getPhotoStats("p-concurrent") }

                // Both requests must be in-flight simultaneously before either completes
                detailsStarted.await()
                statsStarted.await()
                releaseBoth.complete(Unit)

                assertEquals("p-concurrent", detailsDeferred.await().id)
                assertEquals(7, statsDeferred.await().downloads.total)
            }
        }

    private fun createRepository(
        mockEngine: MockEngine,
        timeSource: kotlin.time.TimeSource.WithComparableMarks = kotlin.time.TimeSource.Monotonic,
    ): PhotoDetailsRepositoryImpl =
        PhotoDetailsRepositoryImpl(
            apiClient = PhotoDetailsApiClient(createClient(mockEngine)),
            detailsCache = TtlLruCache(timeSource = timeSource),
            statsCache = TtlLruCache(timeSource = timeSource),
        )

    private fun createClient(mockEngine: MockEngine): HttpClient =
        HttpClient(mockEngine) {
            expectSuccess = true
            install(ContentNegotiation) {
                json(this@PhotoDetailsRepositoryImplTest.json)
            }
            HttpResponseValidator {
                validateResponse { response ->
                    if (response.status.value >= 400) {
                        error("HTTP ${response.status.value}")
                    }
                }
            }
        }

    private fun photoJson(
        id: String,
        description: String = "desc-$id",
    ): String =
        """
        {
            "id": "$id",
            "width": 100,
            "height": 100,
            "description": "$description",
            "urls": {
                "raw": "raw", "full": "full", "regular": "regular", "small": "small", "thumb": "thumb"
            },
            "links": {
                "self": "self", "html": "html", "download": "download", "download_location": "location"
            },
            "user": {
                "id": "u1", "username": "u1", "name": "User 1",
                "profile_image": { "small": "s", "medium": "m", "large": "l" },
                "links": { "self": "s", "html": "h", "photos": "p" }
            }
        }
        """.trimIndent()

    private fun statsJson(
        id: String,
        downloads: Int,
    ): String =
        """
        {
            "id": "$id",
            "downloads": { "total": $downloads },
            "views": { "total": 999 }
        }
        """.trimIndent()
}
