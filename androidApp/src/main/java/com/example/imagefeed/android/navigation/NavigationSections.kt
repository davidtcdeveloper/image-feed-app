@file:OptIn(ExperimentalMaterial3AdaptiveApi::class)

package com.example.imagefeed.android.navigation

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.example.imagefeed.android.adaptive.ProvidePaneWidth
import com.example.imagefeed.android.designsystem.ProvideAppSharedTransition
import com.example.imagefeed.android.features.collections.CollectionDetailScreen
import com.example.imagefeed.android.features.collections.CollectionsFeedScreen
import com.example.imagefeed.android.features.details.PhotoDetailPlaceholder
import com.example.imagefeed.android.features.details.PhotoDetailsScreen
import com.example.imagefeed.android.features.favorites.FavoritesScreen
import com.example.imagefeed.android.features.feed.FeedScreen
import com.example.imagefeed.android.features.profile.UserProfileScreen
import com.example.imagefeed.android.features.search.SearchScreen
import com.example.imagefeed.di.MetroHelper
import com.example.imagefeed.model.PhotoCollection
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
                        androidx.compose.runtime.remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it == AppRoute.Feed }.map { }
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
                        androidx.compose.runtime.remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it == AppRoute.Collections }.map { }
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
    entry<AppRoute.CollectionDetails>(
        metadata = ListDetailSceneStrategy.detailPane(),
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
                    onBack = dropUnlessResumed { navigator.goBack() },
                    onPhotoClick =
                        dropUnlessResumedWithArg { photo ->
                            MetroHelper.seedPhotoPreview(photo)
                            navigator.navigate(AppRoute.PhotoDetails(photo.id))
                        },
                    onCollectionClick =
                        dropUnlessResumedWithArg { id ->
                            navigator.navigate(AppRoute.CollectionDetails(id))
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
                        androidx.compose.runtime.remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it == AppRoute.Favorites }.map { }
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
) {
    entry<AppRoute.Search>(
        metadata =
            ListDetailSceneStrategy.listPane(
                detailPlaceholder = { PhotoDetailPlaceholder() },
            ),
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
                    reselectEvents =
                        androidx.compose.runtime.remember(navigator.reselectEvents) {
                            navigator.reselectEvents.filter { it is AppRoute.Search }.map { }
                        },
                    onBack = dropUnlessResumed { navigator.goBack() },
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
                    onCollectionClick =
                        dropUnlessResumedWithArg { collection ->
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
        }
    }
}

fun EntryProviderScope<NavKey>.photoDetailsSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
) {
    entry<AppRoute.PhotoDetails>(
        metadata = ListDetailSceneStrategy.detailPane(),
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
                    onBack = dropUnlessResumed { navigator.goBack() },
                    onUserClick =
                        dropUnlessResumedWithArg { user ->
                            MetroHelper.seedUserPreview(user)
                            navigator.navigate(AppRoute.UserProfile(user.username))
                        },
                    onTagClick =
                        dropUnlessResumedWithArg { tag ->
                            navigator.navigate(AppRoute.Search(query = tag))
                        },
                )
            }
        }
    }
}

fun EntryProviderScope<NavKey>.userProfileSection(
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
) {
    entry<AppRoute.UserProfile>(
        metadata = ListDetailSceneStrategy.extraPane(),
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
                    onBack = dropUnlessResumed { navigator.goBack() },
                    onPhotoClick =
                        dropUnlessResumedWithArg { photo ->
                            MetroHelper.seedPhotoPreview(photo)
                            navigator.navigate(AppRoute.PhotoDetails(photo.id))
                        },
                    onCollectionClick =
                        dropUnlessResumedWithArg { collection ->
                            MetroHelper.seedCollectionPreview(collection)
                            navigator.navigate(AppRoute.CollectionDetails(collection.id))
                        },
                    onUserClick =
                        dropUnlessResumedWithArg { user ->
                            if (user.username != key.username) {
                                MetroHelper.seedUserPreview(user)
                                navigator.navigate(AppRoute.UserProfile(user.username))
                            }
                        },
                )
            }
        }
    }
}
