package org.noadiah.navi.open.ui.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Abc
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.noadiah.navi.open.BuildConfig
import org.noadiah.navi.open.R
import org.noadiah.navi.open.core.AccentOptionPresentation
import org.noadiah.navi.open.core.AccentOptions
import org.noadiah.navi.open.core.CheckedToneCoda
import org.noadiah.navi.open.core.NaviAppIcon
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.OnboardingPreferences
import org.noadiah.navi.open.core.OnboardingRomanizationExample
import org.noadiah.navi.open.core.OnboardingTypingMode
import org.noadiah.navi.open.core.OnboardingWordGrouping
import org.noadiah.navi.open.core.RomanizationScheme
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.VoiceModelManager
import org.noadiah.navi.open.data.AppIconManager
import org.noadiah.navi.open.ui.keyboard.MandarinModeSwitchSymbol
import kotlinx.coroutines.delay

private enum class OnboardingStep(val order: Int) {
    WHATS_NEW(0),
    ENABLE_KEYBOARD(1),
    MODE_SELECTION(2),
    ROMANIZATION_INTRO(3),
    PHONETIC_REFERENCE(4),
    MANDARIN_INTRO(5),
    ENHANCED_VOICE(6),
    DONE(7);

    companion object {
        fun steps(mode: OnboardingTypingMode, isUpdateFlow: Boolean = false): List<OnboardingStep> {
            val head = if (isUpdateFlow) WHATS_NEW else ENABLE_KEYBOARD
            return when (mode) {
                OnboardingTypingMode.WU_PINYIN -> listOf(
                    head, MODE_SELECTION, ROMANIZATION_INTRO, PHONETIC_REFERENCE, ENHANCED_VOICE, DONE
                )
                OnboardingTypingMode.MANDARIN_HAIPAI -> listOf(
                    head, MODE_SELECTION, MANDARIN_INTRO, ENHANCED_VOICE, DONE
                )
            }
        }
    }
}

/**
 * 原生全螢幕引導頁（無底部 Tab Bar，結構與文案對齊 iOS `SetupGuideView.swift`，系統跳轉遵循 Android IME 原生流程）：
 * 1. Navi IME：App Icon ＋ 品牌引言 ＋ 字形偏好切換 ＋ 啟用鍵盤兩步指引；
 * 2. 打字模式分流：「吳語拼音」／「漢語拼音 + 滬普詞彙」；
 * 3a. 吳語分支：認得認得儂个拼音（含混打漢語拼音開關）→ 看拼音（聲韻母總表）→ 增強語音輸入 → 好哉；
 * 3b. 漢語拼音分支：漢語拼音 + 滬普詞彙設定與擬真局部鍵盤互動演示卡 → 增強語音輸入 → 好哉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupGuideView(
    script: ScriptOutput = ScriptOutput.TRADITIONAL,
    outputScript: ScriptOutput = script,
    startAtRomanization: Boolean = false,
    hasPreviouslyUsedApp: Boolean = true,
    isReplay: Boolean = false,
    onScriptChange: ((ScriptOutput) -> Unit)? = null,
    onFinished: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, script)

    val isUpdateFlow = startAtRomanization && !isReplay
    val minStep = if (isUpdateFlow) {
        OnboardingStep.WHATS_NEW
    } else {
        OnboardingStep.ENABLE_KEYBOARD
    }
    val hadSavedSchemeBeforeOnboarding = remember { store.hasKey(NaviSettingsKey.SCHEME) }
    var selectedTypingMode by remember {
        mutableStateOf(
            if (store.hasKey(NaviSettingsKey.mandarinMode)) {
                OnboardingTypingMode.current(store)
            } else {
                OnboardingTypingMode.WU_PINYIN
            }
        )
    }
    var step by remember { mutableStateOf(minStep) }
    var skippedFromIntro by remember { mutableStateOf(false) }
    var showingAccentSubpage by remember { mutableStateOf(false) }
    var localRevision by remember { mutableIntStateOf(0) }

    var isImeEnabled by remember { mutableStateOf(checkImeEnabled(context)) }
    var isImeSelected by remember { mutableStateOf(checkImeSelected(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                isImeEnabled = checkImeEnabled(context)
                isImeSelected = checkImeSelected(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(step) {
        if (step == OnboardingStep.ENABLE_KEYBOARD || step == OnboardingStep.DONE) {
            while (true) {
                isImeEnabled = checkImeEnabled(context)
                isImeSelected = checkImeSelected(context)
                delay(450)
            }
        }
    }

    fun completeOnboarding() {
        store.setInt(NaviSettingsKey.onboardingCompletedVersion, NaviSettingsKey.CURRENT_ONBOARDING_VERSION)
        store.setInt(NaviSettingsKey.romanizationIntroCompletedVersion, NaviSettingsKey.CURRENT_ROMANIZATION_INTRO_VERSION)
        store.setBoolean(NaviSettingsKey.hasCompletedOnboarding, true)
        onFinished()
    }

    fun goBack() {
        if (showingAccentSubpage) {
            showingAccentSubpage = false
            localRevision += 1
            return
        }
        when {
            step == minStep -> if (isReplay) onFinished()
            step == OnboardingStep.ENHANCED_VOICE && skippedFromIntro -> {
                skippedFromIntro = false
                step = OnboardingStep.ROMANIZATION_INTRO
            }
            else -> {
                val flow = OnboardingStep.steps(selectedTypingMode, isUpdateFlow = isUpdateFlow)
                val idx = flow.indexOf(step)
                if (idx > 0) {
                    val prev = flow[idx - 1]
                    if (prev.order >= minStep.order) {
                        step = prev
                    }
                }
            }
        }
    }

    BackHandler(enabled = showingAccentSubpage || step != minStep || isReplay) {
        goBack()
    }

    if (showingAccentSubpage) {
        AccentSettingsScreen(
            script = script,
            onBack = {
                showingAccentSubpage = false
                localRevision += 1
            },
            onSettingsChanged = { localRevision += 1 }
        )
        return
    }

    val primaryActionKey = when (step) {
        OnboardingStep.WHATS_NEW,
        OnboardingStep.ENABLE_KEYBOARD,
        OnboardingStep.MODE_SELECTION,
        OnboardingStep.MANDARIN_INTRO,
        OnboardingStep.PHONETIC_REFERENCE,
        OnboardingStep.ENHANCED_VOICE -> "接落來"
        OnboardingStep.ROMANIZATION_INTRO -> "繼續"
        OnboardingStep.DONE -> "開始使用"
    }
    val visibleSteps = OnboardingStep.steps(selectedTypingMode, isUpdateFlow = isUpdateFlow)

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val activePos = visibleSteps.indexOf(step).coerceAtLeast(0)
                        for ((idx, s) in visibleSteps.withIndex()) {
                            val isActive = s == step
                            val isReached = idx <= activePos
                            Box(
                                modifier = Modifier
                                    .animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing))
                                    .width(if (isActive) 22.dp else 8.dp)
                                    .height(6.dp)
                                    .background(
                                        color = if (isReached) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                                        },
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (step != minStep) {
                        IconButton(onClick = { goBack() }) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                        }
                    } else if (isReplay) {
                        IconButton(onClick = onFinished) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = t("關閉"))
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (step == OnboardingStep.ROMANIZATION_INTRO) {
                            OutlinedButton(
                                onClick = {
                                    skippedFromIntro = true
                                    step = OnboardingStep.ENHANCED_VOICE
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = t("跳過"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Button(
                            onClick = {
                                when (step) {
                                    OnboardingStep.WHATS_NEW -> step = OnboardingStep.MODE_SELECTION
                                    OnboardingStep.ENABLE_KEYBOARD -> step = OnboardingStep.MODE_SELECTION
                                    OnboardingStep.MODE_SELECTION -> {
                                        if (!store.hasKey(NaviSettingsKey.mandarinMode)) {
                                            OnboardingTypingMode.apply(
                                                selectedTypingMode,
                                                store = store,
                                                preserveExistingWuScheme = hadSavedSchemeBeforeOnboarding
                                            )
                                            localRevision += 1
                                        }
                                        step = if (selectedTypingMode == OnboardingTypingMode.WU_PINYIN) {
                                            OnboardingStep.ROMANIZATION_INTRO
                                        } else {
                                            OnboardingStep.MANDARIN_INTRO
                                        }
                                    }
                                    OnboardingStep.ROMANIZATION_INTRO -> {
                                        skippedFromIntro = false
                                        step = OnboardingStep.PHONETIC_REFERENCE
                                    }
                                    OnboardingStep.PHONETIC_REFERENCE -> step = OnboardingStep.ENHANCED_VOICE
                                    OnboardingStep.MANDARIN_INTRO -> step = OnboardingStep.ENHANCED_VOICE
                                    OnboardingStep.ENHANCED_VOICE -> step = OnboardingStep.DONE
                                    OnboardingStep.DONE -> completeOnboarding()
                                }
                            },
                            enabled = step != OnboardingStep.ENABLE_KEYBOARD || isImeEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = CircleShape
                        ) {
                            Text(
                                text = t(primaryActionKey),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState.order >= initialState.order
                    if (forward) {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } +
                            fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it / 6 } +
                                fadeOut(tween(140)))
                    } else {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it / 6 } +
                            fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } +
                                fadeOut(tween(140)))
                    }
                },
                label = "OnboardingStepTransition"
            ) { currentStep ->
                val maxWidth = if (currentStep == OnboardingStep.PHONETIC_REFERENCE) 740.dp else 640.dp
                Box(
                    modifier = Modifier
                        .widthIn(max = maxWidth)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (currentStep) {
                        OnboardingStep.WHATS_NEW -> WhatsNewUpdateStepContent(script = script)
                        OnboardingStep.ENABLE_KEYBOARD -> EnableKeyboardStepContent(
                            script = script,
                            outputScript = outputScript,
                            isImeEnabled = isImeEnabled,
                            onScriptSelect = { selected ->
                                store.setString(NaviSettingsKey.SCRIPT, selected.rawValue)
                                NaviI18n.setAppScript(selected, store)
                                onScriptChange?.invoke(selected)
                                localRevision += 1
                            }
                        )
                        OnboardingStep.MODE_SELECTION -> ModeSelectionStepContent(
                            script = script,
                            selectedMode = selectedTypingMode,
                            onSelectMode = { option ->
                                selectedTypingMode = option
                                OnboardingTypingMode.apply(
                                    option,
                                    store = store,
                                    preserveExistingWuScheme = hadSavedSchemeBeforeOnboarding
                                )
                                localRevision += 1
                            }
                        )
                        OnboardingStep.ROMANIZATION_INTRO -> RomanizationIntroStepContent(
                            script = script,
                            outputScript = outputScript,
                            hasPreviouslyUsedApp = hasPreviouslyUsedApp,
                            localRevision = localRevision,
                            onChanged = { localRevision += 1 },
                            onOpenAccentSettings = { showingAccentSubpage = true }
                        )
                        OnboardingStep.PHONETIC_REFERENCE -> PhoneticReferenceContent(
                            script = script,
                            settingsRevision = localRevision,
                            showOnboardingHero = true
                        )
                        OnboardingStep.MANDARIN_INTRO -> MandarinIntroStepContent(
                            uiScript = script,
                            outputScript = outputScript,
                            localRevision = localRevision,
                            onChanged = { localRevision += 1 }
                        )
                        OnboardingStep.ENHANCED_VOICE -> EnhancedVoiceOnboardingStepContent(
                            script = script,
                            localRevision = localRevision,
                            onChanged = { localRevision += 1 }
                        )
                        OnboardingStep.DONE -> OnboardingDoneStepContent(
                            script = script,
                            isImeEnabled = isImeEnabled,
                            isImeSelected = isImeSelected
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WhatsNewUpdateStepContent(script: ScriptOutput) {
    fun t(key: String) = NaviI18n.text(key, script)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        AnimatedHeroIcon(icon = Icons.Default.AutoAwesome)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Navi ${BuildConfig.VERSION_NAME} ${t("更新了啥？")}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = t("箇趟更新加進了幾隻重要新功能，接落來帶儂快速過一趟設定。儂原來个口音搭詞庫偏好會原封不動留牢。"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column {
                WhatsNewFeatureRow(
                    title = t("普通話「海派雙軌」轉正"),
                    detail = t("全新「吳／普」雙氣泡切換鍵，支援普通話搭滬普雙軌輸入，候選字下頭好標上海閑話讀音。"),
                    iconContent = {
                        MandarinModeSwitchSymbol(
                            tint = MaterialTheme.colorScheme.primary,
                            semibold = true,
                            modifier = Modifier.size(width = 21.dp, height = 15.dp)
                        )
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
                WhatsNewFeatureRow(
                    title = t("免費「光明節」主題皮膚"),
                    detail = t("聖殿藍釉搭 Na Nach 幾何光環，配九燈燭火微光，免費直接用。"),
                    icon = Icons.Outlined.Palette
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
                WhatsNewFeatureRow(
                    title = t("現代英語補全升級"),
                    detail = t("收錄 33,901 條英語詞彙搭縮寫，支援中英混打前綴補全搭 ABC 即時預測。"),
                    icon = Icons.Outlined.Abc
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
                WhatsNewFeatureRow(
                    title = t("本地離線「增強語音輸入」"),
                    detail = t("內置離線 Qwen3-ASR 模型，結合吳語音系二階段重排搭藍線就地校對，完全免費本地運行。"),
                    icon = Icons.Outlined.Mic
                )
            }
        }
    }
}

@Composable
private fun EnhancedVoiceOnboardingStepContent(
    script: ScriptOutput,
    localRevision: Int,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val store = NaviSettingsStore.defaults
    val t = { key: String -> NaviI18n.text(key, script) }

    var voiceEnabled by remember(localRevision) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.VOICE_INPUT_ENABLED, false))
    }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val modelState by VoiceModelManager.shared.stateFlow.collectAsState()
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
    }

    LaunchedEffect(Unit) {
        VoiceModelManager.shared.refreshState()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        AnimatedHeroIcon(icon = Icons.Outlined.Mic)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = t("增強語音輸入"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = t("扗鍵盤上大面積指腹撳牢即可聽儂講上海閑話；講完自動二階段糾音上屏，藍字可就地改字。"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column {
                SettingsSwitchRow(
                    title = t("啟用增強語音輸入"),
                    checked = voiceEnabled,
                    onCheckedChange = { next ->
                        voiceEnabled = next
                        store.setBoolean(NaviSettingsKey.VOICE_INPUT_ENABLED, next)
                        onChanged()
                        if (next && !micGranted) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                VoiceModelDownloadRows(
                    script = script,
                    modelState = modelState
                )
            }
        }

        if (voiceEnabled && !micGranted) {
            OutlinedButton(
                onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                shape = CircleShape
            ) {
                Text(t("授權咪克風權限"))
            }
        }
    }
}

@Composable
private fun WhatsNewFeatureRow(
    title: String,
    detail: String,
    icon: ImageVector? = null,
    iconContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (iconContent != null) {
                iconContent()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun NaviBrandHeroView(
    script: ScriptOutput,
    appIcon: NaviAppIcon = NaviAppIcon.load(NaviSettingsStore.defaults),
    modifier: Modifier = Modifier
) {
    val displayName = NaviI18n.appDisplayName(script)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(id = AppIconManager.previewDrawableRes(appIcon)),
            contentDescription = displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(100.dp)
                .shadow(elevation = 6.dp, shape = RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
        )
        Text(
            text = displayName,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        NaviBrandQuoteCard(script = script)
    }
}

@Composable
private fun EnableKeyboardStepContent(
    script: ScriptOutput,
    outputScript: ScriptOutput,
    isImeEnabled: Boolean,
    onScriptSelect: (ScriptOutput) -> Unit
) {
    val context = LocalContext.current
    fun t(key: String) = NaviI18n.text(key, script)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        NaviBrandHeroView(
            script = script,
            modifier = Modifier.padding(top = 4.dp)
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = t("先揀字形偏好"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = ScriptOutput.entries
                options.forEachIndexed { idx, option ->
                    SegmentedButton(
                        selected = outputScript == option,
                        onClick = { onScriptSelect(option) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size)
                    ) {
                        Text(
                            text = option.title,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (isImeEnabled) 0.45f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StepRow(
                icon = Icons.Outlined.Settings,
                title = t("打開「設定」"),
                detail = t("系統設定 → 語言搭輸入法 → 螢幕鍵盤"),
                isCompleted = isImeEnabled,
                onClick = { openInputMethodSettings(context) }
            )
            StepRow(
                icon = Icons.Outlined.AddCircleOutline,
                title = t("加鍵盤"),
                detail = t("揀「${NaviI18n.appDisplayNameKey()}」"),
                isCompleted = isImeEnabled,
                onClick = { openInputMethodSettings(context) }
            )
        }

        if (isImeEnabled) {
            Row(
                modifier = Modifier.padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = t("Navi 鍵盤添加好哉"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Surface(
                onClick = { openInputMethodSettings(context) },
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = t("到設定裏向開啟"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RomanizationIntroStepContent(
    script: ScriptOutput,
    outputScript: ScriptOutput,
    hasPreviouslyUsedApp: Boolean,
    localRevision: Int,
    onChanged: () -> Unit,
    onOpenAccentSettings: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, script)

    LaunchedEffect(Unit) {
        OnboardingPreferences.prepare(store = store, hasPreviouslyUsedApp = hasPreviouslyUsedApp)
        onChanged()
    }

    var scheme by remember(localRevision) {
        mutableStateOf(RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME)))
    }
    var distinguishesTsiedoe by remember(localRevision) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, false))
    }
    var mandarinPinyin by remember(localRevision) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.MANDARIN_PINYIN, true))
    }
    val affricateShorthand = remember(localRevision) {
        store.getBoolean(NaviSettingsKey.AFFRICATE_SHORTHAND, false)
    }
    val checkedToneCoda = remember(localRevision) {
        CheckedToneCoda.load(store)
    }
    val accentOptions = remember(localRevision, scheme) {
        AccentOptions.load(store)
    }
    val effectiveAccent = AccentOptionPresentation.effectiveOptions(accentOptions, scheme)

    var schemeMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        AnimatedHeroIcon(icon = Icons.Outlined.Translate)

        Text(
            text = t("認得認得儂个拼音"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { schemeMenuExpanded = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("拼音方案"),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = scheme.title(script),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        DropdownMenu(
                            expanded = schemeMenuExpanded,
                            onDismissRequest = { schemeMenuExpanded = false }
                        ) {
                            for (option in RomanizationScheme.entries) {
                                DropdownMenuItem(
                                    text = { Text(option.title(script)) },
                                    trailingIcon = if (option == scheme) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                    } else null,
                                    onClick = {
                                        schemeMenuExpanded = false
                                        scheme = option
                                        store.setString(NaviSettingsKey.SCHEME, option.rawValue)
                                        onChanged()
                                    }
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !distinguishesTsiedoe
                            distinguishesTsiedoe = next
                            store.setBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, next)
                            onChanged()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("分尖團"),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = distinguishesTsiedoe,
                        onCheckedChange = {
                            distinguishesTsiedoe = it
                            store.setBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, it)
                            onChanged()
                        }
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAccentSettings)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("口音"),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = effectiveAccent.preset.title(script),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !mandarinPinyin
                            mandarinPinyin = next
                            store.setBoolean(NaviSettingsKey.MANDARIN_PINYIN, next)
                            onChanged()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("混打漢語拼音"),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = mandarinPinyin,
                        onCheckedChange = {
                            mandarinPinyin = it
                            store.setBoolean(NaviSettingsKey.MANDARIN_PINYIN, it)
                            onChanged()
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            for (paragraph in OnboardingRomanizationExample.paragraphs) {
                val grouped = remember(paragraph) { OnboardingWordGrouping.make(paragraph) }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (item in grouped) {
                        val reading = item.token.displayReading(
                            scheme = scheme,
                            distinguishesTsiedoe = distinguishesTsiedoe,
                            accent = effectiveAccent,
                            affricateShorthand = affricateShorthand,
                            checkedToneCoda = checkedToneCoda
                        )
                        OnboardingWordCard(
                            hanzi = item.token.text(outputScript),
                            reading = reading,
                            punctuation = item.punctuation
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingWordCard(
    hanzi: String,
    reading: String,
    punctuation: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Crossfade(
                    targetState = reading,
                    animationSpec = tween(180),
                    label = "ReadingCrossfade"
                ) { targetReading ->
                    Text(
                        text = targetReading.ifEmpty { " " },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Text(
                    text = hanzi,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
            if (punctuation.isNotEmpty()) {
                Text(
                    text = punctuation,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ModeSelectionStepContent(
    script: ScriptOutput,
    selectedMode: OnboardingTypingMode,
    onSelectMode: (OnboardingTypingMode) -> Unit
) {
    fun t(key: String) = NaviI18n.text(key, script)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        AnimatedHeroIcon(icon = Icons.Outlined.Keyboard)

        Text(
            text = t("揀儂平常辰光歡喜个打字模式"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            for (mode in OnboardingTypingMode.entries) {
                val isSelected = mode == selectedMode
                val cardShape = RoundedCornerShape(20.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { onSelectMode(mode) },
                    shape = cardShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val iconTint = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            if (mode == OnboardingTypingMode.WU_PINYIN) {
                                Icon(
                                    imageVector = Icons.Outlined.Translate,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                MandarinModeSwitchSymbol(
                                    tint = iconTint,
                                    semibold = true,
                                    modifier = Modifier.size(width = 24.dp, height = 18.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = t(mode.titleKey),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = t(mode.subtitleKey),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Icon(
                            imageVector = if (isSelected) {
                                Icons.Default.CheckCircle
                            } else {
                                Icons.Outlined.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = selectedMode == OnboardingTypingMode.MANDARIN_HAIPAI) {
            Text(
                text = t("上海閑話拼音默認設做「錢乃榮方案」（拼法搭漢語拼音接近，後首來好扗設定裏向改）。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun MandarinIntroStepContent(
    uiScript: ScriptOutput,
    outputScript: ScriptOutput,
    localRevision: Int,
    onChanged: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, uiScript)

    var showWuReading by remember(localRevision) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.MANDARIN_SHOW_WU_READING, true))
    }

    val heroScale = remember { Animatable(0.78f) }
    LaunchedEffect(Unit) {
        delay(160)
        heroScale.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 12.dp)
                .size(76.dp)
                .scale(heroScale.value)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            MandarinModeSwitchSymbol(
                tint = MaterialTheme.colorScheme.primary,
                semibold = true,
                modifier = Modifier.size(width = 36.dp, height = 26.dp)
            )
        }

        Text(
            text = t("漢語拼音 + 滬普詞彙"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !showWuReading
                            showWuReading = next
                            store.setBoolean(NaviSettingsKey.MANDARIN_SHOW_WU_READING, next)
                            onChanged()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("普通話候選顯示上海話讀音"),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = showWuReading,
                        onCheckedChange = {
                            showWuReading = it
                            store.setBoolean(NaviSettingsKey.MANDARIN_SHOW_WU_READING, it)
                            onChanged()
                        }
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = t("試試看撳工具列丄个"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            MandarinModeSwitchSymbol(
                tint = MaterialTheme.colorScheme.primary,
                semibold = true,
                modifier = Modifier.size(width = 20.dp, height = 14.5.dp)
            )
        }

        MandarinInteractiveDemoCard(
            uiScript = uiScript,
            outputScript = outputScript,
            showWuReading = showWuReading,
            localRevision = localRevision
        )

        Text(
            text = t("上海閑話拼音默認設做「錢乃榮方案」（拼法搭漢語拼音接近，後首來好扗設定裏向改）。"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

private data class MandarinDemoCandidate(
    val traditional: String,
    val simplified: String,
    val wuReading: String
)

private data class MandarinDemoScene(
    val composing: String,
    val candidates: List<MandarinDemoCandidate>
)

@Composable
private fun MandarinInteractiveDemoCard(
    uiScript: ScriptOutput,
    outputScript: ScriptOutput,
    showWuReading: Boolean,
    localRevision: Int
) {
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, uiScript)

    val scheme = remember(localRevision) {
        RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME))
    }
    val accent = remember(localRevision, scheme) {
        AccentOptionPresentation.effectiveOptions(AccentOptions.load(store), scheme)
    }
    val affricateShorthand = remember(localRevision) {
        store.getBoolean(NaviSettingsKey.AFFRICATE_SHORTHAND, false)
    }
    val checkedToneCoda = remember(localRevision) {
        CheckedToneCoda.load(store)
    }

    var isMandarin by remember { mutableStateOf(true) }
    var hasToggledOnce by remember { mutableStateOf(false) }
    var sceneIndex by remember { mutableIntStateOf(0) }
    var spaceFlashLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1750)
            sceneIndex = (sceneIndex + 1) % 3
        }
    }

    LaunchedEffect(spaceFlashLabel) {
        if (spaceFlashLabel != null) {
            delay(850)
            spaceFlashLabel = null
        }
    }

    val mandarinScenes = remember {
        listOf(
            MandarinDemoScene(
                composing = "xihuan",
                candidates = listOf(
                    MandarinDemoCandidate("歡喜", "欢喜", "huoe shi"),
                    MandarinDemoCandidate("喜歡", "喜欢", "shi huoe"),
                    MandarinDemoCandidate("欣喜", "欣喜", "sin shi")
                )
            ),
            MandarinDemoScene(
                composing = "chifan",
                candidates = listOf(
                    MandarinDemoCandidate("喫飯", "吃饭", "chiq vae"),
                    MandarinDemoCandidate("吃飯", "吃饭", "chiq vae"),
                    MandarinDemoCandidate("用飯", "用饭", "yon vae")
                )
            ),
            MandarinDemoScene(
                composing = "shenme",
                candidates = listOf(
                    MandarinDemoCandidate("啥物事", "啥物事", "sa meq zy"),
                    MandarinDemoCandidate("什麼", "什么", "zaeq me"),
                    MandarinDemoCandidate("啥個", "啥个", "sa gheq")
                )
            )
        )
    }
    val wuScenes = remember {
        listOf(
            MandarinDemoScene(
                composing = "huoeshi",
                candidates = listOf(
                    MandarinDemoCandidate("歡喜", "欢喜", "huoe shi"),
                    MandarinDemoCandidate("會事", "会事", "we zy")
                )
            ),
            MandarinDemoScene(
                composing = "chiqvae",
                candidates = listOf(
                    MandarinDemoCandidate("喫飯", "吃饭", "chiq vae"),
                    MandarinDemoCandidate("切飯", "切饭", "tshiq vae")
                )
            ),
            MandarinDemoScene(
                composing = "nonhau",
                candidates = listOf(
                    MandarinDemoCandidate("儂好", "侬好", "non hau"),
                    MandarinDemoCandidate("濃好", "浓好", "non hau")
                )
            )
        )
    }

    val currentScene = if (isMandarin) mandarinScenes[sceneIndex] else wuScenes[sceneIndex]
    val pulseTransition = rememberInfiniteTransition(label = "MandarinTogglePulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "MandarinTogglePulseScale"
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "MandarinTogglePulseAlpha"
    )

    fun toggleDemoMode() {
        val next = !isMandarin
        isMandarin = next
        hasToggledOnce = true
        sceneIndex = 0
        spaceFlashLabel = t(if (next) "普通話" else "上海閑話")
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = currentScene.composing,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Box(contentAlignment = Alignment.Center) {
                    if (!hasToggledOnce) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .scale(pulseScale)
                                .alpha(pulseAlpha)
                                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        )
                    }
                    Surface(
                        onClick = ::toggleDemoMode,
                        shape = CircleShape,
                        color = if (isMandarin) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MandarinModeSwitchSymbol(
                                tint = if (isMandarin) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                semibold = true,
                                modifier = Modifier.size(width = 21.dp, height = 15.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                currentScene.candidates.forEachIndexed { idx, candidate ->
                    val wordText = if (outputScript == ScriptOutput.TRADITIONAL) {
                        candidate.traditional
                    } else {
                        candidate.simplified
                    }
                    val convertedReading = remember(
                        candidate.wuReading,
                        scheme,
                        accent,
                        affricateShorthand,
                        checkedToneCoda
                    ) {
                        OnboardingRomanizationExample.Token(
                            traditional = candidate.traditional,
                            simplified = candidate.simplified,
                            reading = candidate.wuReading
                        ).displayReading(
                            scheme = scheme,
                            distinguishesTsiedoe = false,
                            accent = accent,
                            affricateShorthand = affricateShorthand,
                            checkedToneCoda = checkedToneCoda
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (idx == 0) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = wordText,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (idx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (!isMandarin || showWuReading) {
                                Text(
                                    text = convertedReading,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                onClick = ::toggleDemoMode,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Crossfade(
                        targetState = spaceFlashLabel ?: t(if (isMandarin) "普通話" else "上海閑話"),
                        label = "DemoSpaceLabel"
                    ) { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (spaceFlashLabel != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingDoneStepContent(
    script: ScriptOutput,
    isImeEnabled: Boolean,
    isImeSelected: Boolean
) {
    val context = LocalContext.current
    fun t(key: String) = NaviI18n.text(key, script)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AnimatedHeroIcon(icon = Icons.Default.CheckCircle)
            Text(
                text = t("好哉"),
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        val appNameKey = NaviI18n.appDisplayNameKey()
        val switchDetail = buildAnnotatedString {
            append(t("撳牢隨便啥个輸入框 "))
            appendInlineContent("globe", "globe")
            append(t(" 揀 $appNameKey"))
        }
        val inlineGlobe = mapOf(
            "globe" to InlineTextContent(
                Placeholder(
                    width = 16.sp,
                    height = 16.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxSize()
                )
            }
        )

        StepRow(
            icon = Icons.Outlined.Language,
            title = t("轉到 $appNameKey"),
            detailContent = {
                Text(
                    text = switchDetail,
                    inlineContent = inlineGlobe,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            isCompleted = isImeEnabled && isImeSelected,
            onClick = {
                if (isImeEnabled) showInputMethodPicker(context) else openInputMethodSettings(context)
            }
        )

        val switchModeDetail = buildAnnotatedString {
            append(t("儂好撳"))
            append(" ")
            appendInlineContent("mandarinSwitch", "mandarinSwitch")
            append(" ")
            append(t("進入普通話輸入模式，撳"))
            append(" ")
            appendInlineContent("dictionary", "dictionary")
            append(" ")
            append(t("來看完整个上海閑話發音。"))
        }
        val inlineModeIcons = mapOf(
            "mandarinSwitch" to InlineTextContent(
                Placeholder(
                    width = 18.sp,
                    height = 14.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    MandarinModeSwitchSymbol(
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            "dictionary" to InlineTextContent(
                Placeholder(
                    width = 16.sp,
                    height = 16.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.LibraryBooks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxSize()
                )
            }
        )

        StepRow(
            icon = Icons.Outlined.Translate,
            iconContent = {
                MandarinModeSwitchSymbol(
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    semibold = true,
                    modifier = Modifier.size(width = 21.dp, height = 15.dp)
                )
            },
            title = t("隨時切換上海閑話搭普通話"),
            detailContent = {
                Text(
                    text = switchModeDetail,
                    inlineContent = inlineModeIcons,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        )
    }
}

@Composable
private fun AnimatedHeroIcon(icon: ImageVector) {
    val scale = remember { Animatable(0.78f) }
    LaunchedEffect(icon) {
        delay(160)
        scale.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    Box(
        modifier = Modifier
            .padding(top = 12.dp)
            .size(76.dp)
            .scale(scale.value)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(36.dp)
        )
    }
}

@Composable
fun NaviBrandQuoteCard(script: ScriptOutput) {
    fun t(key: String) = NaviI18n.text(key, script)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = t("「Navi」從希伯來閑話來，伊隻詞是「先知」个意思。"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "\u202Bכִּכְתָבָהּ וְכִלְשׁוֹנָהּ\u200F...\u200F מְדַבֵּר כִּלְשׁוֹן עַמּוֹ\u202C",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = t("照各人自家个文字，講各人自家屋裏向个閑話。"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = t("以斯帖記1:22 / 8:9"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun StepRow(
    icon: ImageVector,
    title: String,
    detail: String = "",
    detailContent: (@Composable () -> Unit)? = null,
    iconContent: (@Composable () -> Unit)? = null,
    isCompleted: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = shape
            )
            .let { mod ->
                if (onClick != null) mod.clickable(onClick = onClick) else mod
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (iconContent != null && !isCompleted) {
                iconContent()
            } else {
                Icon(
                    imageVector = if (isCompleted) Icons.Default.Check else icon,
                    contentDescription = null,
                    tint = if (isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (detailContent != null) {
                detailContent()
            } else {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun checkImeEnabled(context: Context): Boolean {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
    return imm.enabledInputMethodList.any { it.packageName == context.packageName }
}

private fun checkImeSelected(context: Context): Boolean {
    return try {
        val currentIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: return false
        currentIme.startsWith("${context.packageName}/")
    } catch (_: Throwable) {
        false
    }
}

private fun openInputMethodSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Throwable) {
    }
}

private fun showInputMethodPicker(context: Context) {
    try {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    } catch (_: Throwable) {
    }
}
