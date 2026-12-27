package com.example.imagefeed.android.features.collections

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.imagefeed.android.R
import com.example.imagefeed.android.adaptive.calculateGridColumns
import com.example.imagefeed.android.adaptive.calculatePhotoItemWidthPx
import com.example.imagefeed.android.components.ErrorView
import com.example.imagefeed.android.components.PhotoCard
import com.example.imagefeed.android.designsystem.LocalAppSharedTransition
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.designsystem.SatinHeaderScaffold
import com.example.imagefeed.android.preview.FeaturePreviewFixtures
import com.example.imagefeed.android.theme.ExpressiveLoadingIndicator
import com.example.imagefeed.android.theme.ExpressiveWavyProgressIndicator
import com.example.imagefeed.android.util.bounceClick
import com.example.imagefeed.android.util.localizedMessage
import com.example.imagefeed.android.util.rememberBlurHashPlaceholder
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.collection.CollectionDetailEffect
import com.example.imagefeed.presentation.collection.CollectionDetailIntent
import com.example.imagefeed.presentation.collection.CollectionDetailState
import com.example.imagefeed.presentation.collection.CollectionDetailViewModel
import com.example.imagefeed.presentation.collection.CollectionHeaderState
import com.example.imagefeed.presentation.collection.CollectionPhotosState
import com.example.imagefeed.presentation.mvi.PaginationState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import com.example.imagefeed.android.core.ui.R as CoreUiR

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CollectionDetailScreen(
    viewModel: CollectionDetailViewModel,
    onBack: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onCollectionClick: (String) -> Unit,
    onUserClick: (User) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is CollectionDetailEffect.NavigateBack -> onBack()
                is CollectionDetailEffect.ShowError -> Unit
            }
        }
    }

    val gridState = rememberLazyStaggeredGridState()

    // Determine when to trigger infinite pre-fetching
    val canLoadMore by rememberUpdatedState(
        (state.photos as? CollectionPhotosState.Content)?.let {
            !state.isRefreshing && it.pagination == PaginationState.Idle
        } == true,
    )

    LaunchedEffect(gridState) {
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 5
        }.distinctUntilChanged()
            .filter { shouldLoad -> shouldLoad && canLoadMore }
            .collect {
                viewModel.dispatch(CollectionDetailIntent.LoadNextPage)
            }
    }

    CollectionDetailScreenContent(
        state = state,
        gridState = gridState,
        onBack = onBack,
        onPhotoClick = onPhotoClick,
        onCollectionClick = onCollectionClick,
        onUserClick = onUserClick,
        onRetryHeader = { viewModel.dispatch(CollectionDetailIntent.LoadCollection) },
        onRetryPhotos = { viewModel.dispatch(CollectionDetailIntent.Refresh) },
    )
}

@Composable
fun CollectionDetailScreenContent(
    state: CollectionDetailState,
    onBack: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onCollectionClick: (String) -> Unit,
    onUserClick: (User) -> Unit = {},
    onRetryHeader: () -> Unit = {},
    onRetryPhotos: () -> Unit = {},
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
) {
    val loadedHeader = state.header as? CollectionHeaderState.Loaded
    // Scroll-linked header feathering: 0f at rest, 1f once the cover has scrolled away (read in draw/layer phases only).
    val collapseProgress: () -> Float = {
        if (gridState.firstVisibleItemIndex > 0) {
            1f
        } else {
            (gridState.firstVisibleItemScrollOffset / COLLAPSE_DISTANCE_PX).coerceIn(0f, 1f)
        }
    }
    val showCollapsedTitle =
        remember {
            derivedStateOf {
                gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > COLLAPSE_DISTANCE_PX / 2
            }
        }

    SatinHeaderScaffold(
        topBar = {
            val headerSurface = MaterialTheme.colorScheme.surface
            CenterAlignedTopAppBar(
                modifier =
                    Modifier.drawBehind {
                        drawRect(headerSurface, alpha = collapseProgress() * COLLAPSED_SURFACE_ALPHA)
                    },
                title = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer { alpha = collapseProgress() },
                    ) {
                        Text(
                            text = loadedHeader?.collection?.title ?: stringResource(R.string.collection_detail_title_fallback),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 200.dp),
                        )
                        loadedHeader?.collection?.let {
                            Text(
                                text = pluralStringResource(CoreUiR.plurals.collections_photos_count, it.totalPhotos, it.totalPhotos),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor =
                            if (showCollapsedTitle.value || state.header is CollectionHeaderState.Error) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                Color.White
                            },
                    ),
            )
        },
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(bottom = paddingValues.calculateBottomPadding()), // cover header draws edge-to-edge behind the Satin bar
        ) {
            if (state.header is CollectionHeaderState.Loading && state.photos is CollectionPhotosState.Loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingIndicator()
                }
            } else {
                val itemWidthPx = calculatePhotoItemWidthPx()
                // UI-element transition state: gates Modifier.sharedElement so idle lazy items avoid tracking overhead during flings.
                // Does not represent business selection; ViewModel remains the SSOT for collection detail data.
                var selectedPhotoId by rememberSaveable { mutableStateOf<String?>(null) }

                LazyVerticalStaggeredGrid(
                    columns = calculateGridColumns(),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                ) {
                    when (val header = state.header) {
                        is CollectionHeaderState.Loading -> {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "header_loading") {
                                CollectionHeaderLoadingPlaceholder()
                            }
                        }
                        is CollectionHeaderState.Loaded -> {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "header") {
                                CollectionDetailHeader(
                                    collection = header.collection,
                                    onUserClick = onUserClick,
                                )
                            }
                            if (header.related.isNotEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, contentType = "related_carousel") {
                                    RelatedCollectionsCarousel(
                                        related = header.related,
                                        onCollectionClick = onCollectionClick,
                                    )
                                }
                            }
                        }
                        is CollectionHeaderState.Error -> {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "header_error") {
                                CollectionHeaderErrorBanner(
                                    errorMessage = header.error.localizedMessage(),
                                    topPadding = paddingValues.calculateTopPadding(),
                                    onRetry = onRetryHeader,
                                )
                            }
                        }
                    }

                    when (val photos = state.photos) {
                        is CollectionPhotosState.Loading -> {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "photos_loading") {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ExpressiveWavyProgressIndicator()
                                }
                            }
                        }
                        is CollectionPhotosState.Empty -> {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "photos_empty") {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.search_empty_results),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        is CollectionPhotosState.Error -> {
                            item(span = StaggeredGridItemSpan.FullLine, contentType = "photos_error") {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                ) {
                                    ErrorView(
                                        error = photos.error.localizedMessage(),
                                        onRetry = onRetryPhotos,
                                    )
                                }
                            }
                        }
                        is CollectionPhotosState.Content -> {
                            if (photos.photos.isNotEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, contentType = "section_title") {
                                    Text(
                                        text = stringResource(R.string.collection_detail_photos_header),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
                                    )
                                }
                            }

                            itemsIndexed(
                                photos.photos,
                                key = { _, photo -> photo.id },
                                contentType = { _, _ -> "photo_card" },
                            ) { index, photo ->
                                Box(modifier = Modifier.padding(horizontal = 4.dp)) {
                                    PhotoCard(
                                        index = index,
                                        photo = photo,
                                        itemWidthPx = itemWidthPx,
                                        isTransitionSource = photo.id == selectedPhotoId,
                                        onClick = {
                                            selectedPhotoId = photo.id
                                            onPhotoClick(photo)
                                        },
                                        onUserClick = {
                                            selectedPhotoId = photo.id
                                            onUserClick(photo.user)
                                        },
                                    )
                                }
                            }

                            if (photos.pagination == PaginationState.Loading) {
                                item(span = StaggeredGridItemSpan.FullLine, contentType = "loading_indicator") {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ExpressiveWavyProgressIndicator()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionHeaderLoadingPlaceholder() {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer),
    )
}

@Composable
private fun CollectionHeaderErrorBanner(
    errorMessage: String,
    topPadding: androidx.compose.ui.unit.Dp,
    onRetry: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = topPadding + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onRetry,
                shape = MaterialTheme.shapes.small,
            ) {
                Text(stringResource(CoreUiR.string.action_retry))
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CollectionDetailHeader(
    collection: PhotoCollection,
    onUserClick: (User) -> Unit = {},
) {
    val context = LocalPlatformContext.current
    val sharedTransition = LocalAppSharedTransition.current

    val blurHash = collection.coverPhoto?.blurHash
    val placeholderPainter = rememberBlurHashPlaceholder(blurHash, 16, 12)
    // Backdrop blur stays at 0 while the col_cover shared bounds animate, then feathers in (no static blur pop).
    val backdropBlur by animateDpAsState(
        targetValue = if (sharedTransition?.sharedTransitionScope?.isTransitionActive == true) 0.dp else COVER_BACKDROP_BLUR,
        animationSpec = tween(COVER_BLUR_FEATHER_MS),
        label = "CollectionCoverBackdropBlur",
    )
    var curatorTapped by remember { mutableStateOf(false) }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(320.dp),
    ) {
        // Blurred Background Cover Photo to act as beautiful backdrop
        collection.coverPhoto?.urls?.small?.let { coverUrl ->
            Image(
                painter =
                    rememberAsyncImagePainter(
                        model =
                            ImageRequest
                                .Builder(context)
                                .data(coverUrl)
                                .crossfade(true)
                                .build(),
                        placeholder = placeholderPainter,
                    ),
                contentDescription = null,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (sharedTransition != null) {
                                with(sharedTransition.sharedTransitionScope) {
                                    Modifier.sharedBounds(
                                        sharedContentState = rememberSharedContentState(key = "col_cover_${collection.id}"),
                                        animatedVisibilityScope = sharedTransition.animatedVisibilityScope,
                                    )
                                }
                            } else {
                                Modifier
                            },
                        ).blur(backdropBlur),
                contentScale = ContentScale.Crop,
            )
        }

        // Overlay Gradient for contrast
        val surfaceColor = MaterialTheme.colorScheme.surface
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Black.copy(alpha = 0.5f),
                                    surfaceColor.copy(alpha = 0.85f),
                                    surfaceColor,
                                ),
                        ),
                    ),
        )

        // Contents
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            // Curator details
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .clickable {
                            curatorTapped = true
                            onUserClick(collection.user)
                        }.padding(bottom = 12.dp),
            ) {
                val baseAvatarModifier = Modifier.size(36.dp)
                val avatarModifier =
                    if (curatorTapped && sharedTransition != null) {
                        with(sharedTransition.sharedTransitionScope) {
                            baseAvatarModifier.sharedElement(
                                sharedContentState = rememberSharedContentState(key = "avatar_${collection.user.username}"),
                                animatedVisibilityScope = sharedTransition.animatedVisibilityScope,
                            )
                        }
                    } else {
                        baseAvatarModifier
                    }
                Image(
                    painter = rememberAsyncImagePainter(model = collection.user.profileImage.medium),
                    contentDescription = collection.user.name,
                    modifier = avatarModifier.clip(CircleShape),
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Text(
                        text = stringResource(CoreUiR.string.collections_curated_by),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = collection.user.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Collection Title & Count
            val isExpandedScreen = LocalConfiguration.current.screenWidthDp >= 600
            val titleStyle =
                if (isExpandedScreen) {
                    MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold)
                } else {
                    MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold)
                }
            Text(
                text = collection.title,
                style = titleStyle,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Text(
                text = pluralStringResource(CoreUiR.plurals.collections_photos_count, collection.totalPhotos, collection.totalPhotos),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )

            // Description
            val description = collection.description
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun RelatedCollectionsCarousel(
    related: List<PhotoCollection>,
    onCollectionClick: (String) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.collection_detail_related),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(related, key = { it.id }) { item ->
                RelatedCollectionCard(
                    collection = item,
                    onClick = { onCollectionClick(item.id) },
                )
            }
        }
    }
}

private val RelatedCollectionScrimBrush =
    Brush.verticalGradient(
        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)),
    )

@Composable
fun RelatedCollectionCard(
    collection: PhotoCollection,
    onClick: () -> Unit,
) {
    val context = LocalPlatformContext.current
    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier =
            Modifier
                .width(180.dp)
                .height(130.dp)
                .bounceClick(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val coverUrl = collection.coverPhoto?.urls?.small
            val placeholderPainter = rememberBlurHashPlaceholder(collection.coverPhoto?.blurHash, 16, 12)
            val coverRequest =
                remember(context, coverUrl) {
                    coverUrl?.let {
                        ImageRequest
                            .Builder(context)
                            .data(it)
                            .crossfade(true)
                            .build()
                    }
                }

            if (coverUrl != null) {
                Image(
                    painter =
                        rememberAsyncImagePainter(
                            model = coverRequest,
                            placeholder = placeholderPainter,
                        ),
                    contentDescription = collection.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }

            // Dark semi-transparent overlay
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(RelatedCollectionScrimBrush),
            )

            // Collection text details
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text(
                    text = collection.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(CoreUiR.plurals.collections_photos_count, collection.totalPhotos, collection.totalPhotos),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
        }
    }
}

private const val COLLAPSE_DISTANCE_PX = 300f
private const val COLLAPSED_SURFACE_ALPHA = 0.95f
private const val COVER_BLUR_FEATHER_MS = 550
private val COVER_BACKDROP_BLUR = 20.dp

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "CollectionDetail - Compact Light")
@Composable
fun CollectionDetailScreenLightPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { _, _ ->
        CollectionDetailScreenContent(
            state = FeaturePreviewFixtures.collectionDetailState,
            onBack = {},
            onPhotoClick = {},
            onCollectionClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "CollectionDetail - Compact Dark")
@Composable
fun CollectionDetailScreenDarkPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = true) { _, _ ->
        CollectionDetailScreenContent(
            state = FeaturePreviewFixtures.collectionDetailState,
            onBack = {},
            onPhotoClick = {},
            onCollectionClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 900, heightDp = 700, name = "CollectionDetail - Expanded")
@Composable
fun CollectionDetailScreenExpandedPreview() {
    PreviewScaffold(widthDp = 900, heightDp = 700, darkTheme = false) { _, _ ->
        CollectionDetailScreenContent(
            state = FeaturePreviewFixtures.collectionDetailState,
            onBack = {},
            onPhotoClick = {},
            onCollectionClick = {},
        )
    }
}
