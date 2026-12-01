package org.noadiah.navi.open.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import org.noadiah.navi.open.core.FlickDirection
import org.noadiah.navi.open.core.KeyAction
import org.noadiah.navi.open.core.KeyAmbiguityResolver
import org.noadiah.navi.open.core.KeyHitColumn
import org.noadiah.navi.open.core.KeyMetrics
import org.noadiah.navi.open.core.KeyPoint
import org.noadiah.navi.open.core.KeySpec
import org.noadiah.navi.open.core.KeyboardMode
import org.noadiah.navi.open.core.LetterLayout
import org.noadiah.navi.open.core.ResolvedKeyTouch
import org.noadiah.navi.open.core.ShiftState
import org.noadiah.navi.open.core.T9FlickPopupState
import org.noadiah.navi.open.core.ToolbarPanel
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 鍵位區：
 * - 支援緊湊 10 鍵（手機 QWERTY / 26 鍵錯落 Dvorak）、緊湊 5 等寬欄九鍵（`LetterLayout.T9`）與平板 11.5 單位全寬佈局；
 * - 在 26 鍵字母模式下啟用雙層按鍵容錯（Layer 1 交界無形動態寬容區吸附 + Layer 2 `KeyTouchSample` 連續距離樣本）與 Slide-to-Key 滑指重定位（九鍵停用）；
 * - 支援九鍵右側跨第 3、4 行的雙倍高「確認」回車鍵與標點鍵四向十字滑動氣泡（`T9FlickCrossOverlay`）；
 * - 在系統 IME 視窗中註冊 `systemGestureExclusionRects`（遵守 Android 單側 200dp 上限）。
 */
@Composable
fun KeyboardKeysView(
    model: KeyboardViewModel,
    modifier: Modifier = Modifier,
    appliesSystemGestureExclusion: Boolean = false
) {
    val theme = currentNaviKeyboardTheme()
    val dims = theme.dimensions
    val density = LocalDensity.current
    val hostView = LocalView.current
    val maxGestureExclusionHeightPx = with(density) { 200.dp.roundToPx() }
    var gridBoundsInRoot by remember { mutableStateOf(Rect.Zero) }

    DisposableEffect(hostView, appliesSystemGestureExclusion, gridBoundsInRoot, maxGestureExclusionHeightPx) {
        if (appliesSystemGestureExclusion && gridBoundsInRoot.width > 0f && gridBoundsInRoot.height > 0f) {
            val viewWidth = hostView.width.takeIf { it > 0 } ?: gridBoundsInRoot.right.roundToInt()
            val rawTop = gridBoundsInRoot.top.roundToInt().coerceAtLeast(0)
            val rawBottom = gridBoundsInRoot.bottom.roundToInt().coerceAtLeast(rawTop)
            val clampedBottom = min(rawBottom, rawTop + maxGestureExclusionHeightPx)
            if (viewWidth > 0 && clampedBottom > rawTop) {
                ViewCompat.setSystemGestureExclusionRects(
                    hostView,
                    listOf(android.graphics.Rect(0, rawTop, viewWidth, clampedBottom))
                )
            } else {
                ViewCompat.setSystemGestureExclusionRects(hostView, emptyList())
            }
        } else {
            ViewCompat.setSystemGestureExclusionRects(hostView, emptyList())
        }
        onDispose {
            ViewCompat.setSystemGestureExclusionRects(hostView, emptyList())
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(theme.keysAreaHeight)
            .onGloballyPositioned { gridBoundsInRoot = it.boundsInRoot() },
        contentAlignment = Alignment.TopCenter
    ) {
        val totalWidthDp = maxWidth.value.toDouble()
        val mode = model.mode
        val letterLayout = model.effectiveLetterLayout
        val usesT9Grid = model.usesT9Grid
        val englishMode = model.englishMode
        val isMandarinMode = model.isMandarinMode
        val isInlineDict = model.isInlineDictionarySearchActive
        val showsNextKey = model.showsNextKeyboardKey
        val showsToneKey = model.controller.showsToneKey
        val currencySymbol = model.currencySymbol
        val shiftState = model.shift

        val rows = remember(
            dims.layoutClass,
            mode,
            showsNextKey,
            letterLayout,
            englishMode,
            isMandarinMode,
            isInlineDict,
            showsToneKey,
            currencySymbol,
            shiftState
        ) {
            model.layout.rows
        }
        val columns = remember(rows, totalWidthDp, dims) {
            val metrics = KeyMetrics(totalWidth = totalWidthDp, dimensions = dims)
            rows.map { row ->
                val widths = metrics.widths(row)
                metrics.hitColumns(
                    forRow = row,
                    widths = widths,
                    totalWidth = totalWidthDp,
                    padding = dims.horizontalPadding
                )
            }
        }
        val resolver = remember(mode, usesT9Grid, letterLayout, rows, columns, dims.keyHeight, dims.rowSpacing, dims.keySpacing) {
            if (mode == KeyboardMode.LETTERS && !usesT9Grid && letterLayout != LetterLayout.T9) {
                KeyAmbiguityResolver.create(
                    rows = rows,
                    columns = columns,
                    keyHeight = dims.keyHeight,
                    rowSpacing = dims.rowSpacing,
                    keySpacing = dims.keySpacing
                )
            } else {
                null
            }
        }
        val verticalExpand = dims.rowSpacing * 0.5

        val lookupKeyAtRoot: (Offset) -> Pair<KeySpec, ResolvedKeyTouch?>? = { rootOffset ->
            val relXInDp = with(density) { (rootOffset.x - gridBoundsInRoot.left).toDp().value.toDouble() }
            val relYInDp = with(density) { (rootOffset.y - gridBoundsInRoot.top).toDp().value.toDouble() }
            val rowPitch = dims.keyHeight + dims.rowSpacing
            val rIdx = (relYInDp / rowPitch).toInt().coerceIn(0, rows.lastIndex)
            val rowSpecs = rows[rIdx]
            val rowCols = columns[rIdx]
            val cIdx = rowCols.indexOfFirst { col -> relXInDp >= col.visualMinX && relXInDp <= col.visualMinX + col.visualWidth }
            if (cIdx < 0) {
                null
            } else {
                val targetSpec = rowSpecs[cIdx]
                val act = targetSpec.action
                val touch = if (
                    resolver != null &&
                    !targetSpec.constantHitArea &&
                    !model.englishMode &&
                    model.shift == ShiftState.OFF &&
                    (model.activePanel == null || model.activePanel == ToolbarPanel.DICTIONARY) &&
                    act is KeyAction.CharacterKey &&
                    act.char.length == 1 &&
                    act.char[0].isLetter()
                ) {
                    resolver.resolveTouch(
                        forOwn = act.char[0],
                        at = KeyPoint(relXInDp, relYInDp),
                        rawInput = model.rawInput,
                        enhanced = model.effectiveEnhancedTypoCorrection,
                        engine = model.session.engine
                    )
                } else {
                    null
                }
                targetSpec to touch
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = theme.horizontalPadding),
            verticalArrangement = Arrangement.spacedBy(theme.rowSpacing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            for (rowIndex in rows.indices) {
                val row = rows[rowIndex]
                val rowColumns = columns[rowIndex]
                val topExpand = if (rowIndex == 0) min(verticalExpand, 3.0) else verticalExpand
                val bottomExpand = if (rowIndex == rows.size - 1) min(verticalExpand, 3.0) else verticalExpand
                val rowVisualTop = rowIndex.toDouble() * (dims.keyHeight + dims.rowSpacing)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(theme.keySpacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in row.indices) {
                        val spec = row[i]
                        val column = rowColumns[i]
                        if (spec.spansTwoRows || spec.action == KeyAction.TallReturnBottom) {
                            Box(
                                modifier = Modifier
                                    .width(column.visualWidth.dp)
                                    .height(theme.keyHeight)
                            )
                            continue
                        }

                        val insets = if (spec.action == KeyAction.Spacer) {
                            KeyHitInsets()
                        } else {
                            KeyHitInsets(
                                top = topExpand,
                                leading = column.leadingInset,
                                bottom = bottomExpand,
                                trailing = column.trailingInset
                            )
                        }
                        val hitOrigin = KeyPoint(
                            x = column.visualMinX - insets.leading,
                            y = rowVisualTop - insets.top
                        )

                        val topRightHint = if (
                            !dims.layoutClass.isPadFull &&
                            model.mode == KeyboardMode.LETTERS &&
                            rowIndex == 0 &&
                            row.size == 10 &&
                            row.all { it.action is KeyAction.CharacterKey }
                        ) {
                            if (i == 9) "0" else "${i + 1}"
                        } else {
                            null
                        }

                        KeyButton(
                            spec = spec,
                            widthDp = column.visualWidth.dp,
                            model = model,
                            rowIndex = rowIndex,
                            colIndex = i,
                            visualMinX = column.visualMinX,
                            visualWidth = column.visualWidth,
                            hitInsets = insets,
                            topRightHint = topRightHint,
                            flickHint = spec.flickDown,
                            resolveTouchAt = touchResolverFor(
                                spec = spec,
                                origin = hitOrigin,
                                resolver = resolver,
                                model = model
                            ),
                            keyAtRootOffset = lookupKeyAtRoot
                        )
                    }
                }
            }
        }

        // 縱向跨兩行按鍵（如九鍵右側跨越第 3、4 兩行與中間行縫的「確認」鍵）獨立錨定於外層網格，確保上下半區與行間縫隙單一完整命中
        for (rowIndex in rows.indices) {
            val row = rows[rowIndex]
            val rowColumns = columns[rowIndex]
            val rowVisualTop = rowIndex.toDouble() * (dims.keyHeight + dims.rowSpacing)
            for (i in row.indices) {
                val spec = row[i]
                if (!spec.spansTwoRows) continue
                val column = rowColumns[i]
                val tallHeight = theme.keyHeight * 2 + theme.rowSpacing
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = column.visualMinX.dp, y = rowVisualTop.dp)
                        .zIndex(2f)
                ) {
                    KeyButton(
                        spec = spec,
                        widthDp = column.visualWidth.dp,
                        heightDp = tallHeight,
                        model = model,
                        rowIndex = rowIndex,
                        colIndex = i,
                        visualMinX = column.visualMinX,
                        visualWidth = column.visualWidth
                    )
                }
            }
        }

        val flickPopup = model.t9FlickPopup
        if (flickPopup != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .zIndex(5f)
            ) {
                T9FlickCrossOverlay(popup = flickPopup, theme = theme)
            }
        }
    }
}

private fun touchResolverFor(
    spec: KeySpec,
    origin: KeyPoint,
    resolver: KeyAmbiguityResolver?,
    model: KeyboardViewModel
): ((KeyPoint) -> ResolvedKeyTouch?)? {
    if (resolver == null || spec.constantHitArea) return null
    val act = spec.action
    if (act !is KeyAction.CharacterKey || act.char.length != 1) return null
    val own = act.char[0]
    if (!own.isLetter()) return null
    return { local ->
        if (model.englishMode ||
            model.shift != ShiftState.OFF ||
            (model.activePanel != null && model.activePanel != ToolbarPanel.DICTIONARY)
        ) {
            null
        } else {
            resolver.resolveTouch(
                forOwn = own,
                at = KeyPoint(x = origin.x + local.x, y = origin.y + local.y),
                rawInput = model.rawInput,
                enhanced = model.effectiveEnhancedTypoCorrection,
                engine = model.session.engine
            )
        }
    }
}

/**
 * 原生九鍵四向十字標點氣泡浮層：
 * - 長按靜止（`Cross`）：以觸發鍵為中心展開無縫 `+` 字形五格選單（左 `，`、上 `。`、中 `，。?!`、右 `？`、下 `！`）；
 * - 快速四向滑動（`Directional`）：在滑動方向一側彈出帶五邊形尖頂指向原鍵的放大符號氣泡。
 */
@Composable
private fun T9FlickCrossOverlay(
    popup: T9FlickPopupState,
    theme: NaviKeyboardTheme
) {
    val density = LocalDensity.current
    val w = popup.visualWidth.dp
    val h = theme.keyHeight
    val keyMinY = (popup.row.toDouble() * (theme.dimensions.keyHeight + theme.dimensions.rowSpacing)).dp

    when (val mode = popup.mode) {
        T9FlickPopupState.Mode.Cross -> {
            val hasBottom = popup.spec.down != null
            val stepX = w + theme.keySpacing
            val stepY = h + theme.rowSpacing
            val crossW = w + stepX * 2
            val crossH = if (hasBottom) h + stepY * 2 else h + stepY
            val originX = popup.visualMinX.dp - stepX
            val originY = keyMinY - stepY
            val armFontSize = if (popup.spec.displaysUppercase) 24f else 25f
            val crossShape = remember(w, h, hasBottom, theme.keyCornerRadius, density) {
                with(density) {
                    makePlusCrossShape(
                        armWidthPx = w.toPx(),
                        armHeightPx = h.toPx(),
                        cornerRadiusPx = theme.keyCornerRadius.toPx(),
                        hasBottomArm = hasBottom
                    )
                }
            }

            Box(
                modifier = Modifier
                    .offset(x = originX, y = originY)
                    .width(crossW)
                    .height(crossH)
                    .shadow(elevation = 10.dp, shape = crossShape, ambientColor = theme.keyShadowColor)
                    .background(color = theme.variantMenuFill, shape = crossShape)
            ) {
                FlickSymbolCell(
                    symbol = popup.spec.displaySymbol(FlickDirection.UP),
                    fontSizeSp = armFontSize,
                    theme = theme,
                    modifier = Modifier
                        .offset(x = stepX, y = 0.dp)
                        .width(w)
                        .height(stepY)
                )
                FlickSymbolCell(
                    symbol = popup.spec.displaySymbol(FlickDirection.LEFT),
                    fontSizeSp = armFontSize,
                    theme = theme,
                    modifier = Modifier
                        .offset(x = 0.dp, y = stepY)
                        .width(stepX)
                        .height(h)
                )
                Box(
                    modifier = Modifier
                        .offset(x = stepX, y = stepY)
                        .width(w)
                        .height(h)
                        .padding(3.dp)
                        .background(
                            color = theme.variantMenuSelectedFill,
                            shape = RoundedCornerShape((theme.keyCornerRadius - 1.dp).coerceAtLeast(6.dp))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (popup.spec.centerLabel == "，。?!") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = ",", fontSize = 18.sp, fontFamily = theme.fontFamily, color = theme.primaryTextColor)
                            Box(modifier = Modifier.width(9.dp), contentAlignment = Alignment.CenterStart) {
                                Text(text = "。", fontSize = 18.sp, fontFamily = theme.fontFamily, color = theme.primaryTextColor)
                            }
                            Text(text = "?!", fontSize = 18.sp, fontFamily = theme.fontFamily, color = theme.primaryTextColor)
                        }
                    } else {
                        Text(
                            text = popup.spec.centerLabel,
                            fontSize = 18.sp,
                            fontFamily = theme.fontFamily,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = if (popup.spec.centerLabel.length >= 4) 1.5.sp else 2.0.sp,
                            color = theme.primaryTextColor
                        )
                    }
                }
                FlickSymbolCell(
                    symbol = popup.spec.displaySymbol(FlickDirection.RIGHT),
                    fontSizeSp = armFontSize,
                    theme = theme,
                    modifier = Modifier
                        .offset(x = stepX + w, y = stepY)
                        .width(stepX)
                        .height(h)
                )
                if (hasBottom) {
                    FlickSymbolCell(
                        symbol = popup.spec.displaySymbol(FlickDirection.DOWN),
                        fontSizeSp = armFontSize,
                        theme = theme,
                        modifier = Modifier
                            .offset(x = stepX, y = stepY + h)
                            .width(w)
                            .height(stepY)
                    )
                }
            }
        }

        is T9FlickPopupState.Mode.Directional -> {
            val dir = mode.direction
            val bubbleW = w + 8.dp
            val bubbleBodyH = h + 10.dp
            val tipDepth = 13.dp
            val symbol = popup.spec.displaySymbol(dir)
            val symSize = if (popup.spec.displaysUppercase) 26f else 28f
            val keyCenterX = popup.visualMinX.dp + w * 0.5f
            val keyCenterY = keyMinY + h * 0.5f
            val calloutShape = remember(dir, tipDepth, theme.keyCornerRadius, density) {
                with(density) {
                    makeDirectionalCalloutShape(
                        direction = dir,
                        tipDepthPx = tipDepth.toPx(),
                        cornerRadiusPx = (theme.keyCornerRadius + 2.dp).toPx()
                    )
                }
            }

            when (dir) {
                FlickDirection.DOWN, FlickDirection.CENTER -> {
                    val totalH = bubbleBodyH + tipDepth
                    FlickSymbolCell(
                        symbol = symbol,
                        fontSizeSp = symSize,
                        theme = theme,
                        modifier = Modifier
                            .offset(x = keyCenterX - bubbleW * 0.5f, y = keyMinY + h - 4.dp)
                            .width(bubbleW)
                            .height(totalH)
                            .shadow(elevation = 9.dp, shape = calloutShape, ambientColor = theme.keyShadowColor)
                            .background(color = theme.variantMenuFill, shape = calloutShape)
                            .padding(top = tipDepth * 0.68f)
                    )
                }

                FlickDirection.UP -> {
                    val totalH = bubbleBodyH + tipDepth
                    FlickSymbolCell(
                        symbol = symbol,
                        fontSizeSp = symSize,
                        theme = theme,
                        modifier = Modifier
                            .offset(x = keyCenterX - bubbleW * 0.5f, y = keyMinY - totalH + 4.dp)
                            .width(bubbleW)
                            .height(totalH)
                            .shadow(elevation = 9.dp, shape = calloutShape, ambientColor = theme.keyShadowColor)
                            .background(color = theme.variantMenuFill, shape = calloutShape)
                            .padding(bottom = tipDepth * 0.68f)
                    )
                }

                FlickDirection.LEFT -> {
                    val totalW = bubbleW + tipDepth
                    val boxH = h + 8.dp
                    FlickSymbolCell(
                        symbol = symbol,
                        fontSizeSp = symSize,
                        theme = theme,
                        modifier = Modifier
                            .offset(x = popup.visualMinX.dp - totalW + 4.dp, y = keyCenterY - boxH * 0.5f)
                            .width(totalW)
                            .height(boxH)
                            .shadow(elevation = 9.dp, shape = calloutShape, ambientColor = theme.keyShadowColor)
                            .background(color = theme.variantMenuFill, shape = calloutShape)
                            .padding(end = tipDepth * 0.68f)
                    )
                }

                FlickDirection.RIGHT -> {
                    val totalW = bubbleW + tipDepth
                    val boxH = h + 8.dp
                    FlickSymbolCell(
                        symbol = symbol,
                        fontSizeSp = symSize,
                        theme = theme,
                        modifier = Modifier
                            .offset(x = popup.visualMinX.dp + w - 4.dp, y = keyCenterY - boxH * 0.5f)
                            .width(totalW)
                            .height(boxH)
                            .shadow(elevation = 9.dp, shape = calloutShape, ambientColor = theme.keyShadowColor)
                            .background(color = theme.variantMenuFill, shape = calloutShape)
                            .padding(start = tipDepth * 0.68f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FlickSymbolCell(
    symbol: String?,
    fontSizeSp: Float,
    theme: NaviKeyboardTheme,
    modifier: Modifier = Modifier
) {
    if (symbol.isNullOrEmpty()) return
    val scale = fontSizeSp / 26f
    val (ox, oy) = when (symbol) {
        "，" -> (4.0f * scale).dp to (-2.0f * scale).dp
        "。" -> (4.0f * scale).dp to (-2.5f * scale).dp
        else -> 0.dp to 0.dp
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = symbol,
            fontSize = fontSizeSp.sp,
            fontFamily = theme.fontFamily,
            fontWeight = FontWeight.Normal,
            color = theme.primaryTextColor,
            modifier = Modifier.offset(x = ox, y = oy)
        )
    }
}

private data class PolygonVertex(val x: Float, val y: Float, val radius: Float)

private fun makePlusCrossShape(
    armWidthPx: Float,
    armHeightPx: Float,
    cornerRadiusPx: Float,
    hasBottomArm: Boolean = true
): Shape = GenericShape { size: Size, _ ->
    val w = size.width
    val h = size.height
    val x1 = (w - armWidthPx) * 0.5f
    val x2 = x1 + armWidthPx
    val r = min(cornerRadiusPx, min(armWidthPx, armHeightPx) * 0.35f)
    if (hasBottomArm) {
        val y1 = (h - armHeightPx) * 0.5f
        val y2 = y1 + armHeightPx
        addRoundedPolygon(
            listOf(
                PolygonVertex(x1, 0f, r),
                PolygonVertex(x2, 0f, r),
                PolygonVertex(x2, y1, 0f),
                PolygonVertex(w, y1, r),
                PolygonVertex(w, y2, r),
                PolygonVertex(x2, y2, 0f),
                PolygonVertex(x2, h, r),
                PolygonVertex(x1, h, r),
                PolygonVertex(x1, y2, 0f),
                PolygonVertex(0f, y2, r),
                PolygonVertex(0f, y1, r),
                PolygonVertex(x1, y1, 0f)
            )
        )
    } else {
        val y1 = h - armHeightPx
        addRoundedPolygon(
            listOf(
                PolygonVertex(x1, 0f, r),
                PolygonVertex(x2, 0f, r),
                PolygonVertex(x2, y1, 0f),
                PolygonVertex(w, y1, r),
                PolygonVertex(w, h, r),
                PolygonVertex(0f, h, r),
                PolygonVertex(0f, y1, r),
                PolygonVertex(x1, y1, 0f)
            )
        )
    }
}

private fun makeDirectionalCalloutShape(
    direction: FlickDirection,
    tipDepthPx: Float,
    cornerRadiusPx: Float
): Shape = GenericShape { size: Size, _ ->
    val w = size.width
    val h = size.height
    val r = min(cornerRadiusPx, min(w, h) * 0.24f)
    val tipR = cornerRadiusPx * 0.42f
    val vertices = when (direction) {
        FlickDirection.DOWN, FlickDirection.CENTER -> listOf(
            PolygonVertex(w * 0.5f, 0f, tipR),
            PolygonVertex(w, tipDepthPx, r),
            PolygonVertex(w, h, r),
            PolygonVertex(0f, h, r),
            PolygonVertex(0f, tipDepthPx, r)
        )
        FlickDirection.UP -> listOf(
            PolygonVertex(0f, 0f, r),
            PolygonVertex(w, 0f, r),
            PolygonVertex(w, h - tipDepthPx, r),
            PolygonVertex(w * 0.5f, h, tipR),
            PolygonVertex(0f, h - tipDepthPx, r)
        )
        FlickDirection.LEFT -> listOf(
            PolygonVertex(0f, 0f, r),
            PolygonVertex(w - tipDepthPx, 0f, r),
            PolygonVertex(w, h * 0.5f, tipR),
            PolygonVertex(w - tipDepthPx, h, r),
            PolygonVertex(0f, h, r)
        )
        FlickDirection.RIGHT -> listOf(
            PolygonVertex(tipDepthPx, 0f, r),
            PolygonVertex(w, 0f, r),
            PolygonVertex(w, h, r),
            PolygonVertex(tipDepthPx, h, r),
            PolygonVertex(0f, h * 0.5f, tipR)
        )
    }
    addRoundedPolygon(vertices)
}

private fun Path.addRoundedPolygon(vertices: List<PolygonVertex>) {
    val n = vertices.size
    if (n < 3) return
    val startMidX = (vertices[n - 1].x + vertices[0].x) * 0.5f
    val startMidY = (vertices[n - 1].y + vertices[0].y) * 0.5f
    moveTo(startMidX, startMidY)
    for (i in 0 until n) {
        val prev = vertices[(i - 1 + n) % n]
        val curr = vertices[i]
        val next = vertices[(i + 1) % n]
        if (curr.radius <= 0.01f) {
            lineTo(curr.x, curr.y)
            continue
        }
        val ux = prev.x - curr.x
        val uy = prev.y - curr.y
        val vx = next.x - curr.x
        val vy = next.y - curr.y
        val lenU = hypot(ux, uy)
        val lenV = hypot(vx, vy)
        if (lenU < 1e-3f || lenV < 1e-3f) {
            lineTo(curr.x, curr.y)
            continue
        }
        val nux = ux / lenU
        val nuy = uy / lenU
        val nvx = vx / lenV
        val nvy = vy / lenV
        val dot = (nux * nvx + nuy * nvy).coerceIn(-0.999f, 0.999f)
        val sinHalf = sqrt(max(0f, (1f - dot) * 0.5f))
        val cosHalf = sqrt(max(0f, (1f + dot) * 0.5f))
        val tanHalf = if (cosHalf > 1e-4f) sinHalf / cosHalf else 1f
        val d = min(curr.radius / max(tanHalf, 0.05f), min(lenU, lenV) * 0.48f)
        val p1x = curr.x + nux * d
        val p1y = curr.y + nuy * d
        val p2x = curr.x + nvx * d
        val p2y = curr.y + nvy * d
        lineTo(p1x, p1y)
        quadraticTo(curr.x, curr.y, p2x, p2y)
    }
    close()
}
