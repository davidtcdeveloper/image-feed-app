package com.example.imagefeed.android.features.profile

import android.icu.text.NumberFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.imagefeed.android.R
import com.example.imagefeed.android.adaptive.calculateCollectionMosaicCardWidthPx
import com.example.imagefeed.android.components.PillTabBadge
import com.example.imagefeed.android.components.PillTabItem
import com.example.imagefeed.android.components.PillTabRow
import com.example.imagefeed.android.util.BLURHASH_PLACEHOLDER_WIDTH
import com.example.imagefeed.android.util.bounceClick
import com.example.imagefeed.android.util.rememberBlurHashPlaceholder
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.User
import com.example.imagefeed.presentation.profile.ProfileTab
import java.util.Locale
import com.example.imagefeed.android.core.ui.R as CoreUiR

@Composable
fun ProfileTabSelector(
    activeTab: ProfileTab,
    user: User,
    onTabSelect: (ProfileTab) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    val locale = LocalLocale.current.platformLocale
    val photosLabel = stringResource(R.string.profile_tab_photos)
    val likesLabel = stringResource(R.string.profile_tab_likes)
    val collectionsLabel = stringResource(R.string.profile_tab_collections)
    val insightsLabel = stringResource(R.string.profile_tab_insights)

    val photosBadge = profileTabBadge(count = user.totalPhotos?.let(PillTabBadge::Count) ?: PillTabBadge.None, locale = locale)
    val likesBadge = profileTabBadge(count = user.totalLikes?.let(PillTabBadge::Count) ?: PillTabBadge.None, locale = locale)
    val collectionsBadge =
        profileTabBadge(count = user.totalCollections?.let(PillTabBadge::Count) ?: PillTabBadge.None, locale = locale)

    val tabs =
        remember(
            photosLabel,
            likesLabel,
            collectionsLabel,
            insightsLabel,
            photosBadge,
            likesBadge,
            collectionsBadge,
        ) {
            listOf(
                PillTabItem(
                    id = ProfileTab.PORTFOLIO,
                    label = photosLabel,
                    badge = photosBadge,
                ),
                PillTabItem(
                    id = ProfileTab.LIKES,
                    label = likesLabel,
                    badge = likesBadge,
                ),
                PillTabItem(
                    id = ProfileTab.COLLECTIONS,
                    label = collectionsLabel,
                    badge = collectionsBadge,
                ),
                PillTabItem(
                    id = ProfileTab.INSIGHTS,
                    label = insightsLabel,
                ),
            )
        }

    PillTabRow(
        tabs = tabs,
        selectedTab = activeTab,
        onTabSelect = onTabSelect,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
private fun profileTabBadge(
    count: PillTabBadge,
    locale: Locale,
): PillTabBadge =
    when (count) {
        PillTabBadge.None -> PillTabBadge.None
        is PillTabBadge.Count -> {
            val safeCount = count.value.coerceAtLeast(0)
            val formattedCount = remember(safeCount, locale) { NumberFormat.getIntegerInstance(locale).format(safeCount) }
            val accessibilityText = pluralStringResource(R.plurals.profile_tab_count_accessibility, safeCount, formattedCount)
            PillTabBadge.Count(
                value = safeCount,
                contentDescription = accessibilityText,
            )
        }
    }

@Composable
fun CollectionRowLayout(
    collection: PhotoCollection,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalPlatformContext.current
    val cardWidthPx = calculateCollectionMosaicCardWidthPx()
    val coverPhoto = collection.coverPhoto
    val placeholderPainter = rememberBlurHashPlaceholder(coverPhoto?.blurHash, BLURHASH_PLACEHOLDER_WIDTH, 18)
    val coverUrl =
        remember(coverPhoto?.id, cardWidthPx) {
            coverPhoto?.urls?.getOptimalUrl(cardWidthPx)
        }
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

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier =
            modifier
                .fillMaxWidth()
                .height(200.dp)
                .bounceClick(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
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
            } else {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }

            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(16.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Column {
                    Text(
                        text = collection.title.uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 1.sp,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val photosCount =
                        pluralStringResource(CoreUiR.plurals.collections_photos_count, collection.totalPhotos, collection.totalPhotos)
                    val curatedBy = stringResource(CoreUiR.string.collections_curated_by)
                    Text(
                        text = "$photosCount  ·  $curatedBy ${collection.user.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}
