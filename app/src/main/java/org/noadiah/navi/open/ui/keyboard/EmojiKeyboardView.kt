package org.noadiah.navi.open.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.EmojiSymbols
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import org.noadiah.navi.open.R
import org.noadiah.navi.open.core.EmojiCatalog
import org.noadiah.navi.open.core.EmojiCategoryID
import org.noadiah.navi.open.core.EmojiSkinTonePopoverGeometry
import org.noadiah.navi.open.core.KeyAction
import org.noadiah.navi.open.core.KeyPoint
import org.noadiah.navi.open.core.KeyRect
import org.noadiah.navi.open.core.LetterLayout
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.ScriptOutput
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private data class SkinTonePopoverState(
    val base: String,
    val choices: List<String>,
    val geometry: EmojiSkinTonePopoverGeometry,
    val pressedCellMaxY: Double,
    val selectedIndex: Int
)

private data class EmojiGridSlot(
    val key: String,
    val category: EmojiCategoryID,
    val baseEmoji: String?
)

/**
 * 內建靜態資源驅動的 Emoji 鍵盤面板（對齊 iOS `EmojiKeyboardView.swift` 排列、分類與上方跟隨式膚色氣泡）：
 * - 標題列、橫向滾動網格與上方跟隨式膚色變體氣泡共處同一容器，第 0 列長按膚色氣泡亦完整浮於 Emoji 正上方絕不裁切；
 * - 膚色氣泡同時支援「按住滑動鬆手即選」與「長按彈出後點選變體」兩種原生操作；
 * - 底欄左側「滬／沪／ABC」一鍵返回原輸入鍵盤，中央 9 大分類圖示快速跳轉，右側刪除鍵支援單擊與按住連續刪除（絕不退回主鍵盤）。
 */
@Composable
fun EmojiKeyboardView(
    model: KeyboardViewModel,
    panelHeight: Dp,
    modifier: Modifier = Modifier
) {
    val theme = currentNaviKeyboardTheme()
    val density = LocalDensity.current
    val catalog = EmojiCatalog.shared
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val isPadFull = theme.dimensions.layoutClass.isPadFull
    val rowCount = if (isPadFull) 6 else 5

    var selectedCategory by remember { mutableStateOf(EmojiCategoryID.RECENTS) }
    var recentItems by remember { mutableStateOf(catalog.emojis(EmojiCategoryID.RECENTS)) }
    var skinRefreshToken by remember { mutableIntStateOf(0) }
    var activeSkinPopover by remember { mutableStateOf<SkinTonePopoverState?>(null) }
    var repeatDeleteJob by remember { mutableStateOf<Job?>(null) }
    var suppressScrollSync by remember { mutableStateOf(false) }
    var containerBoundsInRoot by remember { mutableStateOf(Rect.Zero) }

    fun t(key: String): String = NaviI18n.text(key, model.uiScript)

    DisposableEffect(Unit) {
        recentItems = catalog.emojis(EmojiCategoryID.RECENTS)
        selectedCategory = EmojiCategoryID.RECENTS
        onDispose {
            repeatDeleteJob?.cancel()
            repeatDeleteJob = null
            activeSkinPopover = null
        }
    }

    val gridData = remember(recentItems, rowCount) {
        val slots = ArrayList<EmojiGridSlot>(1900)
        val ranges = ArrayList<Pair<EmojiCategoryID, IntRange>>(EmojiCategoryID.entries.size)
        for (cat in EmojiCategoryID.entries) {
            val items = if (cat == EmojiCategoryID.RECENTS) recentItems else catalog.emojis(cat)
            if (items.isEmpty()) continue
            val startIdx = slots.size
            for ((i, emoji) in items.withIndex()) {
                slots.add(
                    EmojiGridSlot(
                        key = "${cat.rawValue}_$i",
                        category = cat,
                        baseEmoji = emoji
                    )
                )
            }
            val remainder = items.size % rowCount
            if (remainder != 0) {
                val padCount = rowCount - remainder
                repeat(padCount) { p ->
                    slots.add(
                        EmojiGridSlot(
                            key = "${cat.rawValue}_pad_$p",
                            category = cat,
                            baseEmoji = null
                        )
                    )
                }
            }
            ranges.add(cat to (startIdx until slots.size))
        }
        slots to ranges
    }

    val slots = gridData.first
    val categoryRanges = gridData.second

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling && activeSkinPopover != null) {
                    activeSkinPopover = null
                }
            }
    }

    LaunchedEffect(gridState, categoryRanges, rowCount) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.isScrollInProgress }
            .collect { (firstIdx, scrolling) ->
                if (suppressScrollSync && !scrolling) {
                    suppressScrollSync = false
                }
                if (!suppressScrollSync && categoryRanges.isNotEmpty()) {
                    val probeIdx = firstIdx + rowCount
                    val matched = categoryRanges.firstOrNull { probeIdx in it.second }?.first
                        ?: categoryRanges.lastOrNull { firstIdx >= it.second.first }?.first
                    if (matched != null && matched != selectedCategory) {
                        selectedCategory = matched
                    }
                }
            }
    }

    fun insertEmoji(emoji: String, base: String?) {
        model.feedback.candidateSelected()
        catalog.recordUsedEmoji(emoji, base = base)
        recentItems = catalog.emojis(EmojiCategoryID.RECENTS)
        model.session.insertLiteral(emoji)
    }

    val totalHeightVal = max(panelHeight.value, 180f)
    val bottomBarHeight = 36.dp
    val headerAreaHeightVal = if (isPadFull) 54f else 48f
    val containerHeightVal = max(150f, totalHeightVal - 36f - 3f)
    val gridHeightVal = max(102f, containerHeightVal - headerAreaHeightVal)
    val cellHeightVal = floor((gridHeightVal - (rowCount - 1) * 2f) / rowCount.toFloat())
    val cellWidth = (cellHeightVal + 4f).dp
    val emojiFontSp = min(29f, max(20f, cellHeightVal * 0.72f)).sp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(panelHeight)
    ) {
        val containerWidthDp = maxWidth.value.toDouble()

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // 1 + 2. 標題列 + 橫向 Emoji 網格 + 正上方跟隨式 6 色膚色變體氣泡共用容器
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(containerHeightVal.dp)
                    .onGloballyPositioned { containerBoundsInRoot = it.boundsInRoot() }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerAreaHeightVal.dp)
                        .padding(horizontal = theme.horizontalPadding + 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text(
                        text = t(selectedCategory.titleKey),
                        fontSize = 13.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.secondaryTextColor
                    )
                }

                LazyHorizontalGrid(
                    rows = GridCells.Fixed(rowCount),
                    state = gridState,
                    userScrollEnabled = activeSkinPopover == null,
                    modifier = Modifier
                        .offset(y = headerAreaHeightVal.dp)
                        .fillMaxWidth()
                        .height(gridHeightVal.dp),
                    contentPadding = PaddingValues(horizontal = theme.horizontalPadding + 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = slots,
                        key = { _, slot -> slot.key }
                    ) { _, slot ->
                        val baseEmoji = slot.baseEmoji
                        if (baseEmoji == null) {
                            Spacer(modifier = Modifier.width(cellWidth).height(cellHeightVal.dp))
                        } else {
                            skinRefreshToken
                            val isRecents = slot.category == EmojiCategoryID.RECENTS
                            val displayed = if (isRecents) baseEmoji else catalog.resolvedEmoji(baseEmoji)
                            var cellBoundsInRoot by remember(slot.key) { mutableStateOf(Rect.Zero) }

                            Box(
                                modifier = Modifier
                                    .width(cellWidth)
                                    .height(cellHeightVal.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .onGloballyPositioned { cellBoundsInRoot = it.boundsInRoot() }
                                    .semantics {
                                        contentDescription = displayed
                                        role = Role.Button
                                        onClick {
                                            insertEmoji(displayed, base = if (isRecents) null else baseEmoji)
                                            true
                                        }
                                    }
                                    .pointerInput(slot.key, isRecents, displayed, containerWidthDp, isPadFull) {
                                        val touchSlopPx = viewConfiguration.touchSlop
                                        val dragCommitDistPx = with(density) { 8.dp.toPx() }
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            if (activeSkinPopover != null) {
                                                val up = waitForUpOrCancellation()
                                                if (up != null) {
                                                    activeSkinPopover = null
                                                }
                                                return@awaitEachGesture
                                            }

                                            val choices = if (!isRecents) catalog.skinToneChoices(baseEmoji) else emptyList()
                                            var openedPopover: SkinTonePopoverState? = null
                                            var scrolledAway = false
                                            var draggedAfterOpen = false

                                            val longPressJob = if (choices.size > 1) {
                                                scope.launch {
                                                    delay(260L)
                                                    if (!scrolledAway && containerBoundsInRoot.width > 0f && cellBoundsInRoot.width > 0f) {
                                                        val relRect = with(density) {
                                                            KeyRect(
                                                                x = (cellBoundsInRoot.left - containerBoundsInRoot.left).toDp().value.toDouble(),
                                                                y = (cellBoundsInRoot.top - containerBoundsInRoot.top).toDp().value.toDouble(),
                                                                width = cellBoundsInRoot.width.toDp().value.toDouble(),
                                                                height = cellBoundsInRoot.height.toDp().value.toDouble()
                                                            )
                                                        }
                                                        val activeVariant = catalog.resolvedEmoji(baseEmoji)
                                                        val initIdx = choices.indexOf(activeVariant).takeIf { it >= 0 } ?: 0
                                                        val geo = EmojiSkinTonePopoverGeometry.compute(
                                                            cellRectInContainer = relRect,
                                                            containerWidth = containerWidthDp,
                                                            choiceCount = choices.size,
                                                            initialIndex = initIdx,
                                                            isPadFull = isPadFull
                                                        )
                                                        val state = SkinTonePopoverState(
                                                            base = baseEmoji,
                                                            choices = choices,
                                                            geometry = geo,
                                                            pressedCellMaxY = relRect.maxY,
                                                            selectedIndex = initIdx
                                                        )
                                                        openedPopover = state
                                                        activeSkinPopover = state
                                                        model.feedback.secondaryMenuOpened()
                                                    }
                                                }
                                            } else {
                                                null
                                            }

                                            var openOriginX = down.position.x
                                            var openOriginY = down.position.y
                                            var wasOpenLastEvent = false
                                            var released = false

                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    released = true
                                                    change.consume()
                                                    break
                                                }
                                                val curPop = openedPopover
                                                if (curPop == null) {
                                                    val dx = abs(change.position.x - down.position.x)
                                                    val dy = abs(change.position.y - down.position.y)
                                                    if (dx > touchSlopPx || dy > touchSlopPx) {
                                                        scrolledAway = true
                                                        longPressJob?.cancel()
                                                        break
                                                    }
                                                } else {
                                                    change.consume()
                                                    if (!wasOpenLastEvent) {
                                                        wasOpenLastEvent = true
                                                        openOriginX = change.position.x
                                                        openOriginY = change.position.y
                                                    }
                                                    val moveDist = hypot(
                                                        change.position.x - openOriginX,
                                                        change.position.y - openOriginY
                                                    )
                                                    if (moveDist >= dragCommitDistPx) {
                                                        draggedAfterOpen = true
                                                    }
                                                    val ptInContainer = with(density) {
                                                        KeyPoint(
                                                            x = (cellBoundsInRoot.left - containerBoundsInRoot.left + change.position.x).toDp().value.toDouble(),
                                                            y = (cellBoundsInRoot.top - containerBoundsInRoot.top + change.position.y).toDp().value.toDouble()
                                                        )
                                                    }
                                                    val nextIdx = curPop.geometry.slotIndex(
                                                        forContainerPoint = ptInContainer,
                                                        pressedCellMaxY = curPop.pressedCellMaxY
                                                    )
                                                    if (nextIdx != null && nextIdx != curPop.selectedIndex) {
                                                        draggedAfterOpen = true
                                                        val updated = curPop.copy(selectedIndex = nextIdx)
                                                        openedPopover = updated
                                                        activeSkinPopover = updated
                                                        model.feedback.secondaryMenuSelectionChanged()
                                                    }
                                                }
                                            }

                                            longPressJob?.cancel()
                                            val finalPop = openedPopover
                                            if (finalPop != null) {
                                                if (released && draggedAfterOpen) {
                                                    val picked = finalPop.choices.getOrNull(finalPop.selectedIndex)
                                                    activeSkinPopover = null
                                                    if (picked != null) {
                                                        insertEmoji(picked, base = finalPop.base)
                                                        skinRefreshToken += 1
                                                    }
                                                } else if (!released) {
                                                    activeSkinPopover = null
                                                }
                                            } else if (released && !scrolledAway) {
                                                insertEmoji(displayed, base = if (isRecents) null else baseEmoji)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = displayed,
                                    fontSize = emojiFontSp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                val popover = activeSkinPopover
                if (popover != null) {
                    // 點擊氣泡外任意區域關閉膚色選單
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(4f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { activeSkinPopover = null }
                            )
                    ) {
                        val geo = popover.geometry
                        val popShape = RoundedCornerShape(12.dp)
                        val slotFontSp = if (isPadFull) 28.sp else 25.sp
                        Box(
                            modifier = Modifier
                                .offset(x = geo.frame.x.dp, y = geo.frame.y.dp)
                                .width(geo.frame.width.dp)
                                .height(geo.frame.height.dp)
                                .shadow(elevation = 8.dp, shape = popShape, ambientColor = theme.keyShadowColor)
                                .background(color = theme.variantMenuFill, shape = popShape)
                                .border(width = 0.7.dp, color = theme.keyBorderColor.takeIf { it != Color.Transparent } ?: theme.separatorColor, shape = popShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                )
                        ) {
                            if (geo.dividerFrame.width > 0.0 && geo.dividerFrame.height > 0.0) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = geo.dividerFrame.x.dp, y = geo.dividerFrame.y.dp)
                                        .width(geo.dividerFrame.width.dp)
                                        .height(geo.dividerFrame.height.dp)
                                        .background(theme.separatorColor)
                                )
                            }
                            popover.choices.forEachIndexed { idx, variant ->
                                val slot = geo.slotFrames.getOrNull(idx) ?: return@forEachIndexed
                                val isSelected = idx == popover.selectedIndex
                                val slotShape = RoundedCornerShape(8.5.dp)
                                Box(
                                    modifier = Modifier
                                        .offset(x = slot.x.dp, y = slot.y.dp)
                                        .width(slot.width.dp)
                                        .height(slot.height.dp)
                                        .clip(slotShape)
                                        .background(
                                            color = if (isSelected) theme.variantMenuSelectedFill else Color.Transparent,
                                            shape = slotShape
                                        )
                                        .clickable {
                                            activeSkinPopover = null
                                            insertEmoji(variant, base = popover.base)
                                            skinRefreshToken += 1
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = variant,
                                        fontSize = slotFontSp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 底部導覽列：返回鍵盤 + 9 大分類圖示 + 連刪退格鍵（絕不退回主鍵盤）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bottomBarHeight)
                    .padding(horizontal = theme.horizontalPadding + 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val backLabel = if (model.letterLayout == LetterLayout.T9 && !model.englishMode) {
                    if (model.script == ScriptOutput.TRADITIONAL) "滬" else "沪"
                } else {
                    "ABC"
                }
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(color = theme.capsuleFill, shape = CircleShape)
                        .clickable {
                            activeSkinPopover = null
                            model.closeEmojiKeyboard()
                        }
                        .semantics {
                            contentDescription = t("返回工具列")
                            role = Role.Button
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = backLabel,
                        fontSize = 15.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = FontWeight.Medium,
                        color = theme.functionTextColor
                    )
                }

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (cat in EmojiCategoryID.entries) {
                        val isSelected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(
                                    color = if (isSelected) theme.capsuleFill else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    activeSkinPopover = null
                                    model.feedback.uiTap()
                                    selectedCategory = cat
                                    val targetIdx = categoryRanges.firstOrNull { it.first == cat }?.second?.first
                                    if (targetIdx != null) {
                                        suppressScrollSync = true
                                        scope.launch {
                                            gridState.scrollToItem(targetIdx)
                                            suppressScrollSync = false
                                        }
                                    }
                                }
                                .semantics {
                                    contentDescription = t(cat.titleKey)
                                    role = Role.Tab
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (cat == EmojiCategoryID.PEOPLE) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_emoji_key_light),
                                    contentDescription = null,
                                    tint = if (isSelected) theme.primaryTextColor else theme.secondaryTextColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = emojiCategoryIcon(cat),
                                    contentDescription = null,
                                    tint = if (isSelected) theme.primaryTextColor else theme.secondaryTextColor,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                val deleteDesc = t("揩脫")
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(color = theme.capsuleFill, shape = CircleShape)
                        .semantics {
                            contentDescription = deleteDesc
                            role = Role.Button
                            onClick {
                                model.feedback.keyDown(KeyAction.Delete)
                                model.handle(KeyAction.Delete)
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                activeSkinPopover = null
                                model.feedback.keyDown(KeyAction.Delete)
                                model.handle(KeyAction.Delete)
                                repeatDeleteJob?.cancel()
                                repeatDeleteJob = scope.launch {
                                    delay(380L)
                                    while (isActive) {
                                        if (!model.performRepeatDelete()) break
                                        delay(65L)
                                    }
                                }
                                waitForUpOrCancellation()
                                repeatDeleteJob?.cancel()
                                repeatDeleteJob = null
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = null,
                        tint = theme.functionTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun emojiCategoryIcon(category: EmojiCategoryID): ImageVector = when (category) {
    EmojiCategoryID.RECENTS -> Icons.Outlined.Schedule
    EmojiCategoryID.PEOPLE -> Icons.Outlined.EmojiEmotions
    EmojiCategoryID.NATURE -> Icons.Outlined.Pets
    EmojiCategoryID.FOOD_AND_DRINK -> Icons.Outlined.Restaurant
    EmojiCategoryID.ACTIVITY -> Icons.Outlined.SportsSoccer
    EmojiCategoryID.TRAVEL_AND_PLACES -> Icons.Outlined.DirectionsCar
    EmojiCategoryID.OBJECTS -> Icons.Outlined.Lightbulb
    EmojiCategoryID.SYMBOLS -> Icons.Outlined.EmojiSymbols
    EmojiCategoryID.FLAGS -> Icons.Outlined.Flag
}
