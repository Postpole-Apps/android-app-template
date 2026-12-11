package com.postpole.template.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.postpole.template.ui.home.HomeScreen
import com.postpole.template.ui.pro.ProScreen
import com.postpole.template.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val PRO = "pro"

    /** Optional Pro screen argument: where the user came from, e.g. `auto_items_milestone`. */
    const val PRO_TRIGGER_ARG = "trigger"

    /** The nav pattern for the Pro screen; the trigger is optional. */
    const val PRO_PATTERN = "pro?trigger={trigger}"

    /** The route to open the Pro screen, with an optional trigger (an enum value, so it is URL-safe). */
    fun pro(trigger: String? = null) = if (trigger == null) PRO else "$PRO?$PRO_TRIGGER_ARG=$trigger"
}

@Composable
fun AppNavHost(onScreen: (route: String, trigger: String?) -> Unit = { _, _ -> }) {
    val navController = rememberNavController()
    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, arguments ->
            // The Pro route carries an optional argument; report the plain route name.
            destination.route?.substringBefore('?')?.let { route ->
                onScreen(route, arguments?.getString(Routes.PRO_TRIGGER_ARG))
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenPro = { trigger -> navController.navigate(Routes.pro(trigger)) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenPro = { navController.navigate(Routes.pro()) },
            )
        }
        composable(
            route = Routes.PRO_PATTERN,
            arguments = listOf(
                navArgument(Routes.PRO_TRIGGER_ARG) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            ProScreen(onBack = { navController.popBackStack() })
        }
    }
}
