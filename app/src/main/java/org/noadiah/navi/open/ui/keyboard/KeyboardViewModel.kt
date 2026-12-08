package org.noadiah.navi.open.ui.keyboard

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import org.noadiah.navi.open.core.ASRObservedUnit
import org.noadiah.navi.open.core.Candidate
import org.noadiah.navi.open.core.CandidateDeleteMenuState
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.ClipboardItem
import org.noadiah.navi.open.core.EngineOptions
import org.noadiah.navi.open.core.FlickCrossSpec
import org.noadiah.navi.open.core.FlickDirection
import org.noadiah.navi.open.core.HapticIntensity
import org.noadiah.navi.open.core.InputSession
import org.noadiah.navi.open.core.KaomojiCatalog
import org.noadiah.navi.open.core.KaomojiLibrary
import org.noadiah.navi.open.core.KeyAction
import org.noadiah.navi.open.core.KeyFeedback
import org.noadiah.navi.open.core.KeyTouchSample
import org.noadiah.navi.open.core.KeyVariants
import org.noadiah.navi.open.core.KeyboardController
import org.noadiah.navi.open.core.KeyboardLayout
import org.noadiah.navi.open.core.KeyboardLayoutClass
import org.noadiah.navi.open.core.KeyboardMode
import org.noadiah.navi.open.core.KeyboardSkinID
import org.noadiah.navi.open.core.LetterLayout
import org.noadiah.navi.open.core.LexiconEntry
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviKeyboardDimensions
import org.noadiah.navi.open.core.NaviLexiconEngine
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.ReturnKeyKind
import org.noadiah.navi.open.core.ReverseLookupBlock
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.ShiftState
import org.noadiah.navi.open.core.SyllableOption
import org.noadiah.navi.open.core.T9FlickPopupState
import org.noadiah.navi.open.core.ToolbarPanel
import org.noadiah.navi.open.core.VoiceDebugLogger
import org.noadiah.navi.open.core.VoiceModelManager
import org.noadiah.navi.open.core.VoiceRecognitionMode
import org.noadiah.navi.open.core.rescoreASR
import org.noadiah.navi.open.data.SharedPreferencesKeyValueStore
import org.noadiah.navi.open.voice.AndroidVoiceEngine
import org.noadiah.navi.open.voice.VoiceAudioMeter
import org.noadiah.navi.open.voice.VoiceBigBangState
import org.noadiah.navi.open.voice.VoiceMirrorSegmentItem
import org.noadiah.navi.open.voice.VoiceMirrorSession
import org.noadiah.navi.open.voice.VoiceTriggerMode
import java.util.Currency
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Android 原生觸覺與非同步防堆積按鍵音回饋系統（對齊 iOS Build 24 語義分級與極速連擊阻尼）：
 * 1. 按下瞬間**先觸發線性震動**，再將 `AudioManager.playSoundEffect` 投遞至獨立音訊佇列（附合併防堆積），
 *    徹底消除首鍵喚醒或藍牙耳機連線時的主線程 Binder IPC 停頓；
 * 2. 雙指極速連擊（`< 85ms`）自動套用 `HapticIntensity.rapidFireDampingFactor` 平滑收斂振幅至 `0.78x`，防止馬達餘振混濁；
 * 3. 語義分級：字母鍵短促輕脆、空白／回車／刪除略紮實、選詞與工具列輕點、空白鍵游標滑動與二級選單換選僅觸發純無聲精密刻度震動。
 */
class AndroidHapticKeyFeedback(context: Context) : KeyFeedback {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    private var hapticsOn: Boolean = true
    @Volatile
    private var hapticIntensity: HapticIntensity = HapticIntensity.RIGID_IMPACT
    @Volatile
    private var soundOn: Boolean = true
    private var lastHapticNano: Long = 0L

    init {
        reloadSettings()
    }

    fun reloadSettings() {
        val store = NaviSettingsStore.defaults
        hapticsOn = store.getBoolean(NaviSettingsKey.HAPTICS, true)
        val rawIntensity = store.getDouble(NaviSettingsKey.HAPTIC_INTENSITY, 0.50)
        hapticIntensity = HapticIntensity.from(rawIntensity)
        soundOn = store.getBoolean(NaviSettingsKey.KEY_SOUND, true)
    }

    override fun keyDown(action: KeyAction) {
        if (hapticsOn) {
            val now = System.nanoTime()
            val intervalSec = if (lastHapticNano == 0L) 1.0 else (now - lastHapticNano) / 1_000_000_000.0
            lastHapticNano = now
            val damping = HapticIntensity.rapidFireDampingFactor(intervalSec)
            val isSolidKey = action == KeyAction.Space || action == KeyAction.ReturnKey || action == KeyAction.Delete
            trigger(hapticIntensity, scale = damping * (if (isSolidKey) 1.08f else 0.94f))
        }
        if (soundOn) {
            enqueueSystemKeyClick(action)
        }
    }

    override fun keyRepeat(action: KeyAction) {
        if (hapticsOn) {
            lastHapticNano = System.nanoTime()
            trigger(HapticIntensity.SOFT_IMPACT, scale = 0.85f)
        }
        if (soundOn) {
            enqueueSystemKeyClick(action)
        }
    }

    override fun candidateSelected() {
        if (hapticsOn) {
            lastHapticNano = System.nanoTime()
            trigger(HapticIntensity.LIGHT_IMPACT, scale = 0.90f)
        }
        if (soundOn) {
            enqueueEffect(AudioManager.FX_KEY_CLICK)
        }
    }

    override fun uiTap() {
        if (hapticsOn) {
            lastHapticNano = System.nanoTime()
            trigger(HapticIntensity.LIGHT_IMPACT, scale = 0.88f)
        }
        if (soundOn) {
            enqueueEffect(AudioManager.FX_KEY_CLICK)
        }
    }

    override fun cursorMoved() {
        if (hapticsOn) {
            trigger(HapticIntensity.SOFT_IMPACT, scale = 0.75f)
        }
    }

    override fun menuPop() {
        if (hapticsOn) {
            trigger(hapticIntensity, scale = 1.0f)
        }
    }

    override fun selectionChanged() {
        if (hapticsOn) {
            trigger(HapticIntensity.SOFT_IMPACT, scale = 0.78f)
        }
    }

    fun triggerHaptic(intensitySlider: Double) {
        trigger(HapticIntensity.from(intensitySlider), scale = 1.0f)
    }

    fun trigger(intensity: HapticIntensity, scale: Float = 1.0f) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            val clampedScale = scale.coerceIn(0.45f, 1.15f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vib.hasAmplitudeControl()) {
                val (ms, baseAmp) = when (intensity) {
                    HapticIntensity.SOFT_IMPACT -> 5L to 48
                    HapticIntensity.LIGHT_IMPACT -> 7L to 82
                    HapticIntensity.RIGID_IMPACT -> 9L to 128
                    HapticIntensity.MEDIUM_IMPACT -> 12L to 176
                    HapticIntensity.HEAVY_IMPACT -> 15L to 235
                }
                val amp = (baseAmp * clampedScale).roundToInt().coerceIn(1, 255)
                vib.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effect = when (intensity) {
                    HapticIntensity.SOFT_IMPACT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    HapticIntensity.LIGHT_IMPACT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    HapticIntensity.RIGID_IMPACT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    HapticIntensity.MEDIUM_IMPACT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    HapticIntensity.HEAVY_IMPACT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                }
                vib.vibrate(effect)
            } else {
                val duration = when (intensity) {
                    HapticIntensity.SOFT_IMPACT -> 5L
                    HapticIntensity.LIGHT_IMPACT -> 8L
                    HapticIntensity.RIGID_IMPACT -> 11L
                    HapticIntensity.MEDIUM_IMPACT -> 15L
                    HapticIntensity.HEAVY_IMPACT -> 20L
                }
                @Suppress("DEPRECATION")
                vib.vibrate(duration)
            }
        } catch (_: Throwable) {
        }
    }

    private fun enqueueSystemKeyClick(action: KeyAction) {
        val effectType = when (action) {
            is KeyAction.CharacterKey, is KeyAction.T9Key -> AudioManager.FX_KEYPRESS_STANDARD
            KeyAction.Delete -> AudioManager.FX_KEYPRESS_DELETE
            KeyAction.Space -> AudioManager.FX_KEYPRESS_SPACEBAR
            KeyAction.ReturnKey -> AudioManager.FX_KEYPRESS_RETURN
            else -> AudioManager.FX_KEY_CLICK
        }
        enqueueEffect(effectType)
    }

    private fun enqueueEffect(effectType: Int) {
        val am = audioManager ?: return
        val prev = pendingSoundEffect.getAndSet(effectType)
        if (prev == NO_SOUND_EFFECT) {
            soundExecutor.execute {
                while (true) {
                    val next = pendingSoundEffect.getAndSet(NO_SOUND_EFFECT)
                    if (next == NO_SOUND_EFFECT) break
                    try {
                        am.playSoundEffect(next)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    companion object {
        private const val NO_SOUND_EFFECT = -1
        private val pendingSoundEffect = AtomicInteger(NO_SOUND_EFFECT)
        private val soundExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "navi.keySound").apply {
                isDaemon = true
                priority = Thread.MAX_PRIORITY
            }
        }
    }
}

/**
 * 根據 Android `EditorInfo.imeOptions` 映射回車鍵語義。
 */
fun ReturnKeyKind.Companion.fromImeOptions(imeOptions: Int): ReturnKeyKind {
    if ((imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
        return ReturnKeyKind.DEFAULT
    }
    return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
        EditorInfo.IME_ACTION_GO -> ReturnKeyKind.GO
        EditorInfo.IME_ACTION_SEARCH -> ReturnKeyKind.SEARCH
        EditorInfo.IME_ACTION_SEND -> ReturnKeyKind.SEND
        EditorInfo.IME_ACTION_NEXT -> ReturnKeyKind.NEXT
        EditorInfo.IME_ACTION_DONE -> ReturnKeyKind.DONE
        else -> ReturnKeyKind.DEFAULT
    }
}

/**
 * Compose 可觀察的鍵盤 ViewModel，封裝 `KeyboardController` 與 `InputSession`。
 */
@Stable
class KeyboardViewModel(
    val controller: KeyboardController
) {
    constructor(
        session: InputSession,
        showsNextKeyboardKey: Boolean = false
    ) : this(KeyboardController(session = session, showsNextKeyboardKey = showsNextKeyboardKey))

    private var stateTick by mutableIntStateOf(0)

    /** 皮膚展廳專用預覽覆蓋（設定為非 null 時直接套用預覽皮膚，不影響系統鍵盤）。 */
    var previewSkinOverride by mutableStateOf<KeyboardSkinID?>(null)
    var previewDarkOverride by mutableStateOf<Boolean?>(null)

    var onOpenVoiceSettings: (() -> Unit)? = null

    var voiceInputEnabled by mutableStateOf(false)
        private set
    var voiceRecognitionMode by mutableStateOf(VoiceRecognitionMode.LOCAL)
        private set
    var voiceTouchRadiusThresholdDp by mutableFloatStateOf(30f)
        private set
    var voiceHoldDelayMs by mutableLongStateOf(330L)
        private set
    var voiceBigBangState by mutableStateOf<VoiceBigBangState?>(null)
        private set
    var voiceAudioMeter by mutableStateOf(VoiceAudioMeter())
        private set
    var voiceMirrorSession by mutableStateOf<VoiceMirrorSession?>(null)
        private set

    private var voiceContext: Context? = null
    private var voiceEngine: AndroidVoiceEngine? = null
    private val voiceMainHandler = Handler(Looper.getMainLooper())
    private val voiceRescoreExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "navi.voiceRescore").apply { isDaemon = true }
    }
    private var pendingVoiceDismissRunnable: Runnable? = null

    val appScript: ScriptOutput
        get() {
            stateTick
            return NaviI18n.currentAppScript()
        }

    val canTriggerVoiceBigBang: Boolean
        get() {
            stateTick
            val phase = voiceBigBangState?.phase
            return voiceInputEnabled &&
                previewSkinOverride == null &&
                controller.activePanel == null &&
                controller.mode == KeyboardMode.LETTERS &&
                !controller.isCandidatePanelExpanded &&
                !controller.showsKaomoji &&
                !controller.englishMode &&
                (phase == null || phase == VoiceBigBangState.Phase.COLLAPSING)
        }

    val isVoiceBigBangActive: Boolean
        get() = voiceBigBangState?.isVisible == true

    init {
        controller.onStateChanged = {
            stateTick += 1
        }
        ClipboardHistoryStore.shared.onItemsChanged = {
            stateTick += 1
        }
        (NaviSettingsStore.defaults as? SharedPreferencesKeyValueStore)?.addChangeListener {
            reloadFromSettings()
        }
        controller.currencySymbol = systemCurrencySymbol()
        reloadFromSettings()
    }

    val session: InputSession
        get() {
            stateTick
            return controller.session
        }

    val activeSkin: KeyboardSkinID
        get() {
            stateTick
            return previewSkinOverride ?: controller.skin
        }

    var layoutClass: KeyboardLayoutClass
        get() {
            stateTick
            return controller.layoutClass
        }
        set(value) {
            if (controller.layoutClass != value) {
                controller.layoutClass = value
                stateTick += 1
            }
        }

    fun updateLayoutMetrics(isTablet: Boolean, containerWidthDp: Double) {
        val resolved = NaviKeyboardDimensions.resolveLayoutClass(
            isTablet = isTablet,
            containerWidthDp = containerWidthDp
        )
        layoutClass = resolved
    }

    val showsKaomoji: Boolean
        get() {
            stateTick
            return controller.showsKaomoji
        }

    private val liveCandidates: List<Candidate>
        get() = when {
            controller.showsKaomoji -> KaomojiLibrary.candidates.ifEmpty { KaomojiCatalog.candidates }
            controller.englishMode -> controller.englishCandidates
            else -> controller.session.candidates
        }

    val candidates: List<Candidate>
        get() {
            stateTick
            if (controller.showsKaomoji || controller.englishMode) return liveCandidates
            return displayedCandidates ?: liveCandidates
        }

    private var displayedCandidates by mutableStateOf<List<Candidate>?>(null)
    private var displayedInput by mutableStateOf("")
    private var stripHeld = false
    private var stripScrolling = false

    internal val stateVersion: Int
        get() = stateTick

    /**
     * 把最新候選同步到畫面。手指按住時暫緩；慣性滾動中僅暫緩同一輸入的更新，換了輸入立即套用。
     */
    fun syncDisplayedCandidates(force: Boolean = false) {
        val live = liveCandidates
        val liveInput = controller.session.rawInput
        if (!force) {
            if (stripHeld) return
            if (stripScrolling && liveInput == displayedInput) return
        }
        if (displayedCandidates != live) displayedCandidates = live
        if (displayedInput != liveInput) displayedInput = liveInput
    }

    fun setStripHeld(held: Boolean) {
        if (stripHeld == held) return
        stripHeld = held
        if (!held) syncDisplayedCandidates(force = true)
    }

    fun setStripScrolling(scrolling: Boolean) {
        if (stripScrolling == scrolling) return
        stripScrolling = scrolling
        if (!scrolling) syncDisplayedCandidates(force = true)
    }

    private var stripFullyVisibleIds: List<String> = emptyList()
    private var panelStartIds: List<String> = emptyList()

    /**
     * 展開面板使用的候選序列：完整可見的開頭候選留在橫列，第一個看不全的候選排到面板首位。
     */
    val panelCandidates: List<Candidate>
        get() {
            val all = candidates
            val start = all.zip(panelStartIds).takeWhile { it.first.id == it.second }.size
            return if (start <= 0) all else all.drop(start)
        }

    fun updateStripVisibility(fullyVisibleIds: List<String>) {
        if (stripFullyVisibleIds == fullyVisibleIds) return
        stripFullyVisibleIds = fullyVisibleIds
        controller.updateCandidateStripVisibleIDs(fullyVisibleIds)
    }

    val isComposing: Boolean
        get() {
            stateTick
            return controller.session.isComposing
        }

    val englishMode: Boolean
        get() {
            stateTick
            return controller.englishMode
        }

    val isMandarinMode: Boolean
        get() {
            stateTick
            return controller.isMandarinMode
        }

    val isMandarinReverseLookup: Boolean
        get() {
            stateTick
            return controller.isMandarinReverseLookup
        }

    val showWuReadingInMandarin: Boolean
        get() {
            stateTick
            return controller.showWuReadingInMandarin
        }

    val isInlineDictionarySearchActive: Boolean
        get() {
            stateTick
            return controller.isInlineDictionarySearchActive
        }

    val dictionaryMarkedText: String
        get() {
            stateTick
            return controller.dictionaryMarkedText
        }

    val spaceModeBadgeText: String
        get() {
            stateTick
            return controller.spaceModeBadgeText
        }

    val spaceModeFlashText: String?
        get() {
            stateTick
            return controller.spaceModeFlashText
        }

    val spaceModeFlashOpacity: Float
        get() {
            stateTick
            return controller.spaceModeFlashOpacity
        }

    val spaceModeFlashToken: Int
        get() {
            stateTick
            return controller.spaceModeFlashToken
        }

    val isTrackpadMode: Boolean
        get() {
            stateTick
            return controller.isTrackpadMode
        }

    val candidateDeleteMenu: CandidateDeleteMenuState?
        get() {
            stateTick
            return controller.candidateDeleteMenu
        }

    fun presentCandidateDeleteMenu(candidate: Candidate, anchor: Rect) {
        controller.presentCandidateDeleteMenu(
            candidate = candidate,
            leftPx = anchor.left,
            topPx = anchor.top,
            widthPx = anchor.width,
            heightPx = anchor.height
        )
        stateTick += 1
    }

    fun dismissCandidateDeleteMenu() {
        controller.dismissCandidateDeleteMenu()
        stateTick += 1
    }

    fun confirmDeleteUserMemoryCandidate() {
        controller.confirmDeleteUserMemoryCandidate()
        stateTick += 1
    }

    val committedReverseLookupBlocks: List<ReverseLookupBlock>
        get() {
            stateTick
            return controller.displayedReverseLookupBlocks
        }

    val formattedDictionaryQuery: String
        get() {
            stateTick
            return controller.formattedDictionaryQuery
        }

    val currencySymbol: String
        get() {
            stateTick
            return controller.currencySymbol
        }

    val enhancedTypoCorrection: Boolean
        get() {
            stateTick
            return controller.enhancedTypoCorrection
        }

    val effectiveEnhancedTypoCorrection: Boolean
        get() {
            stateTick
            return controller.effectiveEnhancedTypoCorrection
        }

    val usesT9Grid: Boolean
        get() {
            stateTick
            return controller.usesT9Grid
        }

    fun preferredHeight(baseDimensions: NaviKeyboardDimensions): Double {
        stateTick
        return controller.preferredHeight(baseDimensions)
    }

    val showsT9SyllableBar: Boolean
        get() {
            stateTick
            return controller.showsT9SyllableBar
        }

    val isForcingNewlineReturn: Boolean
        get() {
            stateTick
            return controller.isForcingNewlineReturn
        }

    val t9FlickPopup: T9FlickPopupState?
        get() {
            stateTick
            return controller.t9FlickPopup
        }

    val syllableOptions: List<SyllableOption>
        get() {
            stateTick
            return controller.session.syllableOptions
        }

    val hasSyllableOptions: Boolean
        get() {
            stateTick
            return controller.session.hasSyllableOptions
        }

    val isSelectingSyllable: Boolean
        get() {
            stateTick
            return controller.session.isSelectingSyllable
        }

    val highlightedSyllableIndex: Int
        get() {
            stateTick
            return controller.session.highlightedSyllableIndex
        }

    var variantMenu by mutableStateOf<VariantMenuState?>(null)
        private set

    var keyboardWidthPx by mutableFloatStateOf(0f)

    fun showVariantMenu(items: List<String>, anchor: Rect) {
        variantMenu = VariantMenuState(
            items = items,
            selectedIndex = 0,
            anchorLeftPx = anchor.left,
            anchorTopPx = anchor.top,
            keyWidthPx = anchor.width,
            keyHeightPx = anchor.height
        )
        controller.feedback.menuPop()
        stateTick += 1
    }

    fun variantMenuLayout(): VariantMenuLayout? {
        val menu = variantMenu ?: return null
        val containerWidth = keyboardWidthPx
        if (containerWidth <= 0f) return null
        val margin = 4f
        val count = menu.items.size
        if (count == 0) return null
        val cellWidth = minOf(menu.keyWidthPx, (containerWidth - margin * 2f) / count)
        val totalWidth = cellWidth * count
        var left = menu.anchorLeftPx
        if (left + totalWidth > containerWidth - margin) {
            left = containerWidth - margin - totalWidth
        }
        if (left < margin) left = margin
        return VariantMenuLayout(
            leftPx = left,
            topPx = menu.anchorTopPx - menu.keyHeightPx - 4f,
            cellWidthPx = cellWidth,
            widthPx = totalWidth,
            heightPx = menu.keyHeightPx
        )
    }

    fun updateVariantSelectionAt(xPx: Float) {
        val menu = variantMenu ?: return
        val layout = variantMenuLayout() ?: return
        val index = ((xPx - layout.leftPx) / layout.cellWidthPx)
            .toInt()
            .coerceIn(0, menu.items.size - 1)
        updateVariantSelection(index)
    }

    fun updateVariantSelection(index: Int) {
        val menu = variantMenu ?: return
        if (index == menu.selectedIndex) return
        variantMenu = menu.copy(selectedIndex = index)
        controller.feedback.selectionChanged()
    }

    fun dismissVariantMenu() {
        if (variantMenu == null) return
        variantMenu = null
        stateTick += 1
    }

    fun commitVariantSelection() {
        val menu = variantMenu ?: return
        variantMenu = null
        val text = menu.items.getOrNull(menu.selectedIndex)
        if (!text.isNullOrEmpty()) {
            controller.commitPendingPresses()
            controller.handle(KeyAction.CharacterKey(text))
        }
        stateTick += 1
    }

    fun variantOptionsFor(char: String): List<String>? =
        KeyVariants.options(
            forCharacter = char,
            englishMode = controller.englishMode,
            currencySymbol = controller.currencySymbol
        )

    val rawInput: String
        get() {
            stateTick
            return controller.session.rawInput
        }

    val preeditSelectedText: String
        get() {
            stateTick
            return controller.session.preeditSelectedText
        }

    val preeditReading: String
        get() {
            stateTick
            return controller.session.preeditReading
        }

    var mode: KeyboardMode
        get() {
            stateTick
            return controller.mode
        }
        set(value) {
            if (controller.mode != value) {
                variantMenu = null
                controller.mode = value
                stateTick += 1
            }
        }

    var shift: ShiftState
        get() {
            stateTick
            return controller.shift
        }
        set(value) {
            controller.shift = value
            stateTick += 1
        }

    var isCandidatePanelExpanded: Boolean
        get() {
            stateTick
            return controller.isCandidatePanelExpanded
        }
        set(value) {
            if (value && !controller.isCandidatePanelExpanded) {
                panelStartIds = stripFullyVisibleIds
            }
            controller.isCandidatePanelExpanded = value
            stateTick += 1
        }

    fun toggleCandidatePanel() {
        if (!controller.isCandidatePanelExpanded) {
            panelStartIds = stripFullyVisibleIds
        }
        controller.toggleCandidatePanel()
        stateTick += 1
    }

    var activePanel: ToolbarPanel?
        get() {
            stateTick
            return controller.activePanel
        }
        set(value) {
            controller.activePanel = value
            stateTick += 1
        }

    val dictionaryQuery: String
        get() {
            stateTick
            return controller.dictionaryQuery
        }

    val dictionaryResults: List<LexiconEntry>
        get() {
            stateTick
            return controller.dictionaryResults
        }

    var showsNextKeyboardKey: Boolean
        get() {
            stateTick
            return controller.showsNextKeyboardKey
        }
        set(value) {
            controller.showsNextKeyboardKey = value
            stateTick += 1
        }

    var script: ScriptOutput
        get() {
            stateTick
            return controller.script
        }
        set(value) {
            controller.script = value
            stateTick += 1
        }

    var uiScript: ScriptOutput
        get() {
            stateTick
            return controller.uiScript
        }
        set(value) {
            controller.uiScript = value
            stateTick += 1
        }

    var showsPreeditInBar: Boolean
        get() {
            stateTick
            return controller.showsPreeditInBar
        }
        set(value) {
            controller.showsPreeditInBar = value
            stateTick += 1
        }

    var showsKeyCallouts: Boolean
        get() {
            stateTick
            return controller.showsKeyCallouts
        }
        set(value) {
            controller.showsKeyCallouts = value
            stateTick += 1
        }

    var letterLayout: LetterLayout
        get() {
            stateTick
            return controller.letterLayout
        }
        set(value) {
            controller.letterLayout = value
            stateTick += 1
        }

    val effectiveLetterLayout: LetterLayout
        get() {
            stateTick
            return controller.effectiveLetterLayout
        }

    var returnKeyKind: ReturnKeyKind
        get() {
            stateTick
            return controller.returnKeyKind
        }
        set(value) {
            controller.returnKeyKind = value
            stateTick += 1
        }

    var longPressReturnForcesNewline: Boolean
        get() {
            stateTick
            return controller.longPressReturnForcesNewline
        }
        set(value) {
            controller.longPressReturnForcesNewline = value
            stateTick += 1
        }

    val clipboardItems: List<ClipboardItem>
        get() {
            stateTick
            controller.clipboardStore.reload()
            return controller.clipboardStore.items
        }

    val pinnedClipboardItems: List<ClipboardItem>
        get() {
            stateTick
            controller.clipboardStore.reload()
            return controller.clipboardStore.pinnedItems
        }

    val latestClipboardString: String?
        get() {
            stateTick
            return controller.clipboardStore.latestString
        }

    val layout: KeyboardLayout
        get() {
            stateTick
            return controller.layout
        }

    val isSeparatorKeyActive: Boolean
        get() {
            stateTick
            return controller.isSeparatorKeyActive
        }

    val returnSymbolName: String
        get() {
            stateTick
            return controller.returnSymbolName
        }

    val isReturnKeyProminent: Boolean
        get() {
            stateTick
            return controller.isReturnKeyProminent
        }

    val spaceTitle: String
        get() {
            stateTick
            return controller.spaceTitle
        }

    val returnTitle: String
        get() {
            stateTick
            return controller.returnTitle
        }

    val contextLookupCandidate: String?
        get() {
            stateTick
            return controller.contextLookupCandidate
        }

    var feedback: KeyFeedback
        get() = controller.feedback
        set(value) {
            controller.feedback = value
        }

    var onNextKeyboard: (() -> Unit)?
        get() = controller.onNextKeyboard
        set(value) {
            controller.onNextKeyboard = value
        }

    var onDismissKeyboard: (() -> Unit)?
        get() = controller.onDismissKeyboard
        set(value) {
            controller.onDismissKeyboard = value
        }

    var onOpenSettings: (() -> Unit)?
        get() = controller.onOpenSettings
        set(value) {
            controller.onOpenSettings = value
        }

    var onPreferredHeightChange: ((Double) -> Unit)?
        get() = controller.onPreferredHeightChange
        set(value) {
            controller.onPreferredHeightChange = value
        }

    fun displayText(forCharacter: String): String {
        stateTick
        return controller.displayText(forCharacter)
    }

    fun pressBegan(
        action: KeyAction,
        touchSample: KeyTouchSample? = null,
        timeMs: Long = System.currentTimeMillis()
    ): Int {
        voiceMirrorSession = null
        val token = controller.pressBegan(action, touchSample = touchSample, timeMs = timeMs)
        stateTick += 1
        return token
    }

    fun retargetPendingPress(token: Int, toAction: KeyAction, touchSample: KeyTouchSample?): Boolean {
        val ok = controller.retargetPendingPress(token, toAction, touchSample)
        if (ok) stateTick += 1
        return ok
    }

    fun commitFlickDown(token: Int, flick: String): Boolean {
        val ok = controller.commitFlickDown(token, flick)
        if (ok) stateTick += 1
        return ok
    }

    fun pressCancelled(token: Int) {
        controller.pressCancelled(token)
        stateTick += 1
    }

    fun pressEnded(token: Int, action: KeyAction) {
        controller.pressEnded(token, action)
        stateTick += 1
    }

    fun handleLongPressReturn(): Boolean {
        val handled = controller.triggerLongPressReturnNewline()
        if (handled) stateTick += 1
        return handled
    }

    fun moveCursor(bySteps: Int) {
        controller.moveCursor(bySteps)
        stateTick += 1
    }

    fun beginSpacePress(timeMs: Long = System.currentTimeMillis()): Boolean {
        val committed = controller.beginSpacePress(timeMs)
        stateTick += 1
        return committed
    }

    fun activateTrackpadMode() {
        controller.activateTrackpadMode()
        stateTick += 1
    }

    fun endSpacePress() {
        controller.endSpacePress()
        stateTick += 1
    }

    fun cancelSpacePress() {
        controller.cancelSpacePress()
        stateTick += 1
    }

    fun beginFlickCrossKeyPress(
        spec: FlickCrossSpec,
        primaryAction: KeyAction,
        row: Int,
        col: Int,
        visualMinX: Double,
        visualWidth: Double,
        timeMs: Long = System.currentTimeMillis()
    ) {
        controller.beginFlickCrossKeyPress(
            spec = spec,
            primaryAction = primaryAction,
            row = row,
            col = col,
            visualMinX = visualMinX,
            visualWidth = visualWidth,
            timeMs = timeMs
        )
        stateTick += 1
    }

    fun showFlickCrossGuide() {
        controller.showFlickCrossGuide()
        stateTick += 1
    }

    fun updateFlickCrossDirection(direction: FlickDirection, isLongPressed: Boolean) {
        controller.updateFlickCrossDirection(direction, isLongPressed)
        stateTick += 1
    }

    fun endFlickCrossKeyPress() {
        controller.endFlickCrossKeyPress()
        stateTick += 1
    }

    fun cancelFlickCrossKeyPress() {
        controller.cancelFlickCrossKeyPress()
        stateTick += 1
    }

    fun selectSyllableOption(option: SyllableOption) {
        controller.selectSyllableOption(option)
        stateTick += 1
    }

    fun closeEmojiKeyboard() {
        controller.closeEmojiKeyboard()
        stateTick += 1
    }

    fun performRepeatDelete(): Boolean {
        val deleted = controller.performRepeatDelete()
        stateTick += 1
        return deleted
    }

    fun handle(action: KeyAction, touchSample: KeyTouchSample? = null) {
        voiceMirrorSession = null
        controller.handle(action, touchSample)
        stateTick += 1
    }

    fun togglePanel(panel: ToolbarPanel) {
        voiceMirrorSession = null
        if (panel == ToolbarPanel.CLIPBOARD && controller.activePanel != ToolbarPanel.CLIPBOARD) {
            controller.clipboardStore.syncNow()
        }
        controller.togglePanel(panel)
        stateTick += 1
    }

    fun toggleMandarinMode() {
        voiceMirrorSession = null
        variantMenu = null
        controller.toggleMandarinMode()
        stateTick += 1
    }

    fun activateMandarinReverseLookup() {
        variantMenu = null
        controller.activateMandarinReverseLookup()
        stateTick += 1
    }

    fun handleKeyboardWillDisappear() {
        variantMenu = null
        voiceMirrorSession = null
        abortVoiceBigBangImmediately()
        controller.handleKeyboardWillDisappear()
        stateTick += 1
    }

    fun resetTransientStateOnHide() {
        variantMenu = null
        voiceMirrorSession = null
        abortVoiceBigBangImmediately()
        controller.resetTransientStateOnHide()
        stateTick += 1
    }

    fun setDictionaryQueryText(query: String) {
        controller.setDictionaryQueryText(query)
        stateTick += 1
    }

    fun selectDictionaryEntry(entry: LexiconEntry) {
        controller.selectDictionaryEntry(entry)
        stateTick += 1
    }

    fun insertClipboardItem(item: ClipboardItem) {
        controller.insertClipboardItem(item)
        stateTick += 1
    }

    fun toggleClipboardPin(item: ClipboardItem): ClipboardHistoryStore.PinResult {
        controller.feedback.uiTap()
        val res = controller.clipboardStore.togglePin(item)
        stateTick += 1
        return res
    }

    fun removePinnedClipboardItem(id: String) {
        controller.feedback.uiTap()
        controller.clipboardStore.removePinned(id)
        stateTick += 1
    }

    fun isClipboardItemPinned(text: String): Boolean {
        stateTick
        return controller.clipboardStore.isPinned(text)
    }

    fun clearClipboard() {
        controller.feedback.uiTap()
        controller.clipboardStore.clear()
        stateTick += 1
    }

    fun removeClipboardItem(id: String) {
        controller.feedback.uiTap()
        controller.clipboardStore.remove(id)
        stateTick += 1
    }

    fun select(candidate: Candidate) {
        voiceMirrorSession = null
        controller.select(candidate)
        stateTick += 1
    }

    fun dismissPredictions() {
        controller.dismissPredictions()
        stateTick += 1
    }

    fun toggleScript() {
        voiceMirrorSession = null
        controller.toggleScript()
        stateTick += 1
    }

    fun attachVoiceContext(context: Context) {
        val appCtx = context.applicationContext
        if (voiceContext === appCtx && voiceEngine != null) return
        voiceContext = appCtx
        voiceEngine = AndroidVoiceEngine(appCtx).apply {
            onRecordingStarted = {
                val cur = voiceBigBangState
                if (cur != null && cur.phase == VoiceBigBangState.Phase.ACTIVE) {
                    voiceBigBangState = cur.copy(
                        isMicReady = true,
                        statusText = NaviI18n.text("扗許聽儂講…", appScript)
                    )
                }
            }
            onAudioMeter = { snap ->
                voiceAudioMeter = VoiceAudioMeter(
                    level = snap.level,
                    low = snap.low,
                    mid = snap.mid,
                    high = snap.high
                )
            }
            onPartialTranscript = { fixed, stash ->
                val cur = voiceBigBangState
                if (cur != null && (cur.phase == VoiceBigBangState.Phase.ACTIVE || cur.phase == VoiceBigBangState.Phase.RECOGNIZING)) {
                    val combined = (fixed + stash).trim()
                    if (combined.isNotEmpty()) {
                        voiceBigBangState = cur.copy(statusText = combined)
                    }
                }
            }
            onLoadProgress = { msg ->
                val cur = voiceBigBangState
                if (cur != null && cur.phase != VoiceBigBangState.Phase.IDLE) {
                    voiceBigBangState = cur.copy(statusText = msg)
                }
            }
            onStartFailure = { failure ->
                val msg = when (failure) {
                    AndroidVoiceEngine.StartFailure.MicPermissionDenied ->
                        NaviI18n.text("需要咪克風權限，點我到設定打開", appScript)
                    AndroidVoiceEngine.StartFailure.MicBusyOrUnavailable ->
                        NaviI18n.text("咪克風暫時勿可用", appScript)
                    is AndroidVoiceEngine.StartFailure.WorkerUnavailable ->
                        failure.message
                }
                showVoiceStatusAndDismiss(
                    text = msg,
                    requiresSettings = failure == AndroidVoiceEngine.StartFailure.MicPermissionDenied,
                    dismissDelayMs = 2200L
                )
            }
            onError = { err ->
                VoiceDebugLogger.log("VOICE-VM", "engine error: $err")
                showVoiceStatusAndDismiss(
                    text = err.ifBlank { NaviI18n.text("語音識別失敗", appScript) },
                    requiresSettings = false,
                    dismissDelayMs = 1900L
                )
            }
            onFinalUnits = { units ->
                finalizeVoiceObservedUnits(units)
            }
        }
    }

    var voiceTouchCancelGeneration: Int = 0
        private set

    fun cancelPendingTouchesForVoiceTrigger() {
        voiceTouchCancelGeneration += 1
        variantMenu = null
        controller.cancelAllPendingPresses()
        stateTick += 1
    }

    fun beginVoiceBigBang(originX: Float, originY: Float, triggerMode: VoiceTriggerMode) {
        cancelPendingVoiceDismiss()
        controller.cancelAllPendingPresses()
        variantMenu = null
        controller.dismissCandidateDeleteMenu()
        voiceMirrorSession = null
        if (controller.session.isComposing) {
            controller.session.space()
        }
        controller.dismissPredictions()

        val uiScript = appScript
        val engine = voiceEngine
        if (engine == null) {
            showVoiceStatusAndDismiss(
                text = NaviI18n.text("語音引擎未就緒", uiScript),
                requiresSettings = true,
                dismissDelayMs = 2000L
            )
            return
        }
        if (!engine.isRecordPermissionGranted()) {
            voiceBigBangState = VoiceBigBangState(
                phase = VoiceBigBangState.Phase.ACTIVE,
                triggerMode = triggerMode,
                originX = originX,
                originY = originY,
                startUptimeMs = SystemClock.uptimeMillis(),
                statusText = NaviI18n.text("需要咪克風權限，點我到設定打開", uiScript),
                isMicReady = false,
                requiresSettingsAction = true
            )
            scheduleVoiceAutoDismiss(2600L)
            controller.feedback.uiTap()
            return
        }

        val effectiveMode = VoiceRecognitionMode.effective(NaviSettingsStore.defaults)
        if (effectiveMode == VoiceRecognitionMode.LOCAL && !VoiceModelManager.isModelReady()) {
            voiceBigBangState = VoiceBigBangState(
                phase = VoiceBigBangState.Phase.ACTIVE,
                triggerMode = triggerMode,
                originX = originX,
                originY = originY,
                startUptimeMs = SystemClock.uptimeMillis(),
                statusText = NaviI18n.text("還嘸沒下載語音模型，點我到設定下載", uiScript),
                isMicReady = false,
                requiresSettingsAction = true
            )
            scheduleVoiceAutoDismiss(2600L)
            controller.feedback.uiTap()
            return
        }

        voiceAudioMeter = VoiceAudioMeter()
        voiceBigBangState = VoiceBigBangState(
            phase = VoiceBigBangState.Phase.ACTIVE,
            triggerMode = triggerMode,
            originX = originX,
            originY = originY,
            startUptimeMs = SystemClock.uptimeMillis(),
            statusText = NaviI18n.text("準備聆聽…", uiScript),
            isMicReady = false,
            requiresSettingsAction = false
        )
        controller.feedback.uiTap()
        engine.startRecording(effectiveMode)
    }

    fun endVoiceBigBang(commit: Boolean) {
        val current = voiceBigBangState ?: return
        if (!commit || current.requiresSettingsAction) {
            abortVoiceBigBangImmediately()
            return
        }
        if (current.phase == VoiceBigBangState.Phase.ACTIVE) {
            voiceBigBangState = current.copy(
                phase = VoiceBigBangState.Phase.RECOGNIZING,
                statusText = NaviI18n.text("整理講話內容…", appScript)
            )
            voiceEngine?.stopAndFinalize()
        }
    }

    fun openVoiceSettingsFromOverlay() {
        abortVoiceBigBangImmediately()
        NaviSettingsStore.defaults.setBoolean(NaviSettingsKey.openVoiceSettingsRequested, true)
        (onOpenVoiceSettings ?: onOpenSettings)?.invoke()
    }

    fun abortVoiceBigBangImmediately() {
        cancelPendingVoiceDismiss()
        voiceEngine?.abortRecording()
        voiceBigBangState = null
        voiceAudioMeter = VoiceAudioMeter()
    }

    fun trimVoiceEngineMemoryIfLoaded() {
        voiceEngine?.trimMemory()
    }

    fun toggleVoiceMirrorPopover(segmentId: String, anchorRect: Rect) {
        val session = voiceMirrorSession ?: return
        val nextId = if (session.activePopoverSegmentId == segmentId) null else segmentId
        voiceMirrorSession = session.copy(
            activePopoverSegmentId = nextId,
            activePopoverAnchorRect = if (nextId != null) anchorRect else null
        )
        controller.feedback.uiTap()
    }

    fun dismissVoiceMirrorPopover() {
        val session = voiceMirrorSession ?: return
        if (session.activePopoverSegmentId != null) {
            voiceMirrorSession = session.copy(
                activePopoverSegmentId = null,
                activePopoverAnchorRect = null
            )
        }
    }

    fun dismissVoiceMirrorSession() {
        voiceMirrorSession = null
    }

    fun applyVoiceMirrorAlternative(segmentId: String, replacementText: String) {
        val mirror = voiceMirrorSession ?: return
        val expectedSuffix = mirror.fullCommittedText
        if (expectedSuffix.isEmpty()) return
        val updatedSegments = mirror.segments.map { seg ->
            if (seg.id == segmentId) seg.copy(text = replacementText) else seg
        }
        val newFullText = updatedSegments.joinToString("") { it.text }
        val replaced = controller.session.output?.replaceTrailingText(expectedSuffix, newFullText) == true
        if (replaced) {
            controller.feedback.uiTap()
            voiceMirrorSession = mirror.copy(
                segments = updatedSegments,
                activePopoverSegmentId = null,
                activePopoverAnchorRect = null
            )
        } else {
            voiceMirrorSession = null
        }
    }

    private fun finalizeVoiceObservedUnits(units: List<ASRObservedUnit>) {
        if (units.isEmpty()) {
            showVoiceStatusAndDismiss(
                text = NaviI18n.text("嘸沒聽清講啥", appScript),
                requiresSettings = false,
                dismissDelayMs = 1200L
            )
            return
        }
        val lexicon = controller.session.engine as? NaviLexiconEngine
        val beforeContext = ClipboardHistoryStore.shared.hostContextProvider?.invoke()?.before
        voiceRescoreExecutor.execute {
            val rescored = if (lexicon != null) {
                lexicon.rescoreASR(units = units, previousContext = beforeContext)
            } else {
                val raw = units.joinToString("") { it.text }
                org.noadiah.navi.open.core.ASRRescoreResult(
                    text = raw,
                    rawText = raw,
                    segments = emptyList(),
                    elapsedMs = 0.0
                )
            }
            voiceMainHandler.post {
                val cur = voiceBigBangState
                if (cur == null || cur.phase == VoiceBigBangState.Phase.IDLE) {
                    return@post
                }
                val finalText = rescored.text
                if (finalText.isBlank()) {
                    showVoiceStatusAndDismiss(
                        text = NaviI18n.text("嘸沒聽清講啥", appScript),
                        requiresSettings = false,
                        dismissDelayMs = 1200L
                    )
                    return@post
                }
                val out = controller.session.overrideOutput ?: controller.session.output
                out?.insert(finalText)
                val items = rescored.segments.map { VoiceMirrorSegmentItem.fromRescoredSegment(it) }
                voiceMirrorSession = if (items.any { it.showsBlueUnderline }) {
                    VoiceMirrorSession(segments = items)
                } else {
                    null
                }
                voiceBigBangState = cur.copy(
                    phase = VoiceBigBangState.Phase.COLLAPSING,
                    collapseStartUptimeMs = SystemClock.uptimeMillis(),
                    statusText = ""
                )
                voiceAudioMeter = VoiceAudioMeter()
                scheduleVoiceAutoDismiss(240L)
            }
        }
    }

    private fun showVoiceStatusAndDismiss(
        text: String,
        requiresSettings: Boolean,
        dismissDelayMs: Long
    ) {
        val prev = voiceBigBangState
        voiceBigBangState = (prev ?: VoiceBigBangState()).copy(
            phase = VoiceBigBangState.Phase.ACTIVE,
            isMicReady = false,
            requiresSettingsAction = requiresSettings,
            statusText = text
        )
        voiceAudioMeter = VoiceAudioMeter()
        scheduleVoiceAutoDismiss(dismissDelayMs)
    }

    private fun cancelPendingVoiceDismiss() {
        pendingVoiceDismissRunnable?.let { voiceMainHandler.removeCallbacks(it) }
        pendingVoiceDismissRunnable = null
    }

    private fun scheduleVoiceAutoDismiss(delayMs: Long) {
        cancelPendingVoiceDismiss()
        val r = Runnable {
            pendingVoiceDismissRunnable = null
            voiceBigBangState = null
            voiceAudioMeter = VoiceAudioMeter()
        }
        pendingVoiceDismissRunnable = r
        voiceMainHandler.postDelayed(r, delayMs)
    }

    fun reloadFromSettings() {
        val store = NaviSettingsStore.defaults
        val loadedOptions = EngineOptions.load(store)
        controller.reloadPreferences(store)
        val preserveMandarin = controller.isMandarinMode
        val resolvedOutputScript = controller.script
        val resolvedLayout = controller.effectiveLetterLayout
        val resolvedEnhanced = controller.effectiveEnhancedTypoCorrection
        controller.session.updateEngineOptions { opts ->
            opts.scheme = loadedOptions.scheme
            opts.checkedToneCoda = loadedOptions.checkedToneCoda
            opts.script = resolvedOutputScript
            opts.allowsMandarinPinyin = loadedOptions.allowsMandarinPinyin
            opts.distinguishesTsiedoe = loadedOptions.distinguishesTsiedoe
            opts.affricateShorthand = loadedOptions.affricateShorthand
            opts.palatalNasalShorthand = loadedOptions.palatalNasalShorthand
            opts.nasalMedialShorthand = loadedOptions.nasalMedialShorthand
            opts.accent = loadedOptions.accent.copy()
            opts.preferredVariants = loadedOptions.preferredVariants
            opts.enabledDomains = loadedOptions.enabledDomains
            opts.letterLayout = resolvedLayout
            opts.enhancedTypoCorrection = resolvedEnhanced
            opts.toneKeyEnabled = loadedOptions.toneKeyEnabled
            opts.strictToneInput = loadedOptions.strictToneInput
            opts.isMandarinMode = preserveMandarin
            opts.showWuReadingInMandarin = loadedOptions.showWuReadingInMandarin
        }
        val inline = store.getBoolean(NaviSettingsKey.INLINE_PREEDIT, true)
        controller.session.usesInlinePreedit = inline
        controller.showsPreeditInBar = !inline
        (controller.feedback as? AndroidHapticKeyFeedback)?.reloadSettings()
        voiceInputEnabled = store.getBoolean(NaviSettingsKey.VOICE_INPUT_ENABLED, false)
        voiceRecognitionMode = VoiceRecognitionMode.effective(store)
        voiceTouchRadiusThresholdDp = store.getDouble(NaviSettingsKey.VOICE_TOUCH_RADIUS_THRESHOLD, 30.0)
            .toFloat()
            .coerceIn(22f, 42f)
        voiceHoldDelayMs = store.getDouble(NaviSettingsKey.VOICE_HOLD_DELAY_MS, 330.0)
            .toLong()
            .coerceIn(200L, 600L)
        stateTick += 1
    }
}

/**
 * 長按變體選單狀態。錨點與尺寸皆為根視圖座標的像素值，供鍵盤疊層定位。
 */
data class VariantMenuState(
    val items: List<String>,
    val selectedIndex: Int,
    val anchorLeftPx: Float,
    val anchorTopPx: Float,
    val keyWidthPx: Float,
    val keyHeightPx: Float
)

data class VariantMenuLayout(
    val leftPx: Float,
    val topPx: Float,
    val cellWidthPx: Float,
    val widthPx: Float,
    val heightPx: Float
)

private fun systemCurrencySymbol(): String = try {
    val locale = Locale.getDefault()
    Currency.getInstance(locale)?.symbol ?: "¥"
} catch (_: Throwable) {
    "¥"
}
