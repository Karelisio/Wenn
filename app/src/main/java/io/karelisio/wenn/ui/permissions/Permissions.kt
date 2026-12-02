package io.karelisio.wenn.ui.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.karelisio.wenn.R

/** Autorisations système dont Wenn a besoin (Réglages, et l'onboarding plus tard). */
enum class WennPermission(@param:StringRes val title: Int, @param:StringRes val description: Int) {
    NOTIFICATIONS(R.string.permission_notifications, R.string.permission_notifications_description),
    EXACT_ALARMS(R.string.permission_exact_alarms, R.string.permission_exact_alarms_description),
    INSTALL_PACKAGES(R.string.permission_install, R.string.permission_install_description),
    BATTERY(R.string.permission_battery, R.string.permission_battery_description);

    /** Sans objet sur cette version d'Android (toujours accordée). */
    val applicable: Boolean
        get() = this != EXACT_ALARMS || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun isGranted(context: Context): Boolean = when (this) {
        NOTIFICATIONS -> {
            val runtime = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            runtime && NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        EXACT_ALARMS -> Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        INSTALL_PACKAGES -> context.packageManager.canRequestPackageInstalls()
        BATTERY -> context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Écran système où l'accorder. */
    @SuppressLint("BatteryLife") // demandé explicitement par l'utilisatrice, pour les rappels et la sync
    fun settingsIntent(context: Context): Intent {
        val packageUri = "package:${context.packageName}".toUri()
        return when (this) {
            NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            EXACT_ALARMS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
            }
            INSTALL_PACKAGES -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri)
            BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        }
    }
}

/** Ouvre l'écran système de [permission] (fiche de l'appli en repli). */
fun openPermissionSettings(context: Context, permission: WennPermission) {
    try {
        context.startActivity(permission.settingsIntent(context))
    } catch (_: ActivityNotFoundException) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
            )
        }
    }
}

/** État de [permission], revérifié à chaque retour sur l'écran (ON_RESUME). */
@Composable
fun rememberPermissionGranted(permission: WennPermission): Boolean {
    val context = LocalContext.current
    var check by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { check++ }
    return remember(check) { permission.isGranted(context) }
}

/**
 * Demande la permission de notification (Android 13+) puis appelle
 * [onResult] avec l'état final. Avant Android 13, ou si la demande a déjà été
 * refusée une fois, ouvre les réglages de notification de l'appli.
 */
@Composable
fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked = true
        onResult(WennPermission.NOTIFICATIONS.isGranted(context))
    }
    return {
        when {
            WennPermission.NOTIFICATIONS.isGranted(context) -> onResult(true)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !asked ->
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> {
                openPermissionSettings(context, WennPermission.NOTIFICATIONS)
                onResult(false)
            }
        }
    }
}

/** Une autorisation : titre, explication, et « Autoriser » tant qu'elle manque. */
@Composable
fun PermissionRow(permission: WennPermission, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val granted = rememberPermissionGranted(permission)
    val requestNotifications = rememberNotificationPermissionRequest { }
    Row(
        modifier = modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(permission.title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(permission.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (granted) {
            Text(
                stringResource(R.string.permission_granted),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            FilledTonalButton(
                onClick = {
                    if (permission == WennPermission.NOTIFICATIONS) {
                        requestNotifications()
                    } else {
                        openPermissionSettings(context, permission)
                    }
                },
            ) { Text(stringResource(R.string.permission_allow)) }
        }
    }
}

/** Liste des autorisations [permissions] (celles sans objet sur cet Android sont omises). */
@Composable
fun PermissionsList(
    modifier: Modifier = Modifier,
    permissions: List<WennPermission> = WennPermission.entries,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        permissions.filter { it.applicable }.forEach { PermissionRow(it) }
    }
}
