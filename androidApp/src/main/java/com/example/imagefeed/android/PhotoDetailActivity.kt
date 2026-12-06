package com.example.imagefeed.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.example.imagefeed.android.adaptive.ProvideAdaptiveLayoutInfo
import com.example.imagefeed.android.navigation.AppRoute
import com.example.imagefeed.android.navigation.collectionDetailsEntry
import com.example.imagefeed.android.navigation.photoDetailsEntry
import com.example.imagefeed.android.navigation.searchEntry
import com.example.imagefeed.android.navigation.userProfileEntry
import com.example.imagefeed.android.theme.ImageFeedTheme
import com.example.imagefeed.di.MetroHelper
import com.example.imagefeed.model.PhotoCollection

internal const val DETACH_URI_SCHEME = "imagefeed"
internal const val DETACH_URI_HOST = "photo"
private const val KEY_RESET_SEQ = "detached_photo_reset_seq"

internal fun extractDetachedPhotoId(
    scheme: String?,
    host: String?,
    pathSegments: List<String>,
): String? =
    if (scheme == DETACH_URI_SCHEME && host == DETACH_URI_HOST && pathSegments.size == 1) {
        pathSegments.first().trim().takeIf { it.isNotEmpty() }
    } else {
        null
    }

internal fun extractDetachedPhotoId(uri: Uri?): String? =
    if (uri == null) {
        null
    } else {
        extractDetachedPhotoId(
            scheme = uri.scheme,
            host = uri.host,
            pathSegments = uri.pathSegments.orEmpty(),
        )
    }

internal fun extractDetachedPhotoId(intent: Intent?): String? = extractDetachedPhotoId(intent?.data)

internal fun buildDetachPhotoIntent(
    context: Context,
    photoId: String,
): Intent {
    val uri =
        Uri
            .Builder()
            .scheme(DETACH_URI_SCHEME)
            .authority(DETACH_URI_HOST)
            .appendPath(photoId)
            .build()
    return Intent(context, PhotoDetailActivity::class.java).apply {
        data = uri
        addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                Intent.FLAG_ACTIVITY_NEW_DOCUMENT or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
    }
}

private data class DetachedPhotoRequest(
    val photoId: String,
    val resetSeq: Long,
)

class PhotoDetailActivity : ComponentActivity() {
    private var photoRequestState by mutableStateOf<DetachedPhotoRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val initialPhotoId = extractDetachedPhotoId(intent)
        if (initialPhotoId == null) {
            finish()
            return
        }

        val initialSeq = savedInstanceState?.getLong(KEY_RESET_SEQ) ?: 0L
        photoRequestState = DetachedPhotoRequest(photoId = initialPhotoId, resetSeq = initialSeq)

        setContent {
            val request = photoRequestState ?: return@setContent
            ImageFeedTheme {
                ProvideAdaptiveLayoutInfo(activity = this@PhotoDetailActivity) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        DetachedPhotoNavigationHost(
                            request = request,
                            onFinish = { finish() },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val nextPhotoId = extractDetachedPhotoId(intent) ?: return
        setIntent(intent)
        val nextSeq = (photoRequestState?.resetSeq ?: 0L) + 1L
        photoRequestState = DetachedPhotoRequest(photoId = nextPhotoId, resetSeq = nextSeq)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        photoRequestState?.let { outState.putLong(KEY_RESET_SEQ, it.resetSeq) }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DetachedPhotoNavigationHost(
    request: DetachedPhotoRequest,
    onFinish: () -> Unit,
) {
    val backStack: NavBackStack<NavKey> = rememberNavBackStack(AppRoute.PhotoDetails(request.photoId))
    var lastHandledResetSeq by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(request.resetSeq) {
        if (request.resetSeq > lastHandledResetSeq) {
            lastHandledResetSeq = request.resetSeq
            while (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
            val targetRoot = AppRoute.PhotoDetails(request.photoId)
            if (backStack.firstOrNull() != targetRoot) {
                if (backStack.isEmpty()) {
                    backStack.add(targetRoot)
                } else {
                    backStack[0] = targetRoot
                }
            }
        }
    }

    val onBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        } else {
            onFinish()
        }
    }

    SharedTransitionLayout {
        val sharedTransitionScope = this
        val entries =
            buildDetachedNavigationEntries(
                backStack = backStack,
                sharedTransitionScope = sharedTransitionScope,
                onBack = onBack,
            )

        NavDisplay(
            entries = entries,
            onBack = onBack,
            sharedTransitionScope = sharedTransitionScope,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun buildDetachedNavigationEntries(
    backStack: NavBackStack<NavKey>,
    sharedTransitionScope: SharedTransitionScope,
    onBack: () -> Unit,
): List<NavEntry<NavKey>> {
    val decorators =
        listOf(
            rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
            rememberViewModelStoreNavEntryDecorator<NavKey>(),
        )
    return rememberDecoratedNavEntries(
        backStack = backStack,
        entryDecorators = decorators,
        entryProvider =
            entryProvider {
                photoDetailsEntry(
                    sharedTransitionScope = sharedTransitionScope,
                    isInDetachedWindow = true,
                    onBack = onBack,
                    onUserClick = { user ->
                        MetroHelper.seedUserPreview(user)
                        backStack.add(AppRoute.UserProfile(user.username))
                    },
                    onTagClick = { tag ->
                        backStack.add(AppRoute.Search(query = tag))
                    },
                    onDetachFactory = null,
                )
                userProfileEntry(
                    sharedTransitionScope = sharedTransitionScope,
                    onBack = onBack,
                    onPhotoClick = { photo ->
                        MetroHelper.seedPhotoPreview(photo)
                        backStack.add(AppRoute.PhotoDetails(photo.id))
                    },
                    onCollectionClick = { collection ->
                        MetroHelper.seedCollectionPreview(collection)
                        backStack.add(AppRoute.CollectionDetails(collection.id))
                    },
                    onUserClick = { user ->
                        MetroHelper.seedUserPreview(user)
                        backStack.add(AppRoute.UserProfile(user.username))
                    },
                )
                searchEntry(
                    sharedTransitionScope = sharedTransitionScope,
                    reselectEvents = null,
                    onBack = onBack,
                    onPhotoClick = { photo ->
                        MetroHelper.seedPhotoPreview(photo)
                        backStack.add(AppRoute.PhotoDetails(photo.id))
                    },
                    onUserClick = { user ->
                        MetroHelper.seedUserPreview(user)
                        backStack.add(AppRoute.UserProfile(user.username))
                    },
                    onCollectionClick = { collection ->
                        MetroHelper.seedCollectionPreview(
                            PhotoCollection(
                                id = collection.id,
                                title = collection.title,
                                description = collection.description,
                                totalPhotos = collection.totalPhotos,
                                coverPhoto = collection.coverPhoto,
                                user = collection.user,
                                links = collection.links,
                            ),
                        )
                        backStack.add(AppRoute.CollectionDetails(collection.id))
                    },
                )
                collectionDetailsEntry(
                    sharedTransitionScope = sharedTransitionScope,
                    onBack = onBack,
                    onPhotoClick = { photo ->
                        MetroHelper.seedPhotoPreview(photo)
                        backStack.add(AppRoute.PhotoDetails(photo.id))
                    },
                    onCollectionClick = { id ->
                        backStack.add(AppRoute.CollectionDetails(id))
                    },
                    onUserClick = { user ->
                        MetroHelper.seedUserPreview(user)
                        backStack.add(AppRoute.UserProfile(user.username))
                    },
                )
            },
    )
}
