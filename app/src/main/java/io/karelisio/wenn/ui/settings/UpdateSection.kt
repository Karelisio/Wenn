package io.karelisio.wenn.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.R
import io.karelisio.wenn.update.NotesLine
import io.karelisio.wenn.update.UpdateManager
import io.karelisio.wenn.update.UpdateState
import io.karelisio.wenn.update.parseReleaseNotes
import io.karelisio.wenn.ui.permissions.PermissionRow
import io.karelisio.wenn.ui.permissions.WennPermission
import io.karelisio.wenn.ui.permissions.rememberPermissionGranted

/** Carte « Mises à jour » de Réglages (UpdateCard). */
@Composable
fun UpdateSection(manager: UpdateManager) {
    val state by manager.state.collectAsStateWithLifecycle()
    SettingsSection(
        title = stringResource(R.string.update_section),
        description = stringResource(R.string.update_current_version, manager.currentVersion),
    ) {
        val available = state.available
        if (available != null) {
            Text(stringResource(R.string.update_available, available.version), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = manager::showSheet) { Text(stringResource(R.string.update_show)) }
        } else {
            FilledTonalButton(onClick = { manager.check() }, enabled = !state.checking) {
                Text(stringResource(if (state.checking) R.string.update_checking else R.string.update_check))
            }
            if (state.upToDate) StatusText(stringResource(R.string.update_up_to_date))
        }
        if (available == null) StatusText(state.error, error = true)
    }
}

/** Feuille de mise à jour, au-dessus de toute l'appli (ouverte au lancement ou depuis Réglages). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheetHost(manager: UpdateManager) {
    val visible by manager.sheetVisible.collectAsStateWithLifecycle()
    val state by manager.state.collectAsStateWithLifecycle()
    if (!visible || state.available == null) return
    ModalBottomSheet(
        onDismissRequest = manager::dismissSheet,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        UpdateSheetContent(
            state = state,
            onInstall = manager::downloadAndInstall,
            onLater = manager::dismissSheet,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpdateSheetContent(state: UpdateState, onInstall: () -> Unit, onLater: () -> Unit) {
    val release = state.available ?: return
    val canInstall = rememberPermissionGranted(WennPermission.INSTALL_PACKAGES)
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.update_sheet_title, release.version),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        release.notes?.let { notes ->
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                parseReleaseNotes(notes).forEach { line -> NotesLineText(line) }
            }
        }

        if (!canInstall) {
            Text(stringResource(R.string.update_install_permission), style = MaterialTheme.typography.bodyMedium)
            PermissionRow(WennPermission.INSTALL_PACKAGES)
        }

        val progress = state.progress
        if (progress != null) {
            if (progress >= 0f) {
                val animated by animateFloatAsState(progress, label = "download")
                LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.update_downloading, (progress * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.update_downloading_indeterminate), style = MaterialTheme.typography.bodyMedium)
            }
        } else if (state.installing) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.update_installing), style = MaterialTheme.typography.bodyMedium)
        }
        StatusText(state.error, error = true)

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) }
            Spacer(Modifier.weight(1f))
            Button(onClick = onInstall, enabled = canInstall && !state.busy) {
                Text(stringResource(R.string.update_install, release.version))
            }
        }
    }
}

@Composable
private fun NotesLineText(line: NotesLine) {
    when (line) {
        is NotesLine.Heading -> Text(
            line.text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        is NotesLine.Bullet -> Row {
            Text("•  ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Text(line.text, style = MaterialTheme.typography.bodyMedium)
        }
        is NotesLine.Paragraph -> Text(line.text, style = MaterialTheme.typography.bodyMedium)
    }
}
