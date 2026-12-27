package br.edu.iffar.biovision.ui.notifications

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.notifications.BackgroundTasks
import br.edu.iffar.biovision.data.local.notifications.LocalNotification
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val NotificationColors = darkColorScheme(
    primary = Color(0xFFA8DAB5),
    onPrimary = Color(0xFF123822),
    background = Color(0xFF121413),
    onBackground = Color(0xFFE3E5E1),
    surface = Color(0xFF121413),
    onSurface = Color(0xFFE3E5E1),
    surfaceVariant = Color(0xFF252925),
    onSurfaceVariant = Color(0xFFB8BEB8),
    outline = Color(0xFF858D86),
    outlineVariant = Color(0xFF363C37),
    error = Color(0xFFFFB4AB)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(onBack: () -> Unit, onOpen: (LocalNotification) -> Unit) {
    val context = LocalContext.current
    val history = (context.applicationContext as BioVisionApplication).notificationHistory
    val entries by history.entries.collectAsState()
    LaunchedEffect(history) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            history.groupLegacyDiscoveries((context.applicationContext as BioVisionApplication).userDiscoveryRepository.discoveries.value)
        }
    }
    val parentIds = entries.map { it.id }.toSet()
    var airTab by rememberSaveable { mutableStateOf(false) }
    val visibleEntries = entries.filter { (it.parentId == null || it.parentId !in parentIds) && (it.kind == "air") == airTab }
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<LocalNotification?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var enabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val snackbar = remember { SnackbarHostState() }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(error) {
        error?.let { snackbar.showSnackbar(it); error = null }
    }

    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val yesterday = Calendar.getInstance().apply {
        timeInMillis = today
        add(Calendar.DAY_OF_YEAR, -1)
    }.timeInMillis
    val groups = listOf(
        "Em andamento" to visibleEntries.filter { it.active },
        "Hoje" to visibleEntries.filter { !it.active && it.createdAt >= today },
        "Ontem" to visibleEntries.filter { !it.active && it.createdAt in yesterday until today },
        "Anteriores" to visibleEntries.filter { !it.active && it.createdAt < yesterday }
    ).filter { it.second.isNotEmpty() }

    // Keep the Material styling scoped to this panel.
    MaterialTheme(colorScheme = if (airTab) NotificationColors.copy(primary = Color(0xFF90CAF9),
        onPrimary = Color(0xFF003258)) else NotificationColors) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                MediumTopAppBar(
                    title = { Text("Notificações", fontSize = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                    },
                    colors = TopAppBarDefaults.mediumTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            snackbarHost = { SnackbarHost(snackbar) }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                TabRow(selectedTabIndex = if (airTab) 1 else 0,
                    containerColor = MaterialTheme.colorScheme.background) {
                    Tab(selected = !airTab, onClick = { airTab = false }, text = { Text("Modelos") },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        icon = { Icon(Icons.Outlined.Pets, null) })
                    Tab(selected = airTab, onClick = { airTab = true }, text = { Text("BioVision AIR") },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        icon = { Icon(Icons.Outlined.Air, null) })
                }
                if (!enabled) {
                    ListItem(
                        headlineContent = { Text("Notificações do dispositivo desativadas", fontSize = 14.sp) },
                        supportingContent = { Text("Ativar nas configurações", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) },
                        leadingContent = { Icon(Icons.Outlined.NotificationsOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingContent = { Icon(Icons.Outlined.ChevronRight, null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.clickable {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        }
                    )
                }
                if (visibleEntries.isEmpty()) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.NotificationsNone, null,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                        }
                        Spacer(Modifier.height(24.dp))
                        Text("Tudo em dia", fontSize = 22.sp, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface, letterSpacing = 0.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(if (airTab) "Nenhuma contagem AIR recebida" else "Nenhuma notificação dos modelos", fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
                    ) {
                        groups.forEach { (label, notifications) ->
                            item(key = "section_$label") {
                                Text(label, modifier = Modifier.padding(start = 24.dp, top = 20.dp, bottom = 10.dp),
                                    fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            items(notifications.sortedByDescending { it.createdAt }, key = { it.id }) { item ->
                                NotificationRow(item, children = entries.filter { it.parentId == item.id },
                                    onOpen = { onOpen(item) }, onOpenSpecies = { name ->
                                        onOpen(LocalNotification(kind = "discovery", title = name, message = name, scientificName = name))
                                    }, onDelete = { deleting = item })
                            }
                        }
                    }
                }
            }
        }
        deleting?.let { item ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                icon = { Icon(Icons.Outlined.Delete, null) },
                title = { Text(if (item.active) "Cancelar e apagar?" else "Apagar do histórico?") },
                text = {
                    Text(if (item.active) "A tarefa será cancelada."
                        else "O resultado e sua cópia temporária serão removidos. Gravações salvas separadamente serão mantidas.")
                },
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                confirmButton = {
                    TextButton(onClick = {
                        deleting = null
                        scope.launch {
                            runCatching { BackgroundTasks.delete(context, item.id) }
                                .onFailure { error = "Não foi possível apagar o item." }
                        }
                    }) { Text("Apagar", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }
            )
        }
    }
}

@Composable
private fun NotificationRow(item: LocalNotification, children: List<LocalNotification>,
    onOpen: () -> Unit, onOpenSpecies: (String) -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember(item.id) { mutableStateOf(false) }
    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
    val canExpand = item.kind == "video" && item.status == "ready" && item.species.isNotEmpty()
    val isError = item.status == "error"
    val accent = when {
        isError -> MaterialTheme.colorScheme.error
        item.kind == "download" -> Color(0xFFA8C7FA)
        item.kind == "air" -> Color(0xFF90CAF9)
        item.kind == "video" -> Color(0xFFD1BCF0)
        else -> MaterialTheme.colorScheme.primary
    }
    val icon = when {
        isError -> Icons.Outlined.ErrorOutline
        item.kind == "download" -> Icons.Outlined.FileDownload
        item.kind == "air" -> Icons.Outlined.Air
        item.kind == "video" -> Icons.Outlined.Videocam
        else -> Icons.Outlined.Pets
    }
    val status = when {
        isError -> "Não concluído"
        item.status == "queued" -> "Na fila"
        item.active && item.progress >= 0 ->
            if (item.kind == "download") "Baixando · ${item.progress}%" else "Processando · ${item.progress}%"
        item.active -> "Processando"
        item.kind == "discovery" -> "Nova espécie"
        else -> "Concluído"
    }
    val date = remember(item.createdAt) {
        SimpleDateFormat("dd/MM · HH:mm", Locale.getDefault()).format(Date(item.createdAt))
    }

    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 24.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).padding(top = 1.dp)) {
                Text(item.title, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text(if (canExpand) "${item.species.size} espécies reconhecidas" else item.message, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Text(status, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp, color = accent)
                Text(date, fontSize = 12.sp, letterSpacing = 0.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (canExpand) {
                    TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Text(if (expanded) "Recolher espécies" else "Ver espécies", color = accent)
                        Spacer(Modifier.width(8.dp))
                        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null, tint = accent)
                    }
                }
                if (item.active) {
                    Spacer(Modifier.height(12.dp))
                    if (item.progress >= 0) {
                        LinearProgressIndicator(
                            progress = { item.progress.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = accent, trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = accent, trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }
            Box(Modifier.size(48.dp)) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, "Opções da notificação", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Apagar") },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
        AnimatedVisibility(visible = canExpand && expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 72.dp, end = 24.dp, bottom = 12.dp)) {
                item.species.forEach { species ->
                    val isNew = children.any { it.scientificName.equals(species.scientificName, ignoreCase = true) }
                    Row(Modifier.fillMaxWidth().clickable { onOpenSpecies(species.scientificName) }
                        .padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Pets, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(species.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                            Text(species.scientificName, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 12.sp)
                            if (isNew) Text("Nova espécie", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 84.dp, end = 24.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}
