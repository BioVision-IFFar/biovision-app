package br.edu.iffar.biovision.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import androidx.navigation.compose.currentBackStackEntryAsState
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.notifications.LocalNotification
import br.edu.iffar.biovision.data.local.media.SharedMediaRequest
import br.edu.iffar.biovision.ui.notifications.NotificationsScreen
import br.edu.iffar.biovision.ui.air.AirViewModel
import br.edu.iffar.biovision.ui.air.AirState
import br.edu.iffar.biovision.ui.air.AirResultOverlay
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import br.edu.iffar.biovision.ui.recognition.ImageRecognitionViewModel
import br.edu.iffar.biovision.ui.recognition.FastSpeciesRecognitionOverlay
import br.edu.iffar.biovision.ui.recognition.RecognitionPresentation
import br.edu.iffar.biovision.ui.recognition.FastImageRecognitionState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import br.edu.iffar.biovision.ui.audio.AudioDetailScreen
import br.edu.iffar.biovision.ui.audio.SavedAudiosScreen
import br.edu.iffar.biovision.ui.auth.splash.SplashScreen
import br.edu.iffar.biovision.ui.home.HomeViewModel
import br.edu.iffar.biovision.ui.main.MainScreen
import br.edu.iffar.biovision.ui.photo.PhotoDetailScreen
import br.edu.iffar.biovision.ui.photo.SavedPhotosScreen
import br.edu.iffar.biovision.ui.settings.ContributeImageScreen
import br.edu.iffar.biovision.ui.settings.LocalNameScreen
import br.edu.iffar.biovision.ui.settings.ReportImageScreen
import br.edu.iffar.biovision.ui.settings.SettingsScreen
import br.edu.iffar.biovision.ui.settings.TermsScreen
import br.edu.iffar.biovision.ui.settings.LicensesScreen
import br.edu.iffar.biovision.ui.settings.TutorialScreen
import br.edu.iffar.biovision.ui.species.SpeciesDetailScreen
import br.edu.iffar.biovision.ui.species.SpeciesGalleryScreen
import br.edu.iffar.biovision.ui.welcome.WelcomeScreen

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Welcome : Screen("welcome")
    object LocalName : Screen("local_name")
    object Terms : Screen("terms")
    object Tutorial : Screen("tutorial")
    object Home : Screen("home")
    object Notifications : Screen("notifications")
    object Settings : Screen("settings")
    object ContributeImage : Screen("contribute_image")
    object ReportImage : Screen("report_image")
    object SpeciesGallery : Screen("species_gallery")
    object SavedAudios : Screen("saved_audios")
    object AudioDetail : Screen("audio_detail/{audioId}") {
        fun createRoute(audioId: String) = "audio_detail/$audioId"
    }
    object SavedPhotos : Screen("saved_photos")
    object PhotoDetail : Screen("photo_detail/{photoId}") {
        fun createRoute(photoId: String) = "photo_detail/$photoId"
    }
    object SpeciesDetail : Screen("species_detail/{scientificName}") {
        fun createRoute(scientificName: String) = "species_detail/${android.net.Uri.encode(scientificName)}"
    }
}

@androidx.compose.runtime.Composable
fun AppNavigation(notificationId: String? = null, onNotificationHandled: () -> Unit = {},
                  sharedMedia: SharedMediaRequest? = null, onSharedMediaHandled: () -> Unit = {}) {
    val navController = rememberNavController()
    val homeViewModel: HomeViewModel = viewModel()
    val app = navController.context.applicationContext as BioVisionApplication
    val backStack by navController.currentBackStackEntryAsState()
    LaunchedEffect(sharedMedia?.id, backStack?.destination?.route) {
        val route = backStack?.destination?.route
        if (sharedMedia != null && route != null && route !in listOf("splash", "welcome", "local_name", "terms", "tutorial", "home")) {
            navController.navigate(Screen.Home.route) { popUpTo(Screen.Home.route); launchSingleTop = true }
        }
    }
    val openNotification: (LocalNotification) -> Unit = { item ->
        when (item.kind) {
            "discovery" -> item.scientificName?.let { navController.navigate(Screen.SpeciesDetail.createRoute(it)) }
            "video" -> navController.navigate("notification_result/${item.id}") { launchSingleTop = true }
            "air" -> navController.navigate("air_notification_result/${item.id}") { launchSingleTop = true }
            else -> {
                navController.navigate(Screen.Home.route) { popUpTo(Screen.Home.route) { inclusive = true } }
            }
        }
    }
    LaunchedEffect(notificationId, backStack?.destination?.route) {
        val route = backStack?.destination?.route
        if (notificationId != null && route != null && route !in listOf("splash", "welcome", "local_name", "terms", "tutorial")) {
            val entry = app.notificationHistory.get(notificationId)
            onNotificationHandled()
            navController.navigate(Screen.Notifications.route) { launchSingleTop = true }
            if (entry != null && entry.kind != "download") openNotification(entry)
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route,
        modifier = Modifier.fillMaxSize().background(Color(0xFF121411)),
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { 300 },
                animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(450))
        },
        exitTransition = { fadeOut(animationSpec = tween(450)) },
        popEnterTransition = { fadeIn(animationSpec = tween(450)) },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { 300 },
                animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(450))
        }
    ) {
        composable(
            route = Screen.Splash.route,
            exitTransition = { fadeOut(animationSpec = tween(600)) }
        ) {
            SplashScreen(
                onReviewTerms = {
                    navController.navigate(Screen.Terms.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                },
                onStartWelcome = {
                    navController.navigate(Screen.Welcome.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                },
                onNavigateToHome = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Welcome.route) {
            WelcomeScreen(
                onProceed = {
                    navController.navigate(Screen.LocalName.route)
                }
            )
        }

        composable(Screen.LocalName.route) {
            LocalNameScreen(
                onContinue = {
                    navController.navigate(Screen.Terms.route)
                }
            )
        }

        composable(Screen.Terms.route) {
            TermsScreen(
                onConfirm = {
                    navController.navigate(Screen.Tutorial.route)
                }
            )
        }

        composable(Screen.Tutorial.route) {
            TutorialScreen(
                onFinishTutorial = {
                    homeViewModel.refreshUser(navController.context)
                    navController.navigate(Screen.Home.route) {
                        popUpTo(navController.graph.id) { inclusive = false }
                    }
                }
            )
        }

        composable(Screen.Home.route) {
            MainScreen(navController, homeViewModel, sharedMedia, onSharedMediaHandled)
        }

        composable(Screen.Notifications.route) {
            NotificationsScreen(onBack = { navController.popBackStack() }, onOpen = openNotification)
        }
        composable("air_notification_result/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            val model: AirViewModel = viewModel()
            val state by model.state.collectAsState()
            val photoExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) {
                it?.let(model::export)
            }
            val videoExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) {
                it?.let(model::export)
            }
            LaunchedEffect(id) { model.openBackgroundResult(id) }
            val items by app.notificationHistory.entries.collectAsState()
            if (items.none { it.id == id }) {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
            val close = { model.dismiss(); navController.popBackStack(); Unit }
            AirResultOverlay(state, onDismiss = close, onBackground = close,
                onSave = { model.save(null) }, onDownload = {
                    (state as? AirState.Result)?.let {
                        if (it.analysis.summary.isVideo) videoExport.launch("BioVision-AIR.mp4")
                        else photoExport.launch("BioVision-AIR.jpg")
                    }
                })
        }
        composable("notification_result/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            val model: ImageRecognitionViewModel = viewModel()
            val state by model.state.collectAsState()
            LaunchedEffect(id) { model.openBackgroundResult(id) }
            val items by app.notificationHistory.entries.collectAsState()
            if (items.none { it.id == id }) {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
            FastSpeciesRecognitionOverlay(state = state,
                onDismiss = { model.dismiss(); navController.popBackStack() },
                onBackground = { model.dismiss(); navController.popBackStack() },
                onSave = { model.saveResult(null) },
                onRetry = { file -> model.recognize(file, isVideo = true) },
                onOpenSpecies = { name -> navController.navigate(Screen.SpeciesDetail.createRoute(name)) },
                presentation = RecognitionPresentation.FullScreen)
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onOpenContributeImage = { navController.navigate(Screen.ContributeImage.route) },
                onOpenReportImage = { navController.navigate(Screen.ReportImage.route) },
                onOpenTerms = { navController.navigate("terms_readonly") },
                onOpenLicenses = { navController.navigate("licenses") },
                onOpenTutorial = { navController.navigate("tutorial_review") },
                onNavigateBack = { navController.popBackStack() },
                onNameChanged = { homeViewModel.refreshUser(navController.context) },
                onCatalogImported = {
                    homeViewModel.refreshUser(navController.context)
                    homeViewModel.refreshStatistics(navController.context)
                },
                onDataCleared = {
                    navController.navigate(Screen.LocalName.route) {
                        popUpTo(Screen.Home.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.ContributeImage.route) {
            ContributeImageScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.ReportImage.route) {
            ReportImageScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.SavedAudios.route) {
            SavedAudiosScreen(
                onNavigateBack = { navController.popBackStack() },
                onAudioClick = { audioId -> navController.navigate(Screen.AudioDetail.createRoute(audioId)) }
            )
        }
        composable("terms_readonly") {
            TermsScreen(onConfirm = { navController.popBackStack() }, readOnly = true)
        }
        composable("licenses") {
            LicensesScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable("tutorial_review") {
            TutorialScreen(onFinishTutorial = { navController.popBackStack() })
        }
        composable(
            route = Screen.AudioDetail.route,
            arguments = listOf(navArgument("audioId") { type = NavType.StringType })
        ) { entry ->
            val audioId = entry.arguments?.getString("audioId") ?: return@composable
            AudioDetailScreen(audioId = audioId, onNavigateBack = { navController.popBackStack() })
        }

        composable(Screen.SavedPhotos.route) {
            SavedPhotosScreen(
                onNavigateBack = { navController.popBackStack() },
                onPhotoClick = { photoId -> navController.navigate(Screen.PhotoDetail.createRoute(photoId)) }
            )
        }
        composable(
            route = Screen.PhotoDetail.route,
            arguments = listOf(navArgument("photoId") { type = NavType.StringType })
        ) { entry ->
            val photoId = entry.arguments?.getString("photoId") ?: return@composable
            PhotoDetailScreen(photoId = photoId, onNavigateBack = { navController.popBackStack() })
        }

        composable(Screen.SpeciesGallery.route) {
            SpeciesGalleryScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToDetail = { name -> navController.navigate(Screen.SpeciesDetail.createRoute(name)) }
            )
        }
        composable(
            route = Screen.SpeciesDetail.route,
            arguments = listOf(navArgument("scientificName") { type = NavType.StringType })
        ) { entry ->
            val name = entry.arguments?.getString("scientificName") ?: return@composable
            SpeciesDetailScreen(scientificName = name, onNavigateBack = { navController.popBackStack() })
        }
    }
}
