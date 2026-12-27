package com.example.imagefeed.android.features.details

import android.content.res.Configuration
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.preview.CorePreviewFixtures
import com.example.imagefeed.android.theme.derivePhotoAmbientTint
import com.example.imagefeed.android.theme.generatePhotoColorScheme
import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.HistoricalStats
import com.example.imagefeed.model.StatMetric
import com.example.imagefeed.model.StatsValue
import com.example.imagefeed.presentation.details.DetailsSyncState
import com.example.imagefeed.presentation.details.PhotoDetailsContent
import com.example.imagefeed.presentation.details.PhotoDetailsState
import com.example.imagefeed.presentation.details.PhotoStatsState

@Suppress("MagicNumber")
object DetailsPreviewFixtures {
    private val sampleHistoricalValues =
        listOf(
            StatsValue("2026-10-01", 320),
            StatsValue("2026-10-05", 510),
            StatsValue("2026-10-10", 480),
            StatsValue("2026-10-15", 860),
            StatsValue("2026-10-20", 1120),
            StatsValue("2026-10-25", 940),
            StatsValue("2026-10-30", 1380),
        )

    val samplePhotoStats =
        PhotoStats(
            id = CorePreviewFixtures.samplePhoto.id,
            downloads =
                StatMetric(
                    total = 14820,
                    historical = HistoricalStats(change = 1840, values = sampleHistoricalValues),
                ),
            views =
                StatMetric(
                    total = 482900,
                    historical = HistoricalStats(change = 54200, values = sampleHistoricalValues),
                ),
            likes = StatMetric(total = 6420),
        )

    val photoDetailsState =
        PhotoDetailsState(
            isFavorite = true,
            content =
                PhotoDetailsContent.Ready(
                    photo = CorePreviewFixtures.samplePhoto,
                    detailsSync = DetailsSyncState.Idle,
                    stats = PhotoStatsState.Loaded(samplePhotoStats),
                ),
        )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Preview(showBackground = true, widthDp = 360, heightDp = 120, name = "Photo Action Toolbar - Bookmarked")
@Composable
fun PhotoActionToolbarBookmarkedPreview() {
    PreviewScaffold(widthDp = 360, heightDp = 120, darkTheme = false) { _, _ ->
        val scheme = generatePhotoColorScheme(CorePreviewFixtures.samplePhoto.color, isDark = false)
        MaterialTheme(colorScheme = scheme) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                FloatingActionToolbar(
                    photo = CorePreviewFixtures.samplePhoto,
                    isFavorite = true,
                    onTrackDownload = {},
                    onToggleFavorite = {},
                    onShowSnackbar = {},
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Preview(
    showBackground = true,
    widthDp = 360,
    heightDp = 120,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    name = "Photo Action Toolbar - Default Dark",
)
@Composable
fun PhotoActionToolbarDefaultDarkPreview() {
    PreviewScaffold(widthDp = 360, heightDp = 120, darkTheme = true) { _, _ ->
        val scheme = generatePhotoColorScheme(CorePreviewFixtures.samplePhoto.color, isDark = true)
        MaterialTheme(colorScheme = scheme) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                FloatingActionToolbar(
                    photo = CorePreviewFixtures.samplePhoto,
                    isFavorite = false,
                    onTrackDownload = {},
                    onToggleFavorite = {},
                    onShowSnackbar = {},
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Preview(showBackground = true, widthDp = 412, heightDp = 560, name = "Photo Canvas Pane - Compact")
@Composable
fun PhotoCanvasPaneCompactPreview() {
    PreviewScaffold(widthDp = 412, heightDp = 560, darkTheme = false) { sharedScope, visibilityScope ->
        val photo = CorePreviewFixtures.samplePhoto
        val scheme = generatePhotoColorScheme(photo.color, isDark = false)
        val ambientTint = derivePhotoAmbientTint(photo.color, isDark = false)
        MaterialTheme(colorScheme = scheme) {
            PhotoCanvasPane(
                sharedTransitionScope = sharedScope,
                animatedVisibilityScope = visibilityScope,
                photo = photo,
                painter = ColorPainter(ambientTint ?: MaterialTheme.colorScheme.primaryContainer),
                isDualPane = false,
                ambientTint = ambientTint,
                onUserClick = {},
            )
        }
    }
}
