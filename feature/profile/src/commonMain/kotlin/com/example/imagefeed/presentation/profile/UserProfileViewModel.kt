package com.example.imagefeed.presentation.profile

import androidx.lifecycle.viewModelScope
import com.example.imagefeed.core.network.PhotoDownloadTracker
import com.example.imagefeed.core.network.filterDistinctAgainst
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.presentation.mvi.MviViewModel
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.profile.data.ProfileRepository
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@AssistedInject
class UserProfileViewModel(
    @Assisted private val username: String,
    private val repository: ProfileRepository,
    private val downloadTracker: PhotoDownloadTracker,
) : MviViewModel<UserProfileState, UserProfileIntent, UserProfileEffect>(UserProfileState.Loading) {
    @AssistedFactory
    interface Factory {
        fun create(username: String): UserProfileViewModel
    }

    private var profileJob: Job? = null
    private var contentJob: Job? = null
    private var statsJob: Job? = null

    init {
        dispatch(UserProfileIntent.LoadProfile)
    }

    override fun dispatch(intent: UserProfileIntent) {
        when (intent) {
            is UserProfileIntent.LoadProfile -> loadProfile(isRefresh = false)
            is UserProfileIntent.SelectTab -> selectTab(intent.tab)
            is UserProfileIntent.LoadNextPage -> loadNextPage()
            is UserProfileIntent.LoadNextPhotosPage -> loadPhotosTab(isLikes = false)
            is UserProfileIntent.LoadNextLikesPage -> loadPhotosTab(isLikes = true)
            is UserProfileIntent.LoadNextCollectionsPage -> loadNextCollectionsPage()
            is UserProfileIntent.Refresh -> refresh()
            is UserProfileIntent.TrackDownload -> trackDownload(intent.photo)
        }
    }

    private fun loadProfile(isRefresh: Boolean) {
        profileJob?.cancel()
        if (isRefresh) {
            contentJob?.cancel()
            statsJob?.cancel()
            updateStateIf<UserProfileState.Content> { it.copy(isRefreshing = true) }
        } else {
            updateState { UserProfileState.Loading }
        }

        profileJob =
            viewModelScope.launch {
                try {
                    val profile = repository.getUserProfile(username)
                    updateState { current ->
                        val activeTab = (current as? UserProfileState.Content)?.activeTab ?: ProfileTab.PORTFOLIO
                        UserProfileState.Content(
                            user = profile,
                            activeTab = activeTab,
                            isRefreshing = false,
                        )
                    }
                    loadActiveTabIfNeeded()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    if (isRefresh && state.value is UserProfileState.Content) {
                        updateStateIf<UserProfileState.Content> { it.copy(isRefreshing = false) }
                    } else {
                        updateState { UserProfileState.Error(appError) }
                    }
                    sendEffect(UserProfileEffect.ShowError(appError))
                }
            }
    }

    private fun selectTab(tab: ProfileTab) {
        val current = state.value as? UserProfileState.Content ?: return
        if (current.activeTab == tab) return

        contentJob?.cancel()
        statsJob?.cancel()

        updateStateIf<UserProfileState.Content> { content ->
            content.copy(
                activeTab = tab,
                portfolio =
                    if (content.activeTab == ProfileTab.PORTFOLIO) {
                        content.portfolio.onTabDeselected()
                    } else {
                        content.portfolio
                    },
                likes =
                    if (content.activeTab == ProfileTab.LIKES) {
                        content.likes.onTabDeselected()
                    } else {
                        content.likes
                    },
                collections =
                    if (content.activeTab == ProfileTab.COLLECTIONS) {
                        content.collections.onTabDeselected()
                    } else {
                        content.collections
                    },
                insights =
                    if (content.activeTab == ProfileTab.INSIGHTS && content.insights is ProfileInsightsState.Loading) {
                        ProfileInsightsState.Idle
                    } else {
                        content.insights
                    },
            )
        }

        loadActiveTabIfNeeded()
    }

    private fun loadActiveTabIfNeeded() {
        val content = state.value as? UserProfileState.Content ?: return
        when (content.activeTab) {
            ProfileTab.PORTFOLIO ->
                if (content.portfolio.needsInitialLoad()) {
                    loadPhotosTab(isLikes = false)
                }
            ProfileTab.LIKES ->
                if (content.likes.needsInitialLoad()) {
                    loadPhotosTab(isLikes = true)
                }
            ProfileTab.COLLECTIONS ->
                if (content.collections is ProfileCollectionsTabState.Idle ||
                    content.collections is ProfileCollectionsTabState.Error
                ) {
                    loadNextCollectionsPage()
                }
            ProfileTab.INSIGHTS ->
                if (content.insights is ProfileInsightsState.Idle ||
                    content.insights is ProfileInsightsState.Error
                ) {
                    loadStats()
                }
        }
    }

    private fun loadStats() {
        val content = state.value as? UserProfileState.Content ?: return
        if (content.insights is ProfileInsightsState.Loading ||
            content.insights is ProfileInsightsState.Loaded
        ) {
            return
        }

        statsJob?.cancel()
        updateStateIf<UserProfileState.Content> { it.copy(insights = ProfileInsightsState.Loading) }
        statsJob =
            viewModelScope.launch {
                try {
                    val userStats = repository.getUserStats(username)
                    updateStateIf<UserProfileState.Content> {
                        it.copy(insights = ProfileInsightsState.Loaded(userStats))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateStateIf<UserProfileState.Content> {
                        it.copy(insights = ProfileInsightsState.Error(appError))
                    }
                    sendEffect(UserProfileEffect.ShowError(appError))
                }
            }
    }

    private fun loadNextPage() {
        val content = state.value as? UserProfileState.Content ?: return
        when (content.activeTab) {
            ProfileTab.PORTFOLIO -> loadPhotosTab(isLikes = false)
            ProfileTab.LIKES -> loadPhotosTab(isLikes = true)
            ProfileTab.COLLECTIONS -> loadNextCollectionsPage()
            ProfileTab.INSIGHTS -> Unit
        }
    }

    private fun loadPhotosTab(isLikes: Boolean) {
        val content = state.value as? UserProfileState.Content ?: return
        val tabState = if (isLikes) content.likes else content.portfolio
        val nextPage = tabState.nextPageToLoad() ?: return

        contentJob?.cancel()
        setPhotosTabState(
            isLikes = isLikes,
            tabState =
                if (tabState is ProfilePhotosTabState.Loaded) {
                    tabState.copy(pagination = PaginationState.Loading)
                } else {
                    ProfilePhotosTabState.Loading
                },
        )

        contentJob =
            viewModelScope.launch {
                try {
                    val items =
                        if (isLikes) {
                            repository.getUserLikes(username, page = nextPage, perPage = PAGE_SIZE)
                        } else {
                            repository.getUserPhotos(username, page = nextPage, perPage = PAGE_SIZE)
                        }
                    updatePhotosTabOnSuccess(isLikes = isLikes, nextPage = nextPage, items = items)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updatePhotosTabOnError(isLikes = isLikes, nextPage = nextPage, error = appError)
                    sendEffect(UserProfileEffect.ShowError(appError))
                }
            }
    }

    private fun updatePhotosTabOnSuccess(
        isLikes: Boolean,
        nextPage: Int,
        items: List<Photo>,
    ) {
        updateStateIf<UserProfileState.Content> { content ->
            val currentTab = if (isLikes) content.likes else content.portfolio
            val nextTab =
                if (nextPage == 1) {
                    if (items.isEmpty()) {
                        ProfilePhotosTabState.Empty
                    } else {
                        ProfilePhotosTabState.Loaded(
                            photos = items.distinctBy { it.id },
                            page = 1,
                            pagination =
                                if (items.size < PAGE_SIZE) PaginationState.EndReached else PaginationState.Idle,
                        )
                    }
                } else if (currentTab is ProfilePhotosTabState.Loaded) {
                    val uniqueNew = items.filterDistinctAgainst(currentTab.photos) { it.id }
                    val reachedEnd =
                        items.size < PAGE_SIZE || (items.isNotEmpty() && uniqueNew.isEmpty())
                    currentTab.copy(
                        photos = currentTab.photos + uniqueNew,
                        page = nextPage,
                        pagination = if (reachedEnd) PaginationState.EndReached else PaginationState.Idle,
                    )
                } else {
                    currentTab
                }
            if (isLikes) content.copy(likes = nextTab) else content.copy(portfolio = nextTab)
        }
    }

    private fun updatePhotosTabOnError(
        isLikes: Boolean,
        nextPage: Int,
        error: com.example.imagefeed.model.AppError,
    ) {
        updateStateIf<UserProfileState.Content> { content ->
            val currentTab = if (isLikes) content.likes else content.portfolio
            val nextTab =
                if (nextPage == 1) {
                    ProfilePhotosTabState.Error(error)
                } else if (currentTab is ProfilePhotosTabState.Loaded) {
                    currentTab.copy(pagination = PaginationState.Idle)
                } else {
                    currentTab
                }
            if (isLikes) content.copy(likes = nextTab) else content.copy(portfolio = nextTab)
        }
    }

    private fun setPhotosTabState(
        isLikes: Boolean,
        tabState: ProfilePhotosTabState,
    ) {
        updateStateIf<UserProfileState.Content> { content ->
            if (isLikes) content.copy(likes = tabState) else content.copy(portfolio = tabState)
        }
    }

    private fun loadNextCollectionsPage() {
        val content = state.value as? UserProfileState.Content ?: return
        val tabState = content.collections
        val nextPage =
            when (tabState) {
                ProfileCollectionsTabState.Idle, is ProfileCollectionsTabState.Error -> 1
                is ProfileCollectionsTabState.Loaded ->
                    if (tabState.pagination == PaginationState.Idle) tabState.page + 1 else return
                ProfileCollectionsTabState.Loading, ProfileCollectionsTabState.Empty -> return
            }

        contentJob?.cancel()
        updateStateIf<UserProfileState.Content> { current ->
            current.copy(
                collections =
                    if (tabState is ProfileCollectionsTabState.Loaded) {
                        tabState.copy(pagination = PaginationState.Loading)
                    } else {
                        ProfileCollectionsTabState.Loading
                    },
            )
        }

        contentJob =
            viewModelScope.launch {
                try {
                    val items = repository.getUserCollections(username, page = nextPage, perPage = PAGE_SIZE)
                    updateStateIf<UserProfileState.Content> { current ->
                        val currentTab = current.collections
                        val nextTab =
                            if (nextPage == 1) {
                                if (items.isEmpty()) {
                                    ProfileCollectionsTabState.Empty
                                } else {
                                    ProfileCollectionsTabState.Loaded(
                                        collections = items.distinctBy { it.id },
                                        page = 1,
                                        pagination =
                                            if (items.size < PAGE_SIZE) {
                                                PaginationState.EndReached
                                            } else {
                                                PaginationState.Idle
                                            },
                                    )
                                }
                            } else if (currentTab is ProfileCollectionsTabState.Loaded) {
                                val uniqueNew = items.filterDistinctAgainst(currentTab.collections) { it.id }
                                val reachedEnd =
                                    items.size < PAGE_SIZE || (items.isNotEmpty() && uniqueNew.isEmpty())
                                currentTab.copy(
                                    collections = currentTab.collections + uniqueNew,
                                    page = nextPage,
                                    pagination =
                                        if (reachedEnd) PaginationState.EndReached else PaginationState.Idle,
                                )
                            } else {
                                currentTab
                            }
                        current.copy(collections = nextTab)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val appError = e.toAppError()
                    updateStateIf<UserProfileState.Content> { current ->
                        val currentTab = current.collections
                        val nextTab =
                            if (nextPage == 1) {
                                ProfileCollectionsTabState.Error(appError)
                            } else if (currentTab is ProfileCollectionsTabState.Loaded) {
                                currentTab.copy(pagination = PaginationState.Idle)
                            } else {
                                currentTab
                            }
                        current.copy(collections = nextTab)
                    }
                    sendEffect(UserProfileEffect.ShowError(appError))
                }
            }
    }

    private fun refresh() {
        loadProfile(isRefresh = state.value is UserProfileState.Content)
    }

    private fun trackDownload(photo: Photo) {
        viewModelScope.launch {
            downloadTracker.trackDownload(photo.links.downloadLocation)
        }
    }

    override fun teardown() {
        super.teardown()
        profileJob?.cancel()
        contentJob?.cancel()
        statsJob?.cancel()
    }

    private fun ProfilePhotosTabState.needsInitialLoad(): Boolean =
        this is ProfilePhotosTabState.Idle || this is ProfilePhotosTabState.Error

    private fun ProfilePhotosTabState.nextPageToLoad(): Int? =
        when (this) {
            ProfilePhotosTabState.Idle, is ProfilePhotosTabState.Error -> 1
            is ProfilePhotosTabState.Loaded ->
                if (pagination == PaginationState.Idle) page + 1 else null
            ProfilePhotosTabState.Loading, ProfilePhotosTabState.Empty -> null
        }

    private fun ProfilePhotosTabState.onTabDeselected(): ProfilePhotosTabState =
        when (this) {
            ProfilePhotosTabState.Loading -> ProfilePhotosTabState.Idle
            is ProfilePhotosTabState.Loaded ->
                if (photos.size > RETAINED_ITEM_LIMIT) {
                    ProfilePhotosTabState.Loaded(
                        photos = photos.take(RETAINED_ITEM_LIMIT),
                        page = 1,
                        pagination = PaginationState.Idle,
                    )
                } else {
                    copy(pagination = if (pagination == PaginationState.Loading) PaginationState.Idle else pagination)
                }
            else -> this
        }

    private fun ProfileCollectionsTabState.onTabDeselected(): ProfileCollectionsTabState =
        when (this) {
            ProfileCollectionsTabState.Loading -> ProfileCollectionsTabState.Idle
            is ProfileCollectionsTabState.Loaded ->
                if (collections.size > RETAINED_ITEM_LIMIT) {
                    ProfileCollectionsTabState.Loaded(
                        collections = collections.take(RETAINED_ITEM_LIMIT),
                        page = 1,
                        pagination = PaginationState.Idle,
                    )
                } else {
                    copy(pagination = if (pagination == PaginationState.Loading) PaginationState.Idle else pagination)
                }
            else -> this
        }

    private companion object {
        const val PAGE_SIZE = 15
        const val RETAINED_ITEM_LIMIT = 20
    }
}
