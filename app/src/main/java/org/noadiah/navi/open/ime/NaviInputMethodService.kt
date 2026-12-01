package org.noadiah.navi.open.ime

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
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
            feedback = AndroidHapticKeyFeedback(this@NaviInputMethodService)
            onNextKeyboard = { switchNextKeyboard() }
            onDismissKeyboard = { requestHideSelf(0) }
            onOpenSettings = { openContainerApp() }
            reloadFromSettings()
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

        return ComposeView(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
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

    private fun openContainerApp() {
        NaviSettingsStore.defaults.setBoolean(NaviSettingsKey.openSettingsRequested, true)
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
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
}
