package com.example.imagefeed.android

import android.annotation.SuppressLint
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import com.example.imagefeed.android.adaptive.LocalAdaptiveLayoutInfo
import com.example.imagefeed.android.adaptive.ProvideAdaptiveLayoutInfo
import com.example.imagefeed.android.designsystem.ExpressiveNavigationRail
import com.example.imagefeed.android.designsystem.FloatingBottomNavigationBar
import com.example.imagefeed.android.designsystem.NavigationDestinationItem
import com.example.imagefeed.android.features.search.SearchFocusConfig
import com.example.imagefeed.android.navigation.AppRoute
import com.example.imagefeed.android.navigation.DeepLinkParser
import com.example.imagefeed.android.navigation.DesktopShortcuts
import com.example.imagefeed.android.navigation.NavigationState
import com.example.imagefeed.android.navigation.Navigator
import com.example.imagefeed.android.navigation.TOP_LEVEL_DESTINATIONS
import com.example.imagefeed.android.navigation.collectionsSection
import com.example.imagefeed.android.navigation.favoritesSection
import com.example.imagefeed.android.navigation.feedSection
import com.example.imagefeed.android.navigation.photoDetailsSection
import com.example.imagefeed.android.navigation.rememberAppNavigationState
import com.example.imagefeed.android.navigation.searchSection
import com.example.imagefeed.android.navigation.userProfileSection
import com.example.imagefeed.android.theme.ImageFeedTheme
import com.example.imagefeed.android.util.localizedMessage
import com.example.imagefeed.di.MetroHelper
import com.example.imagefeed.presentation.random.RandomPhotoEffect
import com.example.imagefeed.presentation.random.RandomPhotoIntent
import com.example.imagefeed.presentation.random.RandomPhotoState
import com.example.imagefeed.presentation.random.RandomPhotoViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.sqrt
import android.view.KeyEvent as AndroidKeyEvent

private const val TRANSITION_SLIDE_FRACTION = 0.15f
private const val SHAKE_THRESHOLD = 800
private const val SHAKE_SAMPLE_INTERVAL_MS = 100L
private const val SHAKE_SPEED_SCALE = 10_000f

private data class PendingDeepLink(
    val photoId: String,
    val nonce: Long,
)

private data class MainShellCallbacks(
    val onDeepLinkConsumed: (Long) -> Unit,
    val onRegisterShake: ((() -> Unit)?) -> Unit,
    val onRegisterShortcutHandler: ((DesktopShortcuts.Action) -> Boolean) -> Unit,
    val onTextInputFocusChanged: (Boolean) -> Unit,
    val onSystemBack: () -> Unit,
    val onExitApp: () -> Unit,
)

class MainActivity : ComponentActivity() {
    private var sensorManager: SensorManager? = null
    private var shakeDetector: ShakeDetector? = null
    private var onShakeDetected: (() -> Unit)? = null
    private var pendingDeepLink by mutableStateOf<PendingDeepLink?>(null)
    private var deepLinkNonce = 0L
    private var handleDesktopShortcut: (DesktopShortcuts.Action) -> Boolean = { false }
    private var isTextInputFocused = false
    private var consumedEscapeDown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            handleDeepLinkIntent(intent)
        }

        sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager
        shakeDetector = ShakeDetector { onShakeDetected?.invoke() }

        setContent {
            ImageFeedTheme {
                ProvideAdaptiveLayoutInfo(activity = this@MainActivity) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        MainAppShell(
                            pendingDeepLink = pendingDeepLink,
                            callbacks =
                                MainShellCallbacks(
                                    onDeepLinkConsumed = { consumedNonce ->
                                        if (pendingDeepLink?.nonce == consumedNonce) {
                                            pendingDeepLink = null
                                        }
                                    },
                                    onRegisterShake = { handler -> onShakeDetected = handler },
                                    onRegisterShortcutHandler = { handler -> handleDesktopShortcut = handler },
                                    onTextInputFocusChanged = { focused -> isTextInputFocused = focused },
                                    onSystemBack = { onBackPressedDispatcher.onBackPressed() },
                                    onExitApp = { finish() },
                                ),
                        )
                    }
                }
            }
        }
    }

    // Activity.dispatchKeyEvent is a public framework API; androidx.core.app.ComponentActivity marks its override @RestrictTo.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: AndroidKeyEvent): Boolean {
        val noModifiers = !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
        var handled = false
        if (event.keyCode == AndroidKeyEvent.KEYCODE_ESCAPE) {
            if (event.action == AndroidKeyEvent.ACTION_DOWN && noModifiers) {
                handled = handleDesktopShortcut(DesktopShortcuts.Action.BACK_OR_COLLAPSE)
                consumedEscapeDown = handled
            } else if (event.action == AndroidKeyEvent.ACTION_UP && consumedEscapeDown) {
                consumedEscapeDown = false
                handled = true
            } else if (event.action == AndroidKeyEvent.ACTION_DOWN) {
                consumedEscapeDown = false
            }
        }
        if (!handled && super.dispatchKeyEvent(event)) {
            handled = true
        } else if (!handled && event.action == AndroidKeyEvent.ACTION_DOWN) {
            val action =
                DesktopShortcuts.resolve(
                    DesktopShortcuts.KeyInput(
                        key = Key(event.keyCode),
                        utf16CodePoint = event.unicodeChar,
                        isCtrlPressed = event.isCtrlPressed,
                        isAltPressed = event.isAltPressed,
                        isMetaPressed = event.isMetaPressed,
                        isShiftPressed = event.isShiftPressed,
                        isTextInputFocused = isTextInputFocused,
                    ),
                )
            handled = action != DesktopShortcuts.Action.NONE && handleDesktopShortcut(action)
        }
        return handled
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val photoId = DeepLinkParser.parsePhotoId(intent) ?: return
        pendingDeepLink = PendingDeepLink(photoId = photoId, nonce = ++deepLinkNonce)
    }

    override fun onResume() {
        super.onResume()
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { accelerometer ->
            sensorManager?.registerListener(shakeDetector, accelerometer, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(shakeDetector)
        super.onPause()
    }
}

@Composable
private fun MainAppShell(
    pendingDeepLink: PendingDeepLink?,
    callbacks: MainShellCallbacks,
) {
    val adaptiveLayoutInfo = LocalAdaptiveLayoutInfo.current
    val navigationState = rememberAppNavigationState()
    val navigator = remember(navigationState) { Navigator(navigationState) }
    var searchFocusNonce by remember { mutableLongStateOf(0L) }
    var isTextInputFocused by remember { mutableStateOf(false) }

    val executeShortcutAction: (DesktopShortcuts.Action) -> Boolean = { action ->
        when (action) {
            DesktopShortcuts.Action.NONE -> false
            DesktopShortcuts.Action.BACK_OR_COLLAPSE -> {
                if (navigator.canGoBack()) {
                    callbacks.onSystemBack()
                }
                true
            }
            DesktopShortcuts.Action.OPEN_OR_FOCUS_SEARCH -> {
                navigator.openRootSearch()
                searchFocusNonce++
                true
            }
            DesktopShortcuts.Action.REFRESH_ACTIVE_SCREEN -> navigator.refreshCurrentRoute()
        }
    }

    DisposableEffect(navigator, callbacks) {
        callbacks.onRegisterShortcutHandler(executeShortcutAction)
        onDispose {
            callbacks.onRegisterShortcutHandler { false }
            callbacks.onTextInputFocusChanged(false)
        }
    }

    val searchFocusConfig =
        remember(searchFocusNonce, callbacks) {
            SearchFocusConfig(
                searchFocusNonce = searchFocusNonce,
                onSearchFocusConsumed = { searchFocusNonce = 0L },
                onInputFocusChanged = { focused ->
                    isTextInputFocused = focused
                    callbacks.onTextInputFocusChanged(focused)
                },
            )
        }

    LaunchedEffect(pendingDeepLink, navigator) {
        val request = pendingDeepLink ?: return@LaunchedEffect
        navigator.navigate(AppRoute.Feed)
        navigator.navigate(AppRoute.PhotoDetails(request.photoId))
        callbacks.onDeepLinkConsumed(request.nonce)
    }
    val randomPhotoViewModel: RandomPhotoViewModel =
        viewModel(key = "random_photo_discovery") {
            MetroHelper.getRandomPhotoViewModel(autoFetchOnInit = false)
        }
    val randomPhotoState by randomPhotoViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    RandomPhotoDiscoveryEffects(
        randomPhotoViewModel = randomPhotoViewModel,
        navigator = navigator,
        snackbarHostState = snackbarHostState,
        onRegisterShake = callbacks.onRegisterShake,
    )

    val currentStack = navigationState.backStacks[navigationState.topLevelRoute]
    val useRail = adaptiveLayoutInfo.useNavigationRail
    val useBottomBar = !useRail && currentStack?.size == 1
    val destinationItems =
        TOP_LEVEL_DESTINATIONS.map { destination ->
            NavigationDestinationItem(
                key = destination.route,
                icon = destination.icon,
                label = stringResource(destination.labelRes),
            )
        }
    val onDestinationClick: (AppRoute, Boolean) -> Unit = { route, isReselected ->
        if (isReselected) navigator.onReselect(route) else navigator.navigate(route)
    }
    val onRandomClick: () -> Unit = {
        randomPhotoViewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
    }

    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) {
                        return@onPreviewKeyEvent false
                    }
                    val action =
                        DesktopShortcuts.resolve(
                            DesktopShortcuts.KeyInput(
                                key = keyEvent.key,
                                utf16CodePoint = keyEvent.utf16CodePoint,
                                isCtrlPressed = keyEvent.isCtrlPressed,
                                isAltPressed = keyEvent.isAltPressed,
                                isMetaPressed = keyEvent.isMetaPressed,
                                isShiftPressed = keyEvent.isShiftPressed,
                                isTextInputFocused = isTextInputFocused,
                            ),
                        )
                    when (action) {
                        DesktopShortcuts.Action.BACK_OR_COLLAPSE,
                        DesktopShortcuts.Action.REFRESH_ACTIVE_SCREEN,
                        -> executeShortcutAction(action)
                        DesktopShortcuts.Action.OPEN_OR_FOCUS_SEARCH ->
                            if (keyEvent.isCtrlPressed) {
                                executeShortcutAction(action)
                            } else {
                                false
                            }
                        DesktopShortcuts.Action.NONE -> false
                    }
                }.onKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) {
                        return@onKeyEvent false
                    }
                    val action =
                        DesktopShortcuts.resolve(
                            DesktopShortcuts.KeyInput(
                                key = keyEvent.key,
                                utf16CodePoint = keyEvent.utf16CodePoint,
                                isCtrlPressed = keyEvent.isCtrlPressed,
                                isAltPressed = keyEvent.isAltPressed,
                                isMetaPressed = keyEvent.isMetaPressed,
                                isShiftPressed = keyEvent.isShiftPressed,
                                isTextInputFocused = isTextInputFocused,
                            ),
                        )
                    if (action == DesktopShortcuts.Action.OPEN_OR_FOCUS_SEARCH && !keyEvent.isCtrlPressed) {
                        executeShortcutAction(action)
                    } else {
                        false
                    }
                },
    ) {
        if (useRail) {
            ExpressiveNavigationRail(
                destinations = destinationItems,
                selectedKey = navigationState.topLevelRoute,
                isRandomLoading = randomPhotoState is RandomPhotoState.Loading,
                onRandomClick = onRandomClick,
                onDestinationClick = onDestinationClick,
            )
        }
        Scaffold(
            modifier =
                Modifier
                    .weight(1f)
                    .then(
                        if (useRail) {
                            Modifier.consumeWindowInsets(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Start),
                            )
                        } else {
                            Modifier
                        },
                    ),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = if (useBottomBar) Modifier else Modifier.navigationBarsPadding(),
                )
            },
            bottomBar = {
                if (useBottomBar) {
                    FloatingBottomNavigationBar(
                        destinations = destinationItems,
                        selectedKey = navigationState.topLevelRoute,
                        onDestinationClick = onDestinationClick,
                    )
                }
            },
        ) { innerPadding ->
            AppNavigationHost(
                navigationState = navigationState,
                navigator = navigator,
                innerPadding = innerPadding,
                useBottomBar = useBottomBar,
                searchFocusConfig = searchFocusConfig,
                onRandomClick = onRandomClick,
                onExitApp = callbacks.onExitApp,
            )
        }
    }
}

@Composable
private fun RandomPhotoDiscoveryEffects(
    randomPhotoViewModel: RandomPhotoViewModel,
    navigator: Navigator,
    snackbarHostState: SnackbarHostState,
    onRegisterShake: ((() -> Unit)?) -> Unit,
) {
    val context = LocalContext.current

    DisposableEffect(randomPhotoViewModel) {
        onRegisterShake {
            if (randomPhotoViewModel.state.value !is RandomPhotoState.Loading) {
                randomPhotoViewModel.dispatch(RandomPhotoIntent.FetchRandomPhoto())
            }
        }
        onDispose {
            onRegisterShake(null)
        }
    }

    LaunchedEffect(randomPhotoViewModel, navigator) {
        var snackbarJob: Job? = null
        randomPhotoViewModel.effects.collect { effect ->
            when (effect) {
                is RandomPhotoEffect.PhotoFetched -> {
                    (randomPhotoViewModel.state.value as? RandomPhotoState.Loaded)
                        ?.photo
                        ?.takeIf { it.id == effect.photoId }
                        ?.let { MetroHelper.seedPhotoPreview(it) }
                    navigator.navigate(AppRoute.PhotoDetails(effect.photoId))
                }
                is RandomPhotoEffect.FetchFailed -> {
                    val message = effect.error.localizedMessage(context)
                    snackbarJob?.cancel()
                    snackbarJob =
                        launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(message = message)
                        }
                }
            }
        }
    }
}

@Suppress("LongParameterList")
@OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalMaterial3AdaptiveApi::class,
)
@Composable
private fun AppNavigationHost(
    navigationState: NavigationState,
    navigator: Navigator,
    innerPadding: PaddingValues,
    useBottomBar: Boolean,
    searchFocusConfig: SearchFocusConfig,
    onRandomClick: () -> Unit,
    onExitApp: () -> Unit,
) {
    SharedTransitionLayout {
        val sharedTransitionScope = this
        val entries =
            buildNavigationEntries(
                navigationState = navigationState,
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
                searchFocusConfig = searchFocusConfig,
                onRandomClick = onRandomClick,
            )

        val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
        val directive =
            remember(windowAdaptiveInfo) {
                calculatePaneScaffoldDirective(windowAdaptiveInfo)
                    .copy(horizontalPartitionSpacerSize = 0.dp)
            }
        val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(directive = directive)

        val layoutDirection = LocalLayoutDirection.current
        val navDisplayPadding =
            if (useBottomBar) {
                PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    bottom = 0.dp,
                )
            } else {
                innerPadding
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
        val motionScheme = MaterialTheme.motionScheme
        val spatialSpec =
            remember(motionScheme, isReducedMotion) {
                if (isReducedMotion) snap() else motionScheme.defaultSpatialSpec<IntOffset>()
            }
        val enterEffectsSpec =
            remember(motionScheme, isReducedMotion) {
                if (isReducedMotion) snap() else motionScheme.defaultEffectsSpec<Float>()
            }
        val exitEffectsSpec =
            remember(motionScheme, isReducedMotion) {
                if (isReducedMotion) snap() else motionScheme.fastEffectsSpec<Float>()
            }
        val slideFraction = if (isReducedMotion) 0f else TRANSITION_SLIDE_FRACTION

        NavDisplay(
            entries = entries,
            sceneStrategies = listOf(listDetailStrategy),
            onBack = {
                if (!navigator.goBack()) {
                    onExitApp()
                }
            },
            sharedTransitionScope = sharedTransitionScope,
            modifier =
                Modifier
                    .padding(navDisplayPadding)
                    .consumeWindowInsets(navDisplayPadding),
            transitionSpec = {
                slideTransform(
                    forward = true,
                    slideFraction = slideFraction,
                    spatialSpec = spatialSpec,
                    enterEffectsSpec = enterEffectsSpec,
                    exitEffectsSpec = exitEffectsSpec,
                )
            },
            popTransitionSpec = {
                slideTransform(
                    forward = false,
                    slideFraction = slideFraction,
                    spatialSpec = spatialSpec,
                    enterEffectsSpec = enterEffectsSpec,
                    exitEffectsSpec = exitEffectsSpec,
                )
            },
            predictivePopTransitionSpec = { swipeEdge ->
                slideTransform(
                    forward = swipeEdge != NavigationEvent.EDGE_LEFT,
                    slideFraction = slideFraction,
                    spatialSpec = spatialSpec,
                    enterEffectsSpec = enterEffectsSpec,
                    exitEffectsSpec = exitEffectsSpec,
                )
            },
        )
    }
}

private fun slideTransform(
    forward: Boolean,
    slideFraction: Float,
    spatialSpec: FiniteAnimationSpec<IntOffset>,
    enterEffectsSpec: FiniteAnimationSpec<Float>,
    exitEffectsSpec: FiniteAnimationSpec<Float>,
): ContentTransform {
    val directionSign = if (forward) 1 else -1
    return (
        slideInHorizontally(
            initialOffsetX = { fullWidth ->
                directionSign * (fullWidth * slideFraction).toInt()
            },
            animationSpec = spatialSpec,
        ) + fadeIn(animationSpec = enterEffectsSpec)
    ) togetherWith
        (
            slideOutHorizontally(
                targetOffsetX = { fullWidth ->
                    -directionSign * (fullWidth * slideFraction).toInt()
                },
                animationSpec = spatialSpec,
            ) + fadeOut(animationSpec = exitEffectsSpec)
        )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun buildNavigationEntries(
    navigationState: NavigationState,
    sharedTransitionScope: SharedTransitionScope,
    navigator: Navigator,
    searchFocusConfig: SearchFocusConfig,
    onRandomClick: () -> Unit,
) = navigationState.toDecoratedEntries(
    entryProvider =
        entryProvider {
            feedSection(
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
                onRandomClick = onRandomClick,
            )
            collectionsSection(
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
            )
            favoritesSection(
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
            )
            searchSection(
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
                focusConfig = searchFocusConfig,
            )
            photoDetailsSection(
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
            )
            userProfileSection(
                sharedTransitionScope = sharedTransitionScope,
                navigator = navigator,
            )
        },
)

class ShakeDetector(
    private val onShake: () -> Unit,
) : SensorEventListener {
    private var lastUpdate: Long = 0
    private var lastX = 0f
    private var lastY = 0f
    private var lastZ = 0f

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val curTime = System.currentTimeMillis()

            if (curTime - lastUpdate > SHAKE_SAMPLE_INTERVAL_MS) {
                val diffTime = curTime - lastUpdate
                lastUpdate = curTime
                val deltaX = x - lastX
                val deltaY = y - lastY
                val deltaZ = z - lastZ
                val speed =
                    sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ) / diffTime * SHAKE_SPEED_SCALE
                if (speed > SHAKE_THRESHOLD) {
                    onShake()
                }
                lastX = x
                lastY = y
                lastZ = z
            }
        }
    }

    override fun onAccuracyChanged(
        sensor: Sensor,
        accuracy: Int,
    ) {
        // Sensor accuracy changes do not affect shake threshold detection.
    }
}
