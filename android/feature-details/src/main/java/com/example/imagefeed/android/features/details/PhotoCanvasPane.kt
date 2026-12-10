package com.example.imagefeed.android.features.details

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.imagefeed.android.designsystem.LocalAppSharedTransition
import com.example.imagefeed.android.designsystem.SurfaceTokens
import com.example.imagefeed.android.feature.details.R
import com.example.imagefeed.model.Photo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.pow
import com.example.imagefeed.android.core.ui.R as CoreUiR

internal const val MIN_ZOOM_SCALE = 1f
internal const val MAX_ZOOM_SCALE = 4f
internal const val DOUBLE_TAP_ZOOM_SCALE = 2.5f
internal const val KEYBOARD_ZOOM_STEP_FACTOR = 1.25f
internal const val WHEEL_ZOOM_STEP_FACTOR = 1.15f
private const val MAX_WHEEL_DELTA_UNITS = 3f
private const val ZOOM_EPSILON = 0.01f
private const val DUAL_PANE_SCRIM_ALPHA = 0.78f

const val PHOTO_CANVAS_IMAGE_TAG = "photo_canvas_image"

val PhotoZoomScaleKey = SemanticsPropertyKey<Float>("PhotoZoomScale")
var SemanticsPropertyReceiver.photoZoomScale by PhotoZoomScaleKey

internal enum class KeyboardZoomAction {
    NONE,
    ZOOM_IN,
    ZOOM_OUT,
    RESET,
}

internal data class PhotoZoomTransform(
    val scale: Float = MIN_ZOOM_SCALE,
    val offset: Offset = Offset.Zero,
)

private val ZOOM_IN_KEYS = setOf(Key.Plus, Key.Equals, Key.NumPadAdd)
private val ZOOM_OUT_KEYS = setOf(Key.Minus, Key.NumPadSubtract)
private val ZOOM_RESET_KEYS = setOf(Key.Zero, Key.NumPad0)
private val ZOOM_IN_CODE_POINTS = setOf('+'.code, '='.code)

internal fun resolveKeyboardZoomAction(
    key: Key,
    utf16CodePoint: Int,
    isAltPressed: Boolean,
    isMetaPressed: Boolean,
): KeyboardZoomAction =
    when {
        isAltPressed || isMetaPressed -> KeyboardZoomAction.NONE
        key in ZOOM_IN_KEYS || utf16CodePoint in ZOOM_IN_CODE_POINTS -> KeyboardZoomAction.ZOOM_IN
        key in ZOOM_OUT_KEYS || utf16CodePoint == '-'.code -> KeyboardZoomAction.ZOOM_OUT
        key in ZOOM_RESET_KEYS || utf16CodePoint == '0'.code -> KeyboardZoomAction.RESET
        else -> KeyboardZoomAction.NONE
    }

internal fun calculateKeyboardZoomTarget(
    current: PhotoZoomTransform,
    action: KeyboardZoomAction,
    containerSize: IntSize,
): PhotoZoomTransform {
    val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
    return when (action) {
        KeyboardZoomAction.NONE -> current
        KeyboardZoomAction.ZOOM_IN ->
            calculateTransformTarget(
                current = current,
                centroid = center,
                zoomChange = KEYBOARD_ZOOM_STEP_FACTOR,
                panChange = Offset.Zero,
                containerSize = containerSize,
            )
        KeyboardZoomAction.ZOOM_OUT ->
            calculateTransformTarget(
                current = current,
                centroid = center,
                zoomChange = 1f / KEYBOARD_ZOOM_STEP_FACTOR,
                panChange = Offset.Zero,
                containerSize = containerSize,
            )
        KeyboardZoomAction.RESET -> PhotoZoomTransform()
    }
}

internal fun calculateScrollWheelZoomFactor(scrollDeltaY: Float): Float =
    if (scrollDeltaY == 0f || !scrollDeltaY.isFinite()) {
        1f
    } else {
        WHEEL_ZOOM_STEP_FACTOR.pow((-scrollDeltaY).coerceIn(-MAX_WHEEL_DELTA_UNITS, MAX_WHEEL_DELTA_UNITS))
    }

internal fun clampPanOffset(
    offset: Offset,
    scale: Float,
    containerSize: IntSize,
): Offset {
    if (scale <= MIN_ZOOM_SCALE + ZOOM_EPSILON || containerSize.width <= 0 || containerSize.height <= 0) {
        return Offset.Zero
    }
    val maxX = (containerSize.width * (scale - MIN_ZOOM_SCALE)) / 2f
    val maxY = (containerSize.height * (scale - MIN_ZOOM_SCALE)) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

internal fun calculateTransformTarget(
    current: PhotoZoomTransform,
    centroid: Offset,
    zoomChange: Float,
    panChange: Offset,
    containerSize: IntSize,
): PhotoZoomTransform {
    val safeCurrentScale = current.scale.coerceAtLeast(MIN_ZOOM_SCALE)
    val nextScale = (safeCurrentScale * zoomChange).coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
    if (nextScale <= MIN_ZOOM_SCALE + ZOOM_EPSILON) {
        return PhotoZoomTransform()
    }
    val effectiveZoom = nextScale / safeCurrentScale
    val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
    val focalFromCenter = centroid - center
    val rawOffset =
        Offset(
            x = current.offset.x * effectiveZoom + focalFromCenter.x * (1f - effectiveZoom) + panChange.x,
            y = current.offset.y * effectiveZoom + focalFromCenter.y * (1f - effectiveZoom) + panChange.y,
        )
    return PhotoZoomTransform(
        scale = nextScale,
        offset = clampPanOffset(rawOffset, nextScale, containerSize),
    )
}

internal fun interpolateZoomFrame(
    start: PhotoZoomTransform,
    target: PhotoZoomTransform,
    fraction: Float,
    containerSize: IntSize,
): PhotoZoomTransform {
    val nextScale = lerp(start.scale, target.scale, fraction).coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
    val nextOffset = clampPanOffset(lerp(start.offset, target.offset, fraction), nextScale, containerSize)
    return PhotoZoomTransform(scale = nextScale, offset = nextOffset)
}

internal fun calculateDoubleTapTarget(
    currentScale: Float,
    tapOffset: Offset,
    containerSize: IntSize,
): PhotoZoomTransform =
    when {
        currentScale > MIN_ZOOM_SCALE + ZOOM_EPSILON -> PhotoZoomTransform()
        containerSize.width <= 0 || containerSize.height <= 0 -> PhotoZoomTransform(scale = DOUBLE_TAP_ZOOM_SCALE)
        else -> {
            val targetScale = DOUBLE_TAP_ZOOM_SCALE
            val centerX = containerSize.width / 2f
            val centerY = containerSize.height / 2f
            val rawOffset =
                Offset(
                    x = (centerX - tapOffset.x) * (targetScale - MIN_ZOOM_SCALE),
                    y = (centerY - tapOffset.y) * (targetScale - MIN_ZOOM_SCALE),
                )
            PhotoZoomTransform(
                scale = targetScale,
                offset = clampPanOffset(rawOffset, targetScale, containerSize),
            )
        }
    }

internal fun isReducedMotionActive(context: Context): Boolean =
    try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    } catch (_: Exception) {
        false
    }

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PhotoCanvasPane(
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = LocalAppSharedTransition.current?.sharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope? = LocalAppSharedTransition.current?.animatedVisibilityScope,
    photo: Photo,
    painter: Painter,
    isDualPane: Boolean,
    onUserClick: (String) -> Unit,
    ambientTint: Color? = null,
    enableAvatarSharedElement: Boolean = true,
    onTap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val isReducedMotion = remember(context, isInspection) { isInspection || isReducedMotionActive(context) }
    val coroutineScope = rememberCoroutineScope()
    val zoomAnimationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val canvasFocusRequester = remember { FocusRequester() }

    var scale by remember(photo.id) { mutableFloatStateOf(MIN_ZOOM_SCALE) }
    var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomAnimJob by remember(photo.id) { mutableStateOf<Job?>(null) }

    fun applyZoomTarget(target: PhotoZoomTransform) {
        zoomAnimJob?.cancel()
        val start = PhotoZoomTransform(scale = scale, offset = offset)
        if (isReducedMotion) {
            scale = target.scale
            offset = target.offset
        } else {
            zoomAnimJob =
                coroutineScope.launch {
                    animate(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = zoomAnimationSpec,
                    ) { fraction, _ ->
                        val frame =
                            interpolateZoomFrame(
                                start = start,
                                target = target,
                                fraction = fraction,
                                containerSize = containerSize,
                            )
                        scale = frame.scale
                        offset = frame.offset
                    }
                }
        }
    }

    DisposableEffect(photo.id) {
        onDispose {
            zoomAnimJob?.cancel()
        }
    }

    val transformState =
        rememberTransformableState { centroid, zoomChange, panChange, _ ->
            zoomAnimJob?.cancel()
            val next =
                calculateTransformTarget(
                    current = PhotoZoomTransform(scale = scale, offset = offset),
                    centroid = centroid,
                    zoomChange = zoomChange,
                    panChange = panChange,
                    containerSize = containerSize,
                )
            scale = next.scale
            offset = next.offset
        }

    val canvasBaseColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val ambientBrush =
        remember(ambientTint, canvasBaseColor) {
            if (ambientTint != null) {
                Brush.verticalGradient(
                    colors = listOf(ambientTint, canvasBaseColor),
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(canvasBaseColor, canvasBaseColor),
                )
            }
        }

    val photoSharedElementModifier =
        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    sharedContentState = rememberSharedContentState(key = "photo_img_${photo.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        } else {
            Modifier
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(ambientBrush)
                .clipToBounds()
                .onSizeChanged { newSize ->
                    containerSize = newSize
                    offset = clampPanOffset(offset, scale, newSize)
                }.pointerInput(photo.id, containerSize) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Scroll && event.keyboardModifiers.isCtrlPressed) {
                                val change = event.changes.firstOrNull()
                                val scrollDeltaY = change?.scrollDelta?.y ?: 0f
                                if (change != null && scrollDeltaY != 0f) {
                                    zoomAnimJob?.cancel()
                                    val zoomChange = calculateScrollWheelZoomFactor(scrollDeltaY)
                                    val next =
                                        calculateTransformTarget(
                                            current = PhotoZoomTransform(scale = scale, offset = offset),
                                            centroid = change.position,
                                            zoomChange = zoomChange,
                                            panChange = Offset.Zero,
                                            containerSize = containerSize,
                                        )
                                    scale = next.scale
                                    offset = next.offset
                                    change.consume()
                                }
                            }
                        }
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painter,
            contentDescription = photo.altDescription ?: photo.description,
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag(PHOTO_CANVAS_IMAGE_TAG)
                    .semantics { photoZoomScale = scale }
                    .focusRequester(canvasFocusRequester)
                    .focusable()
                    .onKeyEvent { event ->
                        val action =
                            if (event.type == KeyEventType.KeyDown) {
                                resolveKeyboardZoomAction(
                                    key = event.key,
                                    utf16CodePoint = event.utf16CodePoint,
                                    isAltPressed = event.isAltPressed,
                                    isMetaPressed = event.isMetaPressed,
                                )
                            } else {
                                KeyboardZoomAction.NONE
                            }
                        if (action == KeyboardZoomAction.NONE) {
                            false
                        } else {
                            applyZoomTarget(
                                calculateKeyboardZoomTarget(
                                    current = PhotoZoomTransform(scale = scale, offset = offset),
                                    action = action,
                                    containerSize = containerSize,
                                ),
                            )
                            true
                        }
                    }.pointerInput(photo.id, isReducedMotion, onTap) {
                        detectTapGestures(
                            onPress = {
                                runCatching { canvasFocusRequester.requestFocus() }.let { }
                            },
                            onTap = onTap?.let { handler -> { handler() } },
                            onDoubleTap = { tapOffset ->
                                applyZoomTarget(
                                    calculateDoubleTapTarget(
                                        currentScale = scale,
                                        tapOffset = tapOffset,
                                        containerSize = containerSize,
                                    ),
                                )
                            },
                        )
                    }.transformable(
                        state = transformState,
                        canPan = { scale > MIN_ZOOM_SCALE + ZOOM_EPSILON },
                    ).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }.then(photoSharedElementModifier),
            contentScale = ContentScale.Fit,
        )

        if (isDualPane) {
            DualPaneAttributionOverlay(
                photo = photo,
                enableAvatarSharedElement = enableAvatarSharedElement,
                onUserClick = onUserClick,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DualPaneAttributionOverlay(
    photo: Photo,
    enableAvatarSharedElement: Boolean,
    onUserClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalPlatformContext.current
    val sharedTransition = LocalAppSharedTransition.current
    val scrimColor = MaterialTheme.colorScheme.surfaceContainerLowest

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, scrimColor.copy(alpha = DUAL_PANE_SCRIM_ALPHA)),
                    ),
                ).padding(16.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = SurfaceTokens.matteScrimPillColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = SurfaceTokens.matteBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .clickable { onUserClick(photo.user.username) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                val avatarPainter =
                    rememberAsyncImagePainter(
                        model =
                            ImageRequest
                                .Builder(context)
                                .data(photo.user.profileImage.medium)
                                .crossfade(true)
                                .build(),
                    )
                val baseAvatarModifier = Modifier.size(36.dp)
                val avatarModifier =
                    if (enableAvatarSharedElement && photo.user.username.isNotBlank() && sharedTransition != null) {
                        with(sharedTransition.sharedTransitionScope) {
                            baseAvatarModifier.sharedElement(
                                sharedContentState = rememberSharedContentState(key = "avatar_${photo.user.username}"),
                                animatedVisibilityScope = sharedTransition.animatedVisibilityScope,
                            )
                        }
                    } else {
                        baseAvatarModifier
                    }

                Image(
                    painter = avatarPainter,
                    contentDescription = stringResource(R.string.content_desc_photographer_avatar),
                    contentScale = ContentScale.Crop,
                    modifier =
                        avatarModifier
                            .clip(CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Text(
                        text = photo.user.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (photo.user.username.isNotEmpty()) {
                        Text(
                            text = "@${photo.user.username}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(CoreUiR.string.search_user_card_view_profile_accessibility),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
