package com.example.imagefeed.presentation.feed

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.core.network.filterDistinctAgainst
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.feed.data.FeedRepository
import com.example.imagefeed.model.Photo
import com.example.imagefeed.presentation.mvi.MviViewModel
import com.example.imagefeed.presentation.mvi.PaginationState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Inject
class FeedViewModel(
    private val repository: FeedRepository,
    private val downloadTracker: PhotoDownloadTracker,
) : MviViewModel<FeedState, FeedIntent, FeedEffect>(FeedState()) {
    private var pageJob: Job? = null
    private var refreshJob: Job? = null
    private var topicsJob: Job? = null

    init {
        dispatch(FeedIntent.LoadTopics)
        dispatch(FeedIntent.LoadNextPage)
    }

    override fun dispatch(intent: FeedIntent) {
        when (intent) {
            is FeedIntent.LoadTopics -> loadTopics()
            is FeedIntent.SelectTopic -> selectTopic(intent.slug)
            is FeedIntent.LoadNextPage -> loadNextPage()
            is FeedIntent.Refresh -> refresh()
            is FeedIntent.TrackDownload -> trackDownload(intent.photo)
        }
    }

    private fun loadTopics() {
        if (topicsJob?.isActive == true) return
        updateState { it.copy(topics = TopicsState.Loading) }
        topicsJob =
            viewModelScope.launch {
                try {
                    val list = repository.getTopics(page = 1, perPage = TOPICS_PAGE_SIZE)
                    updateState { it.copy(topics = TopicsState.Loaded(list)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateState { it.copy(topics = TopicsState.Error(appError)) }
                    sendEffect(FeedEffect.ShowToast(appError))
                }
            }
    }

    private fun selectTopic(slug: String) {
        if (state.value.selectedTopicSlug == slug) return

        pageJob?.cancel()
        refreshJob?.cancel()
        updateState {
            it.copy(
                selectedTopicSlug = slug,
                feed = FeedContentState.Loading,
            )
        }
        loadInitialFeed(slug = slug, emitScrollToTop = false)
    }

    private fun refresh() {
        val current = state.value
        val slug = current.selectedTopicSlug
        when (val feed = current.feed) {
            is FeedContentState.Content -> refreshContent(slug = slug, content = feed)
            is FeedContentState.Error, FeedContentState.Empty -> loadInitialFeed(slug = slug, emitScrollToTop = true)
            FeedContentState.Loading -> {
                if (pageJob?.isActive != true && refreshJob?.isActive != true) {
                    loadInitialFeed(slug = slug, emitScrollToTop = true)
                }
            }
        }
    }

    private fun loadInitialFeed(
        slug: String,
        emitScrollToTop: Boolean,
    ) {
        pageJob?.cancel()
        refreshJob?.cancel()
        updateStateForSlug(slug) { it.copy(feed = FeedContentState.Loading) }

        pageJob =
            viewModelScope.launch {
                try {
                    val freshPhotos = fetchPhotos(slug = slug, page = 1)
                    val nextFeed = buildInitialFeedState(freshPhotos)
                    var shouldScroll = false
                    updateStateForSlug(slug) { current ->
                        shouldScroll = emitScrollToTop && nextFeed is FeedContentState.Content
                        current.copy(feed = nextFeed)
                    }
                    if (shouldScroll) sendEffect(FeedEffect.ScrollToTop)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    var emitted = false
                    updateStateForSlug(slug) { current ->
                        emitted = true
                        current.copy(feed = FeedContentState.Error(appError))
                    }
                    if (emitted) sendEffect(FeedEffect.ShowToast(appError))
                }
            }
    }

    private fun refreshContent(
        slug: String,
        content: FeedContentState.Content,
    ) {
        if (content.isRefreshing) return

        pageJob?.cancel()
        updateFeedContentIf(slug) { c ->
            c.copy(
                isRefreshing = true,
                pagination = if (c.pagination == PaginationState.Loading) PaginationState.Idle else c.pagination,
            )
        }

        refreshJob =
            viewModelScope.launch {
                try {
                    val freshPhotos = fetchPhotos(slug = slug, page = 1)
                    val nextFeed = buildInitialFeedState(freshPhotos)
                    var shouldScroll = false
                    updateStateForSlug(slug) { current ->
                        shouldScroll = nextFeed is FeedContentState.Content
                        current.copy(feed = nextFeed)
                    }
                    if (shouldScroll) sendEffect(FeedEffect.ScrollToTop)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    var emitted = false
                    updateFeedContentIf(slug) { c ->
                        emitted = true
                        c.copy(isRefreshing = false)
                    }
                    if (emitted) sendEffect(FeedEffect.ShowToast(appError))
                }
            }
    }

    private fun loadNextPage() {
        val current = state.value
        val slug = current.selectedTopicSlug
        when (val feed = current.feed) {
            FeedContentState.Loading -> {
                if (pageJob?.isActive != true && refreshJob?.isActive != true) {
                    loadInitialFeed(slug = slug, emitScrollToTop = false)
                }
            }
            is FeedContentState.Content -> loadNextContentPage(slug = slug, content = feed)
            FeedContentState.Empty, is FeedContentState.Error -> Unit
        }
    }

    private fun loadNextContentPage(
        slug: String,
        content: FeedContentState.Content,
    ) {
        if (content.isRefreshing || content.pagination != PaginationState.Idle) return

        updateFeedContentIf(slug) { c -> c.copy(pagination = PaginationState.Loading) }
        val nextPage = content.page + 1

        pageJob =
            viewModelScope.launch {
                try {
                    val newPhotos = fetchPhotos(slug = slug, page = nextPage)
                    updateFeedContentIf(slug) { c ->
                        val uniqueNew = newPhotos.filterDistinctAgainst(c.photos) { photo -> photo.id }
                        val endReached =
                            newPhotos.size < PAGE_SIZE ||
                                (newPhotos.isNotEmpty() && uniqueNew.isEmpty())
                        c.copy(
                            photos = c.photos + uniqueNew,
                            page = nextPage,
                            pagination = if (endReached) PaginationState.EndReached else PaginationState.Idle,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    var emitted = false
                    updateFeedContentIf(slug) { c ->
                        emitted = true
                        c.copy(pagination = PaginationState.Idle)
                    }
                    if (emitted) sendEffect(FeedEffect.ShowToast(appError))
                }
            }
    }

    private suspend fun fetchPhotos(
        slug: String,
        page: Int,
    ): List<Photo> =
        if (slug == EDITORIAL_SLUG) {
            repository.getPhotos(page = page, perPage = PAGE_SIZE)
        } else {
            repository.getTopicPhotos(slug, page = page, perPage = PAGE_SIZE)
        }

    private fun buildInitialFeedState(freshPhotos: List<Photo>): FeedContentState {
        val distinct = freshPhotos.distinctBy { photo -> photo.id }
        return if (distinct.isEmpty()) {
            FeedContentState.Empty
        } else {
            FeedContentState.Content(
                photos = distinct,
                page = 1,
                isRefreshing = false,
                pagination = if (freshPhotos.size < PAGE_SIZE) PaginationState.EndReached else PaginationState.Idle,
            )
        }
    }

    private inline fun updateStateForSlug(
        slug: String,
        crossinline transform: (FeedState) -> FeedState,
    ) {
        updateState { current ->
            if (current.selectedTopicSlug == slug) transform(current) else current
        }
    }

    private inline fun updateFeedContentIf(
        slug: String,
        crossinline transform: (FeedContentState.Content) -> FeedContentState.Content,
    ) {
        updateState { current ->
            if (current.selectedTopicSlug != slug) return@updateState current
            val content = current.feed as? FeedContentState.Content ?: return@updateState current
            current.copy(feed = transform(content))
        }
    }

    private fun trackDownload(photo: Photo) {
        viewModelScope.launch {
            downloadTracker.trackDownload(photo.links.downloadLocation)
        }
    }

    override fun teardown() {
        super.teardown()
        pageJob?.cancel()
        refreshJob?.cancel()
        topicsJob?.cancel()
    }

    private companion object {
        const val EDITORIAL_SLUG = "editorial"
        const val PAGE_SIZE = 15
        const val TOPICS_PAGE_SIZE = 25
    }
}
