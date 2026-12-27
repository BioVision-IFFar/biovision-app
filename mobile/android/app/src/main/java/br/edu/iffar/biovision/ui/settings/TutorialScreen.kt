package br.edu.iffar.biovision.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.ui.common.AppLanguage
import br.edu.iffar.biovision.ui.common.OnboardingStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorialScreen(onFinishTutorial: () -> Unit) {
    val context = LocalContext.current
    val language = remember { AppLanguage.fromCode(LocalUserSettings(context).language()) }
    var step by rememberSaveable { mutableIntStateOf(1) }
    DocumentTheme {
        Scaffold(
            topBar = { TopAppBar(title = { Text("BioVision") }, actions = {
                TextButton(onClick = onFinishTutorial) { Text(OnboardingStrings.tutorialSkip(language)) }
            }) },
            bottomBar = {
                Column(Modifier.navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LinearProgressIndicator(progress = step / 3f, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (step > 1) IconButton(onClick = { step-- }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack,
                                when (language) { AppLanguage.ENGLISH -> "Back"; AppLanguage.SPANISH -> "Volver"; else -> "Voltar" })
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { if (step < 3) step++ else onFinishTutorial() },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(if (step < 3) OnboardingStrings.tutorialNext(language) else OnboardingStrings.tutorialFinish(language))
                        }
                    }
                }
            }
        ) { padding ->
            AnimatedContent(targetState = step, label = "tutorial", modifier = Modifier.padding(padding)) { page ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Text("$page / 3", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Icon(when(page) {
                            1 -> Icons.Default.Videocam
                            2 -> Icons.Default.GraphicEq
                            else -> Icons.AutoMirrored.Filled.MenuBook
                        }, null, Modifier.padding(24.dp).size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(OnboardingStrings.tutorialTitle(language, page), style = MaterialTheme.typography.headlineMedium)
                    Text(OnboardingStrings.tutorialDescription(language, page),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
