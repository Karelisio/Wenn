package io.karelisio.wenn.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.karelisio.wenn.R
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.ui.calendar.CalendarScreen
import io.karelisio.wenn.ui.screens.SettingsScreen
import io.karelisio.wenn.ui.screens.TrendsScreen

/** Onglets de la barre du bas. */
enum class TopLevelDestination(
    val route: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
) {
    Calendar("calendar", R.string.nav_calendar, R.drawable.ic_nav_calendar_month, R.drawable.ic_nav_calendar_month_fill1),
    Trends("trends", R.string.nav_trends, R.drawable.ic_nav_insights, R.drawable.ic_nav_insights_fill1),
    Settings("settings", R.string.nav_settings, R.drawable.ic_nav_settings, R.drawable.ic_nav_settings_fill1),
}

@Composable
fun WennNavShell(
    repository: CycleRepository,
    onChangeMode: () -> Unit,
    /** Duo : délier cet appareil (null en Solo). */
    onUnlinkDevice: (suspend () -> Unit)? = null,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentRoute == destination.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                painter = painterResource(if (selected) destination.selectedIcon else destination.icon),
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(destination.label)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Calendar.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(TopLevelDestination.Calendar.route) { CalendarScreen(repository) }
            composable(TopLevelDestination.Trends.route) { TrendsScreen() }
            composable(TopLevelDestination.Settings.route) {
                SettingsScreen(repository = repository, onChangeMode = onChangeMode, onUnlinkDevice = onUnlinkDevice)
            }
        }
    }
}
