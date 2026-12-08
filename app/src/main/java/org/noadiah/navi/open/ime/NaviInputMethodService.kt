package org.noadiah.navi.open.ime

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import org.noadiah.navi.open.MainActivity
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.InputSession
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.ReturnKeyKind
import org.noadiah.navi.open.core.TextOutput
import org.noadiah.navi.open.core.codePointTakeLast
import org.noadiah.navi.open.core.toCodePointStrings
import org.noadiah.navi.open.data.NaviRepository
import org.noadiah.navi.open.ui.keyboard.AndroidHapticKeyFeedback
import org.noadiah.navi.open.ui.keyboard.KeyboardViewModel
import org.noadiah.navi.open.ui.keyboard.LocalNaviKeyboardTheme
import org.noadiah.navi.open.ui.keyboard.NaviKeyboardView
import org.noadiah.navi.open.ui.keyboard.fromImeOptions
import org.noadiah.navi.open.ui.keyboard.resolveNaviKeyboardTheme
import org.noadiah.navi.open.core.VoiceDebugLogger
import org.noadiah.navi.open.voice.VoiceTouchAreaEvaluator
import org.noadiah.navi.open.voice.VoiceTriggerMode
import kotlin.math.hypot
import kotlin.math.max

/**
 * Navi 滬語輸入法系統服務（遵循 Android `InputMethodService` 生命週期與記憶體規範）：
 * - 注入主線程 `Handler` 作為 `session.uiExecutor`，確保背景查詞與推薦結果回到主線程更新；
 * - 透過 `beginBatchEdit` / `endBatchEdit` 原子提交 `InputConnection` 組字與上屏；
 * - 支援平板／摺疊大屏動態切換 `COMPACT` / `PAD_PORTRAIT` / `PAD_LANDSCAPE` 11 鍵全寬佈局；
 * - 於 `onFinishInputView` 與 `onTrimMemory` 執行非阻塞記憶落盤（`flushMemory`）與引擎／SQLite 快取釋放（`trimEngineMemory`）。
 */
class NaviInputMethodService :
    InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val mainHandler = Handler(Looper.getMainLooper())

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    lateinit var session: InputSession
        private set
    lateinit var keyboardModel: KeyboardViewModel
        private set

    internal var isBatchEditingFromIme: Boolean = false
    @Volatile
    internal var lastImeTextChangeNano: Long = 0L
    private val proxyOutput by lazy { InputConnectionTextOutput(this) }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        NaviRepository.ensureInitialized(this)
        val engine = NaviRepository.makeEngine(this)
        session = InputSession(engine = engine, output = proxyOutput).apply {
            usesAsyncLookup = true
            uiExecutor = { block ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    block()
                } else {
                    mainHandler.post { block() }
                }
            }
        }
        ClipboardHistoryStore.shared.hostContextProvider = {
            val ic = currentInputConnection
            if (ic == null) {
                ClipboardHistoryStore.HostContext(null, null, null)
            } else {
                ClipboardHistoryStore.HostContext(
                    before = ic.getTextBeforeCursor(48, 0)?.toString(),
                    selected = ic.getSelectedText(0)?.toString(),
                    after = ic.getTextAfterCursor(48, 0)?.toString()
                )
            }
        }
        keyboardModel = KeyboardViewModel(
            session = session,
            showsNextKeyboardKey = false
        ).apply {
            controller.persistsMandarinMode = true
            feedback = AndroidHapticKeyFeedback(this@NaviInputMethodService)
            onNextKeyboard = { switchNextKeyboard() }
            onDismissKeyboard = { requestHideSelf(0) }
            onOpenSettings = { openContainerApp(openVoiceSettings = false) }
            onOpenVoiceSettings = { openContainerApp(openVoiceSettings = true) }
            attachVoiceContext(this@NaviInputMethodService)
            reloadFromSettings()
            controller.applyStoredMandarinMode(NaviSettingsStore.defaults.getBoolean(NaviSettingsKey.mandarinMode, false))
        }
        syncLayoutClass(resources.configuration)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::keyboardModel.isInitialized) {
            syncLayoutClass(newConfig)
        }
    }

    private fun syncLayoutClass(config: Configuration) {
        val isTablet = config.smallestScreenWidthDp >= 600
        val widthDp = config.screenWidthDp.toDouble().coerceAtLeast(320.0)
        keyboardModel.updateLayoutMetrics(isTablet = isTablet, containerWidthDp = widthDp)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onShowInputRequested(flags: Int, configChange: Boolean): Boolean = true

    override fun onCreateInputView(): View {
        val decorView = window?.window?.decorView
        decorView?.setViewTreeLifecycleOwner(this)
        decorView?.setViewTreeViewModelStoreOwner(this)
        decorView?.setViewTreeSavedStateRegistryOwner(this)

        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            setViewTreeLifecycleOwner(this@NaviInputMethodService)
            setViewTreeViewModelStoreOwner(this@NaviInputMethodService)
            setViewTreeSavedStateRegistryOwner(this@NaviInputMethodService)
            setContent {
                val baseTheme = resolveNaviKeyboardTheme(
                    skin = keyboardModel.activeSkin,
                    layoutClass = keyboardModel.layoutClass
                )
                val theme = if (keyboardModel.usesT9Grid) baseTheme.applyingT9CompactMetrics() else baseTheme
                CompositionLocalProvider(LocalNaviKeyboardTheme provides theme) {
                    SideEffect {
                        window?.window?.let { win ->
                            @Suppress("DEPRECATION")
                            win.navigationBarColor = theme.keyboardBackground.toArgb()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                win.isNavigationBarContrastEnforced = false
                            }
                            WindowCompat.getInsetsController(win, win.decorView).isAppearanceLightNavigationBars = !theme.isDark
                        }
                    }
                    NaviKeyboardView(
                        model = keyboardModel,
                        bottomPadding = theme.dimensions.bottomPadding.dp
                    )
                }
            }
        }
        return VoiceAwareImeContainer(this, keyboardModel).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setViewTreeLifecycleOwner(this@NaviInputMethodService)
            setViewTreeViewModelStoreOwner(this@NaviInputMethodService)
            setViewTreeSavedStateRegistryOwner(this@NaviInputMethodService)
            addView(composeView)
        }
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        syncLayoutClass(resources.configuration)
        ClipboardHistoryStore.shared.startMonitoring()
        keyboardModel.reloadFromSettings()
        keyboardModel.showsNextKeyboardKey = false
        syncReturnKeyType(editorInfo)
        session.warmUpEngine()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!isBatchEditingFromIme) {
            val elapsedSinceImeEditMs = (System.nanoTime() - lastImeTextChangeNano) / 1_000_000L
            val isEchoFromRecentImeEdit = elapsedSinceImeEditMs in 0L..90L && newSelStart == newSelEnd
            if (session.isComposing &&
                session.overrideOutput == null &&
                !isEchoFromRecentImeEdit &&
                newSelStart == 0 &&
                newSelEnd == 0 &&
                candidatesStart == -1 &&
                candidatesEnd == -1
            ) {
                val ic = currentInputConnection
                if (ic != null &&
                    ic.getTextBeforeCursor(1, 0).isNullOrEmpty() &&
                    ic.getTextAfterCursor(1, 0).isNullOrEmpty()
                ) {
                    session.handleExternalHostClear()
                }
            }
            if (session.isComposing &&
                session.overrideOutput == null &&
                session.usesInlinePreedit &&
                !isEchoFromRecentImeEdit &&
                candidatesStart == -1 &&
                candidatesEnd == -1 &&
                (oldSelStart != newSelStart || oldSelEnd != newSelEnd)
            ) {
                session.handleExternalHostClear()
            }
            if (keyboardModel.englishMode &&
                !isEchoFromRecentImeEdit &&
                session.overrideOutput == null &&
                (oldSelStart != newSelStart || oldSelEnd != newSelEnd)
            ) {
                keyboardModel.controller.resetEnglishTypingState()
            }
            if (!session.isComposing && session.overrideOutput == null) {
                ClipboardHistoryStore.shared.notifyHostInteraction()
            }
        }
    }

    private fun handleKeyboardHiddenOrFinished() {
        if (!::session.isInitialized || !::keyboardModel.isInitialized) return
        keyboardModel.handleKeyboardWillDisappear()
        if (session.isComposing) {
            // 先固化輸入框內尚未提交的組字區，避免按返回鍵或意外收起鍵盤時宿主把已打出的字母／片段整段抹除
            isBatchEditingFromIme = true
            lastImeTextChangeNano = System.nanoTime()
            try {
                currentInputConnection?.finishComposingText()
            } catch (_: Throwable) {
            } finally {
                isBatchEditingFromIme = false
            }
            session.handleExternalHostClear()
        }
        keyboardModel.abortVoiceBigBangImmediately()
        keyboardModel.resetTransientStateOnHide()
        session.flushMemory()
        session.trimEngineMemory()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        handleKeyboardHiddenOrFinished()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        handleKeyboardHiddenOrFinished()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::session.isInitialized) {
            session.trimEngineMemory()
        }
        if (::keyboardModel.isInitialized) {
            keyboardModel.trimVoiceEngineMemoryIfLoaded()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::session.isInitialized) {
            session.flushMemory()
            session.trimEngineMemory()
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }

    private fun syncReturnKeyType(editorInfo: EditorInfo?) {
        val imeOptions = editorInfo?.imeOptions ?: EditorInfo.IME_ACTION_UNSPECIFIED
        val kind = ReturnKeyKind.fromImeOptions(imeOptions)
        if (keyboardModel.returnKeyKind != kind) {
            keyboardModel.returnKeyKind = kind
        }
    }

    private fun switchNextKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToNextInputMethod(false)
        } else {
            false
        }
        if (!switched) {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }
    }

    private fun openContainerApp(openVoiceSettings: Boolean = false) {
        if (openVoiceSettings) {
            NaviSettingsStore.defaults.setBoolean(NaviSettingsKey.openVoiceSettingsRequested, true)
        } else {
            NaviSettingsStore.defaults.setBoolean(NaviSettingsKey.openSettingsRequested, true)
        }
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (openVoiceSettings) {
                    putExtra(MainActivity.EXTRA_OPEN_VOICE_SETTINGS, true)
                } else {
                    putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
                }
            }
            startActivity(intent)
            requestHideSelf(0)
        } catch (_: Throwable) {
        }
    }

    internal fun performReturnKeyAction() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        if (info != null && (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                if (sendDefaultEditorAction(true)) {
                    return
                }
            }
        }
        ic.commitText("\n", 1)
    }
}

/**
 * 橋接 Android `InputConnection` 與 `NaviCore.TextOutput`（支援批次編輯、代理對安全刪除與空白鍵觸控板游標移動）。
 */
private class InputConnectionTextOutput(
    private val service: NaviInputMethodService
) : TextOutput {

    private inline fun withBatch(block: (android.view.inputmethod.InputConnection) -> Unit) {
        val ic = service.currentInputConnection ?: return
        service.isBatchEditingFromIme = true
        service.lastImeTextChangeNano = System.nanoTime()
        ic.beginBatchEdit()
        try {
            block(ic)
        } catch (_: Throwable) {
        } finally {
            try {
                ic.endBatchEdit()
            } catch (_: Throwable) {
            }
            service.lastImeTextChangeNano = System.nanoTime()
            service.isBatchEditingFromIme = false
        }
    }

    override fun insert(text: String) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        if (text == "\n") {
            service.isBatchEditingFromIme = true
            try {
                service.currentInputConnection?.finishComposingText()
                service.performReturnKeyAction()
            } finally {
                service.isBatchEditingFromIme = false
            }
        } else {
            withBatch { ic ->
                ic.commitText(text, 1)
            }
        }
    }

    override fun deleteBackward() {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        withBatch { ic ->
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                ic.commitText("", 1)
            } else {
                val before = ic.getTextBeforeCursor(2, 0)?.toString()
                if (!before.isNullOrEmpty()) {
                    val lastCp = before.codePointBefore(before.length)
                    val charCount = Character.charCount(lastCp)
                    ic.deleteSurroundingText(charCount, 0)
                } else {
                    ic.deleteSurroundingText(1, 0)
                }
            }
        }
    }

    override val supportsMarkedText: Boolean
        get() = true

    override fun setMarkedText(text: String) {
        setMarkedText(text, selectedUTF16Offset = null)
    }

    override fun setMarkedText(text: String, selectedUTF16Offset: Int?) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        withBatch { ic ->
            if (text.isEmpty()) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            } else {
                val clampedOffset = selectedUTF16Offset?.coerceIn(0, text.length)
                if (clampedOffset == 0) {
                    ic.setComposingText(text, 0)
                } else {
                    ic.setComposingText(text, 1)
                    if (clampedOffset != null && clampedOffset < text.length) {
                        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
                        if (extracted != null && extracted.selectionEnd >= text.length) {
                            val composingStart = extracted.selectionEnd - text.length
                            val maxDocLen = extracted.text?.length ?: extracted.selectionEnd
                            val target = (composingStart + clampedOffset).coerceIn(0, maxDocLen)
                            ic.setSelection(target, target)
                        }
                    }
                }
            }
        }
    }

    override fun unmarkText() {
        withBatch { ic ->
            ic.finishComposingText()
        }
    }

    override val contextTextForLookup: String?
        get() {
            val ic = service.currentInputConnection ?: return null
            val selected = ic.getSelectedText(0)?.toString()?.trim()
            if (!selected.isNullOrEmpty()) {
                return selected.toCodePointStrings().take(8).joinToString("")
            }
            val before = ic.getTextBeforeCursor(16, 0)?.toString()?.trim()
            if (!before.isNullOrEmpty()) {
                return before.codePointTakeLast(4)
            }
            return null
        }

    override val hasTextBeforeCursor: Boolean
        get() {
            val ic = service.currentInputConnection ?: return false
            val before = ic.getTextBeforeCursor(1, 0)
            if (!before.isNullOrEmpty()) return true
            val selected = ic.getSelectedText(0)
            return !selected.isNullOrEmpty()
        }

    override fun canMoveCursor(offset: Int): Boolean {
        if (offset == 0) return false
        val ic = service.currentInputConnection ?: return false
        return if (offset < 0) {
            !ic.getTextBeforeCursor(1, 0).isNullOrEmpty()
        } else {
            !ic.getTextAfterCursor(1, 0).isNullOrEmpty()
        }
    }

    override fun adjustCursor(offset: Int) {
        if (offset == 0) return
        val ic = service.currentInputConnection ?: return
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null && extracted.selectionStart >= 0 && extracted.text != null) {
            val len = extracted.text.length
            val cur = extracted.selectionEnd.coerceIn(0, len)
            val target = (cur + offset).coerceIn(0, len)
            if (target != cur) {
                withBatch { it.setSelection(target, target) }
            }
            return
        }
        val keyCode = if (offset < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val steps = kotlin.math.abs(offset).coerceAtMost(8)
        repeat(steps) {
            service.sendDownUpKeyEvents(keyCode)
        }
    }

    override fun replaceTrailingText(expectedSuffix: String, replacement: String): Boolean {
        if (expectedSuffix.isEmpty()) return false
        val ic = service.currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(expectedSuffix.length, 0)?.toString() ?: return false
        if (before != expectedSuffix) return false
        withBatch { batchIc ->
            batchIc.deleteSurroundingText(expectedSuffix.length, 0)
            batchIc.commitText(replacement, 1)
        }
        return true
    }
}

/**
 * 監聽單指（或寬指腹拆分雙鄰點）大面積按壓觸發增強語音輸入：
 * - 自動適配已校準像素與未校準 `0..255` 驅動讀數（`VoiceTouchAreaEvaluator`）；
 * - 正常點按與 Slide-to-Key 完全透傳至子視圖，僅於大面積按壓保持滿設定延遲時發出合成 `ACTION_CANCEL` 取消誤觸按鍵並進入語音覆層。
 */
private class VoiceAwareImeContainer(
    context: Context,
    private val model: KeyboardViewModel
) : FrameLayout(context) {

    private var trackingDown = false
    private var areaReached = false
    private var voiceTriggered = false
    private var swallowedSplitPointer = false
    private var downTimeMs = 0L
    private var downUptimeMs = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var maxTouchMajor = 0f
    private var maxSize = 0f
    private var lastSample: VoiceTouchAreaEvaluator.Sample? = null
    private var checkRunnable: Runnable? = null

    private fun cancelCheck() {
        checkRunnable?.let { removeCallbacks(it) }
        checkRunnable = null
    }

    private fun scheduleHoldIfReady() {
        if (checkRunnable != null || !trackingDown || !areaReached || voiceTriggered) return
        val elapsed = (android.os.SystemClock.uptimeMillis() - downUptimeMs).coerceAtLeast(0L)
        val remainingDelay = (model.voiceHoldDelayMs - elapsed).coerceAtLeast(0L)
        val runnable = Runnable {
            checkRunnable = null
            if (trackingDown && areaReached && !voiceTriggered && model.canTriggerVoiceBigBang) {
                voiceTriggered = true
                swallowedSplitPointer = false
                model.cancelPendingTouchesForVoiceTrigger()
                val cancelEvent = MotionEvent.obtain(
                    downTimeMs,
                    android.os.SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_CANCEL,
                    lastX,
                    lastY,
                    0
                )
                super.dispatchTouchEvent(cancelEvent)
                cancelEvent.recycle()
                val nx = (lastX / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val ny = (lastY / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                logTouchSummary(triggered = true)
                model.beginVoiceBigBang(nx, ny, VoiceTriggerMode.THUMB_HOLD)
            }
        }
        checkRunnable = runnable
        postDelayed(runnable, remainingDelay)
    }

    private fun logTouchSummary(triggered: Boolean) {
        if (!model.voiceInputEnabled) return
        val dur = android.os.SystemClock.uptimeMillis() - downUptimeMs
        if (!triggered && dur < 180L) return
        val s = lastSample
        VoiceDebugLogger.log(
            "VOICE-TOUCH",
            "major=${"%.1f".format(maxTouchMajor)} size=${"%.3f".format(maxSize)} " +
                "rangeMax=${"%.0f".format(s?.rangeMax ?: 0f)} raw=${s?.isRawDriverScale ?: false} " +
                "thr=${"%.2f".format(s?.threshold ?: 0f)} area=$areaReached trig=$triggered dur=${dur}ms"
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelCheck()
                voiceTriggered = false
                areaReached = false
                swallowedSplitPointer = false
                maxTouchMajor = 0f
                maxSize = 0f
                lastSample = null
                val topIgnorePx = 44f * density
                if (model.canTriggerVoiceBigBang && ev.pointerCount == 1 && ev.y >= topIgnorePx) {
                    trackingDown = true
                    downTimeMs = ev.downTime
                    downUptimeMs = android.os.SystemClock.uptimeMillis()
                    downX = ev.x
                    downY = ev.y
                    lastX = ev.x
                    lastY = ev.y
                    val sample = VoiceTouchAreaEvaluator.evaluate(
                        ev,
                        0,
                        model.voiceTouchRadiusThresholdDp,
                        density
                    )
                    lastSample = sample
                    maxTouchMajor = max(maxTouchMajor, sample.effectiveMajor)
                    maxSize = max(maxSize, sample.size)
                    if (sample.isLargeArea) {
                        areaReached = true
                        scheduleHoldIfReady()
                    }
                } else {
                    trackingDown = false
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (voiceTriggered) {
                    return true
                }
                if (trackingDown && !voiceTriggered && ev.pointerCount == 2) {
                    val elapsed = android.os.SystemClock.uptimeMillis() - downUptimeMs
                    val dist = hypot(ev.getX(0) - ev.getX(1), ev.getY(0) - ev.getY(1))
                    if (elapsed <= 85L && dist <= 56f * density) {
                        areaReached = true
                        swallowedSplitPointer = true
                        scheduleHoldIfReady()
                        return true
                    } else {
                        trackingDown = false
                        cancelCheck()
                    }
                } else {
                    trackingDown = false
                    cancelCheck()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (voiceTriggered) {
                    return true
                }
                if (swallowedSplitPointer) {
                    if (ev.pointerCount <= 2) {
                        swallowedSplitPointer = false
                    }
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (voiceTriggered) {
                    return true
                }
                if (trackingDown) {
                    lastX = ev.x
                    lastY = ev.y
                    val sample = VoiceTouchAreaEvaluator.evaluate(
                        ev,
                        0,
                        model.voiceTouchRadiusThresholdDp,
                        density
                    )
                    lastSample = sample
                    maxTouchMajor = max(maxTouchMajor, sample.effectiveMajor)
                    maxSize = max(maxSize, sample.size)
                    if (!areaReached && sample.isLargeArea) {
                        areaReached = true
                        scheduleHoldIfReady()
                    }
                    if (hypot(ev.x - downX, ev.y - downY) > 28f * density) {
                        trackingDown = false
                        cancelCheck()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasTracking = trackingDown
                trackingDown = false
                swallowedSplitPointer = false
                cancelCheck()
                if (voiceTriggered) {
                    voiceTriggered = false
                    model.endVoiceBigBang(commit = ev.actionMasked != MotionEvent.ACTION_CANCEL)
                    return true
                } else if (wasTracking) {
                    logTouchSummary(triggered = false)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}
