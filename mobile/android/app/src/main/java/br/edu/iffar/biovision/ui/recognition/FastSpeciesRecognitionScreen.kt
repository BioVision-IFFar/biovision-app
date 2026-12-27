package br.edu.iffar.biovision.ui.recognition

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import br.edu.iffar.biovision.R
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import coil.compose.AsyncImage

enum class RecognitionPresentation {
    BottomWidget,
    FullScreen
}

@Composable
fun FastSpeciesRecognitionOverlay(
    state: FastImageRecognitionState,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onRetry: (java.io.File) -> Unit,
    onOpenSpecies: (String) -> Unit,
    onBackground: () -> Unit = onDismiss,
    presentation: RecognitionPresentation = RecognitionPresentation.BottomWidget
) {
    var displayedState by remember { mutableStateOf<FastImageRecognitionState?>(null) }
    if (state !is FastImageRecognitionState.Idle) {
        displayedState = state
    }

    val visibilityState = remember { MutableTransitionState(false) }
    visibilityState.targetState = state !is FastImageRecognitionState.Idle
    if (!visibilityState.currentState && !visibilityState.targetState) return

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visibleState = visibilityState,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (presentation == RecognitionPresentation.FullScreen) Color.Black
                        else Color.Black.copy(alpha = 0.52f)
                    )
            )
        }

        AnimatedVisibility(
            modifier = if (presentation == RecognitionPresentation.FullScreen) Modifier.fillMaxSize()
            else Modifier.align(Alignment.BottomCenter),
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
            when (val currentState = displayedState) {
                is FastImageRecognitionState.Loading -> RecognitionLoadingScreen(
                    mediaFile = currentState.mediaFile,
                    isVideo = currentState.isVideo,
                    onDismiss = onDismiss,
                    onBackground = onBackground,
                    presentation = presentation
                )
                is FastImageRecognitionState.Result -> RecognitionResultScreen(
                    result = currentState,
                    onDismiss = onDismiss,
                    onSave = onSave,
                    onOpenSpecies = onOpenSpecies,
                    onRetry = { onRetry(currentState.mediaFile) },
                    presentation = presentation
                )
                is FastImageRecognitionState.Error -> RecognitionErrorScreen(
                    mediaFile = currentState.mediaFile,
                    isVideo = currentState.isVideo,
                    message = currentState.message,
                    onDismiss = onDismiss,
                    onRetry = { onRetry(currentState.mediaFile) },
                    presentation = presentation
                )
                else -> Unit
            }
        }
    }
}

@Composable
internal fun RecognitionLoadingScreen(
    mediaFile: java.io.File,
    isVideo: Boolean,
    onDismiss: () -> Unit,
    onBackground: () -> Unit,
    presentation: RecognitionPresentation,
    allowBackground: Boolean = isVideo
) {
    BackHandler(onBack = onDismiss)
    RecognitionWidget(heightFraction = 0.68f, presentation = presentation) {
        Box(modifier = Modifier.fillMaxSize()) {
            CapturedMediaBackground(mediaFile, isVideo)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f))
            )
            if (presentation == RecognitionPresentation.BottomWidget) {
                WidgetHandle(modifier = Modifier.align(Alignment.TopCenter))
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.biovision_loading_logo_white),
                    contentDescription = "BioVision",
                    modifier = Modifier
                        .fillMaxWidth(0.46f)
                        .heightIn(max = 150.dp),
                    contentScale = ContentScale.Fit
                )
                Spacer(modifier = Modifier.height(28.dp))
                RecognitionLoadingDots()
                if (allowBackground) {
                    Spacer(modifier = Modifier.height(28.dp))
                    OutlinedButton(onClick = onBackground) {
                        Text("Continuar em segundo plano", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecognitionLoadingDots() {
    val transition = rememberInfiniteTransition(label = "recognition_loading")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.32f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 520,
                        delayMillis = index * 150,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "loading_dot_" + index
            )
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = alpha))
            )
        }
    }
}

@Composable
private fun RecognitionResultScreen(
    result: FastImageRecognitionState.Result,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onOpenSpecies: (String) -> Unit,
    onRetry: () -> Unit,
    presentation: RecognitionPresentation
) {
    BackHandler(onBack = onDismiss)
    var menuExpanded by remember { mutableStateOf(false) }

    RecognitionWidget(heightFraction = 0.78f, presentation = presentation) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (presentation == RecognitionPresentation.FullScreen) 360.dp else 260.dp)
        ) {
            if (result.isVideo) {
                VideoPlayerView(
                    videoFile = result.mediaFile,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CapturedPhotoBackground(result.photoFile)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.14f))
            )
            if (presentation == RecognitionPresentation.BottomWidget) {
                WidgetHandle(modifier = Modifier.align(Alignment.TopCenter))
            }
            if (presentation == RecognitionPresentation.FullScreen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(18.dp)
                ) {
                    CircularRecognitionButton(
                        onClick = onDismiss,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        description = "Voltar"
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 26.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                Text(
                    text = if (result.speciesList.size > 1) "${result.speciesList.size} espécies reconhecidas:" else "Animais reconhecidos:",
                    color = Color.White,
                    fontSize = 28.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(12.dp))

                // Lista de animais reconhecidos (+1 espécie reconhecida)
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    result.speciesList.forEach { species ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenSpecies(species.scientificName) },
                            color = Color(0xFF2A2D2B),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = SpeciesMedia.imageUrl(species.speciesImageUrl),
                                    contentDescription = species.displayName,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF191B1A)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Nome comum: \"" + species.displayName + "\"",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = species.scientificName,
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = 15.sp,
                                        fontStyle = FontStyle.Italic,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Confiança: " + (species.confidence * 100).toInt() + "%",
                                        color = Color(0xFFB8BDB9),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        if (species.isLowConfidence) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = Color(0xFFF6C75E),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Identificação com baixa confiança. Confira antes de publicar.",
                                    color = Color(0xFFF6D981),
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
                }

                if (result.saveError != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = result.saveError,
                        color = Color(0xFFFFA29B),
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularRecognitionButton(
                        onClick = onDismiss,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        description = "Voltar"
                    )
                    Button(
                        onClick = onSave,
                        enabled = !result.isSaved && !result.isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF248633),
                            disabledContainerColor = Color(0xFF245C2D),
                            contentColor = Color.White,
                            disabledContentColor = Color.White.copy(alpha = 0.8f)
                        ),
                        shape = RoundedCornerShape(30.dp)
                    ) {
                        Icon(
                            imageVector = if (result.isSaved) Icons.Default.Check else Icons.Default.BookmarkAdded,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                result.isSaving -> if (result.isVideo) "Salvando vídeo..." else "Salvando..."
                                result.isSaved -> if (result.isVideo) "Vídeo salvo" else "Foto salva"
                                else -> if (result.isVideo) "Salvar vídeo" else "Salvar foto"
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box {
                        CircularRecognitionButton(
                            onClick = { menuExpanded = true },
                            icon = Icons.Default.MoreVert,
                            description = "Mais opções"
                        )
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier.background(Color(0xFF282B29))
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ver espécie", color = Color.White) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenSpecies(result.scientificName)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Reconhecer novamente", color = Color.White) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = Color(0xFF8BEA52)
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRetry()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecognitionErrorScreen(
    mediaFile: java.io.File,
    isVideo: Boolean,
    message: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    presentation: RecognitionPresentation
) {
    BackHandler(onBack = onDismiss)
    RecognitionWidget(heightFraction = 0.58f, presentation = presentation) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        ) {
            CapturedMediaBackground(mediaFile, isVideo)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.46f))
            )
            if (presentation == RecognitionPresentation.BottomWidget) {
                WidgetHandle(modifier = Modifier.align(Alignment.TopCenter))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding()
                .padding(horizontal = 26.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFF6C75E),
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = message,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF248633)),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Tentar novamente")
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onDismiss) {
                    Text("Voltar", color = Color(0xFFB8BDB9))
                }
            }
        }
    }
}

@Composable
private fun RecognitionWidget(
    heightFraction: Float,
    presentation: RecognitionPresentation,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = if (presentation == RecognitionPresentation.FullScreen) Modifier.fillMaxSize()
        else Modifier.fillMaxWidth().fillMaxHeight(heightFraction),
        color = Color(0xFF1B1D1C),
        shape = if (presentation == RecognitionPresentation.FullScreen) RectangleShape
        else RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp),
        tonalElevation = 8.dp,
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            content = content
        )
    }
}

@Composable
private fun WidgetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(top = 12.dp)
            .size(width = 42.dp, height = 4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.74f))
    )
}

@Composable
private fun CapturedPhotoBackground(photoFile: java.io.File) {
    AsyncImage(
        model = photoFile,
        contentDescription = "Foto capturada",
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun CapturedMediaBackground(mediaFile: java.io.File, isVideo: Boolean) {
    if (isVideo) {
        val thumbnail = remember(mediaFile) { getVideoThumbnail(mediaFile) }
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail.asImageBitmap(),
                contentDescription = "Vídeo capturado",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF181B19)))
        }
    } else {
        CapturedPhotoBackground(mediaFile)
    }
}

@Composable
fun VideoPlayerView(
    videoFile: java.io.File,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<android.widget.VideoView?>(null) }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { context ->
                android.widget.VideoView(context).apply {
                    setVideoPath(videoFile.absolutePath)
                    setOnPreparedListener { mp ->
                        mp.isLooping = false
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        seekTo(0)
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .clickable {
                    val vv = videoViewRef ?: return@clickable
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                }
        )

        if (!isPlaying) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .clickable {
                        val vv = videoViewRef ?: return@clickable
                        vv.start()
                        isPlaying = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Assistir vídeo",
                    tint = Color.White,
                    modifier = Modifier.size(42.dp)
                )
            }
        }
    }
}

private fun getVideoThumbnail(videoFile: java.io.File): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(videoFile.absolutePath)
        retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.frameAtTime
    } catch (_: Exception) {
        null
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {}
    }
}

@Composable
private fun CircularRecognitionButton(
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(58.dp)
            .clip(CircleShape),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color(0xFF101211),
            contentColor = Color.White
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(27.dp)
        )
    }
}
