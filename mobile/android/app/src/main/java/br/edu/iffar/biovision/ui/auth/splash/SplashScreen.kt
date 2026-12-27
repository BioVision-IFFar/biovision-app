package br.edu.iffar.biovision.ui.auth.splash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.data.local.AccountStorage
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.SessionManager
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage

import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onStartWelcome: () -> Unit,
    onNavigateToHome: () -> Unit,
    onReviewTerms: () -> Unit = onStartWelcome,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val localUser = androidx.compose.runtime.remember { LocalUserSettings(context) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            BioVisionStorage.ensureInitialized(context)
            AccountStorage.accountKey(context)
            SessionManager(context).clearSession()
        }
        delay(2_000L)
        val accepted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { localUser.hasAcceptedTerms() }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            if (localUser.name() != null && accepted) {
                onNavigateToHome()
            } else if (localUser.name() != null) {
                onReviewTerms()
            } else {
                onStartWelcome()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
    ) {
        Text(
            text = "BioVision",
            color = Color.White,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center)
        )

        Text(
            text = "Versão de desenvolvimento",
            color = Color(0xFF7A807C),
            fontSize = 14.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        )
    }
}
