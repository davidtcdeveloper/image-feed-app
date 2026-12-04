package com.example.imagefeed.android.features.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.example.imagefeed.android.adaptive.DevicePosture
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.Photo
import kotlinx.coroutines.launch

internal const val DUAL_PANE_CANVAS_WEIGHT = 0.58f
private const val DUAL_PANE_INSPECTOR_WEIGHT = 0.42f
private const val MAX_SHEET_BACKDROP_DIM_ALPHA = 0.45f
private val COMPACT_SHEET_BASE_PEEK_HEIGHT = 212.dp
private val SHEET_DRAG_HANDLE_HEIGHT = 48.dp
private val HIDDEN_PILL_TOOLBAR_CLEARANCE = 72.dp
private val SHEET_SHADOW_ELEVATION = 4.dp

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TableTopPhotoDetailsLayout(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    posture: DevicePosture.TableTop,
    photo: Photo,
    painter: Painter,
    stats: PhotoStats?,
    isFavorite: Boolean,
    ambientTint: Color?,
    bottomInsetPadding: Dp,
    toolbarScrollBehavior: FloatingToolbarScrollBehavior,
    toolbarExitModifier: Modifier,
    onTrackDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onUserClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val hingeHeightDp =
        if (posture.isSeparating) {
            with(density) { posture.hingeBounds.height().toDp() }
        } else {
            0.dp
        }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
        ) {
            PhotoCanvasPane(
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                photo = photo,
                painter = painter,
                isDualPane = true,
                ambientTint = ambientTint,
                enableAvatarSharedElement = true,
                onUserClick = onUserClick,
                onTap = null,
            )
        }
        if (hingeHeightDp > 0.dp) {
            Spacer(
                modifier =
                    Modifier
                        .height(hingeHeightDp)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            )
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(toolbarScrollBehavior)
                    .background(MaterialTheme.colorScheme.surface),
        ) {
            PhotoInspectorPane(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(bottom = bottomInsetPadding),
                photo = photo,
                stats = stats,
                showPhotographerHeader = false,
                enableAvatarSharedElement = false,
                onUserClick = onUserClick,
                onTagClick = onTagClick,
                onShowSnackbar = onShowSnackbar,
            )
            FloatingActionToolbar(
                photo = photo,
                isFavorite = isFavorite,
                onTrackDownload = onTrackDownload,
                onToggleFavorite = onToggleFavorite,
                onShowSnackbar = onShowSnackbar,
                scrollBehavior = toolbarScrollBehavior,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .then(toolbarExitModifier),
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DualPanePhotoDetailsLayout(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    posture: DevicePosture,
    photo: Photo,
    painter: Painter,
    stats: PhotoStats?,
    isFavorite: Boolean,
    ambientTint: Color?,
    topHeaderPadding: Dp,
    bottomInsetPadding: Dp,
    toolbarScrollBehavior: FloatingToolbarScrollBehavior,
    toolbarExitModifier: Modifier,
    onTrackDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onUserClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val hingeWidthDp =
        if (posture is DevicePosture.Book && posture.isSeparating) {
            with(density) { posture.hingeBounds.width().toDp() }
        } else {
            0.dp
        }

    Row(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .weight(DUAL_PANE_CANVAS_WEIGHT)
                    .fillMaxHeight(),
        ) {
            PhotoCanvasPane(
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                photo = photo,
                painter = painter,
                isDualPane = true,
                ambientTint = ambientTint,
                enableAvatarSharedElement = false,
                onUserClick = onUserClick,
                onTap = null,
            )
        }
        if (hingeWidthDp > 0.dp) {
            Spacer(
                modifier =
                    Modifier
                        .width(hingeWidthDp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            )
        }
        Box(
            modifier =
                Modifier
                    .weight(DUAL_PANE_INSPECTOR_WEIGHT)
                    .fillMaxHeight()
                    .nestedScroll(toolbarScrollBehavior)
                    .background(MaterialTheme.colorScheme.surface),
        ) {
            PhotoInspectorPane(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(top = topHeaderPadding, bottom = bottomInsetPadding),
                photo = photo,
                stats = stats,
                showPhotographerHeader = true,
                enableAvatarSharedElement = true,
                onUserClick = onUserClick,
                onTagClick = onTagClick,
                onShowSnackbar = onShowSnackbar,
            )
            FloatingActionToolbar(
                photo = photo,
                isFavorite = isFavorite,
                onTrackDownload = onTrackDownload,
                onToggleFavorite = onToggleFavorite,
                onShowSnackbar = onShowSnackbar,
                scrollBehavior = toolbarScrollBehavior,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .then(toolbarExitModifier),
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
internal fun CompactSheetPhotoDetailsLayout(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    photo: Photo,
    painter: Painter,
    stats: PhotoStats?,
    isFavorite: Boolean,
    ambientTint: Color?,
    availableHeightDp: Dp,
    topOrbClearance: Dp,
    bottomInsetPadding: Dp,
    bottomSheetState: SheetState,
    toolbarScrollBehavior: FloatingToolbarScrollBehavior,
    toolbarExitModifier: Modifier,
    onTrackDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onUserClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
) {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val inspectorScrollState = rememberScrollState()
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = bottomSheetState)
    val sheetPeekHeight = COMPACT_SHEET_BASE_PEEK_HEIGHT + bottomInsetPadding
    val maxSheetHeight =
        (availableHeightDp - topOrbClearance - SHEET_DRAG_HANDLE_HEIGHT)
            .coerceAtLeast(sheetPeekHeight - SHEET_DRAG_HANDLE_HEIGHT)
    val sheetShape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))

    LaunchedEffect(bottomSheetState.currentValue) {
        if (bottomSheetState.currentValue != SheetValue.Expanded) {
            toolbarScrollBehavior.state.offset = 0f
        }
    }

    val navigationEventState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = bottomSheetState.currentValue == SheetValue.Expanded,
        onBackCompleted = {
            coroutineScope.launch {
                bottomSheetState.partialExpand()
            }
        },
    )

    Box(modifier = Modifier.fillMaxSize()) {
        BottomSheetScaffold(
            scaffoldState = scaffoldState,
            containerColor = Color.Transparent,
            sheetPeekHeight = sheetPeekHeight,
            sheetMaxWidth = BottomSheetDefaults.SheetMaxWidth,
            sheetShape = sheetShape,
            sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            sheetTonalElevation = 0.dp,
            sheetShadowElevation = SHEET_SHADOW_ELEVATION,
            sheetDragHandle = { BottomSheetDefaults.DragHandle() },
            sheetContent = {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxSheetHeight)
                            .nestedScroll(toolbarScrollBehavior)
                            .verticalScroll(inspectorScrollState),
                ) {
                    PhotoInspectorPane(
                        modifier = Modifier.fillMaxWidth(),
                        photo = photo,
                        stats = stats,
                        showPhotographerHeader = true,
                        enableAvatarSharedElement = true,
                        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 16.dp),
                        onUserClick = onUserClick,
                        onTagClick = onTagClick,
                        onShowSnackbar = onShowSnackbar,
                    )
                    Spacer(modifier = Modifier.height(bottomInsetPadding))
                }
            },
        ) {
            val scrimColor = MaterialTheme.colorScheme.scrim
            val sheetPeekPx = with(density) { sheetPeekHeight.toPx() }
            val fullHeightPx = with(density) { availableHeightDp.toPx() }
            val topClearancePx = with(density) { topOrbClearance.toPx() }

            Box(modifier = Modifier.fillMaxSize()) {
                PhotoCanvasPane(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    photo = photo,
                    painter = painter,
                    isDualPane = false,
                    ambientTint = ambientTint,
                    enableAvatarSharedElement = false,
                    onUserClick = onUserClick,
                    onTap = {
                        coroutineScope.launch {
                            if (bottomSheetState.currentValue == SheetValue.Hidden) {
                                bottomSheetState.partialExpand()
                            } else {
                                bottomSheetState.hide()
                            }
                        }
                    },
                )
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .drawBehind {
                                val currentOffset = runCatching { bottomSheetState.requireOffset() }.getOrNull()
                                if (currentOffset != null) {
                                    val partiallyExpandedOffset =
                                        (fullHeightPx - sheetPeekPx).coerceAtLeast(topClearancePx + 1f)
                                    val fraction =
                                        (
                                            (partiallyExpandedOffset - currentOffset) /
                                                (partiallyExpandedOffset - topClearancePx)
                                        ).coerceIn(0f, 1f)
                                    if (fraction > 0f) {
                                        val dimAlpha = fraction * MAX_SHEET_BACKDROP_DIM_ALPHA
                                        drawRect(color = scrimColor.copy(alpha = dimAlpha))
                                    }
                                }
                            },
                )
            }
        }

        AnimatedVisibility(
            visible = bottomSheetState.targetValue == SheetValue.Hidden,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom =
                            bottomInsetPadding + FloatingToolbarDefaults.ScreenOffset + HIDDEN_PILL_TOOLBAR_CLEARANCE,
                    ),
        ) {
            HiddenAttributionPill(
                photo = photo,
                onClick = { onUserClick(photo.user.username) },
            )
        }

        FloatingActionToolbar(
            photo = photo,
            isFavorite = isFavorite,
            onTrackDownload = onTrackDownload,
            onToggleFavorite = onToggleFavorite,
            onShowSnackbar = onShowSnackbar,
            scrollBehavior = toolbarScrollBehavior,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .then(toolbarExitModifier),
        )
    }
}
