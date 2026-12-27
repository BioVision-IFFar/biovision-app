package br.edu.iffar.biovision.ui.settings

import android.widget.TextView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.TermsDocument
import br.edu.iffar.biovision.data.local.TermsDocuments
import br.edu.iffar.biovision.ui.common.AppLanguage
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermsScreen(onConfirm: () -> Unit, readOnly: Boolean = false) {
    val context = LocalContext.current
    val settings = remember(context) { LocalUserSettings(context) }
    val language = remember { AppLanguage.fromCode(settings.language()) }
    fun label(pt: String, en: String, es: String) = when (language) {
        AppLanguage.PORTUGUESE -> pt
        AppLanguage.ENGLISH -> en
        AppLanguage.SPANISH -> es
    }
    var document by remember { mutableStateOf<TermsDocument?>(null) }
    var error by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        error = false
        document = withContext(Dispatchers.IO) {
            runCatching { TermsDocuments.load(context, language.code) }.getOrNull()
        }
        error = document == null
    }
    val markwon = remember(context) { Markwon.create(context) }
    DocumentTheme {
        Scaffold(
            topBar = {
                MediumTopAppBar(
                    title = { Text(label("Termos e privacidade", "Terms and privacy", "Términos y privacidad")) },
                    navigationIcon = {
                        if (readOnly) IconButton(onClick = onConfirm) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, label("Voltar", "Back", "Volver"))
                        }
                    }
                )
            },
            bottomBar = {
                if (!readOnly && document != null) Surface(tonalElevation = 2.dp) {
                    Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().toggleable(agreed, role = Role.Checkbox, onValueChange = { agreed = it }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = agreed, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                            Text(label("Li e concordo com os termos.", "I have read and agree to the terms.", "He leído y acepto los términos."),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        Button(
                            enabled = agreed,
                            onClick = { document?.let { settings.acceptTerms(it.revision); onConfirm() } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text(label("Continuar", "Continue", "Continuar")) }
                    }
                }
            }
        ) { padding ->
            when {
                error -> Column(Modifier.padding(padding).padding(24.dp)) {
                    Text(label("Não foi possível abrir o documento.", "Could not open the document.", "No se pudo abrir el documento."))
                    TextButton(onClick = { attempt++ }) { Text(label("Tentar novamente", "Retry", "Reintentar")) }
                }
                document == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> {
                    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
                    val linkColor = MaterialTheme.colorScheme.primary.toArgb()
                    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp)) {
                        AndroidView(
                            modifier = Modifier.fillMaxWidth(),
                            factory = { ctx -> TextView(ctx).apply {
                                textSize = 16f
                                setLineSpacing(0f, 1.3f)
                                setTextIsSelectable(true)
                            } },
                            update = { view ->
                                view.setTextColor(textColor)
                                view.setLinkTextColor(linkColor)
                                val markdown = document!!.markdown
                                if (view.tag != markdown) {
                                    markwon.setMarkdown(view, markdown)
                                    view.tag = markdown
                                }
                            }
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}
