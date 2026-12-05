package com.example.imagefeed.details.data

import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class CacheControlTtlResolverTest {
    private val resolver = CacheControlTtlResolver()

    @Test
    fun resolveHandlesCacheControlAgeAndClampingRules() {
        assertEquals(120.seconds, resolver.resolve(headersOf()))
        assertEquals(
            120.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "no-cache")),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "NO-STORE")),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(
                headersOf(HttpHeaders.CacheControl, "max-age=180, no-cache"),
            ),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(
                headersOf(HttpHeaders.CacheControl, "no-store, max-age=200"),
            ),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=0")),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=-15")),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=invalid")),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "s-maxage=600")),
        )
        assertEquals(
            200.seconds,
            resolver.resolve(
                headersOf(HttpHeaders.CacheControl, "public, s-maxage=600, MAX-AGE=200"),
            ),
        )
        assertEquals(
            240.seconds,
            resolver.resolve(
                headersOf(HttpHeaders.CacheControl to listOf("public", "max-age=240")),
            ),
        )
        assertEquals(
            60.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=30")),
        )
        assertEquals(
            60.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=60")),
        )
        assertEquals(
            300.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=300")),
        )
        assertEquals(
            300.seconds,
            resolver.resolve(headersOf(HttpHeaders.CacheControl, "max-age=900")),
        )
        assertEquals(
            150.seconds,
            resolver.resolve(
                headersOf(
                    HttpHeaders.CacheControl to listOf("max-age=200"),
                    HttpHeaders.Age to listOf("50"),
                ),
            ),
        )
        assertEquals(
            60.seconds,
            resolver.resolve(
                headersOf(
                    HttpHeaders.CacheControl to listOf("max-age=100"),
                    HttpHeaders.Age to listOf("80"),
                ),
            ),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(
                headersOf(
                    HttpHeaders.CacheControl to listOf("max-age=100"),
                    HttpHeaders.Age to listOf("100"),
                ),
            ),
        )
        assertEquals(
            120.seconds,
            resolver.resolve(
                headersOf(
                    HttpHeaders.CacheControl to listOf("max-age=100"),
                    HttpHeaders.Age to listOf("150"),
                ),
            ),
        )
        assertEquals(
            180.seconds,
            resolver.resolve(
                headersOf(
                    HttpHeaders.CacheControl to listOf("max-age=180"),
                    HttpHeaders.Age to listOf("not-a-number"),
                ),
            ),
        )
        assertEquals(
            180.seconds,
            resolver.resolve(
                headersOf(
                    HttpHeaders.CacheControl to listOf("max-age=180"),
                    HttpHeaders.Age to listOf("-20"),
                ),
            ),
        )
        assertEquals(
            240.seconds,
            resolver.resolve(
                headersOf(HttpHeaders.CacheControl, "max-age=240, max-age=invalid"),
            ),
        )
        assertEquals(
            240.seconds,
            resolver.resolve(
                headersOf(HttpHeaders.CacheControl, "max-age=invalid, max-age=240"),
            ),
        )
    }

    @Test
    fun constructorRejectsInvalidDurationBounds() {
        assertFailsWith<IllegalArgumentException> {
            CacheControlTtlResolver(minTtl = Duration.ZERO)
        }
        assertFailsWith<IllegalArgumentException> {
            CacheControlTtlResolver(minTtl = 100.seconds, maxTtl = 50.seconds)
        }
        assertFailsWith<IllegalArgumentException> {
            CacheControlTtlResolver(defaultTtl = Duration.ZERO)
        }
    }
}
