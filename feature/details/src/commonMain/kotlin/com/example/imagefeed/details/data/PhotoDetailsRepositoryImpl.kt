package com.example.imagefeed.details.data

import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.Photo

internal class PhotoDetailsRepositoryImpl(
    private val apiClient: PhotoDetailsApiClient,
    private val detailsCache: TtlLruCache<Photo>,
    private val statsCache: TtlLruCache<PhotoStats>,
) : PhotoDetailsRepository {
    override suspend fun getPhotoDetails(
        id: String,
        forceRefresh: Boolean,
    ): Photo = getOrFetch(id, forceRefresh, detailsCache, apiClient::getPhotoDetailsWithTtl)

    override suspend fun getPhotoStats(
        id: String,
        forceRefresh: Boolean,
    ): PhotoStats = getOrFetch(id, forceRefresh, statsCache, apiClient::getPhotoStatsWithTtl)

    private suspend inline fun <T> getOrFetch(
        id: String,
        forceRefresh: Boolean,
        cache: TtlLruCache<T>,
        fetch: suspend (String) -> CachedPayload<T>,
    ): T {
        if (!forceRefresh) {
            cache.get(id)?.let { return it }
        }
        val payload = fetch(id)
        cache.put(id, payload.value, payload.ttl)
        return payload.value
    }
}
