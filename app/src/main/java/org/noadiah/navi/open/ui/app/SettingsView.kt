package org.noadiah.navi.open.ui.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.BuildConfig
import org.noadiah.navi.open.core.AccentOptionPresentation
import org.noadiah.navi.open.core.AccentOptions
import org.noadiah.navi.open.core.AccentPreset
import org.noadiah.navi.open.core.CheckedToneCoda
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.ClipboardItem
import org.noadiah.navi.open.core.DomainPackManager
import org.noadiah.navi.open.core.EngineOptions
import org.noadiah.navi.open.core.FunctionWordGroup
import org.noadiah.navi.open.core.KeyboardSkinPreferences
import org.noadiah.navi.open.core.LetterLayout
import org.noadiah.navi.open.core.LexiconDomain
import org.noadiah.navi.open.core.NasalShorthandPolicy
import org.noadiah.navi.open.core.NaviAppIcon
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviLexiconEngine
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.OrthographyPreset
import org.noadiah.navi.open.core.OrthographyVariantOrdering
import org.noadiah.navi.open.core.RomanizationScheme
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.UserMemoryStore
import org.noadiah.navi.open.core.Wugniu
import org.noadiah.navi.open.data.AppIconManager
import org.noadiah.navi.open.data.NaviBackupAgent
import org.noadiah.navi.open.data.NaviRepository
import org.noadiah.navi.open.ui.keyboard.AndroidHapticKeyFeedback
import org.noadiah.navi.open.ui.keyboard.MandarinModeSwitchSymbol
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsSubPage(val depth: Int) {
    MAIN(0),
    TYPING_METHOD(1),
    ACCENT(1),
    SKINS(1),
    ORTHOGRAPHY(1),
    DOMAINS(1),
    MEMORY(1),
    LEARNED_WORDS(2),
    CLIPBOARD(1),
    PHONETIC_REFERENCE(1),
    APP_ICON(1),
    TRYOUT(1),
    ABOUT(1)
}

@Composable
fun SettingsView(
    script: ScriptOutput,
    outputScript: ScriptOutput = script,
    settingsRevision: Int = 0,
    onScriptChange: (ScriptOutput) -> Unit,
    onRestartOnboarding: () -> Unit = {},
    onSettingsChanged: () -> Unit = {}
) {
    var page by remember { mutableStateOf(SettingsSubPage.MAIN) }

    BackHandler(enabled = page != SettingsSubPage.MAIN) {
        page = when (page) {
            SettingsSubPage.LEARNED_WORDS -> SettingsSubPage.MEMORY
            else -> SettingsSubPage.MAIN
        }
    }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val isForward = targetState.depth >= initialState.depth
            if (isForward) {
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> fullWidth / 4 }
                ) + fadeIn(animationSpec = tween(durationMillis = 220))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> -fullWidth / 6 }
                    ) + fadeOut(animationSpec = tween(durationMillis = 140)))
            } else {
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> -fullWidth / 6 }
                ) + fadeIn(animationSpec = tween(durationMillis = 220))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> fullWidth / 4 }
                    ) + fadeOut(animationSpec = tween(durationMillis = 140)))
            }
        },
        label = "SettingsSubPageTransition"
    ) { targetPage ->
        when (targetPage) {
            SettingsSubPage.MAIN -> MainSettingsPage(
                script = script,
                settingsRevision = settingsRevision,
                onScriptChange = {
                    onScriptChange(it)
                    onSettingsChanged()
                },
                onRestartOnboarding = onRestartOnboarding,
                onNavigate = { page = it },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.TYPING_METHOD -> TypingMethodSettingsPage(
                script = script,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.ACCENT -> AccentSettingsScreen(
                script = script,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.SKINS -> KeyboardSkinGalleryView(
                script = script,
                outputScript = outputScript,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.ORTHOGRAPHY -> FunctionWordPreferencesPage(
                script = script,
                outputScript = outputScript,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.DOMAINS -> DomainLexiconsPage(
                script = script,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.MEMORY -> TypingMemorySettingsPage(
                script = script,
                onBack = { page = SettingsSubPage.MAIN },
                onOpenLearnedWords = { page = SettingsSubPage.LEARNED_WORDS },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.LEARNED_WORDS -> LearnedWordsListPage(
                script = script,
                onBack = { page = SettingsSubPage.MEMORY },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.CLIPBOARD -> ClipboardManagementPage(
                script = script,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.PHONETIC_REFERENCE -> PhoneticReferenceScreen(
                script = script,
                settingsRevision = settingsRevision,
                onBack = { page = SettingsSubPage.MAIN }
            )
            SettingsSubPage.APP_ICON -> AppIconSettingsPage(
                script = script,
                onBack = { page = SettingsSubPage.MAIN },
                onSettingsChanged = onSettingsChanged
            )
            SettingsSubPage.TRYOUT -> TryoutView(
                script = script,
                settingsRevision = settingsRevision,
                onBack = { page = SettingsSubPage.MAIN }
            )
            SettingsSubPage.ABOUT -> AboutInfoPage(
                script = script,
                onBack = { page = SettingsSubPage.MAIN }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainSettingsPage(
    script: ScriptOutput,
    settingsRevision: Int,
    onScriptChange: (ScriptOutput) -> Unit,
    onRestartOnboarding: () -> Unit,
    onNavigate: (SettingsSubPage) -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val store = NaviSettingsStore.defaults
    val hapticFeedback = remember { AndroidHapticKeyFeedback(context) }
    fun t(key: String) = NaviI18n.text(key, script)

    var localTick by remember { mutableIntStateOf(0) }
    val combinedTick = settingsRevision + localTick

    var scheme by remember(combinedTick) {
        mutableStateOf(RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME)))
    }
    var mandarinPinyin by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.MANDARIN_PINYIN, true))
    }
    var mandarinShowWuReading by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.MANDARIN_SHOW_WU_READING, false))
    }
    var inlinePreedit by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.INLINE_PREEDIT, true))
    }
    var longPressReturnForNewline by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.LONG_PRESS_RETURN_FOR_NEWLINE, false))
    }
    var toneKeyEnabled by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.TONE_KEY_ENABLED, false))
    }
    var strictToneInput by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.STRICT_TONE_INPUT, false))
    }
    var enhancedTypoCorrection by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.ENHANCED_TYPO_CORRECTION, true))
    }
    var keyCallouts by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.KEY_CALLOUTS, false))
    }
    var letterLayout by remember(combinedTick) {
        mutableStateOf(LetterLayout.fromRawValue(store.getString(NaviSettingsKey.LETTER_LAYOUT)))
    }
    var haptics by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.HAPTICS, true))
    }
    var hapticIntensity by remember(combinedTick) {
        mutableDoubleStateOf(store.getDouble(NaviSettingsKey.HAPTIC_INTENSITY, 0.50))
    }
    var keySound by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.KEY_SOUND, true))
    }
    var distinguishesTsiedoe by remember(combinedTick) {
        mutableStateOf(store.getBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, false))
    }

    val activeSkin = remember(combinedTick) { KeyboardSkinPreferences.activeSkin(store) }
    val activeAppIcon = remember(combinedTick) { AppIconManager.syncFromSystem(context, store) }

    val currentAccentPreset = remember(combinedTick, scheme) {
        AccentOptionPresentation.effectiveOptions(AccentOptions.load(store), scheme).preset
    }
    val groups = remember { NaviRepository.loadFunctionWordGroups(context) }
    val orthographyPreset = remember(combinedTick, groups) {
        OrthographyPreset.resolve(groups, store)
    }
    val enabledDomains = remember(combinedTick) { LexiconDomain.loadEnabled(store) }
    val domainSummary = if (enabledDomains.isEmpty()) {
        t("嘸沒開啟")
    } else {
        LexiconDomain.entries.filter { enabledDomains.contains(it) }.joinToString("、") { it.title(script) }
    }

    var memoryStats by remember { mutableStateOf(NaviRepository.peekMemoryStats()) }
    LaunchedEffect(combinedTick) {
        memoryStats = withContext(Dispatchers.IO) {
            val mem = NaviRepository.sharedMemoryStore(context)
            mem.flush()
            mem.stats()
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    val mem = NaviRepository.sharedMemoryStore(context)
                    mem.flush()
                    val latest = mem.stats()
                    withContext(Dispatchers.Main) {
                        memoryStats = latest
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val memorySummary = if (memoryStats.wordCount == 0 && memoryStats.bigramCount == 0) {
        t("暫時嘸沒記錄")
    } else {
        val unit = if (script == ScriptOutput.SIMPLIFIED) "词" else "詞"
        "${memoryStats.wordCount} $unit"
    }

    val clipboardSummary = remember(combinedTick, script) {
        val clipStore = ClipboardHistoryStore.shared
        clipStore.reload()
        val pinnedCount = clipStore.pinnedItems.size
        val totalCount = (clipStore.pinnedItems.map { it.text }.toSet() + clipStore.items.map { it.text }).size
        if (totalCount == 0) {
            t("暫時嘸沒記錄")
        } else {
            val itemUnit = if (script == ScriptOutput.SIMPLIFIED) "条" else "條"
            "${t("鉚牢")}$pinnedCount$itemUnit，${t("亨不冷打")}$totalCount$itemUnit"
        }
    }

    val inputFooterText = buildList {
        if (toneKeyEnabled) {
            add(t("儂好撳「´」來指定陰平調个字。"))
            add(t("開啓聲調撳鈕之後，弗好再用 mh- / nh- / lh- 打次濁轉清个字，假使要指定，儂需要撳聲調撳鈕。"))
        }
        if (enhancedTypoCorrection) {
            add(t("增強糾錯開啓个辰光會得動態調整鍵盤響應。"))
        }
    }.joinToString("\n")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = t("設定"),
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // 0. 品牌引言與引導／參考表入口
                SettingsSection {
                    Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                        NaviBrandHeroView(script = script, appIcon = activeAppIcon)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsNavRow(
                        title = t("引導頁重新來過"),
                        value = "",
                        onClick = onRestartOnboarding
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsNavRow(
                        title = t("看拼音"),
                        value = "",
                        onClick = { onNavigate(SettingsSubPage.PHONETIC_REFERENCE) }
                    )
                }

                // 2. 輸入設定
                SettingsSection(
                    header = t("輸入"),
                    footer = inputFooterText.ifEmpty { null }
                ) {
                    SettingsDropdownRow(
                        title = t("拼音方案"),
                        selectedText = scheme.title(script),
                        options = RomanizationScheme.entries,
                        optionLabel = { it.title(script) },
                        onSelect = {
                            scheme = it
                            store.setString(NaviSettingsKey.SCHEME, it.rawValue)
                            val normalizedCoda = CheckedToneCoda.load(store).normalizedSelection(it)
                            store.setString(NaviSettingsKey.CHECKED_TONE_CODA, normalizedCoda.rawValue)
                            localTick += 1
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsNavRow(
                        title = t("打法"),
                        value = "",
                        onClick = { onNavigate(SettingsSubPage.TYPING_METHOD) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("分尖團"),
                        checked = distinguishesTsiedoe,
                        onCheckedChange = {
                            distinguishesTsiedoe = it
                            store.setBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, it)
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsNavRow(
                        title = t("口音"),
                        value = currentAccentPreset.title(script),
                        onClick = { onNavigate(SettingsSubPage.ACCENT) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsDropdownRow(
                        title = t("鍵盤佈局"),
                        selectedText = letterLayout.title,
                        options = LetterLayout.entries,
                        optionLabel = { it.title },
                        onSelect = {
                            letterLayout = it
                            store.setString(NaviSettingsKey.LETTER_LAYOUT, it.rawValue)
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("在輸入框裏向顯示拼音"),
                        checked = inlinePreedit,
                        onCheckedChange = {
                            inlinePreedit = it
                            store.setBoolean(NaviSettingsKey.INLINE_PREEDIT, it)
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("撳牢 Enter 強制換行"),
                        checked = longPressReturnForNewline,
                        onCheckedChange = {
                            longPressReturnForNewline = it
                            store.setBoolean(NaviSettingsKey.LONG_PRESS_RETURN_FOR_NEWLINE, it)
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("聲調撳鈕"),
                        checked = toneKeyEnabled,
                        onCheckedChange = {
                            toneKeyEnabled = it
                            store.setBoolean(NaviSettingsKey.TONE_KEY_ENABLED, it)
                            onSettingsChanged()
                        }
                    )
                    if (toneKeyEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SettingsSwitchRow(
                            title = t("強制打聲調"),
                            checked = strictToneInput,
                            onCheckedChange = {
                                strictToneInput = it
                                store.setBoolean(NaviSettingsKey.STRICT_TONE_INPUT, it)
                                onSettingsChanged()
                            }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("增強糾錯"),
                        checked = enhancedTypoCorrection,
                        onCheckedChange = {
                            enhancedTypoCorrection = it
                            store.setBoolean(NaviSettingsKey.ENHANCED_TYPO_CORRECTION, it)
                            onSettingsChanged()
                        }
                    )
                }

                // 3. 樣式
                SettingsSection(header = t("樣式")) {
                    SettingsNavRow(
                        title = t("鍵盤皮膚"),
                        value = activeSkin.title(script),
                        onClick = { onNavigate(SettingsSubPage.SKINS) }
                    )
                }

                // 4. 普通話（附 beta 標記、上海話讀音標註開關與雙圖示用法註腳）
                SettingsSection(
                    headerContent = {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = t("普通話"),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "beta",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .background(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        shape = CircleShape
                                    )
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    },
                    footerContent = {
                        val footerColor = MaterialTheme.colorScheme.onSurfaceVariant
                        val annotatedFooter = buildAnnotatedString {
                            append(t("儂好撳"))
                            append(" ")
                            appendInlineContent("modeIcon", "[mode]")
                            append(" ")
                            append(t("進入普通話輸入模式，撳"))
                            append(" ")
                            appendInlineContent("dictIcon", "[dict]")
                            append(" ")
                            append(t("來看完整个上海閑話發音。"))
                        }
                        val inlineMap = mapOf(
                            "modeIcon" to InlineTextContent(
                                Placeholder(
                                    width = 14.sp,
                                    height = 14.sp,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                                )
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    MandarinModeSwitchSymbol(tint = footerColor, modifier = Modifier.size(13.5.dp))
                                }
                            },
                            "dictIcon" to InlineTextContent(
                                Placeholder(
                                    width = 14.sp,
                                    height = 14.sp,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                                )
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.LibraryBooks,
                                        contentDescription = null,
                                        tint = footerColor,
                                        modifier = Modifier.size(13.5.dp)
                                    )
                                }
                            }
                        )
                        Text(
                            text = annotatedFooter,
                            inlineContent = inlineMap,
                            style = MaterialTheme.typography.bodySmall,
                            color = footerColor,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                ) {
                    SettingsSwitchRow(
                        title = t("混打漢語拼音"),
                        checked = mandarinPinyin,
                        onCheckedChange = {
                            mandarinPinyin = it
                            store.setBoolean(NaviSettingsKey.MANDARIN_PINYIN, it)
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSwitchRow(
                        title = t("普通話候選顯示上海話讀音"),
                        checked = mandarinShowWuReading,
                        onCheckedChange = {
                            mandarinShowWuReading = it
                            store.setBoolean(NaviSettingsKey.MANDARIN_SHOW_WU_READING, it)
                            onSettingsChanged()
                        }
                    )
                }

                // 5. 用字搭記憶
                SettingsSection(
                    header = t("用字搭記憶"),
                    footer = t("打字記憶會記牢儂揀過个詞搭自組詞。")
                ) {
                    SettingsNavRow(
                        title = t("正字法"),
                        value = orthographyPreset.title(script),
                        onClick = { onNavigate(SettingsSubPage.ORTHOGRAPHY) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsNavRow(
                        title = t("專業領域詞庫"),
                        value = domainSummary,
                        onClick = { onNavigate(SettingsSubPage.DOMAINS) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsNavRow(
                        title = t("打字記憶"),
                        value = memorySummary,
                        onClick = { onNavigate(SettingsSubPage.MEMORY) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsNavRow(
                        title = t("管理剪貼簿"),
                        value = clipboardSummary,
                        onClick = { onNavigate(SettingsSubPage.CLIPBOARD) }
                    )
                }

                // 6. 回饋
                SettingsSection(header = t("回饋")) {
                    SettingsSwitchRow(
                        title = t("按鍵放大氣泡"),
                        checked = keyCallouts,
                        onCheckedChange = {
                            keyCallouts = it
                            store.setBoolean(NaviSettingsKey.KEY_CALLOUTS, it)
                            onSettingsChanged()
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("觸覺回饋"),
                        checked = haptics,
                        onCheckedChange = {
                            haptics = it
                            store.setBoolean(NaviSettingsKey.HAPTICS, it)
                            hapticFeedback.reloadSettings()
                            onSettingsChanged()
                        }
                    )
                    if (haptics) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Vibration,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Slider(
                                value = hapticIntensity.toFloat(),
                                onValueChange = { newVal ->
                                    hapticIntensity = newVal.toDouble()
                                    store.setDouble(NaviSettingsKey.HAPTIC_INTENSITY, hapticIntensity)
                                    hapticFeedback.triggerHaptic(hapticIntensity)
                                    onSettingsChanged()
                                },
                                valueRange = 0f..1f,
                                steps = 3,
                                track = { sliderState ->
                                    SliderDefaults.Track(
                                        sliderState = sliderState,
                                        drawStopIndicator = null,
                                        thumbTrackGapSize = 0.dp
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsSwitchRow(
                        title = t("按鍵聲"),
                        checked = keySound,
                        onCheckedChange = {
                            keySound = it
                            store.setBoolean(NaviSettingsKey.KEY_SOUND, it)
                            hapticFeedback.reloadSettings()
                            onSettingsChanged()
                        }
                    )
                }

                // 7. App（介面字形、圖標、試打、搭界信息）
                SettingsSection(header = "App") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = t("介面字形"),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        SingleChoiceSegmentedButtonRow {
                            val scripts = ScriptOutput.entries
                            scripts.forEachIndexed { index, s ->
                                SegmentedButton(
                                    selected = script == s,
                                    onClick = {
                                        NaviI18n.setAppScript(s, store)
                                        onScriptChange(s)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = scripts.size
                                    )
                                ) {
                                    Text(
                                        text = s.title,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsNavRow(
                        title = t("圖標"),
                        value = activeAppIcon.title(script),
                        onClick = { onNavigate(SettingsSubPage.APP_ICON) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsNavRow(
                        title = t("試打"),
                        value = "",
                        onClick = { onNavigate(SettingsSubPage.TRYOUT) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsNavRow(
                        title = t("搭界信息"),
                        value = BuildConfig.VERSION_NAME,
                        onClick = { onNavigate(SettingsSubPage.ABOUT) }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * 「打法」二級選單（對齊 iOS Build 24 §2.5）：
 * - 入聲韻尾自選（跟牢方案 ／ -q ／ -h ／ -k）
 * - 鼻介音簡打（預設開，與鼻音省略嚴格互斥鎖定）
 * - 鼻音省略（學堂／協會顯示，與鼻介音簡打互斥鎖定）
 * - 擦音簡打（學堂／協會顯示）或錢拼容錯（`ou-au`、`sh-z`、`fh-v`）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypingMethodSettingsPage(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, script)

    val scheme = remember { RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME)) }
    val codaOptions = remember(scheme) { CheckedToneCoda.availableOptions(scheme) }
    var checkedToneCoda by remember(scheme) {
        mutableStateOf(CheckedToneCoda.load(store).normalizedSelection(scheme))
    }

    var storedNasalMedial by remember {
        mutableStateOf(store.getBoolean(NaviSettingsKey.NASAL_MEDIAL_SHORTHAND, true))
    }
    var storedPalatalNasal by remember {
        mutableStateOf(store.getBoolean(NaviSettingsKey.PALATAL_NASAL_SHORTHAND, false))
    }
    val nasalState = NasalShorthandPolicy.effectiveState(
        scheme = scheme,
        storedNasalMedial = storedNasalMedial,
        storedPalatalNasal = storedPalatalNasal
    )

    var affricateShorthand by remember {
        mutableStateOf(store.getBoolean(NaviSettingsKey.AFFRICATE_SHORTHAND, false))
    }
    var accent by remember { mutableStateOf(AccentOptions.load(store)) }

    val nasalMedialFooter = if (nasalState.nasalMedial) {
        when (scheme) {
            RomanizationScheme.WUGNIU -> t("鼻介音簡打：gn- 後頭好省脫介音 -i-，全拼照樣好打（譬如 娘 gnan、元 gnoe、女 gnu）。")
            RomanizationScheme.YAHWE -> t("鼻介音簡打：ny- 後頭好省脫介音 -i-，全拼照樣好打（譬如 娘 nyan、元 nyoe、女 nyu）。")
            RomanizationScheme.QIAN_NAIRONG -> t("鼻介音簡打：nyuoe 好省脫介音 -u-，全拼照樣好打（譬如 元 nyoe、軟 nyoe）。")
        }
    } else null

    val palatalNasalFooter = if (scheme != RomanizationScheme.QIAN_NAIRONG && nasalState.palatalNasal) {
        if (scheme == RomanizationScheme.YAHWE) {
            t("鼻音省略：nyi- 好簡打做 ni-（譬如 人 nin、娘 nian、女 niu），開啟後 ny 照普通字母分詞。")
        } else {
            t("鼻音省略：gni- 好簡打做 ni-（譬如 人 nin、娘 nian、女 niu），開啟後 gn 照普通字母分詞。")
        }
    } else null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("打法"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SettingsSection(
                    footer = t("自家揀入聲韻尾後，打字搭拼音顯示儕會得改成功儂歡喜个。")
                ) {
                    SettingsDropdownRow(
                        title = t("入聲韻尾"),
                        selectedText = checkedToneCoda.title(script),
                        options = codaOptions,
                        optionLabel = { it.title(script) },
                        onSelect = {
                            checkedToneCoda = it
                            store.setString(NaviSettingsKey.CHECKED_TONE_CODA, it.rawValue)
                            onSettingsChanged()
                        }
                    )
                }

                if (scheme != RomanizationScheme.QIAN_NAIRONG) {
                    SettingsSection(
                        footer = if (affricateShorthand) {
                            t("擦音簡打：ts / tsh / zh 用 tz / ts / z 打（譬如 早 tzau、草 tsau、尋 zin）。")
                        } else null
                    ) {
                        SettingsSwitchRow(
                            title = t("擦音簡打"),
                            checked = affricateShorthand,
                            onCheckedChange = {
                                affricateShorthand = it
                                store.setBoolean(NaviSettingsKey.AFFRICATE_SHORTHAND, it)
                                onSettingsChanged()
                            }
                        )
                    }
                } else {
                    SettingsSection(header = t("錢拼容錯")) {
                        SettingsSwitchRow(
                            title = t("ou 搭 au 容錯"),
                            checked = accent.qianOuAu,
                            onCheckedChange = {
                                accent = accent.copy(qianOuAu = it)
                                store.setBoolean(NaviSettingsKey.QIAN_OU_AU, it)
                                onSettingsChanged()
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SettingsSwitchRow(
                            title = t("sh 搭 z 容錯"),
                            checked = accent.qianShZ,
                            onCheckedChange = {
                                accent = accent.copy(qianShZ = it)
                                store.setBoolean(NaviSettingsKey.QIAN_SH_Z, it)
                                onSettingsChanged()
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SettingsSwitchRow(
                            title = t("fh 搭 v 容錯"),
                            checked = accent.qianVFh,
                            onCheckedChange = {
                                accent = accent.copy(qianVFh = it)
                                store.setBoolean(NaviSettingsKey.QIAN_V_FH, it)
                                onSettingsChanged()
                            }
                        )
                    }
                }

                SettingsSection(footer = nasalMedialFooter) {
                    SettingsSwitchRow(
                        title = t("鼻介音簡打"),
                        checked = nasalState.nasalMedial,
                        enabled = !nasalState.isNasalMedialLocked,
                        onCheckedChange = { next ->
                            val updated = NasalShorthandPolicy.settingNasalMedial(
                                next,
                                scheme = scheme,
                                storedPalatalNasal = storedPalatalNasal
                            )
                            storedNasalMedial = updated.nasalMedial
                            storedPalatalNasal = updated.palatalNasal
                            store.setBoolean(NaviSettingsKey.NASAL_MEDIAL_SHORTHAND, updated.nasalMedial)
                            store.setBoolean(NaviSettingsKey.PALATAL_NASAL_SHORTHAND, updated.palatalNasal)
                            onSettingsChanged()
                        }
                    )
                }

                if (scheme != RomanizationScheme.QIAN_NAIRONG) {
                    SettingsSection(footer = palatalNasalFooter) {
                        SettingsSwitchRow(
                            title = t("鼻音省略"),
                            checked = nasalState.palatalNasal,
                            enabled = !nasalState.isPalatalNasalLocked,
                            onCheckedChange = { next ->
                                val updated = NasalShorthandPolicy.settingPalatalNasal(
                                    next,
                                    scheme = scheme,
                                    storedNasalMedial = storedNasalMedial
                                )
                                storedNasalMedial = updated.nasalMedial
                                storedPalatalNasal = updated.palatalNasal
                                store.setBoolean(NaviSettingsKey.NASAL_MEDIAL_SHORTHAND, updated.nasalMedial)
                                store.setBoolean(NaviSettingsKey.PALATAL_NASAL_SHORTHAND, updated.palatalNasal)
                                onSettingsChanged()
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppIconSettingsPage(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val store = NaviSettingsStore.defaults
    val hapticFeedback = remember { AndroidHapticKeyFeedback(context) }
    fun t(key: String) = NaviI18n.text(key, script)

    var selectedIcon by remember {
        mutableStateOf(AppIconManager.syncFromSystem(context, store))
    }

    LaunchedEffect(Unit) {
        selectedIcon = AppIconManager.syncFromSystem(context, store)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("圖標"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SettingsSection {
                    NaviAppIcon.entries.forEachIndexed { idx, icon ->
                        val isSelected = selectedIcon == icon
                        val previewShape = RoundedCornerShape(13.5.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    hapticFeedback.uiTap()
                                    if (selectedIcon != icon) {
                                        selectedIcon = icon
                                        AppIconManager.apply(context, icon, store)
                                        onSettingsChanged()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Image(
                                painter = painterResource(id = AppIconManager.previewDrawableRes(icon)),
                                contentDescription = icon.title(script),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .shadow(elevation = 3.dp, shape = previewShape)
                                    .clip(previewShape)
                                    .border(
                                        width = 0.6.dp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                                        shape = previewShape
                                    )
                            )
                            Text(
                                text = icon.title(script),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (idx < NaviAppIcon.entries.size - 1) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * 正字法（虛詞寫法偏好）二級選單（支援「通用吳語 / 上海話大詞典 / 傳教士」三套預設與共用字聚類排序）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FunctionWordPreferencesPage(
    script: ScriptOutput,
    outputScript: ScriptOutput = script,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, script)

    val groups = remember { NaviRepository.loadFunctionWordGroups(context) }
    val categories = remember(groups) {
        val order = mutableListOf<String>()
        val byCategory = mutableMapOf<String, MutableList<FunctionWordGroup>>()
        for (g in groups) {
            if (!byCategory.containsKey(g.category)) order.add(g.category)
            byCategory.getOrPut(g.category) { mutableListOf() }.add(g)
        }
        order.map { it to byCategory[it]!! }
    }

    var presetVersion by remember { mutableIntStateOf(0) }
    val currentPreset = remember(groups, presetVersion) { OrthographyPreset.resolve(groups, store) }

    val scheme = RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME))
    val distinguishesTsiedoe = store.getBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, false)
    val checkedToneCoda = CheckedToneCoda.load(store)
    val accent = AccentOptionPresentation.effectiveOptions(AccentOptions.load(store), scheme)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("正字法"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SettingsSection(header = t("正字法預設")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val presets = if (currentPreset == OrthographyPreset.CUSTOM) {
                                OrthographyPreset.selectable + OrthographyPreset.CUSTOM
                            } else {
                                OrthographyPreset.selectable
                            }
                            presets.forEachIndexed { index, preset ->
                                SegmentedButton(
                                    selected = currentPreset == preset,
                                    onClick = {
                                        if (preset != OrthographyPreset.CUSTOM) {
                                            OrthographyPreset.apply(preset, store, groups)
                                            presetVersion++
                                            onSettingsChanged()
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = presets.size
                                    )
                                ) {
                                    Text(
                                        text = preset.title(script),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                for ((catName, catGroups) in categories) {
                    SettingsSection(header = t(catName)) {
                        catGroups.forEachIndexed { idx, group ->
                            FunctionWordGroupRow(
                                group = group,
                                script = script,
                                variantScript = outputScript,
                                scheme = scheme,
                                distinguishesTsiedoe = distinguishesTsiedoe,
                                checkedToneCoda = checkedToneCoda,
                                accent = accent,
                                presetVersion = presetVersion,
                                onSettingsChanged = {
                                    presetVersion++
                                    onSettingsChanged()
                                }
                            )
                            if (idx < catGroups.size - 1) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun FunctionWordGroupRow(
    group: FunctionWordGroup,
    script: ScriptOutput,
    variantScript: ScriptOutput = script,
    scheme: RomanizationScheme,
    distinguishesTsiedoe: Boolean,
    checkedToneCoda: CheckedToneCoda,
    accent: AccentOptions,
    presetVersion: Int,
    onSettingsChanged: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    var selection by remember(group.id, presetVersion) {
        mutableStateOf(store.getString(group.settingsKey) ?: group.variants.firstOrNull().orEmpty())
    }
    val orderedVariants = remember(group, variantScript) {
        OrthographyVariantOrdering.grouped(NaviI18n.displayVariants(group, variantScript))
    }

    val formattedReading = remember(group.reading, script, scheme, distinguishesTsiedoe, checkedToneCoda, accent) {
        val base = NaviI18n.text(group.reading, script)
        val openIdx = base.indexOf('{')
        val closeIdx = base.indexOf('}')
        if (openIdx >= 0 && closeIdx > openIdx) {
            val raw = base.substring(openIdx + 1, closeIdx)
            val converted = raw.split("/").joinToString("/") { part ->
                Wugniu.displayReading(
                    reading = part,
                    distinguishesTsiedoe = distinguishesTsiedoe,
                    accent = accent,
                    scheme = scheme,
                    checkedToneCoda = checkedToneCoda
                )
            }
            "{$converted}${base.substring(closeIdx + 1)}"
        } else {
            base
        }
    }

    val selectedDisplay = orderedVariants.firstOrNull { it.canonical == selection }?.display
        ?: orderedVariants.firstOrNull()?.display.orEmpty()

    SettingsDropdownRow(
        title = formattedReading,
        selectedText = selectedDisplay,
        options = orderedVariants,
        optionLabel = { it.display },
        onSelect = { item ->
            selection = item.canonical
            store.setString(group.settingsKey, item.canonical)
            onSettingsChanged()
        }
    )
}

/**
 * 口音二級選單（與引導頁共用，對齊 iOS Build 24 §2.4）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccentSettingsScreen(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit = {}
) {
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, script)

    var options by remember { mutableStateOf(AccentOptions.load(store)) }
    val scheme = RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME))
    val canEditYuY = AccentOptionPresentation.canEditYuY(scheme)
    val displayedYuY = AccentOptionPresentation.effectiveYuY(scheme, options.mergesYuY)

    fun saveOptions(updated: AccentOptions) {
        options = updated
        store.setBoolean(NaviSettingsKey.ACCENT_IE_I, updated.mergesIeI)
        store.setBoolean(NaviSettingsKey.ACCENT_AEH_AH, updated.mergesAehAh)
        store.setBoolean(NaviSettingsKey.ACCENT_AE_E, updated.mergesAeE)
        store.setBoolean(NaviSettingsKey.ACCENT_YU_Y, updated.mergesYuY)
        store.setBoolean(NaviSettingsKey.ACCENT_AON_AN, updated.mergesAonAn)
        store.setBoolean(NaviSettingsKey.ACCENT_IUH_IOH, updated.mergesIuhIoh)
        store.setBoolean(NaviSettingsKey.ACCENT_IAQ_IQ, updated.mergesIaqIq)
        store.setBoolean(NaviSettingsKey.ACCENT_AH_EH, updated.mergesAhEh)
        store.setBoolean(NaviSettingsKey.ACCENT_ZHI_JI, updated.mergesZhiJi)
        store.setBoolean(NaviSettingsKey.ACCENT_UOE_OE, updated.mergesUoeOe)
        store.setBoolean(NaviSettingsKey.ACCENT_UEQ_OQ, updated.mergesUeqOq)
        store.setBoolean(NaviSettingsKey.ACCENT_ZAON_LAON, updated.mergesZaonLaon)
        store.setBoolean(NaviSettingsKey.ACCENT_ZIA_YA, updated.mergesZiaYa)
        store.setBoolean(NaviSettingsKey.ACCENT_LABIAL_V_W, updated.labialVW)
        store.setBoolean(NaviSettingsKey.ACCENT_SUZHOU_OE_E, updated.suzhouOeE)
        onSettingsChanged()
    }

    val effectivePreset = AccentOptionPresentation.effectiveOptions(options, scheme).preset

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("口音"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                SettingsSection {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = t("口音預設"),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val presets = listOf(AccentPreset.NEW_STYLE, AccentPreset.MIDDLE_STYLE)
                            presets.forEachIndexed { index, preset ->
                                SegmentedButton(
                                    selected = effectivePreset == preset,
                                    onClick = {
                                        val updated = options.copy().apply { apply(preset) }
                                        saveOptions(updated)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = presets.size
                                    )
                                ) {
                                    Text(
                                        text = preset.title(script),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSection(header = t("新派合流")) {
                    SettingsSubtitleSwitchRow(
                        title = t("約一弗分"),
                        subtitle = t("-iaq 搭 -iq 合併。"),
                        checked = options.mergesIaqIq,
                        onCheckedChange = { saveOptions(options.copy(mergesIaqIq = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("打黨弗分"),
                        subtitle = t("-an 搭 -aon 合併，譬如「打」「黨」。"),
                        checked = options.mergesAonAn,
                        onCheckedChange = { saveOptions(options.copy(mergesAonAn = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("月肉弗分"),
                        subtitle = t("-iuq 搭 -ioq 合併。"),
                        checked = options.mergesIuhIoh,
                        onCheckedChange = { saveOptions(options.copy(mergesIuhIoh = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("格割弗分"),
                        subtitle = t("-aq 搭 -eq 合併。"),
                        checked = options.mergesAhEh,
                        onCheckedChange = { saveOptions(options.copy(mergesAhEh = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("齊其弗分"),
                        subtitle = t("zi- 搭 ji- 合併。"),
                        checked = options.mergesZhiJi,
                        onCheckedChange = { saveOptions(options.copy(mergesZhiJi = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("乾官弗分"),
                        subtitle = t("-oe 搭 -uoe 合併。"),
                        checked = options.mergesUoeOe,
                        onCheckedChange = { saveOptions(options.copy(mergesUoeOe = it)) }
                    )
                }

                SettingsSection(header = t("中派合流")) {
                    SettingsSubtitleSwitchRow(
                        title = t("衣煙弗分"),
                        subtitle = t("-i 搭 -ie 合併，譬如「衣」「煙」、「梯」「天」。"),
                        checked = options.mergesIeI,
                        onCheckedChange = { saveOptions(options.copy(mergesIeI = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("八百弗分"),
                        subtitle = t("-aeq 搭 -aq 合併，譬如「八」「百」。"),
                        checked = options.mergesAehAh,
                        onCheckedChange = { saveOptions(options.copy(mergesAehAh = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("來蘭弗分"),
                        subtitle = t("-e 搭 -ae 合併，譬如「來」「蘭」。"),
                        checked = options.mergesAeE,
                        onCheckedChange = { saveOptions(options.copy(mergesAeE = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("司書弗分"),
                        subtitle = t("-y 搭 -yu 合併，譬如「司」「書」。"),
                        checked = displayedYuY,
                        enabled = canEditYuY,
                        onCheckedChange = {
                            if (canEditYuY) saveOptions(options.copy(mergesYuY = it))
                        }
                    )
                }

                SettingsSection(header = t("連讀搭方言擴展")) {
                    SettingsSubtitleSwitchRow(
                        title = t("國骨弗分"),
                        subtitle = t("-oq 搭 -ueq 合併，譬如「國」「骨」。"),
                        checked = options.mergesUeqOq,
                        onCheckedChange = { saveOptions(options.copy(mergesUeqOq = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("流音容錯"),
                        subtitle = t("「地上」「衣裳」裏向 zaon 弱化做 laon。"),
                        checked = options.mergesZaonLaon,
                        onCheckedChange = { saveOptions(options.copy(mergesZaonLaon = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("弱化容錯"),
                        subtitle = t("「謝謝」「好像」裏向 zia 弱化做 ya。"),
                        checked = options.mergesZiaYa,
                        onCheckedChange = { saveOptions(options.copy(mergesZiaYa = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("脣音容錯"),
                        subtitle = t("容許 v- 搭 w- 有條件弗分，譬如「舞 wu」「吳 vu」「維 we」。"),
                        checked = options.labialVW,
                        onCheckedChange = { saveOptions(options.copy(labialVW = it)) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsSubtitleSwitchRow(
                        title = t("蘇州口音"),
                        subtitle = t("擦音後 -oe 搭 -e 有條件合併，譬如「歲 se」「最 tse」「脆 tshe」。"),
                        checked = options.suzhouOeE,
                        onCheckedChange = { saveOptions(options.copy(suzhouOeE = it)) }
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * 專業領域拓展詞庫包設定頁（v2 詞包自動遷移 + 遠端伺服器設定）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DomainLexiconsPage(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    val manager = remember { DomainPackManager.shared }
    val scope = rememberCoroutineScope()
    fun t(key: String) = NaviI18n.text(key, script)

    var stateTick by remember { mutableIntStateOf(0) }
    var remoteUrl by remember {
        mutableStateOf(
            store.getString(NaviSettingsKey.DOMAIN_REMOTE_BASE_URL)
                ?: DomainPackManager.defaultRemoteBaseURL
        )
    }

    LaunchedEffect(Unit) {
        manager.onStateChanged = { stateTick += 1 }
        manager.refreshStates()
        withContext(Dispatchers.IO) {
            manager.migrateInstalledPacksIfNeeded(NaviRepository.databaseFile)
        }
        stateTick += 1
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("專業領域詞庫"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            scope.launch {
                                for (d in LexiconDomain.entries) {
                                    if (manager.states[d] == DomainPackManager.PackState.NotDownloaded) {
                                        manager.download(d, NaviRepository.databaseFile)
                                    }
                                }
                                onSettingsChanged()
                            }
                        }
                    ) {
                        Text(t("全部下載"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                stateTick
                SettingsSection(
                    header = t("下載型拓展詞庫"),
                    footer = t("按需下載並開啟特定領域个拓展詞彙包（含藥品名稱、宗教、人名、電腦、科技、商業、法律、語言學、網絡熱詞），開啟後會解鎖對應个專業詞條並拉高候選排序。")
                ) {
                    LexiconDomain.entries.forEachIndexed { idx, domain ->
                        val packState = manager.states[domain] ?: DomainPackManager.PackState.NotDownloaded
                        var isEnabled by remember(domain, stateTick) {
                            mutableStateOf(store.getBoolean(domain.settingsKey, false))
                        }
                        val wordUnit = if (script == ScriptOutput.SIMPLIFIED) "词" else "詞"
                        val metaText = when (packState) {
                            DomainPackManager.PackState.NotDownloaded ->
                                "${domain.estimatedEntryCount} $wordUnit · ${maxOf(1, domain.estimatedBytes / 1024)} KB"
                            DomainPackManager.PackState.Downloading -> t("下載裏向…")
                            is DomainPackManager.PackState.Downloaded ->
                                "${packState.entryCount} $wordUnit · ${maxOf(1, packState.sizeBytes / 1024)} KB"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = domain.title(script),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = metaText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = domain.subtitle(script),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            when (packState) {
                                DomainPackManager.PackState.NotDownloaded -> {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                manager.download(domain, NaviRepository.databaseFile)
                                                onSettingsChanged()
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(t("下載"))
                                    }
                                }
                                DomainPackManager.PackState.Downloading -> {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                }
                                is DomainPackManager.PackState.Downloaded -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = isEnabled,
                                            onCheckedChange = {
                                                isEnabled = it
                                                store.setBoolean(domain.settingsKey, it)
                                                onSettingsChanged()
                                            }
                                        )
                                        IconButton(
                                            onClick = {
                                                manager.remove(domain)
                                                onSettingsChanged()
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = t("揩脫詞庫包"),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (idx < LexiconDomain.entries.size - 1) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }

                SettingsSection(header = t("遠端詞庫伺服器")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = t("詞庫託管位址（CDN / GitHub）"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = remoteUrl,
                            onValueChange = {
                                remoteUrl = it
                                store.setString(NaviSettingsKey.DOMAIN_REMOTE_BASE_URL, it)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * 打字記憶二級選單（Google 雲端備份、JSON 檔案導入導出、舊版記憶升級遷移、詞條管理與清空）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypingMemorySettingsPage(
    script: ScriptOutput,
    onBack: () -> Unit,
    onOpenLearnedWords: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val prefStore = NaviSettingsStore.defaults
    val memoryStore = remember { NaviRepository.sharedMemoryStore(context) }
    val scope = rememberCoroutineScope()
    fun t(key: String) = NaviI18n.text(key, script)

    var tick by remember { mutableIntStateOf(0) }
    var autoBackup by remember {
        mutableStateOf(prefStore.getBoolean(NaviSettingsKey.CLOUD_AUTO_BACKUP, true))
    }
    var statusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showingClearAlert by remember { mutableStateOf(false) }
    var showingRestoreDialog by remember { mutableStateOf(false) }
    var pendingImportData by remember { mutableStateOf<ByteArray?>(null) }

    suspend fun migrateIfNeeded(): UserMemoryStore.Stats = withContext(Dispatchers.IO) {
        memoryStore.flush()
        memoryStore.reloadIfNeeded()
        val db = NaviRepository.databaseFile
        if (db != null && db.exists() && memoryStore.needsLexiconMigration) {
            val engine = NaviLexiconEngine(databaseFile = db, options = EngineOptions.load(prefStore), memory = memoryStore)
            engine.use { it.migrateUpgradedMemoryIfNeeded() }
        } else {
            memoryStore.stats()
        }
    }

    LaunchedEffect(Unit) {
        migrateIfNeeded()
        tick += 1
    }

    val stats = remember(tick) { memoryStore.stats() }
    val learnedCount = remember(tick) { memoryStore.allLearnedEntries(limit = 1500).size }
    val backupInfo = remember(tick) { memoryStore.cloudBackupInfo() }
    val wordUnit = if (script == ScriptOutput.SIMPLIFIED) "词" else "詞"
    val pairUnit = if (script == ScriptOutput.SIMPLIFIED) "组" else "組"

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val data = memoryStore.exportJSONData()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(data)
                }
                statusBanner = t("已導出打字記憶備份") to false
            } catch (e: Throwable) {
                statusBanner = (e.localizedMessage ?: "Export error") to true
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    if (stats.wordCount > 0 || stats.bigramCount > 0) {
                        pendingImportData = bytes
                    } else {
                        scope.launch {
                            try {
                                memoryStore.importJSONData(bytes, merge = true)
                                val updated = migrateIfNeeded()
                                tick += 1
                                onSettingsChanged()
                                statusBanner = "${t("已導入打字記憶備份")}（${updated.wordCount} $wordUnit · ${updated.bigramCount} $pairUnit）" to false
                            } catch (e: Throwable) {
                                statusBanner = t(e.message ?: "導入失敗") to true
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                statusBanner = (e.localizedMessage ?: "Import error") to true
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("打字記憶"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                statusBanner?.let { (msg, isErr) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isErr) Icons.Default.Warning else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (isErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                SettingsSection(header = t("記憶概覽")) {
                    SettingsValueRow(title = t("記牢个詞彙"), value = "${stats.wordCount} $wordUnit")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsValueRow(title = t("上下文搭配"), value = "${stats.bigramCount} $pairUnit")
                }

                SettingsSection(
                    header = t("Google 雲端備份"),
                    footer = t("開啟自動備份後，儂打字記牢个常用詞搭上下文搭配會透過 Android Backup 服務自動同步到 Google 雲端。換手機或重裝 App 後好一鍵恢復。")
                ) {
                    SettingsSwitchRow(
                        title = t("自動備份到 Google 雲端"),
                        checked = autoBackup,
                        onCheckedChange = {
                            autoBackup = it
                            prefStore.setBoolean(NaviSettingsKey.CLOUD_AUTO_BACKUP, it)
                            if (it && (stats.wordCount > 0 || stats.bigramCount > 0)) {
                                runCatching {
                                    memoryStore.backupToCloud()
                                    NaviBackupAgent.notifyGoogleCloudBackupChanged(context)
                                }
                                tick += 1
                            }
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    val backupTimeStr = if (backupInfo != null) {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(backupInfo.backedUpAtEpochMs))
                    } else {
                        t("暫時嘸沒備份")
                    }
                    SettingsValueRow(title = t("上一趟雲端備份"), value = backupTimeStr)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsActionRow(
                        icon = Icons.Default.CloudUpload,
                        title = t("豪燥備份到 Google 雲端"),
                        onClick = {
                            try {
                                val info = memoryStore.backupToCloud()
                                NaviBackupAgent.notifyGoogleCloudBackupChanged(context)
                                tick += 1
                                statusBanner = "${t("已備份到 Google 雲端")}（${info.wordCount} $wordUnit · ${info.bigramCount} $pairUnit）" to false
                            } catch (e: Throwable) {
                                statusBanner = t(e.message ?: "備份失敗") to true
                            }
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SettingsActionRow(
                        icon = Icons.Default.CloudDownload,
                        title = t("從 Google 雲端恢復記憶"),
                        onClick = {
                            if (stats.wordCount > 0 || stats.bigramCount > 0) {
                                showingRestoreDialog = true
                            } else {
                                scope.launch {
                                    try {
                                        memoryStore.restoreFromCloud(merge = true)
                                        val updated = migrateIfNeeded()
                                        tick += 1
                                        onSettingsChanged()
                                        statusBanner = "${t("已從 Google 雲端恢復打字記憶")}（${updated.wordCount} $wordUnit · ${updated.bigramCount} $pairUnit）" to false
                                    } catch (_: Throwable) {
                                        statusBanner = t("Google 雲端裏向暫時嘸沒尋着打字記憶備份。") to true
                                    }
                                }
                            }
                        }
                    )
                }

                SettingsSection(
                    header = t("檔案導入搭導出"),
                    footer = t("導出个 JSON 備份檔好存到 Google Drive 或分享畀別个設備，隨時再導入回來。")
                ) {
                    SettingsActionRow(
                        icon = Icons.Default.FileUpload,
                        title = t("導出打字記憶到檔案…"),
                        onClick = { exportLauncher.launch(UserMemoryStore.DEFAULT_BACKUP_FILENAME) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsActionRow(
                        icon = Icons.Default.FileDownload,
                        title = t("從檔案導入打字記憶…"),
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }
                    )
                }

                SettingsSection(
                    footer = t("打字个辰光，儂好撳牢記憶來个候選字來刪脫伊。")
                ) {
                    SettingsNavRow(
                        title = t("記牢个詞條"),
                        value = "$learnedCount $wordUnit",
                        onClick = onOpenLearnedWords
                    )
                }

                SettingsSection {
                    TextButton(
                        onClick = { showingClearAlert = true },
                        enabled = stats.wordCount > 0 || stats.bigramCount > 0,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = t("揩脫打字記憶"),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showingClearAlert) {
        AlertDialog(
            onDismissRequest = { showingClearAlert = false },
            title = { Text(t("確認要揩脫打字記憶伐？")) },
            text = { Text(t("揩脫後，記牢个常用詞頻搭自組詞儕會清空，弗好恢復。")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        memoryStore.clear()
                        showingClearAlert = false
                        statusBanner = null
                        tick += 1
                        onSettingsChanged()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(t("揩脫"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showingClearAlert = false }) {
                    Text(t("取消"))
                }
            }
        )
    }

    if (showingRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showingRestoreDialog = false },
            title = { Text(t("揀恢復方式")) },
            text = { Text(t("合併會保留本地搭備份裏向个全部詞條，並取最高詞頻；覆蓋會用備份完全替換本地記憶。")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showingRestoreDialog = false
                        scope.launch {
                            try {
                                memoryStore.restoreFromCloud(merge = true)
                                val updated = migrateIfNeeded()
                                tick += 1
                                onSettingsChanged()
                                statusBanner = "${t("已從 Google 雲端恢復打字記憶")}（${updated.wordCount} $wordUnit · ${updated.bigramCount} $pairUnit）" to false
                            } catch (_: Throwable) {
                                statusBanner = t("Google 雲端裏向暫時嘸沒尋着打字記憶備份。") to true
                            }
                        }
                    }
                ) {
                    Text(t("合併到現有記憶（推薦）"))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showingRestoreDialog = false
                            scope.launch {
                                try {
                                    memoryStore.restoreFromCloud(merge = false)
                                    val updated = migrateIfNeeded()
                                    tick += 1
                                    onSettingsChanged()
                                    statusBanner = "${t("已從 Google 雲端恢復打字記憶")}（${updated.wordCount} $wordUnit · ${updated.bigramCount} $pairUnit）" to false
                                } catch (_: Throwable) {
                                    statusBanner = t("Google 雲端裏向暫時嘸沒尋着打字記憶備份。") to true
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(t("覆蓋現有記憶"))
                    }
                    TextButton(onClick = { showingRestoreDialog = false }) {
                        Text(t("取消"))
                    }
                }
            }
        )
    }

    pendingImportData?.let { bytes ->
        AlertDialog(
            onDismissRequest = { pendingImportData = null },
            title = { Text(t("揀導入方式")) },
            text = { Text(t("合併會保留本地搭備份裏向个全部詞條，並取最高詞頻；覆蓋會用備份完全替換本地記憶。")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImportData = null
                        scope.launch {
                            try {
                                memoryStore.importJSONData(bytes, merge = true)
                                val updated = migrateIfNeeded()
                                tick += 1
                                onSettingsChanged()
                                statusBanner = "${t("已導入打字記憶備份")}（${updated.wordCount} $wordUnit · ${updated.bigramCount} $pairUnit）" to false
                            } catch (e: Throwable) {
                                statusBanner = t(e.message ?: "導入失敗") to true
                            }
                        }
                    }
                ) {
                    Text(t("合併到現有記憶（推薦）"))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            pendingImportData = null
                            scope.launch {
                                try {
                                    memoryStore.importJSONData(bytes, merge = false)
                                    val updated = migrateIfNeeded()
                                    tick += 1
                                    onSettingsChanged()
                                    statusBanner = "${t("已導入打字記憶備份")}（${updated.wordCount} $wordUnit · ${updated.bigramCount} $pairUnit）" to false
                                } catch (e: Throwable) {
                                    statusBanner = t(e.message ?: "導入失敗") to true
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(t("覆蓋現有記憶"))
                    }
                    TextButton(onClick = { pendingImportData = null }) {
                        Text(t("取消"))
                    }
                }
            }
        )
    }
}

/**
 * 記牢个詞條二級選單（支援 Material 3 `SwipeToDismissBox` 左滑刪除與動態讀音顯示）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LearnedWordsListPage(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { NaviRepository.sharedMemoryStore(context) }
    fun t(key: String) = NaviI18n.text(key, script)

    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { store.flush() }
        tick += 1
    }
    val entries = remember(tick) { store.allLearnedEntries(limit = 1500) }
    val activeOptions = remember(tick) { EngineOptions.load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("記牢个詞條"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (entries.isEmpty()) {
                    SettingsSection {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = t("暫時嘸沒記錄"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    SettingsSection(footer = t("左滑詞條好單獨揩脫記錯个詞。")) {
                        entries.forEachIndexed { idx, entry ->
                            val isMandarin = entry.inputKey.startsWith("md:") || entry.inputKey.startsWith("mdt9:")
                            val formattedReading = when {
                                isMandarin -> {
                                    if (entry.reading.isNotEmpty()) {
                                        entry.reading
                                    } else if (entry.inputKey.startsWith("mdt9:")) {
                                        entry.inputKey.removePrefix("mdt9:")
                                    } else {
                                        entry.inputKey.removePrefix("md:")
                                    }
                                }
                                entry.reading.isEmpty() -> entry.inputKey
                                else -> Wugniu.displayReading(
                                    reading = entry.reading,
                                    distinguishesTsiedoe = activeOptions.distinguishesTsiedoe,
                                    accent = activeOptions.accent,
                                    scheme = activeOptions.scheme,
                                    checkedToneCoda = activeOptions.checkedToneCoda,
                                    text = entry.text
                                )
                            }
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart) {
                                        store.removeLearnedEntry(entry.inputKey, entry.text)
                                        tick += 1
                                        onSettingsChanged()
                                        true
                                    } else false
                                }
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colorScheme.errorContainer)
                                            .padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = t("揩脫"),
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = entry.text,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (isMandarin) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "普",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .background(
                                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    shape = CircleShape
                                                )
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formattedReading,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = "${entry.count} 趟",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    IconButton(
                                        onClick = {
                                            store.removeLearnedEntry(entry.inputKey, entry.text)
                                            tick += 1
                                            onSettingsChanged()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = t("揩脫"),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                            if (idx < entries.size - 1) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 「管理剪貼簿」二級選單（對齊 iOS Build 24 `ClipboardManagementView`）：
 * - 上方「鉚牢」區：手動新增多行文字、編輯、上下排序、取消鉚牢、刪除；
 * - 下方「複製記錄」區：點選複製、一鍵鉚牢／取消鉚牢、刪除與底部「揩脫複製記錄」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipboardManagementPage(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val clipStore = ClipboardHistoryStore.shared
    fun t(key: String) = NaviI18n.text(key, script)

    var tick by remember { mutableIntStateOf(0) }
    var editingPinnedItem by remember { mutableStateOf<ClipboardItem?>(null) }
    var addingPinnedItem by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    var showingClearAlert by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        clipStore.syncNow()
        tick += 1
    }

    val pinnedItems = remember(tick) {
        clipStore.reload()
        clipStore.pinnedItems
    }
    val historyItems = remember(tick) {
        clipStore.reload()
        clipStore.items
    }
    val itemUnit = if (script == ScriptOutput.SIMPLIFIED) "条" else "條"

    fun copyToSystemClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Navi IME", text))
        statusMessage = t("已複製到剪貼簿")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("管理剪貼簿"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                statusMessage?.let { msg ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // 1. 鉚牢區
                SettingsSection(
                    header = "${t("鉚牢")} (${pinnedItems.size} $itemUnit)",
                    footer = t("鉚牢个內容永遠保存，揩脫複製記錄也弗會刪脫。")
                ) {
                    SettingsActionRow(
                        icon = Icons.Default.AddCircle,
                        title = t("加鉚牢內容"),
                        onClick = {
                            draftText = ""
                            editingPinnedItem = null
                            addingPinnedItem = true
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    if (pinnedItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = t("暫時嘸沒鉚牢內容"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        pinnedItems.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { copyToSystemClipboard(item.text) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PushPin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (pinnedItems.size > 1) {
                                    if (idx > 0) {
                                        IconButton(
                                            onClick = {
                                                clipStore.movePinned(listOf(idx), idx - 1)
                                                tick += 1
                                                onSettingsChanged()
                                            }
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (idx < pinnedItems.lastIndex) {
                                        IconButton(
                                            onClick = {
                                                clipStore.movePinned(listOf(idx), idx + 2)
                                                tick += 1
                                                onSettingsChanged()
                                            }
                                        ) {
                                            Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        draftText = item.text
                                        editingPinnedItem = item
                                        addingPinnedItem = true
                                    }
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = t("編輯"), modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        clipStore.removePinned(item.id)
                                        tick += 1
                                        onSettingsChanged()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = t("揩脫"),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (idx < pinnedItems.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }

                // 2. 一般複製記錄區
                SettingsSection(
                    header = "${t("複製記錄")} (${historyItems.size} $itemUnit)",
                    footer = if (historyItems.isNotEmpty()) t("撳一記複製，左滑好鉚牢或揩脫。") else null
                ) {
                    if (historyItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = t("暫時嘸沒複製記錄"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        historyItems.forEachIndexed { idx, item ->
                            val isPinned = clipStore.isPinned(item.text)
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart) {
                                        clipStore.remove(item.id)
                                        tick += 1
                                        onSettingsChanged()
                                        true
                                    } else false
                                }
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                backgroundContent = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colorScheme.errorContainer)
                                            .padding(end = 20.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = t("揩脫"),
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .clickable { copyToSystemClipboard(item.text) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            clipStore.togglePin(item)
                                            tick += 1
                                            onSettingsChanged()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                            contentDescription = t(if (isPinned) "取消鉚牢" else "鉚牢"),
                                            tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipStore.remove(item.id)
                                            tick += 1
                                            onSettingsChanged()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = t("揩脫"),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            if (idx < historyItems.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }

                SettingsSection {
                    TextButton(
                        onClick = { showingClearAlert = true },
                        enabled = historyItems.isNotEmpty(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = t("揩脫複製記錄"),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (addingPinnedItem) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { addingPinnedItem = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = t(if (editingPinnedItem != null) "編輯鉚牢內容" else "加鉚牢內容"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text(t("輸入要永遠鉚牢个常用文字（譬如地址、電郵、簽名）…")) },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { addingPinnedItem = false }) {
                        Text(t("取消"))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val target = editingPinnedItem
                            if (target != null) {
                                clipStore.updatePinned(target.id, draftText)
                            } else {
                                clipStore.pin(draftText)
                            }
                            addingPinnedItem = false
                            tick += 1
                            onSettingsChanged()
                        },
                        enabled = draftText.trim().isNotEmpty()
                    ) {
                        Text(t("儲存"))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showingClearAlert) {
        AlertDialog(
            onDismissRequest = { showingClearAlert = false },
            title = { Text(t("確認要揩脫複製記錄伐？")) },
            text = { Text(t("複製記錄會全部清空；鉚牢个內容會保留，弗會揩脫。")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipStore.clear()
                        showingClearAlert = false
                        tick += 1
                        onSettingsChanged()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(t("揩脫"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showingClearAlert = false }) {
                    Text(t("取消"))
                }
            }
        )
    }
}

/**
 * 「搭界信息」二級選單（版本、聯絡方式與開源上游致謝）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutInfoPage(
    script: ScriptOutput,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    fun t(key: String) = NaviI18n.text(key, script)

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("搭界信息"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    text = t("箇隻 app 獻畀阿拉姆媽，\n讓我張嘴巴講上海閑話个人。\n\n感謝：\n吳語學堂\n吳語協會\n錢乃榮先生\n吳飛得 Federico Demarco\n交關別他貢獻詞表、權重咾啥个人\n\n還有在許箇𡍲个儂\n交所有歡喜上海閑話个人\n\nTikkun Olam \u2721\uFE0E"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )

                SettingsSection {
                    SettingsValueRow(
                        title = t("版本"),
                        value = BuildConfig.VERSION_NAME
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsValueRow(
                        title = t("版權"),
                        value = "© 2026 / AM 5787 Noadiah ב״ה"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsLabeledLinkRow(
                        title = t("聯絡電郵"),
                        linkText = "navi.ime@noadiah.com",
                        onClick = { openUrl("mailto:navi.ime@noadiah.com") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsLabeledLinkRow(
                        title = t("詞庫網址"),
                        linkText = "https://kasan.noadiah.com",
                        onClick = { openUrl("https://kasan.noadiah.com") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsLabeledLinkRow(
                        title = t("官方網站"),
                        linkText = "https://navi.noadiah.com",
                        onClick = { openUrl("https://navi.noadiah.com") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsLabeledLinkRow(
                        title = t("隱私權政策"),
                        linkText = "navi.noadiah.com/privacy",
                        onClick = { openUrl("https://navi.noadiah.com/privacy") }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsLabeledLinkRow(
                        title = t("使用條款"),
                        linkText = "navi.noadiah.com/terms",
                        onClick = { openUrl("https://navi.noadiah.com/terms") }
                    )
                }

                SettingsSection(header = t("開源搭詞庫致謝")) {
                    val upstreamCredits = listOf(
                        Triple(t("上海吳語拼音輸入方案"), "NGLI/rime-wugniu_zaonhe", "https://github.com/NGLI/rime-wugniu_zaonhe"),
                        Triple(t("吳語協會式上海話輸入法"), "wugniu/rime-yahwe_zaonhe", "https://github.com/wugniu/rime-yahwe_zaonhe"),
                        Triple(t("Rime 吳語·上海話輸入方案"), "rime/rime-wugniu", "https://github.com/rime/rime-wugniu"),
                        Triple(t("上海話口語加權詞頻表"), "Verbavia · doi:10.6084/m9.figshare.34001649", "https://figshare.com/articles/dataset/Shanghainese_Word_Frequency_v1_0_a_spoken-weighted_frequency_list_with_rank_uncertainty/34001649?file=69360885"),
                        Triple(t("吳拼詞庫搭蘇滬詞表"), "SiqYin/wugniu_suwu (wuphin)", "https://github.com/SiqYin/wugniu_suwu"),
                        Triple(t("Rime 霧凇拼音語料"), "iDvel/rime-ice", "https://github.com/iDvel/rime-ice"),
                        Triple(t("Rime 明月拼音搭八股文語料"), "rime/rime-luna-pinyin · rime-essay", "https://github.com/rime/rime-luna-pinyin"),
                        Triple(t("AOSP 英文詞頻表"), "Android Open Source Project (LatinIME)", "https://android.googlesource.com/platform/packages/inputmethods/LatinIME/"),
                        Triple(t("OpenCC 開放中文轉換"), "BYVoid/OpenCC", "https://github.com/BYVoid/OpenCC"),
                        Triple(t("THUOCL 清華開放中文詞庫"), "thuocl.thunlp.org", "http://thuocl.thunlp.org/"),
                        Triple(t("Plangothic 遍黑體擴展字型 (SIL OFL 1.1)"), "Plangothic-Project", "https://github.com/Fitzgerald-Porthmouth-Koenigsegg/Plangothic-Project")
                    )
                    upstreamCredits.forEachIndexed { index, (title, repoLabel, url) ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openUrl(url) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = repoLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

// =========================================================================
// 共用設定頁組件
// =========================================================================

@Composable
private fun SettingsSection(
    header: String? = null,
    footer: String? = null,
    headerContent: (@Composable () -> Unit)? = null,
    footerContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (headerContent != null) {
            headerContent()
        } else if (!header.isNullOrEmpty()) {
            Text(
                text = header,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp)
                ),
            content = content
        )
        if (footerContent != null) {
            footerContent()
        } else if (!footer.isNullOrEmpty()) {
            Text(
                text = footer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (enabled) it.clickable { onCheckedChange(!checked) } else it }
            .alpha(if (enabled) 1f else 0.5f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsSubtitleSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (enabled) it.clickable { onCheckedChange(!checked) } else it }
            .alpha(if (enabled) 1f else 0.5f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (value.isNotEmpty()) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsLabeledLinkRow(
    title: String,
    linkText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = linkText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsValueRow(
    title: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun <T> SettingsDropdownRow(
    title: String,
    selectedText: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = selectedText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                for (option in options) {
                    val label = optionLabel(option)
                    val isSelected = label == selectedText
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
    }
}
