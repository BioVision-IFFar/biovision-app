package br.edu.iffar.biovision.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.edu.iffar.biovision.data.local.ThirdPartyLicenses
import br.edu.iffar.biovision.data.local.ThirdPartyNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    var notices by remember { mutableStateOf<List<ThirdPartyNotice>?>(null) }
    var selected by remember { mutableStateOf<ThirdPartyNotice?>(null) }
    var text by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt, selected) {
        error = false
        text = null
        try {
            val current = selected
            if (current == null) notices = withContext(Dispatchers.IO) { ThirdPartyLicenses.load(context) }
            else text = withContext(Dispatchers.IO) { ThirdPartyLicenses.read(context, current) }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            error = true
        }
    }
    fun back() { if (selected == null) onNavigateBack() else selected = null }
    BackHandler(enabled = selected != null) { back() }
    DocumentTheme {
        Scaffold(topBar = {
            TopAppBar(title = {
                Text(selected?.title ?: "Licenças e créditos", maxLines = 2, overflow = TextOverflow.Ellipsis)
            }, navigationIcon = {
                IconButton(onClick = { back() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                }
            })
        }) { padding ->
            when {
                error -> Column(Modifier.padding(padding).padding(24.dp)) {
                    Text("Não foi possível abrir os avisos.")
                    TextButton(onClick = { attempt++ }) { Text("Tentar novamente") }
                }
                selected != null && text != null -> Column(
                    Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp)
                ) {
                    selected?.source?.let { source ->
                        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source))) }) {
                            Text("Fonte oficial")
                        }
                    }
                    Text(text.orEmpty(), style = MaterialTheme.typography.bodySmall)
                }
                selected != null || notices == null -> Box(
                    Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
                else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    item {
                        Text("Equipe BioVision", Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.titleMedium)
                        Text("Código original da equipe: GPL-3.0-only, sem garantia nos termos da licença. Modelos, imagens e bibliotecas de terceiros mantêm suas próprias condições; consulte o aviso de escopo.",
                            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    items(notices.orEmpty(), key = { it.file }) { notice ->
                        TextButton(onClick = { selected = notice }, modifier = Modifier.fillMaxWidth()) {
                            Text(notice.title, modifier = Modifier.weight(1f).padding(12.dp), maxLines = 3)
                            Icon(Icons.Default.ChevronRight, null)
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 24.dp))
                    }
                }
            }
        }
    }
}
