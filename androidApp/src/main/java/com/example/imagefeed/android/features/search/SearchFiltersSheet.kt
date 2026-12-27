package com.example.imagefeed.android.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.imagefeed.android.R
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.theme.ConnectedToggleGroup
import com.example.imagefeed.presentation.search.SearchColorFilter
import com.example.imagefeed.presentation.search.SearchFilters
import com.example.imagefeed.presentation.search.SearchOrderBy
import com.example.imagefeed.presentation.search.SearchOrientationFilter

@Suppress("MagicNumber")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchFiltersSheet(
    filters: SearchFilters,
    onDismiss: () -> Unit,
    onApply: (SearchFilters) -> Unit,
) {
    var selectedOrderBy by remember { mutableStateOf(filters.orderBy) }
    var selectedOrientation by remember { mutableStateOf(filters.orientation) }
    var selectedColor by remember { mutableStateOf(filters.color) }
    val haptic = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        SearchFiltersSheetContent(
            selectedOrderBy = selectedOrderBy,
            selectedOrientation = selectedOrientation,
            selectedColor = selectedColor,
            onReset = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedOrderBy = SearchOrderBy.RELEVANT
                selectedOrientation = SearchOrientationFilter.ANY
                selectedColor = SearchColorFilter.ANY
            },
            onSelectOrderBy = { orderBy ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedOrderBy = orderBy
            },
            onSelectOrientation = { orientation ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedOrientation = orientation
            },
            onSelectColor = { value ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedColor = value
            },
            onApply = {
                onApply(
                    SearchFilters(
                        orderBy = selectedOrderBy,
                        color = selectedColor,
                        orientation = selectedOrientation,
                        contentFilter = filters.contentFilter,
                    ),
                )
                onDismiss()
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Suppress("MagicNumber", "LongParameterList")
@Composable
private fun SearchFiltersSheetContent(
    selectedOrderBy: SearchOrderBy,
    selectedOrientation: SearchOrientationFilter,
    selectedColor: SearchColorFilter,
    onReset: () -> Unit,
    onSelectOrderBy: (SearchOrderBy) -> Unit,
    onSelectOrientation: (SearchOrientationFilter) -> Unit,
    onSelectColor: (SearchColorFilter) -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.search_filter_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.search_filter_action_reset),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onReset),
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Sort Order Section
        Text(
            stringResource(R.string.search_filter_sort_by),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        ConnectedToggleGroup(
            options =
                listOf(
                    SearchOrderBy.RELEVANT to stringResource(R.string.search_filter_sort_relevant),
                    SearchOrderBy.LATEST to stringResource(R.string.search_filter_sort_latest),
                ),
            selected = selectedOrderBy,
            onSelect = onSelectOrderBy,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Orientation Section
        Text(
            stringResource(R.string.search_filter_orientation),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        ConnectedToggleGroup(
            options =
                listOf(
                    SearchOrientationFilter.ANY to stringResource(R.string.search_filter_orientation_all),
                    SearchOrientationFilter.LANDSCAPE to stringResource(R.string.search_filter_orientation_landscape),
                    SearchOrientationFilter.PORTRAIT to stringResource(R.string.search_filter_orientation_portrait),
                ),
            selected = selectedOrientation,
            onSelect = onSelectOrientation,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Color Section
        Text(
            stringResource(R.string.search_filter_color_tone),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        // Retained LazyRow over Row+horizontalScroll to maintain nested scroll
        // gesture dispatch with ModalBottomSheet drag handling.
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = SearchColorFilter.entries,
                key = { it.name },
            ) { colorFilter ->
                val isSelected = selectedColor == colorFilter
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onSelectColor(colorFilter) },
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    colorFilter.swatchColor() ?: MaterialTheme.colorScheme.surfaceContainerHighest,
                                ).border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color =
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    shape = CircleShape,
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = stringResource(R.string.content_desc_selected),
                                tint =
                                    if (colorFilter == SearchColorFilter.WHITE || colorFilter == SearchColorFilter.YELLOW) {
                                        Color.Black
                                    } else {
                                        Color.White
                                    },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = colorFilter.localizedLabel(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onApply,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.small,
        ) {
            Text(
                stringResource(R.string.search_filter_action_apply),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Suppress("MagicNumber")
private fun SearchColorFilter.swatchColor(): Color? =
    when (this) {
        SearchColorFilter.ANY -> null
        SearchColorFilter.BLACK_AND_WHITE -> Color.Gray
        SearchColorFilter.BLACK -> Color.Black
        SearchColorFilter.WHITE -> Color.White
        SearchColorFilter.YELLOW -> Color(0xFFFFEB3B)
        SearchColorFilter.ORANGE -> Color(0xFFFF9800)
        SearchColorFilter.RED -> Color(0xFFF44336)
        SearchColorFilter.PURPLE -> Color(0xFF9C27B0)
        SearchColorFilter.MAGENTA -> Color(0xFFE91E63)
        SearchColorFilter.GREEN -> Color(0xFF4CAF50)
        SearchColorFilter.TEAL -> Color(0xFF009688)
        SearchColorFilter.BLUE -> Color(0xFF2196F3)
    }

@Composable
private fun SearchColorFilter.localizedLabel(): String =
    when (this) {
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

@Preview(showBackground = true, widthDp = 412, fontScale = 1.0f, name = "Search Filters Sheet - Default")
@Composable
private fun SearchFiltersSheetPreview() {
    SearchFiltersSheetPreviewContent()
}

@Preview(showBackground = true, widthDp = 412, fontScale = 2.0f, name = "Search Filters Sheet - Large Font")
@Composable
private fun SearchFiltersSheetLargeFontPreview() {
    SearchFiltersSheetPreviewContent()
}

@Composable
private fun SearchFiltersSheetPreviewContent() {
    PreviewScaffold(widthDp = 412, heightDp = 640, darkTheme = false) { _, _ ->
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            SearchFiltersSheetContent(
                selectedOrderBy = SearchOrderBy.RELEVANT,
                selectedOrientation = SearchOrientationFilter.ANY,
                selectedColor = SearchColorFilter.BLUE,
                onReset = {},
                onSelectOrderBy = {},
                onSelectOrientation = {},
                onSelectColor = {},
                onApply = {},
            )
        }
    }
}
