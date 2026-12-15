package com.example.imagefeed.widget

import com.example.imagefeed.widget.di.WidgetGraph
import dev.zacsweers.metro.createGraph

object WidgetMetroHelper {
    internal val graph: WidgetGraph by lazy {
        createGraph<WidgetGraph>()
    }

    @Suppress("unused") // Invoked by Android Glance worker & Apple WidgetKit extension
    suspend fun resolveDailyPhoto(
        localDateKey: String,
        cache: DailyPhotoCache = DailyPhotoCache.Empty,
        forceRefresh: Boolean = false,
    ): DailyPhotoResult =
        graph.dailyPhotoCoordinator.resolveDailyPhoto(
            localDateKey = localDateKey,
            cache = cache,
            forceRefresh = forceRefresh,
        )

    @Suppress("unused") // Invoked by Android Glance widget & Apple WidgetKit extension
    fun decodeCachedPhoto(cachedJson: String): DecodePhotoResult = decodePhotoJson(cachedJson)
}
