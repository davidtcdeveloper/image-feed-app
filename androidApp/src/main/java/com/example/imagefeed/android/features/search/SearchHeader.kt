package com.example.imagefeed.android.features.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import com.example.imagefeed.android.R
import com.example.imagefeed.android.components.PillTabItem
import com.example.imagefeed.android.components.PillTabRow
import com.example.imagefeed.android.theme.ExpressiveShapeTokens
import com.example.imagefeed.android.theme.MorphPolygonShape
import com.example.imagefeed.presentation.search.SearchColorFilter
import com.example.imagefeed.presentation.search.SearchTab

private val SwatchMorph =
    Morph(
        start = RoundedPolygon.circle(numVertices = 4).normalized(),
        end = ExpressiveShapeTokens.SquirclePolygon,
    )

@Suppress("MagicNumber")
@Composable
fun SearchColorDial(
    selectedColor: SearchColorFilter,
    onSelectColor: (SearchColorFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val colors =
        remember {
            SearchColorFilter.entries.filter { it != SearchColorFilter.ANY }
        }

    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(colors, key = { it.name }) { colorFilter ->
            val isSelected = selectedColor == colorFilter
            val ringBorderWidth by animateDpAsState(
                targetValue = if (isSelected) 2.dp else 0.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "color_selection_ring",
            )
            val ringPadding by animateDpAsState(
                targetValue = if (isSelected) 3.dp else 0.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "color_selection_padding",
            )
            // Selected swatch morphs CircleShape <-> rounded squircle.
            val morphProgress by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "color_selection_morph",
            )
            val swatchShape = MorphPolygonShape(morph = SwatchMorph, percentage = morphProgress)
            val ringColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "color_selection_ring_color",
            )

            val brush =
                remember(colorFilter) {
                    when (colorFilter) {
                        SearchColorFilter.ANY -> SolidColor(Color.Gray)
                        SearchColorFilter.BLACK_AND_WHITE ->
                            Brush.linearGradient(listOf(Color(0xFF1A1A1A), Color(0xFFF0F0F0)))
                        SearchColorFilter.BLACK -> SolidColor(Color.Black)
                        SearchColorFilter.WHITE -> SolidColor(Color.White)
                        SearchColorFilter.YELLOW -> SolidColor(Color(0xFFFFEB3B))
                        SearchColorFilter.ORANGE -> SolidColor(Color(0xFFFF9800))
                        SearchColorFilter.RED -> SolidColor(Color(0xFFF44336))
                        SearchColorFilter.PURPLE -> SolidColor(Color(0xFF9C27B0))
                        SearchColorFilter.MAGENTA -> SolidColor(Color(0xFFE91E63))
                        SearchColorFilter.GREEN -> SolidColor(Color(0xFF4CAF50))
                        SearchColorFilter.TEAL -> SolidColor(Color(0xFF009688))
                        SearchColorFilter.BLUE -> SolidColor(Color(0xFF2196F3))
                    }
                }

            val colorLabel =
                when (colorFilter) {
                    SearchColorFilter.ANY -> stringResource(R.string.search_filter_color_any)
                    SearchColorFilter.BLACK_AND_WHITE -> stringResource(R.string.search_filter_color_bw)
                    SearchColorFilter.BLACK -> stringResource(R.string.search_filter_color_black)
                    SearchColorFilter.WHITE -> stringResource(R.string.search_filter_color_white)
                    SearchColorFilter.YELLOW -> stringResource(R.string.search_filter_color_yellow)
                    SearchColorFilter.ORANGE -> stringResource(R.string.search_filter_color_orange)
                    SearchColorFilter.RED -> stringResource(R.string.search_filter_color_red)
                    SearchColorFilter.PURPLE -> stringResource(R.string.search_filter_color_purple)
                    SearchColorFilter.MAGENTA -> stringResource(R.string.search_filter_color_magenta)
                    SearchColorFilter.GREEN -> stringResource(R.string.search_filter_color_green)
                    SearchColorFilter.TEAL -> stringResource(R.string.search_filter_color_teal)
                    SearchColorFilter.BLUE -> stringResource(R.string.search_filter_color_blue)
                }

            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .semantics {
                            contentDescription = colorLabel
                            role = Role.RadioButton
                            selected = isSelected
                        }.clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val target = if (isSelected) SearchColorFilter.ANY else colorFilter
                            onSelectColor(target)
                        },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(34.dp)
                            .border(
                                width = ringBorderWidth,
                                color = ringColor,
                                shape = swatchShape,
                            ).padding(ringPadding)
                            .clip(swatchShape)
                            .then(
                                if (colorFilter == SearchColorFilter.WHITE && !isSelected) {
                                    Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                } else {
                                    Modifier
                                },
                            ).background(brush),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint =
                                if (colorFilter == SearchColorFilter.WHITE || colorFilter == SearchColorFilter.YELLOW) {
                                    Color.Black
                                } else {
                                    Color.White
                                },
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchTabSelector(
    activeTab: SearchTab,
    onTabSelect: (SearchTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val photosLabel = stringResource(R.string.search_tab_photos)
    val collectionsLabel = stringResource(R.string.search_tab_collections)
    val usersLabel = stringResource(R.string.search_tab_users)
    val tabs =
        remember(photosLabel, collectionsLabel, usersLabel) {
            listOf(
                PillTabItem(id = SearchTab.PHOTOS, label = photosLabel),
                PillTabItem(id = SearchTab.COLLECTIONS, label = collectionsLabel),
                PillTabItem(id = SearchTab.USERS, label = usersLabel),
            )
        }

    PillTabRow(
        tabs = tabs,
        selectedTab = activeTab,
        onTabSelect = onTabSelect,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 4.dp),
    )
}
