package io.karelisio.wenn.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.R
import io.karelisio.wenn.data.SettingsStore
import io.karelisio.wenn.data.ThemeMode

private val THEME_LABELS = mapOf(
    ThemeMode.SYSTEM to R.string.theme_system,
    ThemeMode.LIGHT to R.string.theme_light,
    ThemeMode.DARK to R.string.theme_dark,
)

/** Mêmes paliers que UiScaleContext de la v1. */
private val UI_SCALE_LABELS = listOf(
    R.string.ui_scale_small,
    R.string.ui_scale_normal,
    R.string.ui_scale_large,
    R.string.ui_scale_xlarge,
)

@Composable
fun ThemeSection(themeMode: ThemeMode, onThemeModeChange: (ThemeMode) -> Unit) {
    SettingsSection(stringResource(R.string.settings_theme)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val modes = ThemeMode.entries
            modes.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = mode == themeMode,
                    onClick = { onThemeModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                ) { Text(stringResource(THEME_LABELS.getValue(mode))) }
            }
        }
    }
}

@Composable
fun UiScaleSection(scale: Float, onScaleChange: (Float) -> Unit) {
    SettingsSection(
        title = stringResource(R.string.settings_ui_scale),
        description = stringResource(R.string.settings_ui_scale_description),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsStore.UI_SCALES.forEachIndexed { index, value ->
                FilterChip(
                    selected = value == scale,
                    onClick = { onScaleChange(value) },
                    label = { Text(stringResource(UI_SCALE_LABELS[index])) },
                )
            }
        }
    }
}
