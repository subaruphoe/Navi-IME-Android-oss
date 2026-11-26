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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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

        val resolvedTheme = resolveNaviKeyboardTheme(
            skin = model.activeSkin,
            layoutClass = model.layoutClass,
            darkOverride = model.previewDarkOverride
        )

        val materialScheme = remember(resolvedTheme) { resolvedTheme.toMaterialColorScheme() }

        MaterialTheme(colorScheme = materialScheme) {
            CompositionLocalProvider(LocalNaviKeyboardTheme provides resolvedTheme) {
                ProvideTextStyle(value = LocalTextStyle.current.copy(fontFamily = resolvedTheme.fontFamily)) {
                    val theme = currentNaviKeyboardTheme()
                    val showsDictionaryPopup = model.activePanel == ToolbarPanel.DICTIONARY
                    val isReverseLookup = model.isMandarinReverseLookup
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

                    LaunchedEffect(showsDictionaryPopup, isReverseLookup, theme.skin, model.layoutClass) {
                        model.onPreferredHeightChange?.invoke(
                            theme.dimensions.height(
                                showingDictionaryPopup = showsDictionaryPopup,
                                isReverseLookup = isReverseLookup
                            )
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
                                .padding(top = 6.dp, bottom = effectiveBottomPadding),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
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
                                    .zIndex(1f)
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

                        VariantMenuOverlay(model = model, theme = theme)
                    }
                }
            }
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
 * 計算 Android `InputMethodService` 在 Edge-to-Edge（API 35+ 強制）與手勢／三鍵導覽下的安全底部留白：
 * - 在手勢導覽模式下，`WindowInsets.navigationBars` 僅回報底部細手勢橫條高度（約 24dp），
 *   但系統展開軟鍵盤時會在底部繪製完整高度（`navigation_bar_frame_height`，標準為 48dp）的 IME 工具列（左側收起 `⌄` 與右側切換輸入法 `🌐`）；
 * - 因此綜合讀取 `rootWindowInsets`（避免被 `InputMethodService` 父容器提前消費）、`navigationBars`、`mandatorySystemGestures`
 *   以及系統 `navigation_bar_frame_height`，確保三鍵導覽、手勢導覽與平板工作列皆不與最底排按鍵重疊，且底板背景自然延伸至螢幕最底緣。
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
