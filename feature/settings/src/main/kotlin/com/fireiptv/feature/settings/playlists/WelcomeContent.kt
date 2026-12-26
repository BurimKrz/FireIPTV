package com.fireiptv.feature.settings.playlists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.fireiptv.feature.settings.backup.rememberRestoreAction

/** Home without a playlist: the ways to get one. Home replaces it as soon as a playlist is saved. */
@Composable
fun WelcomeContent(
    onUsePhone: () -> Unit,
    onUseRemote: () -> Unit,
    viewModel: AddPlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val restore = rememberRestoreAction(viewModel::restore)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.widthIn(max = 720.dp)) {
        Text("Welcome to FireIPTV", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Add your playlist to see its channels here. With your phone you scan a code and type there; " +
                "with the remote you type on the TV. The app includes no channels.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = onUsePhone, modifier = Modifier.focusRequester(focus)) { Text("Add with phone") }
            OutlinedButton(onClick = onUseRemote) { Text("Add with remote") }
            // Not disabled while it runs: that would drop the focus. A second press does nothing.
            OutlinedButton(onClick = restore) {
                Text(if (state.restoring) "Restoring… (loading the playlist)" else "Restore from backup")
            }
        }
        state.restoreError?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}
