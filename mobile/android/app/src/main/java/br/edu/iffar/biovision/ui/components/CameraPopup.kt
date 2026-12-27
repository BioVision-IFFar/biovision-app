package br.edu.iffar.biovision.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CameraPresentation {
    FullScreenDialog,
    BottomWidget
}

@Composable
fun CameraBottomSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onPhotoCaptured: ((File) -> Unit)? = null,
    onVideoCaptured: ((File) -> Unit)? = null,
    presentation: CameraPresentation = CameraPresentation.FullScreenDialog,
    maxVideoDurationMs: Long? = null
) {
    when (presentation) {
        CameraPresentation.FullScreenDialog -> {
            if (show) {
                Dialog(
                    onDismissRequest = onDismiss,
                    properties = DialogProperties(
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false
                    )
                ) {
                    CameraPopupContent(
                        onClose = onDismiss,
                        onPhotoCaptured = onPhotoCaptured,
                        onVideoCaptured = onVideoCaptured,
                        fullScreen = true,
                        maxVideoDurationMs = maxVideoDurationMs
                    )
                }
            }
        }

        CameraPresentation.BottomWidget -> {
            CameraBottomWidget(
                show = show,
                onDismiss = onDismiss,
                onPhotoCaptured = onPhotoCaptured,
                onVideoCaptured = onVideoCaptured,
                maxVideoDurationMs = maxVideoDurationMs
            )
        }
    }
}

@Composable
private fun CameraBottomWidget(
    show: Boolean,
    onDismiss: () -> Unit,
    onPhotoCaptured: ((File) -> Unit)?,
    onVideoCaptured: ((File) -> Unit)? = null,
    maxVideoDurationMs: Long? = null
) {
    val visibilityState = remember { MutableTransitionState(false) }
    visibilityState.targetState = show

    if (!visibilityState.currentState && !visibilityState.targetState) return

    BackHandler(enabled = show, onBack = onDismiss)

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visibleState = visibilityState,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
            )
        }

        AnimatedVisibility(
            modifier = Modifier.align(Alignment.BottomCenter),
            visibleState = visibilityState,
            enter = slideInVertically(
                animationSpec = tween(360, easing = FastOutSlowInEasing),
                initialOffsetY = { it }
            ),
            exit = slideOutVertically(
                animationSpec = tween(280, easing = FastOutSlowInEasing),
                targetOffsetY = { it }
            )
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.68f),
                color = Color.Black,
                shape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp),
                tonalElevation = 8.dp,
                shadowElevation = 10.dp
            ) {
                CameraPopupContent(
                    onClose = onDismiss,
                    onPhotoCaptured = onPhotoCaptured,
                    onVideoCaptured = onVideoCaptured,
                    fullScreen = false,
                    maxVideoDurationMs = maxVideoDurationMs
                )
            }
        }
    }
}

@Composable
fun CameraPopupContent(
    onClose: () -> Unit,
    onPhotoCaptured: ((File) -> Unit)? = null,
    onVideoCaptured: ((File) -> Unit)? = null,
    fullScreen: Boolean = false,
    maxVideoDurationMs: Long? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var captureMode by remember { mutableStateOf(CaptureMode.Automatic) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var exposureCompensation by remember { mutableIntStateOf(0) }
    
    val preview = remember { Preview.Builder().build() }
    val previewView = remember { PreviewView(context) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setFlashMode(flashMode)
            .build()
    }
    val recorder = remember {
        Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
    }
    val videoCapture = remember {
        VideoCapture.withOutput(recorder)
    }

    val systemCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            val captureDirectory = File(context.cacheDir, "image_captures").apply { mkdirs() }
            val imageFile = File(captureDirectory, "system_capture_${System.currentTimeMillis()}.jpg")
            imageFile.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
            writeDeviceExif(imageFile)
            onPhotoCaptured?.invoke(imageFile)
            onClose()
        }
    }
    
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecordingVideo by remember { mutableStateOf(false) }
    var recordingDurationSeconds by remember { mutableIntStateOf(0) }
    val recordingLimitSeconds = ((maxVideoDurationMs ?: 15_000L) / 1000).toInt().coerceAtLeast(1)
    var isCapturing by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }

    fun stopRecording() {
        activeRecording?.stop()
        activeRecording = null
        isRecordingVideo = false
    }

    fun startRecording() {
        if (isRecordingVideo || isCapturing) return
        captureError = null
        val videoDirectory = File(context.cacheDir, "video_captures").apply { mkdirs() }
        val videoFile = File(videoDirectory, "capture_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(videoFile).apply {
            maxVideoDurationMs?.let { setDurationLimitMillis(it) }
        }.build()

        val hasAudio = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val pending = videoCapture.output.prepareRecording(context, outputOptions)
        if (hasAudio) {
            pending.withAudioEnabled()
        }

        isRecordingVideo = true
        recordingDurationSeconds = 0

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> {
                    isRecordingVideo = false
                    val completed = !event.hasError() || event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
                    if (completed && videoFile.exists() && videoFile.length() > 0) {
                        onVideoCaptured?.invoke(videoFile)
                        onClose()
                    } else {
                        videoFile.delete()
                        if (event.hasError()) {
                            captureError = "Não foi possível gravar o vídeo."
                        }
                    }
                }
            }
        }
    }

    fun takePhoto() {
        if (isCapturing || isRecordingVideo) return
        captureError = null
        isCapturing = true
        val captureDirectory = File(context.cacheDir, "image_captures").apply { mkdirs() }
        val imageFile = File(captureDirectory, "capture_" + System.currentTimeMillis() + ".jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(imageFile).build()
        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    writeDeviceExif(imageFile)
                    isCapturing = false
                    onPhotoCaptured?.invoke(imageFile)
                    onClose()
                }

                override fun onError(exception: ImageCaptureException) {
                    imageFile.delete()
                    isCapturing = false
                    captureError = "Não foi possível capturar a foto."
                    Log.e("CameraX", "Image capture failed", exception)
                }
            }
        )
    }

    LaunchedEffect(isRecordingVideo, recordingLimitSeconds) {
        if (isRecordingVideo) {
            recordingDurationSeconds = 0
            while (isRecordingVideo && recordingDurationSeconds < recordingLimitSeconds) {
                delay(1000L)
                recordingDurationSeconds++
            }
            if (isRecordingVideo && recordingDurationSeconds >= recordingLimitSeconds) {
                stopRecording()
            }
        }
    }

    LaunchedEffect(lensFacing, flashMode) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val provider = cameraProviderFuture.get()
        cameraProvider = provider
        val cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        
        imageCapture.flashMode = flashMode
        
        try {
            provider.unbindAll()
            boundCamera = provider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                imageCapture,
                videoCapture
            )
            preview.setSurfaceProvider(previewView.surfaceProvider)
        } catch (e: Exception) {
            Log.e("CameraX", "Binding with videoCapture failed, falling back to imageCapture", e)
            try {
                boundCamera = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageCapture
                )
                preview.setSurfaceProvider(previewView.surfaceProvider)
            } catch (e2: Exception) {
                Log.e("CameraX", "Use case binding failed", e2)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        if (!fullScreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .size(width = 42.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.72f))
            )
        }

        if (fullScreen && !isRecordingVideo) {
            CameraModeSelector(
                mode = captureMode,
                onModeSelected = { captureMode = it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 42.dp)
            )
        }

        // Botão de Acesso Rápido do Flash no topo esquerdo
        if (!isRecordingVideo) {
            IconButton(
                onClick = {
                    flashMode = if (flashMode == ImageCapture.FLASH_MODE_ON) {
                        ImageCapture.FLASH_MODE_OFF
                    } else {
                        ImageCapture.FLASH_MODE_ON
                    }
                    imageCapture.flashMode = flashMode
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = if (fullScreen) 42.dp else 20.dp, start = 20.dp)
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f))
            ) {
                Icon(
                    imageVector = if (flashMode == ImageCapture.FLASH_MODE_ON) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = "Flash",
                    tint = if (flashMode == ImageCapture.FLASH_MODE_ON) Color(0xFFFFD54F) else Color.White
                )
            }
        }

        // Recording timer uses the limit of the active mode.
        if (isRecordingVideo) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (fullScreen) 48.dp else 24.dp),
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(24.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val blinkTransition = rememberInfiniteTransition(label = "rec_blink")
                    val alpha by blinkTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = 0.2f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(450),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "rec_alpha"
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color.Red.copy(alpha = alpha))
                    )
                    Text(
                        text = String.format(Locale.US, "REC  00:%02d / 00:%02d", recordingDurationSeconds, recordingLimitSeconds),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        if (fullScreen && captureMode == CaptureMode.Manual && boundCamera != null && !isRecordingVideo) {
            ManualCameraControls(
                camera = boundCamera!!,
                zoomRatio = zoomRatio,
                exposureCompensation = exposureCompensation,
                onZoomChanged = { value ->
                    zoomRatio = value
                    boundCamera?.cameraControl?.setZoomRatio(value)
                },
                onExposureChanged = { value ->
                    exposureCompensation = value
                    boundCamera?.cameraControl?.setExposureCompensationIndex(value)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 24.dp, end = 24.dp, bottom = 168.dp)
            )
        }

        // Bottom Controls
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    bottom = if (fullScreen) 76.dp else 32.dp,
                    start = 24.dp,
                    end = 24.dp
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back Button
            IconButton(
                onClick = {
                    if (isRecordingVideo) stopRecording()
                    onClose()
                },
                modifier = Modifier.size(48.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                    tint = Color.White
                )
            }

            // Capture & Record Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Shutter Button (Tap tira foto / Long press grava vídeo / Tap para gravação se ativo)
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(if (isRecordingVideo) Color(0xFFE53935) else Color.White)
                        .pointerInput(isRecordingVideo, isCapturing) {
                            detectTapGestures(
                                onTap = {
                                    if (isRecordingVideo) {
                                        stopRecording()
                                    } else {
                                        takePhoto()
                                    }
                                },
                                onLongPress = {
                                    if (!isRecordingVideo) {
                                        startRecording()
                                    }
                                }
                            )
                        }
                        .padding(4.dp)
                        .border(
                            4.dp,
                            if (isRecordingVideo) Color.White else Color.Black.copy(alpha = 0.2f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRecordingVideo) {
                        // Ícone Stop (quadrado branco centralizado)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(Color.White, RoundedCornerShape(4.dp))
                        )
                    }
                }

                // Botão dedicado de gravação de vídeo ao lado do botão de foto
                if (!isRecordingVideo) {
                    IconButton(
                        onClick = { startRecording() },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color(0xFFE53935).copy(alpha = 0.9f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = "Gravar vídeo",
                            tint = Color.White
                        )
                    }
                }
            }

            // More Options
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(48.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Mais opções",
                        tint = Color.White
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(Color(0xFF1F2321))
                ) {
                    DropdownMenuItem(
                        text = { Text("Abrir câmera do celular", color = Color.White) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.PhotoCamera,
                                contentDescription = null,
                                tint = Color.White
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            systemCameraLauncher.launch(null)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Inverter Câmera", color = Color.White) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.FlipCameraAndroid,
                                contentDescription = null,
                                tint = Color.White
                            )
                        },
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else {
                                CameraSelector.LENS_FACING_BACK
                            }
                            menuExpanded = false
                        }
                    )
                }
            }
        }

        captureError?.let { error ->
            Text(
                text = error,
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 112.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    LaunchedEffect(captureMode, boundCamera) {
        val camera = boundCamera ?: return@LaunchedEffect
        if (captureMode == CaptureMode.Automatic) {
            zoomRatio = 1f
            exposureCompensation = 0
            imageCapture.flashMode = flashMode
            camera.cameraControl.setLinearZoom(0f)
            camera.cameraControl.setExposureCompensationIndex(0)
        } else {
            imageCapture.flashMode = flashMode
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraProvider?.unbindAll()
        }
    }
}

private fun writeDeviceExif(file: File) {
    runCatching {
        ExifInterface(file).apply {
            if (getAttribute(ExifInterface.TAG_MAKE).isNullOrBlank()) {
                setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
            }
            if (getAttribute(ExifInterface.TAG_MODEL).isNullOrBlank()) {
                setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
            }
            if (getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).isNullOrBlank()) {
                setAttribute(
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                )
            }
            saveAttributes()
        }
    }.onFailure { Log.w("CameraX", "Nao foi possivel gravar os metadados da foto", it) }
}

private enum class CaptureMode { Automatic, Manual }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CameraModeSelector(
    mode: CaptureMode,
    onModeSelected: (CaptureMode) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        SegmentedButton(
            selected = mode == CaptureMode.Automatic,
            onClick = { onModeSelected(CaptureMode.Automatic) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            colors = cameraModeColors()
        ) { Text("Automático") }
        SegmentedButton(
            selected = mode == CaptureMode.Manual,
            onClick = { onModeSelected(CaptureMode.Manual) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            colors = cameraModeColors()
        ) {
            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("Manual")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun cameraModeColors() = SegmentedButtonDefaults.colors(
    activeContainerColor = Color(0xFF248633),
    inactiveContainerColor = Color.Black.copy(alpha = 0.56f),
    activeContentColor = Color.White,
    inactiveContentColor = Color.White
)

@Composable
private fun ManualCameraControls(
    camera: Camera,
    zoomRatio: Float,
    exposureCompensation: Int,
    onZoomChanged: (Float) -> Unit,
    onExposureChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val zoomState = camera.cameraInfo.zoomState.value
    val maxZoom = zoomState?.maxZoomRatio?.coerceAtLeast(1f) ?: 1f
    val exposureRange = camera.cameraInfo.exposureState.exposureCompensationRange
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(
                "Zoom  ${String.format(java.util.Locale.US, "%.1fx", zoomRatio)}",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = zoomRatio.coerceIn(1f, maxZoom),
                onValueChange = onZoomChanged,
                valueRange = 1f..maxZoom,
                enabled = maxZoom > 1f,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFF65D66A))
            )
            Text(
                "Exposição  ${if (exposureCompensation >= 0) "+" else ""}$exposureCompensation",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = exposureCompensation.toFloat().coerceIn(
                    exposureRange.lower.toFloat(),
                    exposureRange.upper.toFloat()
                ),
                onValueChange = { onExposureChanged(it.toInt()) },
                valueRange = exposureRange.lower.toFloat()..exposureRange.upper.toFloat(),
                steps = (exposureRange.upper - exposureRange.lower - 1).coerceAtLeast(0),
                enabled = exposureRange.lower < exposureRange.upper,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFF65D66A))
            )
        }
    }
}
