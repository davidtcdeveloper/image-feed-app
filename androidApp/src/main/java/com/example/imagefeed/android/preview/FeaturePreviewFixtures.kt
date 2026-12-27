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
import com.example.imagefeed.presentation.profile.UserProfileState
import com.example.imagefeed.presentation.search.SearchState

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
        UserProfileState(
            user = CorePreviewFixtures.sampleUser1,
            portfolioPhotos = CorePreviewFixtures.samplePhotos,
            portfolioReachedEnd = true,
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
            photos = CorePreviewFixtures.samplePhotos,
            collections = CorePreviewFixtures.sampleCollectionSummaries,
            users = listOf(CorePreviewFixtures.sampleUser1, CorePreviewFixtures.sampleUser2),
            isLoading = false,
        )
}
