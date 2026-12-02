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
fun CalendarScreen() = PlaceholderScreen(
    title = R.string.nav_calendar,
    body = R.string.calendar_placeholder,
    shape = MaterialShapes.Cookie9Sided.toShape(),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrendsScreen() = PlaceholderScreen(
    title = R.string.nav_trends,
    body = R.string.trends_placeholder,
    shape = MaterialShapes.Sunny.toShape(),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen() = PlaceholderScreen(
    title = R.string.nav_settings,
    body = R.string.settings_placeholder,
    shape = MaterialShapes.Flower.toShape(),
)

/** Écran provisoire : une forme expressive, un titre et une phrase. */
@Composable
private fun PlaceholderScreen(@StringRes title: Int, @StringRes body: Int, shape: Shape) {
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
    }
}

@Preview(showBackground = true)
@Composable
private fun CalendarScreenPreview() {
    WennTheme(dynamicColor = false) { CalendarScreen() }
}
