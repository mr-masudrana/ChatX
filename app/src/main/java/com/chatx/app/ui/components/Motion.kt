package com.chatx.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** Shows [content] with a soft fade and grow the first time it appears on screen. */
@Composable
fun FadeInOnAppear(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        modifier = modifier,
        enter = fadeIn(tween(400)) + scaleIn(tween(400), initialScale = 0.9f),
        exit = fadeOut()
    ) {
        content()
    }
}
