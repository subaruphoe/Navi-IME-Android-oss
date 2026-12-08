package org.noadiah.navi.open.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.core.BufferTextOutput
import org.noadiah.navi.open.core.InputSession
import org.noadiah.navi.open.core.KeyboardSkinID
import org.noadiah.navi.open.core.KeyboardSkinPreferences
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.data.NaviRepository
import org.noadiah.navi.open.ui.keyboard.AndroidHapticKeyFeedback
import org.noadiah.navi.open.ui.keyboard.KeyboardViewModel
import org.noadiah.navi.open.ui.keyboard.NaviKeyboardTheme
import org.noadiah.navi.open.ui.keyboard.NaviKeyboardView

private enum class PreviewAppearanceMode {
    SYSTEM,
    LIGHT,
    DARK
}

/**
 * 鍵盤皮膚展廳與即時試打預覽頁（開源版內建「系統原生」與「塔納赫」兩款純向量皮膚）：
 * - 支援「跟牢系統 / 淺色 / 深色」三段預覽色調切換；
 * - 手機單欄、平板大屏（`>= 680dp`）雙欄網格展示純向量皮膚縮圖卡；
 * - 底部常駐真實互動 `NaviKeyboardView` 試打塢。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardSkinGalleryView(
    script: ScriptOutput = ScriptOutput.TRADITIONAL,
    outputScript: ScriptOutput = script,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val store = NaviSettingsStore.defaults
    val systemDark = isSystemInDarkTheme()
    fun t(key: String) = NaviI18n.text(key, script)

    var savedSkin by remember { mutableStateOf(KeyboardSkinPreferences.activeSkin(store)) }
    var previewSkin by remember { mutableStateOf(savedSkin) }
    var appearanceMode by remember { mutableStateOf(PreviewAppearanceMode.SYSTEM) }

    val effectivePreviewDark = when (appearanceMode) {
        PreviewAppearanceMode.SYSTEM -> systemDark
        PreviewAppearanceMode.LIGHT -> false
        PreviewAppearanceMode.DARK -> true
    }

    var previewText by remember { mutableStateOf("") }
    var previewMarked by remember { mutableStateOf("") }
    val previewBuffer = remember { BufferTextOutput() }
    val previewOutput = remember(previewBuffer) {
        object : org.noadiah.navi.open.core.TextOutput {
            override fun insert(text: String) {
                previewBuffer.insert(text)
                previewText = previewBuffer.text
                previewMarked = previewBuffer.markedText
            }
            override fun deleteBackward() {
                previewBuffer.deleteBackward()
                previewText = previewBuffer.text
                previewMarked = previewBuffer.markedText
            }
            override val supportsMarkedText: Boolean get() = true
            override fun setMarkedText(text: String) {
                previewBuffer.setMarkedText(text)
                previewMarked = previewBuffer.markedText
            }
            override fun unmarkText() {
                previewBuffer.unmarkText()
                previewText = previewBuffer.text
                previewMarked = previewBuffer.markedText
            }
            override val contextTextForLookup: String? get() = previewBuffer.contextTextForLookup
            override val hasTextBeforeCursor: Boolean get() = previewText.isNotEmpty()
        }
    }

    val previewModel = remember {
        val engine = NaviRepository.makeEngine(context)
        val session = InputSession(engine = engine, output = previewOutput).apply {
            usesAsyncLookup = true
        }
        KeyboardViewModel(session = session, showsNextKeyboardKey = false).apply {
            feedback = AndroidHapticKeyFeedback(context)
        }
    }

    LaunchedEffect(previewSkin, effectivePreviewDark, script, outputScript) {
        previewModel.reloadFromSettings()
        previewModel.uiScript = script
        previewModel.script = outputScript
        previewModel.session.updateEngineOptions { it.script = outputScript }
        previewModel.previewSkinOverride = previewSkin
        previewModel.previewDarkOverride = when (appearanceMode) {
            PreviewAppearanceMode.SYSTEM -> null
            PreviewAppearanceMode.LIGHT -> false
            PreviewAppearanceMode.DARK -> true
        }
    }

    DisposableEffect(previewModel) {
        onDispose {
            previewModel.session.closeEngineSafely()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = t("鍵盤皮膚"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                val isTwoColumn = maxWidth >= 680.dp
                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 預覽色調分段控制器
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = t("預覽色調"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val modes = listOf(
                                PreviewAppearanceMode.SYSTEM to t("跟牢系統"),
                                PreviewAppearanceMode.LIGHT to t("淺色"),
                                PreviewAppearanceMode.DARK to t("深色")
                            )
                            modes.forEachIndexed { idx, (m, label) ->
                                SegmentedButton(
                                    selected = appearanceMode == m,
                                    onClick = { appearanceMode = m },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                                ) {
                                    Text(text = label, fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    val skins = KeyboardSkinID.entries
                    if (isTwoColumn) {
                        for (rowSkins in skins.chunked(2)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                for (skin in rowSkins) {
                                    SkinOptionCard(
                                        skin = skin,
                                        script = script,
                                        isPreviewDark = effectivePreviewDark,
                                        isAppliedActive = savedSkin == skin,
                                        onClick = {
                                            previewSkin = skin
                                            KeyboardSkinPreferences.selectSkin(skin, store)
                                            savedSkin = skin
                                            onSettingsChanged()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowSkins.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        for (skin in skins) {
                            SkinOptionCard(
                                skin = skin,
                                script = script,
                                isPreviewDark = effectivePreviewDark,
                                isAppliedActive = savedSkin == skin,
                                onClick = {
                                    previewSkin = skin
                                    KeyboardSkinPreferences.selectSkin(skin, store)
                                    savedSkin = skin
                                    onSettingsChanged()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            // 底部即時互動試打鍵盤塢
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (previewText.isEmpty() && previewMarked.isEmpty()) {
                                Text(
                                    text = t("試試隨便打打字..."),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                val annotated = buildAnnotatedString {
                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                                        append(previewText)
                                    }
                                    if (previewMarked.isNotEmpty()) {
                                        withStyle(
                                            SpanStyle(
                                                color = MaterialTheme.colorScheme.primary,
                                                textDecoration = TextDecoration.Underline
                                            )
                                        ) {
                                            append(previewMarked)
                                        }
                                    }
                                }
                                Text(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (previewText.isNotEmpty() || previewMarked.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    previewModel.session.reset()
                                    previewBuffer.text = ""
                                    previewBuffer.setMarkedText("")
                                    previewText = ""
                                    previewMarked = ""
                                }
                            ) {
                                Text(t("清空"), fontSize = 12.5.sp)
                            }
                        }
                    }

                    NaviKeyboardView(
                        model = previewModel,
                        appliesNavigationBarsPadding = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SkinOptionCard(
    skin: KeyboardSkinID,
    script: ScriptOutput,
    isPreviewDark: Boolean,
    isAppliedActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isAppliedActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }

    Row(
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp)
            )
            .border(
                width = if (isAppliedActive) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SkinMiniatureSwatch(skin = skin, isDark = isPreviewDark)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = skin.title(script),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = skin.subtitle(script),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = if (isAppliedActive) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (isAppliedActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            },
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun SkinMiniatureSwatch(
    skin: KeyboardSkinID,
    isDark: Boolean
) {
    val swatchTheme = NaviKeyboardTheme.forSkin(skin = skin, isDark = isDark)
    val isHanukkah = skin == KeyboardSkinID.HANUKKAH
    val outerModifier = if (isHanukkah) {
        Modifier
            .size(width = 72.dp, height = 50.dp)
            .background(color = swatchTheme.keyboardBackground, shape = RoundedCornerShape(10.dp))
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF2C247).copy(alpha = if (isDark) 0.22f else 0.16f),
                        Color.Transparent
                    )
                ),
                shape = RoundedCornerShape(10.dp)
            )
            .border(
                width = 0.85.dp,
                color = swatchTheme.capsuleBorderColor,
                shape = RoundedCornerShape(10.dp)
            )
            .padding(5.dp)
    } else {
        Modifier
            .size(width = 72.dp, height = 50.dp)
            .background(color = swatchTheme.keyboardBackground, shape = RoundedCornerShape(10.dp))
            .border(
                width = 0.8.dp,
                color = Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(5.dp)
    }
    Column(
        modifier = outerModifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            repeat(3) {
                val rimMod = if (isHanukkah && swatchTheme.neonRimColors.size >= 2) {
                    Modifier.border(0.75.dp, Brush.linearGradient(swatchTheme.neonRimColors), RoundedCornerShape(4.dp))
                } else {
                    Modifier.border(0.6.dp, swatchTheme.keyBorderColor, RoundedCornerShape(4.dp))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(swatchTheme.characterKeyFill, RoundedCornerShape(4.dp))
                        .then(rimMod)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxSize()
                    .background(swatchTheme.functionKeyFill, RoundedCornerShape(4.dp))
                    .then(
                        if (isHanukkah && swatchTheme.neonRimColors.size >= 2) {
                            Modifier.border(0.7.dp, Brush.linearGradient(swatchTheme.neonRimColors), RoundedCornerShape(4.dp))
                        } else {
                            Modifier
                        }
                    )
            )
            Box(
                modifier = Modifier
                    .weight(1.4f)
                    .fillMaxSize()
                    .background(swatchTheme.characterKeyFill, RoundedCornerShape(4.dp))
                    .then(
                        if (isHanukkah && swatchTheme.neonRimColors.size >= 2) {
                            Modifier.border(0.7.dp, Brush.linearGradient(swatchTheme.neonRimColors), RoundedCornerShape(4.dp))
                        } else {
                            Modifier
                        }
                    )
            )
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxSize()
                    .then(
                        if (isHanukkah && swatchTheme.prominentReturnGradientColors.size >= 2) {
                            Modifier
                                .background(Brush.verticalGradient(swatchTheme.prominentReturnGradientColors), RoundedCornerShape(4.dp))
                                .padding(1.2.dp)
                                .border(0.65.dp, Color(0xFFFFECB3).copy(alpha = 0.68f), RoundedCornerShape(3.dp))
                        } else {
                            Modifier.background(swatchTheme.prominentReturnKeyFill, RoundedCornerShape(4.dp))
                        }
                    )
            )
        }
    }
}
