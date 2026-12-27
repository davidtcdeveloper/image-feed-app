package com.example.imagefeed.android.features.details

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.imagefeed.android.adaptive.DevicePosture
import com.example.imagefeed.android.adaptive.LocalAdaptiveLayoutInfo
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.feature.details.R
import com.example.imagefeed.android.theme.derivePhotoAmbientTint
import com.example.imagefeed.android.theme.generatePhotoColorScheme
import com.example.imagefeed.android.util.BLURHASH_PLACEHOLDER_WIDTH
import com.example.imagefeed.android.util.BlurHashDecoder
import com.example.imagefeed.android.util.localizedMessage
import com.example.imagefeed.android.util.rememberBlurHashPlaceholder
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.details.DetailsSyncState
import com.example.imagefeed.presentation.details.PhotoDetailsContent
import com.example.imagefeed.presentation.details.PhotoDetailsEffect
import com.example.imagefeed.presentation.details.PhotoDetailsIntent
import com.example.imagefeed.presentation.details.PhotoDetailsState
import com.example.imagefeed.presentation.details.PhotoDetailsViewModel
import com.example.imagefeed.presentation.details.PhotoStatsState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.imagefeed.android.core.ui.R as CoreUiR

const val PHOTO_DETAILS_INSPECT_ORB_TAG = "photo_details_inspect_orb"
const val PHOTO_DETAILS_DETACH_ORB_TAG = "photo_details_detach_orb"
const val PHOTO_HIDDEN_ATTRIBUTION_PILL_TAG = "photo_hidden_attribution_pill"

private const val AMBIENT_CANVAS_TINT_ALPHA = 0.55f
private const val AMBIENT_CANVAS_FADE_STOP = 0.45f
private const val DARK_SURFACE_LUMINANCE_THRESHOLD = 0.5f
private const val DETAIL_IMAGE_QUALITY = 85
private val DUAL_PANE_MIN_WIDTH_DP = 600.dp
private val TOP_ORB_ROW_CLEARANCE = 56.dp
private val FLOATING_TOOLBAR_SNACKBAR_CLEARANCE = 76.dp

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailsScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: PhotoDetailsViewModel,
    onBack: () -> Unit,
    onUserClick: (User) -> Unit,
    onTagClick: (String) -> Unit,
    isInDetachedWindow: Boolean = false,
    onDetach: ((Photo) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalPlatformContext.current

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PhotoDetailsEffect.DismissScreen -> onBack()
                is PhotoDetailsEffect.ShowFavoriteToggledSnackbar -> {
                    val messageRes =
                        if (effect.isFavorite) {
                            R.string.details_bookmark_saved
                        } else {
                            CoreUiR.string.details_bookmark_removed
                        }
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch {
                        snackbarHostState.showSnackbar(context.getString(messageRes))
                    }
                }
                is PhotoDetailsEffect.ShowErrorSnackbar -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch {
                        snackbarHostState.showSnackbar(effect.error.localizedMessage(context))
                    }
                }
            }
        }
    }

    PhotoDetailsScreen(
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        state = state,
        onRetry = { viewModel.dispatch(PhotoDetailsIntent.Retry) },
        onTrackDownload = { photo -> viewModel.dispatch(PhotoDetailsIntent.TrackDownload(photo)) },
        onToggleFavorite = { viewModel.dispatch(PhotoDetailsIntent.ToggleFavorite()) },
        onBack = onBack,
        onUserClick = { username ->
            (state.content as? PhotoDetailsContent.Ready)
                ?.photo
                ?.user
                ?.takeIf { it.username == username }
                ?.let(onUserClick)
        },
        onTagClick = onTagClick,
        snackbarHostState = snackbarHostState,
        isInDetachedWindow = isInDetachedWindow,
        onDetach = onDetach,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhotoDetailsScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    state: PhotoDetailsState,
    onRetry: () -> Unit,
    onTrackDownload: (Photo) -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onUserClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    isInDetachedWindow: Boolean = false,
    onDetach: ((Photo) -> Unit)? = null,
) {
    PhotoDetailsScreenContent(
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        state = state,
        onRetry = onRetry,
        onTrackDownload = onTrackDownload,
        onToggleFavorite = onToggleFavorite,
        onBack = onBack,
        onUserClick = onUserClick,
        onTagClick = onTagClick,
        snackbarHostState = snackbarHostState,
        isInDetachedWindow = isInDetachedWindow,
        onDetach = onDetach,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoDetailsScreenContent(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    state: PhotoDetailsState,
    onRetry: () -> Unit,
    onTrackDownload: (Photo) -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onUserClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    initialSheetValue: SheetValue = SheetValue.PartiallyExpanded,
    isInDetachedWindow: Boolean = false,
    onDetach: ((Photo) -> Unit)? = null,
) {
    val context = LocalPlatformContext.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE_LUMINANCE_THRESHOLD
    val coroutineScope = rememberCoroutineScope()
    val adaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current
    val posture = adaptiveLayoutInfo.posture
    val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()
    val statusBarTopPadding = systemBarsPadding.calculateTopPadding()
    val bottomInsetPadding = systemBarsPadding.calculateBottomPadding()
    val topOrbClearance = statusBarTopPadding + TOP_ORB_ROW_CLEARANCE

    val readyPhoto = (state.content as? PhotoDetailsContent.Ready)?.photo

    val dynamicScheme =
        remember(readyPhoto?.color, isDark) {
            generatePhotoColorScheme(readyPhoto?.color, isDark)
        }
    val ambientTint =
        remember(readyPhoto?.color, isDark) {
            derivePhotoAmbientTint(readyPhoto?.color, isDark)
        }

    MaterialTheme(colorScheme = dynamicScheme) {
        val surfaceColor = MaterialTheme.colorScheme.surface
        val ambientBackdropBrush =
            remember(ambientTint, surfaceColor) {
                if (ambientTint != null) {
                    Brush.verticalGradient(
                        0f to ambientTint.copy(alpha = AMBIENT_CANVAS_TINT_ALPHA),
                        AMBIENT_CANVAS_FADE_STOP to surfaceColor,
                        1f to surfaceColor,
                    )
                } else {
                    Brush.verticalGradient(colors = listOf(surfaceColor, surfaceColor))
                }
            }
        val bottomSheetState =
            rememberBottomSheetState(
                initialValue = initialSheetValue,
            )

        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(ambientBackdropBrush),
        ) {
            val isDualPane = adaptiveLayoutInfo.useDualPaneDetails && maxWidth >= DUAL_PANE_MIN_WIDTH_DP
            val isSinglePaneSheetMode = !isDualPane && posture !is DevicePosture.TableTop && readyPhoto != null
            val showDetachButton =
                adaptiveLayoutInfo.isInMultiWindowMode &&
                    !isInDetachedWindow &&
                    readyPhoto != null &&
                    onDetach != null

            when (val content = state.content) {
                is PhotoDetailsContent.Loading -> {
                    PhotoDetailsLoadingState(topPadding = topOrbClearance)
                }
                is PhotoDetailsContent.Error -> {
                    PhotoDetailsErrorState(
                        errorMessage = content.error.localizedMessage(),
                        topPadding = topOrbClearance,
                        onRetry = onRetry,
                    )
                }
                is PhotoDetailsContent.Ready -> {
                    when (content.detailsSync) {
                        is DetailsSyncState.Idle,
                        is DetailsSyncState.Loading,
                        is DetailsSyncState.Failed,
                        -> Unit
                    }
                    val stats =
                        when (val statsState = content.stats) {
                            is PhotoStatsState.Loading -> null
                            is PhotoStatsState.Loaded -> statsState.stats
                            is PhotoStatsState.Failed -> null
                        }
                    PhotoDetailsContent(
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        photo = content.photo,
                        stats = stats,
                        isFavorite = state.isFavorite,
                        onTrackDownload = { onTrackDownload(content.photo) },
                        onToggleFavorite = onToggleFavorite,
                        onUserClick = onUserClick,
                        onTagClick = onTagClick,
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        },
                        topHeaderPadding = topOrbClearance,
                        bottomInsetPadding = bottomInsetPadding,
                        ambientTint = ambientTint,
                        bottomSheetState = bottomSheetState,
                    )
                }
            }

            FloatingTopOrbs(
                modifier = Modifier.align(Alignment.TopCenter),
                statusBarTopPadding = statusBarTopPadding,
                photo = readyPhoto,
                showInspectToggle = isSinglePaneSheetMode,
                isInspectorVisible = bottomSheetState.targetValue != SheetValue.Hidden,
                showDetachButton = showDetachButton,
                onBack = onBack,
                onDetach = onDetach,
                onToggleInspector = {
                    coroutineScope.launch {
                        when (bottomSheetState.currentValue) {
                            SheetValue.Hidden, SheetValue.Expanded -> bottomSheetState.partialExpand()
                            SheetValue.PartiallyExpanded -> bottomSheetState.hide()
                        }
                    }
                },
                onOpenInWeb = { photo ->
                    try {
                        val webUrl = "${photo.links.html}?utm_source=ImageFeedApp&utm_medium=referral"
                        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
                        context.startActivity(browserIntent)
                    } catch (_: Exception) {
                        // Ignore if browser is not available
                    }
                },
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom =
                                bottomInsetPadding +
                                    if (readyPhoto != null) FLOATING_TOOLBAR_SNACKBAR_CLEARANCE else 0.dp,
                        ),
            )
        }
    }
}

@OptIn(
    ExperimentalSharedTransitionApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
)
@Composable
fun PhotoDetailsContent(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    photo: Photo,
    stats: PhotoStats?,
    isFavorite: Boolean,
    onTrackDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onUserClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    topHeaderPadding: Dp = 0.dp,
    bottomInsetPadding: Dp = 0.dp,
    ambientTint: Color? = null,
    bottomSheetState: SheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
        ),
) {
    val context = LocalPlatformContext.current
    val density = LocalDensity.current
    val adaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current
    val posture = adaptiveLayoutInfo.posture
    val toolbarScrollBehavior =
        FloatingToolbarDefaults.exitAlwaysScrollBehavior(
            exitDirection = FloatingToolbarExitDirection.Bottom,
        )
    val toolbarExitModifier =
        Modifier
            .offset(y = -(bottomInsetPadding + FloatingToolbarDefaults.ScreenOffset))
            .graphicsLayer {
                val limit = toolbarScrollBehavior.state.offsetLimit
                val collapseFraction =
                    if (limit < 0f) {
                        (toolbarScrollBehavior.state.offset / limit).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                alpha = 1f - collapseFraction
            }

    val aspectRatio =
        if (photo.height > 0) {
            photo.width.toFloat() / photo.height.toFloat()
        } else {
            1f
        }
    val placeholderHeight = BlurHashDecoder.quantizeHeight(BLURHASH_PLACEHOLDER_WIDTH, aspectRatio)
    val placeholderPainter =
        rememberBlurHashPlaceholder(
            blurHash = photo.blurHash,
            width = BLURHASH_PLACEHOLDER_WIDTH,
            height = placeholderHeight,
        )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableWidthDp = maxWidth
        val availableHeightDp = maxHeight
        val isDualPane = adaptiveLayoutInfo.useDualPaneDetails && availableWidthDp >= DUAL_PANE_MIN_WIDTH_DP

        LaunchedEffect(isDualPane) {
            toolbarScrollBehavior.state.offset = 0f
        }

        val canvasWidthDp =
            if (isDualPane && posture !is DevicePosture.TableTop) {
                availableWidthDp * DUAL_PANE_CANVAS_WEIGHT
            } else {
                availableWidthDp
            }
        val canvasHeightDp =
            if (posture is DevicePosture.TableTop) {
                availableHeightDp / 2f
            } else {
                availableHeightDp
            }
        val imageWidthPx =
            with(density) {
                val widthPx = canvasWidthDp.roundToPx()
                val heightPx = canvasHeightDp.roundToPx()
                maxOf(widthPx, (heightPx * aspectRatio).roundToInt())
            }

        val imageUrl =
            remember(photo.id, photo.urls.raw, imageWidthPx) {
                photo.urls.getOptimalUrl(imageWidthPx, DETAIL_IMAGE_QUALITY)
            }
        val imageRequest =
            remember(context, imageUrl) {
                ImageRequest
                    .Builder(context)
                    .data(imageUrl)
                    .crossfade(true)
                    .build()
            }
        val painter =
            rememberAsyncImagePainter(
                model = imageRequest,
                placeholder = placeholderPainter,
            )

        when {
            posture is DevicePosture.TableTop ->
                TableTopPhotoDetailsLayout(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    posture = posture,
                    photo = photo,
                    painter = painter,
                    stats = stats,
                    isFavorite = isFavorite,
                    ambientTint = ambientTint,
                    bottomInsetPadding = bottomInsetPadding,
                    toolbarScrollBehavior = toolbarScrollBehavior,
                    toolbarExitModifier = toolbarExitModifier,
                    onTrackDownload = onTrackDownload,
                    onToggleFavorite = onToggleFavorite,
                    onUserClick = onUserClick,
                    onTagClick = onTagClick,
                    onShowSnackbar = onShowSnackbar,
                )
            isDualPane ->
                DualPanePhotoDetailsLayout(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    posture = posture,
                    photo = photo,
                    painter = painter,
                    stats = stats,
                    isFavorite = isFavorite,
                    ambientTint = ambientTint,
                    topHeaderPadding = topHeaderPadding,
                    bottomInsetPadding = bottomInsetPadding,
                    toolbarScrollBehavior = toolbarScrollBehavior,
                    toolbarExitModifier = toolbarExitModifier,
                    onTrackDownload = onTrackDownload,
                    onToggleFavorite = onToggleFavorite,
                    onUserClick = onUserClick,
                    onTagClick = onTagClick,
                    onShowSnackbar = onShowSnackbar,
                )
            else ->
                CompactSheetPhotoDetailsLayout(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    photo = photo,
                    painter = painter,
                    stats = stats,
                    isFavorite = isFavorite,
                    ambientTint = ambientTint,
                    availableHeightDp = availableHeightDp,
                    topOrbClearance = topHeaderPadding,
                    bottomInsetPadding = bottomInsetPadding,
                    bottomSheetState = bottomSheetState,
                    toolbarScrollBehavior = toolbarScrollBehavior,
                    toolbarExitModifier = toolbarExitModifier,
                    onTrackDownload = onTrackDownload,
                    onToggleFavorite = onToggleFavorite,
                    onUserClick = onUserClick,
                    onTagClick = onTagClick,
                    onShowSnackbar = onShowSnackbar,
                )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "Photo Details - Compact")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailsScreenPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { sharedScope, visibilityScope ->
        PhotoDetailsScreen(
            sharedTransitionScope = sharedScope,
            animatedVisibilityScope = visibilityScope,
            state = DetailsPreviewFixtures.photoDetailsState,
            onRetry = {},
            onTrackDownload = {},
            onToggleFavorite = {},
            onBack = {},
            onUserClick = {},
            onTagClick = {},
        )
    }
}

@Preview(
    showBackground = true,
    widthDp = 412,
    heightDp = 892,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    name = "Photo Details - Dark",
)
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailsDarkPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = true) { sharedScope, visibilityScope ->
        PhotoDetailsScreen(
            sharedTransitionScope = sharedScope,
            animatedVisibilityScope = visibilityScope,
            state = DetailsPreviewFixtures.photoDetailsState,
            onRetry = {},
            onTrackDownload = {},
            onToggleFavorite = {},
            onBack = {},
            onUserClick = {},
            onTagClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892, name = "Photo Details - Compact Expanded Sheet")
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhotoDetailsCompactExpandedSheetPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { sharedScope, visibilityScope ->
        PhotoDetailsScreenContent(
            sharedTransitionScope = sharedScope,
            animatedVisibilityScope = visibilityScope,
            state = DetailsPreviewFixtures.photoDetailsState,
            onRetry = {},
            onTrackDownload = {},
            onToggleFavorite = {},
            onBack = {},
            onUserClick = {},
            onTagClick = {},
            initialSheetValue = SheetValue.Expanded,
        )
    }
}

@Preview(showBackground = true, widthDp = 500, heightDp = 800, name = "Photo Details - Tablet Detail Pane")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailsTabletDetailPanePreview() {
    PreviewScaffold(widthDp = 500, heightDp = 800, darkTheme = false) { sharedScope, visibilityScope ->
        PhotoDetailsScreen(
            sharedTransitionScope = sharedScope,
            animatedVisibilityScope = visibilityScope,
            state = DetailsPreviewFixtures.photoDetailsState,
            onRetry = {},
            onTrackDownload = {},
            onToggleFavorite = {},
            onBack = {},
            onUserClick = {},
            onTagClick = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 900, heightDp = 700, name = "Photo Details - Expanded")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailsExpandedPreview() {
    PreviewScaffold(widthDp = 900, heightDp = 700, darkTheme = false) { sharedScope, visibilityScope ->
        PhotoDetailsScreen(
            sharedTransitionScope = sharedScope,
            animatedVisibilityScope = visibilityScope,
            state = DetailsPreviewFixtures.photoDetailsState,
            onRetry = {},
            onTrackDownload = {},
            onToggleFavorite = {},
            onBack = {},
            onUserClick = {},
            onTagClick = {},
        )
    }
}

@Preview(name = "Desktop", device = Devices.DESKTOP, showBackground = true)
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailsDesktopPreview() {
    PreviewScaffold(widthDp = 1920, heightDp = 1080, darkTheme = false) { sharedScope, visibilityScope ->
        PhotoDetailsScreen(
            sharedTransitionScope = sharedScope,
            animatedVisibilityScope = visibilityScope,
            state = DetailsPreviewFixtures.photoDetailsState,
            onRetry = {},
            onTrackDownload = {},
            onToggleFavorite = {},
            onBack = {},
            onUserClick = {},
            onTagClick = {},
        )
    }
}
