package com.fireiptv.feature.settings.phone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.nayuki.qrcodegen.QrCode
import kotlin.math.floor

/**
 * Control from phone (Settings, and every place a playlist is typed): a QR code for a page where
 * the phone adds and edits playlists, hides groups and orders favourites. The page works from here on, on every screen, until the app goes
 * to the background.
 */
@Composable
fun PhoneControlScreen(viewModel: PhoneControlViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lastChange by viewModel.lastChange.collectAsStateWithLifecycle()

    // Also on return from the background. Leaving the screen keeps the server running; the
    // activity stops it when the app goes to the background.
    LifecycleStartEffect(viewModel) {
        viewModel.start()
        onStopOrDispose { }
    }
    // Sorting on the phone can take a while: the screen saver would hide the code and stop the page.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    // Nothing here takes OK; the focus only keeps Back working.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Row(
        horizontalArrangement = Arrangement.spacedBy(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 96.dp, vertical = 48.dp)
            .focusRequester(focus)
            .focusable(),
    ) {
        when (val current = state) {
            is PhoneControlState.Ready -> QrCodeImage(current.url, Modifier.size(320.dp))
            else -> Unit
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.widthIn(max = 720.dp)) {
            Text("Control from phone", style = MaterialTheme.typography.headlineMedium)
            when (val current = state) {
                PhoneControlState.Stopped -> Text("Starting…", style = MaterialTheme.typography.bodyLarge)
                is PhoneControlState.Failed -> Text(
                    current.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                is PhoneControlState.Ready -> {
                    Text(
                        "Scan the code with your phone's camera. The phone must be on the same Wi-Fi as the TV.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "No camera app? Type this in the phone's browser:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(current.url, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "There you can add or edit a playlist, hide groups and put favourites in order. " +
                            "The page keeps working when you leave this screen, until the app goes to the background.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            lastChange?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** [text] as a QR code: black squares on white, with the 4-square quiet border scanners need. */
@Composable
private fun QrCodeImage(text: String, modifier: Modifier) {
    val code = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    Canvas(modifier.background(Color.White)) {
        val cells = code.size + 2 * QUIET_ZONE
        // Whole pixels, so neighbouring squares meet without hairline gaps.
        val cell = floor(size.minDimension / cells)
        for (y in 0 until code.size) {
            for (x in 0 until code.size) {
                if (code.getModule(x, y)) {
                    drawRect(
                        Color.Black,
                        topLeft = Offset((x + QUIET_ZONE) * cell, (y + QUIET_ZONE) * cell),
                        size = Size(cell, cell),
                    )
                }
            }
        }
    }
}

private const val QUIET_ZONE = 4
