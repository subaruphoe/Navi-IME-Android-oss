package org.noadiah.navi.open.ui.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import org.noadiah.navi.open.core.KeyAction
import org.noadiah.navi.open.core.KeyAmbiguityResolver
import org.noadiah.navi.open.core.KeyHitColumn
import org.noadiah.navi.open.core.KeyMetrics
import org.noadiah.navi.open.core.KeyPoint
import org.noadiah.navi.open.core.KeySpec
import org.noadiah.navi.open.core.KeyboardMode
import org.noadiah.navi.open.core.ResolvedKeyTouch
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 鍵位區：
 * - 支援緊湊 10 鍵（手機 QWERTY / 26 鍵錯落 Dvorak）與平板 11.5 單位全寬佈局（`PAD_PORTRAIT` / `PAD_LANDSCAPE`）；
 * - 在字母模式下啟用雙層按鍵容錯（Layer 1 交界無形動態寬容區吸附 + Layer 2 `KeyTouchSample` 連續距離樣本）與 Slide-to-Key 滑指重定位；
 * - 在系統 IME 視窗中註冊 `systemGestureExclusionRects`（遵守 Android 單側 200dp 上限），防止 Vivo OriginOS 等高靈敏度全螢幕側滑返回手勢誤吞 `⌫`／`q`／`a`／`Shift` 按鍵導致鍵盤瞬間收起。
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
        val letterLayout = model.letterLayout
        val englishMode = model.englishMode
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
        val resolver = remember(mode, rows, columns, dims.keyHeight, dims.rowSpacing, dims.keySpacing) {
            makeResolver(
                mode = mode,
                rows = rows,
                columns = columns,
                keyHeight = dims.keyHeight,
                rowSpacing = dims.rowSpacing,
                keySpacing = dims.keySpacing
            )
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
                val touch = if (resolver != null && !model.englishMode && act is KeyAction.CharacterKey && act.char.length == 1 && act.char[0].isLetter()) {
                    resolver.resolveTouch(
                        forOwn = act.char[0],
                        at = KeyPoint(relXInDp, relYInDp),
                        rawInput = model.rawInput,
                        enhanced = model.enhancedTypoCorrection,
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
                            row.size == 10
                        ) {
                            if (i == 9) "0" else "${i + 1}"
                        } else {
                            null
                        }

                        KeyButton(
                            spec = spec,
                            widthDp = column.visualWidth.dp,
                            model = model,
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
    }
}

private fun makeResolver(
    mode: KeyboardMode,
    rows: List<List<KeySpec>>,
    columns: List<List<KeyHitColumn>>,
    keyHeight: Double,
    rowSpacing: Double,
    keySpacing: Double
): KeyAmbiguityResolver? {
    if (mode != KeyboardMode.LETTERS) return null
    return KeyAmbiguityResolver.create(
        rows = rows,
        columns = columns,
        keyHeight = keyHeight,
        rowSpacing = rowSpacing,
        keySpacing = keySpacing
    )
}

private fun touchResolverFor(
    spec: KeySpec,
    origin: KeyPoint,
    resolver: KeyAmbiguityResolver?,
    model: KeyboardViewModel
): ((KeyPoint) -> ResolvedKeyTouch?)? {
    if (resolver == null) return null
    val act = spec.action
    if (act !is KeyAction.CharacterKey || act.char.length != 1) return null
    val own = act.char[0]
    if (!own.isLetter()) return null
    return { local ->
        if (model.englishMode || model.shift != org.noadiah.navi.open.core.ShiftState.OFF) {
            null
        } else {
            resolver.resolveTouch(
                forOwn = own,
                at = KeyPoint(x = origin.x + local.x, y = origin.y + local.y),
                rawInput = model.rawInput,
                enhanced = model.enhancedTypoCorrection,
                engine = model.session.engine
            )
        }
    }
}
