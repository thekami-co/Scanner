package com.scann.thekami.ui.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Widest a single column of content is allowed to grow on large windows. */
val ScannContentMaxWidth = 640.dp

/**
 * Keeps the phone layout untouched and centres large-window content in a readable
 * column. The outer box always fills the window; only the inner content is capped, so
 * app bars and backgrounds still reach the screen edges.
 */
@Composable
fun AdaptiveContentBox(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ScannContentMaxWidth,
    content: @Composable BoxScope.() -> Unit
) {
    val compact = LocalScannWindowSize.current.isCompactWidth

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier = if (compact) {
                Modifier.fillMaxSize()
            } else {
                // widthIn must wrap fillMaxWidth: the other order lets the fill win and
                // the cap is silently ignored.
                Modifier.widthIn(max = maxWidth).fillMaxWidth().fillMaxHeight()
            },
            content = content
        )
    }
}
