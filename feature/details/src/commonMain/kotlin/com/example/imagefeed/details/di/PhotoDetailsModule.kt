package com.example.imagefeed.details.di

import com.example.imagefeed.core.network.di.AppScope
import com.example.imagefeed.details.data.CacheControlTtlResolver
import com.example.imagefeed.details.data.PhotoDetailsApiClient
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.details.data.PhotoDetailsRepositoryImpl
import com.example.imagefeed.details.data.TtlLruCache
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlin.time.TimeSource

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
@BindingContainer
object PhotoDetailsModule {
    @Provides
    @SingleIn(AppScope::class)
    fun providePhotoDetailsRepository(client: HttpClient): PhotoDetailsRepository {
        val timeSource = TimeSource.Monotonic
        return PhotoDetailsRepositoryImpl(
            apiClient =
                PhotoDetailsApiClient(
                    client = client,
                    ttlResolver = CacheControlTtlResolver(),
                ),
            detailsCache = TtlLruCache(timeSource = timeSource),
            statsCache = TtlLruCache(timeSource = timeSource),
        )
    }
}
