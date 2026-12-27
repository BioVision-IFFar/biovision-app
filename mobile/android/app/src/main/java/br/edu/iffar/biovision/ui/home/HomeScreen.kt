package br.edu.iffar.biovision.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.model.AiModel
import br.edu.iffar.biovision.data.local.model.ModelDownloadState

@Composable
fun HomeContent(
    homeViewModel: HomeViewModel,
    onNavigateToModelos: () -> Unit = {},
    onNavigateToSpeciesDetail: (String) -> Unit = {},
    onOpenImageRecognition: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onOpenAir: () -> Unit = {}
) {
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            homeViewModel.updateLocation()
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.refreshUser(context)
        homeViewModel.initLocation(context)
        homeViewModel.refreshStatistics(context)
        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val requested = mutableListOf<String>()
        if (!hasPermission) requested.addAll(listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        val preferences = context.getSharedPreferences("notification_permission", android.content.Context.MODE_PRIVATE)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !preferences.getBoolean("asked", false)) {
            requested.add(Manifest.permission.POST_NOTIFICATIONS)
            preferences.edit().putBoolean("asked", true).apply()
        }
        if (requested.isNotEmpty()) permissionLauncher.launch(requested.toTypedArray())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 24.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                Text(
                    text = "Olá, ${homeViewModel.userName}!",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        homeViewModel.updateLocation()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "Localização",
                        tint = Color(0xFF7A807C),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = homeViewModel.locationName,
                        color = Color(0xFF7A807C),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Card 1: Números (Espécies encontradas... Total de registros locais)
        item {
            TotalSpeciesCard(
                totalCount = homeViewModel.totalFoundSpeciesCount
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Card 2: Fotos (Últimas Espécies Encontradas)
        item {
            FoundSpeciesCard(
                speciesList = homeViewModel.foundSpeciesList,
                onSpeciesClick = onNavigateToSpeciesDetail
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        item {
            ActionButtonsRow(onNavigateToModelos = onNavigateToModelos, onNavigateToNotifications = onNavigateToNotifications)
            Spacer(modifier = Modifier.height(24.dp))
        }

        item {
            IAsSection(
                onNavigateToModelos = onNavigateToModelos,
                onOpenImageRecognition = onOpenImageRecognition,
                onOpenAir = onOpenAir
            )
        }
    }
}

@Composable
fun TotalSpeciesCard(
    totalCount: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .background(Color(0xFF1F2321), RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Espécies encontradas...",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Total de registros locais",
                    color = Color(0xFF7A807C),
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = "$totalCount",
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ActionButtonsRow(onNavigateToModelos: () -> Unit = {}, onNavigateToNotifications: () -> Unit = {}) {
    val context = LocalContext.current
    val openRepository = {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://github.com/PedroToazza/biovision-iffar")))
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, "Nenhum aplicativo disponível para abrir o GitHub.",
                android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        if (maxWidth >= 340.dp * fontScale) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShortcutButton("GitHub", Icons.Default.Code, Modifier.weight(1f),
                    external = true, onClick = openRepository)
                HomeShortcutButton("Notificações", Icons.Default.Notifications, Modifier.weight(1f),
                    highlighted = true, onClick = onNavigateToNotifications)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeShortcutButton("GitHub", Icons.Default.Code, Modifier.fillMaxWidth(),
                    external = true, onClick = openRepository)
                HomeShortcutButton("Notificações", Icons.Default.Notifications, Modifier.fillMaxWidth(),
                    highlighted = true, onClick = onNavigateToNotifications)
            }
        }
    }
}

@Composable
private fun HomeShortcutButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    external: Boolean = false,
    onClick: () -> Unit
) {
    val foreground = if (highlighted) Color(0xFF172313) else Color(0xFFE3E5E1)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp,
            if (highlighted) Color(0xFF9AEB7C) else Color(0xFF465047)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (highlighted) Color(0xFF9AEB7C) else Color(0xFF1F2321),
            contentColor = foreground
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
        if (external) {
            Spacer(Modifier.width(8.dp))
            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.OpenInNew,
                "Abrir repositório do BioVision no navegador", Modifier.size(16.dp))
        }
    }
}

@Composable
fun IAsSection(
    onNavigateToModelos: () -> Unit = {},
    onOpenImageRecognition: () -> Unit = {},
    onOpenAir: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as? BioVisionApplication
    val downloadManager = app?.modelDownloadManager

    val audioStatus by (downloadManager?.getState(AiModel.AUDIO)?.collectAsState() ?: remember { mutableStateOf(ModelDownloadState.Installed) })
    val imageStatus by (downloadManager?.getState(AiModel.IMAGE)?.collectAsState() ?: remember { mutableStateOf(ModelDownloadState.Idle) })
    val videoStatus by (downloadManager?.getState(AiModel.VIDEO)?.collectAsState() ?: remember { mutableStateOf(ModelDownloadState.Idle) })
    val airStatus by (downloadManager?.getState(AiModel.AIR)?.collectAsState() ?: remember { mutableStateOf(ModelDownloadState.Idle) })

    var confirmModel by remember { mutableStateOf<AiModel?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = "IA's",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Ver tudo",
                color = Color(0xFF7A807C),
                fontSize = 13.sp,
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .clickable { onNavigateToModelos() }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        IACard(
            title = "BioVision AIR",
            chip1 = "YOLO11n",
            chip2 = "Contagem de espécimes",
            chip3 = "A01",
            chip4 = "Incluído no app",
            model = AiModel.AIR,
            downloadState = airStatus,
            onDownloadClick = {},
            onUseClick = onOpenAir
        )

        Spacer(modifier = Modifier.height(16.dp))

        IACard(
            title = "BioVision Sound",
            chip1 = "BirdNET",
            chip2 = "Reconhecimento de aves",
            chip3 = "S01",
            chip4 = "1 reconhecimento/sec.",
            model = AiModel.AUDIO,
            downloadState = audioStatus,
            onDownloadClick = {},
            onUseClick = onNavigateToModelos
        )

        Spacer(modifier = Modifier.height(16.dp))

        IACard(
            title = "Reconhecer Imagens",
            chip1 = "biovision_species.onnx",
            chip2 = "Reconhecimento",
            chip3 = "B01",
            chip4 = "≈ 1/min.",
            model = AiModel.IMAGE,
            downloadState = imageStatus,
            onDownloadClick = { confirmModel = AiModel.IMAGE },
            onUseClick = onOpenImageRecognition
        )

        Spacer(modifier = Modifier.height(16.dp))

        IACard(
            title = "Reconhecer Vídeos",
            chip1 = "yolo11x.onnx",
            chip2 = "Reconhecimento",
            chip3 = "BV01",
            chip4 = "≈ 5/min.",
            model = AiModel.VIDEO,
            downloadState = videoStatus,
            onDownloadClick = { confirmModel = AiModel.VIDEO },
            onUseClick = onNavigateToModelos
        )
    }

    if (confirmModel != null) {
        val targetModel = confirmModel!!
        AlertDialog(
            onDismissRequest = { confirmModel = null },
            title = {
                Text(
                    text = "Deseja abaixar esse modelo?",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = "O modelo de IA '${targetModel.title}' (${targetModel.approxSize}) será baixado diretamente do servidor Cloudflare e instalado no seu celular para funcionar mesmo sem conexão com a internet.",
                    color = Color(0xFFB0B3B0),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDownload = confirmModel
                        confirmModel = null
                        if (toDownload != null && downloadManager != null) {
                            downloadManager.startDownload(toDownload)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF87EA5C)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Sim", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmModel = null }
                ) {
                    Text("Não", color = Color(0xFF7A807C))
                }
            },
            containerColor = Color(0xFF1F2321),
            shape = RoundedCornerShape(16.dp)
        )
    }
}

@Composable
fun IACard(
    title: String,
    chip1: String,
    chip2: String,
    chip3: String,
    chip4: String,
    model: AiModel,
    downloadState: ModelDownloadState,
    onDownloadClick: () -> Unit = {},
    onUseClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1F2321), RoundedCornerShape(16.dp))
            .clickable {
                if (downloadState is ModelDownloadState.Installed) {
                    onUseClick()
                } else if (downloadState !is ModelDownloadState.Downloading) {
                    onDownloadClick()
                }
            }
            .padding(16.dp)
    ) {
        Column {
            Text(text = title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoChip(icon = Icons.Default.Info, text = chip1)
                InfoChip(icon = Icons.Default.Settings, text = chip2)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoChip(icon = Icons.AutoMirrored.Filled.List, text = chip3)
                    InfoChip(icon = Icons.Default.PlayArrow, text = chip4)
                }
                
                ModelActionButton(
                    model = model,
                    downloadState = downloadState,
                    onDownloadClick = onDownloadClick,
                    onUseClick = onUseClick
                )
            }
        }
    }
}

@Composable
fun ModelActionButton(
    model: AiModel,
    downloadState: ModelDownloadState,
    onDownloadClick: () -> Unit,
    onUseClick: () -> Unit
) {
    val installedColor = if (model == AiModel.AIR) Color(0xFF90CAF9) else Color(0xFF9AEB7C)
    when (downloadState) {
        is ModelDownloadState.Installed -> {
            Box(
                modifier = Modifier
                    .border(1.dp, installedColor, RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clickable { onUseClick() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Usar",
                    color = installedColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        is ModelDownloadState.Downloading -> {
            val progress = downloadState.progress
            Box(
                modifier = Modifier
                    .size(38.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF87EA5C),
                    trackColor = Color(0xFF2A2D2A),
                    strokeWidth = 3.5.dp
                )
                Text(
                    text = "${(progress * 100).toInt()}%",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        is ModelDownloadState.Idle, is ModelDownloadState.Error -> {
            Box(
                modifier = Modifier
                    .border(1.dp, Color(0xFF87EA5C), RoundedCornerShape(8.dp))
                    .background(Color(0xFF2A2D2A).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .clickable { onDownloadClick() }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Abaixar",
                        tint = Color(0xFF87EA5C),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Abaixar",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun InfoChip(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(Color(0xFF2A2D2A), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(icon, null, tint = Color(0xFF7A807C), modifier = Modifier.size(12.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text, color = Color(0xFFB0B3B0), fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
