package com.example.imagefeed.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RandomPhotoApiTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    private val samplePhotoJson =
        """
        {
            "id": "rand-p1",
            "width": 1200,
            "height": 800,
            "urls": {
                "raw": "https://images.unsplash.com/photo-1?ixid=abc",
                "full": "full",
                "regular": "regular",
                "small": "small",
                "thumb": "thumb"
            },
            "links": {
                "self": "self",
                "html": "html",
                "download": "download",
                "download_location": "dl"
            },
            "user": {
                "id": "u1",
                "username": "randuser",
                "name": "Random User",
                "profile_image": { "small": "s", "medium": "m", "large": "l" },
                "links": { "self": "s", "html": "h", "photos": "p" }
            }
        }
        """.trimIndent()

    @Test
    fun getRandomPhotosSendsQueryParametersAndParsesList() =
        runTest {
            val mockEngine =
                MockEngine { request ->
                    assertEquals("/photos/random", request.url.encodedPath)
                    assertEquals("portrait", request.url.parameters["orientation"])
                    assertEquals("mountains", request.url.parameters["query"])
                    assertEquals("1", request.url.parameters["count"])
                    respond(
                        content = "[$samplePhotoJson]",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            val client = HttpClient(mockEngine) { install(ContentNegotiation) { json(this@RandomPhotoApiTest.json) } }
            val api = KtorRandomPhotoApi(client)

            val photos = api.getRandomPhotos(orientation = "portrait", query = "mountains", count = 1)
            assertEquals(1, photos.size)
            assertEquals("rand-p1", photos[0].id)
            assertEquals("Random User", photos[0].user.name)
        }

    @Test
    fun getRandomPhotosOmitsNullParameters() =
        runTest {
            val mockEngine =
                MockEngine { request ->
                    assertEquals("/photos/random", request.url.encodedPath)
                    assertNull(request.url.parameters["orientation"])
                    assertNull(request.url.parameters["query"])
                    assertEquals("1", request.url.parameters["count"])
                    respond(
                        content = "[$samplePhotoJson]",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            val client = HttpClient(mockEngine) { install(ContentNegotiation) { json(this@RandomPhotoApiTest.json) } }
            val api = KtorRandomPhotoApi(client)

            val photos = api.getRandomPhotos(count = 1)
            assertEquals(1, photos.size)
            assertEquals("rand-p1", photos[0].id)
        }
}
