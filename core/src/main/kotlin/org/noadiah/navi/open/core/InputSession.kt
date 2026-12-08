package org.noadiah.navi.open.core

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 文字輸出目標。鍵盤服務中由 `InputConnection` 封裝實作，測試與試打遊樂場中由 `BufferTextOutput` 實作。 */
interface TextOutput {
    fun insert(text: String)
    fun deleteBackward()
    val supportsMarkedText: Boolean get() = false
    fun setMarkedText(text: String) {}
    /** 設定／替換暫定文字並指定暫定文字內的游標位置（UTF-16 偏移量；`null` 表示置於末尾）。 */
    fun setMarkedText(text: String, selectedUTF16Offset: Int?) {
        setMarkedText(text)
    }
    fun unmarkText() {}
    val contextTextForLookup: String? get() = null
    val hasTextBeforeCursor: Boolean get() = true
    fun canMoveCursor(offset: Int): Boolean = offset != 0 && hasTextBeforeCursor
    fun adjustCursor(offset: Int) {}
    /** 替換光標前剛上屏的尾部字面文字（用於語音藍線校對條原地更正異寫字）。 */
    fun replaceTrailingText(expectedSuffix: String, replacement: String): Boolean = false
}

/** 記憶體內的輸出緩衝，供預覽、試打與測試使用。行為模擬內嵌預編輯（Composing Text）。 */
class BufferTextOutput(var text: String = "") : TextOutput {
    var markedText: String = ""
        private set

    /** 當前暫定文字內的游標 UTF-16 偏移量（無暫定文字時為 `null`）。 */
    var markedCursorOffset: Int? = null
        private set

    var cursorOffset: Int = 0
        private set

    override fun insert(text: String) {
        markedText = ""
        markedCursorOffset = null
        this.text += text
    }

    override fun deleteBackward() {
        if (markedText.isNotEmpty()) {
            markedText = ""
            markedCursorOffset = null
            return
        }
        if (text.isNotEmpty()) {
            val lastCp = text.codePointBefore(text.length)
            text = text.substring(0, text.length - Character.charCount(lastCp))
        }
    }

    override val supportsMarkedText: Boolean get() = true

    override fun setMarkedText(text: String) {
        markedText = text
        markedCursorOffset = text.length
    }

    override fun setMarkedText(text: String, selectedUTF16Offset: Int?) {
        markedText = text
        val maxLen = text.length
        markedCursorOffset = min(max(selectedUTF16Offset ?: maxLen, 0), maxLen)
    }

    override fun unmarkText() {
        text += markedText
        markedText = ""
        markedCursorOffset = null
    }

    override val contextTextForLookup: String?
        get() {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            return trimmed.codePointTakeLast(4)
        }

    override val hasTextBeforeCursor: Boolean
        get() = markedText.isNotEmpty() || text.isNotEmpty()

    override fun canMoveCursor(offset: Int): Boolean =
        offset != 0 && (markedText.isNotEmpty() || text.isNotEmpty())

    override fun adjustCursor(offset: Int) {
        cursorOffset += offset
    }

    override fun replaceTrailingText(expectedSuffix: String, replacement: String): Boolean {
        if (!text.endsWith(expectedSuffix)) return false
        text = text.dropLast(expectedSuffix.length) + replacement
        markedText = ""
        markedCursorOffset = null
        return true
    }
}

/** 組字狀態機：管理原始輸入、已選片段與候選詞。與 UI 完全解耦。 */
class InputSession(
    engine: InputEngine = SampleLexiconEngine(),
    var output: TextOutput? = null
) {
    private data class SelectedSegmentSnapshot(
        val remainingInputCountAtSelection: Int,
        val removedTouchSamples: Map<Int, KeyTouchSample>,
        val consumedLockSnapshots: List<LockedSyllableSnapshot> = emptyList()
    )

    private data class LockedSyllableSnapshot(
        var prefixLength: Int,
        val insertedLength: Int,
        val originalDigits: String,
        val remainingCountAfterLock: Int
    )

    var onStateChanged: (() -> Unit)? = null

    /**
     * Android 宿主可注入主執行緒派發器（如 `Handler(Looper.getMainLooper())::post`），
     * 確保非同步查詞、推薦與聯想更新一律落回 UI 主執行緒；純 JVM 單元測試為 `null` 時使用背景協程。
     */
    var uiExecutor: ((() -> Unit) -> Unit)? = null

    /** 選詞上屏通知：回傳本次實際選取並提交的各段候選。 */
    var onDidCommitSegments: ((List<Candidate>) -> Unit)? = null

    /** 直接輸出字面量（標點、空白、換行、英文等）通知。 */
    var onDidInsertLiteral: ((String) -> Unit)? = null

    /** 非組字狀態下向宿主輸入框執行退格刪除 1 個字元的通知。 */
    var onDidDeleteCommittedCharacter: (() -> Unit)? = null

    var rawInput: String = ""
        private set(value) {
            field = value
            updateComposingFlag()
            if (touchSamples.isNotEmpty()) {
                val len = value.length
                touchSamples.keys.removeIf { it >= len }
            }
        }

    /** 按鍵容錯：`rawInput` 下標 → 觸點附近的鄰鍵與距離罰分樣本。 */
    private val touchSamples = mutableMapOf<Int, KeyTouchSample>()

    /** 對應 `selectedSegments` 每一次分段選詞當下的剩餘拼音長度與鄰鍵容錯快照，供退格撤銷選字時無損還原。 */
    private val segmentSnapshots = mutableListOf<SelectedSegmentSnapshot>()

    /** 九鍵點選頂部讀音鎖定後的退格還原快照棧。 */
    private val syllableLockSnapshots = mutableListOf<LockedSyllableSnapshot>()

    var selectedSegments: List<Candidate> = emptyList()
        private set(value) {
            field = value
            updateComposingFlag()
        }

    var candidates: List<Candidate> = emptyList()
        private set

    /** 九鍵組字時頂部橫向「選讀音列」的可選拼音／單字母項（26 鍵模式下為空）。 */
    var syllableOptions: List<SyllableOption> = emptyList()
        private set

    /** 獨立布林觀察屬性：僅在可選讀音「有無」翻轉時寫入。 */
    var hasSyllableOptions: Boolean = false
        private set

    /** 九鍵模式下是否處於「選拼音」聚焦高亮態（由左下角「選拼音」鍵切換／循環選取）。 */
    var isSelectingSyllable: Boolean = false
        private set

    /** 「選拼音」聚焦態下當前高亮的讀音索引。 */
    var highlightedSyllableIndex: Int = 0
        private set

    var isComposing: Boolean = false
        private set

    /** 內嵌組字期間由長按空白鍵移動的光標位置（位於 `rawInput` 內的字元偏移 `0..<rawInput.length`；`null` 表示位於最末端 `rawInput.length`）。 */
    var composingCursorIndex: Int? = null
        private set

    /** 臨時接管組字與上屏輸出的覆寫目標（如上海話模式下展開詞典搜尋欄時將選詞寫入搜尋框，不寫入宿主 `output` 亦不記錄個人記憶）。 */
    var overrideOutput: TextOutput? = null
        set(value) {
            if (field !== value) {
                field = value
                isMarking = false
                lastMarkedText = ""
                lastMarkedCursorOffset = null
            }
        }

    private val activeOutput: TextOutput?
        get() = overrideOutput ?: output

    var engine: InputEngine = engine
        set(value) {
            field = value
            refresh()
        }

    /** 打字時候選列取前 120 條；展開完整候選面板時擴充至 300。 */
    var candidateLimit: Int = 120
    var usesAsyncLookup: Boolean = false
    private var lookupGeneration: Int = 0
    private var appliedGeneration: Int = 0
    private var lookupInFlight: Boolean = false
    private var dictionarySearchGeneration: Int = 0
    private var englishLookupGeneration: Int = 0

    /** 引擎背景工作串行佇列（非同步模式）：候選查詢、選詞記憶、上屏聯想依提交順序執行。 */
    private val engineQueue = Executors.newSingleThreadExecutor { r ->
        Thread(r, "navi.engine").apply { isDaemon = true }
    }

    /** 最近一次背景查詢結果與單槽位按下預熱快取。 */
    private val lookupBox = LookupResultBox()

    var usesInlinePreedit: Boolean = true
        set(value) {
            field = value
            if (!value) clearMarkedText()
        }

    private var isMarking: Boolean = false
    private var lastMarkedText: String = ""
    private var lastMarkedCursorOffset: Int? = null

    /** 組字中直接輸入標點／字面量時，暫存 `commitBest()` 產生的文字，與標點合併為單次原子輸出。 */
    private var deferredCommitBuffer: String? = null

    var lastCommittedTraditional: String = ""
        private set

    /** 是否允許緊接的一次非組字 Backspace 回滾剛上屏一輪寫入的自組詞／上下文記憶（選錯反悔機制）。 */
    private var canUndoLastCommitMemory: Boolean = false

    var preeditReading: String = ""
        private set

    private val asyncScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun dispatchToUI(block: () -> Unit) {
        val exec = uiExecutor
        if (exec != null) {
            exec(block)
        } else {
            asyncScope.launch { block() }
        }
    }

    private fun updateComposingFlag() {
        val composing = rawInput.isNotEmpty() || selectedSegments.isNotEmpty()
        if (composing != isComposing) {
            isComposing = composing
        }
    }

    val preeditSelectedText: String
        get() = selectedSegments.joinToString("") { it.text }

    val inlinePreeditText: String
        get() = preeditSelectedText + preeditReading

    /** 當前組字查詢應參考的前文語義上下文：若正在分段選詞，優先採用剛揀定的前綴片段；否則採用上一輪已上屏詞。 */
    private val activeComposingContext: String?
        get() {
            val lastSeg = selectedSegments.lastOrNull { !it.isEmoji && it.traditionalText.isNotEmpty() }
            if (lastSeg != null) return lastSeg.traditionalText
            return lastCommittedTraditional.ifEmpty { null }
        }

    /** 九鍵模式輸入單個數字編碼鍵（`"2".."9"`）。 */
    fun typeT9Digit(digit: String) {
        if (digit.length != 1 || digit[0] !in '2'..'9') {
            insertLiteral(digit)
            return
        }
        ClipboardHistoryStore.shared.notifyTypingActivity()
        canUndoLastCommitMemory = false
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
        insertIntoRawInput(digit, touchSample = null)
        refresh()
        onStateChanged?.invoke()
    }

    /** 九鍵模式雙指重疊快打時一次性提交多個數字鍵（`"2".."9"`）。 */
    fun typeT9DigitBatch(digits: List<String>) {
        if (digits.size <= 1) {
            digits.firstOrNull()?.let { typeT9Digit(it) }
            return
        }
        if (!digits.all { it.length == 1 && it[0] in '2'..'9' }) {
            for (d in digits) typeT9Digit(d)
            return
        }
        ClipboardHistoryStore.shared.notifyTypingActivity()
        canUndoLastCommitMemory = false
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
        if (composingCursorIndex != null) {
            for (d in digits) {
                insertIntoRawInput(d, touchSample = null)
            }
        } else {
            rawInput += digits.joinToString("")
        }
        refresh()
        onStateChanged?.invoke()
    }

    /** 九鍵組字中點選頂部橫向「選讀音列」的某個拼音／單字母項：將首段未鎖定數字替換為明確讀音並插入 `'` 邊界。 */
    fun selectSyllableOption(option: SyllableOption) {
        if (!isComposing) return
        ClipboardHistoryStore.shared.notifyTypingActivity()
        canUndoLastCommitMemory = false
        if (!materializeSyllableLock(option)) return
        refresh()
        onStateChanged?.invoke()
    }

    private fun materializeSyllableLock(option: SyllableOption): Boolean {
        if (option.consumedCount <= 0 || option.text.isEmpty()) return false
        val firstDigitIdx = rawInput.indexOfFirst { it in '2'..'9' }
        if (firstDigitIdx < 0) return false
        val endIdx = min(rawInput.length, firstDigitIdx + option.consumedCount)
        if (endIdx <= firstDigitIdx) return false

        val originalDigits = rawInput.substring(firstDigitIdx, endIdx)
        val prefix = rawInput.substring(0, firstDigitIdx)
        var suffix = rawInput.substring(endIdx)
        val removedTrailingApos = suffix.startsWith('\'')
        if (removedTrailingApos) {
            suffix = suffix.substring(1)
        }
        val inserted = option.text + "'"
        val delta = inserted.length - originalDigits.length - (if (removedTrailingApos) 1 else 0)
        for (i in syllableLockSnapshots.indices) {
            if (syllableLockSnapshots[i].prefixLength >= endIdx) {
                syllableLockSnapshots[i].prefixLength += delta
            }
        }
        syllableLockSnapshots.add(
            LockedSyllableSnapshot(
                prefixLength = prefix.length,
                insertedLength = inserted.length,
                originalDigits = originalDigits,
                remainingCountAfterLock = suffix.length
            )
        )
        syllableLockSnapshots.sortBy { it.prefixLength }
        val newRawInput = prefix + inserted + suffix
        val cur = composingCursorIndex
        if (cur != null && cur > firstDigitIdx) {
            val nextCur = if (cur >= endIdx) (cur + delta) else (prefix.length + inserted.length)
            composingCursorIndex = if (nextCur < newRawInput.length) nextCur else null
        }
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        rawInput = newRawInput
        return true
    }

    private fun isTrailingApostropheOfLockedSyllable(index: Int, str: String): Boolean {
        if (index < 0 || index >= str.length || str[index] != '\'') return false
        return syllableLockSnapshots.any { it.prefixLength + it.insertedLength - 1 == index }
    }

    private fun restoreSyllableLocks(consumedLocks: List<LockedSyllableSnapshot>?, shiftingExistingBy: Int) {
        if (shiftingExistingBy > 0) {
            for (i in syllableLockSnapshots.indices) {
                syllableLockSnapshots[i].prefixLength += shiftingExistingBy
            }
        }
        if (!consumedLocks.isNullOrEmpty()) {
            syllableLockSnapshots.addAll(consumedLocks)
            syllableLockSnapshots.sortBy { it.prefixLength }
        }
    }

    private val activeHighlightedSyllableOption: SyllableOption?
        get() {
            if (!isSelectingSyllable || syllableOptions.isEmpty()) return null
            if (highlightedSyllableIndex !in syllableOptions.indices) return null
            return syllableOptions[highlightedSyllableIndex]
        }

    private fun previewInputForSyllableOption(option: SyllableOption): String? {
        if (option.consumedCount <= 0 || option.text.isEmpty()) return null
        val firstDigitIdx = rawInput.indexOfFirst { it in '2'..'9' }
        if (firstDigitIdx < 0) return null
        val endIdx = min(rawInput.length, firstDigitIdx + option.consumedCount)
        if (endIdx <= firstDigitIdx) return null
        val prefix = rawInput.substring(0, firstDigitIdx)
        var suffix = rawInput.substring(endIdx)
        if (suffix.startsWith('\'')) {
            suffix = suffix.substring(1)
        }
        return prefix + option.text + "'" + suffix
    }

    private val effectiveLookupInput: String
        get() {
            val cur = composingCursorIndex
            if (cur != null) {
                val clamped = min(max(cur, 0), rawInput.length)
                return rawInput.substring(0, clamped)
            }
            val opt = activeHighlightedSyllableOption
            if (opt != null) {
                previewInputForSyllableOption(opt)?.let { return it }
            }
            return rawInput
        }

    private val effectiveTouchSamples: Map<Int, KeyTouchSample>
        get() {
            if (activeHighlightedSyllableOption != null) return emptyMap()
            val cur = composingCursorIndex
            if (cur != null) return touchSamples.filterKeys { it < cur }
            return touchSamples.toMap()
        }

    private fun insertIntoRawInput(character: String, touchSample: KeyTouchSample?) {
        val cur = composingCursorIndex
        if (cur == null || cur < 0 || cur >= rawInput.length) {
            composingCursorIndex = null
            val index = rawInput.length
            if (touchSample != null && character != "'" && (touchSample.alt1 != null || touchSample.alt2 != null)) {
                touchSamples[index] = touchSample
            }
            rawInput += character
            return
        }
        val delta = character.length
        if (touchSamples.isNotEmpty() || (touchSample != null && character != "'")) {
            val shifted = mutableMapOf<Int, KeyTouchSample>()
            for ((k, v) in touchSamples) {
                shifted[if (k >= cur) k + delta else k] = v
            }
            if (touchSample != null && character != "'" && (touchSample.alt1 != null || touchSample.alt2 != null)) {
                shifted[cur] = touchSample
            }
            touchSamples.clear()
            touchSamples.putAll(shifted)
        }
        for (i in syllableLockSnapshots.indices) {
            if (syllableLockSnapshots[i].prefixLength >= cur) {
                syllableLockSnapshots[i].prefixLength += delta
            }
        }
        rawInput = rawInput.substring(0, cur) + character + rawInput.substring(cur)
        val nextCur = cur + delta
        composingCursorIndex = if (nextCur < rawInput.length) nextCur else null
    }

    /** 九鍵左下角「選拼音」鍵：首次按下聚焦高亮頂部首個讀音，再次按下循環切換至下一個讀音，並即時同步更新候選詞與內嵌預編輯。 */
    fun toggleOrAdvanceSyllableSelection() {
        if (!isComposing || syllableOptions.isEmpty()) return
        ClipboardHistoryStore.shared.notifyTypingActivity()
        if (!isSelectingSyllable) {
            isSelectingSyllable = true
            highlightedSyllableIndex = 0
        } else {
            highlightedSyllableIndex = (highlightedSyllableIndex + 1) % syllableOptions.size
        }
        refresh()
        onStateChanged?.invoke()
    }

    /** 輸入一個字符。小寫字母進入組字，其餘字符直接上屏（必要時先提交當前組字）。 */
    fun type(character: String, alternative: Char? = null) {
        val sample = if (alternative != null && alternative in 'a'..'z') {
            KeyTouchSample(alt1 = alternative, penalty1 = 1200)
        } else {
            null
        }
        type(character, touchSample = sample)
    }

    /** 輸入一個字符並附帶連續觸點鄰鍵樣本。 */
    fun type(character: String, touchSample: KeyTouchSample?) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        if (character == "´") {
            val cur = composingCursorIndex
            val inspectChar: Char? = when {
                cur != null && cur > 0 && cur <= rawInput.length -> rawInput[cur - 1]
                cur == null -> rawInput.lastOrNull()
                else -> null
            }
            if (inspectChar != null && (inspectChar in 'a'..'z' || inspectChar in '2'..'9')) {
                canUndoLastCommitMemory = false
                isSelectingSyllable = false
                highlightedSyllableIndex = 0
                (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
                insertIntoRawInput("´", touchSample = null)
                refresh()
                onStateChanged?.invoke()
            }
            return
        }
        val cur = composingCursorIndex
        val allowsApostropheHere = if (cur != null) cur > 0 else rawInput.isNotEmpty()
        if (character.length == 1) {
            val c = character[0]
            if (c in 'a'..'z' || (c == '\'' && allowsApostropheHere)) {
                canUndoLastCommitMemory = false
                isSelectingSyllable = false
                highlightedSyllableIndex = 0
                (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
                insertIntoRawInput(character, touchSample = touchSample)
                refresh()
                onStateChanged?.invoke()
                return
            }
        }
        insertLiteral(character)
    }

    /** 雙指重疊快打時一次性提交多個按鍵字元：若全為小寫字母，合併為單次 `rawInput` 更新與單次 `refresh()`。 */
    fun typeBatch(items: List<Pair<String, KeyTouchSample?>>) {
        if (items.size <= 1) {
            items.firstOrNull()?.let { type(it.first, touchSample = it.second) }
            return
        }
        val allPureLowercaseLetters = items.all { (ch, _) -> ch.length == 1 && ch[0] in 'a'..'z' }
        if (!allPureLowercaseLetters) {
            for ((ch, sample) in items) {
                type(ch, touchSample = sample)
            }
            return
        }
        ClipboardHistoryStore.shared.notifyTypingActivity()
        canUndoLastCommitMemory = false
        (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
        if (composingCursorIndex != null) {
            for ((ch, sample) in items) {
                insertIntoRawInput(ch, touchSample = sample)
            }
            refresh()
            onStateChanged?.invoke()
            return
        }
        var nextIndex = rawInput.length
        val sb = StringBuilder(items.size)
        for ((ch, sample) in items) {
            if (sample != null && (sample.alt1 != null || sample.alt2 != null)) {
                touchSamples[nextIndex] = sample
            }
            sb.append(ch)
            nextIndex += 1
        }
        rawInput += sb.toString()
        refresh()
        onStateChanged?.invoke()
    }

    /** 直接上屏一段文字（標點、數字、大寫字母）。組字中先提交首選並與該文字合併為單次原子輸出。 */
    fun insertLiteral(text: String) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        if (isComposing) {
            deferredCommitBuffer = ""
            commitBest()
            canUndoLastCommitMemory = false
            val combined = (deferredCommitBuffer ?: "") + text
            deferredCommitBuffer = null
            clearPredictions()
            flushOutput(combined)
            onDidInsertLiteral?.invoke(text)
        } else {
            canUndoLastCommitMemory = false
            clearPredictions()
            activeOutput?.insert(text)
            onDidInsertLiteral?.invoke(text)
        }
        onStateChanged?.invoke()
    }

    fun deleteBackward() {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        val cur = composingCursorIndex
        if (cur != null) {
            if (cur > 0 && cur <= rawInput.length) {
                val removeIdx = cur - 1
                val lockIdx = syllableLockSnapshots.indexOfFirst {
                    it.prefixLength + it.insertedLength - 1 == removeIdx
                }
                if (lockIdx >= 0 && rawInput[removeIdx] == '\'') {
                    val lockSnap = syllableLockSnapshots.removeAt(lockIdx)
                    val lockStart = lockSnap.prefixLength
                    val lockEnd = lockSnap.prefixLength + lockSnap.insertedLength
                    val origCount = lockSnap.originalDigits.length
                    val delta = origCount - lockSnap.insertedLength
                    if (touchSamples.isNotEmpty()) {
                        val shifted = mutableMapOf<Int, KeyTouchSample>()
                        for ((k, v) in touchSamples) {
                            if (k < lockStart) {
                                shifted[k] = v
                            } else if (k >= lockEnd) {
                                shifted[k + delta] = v
                            }
                        }
                        touchSamples.clear()
                        touchSamples.putAll(shifted)
                    }
                    for (i in syllableLockSnapshots.indices) {
                        if (syllableLockSnapshots[i].prefixLength >= lockEnd) {
                            syllableLockSnapshots[i].prefixLength += delta
                        }
                    }
                    val prefix = rawInput.substring(0, lockStart)
                    val suffix = rawInput.substring(lockEnd)
                    rawInput = prefix + lockSnap.originalDigits + suffix
                    val nextCur = lockStart + origCount
                    composingCursorIndex = if (rawInput.isEmpty() && selectedSegments.isEmpty()) {
                        null
                    } else if (nextCur < rawInput.length) {
                        nextCur
                    } else {
                        null
                    }
                    refresh()
                    onStateChanged?.invoke()
                    return
                }
                val newRaw = rawInput.removeRange(removeIdx, removeIdx + 1)
                if (touchSamples.isNotEmpty()) {
                    val shifted = mutableMapOf<Int, KeyTouchSample>()
                    for ((k, v) in touchSamples) {
                        if (k != removeIdx) {
                            shifted[if (k > removeIdx) k - 1 else k] = v
                        }
                    }
                    touchSamples.clear()
                    touchSamples.putAll(shifted)
                }
                val updatedLocks = syllableLockSnapshots.mapNotNull { snap ->
                    when {
                        snap.prefixLength > removeIdx -> snap.copy(prefixLength = snap.prefixLength - 1)
                        removeIdx < snap.prefixLength + snap.insertedLength -> null
                        else -> snap
                    }
                }
                syllableLockSnapshots.clear()
                syllableLockSnapshots.addAll(updatedLocks)
                rawInput = newRaw
                val nextCur = cur - 1
                composingCursorIndex = if (rawInput.isEmpty() && selectedSegments.isEmpty()) {
                    null
                } else if (nextCur < rawInput.length) {
                    nextCur
                } else {
                    null
                }
                refresh()
            } else if (selectedSegments.isNotEmpty()) {
                val last = selectedSegments.last()
                selectedSegments = selectedSegments.dropLast(1)
                val snap = if (segmentSnapshots.isNotEmpty()) {
                    segmentSnapshots.removeAt(segmentSnapshots.lastIndex)
                } else {
                    null
                }
                val restored = last.matchedInput
                val shift = restored.length
                restoreSyllableLocks(snap?.consumedLockSnapshots, shiftingExistingBy = shift)
                val existingSamples = touchSamples.toMap()
                rawInput = restored + rawInput
                if (existingSamples.isNotEmpty() || snap?.removedTouchSamples?.isNotEmpty() == true) {
                    touchSamples.clear()
                    if (snap != null) touchSamples.putAll(snap.removedTouchSamples)
                    for ((k, v) in existingSamples) {
                        touchSamples[k + shift] = v
                    }
                }
                composingCursorIndex = if (restored.length < rawInput.length) restored.length else null
                refresh()
            }
            onStateChanged?.invoke()
            return
        }

        val lastSeg = selectedSegments.lastOrNull()
        val snap = segmentSnapshots.lastOrNull()
        val lockSnap = syllableLockSnapshots.lastOrNull()
        if (lastSeg != null && snap != null && rawInput.length <= snap.remainingInputCountAtSelection) {
            selectedSegments = selectedSegments.dropLast(1)
            segmentSnapshots.removeAt(segmentSnapshots.lastIndex)
            val restored = lastSeg.matchedInput
            val shift = restored.length
            restoreSyllableLocks(snap.consumedLockSnapshots, shiftingExistingBy = shift)
            val existingSamples = touchSamples.toMap()
            rawInput = restored + rawInput
            if (existingSamples.isNotEmpty() || snap.removedTouchSamples.isNotEmpty()) {
                touchSamples.clear()
                touchSamples.putAll(snap.removedTouchSamples)
                for ((k, v) in existingSamples) {
                    touchSamples[k + shift] = v
                }
            }
            refresh()
        } else if (lockSnap != null &&
            rawInput.length >= lockSnap.prefixLength + lockSnap.insertedLength &&
            rawInput.length - (lockSnap.prefixLength + lockSnap.insertedLength) <= lockSnap.remainingCountAfterLock
        ) {
            syllableLockSnapshots.removeAt(syllableLockSnapshots.lastIndex)
            val prefix = rawInput.substring(0, lockSnap.prefixLength)
            val suffix = rawInput.substring(lockSnap.prefixLength + lockSnap.insertedLength)
            rawInput = prefix + lockSnap.originalDigits + suffix
            refresh()
        } else if (rawInput.isNotEmpty()) {
            rawInput = rawInput.dropLast(1)
            syllableLockSnapshots.removeIf { it.prefixLength + it.insertedLength > rawInput.length }
            refresh()
        } else if (selectedSegments.isNotEmpty()) {
            val last = selectedSegments.last()
            selectedSegments = selectedSegments.dropLast(1)
            val poppedSnap = if (segmentSnapshots.isNotEmpty()) {
                segmentSnapshots.removeAt(segmentSnapshots.lastIndex)
            } else {
                null
            }
            restoreSyllableLocks(poppedSnap?.consumedLockSnapshots, shiftingExistingBy = last.matchedInput.length)
            rawInput = last.matchedInput
            refresh()
        } else {
            if (canUndoLastCommitMemory) {
                canUndoLastCommitMemory = false
                undoLastCommittedMemory()
            }
            clearPredictions()
            lastCommittedTraditional = ""
            activeOutput?.deleteBackward()
            onDidDeleteCommittedCharacter?.invoke()
        }
        onStateChanged?.invoke()
    }

    /** 當前內嵌組字狀態在指定方向（`< 0` 向左、`> 0` 向右）是否仍可移動組字光標。 */
    fun canMoveComposingCursor(offset: Int): Boolean {
        if (!isComposing || offset == 0) return false
        return if (offset < 0) {
            val cur = composingCursorIndex ?: rawInput.length
            cur > 0 || selectedSegments.isNotEmpty()
        } else {
            composingCursorIndex != null
        }
    }

    /**
     * 按住空白鍵左右滑動時移動游標：
     * - 組字中：在內嵌暫定文字（`markedText`）內左右移動光標，候選列即時調整為光標前方拼音的候選（絕不提前上屏）；
     * - 非組字中：直接移動宿主輸入框游標。
     */
    fun moveCursor(offset: Int): Boolean {
        if (offset == 0) return false
        if (isComposing) {
            isSelectingSyllable = false
            highlightedSyllableIndex = 0
            canUndoLastCommitMemory = false
            var moved = false
            val steps = abs(offset)
            if (offset < 0) {
                repeat(steps) {
                    val cur = composingCursorIndex ?: rawInput.length
                    if (cur > 0) {
                        var next = cur - 1
                        if (isTrailingApostropheOfLockedSyllable(next, rawInput) && next > 0) {
                            next -= 1
                        }
                        composingCursorIndex = next
                        moved = true
                    } else if (selectedSegments.isNotEmpty()) {
                        val last = selectedSegments.last()
                        selectedSegments = selectedSegments.dropLast(1)
                        val snap = if (segmentSnapshots.isNotEmpty()) {
                            segmentSnapshots.removeAt(segmentSnapshots.lastIndex)
                        } else {
                            null
                        }
                        val restored = last.matchedInput
                        val shift = restored.length
                        restoreSyllableLocks(snap?.consumedLockSnapshots, shiftingExistingBy = shift)
                        val existingSamples = touchSamples.toMap()
                        rawInput = restored + rawInput
                        if (existingSamples.isNotEmpty() || snap?.removedTouchSamples?.isNotEmpty() == true) {
                            touchSamples.clear()
                            if (snap != null) touchSamples.putAll(snap.removedTouchSamples)
                            for ((k, v) in existingSamples) {
                                touchSamples[k + shift] = v
                            }
                        }
                        var landed = if (restored.length < rawInput.length) restored.length else max(0, restored.length - 1)
                        if (restored.length == rawInput.length && landed > 0) {
                            val isT9Like = (engine as? NaviLexiconEngine)?.options?.letterLayout == LetterLayout.T9 ||
                                rawInput.any { it in '2'..'9' }
                            if (isTrailingApostropheOfLockedSyllable(landed, rawInput) ||
                                (rawInput[landed] == '\'' && rawInput[landed - 1].isLetter() && isT9Like)
                            ) {
                                landed -= 1
                            }
                        }
                        composingCursorIndex = if (landed < rawInput.length) landed else null
                        moved = true
                    } else {
                        return@repeat
                    }
                }
            } else {
                repeat(steps) {
                    val cur = composingCursorIndex ?: return@repeat
                    var next = cur + 1
                    if (isTrailingApostropheOfLockedSyllable(cur, rawInput) && next < rawInput.length) {
                        next += 1
                    }
                    if (isTrailingApostropheOfLockedSyllable(next, rawInput)) {
                        next += 1
                    }
                    composingCursorIndex = if (next < rawInput.length) next else null
                    moved = true
                }
            }
            if (moved) {
                refresh()
                onStateChanged?.invoke()
            }
            return moved
        }
        val out = activeOutput
        if (out == null || !out.canMoveCursor(offset)) return false
        canUndoLastCommitMemory = false
        clearPredictions()
        out.adjustCursor(offset)
        onStateChanged?.invoke()
        return true
    }

    fun select(candidate: Candidate) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        val isMandarinMode = (engine as? NaviLexiconEngine)?.options?.isMandarinMode ?: false
        if (!isComposing) {
            activeOutput?.insert(candidate.text)
            onDidCommitSegments?.invoke(listOf(candidate))
            if (candidate.isEmoji) {
                candidates = candidates.filter { it.id != candidate.id }
            } else if (candidate.kind == CandidateKind.English) {
                canUndoLastCommitMemory = false
                lastCommittedTraditional = ""
                invalidatePendingLookup()
            } else {
                recordCommittedTurn(
                    segments = listOf(candidate),
                    composed = null,
                    previousContext = lastCommittedTraditional.ifEmpty { null }
                )
                if (overrideOutput == null) {
                    canUndoLastCommitMemory = true
                    lastCommittedTraditional = candidate.traditionalText
                } else {
                    canUndoLastCommitMemory = false
                }
                invalidatePendingLookup()
                if (overrideOutput == null) {
                    schedulePredictions(after = lastCommittedTraditional, removing = null)
                }
            }
            onStateChanged?.invoke()
            return
        }

        activeHighlightedSyllableOption?.let { highlightedOpt ->
            materializeSyllableLock(highlightedOpt)
        }

        val activeSlice = effectiveLookupInput
        var c = candidate
        if (c.matchedInput.isNotEmpty() && !activeSlice.startsWith(c.matchedInput)) {
            ensureFreshCandidates()
            val updatedSlice = effectiveLookupInput
            c = candidates.firstOrNull { it.text == c.text && updatedSlice.startsWith(it.matchedInput) } ?: return
        }

        val underlyingWord = candidates.firstOrNull { !it.isEmoji }?.traditionalText
        val prevScheduledCommit = lastCommittedTraditional.ifEmpty { null }
        val sliceLimit = composingCursorIndex?.let { min(max(it, 0), rawInput.length) } ?: rawInput.length
        val consumed = min(c.matchedInput.length, sliceLimit)

        if (consumed >= rawInput.length) {
            composingCursorIndex = null
            val allSegments = selectedSegments + c
            val finalText = allSegments.joinToString("") { it.text }
            val fullTraditional = allSegments.joinToString("") { it.traditionalText }
            val isPureEnglishCommit = allSegments.any { it.kind == CandidateKind.English } &&
                allSegments.all { it.isEmoji || it.kind == CandidateKind.English }
            val contextWord = if (isPureEnglishCommit || c.kind == CandidateKind.English) {
                ""
            } else if (c.isEmoji) {
                underlyingWord ?: lastCommittedTraditional
            } else {
                fullTraditional
            }
            touchSamples.clear()
            if (overrideOutput == null) {
                lastCommittedTraditional = contextWord
            }
            commit(finalText)
            onDidCommitSegments?.invoke(allSegments)

            if (isPureEnglishCommit) {
                canUndoLastCommitMemory = false
            } else {
                val nonEmojiSegments = allSegments.filter {
                    !it.isEmoji && it.matchedInput.isNotEmpty() && it.kind != CandidateKind.English
                }
                val lexEngine = engine as? NaviLexiconEngine
                val expectedKind = if (isMandarinMode) CandidateKind.Mandarin else CandidateKind.Lexicon
                val fullTradLen = fullTraditional.codePointLen()
                var composedCandidate: Candidate? = null
                if (allSegments.size >= 2 &&
                    fullTradLen in 2..5 &&
                    allSegments.none { it.isEmoji || it.kind != expectedKind || it.reading.isEmpty() || it.containsFunctionWord } &&
                    allSegments.all { lexEngine?.isFunctionWordCluster(it.traditionalText) != true } &&
                    lexEngine?.isFunctionWordCluster(fullTraditional) != true
                ) {
                    val fullInput = allSegments.joinToString("") { it.matchedInput }
                    val fullDisplayReading = allSegments.joinToString(" ") { it.reading }
                    val fullCanonicalReading = allSegments.joinToString(" ") { it.canonicalReading ?: it.reading }
                    val canonSylCount = fullCanonicalReading.split(" ").count { it.isNotEmpty() }
                    if (canonSylCount == fullTradLen) {
                        composedCandidate = Candidate(
                            text = finalText,
                            traditionalText = fullTraditional,
                            reading = fullDisplayReading,
                            canonicalReading = fullCanonicalReading,
                            containsFunctionWord = false,
                            matchedInput = fullInput,
                            kind = expectedKind
                        )
                    }
                }
                if (nonEmojiSegments.isNotEmpty() || composedCandidate != null) {
                    recordCommittedTurn(
                        segments = nonEmojiSegments,
                        composed = composedCandidate,
                        previousContext = prevScheduledCommit
                    )
                    canUndoLastCommitMemory = overrideOutput == null
                } else {
                    canUndoLastCommitMemory = false
                }
                if (overrideOutput == null && deferredCommitBuffer == null && lastCommittedTraditional.isNotEmpty()) {
                    schedulePredictions(
                        after = lastCommittedTraditional,
                        removing = if (c.isEmoji) c.text else null
                    )
                }
            }
        } else {
            val removedSamples = mutableMapOf<Int, KeyTouchSample>()
            if (touchSamples.isNotEmpty()) {
                val shifted = mutableMapOf<Int, KeyTouchSample>()
                for ((k, v) in touchSamples) {
                    if (k < consumed) {
                        removedSamples[k] = v
                    } else {
                        shifted[k - consumed] = v
                    }
                }
                touchSamples.clear()
                touchSamples.putAll(shifted)
            }
            rawInput = rawInput.substring(consumed)
            val consumedLocks = mutableListOf<LockedSyllableSnapshot>()
            val remainingLocks = mutableListOf<LockedSyllableSnapshot>()
            for (snap in syllableLockSnapshots) {
                if (snap.prefixLength + snap.insertedLength <= consumed) {
                    consumedLocks.add(snap)
                } else if (snap.prefixLength >= consumed) {
                    remainingLocks.add(snap.copy(prefixLength = snap.prefixLength - consumed))
                }
            }
            syllableLockSnapshots.clear()
            syllableLockSnapshots.addAll(remainingLocks)
            composingCursorIndex = null
            isSelectingSyllable = false
            highlightedSyllableIndex = 0
            segmentSnapshots.add(
                SelectedSegmentSnapshot(
                    remainingInputCountAtSelection = rawInput.length,
                    removedTouchSamples = removedSamples,
                    consumedLockSnapshots = consumedLocks
                )
            )
            selectedSegments = selectedSegments + c
            refresh()
        }
        onStateChanged?.invoke()
    }

    /** 空格：九鍵選拼音聚焦態下鎖定當前高亮讀音；內嵌光標位於中間時選定光標前首選並跳回末尾；一般組字中選首選；否則輸出空格。 */
    fun space() {
        if (isComposing) {
            if (isSelectingSyllable && highlightedSyllableIndex in syllableOptions.indices) {
                selectSyllableOption(syllableOptions[highlightedSyllableIndex])
                return
            }
            val cur = composingCursorIndex
            if (cur != null) {
                if (cur <= 0) {
                    composingCursorIndex = null
                    refresh()
                    commitBest()
                } else {
                    ensureFreshCandidates()
                    val first = candidates.firstOrNull { !it.isEmoji } ?: candidates.firstOrNull()
                    if (first != null) {
                        select(first)
                        return
                    } else {
                        composingCursorIndex = null
                        commitBest()
                    }
                }
            } else {
                commitBest()
            }
        } else {
            canUndoLastCommitMemory = false
            clearPredictions()
            activeOutput?.insert(" ")
            onDidInsertLiteral?.invoke(" ")
        }
        onStateChanged?.invoke()
    }

    /** 回車：組字中按原文上屏拼音（若含「´」聲調標記則移至主元音，如 `thaon´` → `tháon`；九鍵組字時輸出對應拼音字母），否則換行。 */
    fun returnKey() {
        canUndoLastCommitMemory = false
        if (isComposing) {
            composingCursorIndex = null
            val committedSegments = selectedSegments
            val literalTail = resolvedComposingRomanizationTail()
            if (overrideOutput == null) {
                lastCommittedTraditional = ""
            }
            commit(preeditSelectedText + literalTail)
            if (committedSegments.isNotEmpty()) {
                onDidCommitSegments?.invoke(committedSegments)
            }
            if (literalTail.isNotEmpty()) {
                onDidInsertLiteral?.invoke(literalTail)
            }
        } else {
            clearPredictions()
            activeOutput?.insert("\n")
            onDidInsertLiteral?.invoke("\n")
        }
        onStateChanged?.invoke()
    }

    /** 強制換行（長按 Enter 強制插入換行）。 */
    fun forceNewline() {
        canUndoLastCommitMemory = false
        if (isComposing) {
            composingCursorIndex = null
            val committedSegments = selectedSegments
            val formattedRaw = resolvedComposingRomanizationTail()
            val literalTail = formattedRaw + "\n"
            val text = preeditSelectedText + formattedRaw + "\n"
            if (overrideOutput == null) {
                lastCommittedTraditional = ""
            }
            reset()
            if (isMarking || (activeOutput?.supportsMarkedText == true)) {
                activeOutput?.setMarkedText(text)
                activeOutput?.unmarkText()
                isMarking = false
                lastMarkedText = ""
                lastMarkedCursorOffset = null
            } else {
                activeOutput?.insert(text)
            }
            if (committedSegments.isNotEmpty()) {
                onDidCommitSegments?.invoke(committedSegments)
            }
            onDidInsertLiteral?.invoke(literalTail)
        } else {
            clearPredictions()
            if (activeOutput?.supportsMarkedText == true) {
                activeOutput?.setMarkedText("\n")
                activeOutput?.unmarkText()
            } else {
                activeOutput?.insert("\n")
            }
            onDidInsertLiteral?.invoke("\n")
        }
        onStateChanged?.invoke()
    }

    /** 收起上屏後的聯想候選與保留 Emoji（切回工具列）。 */
    fun clearPredictions() {
        if (isComposing) return
        invalidatePendingLookup()
        candidates = emptyList()
        onStateChanged?.invoke()
    }

    /** 長按候選詞彈出「刪脫」並確認：從用戶打字記憶移除該自組詞，並立即刷新當前候選列表。 */
    fun deleteUserMemoryCandidate(candidate: Candidate) {
        if (!candidate.isUserMemory) return
        lookupBox.clearPrefetch()
        candidates = candidates.filter { it.id != candidate.id }
        if (usesAsyncLookup) {
            val capturedInput = rawInput
            val currentEngine = engine
            val box = lookupBox
            engineQueue.execute {
                try {
                    box.clearPrefetch()
                    currentEngine.removeUserMemoryCandidate(candidate)
                    dispatchToUI {
                        if (isComposing && rawInput == capturedInput) {
                            refresh()
                            onStateChanged?.invoke()
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        } else {
            engine.removeUserMemoryCandidate(candidate)
            if (isComposing) {
                refresh()
            }
        }
        onStateChanged?.invoke()
    }

    /** 字元鍵按下瞬間預熱背景查詞快取。 */
    fun prefetchLookup(appending: String, touchSample: KeyTouchSample? = null) {
        if (!usesAsyncLookup || appending.isEmpty() || composingCursorIndex != null) return
        val prospectiveInput = rawInput + appending
        val limit = candidateLimit
        val context = activeComposingContext
        val samples = touchSamples.toMutableMap()
        if (touchSample != null && appending.length == 1) {
            samples[rawInput.length] = touchSample
        }
        val capturedSamples = samples.toMap()
        val currentEngine = engine
        val box = lookupBox
        val expectedGen = lookupGeneration
        engineQueue.execute {
            try {
                if (box.latestGeneration != expectedGen || box.hasPendingQuery) return@execute
                if (box.matchingPrefetch(prospectiveInput, limit, capturedSamples, context) != null) return@execute
                val result = currentEngine.lookupCandidatesTouchSamples(
                    input = prospectiveInput,
                    limit = limit,
                    touchSamples = capturedSamples,
                    composingContext = context
                )
                box.storePrefetch(result, prospectiveInput, limit, capturedSamples, context)
            } catch (_: Throwable) {
            }
        }
    }

    /** 更新引擎設定：非同步模式下主執行緒只做奈秒級 `stageOptions`，快取失效與音節表重建排入 `engineQueue` 依序執行。 */
    fun updateEngineOptions(transform: (EngineOptions) -> Unit) {
        val lexEngine = engine as? NaviLexiconEngine ?: return
        val opts = lexEngine.options.copy()
        transform(opts)
        if (usesAsyncLookup) {
            if (!lexEngine.stageOptions(opts)) return
            lookupBox.clearPrefetch()
            engineQueue.execute {
                try {
                    lexEngine.applyStagedOptions()
                } catch (_: Throwable) {
                }
            }
        } else {
            if (lexEngine.options == opts) return
            lookupBox.clearPrefetch()
            lexEngine.options = opts
        }
    }

    /** 展開完整候選面板時按新上限補齊候選。 */
    fun expandCandidatesIfNeeded() {
        if (rawInput.isEmpty()) return
        lookupBox.clearPrefetch()
        lookupGeneration += 1
        lookupBox.setLatestGeneration(lookupGeneration)
        if (usesAsyncLookup) {
            scheduleLookup()
        } else {
            applyLookupNow()
        }
    }

    fun reset() {
        invalidatePendingLookup()
        lookupBox.clearPrefetch()
        composingCursorIndex = null
        rawInput = ""
        segmentSnapshots.clear()
        syllableLockSnapshots.clear()
        selectedSegments = emptyList()
        candidates = emptyList()
        syllableOptions = emptyList()
        if (hasSyllableOptions) hasSyllableOptions = false
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        preeditReading = ""
        onStateChanged?.invoke()
    }

    /** 純英文模式（`ABC`）作廢進行中的補全查詢。 */
    fun cancelEnglishCompletions() {
        englishLookupGeneration += 1
    }

    /** 純英文模式（`ABC`）查詢單詞前綴補全與大小寫／縮寫修正（非同步模式下經 `engineQueue` 串行執行，主線程零鎖爭用）。 */
    fun updateEnglishCompletions(
        wordBuffer: String,
        limit: Int = 36,
        completion: (List<Candidate>) -> Unit
    ) {
        englishLookupGeneration += 1
        val expectedGen = englishLookupGeneration
        if (usesAsyncLookup) {
            val currentEngine = this.engine
            engineQueue.execute {
                val list = currentEngine.englishCompletions(wordBuffer, limit)
                val exec = uiExecutor
                if (exec != null) {
                    exec {
                        if (englishLookupGeneration == expectedGen) {
                            completion(list)
                        }
                    }
                } else if (englishLookupGeneration == expectedGen) {
                    completion(list)
                }
            }
        } else {
            completion(engine.englishCompletions(wordBuffer, limit))
        }
    }

    /** 純英文模式（`ABC`）點選補全／大小寫／縮略詞候選時，將剛直接寫入輸入框的字面字元替換為目標單詞（不寫入 `UserMemoryStore`）。 */
    fun replaceRecentLiteral(deletingCount: Int, inserting: String) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        canUndoLastCommitMemory = false
        clearPredictions()
        if (deletingCount > 0) {
            repeat(deletingCount) {
                activeOutput?.deleteBackward()
                onDidDeleteCommittedCharacter?.invoke()
            }
        }
        if (inserting.isNotEmpty()) {
            activeOutput?.insert(inserting)
            onDidInsertLiteral?.invoke(inserting)
        }
    }

    /** 清空當前組字狀態與內嵌暫定文字（不提交上屏），供切換輸入模式或開關詞典搜尋欄時安全重設。 */
    fun clearComposing() {
        touchSamples.clear()
        canUndoLastCommitMemory = false
        reset()
        clearMarkedText()
        onStateChanged?.invoke()
    }

    /** 當宿主輸入框在外部被清空（例如用戶點擊搜尋框右側 `×` 清除鈕或切換至空白欄位）時，同步重置組字與標記狀態，不再向宿主回寫多餘的空 `markedText`。 */
    fun handleExternalHostClear() {
        isMarking = false
        lastMarkedText = ""
        lastMarkedCursorOffset = null
        deferredCommitBuffer = null
        canUndoLastCommitMemory = false
        lastCommittedTraditional = ""
        touchSamples.clear()
        reset()
    }

    fun reloadEngineMemoryIfNeeded() {
        val lexEngine = engine as? NaviLexiconEngine ?: return
        if (usesAsyncLookup) {
            engineQueue.execute {
                try {
                    lexEngine.reloadMemoryIfNeeded()
                } catch (_: Throwable) {
                }
            }
        } else {
            lexEngine.reloadMemoryIfNeeded()
        }
    }

    fun warmUpEngine() {
        val currentEngine = engine
        if (usesAsyncLookup) {
            engineQueue.execute {
                try {
                    currentEngine.warmUp()
                } catch (_: Throwable) {
                }
            }
        } else {
            currentEngine.warmUp()
        }
    }

    fun trimEngineMemory() {
        val currentEngine = engine
        lookupBox.clearPrefetch()
        if (usesAsyncLookup) {
            engineQueue.execute {
                try {
                    currentEngine.trimMemory()
                } catch (_: Throwable) {
                }
            }
        } else {
            currentEngine.trimMemory()
        }
    }

    fun flushMemory() {
        val currentEngine = engine
        if (usesAsyncLookup) {
            engineQueue.execute {
                try {
                    currentEngine.flushMemory()
                } catch (_: Throwable) {
                }
            }
        } else {
            currentEngine.flushMemory()
        }
    }

    /** 安全刷寫尚未落盤的打字記憶並於同一串行佇列依序關閉引擎連線（供預覽頁面或服務銷毀時調用，避免與佇列中寫入競爭）。 */
    fun closeEngineSafely() {
        val currentEngine = engine
        engine = EmptyBootstrapEngine
        if (usesAsyncLookup) {
            engineQueue.execute {
                try {
                    currentEngine.flushMemory()
                } catch (_: Throwable) {
                } finally {
                    runCatching { (currentEngine as? AutoCloseable)?.close() }
                }
            }
        } else {
            runCatching { currentEngine.flushMemory() }
            runCatching { (currentEngine as? AutoCloseable)?.close() }
        }
    }

    /** 詞典速查：非同步模式下排入 `engineQueue` 背景查詢，徹底杜絕主線程爭用 `engine.lock` 或直查 SQLite。 */
    fun searchDictionary(
        query: String,
        limit: Int = 40,
        script: ScriptOutput,
        toneKeyEnabled: Boolean,
        strictToneInput: Boolean,
        onResults: (List<LexiconEntry>) -> Unit
    ) {
        val currentEngine = engine
        if (currentEngine is SampleLexiconEngine) {
            val q = query.trim().lowercase()
            val list = if (q.isEmpty()) {
                currentEngine.entries.take(20)
            } else {
                currentEngine.entries.filter {
                    it.text.contains(q) ||
                        it.reading.replace(" ", "").startsWith(q) ||
                        (it.comment?.contains(q) == true)
                }
            }
            onResults(list)
            return
        }
        val lexEngine = currentEngine as? NaviLexiconEngine ?: run {
            onResults(emptyList())
            return
        }
        updateEngineOptions { opts ->
            opts.script = script
            opts.toneKeyEnabled = toneKeyEnabled
            opts.strictToneInput = strictToneInput
        }
        dictionarySearchGeneration += 1
        val gen = dictionarySearchGeneration
        if (usesAsyncLookup) {
            engineQueue.execute {
                try {
                    val res = lexEngine.searchLexicon(query, limit = limit)
                    dispatchToUI {
                        if (gen == dictionarySearchGeneration) {
                            onResults(res)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        } else {
            onResults(lexEngine.searchLexicon(query, limit = limit))
        }
    }

    fun cancelDictionarySearch() {
        dictionarySearchGeneration += 1
    }

    private fun resolvedComposingRomanizationTail(): String {
        val activeScheme = (engine as? NaviLexiconEngine)?.options?.scheme ?: RomanizationScheme.WUGNIU
        val hasT9Digits = rawInput.any { it in '2'..'9' }
        if (hasT9Digits) {
            ensureFreshCandidates()
            val resolved = preeditReading
                .replace(" ", "")
                .replace("'", "")
            if (resolved.isNotEmpty()) {
                return resolved
            }
        }
        if (syllableLockSnapshots.isNotEmpty()) {
            return Wugniu.formatRawInputWithTone(rawInput, activeScheme)
                .replace("'", "")
        }
        return Wugniu.formatRawInputWithTone(rawInput, activeScheme)
    }

    private fun commitBest() {
        if (composingCursorIndex != null) {
            composingCursorIndex = null
            refresh()
        }
        ensureFreshCandidates()
        val first = candidates.firstOrNull { !it.isEmoji } ?: candidates.firstOrNull()
        if (first != null) {
            select(first)
            while (isComposing) {
                val prevRawCount = rawInput.length
                val prevSegCount = selectedSegments.size
                ensureFreshCandidates()
                val next = candidates.firstOrNull { !it.isEmoji } ?: candidates.firstOrNull() ?: break
                select(next)
                if (isComposing && rawInput.length >= prevRawCount && selectedSegments.size == prevSegCount) {
                    break
                }
            }
            if (isComposing) {
                commit(preeditSelectedText + resolvedComposingRomanizationTail())
            }
        } else {
            commit(preeditSelectedText + resolvedComposingRomanizationTail())
        }
    }

    private fun applySyllableOptions(options: List<SyllableOption>) {
        if (syllableOptions != options) {
            syllableOptions = options
        }
        val nonEmpty = options.isNotEmpty()
        if (hasSyllableOptions != nonEmpty) {
            hasSyllableOptions = nonEmpty
        }
        if (options.isEmpty()) {
            isSelectingSyllable = false
            highlightedSyllableIndex = 0
        } else if (highlightedSyllableIndex >= options.size) {
            highlightedSyllableIndex = 0
        }
    }

    private fun commit(text: String) {
        reset()
        val deferred = deferredCommitBuffer
        if (deferred != null) {
            deferredCommitBuffer = deferred + text
            return
        }
        flushOutput(text)
    }

    private fun flushOutput(text: String) {
        if (isMarking) {
            activeOutput?.setMarkedText(text)
            activeOutput?.unmarkText()
            isMarking = false
            lastMarkedText = ""
            lastMarkedCursorOffset = null
        } else if (text.isNotEmpty()) {
            activeOutput?.insert(text)
        }
    }

    /** 根據光標前方查詢所得的分詞字串（`headPreedit`）合成完整顯示用 `preeditReading`。 */
    private fun updateDisplayPreedit(headPreedit: String?) {
        if (rawInput.isEmpty()) {
            preeditReading = ""
            return
        }
        val cur = composingCursorIndex
        if (cur != null) {
            val clamped = min(max(cur, 0), rawInput.length)
            if (clamped <= 0) {
                preeditReading = if (usesAsyncLookup) {
                    engine.fastPreeditDisplay(rawInput)
                } else {
                    engine.preeditDisplay(rawInput)
                }
                return
            }
            if (clamped < rawInput.length) {
                val headRaw = rawInput.substring(0, clamped)
                val tailRaw = rawInput.substring(clamped)
                val resolvedHead = headPreedit ?: if (usesAsyncLookup) {
                    engine.fastPreeditDisplay(headRaw)
                } else {
                    engine.preeditDisplay(headRaw)
                }
                val resolvedTail = if (usesAsyncLookup) {
                    engine.fastPreeditDisplay(tailRaw)
                } else {
                    engine.preeditDisplay(tailRaw)
                }
                val sep = if (resolvedHead.isEmpty() || resolvedTail.isEmpty() || resolvedHead.endsWith('\'')) "" else " "
                preeditReading = resolvedHead + sep + resolvedTail
                return
            }
        }
        val queryInput = effectiveLookupInput
        preeditReading = headPreedit ?: if (usesAsyncLookup) {
            engine.fastPreeditDisplay(queryInput)
        } else {
            engine.preeditDisplay(queryInput)
        }
    }

    private fun currentMarkedCursorUTF16Offset(text: String): Int? {
        val cur = composingCursorIndex ?: return null
        val clamped = min(max(cur, 0), rawInput.length)
        if (clamped <= 0) {
            return preeditSelectedText.length
        }
        if (clamped >= rawInput.length) {
            return null
        }
        val headRaw = rawInput.substring(0, clamped)
        val tailRaw = rawInput.substring(clamped)
        val tailDisplay = if (usesAsyncLookup) {
            engine.fastPreeditDisplay(tailRaw)
        } else {
            engine.preeditDisplay(tailRaw)
        }
        if (tailDisplay.isNotEmpty() && preeditReading.endsWith(tailDisplay)) {
            var headLen = preeditReading.length - tailDisplay.length
            if (headLen > 0 && preeditReading[headLen - 1] == ' ') {
                headLen -= 1
            }
            val headPart = preeditReading.substring(0, max(0, headLen))
            return min((preeditSelectedText + headPart).length, text.length)
        }
        val fallbackHead = engine.fastPreeditDisplay(headRaw)
        return min((preeditSelectedText + fallbackHead).length, text.length)
    }

    private fun refresh() {
        lookupGeneration += 1
        lookupBox.setLatestGeneration(lookupGeneration)
        if (rawInput.isEmpty()) {
            preeditReading = ""
            syncMarkedText()
            candidates = emptyList()
            applySyllableOptions(emptyList())
            appliedGeneration = lookupGeneration
            return
        }

        val queryInput = effectiveLookupInput
        if (queryInput.isEmpty()) {
            updateDisplayPreedit(headPreedit = "")
            syncMarkedText()
            candidates = emptyList()
            applySyllableOptions(emptyList())
            appliedGeneration = lookupGeneration
            return
        }
        val preservesSyllableBar = activeHighlightedSyllableOption != null
        val querySamples = effectiveTouchSamples
        val context = activeComposingContext
        val hit = lookupBox.matchingPrefetch(queryInput, candidateLimit, querySamples, context)
        if (hit != null) {
            updateDisplayPreedit(headPreedit = hit.preedit)
            syncMarkedText()
            candidates = hit.candidates
            if (!preservesSyllableBar) {
                applySyllableOptions(hit.syllableOptions)
            }
            appliedGeneration = lookupGeneration
            return
        }

        updateDisplayPreedit(headPreedit = null)
        syncMarkedText()

        if (usesAsyncLookup) {
            scheduleLookup()
        } else {
            applyLookupNow()
        }
    }

    private fun applyLookupNow() {
        val queryInput = effectiveLookupInput
        if (queryInput.isEmpty()) {
            candidates = emptyList()
            applySyllableOptions(emptyList())
            appliedGeneration = lookupGeneration
            return
        }
        val preservesSyllableBar = activeHighlightedSyllableOption != null
        val snapshotSamples = effectiveTouchSamples
        val context = activeComposingContext
        val result = lookupBox.matchingPrefetch(queryInput, candidateLimit, snapshotSamples, context)
            ?: engine.lookupCandidatesTouchSamples(queryInput, candidateLimit, snapshotSamples, context)
        if (result.preedit != null && rawInput.isNotEmpty()) {
            val prev = preeditReading
            updateDisplayPreedit(headPreedit = result.preedit)
            if (preeditReading != prev) {
                syncMarkedText()
            }
        }
        candidates = result.candidates
        if (!preservesSyllableBar) {
            applySyllableOptions(result.syllableOptions)
        }
        appliedGeneration = lookupGeneration
    }

    private fun ensureFreshCandidates() {
        if (rawInput.isEmpty() || appliedGeneration == lookupGeneration) return
        if (usesAsyncLookup) {
            val generation = lookupGeneration
            val waited = try {
                engineQueue.submit {}.get(150, TimeUnit.MILLISECONDS)
                true
            } catch (_: Throwable) {
                false
            }
            val result = lookupBox.take(generation)
            if (result != null) {
                applyLookupResult(result, generation)
                return
            }
            if (!waited && candidates.isNotEmpty()) {
                return
            }
        }
        applyLookupNow()
    }

    @Synchronized
    private fun applyLookupResult(result: LookupResult, generation: Int) {
        if (result.preedit != null && rawInput.isNotEmpty()) {
            val prev = preeditReading
            updateDisplayPreedit(headPreedit = result.preedit)
            if (preeditReading != prev) {
                syncMarkedText()
            }
        }
        candidates = result.candidates
        if (activeHighlightedSyllableOption == null) {
            applySyllableOptions(result.syllableOptions)
        }
        appliedGeneration = generation
    }

    private fun recordCommittedTurn(segments: List<Candidate>, composed: Candidate?, previousContext: String?) {
        if (overrideOutput != null) return
        val currentEngine = engine
        lookupBox.clearPrefetch()
        if (!usesAsyncLookup) {
            currentEngine.recordCommittedTurn(segments, composed, previousContext)
            return
        }
        val box = lookupBox
        engineQueue.execute {
            try {
                box.clearPrefetch()
                currentEngine.recordCommittedTurn(segments, composed, previousContext)
            } catch (_: Throwable) {
            }
        }
    }

    private fun undoLastCommittedMemory() {
        if (overrideOutput != null) return
        val currentEngine = engine
        lookupBox.clearPrefetch()
        if (!usesAsyncLookup) {
            currentEngine.undoLastSelection()
            return
        }
        val box = lookupBox
        engineQueue.execute {
            try {
                box.clearPrefetch()
                currentEngine.undoLastSelection()
            } catch (_: Throwable) {
            }
        }
    }

    private fun schedulePredictions(after: String, removing: String?) {
        invalidatePendingLookup()
        val generation = lookupGeneration
        val currentEngine = engine
        if (!usesAsyncLookup) {
            var preds = currentEngine.predictions(after, 24)
            if (removing != null) preds = preds.filter { it.text != removing }
            candidates = preds
            return
        }
        val box = lookupBox
        engineQueue.execute {
            try {
                if (box.latestGeneration != generation) return@execute
                var preds = currentEngine.predictions(after, 24)
                if (box.latestGeneration != generation) return@execute
                if (removing != null) preds = preds.filter { it.text != removing }
                val result = preds
                dispatchToUI {
                    if (generation == lookupGeneration && !isComposing) {
                        candidates = result
                        onStateChanged?.invoke()
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun invalidatePendingLookup() {
        lookupGeneration += 1
        appliedGeneration = lookupGeneration
        lookupBox.setLatestGeneration(lookupGeneration)
    }

    private fun scheduleLookup() {
        lookupBox.setPendingQuery(
            generation = lookupGeneration,
            input = effectiveLookupInput,
            limit = candidateLimit,
            samples = effectiveTouchSamples,
            context = activeComposingContext
        )
        if (lookupInFlight) return
        lookupInFlight = true
        val currentEngine = engine
        val box = lookupBox
        engineQueue.execute {
            var latestResult: Pair<LookupResult, Int>? = null
            try {
                while (true) {
                    val query = box.takePendingQuery() ?: break
                    val result = box.matchingPrefetch(query.input, query.limit, query.samples, query.context)
                        ?: currentEngine.lookupCandidatesTouchSamples(
                            input = query.input,
                            limit = query.limit,
                            touchSamples = query.samples,
                            composingContext = query.context
                        )
                    box.store(result, query.generation)
                    latestResult = result to query.generation
                }
            } catch (_: Throwable) {
            } finally {
                dispatchToUI { finishLookup(latestResult) }
            }
        }
    }

    @Synchronized
    private fun finishLookup(latest: Pair<LookupResult, Int>?) {
        lookupInFlight = false
        if (latest != null && latest.second == lookupGeneration) {
            if (appliedGeneration != latest.second) {
                applyLookupResult(latest.first, latest.second)
                onStateChanged?.invoke()
            }
        } else if (rawInput.isNotEmpty() && appliedGeneration != lookupGeneration) {
            val hit = lookupBox.take(lookupGeneration)
            if (hit != null) {
                applyLookupResult(hit, lookupGeneration)
                onStateChanged?.invoke()
            } else {
                scheduleLookup()
            }
        }
    }

    private fun syncMarkedText() {
        val targetOutput = activeOutput ?: return
        if (!isComposing) {
            clearMarkedText()
        } else if (usesInlinePreedit && targetOutput.supportsMarkedText) {
            val text = inlinePreeditText
            val cursorOffset = currentMarkedCursorUTF16Offset(text)
            if (!isMarking || text != lastMarkedText || cursorOffset != lastMarkedCursorOffset) {
                targetOutput.setMarkedText(text, selectedUTF16Offset = cursorOffset)
                isMarking = true
                lastMarkedText = text
                lastMarkedCursorOffset = cursorOffset
            }
        }
    }

    private fun clearMarkedText() {
        if (!isMarking) return
        activeOutput?.setMarkedText("")
        activeOutput?.unmarkText()
        isMarking = false
        lastMarkedText = ""
        lastMarkedCursorOffset = null
    }
}

/** 背景查詢結果暫存（引擎佇列寫入、主執行緒讀取），支援多鍵輸入折疊與單槽位按下預熱。 */
private class LookupResultBox {
    data class PendingQuery(
        val generation: Int,
        val input: String,
        val limit: Int,
        val samples: Map<Int, KeyTouchSample>,
        val context: String?
    )

    private data class PrefetchEntry(
        val input: String,
        val limit: Int,
        val samples: Map<Int, KeyTouchSample>,
        val context: String?,
        val result: LookupResult
    )

    private val lock = ReentrantLock()
    private var generation = -1
    private var latestScheduled = 0
    private var result: LookupResult? = null
    private var pendingQuery: PendingQuery? = null
    private var prefetched: PrefetchEntry? = null

    val latestGeneration: Int
        get() = lock.withLock { latestScheduled }

    val hasPendingQuery: Boolean
        get() = lock.withLock { pendingQuery != null }

    fun setLatestGeneration(gen: Int) {
        lock.withLock {
            latestScheduled = gen
            val q = pendingQuery
            if (q != null && q.generation != gen) {
                pendingQuery = null
            }
        }
    }

    fun setPendingQuery(
        generation: Int,
        input: String,
        limit: Int,
        samples: Map<Int, KeyTouchSample>,
        context: String?
    ) {
        lock.withLock {
            latestScheduled = generation
            pendingQuery = PendingQuery(generation, input, limit, samples, context)
        }
    }

    fun takePendingQuery(): PendingQuery? = lock.withLock {
        val q = pendingQuery ?: return@withLock null
        pendingQuery = null
        if (q.generation == latestScheduled) q else null
    }

    fun store(result: LookupResult, generation: Int) {
        lock.withLock {
            this.result = result
            this.generation = generation
        }
    }

    fun storePrefetch(
        result: LookupResult,
        input: String,
        limit: Int,
        samples: Map<Int, KeyTouchSample>,
        context: String?
    ) {
        lock.withLock {
            prefetched = PrefetchEntry(input, limit, samples, context, result)
        }
    }

    fun matchingPrefetch(
        input: String,
        limit: Int,
        samples: Map<Int, KeyTouchSample>,
        context: String?
    ): LookupResult? = lock.withLock {
        val p = prefetched ?: return@withLock null
        if (p.input == input && p.limit == limit && p.samples == samples && p.context == context) p.result else null
    }

    fun clearPrefetch() {
        lock.withLock { prefetched = null }
    }

    fun take(generation: Int): LookupResult? = lock.withLock {
        if (this.generation != generation) return@withLock null
        val r = this.result
        this.result = null
        r
    }
}
