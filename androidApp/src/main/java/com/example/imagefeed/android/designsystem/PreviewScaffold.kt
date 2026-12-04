package com.example.imagefeed.android.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.example.imagefeed.android.adaptive.AdaptiveLayoutInfo
import com.example.imagefeed.android.adaptive.DevicePosture
import com.example.imagefeed.android.adaptive.LocalAdaptiveLayoutInfo
import com.example.imagefeed.android.adaptive.LocalPaneWidthDp
import com.example.imagefeed.android.theme.ImageFeedTheme

@OptIn(
    ExperimentalSharedTransitionApi::class,
    ExperimentalMaterial3WindowSizeClassApi::class,
)
@Composable
fun PreviewScaffold(
    widthDp: Int = 412,
    heightDp: Int = 892,
    darkTheme: Boolean = false,
    content: @Composable (SharedTransitionScope, AnimatedVisibilityScope) -> Unit,
) {
    ImageFeedTheme(darkTheme = darkTheme, dynamicColor = false) {
        CompositionLocalProvider(
            LocalAdaptiveLayoutInfo provides
                AdaptiveLayoutInfo(
                    windowSizeClass = WindowSizeClass.calculateFromSize(DpSize(widthDp.dp, heightDp.dp)),
                    posture = DevicePosture.Normal,
                    screenWidthDp = widthDp,
                    screenHeightDp = heightDp,
                ),
            LocalPaneWidthDp provides widthDp.dp,
        ) {
            SharedTransitionLayout {
                AnimatedVisibility(visible = true) {
                    ProvideAppSharedTransition(
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedVisibility,
                    ) {
                        content(this@SharedTransitionLayout, this@AnimatedVisibility)
                    }
                }
            }
        }
    }
}
