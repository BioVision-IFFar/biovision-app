package br.edu.iffar.biovision.ui.models

import android.Manifest
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Constraints
import androidx.navigation.NavController
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import br.edu.iffar.biovision.navigation.Screen
import br.edu.iffar.biovision.ui.components.AudioIdBottomSheet
import coil.compose.AsyncImage

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ModelosContent(
    navController: NavController,
    locationName: String = "Erval Seco, Rio Grande do Sul, BR",
    onOpenCameraId: () -> Unit = {},
    mode: ModelsMode = ModelsMode.Recognition,
    onModeChange: (ModelsMode, Offset) -> Unit = { _, _ -> },
    onAirCapture: () -> Unit = {},
    onAirImport: () -> Unit = {}
) {
    val context = LocalContext.current
    val application = context.applicationContext as BioVisionApplication
    val history by application.recognitionHistoryRepository.history.collectAsState()
    
    // Pegamos os últimos 3 destaques para o mural
    val muralItems = history.take(3)
    val pagerState = rememberPagerState(pageCount = { muralItems.size.coerceAtLeast(1) })
    
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSavedOptions by remember { mutableStateOf(false) }
    var modeButtonCenter by remember { mutableStateOf(Offset.Zero) }
    val actionColor by animateColorAsState(mode.actionColor, tween(240), label = "mode_action_color")
    val highlightColor by animateColorAsState(mode.highlightColor, tween(240), label = "mode_highlight_color")

    val audioPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            showAudioSheet = true
        }
    }

    AudioIdBottomSheet(
        show = showAudioSheet,
        onDismiss = { showAudioSheet = false },
        locationName = locationName
    )

    if (showSavedOptions) {
        ModalBottomSheet(
            onDismissRequest = { showSavedOptions = false },
            containerColor = Color(0xFF121411),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF2A2D2A)) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 48.dp, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Consultar Salvo",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Button(
                    onClick = { 
                        showSavedOptions = false
                        navController.navigate(Screen.SavedAudios.route)
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2321)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Mic, null, tint = Color(0xFF8BEA52))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Áudio", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { 
                        showSavedOptions = false
                        navController.navigate(Screen.SavedPhotos.route)
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2321)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, null, tint = Color(0xFF8BEA52))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Mídias", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("models-content")
            .background(Color(0xFF121411)),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f) // Torna a área da imagem perfeitamente quadrada
                    .background(Color(0xFF121411))
            ) {
                if (muralItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF121411)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "(aguardando reconhecimento...)",
                            color = Color(0xFF7A807C),
                            fontSize = 14.sp
                        )
                    }
                } else {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(0.dp), // Remove o respiro lateral
                        pageSpacing = 0.dp
                    ) { page ->
                        val item = muralItems[page]
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF1F2321))
                                .clickable {
                                    navController.navigate(Screen.SpeciesDetail.createRoute(item.scientificName))
                                }
                        ) {
                            AsyncImage(
                                model = SpeciesMedia.imageUrl(item.imageUrl),
                                contentDescription = item.commonNames,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            
                            // Sobreposição de texto com gradiente imersivo
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomStart)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                                        )
                                    )
                                    .padding(start = 24.dp, end = 24.dp, bottom = 32.dp, top = 60.dp)
                            ) {
                                Column {
                                    Text(
                                        text = if (page == 0) "ÚLTIMO RECONHECIMENTO" else "RECONHECIMENTO ANTERIOR",
                                        color = highlightColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp
                                    )
                                    Text(
                                        text = item.displayName,
                                        color = Color.White,
                                        fontSize = 28.sp, // Aumentado para destacar mais no quadrado
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = item.scientificName,
                                        color = Color.White.copy(alpha = 0.7f),
                                        fontSize = 16.sp,
                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                    )
                                }
                            }
                        }
                    }
                }

                IconButton(
                    onClick = { navController.navigate(Screen.Settings.route) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.52f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Configurações",
                        tint = Color.White
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Indicadores dinâmicos do pager
                repeat(muralItems.size.coerceAtLeast(1)) { iteration ->
                    val color = if (pagerState.currentPage == iteration) {
                        if (muralItems.isEmpty()) Color(0xFF2A2D2A) else actionColor
                    } else {
                        Color(0xFF2A2D2A)
                    }
                    Box(
                        modifier = Modifier
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(color)
                            .size(6.dp)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CircularActionButton(
                    icon = if (mode == ModelsMode.Air) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Air,
                    label = if (mode == ModelsMode.Air) "Reconhecer Espécies" else "BioVision AIR",
                    isPrimary = false,
                    primaryColor = actionColor,
                    modifier = Modifier.width(80.dp).testTag("models-mode-toggle"),
                    onCirclePosition = { modeButtonCenter = it }
                ) {
                    onModeChange(if (mode == ModelsMode.Air) ModelsMode.Recognition else ModelsMode.Air, modeButtonCenter)
                }
                CircularActionButton(
                    icon = if (mode == ModelsMode.Air) Icons.Default.CameraAlt else Icons.Default.Mic,
                    label = if (mode == ModelsMode.Air) "Gravar/Foto" else "Áudio",
                    isPrimary = true,
                    primaryColor = actionColor,
                    modifier = Modifier.width(80.dp).testTag("models-primary-action")
                ) {
                    if (mode == ModelsMode.Recognition) audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    else onAirCapture()
                }
                CircularActionButton(
                    icon = if (mode == ModelsMode.Air) Icons.Default.FileUpload else Icons.Default.CameraAlt,
                    label = if (mode == ModelsMode.Air) "Importar arquivo" else "Foto e Vídeo",
                    isPrimary = false,
                    primaryColor = actionColor,
                    modifier = Modifier.width(80.dp).testTag("models-media-action")
                ) {
                    if (mode == ModelsMode.Recognition) onOpenCameraId()
                    else onAirImport()
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        item {
            Button(
                onClick = { showSavedOptions = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2321)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Bookmark, contentDescription = null, tint = Color(0xFFB0B3B0), modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Consultar salvo", color = Color(0xFFB0B3B0), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { navController.navigate(Screen.SpeciesGallery.route) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2321)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, tint = Color(0xFFB0B3B0), modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Ver todas as espécies", color = Color(0xFFB0B3B0), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun CircularActionButton(
    icon: ImageVector,
    label: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    primaryColor: Color = Color(0xFF4CAF50),
    onCirclePosition: (Offset) -> Unit = {},
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .onGloballyPositioned { onCirclePosition(it.boundsInWindow().center) }
                .clip(CircleShape)
                .background(if (isPrimary) primaryColor else Color(0xFF2A2D2A)),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = icon,
                modifier = Modifier.size(32.dp),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
                label = "mode_action_icon"
            ) { displayedIcon ->
                Icon(
                    imageVector = displayedIcon,
                    contentDescription = null,
                    tint = if (isPrimary) Color.White else Color(0xFF7A807C),
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        val labelHeight = with(LocalDensity.current) { 28.sp.toDp() }
        val textMeasurer = rememberTextMeasurer()
        AnimatedContent(
            targetState = label,
            modifier = Modifier.fillMaxWidth().height(labelHeight),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
            label = "mode_action_label"
        ) { displayedLabel ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                val baseStyle = LocalTextStyle.current.copy(fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                val fittedSize = remember(displayedLabel, constraints, baseStyle, LocalDensity.current) {
                    var size = 12f
                    while (size > 9f && textMeasurer.measure(
                        text = displayedLabel,
                        style = baseStyle.copy(fontSize = size.sp, lineHeight = (size * 14f / 12f).sp),
                        maxLines = 2,
                        constraints = Constraints(maxWidth = constraints.maxWidth, maxHeight = constraints.maxHeight)
                    ).hasVisualOverflow) size -= 0.5f
                    size
                }
                Text(
                    text = displayedLabel,
                    color = if (isPrimary) primaryColor else Color(0xFF7A807C),
                    fontSize = fittedSize.sp,
                    lineHeight = (fittedSize * 14f / 12f).sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
