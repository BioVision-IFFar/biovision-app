package br.edu.iffar.biovision.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.data.local.backup.BackupInspection
import br.edu.iffar.biovision.data.local.backup.ImportMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ExportCatalogDialog(
    estimatedMediaBytes: Long,
    onDismiss: () -> Unit,
    onConfirm: (includeMedia: Boolean, password: CharArray?) -> Unit
) {
    var includeMedia by remember { mutableStateOf(false) }
    var protectWithPassword by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    val passwordError = when {
        !protectWithPassword -> null
        password.isEmpty() -> "Informe uma senha (mínimo 6 caracteres)."
        password.length < 6 -> "Use ao menos 6 caracteres."
        confirmPassword.isNotEmpty() && password != confirmPassword -> "As senhas não coincidem."
        else -> null
    }
    val canConfirm = !protectWithPassword || (password.length >= 6 && password == confirmPassword)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF202321),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFC5CAC6),
        title = { Text("Exportar catálogo e configurações") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Gera um pacote .bvbackup em biovision/catalogo/ com integridade SHA-256 para restaurar em outra instalação offline.",
                    fontSize = 13.sp,
                    color = Color(0xFFC5CAC6)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { includeMedia = !includeMedia },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeMedia,
                        onCheckedChange = { includeMedia = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color(0xFF8BEA52),
                            uncheckedColor = Color(0xFF9EA5A0),
                            checkmarkColor = Color(0xFF121411)
                        )
                    )
                    Column(modifier = Modifier.padding(start = 6.dp)) {
                        Text("Incluir fotos, vídeos e áudios", color = Color.White, fontSize = 14.sp)
                        Text(
                            text = "Tamanho estimado das mídias: ${formatBytes(estimatedMediaBytes)}",
                            color = Color(0xFF9EA5A0),
                            fontSize = 12.sp
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { protectWithPassword = !protectWithPassword },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = protectWithPassword,
                        onCheckedChange = { protectWithPassword = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color(0xFF8BEA52),
                            uncheckedColor = Color(0xFF9EA5A0),
                            checkmarkColor = Color(0xFF121411)
                        )
                    )
                    Column(modifier = Modifier.padding(start = 6.dp)) {
                        Text("Proteger com senha (AES-256-GCM)", color = Color.White, fontSize = 14.sp)
                        Text(
                            text = "Recomendado. Sem a senha não é possível recuperar o pacote.",
                            color = Color(0xFF9EA5A0),
                            fontSize = 12.sp
                        )
                    }
                }
                if (protectWithPassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Senha do backup") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = backupTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirmar senha") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = backupTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (passwordError != null && (password.isNotEmpty() || confirmPassword.isNotEmpty())) {
                        Text(passwordError, color = Color(0xFFFFA29B), fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = {
                    val passChars = if (protectWithPassword) password.toCharArray() else null
                    onConfirm(includeMedia, passChars)
                }
            ) {
                Text("Escolher destino", color = if (canConfirm) Color(0xFF8BEA52) else Color(0xFF5B635D))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = Color.White) }
        }
    )
}

@Composable
internal fun ImportCatalogDialog(
    inspection: BackupInspection,
    onDismiss: () -> Unit,
    onConfirm: (mode: ImportMode, password: CharArray?) -> Unit
) {
    var mode by remember { mutableStateOf(ImportMode.MERGE) }
    var password by remember { mutableStateOf("") }
    val manifest = inspection.manifest
    val dateLabel = remember(manifest.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(manifest.createdAtMillis))
    }
    val canConfirm = !manifest.protected || password.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF202321),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFC5CAC6),
        title = { Text("Importar pacote .bvbackup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Backup íntegro (SHA-256 verificado) · $dateLabel\n" +
                        "Descobertas: ${manifest.counts.discoveries} · " +
                        "Fotos: ${manifest.counts.photos} · Vídeos: ${manifest.counts.videos} · Áudios: ${manifest.counts.audios}\n" +
                        if (manifest.includesMedia) "Contém arquivos de mídia salvos."
                        else "Contém apenas registros de espécies e configurações (suas mídias locais serão preservadas).",
                    fontSize = 13.sp,
                    color = Color(0xFFC5CAC6)
                )

                Text(
                    text = "Modo de restauração",
                    color = Color(0xFF8BEA52),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { mode = ImportMode.MERGE },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = mode == ImportMode.MERGE,
                        onClick = { mode = ImportMode.MERGE },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = Color(0xFF8BEA52),
                            unselectedColor = Color(0xFF9EA5A0)
                        )
                    )
                    Column(modifier = Modifier.padding(start = 6.dp)) {
                        Text("Mesclar", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "Une novas descobertas, histórico e mídias sem apagar o que já existe.",
                            color = Color(0xFF9EA5A0),
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { mode = ImportMode.REPLACE },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = mode == ImportMode.REPLACE,
                        onClick = { mode = ImportMode.REPLACE },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = Color(0xFFFFA29B),
                            unselectedColor = Color(0xFF9EA5A0)
                        )
                    )
                    Column(modifier = Modifier.padding(start = 6.dp)) {
                        Text("Substituir", color = Color(0xFFFFA29B), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            if (manifest.includesMedia) "Substitui registros, configurações e mídias locais pelos do backup."
                            else "Substitui registros de espécies e configurações locais pelos do backup.",
                            color = Color(0xFF9EA5A0),
                            fontSize = 12.sp
                        )
                    }
                }

                if (manifest.protected) {
                    Spacer(Modifier.height(2.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Senha do backup") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = backupTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = {
                    onConfirm(mode, if (manifest.protected) password.toCharArray() else null)
                }
            ) {
                Text(
                    if (mode == ImportMode.REPLACE) "Substituir" else "Mesclar",
                    color = if (!canConfirm) Color(0xFF5B635D)
                    else if (mode == ImportMode.REPLACE) Color(0xFFFFA29B)
                    else Color(0xFF8BEA52)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = Color.White) }
        }
    )
}

@Composable
internal fun BackupProgressDialog(message: String) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = Color(0xFF202321),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFC5CAC6),
        title = { Text("Processando backup") },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = Color(0xFF8BEA52),
                    strokeWidth = 2.5.dp
                )
                Text(message, fontSize = 14.sp, color = Color.White)
            }
        },
        confirmButton = {}
    )
}

@Composable
internal fun BackupResultDialog(
    title: String,
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF202321),
        titleContentColor = if (isError) Color(0xFFFFA29B) else Color(0xFF8BEA52),
        textContentColor = Color(0xFFC5CAC6),
        title = { Text(title) },
        text = { Text(message, fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK", color = Color(0xFF8BEA52))
            }
        }
    )
}

@Composable
private fun backupTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedLabelColor = Color(0xFF8BEA52),
    unfocusedLabelColor = Color(0xFF9EA5A0),
    focusedBorderColor = Color(0xFF8BEA52),
    unfocusedBorderColor = Color(0xFF5B635D),
    cursorColor = Color(0xFF8BEA52)
)

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
