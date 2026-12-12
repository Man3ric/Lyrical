package com.man3ric.lyrical

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.man3ric.lyrical.ui.library.LibraryScreen
import com.man3ric.lyrical.ui.login.LoginWebViewScreen
import com.man3ric.lyrical.ui.onboarding.OnboardingScreen
import com.man3ric.lyrical.ui.settings.SettingsScreen
import com.man3ric.lyrical.ui.theme.LyricalTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val app = application as LyricalApp
            val smokedMode by app.smokedMode.collectAsStateWithLifecycle()
            LyricalTheme(smokedMode = smokedMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LyricalNavHost()
                }
            }
        }
    }
}

@Composable
fun LyricalNavHost() {
    val navController = rememberNavController()
    val app = LocalContext.current.applicationContext as LyricalApp
    val startDestination = remember {
        if (app.sessionStore.getOnboardingCompleted() || app.sessionStore.getMusicFolderUri() != null) {
            Routes.LIBRARY
        } else {
            Routes.ONBOARDING
        }
    }
    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onFinished = { navController.navigate(Routes.LIBRARY) },
                onLogin = { navController.navigate(Routes.LOGIN) }
            )
        }
        composable(Routes.LOGIN) {
            LoginWebViewScreen(
                onDone = { navController.popBackStack() }
            )
        }
        composable(Routes.LIBRARY) {
            LibraryScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenLogin = { navController.navigate(Routes.LOGIN) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
}
