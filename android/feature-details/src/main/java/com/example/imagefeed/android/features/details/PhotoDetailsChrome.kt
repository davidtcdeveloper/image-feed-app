package com.example.imagefeed.android.features.details

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.imagefeed.android.designsystem.MatteSurface
import com.example.imagefeed.android.designsystem.SurfaceTokens
import com.example.imagefeed.android.feature.details.R
import com.example.imagefeed.android.theme.ExpressiveLoadingIndicator
import com.example.imagefeed.model.Photo
import com.example.imagefeed.android.core.ui.R as CoreUiR

private const val TOP_STATUS_SCRIM_ALPHA = 0.28f
private val TOP_ORB_SIZE = 40.dp
private val TOP_STATUS_SCRIM_EXTENSION = 48.dp

@Composable
internal fun FloatingTopOrbs(
    statusBarTopPadding: Dp,
    photo: Photo?,
    showInspectToggle: Boolean,
    isInspectorVisible: Boolean,
    onBack: () -> Unit,
    onToggleInspector: () -> Unit,
    onOpenInWeb: (Photo) -> Unit,
    modifier: Modifier = Modifier,
    showDetachButton: Boolean = false,
    onDetach: ((Photo) -> Unit)? = null,
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val topScrimBrush =
        remember(surfaceColor) {
            Brush.verticalGradient(
                0f to surfaceColor.copy(alpha = TOP_STATUS_SCRIM_ALPHA),
                1f to Color.Transparent,
            )
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(topScrimBrush)
                .heightIn(min = statusBarTopPadding + TOP_STATUS_SCRIM_EXTENSION),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = statusBarTopPadding + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopOrbButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(CoreUiR.string.content_desc_back),
                onClick = onBack,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showInspectToggle) {
                    TopOrbButton(
                        icon = if (isInspectorVisible) Icons.Filled.Info else Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.details_action_inspect_accessibility),
                        onClick = onToggleInspector,
                        modifier = Modifier.testTag(PHOTO_DETAILS_INSPECT_ORB_TAG),
                    )
                }

                if (showDetachButton && photo != null && onDetach != null) {
                    TopOrbButton(
                        icon = Icons.Outlined.PictureInPictureAlt,
                        contentDescription = stringResource(R.string.details_action_detach_window),
                        onClick = { onDetach(photo) },
                        modifier = Modifier.testTag(PHOTO_DETAILS_DETACH_ORB_TAG),
                    )
                }

                if (photo != null) {
                    TopOrbButton(
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.details_action_open_web),
                        onClick = { onOpenInWeb(photo) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TopOrbButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MatteSurface(
        modifier = modifier.size(TOP_ORB_SIZE),
        shape = CircleShape,
        color = SurfaceTokens.matteScrimPillColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = SurfaceTokens.matteBorder(),
    ) {
        IconButton(
            onClick = onClick,
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerHoverIcon(PointerIcon.Hand),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun PhotoDetailsLoadingState(topPadding: Dp) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = topPadding),
        contentAlignment = Alignment.Center,
    ) {
        ExpressiveLoadingIndicator()
    }
}

@Composable
internal fun PhotoDetailsErrorState(
    errorMessage: String,
    topPadding: Dp,
    onRetry: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = topPadding)
                .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.details_error_photo),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(stringResource(CoreUiR.string.action_retry))
        }
    }
}

@Composable
internal fun HiddenAttributionPill(
    photo: Photo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalPlatformContext.current
    MatteSurface(
        modifier = modifier.testTag(PHOTO_HIDDEN_ATTRIBUTION_PILL_TAG),
        shape = CircleShape,
        color = SurfaceTokens.matteScrimPillColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = SurfaceTokens.matteBorder(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .clickable(onClick = onClick)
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
            Image(
                painter = avatarPainter,
                contentDescription = stringResource(R.string.content_desc_photographer_avatar),
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(32.dp)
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
