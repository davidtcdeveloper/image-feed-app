package com.example.imagefeed.android.preview

import com.example.imagefeed.presentation.collection.CollectionDetailState
import com.example.imagefeed.presentation.collection.CollectionHeaderState
import com.example.imagefeed.presentation.collection.CollectionPhotosState
import com.example.imagefeed.presentation.collections.CollectionsFeedState
import com.example.imagefeed.presentation.favorites.FavoritesState
import com.example.imagefeed.presentation.feed.FeedContentState
import com.example.imagefeed.presentation.feed.FeedState
import com.example.imagefeed.presentation.feed.TopicsState
import com.example.imagefeed.presentation.mvi.PaginationState
import com.example.imagefeed.presentation.profile.ProfilePhotosTabState
import com.example.imagefeed.presentation.profile.UserProfileState
import com.example.imagefeed.presentation.search.CollectionSearchTabState
import com.example.imagefeed.presentation.search.PhotoSearchTabState
import com.example.imagefeed.presentation.search.SearchState
import com.example.imagefeed.presentation.search.UserSearchTabState

object FeaturePreviewFixtures {
    val feedState =
        FeedState(
            selectedTopicSlug = "editorial",
            topics = TopicsState.Loaded(CorePreviewFixtures.sampleTopics),
            feed = FeedContentState.Content(photos = CorePreviewFixtures.samplePhotos, page = 1),
        )

    val favoritesState =
        FavoritesState.Content(
            photos = CorePreviewFixtures.samplePhotos,
        )

    val collectionDetailState =
        CollectionDetailState(
            header =
                CollectionHeaderState.Loaded(
                    collection = CorePreviewFixtures.sampleCollections.first(),
                    related = CorePreviewFixtures.sampleCollections.drop(1),
                ),
            photos =
                CollectionPhotosState.Content(
                    photos = CorePreviewFixtures.samplePhotos,
                    page = 1,
                    pagination = PaginationState.EndReached,
                ),
        )

    val userProfileState =
        UserProfileState.Content(
            user = CorePreviewFixtures.sampleUser1,
            portfolio =
                ProfilePhotosTabState.Loaded(
                    photos = CorePreviewFixtures.samplePhotos,
                    page = 1,
                    pagination = PaginationState.EndReached,
                ),
        )

    val collectionsFeedState =
        CollectionsFeedState.Content(
            collections = CorePreviewFixtures.sampleCollections,
            page = 1,
        )

    val searchDiscoveryState =
        SearchState(
            query = "",
            searchHistory = listOf("alpine mist", "minimalist architecture"),
        )

    val searchResultsState =
        SearchState(
            query = "alpine",
            photos = PhotoSearchTabState.Content(photos = CorePreviewFixtures.samplePhotos),
            collections = CollectionSearchTabState.Content(collections = CorePreviewFixtures.sampleCollectionSummaries),
            users = UserSearchTabState.Content(users = listOf(CorePreviewFixtures.sampleUser1, CorePreviewFixtures.sampleUser2)),
        )
}
