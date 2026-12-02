package io.karelisio.wenn.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.R
import io.karelisio.wenn.reminder.REMINDER_DAYS_BEFORE_OPTIONS
import io.karelisio.wenn.reminder.reminderTriggerTime
import io.karelisio.wenn.ui.permissions.PermissionRow
import io.karelisio.wenn.ui.permissions.WennPermission
import io.karelisio.wenn.ui.permissions.rememberNotificationPermissionRequest
import io.karelisio.wenn.ui.permissions.rememberPermissionGranted
import kotlinx.coroutines.launch

/** Message affiché après l'activation (enablePeriodReminder de la v1). */
private fun reminderStatus(nextPeriodStart: String?, daysBefore: Int): Int = when {
    nextPeriodStart == null -> R.string.reminder_no_prediction
    reminderTriggerTime(nextPeriodStart, daysBefore) == null -> R.string.reminder_past
    else -> R.string.reminder_scheduled
}

/**
 * Rappel de règles (NotificationsCard + ExactAlarmCard de la v1) : activé par
 * appareil, délai enregistré par [onDaysBeforeChange] (local en Solo, sur le
 * serveur en Duo). La programmation suit ensuite toute seule la prédiction.
 */
@Composable
fun ReminderSection(
    enabled: Boolean,
    /** null tant que le délai n'est pas connu (Duo pas encore synchronisé). */
    daysBefore: Int?,
    nextPeriodStart: String?,
    onEnabledChange: suspend (Boolean) -> Unit,
    /** Renvoie un message d'erreur, null si enregistré. */
    onDaysBeforeChange: suspend (Int) -> String?,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var status by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val currentDays = daysBefore ?: 2
    val requestPermission = rememberNotificationPermissionRequest { granted ->
        scope.launch {
            if (granted) {
                onEnabledChange(true)
                status = resources.getString(reminderStatus(nextPeriodStart, currentDays))
            } else {
                status = resources.getString(R.string.reminder_permission_denied)
            }
        }
    }

    fun toggle(on: Boolean) {
        if (on) {
            requestPermission()
        } else {
            status = null
            scope.launch { onEnabledChange(false) }
        }
    }

    SettingsSection(
        title = stringResource(R.string.reminder_section),
        description = stringResource(R.string.reminder_section_description),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = enabled, role = Role.Switch, onValueChange = ::toggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.reminder_enable),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = enabled, onCheckedChange = null)
        }
        Text(stringResource(R.string.reminder_days_label), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            REMINDER_DAYS_BEFORE_OPTIONS.forEach { days ->
                FilterChip(
                    selected = daysBefore == days,
                    enabled = daysBefore != null && !saving,
                    onClick = {
                        if (days == daysBefore) return@FilterChip
                        saving = true
                        scope.launch {
                            val error = onDaysBeforeChange(days)
                            saving = false
                            status = when {
                                error != null -> resources.getString(R.string.reminder_days_error, error)
                                enabled -> resources.getString(reminderStatus(nextPeriodStart, days))
                                else -> null
                            }
                        }
                    },
                    label = {
                        Text(
                            if (days == 0) {
                                stringResource(R.string.reminder_day_of)
                            } else {
                                pluralStringResource(R.plurals.reminder_days_before, days, days)
                            },
                        )
                    },
                )
            }
        }
        StatusText(status)
        // Comme ExactAlarmCard : seulement si le réglage manque, une fois le rappel activé.
        val exactGranted = rememberPermissionGranted(WennPermission.EXACT_ALARMS)
        if (enabled && !exactGranted && WennPermission.EXACT_ALARMS.applicable) {
            PermissionRow(WennPermission.EXACT_ALARMS)
        }
    }
}
