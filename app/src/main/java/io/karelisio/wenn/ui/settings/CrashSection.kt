package io.karelisio.wenn.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.karelisio.wenn.R
import io.karelisio.wenn.crash.CrashLog
import io.karelisio.wenn.crash.CrashReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dernière fermeture inattendue (CrashCard) : n'apparaît que s'il y a quelque chose à signaler. */
@Composable
fun CrashSection() {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var crash by remember { mutableStateOf<CrashReport?>(null) }
    var copyStatus by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        crash = withContext(Dispatchers.IO) { CrashLog.read(context) }
    }
    val report = crash ?: return

    SettingsSection(
        title = stringResource(R.string.crash_section),
        description = report.whenText?.let { stringResource(R.string.crash_description_when, it) }
            ?: stringResource(R.string.crash_description),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 160.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
        ) {
            // Sélectionnable : copie à la main si le presse-papiers est refusé.
            SelectionContainer {
                Text(
                    report.trace,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { scope.launch { copyStatus = clipboard.copyText("Wenn", report.trace) } },
            ) {
                Text(
                    stringResource(
                        when (copyStatus) {
                            true -> R.string.crash_copied
                            else -> R.string.copy
                        },
                    ),
                )
            }
            TextButton(
                onClick = {
                    CrashLog.clear(context)
                    crash = null
                },
            ) { Text(stringResource(R.string.crash_clear)) }
        }
        if (copyStatus == false) StatusText(stringResource(R.string.copy_failed))
    }
}
