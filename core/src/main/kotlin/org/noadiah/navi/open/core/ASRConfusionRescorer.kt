package org.noadiah.navi.open.core

import java.util.Locale
import kotlin.concurrent.withLock
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

// MARK: - Public ASR Confusion Rescoring Models

@Serializable
data class ASRCandidateToken(
    val text: String,
    val prob: Double
)

@Serializable
data class ASRObservedUnit(
    val text: String,
    val prob: Double = 1.0,
    val alternatives: List<ASRCandidateToken> = emptyList()
)

@Serializable
data class ASRSegmentAlternative(
    val text: String,
    /** 來源標籤：`"navi_context"`（上下文組詞）、`"asr_raw"`（模型原字退回）、`"wu_variant"`（同音異寫）、`"asr_top"`（聲學近音）。 */
    val source: String,
    /** 相對基準路徑的淨分數增益（`1000` ≈ 1.0 nat）。 */
    val scoreDelta: Int = 0,
    val reading: String? = null
)

@Serializable
data class ASRRescoredSegment(
    val text: String,
    val rawText: String,
    val reading: String? = null,
    val isPunctuation: Boolean = false,
    /** 是否顯示藍色底線（包含自動糾錯保底與勢均力敵競爭詞）。 */
    val uncertain: Boolean = false,
    /** 是否已由 Navi 引擎因「明顯更優解」自動替換原字。 */
    val autoCorrected: Boolean = false,
    /** 最佳重排序解相對模型原字路徑的淨收益（`1000` ≈ 1.0 nat）。 */
    val scoreGain: Int = 0,
    val alternatives: List<ASRSegmentAlternative> = emptyList()
)

@Serializable
data class ASRRescoreResult(
    val text: String,
    val rawText: String,
    val segments: List<ASRRescoredSegment>,
    val elapsedMs: Double
)

// MARK: - Internal Lazy Phonetic Skeleton & Confusion Index

internal class ASRConfusionIndex(
    db: SQLiteDatabase,
    converter: ChineseConverter,
    homophones: MandarinWuHomophoneMap
) {
    data class CharReading(
        val traditional: String,
        val syllable: String,
        val score: Int,
        val source: String,
        val fwTag: String?
    )

    data class IndexedPhrase(
        val entry: NaviLexiconEngine.Entry,
        val syllables: List<String>
    )

    val simpToTradChars: Map<String, List<String>>
    val preferredSimpToTradChar: Map<String, String>
    val charReadings: Map<String, List<CharReading>>
    val skeletonPhrases: Map<String, List<IndexedPhrase>>
    val skeletonSingleChars: Map<String, List<IndexedPhrase>>
    val lexicalVariantsByTag: Map<String, List<String>>

    private val exactWordSQL = """
        SELECT text, simp, reading, score, source, fw_tag, domain, yinping, syllable_count
        FROM entry
        WHERE text = ?
        ORDER BY score DESC
        LIMIT 3
    """.trimIndent()

    fun lookupExactWord(tradText: String, db: SQLiteDatabase): IndexedPhrase? {
        var best: IndexedPhrase? = null
        try {
            db.query(exactWordSQL, listOf(SQLiteDatabase.Value.Text(tradText))) { row ->
                if (best != null) return@query
                val sylCount = row.int(8)
                val reading = row.string(2)
                val rawSyls = reading.split(" ").filter { it.isNotEmpty() }
                    .map { ASRPhoneticConfusion.normalizeSyllable(it) }
                if (rawSyls.size != sylCount) return@query
                val text = row.string(0)
                val entry = NaviLexiconEngine.Entry(
                    text = text,
                    simp = row.optionalString(1) ?: text,
                    reading = reading,
                    score = row.int(3),
                    gloss = null,
                    fwTag = row.optionalString(5),
                    source = row.string(4),
                    domain = row.optionalString(6),
                    yinping = row.int(7)
                )
                best = IndexedPhrase(entry = entry, syllables = rawSyls)
            }
        } catch (_: Throwable) {
        }
        return best
    }

    init {
        val s2t = HashMap<String, LinkedHashSet<String>>()
        val prefChar = HashMap<String, String>()
        for ((trad, simp) in converter.table) {
            val tradCps = trad.toCodePointStrings()
            val simpCps = simp.toCodePointStrings()
            if (tradCps.size == 1 && simpCps.size == 1) {
                s2t.getOrPut(simpCps[0]) { LinkedHashSet() }.add(tradCps[0])
                if (!prefChar.containsKey(simpCps[0])) {
                    prefChar[simpCps[0]] = tradCps[0]
                }
            }
        }

        val cReadings = HashMap<String, MutableList<CharReading>>()
        val phrasesBySkel = HashMap<String, MutableList<IndexedPhrase>>()
        val singlesBySkel = HashMap<String, MutableList<IndexedPhrase>>()
        val variantGroups = HashMap<String, MutableList<String>>()
        val curatedSources = setOf("extra", "manual", "fw", "zaonhe", "suwu")

        db.query(
            """
            SELECT e.text, e.simp, e.reading, e.score, e.source, e.fw_tag, e.domain, e.yinping, e.syllable_count
            FROM entry e
            WHERE e.syllable_count = 1
               OR (e.syllable_count BETWEEN 2 AND 4
                   AND (e.fw_tag IS NOT NULL
                        OR ((e.source IN ('extra', 'manual') OR (e.gloss IS NOT NULL AND e.gloss != ''))
                            AND NOT EXISTS (
                                SELECT 1 FROM mandarin m
                                WHERE m.text = e.text AND m.score >= 10200
                            ))))
            ORDER BY e.score DESC
            """.trimIndent()
        ) { row ->
            val text = row.string(0)
            val simpOpt = row.optionalString(1)
            val reading = row.string(2)
            val score = row.int(3)
            val source = row.string(4)
            val fwTag = row.optionalString(5)
            val domain = row.optionalString(6)
            val yinping = row.int(7)
            val sylCount = row.int(8)

            val textCps = text.toCodePointStrings()
            if (simpOpt != null) {
                val simpCps = simpOpt.toCodePointStrings()
                if (simpCps.size == textCps.size) {
                    for (idx in textCps.indices) {
                        val tc = textCps[idx]
                        val sc = simpCps[idx]
                        if (tc != sc) {
                            s2t.getOrPut(sc) { LinkedHashSet() }.add(tc)
                        }
                    }
                }
            }

            if (fwTag != null && (fwTag.startsWith("[") || (fwTag.startsWith("{") && textCps.size >= 2 && curatedSources.contains(source)))) {
                val arr = variantGroups.getOrPut(fwTag) { ArrayList() }
                if (arr.size < 5 && !arr.contains(text)) {
                    arr.add(text)
                }
            }

            val rawSyls = reading.split(" ").filter { it.isNotEmpty() }
                .map { ASRPhoneticConfusion.normalizeSyllable(it) }
            if (rawSyls.size != sylCount) return@query

            if (sylCount == 1 && textCps.size == 1) {
                val ch = textCps[0]
                val list = cReadings.getOrPut(ch) { ArrayList() }
                if (list.size < 4 && list.none { it.syllable == rawSyls[0] }) {
                    list.add(CharReading(ch, rawSyls[0], score, source, fwTag))
                }
                val isCoreGrammarSingle = fwTag == "{veq}" || fwTag == "{va}" || text == "勿" || text == "弗" || text == "伐"
                if (isCoreGrammarSingle && curatedSources.contains(source)) {
                    val entry = NaviLexiconEngine.Entry(
                        text = text,
                        simp = simpOpt ?: text,
                        reading = reading,
                        score = score,
                        gloss = null,
                        fwTag = fwTag,
                        source = source,
                        domain = domain,
                        yinping = yinping
                    )
                    val skelChar = ASRPhoneticConfusion.placeCode(rawSyls[0])
                    singlesBySkel.getOrPut(skelChar) { ArrayList() }.add(IndexedPhrase(entry, rawSyls))
                }
            } else if (sylCount >= 2 && textCps.size == sylCount) {
                val entry = NaviLexiconEngine.Entry(
                    text = text,
                    simp = simpOpt ?: text,
                    reading = reading,
                    score = score,
                    gloss = null,
                    fwTag = fwTag,
                    source = source,
                    domain = domain,
                    yinping = yinping
                )
                val skel = rawSyls.joinToString("") { ASRPhoneticConfusion.placeCode(it) }
                phrasesBySkel.getOrPut(skel) { ArrayList() }.add(IndexedPhrase(entry, rawSyls))
            }
        }

        try {
            db.query(
                """
                SELECT text, simp, pinyin, score
                FROM mandarin
                WHERE length(text) = 1 AND score >= 7200
                ORDER BY score DESC
                """.trimIndent()
            ) { row ->
                val text = row.string(0)
                val tc = text.toCodePointStrings().firstOrNull() ?: return@query
                val simpOpt = row.optionalString(1)
                val sc = simpOpt?.toCodePointStrings()?.firstOrNull()
                if (sc != null && sc != tc) {
                    s2t.getOrPut(sc) { LinkedHashSet() }.add(tc)
                    if (!prefChar.containsKey(sc)) prefChar[sc] = tc
                }
                if (cReadings.containsKey(tc)) return@query
                val py = row.string(2).trim()
                val targets = homophones.targets(py)
                if (targets.isEmpty()) return@query
                val scScore = max(6_500, row.int(3) - 1_500)
                cReadings[tc] = targets.take(2).map {
                    CharReading(tc, it.dbSyllable, scScore - it.penalty * 4, "mandarin-bridge", null)
                }.toMutableList()
            }
        } catch (_: Throwable) {
        }

        val finalizedS2T = HashMap<String, List<String>>(s2t.size)
        for ((sc, set) in s2t) {
            val arr = ArrayList<String>(set.size + 1)
            arr.addAll(set)
            if (!arr.contains(sc)) arr.add(sc)
            finalizedS2T[sc] = arr
            if (!prefChar.containsKey(sc) && set.isNotEmpty()) {
                prefChar[sc] = set.first()
            }
        }

        this.simpToTradChars = finalizedS2T
        this.preferredSimpToTradChar = prefChar
        this.charReadings = cReadings
        this.skeletonPhrases = phrasesBySkel
        this.skeletonSingleChars = singlesBySkel
        this.lexicalVariantsByTag = variantGroups
    }

    fun candidateTradChars(ch: String): List<String> = simpToTradChars[ch] ?: listOf(ch)

    fun toTraditionalBasic(text: String): String {
        if (text.isEmpty()) return ""
        return text.toCodePointStrings().joinToString("") { cp -> preferredSimpToTradChar[cp] ?: cp }
    }
}

// MARK: - Wu Acoustic-Phonetic Confusion Model

internal object ASRPhoneticConfusion {
    fun normalizeSyllable(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.lowercase(Locale.ROOT)) {
            val plain = Wugniu.deaccentMap[ch]
            if (plain != null) {
                sb.append(plain)
            } else if (ch != '\'' && ch != '^' && ch != '´') {
                sb.append(ch)
            }
        }
        var s = sb.toString()
        for ((devoiced, voiced) in Wugniu.forcedInitials) {
            if (s.startsWith(devoiced) && s != devoiced) {
                s = voiced + s.substring(devoiced.length)
                break
            }
        }
        for ((sharp, tuan) in Wugniu.tsiedoeRules) {
            if (s.startsWith(sharp)) {
                s = tuan + s.substring(sharp.length)
                break
            }
        }
        return s
    }

    fun placeCode(normalizedSyllable: String): String {
        val (ini, _) = Wugniu.splitInitialFinal(normalizedSyllable, RomanizationScheme.WUGNIU)
        return when (ini) {
            "p", "ph", "b" -> "P"
            "f", "v" -> "F"
            "m", "mh" -> "M"
            "t", "th", "d" -> "T"
            "n", "nh", "l", "lh", "gn", "kn" -> "N"
            "ts", "tsh", "s", "z", "c", "ch", "j", "sh", "zh" -> "S"
            "k", "kh", "g" -> "K"
            "ng", "nk" -> "G"
            else -> "H"
        }
    }

    fun neighborPlaceCodes(normalizedSyllable: String): List<String> {
        val primary = placeCode(normalizedSyllable)
        val (ini, _) = Wugniu.splitInitialFinal(normalizedSyllable, RomanizationScheme.WUGNIU)
        return when (ini) {
            "w" -> listOf(primary, "F")
            "v" -> listOf(primary, "H")
            "" -> listOf(primary, "G")
            "ng" -> listOf(primary, "H")
            else -> listOf(primary)
        }
    }

    fun syllablePenalty(rawSrc: String, rawDst: String): Int? {
        val src = normalizeSyllable(rawSrc)
        val dst = normalizeSyllable(rawDst)
        if (src == dst) return 0
        if ((src == "m" && dst == "n") || (src == "n" && dst == "ng")) return 1_200

        val (sIni, sFin) = Wugniu.splitInitialFinal(src, RomanizationScheme.WUGNIU)
        val (dIni, dFin) = Wugniu.splitInitialFinal(dst, RomanizationScheme.WUGNIU)
        val iniPen = initialPenalty(sIni, dIni) ?: return null
        val finPen = finalPenalty(sFin, dFin) ?: return null

        val synergyPen = if (iniPen > 0 && finPen > 0) {
            val bothChecked = sFin.endsWith("q") && dFin.endsWith("q")
            if (finPen <= 550 || (bothChecked && finPen <= 1_450)) 350 else 1_250
        } else {
            0
        }
        val total = iniPen + finPen + synergyPen
        return if (total <= 3_600) total else null
    }

    private val glideSet = setOf("", "gh", "h", "y", "w")
    private val voicingPairs = setOf(
        "p|b", "b|p", "t|d", "d|t", "k|g", "g|k", "f|v", "v|f",
        "s|z", "z|s", "ts|z", "z|ts", "c|j", "j|c", "sh|zh", "zh|sh"
    )
    private val sibilantDrift = setOf(
        "s|sh", "sh|s", "z|zh", "zh|z", "ts|c", "c|ts", "tsh|ch", "ch|tsh",
        "s|c", "c|s", "z|j", "j|z", "c|sh", "sh|c", "ch|sh", "sh|ch", "j|zh", "zh|j"
    )
    private val aspirationPairs = setOf(
        "p|ph", "ph|p", "t|th", "th|t", "k|kh", "kh|k", "ts|tsh", "tsh|ts", "c|ch", "ch|c"
    )
    private val aspVoicedPairs = setOf(
        "ph|b", "b|ph", "th|d", "d|th", "kh|g", "g|kh", "tsh|z", "z|tsh", "ch|j", "j|ch", "tsh|j", "j|tsh"
    )
    private val nasalLateralPairs = setOf("n|l", "l|n", "n|gn", "gn|n", "l|gn", "gn|l")

    private fun initialPenalty(a: String, b: String): Int? {
        if (a == b) return 0
        if (glideSet.contains(a) && glideSet.contains(b)) {
            if ((a == "gh" && (b == "" || b == "y" || b == "w")) || (b == "gh" && (a == "" || a == "y" || a == "w"))) {
                return 1_050
            }
            if ((a == "h" && b == "gh") || (b == "h" && a == "gh")) {
                return 1_250
            }
            return 1_350
        }
        if ((a == "w" && b == "v") || (a == "v" && b == "w")) return 1_050
        if ((a == "" && b == "ng") || (a == "ng" && b == "")) return 1_350
        val key = "$a|$b"
        if (voicingPairs.contains(key)) return 1_300
        if (sibilantDrift.contains(key)) return 950
        if (aspirationPairs.contains(key)) return 1_800
        if (aspVoicedPairs.contains(key)) return 2_100
        if (nasalLateralPairs.contains(key)) return 2_150
        return null
    }

    private val accentMerges = setOf(
        "an|aon", "aon|an", "ian|iaon", "iaon|ian", "uan|uaon", "uaon|uan",
        "in|en", "en|in", "un|uen", "uen|un", "on|un", "un|on", "iun|ion", "ion|iun",
        "ie|i", "i|ie", "ae|e", "e|ae", "iae|ie", "ie|iae", "uae|ue", "ue|uae",
        "aq|aeq", "aeq|aq", "iaq|iaeq", "iaeq|iaq", "uaq|uaeq", "uaeq|uaq"
    )
    private val secondaryMerges = setOf(
        "oe|e", "e|oe", "uoe|oe", "oe|uoe", "uoe|ue", "ue|uoe",
        "ioe|ie", "ie|ioe", "y|yu", "yu|y", "iu|yu", "yu|iu", "i|y", "y|i", "o|u", "u|o"
    )
    private val strictStemMerges = setOf(
        "a|ae", "ae|a", "i|ie", "ie|i", "ia|iae", "iae|ia", "ua|uae", "uae|ua"
    )
    private val closeCheckedPairs = setOf(
        "aeq|eq", "eq|aeq", "aq|eq", "eq|aq", "iaeq|iq", "iq|iaeq", "iaq|iq", "iq|iaq",
        "uaeq|ueq", "ueq|uaeq", "uaq|ueq", "ueq|uaq", "uq|oq", "oq|uq",
        "iuq|ioq", "ioq|iuq", "yuq|iuq", "iuq|yuq"
    )
    private val mediumCheckedPairs = setOf("oq|eq", "eq|oq", "uq|eq", "eq|uq", "iq|yuq", "yuq|iq")
    private val distantCheckedPairs = setOf("aq|oq", "oq|aq", "aeq|oq", "oq|aeq", "iq|eq", "eq|iq", "iq|oq", "oq|iq")
    private val closeOpenVowels = setOf(
        "a|o", "o|a", "a|ae", "ae|a", "ie|ae", "ae|ie",
        "au|o", "o|au", "eu|u", "u|eu", "ia|ie", "ie|ia", "ua|uo", "uo|ua"
    )
    private val weakNasalDrift = setOf(
        "a|an", "an|a", "a|aon", "aon|a", "ae|an", "an|ae", "e|en", "en|e", "i|in", "in|i", "o|on", "on|o"
    )

    private fun finalPenalty(a: String, b: String): Int? {
        if (a == b) return 0
        val key = "$a|$b"
        if (accentMerges.contains(key)) return 250
        if (secondaryMerges.contains(key)) return 550

        val aChecked = a.endsWith("q")
        val bChecked = b.endsWith("q")
        if (aChecked != bChecked) {
            val openFin = if (aChecked) b else a
            val checkedStem = (if (aChecked) a else b).dropLast(1)
            if (openFin == checkedStem) return 850
            if (strictStemMerges.contains("$openFin|$checkedStem")) return 950
            return null
        }

        if (aChecked && bChecked) {
            if (closeCheckedPairs.contains(key)) return 1_450
            if (mediumCheckedPairs.contains(key)) return 2_400
            if (distantCheckedPairs.contains(key)) return 3_100
            return null
        }

        if (closeOpenVowels.contains(key)) return 1_250
        if (weakNasalDrift.contains(key)) return 1_900
        return null
    }
}

// MARK: - NaviLexiconEngine Lattice Rescorer

private data class ASRCharSlot(
    val rawChar: String,
    val prob: Double,
    val altChars: List<Pair<String, Int>>,
    val isPunctuation: Boolean
)

private data class ASRSpanArc(
    val start: Int,
    val length: Int,
    val entry: NaviLexiconEngine.Entry,
    val observationPenalty: Int,
    val matchesRawChars: Boolean
)

private data class ASRLatticeBeamPath(
    val score: Int,
    val arcs: List<ASRSpanArc>
)

private data class ObservedSylInfo(
    val pen: Int,
    val isPrimaryTop1: Boolean
)

private data class AlignedSpanBest(
    val score: Int,
    val reading: String,
    val fwTag: String?,
    val arcs: List<ASRSpanArc>
)

private object ASRRescorerConstants {
    val punctuationSet: Set<String> = " ，。？！、；：「」『』（）《》〈〉…—,.?!;:'\"()[]-\n\t".toCodePointStrings().toSet()
    val protectedWuRawChars: Set<String> = setOf(
        "儕", "侪", "儂", "侬", "𡢿", "伊", "佢", "㑚", "倷",
        "勿", "弗", "覅", "嫑", "嘸", "呒", "啥", "𡍲", "囥", "睏",
        "囡", "囝", "爺", "爷", "娘", "伐", "𠲎", "朆", "咾", "哉"
    )
    val pauseOrTopicParticles: Set<String> = setOf("呢", "末", "咾", "啊", "呀", "啦", "个", "個", "吧", "哇")
    val asrScopeNounsForLaonShian: Set<String> = setOf(
        "基本", "大體", "實際", "事實", "原則", "表面", "理論", "總體", "一般", "心理", "歷史", "生活", "工作"
    )
    val clauseFinalProtectedParticles: Set<String> = setOf(
        "个", "個", "伐", "𠲎", "否", "哉", "朆", "了", "啦", "啊", "呀", "哇", "呢", "吧"
    )
    val asrDegreeAdverbs: Set<String> = setOf(
        "老", "蠻", "忒", "頂", "頂頂", "太", "挺", "邪氣", "交關", "真", "實在", "非常", "最"
    )
    val evaluativeWuPredicates: Set<String> = setOf(
        "合算", "佮算", "格算", "白相", "鬧猛", "推板", "結棍", "靈光", "適意", "寫意", "便當", "喫力", "要緊"
    )
    val clauseFinalOnly: Set<String> = setOf("伐", "𠲎", "朆", "哉")
    val negationWuRescueSyls: Set<String> = setOf("faeq", "faq", "feq", "vaeq", "vaq", "veq")
    val questionParticleVaSyls: Set<String> = setOf("fa", "faq", "faeq", "va", "vaq", "vaeq")
}

fun NaviLexiconEngine.rescoreASR(
    units: List<ASRObservedUnit>,
    previousContext: String? = null,
    autoCorrectThreshold: Int = 5_200,
    blueUnderlineThreshold: Int = 1_500
): ASRRescoreResult {
    val t0 = System.nanoTime()
    return lock.withLock {
        syncPendingStagedOptionsLocked()
        val index = asrConfusionIndex ?: run {
            val homophones = mandarinWuHomophonesCache ?: MandarinWuHomophoneMap(
                pinyinSyllables = basePinyinSyllables,
                baseSyllables = baseSyllables
            ).also { mandarinWuHomophonesCache = it }
            try {
                ASRConfusionIndex(db = db, converter = converter, homophones = homophones).also {
                    asrConfusionIndex = it
                }
            } catch (_: Throwable) {
                val fallbackText = units.joinToString("") { it.text }
                return@withLock ASRRescoreResult(
                    text = fallbackText,
                    rawText = fallbackText,
                    segments = units.map { ASRRescoredSegment(text = it.text, rawText = it.text) },
                    elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                )
            }
        }

        val opts = _options
        val rawFullText = units.joinToString("") { it.text }
        if (units.isEmpty()) {
            return@withLock ASRRescoreResult(text = "", rawText = "", segments = emptyList(), elapsedMs = 0.0)
        }

        if (opts.isMandarinMode) {
            val mdSegs = rescoreMandarinPassLocked(units, index, opts)
            val finalText = mdSegs.joinToString("") { it.text }
            val elapsed = (System.nanoTime() - t0) / 1_000_000.0
            return@withLock ASRRescoreResult(
                text = finalText,
                rawText = rawFullText,
                segments = mdSegs,
                elapsedMs = ((elapsed * 100.0).roundToInt() / 100.0)
            )
        }

        val expanded = expandObservedUnits(units)
        val outSegments = ArrayList<ASRRescoredSegment>()
        var runningContext = previousContext

        var idx = 0
        while (idx < expanded.size) {
            if (expanded[idx].isPunctuation) {
                val p = expanded[idx].rawChar
                outSegments.add(ASRRescoredSegment(text = p, rawText = p, isPunctuation = true))
                idx += 1
                continue
            }
            var end = idx + 1
            while (end < expanded.size && !expanded[end].isPunctuation) {
                end += 1
            }
            val clausePositions = expanded.subList(idx, end)
            val clauseSegs = rescoreClauseLocked(
                positions = clausePositions,
                index = index,
                opts = opts,
                previousContext = runningContext,
                autoCorrectThreshold = autoCorrectThreshold,
                blueUnderlineThreshold = blueUnderlineThreshold
            )
            outSegments.addAll(clauseSegs)
            val lastWord = clauseSegs.lastOrNull { !it.isPunctuation }?.text
            if (!lastWord.isNullOrEmpty()) {
                runningContext = lastWord
            }
            idx = end
        }

        val finalText = outSegments.joinToString("") { it.text }
        val elapsed = (System.nanoTime() - t0) / 1_000_000.0
        ASRRescoreResult(
            text = finalText,
            rawText = rawFullText,
            segments = outSegments,
            elapsedMs = ((elapsed * 100.0).roundToInt() / 100.0)
        )
    }
}

private fun expandObservedUnits(units: List<ASRObservedUnit>): List<ASRCharSlot> {
    val rawCharsAll = ArrayList<String>()
    val unitRanges = ArrayList<Triple<Int, Int, ASRObservedUnit>>()
    for (u in units) {
        val cs = u.text.toCodePointStrings()
        if (cs.isEmpty()) continue
        unitRanges.add(Triple(rawCharsAll.size, cs.size, u))
        rawCharsAll.addAll(cs)
    }

    val perPosAlts = Array(rawCharsAll.size) { HashMap<String, Int>() }
    val perPosProbs = DoubleArray(rawCharsAll.size) { 1.0 }

    fun recordAlt(pos: Int, ch: String, pen: Int) {
        if (pos < 0 || pos >= rawCharsAll.size) return
        if (ch == rawCharsAll[pos]) return
        if (ASRRescorerConstants.protectedWuRawChars.contains(rawCharsAll[pos])) return
        if (ASRRescorerConstants.punctuationSet.contains(ch)) return
        val prev = perPosAlts[pos][ch]
        if (prev == null || pen < prev) {
            perPosAlts[pos][ch] = pen
        }
    }

    for ((start, len, unit) in unitRanges) {
        val p0 = max(0.01, min(1.0, unit.prob))
        for (k in 0 until len) {
            perPosProbs[start + k] = p0
        }
        for (alt in unit.alternatives) {
            val aChars = alt.text.toCodePointStrings()
            if (aChars.isEmpty()) continue
            val pa = max(0.005, min(1.0, alt.prob))
            val priorPen = min(2_600, max(1_200, 1_000 + (800.0 * ln(max(1.0, p0 / pa))).roundToInt()))
            when {
                aChars.size == len -> {
                    for (k in 0 until len) recordAlt(start + k, aChars[k], priorPen)
                }
                aChars.size == 1 -> {
                    recordAlt(start, aChars[0], priorPen)
                }
                len == 1 && aChars.size == 2 && start + 1 < rawCharsAll.size -> {
                    if (aChars[1] == rawCharsAll[start + 1]) {
                        recordAlt(start, aChars[0], priorPen)
                    }
                }
            }
        }
    }

    val slots = ArrayList<ASRCharSlot>(rawCharsAll.size)
    for (i in rawCharsAll.indices) {
        val ch = rawCharsAll[i]
        val alts = perPosAlts[i].entries.sortedBy { it.value }.take(3).map { it.key to it.value }
        slots.add(
            ASRCharSlot(
                rawChar = ch,
                prob = perPosProbs[i],
                altChars = alts,
                isPunctuation = ASRRescorerConstants.punctuationSet.contains(ch)
            )
        )
    }
    return slots
}

private fun NaviLexiconEngine.rescoreClauseLocked(
    positions: List<ASRCharSlot>,
    index: ASRConfusionIndex,
    opts: EngineOptions,
    previousContext: String?,
    autoCorrectThreshold: Int,
    blueUnderlineThreshold: Int
): List<ASRRescoredSegment> {
    val lenTotal = positions.size
    if (lenTotal == 0) return emptyList()

    val observedSyls = ArrayList<Map<String, ObservedSylInfo>>(lenTotal)
    val rawTradCandidatesPerPos = ArrayList<Set<String>>(lenTotal)

    for (i in 0 until lenTotal) {
        val slot = positions[i]
        val rawTrads = index.candidateTradChars(slot.rawChar)
        rawTradCandidatesPerPos.add(rawTrads.toSet())

        val sylMap = HashMap<String, ObservedSylInfo>()
        for (tc in rawTrads) {
            val readings = index.charReadings[tc] ?: continue
            for ((rIdx, cr) in readings.withIndex()) {
                val rarePen = if (rIdx == 0) 0 else min(600, rIdx * 220)
                val isPrim = rIdx == 0
                val prev = sylMap[cr.syllable]
                if (prev == null || rarePen < prev.pen) {
                    sylMap[cr.syllable] = ObservedSylInfo(rarePen, isPrim || (prev?.isPrimaryTop1 == true))
                }
            }
        }
        if (slot.rawChar == "上" && i >= 1 && (i + 1 >= lenTotal || positions[i + 1].rawChar != "海")) {
            val prev = sylMap["laon"]
            if (prev == null || 650 < prev.pen) {
                sylMap["laon"] = ObservedSylInfo(650, true)
            }
        }
        for ((altChar, priorPen) in slot.altChars) {
            for (tc in index.candidateTradChars(altChar)) {
                val readings = index.charReadings[tc] ?: continue
                for ((rIdx, cr) in readings.take(2).withIndex()) {
                    val pen = priorPen + if (rIdx == 0) 0 else 250
                    val prev = sylMap[cr.syllable]
                    if (prev == null || pen < prev.pen) {
                        sylMap[cr.syllable] = ObservedSylInfo(pen, prev?.isPrimaryTop1 ?: false)
                    }
                }
            }
        }
        observedSyls.add(sylMap)
    }

    val arcsByStart = Array(lenTotal) { HashMap<Int, List<ASRSpanArc>>() }

    for (i in 0 until lenTotal) {
        val maxK = min(4, lenTotal - i)
        for (k in 1..maxK) {
            val spanMap = HashMap<String, ASRSpanArc>()
            val rawStrings = enumerateTradCombinations(rawTradCandidatesPerPos.subList(i, i + k), limit = 6)
            for (rawTrad in rawStrings) {
                val bestExact = index.lookupExactWord(rawTrad, db)
                if (bestExact != null) {
                    val wuBonus = curatedAuthenticityBonus(bestExact.entry, k)
                    val adjusted = bestExact.entry.copy(score = bestExact.entry.score + wuBonus)
                    spanMap[adjusted.text] = ASRSpanArc(i, k, adjusted, 0, true)
                } else if (k == 1) {
                    val firstCh = rawTrad.toCodePointStrings().firstOrNull()
                    if (firstCh != null) {
                        val fallbackEntry = NaviLexiconEngine.Entry(
                            text = firstCh,
                            simp = positions[i].rawChar,
                            reading = "",
                            score = 7_500,
                            gloss = null,
                            fwTag = null,
                            source = "raw-fallback"
                        )
                        spanMap[fallbackEntry.text] = ASRSpanArc(i, 1, fallbackEntry, 0, true)
                    }
                }
            }

            val allPosHaveSyls = (i until i + k).all { observedSyls[it].isNotEmpty() }
            if (allPosHaveSyls) {
                if (k >= 2) {
                    val skels = enumeratePlaceSkeletons(observedSyls.subList(i, i + k))
                    val spansClauseFinalParticle = (i + k == lenTotal) &&
                        ASRRescorerConstants.clauseFinalProtectedParticles.contains(positions[lenTotal - 1].rawChar)
                    for (skel in skels) {
                        val bucket = index.skeletonPhrases[skel] ?: continue
                        for (cand in bucket) {
                            val existing = spanMap[cand.entry.text]
                            if (existing != null && existing.matchesRawChars) continue
                            val isRaw = matchesRawSpan(cand.entry.text, rawTradCandidatesPerPos.subList(i, i + k))
                            if (!isRaw) {
                                if (spansClauseFinalParticle) continue
                                if (!preservesProtectedWuChars(cand.entry.text, positions.subList(i, i + k), rawTradCandidatesPerPos.subList(i, i + k))) {
                                    continue
                                }
                                if (NaviLexiconEngine.isGrammaticalFunctionTag(cand.entry.fwTag) &&
                                    cand.entry.fwTag != "{fw_phrase}" &&
                                    cand.entry.fwTag != "{laon shian}"
                                ) {
                                    continue
                                }
                            }
                            val obsPen = totalSpanConfusionPenalty(
                                observed = observedSyls.subList(i, i + k),
                                probs = positions.subList(i, i + k),
                                targetSyllables = cand.syllables,
                                requireAnchorInvariance = !isRaw
                            ) ?: continue

                            val adjusted = cand.entry.copy(score = cand.entry.score + curatedAuthenticityBonus(cand.entry, k))
                            val effPen = if (isRaw) 0 else obsPen
                            val prev = spanMap[adjusted.text]
                            if (prev == null || (adjusted.score - effPen) > (prev.entry.score - prev.observationPenalty)) {
                                spanMap[adjusted.text] = ASRSpanArc(i, k, adjusted, effPen, isRaw)
                            }
                        }
                    }
                } else if (!ASRRescorerConstants.protectedWuRawChars.contains(positions[i].rawChar)) {
                    val placeSet = LinkedHashSet<String>()
                    for (syl in observedSyls[i].keys) {
                        placeSet.addAll(ASRPhoneticConfusion.neighborPlaceCodes(syl))
                    }
                    for (pc in placeSet) {
                        val singles = index.skeletonSingleChars[pc] ?: continue
                        for (cand in singles) {
                            val existing = spanMap[cand.entry.text]
                            if (existing != null && existing.matchesRawChars) continue
                            if (cand.entry.text == "伐" || cand.entry.fwTag == "{va}") {
                                val hasLabiodentalA = observedSyls[i].keys.any {
                                    ASRRescorerConstants.questionParticleVaSyls.contains(it)
                                }
                                if (!hasLabiodentalA) continue
                            }
                            val isGrammarRescue = cand.entry.fwTag == "{veq}" ||
                                cand.entry.fwTag == "{va}" ||
                                cand.entry.text == "伐" ||
                                cand.entry.text == "勿" ||
                                cand.entry.text == "弗"
                            val maxSingleObsPen = if (isGrammarRescue) 3_250 else 2_200
                            val obsPen = totalSpanConfusionPenalty(
                                observed = observedSyls.subList(i, i + 1),
                                probs = positions.subList(i, i + 1),
                                targetSyllables = cand.syllables,
                                requireAnchorInvariance = false
                            ) ?: continue
                            if (obsPen > maxSingleObsPen) continue

                            val adjusted = cand.entry.copy(score = cand.entry.score + curatedAuthenticityBonus(cand.entry, 1))
                            val isRaw = rawTradCandidatesPerPos[i].contains(cand.entry.text)
                            val singleGuard = if (isRaw) 0 else if (isGrammarRescue) 900 else 3_400
                            val effPen = if (isRaw) 0 else obsPen + singleGuard
                            val prev = spanMap[adjusted.text]
                            if (prev == null || (adjusted.score - effPen) > (prev.entry.score - prev.observationPenalty)) {
                                spanMap[adjusted.text] = ASRSpanArc(i, 1, adjusted, effPen, isRaw)
                            }
                        }
                    }
                }
            }

            val rawArcs = spanMap.values.filter { it.matchesRawChars }
            val nonRawArcs = spanMap.values
                .filter { !it.matchesRawChars }
                .sortedByDescending { it.entry.score - it.observationPenalty }
                .take(12)
            arcsByStart[i][k] = rawArcs + nonRawArcs
        }
    }

    val rawPaths = runLatticeViterbiLocked(positions, arcsByStart, rawOnly = true, beamSize = 3, previousContext = previousContext)
    val latticePaths = runLatticeViterbiLocked(positions, arcsByStart, rawOnly = false, beamSize = 10, previousContext = previousContext)

    val baselinePath = rawPaths.firstOrNull() ?: run {
        val txt = positions.joinToString("") { it.rawChar }
        return listOf(ASRRescoredSegment(text = txt, rawText = txt))
    }

    return buildAlignedSegmentsLocked(
        positions = positions,
        baselinePath = baselinePath,
        latticePaths = latticePaths,
        index = index,
        opts = opts,
        previousContext = previousContext,
        autoCorrectThreshold = autoCorrectThreshold,
        blueUnderlineThreshold = blueUnderlineThreshold
    )
}

private fun NaviLexiconEngine.runLatticeViterbiLocked(
    positions: List<ASRCharSlot>,
    arcsByStart: Array<HashMap<Int, List<ASRSpanArc>>>,
    rawOnly: Boolean,
    beamSize: Int,
    previousContext: String?
): List<ASRLatticeBeamPath> {
    val lenTotal = positions.size

    val savedTransient = transientComposingContext
    transientComposingContext = previousContext
    try {
        val dp = Array(lenTotal + 1) { mutableListOf<ASRLatticeBeamPath>() }
        dp[0].add(ASRLatticeBeamPath(0, emptyList()))

        for (i in 0 until lenTotal) {
            if (dp[i].isEmpty()) continue
            for ((k, arcs) in arcsByStart[i]) {
                if (i + k > lenTotal) continue
                val candidates = if (rawOnly) arcs.filter { it.matchesRawChars } else arcs
                if (candidates.isEmpty()) continue
                val isStart = i == 0
                val isEnd = i + k == lenTotal
                val followsPauseOrEnd = isEnd || ASRRescorerConstants.pauseOrTopicParticles.contains(positions[i + k].rawChar)

                for (base in dp[i]) {
                    val prevEntry = base.arcs.lastOrNull()?.entry
                    val prevPrevEntry = if (base.arcs.size >= 2) base.arcs[base.arcs.size - 2].entry else null

                    for (arc in candidates) {
                        val rawCtxBoost = contextBonus(
                            prevPrev = prevPrevEntry,
                            prev = prevEntry,
                            curr = arc.entry,
                            spanLength = k,
                            isStart = isStart,
                            isEnd = isEnd
                        )
                        val stepScore = base.score + asrArcContribution(
                            arc = arc,
                            rawContextBonus = rawCtxBoost,
                            prev = prevEntry,
                            isEnd = isEnd,
                            followsPauseOrEnd = followsPauseOrEnd,
                            segmentPenalty = segmentPenalty
                        )
                        dp[i + k].add(
                            ASRLatticeBeamPath(
                                score = stepScore,
                                arcs = base.arcs + arc
                            )
                        )
                    }
                }

                if (dp[i + k].size > beamSize * 2) {
                    dp[i + k] = pruneBeam(dp[i + k], beamSize).toMutableList()
                }
            }
        }
        return pruneBeam(dp[lenTotal], beamSize)
    } finally {
        transientComposingContext = savedTransient
    }
}

private fun pruneBeam(paths: List<ASRLatticeBeamPath>, limit: Int): List<ASRLatticeBeamPath> {
    val sorted = paths.sortedByDescending { it.score }
    val out = ArrayList<ASRLatticeBeamPath>(limit)
    val seen = HashSet<String>()
    for (p in sorted) {
        val key = p.arcs.joinToString("|") { it.entry.text }
        if (seen.add(key)) {
            out.add(p)
            if (out.size >= limit) break
        }
    }
    return out
}

private fun asrArcContribution(
    arc: ASRSpanArc,
    rawContextBonus: Int,
    prev: NaviLexiconEngine.Entry?,
    isEnd: Boolean,
    followsPauseOrEnd: Boolean,
    segmentPenalty: Int
): Int {
    val k = arc.length
    val pureSemanticSyntaxBonus = rawContextBonus - (if (k >= 2) 5_500 * (k - 1) else 0)
    val cohesionBonus = if (k >= 2) 2_400 * (k - 1) else 0
    val slotAdj = asrSyntacticSlotAdjustment(
        prev = prev,
        curr = arc.entry,
        isEnd = isEnd,
        followsPauseOrEnd = followsPauseOrEnd
    )
    return arc.entry.score -
        segmentPenalty +
        cohesionBonus -
        arc.observationPenalty +
        pureSemanticSyntaxBonus +
        slotAdj
}

private fun asrSyntacticSlotAdjustment(
    prev: NaviLexiconEngine.Entry?,
    curr: NaviLexiconEngine.Entry,
    isEnd: Boolean,
    followsPauseOrEnd: Boolean
): Int {
    var adj = 0
    if (!isEnd && ASRRescorerConstants.clauseFinalOnly.contains(curr.text)) {
        adj -= 6_500
    }
    if (prev != null && (prev.fwTag == "{veq}" || prev.text == "勿" || prev.text == "弗")) {
        if (NaviLexiconEngine.commonPredicates.contains(curr.text) ||
            NaviLexiconEngine.transitivePredicates.contains(curr.text) ||
            NaviLexiconEngine.isComplementTakingPredicate(curr.text)
        ) {
            adj += 4_800
        }
    }
    if (prev != null && ASRRescorerConstants.asrDegreeAdverbs.contains(prev.text)) {
        if (ASRRescorerConstants.evaluativeWuPredicates.contains(curr.text) ||
            NaviLexiconEngine.isLexicalVariantTag(curr.fwTag)
        ) {
            adj += 4_200
        }
    }
    if (curr.fwTag == "{laon shian}" && followsPauseOrEnd && prev != null &&
        prev.text.codePointLen() >= 2 && !NaviLexiconEngine.isGrammaticalFunctionTag(prev.fwTag)
    ) {
        adj += if (ASRRescorerConstants.asrScopeNounsForLaonShian.contains(prev.text)) 5_600 else 3_600
    }
    if (isEnd && (curr.text == "个" || curr.text == "個") && curr.reading == "gheq") {
        adj += 1_400
    }
    return adj
}

private fun NaviLexiconEngine.evaluateArcSequenceScoreLocked(
    arcs: List<ASRSpanArc>,
    positions: List<ASRCharSlot>,
    previousContext: String?
): Int {
    val lenTotal = positions.size

    val savedTransient = transientComposingContext
    transientComposingContext = previousContext
    try {
        var score = 0
        for ((idx, arc) in arcs.withIndex()) {
            val prev = if (idx >= 1) arcs[idx - 1].entry else null
            val prevPrev = if (idx >= 2) arcs[idx - 2].entry else null
            val isStart = arc.start == 0
            val isEnd = arc.start + arc.length == lenTotal
            val followsPauseOrEnd = isEnd || ASRRescorerConstants.pauseOrTopicParticles.contains(positions[arc.start + arc.length].rawChar)
            val rawCtx = contextBonus(
                prevPrev = prevPrev,
                prev = prev,
                curr = arc.entry,
                spanLength = arc.length,
                isStart = isStart,
                isEnd = isEnd
            )
            score += asrArcContribution(
                arc = arc,
                rawContextBonus = rawCtx,
                prev = prev,
                isEnd = isEnd,
                followsPauseOrEnd = followsPauseOrEnd,
                segmentPenalty = segmentPenalty
            )
        }
        return score
    } finally {
        transientComposingContext = savedTransient
    }
}

private fun NaviLexiconEngine.buildAlignedSegmentsLocked(
    positions: List<ASRCharSlot>,
    baselinePath: ASRLatticeBeamPath,
    latticePaths: List<ASRLatticeBeamPath>,
    index: ASRConfusionIndex,
    opts: EngineOptions,
    previousContext: String?,
    autoCorrectThreshold: Int,
    blueUnderlineThreshold: Int
): List<ASRRescoredSegment> {
    val lenTotal = positions.size
    val topPath = latticePaths.firstOrNull() ?: baselinePath

    val baseBounds = HashSet<Int>().apply {
        add(0)
        add(lenTotal)
        for (a in baselinePath.arcs) { add(a.start); add(a.start + a.length) }
    }
    val topBounds = HashSet<Int>().apply {
        add(0)
        add(lenTotal)
        for (a in topPath.arcs) { add(a.start); add(a.start + a.length) }
    }
    val commonBounds = baseBounds.intersect(topBounds).sorted()
    val resultSegments = ArrayList<ASRRescoredSegment>()

    for (bIdx in 0 until commonBounds.size - 1) {
        val segStart = commonBounds[bIdx]
        val segEnd = commonBounds[bIdx + 1]
        val rawCharsStr = positions.subList(segStart, segEnd).joinToString("") { it.rawChar }

        val baseSubArcs = baselinePath.arcs.filter { it.start >= segStart && (it.start + it.length) <= segEnd }
        val topSubArcs = topPath.arcs.filter { it.start >= segStart && (it.start + it.length) <= segEnd }
        val prefixArcs = topPath.arcs.filter { (it.start + it.length) <= segStart }
        val suffixArcs = topPath.arcs.filter { it.start >= segEnd }

        val baseTrad = baseSubArcs.joinToString("") { it.entry.text }
        val topTrad = topSubArcs.joinToString("") { it.entry.text }

        val splicedBaselineScore = evaluateArcSequenceScoreLocked(
            arcs = prefixArcs + baseSubArcs + suffixArcs,
            positions = positions,
            previousContext = previousContext
        )

        val spanBestScoreByTrad = HashMap<String, AlignedSpanBest>()
        spanBestScoreByTrad[baseTrad] = AlignedSpanBest(
            score = splicedBaselineScore,
            reading = baseSubArcs.joinToString(" ") { it.entry.reading },
            fwTag = if (baseSubArcs.size == 1) baseSubArcs[0].entry.fwTag else null,
            arcs = baseSubArcs
        )

        for (path in latticePaths) {
            val sub = path.arcs.filter { it.start >= segStart && (it.start + it.length) <= segEnd }
            val covered = sub.sumOf { it.length }
            if (covered != (segEnd - segStart) || sub.firstOrNull()?.start != segStart) continue
            val tText = sub.joinToString("") { it.entry.text }
            val tRead = sub.joinToString(" ") { it.entry.reading }
            val tTag = if (sub.size == 1) sub[0].entry.fwTag else null
            val splicedScore = if (tText == topTrad) {
                topPath.score
            } else {
                evaluateArcSequenceScoreLocked(prefixArcs + sub + suffixArcs, positions, previousContext)
            }
            val prev = spanBestScoreByTrad[tText]
            if (prev == null || splicedScore > prev.score) {
                spanBestScoreByTrad[tText] = AlignedSpanBest(splicedScore, tRead, tTag, sub)
            }
        }

        val baseScoreForSpan = splicedBaselineScore
        val topScoreForSpan = spanBestScoreByTrad[topTrad]?.score ?: topPath.score
        val localGain = if (topTrad != baseTrad) topScoreForSpan - baseScoreForSpan else 0

        val formattedRaw = formatRescoredOutputLocked(baseTrad, rawCharsStr, preserveRawChoice = true, opts = opts)
        val formattedTop = formatArcSequenceLocked(spanBestScoreByTrad[topTrad]?.arcs ?: topSubArcs, topTrad, opts)

        val chosenText: String
        val chosenReading: String?
        val chosenTag: String?
        var autoCorrected = false
        val alternatives = ArrayList<ASRSegmentAlternative>()
        val seenDisplay = HashSet<String>()

        if (formattedTop != formattedRaw && localGain >= autoCorrectThreshold) {
            chosenText = formattedTop
            chosenReading = spanBestScoreByTrad[topTrad]?.reading
            chosenTag = spanBestScoreByTrad[topTrad]?.fwTag
            autoCorrected = true
            seenDisplay.add(chosenText)
            alternatives.add(
                ASRSegmentAlternative(
                    text = formattedRaw,
                    source = "asr_raw",
                    scoreDelta = -localGain,
                    reading = spanBestScoreByTrad[baseTrad]?.reading
                )
            )
            seenDisplay.add(formattedRaw)
        } else {
            chosenText = formattedRaw
            chosenReading = spanBestScoreByTrad[baseTrad]?.reading
            chosenTag = spanBestScoreByTrad[baseTrad]?.fwTag
            seenDisplay.add(chosenText)

            val sortedContenders = spanBestScoreByTrad.entries
                .filter { it.key != baseTrad && (it.value.score - baseScoreForSpan) >= blueUnderlineThreshold }
                .sortedByDescending { it.value.score }
            for ((candTrad, info) in sortedContenders.take(3)) {
                val disp = formatArcSequenceLocked(info.arcs, candTrad, opts)
                if (seenDisplay.add(disp)) {
                    alternatives.add(
                        ASRSegmentAlternative(
                            text = disp,
                            source = "navi_context",
                            scoreDelta = info.score - baseScoreForSpan,
                            reading = info.reading
                        )
                    )
                }
            }
        }

        if (chosenTag != null && (chosenTag.startsWith("[") || chosenTag.startsWith("{"))) {
            val variants = index.lexicalVariantsByTag[chosenTag]
            if (variants != null && variants.size >= 2) {
                for (vTrad in variants) {
                    val disp = if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(vTrad) else vTrad
                    if (seenDisplay.add(disp)) {
                        alternatives.add(
                            ASRSegmentAlternative(
                                text = disp,
                                source = "wu_variant",
                                scoreDelta = 0,
                                reading = chosenReading
                            )
                        )
                    }
                }
            }
        }

        val activeBaseTrad = if (autoCorrected) topTrad else baseTrad
        appendHesitatedSlotAlternativesLocked(
            baseTrad = activeBaseTrad,
            segStart = segStart,
            segEnd = segEnd,
            positions = positions,
            index = index,
            opts = opts,
            seenDisplay = seenDisplay,
            alternatives = alternatives
        )

        val isUncertain = autoCorrected || alternatives.isNotEmpty()
        if (!isUncertain && baseSubArcs.size > 1) {
            for (subArc in baseSubArcs) {
                val subStart = subArc.start
                val subEnd = subArc.start + subArc.length
                val subRaw = positions.subList(subStart, subEnd).joinToString("") { it.rawChar }
                val subDisp = formatRescoredOutputLocked(subArc.entry.text, subRaw, preserveRawChoice = true, opts = opts)
                val subAlts = ArrayList<ASRSegmentAlternative>()
                val subSeen = hashSetOf(subDisp)
                val subTag = subArc.entry.fwTag
                if (subTag != null && (subTag.startsWith("[") || subTag.startsWith("{"))) {
                    val subVariants = index.lexicalVariantsByTag[subTag]
                    if (subVariants != null && subVariants.size >= 2) {
                        for (vTrad in subVariants) {
                            val vDisp = if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(vTrad) else vTrad
                            if (subSeen.add(vDisp)) {
                                subAlts.add(ASRSegmentAlternative(vDisp, "wu_variant", 0, subArc.entry.reading))
                            }
                        }
                    }
                }
                appendHesitatedSlotAlternativesLocked(
                    baseTrad = subArc.entry.text,
                    segStart = subStart,
                    segEnd = subEnd,
                    positions = positions,
                    index = index,
                    opts = opts,
                    seenDisplay = subSeen,
                    alternatives = subAlts
                )
                resultSegments.add(
                    ASRRescoredSegment(
                        text = subDisp,
                        rawText = subRaw,
                        reading = subArc.entry.reading,
                        isPunctuation = false,
                        uncertain = subAlts.isNotEmpty(),
                        autoCorrected = false,
                        scoreGain = 0,
                        alternatives = subAlts.take(4)
                    )
                )
            }
        } else {
            resultSegments.add(
                ASRRescoredSegment(
                    text = chosenText,
                    rawText = rawCharsStr,
                    reading = chosenReading,
                    isPunctuation = false,
                    uncertain = isUncertain,
                    autoCorrected = autoCorrected,
                    scoreGain = localGain,
                    alternatives = alternatives.take(4)
                )
            )
        }
    }
    return resultSegments
}

private fun NaviLexiconEngine.appendHesitatedSlotAlternativesLocked(
    baseTrad: String,
    segStart: Int,
    segEnd: Int,
    positions: List<ASRCharSlot>,
    index: ASRConfusionIndex,
    opts: EngineOptions,
    seenDisplay: MutableSet<String>,
    alternatives: MutableList<ASRSegmentAlternative>
) {
    val baseChars = baseTrad.toCodePointStrings()
    val spanLen = segEnd - segStart
    if (baseChars.size != spanLen || spanLen < 1) return

    for (offset in 0 until spanLen) {
        val slot = positions[segStart + offset]
        if (slot.prob >= 0.72 || slot.altChars.isEmpty()) continue
        for ((altCh, priorPen) in slot.altChars) {
            for (candTradCh in index.candidateTradChars(altCh)) {
                val mutated = baseChars.toMutableList()
                mutated[offset] = candTradCh
                val mutatedTrad = mutated.joinToString("")
                if (spanLen >= 2) {
                    val exact = index.lookupExactWord(mutatedTrad, db) ?: continue
                    val disp = if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(exact.entry.text) else exact.entry.text
                    if (seenDisplay.add(disp)) {
                        alternatives.add(ASRSegmentAlternative(disp, "asr_top", -priorPen, exact.entry.reading))
                    }
                } else {
                    val topReading = index.charReadings[candTradCh]?.firstOrNull()
                    if (topReading != null && topReading.score >= 7_600) {
                        val disp = if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(mutatedTrad) else mutatedTrad
                        if (seenDisplay.add(disp)) {
                            alternatives.add(ASRSegmentAlternative(disp, "asr_top", -priorPen, topReading.syllable))
                        }
                    }
                }
            }
        }
    }
}

private fun NaviLexiconEngine.formatRescoredOutputLocked(
    tradText: String,
    rawFallback: String,
    preserveRawChoice: Boolean,
    opts: EngineOptions
): String {
    if (preserveRawChoice) {
        return if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(rawFallback) else tradText
    }
    val ortho = resolvePreferredFunctionWords(tradText, opts)
    return if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(ortho) else ortho
}

private fun NaviLexiconEngine.rescoreMandarinPassLocked(
    units: List<ASRObservedUnit>,
    index: ASRConfusionIndex,
    opts: EngineOptions
): List<ASRRescoredSegment> {
    fun formatScript(s: String): String = if (opts.script == ScriptOutput.SIMPLIFIED) {
        converter.toSimplified(s)
    } else {
        index.toTraditionalBasic(s)
    }

    val out = ArrayList<ASRRescoredSegment>(units.size)
    for (u in units) {
        if (u.text.isEmpty()) continue
        val cps = u.text.toCodePointStrings()
        val isPunct = cps.all { ASRRescorerConstants.punctuationSet.contains(it) }
        val disp = if (isPunct) u.text else formatScript(u.text)
        if (isPunct) {
            out.add(ASRRescoredSegment(text = disp, rawText = u.text, isPunctuation = true))
            continue
        }
        val alts = ArrayList<ASRSegmentAlternative>(3)
        val seen = hashSetOf(disp)
        val p0 = max(0.01, u.prob)
        for (a in u.alternatives) {
            if (a.text.isEmpty()) continue
            if (p0 >= 0.72 || (a.prob / p0) < 0.28) continue
            val aDisp = formatScript(a.text)
            val aCps = aDisp.toCodePointStrings()
            if (aCps.all { ASRRescorerConstants.punctuationSet.contains(it) }) continue
            if (seen.add(aDisp)) {
                alts.add(
                    ASRSegmentAlternative(
                        text = aDisp,
                        source = "asr_top",
                        scoreDelta = (1_000.0 * ln(max(0.01, a.prob / p0))).roundToInt()
                    )
                )
                if (alts.size >= 3) break
            }
        }
        out.add(
            ASRRescoredSegment(
                text = disp,
                rawText = u.text,
                isPunctuation = false,
                uncertain = alts.isNotEmpty(),
                autoCorrected = false,
                scoreGain = 0,
                alternatives = alts
            )
        )
    }
    return out
}

private fun NaviLexiconEngine.formatArcSequenceLocked(
    arcs: List<ASRSpanArc>,
    fallbackTrad: String,
    opts: EngineOptions
): String {
    if (arcs.isEmpty()) {
        return formatRescoredOutputLocked(fallbackTrad, fallbackTrad, preserveRawChoice = false, opts = opts)
    }
    return arcs.joinToString("") { arc ->
        formatRescoredOutputLocked(arc.entry.text, arc.entry.text, preserveRawChoice = false, opts = opts)
    }
}

private fun preservesProtectedWuChars(
    entryText: String,
    positionsSlice: List<ASRCharSlot>,
    rawTradsSlice: List<Set<String>>
): Boolean {
    val targetChars = entryText.toCodePointStrings()
    if (targetChars.size != positionsSlice.size) return false
    for (offset in targetChars.indices) {
        val rawCh = positionsSlice[offset].rawChar
        if (ASRRescorerConstants.protectedWuRawChars.contains(rawCh)) {
            if (!rawTradsSlice[offset].contains(targetChars[offset])) {
                return false
            }
        }
    }
    return true
}

private fun curatedAuthenticityBonus(entry: NaviLexiconEngine.Entry, length: Int): Int = when (entry.source) {
    "extra", "manual", "fw", "zaonhe", "suwu" -> 1_000 * length
    else -> 0
}

private fun matchesRawSpan(entryText: String, rawTrads: List<Set<String>>): Boolean {
    val chars = entryText.toCodePointStrings()
    if (chars.size != rawTrads.size) return false
    for (offset in chars.indices) {
        if (!rawTrads[offset].contains(chars[offset])) return false
    }
    return true
}

private fun enumerateTradCombinations(sets: List<Set<String>>, limit: Int): List<String> {
    var results = listOf("")
    for (s in sets) {
        val next = ArrayList<String>()
        for (prefix in results) {
            for (ch in s.take(3)) {
                next.add(prefix + ch)
                if (next.size >= limit) break
            }
            if (next.size >= limit) break
        }
        results = next
    }
    return results
}

private fun enumeratePlaceSkeletons(slice: List<Map<String, ObservedSylInfo>>): Set<String> {
    var prefixes = listOf("")
    for (posMap in slice) {
        val chars = LinkedHashSet<String>()
        val topSyls = posMap.entries.sortedBy { it.value.pen }.take(4)
        for ((syl, _) in topSyls) {
            chars.addAll(ASRPhoneticConfusion.neighborPlaceCodes(syl))
        }
        val next = ArrayList<String>()
        for (p in prefixes) {
            for (c in chars) {
                next.add(p + c)
                if (next.size >= 24) break
            }
            if (next.size >= 24) break
        }
        prefixes = next
    }
    return prefixes.toSet()
}

private fun totalSpanConfusionPenalty(
    observed: List<Map<String, ObservedSylInfo>>,
    probs: List<ASRCharSlot>,
    targetSyllables: List<String>,
    requireAnchorInvariance: Boolean
): Int? {
    val k = targetSyllables.size
    if (observed.size != k) return null
    var total = 0
    var anchorCount = 0
    var mutatedPositions = 0

    for (offset in targetSyllables.indices) {
        val dstSyl = targetSyllables[offset]
        val posMap = observed[offset]
        val slotProb = probs[offset].prob
        var bestPosPen: Int? = null
        var bestIsAnchor = false

        for ((srcSyl, info) in posMap) {
            val phonPen = ASRPhoneticConfusion.syllablePenalty(srcSyl, dstSyl) ?: continue
            val confAnchor = if (phonPen > 0 && info.pen == 0 && slotProb >= 0.88) 450 else 0
            val combined = info.pen + phonPen + confAnchor
            val isAnchor = info.isPrimaryTop1 && phonPen <= 250
            if (bestPosPen == null || combined < bestPosPen || (combined == bestPosPen && isAnchor && !bestIsAnchor)) {
                bestPosPen = combined
                bestIsAnchor = isAnchor
            }
        }
        val matchedPen = bestPosPen ?: return null
        total += matchedPen
        if (bestIsAnchor) {
            anchorCount += 1
        } else {
            mutatedPositions += 1
        }
    }

    if (requireAnchorInvariance && k >= 2) {
        if (mutatedPositions > 1 || anchorCount < k - 1) return null
    }
    return total
}
