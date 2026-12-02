package io.karelisio.wenn.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.R
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.ui.components.SyncBanner
import io.karelisio.wenn.ui.theme.WennTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrendsScreen() = PlaceholderScreen(
    title = R.string.nav_trends,
    body = R.string.trends_placeholder,
    shape = MaterialShapes.Sunny.toShape(),
)

/**
 * Réglages provisoires (jalon 4) : changement de mode et, en Duo, état de la
 * sync et « Délier cet appareil ».
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(repository: CycleRepository, onChangeMode: () -> Unit, onUnlinkDevice: (suspend () -> Unit)?) {
    val offline by repository.offline.collectAsStateWithLifecycle(false)
    val pendingCount by repository.pendingSyncCount.collectAsStateWithLifecycle(0)
    SettingsContent(offline, pendingCount, onChangeMode, onUnlinkDevice)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsContent(
    offline: Boolean,
    pendingCount: Int,
    onChangeMode: () -> Unit,
    onUnlinkDevice: (suspend () -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    var confirmUnlink by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf(false) }

    fun unlink() {
        if (onUnlinkDevice == null || unlinking) return
        confirmUnlink = false
        unlinking = true
        scope.launch {
            try {
                onUnlinkDevice()
            } finally {
                unlinking = false
            }
        }
    }

    PlaceholderScreen(
        title = R.string.nav_settings,
        body = R.string.settings_placeholder,
        shape = MaterialShapes.Flower.toShape(),
        banner = { if (onUnlinkDevice != null) SyncBanner(offline = offline, pendingCount = pendingCount) },
    ) {
        FilledTonalButton(onClick = onChangeMode) { Text(stringResource(R.string.settings_change_mode)) }
        if (onUnlinkDevice != null) {
            // Écritures pas encore envoyées : elles seraient perdues, on prévient avant.
            TextButton(onClick = { if (pendingCount > 0) confirmUnlink = true else unlink() }, enabled = !unlinking) {
                Text(stringResource(R.string.settings_unlink), color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmUnlink) {
        AlertDialog(
            onDismissRequest = { confirmUnlink = false },
            title = { Text(stringResource(R.string.settings_unlink)) },
            text = { Text(pluralStringResource(R.plurals.settings_unlink_confirm, pendingCount, pendingCount)) },
            confirmButton = {
                TextButton(onClick = ::unlink) {
                    Text(stringResource(R.string.settings_unlink_confirm_button), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnlink = false }) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }
}

/** Écran provisoire : une forme expressive, un titre, une phrase et d'éventuelles actions. */
@Composable
private fun PlaceholderScreen(
    @StringRes title: Int,
    @StringRes body: Int,
    shape: Shape,
    banner: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        banner()
        Box(
            Modifier
                .size(120.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, shape),
        )
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        actions()
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    WennTheme(dynamicColor = false) {
        SettingsContent(offline = true, pendingCount = 2, onChangeMode = {}, onUnlinkDevice = {})
    }
}
