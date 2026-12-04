package com.example.imagefeed.android.util

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.example.imagefeed.android.adaptive.calculateBottomContentPadding
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun Modifier.staggeredEntrance(
    index: Int,
    baseDelayMs: Int = 40,
    stepDelayMs: Int = 25,
    maxAnimatedIndex: Int = 6,
): Modifier {
    if (index >= maxAnimatedIndex || LocalInspectionMode.current) {
        return this
    }

    var hasEntered by rememberSaveable { mutableStateOf(false) }
    if (hasEntered) {
        return this
    }

    val alpha = remember { Animatable(0f) }
    val translationY = remember { Animatable(80f) }

    LaunchedEffect(key1 = index) {
        val cappedIndex = index % maxAnimatedIndex
        val delay = baseDelayMs + (cappedIndex * stepDelayMs)
        kotlinx.coroutines.delay(delay.toLong().milliseconds)

        coroutineScope {
            launch {
                alpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 350),
                )
            }
            launch {
                translationY.animateTo(
                    targetValue = 0f,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                )
            }
        }
        hasEntered = true
    }

    return this.graphicsLayer {
        this.alpha = alpha.value
        this.translationY = translationY.value
    }
}

@Composable
fun Modifier.bounceClick(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1.0f,
        animationSpec =
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        label = "bounceScale",
    )

    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

val LocalShimmerProgress = compositionLocalOf<(() -> Float)?> { null }

@Composable
fun ProvideShimmerAnimation(content: @Composable () -> Unit) {
    if (LocalShimmerProgress.current != null) {
        content()
        return
    }

    val context = LocalContext.current
    val isReducedMotion =
        remember(context) {
            try {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            } catch (_: Exception) {
                false
            }
        }

    if (isReducedMotion) {
        val staticProgress: () -> Float = { 0f }
        CompositionLocalProvider(LocalShimmerProgress provides staticProgress, content = content)
    } else {
        val transition = rememberInfiniteTransition(label = "shimmerRoot")
        val progress =
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1300, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "shimmerProgress",
            )
        val progressLambda: () -> Float = { progress.value }
        CompositionLocalProvider(LocalShimmerProgress provides progressLambda, content = content)
    }
}

@Composable
fun Modifier.shimmerEffect(): Modifier {
    val progressProvider =
        LocalShimmerProgress.current ?: run {
            val transition = rememberInfiniteTransition(label = "shimmerFallback")
            val progress =
                transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 1300, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart,
                        ),
                    label = "shimmerProgressFallback",
                )
            remember { { progress.value } }
        }

    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val baseColor = MaterialTheme.colorScheme.surfaceContainerLow
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val windowWidthPx =
        remember(windowInfo.containerSize.width) {
            windowInfo.containerSize.width
                .toFloat()
                .coerceAtLeast(1080f)
        }
    val bandWidthPx =
        remember(density) {
            with(density) { 320.dp.toPx() }
        }
    val sweepDistance = windowWidthPx + bandWidthPx * 2

    return this.drawWithCache {
        val shaderMatrix = Matrix()
        val baseArgb = baseColor.toArgb()
        val highlightArgb = highlightColor.toArgb()
        val shader =
            LinearGradient(
                0f,
                0f,
                bandWidthPx,
                bandWidthPx,
                intArrayOf(baseArgb, highlightArgb, baseArgb),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        val shaderBrush = ShaderBrush(shader)

        onDrawBehind {
            val progress = progressProvider()
            val xOffset = -bandWidthPx + (sweepDistance * progress)
            shaderMatrix.setTranslate(xOffset, 0f)
            shader.setLocalMatrix(shaderMatrix)
            drawRect(brush = shaderBrush)
        }
    }
}

@Composable
fun PhotoCardSkeleton(aspectRatio: Float) {
    ProvideShimmerAnimation {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .clip(MaterialTheme.shapes.small)
                        .shimmerEffect(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .shimmerEffect(),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier =
                        Modifier
                            .width(80.dp)
                            .height(12.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .shimmerEffect(),
                )
            }
        }
    }
}

@Composable
fun PhotoGridSkeleton() {
    ProvideShimmerAnimation {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(160.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 8.dp,
                    top = 8.dp,
                    end = 8.dp,
                    bottom = calculateBottomContentPadding(8.dp),
                ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalItemSpacing = 8.dp,
        ) {
            val aspectRatios = listOf(0.7f, 1.2f, 1.5f, 0.8f, 1.0f, 1.3f)
            items(12) { index ->
                PhotoCardSkeleton(aspectRatio = aspectRatios[index % aspectRatios.size])
            }
        }
    }
}

@Composable
fun CollectionMosaicCardSkeleton() {
    ProvideShimmerAnimation {
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.4f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val smallShape = MaterialTheme.shapes.small
                    Box(
                        modifier =
                            Modifier
                                .weight(0.62f)
                                .fillMaxSize()
                                .clip(smallShape.copy(topEnd = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)))
                                .shimmerEffect(),
                    )
                    Column(
                        modifier =
                            Modifier
                                .weight(0.38f)
                                .fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(
                                        smallShape.copy(
                                            topStart = CornerSize(0.dp),
                                            bottomStart = CornerSize(0.dp),
                                            bottomEnd = CornerSize(0.dp),
                                        ),
                                    ).shimmerEffect(),
                        )
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(
                                        smallShape.copy(
                                            topStart = CornerSize(0.dp),
                                            bottomStart = CornerSize(0.dp),
                                            topEnd = CornerSize(0.dp),
                                        ),
                                    ).shimmerEffect(),
                        )
                    }
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .width(180.dp)
                                .height(16.dp)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .shimmerEffect(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier =
                            Modifier
                                .width(240.dp)
                                .height(12.dp)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .shimmerEffect(),
                    )
                }
            }
        }
    }
}

@Composable
fun UserProfileHeaderSkeleton() {
    ProvideShimmerAnimation {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .shimmerEffect(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier =
                    Modifier
                        .width(140.dp)
                        .height(18.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .shimmerEffect(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier =
                    Modifier
                        .width(90.dp)
                        .height(12.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .shimmerEffect(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier =
                    Modifier
                        .width(240.dp)
                        .height(12.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .shimmerEffect(),
            )
        }
    }
}
