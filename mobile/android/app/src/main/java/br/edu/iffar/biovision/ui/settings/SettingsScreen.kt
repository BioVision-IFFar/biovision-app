package br.edu.iffar.biovision.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.util.AppDataCleaner

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onNameChanged: () -> Unit,
    onDataCleared: () -> Unit,
    onOpenTerms: () -> Unit = {},
    onOpenTutorial: () -> Unit = {},
    onOpenLicenses: () -> Unit = {}
) {
    val context = LocalContext.current
    val localUser = remember { LocalUserSettings(context) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var showNameEditor by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf(localUser.name().orEmpty()) }
    var currentName by remember { mutableStateOf(localUser.name().orEmpty()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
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
                    subtitle = "Fotos, áudios e reconhecimentos ficam somente neste dispositivo."
                )
                SettingsRow(
                    icon = Icons.Default.DeleteOutline,
                    title = "Limpar dados locais",
                    subtitle = "Remove fotos, áudios, reconhecimentos e o nome deste aparelho.",
                    danger = true,
                    onClick = { showClearConfirmation = true }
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

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            containerColor = Color(0xFF202321),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFC5CAC6),
            title = { Text("Limpar dados locais?") },
            text = { Text("As fotos, áudios, reconhecimentos e o nome salvos neste aparelho serão apagados.") },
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
    onClick: (() -> Unit)? = null
) {
    val contentColor = if (danger) Color(0xFFFFA29B) else Color.White
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1F2321), RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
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
