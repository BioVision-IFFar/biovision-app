package br.edu.iffar.biovision.ui.main

import android.Manifest
import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import androidx.lifecycle.viewmodel.compose.viewModel
import br.edu.iffar.biovision.ui.components.CameraBottomSheet
import br.edu.iffar.biovision.ui.components.CameraPresentation
import br.edu.iffar.biovision.ui.components.CameraIdSourceSheet
import br.edu.iffar.biovision.navigation.Screen
import br.edu.iffar.biovision.ui.home.HomeContent
import br.edu.iffar.biovision.ui.home.HomeViewModel
import br.edu.iffar.biovision.ui.models.ModelosContent
import br.edu.iffar.biovision.ui.models.ModelsMode
import br.edu.iffar.biovision.ui.models.ModeCircularReveal
import br.edu.iffar.biovision.ui.recognition.FastSpeciesRecognitionOverlay
import br.edu.iffar.biovision.ui.recognition.ImageRecognitionViewModel
import br.edu.iffar.biovision.ui.recognition.RecognitionPresentation
import br.edu.iffar.biovision.data.local.media.RecognitionMediaImporter
import br.edu.iffar.biovision.data.local.media.SharedMediaRequest
import br.edu.iffar.biovision.data.local.media.SharedMediaKind
import br.edu.iffar.biovision.ui.components.SharedMediaModelSheet
import br.edu.iffar.biovision.ui.components.AudioIdBottomSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import br.edu.iffar.biovision.data.local.air.AirCategory
import br.edu.iffar.biovision.data.local.air.AirLimits
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.ui.air.*

enum class Tab(val index: Int) {
    Inicial(0), Modelos(1)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    navController: NavController,
    homeViewModel: HomeViewModel,
    sharedMedia: SharedMediaRequest? = null,
    onSharedMediaHandled: () -> Unit = {}
) {
    var selectedTab by rememberSaveable(
        stateSaver = Saver(
            save = { it.name },
            restore = { name -> runCatching { Tab.valueOf(name) }.getOrDefault(Tab.Inicial) }
        )
    ) {
        mutableStateOf(Tab.Inicial)
    }
    var showCameraSheet by remember { mutableStateOf(false) }
    var showCameraIdSourceSheet by remember { mutableStateOf(false) }
    var showCameraIdSheet by remember { mutableStateOf(false) }
    var recognitionPresentation by remember { mutableStateOf(RecognitionPresentation.BottomWidget) }
    val imageRecognitionViewModel: ImageRecognitionViewModel = viewModel()
    val imageRecognitionState by imageRecognitionViewModel.state.collectAsState()
    val context = LocalContext.current
    val localSettings = remember(context) { LocalUserSettings(context) }
    var showAirTutorial by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val airViewModel: AirViewModel = viewModel()
    val airState by airViewModel.state.collectAsState()
    var airCategory by rememberSaveable { mutableStateOf<AirCategory?>(null) }
    var airAction by remember { mutableStateOf<String?>(null) }
    var showAirCamera by remember { mutableStateOf(false) }
    val airCameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        showAirCamera = granted
    }
    val airPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val category = airCategory
        if (uri != null && category != null) scope.launch {
            try {
                val media = RecognitionMediaImporter.import(context, uri, AirLimits.MAX_VIDEO_DURATION_MS)
                airViewModel.analyze(media.file, media.isVideo, category, homeViewModel.observationLocationName)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Toast.makeText(context, error.message, Toast.LENGTH_LONG).show()
            }
        }
    }
    val airPhotoDownload = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        uri?.let(airViewModel::export)
    }
    val airVideoDownload = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        uri?.let(airViewModel::export)
    }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    var modelsMode by rememberSaveable { mutableStateOf(ModelsMode.Recognition) }
    var sharedStage by rememberSaveable(sharedMedia?.id) { mutableStateOf("choose") }
    var sharedAudioUri by rememberSaveable { mutableStateOf<String?>(null) }
    var sharedImportJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(sharedMedia?.id) {
        if (sharedMedia != null) {
            sharedImportJob?.cancel()
            showCameraSheet = false
            showCameraIdSheet = false
            showCameraIdSourceSheet = false
            showAirCamera = false
            airAction = null
            showAirTutorial = false
            imageRecognitionViewModel.dismiss()
            airViewModel.dismiss()
            selectedTab = Tab.Modelos
            if (sharedStage == "import") sharedStage = "choose"
            if (sharedMedia.kind == SharedMediaKind.Audio) {
                modelsMode = ModelsMode.Recognition
                sharedAudioUri = sharedMedia.uri.toString()
                onSharedMediaHandled()
            } else sharedAudioUri = null
        }
    }
    fun importShared(category: AirCategory? = null) {
        val request = sharedMedia ?: return
        if (sharedStage == "import") return
        sharedStage = "import"
        sharedImportJob = scope.launch {
            try {
                val media = RecognitionMediaImporter.import(context, request.uri,
                    if (category != null) AirLimits.MAX_VIDEO_DURATION_MS else RecognitionMediaImporter.MAX_VIDEO_DURATION_MS,
                    request.mimeType)
                imageRecognitionViewModel.dismiss()
                airViewModel.dismiss()
                if (category == null) {
                    modelsMode = ModelsMode.Recognition
                    recognitionPresentation = RecognitionPresentation.FullScreen
                    imageRecognitionViewModel.recognize(media.file, homeViewModel.observationLocationName, isVideo = media.isVideo)
                } else {
                    modelsMode = ModelsMode.Air
                    airViewModel.analyze(media.file, media.isVideo, category, homeViewModel.observationLocationName)
                }
                onSharedMediaHandled()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                sharedStage = "choose"
                Toast.makeText(context, error.message ?: "Não foi possível abrir este arquivo.", Toast.LENGTH_LONG).show()
            }
        }
    }
    var revealTarget by remember { mutableStateOf<ModelsMode?>(null) }
    var revealOrigin by remember { mutableStateOf(Offset.Zero) }
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    val revealProgress = remember { Animatable(0f) }
    val revealClearingProgress = remember { Animatable(0f) }
    val navigationColor by animateColorAsState(modelsMode.navigationColor, tween(240), label = "mode_navigation_color")

    fun switchMode(target: ModelsMode, buttonCenter: Offset) {
        if (revealTarget != null || target == modelsMode) return
        revealOrigin = buttonCenter - rootOffset
        revealTarget = target
        scope.launch {
            try {
                revealProgress.snapTo(0f)
                revealClearingProgress.snapTo(0f)
                revealProgress.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
                modelsMode = target
                revealClearingProgress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
            } finally {
                revealTarget = null
                if (modelsMode == ModelsMode.Air && !localSettings.hasSeenAirTutorial()) showAirTutorial = true
            }
        }
    }

    BackHandler {
        if (selectedTab != Tab.Inicial) {
            selectedTab = Tab.Inicial
        } else {
            val currentTime = System.currentTimeMillis()
            if (currentTime - lastBackPressTime < 2000L) {
                (context as? Activity)?.finish()
            } else {
                lastBackPressTime = currentTime
                Toast.makeText(context, "Aperte novamente para sair", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == Tab.Inicial) {
            homeViewModel.refreshStatistics(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            showCameraSheet = true
        }
    }

    val cameraIdPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            recognitionPresentation = RecognitionPresentation.FullScreen
            showCameraIdSheet = true
        }
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val media = RecognitionMediaImporter.import(context, uri)
                    recognitionPresentation = RecognitionPresentation.FullScreen
                    imageRecognitionViewModel.recognize(
                        media.file, homeViewModel.observationLocationName, isVideo = media.isVideo
                    )
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    Toast.makeText(context, error.message ?: "Não foi possível abrir este arquivo.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { rootOffset = it.positionInWindow() }) {
        Scaffold(
            containerColor = Color(0xFF121411),
            bottomBar = {
                // Container principal da barra que permite overflow (transbordamento)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp), // Altura visível da barra preta
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // O fundo preto real
                    Surface(
                        color = Color.Black,
                        modifier = Modifier.fillMaxSize()
                    ) {}

                    // Linha de itens com o atalho central de reconhecimento.
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        NavBarItem(
                            selected = selectedTab == Tab.Inicial,
                            onClick = { selectedTab = Tab.Inicial },
                            icon = if (selectedTab == Tab.Inicial) Icons.Filled.Home else Icons.Outlined.Home,
                            label = "Inicial",
                            selectedColor = navigationColor
                        )

                        // Espaçador para o botão central
                        Spacer(modifier = Modifier.width(70.dp))

                        NavBarItem(
                            selected = selectedTab == Tab.Modelos,
                            onClick = { selectedTab = Tab.Modelos },
                            icon = if (selectedTab == Tab.Modelos) Icons.Filled.Search else Icons.Outlined.Search,
                            label = "Modelos",
                            selectedColor = navigationColor
                        )
                    }

                    // O BOTÃO VERDE CENTRAL - Posicionado de forma absoluta para flutuar
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-24).dp) // Sobe 24dp para fora da barra preta
                            .size(70.dp)
                            .testTag("quick-recognition")
                            .zIndex(1f) // Garante que fique acima de tudo
                            .graphicsLayer(clip = false) // Desativa qualquer corte de camada
                            .clip(CircleShape)
                            .background(navigationColor)
                            .clickable {
                                if (modelsMode == ModelsMode.Recognition) permissionLauncher.launch(Manifest.permission.CAMERA)
                                else airAction = "capture"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = if (modelsMode == ModelsMode.Air) "BioVision AIR" else "Reconhecer",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    label = "TabTransition",
                    transitionSpec = {
                        val direction = if (targetState.index > initialState.index)
                            AnimatedContentTransitionScope.SlideDirection.Left
                        else
                            AnimatedContentTransitionScope.SlideDirection.Right

                        slideIntoContainer(
                            towards = direction,
                            animationSpec = tween(400)
                        ) + fadeIn(animationSpec = tween(400)) togetherWith
                            slideOutOfContainer(
                                towards = direction,
                                animationSpec = tween(400)
                            ) + fadeOut(animationSpec = tween(400))
                    }
                ) { targetTab ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (targetTab) {
                            Tab.Inicial -> HomeContent(
                                onNavigateToNotifications = { navController.navigate(Screen.Notifications.route) },
                                onOpenAir = {
                                    modelsMode = ModelsMode.Air
                                    selectedTab = Tab.Modelos
                                    showAirTutorial = !localSettings.hasSeenAirTutorial()
                                },
                                homeViewModel = homeViewModel,
                                onNavigateToModelos = { selectedTab = Tab.Modelos },
                                onNavigateToSpeciesDetail = { scientificName ->
                                    navController.navigate(Screen.SpeciesDetail.createRoute(scientificName))
                                },
                                onOpenImageRecognition = {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            )
                            Tab.Modelos -> ModelosContent(
                                navController = navController,
                                locationName = homeViewModel.locationName,
                                onOpenCameraId = {
                                    showCameraIdSourceSheet = true
                                },
                                mode = modelsMode,
                                onModeChange = ::switchMode,
                                onAirCapture = { airAction = "capture" },
                                onAirImport = { airAction = "import" }
                            )
                        }
                    }
                }
            }
        }

        FastSpeciesRecognitionOverlay(
            state = imageRecognitionState,
            onDismiss = {
                imageRecognitionViewModel.dismiss()
                recognitionPresentation = RecognitionPresentation.BottomWidget
            },
            onSave = { imageRecognitionViewModel.saveResult(homeViewModel.observationLocationName) },
            onRetry = { file ->
                val video = when (val state = imageRecognitionState) {
                    is br.edu.iffar.biovision.ui.recognition.FastImageRecognitionState.Error -> state.isVideo
                    is br.edu.iffar.biovision.ui.recognition.FastImageRecognitionState.Result -> state.isVideo
                    else -> false
                }
                imageRecognitionViewModel.recognize(file, isVideo = video)
            },
            onBackground = { imageRecognitionViewModel.dismiss() },
            onOpenSpecies = { scientificName ->
                imageRecognitionViewModel.dismiss()
                recognitionPresentation = RecognitionPresentation.BottomWidget
                navController.navigate(Screen.SpeciesDetail.createRoute(scientificName))
            },
            presentation = recognitionPresentation
        )

        CameraBottomSheet(
            show = showCameraSheet,
            onDismiss = { showCameraSheet = false },
            onPhotoCaptured = { photoFile ->
                showCameraSheet = false
                recognitionPresentation = RecognitionPresentation.BottomWidget
                imageRecognitionViewModel.recognize(photoFile, homeViewModel.observationLocationName, isVideo = false)
            },
            onVideoCaptured = { videoFile ->
                showCameraSheet = false
                recognitionPresentation = RecognitionPresentation.BottomWidget
                imageRecognitionViewModel.recognize(videoFile, homeViewModel.observationLocationName, isVideo = true)
            },
            presentation = CameraPresentation.BottomWidget
        )

        CameraBottomSheet(
            show = showCameraIdSheet,
            onDismiss = { showCameraIdSheet = false },
            onPhotoCaptured = { photoFile ->
                showCameraIdSheet = false
                recognitionPresentation = RecognitionPresentation.FullScreen
                imageRecognitionViewModel.recognize(photoFile, homeViewModel.observationLocationName, isVideo = false)
            },
            onVideoCaptured = { videoFile ->
                showCameraIdSheet = false
                recognitionPresentation = RecognitionPresentation.FullScreen
                imageRecognitionViewModel.recognize(videoFile, homeViewModel.observationLocationName, isVideo = true)
            },
            presentation = CameraPresentation.FullScreenDialog
        )

        if (showCameraIdSourceSheet) {
            CameraIdSourceSheet(
                onDismiss = { showCameraIdSourceSheet = false },
                onTakePhoto = {
                    showCameraIdSourceSheet = false
                    cameraIdPermissionLauncher.launch(Manifest.permission.CAMERA)
                },
                onChooseFile = {
                    showCameraIdSourceSheet = false
                    mediaPickerLauncher.launch(arrayOf("image/*", "video/*"))
                }
            )
        }

        if (airAction != null) AirCategorySheet(
            onDismiss = { airAction = null },
            onSelect = { category ->
                val action = airAction
                airCategory = category
                airAction = null
                if (action == "capture") airCameraPermission.launch(Manifest.permission.CAMERA)
                else airPicker.launch(arrayOf("image/*", "video/*"))
            }
        )
        CameraBottomSheet(show = showAirCamera, onDismiss = { showAirCamera = false },
            onPhotoCaptured = { file ->
                showAirCamera = false
                airCategory?.let { airViewModel.analyze(file, false, it, homeViewModel.observationLocationName) }
            },
            onVideoCaptured = { file ->
                showAirCamera = false
                airCategory?.let { airViewModel.analyze(file, true, it, homeViewModel.observationLocationName) }
            }, presentation = CameraPresentation.FullScreenDialog, maxVideoDurationMs = AirLimits.MAX_VIDEO_DURATION_MS)
        AirResultOverlay(airState, onDismiss = airViewModel::dismiss,
            onSave = { airViewModel.save(homeViewModel.observationLocationName) },
            onDownload = {
                val result = airState as? AirState.Result
                if (result?.analysis?.annotatedVideo != null) airVideoDownload.launch("BioVision_AIR.mp4")
                else airPhotoDownload.launch("BioVision_AIR.jpg")
            })

        revealTarget?.let { target ->
            ModeCircularReveal(
                origin = revealOrigin,
                color = target.navigationColor,
                progress = { revealProgress.value },
                clearingProgress = { revealClearingProgress.value }
            )
        }

        sharedMedia?.takeIf { it.kind != SharedMediaKind.Audio }?.let { request ->
            when (sharedStage) {
                "choose" -> SharedMediaModelSheet(request.kind, onDismiss = onSharedMediaHandled,
                    onRecognition = { importShared() }, onCount = {
                        sharedStage = if (localSettings.hasSeenAirTutorial()) "air" else "air_tutorial"
                    })
                "air_tutorial" -> AirTutorialSheet(onDismiss = {
                    localSettings.markAirTutorialSeen()
                    sharedStage = "choose"
                }, onFinish = {
                    localSettings.markAirTutorialSeen()
                    sharedStage = "air"
                })
                "air" -> AirCategorySheet(onDismiss = { sharedStage = "choose" }, onSelect = { importShared(it) })
                "import" -> ModalBottomSheet(onDismissRequest = {
                    sharedImportJob?.cancel(); onSharedMediaHandled()
                }, containerColor = Color(0xFF1F2321)) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = navigationColor)
                        Text("Abrindo arquivo…", color = Color.White, modifier = Modifier.padding(16.dp))
                        TextButton(onClick = { sharedImportJob?.cancel(); onSharedMediaHandled() }) { Text("Cancelar") }
                    }
                }
            }
        }
        sharedAudioUri?.let { uri ->
            AudioIdBottomSheet(show = true, onDismiss = { sharedAudioUri = null },
                locationName = homeViewModel.observationLocationName.orEmpty(), importedUri = android.net.Uri.parse(uri))
        }

        if (showAirTutorial) AirTutorialSheet(onDismiss = {
            localSettings.markAirTutorialSeen()
            showAirTutorial = false
        }, onFinish = {
            localSettings.markAirTutorialSeen()
            showAirTutorial = false
        })

    }
}

@Composable
fun NavBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    selectedColor: Color = Color(0xFF3DD368)
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) selectedColor else Color(0xFF7A807C),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = if (selected) selectedColor else Color(0xFF7A807C),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun EmptyTabContent(title: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Conteúdo de $title em breve",
            color = Color(0xFF7A807C),
            fontSize = 16.sp
        )
    }
}
