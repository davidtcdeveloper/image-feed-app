package com.example.imagefeed.android.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.imagefeed.android.theme.ImageFeedTheme
import kotlinx.coroutines.flow.first

/**
 * Optional trailing badge displayed inside a [PillTabRow] pill chip.
 */
@Immutable
sealed interface PillTabBadge {
    /** Renders no badge alongside the tab label. */
    @Immutable
    data object None : PillTabBadge

    /**
     * Renders a locale-formatted compact numeric badge alongside the tab label.
     * Negative values are clamped to `0` at render time.
     *
     * @param value Numeric count to format with [formatStatValue].
     * @param contentDescription Optional localized accessibility description for the badge only
     *   (for example, `"312 items"`). When non-empty, applied via `clearAndSetSemantics` on the
     *   badge so the parent tab merges label + badge without double-announcement while preserving
     *   `onNodeWithText` matchers for the tab label.
     */
    @Immutable
    data class Count(
        val value: Int,
        val contentDescription: String = "",
    ) : PillTabBadge
}

/**
 * Immutable descriptor for a single tab rendered by [PillTabRow].
 *
 * @param id Strongly-typed tab identifier emitted to `onTabSelect`.
 * @param label Localized visible tab text.
 * @param badge Optional trailing badge ([PillTabBadge.None] by default).
 * @param key Stable lazy-list item key; must be unique across all items passed to [PillTabRow].
 *   Defaults to `id.name` for [Enum] identifiers so overridden `toString()` values never collide.
 */
@Immutable
data class PillTabItem<T : Any>(
    val id: T,
    val label: String,
    val badge: PillTabBadge = PillTabBadge.None,
    val key: String = if (id is Enum<*>) id.name else id.toString(),
)

/**
 * Horizontally scrollable Material 3 Expressive pill tab strip shared across feature screens.
 *
 * Keeps unselected pills capsule-shaped ([CircleShape]) and morphs the selected pill smoothly
 * toward `MaterialTheme.shapes.medium` without layout-width jitter. Automatically centers
 * partially clipped or off-screen selected tabs after the first measured layout pass while
 * leaving already-visible tabs stationary.
 */
@Composable
fun <T : Any> PillTabRow(
    tabs: List<PillTabItem<T>>,
    selectedTab: T,
    onTabSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    val listState = rememberLazyListState()
    val selectedIndex = tabs.indexOfFirst { it.id == selectedTab }

    LaunchedEffect(selectedIndex) {
        if (selectedIndex !in tabs.indices) return@LaunchedEffect
        val layoutInfo =
            snapshotFlow { listState.layoutInfo }
                .first { it.visibleItemsInfo.isNotEmpty() && it.viewportSize.width > 0 }
        val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        val contentEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
        val isFullyVisible =
            visibleItem != null &&
                visibleItem.offset >= 0 &&
                visibleItem.offset + visibleItem.size <= contentEnd
        if (isFullyVisible) return@LaunchedEffect

        if (visibleItem != null) {
            val viewportCenter = contentEnd / 2f
            val itemCenter = visibleItem.offset + visibleItem.size / 2f
            listState.animateScrollBy(itemCenter - viewportCenter)
        } else {
            val viewportWidth = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(0)
            val estimatedItemWidth =
                layoutInfo.visibleItemsInfo.sumOf { it.size } / layoutInfo.visibleItemsInfo.size
            val centerOffset = -((viewportWidth - estimatedItemWidth) / 2).coerceAtLeast(0)
            listState.animateScrollToItem(index = selectedIndex, scrollOffset = centerOffset)
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = contentPadding,
    ) {
        items(
            items = tabs,
            key = { it.key },
        ) { tab ->
            PillTabChip(
                tab = tab,
                isSelected = selectedTab == tab.id,
                onClick = { onTabSelect(tab.id) },
            )
        }
    }
}

private data class InterpolatedCornerShape(
    val unselectedShape: CornerBasedShape,
    val selectedShape: CornerBasedShape,
    val progress: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val maxRadius = minOf(size.width, size.height) / 2f
        val startRadius = unselectedShape.topStart.toPx(size, density).coerceAtMost(maxRadius)
        val endRadius = selectedShape.topStart.toPx(size, density).coerceAtMost(maxRadius)
        val radius = lerp(startRadius, endRadius, progress.coerceIn(0f, 1f))
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radius, radius)))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T : Any> PillTabChip(
    tab: PillTabItem<T>,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val unselectedShape = CircleShape
    val selectedShape = MaterialTheme.shapes.medium
    val selectionProgress by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = spatialSpec,
        label = "tabShapeProgress",
    )
    val chipShape =
        remember(unselectedShape, selectedShape, selectionProgress) {
            InterpolatedCornerShape(
                unselectedShape = unselectedShape,
                selectedShape = selectedShape,
                progress = selectionProgress,
            )
        }
    val containerColor by animateColorAsState(
        targetValue =
            if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = effectsSpec,
        label = "tabContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (isSelected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = effectsSpec,
        label = "tabContentColor",
    )
    val borderColor by animateColorAsState(
        targetValue =
            if (isSelected) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        animationSpec = effectsSpec,
        label = "tabBorderColor",
    )

    Surface(
        selected = isSelected,
        onClick = {
            if (!isSelected) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        shape = chipShape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
        modifier =
            Modifier
                .pointerHoverIcon(PointerIcon.Hand)
                .semantics {
                    role = Role.Tab
                },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = tab.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (val badge = tab.badge) {
                PillTabBadge.None -> Unit
                is PillTabBadge.Count -> {
                    val badgeContainerColor by animateColorAsState(
                        targetValue =
                            if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        animationSpec = effectsSpec,
                        label = "tabBadgeContainerColor",
                    )
                    val badgeContentColor by animateColorAsState(
                        targetValue =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        animationSpec = effectsSpec,
                        label = "tabBadgeContentColor",
                    )
                    val safeCount = badge.value.coerceAtLeast(0)
                    val locale = LocalLocale.current.platformLocale
                    val formattedCount = remember(safeCount, locale) { formatStatValue(safeCount, locale) }
                    val badgeModifier =
                        if (badge.contentDescription.isNotEmpty()) {
                            Modifier.clearAndSetSemantics {
                                contentDescription = badge.contentDescription
                            }
                        } else {
                            Modifier
                        }
                    Badge(
                        modifier = badgeModifier,
                        containerColor = badgeContainerColor,
                        contentColor = badgeContentColor,
                    ) {
                        Text(
                            text = formattedCount,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, name = "PillTabRow - Light Unbadged")
@Composable
fun PillTabRowLightPreview() {
    ImageFeedTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            PillTabRow(
                tabs =
                    listOf(
                        PillTabItem(id = "photos", label = "Photos"),
                        PillTabItem(id = "collections", label = "Collections"),
                        PillTabItem(id = "users", label = "Users"),
                    ),
                selectedTab = "photos",
                onTabSelect = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, name = "PillTabRow - Dark Badged")
@Composable
fun PillTabRowDarkBadgedPreview() {
    ImageFeedTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            PillTabRow(
                tabs =
                    listOf(
                        PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(312)),
                        PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                        PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                        PillTabItem(id = "insights", label = "Insights"),
                    ),
                selectedTab = "likes",
                onTabSelect = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 260, name = "PillTabRow - Narrow Overflow")
@Composable
fun PillTabRowNarrowOverflowPreview() {
    ImageFeedTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            PillTabRow(
                tabs =
                    listOf(
                        PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(312)),
                        PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                        PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                        PillTabItem(id = "insights", label = "Insights"),
                    ),
                selectedTab = "collections",
                onTabSelect = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 320, fontScale = 1.5f, name = "PillTabRow - Large Font Scale")
@Composable
fun PillTabRowLargeFontPreview() {
    ImageFeedTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            PillTabRow(
                tabs =
                    listOf(
                        PillTabItem(id = "photos", label = "Photos"),
                        PillTabItem(id = "collections", label = "Collections"),
                        PillTabItem(id = "users", label = "Users"),
                    ),
                selectedTab = "collections",
                onTabSelect = {},
            )
        }
    }
}
