package org.noadiah.navi.open.ui.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardCapslock
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import org.noadiah.navi.open.core.FlickDirection
import org.noadiah.navi.open.core.KeyAction
import org.noadiah.navi.open.core.KeyCapStyle
import org.noadiah.navi.open.core.KeyPoint
import org.noadiah.navi.open.core.KeySpec
import org.noadiah.navi.open.core.KeyboardLayoutClass
import org.noadiah.navi.open.core.KeyboardMode
import org.noadiah.navi.open.core.LetterLayout
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.ResolvedKeyTouch
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.ShiftState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class KeyHitInsets(
    val top: Double = 0.0,
    val leading: Double = 0.0,
    val bottom: Double = 0.0,
    val trailing: Double = 0.0
)

/**
 * 單個按鍵視圖（支援 26 鍵、緊湊 5 欄九鍵與平板 11 鍵全寬佈局）：
 * - 支援 `FLAT`（Material You）、`MANUSCRIPT_SEAL`（塔納赫古卷欄線與雙線印章）、`TACTILE_3D`（青鳥立體下沉）、
 *   `GLAZED`（青瓷／白玉蘭釉面高光）、`TYPEWRITER_RING`（老洋行雙層金屬圈）；
 * - 支援九鍵雙行高「確認」鍵（`spansTwoRows`）與四向十字滑動標點鍵（`flickCross`）；
 * - 正常按壓（`>= 18ms`）於抬手瞬間 `0ms` 立即回彈，極短觸擊補齊 `18ms` 視覺閃現；
 * - 平板全寬佈局支援向下輕掃（Flick-Down）直接輸出頂部快捷數字／標點。
 */
@Composable
fun KeyButton(
    spec: KeySpec,
    widthDp: Dp,
    model: KeyboardViewModel,
    heightDp: Dp = currentNaviKeyboardTheme().keyHeight,
    rowIndex: Int = 0,
    colIndex: Int = 0,
    visualMinX: Double = 0.0,
    visualWidth: Double = widthDp.value.toDouble(),
    hitInsets: KeyHitInsets = KeyHitInsets(),
    topRightHint: String? = null,
    flickHint: String? = spec.flickDown,
    resolveTouchAt: ((KeyPoint) -> ResolvedKeyTouch?)? = null,
    keyAtRootOffset: ((Offset) -> Pair<KeySpec, ResolvedKeyTouch?>?)? = null
) {
    val theme = currentNaviKeyboardTheme()
    val density = LocalDensity.current

    if (spec.action == KeyAction.Spacer || spec.action == KeyAction.TallReturnBottom) {
        Box(modifier = Modifier.width(widthDp).height(heightDp))
        return
    }

    val scope = rememberCoroutineScope()
    var isPressed by remember(spec.id, model.mode, model.effectiveLetterLayout, model.englishMode) { mutableStateOf(false) }
    var activeFlickPreview by remember(spec.id, model.mode, model.effectiveLetterLayout) { mutableStateOf<String?>(null) }
    var pressStartMs by remember(spec.id) { mutableStateOf(0L) }
    var releaseJob by remember(spec.id) { mutableStateOf<Job?>(null) }
    var repeatJob by remember(spec.id) { mutableStateOf<Job?>(null) }

    val currentSpec by rememberUpdatedState(spec)
    val currentRowIndex by rememberUpdatedState(rowIndex)
    val currentColIndex by rememberUpdatedState(colIndex)
    val currentVisualMinX by rememberUpdatedState(visualMinX)
    val currentVisualWidth by rememberUpdatedState(visualWidth)
    val currentResolveTouchAt by rememberUpdatedState(resolveTouchAt)
    val currentKeyAtRootOffset by rememberUpdatedState(keyAtRootOffset)

    DisposableEffect(spec.id, model.mode, model.effectiveLetterLayout, model.englishMode) {
        onDispose {
            releaseJob?.cancel()
            repeatJob?.cancel()
        }
    }

    val isReturnKey = spec.action == KeyAction.ReturnKey
    val isProminentReturnKey = isReturnKey && model.isReturnKeyProminent
    val isAccentReturnKey = if (spec.spansTwoRows) isProminentReturnKey else isReturnKey
    val isBottomPunctuation = spec.id == "bottom.comma" || spec.id == "bottom.period"
    val isToneKey = spec.id == "bottom.tone" || spec.id == "t9.tone"
    val isShiftHighlighted = spec.action == KeyAction.Shift &&
        (model.isSeparatorKeyActive || model.shift != ShiftState.OFF)

    val isFunctionKey = when (spec.action) {
        is KeyAction.CharacterKey -> isBottomPunctuation || isToneKey
        is KeyAction.T9Key -> false
        KeyAction.T9SeparatorOrKaomoji -> model.isComposing
        KeyAction.T9SelectSyllable -> model.isComposing && model.hasSyllableOptions
        KeyAction.Space -> false
        KeyAction.Kaomoji -> false
        else -> true
    }

    val fill = when {
        isProminentReturnKey -> if (isPressed) theme.prominentReturnKeyPressedFill else theme.prominentReturnKeyFill
        isAccentReturnKey -> if (isPressed) theme.returnKeyPressedFill else theme.returnKeyFill
        isShiftHighlighted -> if (isPressed) theme.pressedKeyFill else theme.activeFunctionKeyFill
        isPressed -> theme.pressedKeyFill
        isFunctionKey -> theme.functionKeyFill
        else -> theme.characterKeyFill
    }

    val foregroundColor = when {
        isProminentReturnKey -> theme.prominentReturnKeyTextColor
        isAccentReturnKey -> theme.returnKeyTextColor
        isShiftHighlighted -> theme.activeFunctionTextColor
        isFunctionKey -> theme.functionTextColor
        else -> theme.primaryTextColor
    }

    val keyAction = spec.action
    val isPadFull = theme.dimensions.layoutClass.isPadFull
    val calloutText: String? = if (
        model.showsKeyCallouts &&
        !isPadFull &&
        !model.usesT9Grid &&
        spec.labelOverride == null &&
        spec.flickCross == null &&
        model.variantMenu == null &&
        isPressed &&
        keyAction is KeyAction.CharacterKey &&
        !isBottomPunctuation
    ) {
        activeFlickPreview ?: model.displayText(keyAction.char)
    } else {
        null
    }

    val labelOverride = spec.labelOverride
    val accessibilityLabelText = when (val act = spec.action) {
        is KeyAction.CharacterKey -> when {
            labelOverride != null -> labelOverride
            act.char == "´" -> NaviI18n.text("聲調撳鈕", model.uiScript)
            else -> model.displayText(act.char)
        }
        is KeyAction.T9Key -> "${act.letters}（${act.digit}）"
        KeyAction.T9Separator -> NaviI18n.text("分隔", model.uiScript)
        KeyAction.T9SeparatorOrKaomoji -> if (model.isComposing) {
            NaviI18n.text("分隔", model.uiScript)
        } else {
            NaviI18n.text("顏文字", model.uiScript)
        }
        KeyAction.T9SelectSyllable -> if (model.isComposing && model.hasSyllableOptions) {
            NaviI18n.text("選拼音", model.uiScript)
        } else {
            "。"
        }
        KeyAction.T9EnglishMode -> "ABC"
        KeyAction.ExitEnglishMode -> NaviI18n.text(if (model.isMandarinMode) "普通話" else "上海閑話", model.uiScript)
        KeyAction.EmojiKeyboard -> NaviI18n.text("表情", model.uiScript)
        KeyAction.TallReturnBottom -> ""
        KeyAction.Shift -> if (model.isSeparatorKeyActive) NaviI18n.text("分詞", model.uiScript) else "Shift"
        KeyAction.Delete -> NaviI18n.text("揩脫", model.uiScript)
        KeyAction.Space -> model.spaceTitle
        KeyAction.ReturnKey -> model.returnTitle
        KeyAction.NextKeyboard -> NaviI18n.text("下隻鍵盤", model.uiScript)
        KeyAction.DismissKeyboard -> NaviI18n.text("收起鍵盤", model.uiScript)
        KeyAction.Kaomoji -> NaviI18n.text("顏文字", model.uiScript)
        is KeyAction.Mode -> spec.labelOverride ?: when (act.mode) {
            KeyboardMode.LETTERS -> "ABC"
            KeyboardMode.NUMBERS -> "123"
            KeyboardMode.SYMBOLS -> "#+="
        }
        KeyAction.Spacer -> ""
    }

    val isPillKey = theme.capStyle == KeyCapStyle.FLAT &&
        !spec.spansTwoRows &&
        isReturnKey
    val cornerRadius = if (isPillKey) theme.pillCornerRadius else theme.keyCornerRadius
    val keyShape = RoundedCornerShape(cornerRadius)

    var keyBounds by remember(spec.id) { mutableStateOf<Rect?>(null) }

    fun finishVisualPress(immediate: Boolean = false) {
        activeFlickPreview = null
        if (immediate) {
            releaseJob?.cancel()
            releaseJob = null
            isPressed = false
            return
        }
        val elapsed = System.currentTimeMillis() - pressStartMs
        if (elapsed >= 18L) {
            releaseJob?.cancel()
            releaseJob = null
            isPressed = false
        } else {
            val waitMs = max(1L, 18L - elapsed)
            releaseJob?.cancel()
            releaseJob = scope.launch {
                delay(waitMs)
                isPressed = false
                releaseJob = null
            }
        }
    }

    Box(
        modifier = Modifier
            .width(widthDp)
            .height(heightDp)
            .zIndex(if (calloutText != null) 1f else 0f)
            .onGloballyPositioned { keyBounds = it.boundsInRoot() }
            .semantics {
                contentDescription = accessibilityLabelText
                role = Role.Button
                onClick {
                    model.handle(currentSpec.action)
                    true
                }
            }
            .pointerInput(spec.id, model.mode, model.effectiveLetterLayout, isPadFull) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (model.isVoiceBigBangActive) {
                        return@awaitEachGesture
                    }
                    val cancelGenAtDown = model.voiceTouchCancelGeneration
                    fun isVoiceCancelled(): Boolean =
                        model.isVoiceBigBangActive || model.voiceTouchCancelGeneration != cancelGenAtDown

                    releaseJob?.cancel()
                    releaseJob = null
                    activeFlickPreview = null
                    val downTimeMs = System.currentTimeMillis()
                    pressStartMs = downTimeMs
                    isPressed = true

                    val action = currentSpec.action
                    val crossSpec = currentSpec.flickCross
                    val variantItems = if (crossSpec == null) variantOptionsFor(currentSpec, model) else null
                    val flickString = currentSpec.flickDown
                    val flickThresholdPx = with(density) {
                        max(18f, theme.keyHeight.value * 0.34f).dp.toPx()
                    }

                    when {
                        crossSpec != null -> {
                            model.beginFlickCrossKeyPress(
                                spec = crossSpec,
                                primaryAction = action,
                                row = currentRowIndex,
                                col = currentColIndex,
                                visualMinX = currentVisualMinX,
                                visualWidth = currentVisualWidth,
                                timeMs = downTimeMs
                            )
                            var direction = FlickDirection.CENTER
                            var longPressed = false
                            val activateDistPx = with(density) { 13.dp.toPx() }
                            val cancelDistPx = with(density) { 9.dp.toPx() }
                            val guideJob = scope.launch {
                                delay(220L)
                                longPressed = true
                                if (direction == FlickDirection.CENTER && !isVoiceCancelled()) {
                                    model.showFlickCrossGuide()
                                }
                            }
                            var released = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    released = !change.isConsumed && !isVoiceCancelled()
                                    break
                                }
                                val rawDx = change.position.x - down.position.x
                                val rawDy = change.position.y - down.position.y
                                val dist = hypot(rawDx, rawDy)
                                val nextDirection = when {
                                    dist >= activateDistPx -> {
                                        guideJob.cancel()
                                        if (abs(rawDx) >= abs(rawDy)) {
                                            if (rawDx < 0f) FlickDirection.LEFT else FlickDirection.RIGHT
                                        } else if (rawDy < 0f) {
                                            FlickDirection.UP
                                        } else if (crossSpec.down != null) {
                                            FlickDirection.DOWN
                                        } else if (abs(rawDx) >= activateDistPx) {
                                            if (rawDx < 0f) FlickDirection.LEFT else FlickDirection.RIGHT
                                        } else {
                                            FlickDirection.CENTER
                                        }
                                    }
                                    dist <= cancelDistPx -> FlickDirection.CENTER
                                    else -> direction
                                }
                                if (nextDirection != direction) {
                                    direction = nextDirection
                                    model.updateFlickCrossDirection(nextDirection, isLongPressed = longPressed)
                                }
                            }
                            guideJob.cancel()
                            if (released && !isVoiceCancelled()) {
                                model.endFlickCrossKeyPress()
                            } else {
                                model.cancelFlickCrossKeyPress()
                            }
                        }

                        action == KeyAction.Delete -> {
                            model.pressBegan(KeyAction.Delete, timeMs = downTimeMs)
                            repeatJob?.cancel()
                            repeatJob = scope.launch {
                                delay(380L)
                                while (isActive && !isVoiceCancelled()) {
                                    if (!model.performRepeatDelete()) break
                                    delay(65L)
                                }
                            }
                            waitForUpOrCancellation()
                            repeatJob?.cancel()
                            repeatJob = null
                        }

                        action == KeyAction.ReturnKey -> {
                            val token = model.pressBegan(action, timeMs = downTimeMs)
                            var longPressTriggered = false
                            val longPressJob = scope.launch {
                                delay(350L)
                                if (!isVoiceCancelled() && model.handleLongPressReturn()) {
                                    longPressTriggered = true
                                }
                            }
                            val up = waitForUpOrCancellation()
                            longPressJob.cancel()
                            if (!longPressTriggered) {
                                if (up != null && !isVoiceCancelled()) {
                                    model.pressEnded(token, action)
                                } else {
                                    model.pressCancelled(token)
                                }
                            }
                        }

                        action == KeyAction.Space -> {
                            val committedComposing = model.beginSpacePress(timeMs = downTimeMs)
                            var cursorMode = false
                            var lastX = down.position.x
                            var accumulated = 0f
                            val stepPx = with(density) { 9.dp.toPx() }
                            val dragActivatePx = with(density) { 10.dp.toPx() }
                            val longPressJob = if (!committedComposing) {
                                scope.launch {
                                    delay(300L)
                                    if (isVoiceCancelled()) return@launch
                                    cursorMode = true
                                    accumulated = 0f
                                    model.activateTrackpadMode()
                                }
                            } else {
                                null
                            }
                            var released = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    released = !change.isConsumed && !isVoiceCancelled()
                                    break
                                }
                                if (!committedComposing && !cursorMode && abs(change.position.x - down.position.x) >= dragActivatePx) {
                                    longPressJob?.cancel()
                                    cursorMode = true
                                    accumulated = 0f
                                    lastX = change.position.x
                                    model.activateTrackpadMode()
                                }
                                if (cursorMode) {
                                    accumulated += change.position.x - lastX
                                    val steps = (accumulated / stepPx).toInt()
                                    if (steps != 0) {
                                        accumulated -= steps * stepPx
                                        model.moveCursor(steps)
                                    }
                                }
                                lastX = change.position.x
                            }
                            longPressJob?.cancel()
                            if (released && !isVoiceCancelled()) {
                                model.endSpacePress()
                            } else {
                                model.cancelSpacePress()
                            }
                        }

                        variantItems != null -> {
                            var menuShown = false
                            var flickActive = false
                            val longPressJob = scope.launch {
                                delay(400L)
                                if (!flickActive && !isVoiceCancelled()) {
                                    val bounds = keyBounds
                                    if (bounds != null) {
                                        menuShown = true
                                        model.showVariantMenu(variantItems, bounds)
                                    }
                                }
                            }
                            var released = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    released = !change.isConsumed && !isVoiceCancelled()
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (!menuShown && isPadFull && !flickString.isNullOrEmpty()) {
                                    val shouldFlick = dy >= flickThresholdPx && dy > abs(dx) * 1.15f
                                    if (shouldFlick != flickActive) {
                                        flickActive = shouldFlick
                                        activeFlickPreview = if (shouldFlick) flickString else null
                                        if (shouldFlick) model.feedback.selectionChanged()
                                    }
                                }
                                if (menuShown) {
                                    val rootX = (keyBounds?.left ?: 0f) + change.position.x
                                    model.updateVariantSelectionAt(rootX)
                                }
                            }
                            longPressJob.cancel()
                            when {
                                isVoiceCancelled() || !released -> model.dismissVariantMenu()
                                menuShown -> model.commitVariantSelection()
                                flickActive && !flickString.isNullOrEmpty() -> {
                                    val token = model.pressBegan(action, timeMs = downTimeMs)
                                    model.commitFlickDown(token, flickString)
                                }
                                else -> {
                                    val token = model.pressBegan(action, timeMs = downTimeMs)
                                    model.pressEnded(token, action)
                                }
                            }
                        }

                        else -> {
                            val localXInDp = with(density) { down.position.x.toDp().value.toDouble() } + hitInsets.leading
                            val localYInDp = with(density) { down.position.y.toDp().value.toDouble() } + hitInsets.top
                            val resolved = currentResolveTouchAt?.invoke(KeyPoint(localXInDp, localYInDp))
                            var currentAction: KeyAction = if (resolved != null && action is KeyAction.CharacterKey && action.char.length == 1 && action.char[0].isLetter()) {
                                KeyAction.CharacterKey(resolved.character.toString())
                            } else {
                                action
                            }
                            val token = model.pressBegan(
                                action = currentAction,
                                touchSample = resolved?.touchSample,
                                timeMs = downTimeMs
                            )

                            var flickActive = false
                            var cancelledOutside = false
                            var released = false
                            val slideThresholdMs = if (model.showsKeyCallouts) 65L else 95L

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    released = !change.isConsumed && !isVoiceCancelled()
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y

                                if (isPadFull && !flickString.isNullOrEmpty() && currentAction == action) {
                                    val shouldFlick = dy >= flickThresholdPx && dy > abs(dx) * 1.15f
                                    if (shouldFlick != flickActive) {
                                        flickActive = shouldFlick
                                        activeFlickPreview = if (shouldFlick) flickString else null
                                        if (shouldFlick) model.feedback.selectionChanged()
                                    }
                                }

                                val bounds = keyBounds
                                if (!flickActive && bounds != null && (currentAction is KeyAction.CharacterKey || currentAction is KeyAction.T9Key)) {
                                    val marginPx = with(density) { 28.dp.toPx() }
                                    if (change.position.y < -marginPx * 1.6f || change.position.y > bounds.height + marginPx * 1.6f) {
                                        cancelledOutside = true
                                    } else {
                                        cancelledOutside = false
                                        val heldMs = System.currentTimeMillis() - downTimeMs
                                        if (!model.usesT9Grid &&
                                            model.effectiveLetterLayout != LetterLayout.T9 &&
                                            !currentSpec.constantHitArea &&
                                            currentAction is KeyAction.CharacterKey &&
                                            heldMs >= slideThresholdMs
                                        ) {
                                            val rootPos = Offset(bounds.left + change.position.x, bounds.top + change.position.y)
                                            val hit = currentKeyAtRootOffset?.invoke(rootPos)
                                            val targetSpec = hit?.first
                                            val targetAct = targetSpec?.action
                                            if (targetSpec != null &&
                                                !targetSpec.constantHitArea &&
                                                targetAct is KeyAction.CharacterKey &&
                                                targetSpec.variants.isEmpty() &&
                                                targetAct != currentAction
                                            ) {
                                                currentAction = targetAct
                                                model.retargetPendingPress(token, targetAct, hit.second?.touchSample)
                                            }
                                        }
                                    }
                                }
                            }

                            when {
                                !released || cancelledOutside || isVoiceCancelled() -> model.pressCancelled(token)
                                flickActive && !flickString.isNullOrEmpty() -> model.commitFlickDown(token, flickString)
                                else -> model.pressEnded(token, currentAction)
                            }
                        }
                    }

                    finishVisualPress(immediate = isVoiceCancelled())
                }
            },
        contentAlignment = Alignment.Center
    ) {
        KeyCapSurface(
            theme = theme,
            capHeight = heightDp,
            fill = fill,
            keyShape = keyShape,
            cornerRadius = cornerRadius,
            isPressed = isPressed,
            isAccentReturnKey = isAccentReturnKey,
            isSpaceKey = spec.action == KeyAction.Space
        ) {
            if (!flickHint.isNullOrEmpty() && activeFlickPreview == null) {
                Text(
                    text = flickHint,
                    fontSize = 10.5.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = FontWeight.Medium,
                    color = theme.secondaryTextColor.copy(alpha = 0.80f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp)
                )
            } else if (topRightHint != null && activeFlickPreview == null) {
                Text(
                    text = topRightHint,
                    fontSize = 10.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = FontWeight.Medium,
                    color = theme.secondaryTextColor.copy(alpha = 0.82f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 4.dp)
                )
            }

            if (activeFlickPreview != null) {
                Text(
                    text = activeFlickPreview!!,
                    fontSize = theme.characterFontSize,
                    fontFamily = theme.fontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.accentTextColor
                )
            } else {
                KeyLabel(
                    spec = spec,
                    model = model,
                    theme = theme,
                    foregroundColor = foregroundColor,
                    isProminentReturnKey = isProminentReturnKey,
                    hasTopFlickHint = !flickHint.isNullOrEmpty()
                )
            }
        }

        if (calloutText != null) {
            KeyCallout(
                text = calloutText,
                keyWidth = widthDp,
                theme = theme
            )
        }
    }
}

@Composable
private fun KeyCapSurface(
    theme: NaviKeyboardTheme,
    capHeight: Dp,
    fill: Color,
    keyShape: RoundedCornerShape,
    cornerRadius: Dp,
    isPressed: Boolean,
    isAccentReturnKey: Boolean,
    isSpaceKey: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    when (theme.capStyle) {
        KeyCapStyle.FLAT -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = fill, shape = keyShape),
                contentAlignment = Alignment.Center,
                content = content
            )
        }

        KeyCapStyle.TACTILE_3D -> {
            val lipDp = 2.5.dp
            val lipColor = if (isAccentReturnKey) theme.returnKeyBottomLipColor else theme.keyBottomLipColor
            Box(modifier = Modifier.fillMaxSize()) {
                if (!isPressed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(color = lipColor, shape = keyShape)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((capHeight - lipDp).coerceAtLeast(1.dp))
                        .offset(y = if (isPressed) lipDp else 0.dp)
                        .background(color = fill, shape = keyShape)
                        .border(width = 1.dp, color = if (isAccentReturnKey) lipColor else theme.keyBorderColor, shape = keyShape),
                    contentAlignment = Alignment.Center,
                    content = content
                )
            }
        }

        KeyCapStyle.MANUSCRIPT_SEAL -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = fill, shape = keyShape)
                    .border(
                        width = 0.8.dp,
                        color = if (isAccentReturnKey) Color(0xFFFCF8F0).copy(alpha = 0.45f) else theme.keyBorderColor,
                        shape = keyShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isAccentReturnKey) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.5.dp)
                            .border(
                                width = 0.9.dp,
                                color = Color(0xFFFCF8F0).copy(alpha = 0.72f),
                                shape = RoundedCornerShape((cornerRadius - 2.dp).coerceAtLeast(4.dp))
                            )
                    )
                } else {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val y = 6.dp.toPx()
                        drawLine(
                            color = theme.keyHighlightColor,
                            start = Offset(5.dp.toPx(), y),
                            end = Offset(size.width - 5.dp.toPx(), y),
                            strokeWidth = 0.7.dp.toPx()
                        )
                    }
                }
                content()
            }
        }

        KeyCapStyle.GLAZED -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = fill, shape = keyShape)
                    .border(
                        width = 0.85.dp,
                        color = if (isAccentReturnKey) Color.White.copy(alpha = 0.22f) else theme.keyBorderColor,
                        shape = keyShape
                    )
                    .clip(keyShape),
                contentAlignment = Alignment.Center
            ) {
                if (!isPressed && !isAccentReturnKey) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(theme.keyHighlightColor)
                    )
                }
                content()
            }
        }

        KeyCapStyle.HANUKKAH_GLOW -> {
            val lipDp = 1.4.dp
            val lipColor = if (isAccentReturnKey) theme.returnKeyBottomLipColor else theme.keyBottomLipColor
            val innerShape = RoundedCornerShape((cornerRadius - 2.2.dp).coerceAtLeast(4.dp))
            val capBgModifier = if (isAccentReturnKey && !isPressed && theme.prominentReturnGradientColors.size >= 2) {
                Modifier.background(
                    brush = Brush.verticalGradient(theme.prominentReturnGradientColors),
                    shape = keyShape
                )
            } else {
                Modifier.background(color = fill, shape = keyShape)
            }
            val borderModifier = when {
                isAccentReturnKey -> Modifier
                theme.neonRimColors.size >= 2 -> Modifier.border(
                    width = 0.85.dp,
                    brush = Brush.linearGradient(theme.neonRimColors),
                    shape = keyShape
                )
                theme.keyBorderColor != Color.Transparent -> Modifier.border(
                    width = 0.85.dp,
                    color = theme.keyBorderColor,
                    shape = keyShape
                )
                else -> Modifier
            }
            Box(modifier = Modifier.fillMaxSize()) {
                if (!isPressed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(color = lipColor, shape = keyShape)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((capHeight - if (isPressed) 0.dp else lipDp).coerceAtLeast(1.dp))
                        .offset(y = if (isPressed) 1.2.dp else 0.dp)
                        .then(capBgModifier)
                        .then(borderModifier),
                    contentAlignment = Alignment.Center
                ) {
                    if (isAccentReturnKey) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.2.dp)
                                .border(
                                    width = 0.85.dp,
                                    color = Color(0xFFFFECB3).copy(alpha = 0.62f),
                                    shape = innerShape
                                )
                        )
                    } else if (isSpaceKey) {
                        HanukkahSpaceMotif(
                            tint = theme.toolbarTintColor ?: theme.keyBorderColor,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    content()
                }
            }
        }

        KeyCapStyle.TYPEWRITER_RING -> {
            val innerShape = RoundedCornerShape((cornerRadius - 2.dp).coerceAtLeast(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = theme.keyRingOuterColor, shape = keyShape)
                    .padding(1.8.dp)
                    .background(color = fill, shape = innerShape)
                    .border(
                        width = 0.8.dp,
                        color = if (isAccentReturnKey) Color.White.copy(alpha = 0.35f) else theme.keyBorderColor,
                        shape = innerShape
                    ),
                contentAlignment = Alignment.Center,
                content = content
            )
        }
    }
}

@Composable
private fun HanukkahSpaceMotif(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val flameGold = Color(0xFFF1C048)

        // 左側細線大衛六芒星（Magen David）
        if (w >= 90.dp.toPx()) {
            val starSize = min(13.dp.toPx(), h * 0.30f)
            val r = starSize * 0.48f
            val sx = 16.dp.toPx()
            val sy = h * 0.50f
            val star = Path().apply {
                for (startAngle in listOf(-PI / 2.0, PI / 2.0)) {
                    for (idx in 0..2) {
                        val angle = startAngle + idx * (2.0 * PI / 3.0)
                        val px = sx + r * cos(angle).toFloat()
                        val py = sy + r * sin(angle).toFloat()
                        if (idx == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
            }
            drawPath(
                path = star,
                color = tint.copy(alpha = 0.28f),
                style = Stroke(width = 0.85.dp.toPx(), join = StrokeJoin.Round)
            )
        }

        // 頂緣 9 點九燈燭台微光星點（中央 Shamash 略高一格）
        if (w >= 110.dp.toPx()) {
            val spread = min(w * 0.42f, 68.dp.toPx())
            val startX = w * 0.5f - spread * 0.5f
            val step = spread / 8.0f
            for (i in 0..8) {
                val isShamash = (i == 4)
                val cx = startX + i * step
                val cy = if (isShamash) 5.2.dp.toPx() else 6.8.dp.toPx()
                val r = (if (isShamash) 1.55f else 1.15f).dp.toPx()
                drawCircle(
                    color = flameGold.copy(alpha = if (isShamash) 0.62f else 0.38f),
                    radius = r,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

@Composable
private fun KeyLabel(
    spec: KeySpec,
    model: KeyboardViewModel,
    theme: NaviKeyboardTheme,
    foregroundColor: Color,
    isProminentReturnKey: Boolean,
    hasTopFlickHint: Boolean = false
) {
    val yBias = if (hasTopFlickHint) 4.dp else 0.dp
    val t9Weight = if (theme.capStyle == KeyCapStyle.TACTILE_3D) FontWeight.SemiBold else FontWeight.Normal

    val labelOverride = spec.labelOverride
    when (val action = spec.action) {
        is KeyAction.CharacterKey -> {
            when {
                labelOverride != null -> {
                    if (spec.id == "t9.1.punct") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ",",
                                fontSize = 16.5.sp,
                                fontFamily = theme.fontFamily,
                                fontWeight = t9Weight,
                                color = foregroundColor
                            )
                            Box(modifier = Modifier.width(8.dp), contentAlignment = Alignment.CenterStart) {
                                Text(
                                    text = "。",
                                    fontSize = 16.5.sp,
                                    fontFamily = theme.fontFamily,
                                    fontWeight = t9Weight,
                                    color = foregroundColor
                                )
                            }
                            Text(
                                text = "?!",
                                fontSize = 16.5.sp,
                                fontFamily = theme.fontFamily,
                                fontWeight = t9Weight,
                                color = foregroundColor
                            )
                        }
                    } else {
                        Text(
                            text = labelOverride,
                            fontSize = 16.5.sp,
                            fontFamily = theme.fontFamily,
                            fontWeight = t9Weight,
                            letterSpacing = 0.5.sp,
                            color = foregroundColor
                        )
                    }
                }
                action.char == "´" -> {
                    Text(
                        text = "´",
                        fontSize = 24.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.accentTextColor,
                        modifier = Modifier.offset(y = 2.dp)
                    )
                }
                spec.id == "bottom.comma" || action.char == "，" -> {
                    Text(
                        text = action.char,
                        fontSize = 21.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = FontWeight.Medium,
                        color = foregroundColor,
                        modifier = Modifier.offset(y = (-3).dp + yBias)
                    )
                }
                spec.id == "bottom.period" || action.char == "。" -> {
                    if (action.char == ".") {
                        Text(
                            text = ".",
                            fontSize = 21.sp,
                            fontFamily = theme.fontFamily,
                            fontWeight = FontWeight.Medium,
                            color = foregroundColor,
                            modifier = Modifier.offset(y = (-3).dp + yBias)
                        )
                    } else {
                        Canvas(modifier = Modifier.size(10.dp).offset(y = yBias)) {
                            drawCircle(
                                color = foregroundColor,
                                radius = 3.1.dp.toPx(),
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }
                    }
                }
                else -> {
                    val displayed = model.displayText(action.char)
                    val isLowercaseLetter = displayed.firstOrNull()?.isLowerCase() == true
                    Text(
                        text = displayed,
                        fontSize = if (isLowercaseLetter) theme.characterFontSize else theme.uppercaseCharacterFontSize,
                        fontFamily = theme.fontFamily,
                        fontWeight = theme.characterFontWeight,
                        color = foregroundColor,
                        modifier = Modifier.offset(y = (if (isLowercaseLetter) (-0.5).dp else 0.dp) + yBias)
                    )
                }
            }
        }

        is KeyAction.T9Key -> {
            Text(
                text = action.letters,
                fontSize = 16.5.sp,
                fontFamily = theme.fontFamily,
                fontWeight = t9Weight,
                letterSpacing = if (action.letters.length >= 4) 1.8.sp else 2.2.sp,
                color = foregroundColor
            )
        }

        KeyAction.T9Separator -> {
            Text(
                text = NaviI18n.text("分隔", model.uiScript),
                fontSize = 16.5.sp,
                fontFamily = theme.fontFamily,
                fontWeight = t9Weight,
                color = foregroundColor,
                modifier = Modifier.alpha(if (model.isComposing) 1f else 0.38f)
            )
        }

        KeyAction.T9SeparatorOrKaomoji -> {
            if (model.isComposing) {
                Text(
                    text = NaviI18n.text("分隔", model.uiScript),
                    fontSize = 16.5.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = t9Weight,
                    color = foregroundColor
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.ic_kaomoji),
                    contentDescription = null,
                    tint = theme.primaryTextColor,
                    modifier = Modifier.size(width = 28.dp, height = 32.dp)
                )
            }
        }

        KeyAction.T9SelectSyllable -> {
            if (model.isComposing && model.hasSyllableOptions) {
                Text(
                    text = NaviI18n.text("選拼音", model.uiScript),
                    fontSize = 16.5.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = if (model.isSelectingSyllable) FontWeight.SemiBold else t9Weight,
                    color = foregroundColor
                )
            } else {
                Canvas(modifier = Modifier.size(10.dp)) {
                    drawCircle(
                        color = foregroundColor,
                        radius = 3.1.dp.toPx(),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }
        }

        KeyAction.T9EnglishMode -> {
            Text(
                text = "ABC",
                fontSize = 16.5.sp,
                fontFamily = theme.fontFamily,
                fontWeight = t9Weight,
                color = foregroundColor
            )
        }

        KeyAction.ExitEnglishMode -> {
            Text(
                text = if (model.isMandarinMode) {
                    "普"
                } else if (model.script == ScriptOutput.TRADITIONAL) {
                    "滬"
                } else {
                    "沪"
                },
                fontSize = theme.functionFontSize,
                fontFamily = theme.fontFamily,
                fontWeight = FontWeight.Medium,
                color = foregroundColor
            )
        }

        KeyAction.EmojiKeyboard -> {
            val emojiIconSize = when (theme.dimensions.layoutClass) {
                KeyboardLayoutClass.PAD_LANDSCAPE -> 23.dp
                KeyboardLayoutClass.PAD_PORTRAIT -> 21.5.dp
                KeyboardLayoutClass.COMPACT -> 20.dp
            }
            Icon(
                painter = painterResource(
                    id = if (theme.isDark) R.drawable.ic_emoji_key_dark else R.drawable.ic_emoji_key_light
                ),
                contentDescription = null,
                tint = foregroundColor,
                modifier = Modifier.size(emojiIconSize)
            )
        }

        KeyAction.TallReturnBottom -> {}

        KeyAction.Shift -> {
            if (model.isSeparatorKeyActive) {
                PersianZWNJSymbol(color = foregroundColor)
            } else {
                when (model.shift) {
                    ShiftState.OFF, ShiftState.ONCE -> {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = null,
                            tint = foregroundColor,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    ShiftState.LOCKED -> {
                        Icon(
                            imageVector = Icons.Default.KeyboardCapslock,
                            contentDescription = null,
                            tint = foregroundColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        KeyAction.Delete -> {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Backspace,
                contentDescription = null,
                tint = foregroundColor,
                modifier = Modifier.size(21.dp)
            )
        }

        KeyAction.Space -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (model.usesT9Grid && model.isComposing) {
                    Text(
                        text = model.spaceTitle,
                        fontSize = 16.5.sp,
                        fontFamily = theme.fontFamily,
                        fontWeight = t9Weight,
                        color = foregroundColor
                    )
                } else if (!model.isTrackpadMode) {
                    val hidesBadge = model.usesT9Grid && model.spaceModeFlashText != null
                    if (!hidesBadge) {
                        Text(
                            text = model.spaceModeBadgeText,
                            fontSize = 12.sp,
                            fontFamily = theme.fontFamily,
                            fontWeight = FontWeight.Normal,
                            color = theme.secondaryTextColor.copy(alpha = 0.72f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 10.dp, bottom = 5.dp)
                        )
                    }
                    SpaceModeFlashOverlay(
                        text = model.spaceModeFlashText,
                        targetOpacity = model.spaceModeFlashOpacity,
                        token = model.spaceModeFlashToken,
                        theme = theme
                    )
                }
            }
        }

        KeyAction.ReturnKey -> {
            if (spec.spansTwoRows && model.isComposing && !model.isForcingNewlineReturn) {
                Text(
                    text = model.returnTitle,
                    fontSize = 16.5.sp,
                    fontFamily = theme.fontFamily,
                    fontWeight = if (isProminentReturnKey) FontWeight.Medium else t9Weight,
                    color = foregroundColor
                )
            } else {
                val icon = when (model.returnSymbolName) {
                    "magnifyingglass" -> Icons.Default.Search
                    "arrow.right" -> Icons.AutoMirrored.Filled.ArrowForward
                    "paperplane.fill", "arrow.up" -> Icons.AutoMirrored.Filled.Send
                    "checkmark" -> Icons.Default.Check
                    "phone.fill" -> Icons.Default.Call
                    else -> Icons.AutoMirrored.Filled.KeyboardReturn
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = foregroundColor,
                    modifier = Modifier.size(if (isProminentReturnKey) 21.dp else 20.dp)
                )
            }
        }

        KeyAction.NextKeyboard -> {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = foregroundColor,
                modifier = Modifier.size(20.dp)
            )
        }

        KeyAction.DismissKeyboard -> {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = foregroundColor,
                modifier = Modifier.size(22.dp)
            )
        }

        KeyAction.Kaomoji -> {
            Icon(
                painter = painterResource(id = R.drawable.ic_kaomoji),
                contentDescription = null,
                tint = theme.primaryTextColor,
                modifier = Modifier.size(width = 33.dp, height = 37.dp)
            )
        }

        is KeyAction.Mode -> {
            if (spec.labelOverride != null) {
                Text(
                    text = spec.labelOverride!!,
                    fontSize = theme.functionFontSize,
                    fontFamily = theme.fontFamily,
                    fontWeight = FontWeight.Medium,
                    color = foregroundColor
                )
            } else if (action.mode == KeyboardMode.SYMBOLS) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_symbols_mode),
                    contentDescription = null,
                    tint = foregroundColor,
                    modifier = Modifier.size(width = 31.dp, height = 17.dp)
                )
            } else {
                Text(
                    text = if (action.mode == KeyboardMode.LETTERS) "ABC" else "123",
                    fontSize = theme.functionFontSize,
                    fontFamily = theme.fontFamily,
                    fontWeight = FontWeight.Medium,
                    color = foregroundColor
                )
            }
        }

        KeyAction.Spacer -> {}
    }
}

/**
 * 空白鍵中央模式切換閃現文字（恆亮停留 0.7s 後以 0.32s 平滑淡出，不攔截空白鍵觸控）。
 */
@Composable
private fun SpaceModeFlashOverlay(
    text: String?,
    targetOpacity: Float,
    token: Int,
    theme: NaviKeyboardTheme
) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(text, targetOpacity, token) {
        when {
            text.isNullOrEmpty() -> alpha.snapTo(0f)
            targetOpacity > 0f -> alpha.snapTo(targetOpacity)
            else -> alpha.animateTo(0f, tween(durationMillis = 320))
        }
    }
    if (!text.isNullOrEmpty() && alpha.value > 0.01f) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontFamily = theme.fontFamily,
            fontWeight = FontWeight.Normal,
            color = theme.primaryTextColor.copy(alpha = 0.72f),
            maxLines = 1,
            modifier = Modifier.alpha(alpha.value)
        )
    }
}

/**
 * 音節分隔符圖標（上方倒三角 + 下方 5 顆垂直圓點，8×19dp 向量繪製）。
 */
@Composable
fun PersianZWNJSymbol(color: Color) {
    Canvas(modifier = Modifier.size(width = 8.dp, height = 19.dp)) {
        val sx = size.width / 8f
        val sy = size.height / 19f
        fun pt(x: Float, y: Float) = Offset(x * sx, y * sy)

        val trianglePath = Path().apply {
            moveTo(0f, 0f)
            lineTo(8f * sx, 0f)
            lineTo(8f * sx, 0.67f * sy)
            lineTo(4f * sx, 3.85f * sy)
            lineTo(0f, 0.67f * sy)
            close()
        }
        drawPath(path = trianglePath, color = color)

        val r = 0.835f * sx
        for (cy in listOf(6f, 9f, 12f, 15f, 18f)) {
            drawCircle(
                color = color,
                radius = r,
                center = pt(4f, cy)
            )
        }
    }
}

/**
 * 按鍵放大氣泡（手機緊湊佈局開啟時顯示，平板全寬與九鍵佈局自動關閉）。
 */
@Composable
fun KeyCallout(
    text: String,
    keyWidth: Dp,
    theme: NaviKeyboardTheme
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .offset(y = -(theme.keyHeight + 6.dp))
            .width(keyWidth + 12.dp)
            .height(theme.keyHeight + 6.dp)
            .shadow(elevation = 4.dp, shape = shape, ambientColor = theme.keyShadowColor)
            .background(color = theme.characterKeyFill, shape = shape)
            .border(width = 0.8.dp, color = theme.keyBorderColor, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 28.sp,
            fontFamily = theme.fontFamily,
            fontWeight = theme.characterFontWeight,
            color = theme.primaryTextColor
        )
    }
}

private fun variantOptionsFor(spec: KeySpec, model: KeyboardViewModel): List<String>? {
    if (spec.variants.isNotEmpty()) {
        if (model.englishMode && (spec.id == "bottom.comma" || spec.id == "bottom.period" || spec.id == "dvorak.r1.comma")) return null
        return spec.variants
    }
    val act = spec.action
    if (act !is KeyAction.CharacterKey) return null
    return model.variantOptionsFor(act.char)
}
