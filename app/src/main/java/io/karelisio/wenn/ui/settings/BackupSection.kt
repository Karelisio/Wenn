package io.karelisio.wenn.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.R
import io.karelisio.wenn.domain.BackupFormatException
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.RestoreTarget
import io.karelisio.wenn.domain.backupFileName
import io.karelisio.wenn.domain.buildBackup
import io.karelisio.wenn.domain.parseBackup
import io.karelisio.wenn.domain.restoreBackup
import io.karelisio.wenn.domain.restoreSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Export de la sauvegarde (SAF), partagé par la carte Sauvegarde et la suppression de l'espace. */
@Stable
class BackupExporter internal constructor() {
    internal var launch: () -> Unit = {}

    var exporting by mutableStateOf(false)
        internal set
    var status by mutableStateOf<String?>(null)
        internal set
    var failed by mutableStateOf(false)
        internal set

    fun export() {
        if (!exporting) launch()
    }
}

@Composable
fun rememberBackupExporter(cycleDays: List<CycleDay>, partnerNotes: List<PartnerNote>, coupleName: String): BackupExporter {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val data by rememberUpdatedState(Triple(cycleDays, partnerNotes, coupleName))
    val exporter = remember { BackupExporter() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporter.exporting = true
        exporter.status = null
        scope.launch {
            val (days, notes, name) = data
            val ok = writeBackup(context, uri, buildBackup(days, notes, name).toJson())
            exporter.exporting = false
            exporter.failed = !ok
            exporter.status = resources.getString(if (ok) R.string.backup_exported else R.string.backup_export_error)
        }
    }
    exporter.launch = { launcher.launch(backupFileName()) }
    return exporter
}

private suspend fun writeBackup(context: Context, uri: Uri, json: String): Boolean = withContext(Dispatchers.IO) {
    try {
        // "wt" : un fichier existant choisi à nouveau est remplacé, pas écrit par-dessus.
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } != null
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

private suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        ?: throw IOException("Fichier illisible")
}

/**
 * Sauvegarde (BackupCard) : export toujours possible s'il y a des jours ;
 * restauration seulement si [restoreTarget] (Solo et titulaire Duo, comme la v1).
 */
@Composable
fun BackupSection(
    exporter: BackupExporter,
    canExport: Boolean,
    /** Cible de la restauration (progression gérée ici), null si interdite. */
    restoreTarget: ((onProgress: (Int, Int) -> Unit) -> RestoreTarget)?,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    var restoreStatus by remember { mutableStateOf<String?>(null) }
    val target by rememberUpdatedState(restoreTarget)

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val makeTarget = target
        if (uri == null || makeTarget == null) return@rememberLauncherForActivityResult
        restoring = true
        restoreStatus = null
        scope.launch {
            restoreStatus = try {
                val backup = parseBackup(readText(context, uri))
                val report = restoreBackup(
                    backup,
                    makeTarget { done, total -> restoreStatus = resources.getString(R.string.backup_restore_progress, done, total) },
                )
                restoreSummary(report)
            } catch (e: BackupFormatException) {
                e.message
            } catch (_: IOException) {
                resources.getString(R.string.backup_restore_error)
            } catch (_: SecurityException) {
                resources.getString(R.string.backup_restore_error)
            }
            restoring = false
        }
    }

    SettingsSection(
        title = stringResource(R.string.backup_section),
        description = stringResource(R.string.backup_description),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = exporter::export, enabled = canExport && !exporter.exporting) {
                Text(stringResource(if (exporter.exporting) R.string.backup_exporting else R.string.backup_export))
            }
            if (restoreTarget != null) {
                TextButton(
                    // Types larges : un .json téléchargé est souvent vu comme octet-stream.
                    onClick = { openLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                    enabled = !restoring,
                ) { Text(stringResource(if (restoring) R.string.backup_restoring else R.string.backup_restore)) }
            }
        }
        StatusText(exporter.status, error = exporter.failed)
        StatusText(restoreStatus)
    }
}
