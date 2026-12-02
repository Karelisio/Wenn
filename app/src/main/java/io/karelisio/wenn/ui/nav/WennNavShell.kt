package io.karelisio.wenn.ui.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.R
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.ui.calendar.CalendarScreen
import io.karelisio.wenn.ui.settings.SettingsScreen
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import io.karelisio.wenn.ui.trends.TrendsScreen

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WennNavShell(
    container: AppContainer,
    repository: CycleRepository,
    onChangeMode: () -> Unit,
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
        // Fondu entre onglets (avec les specs du thème) ; aucun si les animations
        // sont supprimées. Le retour prédictif rejoue ces transitions pendant le geste.
        val reduceMotion = rememberReduceMotion()
        val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val enter: EnterTransition = if (reduceMotion) EnterTransition.None else fadeIn(fadeSpec) + scaleIn(scaleSpec, initialScale = 0.96f)
        val exit: ExitTransition = if (reduceMotion) ExitTransition.None else fadeOut(fadeSpec)
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Calendar.route,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { enter },
            exitTransition = { exit },
            popEnterTransition = { enter },
            popExitTransition = { exit },
        ) {
            composable(TopLevelDestination.Calendar.route) { CalendarScreen(repository) }
            composable(TopLevelDestination.Trends.route) { TrendsScreen(repository) }
            composable(TopLevelDestination.Settings.route) {
                SettingsScreen(container = container, repository = repository, onChangeMode = onChangeMode)
            }
        }
    }
}
