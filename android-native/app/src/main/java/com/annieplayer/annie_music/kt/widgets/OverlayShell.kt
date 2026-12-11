package com.annieplayer.annie_music.kt.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics

@Composable
fun PageLayer(
    isTop: Boolean,
    canConsumeBack: Boolean,
    content: @Composable (localTop: Boolean) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().blockTouches())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isTop) Modifier else Modifier.semantics { hideFromAccessibility() }),
        ) {
            SelectionDragScope {
                content(isTop && canConsumeBack)
            }
        }
    }
}

@Composable
fun OverlayShell(
    visible: Boolean,
    title: String,
    onBack: () -> Unit,
) {
    BackHandler(enabled = visible) { onBack() }
    OverlayOpenedAnnouncement(visible, title)
}
