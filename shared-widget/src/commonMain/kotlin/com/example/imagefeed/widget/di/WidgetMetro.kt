package com.example.imagefeed.widget.di

import com.example.imagefeed.core.network.KtorRandomPhotoApi
import com.example.imagefeed.core.network.RandomPhotoApi
import com.example.imagefeed.core.network.createUnsplashHttpClient
import com.example.imagefeed.widget.DailyPhotoCache
import com.example.imagefeed.widget.DailyPhotoCoordinator
import com.example.imagefeed.widget.DailyPhotoResult
import com.example.imagefeed.widget.DecodePhotoResult
import com.example.imagefeed.widget.decodePhotoJson
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Scope
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraph
import io.ktor.client.HttpClient
import kotlin.time.TimeSource

@Scope
@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
annotation class WidgetScope

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
@BindingContainer
internal object WidgetModule {
    @Provides
    @SingleIn(WidgetScope::class)
    fun provideHttpClient(): HttpClient = createUnsplashHttpClient()

    @Provides
    @SingleIn(WidgetScope::class)
    fun provideRandomPhotoApi(client: HttpClient): RandomPhotoApi = KtorRandomPhotoApi(client)

    @Provides
    @SingleIn(WidgetScope::class)
    fun provideTimeSource(): TimeSource.WithComparableMarks = TimeSource.Monotonic

    @Provides
    @SingleIn(WidgetScope::class)
    fun provideDailyPhotoCoordinator(
        randomPhotoApi: RandomPhotoApi,
        timeSource: TimeSource.WithComparableMarks,
    ): DailyPhotoCoordinator =
        DailyPhotoCoordinator(
            randomPhotoApi = randomPhotoApi,
            timeSource = timeSource,
        )
}

@SingleIn(WidgetScope::class)
@DependencyGraph(
    scope = WidgetScope::class,
    bindingContainers = [WidgetModule::class],
)
internal interface WidgetGraph {
    val dailyPhotoCoordinator: DailyPhotoCoordinator
}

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
