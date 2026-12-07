package com.example.imagefeed.android.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.preview.ExperimentalGlancePreviewApi
import androidx.glance.preview.Preview
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.toBitmap
import com.example.imagefeed.android.R
import com.example.imagefeed.android.preview.CorePreviewFixtures
import com.example.imagefeed.model.Photo
import com.example.imagefeed.widget.di.WidgetMetroHelper

private val SMALL_WIDGET_SIZE = DpSize(120.dp, 120.dp)
private val MEDIUM_WIDGET_SIZE = DpSize(240.dp, 120.dp)
private val LARGE_WIDGET_SIZE = DpSize(240.dp, 240.dp)
private val WIDGET_CORNER_RADIUS = 16.dp
private val REFRESH_BUTTON_SIZE = 32.dp
private val REFRESH_ICON_SIZE = 18.dp
private const val SCRIM_COLOR_HEX = 0x99000000L
private const val BUTTON_COLOR_HEX = 0x66000000L
private val SCRIM_BACKGROUND_COLOR = Color(SCRIM_COLOR_HEX)
private val BUTTON_BACKGROUND_COLOR = Color(BUTTON_COLOR_HEX)
private val OVERLAY_TEXT_COLOR = Color.White

class DailyPhotoGlanceWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode =
        SizeMode.Responsive(
            setOf(
                SMALL_WIDGET_SIZE,
                MEDIUM_WIDGET_SIZE,
                LARGE_WIDGET_SIZE,
            ),
        )

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent {
            val prefs = currentState<Preferences>()
            val photoJson = prefs[DailyPhotoWidgetPrefs.PHOTO_JSON_KEY].orEmpty()
            val isLoading = prefs[DailyPhotoWidgetPrefs.IS_LOADING_KEY] ?: false
            val hasError = prefs[DailyPhotoWidgetPrefs.HAS_ERROR_KEY] ?: false

            val photoState =
                remember(photoJson) {
                    toWidgetPhotoUiState(WidgetMetroHelper.decodeCachedPhoto(photoJson))
                }

            val size = LocalSize.current
            val density = context.resources.displayMetrics.density
            val bounds =
                remember(size, density) {
                    computeWidgetImageBounds(
                        widthDp = size.width.value,
                        heightDp = size.height.value,
                        density = density,
                    )
                }

            val photoId = (photoState as? WidgetPhotoUiState.Loaded)?.photo?.id.orEmpty()
            var bitmapState by remember(photoId, bounds) {
                val initialState: WidgetBitmapState =
                    if (photoState is WidgetPhotoUiState.Loaded) {
                        WidgetBitmapState.Loading
                    } else {
                        WidgetBitmapState.Unavailable
                    }
                mutableStateOf(initialState)
            }

            LaunchedEffect(photoId, bounds) {
                bitmapState =
                    when (photoState) {
                        is WidgetPhotoUiState.Loaded -> {
                            loadWidgetBitmap(context = context, photo = photoState.photo, bounds = bounds)
                        }
                        WidgetPhotoUiState.Empty -> WidgetBitmapState.Unavailable
                    }
            }

            GlanceTheme {
                DailyPhotoWidgetContent(
                    photoState = photoState,
                    bitmapState = bitmapState,
                    isLoading = isLoading,
                    hasError = hasError,
                    widgetSize = size,
                )
            }
        }
    }

    private suspend fun loadWidgetBitmap(
        context: Context,
        photo: Photo,
        bounds: WidgetImageBounds,
    ): WidgetBitmapState {
        val url = photo.urls.getOptimalUrl(targetWidthPx = bounds.widthPx, quality = WIDGET_IMAGE_QUALITY)
        val request =
            ImageRequest
                .Builder(context)
                .data(url)
                .size(bounds.widthPx, bounds.heightPx)
                .diskCachePolicy(CachePolicy.DISABLED)
                .allowHardware(false)
                .allowRgb565(true)
                .build()
        val result = SingletonImageLoader.get(context).execute(request)
        val bitmap = (result as? SuccessResult)?.image?.toBitmap()
        return if (bitmap != null) {
            WidgetBitmapState.Loaded(bitmap)
        } else {
            WidgetBitmapState.Unavailable
        }
    }
}

@Composable
internal fun DailyPhotoWidgetContent(
    photoState: WidgetPhotoUiState,
    bitmapState: WidgetBitmapState,
    isLoading: Boolean,
    hasError: Boolean,
    widgetSize: DpSize,
) {
    val isCompact = widgetSize.width < MEDIUM_WIDGET_SIZE.width

    Box(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .cornerRadius(WIDGET_CORNER_RADIUS)
                .background(GlanceTheme.colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when (photoState) {
            is WidgetPhotoUiState.Loaded -> {
                WidgetPhotoLayer(
                    photo = photoState.photo,
                    bitmapState = bitmapState,
                    isLoading = isLoading,
                    isCompact = isCompact,
                )
            }
            WidgetPhotoUiState.Empty -> {
                WidgetEmptyOrErrorContent(
                    isLoading = isLoading,
                    hasError = hasError,
                )
            }
        }
    }
}

@Composable
private fun WidgetPhotoLayer(
    photo: Photo,
    bitmapState: WidgetBitmapState,
    isLoading: Boolean,
    isCompact: Boolean,
) {
    val context = LocalContext.current
    val deepLinkIntent =
        Intent(
            Intent.ACTION_VIEW,
            Uri.parse(buildWidgetPhotoDeepLinkUri(photo.id)),
        ).apply {
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    val photoAccessibility =
        context.getString(R.string.widget_daily_photo_image_accessibility, photo.user.name)

    when (bitmapState) {
        is WidgetBitmapState.Loaded -> {
            Image(
                provider = ImageProvider(bitmapState.bitmap),
                contentDescription = photoAccessibility,
                contentScale = ContentScale.Crop,
                modifier =
                    GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity(deepLinkIntent)),
            )
        }
        WidgetBitmapState.Loading, WidgetBitmapState.Unavailable -> {
            Box(
                modifier =
                    GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.surfaceVariant)
                        .clickable(actionStartActivity(deepLinkIntent)),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading || bitmapState is WidgetBitmapState.Loading) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    Column(
        modifier = GlanceModifier.fillMaxSize(),
    ) {
        Spacer(modifier = GlanceModifier.defaultWeight())
        WidgetAttributionBar(
            photographerName = photo.user.name,
            isCompact = isCompact,
            isLoading = isLoading,
        )
    }
}

@Composable
private fun WidgetAttributionBar(
    photographerName: String,
    isCompact: Boolean,
    isLoading: Boolean,
) {
    val context = LocalContext.current
    val attributionText =
        if (isCompact) {
            photographerName
        } else {
            context.getString(R.string.widget_daily_photo_attribution_prefix, photographerName)
        }
    val refreshAccessibility = context.getString(R.string.widget_daily_photo_refresh_accessibility)

    Row(
        modifier =
            GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(SCRIM_BACKGROUND_COLOR))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = attributionText,
            maxLines = 1,
            style =
                TextStyle(
                    color = ColorProvider(OVERLAY_TEXT_COLOR),
                    fontSize = if (isCompact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
            modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(modifier = GlanceModifier.width(8.dp))
        Box(
            modifier =
                GlanceModifier
                    .size(REFRESH_BUTTON_SIZE)
                    .cornerRadius(REFRESH_BUTTON_SIZE / 2)
                    .background(ColorProvider(BUTTON_BACKGROUND_COLOR))
                    .clickable(actionRunCallback<RefreshDailyPhotoAction>()),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = GlanceModifier.size(REFRESH_ICON_SIZE),
                    color = ColorProvider(OVERLAY_TEXT_COLOR),
                )
            } else {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = refreshAccessibility,
                    colorFilter = ColorFilter.tint(ColorProvider(OVERLAY_TEXT_COLOR)),
                    modifier = GlanceModifier.size(REFRESH_ICON_SIZE),
                )
            }
        }
    }
}

@Composable
private fun WidgetEmptyOrErrorContent(
    isLoading: Boolean,
    hasError: Boolean,
) {
    val context = LocalContext.current
    val message =
        if (hasError && !isLoading) {
            context.getString(R.string.widget_daily_photo_error)
        } else {
            context.getString(R.string.widget_daily_photo_loading)
        }
    val refreshAccessibility = context.getString(R.string.widget_daily_photo_refresh_accessibility)

    Column(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLoading) {
            CircularProgressIndicator()
            Spacer(modifier = GlanceModifier.height(8.dp))
        }
        Text(
            text = message,
            maxLines = 3,
            style =
                TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
        )
        if (!isLoading) {
            Spacer(modifier = GlanceModifier.height(8.dp))
            Box(
                modifier =
                    GlanceModifier
                        .size(REFRESH_BUTTON_SIZE)
                        .cornerRadius(REFRESH_BUTTON_SIZE / 2)
                        .background(GlanceTheme.colors.primary)
                        .clickable(actionRunCallback<RefreshDailyPhotoAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = refreshAccessibility,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                    modifier = GlanceModifier.size(REFRESH_ICON_SIZE),
                )
            }
        }
    }
}

@OptIn(ExperimentalGlancePreviewApi::class)
@Preview(widthDp = 120, heightDp = 120)
@Composable
private fun DailyPhotoWidgetSmallPreview() {
    GlanceTheme {
        DailyPhotoWidgetContent(
            photoState = WidgetPhotoUiState.Loaded(CorePreviewFixtures.samplePhotos.first()),
            bitmapState = WidgetBitmapState.Unavailable,
            isLoading = false,
            hasError = false,
            widgetSize = SMALL_WIDGET_SIZE,
        )
    }
}

@OptIn(ExperimentalGlancePreviewApi::class)
@Preview(widthDp = 240, heightDp = 120)
@Composable
private fun DailyPhotoWidgetMediumPreview() {
    GlanceTheme {
        DailyPhotoWidgetContent(
            photoState = WidgetPhotoUiState.Loaded(CorePreviewFixtures.samplePhotos.first()),
            bitmapState = WidgetBitmapState.Unavailable,
            isLoading = false,
            hasError = false,
            widgetSize = MEDIUM_WIDGET_SIZE,
        )
    }
}

@OptIn(ExperimentalGlancePreviewApi::class)
@Preview(widthDp = 240, heightDp = 240)
@Composable
private fun DailyPhotoWidgetLargePreview() {
    GlanceTheme {
        DailyPhotoWidgetContent(
            photoState = WidgetPhotoUiState.Loaded(CorePreviewFixtures.samplePhotos.first()),
            bitmapState = WidgetBitmapState.Unavailable,
            isLoading = false,
            hasError = false,
            widgetSize = LARGE_WIDGET_SIZE,
        )
    }
}
