package org.noadiah.navi.open.ui.keyboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.R
import org.noadiah.navi.open.core.Candidate
import org.noadiah.navi.open.core.CandidateKind
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.ReverseLookupBlock
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.ToolbarPanel
import org.noadiah.navi.open.core.codePointLen
import org.noadiah.navi.open.core.toCodePointStrings
import org.noadiah.navi.open.ui.NaviFonts
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 鍵盤頂欄：空閒時顯示工具列（左 4 顆固定寬度圖標 + Spacer + 右側收起鍵盤），組字時顯示候選詞，上屏後顯示聯想詞與語義 Emoji。
 */
@Composable
fun TopBar(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    val theme = currentNaviKeyboardTheme()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(theme.topBarHeight)
            .padding(horizontal = theme.horizontalPadding),
        contentAlignment = Alignment.CenterStart
    ) {
        when {
            model.showsKaomoji -> PredictionTopBarContent(model = model, theme = theme)
            model.englishMode -> ToolbarTopBarContent(model = model, theme = theme)
            model.isComposing -> ComposingTopBarContent(model = model, theme = theme)
            model.candidates.isNotEmpty() && (model.activePanel == null || (model.activePanel == ToolbarPanel.DICTIONARY && model.isMandarinMode)) ->
                PredictionTopBarContent(model = model, theme = theme)
            else -> ToolbarTopBarContent(model = model, theme = theme)
        }
    }
}

@Composable
private fun ComposingTopBarContent(
    model: KeyboardViewModel,
    theme: NaviKeyboardTheme
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Center
        ) {
            if (model.showsPreeditInBar) {
                PreeditView(
                    selectedText = model.preeditSelectedText,
                    readingText = model.preeditReading,
                    theme = theme,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            CandidateStrip(
                model = model,
                highlightsPrimary = true
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(theme.separatorColor)
        )

        CandidateExpandButton(
            isExpanded = model.isCandidatePanelExpanded,
            script = model.uiScript,
            theme = theme,
            onClick = { model.toggleCandidatePanel() }
        )
    }
}

@Composable
private fun PredictionTopBarContent(
    model: KeyboardViewModel,
    theme: NaviKeyboardTheme
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 18.dp, color = theme.primaryTextColor),
                    onClick = { model.dismissPredictions() }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = NaviI18n.text("返回工具列", model.uiScript),
                tint = theme.secondaryTextColor,
                modifier = Modifier.size(22.dp)
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(theme.separatorColor)
        )

        Box(modifier = Modifier.weight(1f)) {
            CandidateStrip(
                model = model,
                highlightsPrimary = false
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(theme.separatorColor)
        )

        CandidateExpandButton(
            isExpanded = model.isCandidatePanelExpanded,
            script = model.uiScript,
            theme = theme,
            onClick = { model.toggleCandidatePanel() }
        )
    }
}

@Composable
private fun ToolbarTopBarContent(
    model: KeyboardViewModel,
    theme: NaviKeyboardTheme
) {
    val clipActive = model.activePanel == ToolbarPanel.CLIPBOARD
    val dictActive = model.activePanel == ToolbarPanel.DICTIONARY
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarIcon(
            icon = Icons.Outlined.Settings,
            iconSize = 20.dp,
            label = NaviI18n.text("設定", model.uiScript),
            theme = theme,
            onClick = {
                model.feedback.uiTap()
                NaviSettingsStore.defaults.setBoolean(NaviSettingsKey.openSettingsRequested, true)
                model.onOpenSettings?.invoke()
            }
        )
        ToolbarIcon(
            text = when {
                model.englishMode -> "A"
                model.script == ScriptOutput.TRADITIONAL -> "繁"
                else -> "简"
            },
            label = NaviI18n.text("繁簡切換", model.uiScript),
            theme = theme,
            onClick = { model.toggleScript() }
        )
        ToolbarIcon(
            icon = if (clipActive) Icons.Filled.ContentPaste else Icons.Outlined.ContentPaste,
            iconSize = 19.dp,
            label = NaviI18n.text("剪貼簿", model.uiScript),
            isActive = clipActive,
            theme = theme,
            onClick = { model.togglePanel(ToolbarPanel.CLIPBOARD) }
        )
        ToolbarIcon(
            icon = if (dictActive) Icons.AutoMirrored.Filled.LibraryBooks else Icons.AutoMirrored.Outlined.LibraryBooks,
            iconSize = 20.dp,
            label = NaviI18n.text("詞庫", model.uiScript),
            isActive = dictActive,
            theme = theme,
            onClick = { model.togglePanel(ToolbarPanel.DICTIONARY) }
        )
        ToolbarIcon(
            customIcon = { tint ->
                MandarinModeSwitchSymbol(tint = tint, modifier = Modifier.size(18.5.dp))
            },
            label = NaviI18n.text("普通話切換", model.uiScript),
            isActive = model.isMandarinMode,
            badgeText = "beta",
            theme = theme,
            onClick = { model.toggleMandarinMode() }
        )
        Spacer(modifier = Modifier.weight(1f))
        ToolbarIcon(
            icon = Icons.Outlined.KeyboardHide,
            iconSize = 20.dp,
            label = NaviI18n.text("收起鍵盤", model.uiScript),
            theme = theme,
            onClick = {
                model.feedback.uiTap()
                model.onDismissKeyboard?.invoke()
            }
        )
    }
}

@Composable
fun PreeditView(
    selectedText: String,
    readingText: String,
    theme: NaviKeyboardTheme,
    modifier: Modifier = Modifier
) {
    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = theme.primaryTextColor)) {
            append(selectedText)
        }
        withStyle(SpanStyle(color = theme.secondaryTextColor)) {
            append(readingText)
        }
    }
    Text(
        text = annotated,
        fontSize = 13.sp,
        fontFamily = NaviFonts.latinSans,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(vertical = 1.dp)
    )
}

private fun Modifier.reportsHold(model: KeyboardViewModel): Modifier =
    this.pointerInput(model) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            model.setStripHeld(true)
            waitForUpOrCancellation(pass = PointerEventPass.Initial)
            model.setStripHeld(false)
        }
    }

/** 僅對非 Emoji 的 `.Mandarin` 候選顯示上海話讀音標註；`.English` 與 Emoji 嚴格抑制。 */
private fun displayWuReadingForCandidate(candidate: Candidate, showsWuReading: Boolean): String? {
    if (!showsWuReading || candidate.kind != CandidateKind.Mandarin || candidate.isEmoji) return null
    val wu = candidate.wuReading
    return if (wu.isNullOrEmpty()) null else wu
}

@Composable
fun CandidateStrip(
    model: KeyboardViewModel,
    highlightsPrimary: Boolean = true
) {
    val listState = rememberLazyListState()
    val rawCandidates = model.candidates
    val isKaomoji = model.showsKaomoji
    val candidates = remember(rawCandidates, isKaomoji) {
        if (isKaomoji) rawCandidates else rawCandidates.distinctBy { it.id }
    }
    val primaryId = if (highlightsPrimary) candidates.firstOrNull()?.id else null
    val isMandarinMode = model.isMandarinMode
    val showsWuReading = isMandarinMode && model.showWuReadingInMandarin

    LaunchedEffect(model.rawInput) {
        if (candidates.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(listState, candidates) {
        snapshotFlow { listState.layoutInfo to listState.isScrollInProgress }.collect { (info, scrolling) ->
            model.setStripScrolling(scrolling)
            val visible = info.visibleItemsInfo
            var count = 0
            if (visible.isNotEmpty() && visible.first().index == 0) {
                for (item in visible) {
                    if (item.offset + item.size <= info.viewportEndOffset) count += 1 else break
                }
            }
            model.updateStripVisibility(candidates.take(count).map { it.id })
        }
    }

    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .height(if (showsWuReading) 42.dp else 40.dp)
            .reportsHold(model),
        contentPadding = PaddingValues(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(
            items = candidates,
            key = { index, candidate -> if (isKaomoji) "kmj_${index}_${candidate.id}" else candidate.id }
        ) { index, candidate ->
            CandidateChip(
                candidate = candidate,
                isPrimary = if (isKaomoji) (highlightsPrimary && index == 0) else (candidate.id == primaryId),
                hidesMandarinBadge = isMandarinMode,
                showsWuReading = showsWuReading,
                onClick = { model.select(candidate) },
                onLongPressUserMemory = if (candidate.isUserMemory) {
                    { rect -> model.presentCandidateDeleteMenu(candidate, rect) }
                } else {
                    null
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CandidateChip(
    candidate: Candidate,
    isPrimary: Boolean,
    hidesMandarinBadge: Boolean = false,
    showsWuReading: Boolean = false,
    onClick: () -> Unit,
    onLongPressUserMemory: ((Rect) -> Unit)? = null
) {
    val theme = currentNaviKeyboardTheme()
    val condensedFont = remember { NaviFonts.latinCondensed() }
    val shape = CircleShape
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var chipBounds by remember(candidate.id) { mutableStateOf<Rect?>(null) }
    val activeWu = displayWuReadingForCandidate(candidate, showsWuReading)
    val showsBadge = !hidesMandarinBadge && candidate.kind == CandidateKind.Mandarin
    val a11yLabel = when {
        activeWu != null -> "${candidate.text}，$activeWu"
        showsBadge -> "${candidate.text}，普通話"
        else -> candidate.text
    }

    Box(
        modifier = Modifier
            .height(if (showsWuReading) 40.dp else 34.dp)
            .onGloballyPositioned { chipBounds = it.boundsInRoot() }
            .let { mod ->
                when {
                    pressed -> mod.background(color = theme.pressedKeyFill, shape = shape)
                    isPrimary -> mod
                        .background(color = theme.primaryCandidateFill, shape = shape)
                        .let { m ->
                            if (theme.primaryCandidateBorderColor != Color.Transparent) {
                                m.border(1.dp, theme.primaryCandidateBorderColor, shape)
                            } else m
                        }
                    else -> mod
                }
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPressUserMemory?.let { handler ->
                    { chipBounds?.let { handler(it) } }
                }
            )
            .semantics { contentDescription = a11yLabel }
            .padding(horizontal = if (showsWuReading) 11.dp else 13.dp),
        contentAlignment = Alignment.Center
    ) {
        if (showsWuReading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(top = 0.5.dp, bottom = 1.5.dp)
            ) {
                Text(
                    text = candidate.text,
                    fontSize = 16.5.sp,
                    lineHeight = 18.5.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = if (isPrimary) FontWeight.Medium else FontWeight.Normal,
                    color = if (isPrimary) theme.primaryCandidateTextColor else theme.primaryTextColor,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    )
                )
                Text(
                    text = activeWu ?: " ",
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    fontFamily = condensedFont,
                    color = if (isPrimary) theme.primaryCandidateTextColor.copy(alpha = 0.78f) else theme.secondaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = true)
                    ),
                    modifier = Modifier
                        .widthIn(max = 112.dp)
                        .alpha(if (activeWu == null) 0f else 1f)
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = candidate.text,
                    fontSize = 19.5.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = if (isPrimary) FontWeight.Medium else FontWeight.Normal,
                    color = if (isPrimary) theme.primaryCandidateTextColor else theme.primaryTextColor
                )
                if (showsBadge) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "普",
                        fontSize = 11.sp,
                        color = if (isPrimary) theme.primaryCandidateTextColor.copy(alpha = 0.78f) else theme.secondaryTextColor
                    )
                }
            }
        }
    }
}

/**
 * 展開的候選面板，支援手機 5 欄、平板豎屏 8 欄、平板橫屏 10 欄，並採每頁 60 條增量載入保護字型快取記憶體。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CandidatePanel(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    if (model.showsKaomoji) {
        KaomojiPanel(model = model, modifier = modifier)
        return
    }
    val theme = currentNaviKeyboardTheme()
    val condensedFont = remember { NaviFonts.latinCondensed() }
    val cols = theme.dimensions.layoutClass.candidatePanelColumns
    val rowHeight = theme.dimensions.layoutClass.candidatePanelRowHeight.dp
    val scrollState = rememberScrollState()
    val allCandidates = model.panelCandidates
    var visibleLimit by remember(model.rawInput) { mutableIntStateOf(60) }
    val hidesMandarinBadge = model.isMandarinMode
    val showsWuReading = model.isMandarinMode && model.showWuReadingInMandarin

    val nearBottom by remember {
        derivedStateOf {
            scrollState.maxValue > 0 && scrollState.value >= scrollState.maxValue - 180
        }
    }
    LaunchedEffect(nearBottom, allCandidates.size) {
        if (nearBottom && visibleLimit < allCandidates.size) {
            visibleLimit = min(allCandidates.size, visibleLimit + 60)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(theme.keysAreaHeight)
            .reportsHold(model)
            .verticalScroll(scrollState)
            .padding(horizontal = theme.horizontalPadding)
    ) {
        CandidateFlowGrid(columnsCount = cols, rowHeight = rowHeight) {
            for (candidate in allCandidates.take(visibleLimit)) {
                var cellBounds by remember(candidate.id) { mutableStateOf<Rect?>(null) }
                val activeWu = displayWuReadingForCandidate(candidate, showsWuReading)
                Box(
                    modifier = Modifier
                        .height(rowHeight)
                        .onGloballyPositioned { cellBounds = it.boundsInRoot() }
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            onClick = { model.select(candidate) },
                            onLongClick = if (candidate.isUserMemory) {
                                { cellBounds?.let { model.presentCandidateDeleteMenu(candidate, it) } }
                            } else {
                                null
                            }
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (showsWuReading) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(bottom = 1.dp)
                        ) {
                            Text(
                                text = candidate.text,
                                fontSize = 18.sp,
                                lineHeight = 20.sp,
                                fontFamily = theme.fontFamily,
                                color = theme.primaryTextColor,
                                maxLines = 1,
                                softWrap = false,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                )
                            )
                            Text(
                                text = activeWu ?: " ",
                                fontSize = 10.5.sp,
                                lineHeight = 13.5.sp,
                                fontFamily = condensedFont,
                                color = theme.secondaryTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = true)
                                ),
                                modifier = Modifier
                                    .widthIn(max = 104.dp)
                                    .alpha(if (activeWu == null) 0f else 1f)
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = candidate.text,
                                fontSize = 21.sp,
                                fontFamily = theme.fontFamily,
                                color = theme.primaryTextColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (!hidesMandarinBadge && candidate.kind == CandidateKind.Mandarin) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "普",
                                    fontSize = 11.sp,
                                    color = theme.secondaryTextColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KaomojiPanel(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    val theme = currentNaviKeyboardTheme()
    val cols = theme.dimensions.layoutClass.candidatePanelColumns
    val rowHeight = theme.dimensions.layoutClass.candidatePanelRowHeight.dp
    val scrollState = rememberScrollState()
    val measurer = rememberTextMeasurer()
    val entries = model.panelCandidates
    var visibleLimit by remember(entries.size) { mutableIntStateOf(60) }

    val nearBottom by remember {
        derivedStateOf {
            scrollState.maxValue > 0 && scrollState.value >= scrollState.maxValue - 180
        }
    }
    LaunchedEffect(nearBottom, entries.size) {
        if (nearBottom && visibleLimit < entries.size) {
            visibleLimit = min(entries.size, visibleLimit + 60)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(theme.keysAreaHeight)
            .reportsHold(model)
            .verticalScroll(scrollState)
            .padding(horizontal = theme.horizontalPadding)
    ) {
        val colWidthPx = with(LocalDensity.current) { maxWidth.toPx() } / cols.toFloat()
        val sliced = entries.take(visibleLimit)
        val rows = remember(sliced, colWidthPx, cols) {
            kaomojiRows(sliced, colWidthPx, measurer, columns = cols)
        }
        Column {
            for (row in rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (cell in row) {
                        Box(
                            modifier = Modifier
                                .width(with(LocalDensity.current) { (colWidthPx * cell.span).toDp() })
                                .height(rowHeight)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = { model.select(cell.candidate) }),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cell.candidate.text,
                                fontSize = cell.fontSizeSp.sp,
                                color = theme.primaryTextColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class KaomojiCell(
    val candidate: Candidate,
    val span: Int,
    val fontSizeSp: Float
)

private fun kaomojiRows(
    candidates: List<Candidate>,
    colWidthPx: Float,
    measurer: TextMeasurer,
    columns: Int = 5,
    baseFontSp: Float = 21f,
    minFontSp: Float = 9f
): List<List<KaomojiCell>> {
    if (colWidthPx <= 0f) return emptyList()
    val rows = mutableListOf<List<KaomojiCell>>()
    var current = mutableListOf<KaomojiCell>()
    var used = 0
    for (candidate in candidates) {
        val ideal = runCatching {
            measurer.measure(
                text = candidate.text,
                style = TextStyle(fontSize = baseFontSp.sp),
                maxLines = 1,
                softWrap = false
            ).size.width.toFloat()
        }.getOrDefault(0f)
        val span = min(columns, max(1, ceil(ideal / colWidthPx).toInt()))
        val cellWidthPx = colWidthPx * span
        var fontSp = baseFontSp
        if (ideal > cellWidthPx) {
            while (fontSp > minFontSp) {
                fontSp -= 0.5f
                val width = runCatching {
                    measurer.measure(
                        text = candidate.text,
                        style = TextStyle(fontSize = fontSp.sp),
                        maxLines = 1,
                        softWrap = false
                    ).size.width.toFloat()
                }.getOrDefault(0f)
                if (width <= cellWidthPx) break
            }
        }
        if (used + span > columns && current.isNotEmpty()) {
            rows.add(current)
            current = mutableListOf()
            used = 0
        }
        current.add(KaomojiCell(candidate, span, fontSp))
        used += span
    }
    if (current.isNotEmpty()) rows.add(current)
    return rows
}

@Composable
fun CandidateFlowGrid(
    columnsCount: Int = 5,
    rowHeight: Dp = 48.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val totalWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else 1080
        val cols = max(columnsCount, 1)
        val colWidth = max(totalWidth / cols, 1)
        val rowHeightPx = rowHeight.roundToPx()

        val intrinsicWidths = measurables.map {
            runCatching { it.maxIntrinsicWidth(rowHeightPx) }.getOrDefault(0)
        }

        data class PlacedItem(val index: Int, val span: Int)
        val rows = mutableListOf<List<PlacedItem>>()
        var currentRow = mutableListOf<PlacedItem>()
        var usedCols = 0

        for (idx in measurables.indices) {
            val ideal = intrinsicWidths[idx]
            val neededSpan = min(cols, max(1, ceil(ideal.toDouble() / colWidth.toDouble()).toInt()))
            if (usedCols + neededSpan > cols && currentRow.isNotEmpty()) {
                rows.add(currentRow)
                currentRow = mutableListOf()
                usedCols = 0
            }
            currentRow.add(PlacedItem(idx, neededSpan))
            usedCols += neededSpan
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
        }

        val placeables = arrayOfNulls<androidx.compose.ui.layout.Placeable>(measurables.size)
        val rowWidths = arrayOfNulls<FloatArray>(rows.size)
        for ((rowIndex, row) in rows.withIndex()) {
            val spanTotal = row.sumOf { it.span }
            val isLastRow = rowIndex == rows.lastIndex
            val widths = FloatArray(row.size)
            for ((i, item) in row.withIndex()) {
                widths[i] = if (!isLastRow && spanTotal in 1 until cols) {
                    (totalWidth.toFloat() * item.span) / spanTotal
                } else {
                    item.span * colWidth.toFloat()
                }
            }
            rowWidths[rowIndex] = widths
            for ((i, item) in row.withIndex()) {
                placeables[item.index] = measurables[item.index].measure(
                    Constraints.fixed(widths[i].toInt().coerceAtLeast(1), rowHeightPx)
                )
            }
        }

        val totalHeight = max(rows.size, 1) * rowHeightPx
        layout(totalWidth, totalHeight) {
            for ((rowIndex, row) in rows.withIndex()) {
                val y = rowIndex * rowHeightPx
                val widths = rowWidths[rowIndex] ?: continue
                var x = 0f
                for ((i, item) in row.withIndex()) {
                    placeables[item.index]?.placeRelative(x = x.toInt(), y = y)
                    x += widths[i]
                }
            }
        }
    }
}

@Composable
fun CandidateExpandButton(
    isExpanded: Boolean,
    script: ScriptOutput,
    theme: NaviKeyboardTheme,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 19.dp, color = theme.primaryTextColor),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(color = theme.functionKeyFill, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = NaviI18n.text(if (isExpanded) "收起候選" else "展開候選", script),
                tint = theme.primaryTextColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * 雙層重疊交集虛線方框圖示（對齊 iOS `square.on.square.intersection.dashed`），供鍵盤工具列與設定頁說明共用。
 */
@Composable
fun MandarinModeSwitchSymbol(
    tint: Color,
    modifier: Modifier = Modifier.size(18.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokePx = w * 0.088f
        val cornerPx = w * 0.145f
        val backOrigin = Offset(w * 0.08f, h * 0.08f)
        val backSize = Size(w * 0.56f, h * 0.56f)
        val frontOrigin = Offset(w * 0.36f, h * 0.36f)
        val frontSize = Size(w * 0.56f, h * 0.56f)

        // 左上方塊（僅繪製不落入右下方塊內部的上／左外框）
        drawRoundRect(
            color = tint,
            topLeft = backOrigin,
            size = backSize,
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )
        // 右下方塊完整外框
        drawRoundRect(
            color = tint,
            topLeft = frontOrigin,
            size = frontSize,
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )
        // 中間交集區斜向虛線紋理
        val dash = PathEffect.dashPathEffect(floatArrayOf(w * 0.075f, w * 0.065f), 0f)
        val ix1 = frontOrigin.x + strokePx * 0.8f
        val iy1 = frontOrigin.y + strokePx * 0.8f
        val ix2 = backOrigin.x + backSize.width - strokePx * 0.8f
        val iy2 = backOrigin.y + backSize.height - strokePx * 0.8f
        if (ix2 > ix1 && iy2 > iy1) {
            drawLine(
                color = tint.copy(alpha = 0.82f),
                start = Offset(ix1, (iy1 + iy2) * 0.5f),
                end = Offset((ix1 + ix2) * 0.5f, iy1),
                strokeWidth = strokePx * 0.78f,
                pathEffect = dash
            )
            drawLine(
                color = tint.copy(alpha = 0.82f),
                start = Offset(ix1, iy2),
                end = Offset(ix2, iy1),
                strokeWidth = strokePx * 0.78f,
                pathEffect = dash
            )
            drawLine(
                color = tint.copy(alpha = 0.82f),
                start = Offset((ix1 + ix2) * 0.5f, iy2),
                end = Offset(ix2, (iy1 + iy2) * 0.5f),
                strokeWidth = strokePx * 0.78f,
                pathEffect = dash
            )
        }
    }
}

@Composable
fun ToolbarIcon(
    icon: ImageVector? = null,
    customIcon: (@Composable (Color) -> Unit)? = null,
    iconSize: Dp = 20.dp,
    iconWidth: Dp? = null,
    iconHeight: Dp? = null,
    text: String? = null,
    label: String,
    isActive: Boolean = false,
    badgeText: String? = null,
    theme: NaviKeyboardTheme,
    onClick: () -> Unit
) {
    val inactiveColor = theme.toolbarTintColor ?: theme.secondaryTextColor
    val tint = if (isActive) theme.activeFunctionTextColor else inactiveColor
    val extraTrailingWidth = if (badgeText == null) 0.dp else 13.dp
    val totalWidth = 46.dp + extraTrailingWidth
    val activePillShape = if (badgeText != null) RoundedCornerShape(10.dp) else CircleShape

    Box(
        modifier = Modifier
            .width(totalWidth)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 22.dp, color = theme.primaryTextColor),
                onClick = onClick
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(if (badgeText != null) 40.dp + extraTrailingWidth else 36.dp)
                    .height(36.dp)
                    .background(color = theme.activeFunctionKeyFill, shape = activePillShape)
            )
        }
        Box(
            modifier = Modifier
                .width(46.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            when {
                customIcon != null -> customIcon(tint)
                icon != null -> {
                    val sizeMod = if (iconWidth != null && iconHeight != null) {
                        Modifier.size(width = iconWidth, height = iconHeight)
                    } else {
                        Modifier.size(iconSize)
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = sizeMod
                    )
                }
                text != null -> {
                    Text(
                        text = text,
                        fontSize = 17.5.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = tint,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            )
                        )
                    )
                }
            }
        }
        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(40.dp + extraTrailingWidth)
                    .height(36.dp),
                contentAlignment = Alignment.BottomEnd
            ) {
                Text(
                    text = badgeText,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    color = tint,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    ),
                    modifier = Modifier.padding(end = 4.5.dp, bottom = 5.dp)
                )
            }
        }
    }
}

private enum class ClipboardSubTab {
    HISTORY,
    PINNED
}

/**
 * 剪貼簿面板：
 * - 頂部「剪貼簿」與「鉚牢（數量）」雙膠囊切換（一般記錄為空而鉚牢非空時自動切至鉚牢）；
 * - 一般記錄支援一鍵鉚牢／取消鉚牢與單條刪除；
 * - 「鉚牢」欄永久保存，每列僅顯示單條刪除按鈕，「揩脫」按鈕僅於一般「剪貼簿」欄顯示。
 */
@Composable
fun ClipboardPanelView(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    val theme = currentNaviKeyboardTheme()
    fun t(key: String) = NaviI18n.text(key, model.uiScript)
    val historyItems = model.clipboardItems
    val pinnedItems = model.pinnedClipboardItems

    var subTab by remember {
        mutableStateOf(
            if (historyItems.isEmpty() && pinnedItems.isNotEmpty()) ClipboardSubTab.PINNED else ClipboardSubTab.HISTORY
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(theme.keysAreaHeight),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = theme.horizontalPadding + 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ClipboardTabPill(
                title = t("剪貼簿"),
                selected = subTab == ClipboardSubTab.HISTORY,
                theme = theme,
                onClick = {
                    model.feedback.uiTap()
                    subTab = ClipboardSubTab.HISTORY
                }
            )
            ClipboardTabPill(
                title = "${t("鉚牢")} (${pinnedItems.size})",
                selected = subTab == ClipboardSubTab.PINNED,
                theme = theme,
                onClick = {
                    model.feedback.uiTap()
                    subTab = ClipboardSubTab.PINNED
                }
            )

            Spacer(modifier = Modifier.weight(1f))

            if (subTab == ClipboardSubTab.HISTORY && historyItems.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(color = theme.capsuleFill, shape = CircleShape)
                        .clickable { model.clearClipboard() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = null,
                        tint = theme.secondaryTextColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = t("揩脫"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = theme.secondaryTextColor
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 15.dp, color = theme.primaryTextColor),
                        onClick = {
                            model.feedback.uiTap()
                            model.activePanel = null
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = t("關閉"),
                    tint = theme.secondaryTextColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        val rawActiveList = if (subTab == ClipboardSubTab.HISTORY) historyItems else pinnedItems
        val activeList = remember(rawActiveList) { rawActiveList.distinctBy { it.id } }
        if (activeList.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = if (subTab == ClipboardSubTab.PINNED) Icons.Outlined.PushPin else Icons.Default.ContentPaste,
                    contentDescription = null,
                    tint = theme.tertiaryTextColor,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = t(if (subTab == ClipboardSubTab.PINNED) "暫時嘸沒鉚牢內容" else "暫時嘸沒複製記錄"),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = theme.secondaryTextColor
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = t(
                        if (subTab == ClipboardSubTab.PINNED) {
                            "撳記錄旁邊个鉚釘，常用文字就會永遠留扗箇𡍲。"
                        } else {
                            "複製過个文字會自動記扗箇𡍲，撳一記就好貼進輸入框。"
                        }
                    ),
                    fontSize = 12.sp,
                    color = theme.tertiaryTextColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = theme.horizontalPadding + 4.dp,
                    end = theme.horizontalPadding + 4.dp,
                    bottom = 6.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items = activeList, key = { it.id }) { item ->
                    val isPinned = model.isClipboardItemPinned(item.text)
                    val cardShape = RoundedCornerShape(12.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(color = theme.characterKeyFill, shape = cardShape)
                            .border(
                                width = 0.7.dp,
                                color = theme.keyBorderColor,
                                shape = cardShape
                            )
                            .clickable { model.insertClipboardItem(item) }
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (subTab == ClipboardSubTab.PINNED) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = theme.accentTextColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = item.text,
                            fontSize = 15.sp,
                            fontFamily = theme.fontFamily,
                            color = theme.primaryTextColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 8.dp, bottom = 8.dp, end = 4.dp)
                        )
                        if (subTab == ClipboardSubTab.HISTORY) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(bounded = false, radius = 16.dp, color = theme.primaryTextColor),
                                        onClick = {
                                            model.toggleClipboardPin(item)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = t(if (isPinned) "取消鉚牢" else "鉚牢"),
                                    tint = if (isPinned) theme.accentTextColor else theme.secondaryTextColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 16.dp, color = theme.primaryTextColor),
                                    onClick = {
                                        if (subTab == ClipboardSubTab.PINNED) {
                                            model.removePinnedClipboardItem(item.id)
                                        } else {
                                            model.removeClipboardItem(item.id)
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = t("揩脫"),
                                tint = theme.secondaryTextColor,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardTabPill(
    title: String,
    selected: Boolean,
    theme: NaviKeyboardTheme,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(
                color = if (selected) theme.activeFunctionKeyFill else theme.capsuleFill,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) theme.activeFunctionTextColor else theme.secondaryTextColor
        )
    }
}

/**
 * 詞庫速查與普通話注音積木彈窗：
 * - 上海話模式：顯示搜尋列（支援內嵌拼音組字、T9 與候選條選詞）＋ 快捷查詢膠囊 ＋ 詞條結果列表；
 * - 普通話模式：直接打開「打漢語拼音...」注音積木面板，鍵盤走完整漢語拼音組字直接上屏，白框即時監聽選字並以積木塊（上標上海話讀音、下排漢字）流式排列與自動滾動。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictionaryPopupView(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    val theme = currentNaviKeyboardTheme()
    fun t(key: String) = NaviI18n.text(key, model.uiScript)
    val isMandarin = model.isMandarinMode
    val shape = RoundedCornerShape(14.dp)
    val popupHeight = theme.dictionaryHeight(isMandarin)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = theme.horizontalPadding + 2.dp)
            .padding(bottom = theme.dimensions.dictionaryPopupBottomPadding.dp)
            .height(popupHeight)
            .shadow(elevation = 4.dp, shape = shape, ambientColor = theme.keyShadowColor)
            .background(color = theme.characterKeyFill, shape = shape)
            .border(width = 0.8.dp, color = theme.keyBorderColor, shape = shape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isMandarin) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(theme.dictionaryReverseButtonHeight)
                    .background(color = theme.capsuleFill, shape = CircleShape)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = t("打漢語拼音..."),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = theme.secondaryTextColor
                )
            }

            val blocks = model.committedReverseLookupBlocks
            val blockScrollState = rememberScrollState()
            LaunchedEffect(blocks.size, blocks.lastOrNull()?.text) {
                if (blocks.isNotEmpty()) {
                    blockScrollState.animateScrollTo(blockScrollState.maxValue)
                }
            }

            if (blocks.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(blockScrollState)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (block in blocks) {
                        ReverseLookupBlockChip(block = block, theme = theme)
                    }
                }
            } else {
                Spacer(modifier = Modifier.fillMaxSize())
            }
        } else {
            val query = model.dictionaryQuery
            val markedText = model.dictionaryMarkedText
            val formattedQuery = model.formattedDictionaryQuery
            val results = model.dictionaryResults

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .background(color = theme.capsuleFill, shape = CircleShape)
                        .padding(start = 10.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = theme.secondaryTextColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (query.isEmpty() && markedText.isEmpty()) {
                        Text(
                            text = t("打拼音或貼漢字速查…"),
                            fontSize = 14.sp,
                            color = theme.secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        val combinedQuery = buildAnnotatedString {
                            if (formattedQuery.isNotEmpty()) {
                                withStyle(
                                    SpanStyle(
                                        color = theme.primaryTextColor,
                                        fontWeight = FontWeight.Medium
                                    )
                                ) {
                                    append(formattedQuery)
                                }
                            }
                            if (markedText.isNotEmpty()) {
                                withStyle(
                                    SpanStyle(
                                        color = theme.accentTextColor,
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = TextDecoration.Underline
                                    )
                                ) {
                                    append(markedText)
                                }
                            }
                        }
                        Text(
                            text = combinedQuery,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 13.dp, color = theme.primaryTextColor),
                                    onClick = {
                                        model.feedback.uiTap()
                                        model.setDictionaryQueryText("")
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = t("清空"),
                                tint = theme.secondaryTextColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                val ctx = model.contextLookupCandidate
                if (!ctx.isNullOrEmpty() && ctx != query) {
                    val ctxPreview = ctx.toCodePointStrings().take(3).joinToString("")
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(color = theme.capsuleFill, shape = CircleShape)
                            .clickable {
                                model.feedback.uiTap()
                                model.setDictionaryQueryText(ctx)
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${t("查")}「$ctxPreview」",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = theme.primaryTextColor
                        )
                    }
                }

                val clip = model.latestClipboardString
                if (!clip.isNullOrEmpty() && clip.codePointLen() <= 10 && clip != query) {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(color = theme.capsuleFill, shape = CircleShape)
                            .clickable {
                                model.feedback.uiTap()
                                model.setDictionaryQueryText(clip)
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentPaste,
                            contentDescription = null,
                            tint = theme.primaryTextColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = t("貼上"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = theme.primaryTextColor
                        )
                    }
                }
            }

            if (results.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = t("嘸沒尋着搭界詞條"),
                        fontSize = 14.sp,
                        color = theme.secondaryTextColor
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(items = results) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { model.selectDictionaryEntry(entry) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.text,
                                fontSize = 17.sp,
                                fontFamily = theme.fontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.primaryTextColor
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = entry.reading,
                                fontSize = 13.sp,
                                fontFamily = NaviFonts.latinCondensed(),
                                color = theme.secondaryTextColor,
                                modifier = Modifier
                                    .background(
                                        color = theme.capsuleFill,
                                        shape = RoundedCornerShape(5.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.5.dp)
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (!entry.comment.isNullOrEmpty()) {
                                Text(
                                    text = entry.comment!!,
                                    fontSize = 13.sp,
                                    color = theme.secondaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReverseLookupBlockChip(
    block: ReverseLookupBlock,
    theme: NaviKeyboardTheme
) {
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
        ) {
            Text(
                text = block.reading.ifEmpty { " " },
                fontSize = 11.5.sp,
                fontFamily = NaviFonts.latinCondensed(),
                color = theme.secondaryTextColor,
                maxLines = 1
            )
            Text(
                text = block.text,
                fontSize = 18.sp,
                fontFamily = theme.fontFamily,
                fontWeight = FontWeight.Medium,
                color = theme.primaryTextColor,
                maxLines = 1
            )
        }
    }
}
