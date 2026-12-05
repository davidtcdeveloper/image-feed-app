package com.example.imagefeed.details.data

import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.Photo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlin.time.Duration

internal data class CachedPayload<T>(
    val value: T,
    val ttl: Duration,
)

internal class PhotoDetailsApiClient(
    private val client: HttpClient,
    private val ttlResolver: CacheControlTtlResolver = CacheControlTtlResolver(),
) {
    suspend fun getPhotoDetailsWithTtl(id: String): CachedPayload<Photo> {
        val response = client.get("photos/$id")
        val ttl = ttlResolver.resolve(response.headers)
        return CachedPayload(value = response.body(), ttl = ttl)
    }

    suspend fun getPhotoStatsWithTtl(id: String): CachedPayload<PhotoStats> {
        val response = client.get("photos/$id/statistics")
        val ttl = ttlResolver.resolve(response.headers)
        return CachedPayload(value = response.body(), ttl = ttl)
    }

    suspend fun getPhotoDetails(id: String): Photo = getPhotoDetailsWithTtl(id).value

    suspend fun getPhotoStats(id: String): PhotoStats = getPhotoStatsWithTtl(id).value
}
