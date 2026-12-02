package io.karelisio.wenn.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.R
import io.karelisio.wenn.data.remote.SpaceInfo
import io.karelisio.wenn.domain.Role
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * « Lier à Orbit » (titulaire) : jeton en lecture seule, limité au résumé du
 * cycle, affiché une seule fois (seule son empreinte est gardée par le serveur).
 */
@Composable
fun OrbitSection(container: AppContainer, linked: Boolean) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val resources = LocalResources.current
    var token by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmNewToken by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }

    fun link() {
        confirmNewToken = false
        busy = true
        status = null
        scope.launch {
            val result = container.linkOrbit()
            busy = false
            val newToken = result.data?.token
            if (newToken == null) status = result.error ?: resources.getString(R.string.orbit_link_error) else token = newToken
        }
    }

    fun unlink() {
        confirmUnlink = false
        busy = true
        scope.launch {
            val error = container.unlinkOrbit()
            busy = false
            token = null
            status = error ?: resources.getString(R.string.orbit_unlinked)
        }
    }

    val description = stringResource(R.string.orbit_description) +
        if (linked && token == null) " " + stringResource(R.string.orbit_is_linked) else ""
    SettingsSection(title = stringResource(R.string.orbit_section), description = description) {
        token?.let { value ->
            Text(stringResource(R.string.orbit_token_hint), style = MaterialTheme.typography.bodyMedium)
            SelectionContainer {
                Text(
                    value,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.small)
                        .padding(10.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            TextButton(onClick = {
                scope.launch {
                    status = resources.getString(
                        if (clipboard.copyText("Orbit", value)) R.string.copied else R.string.copy_failed,
                    )
                }
            }) { Text(stringResource(R.string.copy)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { if (linked) confirmNewToken = true else link() }, enabled = !busy) {
                Text(stringResource(if (linked) R.string.orbit_new_token else R.string.orbit_link))
            }
            if (linked) {
                TextButton(onClick = { confirmUnlink = true }, enabled = !busy) {
                    Text(stringResource(R.string.orbit_unlink), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        StatusText(status)
    }

    if (confirmNewToken) {
        ConfirmDialog(
            text = stringResource(R.string.orbit_new_token_confirm),
            confirmLabel = stringResource(R.string.orbit_new_token),
            onConfirm = ::link,
            onDismiss = { confirmNewToken = false },
        )
    }
    if (confirmUnlink) {
        ConfirmDialog(
            text = stringResource(R.string.orbit_unlink_confirm),
            confirmLabel = stringResource(R.string.orbit_unlink),
            destructive = true,
            onConfirm = ::unlink,
            onDismiss = { confirmUnlink = false },
        )
    }
}

/** Code d'appairage affiché : pour le/la partenaire ou pour un autre de mes appareils. */
private data class ShownCode(val code: String, val forMe: Boolean, val expiresAtMillis: Long)

private const val CODE_TTL_MS = 10 * 60 * 1000L

/**
 * « Couple lié » : nom de l'espace (renommage par la titulaire), lien avec
 * le/la partenaire, codes d'appairage, quitter ou supprimer l'espace.
 */
@Composable
fun CoupleSection(
    container: AppContainer,
    info: SpaceInfo?,
    role: Role?,
    coupleName: String,
    exporter: BackupExporter,
    canExport: Boolean,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val resources = LocalResources.current
    val isOwner = role == Role.OWNER
    val hasPartner = role == Role.PARTNER || info?.couple?.hasPartner == true

    var nameInput by rememberSaveable(coupleName) { mutableStateOf(coupleName) }
    var renaming by remember { mutableStateOf(false) }
    var renameStatus by remember { mutableStateOf<String?>(null) }
    var shownCode by remember { mutableStateOf<ShownCode?>(null) }
    var pairingStatus by remember { mutableStateOf<String?>(null) }
    var leaveStep by remember { mutableStateOf(LeaveStep.NONE) }
    var leaving by remember { mutableStateOf(false) }
    var leaveError by remember { mutableStateOf<String?>(null) }

    fun rename() {
        val trimmed = nameInput.trim()
        if (trimmed.isEmpty() || trimmed == coupleName) return
        renaming = true
        renameStatus = null
        scope.launch {
            val error = container.renameSpace(trimmed)
            renaming = false
            renameStatus = error ?: resources.getString(R.string.couple_renamed)
        }
    }

    fun createCode(forMe: Boolean) {
        pairingStatus = null
        scope.launch {
            val result = container.createPairingCode(forMe)
            val code = result.data?.code
            if (code == null) {
                pairingStatus = result.error ?: resources.getString(R.string.couple_code_error)
            } else {
                // Horloge du téléphone (pas expires_at du serveur) : insensible à un écart d'heure.
                shownCode = ShownCode(code, forMe, System.currentTimeMillis() + CODE_TTL_MS)
            }
        }
    }

    fun leave() {
        leaveStep = LeaveStep.NONE
        leaving = true
        leaveError = null
        scope.launch {
            // Réussi : l'appareil est purgé et l'appli revient à l'appairage.
            leaveError = container.leaveSpace()
            leaving = false
        }
    }

    SettingsSection(title = stringResource(R.string.couple_section)) {
        if (isOwner) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(stringResource(R.string.couple_name_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = ::rename,
                    enabled = !renaming && nameInput.isNotBlank() && nameInput.trim() != coupleName,
                ) { Text(stringResource(R.string.couple_rename)) }
            }
        } else {
            Text(coupleName, style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            stringResource(if (isOwner) R.string.couple_role_owner else R.string.couple_role_partner) +
                (renameStatus?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (hasPartner) {
            Text(
                stringResource(if (role == Role.PARTNER) R.string.couple_connected_partner else R.string.couple_connected_owner),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        val code = shownCode
        if (code != null) {
            PairingCode(
                code = code,
                onCopy = {
                    scope.launch {
                        pairingStatus = resources.getString(
                            if (clipboard.copyText("Wenn", code.code)) R.string.copied else R.string.copy_failed,
                        )
                        delay(2000)
                        pairingStatus = null
                    }
                },
                onExpired = { shownCode = null },
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isOwner && !hasPartner) {
                    FilledTonalButton(onClick = { createCode(forMe = false) }) {
                        Text(stringResource(R.string.couple_link_partner))
                    }
                }
                TextButton(onClick = { createCode(forMe = true) }) { Text(stringResource(R.string.couple_add_device)) }
            }
        }
        StatusText(pairingStatus)

        TextButton(onClick = { leaveStep = LeaveStep.WARNING }, enabled = !leaving) {
            Text(
                stringResource(if (isOwner) R.string.couple_delete else R.string.couple_leave),
                color = MaterialTheme.colorScheme.error,
            )
        }
        StatusText(leaveError, error = true)
    }

    when (leaveStep) {
        LeaveStep.NONE -> Unit
        LeaveStep.WARNING -> ConfirmDialog(
            text = stringResource(if (isOwner) R.string.couple_delete_warning else R.string.couple_leave_warning),
            confirmLabel = stringResource(R.string.dialog_continue),
            destructive = true,
            onConfirm = { if (isOwner) leaveStep = LeaveStep.TYPE_DELETE else leave() },
            onDismiss = { leaveStep = LeaveStep.NONE },
        )
        LeaveStep.TYPE_DELETE -> DeleteSpaceDialog(
            exporter = exporter,
            canExport = canExport,
            onConfirm = ::leave,
            onDismiss = { leaveStep = LeaveStep.NONE },
        )
    }
}

private enum class LeaveStep { NONE, WARNING, TYPE_DELETE }

@Composable
private fun PairingCode(code: ShownCode, onCopy: () -> Unit, onExpired: () -> Unit) {
    var remaining by remember(code) { mutableLongStateOf(code.expiresAtMillis - System.currentTimeMillis()) }
    LaunchedEffect(code) {
        while (true) {
            remaining = code.expiresAtMillis - System.currentTimeMillis()
            if (remaining <= 0) {
                onExpired()
                break
            }
            delay(1000)
        }
    }
    val seconds = (remaining.coerceAtLeast(0) + 999) / 1000
    Text(
        stringResource(if (code.forMe) R.string.couple_code_for_me else R.string.couple_code_for_partner),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectionContainer {
            Text(
                code.code,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 4.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        TextButton(onClick = onCopy) { Text(stringResource(R.string.copy)) }
    }
    Text(
        stringResource(R.string.couple_code_expires, String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Suppression définitive (titulaire) : export proposé avant, puis « SUPPRIMER »
 * à taper (un simple OK se valide trop facilement).
 */
@Composable
private fun DeleteSpaceDialog(exporter: BackupExporter, canExport: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val word = stringResource(R.string.couple_delete_word)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.couple_delete)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (canExport) {
                    TextButton(onClick = exporter::export, enabled = !exporter.exporting) {
                        Text(stringResource(if (exporter.exporting) R.string.backup_exporting else R.string.couple_delete_export))
                    }
                    StatusText(exporter.status, error = exporter.failed)
                }
                Text(stringResource(R.string.couple_delete_type))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = typed.trim().equals(word, ignoreCase = true) && !exporter.exporting,
            ) { Text(stringResource(R.string.couple_delete_confirm), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
fun ConfirmDialog(
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}
