package io.karelisio.wenn.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.R
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.data.DuoRepository
import io.karelisio.wenn.data.SettingsStore
import io.karelisio.wenn.data.ThemeMode
import io.karelisio.wenn.domain.Role
import io.karelisio.wenn.domain.RestoreNotesTarget
import io.karelisio.wenn.domain.RestoreTarget
import io.karelisio.wenn.domain.computeCyclePrediction
import io.karelisio.wenn.ui.components.StaggeredAppear
import io.karelisio.wenn.ui.components.SyncBanner
import io.karelisio.wenn.ui.permissions.PermissionsList
import io.karelisio.wenn.ui.permissions.WennPermission
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Réglages (Settings.tsx) : Solo ou Duo selon [repository]. */
@Composable
fun SettingsScreen(container: AppContainer, repository: CycleRepository, onChangeMode: () -> Unit) {
    val scope = rememberCoroutineScope()
    val settings = container.settingsStore
    val duo = repository as? DuoRepository

    val cycleDays by repository.cycleDays.collectAsStateWithLifecycle(emptyList())
    val partnerNotes by repository.partnerNotes.collectAsStateWithLifecycle(emptyList())
    val coupleName by repository.coupleName.collectAsStateWithLifecycle("")
    val role by repository.role.collectAsStateWithLifecycle(null)
    val canEdit by repository.canEdit.collectAsStateWithLifecycle(false)
    val averageCycle by repository.averageCycleLength.collectAsStateWithLifecycle(CycleRepository.DEFAULT_CYCLE_LENGTH)
    val averagePeriod by repository.averagePeriodLength.collectAsStateWithLifecycle(CycleRepository.DEFAULT_PERIOD_LENGTH)
    val offline by repository.offline.collectAsStateWithLifecycle(false)
    val pendingCount by repository.pendingSyncCount.collectAsStateWithLifecycle(0)
    val spaceInfo by remember(duo) { duo?.spaceInfo ?: flowOf(null) }.collectAsStateWithLifecycle(null)
    val themeMode by settings.themeMode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
    val uiScale by settings.uiScale.collectAsStateWithLifecycle(SettingsStore.DEFAULT_UI_SCALE)
    val reminderEnabled by settings.reminderEnabled.collectAsStateWithLifecycle(false)
    // Solo : réglage local ; Duo : enregistré sur le serveur pour ce membre (PUT /me).
    val daysBefore by remember(duo) {
        duo?.spaceInfo?.map { it?.notificationsDaysBefore } ?: settings.notificationsDaysBefore
    }.collectAsStateWithLifecycle(null)

    val nextPeriodStart = remember(cycleDays, averageCycle, averagePeriod) {
        computeCyclePrediction(cycleDays, averageCycle, averagePeriod).nextPeriodStart
    }
    val isDuo = duo != null
    val isOwner = role == Role.OWNER
    // Rappel « Tes règles… » : Solo et titulaire seulement (sans objet pour le/la partenaire).
    val showReminder = !isDuo || isOwner
    val exporter = rememberBackupExporter(cycleDays, partnerNotes, coupleName)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StaggeredAppear(0) {
            Column {
                Text(
                    stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    if (isDuo) coupleName else stringResource(R.string.settings_solo_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (isDuo) {
            SyncBanner(offline = offline, pendingCount = pendingCount)
        } else {
            StaggeredAppear(1) {
                SettingsSection(
                    title = stringResource(R.string.settings_solo_title),
                    description = stringResource(R.string.settings_solo_description),
                ) {}
            }
        }

        StaggeredAppear(2) { ThemeSection(themeMode) { scope.launch { settings.setThemeMode(it) } } }
        StaggeredAppear(3) { UiScaleSection(uiScale) { scope.launch { settings.setUiScale(it) } } }

        if (showReminder) {
            StaggeredAppear(4) {
                ReminderSection(
                    enabled = reminderEnabled,
                    daysBefore = daysBefore,
                    nextPeriodStart = nextPeriodStart,
                    onEnabledChange = { settings.setReminderEnabled(it) },
                    onDaysBeforeChange = { days ->
                        if (isDuo) {
                            container.setDuoReminderDaysBefore(days)
                        } else {
                            settings.setNotificationsDaysBefore(days)
                            null
                        }
                    },
                )
            }
        }

        StaggeredAppear(5) {
            SettingsSection(
                title = stringResource(R.string.permissions_section),
                description = stringResource(R.string.permissions_section_description),
            ) {
                PermissionsList(
                    permissions = if (showReminder) {
                        WennPermission.entries
                    } else {
                        WennPermission.entries - WennPermission.EXACT_ALARMS
                    },
                )
            }
        }

        StaggeredAppear(6) {
            BackupSection(
                exporter = exporter,
                canExport = cycleDays.isNotEmpty(),
                restoreTarget = if (!canEdit) {
                    null
                } else {
                    { onProgress ->
                        RestoreTarget(
                            upsertCycleDay = { date, fields ->
                                repository.upsertCycleDay(date, fields).exceptionOrNull()?.let { it.message ?: "" }
                            },
                            // Mots doux (Duo) : seuls ceux écrits par cet appareil peuvent être recréés.
                            notes = duo?.let { repo ->
                                RestoreNotesTarget(
                                    existing = partnerNotes,
                                    userId = repo.session.memberId,
                                    add = { date, message ->
                                        repo.addPartnerNote(date, message).exceptionOrNull()?.let { it.message ?: "" }
                                    },
                                )
                            },
                            onProgress = onProgress,
                        )
                    }
                },
            )
        }

        // Rien n'est affiché sans plantage récent : pas d'enveloppe (pas d'espace vide).
        CrashSection()

        StaggeredAppear(7) { UpdateSection(container.updateManager) }

        if (duo != null) {
            if (isOwner) StaggeredAppear(8) { OrbitSection(container, linked = spaceInfo?.orbitLinked == true) }
            StaggeredAppear(9) {
                CoupleSection(
                    container = container,
                    info = spaceInfo,
                    role = role,
                    coupleName = coupleName,
                    exporter = exporter,
                    canExport = cycleDays.isNotEmpty(),
                )
            }
        }

        StaggeredAppear(10) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (duo != null) UnlinkDeviceButton(container, pendingCount)
                TextButton(onClick = onChangeMode) {
                    Text(stringResource(if (isDuo) R.string.settings_to_solo else R.string.settings_to_duo))
                }
            }
        }
    }
}

/** « Délier cet appareil » : prévient si des écritures n'ont pas encore été envoyées. */
@Composable
private fun UnlinkDeviceButton(container: AppContainer, pendingCount: Int) {
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf(false) }

    fun unlink() {
        if (unlinking) return
        confirm = false
        unlinking = true
        scope.launch {
            try {
                container.unlinkDevice()
            } finally {
                unlinking = false
            }
        }
    }

    TextButton(onClick = { if (pendingCount > 0) confirm = true else unlink() }, enabled = !unlinking) {
        Text(stringResource(R.string.settings_unlink), color = MaterialTheme.colorScheme.error)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.settings_unlink)) },
            text = { Text(pluralStringResource(R.plurals.settings_unlink_confirm, pendingCount, pendingCount)) },
            confirmButton = {
                TextButton(onClick = ::unlink) {
                    Text(stringResource(R.string.settings_unlink_confirm_button), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}
