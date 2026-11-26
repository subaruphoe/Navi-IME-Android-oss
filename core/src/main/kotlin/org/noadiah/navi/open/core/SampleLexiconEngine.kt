package org.noadiah.navi.open.core

data class LexiconEntry(
    val text: String,
    val reading: String,
    val frequency: Int,
    val comment: String? = null
) {
    val syllables: List<String> get() = reading.split(" ").filter { it.isNotEmpty() }
    val compactReading: String get() = syllables.joinToString("")
    val initials: String get() = syllables.mapNotNull { it.firstOrNull() }.joinToString("")
}

/**
 * 基於記憶體小詞表的示例引擎，只用於開發 UI 與驗證組字流程。
 */
class SampleLexiconEngine(
    val entries: List<LexiconEntry> = SampleLexicon.entries,
    val mandarinEntries: List<LexiconEntry> = SampleLexicon.mandarinEntries,
    var allowsMandarinPinyin: Boolean = true
) : InputEngine {

    override fun candidates(input: String, limit: Int): List<Candidate> {
        val query = input.lowercase()
        if (query.isEmpty()) return emptyList()

        val scored = match(query, entries, CandidateKind.Lexicon, 0).toMutableList()
        if (allowsMandarinPinyin) {
            scored.addAll(match(query, mandarinEntries, CandidateKind.Mandarin, -600_000))
        }

        val seen = mutableSetOf<String>()
        return scored
            .sortedByDescending { it.score }
            .map { it.candidate }
            .filter { seen.add(it.text) }
            .take(limit)
    }

    override fun predictions(afterContext: String, limit: Int): List<Candidate> {
        val trimmed = afterContext.trim()
        if (trimmed.isEmpty() || limit <= 0) return emptyList()
        val out = mutableListOf<Candidate>()
        val seen = mutableSetOf<String>()

        for (entry in entries) {
            if (entry.text.startsWith(trimmed) && entry.text.length > trimmed.length) {
                val suffix = entry.text.substring(trimmed.length)
                if (seen.add(suffix)) {
                    out.add(Candidate(text = suffix, traditionalText = suffix, reading = "", matchedInput = ""))
                }
            }
        }

        return out.take(limit)
    }

    private data class ScoredCandidate(val candidate: Candidate, val score: Int)

    private fun match(
        query: String,
        entries: List<LexiconEntry>,
        kind: CandidateKind,
        bias: Int
    ): List<ScoredCandidate> {
        val scored = mutableListOf<ScoredCandidate>()
        for (entry in entries) {
            val compact = entry.compactReading
            val score: Int
            val matched: String
            when {
                compact == query -> {
                    score = 4_000_000 + entry.frequency
                    matched = query
                }
                entry.syllables.size > 1 && entry.initials == query -> {
                    score = 3_000_000 + entry.frequency
                    matched = query
                }
                compact.startsWith(query) -> {
                    score = 2_000_000 + entry.frequency
                    matched = query
                }
                query.startsWith(compact) -> {
                    score = 1_000_000 + compact.length * 10_000 + entry.frequency
                    matched = compact
                }
                else -> continue
            }
            val candidate = Candidate(
                text = entry.text,
                reading = entry.reading,
                matchedInput = matched,
                comment = entry.comment,
                kind = kind
            )
            scored.add(ScoredCandidate(candidate, score + bias))
        }
        return scored
    }
}

object SampleLexicon {
    val entries: List<LexiconEntry> = listOf(
        LexiconEntry("儂好", "non hau", 1000, comment = "你好"),
        LexiconEntry("儂", "non", 900, comment = "你"),
        LexiconEntry("好", "hau", 800),
        LexiconEntry("阿拉", "aq la", 950, comment = "我們／我"),
        LexiconEntry("伊", "yi", 850, comment = "他／她"),
        LexiconEntry("伊拉", "yi la", 800, comment = "他們"),
        LexiconEntry("㑚", "na", 700, comment = "你們"),
        LexiconEntry("啥", "sa", 800, comment = "什麼"),
        LexiconEntry("啥人", "sa nin", 700, comment = "誰"),
        LexiconEntry("物事", "meq zy", 650, comment = "東西"),
        LexiconEntry("上海", "zaon he", 1000),
        LexiconEntry("上海閒話", "zaon he ghe gho", 900, comment = "上海話"),
        LexiconEntry("閒話", "ghe gho", 700, comment = "話"),
        LexiconEntry("講閒話", "kaon ghe gho", 600, comment = "說話"),
        LexiconEntry("講", "kaon", 700, comment = "說"),
        LexiconEntry("謝謝儂", "zhia zhia non", 900, comment = "謝謝你"),
        LexiconEntry("謝謝", "zhia zhia", 800),
        LexiconEntry("勿", "veq", 850, comment = "不"),
        LexiconEntry("覅", "viau", 700, comment = "不要"),
        LexiconEntry("嘸沒", "m meq", 700, comment = "沒有"),
        LexiconEntry("搿", "geq", 800, comment = "這"),
        LexiconEntry("個", "gheq", 850, comment = "的"),
        LexiconEntry("交關", "cio kue", 700, comment = "非常"),
        LexiconEntry("老", "lau", 800, comment = "很"),
        LexiconEntry("嗲", "tia", 650, comment = "好、棒"),
        LexiconEntry("結棍", "ciq kuen", 600, comment = "厲害"),
        LexiconEntry("適意", "seq i", 600, comment = "舒服"),
        LexiconEntry("今朝", "cin tsau", 750, comment = "今天"),
        LexiconEntry("明朝", "min tsau", 700, comment = "明天"),
        LexiconEntry("昨日", "zoq nyiq", 650, comment = "昨天"),
        LexiconEntry("辰光", "zen kuaon", 650, comment = "時候"),
        LexiconEntry("曉得", "shiau teq", 700, comment = "知道"),
        LexiconEntry("歡喜", "huoe shi", 650, comment = "喜歡"),
        LexiconEntry("生氣", "san chi", 600),
        LexiconEntry("光火", "kuaon hu", 500, comment = "生氣"),
        LexiconEntry("吃飯", "chiq ve", 700),
        LexiconEntry("吃", "chiq", 800),
        LexiconEntry("一道", "iq dau", 600, comment = "一起"),
        LexiconEntry("白相", "baq sian", 600, comment = "玩"),
        LexiconEntry("屋裏", "oq li", 600, comment = "家裡"),
        LexiconEntry("囡囡", "noe noe", 550, comment = "小女孩／寶貝"),
        LexiconEntry("再會", "tse we", 600, comment = "再見"),
        LexiconEntry("伐", "vaq", 750, comment = "嗎"),
        LexiconEntry("是", "zy", 800),
        LexiconEntry("有", "yeu", 800),
        LexiconEntry("拉", "la", 700, comment = "在")
    )

    val mandarinEntries: List<LexiconEntry> = listOf(
        LexiconEntry("你好", "ni hao", 900),
        LexiconEntry("喜歡", "xi huan", 800),
        LexiconEntry("知道", "zhi dao", 800),
        LexiconEntry("生氣", "sheng qi", 700),
        LexiconEntry("今天", "jin tian", 800),
        LexiconEntry("什麼", "shen me", 800),
        LexiconEntry("厲害", "li hai", 700)
    )
}
