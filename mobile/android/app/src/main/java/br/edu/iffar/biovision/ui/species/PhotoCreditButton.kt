package br.edu.iffar.biovision.ui.species

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.edu.iffar.biovision.data.local.PhotoCreditCatalog
import br.edu.iffar.biovision.data.local.PhotoCreditEntry
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoCreditButton(
    path: String?,
    modifier: Modifier = Modifier,
    caption: String? = null
) {
    val url = SpeciesMedia.imageUrl(path) ?: return
    val context = LocalContext.current
    var expanded by remember(url) { mutableStateOf(false) }
    var credit by remember(url) { mutableStateOf<PhotoCreditEntry?>(null) }
    var loaded by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(expanded, url) {
        if (!expanded || loaded) return@LaunchedEffect
        failed = false
        try {
            credit = withContext(Dispatchers.IO) {
                PhotoCreditCatalog.lookup(context, url) ?: PhotoCreditEntry(url = url)
            }
            loaded = true
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            failed = true
        }
    }
    Box(modifier = modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text("Créditos da imagem") } },
            state = rememberTooltipState()
        ) {
            IconButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(Icons.Default.Copyright, "Créditos da imagem", Modifier.size(20.dp), tint = Color.White)
            }
        }
    }
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text("Créditos da imagem") },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val entry = credit
                when {
                    failed -> Text("Não foi possível consultar o inventário de créditos.")
                    entry == null -> CircularProgressIndicator()
                    else -> {
                        val recorded = entry.credit.ifBlank { caption.orEmpty() }
                        if (recorded.isNotBlank()) Text("Crédito informado no catálogo: $recorded")
                        val verified = entry.isVerified
                        Text(
                            if (verified) "Direitos de uso verificados no inventário."
                            else "Autoria e direitos de uso ainda em verificação. Uma referência de origem não comprova autorização."
                        )
                        if (entry.authorCandidate.isNotBlank()) {
                            val authorLabel = if (verified) "Autor" else "Autor indicado na fonte candidata"
                            Text("$authorLabel: ${entry.authorCandidate}")
                        }
                        if (entry.license.isNotBlank()) Text("Licença registrada: ${entry.license}")
                        if (entry.changes.isNotBlank()) Text("Alterações: ${entry.changes}")
                        entry.audit?.takeIf { verified }?.let { audit ->
                            val details = buildList {
                                if (audit.sourceApi.isNotBlank()) add("Origem: ${audit.sourceApi}")
                                if (audit.collectedAt.isNotBlank()) add("Coleta: ${audit.collectedAt}")
                                if (audit.fileSha256.isNotBlank()) add("SHA-256: ${audit.fileSha256.take(12)}…")
                            }
                            if (details.isNotEmpty()) {
                                Text(
                                    text = "Auditoria: ${details.joinToString(" • ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        entry.source.takeIf { it.isNotBlank() }?.let { source ->
                            if (source.startsWith("https://")) {
                                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source))) }) {
                                    Text(if (verified) "Consultar fonte" else "Consultar fonte candidata")
                                }
                            } else {
                                Text("Fonte: $source")
                            }
                        }
                        entry.licenseUrl.takeIf { it.startsWith("https://") }?.let { license ->
                            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(license))) }) {
                                Text("Consultar licença")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { expanded = false }) { Text("Fechar") } }
    )
}
