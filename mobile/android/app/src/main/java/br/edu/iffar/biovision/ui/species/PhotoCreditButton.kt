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
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
    var credit by remember(url) { mutableStateOf<JsonObject?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(expanded, url) {
        if (!expanded) return@LaunchedEffect
        failed = false
        try {
            credit = withContext(Dispatchers.IO) {
                context.assets.open("legal/photo_credits.json").bufferedReader().use {
                    JsonParser.parseReader(it).asJsonObject.getAsJsonObject(url) ?: JsonObject()
                }
            }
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
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    failed -> Text("Não foi possível consultar o inventário de créditos.")
                    credit == null -> CircularProgressIndicator()
                    else -> {
                        fun field(name: String) = credit?.get(name)?.asString.orEmpty()
                        val recorded = field("credit").ifBlank { caption.orEmpty() }
                        if (recorded.isNotBlank()) Text("Crédito informado no catálogo: $recorded")
                        val verified = field("status") == "direitos_verificados" &&
                            credit?.get("identityConfirmed")?.asBoolean == true
                        Text(if (verified) "Direitos de uso verificados no inventário."
                            else "Autoria e direitos de uso ainda em verificação. Uma referência de origem não comprova autorização.")
                        if (field("authorCandidate").isNotBlank()) {
                            Text("Autor indicado na fonte candidata: ${field("authorCandidate")}")
                        }
                        if (field("license").isNotBlank()) Text("Licença registrada: ${field("license")}")
                        if (field("changes").isNotBlank()) Text("Alterações: ${field("changes")}")
                        field("source").takeIf { it.startsWith("https://") }?.let { source ->
                            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source))) }) {
                                Text(if (verified) "Consultar fonte" else "Consultar fonte candidata")
                            }
                        }
                        field("licenseUrl").takeIf { it.startsWith("https://") }?.let { license ->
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
