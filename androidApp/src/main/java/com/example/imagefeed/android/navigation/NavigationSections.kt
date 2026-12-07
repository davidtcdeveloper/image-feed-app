@file:OptIn(ExperimentalMaterial3AdaptiveApi::class)
@file:Suppress("TooManyFunctions")

package com.example.imagefeed.android.navigation

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.example.imagefeed.android.adaptive.ProvidePaneWidth
import com.example.imagefeed.android.buildDetachPhotoIntent
import com.example.imagefeed.android.designsystem.ProvideAppSharedTransition
import com.example.imagefeed.android.features.collections.CollectionDetailScreen
import com.example.imagefeed.android.features.collections.CollectionsFeedScreen
import com.example.imagefeed.android.features.details.PhotoDetailPlaceholder
import com.example.imagefeed.android.features.details.PhotoDetailsScreen
import com.example.imagefeed.android.features.favorites.FavoritesScreen
import com.example.imagefeed.android.features.feed.FeedScreen
import com.example.imagefeed.android.features.profile.UserProfileScreen
import com.example.imagefeed.android.features.search.SearchCallbacks
import com.example.imagefeed.android.features.search.SearchFocusConfig
import com.example.imagefeed.android.features.search.SearchScreen
import com.example.imagefeed.di.MetroHelper
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.User
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

@Composable
fun <T> dropUnlessResumedWithArg(block: (T) -> Unit): (T) -> Unit {
    val lifecycleOwner = LocalLifecycleOwner.current
    return { value ->
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            block(value)
        }
    }
}

fun EntryProviderScope<NavKey>.feedSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
    onRandomClick: () -> Unit,
) {
    entry<AppRoute.Feed>(
        metadata =
            ListDetailSceneStrategy.listPane(
                detailPlaceholder = { PhotoDetailPlaceholder() },
            ),
    ) {
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                FeedScreen(
                    viewModel =
                        viewModel(key = "feed") {
                            MetroHelper.getFeedViewModel()
                        },
                    reselectEvents =
                        remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it == AppRoute.Feed }.map { }
                        },
                    refreshEvents =
                        remember(navigator.refreshEvents) {
                            navigator.refreshEvents.filter { it == AppRoute.Feed }.map { }
                        },
                    onPhotoClick =
                        dropUnlessResumedWithArg { photo ->
                            MetroHelper.seedPhotoPreview(photo)
                            navigator.navigate(AppRoute.PhotoDetails(photo.id))
                        },
                    onUserClick =
                        dropUnlessResumedWithArg { user ->
                            MetroHelper.seedUserPreview(user)
                            navigator.navigate(AppRoute.UserProfile(user.username))
                        },
                    onRandomClick = onRandomClick,
                )
            }
        }
    }
}

fun EntryProviderScope<NavKey>.collectionsSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
) {
    entry<AppRoute.Collections>(
        metadata =
            ListDetailSceneStrategy.listPane(
                detailPlaceholder = { PhotoDetailPlaceholder() },
            ),
    ) {
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                CollectionsFeedScreen(
                    viewModel =
                        viewModel(key = "collections") {
                            MetroHelper.getCollectionsFeedViewModel()
                        },
                    reselectEvents =
                        remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it == AppRoute.Collections }.map { }
                        },
                    refreshEvents =
                        remember(navigator.refreshEvents) {
                            navigator.refreshEvents.filter { it == AppRoute.Collections }.map { }
                        },
                    onCollectionClick =
                        dropUnlessResumedWithArg { collection ->
                            MetroHelper.seedCollectionPreview(collection)
                            navigator.navigate(AppRoute.CollectionDetails(collection.id))
                        },
                    onSearchClick =
                        dropUnlessResumed {
                            navigator.navigate(AppRoute.Search())
                        },
                    onUserClick =
                        dropUnlessResumedWithArg { user ->
                            MetroHelper.seedUserPreview(user)
                            navigator.navigate(AppRoute.UserProfile(user.username))
                        },
                )
            }
        }
    }
    collectionDetailsEntry(
        sharedTransitionScope = sharedTransitionScope,
        metadata = ListDetailSceneStrategy.detailPane(),
        onBack = { navigator.goBack() },
        onPhotoClick = { photo ->
            MetroHelper.seedPhotoPreview(photo)
            navigator.navigate(AppRoute.PhotoDetails(photo.id))
        },
        onCollectionClick = { id ->
            navigator.navigate(AppRoute.CollectionDetails(id))
        },
        onUserClick = { user ->
            MetroHelper.seedUserPreview(user)
            navigator.navigate(AppRoute.UserProfile(user.username))
        },
    )
}

@Suppress("LongParameterList")
fun EntryProviderScope<NavKey>.collectionDetailsEntry(
    sharedTransitionScope: SharedTransitionScope,
    metadata: Map<String, Any> = emptyMap(),
    onBack: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onCollectionClick: (String) -> Unit,
    onUserClick: (User) -> Unit,
) {
    entry<AppRoute.CollectionDetails>(
        metadata = metadata,
    ) { key ->
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                CollectionDetailScreen(
                    viewModel =
                        viewModel(key = "collection_${key.collectionId}") {
                            MetroHelper.getCollectionDetailViewModel(key.collectionId)
                        },
                    onBack = dropUnlessResumed { onBack() },
                    onPhotoClick = dropUnlessResumedWithArg(onPhotoClick),
                    onCollectionClick = dropUnlessResumedWithArg(onCollectionClick),
                    onUserClick = dropUnlessResumedWithArg(onUserClick),
                )
            }
        }
    }
}

fun EntryProviderScope<NavKey>.favoritesSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
) {
    entry<AppRoute.Favorites>(
        metadata =
            ListDetailSceneStrategy.listPane(
                detailPlaceholder = { PhotoDetailPlaceholder() },
            ),
    ) {
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                FavoritesScreen(
                    viewModel =
                        viewModel(key = "favorites") {
                            MetroHelper.getFavoritesViewModel()
                        },
                    reselectEvents =
                        remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it == AppRoute.Favorites }.map { }
                        },
                    refreshEvents =
                        remember(navigator.refreshEvents) {
                            navigator.refreshEvents.filter { it == AppRoute.Favorites }.map { }
                        },
                    onPhotoClick =
                        dropUnlessResumedWithArg { photo ->
                            MetroHelper.seedPhotoPreview(photo)
                            navigator.navigate(AppRoute.PhotoDetails(photo.id))
                        },
                    onUserClick =
                        dropUnlessResumedWithArg { user ->
                            MetroHelper.seedUserPreview(user)
                            navigator.navigate(AppRoute.UserProfile(user.username))
                        },
                )
            }
        }
    }
}

fun EntryProviderScope<NavKey>.searchSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
    focusConfig: SearchFocusConfig = SearchFocusConfig(),
) {
    searchEntry(
        sharedTransitionScope = sharedTransitionScope,
        metadata =
            ListDetailSceneStrategy.listPane(
                detailPlaceholder = { PhotoDetailPlaceholder() },
            ),
        reselectEvents = navigator.reselectEvents.filter { it is AppRoute.Search }.map { },
        refreshRouteEvents = navigator.refreshEvents,
        focusConfig = focusConfig,
        onBack = { navigator.goBack() },
        onPhotoClick = { photo ->
            MetroHelper.seedPhotoPreview(photo)
            navigator.navigate(AppRoute.PhotoDetails(photo.id))
        },
        onUserClick = { user ->
            MetroHelper.seedUserPreview(user)
            navigator.navigate(AppRoute.UserProfile(user.username))
        },
        onCollectionClick = { collection ->
            MetroHelper.seedCollectionPreview(
                PhotoCollection(
                    id = collection.id,
                    title = collection.title,
                    description = collection.description,
                    totalPhotos = collection.totalPhotos,
                    coverPhoto = collection.coverPhoto,
                    user = collection.user,
                    links = collection.links,
                ),
            )
            navigator.navigate(AppRoute.CollectionDetails(collection.id))
        },
    )
}

@Suppress("LongParameterList")
fun EntryProviderScope<NavKey>.searchEntry(
    sharedTransitionScope: SharedTransitionScope,
    metadata: Map<String, Any> = emptyMap(),
    reselectEvents: Flow<Unit>? = null,
    refreshRouteEvents: Flow<NavKey> = emptyFlow(),
    focusConfig: SearchFocusConfig = SearchFocusConfig(),
    onBack: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onUserClick: (User) -> Unit,
    onCollectionClick: (CollectionSummary) -> Unit,
) {
    entry<AppRoute.Search>(
        metadata = metadata,
    ) { key ->
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                SearchScreen(
                    initialQuery = key.query,
                    viewModel =
                        viewModel(key = if (key.query.isEmpty()) "search_root" else "search_tag_${key.query}") {
                            MetroHelper.getUnifiedSearchViewModel()
                        },
                    reselectEvents = reselectEvents,
                    refreshEvents =
                        remember(refreshRouteEvents, key) {
                            refreshRouteEvents.filter { it == key }.map { }
                        },
                    focusConfig = focusConfig,
                    callbacks =
                        SearchCallbacks(
                            onBack = dropUnlessResumed { onBack() },
                            onPhotoClick = dropUnlessResumedWithArg(onPhotoClick),
                            onUserClick = dropUnlessResumedWithArg(onUserClick),
                            onCollectionClick = dropUnlessResumedWithArg(onCollectionClick),
                        ),
                )
            }
        }
    }
}

fun EntryProviderScope<NavKey>.photoDetailsSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
) {
    photoDetailsEntry(
        sharedTransitionScope = sharedTransitionScope,
        metadata = ListDetailSceneStrategy.detailPane(),
        isInDetachedWindow = false,
        onBack = { navigator.goBack() },
        onUserClick = { user ->
            MetroHelper.seedUserPreview(user)
            navigator.navigate(AppRoute.UserProfile(user.username))
        },
        onTagClick = { tag ->
            navigator.navigate(AppRoute.Search(query = tag))
        },
        onDetachFactory = {
            val context = LocalContext.current
            dropUnlessResumedWithArg { photo ->
                MetroHelper.seedPhotoPreview(photo)
                context.startActivity(buildDetachPhotoIntent(context, photo.id))
                navigator.goBack()
            }
        },
    )
}

@Suppress("LongParameterList")
fun EntryProviderScope<NavKey>.photoDetailsEntry(
    sharedTransitionScope: SharedTransitionScope,
    metadata: Map<String, Any> = emptyMap(),
    isInDetachedWindow: Boolean = false,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
    onTagClick: (String) -> Unit,
    onDetachFactory: (@Composable () -> (Photo) -> Unit)? = null,
) {
    entry<AppRoute.PhotoDetails>(
        metadata = metadata,
    ) { key ->
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                PhotoDetailsScreen(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                    viewModel =
                        viewModel(key = "photo_${key.photoId}") {
                            MetroHelper.getPhotoDetailsViewModel(key.photoId)
                        },
                    onBack = dropUnlessResumed { onBack() },
                    onUserClick = dropUnlessResumedWithArg(onUserClick),
                    onTagClick = dropUnlessResumedWithArg(onTagClick),
                    isInDetachedWindow = isInDetachedWindow,
                    onDetach = onDetachFactory?.invoke(),
                )
            }
        }
    }
}

fun EntryProviderScope<NavKey>.userProfileSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
) {
    userProfileEntry(
        sharedTransitionScope = sharedTransitionScope,
        metadata = ListDetailSceneStrategy.extraPane(),
        onBack = { navigator.goBack() },
        onPhotoClick = { photo ->
            MetroHelper.seedPhotoPreview(photo)
            navigator.navigate(AppRoute.PhotoDetails(photo.id))
        },
        onCollectionClick = { collection ->
            MetroHelper.seedCollectionPreview(collection)
            navigator.navigate(AppRoute.CollectionDetails(collection.id))
        },
        onUserClick = { user ->
            MetroHelper.seedUserPreview(user)
            navigator.navigate(AppRoute.UserProfile(user.username))
        },
    )
}

@Suppress("LongParameterList")
fun EntryProviderScope<NavKey>.userProfileEntry(
    sharedTransitionScope: SharedTransitionScope,
    metadata: Map<String, Any> = emptyMap(),
    onBack: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onCollectionClick: (PhotoCollection) -> Unit,
    onUserClick: (User) -> Unit,
) {
    entry<AppRoute.UserProfile>(
        metadata = metadata,
    ) { key ->
        ProvideAppSharedTransition(
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = LocalNavAnimatedContentScope.current,
        ) {
            ProvidePaneWidth {
                UserProfileScreen(
                    viewModel =
                        viewModel(key = "user_${key.username}") {
                            MetroHelper.getUserProfileViewModel(key.username)
                        },
                    onBack = dropUnlessResumed { onBack() },
                    onPhotoClick = dropUnlessResumedWithArg(onPhotoClick),
                    onCollectionClick = dropUnlessResumedWithArg(onCollectionClick),
                    onUserClick =
                        dropUnlessResumedWithArg { user ->
                            if (user.username != key.username) {
                                onUserClick(user)
                            }
                        },
                )
            }
        }
    }
}
