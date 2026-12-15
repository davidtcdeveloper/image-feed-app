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
import io.ktor.client.plugins.HttpTimeout

@Scope
internal annotation class AgentScope

@Qualifier
internal annotation class CdnHttpClient

@BindingContainer
internal object AgentModule {
    private const val CDN_CONNECT_TIMEOUT_MS: Long = 10_000L
    private const val CDN_SOCKET_TIMEOUT_MS: Long = 15_000L
    private const val CDN_REQUEST_TIMEOUT_MS: Long = 20_000L

    @Provides
    @SingleIn(AgentScope::class)
    @CdnHttpClient
    fun provideCdnHttpClient(): HttpClient =
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = CDN_CONNECT_TIMEOUT_MS
                socketTimeoutMillis = CDN_SOCKET_TIMEOUT_MS
                requestTimeoutMillis = CDN_REQUEST_TIMEOUT_MS
            }
        }

    @Provides
    @SingleIn(AgentScope::class)
    fun provideAgentConcurrencyCoordinator(): AgentConcurrencyCoordinator = AgentConcurrencyCoordinator()

    @Provides
    fun provideBackpressureController(coordinator: AgentConcurrencyCoordinator): BackpressureController =
        BackpressureController().also { controller ->
            coordinator.attachBackpressureController(controller)
        }

    @Provides
    @SingleIn(AgentScope::class)
    fun provideImageFetchPipeline(
        @CdnHttpClient cdnClientProvider: () -> HttpClient,
    ): ImageFetchPipeline = ImageFetchPipeline(cdnClientProvider = cdnClientProvider)

    @Provides
    @SingleIn(AgentScope::class)
    fun provideAgentUpstreamRepos(
        feed: () -> FeedRepository,
        search: () -> SearchRepository,
        details: () -> PhotoDetailsRepository,
        collections: () -> CollectionsRepository,
        profile: () -> ProfileRepository,
    ): AgentUpstreamRepos =
        AgentUpstreamRepos(
            feed = feed,
            search = search,
            details = details,
            collections = collections,
            profile = profile,
        )

    @Provides
    @SingleIn(AgentScope::class)
    fun provideAgentHandlerDeps(
        upstream: AgentUpstreamRepos,
        favorites: () -> FavoritesRepository,
        imageFetchPipeline: () -> ImageFetchPipeline,
        concurrencyCoordinator: AgentConcurrencyCoordinator,
    ): AgentHandlerDeps =
        AgentHandlerDeps(
            upstream = upstream,
            favorites = favorites,
            imageFetchPipeline = imageFetchPipeline,
            concurrencyCoordinator = concurrencyCoordinator,
        )

    @Provides
    @SingleIn(AgentScope::class)
    fun provideAgentCapabilityRegistry(deps: AgentHandlerDeps): AgentCapabilityRegistry =
        AgentHandlers.buildRegistry(
            deps = deps,
        )
}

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
    val imageFetchPipelineProvider: () -> ImageFetchPipeline
    val concurrencyCoordinator: AgentConcurrencyCoordinator
}
