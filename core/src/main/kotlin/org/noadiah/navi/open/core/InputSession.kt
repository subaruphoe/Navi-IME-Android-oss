package org.noadiah.navi.open.core

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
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
    fun unmarkText() {}
    val contextTextForLookup: String? get() = null
    val hasTextBeforeCursor: Boolean get() = true
    fun canMoveCursor(offset: Int): Boolean = offset != 0 && hasTextBeforeCursor
    fun adjustCursor(offset: Int) {}
}

/** 記憶體內的輸出緩衝，供預覽、試打與測試使用。行為模擬內嵌預編輯（Composing Text）。 */
class BufferTextOutput(var text: String = "") : TextOutput {
    var markedText: String = ""
        private set

    var cursorOffset: Int = 0
        private set

    override fun insert(text: String) {
        markedText = ""
        this.text += text
    }

    override fun deleteBackward() {
        if (markedText.isNotEmpty()) {
            markedText = ""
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
    }

    override fun unmarkText() {
        text += markedText
        markedText = ""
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
}

/** 組字狀態機：管理原始輸入、已選片段與候選詞。與 UI 完全解耦。 */
class InputSession(
    engine: InputEngine = SampleLexiconEngine(),
    var output: TextOutput? = null
) {
    private data class SelectedSegmentSnapshot(
        val remainingInputCountAtSelection: Int,
        val removedTouchSamples: Map<Int, KeyTouchSample>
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
        rawInput += digit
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
        rawInput += digits.joinToString("")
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
        if (suffix.startsWith('\'')) {
            suffix = suffix.substring(1)
        }
        val inserted = option.text + "'"
        syllableLockSnapshots.add(
            LockedSyllableSnapshot(
                prefixLength = prefix.length,
                insertedLength = inserted.length,
                originalDigits = originalDigits,
                remainingCountAfterLock = suffix.length
            )
        )
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        rawInput = prefix + inserted + suffix
        return true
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
            val opt = activeHighlightedSyllableOption
            if (opt != null) {
                previewInputForSyllableOption(opt)?.let { return it }
            }
            return rawInput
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
            val last = rawInput.lastOrNull()
            if (last != null && (last in 'a'..'z' || last in '2'..'9')) {
                canUndoLastCommitMemory = false
                isSelectingSyllable = false
                highlightedSyllableIndex = 0
                (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
                rawInput += "´"
                refresh()
                onStateChanged?.invoke()
            }
            return
        }
        if (character.length == 1) {
            val c = character[0]
            if (c in 'a'..'z' || (c == '\'' && rawInput.isNotEmpty())) {
                canUndoLastCommitMemory = false
                isSelectingSyllable = false
                highlightedSyllableIndex = 0
                (engine as? NaviLexiconEngine)?.memory?.notifyTypingActivity()
                val index = rawInput.length
                if (touchSample != null && c != '\'' && (touchSample.alt1 != null || touchSample.alt2 != null)) {
                    touchSamples[index] = touchSample
                }
                rawInput += character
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
            output?.insert(text)
            onDidInsertLiteral?.invoke(text)
        }
        onStateChanged?.invoke()
    }

    fun deleteBackward() {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        isSelectingSyllable = false
        highlightedSyllableIndex = 0
        val lastSeg = selectedSegments.lastOrNull()
        val snap = segmentSnapshots.lastOrNull()
        val lockSnap = syllableLockSnapshots.lastOrNull()
        if (lastSeg != null && snap != null && rawInput.length <= snap.remainingInputCountAtSelection) {
            selectedSegments = selectedSegments.dropLast(1)
            segmentSnapshots.removeAt(segmentSnapshots.lastIndex)
            val restored = lastSeg.matchedInput
            val shift = restored.length
            for (i in syllableLockSnapshots.indices) {
                syllableLockSnapshots[i].prefixLength += shift
            }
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
            if (segmentSnapshots.isNotEmpty()) {
                segmentSnapshots.removeAt(segmentSnapshots.lastIndex)
            }
            rawInput = last.matchedInput
            refresh()
        } else {
            if (canUndoLastCommitMemory) {
                canUndoLastCommitMemory = false
                undoLastCommittedMemory()
            }
            clearPredictions()
            lastCommittedTraditional = ""
            output?.deleteBackward()
            onDidDeleteCommittedCharacter?.invoke()
        }
        onStateChanged?.invoke()
    }

    /** 按住空白鍵左右滑動時移動輸入框游標。 */
    fun moveCursor(offset: Int): Boolean {
        if (offset == 0) return false
        val canMove = isComposing || (output?.canMoveCursor(offset) == true)
        if (!canMove) return false
        if (isComposing) {
            commitBest()
        }
        canUndoLastCommitMemory = false
        clearPredictions()
        output?.adjustCursor(offset)
        onStateChanged?.invoke()
        return true
    }

    fun select(candidate: Candidate) {
        ClipboardHistoryStore.shared.notifyTypingActivity()
        val isMandarinLookupMode = (engine as? NaviLexiconEngine)?.options?.isMandarinReverseLookup ?: false
        if (!isComposing) {
            output?.insert(candidate.text)
            onDidCommitSegments?.invoke(listOf(candidate))
            if (candidate.isEmoji) {
                candidates = candidates.filter { it.id != candidate.id }
            } else {
                recordCommittedTurn(
                    segments = listOf(candidate),
                    composed = null,
                    previousContext = lastCommittedTraditional.ifEmpty { null }
                )
                canUndoLastCommitMemory = true
                lastCommittedTraditional = candidate.traditionalText
                invalidatePendingLookup()
                if (!isMandarinLookupMode) {
                    schedulePredictions(after = lastCommittedTraditional, removing = null)
                }
            }
            onStateChanged?.invoke()
            return
        }

        activeHighlightedSyllableOption?.let { highlightedOpt ->
            materializeSyllableLock(highlightedOpt)
        }

        var c = candidate
        if (c.matchedInput.isNotEmpty() && !rawInput.startsWith(c.matchedInput)) {
            ensureFreshCandidates()
            c = candidates.firstOrNull { it.text == c.text && rawInput.startsWith(it.matchedInput) } ?: return
        }

        val underlyingWord = candidates.firstOrNull { !it.isEmoji }?.traditionalText
        val prevScheduledCommit = lastCommittedTraditional.ifEmpty { null }
        val consumed = min(c.matchedInput.length, rawInput.length)

        if (consumed >= rawInput.length) {
            val allSegments = selectedSegments + c
            val finalText = allSegments.joinToString("") { it.text }
            val fullTraditional = allSegments.joinToString("") { it.traditionalText }
            val contextWord = if (c.isEmoji) (underlyingWord ?: lastCommittedTraditional) else fullTraditional
            touchSamples.clear()
            lastCommittedTraditional = contextWord
            commit(finalText)
            onDidCommitSegments?.invoke(allSegments)

            val nonEmojiSegments = allSegments.filter { !it.isEmoji && it.matchedInput.isNotEmpty() }
            val lexEngine = engine as? NaviLexiconEngine
            val fullTradLen = fullTraditional.codePointLen()
            var composedCandidate: Candidate? = null
            if (!isMandarinLookupMode &&
                allSegments.size >= 2 &&
                fullTradLen in 2..5 &&
                allSegments.none { it.isEmoji || it.kind != CandidateKind.Lexicon || it.reading.isEmpty() || it.containsFunctionWord } &&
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
                        matchedInput = fullInput
                    )
                }
            }
            if (nonEmojiSegments.isNotEmpty() || composedCandidate != null) {
                recordCommittedTurn(
                    segments = nonEmojiSegments,
                    composed = composedCandidate,
                    previousContext = prevScheduledCommit
                )
                canUndoLastCommitMemory = true
            } else {
                canUndoLastCommitMemory = false
            }
            if (!isMandarinLookupMode && deferredCommitBuffer == null && lastCommittedTraditional.isNotEmpty()) {
                schedulePredictions(
                    after = lastCommittedTraditional,
                    removing = if (c.isEmoji) c.text else null
                )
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
            val updatedLocks = syllableLockSnapshots.mapNotNull { lockItem ->
                if (lockItem.prefixLength < consumed) null
                else lockItem.copy(prefixLength = lockItem.prefixLength - consumed)
            }
            syllableLockSnapshots.clear()
            syllableLockSnapshots.addAll(updatedLocks)
            isSelectingSyllable = false
            highlightedSyllableIndex = 0
            segmentSnapshots.add(
                SelectedSegmentSnapshot(
                    remainingInputCountAtSelection = rawInput.length,
                    removedTouchSamples = removedSamples
                )
            )
            selectedSegments = selectedSegments + c
            refresh()
        }
        onStateChanged?.invoke()
    }

    /** 空格：九鍵選拼音聚焦態下鎖定當前高亮讀音；一般組字中選首選；否則輸出空格。 */
    fun space() {
        if (isComposing) {
            if (isSelectingSyllable && highlightedSyllableIndex in syllableOptions.indices) {
                selectSyllableOption(syllableOptions[highlightedSyllableIndex])
                return
            }
            commitBest()
        } else {
            canUndoLastCommitMemory = false
            clearPredictions()
            output?.insert(" ")
            onDidInsertLiteral?.invoke(" ")
        }
        onStateChanged?.invoke()
    }

    /** 回車：組字中按原文上屏拼音（若含「´」聲調標記則移至主元音，如 `thaon´` → `tháon`；九鍵組字時輸出對應拼音字母），否則換行。 */
    fun returnKey() {
        canUndoLastCommitMemory = false
        if (isComposing) {
            val committedSegments = selectedSegments
            val literalTail = resolvedComposingRomanizationTail()
            lastCommittedTraditional = ""
            commit(preeditSelectedText + literalTail)
            if (committedSegments.isNotEmpty()) {
                onDidCommitSegments?.invoke(committedSegments)
            }
            if (literalTail.isNotEmpty()) {
                onDidInsertLiteral?.invoke(literalTail)
            }
        } else {
            clearPredictions()
            output?.insert("\n")
            onDidInsertLiteral?.invoke("\n")
        }
        onStateChanged?.invoke()
    }

    /** 強制換行（長按 Enter 強制插入換行）。 */
    fun forceNewline() {
        canUndoLastCommitMemory = false
        if (isComposing) {
            val committedSegments = selectedSegments
            val formattedRaw = resolvedComposingRomanizationTail()
            val literalTail = formattedRaw + "\n"
            val text = preeditSelectedText + formattedRaw + "\n"
            lastCommittedTraditional = ""
            reset()
            if (isMarking || (output?.supportsMarkedText == true)) {
                output?.setMarkedText(text)
                output?.unmarkText()
                isMarking = false
                lastMarkedText = ""
            } else {
                output?.insert(text)
            }
            if (committedSegments.isNotEmpty()) {
                onDidCommitSegments?.invoke(committedSegments)
            }
            onDidInsertLiteral?.invoke(literalTail)
        } else {
            clearPredictions()
            if (output?.supportsMarkedText == true) {
                output?.setMarkedText("\n")
                output?.unmarkText()
            } else {
                output?.insert("\n")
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

    /** 字元鍵按下瞬間預熱背景查詞快取。 */
    fun prefetchLookup(appending: String, touchSample: KeyTouchSample? = null) {
        if (!usesAsyncLookup || appending.isEmpty()) return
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
        isMarking = false
        lastMarkedText = ""
        onStateChanged?.invoke()
    }

    /** 當宿主輸入框在外部被清空（例如用戶點擊搜尋框右側 `×` 清除鈕或切換至空白欄位）時，同步重置組字與標記狀態，不再向宿主回寫多餘的空 `markedText`。 */
    fun handleExternalHostClear() {
        isMarking = false
        lastMarkedText = ""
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
            output?.setMarkedText(text)
            output?.unmarkText()
            isMarking = false
            lastMarkedText = ""
        } else if (text.isNotEmpty()) {
            output?.insert(text)
        }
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
        val preservesSyllableBar = activeHighlightedSyllableOption != null
        val querySamples: Map<Int, KeyTouchSample> = if (preservesSyllableBar) emptyMap() else touchSamples
        val context = activeComposingContext
        val hit = lookupBox.matchingPrefetch(queryInput, candidateLimit, querySamples, context)
        if (hit != null) {
            preeditReading = hit.preedit ?: if (usesAsyncLookup) {
                engine.fastPreeditDisplay(queryInput)
            } else {
                engine.preeditDisplay(queryInput)
            }
            syncMarkedText()
            candidates = hit.candidates
            if (!preservesSyllableBar) {
                applySyllableOptions(hit.syllableOptions)
            }
            appliedGeneration = lookupGeneration
            return
        }

        preeditReading = if (usesAsyncLookup) {
            engine.fastPreeditDisplay(queryInput)
        } else {
            engine.preeditDisplay(queryInput)
        }
        syncMarkedText()

        if (usesAsyncLookup) {
            scheduleLookup()
        } else {
            applyLookupNow()
        }
    }

    private fun applyLookupNow() {
        val queryInput = effectiveLookupInput
        val preservesSyllableBar = activeHighlightedSyllableOption != null
        val snapshotSamples: Map<Int, KeyTouchSample> = if (preservesSyllableBar) emptyMap() else touchSamples.toMap()
        val context = activeComposingContext
        val result = lookupBox.matchingPrefetch(queryInput, candidateLimit, snapshotSamples, context)
            ?: engine.lookupCandidatesTouchSamples(queryInput, candidateLimit, snapshotSamples, context)
        if (result.preedit != null && rawInput.isNotEmpty() && result.preedit != preeditReading) {
            preeditReading = result.preedit
            syncMarkedText()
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
        if (result.preedit != null && rawInput.isNotEmpty() && result.preedit != preeditReading) {
            preeditReading = result.preedit
            syncMarkedText()
        }
        candidates = result.candidates
        if (activeHighlightedSyllableOption == null) {
            applySyllableOptions(result.syllableOptions)
        }
        appliedGeneration = generation
    }

    private fun recordCommittedTurn(segments: List<Candidate>, composed: Candidate?, previousContext: String?) {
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
        val preservesSyllableBar = activeHighlightedSyllableOption != null
        lookupBox.setPendingQuery(
            generation = lookupGeneration,
            input = effectiveLookupInput,
            limit = candidateLimit,
            samples = if (preservesSyllableBar) emptyMap() else touchSamples.toMap(),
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
        val out = output ?: return
        if (!isComposing) {
            clearMarkedText()
        } else if (usesInlinePreedit && out.supportsMarkedText) {
            val text = inlinePreeditText
            if (!isMarking || text != lastMarkedText) {
                out.setMarkedText(text)
                isMarking = true
                lastMarkedText = text
            }
        }
    }

    private fun clearMarkedText() {
        if (!isMarking) return
        output?.setMarkedText("")
        output?.unmarkText()
        isMarking = false
        lastMarkedText = ""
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
