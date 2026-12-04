package com.example.imagefeed.android.preview

import com.example.imagefeed.presentation.collection.CollectionDetailState
import com.example.imagefeed.presentation.collections.CollectionsFeedState
import com.example.imagefeed.presentation.favorites.FavoritesState
import com.example.imagefeed.presentation.feed.FeedState
import com.example.imagefeed.presentation.profile.UserProfileState
import com.example.imagefeed.presentation.search.SearchState

object FeaturePreviewFixtures {
    val feedState =
        FeedState(
            photos = CorePreviewFixtures.samplePhotos,
            topics = CorePreviewFixtures.sampleTopics,
            selectedTopicSlug = "editorial",
            isLoading = false,
        )

    val favoritesState =
        FavoritesState(
            photos = CorePreviewFixtures.samplePhotos,
            isLoading = false,
        )

    val collectionDetailState =
        CollectionDetailState(
            collection = CorePreviewFixtures.sampleCollections.first(),
            photos = CorePreviewFixtures.samplePhotos,
            related = CorePreviewFixtures.sampleCollections.drop(1),
            hasReachedEnd = true,
        )

    val userProfileState =
        UserProfileState(
            user = CorePreviewFixtures.sampleUser1,
            portfolioPhotos = CorePreviewFixtures.samplePhotos,
            portfolioReachedEnd = true,
        )

    val collectionsFeedState =
        CollectionsFeedState(
            collections = CorePreviewFixtures.sampleCollections,
            isLoading = false,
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
