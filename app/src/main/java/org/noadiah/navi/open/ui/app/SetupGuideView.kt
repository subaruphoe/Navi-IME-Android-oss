package org.noadiah.navi.open.ui.app

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Language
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
import org.noadiah.navi.open.core.OnboardingWordGrouping
import org.noadiah.navi.open.core.RomanizationScheme
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.data.AppIconManager
import kotlinx.coroutines.delay

private enum class OnboardingStep(val order: Int) {
    ENABLE_KEYBOARD(0),
    ROMANIZATION_INTRO(1),
    PHONETIC_REFERENCE(2),
    DONE(3)
}

/**
 * 原生全螢幕引導頁（無底部 Tab Bar，結構與文案嚴格對齊 iOS `SetupGuideView.swift`，系統跳轉遵循 Android IME 原生流程）：
 * 1. Navi IME：App Icon ＋ 品牌引言 ＋ 字形偏好切換 ＋ 啟用鍵盤兩步指引；
 * 2. 認得認得儂个拼音：拼音方案、分尖團、口音設定與動態注音例句詞卡（支援「跳過」直達完成頁）；
 * 3. 看拼音：動態聲韻母總表；
 * 4. 好哉：切換輸入法提示與開始使用。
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

    val minStep = if (startAtRomanization && !isReplay) {
        OnboardingStep.ROMANIZATION_INTRO
    } else {
        OnboardingStep.ENABLE_KEYBOARD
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
            step == OnboardingStep.DONE && skippedFromIntro -> {
                skippedFromIntro = false
                step = OnboardingStep.ROMANIZATION_INTRO
            }
            else -> {
                val prev = OnboardingStep.entries.firstOrNull { it.order == step.order - 1 }
                if (prev != null && prev.order >= minStep.order) {
                    step = prev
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
        OnboardingStep.ENABLE_KEYBOARD,
        OnboardingStep.PHONETIC_REFERENCE -> "接落來"
        OnboardingStep.ROMANIZATION_INTRO -> "繼續"
        OnboardingStep.DONE -> "開始使用"
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (s in OnboardingStep.entries) {
                            val isActive = s == step
                            val isReached = s.order <= step.order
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
                                    step = OnboardingStep.DONE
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
                                    OnboardingStep.ENABLE_KEYBOARD -> step = OnboardingStep.ROMANIZATION_INTRO
                                    OnboardingStep.ROMANIZATION_INTRO -> {
                                        skippedFromIntro = false
                                        step = OnboardingStep.PHONETIC_REFERENCE
                                    }
                                    OnboardingStep.PHONETIC_REFERENCE -> step = OnboardingStep.DONE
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
            Icon(
                imageVector = if (isCompleted) Icons.Default.Check else icon,
                contentDescription = null,
                tint = if (isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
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
