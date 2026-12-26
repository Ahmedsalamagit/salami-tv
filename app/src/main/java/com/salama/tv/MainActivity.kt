package com.salama.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.salama.tv.ui.CatalogViewModel
import com.salama.tv.ui.MainNav
import com.salama.tv.ui.MainScreen
import com.salama.tv.ui.screens.FullListScreen
import com.salama.tv.ui.detail.MovieDetailScreen
import com.salama.tv.ui.detail.SeriesDetailScreen
import com.salama.tv.ui.screens.LoginScreen
import com.salama.tv.ui.theme.Salama
import com.salama.tv.ui.theme.SalamaTheme
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SalamaTheme {
                Box(Modifier.fillMaxSize().background(Salama.Bg)) {
                    SalamaRoot()
                }
            }
        }
    }
}

@Composable
private fun SalamaRoot() {
    val app = SalamaApp.instance
    val catalog: CatalogViewModel = viewModel()
    var start by remember { mutableStateOf<String?>(null) }

    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    LaunchedEffect(Unit) {
        // Debug builds only: allow `adb shell am start ... --es server ... --es user ... --es pass ...`
        // so the store-screenshot job can sign in without typing on the emulator.
        val debuggable = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val extras = activity?.intent?.extras
        if (debuggable && extras?.getString("server") != null) {
            val a = com.salama.tv.data.Account(
                com.salama.tv.data.XtreamRepository.normalizeServer(extras.getString("server").orEmpty()),
                extras.getString("user").orEmpty(),
                extras.getString("pass").orEmpty(),
            )
            app.prefs.setAccount(a)
        }
        if (debuggable && extras != null) {
            com.salama.tv.ui.DebugStart.tab = extras.getString("tab")
            com.salama.tv.ui.DebugStart.query = extras.getString("query")
            if (extras.containsKey("franco")) app.prefs.setFrancoSearch(extras.getBoolean("franco"))
        }
        val acc = app.prefs.account.first()
        start = if (acc != null) {
            app.repo.setAccount(acc)
            if (!catalog.state.value.loaded) catalog.load()
            "main"
        } else {
            "login"
        }
    }

    val startRoute = start
    if (startRoute == null) {
        Splash()
        return
    }

    val nav = rememberNavController()
    val mainNav = remember(nav) {
        MainNav(
            openMovie = { nav.navigate("movie/$it") },
            openSeries = { nav.navigate("series/$it") },
            openFullList = { nav.navigate("full") },
            addAccount = { nav.navigate("add_account") },
            logout = {
                nav.navigate("login") { popUpTo("main") { inclusive = true } }
            },
        )
    }

    LaunchedEffect(nav) {
        val debuggable = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val extras = activity?.intent?.extras
        if (debuggable && startRoute == "main" && extras != null) {
            val movie = extras.getInt("movie", 0)
            val series = extras.getInt("series", 0)
            if (movie > 0) nav.navigate("movie/$movie") else if (series > 0) nav.navigate("series/$series")
        }
    }

    NavHost(
        navController = nav,
        startDestination = startRoute,
        enterTransition = { fadeIn(tween(220)) },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(180)) },
    ) {
        composable("login") {
            LoginScreen(onSignedIn = {
                catalog.reset()
                catalog.load()
                nav.navigate("main") { popUpTo("login") { inclusive = true } }
            })
        }
        composable("main") {
            MainScreen(catalog, mainNav)
        }
        composable("add_account") {
            LoginScreen(onSignedIn = {
                catalog.reset()
                catalog.load()
                nav.navigate("main") { popUpTo("main") { inclusive = true } }
            })
        }
        composable("full") {
            FullListScreen(mainNav)
        }
        composable("movie/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { entry ->
            MovieDetailScreen(entry.arguments?.getInt("id") ?: 0)
        }
        composable("series/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { entry ->
            SeriesDetailScreen(entry.arguments?.getInt("id") ?: 0)
        }
    }
}

@Composable
private fun Splash() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("SALAMA TV", color = Salama.TextHi, fontSize = 44.sp, fontWeight = FontWeight.Black)
    }
}
