package com.example.imagefeed.details.data

import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class CacheControlTtlResolver(
    private val minTtl: Duration = DEFAULT_MIN_TTL,
    private val maxTtl: Duration = DEFAULT_MAX_TTL,
    private val defaultTtl: Duration = DEFAULT_TTL,
) {
    init {
        require(minTtl > Duration.ZERO) { "minTtl must be positive, got $minTtl" }
        require(maxTtl >= minTtl) { "maxTtl ($maxTtl) must be >= minTtl ($minTtl)" }
        require(defaultTtl > Duration.ZERO) { "defaultTtl must be positive, got $defaultTtl" }
    }

    fun resolve(headers: Headers): Duration {
        val cacheControlValues = headers.getAll(HttpHeaders.CacheControl).orEmpty()
        if (cacheControlValues.isEmpty()) return defaultTtl

        var hasNoCacheOrStore = false
        var maxAgeSeconds: Long? = null

        for (headerValue in cacheControlValues) {
            for (rawToken in headerValue.split(',')) {
                val token = rawToken.trim()
                if (token.isEmpty()) continue
                val equalsIndex = token.indexOf('=')
                val name =
                    (if (equalsIndex >= 0) token.substring(0, equalsIndex) else token)
                        .trim()
                        .lowercase()
                if (name == "no-cache" || name == "no-store") {
                    hasNoCacheOrStore = true
                } else if (name == "max-age" && equalsIndex >= 0 && maxAgeSeconds == null) {
                    val rawValue = token.substring(equalsIndex + 1).trim().removeSurrounding("\"")
                    maxAgeSeconds = rawValue.toLongOrNull()?.takeIf { it >= 0L }
                }
            }
        }

        if (hasNoCacheOrStore) return defaultTtl
        val maxAge = maxAgeSeconds ?: return defaultTtl
        if (maxAge <= 0L) return defaultTtl

        val ageSeconds = headers[HttpHeaders.Age]?.trim()?.toLongOrNull()?.takeIf { it >= 0L } ?: 0L
        val remainingSeconds = maxAge - ageSeconds
        if (remainingSeconds <= 0L) return defaultTtl

        return remainingSeconds.seconds.coerceIn(minTtl, maxTtl)
    }

    companion object {
        val DEFAULT_MIN_TTL: Duration = 60.seconds
        val DEFAULT_MAX_TTL: Duration = 300.seconds
        val DEFAULT_TTL: Duration = 120.seconds
    }
}
