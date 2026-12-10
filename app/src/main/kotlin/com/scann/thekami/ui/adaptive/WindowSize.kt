package com.scann.thekami.ui.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Breakpoints follow the Material 3 window width classes and are applied to the app
 * window instead of the physical device, so split-screen, desktop windows, foldables
 * and rotating tablets all resolve the same way.
 */
enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED, LARGE, EXTRA_LARGE }

@Immutable
data class ScannWindowSize(val widthClass: WindowWidthClass) {

    /** Phone layout. Everything at or below this width must look exactly as it always has. */
    val isCompactWidth: Boolean get() = widthClass == WindowWidthClass.COMPACT

    /** Large windows move the tab bar to the side so the window height stays available. */
    val useNavigationRail: Boolean get() = !isCompactWidth
}

fun scannWindowSizeForWidth(width: Dp): ScannWindowSize = ScannWindowSize(
    widthClass = when {
        width < 600.dp -> WindowWidthClass.COMPACT
        width < 840.dp -> WindowWidthClass.MEDIUM
        width < 1200.dp -> WindowWidthClass.EXPANDED
        width < 1600.dp -> WindowWidthClass.LARGE
        else -> WindowWidthClass.EXTRA_LARGE
    }
)

@Composable
fun rememberScannWindowSize(): ScannWindowSize {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    return remember(screenWidthDp) { scannWindowSizeForWidth(screenWidthDp.dp) }
}

/**
 * Falls back to a compact window so a screen composed outside the app shell keeps the
 * phone layout instead of guessing that it is on a tablet.
 */
val LocalScannWindowSize = staticCompositionLocalOf { scannWindowSizeForWidth(411.dp) }
