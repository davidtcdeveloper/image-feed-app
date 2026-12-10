package com.example.imagefeed.agent

import com.example.imagefeed.collections.data.CollectionsRepository
import com.example.imagefeed.collections.di.CollectionsModule
import com.example.imagefeed.core.agent.backpressure.BackpressureController
import com.example.imagefeed.core.agent.contract.AgentCapabilityRegistry
import com.example.imagefeed.core.database.FavoritesRepository
import com.example.imagefeed.core.database.di.DatabaseModule
import com.example.imagefeed.core.network.di.AppScope
import com.example.imagefeed.details.data.PhotoDetailsRepository
import com.example.imagefeed.details.di.PhotoDetailsModule
import com.example.imagefeed.di.AppModule
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.feed.di.FeedModule
import com.example.imagefeed.profile.data.ProfileRepository
import com.example.imagefeed.profile.di.ProfileModule
import com.example.imagefeed.search.data.SearchRepository
import com.example.imagefeed.search.di.SearchModule
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.Scope
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
@Scope
annotation class AgentScope

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
@Qualifier
annotation class CdnHttpClient

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
@BindingContainer
internal object AgentModule {
    @Provides
    @SingleIn(AgentScope::class)
    @CdnHttpClient
    fun provideCdnHttpClient(): HttpClient = HttpClient()

    @Provides
    fun provideBackpressureController(): BackpressureController = BackpressureController()

    @Provides
    @SingleIn(AgentScope::class)
    fun provideImageFetchPipeline(
        @CdnHttpClient cdnClientProvider: () -> HttpClient,
    ): ImageFetchPipeline = ImageFetchPipeline(cdnClientProvider = cdnClientProvider)

    @Suppress("LongParameterList")
    @Provides
    @SingleIn(AgentScope::class)
    fun provideAgentCapabilityRegistry(
        feedRepository: () -> FeedRepository,
        searchRepository: () -> SearchRepository,
        photoDetailsRepository: () -> PhotoDetailsRepository,
        collectionsRepository: () -> CollectionsRepository,
        profileRepository: () -> ProfileRepository,
        favoritesRepository: () -> FavoritesRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
    ): AgentCapabilityRegistry =
        AgentHandlers.buildRegistry(
            feedRepository = feedRepository,
            searchRepository = searchRepository,
            photoDetailsRepository = photoDetailsRepository,
            collectionsRepository = collectionsRepository,
            profileRepository = profileRepository,
            favoritesRepository = favoritesRepository,
            imageFetchPipeline = imageFetchPipeline,
        )
}

@OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)
@kotlin.native.HiddenFromObjC
@SingleIn(AgentScope::class)
@DependencyGraph(
    scope = AgentScope::class,
    additionalScopes = [AppScope::class],
    bindingContainers = [
        AgentModule::class,
        AppModule::class,
        DatabaseModule::class,
        PhotoDetailsModule::class,
        FeedModule::class,
        SearchModule::class,
        CollectionsModule::class,
        ProfileModule::class,
    ],
)
internal interface AgentGraph {
    val registry: AgentCapabilityRegistry
    val backpressureController: BackpressureController
}
