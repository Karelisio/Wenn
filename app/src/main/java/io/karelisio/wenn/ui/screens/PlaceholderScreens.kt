package io.karelisio.wenn.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.R
import io.karelisio.wenn.ui.theme.WennTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrendsScreen() = PlaceholderScreen(
    title = R.string.nav_trends,
    body = R.string.trends_placeholder,
    shape = MaterialShapes.Sunny.toShape(),
)

/** Réglages provisoires (jalon 5) : seulement le changement de mode. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(onChangeMode: () -> Unit) = PlaceholderScreen(
    title = R.string.nav_settings,
    body = R.string.settings_placeholder,
    shape = MaterialShapes.Flower.toShape(),
) {
    FilledTonalButton(onClick = onChangeMode) { Text(stringResource(R.string.settings_change_mode)) }
}

/** Écran provisoire : une forme expressive, un titre, une phrase et d'éventuelles actions. */
@Composable
private fun PlaceholderScreen(
    @StringRes title: Int,
    @StringRes body: Int,
    shape: Shape,
    actions: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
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
    WennTheme(dynamicColor = false) { SettingsScreen(onChangeMode = {}) }
}
