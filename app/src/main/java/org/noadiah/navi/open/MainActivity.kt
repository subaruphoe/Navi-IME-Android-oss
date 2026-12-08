package org.noadiah.navi.open

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.noadiah.navi.open.data.NaviRepository
import org.noadiah.navi.open.ui.app.NaviAppRootView

/**
 * Navi 滬語輸入法 Android 容器 App 主入口。
 * 支援系統啟動與 `navi://settings`、`navi://dict` 深層連結跳轉。
 */
class MainActivity : ComponentActivity() {

    private var deepLinkTrigger by mutableIntStateOf(0)
    private var deepLinkHost by mutableStateOf<String?>(null)
    private var deepLinkQuery by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NaviRepository.ensureInitialized(this)
        handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            NaviAppRootView(
                deepLinkTrigger = deepLinkTrigger,
                deepLinkHost = deepLinkHost,
                deepLinkQuery = deepLinkQuery
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val fromSettingsExtra = intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)
        val fromVoiceExtra = intent.getBooleanExtra(EXTRA_OPEN_VOICE_SETTINGS, false)
        val uri = intent.data
        when {
            fromVoiceExtra -> {
                deepLinkHost = "voice"
                deepLinkQuery = null
                deepLinkTrigger += 1
            }
            uri?.scheme == "navi" -> {
                deepLinkHost = uri.host ?: "settings"
                deepLinkQuery = uri.getQueryParameter("q")
                deepLinkTrigger += 1
            }
            fromSettingsExtra -> {
                deepLinkHost = "settings"
                deepLinkQuery = null
                deepLinkTrigger += 1
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "org.noadiah.navi.open.EXTRA_OPEN_SETTINGS"
        const val EXTRA_OPEN_VOICE_SETTINGS = "org.noadiah.navi.open.EXTRA_OPEN_VOICE_SETTINGS"
    }
}
