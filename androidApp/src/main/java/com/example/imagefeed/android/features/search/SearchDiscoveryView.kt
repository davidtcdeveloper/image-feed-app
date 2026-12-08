package com.example.imagefeed.android.features.search

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.imagefeed.android.R
import com.example.imagefeed.android.adaptive.LocalAdaptiveLayoutInfo
import com.example.imagefeed.android.adaptive.calculateBottomContentPadding
import com.example.imagefeed.android.designsystem.MatteSurface
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.util.bounceClick

private const val TOPIC_SCRIM_TOP_ALPHA = 0.15f
private const val TOPIC_SCRIM_BOTTOM_ALPHA = 0.58f
private const val TOPIC_WATERMARK_ALPHA = 0.16f
private val TOPIC_CARD_MIN_HEIGHT = 72.dp
private val TOPIC_WATERMARK_SIZE = 38.dp
private val TOPIC_WATERMARK_OFFSET_X = 4.dp
private val TOPIC_WATERMARK_OFFSET_Y = 6.dp
private val TOPIC_LABEL_PADDING = 12.dp

private data class PopularTopic(
    val query: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val gradientColors: List<Color>,
)

@Suppress("MagicNumber")
private val POPULAR_TOPICS =
    listOf(
        PopularTopic(
            query = "nature",
            labelRes = R.string.search_topic_nature,
            icon = Icons.Default.Eco,
            gradientColors = listOf(Color(0xFF134E5E), Color(0xFF71B280)),
        ),
        PopularTopic(
            query = "travel",
            labelRes = R.string.search_topic_travel,
            icon = Icons.Default.Flight,
            gradientColors = listOf(Color(0xFF2B5876), Color(0xFF4E4376)),
        ),
        PopularTopic(
            query = "architecture",
            labelRes = R.string.search_topic_architecture,
            icon = Icons.Default.Apartment,
            gradientColors = listOf(Color(0xFF3A6073), Color(0xFF16222F)),
        ),
        PopularTopic(
            query = "wallpapers",
            labelRes = R.string.search_topic_wallpapers,
            icon = Icons.Default.AutoAwesome,
            gradientColors = listOf(Color(0xFF614385), Color(0xFF516395)),
        ),
        PopularTopic(
            query = "neon",
            labelRes = R.string.search_topic_neon,
            icon = Icons.Default.Bolt,
            gradientColors = listOf(Color(0xFFFF007F), Color(0xFF7928CA)),
        ),
        PopularTopic(
            query = "minimalist",
            labelRes = R.string.search_topic_minimalist,
            icon = Icons.Default.Contrast,
            gradientColors = listOf(Color(0xFF232526), Color(0xFF414345)),
        ),
        PopularTopic(
            query = "urban",
            labelRes = R.string.search_topic_urban,
            icon = Icons.Default.DirectionsCar,
            gradientColors = listOf(Color(0xFF4B6CB7), Color(0xFF182848)),
        ),
        PopularTopic(
            query = "textures",
            labelRes = R.string.search_topic_textures,
            icon = Icons.Default.Layers,
            gradientColors = listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)),
        ),
    )

@Composable
fun SearchSuggestionsAndHistory(
    history: List<String>,
    onItemClick: (String) -> Unit,
    onDeleteClick: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                    bottom = calculateBottomContentPadding(16.dp),
                ).verticalScroll(rememberScrollState()),
    ) {
        if (history.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.search_section_recents),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
                Text(
                    stringResource(R.string.search_action_clear_all),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.bounceClick { onClearAll() },
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            history.forEach { item ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .bounceClick { onItemClick(item) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.content_desc_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = item,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = { onDeleteClick(item) },
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(R.string.content_desc_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        Text(
            stringResource(R.string.search_section_popular_topics),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))

        val isCompact = LocalAdaptiveLayoutInfo.current.isCompactWidth
        Grid(
            modifier = Modifier.fillMaxWidth(),
            config = {
                repeat(if (isCompact) 2 else 4) { column(1.fr) }
                gap(10.dp)
            },
        ) {
            POPULAR_TOPICS.forEach { topic ->
                PopularTopicCard(
                    label = stringResource(topic.labelRes),
                    icon = topic.icon,
                    gradientColors = topic.gradientColors,
                    onClick = { onItemClick(topic.query) },
                )
            }
        }
    }
}

@Composable
private fun PopularTopicCard(
    label: String,
    icon: ImageVector,
    gradientColors: List<Color>,
    onClick: () -> Unit,
) {
    MatteSurface(
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        contentColor = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = TOPIC_CARD_MIN_HEIGHT)
                .bounceClick(onClick = onClick),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = TOPIC_CARD_MIN_HEIGHT)
                    .background(Brush.linearGradient(colors = gradientColors))
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Black.copy(alpha = TOPIC_SCRIM_TOP_ALPHA),
                                    Color.Black.copy(alpha = TOPIC_SCRIM_BOTTOM_ALPHA),
                                ),
                        ),
                    ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = TOPIC_WATERMARK_ALPHA),
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = TOPIC_WATERMARK_OFFSET_X, y = TOPIC_WATERMARK_OFFSET_Y)
                        .size(TOPIC_WATERMARK_SIZE),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(TOPIC_LABEL_PADDING),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, fontScale = 2.0f, name = "Search Discovery - Large Font")
@Composable
private fun SearchDiscoveryLargeFontPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { _, _ ->
        SearchSuggestionsAndHistory(
            history = listOf("alpine mist", "minimalist architecture"),
            onItemClick = {},
            onDeleteClick = {},
            onClearAll = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 200, fontScale = 2.0f, name = "Popular Topic Tile - Wrapping Large Font")
@Composable
private fun PopularTopicTileWrappingLargeFontPreview() {
    PreviewScaffold(widthDp = 200, heightDp = 240, darkTheme = false) { _, _ ->
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PopularTopicCard(
                label = "Minimalist Architecture & Landscapes",
                icon = Icons.Default.Apartment,
                gradientColors = POPULAR_TOPICS.first { it.query == "architecture" }.gradientColors,
                onClick = {},
            )
            PopularTopicCard(
                label = stringResource(R.string.search_topic_nature),
                icon = Icons.Default.Eco,
                gradientColors = POPULAR_TOPICS.first { it.query == "nature" }.gradientColors,
                onClick = {},
            )
        }
    }
}
