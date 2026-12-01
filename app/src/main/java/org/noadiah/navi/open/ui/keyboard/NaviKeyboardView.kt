package org.noadiah.navi.open.ui.keyboard

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.ui.NaviFonts
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.noadiah.navi.open.core.ToolbarPanel
import kotlin.math.roundToInt

/**
 * 鍵盤根視圖。`InputMethodService`、設定頁皮膚展廳即時預覽與試打頁共用。
 */
@Composable
fun NaviKeyboardView(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier,
    bottomPadding: Dp? = null,
    appliesNavigationBarsPadding: Boolean = true
) {
    val config = LocalConfiguration.current
    val isTabletDevice = config.smallestScreenWidthDp >= 600

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val containerWidthDp = maxWidth.value.toDouble()
        LaunchedEffect(isTabletDevice, containerWidthDp) {
            if (containerWidthDp > 0.0) {
                model.updateLayoutMetrics(isTablet = isTabletDevice, containerWidthDp = containerWidthDp)
            }
        }

        val baseTheme = resolveNaviKeyboardTheme(
            skin = model.activeSkin,
            layoutClass = model.layoutClass,
            darkOverride = model.previewDarkOverride
        )
        val resolvedTheme = if (model.usesT9Grid) baseTheme.applyingT9CompactMetrics() else baseTheme

        val materialScheme = remember(resolvedTheme) { resolvedTheme.toMaterialColorScheme() }

        MaterialTheme(colorScheme = materialScheme) {
            CompositionLocalProvider(LocalNaviKeyboardTheme provides resolvedTheme) {
                ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = resolvedTheme.fontFamily)) {
                    val theme = currentNaviKeyboardTheme()
                    val showsT9Syllables = model.showsT9SyllableBar
                    val showsDictionaryPopup = model.activePanel == ToolbarPanel.DICTIONARY
                    val isMandarinMode = model.isMandarinMode
                    val baseBottomPadding = (bottomPadding ?: theme.dimensions.bottomPadding.dp).coerceAtLeast(6.dp)
                    val systemBottomInset = if (appliesNavigationBarsPadding) {
                        rememberImeSystemBottomInset()
                    } else {
                        0.dp
                    }
                    val effectiveBottomPadding = systemBottomInset + baseBottomPadding

                    LaunchedEffect(model) {
                        snapshotFlow { model.stateVersion }.collect { model.syncDisplayedCandidates() }
                    }

                    LaunchedEffect(
                        showsT9Syllables,
                        showsDictionaryPopup,
                        isMandarinMode,
                        baseTheme.skin,
                        model.layoutClass,
                        model.effectiveLetterLayout,
                        model.usesT9Grid
                    ) {
                        model.onPreferredHeightChange?.invoke(
                            model.controller.preferredHeight(baseTheme.dimensions)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.keyboardBackground)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 7.dp, bottom = effectiveBottomPadding),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (model.activePanel == ToolbarPanel.EMOJI) {
                                val emojiPanelHeight = theme.topBarHeight + 2.dp + theme.keysAreaHeight
                                EmojiKeyboardView(
                                    model = model,
                                    panelHeight = emojiPanelHeight
                                )
                            } else {
                                if (showsT9Syllables) {
                                    T9SyllableStripView(model = model)
                                }

                                TopBar(
                                    model = model,
                                    modifier = Modifier.zIndex(0f)
                                )

                                // 詞典框與反查狀態切換直接改變高度，不做高度動畫（對齊 iOS §5）
                                if (showsDictionaryPopup) {
                                    DictionaryPopupView(
                                        model = model,
                                        modifier = Modifier.zIndex(2f)
                                    )
                                }

                                val panelExpanded = model.isCandidatePanelExpanded
                                val keysAlpha by animateFloatAsState(
                                    targetValue = if (panelExpanded) 0f else 1f,
                                    animationSpec = tween(220),
                                    label = "keysAreaFade"
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .zIndex(if (model.t9FlickPopup != null) 3f else 1f)
                                ) {
                                    if (model.activePanel == ToolbarPanel.CLIPBOARD && !panelExpanded) {
                                        ClipboardPanelView(model = model)
                                    } else {
                                        KeyboardKeysView(
                                            model = model,
                                            modifier = Modifier.alpha(keysAlpha),
                                            appliesSystemGestureExclusion = appliesNavigationBarsPadding && !panelExpanded
                                        )
                                    }

                                    CandidatePanelOverlay(model = model)
                                }
                            }
                        }

                        VariantMenuOverlay(model = model, theme = theme)
                        CandidateDeleteMenuOverlay(model = model, theme = theme)
                    }
                }
            }
        }
    }
}

/**
 * 長按候選列／候選面板中的個人記憶詞時，自候選上方彈起的「刪脫」浮動按鈕。
 */
@Composable
private fun BoxScope.CandidateDeleteMenuOverlay(
    model: KeyboardViewModel,
    theme: NaviKeyboardTheme
) {
    val menu = model.candidateDeleteMenu ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    var containerWidthPx by remember { mutableStateOf(0f) }
    var containerHeightPx by remember { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .matchParentSize()
            .zIndex(20f)
            .onGloballyPositioned { coords ->
                origin = coords.boundsInRoot().topLeft
                containerWidthPx = coords.size.width.toFloat()
                containerHeightPx = coords.size.height.toFloat()
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { model.dismissCandidateDeleteMenu() }
            )
    ) {
        if (containerWidthPx <= 0f) return@Box
        val density = LocalDensity.current
        val pillWidthPx = with(density) { 96.dp.toPx() }
        val pillHeightPx = with(density) { 36.dp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }
        val gapPx = with(density) { 5.dp.toPx() }
        val minTopThresholdPx = with(density) { 24.dp.toPx() }

        val localLeft = menu.leftPx - origin.x
        val localTop = menu.topPx - origin.y
        val localMidX = localLeft + menu.widthPx * 0.5f
        val localBottom = localTop + menu.heightPx

        val targetLeft = (localMidX - pillWidthPx * 0.5f)
            .coerceIn(marginPx, (containerWidthPx - marginPx - pillWidthPx).coerceAtLeast(marginPx))
        val placesAbove = localTop >= minTopThresholdPx
        val desiredTop = if (placesAbove) {
            (localTop - gapPx - pillHeightPx).coerceAtLeast(with(density) { 2.dp.toPx() })
        } else {
            localBottom + gapPx
        }
        val targetTop = desiredTop.coerceIn(
            with(density) { 2.dp.toPx() },
            (containerHeightPx - pillHeightPx - with(density) { 8.dp.toPx() }).coerceAtLeast(with(density) { 2.dp.toPx() })
        )

        val deleteColor = Color(0xFFE53935)
        Row(
            modifier = Modifier
                .offset { IntOffset(targetLeft.roundToInt(), targetTop.roundToInt()) }
                .height(36.dp)
                .widthIn(min = 96.dp)
                .shadow(elevation = 8.dp, shape = CircleShape, ambientColor = theme.keyShadowColor)
                .clip(CircleShape)
                .background(color = theme.variantMenuFill, shape = CircleShape)
                .border(width = 0.8.dp, color = theme.keyBorderColor, shape = CircleShape)
                .clickable { model.confirmDeleteUserMemoryCandidate() }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = deleteColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = NaviI18n.text("刪脫", model.uiScript),
                fontSize = 15.sp,
                fontFamily = theme.fontFamily,
                fontWeight = FontWeight.SemiBold,
                color = deleteColor
            )
        }
    }
}

@Composable
private fun CandidatePanelOverlay(model: KeyboardViewModel) {
    AnimatedVisibility(
        visible = model.isCandidatePanelExpanded,
        enter = expandVertically(
            expandFrom = Alignment.Top,
            animationSpec = tween(220)
        ) + fadeIn(animationSpec = tween(220)),
        exit = shrinkVertically(
            shrinkTowards = Alignment.Top,
            animationSpec = tween(220)
        ) + fadeOut(animationSpec = tween(220))
    ) {
        CandidatePanel(model = model)
    }
}

@Composable
private fun BoxScope.VariantMenuOverlay(
    model: KeyboardViewModel,
    theme: NaviKeyboardTheme
) {
    val menu = model.variantMenu
    var origin by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .matchParentSize()
            .onGloballyPositioned { coords ->
                origin = coords.boundsInRoot().topLeft
                model.keyboardWidthPx = coords.size.width.toFloat()
            }
    ) {
        if (menu == null) return@Box
        val layout = model.variantMenuLayout() ?: return@Box
        val density = LocalDensity.current
        val shape = RoundedCornerShape(theme.keyCornerRadius + 5.dp)

        Row(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (layout.leftPx - origin.x).roundToInt(),
                        (layout.topPx - origin.y).roundToInt()
                    )
                }
                .width(with(density) { layout.widthPx.toDp() })
                .height(with(density) { layout.heightPx.toDp() })
                .background(color = theme.variantMenuFill, shape = shape)
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            menu.items.forEachIndexed { index, item ->
                val selected = index == menu.selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(
                            color = if (selected) theme.variantMenuSelectedFill else Color.Transparent,
                            shape = RoundedCornerShape(theme.keyCornerRadius)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item,
                        fontSize = 20.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        color = if (selected) theme.accentTextColor else theme.primaryTextColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * 九鍵組字期間獨立排在候選欄正上方的橫向「選讀音列」（對齊 iOS 原生九鍵樣式，如按 64 顯示 `mi  ni  ng  m  n  o`）：
 * 點選任一讀音即鎖定首段拼音並自動插入 `'` 分隔符；配合左下角「選拼音」鍵可循環高亮並即時預覽對應候選，再點候選或按「選定」空白鍵一鍵鎖定。
 */
@Composable
fun T9SyllableStripView(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    val theme = currentNaviKeyboardTheme()
    val options = model.syllableOptions
    val isSelecting = model.isSelectingSyllable
    val highlightedIdx = model.highlightedSyllableIndex
    val listState = rememberLazyListState()

    LaunchedEffect(options.firstOrNull()?.id) {
        if (options.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(isSelecting, highlightedIdx, options.size) {
        if (isSelecting && highlightedIdx in options.indices) {
            listState.animateScrollToItem(highlightedIdx)
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .height(theme.t9SyllableBarHeight),
        contentPadding = PaddingValues(horizontal = theme.horizontalPadding + 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(
            items = options,
            key = { index, opt -> "${index}_${opt.id}" }
        ) { index, option ->
            val isHighlighted = isSelecting && index == highlightedIdx
            Box(
                modifier = Modifier
                    .height(26.dp)
                    .clip(CircleShape)
                    .let { mod ->
                        if (isHighlighted) {
                            mod.background(color = theme.capsuleFill, shape = CircleShape)
                                .let { m ->
                                    if (theme.capsuleBorderColor != Color.Transparent) {
                                        m.border(1.dp, theme.capsuleBorderColor, CircleShape)
                                    } else m
                                }
                        } else mod
                    }
                    .clickable { model.selectSyllableOption(option) }
                    .semantics { contentDescription = "拼音：${option.text}" }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option.text,
                    fontSize = 15.5.sp,
                    fontFamily = NaviFonts.latinSans,
                    fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isHighlighted) theme.primaryCandidateTextColor else theme.primaryTextColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * 計算 Android `InputMethodService` 在 Edge-to-Edge（API 35+ 強制）與手勢／三鍵導覽下的安全底部留白。
 */
@Composable
private fun rememberImeSystemBottomInset(): Dp {
    val view = LocalView.current
    val density = LocalDensity.current

    val composeNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val composeGestureBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val composeTappableBottom = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()

    var rootBottomPx by remember { mutableStateOf(0) }

    DisposableEffect(view) {
        fun updateFromRoot(insets: WindowInsetsCompat?) {
            val resolved = insets ?: ViewCompat.getRootWindowInsets(view) ?: return
            val bars = resolved.getInsets(
                WindowInsetsCompat.Type.navigationBars() or
                    WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.tappableElement()
            ).bottom
            val gestures = resolved.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
            rootBottomPx = maxOf(bars, gestures)
        }
        updateFromRoot(null)
        val listener = androidx.core.view.OnApplyWindowInsetsListener { _, windowInsets ->
            updateFromRoot(windowInsets)
            windowInsets
        }
        ViewCompat.setOnApplyWindowInsetsListener(view, listener)
        view.requestApplyInsets()
        onDispose {
            ViewCompat.setOnApplyWindowInsetsListener(view, null)
        }
    }

    val rootBottomDp = with(density) { rootBottomPx.toDp() }
    val reportedBottom = maxOf(composeNavBottom, composeGestureBottom, composeTappableBottom, rootBottomDp)
    if (reportedBottom <= 0.dp) {
        return 0.dp
    }

    val imeBarFrameDp = remember(view.resources) {
        resolveSystemImeBarFrameHeightDp(view.resources)
    }
    return maxOf(reportedBottom, imeBarFrameDp)
}

private fun resolveSystemImeBarFrameHeightDp(resources: Resources): Dp {
    return runCatching {
        @Suppress("DiscouragedApi")
        val resId = resources.getIdentifier("navigation_bar_frame_height", "dimen", "android")
        if (resId != 0) {
            val px = resources.getDimensionPixelSize(resId)
            val dp = px / resources.displayMetrics.density
            if (dp in 36f..72f) dp.dp else 48.dp
        } else {
            48.dp
        }
    }.getOrDefault(48.dp)
}
