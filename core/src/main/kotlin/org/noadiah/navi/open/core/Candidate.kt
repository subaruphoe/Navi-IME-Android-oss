package org.noadiah.navi.open.core

/**
 * 將 UTF-16 字串安全拆分為單一 Unicode Code Point 字串列表（對應 Swift `Array(string)` 在 CJK 擴展漢字上的行為，
 * 避免 `𣿂` U+23FC2、`𡋤` U+212E4、`𡍲` U+21372 等代理對被拆成兩個半字）。
 */
fun String.toCodePointStrings(): List<String> {
    if (isEmpty()) return emptyList()
    val out = ArrayList<String>(length)
    var i = 0
    while (i < length) {
        val cp = codePointAt(i)
        val count = Character.charCount(cp)
        out.add(substring(i, i + count))
        i += count
    }
    return out
}

/** 回傳字串的 Unicode Code Point 數量（避免擴展區漢字被計為 2）。 */
fun String.codePointLen(): Int = codePointCount(0, length)

/** 取字串末尾至多 `n` 個 Unicode Code Point。 */
fun String.codePointTakeLast(n: Int): String {
    if (n <= 0 || isEmpty()) return ""
    var idx = length
    var rem = n
    while (idx > 0 && rem > 0) {
        val cp = codePointBefore(idx)
        idx -= Character.charCount(cp)
        rem--
    }
    return substring(idx)
}

/** 候選詞來源，決定排序權重與 UI 呈現。 */
sealed class CandidateKind {
    /** 上海話詞庫直接命中。 */
    data object Lexicon : CandidateKind()

    /** 由漢語拼音混打／反查得到（輸入的是普通話拼音）。 */
    data object Mandarin : CandidateKind()

    /** 輕量高置信英語詞彙命中（直接輸出英文，不寫入中文打字記憶）。 */
    data object English : CandidateKind()
}

/** 候選詞。 */
data class Candidate(
    val text: String,
    val traditionalText: String = text,
    val reading: String,
    val canonicalReading: String? = null,
    val containsFunctionWord: Boolean = false,
    val matchedInput: String,
    val comment: String? = null,
    val kind: CandidateKind = CandidateKind.Lexicon,
    val wuReading: String? = null,
    val isUserMemory: Boolean = false
) {
    val id: String get() = "$text|$reading|$matchedInput"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Candidate) return false
        return text == other.text &&
            traditionalText == other.traditionalText &&
            reading == other.reading &&
            matchedInput == other.matchedInput &&
            comment == other.comment &&
            kind == other.kind &&
            wuReading == other.wuReading &&
            isUserMemory == other.isUserMemory &&
            id == other.id
    }

    override fun hashCode(): Int {
        var result = text.hashCode()
        result = 31 * result + traditionalText.hashCode()
        result = 31 * result + reading.hashCode()
        result = 31 * result + matchedInput.hashCode()
        result = 31 * result + (comment?.hashCode() ?: 0)
        result = 31 * result + kind.hashCode()
        result = 31 * result + (wuReading?.hashCode() ?: 0)
        result = 31 * result + isUserMemory.hashCode()
        result = 31 * result + id.hashCode()
        return result
    }

    /** 此候選是否為 Emoji 符號。 */
    val isEmoji: Boolean
        get() {
            if (text.isEmpty()) return false
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                if (isEmojiCodePoint(cp)) return true
                i += Character.charCount(cp)
            }
            return false
        }

    companion object {
        private fun isEmojiCodePoint(cp: Int): Boolean {
            return cp in 0x1F000..0x1FAFF ||
                cp in 0x2600..0x27BF ||
                cp in 0x2300..0x23FF ||
                cp in 0x2B00..0x2BFF ||
                cp == 0x20E3 ||
                cp == 0x3030 ||
                cp == 0x303D ||
                cp == 0x3297 ||
                cp == 0x3299 ||
                cp == 0x00A9 ||
                cp == 0x00AE ||
                cp == 0x203C ||
                cp == 0x2049 ||
                cp == 0x2122 ||
                cp == 0x2139 ||
                cp in 0x2194..0x21AA ||
                cp in 0x25AA..0x25FE
        }
    }
}

/** 單次按鍵的連續觸點鄰鍵樣本（值類型）：記錄觸點附近的至多 2 個鄰鍵及其對數似然空間罰分。 */
data class KeyTouchSample(
    val alt1: Char? = null,
    val penalty1: Short = 1200,
    val alt2: Char? = null,
    val penalty2: Short = 2200
)

/** 九鍵組字時頂部橫向「選讀音列」的可選拼音或單字母項（如 `mi`、`ni`、`m`、`n`、`o`）。 */
data class SyllableOption(
    /** 顯示並於點選後鎖定寫入組字串的讀音或單字母。 */
    val text: String,
    /** 點選鎖定時從當前未鎖定數字段起點消耗的數字字元數。 */
    val consumedCount: Int
) {
    val id: String get() = "$text|$consumedCount"
}

/** 一次查詢的結果：候選列 + 依詞庫消歧後的預編輯拼音 + 九鍵可選讀音列。 */
data class LookupResult(
    val candidates: List<Candidate> = emptyList(),
    val preedit: String? = null,
    /** 九鍵組字時當前首段未鎖定數字對應的可選讀音列表（26 鍵模式下為空）。 */
    val syllableOptions: List<SyllableOption> = emptyList()
)

/** 輸入引擎：把原始拼音字串轉為候選詞。 */
interface InputEngine {
    fun candidates(input: String, limit: Int = 64): List<Candidate>

    fun lookup(input: String, limit: Int = 64): LookupResult =
        LookupResult(candidates = candidates(input, limit))

    fun lookup(input: String, limit: Int, alternatives: Map<Int, Char>): LookupResult =
        lookup(input, limit)

    fun lookupTouchSamples(input: String, limit: Int, touchSamples: Map<Int, KeyTouchSample>): LookupResult {
        val alts = mutableMapOf<Int, Char>()
        for ((k, v) in touchSamples) {
            if (v.alt1 != null) alts[k] = v.alt1
        }
        return lookup(input, limit, alts)
    }

    fun lookupCandidates(input: String, limit: Int, alternatives: Map<Int, Char>): LookupResult =
        lookup(input, limit, alternatives)

    fun lookupCandidatesTouchSamples(input: String, limit: Int, touchSamples: Map<Int, KeyTouchSample>): LookupResult {
        val alts = mutableMapOf<Int, Char>()
        for ((k, v) in touchSamples) {
            if (v.alt1 != null) alts[k] = v.alt1
        }
        return lookupCandidates(input, limit, alts)
    }

    /** 只查候選（帶連續觸點鄰鍵樣本與當前組字已選前綴上下文）。 */
    fun lookupCandidatesTouchSamples(
        input: String,
        limit: Int,
        touchSamples: Map<Int, KeyTouchSample>,
        composingContext: String?
    ): LookupResult = lookupCandidatesTouchSamples(input, limit, touchSamples)

    /** 查詢或計算指定文字對應的上海話讀音標註（詞庫優先，多音以 ` / ` 分隔；未知整詞按子詞／單字計算合成）。 */
    fun wuReadingAnnotation(text: String): String = ""

    /** 將繁體底本轉為引擎當前設定的輸出字形（繁體或簡體）。 */
    fun convertToActiveScript(traditionalText: String): String = traditionalText

    /** 純英文模式（`ABC`）的即時前綴補全、大小寫／縮寫／縮略詞修正與輕量拼寫容錯查詢。 */
    fun englishCompletions(input: String, limit: Int = 16): List<Candidate> = emptyList()

    /** 純英文模式（`ABC`）在單詞完成或按下空白鍵後的輕量下詞預測。 */
    fun englishNextWordPredictions(previousWord: String, limit: Int = 8): List<Candidate> = emptyList()

    fun preeditDisplay(input: String): String = input

    fun fastPreeditDisplay(input: String): String = preeditDisplay(input)

    /** 無鎖、純記憶體判定在當前 `rawInput` 之後輸入 `next` 是否能構成合法音節續接或新音節起首。 */
    fun isPlausibleContinuation(afterRawInput: String, next: Char): Boolean = true

    fun recordSelection(input: String, candidate: Candidate, previousContext: String? = null) {}

    fun recordCommittedTurn(segments: List<Candidate>, composed: Candidate?, previousContext: String? = null) {
        var rolling = previousContext
        for (seg in segments) {
            if (!seg.isEmoji) {
                recordSelection(seg.matchedInput, seg, rolling)
                rolling = seg.traditionalText
            }
        }
        if (composed != null) {
            recordSelection(composed.matchedInput, composed, previousContext)
        }
    }

    fun undoLastSelection() {}

    /** 從用戶打字記憶中刪除指定自組詞候選並刷新引擎快取。 */
    fun removeUserMemoryCandidate(candidate: Candidate): Boolean = false

    fun predictions(afterContext: String, limit: Int = 24): List<Candidate> = emptyList()

    /** 預熱快取與索引（於背景調用），避免首次按鍵、上屏時的冷啟動卡頓。 */
    fun warmUp() {}

    /** 釋放可重建的快取（鍵盤收起、收到記憶體警告時調用）。 */
    fun trimMemory() {}

    /** 立即寫入尚未存檔的用戶記憶（鍵盤收起、App 進入背景時調用）。 */
    fun flushMemory() {}
}

/** 零 I/O 首幀佔位引擎：供服務與預覽畫面在背景載入正式 SQLite 詞庫前瞬時完成主線程初始化。 */
object EmptyBootstrapEngine : InputEngine {
    override fun candidates(input: String, limit: Int): List<Candidate> = emptyList()
}
