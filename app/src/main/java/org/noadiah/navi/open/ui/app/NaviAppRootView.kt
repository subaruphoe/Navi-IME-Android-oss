package org.noadiah.navi.open.ui.app

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.OnboardingPreferences
import org.noadiah.navi.open.core.OnboardingRoute
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.data.NaviRepository
import org.noadiah.navi.open.ui.NaviFonts

private val VermilionLight = Color(0xFF9A2C20)
private val VermilionDark = Color(0xFFD64E3E)

private val LightNaviColorScheme = lightColorScheme(
    primary = VermilionLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD5),
    onPrimaryContainer = Color(0xFF410001),
    secondary = VermilionLight,
    secondaryContainer = Color(0xFFF5E5E2),
    onSecondaryContainer = Color(0xFF3B1510)
)

private val DarkNaviColorScheme = darkColorScheme(
    primary = VermilionDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF73332B),
    onPrimaryContainer = Color(0xFFFFDAD5),
    secondary = VermilionDark,
    secondaryContainer = Color(0xFF3E2420),
    onSecondaryContainer = Color(0xFFF6DDD9)
)

/**
 * 容器 App 根視圖（原生 Android Material You 動態色盤 + Material Design 3 導航規範）：
 * - Android 12+（API 31+）接入系統 Material You 動態取色，與 `系統原生` 鍵盤皮膚保持完整視覺一體；
 * - 全域注入 `NaviFonts.appTypography`，自動為罕用吳語擴展漢字（如 `𡍲`、`𠲎`、`𣿂`）提供無縫字型回退；
 * - 主介面採用雙分頁底部 `NavigationBar`：「設定」在前（預設打開）、「詞庫」（Material `library_books`）在後；
 * - 支援 `navi://settings`、`navi://dict` 深層連結與鍵盤跨進程跳轉請求。
 */
@Composable
fun NaviAppRootView(
    deepLinkTrigger: Int = 0,
    deepLinkHost: String? = null,
    deepLinkQuery: String? = null
) {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (isDark) DarkNaviColorScheme else LightNaviColorScheme
    }
    val typography = remember(context) { NaviFonts.appTypography(context) }
    val store = NaviSettingsStore.defaults
    val lifecycleOwner = LocalLifecycleOwner.current

    val initialHasUsed = remember { OnboardingPreferences.hasPreviouslyUsedApp(store) }
    var onboardingRoute by remember {
        mutableStateOf(
            OnboardingRoute.resolve(
                completedVersion = store.getInt(NaviSettingsKey.onboardingCompletedVersion, 0),
                legacyCompleted = store.getBoolean(NaviSettingsKey.hasCompletedOnboarding, false),
                romanizationVersion = store.getInt(NaviSettingsKey.romanizationIntroCompletedVersion, 0)
            )
        )
    }

    var uiScript by remember {
        mutableStateOf(NaviI18n.loadAppScript(store))
    }
    var outputScript by remember {
        mutableStateOf(
            store.getString(NaviSettingsKey.SCRIPT)?.let { ScriptOutput.fromRawValue(it) }
                ?: NaviI18n.currentAppScript()
        )
    }
    // 0 = 設定（預設），1 = 詞庫
    var selectedTab by remember { mutableIntStateOf(0) }
    var settingsRevision by remember { mutableIntStateOf(0) }
    var openVoiceSettingsTrigger by remember { mutableIntStateOf(0) }
    var isReplayingOnboarding by remember { mutableStateOf(false) }

    fun consumePendingNavigation() {
        if (store.getBoolean(NaviSettingsKey.openVoiceSettingsRequested, false)) {
            store.setBoolean(NaviSettingsKey.openVoiceSettingsRequested, false)
            isReplayingOnboarding = false
            onboardingRoute = OnboardingRoute.MAIN
            selectedTab = 0
            openVoiceSettingsTrigger += 1
        }
        if (store.getBoolean(NaviSettingsKey.openSettingsRequested, false)) {
            store.setBoolean(NaviSettingsKey.openSettingsRequested, false)
            isReplayingOnboarding = false
            onboardingRoute = OnboardingRoute.MAIN
            selectedTab = 0
        }
        uiScript = NaviI18n.loadAppScript(store)
        outputScript = store.getString(NaviSettingsKey.SCRIPT)?.let { ScriptOutput.fromRawValue(it) }
            ?: NaviI18n.currentAppScript()
    }

    LaunchedEffect(deepLinkTrigger, deepLinkHost) {
        if (deepLinkTrigger > 0) {
            isReplayingOnboarding = false
            onboardingRoute = OnboardingRoute.MAIN
            when (deepLinkHost?.lowercase()) {
                "voice" -> {
                    store.setBoolean(NaviSettingsKey.openVoiceSettingsRequested, false)
                    selectedTab = 0
                    openVoiceSettingsTrigger += 1
                }
                "dict", "lexicon" -> {
                    selectedTab = 1
                }
                else -> {
                    store.setBoolean(NaviSettingsKey.openSettingsRequested, false)
                    selectedTab = 0
                }
            }
        } else {
            consumePendingNavigation()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ClipboardHistoryStore.shared.startMonitoring()
                consumePendingNavigation()
                NaviRepository.scheduleBackgroundMaintenance(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun t(key: String) = NaviI18n.text(key, uiScript)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography
    ) {
        if (isReplayingOnboarding || onboardingRoute != OnboardingRoute.MAIN) {
            SetupGuideView(
                script = uiScript,
                outputScript = outputScript,
                startAtRomanization = !isReplayingOnboarding && onboardingRoute == OnboardingRoute.ROMANIZATION_UPDATE,
                hasPreviouslyUsedApp = isReplayingOnboarding || initialHasUsed,
                isReplay = isReplayingOnboarding,
                onScriptChange = { newScript ->
                    uiScript = newScript
                    outputScript = newScript
                    settingsRevision += 1
                },
                onFinished = {
                    uiScript = NaviI18n.loadAppScript(store)
                    outputScript = store.getString(NaviSettingsKey.SCRIPT)?.let { ScriptOutput.fromRawValue(it) }
                        ?: NaviI18n.currentAppScript()
                    settingsRevision += 1
                    isReplayingOnboarding = false
                    onboardingRoute = OnboardingRoute.MAIN
                    selectedTab = 0
                }
            )
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = {
                                Icon(
                                    imageVector = if (selectedTab == 0) Icons.Filled.Settings else Icons.Outlined.Settings,
                                    contentDescription = null
                                )
                            },
                            label = { Text(t("設定")) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                Icon(
                                    imageVector = if (selectedTab == 1) {
                                        Icons.AutoMirrored.Filled.LibraryBooks
                                    } else {
                                        Icons.AutoMirrored.Outlined.LibraryBooks
                                    },
                                    contentDescription = null
                                )
                            },
                            label = { Text(t("詞庫")) }
                        )
                    }
                }
            ) { innerPadding ->
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(210, delayMillis = 60)) +
                            scaleIn(initialScale = 0.96f, animationSpec = tween(210, delayMillis = 60))) togetherWith
                            fadeOut(animationSpec = tween(90))
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    label = "MainTabFadeThrough"
                ) { tab ->
                    when (tab) {
                        0 -> SettingsView(
                            script = uiScript,
                            outputScript = outputScript,
                            settingsRevision = settingsRevision,
                            openVoiceSettingsTrigger = openVoiceSettingsTrigger,
                            onScriptChange = { newUiScript ->
                                uiScript = newUiScript
                                settingsRevision += 1
                            },
                            onRestartOnboarding = {
                                isReplayingOnboarding = true
                            },
                            onSettingsChanged = {
                                outputScript = store.getString(NaviSettingsKey.SCRIPT)?.let { ScriptOutput.fromRawValue(it) }
                                    ?: outputScript
                                settingsRevision += 1
                            }
                        )
                        else -> LexiconBrowserView(
                            script = uiScript,
                            settingsRevision = settingsRevision,
                            externalQuery = deepLinkQuery,
                            externalQueryTrigger = deepLinkTrigger
                        )
                    }
                }
            }
        }
    }
}
