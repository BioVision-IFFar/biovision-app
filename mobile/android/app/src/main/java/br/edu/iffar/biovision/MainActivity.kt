package br.edu.iffar.biovision

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import br.edu.iffar.biovision.data.local.notifications.DeviceNotifications
import br.edu.iffar.biovision.data.local.media.SharedMediaRequest
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import br.edu.iffar.biovision.navigation.AppNavigation

class MainActivity : ComponentActivity() {
    private var notificationId by mutableStateOf<String?>(null)
    private var sharedMedia by mutableStateOf<SharedMediaRequest?>(null)
    private var shareHandled = false

    private fun receiveShare(intent: Intent, savedId: String? = null) {
        sharedMedia = runCatching {
            if (savedId != null) SharedMediaRequest.fromIntent(intent, savedId) else SharedMediaRequest.fromIntent(intent)
        }.getOrElse {
            Toast.makeText(this, it.message ?: "Não foi possível abrir o compartilhamento.", Toast.LENGTH_LONG).show()
            null
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationId = intent.getStringExtra(DeviceNotifications.EXTRA_ID)
        shareHandled = false
        receiveShare(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationId = intent.getStringExtra(DeviceNotifications.EXTRA_ID)
        shareHandled = savedInstanceState?.getBoolean("share_handled") ?: false
        if (!shareHandled) receiveShare(intent, savedInstanceState?.getString("share_id"))
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        // Ativa o modo tela cheia e deixa as barras do sistema transparentes
        enableEdgeToEdge()

        setContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                AppNavigation(sharedMedia = sharedMedia, onSharedMediaHandled = {
                    sharedMedia = null
                    shareHandled = true
                }, notificationId = notificationId, onNotificationHandled = {
                    notificationId = null
                    intent.removeExtra(DeviceNotifications.EXTRA_ID)
                })
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("share_handled", shareHandled)
        outState.putString("share_id", sharedMedia?.id)
        super.onSaveInstanceState(outState)
    }
}
