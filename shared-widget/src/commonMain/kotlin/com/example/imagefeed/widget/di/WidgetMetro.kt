package com.example.imagefeed.widget.di

import com.example.imagefeed.core.network.KtorRandomPhotoApi
import com.example.imagefeed.core.network.RandomPhotoApi
import com.example.imagefeed.core.network.createUnsplashHttpClient
import com.example.imagefeed.widget.DailyPhotoCoordinator
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Scope
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlin.time.TimeSource

@Scope
internal annotation class WidgetScope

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
