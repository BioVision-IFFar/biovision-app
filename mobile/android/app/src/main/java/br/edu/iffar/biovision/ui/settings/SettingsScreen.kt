package br.edu.iffar.biovision.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.TermsDocuments
import br.edu.iffar.biovision.data.local.backup.BackupExportOptions
import br.edu.iffar.biovision.data.local.backup.BackupInspection
import br.edu.iffar.biovision.data.local.backup.ImportMode
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.util.AppDataCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNameChanged: () -> Unit,
    onDataCleared: () -> Unit,
    onCatalogImported: () -> Unit = onNameChanged,
    onOpenContributeImage: () -> Unit = {},
    onOpenReportImage: () -> Unit = {},
    onOpenTerms: () -> Unit = {},
    onOpenTutorial: () -> Unit = {},
    onOpenLicenses: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as BioVisionApplication
    val localUser = remember { LocalUserSettings(context) }
    val scope = rememberCoroutineScope()

    var showClearConfirmation by remember { mutableStateOf(false) }
    var showNameEditor by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf(localUser.name().orEmpty()) }
    var currentName by remember { mutableStateOf(localUser.name().orEmpty()) }

    var showExportDialog by remember { mutableStateOf(false) }
    var estimatedMediaBytes by remember { mutableStateOf(0L) }
    var pendingExportOptions by remember { mutableStateOf<BackupExportOptions?>(null) }

    var pendingImportInspection by remember { mutableStateOf<BackupInspection?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var resultDialog by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { destinationUri ->
        val options = pendingExportOptions
        pendingExportOptions = null
        if (destinationUri == null || options == null) {
            options?.password?.fill('\u0000')
            return@rememberLauncherForActivityResult
        }
        busyMessage = "Gerando pacote .bvbackup…"
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val layout = BioVisionStorage.layout(context)
                val stagedBackup = File(layout.backupsDir, "export_${UUID.randomUUID()}.bvbackup")
                try {
                    val exported = app.catalogBackupManager.exportToFile(stagedBackup, options)
                    context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                        stagedBackup.inputStream().use { input ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                            output.flush()
                        }
                    } ?: error("Não foi possível gravar no destino selecionado.")
                    Result.success(exported)
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    options.password?.fill('\u0000')
                    stagedBackup.delete()
                }
            }
            busyMessage = null
            outcome.onSuccess { exported ->
                resultDialog = Triple(
                    "Backup exportado",
                    "Pacote .bvbackup salvo com sucesso (${formatBytes(exported.totalBytes)}).\n" +
                        "Descobertas: ${exported.manifest.counts.discoveries} · " +
                        if (exported.manifest.protected) "Protegido com AES-256-GCM." else "Sem senha.",
                    false
                )
            }.onFailure { error ->
                resultDialog = Triple(
                    "Falha ao exportar",
                    error.message ?: "Não foi possível exportar o catálogo.",
                    true
                )
            }
        }
    }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { sourceUri ->
        if (sourceUri == null) return@rememberLauncherForActivityResult
        busyMessage = "Verificando integridade SHA-256…"
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val layout = BioVisionStorage.layout(context)
                val stagedFile = File(layout.backupsDir, "import_${UUID.randomUUID()}.bvbackup")
                try {
                    layout.ensureDirectories()
                    val input = context.contentResolver.openInputStream(sourceUri)
                        ?: error("Não foi possível abrir o arquivo selecionado.")
                    input.use { src ->
                        stagedFile.outputStream().use { dst ->
                            src.copyTo(dst, bufferSize = 64 * 1024)
                            dst.flush()
                        }
                    }
                    val inspection = app.catalogBackupManager.inspect(stagedFile)
                    Result.success(inspection)
                } catch (e: Exception) {
                    stagedFile.delete()
                    Result.failure(e)
                }
            }
            busyMessage = null
            outcome.onSuccess { inspection ->
                pendingImportInspection?.packageFile?.delete()
                pendingImportInspection = inspection
            }.onFailure { error ->
                resultDialog = Triple(
                    "Pacote inválido",
                    error.message ?: "Não foi possível validar este arquivo de backup.",
                    true
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Configurações",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "PESSOAL",
                    color = Color(0xFF8BEA52),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                SettingsRow(
                    icon = Icons.Default.Edit,
                    title = "Seu nome",
                    subtitle = currentName,
                    onClick = {
                        nameInput = currentName
                        showNameEditor = true
                    }
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "ARMAZENAMENTO",
                    color = Color(0xFF8BEA52),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                SettingsRow(
                    icon = Icons.Default.Storage,
                    title = "Dados salvos no aparelho",
                    subtitle = "Registros, configurações e metadados ficam protegidos com AES-256-GCM em biovision/."
                )
                SettingsRow(
                    icon = Icons.Default.UploadFile,
                    title = "Exportar catálogo e configurações",
                    subtitle = "Salve um pacote .bvbackup offline (com senha opcional e checksum SHA-256).",
                    onClick = {
                        scope.launch {
                            estimatedMediaBytes = withContext(Dispatchers.IO) {
                                BioVisionStorage.layout(context).calculateMediaSizeBytes()
                            }
                            showExportDialog = true
                        }
                    }
                )
                SettingsRow(
                    icon = Icons.Default.Download,
                    title = "Importar catálogo e configurações",
                    subtitle = "Restaure um pacote .bvbackup escolhendo Mesclar ou Substituir.",
                    onClick = {
                        importDocumentLauncher.launch(arrayOf("*/*"))
                    }
                )
                SettingsRow(
                    icon = Icons.Default.DeleteOutline,
                    title = "Limpar dados locais",
                    subtitle = "Remove fotos, vídeos, áudios, reconhecimentos e o nome deste aparelho.",
                    danger = true,
                    onClick = { showClearConfirmation = true }
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "CATÁLOGO E CONTRIBUIÇÕES",
                    color = Color(0xFF8BEA52),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                SettingsRow(
                    icon = Icons.Default.AddAPhoto,
                    title = "Adicionar imagem",
                    subtitle = "Envie uma foto para revisão manual e ajude a completar espécies com ou sem imagem.",
                    contentDesc = "Adicionar imagem ao catálogo de espécies",
                    onClick = onOpenContributeImage
                )
                SettingsRow(
                    icon = Icons.Default.Flag,
                    title = "Reportar imagem",
                    subtitle = "Informe erro de crédito, espécie incorreta ou solicitação de remoção.",
                    contentDesc = "Reportar problema em imagem do catálogo",
                    onClick = onOpenReportImage
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "APLICATIVO",
                    color = Color(0xFF8BEA52),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                SettingsRow(
                    icon = Icons.Default.Security,
                    title = "Termos e privacidade",
                    subtitle = "Consultar o documento desta versão.",
                    onClick = onOpenTerms
                )
                SettingsRow(
                    icon = Icons.Default.Copyright,
                    title = "Licenças e créditos",
                    subtitle = "Avisos das bibliotecas e dos modelos.",
                    onClick = onOpenLicenses
                )
                SettingsRow(
                    icon = Icons.Default.Security,
                    title = "Primeiros passos",
                    subtitle = "Rever a apresentação do aplicativo.",
                    onClick = onOpenTutorial
                )
                SettingsRow(
                    icon = Icons.Default.Security,
                    title = "Permissões",
                    subtitle = "Câmera, microfone e localização.",
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                        )
                    }
                )
            }
        }
    }

    if (showNameEditor) {
        AlertDialog(
            onDismissRequest = { showNameEditor = false },
            containerColor = Color(0xFF202321),
            titleContentColor = Color.White,
            title = { Text("Alterar nome") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { if (it.length <= 50) nameInput = it },
                    label = { Text("Seu nome") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFF8BEA52),
                        unfocusedLabelColor = Color(0xFF9EA5A0),
                        focusedBorderColor = Color(0xFF8BEA52),
                        unfocusedBorderColor = Color(0xFF5B635D),
                        cursorColor = Color(0xFF8BEA52)
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameInput.trim().isNotEmpty(),
                    onClick = {
                        localUser.saveName(nameInput)
                        currentName = localUser.name().orEmpty()
                        onNameChanged()
                        showNameEditor = false
                    }
                ) { Text("Salvar", color = Color(0xFF8BEA52)) }
            },
            dismissButton = {
                TextButton(onClick = { showNameEditor = false }) { Text("Cancelar", color = Color.White) }
            }
        )
    }

    if (showExportDialog) {
        ExportCatalogDialog(
            estimatedMediaBytes = estimatedMediaBytes,
            onDismiss = { showExportDialog = false },
            onConfirm = { includeMedia, password ->
                showExportDialog = false
                pendingExportOptions = BackupExportOptions(includeMedia = includeMedia, password = password)
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                exportDocumentLauncher.launch("biovision-catalogo-$stamp.bvbackup")
            }
        )
    }

    pendingImportInspection?.let { inspection ->
        ImportCatalogDialog(
            inspection = inspection,
            onDismiss = {
                inspection.packageFile.delete()
                pendingImportInspection = null
            },
            onConfirm = { mode, password ->
                pendingImportInspection = null
                busyMessage = if (mode == ImportMode.REPLACE) "Substituindo catálogo local…" else "Mesclando catálogo local…"
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        try {
                            val currentRevision = runCatching {
                                TermsDocuments.load(context, localUser.language()).revision
                            }.getOrNull()
                            val result = app.catalogBackupManager.importFromFile(
                                packageFile = inspection.packageFile,
                                mode = mode,
                                password = password,
                                currentTermsRevision = currentRevision
                            )
                            app.userDiscoveryRepository.reload()
                            app.recognitionHistoryRepository.reload()
                            app.todaySpeciesRepository.refresh()
                            Result.success(result)
                        } catch (e: Exception) {
                            Result.failure(e)
                        } finally {
                            password?.fill('\u0000')
                            inspection.packageFile.delete()
                        }
                    }
                    busyMessage = null
                    outcome.onSuccess { imported ->
                        currentName = localUser.name().orEmpty()
                        onCatalogImported()
                        val modeText = if (imported.mode == ImportMode.REPLACE) "Substituição" else "Mesclagem"
                        resultDialog = Triple(
                            "Importação concluída",
                            "$modeText finalizada com sucesso.\n" +
                                "Espécies no catálogo: ${imported.discoveriesCount}\n" +
                                "Mídias importadas: ${imported.importedMediaCount}",
                            false
                        )
                    }.onFailure { error ->
                        resultDialog = Triple(
                            "Falha na importação",
                            error.message ?: "Não foi possível restaurar o backup. Seus dados atuais foram preservados.",
                            true
                        )
                    }
                }
            }
        )
    }

    busyMessage?.let { message ->
        BackupProgressDialog(message)
    }

    resultDialog?.let { (title, message, isError) ->
        BackupResultDialog(
            title = title,
            message = message,
            isError = isError,
            onDismiss = { resultDialog = null }
        )
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            containerColor = Color(0xFF202321),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFC5CAC6),
            title = { Text("Limpar dados locais?") },
            text = { Text("As fotos, vídeos, áudios, reconhecimentos e o nome salvos neste aparelho serão apagados.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmation = false
                        AppDataCleaner.clearAllData(context)
                        onDataCleared()
                    }
                ) {
                    Text("Limpar", color = Color(0xFFFFA29B))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("Cancelar", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    danger: Boolean = false,
    contentDesc: String? = null,
    onClick: (() -> Unit)? = null
) {
    val contentColor = if (danger) Color(0xFFFFA29B) else Color.White
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1F2321), RoundedCornerShape(10.dp))
            .then(
                if (contentDesc != null) Modifier.semantics { contentDescription = contentDesc } else Modifier
            )
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Color(0xFF2B302D), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = contentColor)
        }
        Column(modifier = Modifier.padding(start = 14.dp).weight(1f)) {
            Text(title, color = contentColor, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Color(0xFF9EA5A0), fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}
