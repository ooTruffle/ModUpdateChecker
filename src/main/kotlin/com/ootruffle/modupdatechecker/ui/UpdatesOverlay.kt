package com.ootruffle.modupdatechecker.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput

/**
 * The Mod Updates panel drawn on top of another Compose screen (Poly+'s lobby) instead of replacing
 * it. That screen calls [Host] as its top layer; [open] shows the panel there.
 */
object UpdatesOverlay {

    private var view by mutableStateOf<UpdatesView?>(null)

    @JvmStatic
    fun open() {
        view = UpdatesView { view = null }
    }

    @Composable
    @JvmStatic
    fun Host() {
        val current = view ?: return
        // Leaving the screen underneath closes the panel, so it isn't still open on the next visit.
        DisposableEffect(current) { onDispose { if (view === current) view = null } }
        val focus = remember { FocusRequester() }
        LaunchedEffect(current) { runCatching { focus.requestFocus() } }
        Box(
            Modifier.fillMaxSize()
                // Keep clicks and scrolling off the screen underneath.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
                .onPreviewKeyEvent {
                    if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                        current.close()
                        true
                    } else {
                        false
                    }
                }
                .focusRequester(focus)
                .focusable(),
        ) {
            current.Content(blurred = false)
        }
    }
}
