package org.noadiah.navi.open.core

import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 九鍵（T9）專用 SQLite 唯讀連線與字典索引（延遲於首次進入九鍵模式時載入，收起鍵盤時自動釋放頁快取）。 */
internal class T9DatabaseState(file: File) {
    val db: SQLiteDatabase = SQLiteDatabase.openReadOnly(file)
    val syllableVocab: List<String>
    val pinyinVocab: List<String>
    val fwTagById: Map<Int, String>
    val domainById: Map<Int, String>

    init {
        var maxSylId = -1
        val rawSyls = ArrayList<Pair<Int, String>>(520)
        db.query("SELECT id, text FROM t9_syllable") { row ->
            val id = row.int(0)
            if (id > maxSylId) maxSylId = id
            rawSyls.add(id to row.string(1))
        }
        val vocab = MutableList(max(0, maxSylId + 1)) { "" }
        for ((id, text) in rawSyls) {
            if (id in vocab.indices) vocab[id] = text
        }

        var maxPyId = -1
        val rawPys = ArrayList<Pair<Int, String>>(420)
        try {
            db.query("SELECT id, text FROM t9_py_syllable") { row ->
                val id = row.int(0)
                if (id > maxPyId) maxPyId = id
                rawPys.add(id to row.string(1))
            }
        } catch (_: Throwable) {}
        val pyVocab = MutableList(max(0, maxPyId + 1)) { "" }
        for ((id, text) in rawPys) {
            if (id in pyVocab.indices) pyVocab[id] = text
        }

        val fwMap = HashMap<Int, String>()
        db.query("SELECT id, tag FROM t9_fw_tag") { row ->
            fwMap[row.int(0)] = row.string(1)
        }

        val domMap = HashMap<Int, String>()
        db.query("SELECT id, name FROM t9_domain") { row ->
            domMap[row.int(0)] = row.string(1)
        }

        syllableVocab = vocab
        pinyinVocab = pyVocab
        fwTagById = fwMap
        domainById = domMap
    }
}

/** 依當前引擎音系設定（學堂／協會／錢拼、分尖團、口音、入聲韻尾、簡打）預計算的九鍵映射索引。 */
internal data class T9PhonologyIndex(
    val scheme: RomanizationScheme = RomanizationScheme.WUGNIU,
    val toneKeyEnabled: Boolean = false,
    val digitsToInputSyllables: Map<String, List<String>> = emptyMap(),
    val digitsToDbSyllables: Map<String, Set<String>> = emptyMap(),
    val digitsToCoarseT9: Map<String, List<String>> = emptyMap(),
    val initialDigitsToInitials: Map<String, List<String>> = emptyMap(),
    val prefixDigitsToDbSyllables: Map<String, Set<String>> = emptyMap(),
    val prefixDigitsToBestDisplay: Map<String, String> = emptyMap(),
    val digitsTopSingleScore: Map<String, Int> = emptyMap()
) {
    companion object {
        val empty = T9PhonologyIndex()
    }
}

private val t9YinpingNasalAliasSet: Set<String> =
    Wugniu.yinpingNasalAliases.mapTo(HashSet()) { it.second }

internal fun buildT9PhonologyIndex(
    options: EngineOptions,
    acceptableInputsCache: Map<String, Set<String>>,
    initialToDbSyllables: Map<String, Set<String>>,
    initials: Set<String>,
    dbSyllableTopScore: Map<String, Int>
): T9PhonologyIndex {
    val scheme = options.scheme
    val shorthand = options.usesAffricateShorthand

    val labialAliasPairs = HashSet<String>()
    if (options.accent.labialVW) {
        val plainAccent = options.accent.copy(labialVW = false)
        for ((dbSyl, accepted) in acceptableInputsCache) {
            var base = Wugniu.acceptableInputs(
                entrySyllable = dbSyl,
                distinguishesTsiedoe = options.distinguishesTsiedoe,
                accent = plainAccent,
                scheme = scheme,
                checkedToneCoda = options.checkedToneCoda,
                nasalMedialShorthand = options.usesNasalMedialShorthand,
                palatalNasalShorthand = options.usesPalatalNasalShorthand,
                allowsSonorantDevoiced = false
            )
            if (shorthand) base = Wugniu.applyAffricateShorthand(base)
            for (alias in accepted - base) {
                if (!Wugniu.isNonStandaloneSonorantDevoiced(alias, scheme)) {
                    labialAliasPairs.add("$dbSyl|$alias")
                }
            }
        }
    }

    val inputSylScore = HashMap<String, Int>()
    val dToInSet = HashMap<String, MutableSet<String>>()
    val dToDb = HashMap<String, MutableSet<String>>()
    val pfxToDb = HashMap<String, MutableSet<String>>()
    val pfxBest = HashMap<String, Pair<String, Int>>()

    for ((dbSyl, accepted) in acceptableInputsCache) {
        val dbScore = dbSyllableTopScore[dbSyl] ?: 1000
        for (acc in accepted) {
            if (Wugniu.isNonStandaloneSonorantDevoiced(acc, scheme)) {
                continue
            }
            if (Wugniu.isDisallowedSyllable(
                    syllable = acc,
                    distinguishesTsiedoe = options.distinguishesTsiedoe,
                    accent = options.accent,
                    affricateShorthand = shorthand,
                    scheme = scheme,
                    toneKeyEnabled = options.toneKeyEnabled
                )
            ) {
                continue
            }
            val digits = Wugniu.toT9Digits(acc)
            if (digits.isEmpty()) continue
            val adjScore = if (t9YinpingNasalAliasSet.contains(acc)) max(200, dbScore - 8_000) else dbScore
            if (adjScore > (inputSylScore[acc] ?: Int.MIN_VALUE)) {
                inputSylScore[acc] = adjScore
            }
            dToInSet.getOrPut(digits) { HashSet() }.add(acc)
            dToDb.getOrPut(digits) { HashSet() }.add(dbSyl)

            val isLabialAlias = labialAliasPairs.contains("$dbSyl|$acc")
            val maxPfx = min(digits.length, 5)
            for (len in 1..maxPfx) {
                if (len == 1 && isLabialAlias) continue
                val pfx = digits.substring(0, len)
                pfxToDb.getOrPut(pfx) { HashSet() }.add(dbSyl)
                if (len <= acc.length) {
                    val subAcc = acc.substring(0, len)
                    val cur = pfxBest[pfx]
                    if (cur == null || adjScore > cur.second || (adjScore == cur.second && subAcc < cur.first)) {
                        pfxBest[pfx] = subAcc to adjScore
                    }
                }
            }
        }
    }

    val dToInSorted = HashMap<String, List<String>>(dToInSet.size * 2)
    val dTopScore = HashMap<String, Int>(dToInSet.size * 2)
    for ((digits, sylSet) in dToInSet) {
        val sorted = sylSet.sortedWith { lhs, rhs ->
            val sl = inputSylScore[lhs] ?: 0
            val sr = inputSylScore[rhs] ?: 0
            if (sl != sr) sr.compareTo(sl) else lhs.compareTo(rhs)
        }
        dToInSorted[digits] = sorted
        dTopScore[digits] = sorted.firstOrNull()?.let { inputSylScore[it] } ?: 0
    }

    val dToCoarse = HashMap<String, List<String>>(dToDb.size * 2)
    for ((digits, dbSet) in dToDb) {
        val coarse = dbSet.mapTo(HashSet()) { Wugniu.toT9Digits(Wugniu.fuzzySyllable(it)) }
            .filter { it.isNotEmpty() }
            .sorted()
        dToCoarse[digits] = coarse
    }

    val initDigitsMap = HashMap<String, MutableList<Pair<String, Int>>>()
    for (ini in initials) {
        val d = Wugniu.toT9Digits(ini)
        if (d.isEmpty()) continue
        val dbSet = initialToDbSyllables[ini] ?: emptySet()
        val bestSc = dbSet.mapNotNull { dbSyllableTopScore[it] }.maxOrNull() ?: 500
        initDigitsMap.getOrPut(d) { ArrayList() }.add(ini to bestSc)
        pfxToDb.getOrPut(d) { HashSet() }.addAll(dbSet)
        if (!pfxBest.containsKey(d)) {
            pfxBest[d] = ini to bestSc
        }
    }
    val initSorted = HashMap<String, List<String>>(initDigitsMap.size * 2)
    for ((d, pairs) in initDigitsMap) {
        initSorted[d] = pairs.sortedWith { a, b ->
            if (a.second != b.second) b.second.compareTo(a.second) else a.first.compareTo(b.first)
        }.map { it.first }
    }

    val bestDisplay = HashMap<String, String>(pfxBest.size * 2)
    for ((pfx, pair) in pfxBest) {
        bestDisplay[pfx] = pair.first
    }
    for ((digits, list) in dToInSorted) {
        val first = list.firstOrNull { !t9YinpingNasalAliasSet.contains(it) } ?: list.firstOrNull()
        if (first != null) {
            bestDisplay[digits] = first
        }
    }

    return T9PhonologyIndex(
        scheme = scheme,
        toneKeyEnabled = options.toneKeyEnabled,
        digitsToInputSyllables = dToInSorted,
        digitsToDbSyllables = dToDb,
        digitsToCoarseT9 = dToCoarse,
        initialDigitsToInitials = initSorted,
        prefixDigitsToDbSyllables = pfxToDb,
        prefixDigitsToBestDisplay = bestDisplay,
        digitsTopSingleScore = dTopScore
    )
}

internal fun buildMandarinT9PhonologyIndex(
    pinyinSyllables: Set<String>,
    initials: Set<String>,
    syllableTopScore: Map<String, Int>
): Triple<T9PhonologyIndex, Map<String, Set<String>>, Map<String, Set<String>>> {
    val dToInSet = HashMap<String, MutableSet<String>>()
    val dToDb = HashMap<String, MutableSet<String>>()
    val pfxToDb = HashMap<String, MutableSet<String>>()
    val pfxBest = HashMap<String, Pair<String, Int>>()
    val inToSyls = HashMap<String, MutableSet<String>>()
    val initToSyls = HashMap<String, MutableSet<String>>()

    for (py in pinyinSyllables) {
        val digits = Wugniu.toT9Digits(py)
        if (digits.isEmpty()) continue
        val sc = syllableTopScore[py] ?: 4_000
        inToSyls.getOrPut(py) { HashSet() }.add(py)
        dToInSet.getOrPut(digits) { HashSet() }.add(py)
        dToDb.getOrPut(digits) { HashSet() }.add(py)

        for (ini in initials) {
            if (py.startsWith(ini)) {
                initToSyls.getOrPut(ini) { HashSet() }.add(py)
            }
        }

        val maxPfx = min(digits.length, 5)
        for (len in 1..maxPfx) {
            val pfx = digits.substring(0, len)
            pfxToDb.getOrPut(pfx) { HashSet() }.add(py)
            if (len <= py.length) {
                val subPy = py.substring(0, len)
                val cur = pfxBest[pfx]
                if (cur == null || sc > cur.second || (sc == cur.second && subPy < cur.first)) {
                    pfxBest[pfx] = subPy to sc
                }
            }
        }
    }

    val dToInSorted = HashMap<String, List<String>>(dToInSet.size * 2)
    val dTopScore = HashMap<String, Int>(dToInSet.size * 2)
    for ((digits, sylSet) in dToInSet) {
        val sorted = sylSet.sortedWith { lhs, rhs ->
            val sl = syllableTopScore[lhs] ?: 0
            val sr = syllableTopScore[rhs] ?: 0
            if (sl != sr) sr.compareTo(sl) else lhs.compareTo(rhs)
        }
        dToInSorted[digits] = sorted
        dTopScore[digits] = sorted.firstOrNull()?.let { syllableTopScore[it] } ?: 0
    }

    val dToCoarse = HashMap<String, List<String>>(dToDb.size * 2)
    for (digits in dToDb.keys) {
        dToCoarse[digits] = listOf(digits)
    }

    val initDigitsMap = HashMap<String, MutableList<Pair<String, Int>>>()
    for (ini in initials) {
        val d = Wugniu.toT9Digits(ini)
        if (d.isEmpty()) continue
        val sylSet = initToSyls[ini] ?: emptySet()
        val bestSc = sylSet.mapNotNull { syllableTopScore[it] }.maxOrNull() ?: 1_000
        initDigitsMap.getOrPut(d) { ArrayList() }.add(ini to bestSc)
        pfxToDb.getOrPut(d) { HashSet() }.addAll(sylSet)
        if (!pfxBest.containsKey(d)) {
            pfxBest[d] = ini to bestSc
        }
    }
    val initSorted = HashMap<String, List<String>>(initDigitsMap.size * 2)
    for ((d, pairs) in initDigitsMap) {
        initSorted[d] = pairs.sortedWith { a, b ->
            if (a.second != b.second) b.second.compareTo(a.second) else a.first.compareTo(b.first)
        }.map { it.first }
    }

    val bestDisplay = HashMap<String, String>(pfxBest.size * 2)
    for ((pfx, pair) in pfxBest) {
        bestDisplay[pfx] = pair.first
    }
    for ((digits, list) in dToInSorted) {
        list.firstOrNull()?.let { bestDisplay[digits] = it }
    }

    val idx = T9PhonologyIndex(
        scheme = RomanizationScheme.WUGNIU,
        toneKeyEnabled = false,
        digitsToInputSyllables = dToInSorted,
        digitsToDbSyllables = dToDb,
        digitsToCoarseT9 = dToCoarse,
        initialDigitsToInitials = initSorted,
        prefixDigitsToDbSyllables = pfxToDb,
        prefixDigitsToBestDisplay = bestDisplay,
        digitsTopSingleScore = dTopScore
    )
    return Triple(idx, inToSyls, initToSyls)
}

internal data class T9InputUnit(
    val kind: Kind,
    val rawEnd: Int,
    val forcedAfter: Boolean,
    val tone1After: Boolean,
    val aposCountAfter: Int
) {
    sealed class Kind {
        data class Alpha(val word: String) : Kind()
        data class Digit(val ch: Char) : Kind()
    }
}

internal class T9ParsedInput(input: String, syllabifier: Syllabifier) {
    val raw: CharArray = input.lowercase().toCharArray()
    val units: List<T9InputUnit>
    val firstDigitChunk: List<Char>
    val hasAnyDigits: Boolean
    val hasTrailingApostrophe: Boolean
    val isPureDigitsWithoutTone: Boolean

    private data class RawChunk(
        val isDigit: Boolean,
        val chars: List<Char>,
        val rawEndPerChar: IntArray,
        val aposCount: Int,
        val hasTone1: Boolean
    )

    init {
        val rawChunks = ArrayList<RawChunk>()
        var i = 0
        while (i < raw.size) {
            val c = raw[i]
            if (c in '2'..'9') {
                val digits = ArrayList<Char>()
                val ends = ArrayList<Int>()
                while (i < raw.size && raw[i] in '2'..'9') {
                    digits.add(raw[i])
                    i += 1
                    ends.add(i)
                }
                var hasTone = false
                var aposCount = 0
                while (i < raw.size && (raw[i] == '´' || raw[i] == '\'')) {
                    if (raw[i] == '´') hasTone = true
                    if (raw[i] == '\'') aposCount += 1
                    i += 1
                }
                if (ends.isNotEmpty()) ends[ends.lastIndex] = i
                rawChunks.add(RawChunk(true, digits, ends.toIntArray(), aposCount, hasTone))
            } else if (c in 'a'..'z') {
                val letters = ArrayList<Char>()
                val ends = ArrayList<Int>()
                while (i < raw.size && raw[i] in 'a'..'z') {
                    letters.add(raw[i])
                    i += 1
                    ends.add(i)
                }
                var hasTone = false
                var aposCount = 0
                while (i < raw.size && (raw[i] == '´' || raw[i] == '\'')) {
                    if (raw[i] == '´') hasTone = true
                    if (raw[i] == '\'') aposCount += 1
                    i += 1
                }
                if (ends.isNotEmpty()) ends[ends.lastIndex] = i
                rawChunks.add(RawChunk(false, letters, ends.toIntArray(), aposCount, hasTone))
            } else {
                i += 1
            }
        }

        val builtUnits = ArrayList<T9InputUnit>()
        var firstDigits: List<Char> = emptyList()
        var seenDigits = false
        var seenAlpha = false
        var seenTone = false
        var seenInternalApos = false

        for ((chunkIdx, chunk) in rawChunks.withIndex()) {
            val isLastChunk = chunkIdx == rawChunks.lastIndex
            val hasApos = chunk.aposCount > 0
            if (chunk.hasTone1) seenTone = true
            if (hasApos) seenInternalApos = true

            if (chunk.isDigit) {
                seenDigits = true
                if (firstDigits.isEmpty()) firstDigits = chunk.chars
                for (dIdx in chunk.chars.indices) {
                    val isChunkTail = dIdx == chunk.chars.lastIndex
                    val forced = isChunkTail && (hasApos || chunk.hasTone1 || !isLastChunk)
                    val tone = isChunkTail && chunk.hasTone1
                    builtUnits.add(
                        T9InputUnit(
                            kind = T9InputUnit.Kind.Digit(chunk.chars[dIdx]),
                            rawEnd = chunk.rawEndPerChar[dIdx],
                            forcedAfter = forced,
                            tone1After = tone,
                            aposCountAfter = if (isChunkTail) chunk.aposCount else 0
                        )
                    )
                }
            } else {
                seenAlpha = true
                val seg = syllabifier.segment(chunk.chars)
                if (seg.tokens.size <= 1) {
                    val word = chunk.chars.joinToString("")
                    val forced = hasApos || chunk.hasTone1 || !isLastChunk
                    builtUnits.add(
                        T9InputUnit(
                            kind = T9InputUnit.Kind.Alpha(word),
                            rawEnd = chunk.rawEndPerChar.lastOrNull() ?: raw.size,
                            forcedAfter = forced,
                            tone1After = chunk.hasTone1,
                            aposCountAfter = chunk.aposCount
                        )
                    )
                } else {
                    for ((tIdx, tok) in seg.tokens.withIndex()) {
                        val isTokTail = tIdx == seg.tokens.lastIndex
                        val endCharIdx = min(chunk.rawEndPerChar.size - 1, max(0, tok.end - 1))
                        val rawEnd = if (isTokTail) {
                            chunk.rawEndPerChar.lastOrNull() ?: raw.size
                        } else {
                            chunk.rawEndPerChar[endCharIdx]
                        }
                        builtUnits.add(
                            T9InputUnit(
                                kind = T9InputUnit.Kind.Alpha(tok.text),
                                rawEnd = rawEnd,
                                forcedAfter = isTokTail && (hasApos || chunk.hasTone1 || !isLastChunk),
                                tone1After = isTokTail && chunk.hasTone1,
                                aposCountAfter = if (isTokTail) chunk.aposCount else 0
                            )
                        )
                    }
                }
            }
        }

        units = builtUnits
        firstDigitChunk = firstDigits
        hasAnyDigits = seenDigits
        hasTrailingApostrophe = raw.lastOrNull() == '\''
        isPureDigitsWithoutTone = seenDigits && !seenAlpha && !seenTone && !seenInternalApos
    }

    val rawString: String get() = String(raw)

    fun rawPrefix(upToUnit: Int): String {
        if (upToUnit <= 0) return ""
        if (upToUnit >= units.size) return String(raw)
        val cut = min(raw.size, units[upToUnit - 1].rawEnd)
        return String(raw, 0, cut)
    }
}

internal fun fastT9PreeditDisplay(
    input: String,
    syllabifier: Syllabifier,
    t9Index: T9PhonologyIndex
): String {
    val parsed = T9ParsedInput(input, syllabifier)
    val uCount = parsed.units.size
    if (uCount <= 0) return ""

    val pieces = ArrayList<Pair<String, Int>>(uCount)
    var idx = 0
    while (idx < uCount) {
        when (val kind = parsed.units[idx].kind) {
            is T9InputUnit.Kind.Alpha -> {
                var disp = kind.word
                if (parsed.units[idx].tone1After) {
                    disp = Wugniu.applyAcuteAccent(disp, t9Index.scheme)
                }
                val extraApos = max(0, parsed.units[idx].aposCountAfter - 1)
                pieces.add(disp to extraApos)
                idx += 1
            }
            is T9InputUnit.Kind.Digit -> {
                var end = idx
                val digits = ArrayList<Char>()
                while (end < uCount) {
                    val dKind = parsed.units[end].kind as? T9InputUnit.Kind.Digit ?: break
                    digits.add(dKind.ch)
                    val stop = parsed.units[end].forcedAfter
                    end += 1
                    if (stop) break
                }
                val segPieces = segmentDigitsFast(digits, t9Index)
                for ((pIdx, sp) in segPieces.withIndex()) {
                    val isLast = pIdx == segPieces.lastIndex
                    var disp = sp
                    val lastUnit = parsed.units[end - 1]
                    if (isLast && lastUnit.tone1After) {
                        disp = Wugniu.applyAcuteAccent(disp, t9Index.scheme)
                    }
                    val aposCnt = if (isLast) lastUnit.aposCountAfter else 0
                    pieces.add(disp to aposCnt)
                }
                idx = end
            }
        }
    }

    val out = StringBuilder(input.length + 4)
    for ((pIdx, item) in pieces.withIndex()) {
        if (pIdx > 0) {
            val prevCnt = pieces[pIdx - 1].second
            if (prevCnt > 0) {
                repeat(prevCnt) { out.append('\'') }
            } else {
                out.append(' ')
            }
        }
        out.append(item.first)
    }
    pieces.lastOrNull()?.second?.takeIf { it > 0 }?.let { lastCnt ->
        repeat(lastCnt) { out.append('\'') }
    }
    return out.toString()
}

private fun segmentDigitsFast(digits: List<Char>, t9Index: T9PhonologyIndex): List<String> {
    val n = digits.size
    if (n <= 0) return emptyList()
    val inf = Int.MAX_VALUE / 4
    val bestCost = IntArray(n + 1) { inf }
    val backPrev = IntArray(n + 1) { -1 }
    val backText = arrayOfNulls<String>(n + 1)
    bestCost[0] = 0

    for (i in 0 until n) {
        if (bestCost[i] >= Int.MAX_VALUE / 8) continue
        val maxLen = min(6, n - i)
        for (len in maxLen downTo 1) {
            val sub = digits.subList(i, i + len).joinToString("")
            val syls = t9Index.digitsToInputSyllables[sub]
            val top = syls?.firstOrNull { !t9YinpingNasalAliasSet.contains(it) } ?: syls?.firstOrNull()
            if (top != null) {
                val step = if (len == 1 && n > 1) 14 else 10
                val cand = bestCost[i] + step
                if (cand < bestCost[i + len]) {
                    bestCost[i + len] = cand
                    backPrev[i + len] = i
                    backText[i + len] = top
                }
            } else if (i + len == n) {
                val pfxDisp = t9Index.prefixDigitsToBestDisplay[sub]
                if (pfxDisp != null) {
                    val cand = bestCost[i] + 16
                    if (cand < bestCost[n]) {
                        bestCost[n] = cand
                        backPrev[n] = i
                        backText[n] = pfxDisp
                    }
                }
            }
        }
        if (bestCost[i + 1] >= Int.MAX_VALUE / 8) {
            val dStr = digits[i].toString()
            val fallback = t9Index.prefixDigitsToBestDisplay[dStr]
                ?: Wugniu.t9Letters(digits[i]).firstOrNull()
                ?: dStr
            bestCost[i + 1] = bestCost[i] + 22
            backPrev[i + 1] = i
            backText[i + 1] = fallback
        }
    }

    val result = ArrayList<String>()
    var cur = n
    while (cur > 0) {
        val txt = backText[cur] ?: break
        result.add(txt)
        cur = backPrev[cur]
    }
    result.reverse()
    return result
}

// MARK: - T9 Database Lifecycle & Lookup on NaviLexiconEngine

internal fun NaviLexiconEngine.ensureT9DatabaseLocked(): T9DatabaseState? {
    t9State?.let { return it }
    val file = resolveT9DatabaseFile() ?: return null
    val state = try {
        T9DatabaseState(file)
    } catch (_: Throwable) {
        null
    }
    t9State = state
    return state
}

internal fun NaviLexiconEngine.warmUpT9Locked() {
    val state = ensureT9DatabaseLocked() ?: return
    for (probe in listOf("6", "66", "666", "666428")) {
        val key = Wugniu.packT9Key(probe)
        try {
            state.db.query(
                "SELECT id FROM t9_entry WHERE k_wugniu = ? LIMIT 4",
                listOf(SQLiteDatabase.Value.Int64Val(key))
            ) {}
        } catch (_: Throwable) {}
    }
}

private fun NaviLexiconEngine.buildT9SyllableOptions(
    digits: List<Char>,
    t9Index: T9PhonologyIndex
): List<SyllableOption> {
    if (digits.isEmpty()) return emptyList()
    val options = ArrayList<SyllableOption>()
    val seen = HashSet<String>()

    val maxLen = min(digits.size, 6)
    if (maxLen >= 2) {
        for (len in maxLen downTo 2) {
            val sub = digits.subList(0, len).joinToString("")
            t9Index.digitsToInputSyllables[sub]?.let { syls ->
                for (syl in syls) {
                    if (seen.add(syl)) {
                        options.add(SyllableOption(text = syl, consumedCount = len))
                    }
                }
            }
            t9Index.initialDigitsToInitials[sub]?.let { inits ->
                for (ini in inits) {
                    if (seen.add(ini)) {
                        options.add(SyllableOption(text = ini, consumedCount = len))
                    }
                }
            }
        }
    }

    for (letter in Wugniu.t9Letters(digits[0])) {
        if (seen.add(letter)) {
            options.add(SyllableOption(text = letter, consumedCount = 1))
        }
    }
    return options
}

private sealed class T9SpanAtom {
    data class Alpha(val s: String) : T9SpanAtom()
    data class T9Complete(val d: String) : T9SpanAtom()
    data class T9Prefix(val d: String) : T9SpanAtom()

    val cacheToken: String
        get() = when (this) {
            is Alpha -> "a:$s"
            is T9Complete -> "d:$d"
            is T9Prefix -> "p:$d"
        }
}

private data class T9SyllableEdge(
    val startUnit: Int,
    val endUnit: Int,
    val atom: T9SpanAtom,
    val toneReq: NaviLexiconEngine.ToneRequirement
)

private data class T9LatticeSpan(
    val startUnit: Int,
    val endUnit: Int,
    val atoms: List<T9SpanAtom>,
    val toneReqs: List<NaviLexiconEngine.ToneRequirement>,
    val penalty: Int
)

private data class T9EvaluatedPath(
    val score: Int,
    val parts: List<NaviLexiconEngine.Entry>,
    val unitEnds: List<Int>
)

internal fun NaviLexiconEngine.computeT9(input: String, limit: Int): LookupResult {
    val parsed = T9ParsedInput(input, activeSyllabifier)
    val uCount = parsed.units.size
    if (uCount <= 0) return LookupResult()

    val opts = _options
    val t9Index = t9PhonologyIndex
    val fullRaw = parsed.rawString
    val syllableOptions = buildT9SyllableOptions(parsed.firstDigitChunk, t9Index)

    val edgesByStart = buildT9SyllableEdges(parsed, t9Index)
    val spansByStart = buildT9WordSpans(uCount, edgesByStart, parsed, t9Index)

    val out = ArrayList<Candidate>()
    val seen = HashSet<String>()
    val triggers = ArrayList<String>()
    var primaryLongSentence: List<String>? = null
    var longSentenceVariants = 0
    var hasExactWuWord = false

    fun add(c: Candidate, trigger: Boolean = false) {
        if (c.kind == CandidateKind.Lexicon && !c.isEmoji && c.matchedInput == fullRaw && c.text.codePointLen() >= 5) {
            val chars = c.text.toCodePointStrings()
            val primary = primaryLongSentence
            if (primary != null) {
                val diff = abs(chars.size - primary.size) + chars.zip(primary).count { it.first != it.second }
                if (diff < 2 || longSentenceVariants >= 1) return
            }
            if (seen.contains(c.text)) return
            if (primary == null) primaryLongSentence = chars else longSentenceVariants += 1
        }
        if (seen.add(c.text)) {
            out.add(c)
            if (trigger) triggers.add(c.traditionalText)
        }
    }

    fun makeCandidate(e: NaviLexiconEngine.Entry, matched: String): Candidate = Candidate(
        text = if (opts.script == ScriptOutput.SIMPLIFIED) e.simp else e.text,
        traditionalText = e.text,
        reading = Wugniu.displayReading(
            reading = e.reading,
            distinguishesTsiedoe = opts.distinguishesTsiedoe,
            accent = opts.accent,
            scheme = opts.scheme,
            checkedToneCoda = opts.checkedToneCoda,
            text = e.text
        ),
        canonicalReading = e.reading,
        containsFunctionWord = NaviLexiconEngine.isGrammaticalFunctionTag(e.fwTag) || functionWordClusterTexts.contains(e.text),
        matchedInput = matched,
        comment = null,
        kind = CandidateKind.Lexicon,
        isUserMemory = e.source == "user"
    )

    val normSelectionKey: String? = run {
        val cleaned = parsed.raw.filter { it in 'a'..'z' || it in '2'..'9' }.joinToString("")
        if (cleaned.isEmpty()) null else if (parsed.hasAnyDigits) "t9:$cleaned" else cleaned
    }

    val fullSpans = spansByStart[0].filter { it.endUnit == uCount }
    val exactFullEntries = ArrayList<NaviLexiconEngine.Entry>()
    val exactSeen = HashSet<String>()
    for (sp in fullSpans) {
        val fetchCap = if (sp.atoms.size == 1) max(limit, 256) else 24
        val hits = t9Words(
            atoms = sp.atoms,
            toneReqs = sp.toneReqs,
            isSingleUnitInput = uCount == 1,
            limit = fetchCap,
            selectionKey = if (sp.penalty == 0) normSelectionKey else null
        )
        for (item in hits) {
            val adjusted = if (sp.penalty != 0) item.copy(score = item.score - sp.penalty) else item
            if (exactSeen.add(adjusted.text)) {
                exactFullEntries.add(adjusted)
            }
        }
    }
    if (exactFullEntries.size > 1 && fullSpans.size > 1) {
        exactFullEntries.sortByDescending { it.score }
    }
    if (exactFullEntries.isNotEmpty()) {
        hasExactWuWord = true
    }

    val latticePaths = evaluateT9LatticeViterbi(
        uCount = uCount,
        spansByStart = spansByStart,
        isSingleUnitInput = uCount == 1
    )

    val rawAcronymEntries: List<NaviLexiconEngine.Entry> = if (parsed.isPureDigitsWithoutTone && uCount in 2..5) {
        t9AcronymWords(parsed.firstDigitChunk, 16)
    } else {
        emptyList()
    }
    val acronymEntries: List<NaviLexiconEngine.Entry> = if (rawAcronymEntries.isNotEmpty() && normSelectionKey != null) {
        applyMemoryAndContext(rawAcronymEntries, normSelectionKey, allowSelectionBoost = true)
    } else {
        rawAcronymEntries
    }

    val t9SelectionBoosts = if (normSelectionKey != null) memory.selectionPreferenceBoosts(normSelectionKey) else emptyMap()
    val headExactSelBoost: Int = if (t9SelectionBoosts.isNotEmpty()) {
        val topE = exactFullEntries.firstOrNull()
        if (topE != null) {
            selectionPreferenceTargetLocked(topE.text, topE.reading, topE.fwTag)?.let { t9SelectionBoosts[it] ?: 0 } ?: 0
        } else {
            0
        }
    } else {
        0
    }
    val bestExactScore: Int = exactFullEntries.firstOrNull()?.let { topE ->
        val substantialSyls = topE.reading.split(" ").count { it.length >= 2 }
        topE.score - segmentPenalty + 5_500 * max(0, substantialSyls - 1)
    } ?: (Int.MIN_VALUE / 4)

    data class ScoredT9Sentence(
        val cand: Candidate,
        val path: T9EvaluatedPath,
        val totalScore: Int,
        val selBoost: Int
    )
    var sentenceCandidates = ArrayList<ScoredT9Sentence>()
    for (path in latticePaths) {
        if (path.parts.size < 2) continue
        val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
        val trad = path.parts.joinToString("") { it.text }
        val canonReading = path.parts.joinToString(" ") { it.reading }
        val dispReading = Wugniu.displayReading(
            reading = canonReading,
            distinguishesTsiedoe = opts.distinguishesTsiedoe,
            accent = opts.accent,
            scheme = opts.scheme,
            checkedToneCoda = opts.checkedToneCoda,
            text = trad
        )
        val hasFW = path.parts.any { NaviLexiconEngine.isGrammaticalFunctionTag(it.fwTag) || functionWordClusterTexts.contains(it.text) }
        val sb = if (t9SelectionBoosts.isNotEmpty()) {
            selectionPreferenceTargetLocked(trad, canonReading, null)?.let { t9SelectionBoosts[it] ?: 0 } ?: 0
        } else {
            0
        }
        val cand = Candidate(
            text = text,
            traditionalText = trad,
            reading = dispReading,
            canonicalReading = canonReading,
            containsFunctionWord = hasFW,
            matchedInput = fullRaw,
            kind = CandidateKind.Lexicon,
            isUserMemory = path.parts.size == 1 && path.parts[0].source == "user"
        )
        sentenceCandidates.add(ScoredT9Sentence(cand, path, path.score + sb, sb))
    }
    if (sentenceCandidates.any { it.selBoost != 0 }) {
        sentenceCandidates = ArrayList(sentenceCandidates.sortedByDescending { it.totalScore })
    }
    val bestPath = sentenceCandidates.firstOrNull()?.path ?: latticePaths.firstOrNull()
    val bestPathScore = sentenceCandidates.firstOrNull()?.totalScore ?: bestPath?.score ?: (Int.MIN_VALUE / 4)
    val topSentSelBoost = sentenceCandidates.firstOrNull()?.selBoost ?: 0

    val keepsAllSingleSyllableMatches = uCount <= 5 || fullSpans.any { it.atoms.size == 1 }
    val pathBeatsExact = (bestPath != null && bestPath.parts.size >= 2 && bestPathScore > bestExactScore + 400) ||
        (topSentSelBoost >= 3_700 && headExactSelBoost == 0)
    if (pathBeatsExact) {
        for ((i, sc) in sentenceCandidates.withIndex()) {
            add(sc.cand, trigger = i == 0 || (i < 3 && sc.cand.traditionalText.contains("不")))
        }
        val exactCap = if (keepsAllSingleSyllableMatches) exactFullEntries.size else 16
        for ((i, e) in exactFullEntries.take(exactCap).withIndex()) {
            add(makeCandidate(e, fullRaw), trigger = i < 2)
        }
    } else if (exactFullEntries.isNotEmpty()) {
        val exactCap = if (keepsAllSingleSyllableMatches) exactFullEntries.size else 16
        for ((i, e) in exactFullEntries.take(exactCap).withIndex()) {
            add(makeCandidate(e, fullRaw), trigger = i < 3)
        }
        for ((i, sc) in sentenceCandidates.withIndex()) {
            add(sc.cand, trigger = i < 2 && NaviLexiconEngine.canSentenceCandidateTriggerSuggestion(sc.cand.traditionalText))
        }
    } else {
        for ((i, sc) in sentenceCandidates.withIndex()) {
            add(sc.cand, trigger = i == 0 || (i < 3 && NaviLexiconEngine.canSentenceCandidateTriggerSuggestion(sc.cand.traditionalText)))
        }
    }

    if (acronymEntries.isNotEmpty()) {
        if (out.isEmpty()) {
            for ((i, ac) in acronymEntries.withIndex()) {
                add(makeCandidate(ac, fullRaw), trigger = i == 0)
            }
        } else {
            val headAcronyms = ArrayList<Candidate>()
            val tailAcronyms = ArrayList<Candidate>()
            for (ac in acronymEntries) {
                val acDisp = if (opts.script == ScriptOutput.SIMPLIFIED) ac.simp else ac.text
                if (seen.contains(acDisp)) continue
                val c = makeCandidate(ac, fullRaw)
                if (seen.add(c.text)) {
                    if (headAcronyms.size < 8) headAcronyms.add(c) else tailAcronyms.add(c)
                }
            }
            if (headAcronyms.isNotEmpty()) {
                out.addAll(min(4, out.size), headAcronyms)
            }
            out.addAll(tailAcronyms)
        }
    }

    if (uCount >= 2) {
        if (bestPath != null && bestPath.parts.size >= 2) {
            val accParts = ArrayList<NaviLexiconEngine.Entry>()
            for ((idx, part) in bestPath.parts.dropLast(1).withIndex()) {
                accParts.add(part)
                val endU = bestPath.unitEnds[idx]
                if (endU <= 0 || endU >= uCount) continue
                val matched = parsed.rawPrefix(endU)
                if (accParts.size == 1) {
                    add(makeCandidate(part, matched))
                } else {
                    val joinedTrad = accParts.joinToString("") { it.text }
                    if (joinedTrad.codePointLen() <= 4) {
                        val joinedDisp = accParts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                        val canon = accParts.joinToString(" ") { it.reading }
                        val dispRdg = Wugniu.displayReading(
                            reading = canon,
                            distinguishesTsiedoe = opts.distinguishesTsiedoe,
                            accent = opts.accent,
                            scheme = opts.scheme,
                            checkedToneCoda = opts.checkedToneCoda,
                            text = joinedTrad
                        )
                        val hasFW = accParts.any { NaviLexiconEngine.isGrammaticalFunctionTag(it.fwTag) || functionWordClusterTexts.contains(it.text) }
                        add(
                            Candidate(
                                text = joinedDisp,
                                traditionalText = joinedTrad,
                                reading = dispRdg,
                                canonicalReading = canon,
                                containsFunctionWord = hasFW,
                                matchedInput = matched,
                                kind = CandidateKind.Lexicon
                            )
                        )
                    }
                }
            }
        }

        val prefixSpans = spansByStart[0]
            .filter { it.endUnit < uCount && it.penalty == 0 }
            .sortedWith { lhs, rhs ->
                if (lhs.endUnit != rhs.endUnit) rhs.endUnit.compareTo(lhs.endUnit)
                else rhs.atoms.size.compareTo(lhs.atoms.size)
            }
        for (sp in prefixSpans) {
            val matched = parsed.rawPrefix(sp.endUnit)
            val pLimit = if (sp.atoms.size == 1) 96 else 12
            for (e in t9Words(sp.atoms, sp.toneReqs, false, pLimit)) {
                add(makeCandidate(e, matched))
            }
        }
    }

    if (parsed.isPureDigitsWithoutTone && uCount >= 4) {
        val hasExactFullWu = exactFullEntries.isNotEmpty()
        val hasStrongMultiWu = hasExactFullWu || (bestPath?.parts?.any { it.reading.contains(' ') && it.score >= 6_500 } == true)
        val hasStrongAcronym = uCount in 2..5 && (acronymEntries.firstOrNull()?.score ?: 0) >= 8_000
        val digitsStr = parsed.firstDigitChunk.joinToString("")
        val engHits = lookupEnglishT9WordsLocked(digitsStr, 2)
        val topEng = engHits.firstOrNull()
        if (topEng != null) {
            val engCand = Candidate(
                text = topEng.display,
                traditionalText = topEng.display,
                reading = topEng.display,
                matchedInput = fullRaw,
                kind = CandidateKind.English
            )
            if (!hasStrongMultiWu && !hasStrongAcronym && (topEng.rank <= 4_500 || topEng.isCanonicalSpecial)) {
                out.removeAll { it.text == engCand.text }
                out.add(0, engCand)
                seen.add(engCand.text)
            } else if (seen.add(engCand.text)) {
                out.add(min(out.size, 5), engCand)
            }
            for (secondHit in engHits.drop(1)) {
                if (seen.add(secondHit.display)) {
                    val secondCand = Candidate(
                        text = secondHit.display,
                        traditionalText = secondHit.display,
                        reading = secondHit.display,
                        matchedInput = fullRaw,
                        kind = CandidateKind.English
                    )
                    out.add(min(out.size, 6), secondCand)
                }
            }
        } else if (uCount >= 5 && !hasStrongMultiWu && !hasStrongAcronym) {
            for (prefHit in lookupEnglishT9PrefixLocked(digitsStr, 2)) {
                add(
                    Candidate(
                        text = prefHit.display,
                        traditionalText = prefHit.display,
                        reading = prefHit.display,
                        matchedInput = fullRaw,
                        kind = CandidateKind.English
                    )
                )
            }
        }
    }

    val topOut = out.firstOrNull { it.matchedInput == fullRaw && !it.isEmoji }
    val resolvedPreedit = if (topOut?.kind == CandidateKind.English) {
        topOut.text.lowercase().replace("'", "").take(uCount)
    } else {
        formatT9Preedit(
            primaryCandidate = topOut,
            bestPath = bestPath,
            parsed = parsed,
            t9Index = t9Index
        )
    }

    return LookupResult(
        candidates = out.take(limit),
        preedit = resolvedPreedit,
        syllableOptions = syllableOptions
    )
}

private fun NaviLexiconEngine.buildT9SyllableEdges(
    parsed: T9ParsedInput,
    t9Index: T9PhonologyIndex
): List<List<T9SyllableEdge>> {
    val uCount = parsed.units.size
    val strictTone = _options.usesStrictToneInput
    val edges = ArrayList<List<T9SyllableEdge>>(uCount)

    for (i in 0 until uCount) {
        when (val kind = parsed.units[i].kind) {
            is T9InputUnit.Kind.Alpha -> {
                val s = kind.word
                val u = parsed.units[i]
                val req = when {
                    u.tone1After || Wugniu.isSonorantYinpingInput(s, _options.scheme, _options.checkedToneCoda) ->
                        NaviLexiconEngine.ToneRequirement.REQUIRE_TONE1
                    strictTone -> NaviLexiconEngine.ToneRequirement.REQUIRE_NON_TONE1
                    else -> NaviLexiconEngine.ToneRequirement.ANY
                }
                edges.add(listOf(T9SyllableEdge(i, i + 1, T9SpanAtom.Alpha(s), req)))
            }
            is T9InputUnit.Kind.Digit -> {
                val digits = StringBuilder(6)
                val completeList = ArrayList<T9SyllableEdge>()
                val prefixList = ArrayList<T9SyllableEdge>()
                val maxJ = min(uCount, i + 6)
                for (j in (i + 1)..maxJ) {
                    val dKind = parsed.units[j - 1].kind as? T9InputUnit.Kind.Digit ?: break
                    digits.append(dKind.ch)
                    val sub = digits.toString()
                    val lastU = parsed.units[j - 1]
                    val isComplete = t9Index.digitsToDbSyllables.containsKey(sub)
                    if (isComplete) {
                        val req = when {
                            lastU.tone1After -> NaviLexiconEngine.ToneRequirement.REQUIRE_TONE1
                            strictTone -> NaviLexiconEngine.ToneRequirement.REQUIRE_NON_TONE1
                            else -> NaviLexiconEngine.ToneRequirement.ANY
                        }
                        completeList.add(T9SyllableEdge(i, j, T9SpanAtom.T9Complete(sub), req))
                    }
                    val isAtBoundaryOrEnd = (j == uCount) || lastU.forcedAfter
                    if (isAtBoundaryOrEnd && !lastU.tone1After && t9Index.prefixDigitsToDbSyllables.containsKey(sub)) {
                        val topCompleteScore = t9Index.digitsTopSingleScore[sub] ?: 0
                        if (!isComplete || j == uCount || topCompleteScore < 6_500) {
                            val req = if (strictTone) {
                                NaviLexiconEngine.ToneRequirement.REQUIRE_NON_TONE1
                            } else {
                                NaviLexiconEngine.ToneRequirement.ANY
                            }
                            prefixList.add(T9SyllableEdge(i, j, T9SpanAtom.T9Prefix(sub), req))
                        }
                    }
                    if (lastU.forcedAfter) break
                }
                edges.add(completeList.asReversed() + prefixList.asReversed())
            }
        }
    }
    return edges
}

private fun buildT9WordSpans(
    uCount: Int,
    edgesByStart: List<List<T9SyllableEdge>>,
    parsed: T9ParsedInput,
    t9Index: T9PhonologyIndex
): List<List<T9LatticeSpan>> {
    val spans = ArrayList<List<T9LatticeSpan>>(uCount)
    val maxSyllablesInWord = 5

    for (start in 0 until uCount) {
        val collected = ArrayList<T9LatticeSpan>()
        val seenKey = HashSet<String>()

        fun dfs(
            pos: Int,
            atoms: List<T9SpanAtom>,
            reqs: List<NaviLexiconEngine.ToneRequirement>,
            penalty: Int
        ) {
            if (atoms.size >= maxSyllablesInWord || pos >= uCount) return
            for (edge in edgesByStart[pos]) {
                val isPrefixAtom = edge.atom is T9SpanAtom.T9Prefix
                if (isPrefixAtom && edge.endUnit < uCount && !parsed.units[edge.endUnit - 1].forcedAfter) {
                    continue
                }
                if (isPrefixAtom && atoms.isEmpty() && edge.endUnit < uCount) {
                    val d = (edge.atom as T9SpanAtom.T9Prefix).d
                    if ((t9Index.digitsTopSingleScore[d] ?: 0) >= 6_500) continue
                }
                var addPen = 0
                if (isPrefixAtom) {
                    val pd = (edge.atom as T9SpanAtom.T9Prefix).d
                    addPen = when {
                        atoms.isEmpty() && uCount == 1 -> 0
                        pd.length == 1 && uCount >= 6 && start > 0 -> 2_100
                        else -> 1_350
                    }
                } else if (uCount >= 3 && edge.atom is T9SpanAtom.T9Complete && edge.atom.d.length == 1) {
                    val prevForced = if (pos == 0) false else parsed.units[pos - 1].forcedAfter
                    val nextForced = if (edge.endUnit < uCount) parsed.units[edge.endUnit - 1].forcedAfter else false
                    if (!(prevForced && nextForced)) {
                        addPen = 2_800
                    }
                }
                val nextAtoms = atoms + edge.atom
                val nextReqs = reqs + edge.toneReq
                val nextPen = penalty + addPen
                val key = "${edge.endUnit}|" + nextAtoms.joinToString(",") { it.cacheToken }
                if (seenKey.add(key)) {
                    collected.add(T9LatticeSpan(start, edge.endUnit, nextAtoms, nextReqs, nextPen))
                }
                if (!isPrefixAtom && (nextAtoms.size <= 1 || collected.size < 120)) {
                    dfs(edge.endUnit, nextAtoms, nextReqs, nextPen)
                }
            }
        }

        dfs(start, emptyList(), emptyList(), 0)
        spans.add(collected)
    }
    return spans
}

private fun NaviLexiconEngine.evaluateT9LatticeViterbi(
    uCount: Int,
    spansByStart: List<List<T9LatticeSpan>>,
    isSingleUnitInput: Boolean
): List<T9EvaluatedPath> {
    if (uCount < 2) return emptyList()
    val beamSize = 4

    val best = Array(uCount + 1) { ArrayList<T9EvaluatedPath>() }
    best[0].add(T9EvaluatedPath(0, emptyList(), emptyList()))

    for (i in 0 until uCount) {
        if (best[i].isEmpty()) continue
        val countByEnd = HashMap<Int, Int>()
        val orderedSpans = spansByStart[i].sortedWith { lhs, rhs ->
            if (lhs.penalty != rhs.penalty) lhs.penalty.compareTo(rhs.penalty)
            else lhs.atoms.size.compareTo(rhs.atoms.size)
        }
        for (sp in orderedSpans) {
            val used = countByEnd[sp.endUnit] ?: 0
            if (used >= 4) continue
            val k = sp.atoms.size
            val hasPrefix = sp.atoms.any { it is T9SpanAtom.T9Prefix }
            val recallLimit = if (hasPrefix) 3 else if (k == 1) 20 else 5
            val entries = t9Words(
                atoms = sp.atoms,
                toneReqs = sp.toneReqs,
                isSingleUnitInput = isSingleUnitInput,
                limit = recallLimit
            )
            if (entries.isEmpty()) continue
            countByEnd[sp.endUnit] = used + 1

            val isStart = i == 0
            val isEnd = sp.endUnit == uCount
            val lastAtom = sp.atoms.lastOrNull()
            val hasTrailingSingleDigitPrefix = !isStart && uCount >= 6 &&
                lastAtom is T9SpanAtom.T9Prefix && lastAtom.d.length == 1
            val effectiveSpanLength = if (hasTrailingSingleDigitPrefix) max(1, k - 1) else k
            for (base in best[i]) {
                var best1: Pair<Int, NaviLexiconEngine.Entry>? = null
                var best2: Pair<Int, NaviLexiconEngine.Entry>? = null
                var deLeqStep: Pair<Int, NaviLexiconEngine.Entry>? = null
                val prevPart = base.parts.lastOrNull()
                val prevPrevPart = if (base.parts.size >= 2) base.parts[base.parts.size - 2] else null
                for (entry in entries) {
                    val s = base.score + entry.score - segmentPenalty - sp.penalty + contextBonus(
                        prevPrev = prevPrevPart,
                        prev = prevPart,
                        curr = entry,
                        spanLength = effectiveSpanLength,
                        isStart = isStart,
                        isEnd = isEnd
                    )
                    if (best1 == null || s > best1.first) {
                        best2 = best1
                        best1 = s to entry
                    } else if (best2 == null || s > best2.first) {
                        best2 = s to entry
                    }
                    if (!isEnd && (!isStart || effectivePreviousContext != null) && entry.text == "得" && entry.reading == "leq") {
                        val pText = prevPart?.text ?: effectivePreviousContext
                        if (pText != null && NaviLexiconEngine.isComplementTakingPredicate(pText)) {
                            deLeqStep = s to entry
                        }
                    }
                }
                val stepsToEmit = ArrayList<Pair<Int, NaviLexiconEngine.Entry>>(3)
                best1?.let { stepsToEmit.add(it) }
                best2?.let { stepsToEmit.add(it) }
                if (deLeqStep != null && stepsToEmit.none { it.second.text == deLeqStep.second.text && it.second.reading == deLeqStep.second.reading }) {
                    stepsToEmit.add(deLeqStep)
                }
                for (chosen in stepsToEmit) {
                    best[sp.endUnit].add(
                        T9EvaluatedPath(
                            score = chosen.first,
                            parts = base.parts + chosen.second,
                            unitEnds = base.unitEnds + sp.endUnit
                        )
                    )
                }
            }
            if (best[sp.endUnit].size > beamSize * 2) {
                val pruned = pruneT9Beam(best[sp.endUnit], beamSize)
                best[sp.endUnit].clear()
                best[sp.endUnit].addAll(pruned)
            }
        }
    }

    return pruneT9Beam(best[uCount], beamSize)
}

private fun pruneT9Beam(paths: List<T9EvaluatedPath>, limit: Int): List<T9EvaluatedPath> {
    if (paths.size <= 1) return paths
    val sorted = paths.sortedByDescending { it.score }
    val dedup = ArrayList<T9EvaluatedPath>(limit)
    val seenText = HashSet<String>()
    for (p in sorted) {
        val joined = p.parts.joinToString("") { it.text }
        if (seenText.add(joined)) {
            dedup.add(p)
            if (dedup.size >= limit) break
        }
    }
    return dedup
}

private fun NaviLexiconEngine.formatT9Preedit(
    primaryCandidate: Candidate?,
    bestPath: T9EvaluatedPath?,
    parsed: T9ParsedInput,
    t9Index: T9PhonologyIndex
): String {
    val uCount = parsed.units.size
    if (uCount <= 0) return ""

    if (primaryCandidate != null && primaryCandidate.reading.isNotEmpty()) {
        val dispSyls = primaryCandidate.reading.split(" ").filter { it.isNotEmpty() }
        val canonSyls = (primaryCandidate.canonicalReading ?: primaryCandidate.reading)
            .split(" ")
            .filter { it.isNotEmpty() }
        if (dispSyls.size == canonSyls.size && canonSyls.isNotEmpty()) {
            val aligned = alignT9UnitsToCandidateSyllables(
                parsed = parsed,
                canonSyls = canonSyls,
                dispSyls = dispSyls,
                tradText = primaryCandidate.traditionalText
            )
            if (aligned != null) {
                val out = StringBuilder(parsed.raw.size + 4)
                for ((idx, piece) in aligned.withIndex()) {
                    if (idx > 0) {
                        val prevCnt = aligned[idx - 1].second
                        if (prevCnt > 0) {
                            repeat(prevCnt) { out.append('\'') }
                        } else {
                            out.append(' ')
                        }
                    }
                    out.append(piece.first)
                }
                aligned.lastOrNull()?.second?.takeIf { it > 0 }?.let { lastCnt ->
                    repeat(lastCnt) { out.append('\'') }
                }
                return out.toString()
            }
        }
    }

    return fastT9PreeditDisplay(parsed.rawString, activeSyllabifier, t9Index)
}

private fun NaviLexiconEngine.alignT9UnitsToCandidateSyllables(
    parsed: T9ParsedInput,
    canonSyls: List<String>,
    dispSyls: List<String>,
    tradText: String
): List<Pair<String, Int>>? {
    val m = canonSyls.size
    val uCount = parsed.units.size
    if (m <= 0 || uCount < m) return null
    val chars = tradText.toCodePointStrings()
    val hasAlignedChars = chars.size == m
    val isAcronymLength = m == uCount

    data class Step(val prevUnit: Int, val text: String, val manualAposCount: Int)

    val inf = Int.MAX_VALUE / 4
    val dp = Array(m + 1) { IntArray(uCount + 1) { inf } }
    val back = Array(m + 1) { arrayOfNulls<Step>(uCount + 1) }
    dp[0][0] = 0

    for (sIdx in 0 until m) {
        val entrySyl = canonSyls[sIdx]
        val dispSyl = dispSyls[sIdx]
        val entryChar: String? = if (hasAlignedChars) chars[sIdx] else null

        for (uStart in sIdx until uCount) {
            if (dp[sIdx][uStart] >= inf) continue
            when (val kind = parsed.units[uStart].kind) {
                is T9InputUnit.Kind.Alpha -> {
                    val word = kind.word
                    if (!atomMatchesEntrySyllable(T9SpanAtom.Alpha(word), entrySyl, entryChar)) continue
                    var piece = word
                    if (parsed.units[uStart].tone1After) {
                        piece = Wugniu.applyAcuteAccent(piece, _options.scheme)
                    }
                    val extraApos = max(0, parsed.units[uStart].aposCountAfter - 1)
                    val nextCost = dp[sIdx][uStart]
                    if (nextCost < dp[sIdx + 1][uStart + 1]) {
                        dp[sIdx + 1][uStart + 1] = nextCost
                        back[sIdx + 1][uStart + 1] = Step(uStart, piece, extraApos)
                    }
                }
                is T9InputUnit.Kind.Digit -> {
                    val digits = StringBuilder(6)
                    val maxEnd = min(uCount, uStart + 6)
                    for (uEnd in (uStart + 1)..maxEnd) {
                        val dKind = parsed.units[uEnd - 1].kind as? T9InputUnit.Kind.Digit ?: break
                        digits.append(dKind.ch)
                        val sub = digits.toString()
                        val lastU = parsed.units[uEnd - 1]
                        val allowsPrefixHere = (uEnd == uCount) || lastU.forcedAfter || (digits.length == 1 && isAcronymLength)

                        val matched = matchDigitSpanDisplay(
                            digits = sub,
                            entrySyl = entrySyl,
                            dispSyl = dispSyl,
                            entryChar = entryChar,
                            allowPrefix = allowsPrefixHere
                        )
                        if (matched != null) {
                            var piece = matched.first
                            if (lastU.tone1After) {
                                piece = Wugniu.applyAcuteAccent(piece, _options.scheme)
                            }
                            val stepCost = if (matched.second) 0 else 10
                            val candCost = dp[sIdx][uStart] + stepCost
                            if (candCost < dp[sIdx + 1][uEnd]) {
                                dp[sIdx + 1][uEnd] = candCost
                                back[sIdx + 1][uEnd] = Step(uStart, piece, lastU.aposCountAfter)
                            }
                        }
                        if (lastU.forcedAfter) break
                    }
                }
            }
        }
    }

    if (dp[m][uCount] >= inf) return null
    val out = ArrayList<Pair<String, Int>>(m)
    var curU = uCount
    for (sIdx in m downTo 1) {
        val step = back[sIdx][curU] ?: return null
        out.add(step.text to step.manualAposCount)
        curU = step.prevUnit
    }
    out.reverse()
    return out
}

private fun NaviLexiconEngine.matchDigitSpanDisplay(
    digits: String,
    entrySyl: String,
    dispSyl: String,
    entryChar: String?,
    allowPrefix: Boolean
): Pair<String, Boolean>? {
    val len = digits.length
    if (len <= 0) return null

    val dispDigits = Wugniu.toT9Digits(dispSyl)
    if (dispDigits == digits) {
        return dispSyl to true
    }

    val allowed = acceptableInputsCache[entrySyl] ?: uncachedAcceptableInputs(entrySyl)
    val exactMatches = ArrayList<String>()
    val prefixMatches = ArrayList<String>()
    for (cand in allowed) {
        if (Wugniu.isNonStandaloneSonorantDevoiced(cand, _options.scheme) ||
            isDisallowedInputSyllable(cand) ||
            !passesSuzhouOeEGate(cand, entrySyl, entryChar)
        ) {
            continue
        }
        val cDigits = Wugniu.toT9Digits(cand)
        if (cDigits == digits) {
            exactMatches.add(cand)
        } else if (allowPrefix && cDigits.startsWith(digits) && cand.length >= len) {
            prefixMatches.add(cand.substring(0, len))
        }
    }
    if (exactMatches.isNotEmpty()) {
        val best = exactMatches.sortedWith { lhs, rhs ->
            val lhsAlias = t9YinpingNasalAliasSet.contains(lhs)
            val rhsAlias = t9YinpingNasalAliasSet.contains(rhs)
            if (lhsAlias != rhsAlias) lhsAlias.compareTo(rhsAlias) else lhs.compareTo(rhs)
        }.first()
        return best to true
    }

    if (allowPrefix) {
        if (dispDigits.startsWith(digits) && dispSyl.length >= len) {
            return dispSyl.substring(0, len) to false
        }
        prefixMatches.minOrNull()?.let { return it to false }
    }
    return null
}

private fun NaviLexiconEngine.t9Words(
    atoms: List<T9SpanAtom>,
    toneReqs: List<NaviLexiconEngine.ToneRequirement>,
    isSingleUnitInput: Boolean,
    limit: Int,
    selectionKey: String? = null
): List<NaviLexiconEngine.Entry> {
    if (atoms.isEmpty()) return emptyList()
    val k = atoms.size
    val standardCap = if (k == 1) 256 else 32
    val cacheKey = "t9|${_options.scheme.rawValue}|${if (isSingleUnitInput) "1u" else "mu"}|" +
        atoms.joinToString(",") { it.cacheToken } + NaviLexiconEngine.toneCacheSuffix(toneReqs)
    if (limit <= standardCap) {
        t9WordCache.get(cacheKey)?.let { cached ->
            val sliced = if (cached.size > limit) cached.take(limit) else cached
            return if (selectionKey != null) {
                applyMemoryAndContext(sliced, selectionKey, allowSelectionBoost = true)
            } else {
                sliced
            }
        }
    }

    val state = ensureT9DatabaseLocked()
    val t9Index = t9PhonologyIndex

    val result = if (k == 1) {
        t9SingleSyllableWords(
            atom = atoms[0],
            toneReq = toneReqs.firstOrNull() ?: NaviLexiconEngine.ToneRequirement.ANY,
            expandInitialForSingleDigit = isSingleUnitInput,
            t9State = state,
            t9Index = t9Index,
            limit = max(limit, standardCap)
        )
    } else {
        t9MultiSyllableWords(
            atoms = atoms,
            toneReqs = toneReqs,
            t9State = state,
            t9Index = t9Index,
            limit = max(limit, standardCap)
        )
    }

    val stored = if (result.size > standardCap) result.take(standardCap) else result
    if (limit <= standardCap) {
        t9WordCache.set(stored, forKey = cacheKey, cost = stored.size)
    }
    val sliced = if (result.size > limit) result.take(limit) else result
    return if (selectionKey != null) {
        applyMemoryAndContext(sliced, selectionKey, allowSelectionBoost = true)
    } else {
        sliced
    }
}

private fun NaviLexiconEngine.matchingDbSyllablesForAtom(
    atom: T9SpanAtom,
    t9Index: T9PhonologyIndex
): Set<String> = when (atom) {
    is T9SpanAtom.Alpha -> {
        val s = atom.s
        val out = HashSet<String>(inputToDbSyllables[s] ?: emptySet())
        if (out.isEmpty() || s == "m" || s == "n" || s == "ng") {
            initialToDbSyllables[s]?.let { out.addAll(it) }
        }
        if (out.isEmpty()) {
            for ((dbSyl, allowed) in acceptableInputsCache) {
                if (allowed.any { it.startsWith(s) }) out.add(dbSyl)
            }
        }
        out
    }
    is T9SpanAtom.T9Complete -> t9Index.digitsToDbSyllables[atom.d] ?: emptySet()
    is T9SpanAtom.T9Prefix -> t9Index.prefixDigitsToDbSyllables[atom.d] ?: emptySet()
}

private fun NaviLexiconEngine.atomMatchesEntrySyllable(
    atom: T9SpanAtom,
    entrySyl: String,
    entryChar: String?
): Boolean {
    val allowed = acceptableInputsCache[entrySyl] ?: uncachedAcceptableInputs(entrySyl)
    return when (atom) {
        is T9SpanAtom.Alpha -> {
            val s = atom.s
            if (allowed.contains(s)) {
                return passesSuzhouOeEGate(s, entrySyl, entryChar)
            }
            if (s.length >= 2 && s != "ng" && !inputToDbSyllables[s].isNullOrEmpty()) {
                return false
            }
            if (initialToDbSyllables[s]?.contains(entrySyl) == true) {
                return true
            }
            if (inputToDbSyllables[s] != null) return false
            allowed.any { cand ->
                cand.startsWith(s) && passesSuzhouOeEGate(cand, entrySyl, entryChar)
            }
        }
        is T9SpanAtom.T9Complete -> {
            val d = atom.d
            allowed.any { cand ->
                !Wugniu.isNonStandaloneSonorantDevoiced(cand, _options.scheme) &&
                    Wugniu.toT9Digits(cand) == d &&
                    !isDisallowedInputSyllable(cand) &&
                    passesSuzhouOeEGate(cand, entrySyl, entryChar)
            }
        }
        is T9SpanAtom.T9Prefix -> {
            val d = atom.d
            allowed.any { cand ->
                !Wugniu.isNonStandaloneSonorantDevoiced(cand, _options.scheme) &&
                    Wugniu.toT9Digits(cand).startsWith(d) &&
                    !isDisallowedInputSyllable(cand) &&
                    passesSuzhouOeEGate(cand, entrySyl, entryChar)
            }
        }
    }
}

private fun NaviLexiconEngine.matchesAtoms(
    atoms: List<T9SpanAtom>,
    entryReading: String,
    entryText: String
): Boolean {
    val syls = entryReading.split(" ").filter { it.isNotEmpty() }
    if (syls.size != atoms.size) return false
    val chars = entryText.toCodePointStrings()
    val aligned = chars.size == syls.size
    for (i in atoms.indices) {
        val ch = if (aligned) chars[i] else null
        if (!atomMatchesEntrySyllable(atoms[i], syls[i], ch)) return false
    }
    return true
}

private fun NaviLexiconEngine.decodeT9Row(
    row: SQLiteDatabase.Row,
    state: T9DatabaseState
): Pair<NaviLexiconEngine.Entry, Int>? {
    val (decodedReading, decodedCount) = row.decodeSyllables(1, state.syllableVocab)
    if (decodedCount <= 0 || decodedReading.isEmpty()) return null
    val text = row.string(0)
    val fwTag = row.optionalInt(4)?.let { state.fwTagById[it] }
    val dom = row.optionalInt(5)?.let { state.domainById[it] }
    val isCurated = row.optionalInt(6) == 1
    val source = if (dom != null && !isCurated) "domain" else if (isCurated) "zaonhe" else "essay"
    val raw = NaviLexiconEngine.Entry(
        text = text,
        simp = converter.toSimplified(text),
        reading = decodedReading,
        score = row.int(2),
        gloss = null,
        fwTag = fwTag,
        source = source,
        domain = dom,
        yinping = row.optionalInt(3) ?: 0
    )
    val filtered = filterAndScoreDomain(raw) ?: return null
    return filtered to decodedCount
}

private fun NaviLexiconEngine.t9SingleSyllableWords(
    atom: T9SpanAtom,
    toneReq: NaviLexiconEngine.ToneRequirement,
    expandInitialForSingleDigit: BoolAlias,
    t9State: T9DatabaseState?,
    t9Index: T9PhonologyIndex,
    limit: Int
): List<NaviLexiconEngine.Entry> {
    val matchingSyls = HashSet<String>(matchingDbSyllablesForAtom(atom, t9Index))
    var exactSyls: Set<String> = emptySet()
    when (atom) {
        is T9SpanAtom.T9Complete -> {
            exactSyls = matchingSyls.toSet()
            if (expandInitialForSingleDigit && atom.d.length == 1) {
                t9Index.prefixDigitsToDbSyllables[atom.d]?.let { matchingSyls.addAll(it) }
            }
        }
        is T9SpanAtom.Alpha -> {
            if (atom.s == "m" || atom.s == "n" || atom.s == "ng") {
                exactSyls = inputToDbSyllables[atom.s] ?: emptySet()
            }
        }
        is T9SpanAtom.T9Prefix -> {}
    }
    if (matchingSyls.isEmpty()) return emptyList()

    val reqs = if (toneReq == NaviLexiconEngine.ToneRequirement.ANY) emptyList() else listOf(toneReq)
    val byText = HashMap<String, NaviLexiconEngine.Entry>()

    if (t9State != null) {
        val coarseDigits = matchingSyls.mapTo(HashSet()) { Wugniu.toT9Digits(Wugniu.fuzzySyllable(it)) }
            .filter { it.isNotEmpty() }
            .sorted()
        for (cd in coarseDigits) {
            val packed = Wugniu.packT9Key(cd)
            t9State.db.query(
                "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_wugniu = ? ORDER BY score DESC LIMIT 384",
                listOf(SQLiteDatabase.Value.Int64Val(packed))
            ) { row ->
                val (e, sylCount) = decodeT9Row(row, t9State) ?: return@query
                if (sylCount != 1 || !matchingSyls.contains(e.reading)) return@query
                if (!matchesToneRequirements(reqs, e.yinping)) return@query
                val effectiveAtom: T9SpanAtom = if (expandInitialForSingleDigit && exactSyls.size < matchingSyls.size && atom is T9SpanAtom.T9Complete) {
                    T9SpanAtom.T9Prefix(atom.d)
                } else {
                    atom
                }
                val firstCp = e.text.toCodePointStrings().firstOrNull()
                if (!atomMatchesEntrySyllable(effectiveAtom, e.reading, firstCp)) return@query
                val cur = byText[e.text]
                if (cur == null || e.score > cur.score) byText[e.text] = e
            }
        }
    } else {
        val fuzzySyls = matchingSyls.mapTo(HashSet()) { Wugniu.fuzzySyllable(it) }.sorted()
        for (fSyl in fuzzySyls) {
            db.query(
                "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE fuzzy_key = ? AND syllable_count = 1 ORDER BY score DESC LIMIT 384",
                listOf(SQLiteDatabase.Value.Text(fSyl))
            ) { row ->
                val rawRdg = row.string(2)
                if (!matchingSyls.contains(rawRdg)) return@query
                val e = filterAndScoreDomain(NaviLexiconEngine.Entry(row)) ?: return@query
                if (!matchesToneRequirements(reqs, e.yinping)) return@query
                val cur = byText[e.text]
                if (cur == null || e.score > cur.score) byText[e.text] = e
            }
        }
    }

    var sorted = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })

    if (exactSyls.isNotEmpty() && exactSyls.size < matchingSyls.size) {
        val colloquialHead = setOf("嘸", "姆", "嗯", "五", "魚")
        val exactMatches = sorted.filter { exactSyls.contains(it.reading) }
        val prioritizedExact = exactMatches.filter { colloquialHead.contains(it.text) } +
            exactMatches.filter { !colloquialHead.contains(it.text) }
        val exactTop = prioritizedExact.take(4)
        if (exactTop.isNotEmpty()) {
            val exactTexts = exactTop.mapTo(HashSet()) { it.text }
            val rest = sorted.filter { !exactTexts.contains(it.text) }
            sorted = if (atom is T9SpanAtom.Alpha) {
                val topRestScore = rest.firstOrNull()?.score ?: 0
                val boostedExact = exactTop.mapIndexed { idx, item ->
                    val minTarget = topRestScore + (exactTop.size - idx) * 350
                    if (item.score < minTarget) item.copy(score = minTarget) else item
                }
                boostedExact + rest
            } else {
                rest.take(3) + exactTop + rest.drop(3)
            }
        }
    }

    return if (sorted.size > limit) sorted.take(limit) else sorted
}

private typealias BoolAlias = Boolean

private fun NaviLexiconEngine.t9MultiSyllableWords(
    atoms: List<T9SpanAtom>,
    toneReqs: List<NaviLexiconEngine.ToneRequirement>,
    t9State: T9DatabaseState?,
    t9Index: T9PhonologyIndex,
    limit: Int
): List<NaviLexiconEngine.Entry> {
    val k = atoms.size
    if (k !in 2..6) return emptyList()

    val coarsePerPos = ArrayList<List<String>>(k)
    for (atom in atoms) {
        val dbSyls = matchingDbSyllablesForAtom(atom, t9Index)
        if (dbSyls.isEmpty()) return emptyList()
        val coarse = dbSyls.mapTo(HashSet()) { Wugniu.toT9Digits(Wugniu.fuzzySyllable(it)) }
            .filter { it.isNotEmpty() }
            .sorted()
        if (coarse.isEmpty()) return emptyList()
        coarsePerPos.add(coarse)
    }

    val byText = HashMap<String, NaviLexiconEngine.Entry>()
    val isLastPrefix = atoms[k - 1] is T9SpanAtom.T9Prefix

    if (t9State != null) {
        var leadingJoined = listOf("")
        val loopEnd = if (isLastPrefix) k - 1 else k
        for (pos in 0 until loopEnd) {
            val next = ArrayList<String>()
            for (pfx in leadingJoined) {
                for (c in coarsePerPos[pos]) {
                    next.add(pfx + c)
                }
            }
            leadingJoined = next.take(if (isLastPrefix) 8 else 24)
        }

        if (!isLastPrefix) {
            val queryCap = max(limit * 4, 64)
            for (fullDigits in leadingJoined) {
                if (fullDigits.isEmpty()) continue
                val packed = Wugniu.packT9Key(fullDigits)
                t9State.db.query(
                    "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_wugniu = ? ORDER BY score DESC LIMIT ?",
                    listOf(SQLiteDatabase.Value.Int64Val(packed), SQLiteDatabase.Value.IntVal(queryCap))
                ) { row ->
                    val (e, sylCount) = decodeT9Row(row, t9State) ?: return@query
                    if (sylCount != k) return@query
                    if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                    if (!matchesAtoms(atoms, e.reading, e.text)) return@query
                    val cur = byText[e.text]
                    if (cur == null || e.score > cur.score) byText[e.text] = e
                }
            }
        } else {
            val tailCoarse = coarsePerPos[k - 1]
            val exactCandidates = ArrayList<String>()
            for (pfx in leadingJoined) {
                for (tc in tailCoarse) {
                    exactCandidates.add(pfx + tc)
                }
            }
            if (exactCandidates.size <= 28) {
                for (fullDigits in exactCandidates) {
                    val packed = Wugniu.packT9Key(fullDigits)
                    t9State.db.query(
                        "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_wugniu = ? ORDER BY score DESC LIMIT 32",
                        listOf(SQLiteDatabase.Value.Int64Val(packed))
                    ) { row ->
                        val (e, sylCount) = decodeT9Row(row, t9State) ?: return@query
                        if (sylCount != k) return@query
                        if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                        if (!matchesAtoms(atoms, e.reading, e.text)) return@query
                        val cur = byText[e.text]
                        if (cur == null || e.score > cur.score) byText[e.text] = e
                    }
                }
            } else {
                val ranges = ArrayList<Pair<Long, Long>>()
                val seenRange = HashSet<String>()
                for (full in exactCandidates) {
                    if (full.length > 19) continue
                    val anchorLen = min(full.length - 1, max(3, leadingJoined.firstOrNull()?.length ?: 3) + 1)
                    if (anchorLen <= 0 || anchorLen >= full.length) continue
                    val anchor = full.substring(0, anchorLen)
                    val rKey = "$anchor|${full.length}"
                    if (seenRange.add(rKey)) {
                        Wugniu.packT9PrefixRange(anchor, full.length)?.let { r ->
                            ranges.add(r)
                        }
                        if (ranges.size >= 14) break
                    }
                }
                for ((lo, hi) in ranges) {
                    t9State.db.query(
                        "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_wugniu BETWEEN ? AND ? ORDER BY score DESC LIMIT 64",
                        listOf(SQLiteDatabase.Value.Int64Val(lo), SQLiteDatabase.Value.Int64Val(hi))
                    ) { row ->
                        val (e, sylCount) = decodeT9Row(row, t9State) ?: return@query
                        if (sylCount != k) return@query
                        if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                        if (!matchesAtoms(atoms, e.reading, e.text)) return@query
                        val cur = byText[e.text]
                        if (cur == null || e.score > cur.score) byText[e.text] = e
                    }
                }
            }
        }
    } else {
        val fuzzySets = atoms.map { atom ->
            matchingDbSyllablesForAtom(atom, t9Index).mapTo(HashSet()) { Wugniu.fuzzySyllable(it) }
        }
        var joined = listOf("")
        for (fs in fuzzySets) {
            val next = ArrayList<String>()
            for (p in joined) {
                for (f in fs) next.add(p + f)
            }
            joined = next.take(24)
        }
        for (fk in joined) {
            db.query(
                "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE fuzzy_key = ? AND syllable_count = ? ORDER BY score DESC LIMIT 64",
                listOf(SQLiteDatabase.Value.Text(fk), SQLiteDatabase.Value.IntVal(k))
            ) { row ->
                val e = filterAndScoreDomain(NaviLexiconEngine.Entry(row)) ?: return@query
                if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                if (!matchesAtoms(atoms, e.reading, e.text)) return@query
                val cur = byText[e.text]
                if (cur == null || e.score > cur.score) byText[e.text] = e
            }
        }
    }

    var result = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })
    val coinedHits = matchingT9CoinedEntriesLocked(atoms, toneReqs)
    if (coinedHits.isNotEmpty()) {
        val seenTexts = coinedHits.mapTo(HashSet()) { it.text }
        result = coinedHits + result.filter { seenTexts.add(it.text) }
    }
    return if (result.size > limit) result.take(limit) else result
}

private fun NaviLexiconEngine.t9AcronymWords(
    digits: List<Char>,
    limit: Int
): List<NaviLexiconEngine.Entry> {
    val k = digits.size
    if (k !in 2..5) return emptyList()
    val state = ensureT9DatabaseLocked() ?: return emptyList()
    val t9Index = t9PhonologyIndex
    val strictReqs = if (_options.usesStrictToneInput) {
        List(k) { NaviLexiconEngine.ToneRequirement.REQUIRE_NON_TONE1 }
    } else {
        emptyList()
    }

    val digitSylSets = digits.map { d -> t9Index.prefixDigitsToDbSyllables[d.toString()] ?: emptySet() }
    if (digitSylSets.any { it.isEmpty() }) return emptyList()

    val rawDigitStr = digits.joinToString("")
    val primaryKey = Wugniu.packT9Key(rawDigitStr)
    val byText = HashMap<String, NaviLexiconEngine.Entry>()

    val verifyAndStore: (SQLiteDatabase.Row) -> Unit = verify@{ row ->
        val (e, sylCount) = decodeT9Row(row, state) ?: return@verify
        if (sylCount != k) return@verify
        if (!matchesToneRequirements(strictReqs, e.yinping)) return@verify
        val syls = e.reading.split(" ").filter { it.isNotEmpty() }
        if (syls.size != k) return@verify
        for (idx in 0 until k) {
            if (!digitSylSets[idx].contains(syls[idx])) return@verify
        }
        val cur = byText[e.text]
        if (cur == null || e.score > cur.score) byText[e.text] = e
    }

    if (_options.scheme == RomanizationScheme.QIAN_NAIRONG) {
        state.db.query(
            "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_init_qian = ? ORDER BY score DESC LIMIT 48",
            listOf(SQLiteDatabase.Value.Int64Val(primaryKey)),
            verifyAndStore
        )
        state.db.query(
            "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_init = ? ORDER BY score DESC LIMIT 48",
            listOf(SQLiteDatabase.Value.Int64Val(primaryKey)),
            verifyAndStore
        )
    } else {
        val candidateKeys = if (_options.scheme == RomanizationScheme.YAHWE || _options.usesPalatalNasalShorthand) {
            var variants = listOf("")
            for (d in digits) {
                val alts = when {
                    d == '6' -> listOf('6', '4')
                    d == '7' && _options.scheme == RomanizationScheme.YAHWE -> listOf('7', '3')
                    else -> listOf(d)
                }
                val next = ArrayList<String>()
                for (p in variants) {
                    for (a in alts) next.add(p + a)
                }
                variants = next.take(8)
            }
            variants.mapTo(LinkedHashSet()) { Wugniu.packT9Key(it) }.toList()
        } else {
            listOf(primaryKey)
        }
        for (ck in candidateKeys) {
            state.db.query(
                "SELECT text, rdg, score, yinping, fw_id, dom_id, curated FROM t9_entry WHERE k_init = ? ORDER BY score DESC LIMIT 48",
                listOf(SQLiteDatabase.Value.Int64Val(ck)),
                verifyAndStore
            )
        }
    }

    val result = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })
    return if (result.size > limit) result.take(limit) else result
}

private fun NaviLexiconEngine.matchingT9CoinedEntriesLocked(
    atoms: List<T9SpanAtom>,
    toneReqs: List<NaviLexiconEngine.ToneRequirement>
): List<NaviLexiconEngine.Entry> {
    val k = atoms.size
    if (k !in 2..5) return emptyList()
    refreshCoinedIndexIfNeededLocked()
    val bucket = cachedCoinedByCount[k]
    if (bucket.isNullOrEmpty()) return emptyList()
    return bucket.filter { e ->
        matchesToneRequirements(toneReqs, e.yinping) && matchesAtoms(atoms, e.reading, e.text)
    }
}

// MARK: - T9 UserMemory Validation

internal fun NaviLexiconEngine.matchesT9MemoryInput(
    input: String,
    entryReading: String,
    entryText: String
): Boolean {
    val syls = entryReading.split(" ").filter { it.isNotEmpty() }
    if (syls.isEmpty()) return false
    val parsed = T9ParsedInput(input, activeSyllabifier)
    val uCount = parsed.units.size
    if (uCount <= 0) return false

    val chars = entryText.toCodePointStrings()
    val aligned = chars.size == syls.size
    val m = syls.size

    val dp = Array(m + 1) { BooleanArray(uCount + 1) }
    dp[0][0] = true

    for (sIdx in 0 until m) {
        val entrySyl = syls[sIdx]
        val ch = if (aligned) chars[sIdx] else null
        for (uIdx in 0 until uCount) {
            if (!dp[sIdx][uIdx]) continue
            when (val kind = parsed.units[uIdx].kind) {
                is T9InputUnit.Kind.Alpha -> {
                    if (atomMatchesEntrySyllable(T9SpanAtom.Alpha(kind.word), entrySyl, ch)) {
                        dp[sIdx + 1][uIdx + 1] = true
                    }
                }
                is T9InputUnit.Kind.Digit -> {
                    val digits = StringBuilder(6)
                    val maxEnd = min(uCount, uIdx + 6)
                    for (endU in (uIdx + 1)..maxEnd) {
                        val dKind = parsed.units[endU - 1].kind as? T9InputUnit.Kind.Digit ?: break
                        digits.append(dKind.ch)
                        val sub = digits.toString()
                        if (atomMatchesEntrySyllable(T9SpanAtom.T9Complete(sub), entrySyl, ch) ||
                            ((endU == uCount || digits.length == 1) && atomMatchesEntrySyllable(T9SpanAtom.T9Prefix(sub), entrySyl, ch))
                        ) {
                            dp[sIdx + 1][endU] = true
                        }
                        if (parsed.units[endU - 1].forcedAfter) break
                    }
                }
            }
        }
    }
    return dp[m][uCount]
}

// MARK: - Mandarin T9 Reverse Lookup

internal fun NaviLexiconEngine.matchesMandarinT9MemoryInput(input: String, pinyin: String): Boolean {
    val syls = pinyin.lowercase().split(" ").filter { it.isNotEmpty() }
    if (syls.isEmpty()) return false
    val parsed = T9ParsedInput(input, pinyinInputSyllabifier)
    val uCount = parsed.units.size
    if (uCount <= 0) return false

    val m = syls.size
    val dp = Array(m + 1) { BooleanArray(uCount + 1) }
    dp[0][0] = true

    for (sIdx in 0 until m) {
        val pySyl = syls[sIdx]
        for (uIdx in 0 until uCount) {
            if (!dp[sIdx][uIdx]) continue
            when (val kind = parsed.units[uIdx].kind) {
                is T9InputUnit.Kind.Alpha -> {
                    if (mandarinAtomMatches(T9SpanAtom.Alpha(kind.word), pySyl)) {
                        dp[sIdx + 1][uIdx + 1] = true
                    }
                }
                is T9InputUnit.Kind.Digit -> {
                    val digits = StringBuilder(6)
                    val maxEnd = min(uCount, uIdx + 6)
                    for (endU in (uIdx + 1)..maxEnd) {
                        val dKind = parsed.units[endU - 1].kind as? T9InputUnit.Kind.Digit ?: break
                        digits.append(dKind.ch)
                        val sub = digits.toString()
                        if (mandarinAtomMatches(T9SpanAtom.T9Complete(sub), pySyl) ||
                            ((endU == uCount || digits.length == 1) && mandarinAtomMatches(T9SpanAtom.T9Prefix(sub), pySyl))
                        ) {
                            dp[sIdx + 1][endU] = true
                        }
                        if (parsed.units[endU - 1].forcedAfter) break
                    }
                }
            }
        }
    }
    return dp[m][uCount]
}

private fun NaviLexiconEngine.matchingMandarinT9CoinedEntriesLocked(
    atoms: List<T9SpanAtom>
): List<NaviLexiconEngine.MandarinPart> {
    val k = atoms.size
    if (k !in 2..5) return emptyList()
    refreshCoinedIndexIfNeededLocked()
    val bucket = cachedMandarinCoinedByCount[k]
    if (bucket.isNullOrEmpty()) return emptyList()
    return bucket.filter { part ->
        val syls = part.pinyin.split(" ").filter { it.isNotEmpty() }
        if (syls.size != k) return@filter false
        for (idx in 0 until k) {
            if (!mandarinAtomMatches(atoms[idx], syls[idx])) return@filter false
        }
        true
    }
}

internal fun NaviLexiconEngine.computeMandarinT9ReverseLookup(input: String, limit: Int): LookupResult {
    val parsed = T9ParsedInput(input, pinyinInputSyllabifier)
    val uCount = parsed.units.size
    if (uCount <= 0) return LookupResult()

    val opts = _options
    val mdIndex = mandarinT9Index
    val fullRaw = parsed.rawString
    val syllableOptions = buildT9SyllableOptions(parsed.firstDigitChunk, mdIndex)

    val edgesByStart = buildMandarinT9Edges(parsed, mdIndex)
    val spansByStart = buildT9WordSpans(uCount, edgesByStart, parsed, mdIndex)

    val out = ArrayList<Candidate>()
    val seen = HashSet<String>()
    val mandarinTriggers = ArrayList<String>()

    fun add(c: Candidate, trigger: Boolean = false) {
        if (seen.add(c.text)) {
            out.add(c)
            if (trigger && mandarinTriggers.size < 4) {
                mandarinTriggers.add(c.traditionalText)
            }
        }
    }

    fun makeCandidate(part: NaviLexiconEngine.MandarinPart, matched: String): Candidate = Candidate(
        text = if (opts.script == ScriptOutput.SIMPLIFIED) part.simp else part.text,
        traditionalText = part.text,
        reading = part.pinyin,
        matchedInput = matched,
        kind = CandidateKind.Mandarin,
        isUserMemory = part.isUserMemory
    )

    val normMdSelectionKey: String? = run {
        val cleaned = parsed.raw.filter { it in 'a'..'z' || it in '2'..'9' }.joinToString("")
        if (cleaned.isEmpty()) null else if (parsed.hasAnyDigits) "mdt9:$cleaned" else "md:$cleaned"
    }
    val mdT9Boosts = if (normMdSelectionKey != null) memory.selectionPreferenceBoosts(normMdSelectionKey) else emptyMap()

    val fullSpans = spansByStart[0].filter { it.endUnit == uCount }
    val exactFullParts = ArrayList<NaviLexiconEngine.MandarinPart>()
    val exactSeen = HashSet<String>()
    for (sp in fullSpans) {
        for (coined in matchingMandarinT9CoinedEntriesLocked(sp.atoms)) {
            val sb = mdT9Boosts["text:${coined.text}"] ?: 0
            val adjusted = coined.copy(score = coined.score - sp.penalty + sb)
            if (exactSeen.add(adjusted.text)) {
                exactFullParts.add(adjusted)
            }
        }
        val fetchCap = if (sp.atoms.size == 1) max(limit, 256) else 24
        val hits = t9MandarinWords(
            atoms = sp.atoms,
            isSingleUnitInput = uCount == 1,
            limit = fetchCap
        )
        for (item in hits) {
            val sb = mdT9Boosts["text:${item.text}"] ?: 0
            val adjusted = if (sp.penalty != 0 || sb != 0) item.copy(score = item.score - sp.penalty + sb) else item
            if (exactSeen.add(adjusted.text)) {
                exactFullParts.add(adjusted)
            }
        }
    }
    if (exactFullParts.size > 1 && (fullSpans.size > 1 || mdT9Boosts.isNotEmpty())) {
        exactFullParts.sortByDescending { it.score }
    }

    var sentencePaths = evaluateMandarinT9Viterbi(uCount, spansByStart)
    if (mdT9Boosts.isNotEmpty()) {
        sentencePaths = sentencePaths.map { path ->
            val trad = path.parts.joinToString("") { it.text }
            val sb = mdT9Boosts["text:$trad"] ?: 0
            if (sb != 0) path.copy(score = path.score + sb) else path
        }.sortedByDescending { it.score }
    }

    var acronymParts: List<NaviLexiconEngine.MandarinPart> = if (parsed.isPureDigitsWithoutTone && uCount in 2..5) {
        t9MandarinAcronymWords(parsed.firstDigitChunk, 16)
    } else {
        emptyList()
    }
    if (mdT9Boosts.isNotEmpty() && acronymParts.isNotEmpty()) {
        acronymParts = acronymParts.map { ac ->
            val sb = mdT9Boosts["text:${ac.text}"] ?: 0
            if (sb != 0) ac.copy(score = ac.score + sb) else ac
        }.sortedByDescending { it.score }
    }

    val bestExactScore: Int = exactFullParts.firstOrNull()?.let { top ->
        val substantialSyls = top.pinyin.split(" ").count { it.length >= 2 }
        top.score - segmentPenalty + 5_500 * max(0, substantialSyls - 1)
    } ?: (Int.MIN_VALUE / 4)
    val bestPath = sentencePaths.firstOrNull()
    val bestPathScore = bestPath?.score ?: (Int.MIN_VALUE / 4)

    if (bestPath != null && bestPath.parts.size >= 2 && bestPathScore > bestExactScore + 400) {
        for (path in sentencePaths) {
            if (path.parts.size < 2) continue
            val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
            val trad = path.parts.joinToString("") { it.text }
            val py = path.parts.joinToString(" ") { it.pinyin }
            add(Candidate(text = text, traditionalText = trad, reading = py, matchedInput = fullRaw, kind = CandidateKind.Mandarin), trigger = true)
        }
        for (part in exactFullParts.take(if (uCount <= 4) exactFullParts.size else 16)) {
            add(makeCandidate(part, fullRaw), trigger = true)
        }
    } else if (exactFullParts.isNotEmpty()) {
        val cap = if (fullSpans.all { it.atoms.size == 1 }) exactFullParts.size else 16
        for (part in exactFullParts.take(cap)) {
            add(makeCandidate(part, fullRaw), trigger = true)
        }
        for (path in sentencePaths) {
            if (path.parts.size < 2) continue
            val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
            val trad = path.parts.joinToString("") { it.text }
            val py = path.parts.joinToString(" ") { it.pinyin }
            add(Candidate(text = text, traditionalText = trad, reading = py, matchedInput = fullRaw, kind = CandidateKind.Mandarin), trigger = true)
        }
    } else {
        for (path in sentencePaths) {
            if (path.parts.size < 2) continue
            val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
            val trad = path.parts.joinToString("") { it.text }
            val py = path.parts.joinToString(" ") { it.pinyin }
            add(Candidate(text = text, traditionalText = trad, reading = py, matchedInput = fullRaw, kind = CandidateKind.Mandarin), trigger = true)
        }
    }

    if (parsed.isPureDigitsWithoutTone && uCount >= 4) {
        val hasExactFullMd = exactFullParts.isNotEmpty()
        val hasStrongMultiMd = hasExactFullMd || (bestPath?.parts?.any { it.pinyin.contains(' ') && it.score >= 6_500 } == true)
        val hasStrongAcronym = uCount in 2..5 && (acronymParts.firstOrNull()?.score ?: 0) >= 8_000
        val digitsStr = parsed.firstDigitChunk.joinToString("")
        val engHits = lookupEnglishT9WordsLocked(digitsStr, 2)
        val topEng = engHits.firstOrNull()
        if (topEng != null) {
            val engCand = Candidate(
                text = topEng.display,
                traditionalText = topEng.display,
                reading = topEng.display,
                matchedInput = fullRaw,
                kind = CandidateKind.English
            )
            if (!hasStrongMultiMd && !hasStrongAcronym && (topEng.rank <= 4_500 || topEng.isCanonicalSpecial)) {
                out.removeAll { it.text == engCand.text }
                out.add(0, engCand)
                seen.add(engCand.text)
            } else if (seen.add(engCand.text)) {
                out.add(min(out.size, 5), engCand)
            }
            for (secondHit in engHits.drop(1)) {
                if (seen.add(secondHit.display)) {
                    val secondCand = Candidate(
                        text = secondHit.display,
                        traditionalText = secondHit.display,
                        reading = secondHit.display,
                        matchedInput = fullRaw,
                        kind = CandidateKind.English
                    )
                    out.add(min(out.size, 6), secondCand)
                }
            }
        } else if (uCount >= 5 && !hasStrongMultiMd && !hasStrongAcronym) {
            for (prefHit in lookupEnglishT9PrefixLocked(digitsStr, 2)) {
                add(
                    Candidate(
                        text = prefHit.display,
                        traditionalText = prefHit.display,
                        reading = prefHit.display,
                        matchedInput = fullRaw,
                        kind = CandidateKind.English
                    )
                )
            }
        }
    }

    if (acronymParts.isNotEmpty()) {
        if (out.isEmpty()) {
            for ((i, ac) in acronymParts.withIndex()) {
                add(makeCandidate(ac, fullRaw), trigger = i < 2)
            }
        } else {
            val headAcronyms = ArrayList<Candidate>()
            val tailAcronyms = ArrayList<Candidate>()
            for (ac in acronymParts) {
                val acDisp = if (opts.script == ScriptOutput.SIMPLIFIED) ac.simp else ac.text
                if (seen.contains(acDisp)) continue
                val c = makeCandidate(ac, fullRaw)
                if (seen.add(c.text)) {
                    if (headAcronyms.size < 8) {
                        headAcronyms.add(c)
                        if (mandarinTriggers.size < 4) mandarinTriggers.add(c.traditionalText)
                    } else {
                        tailAcronyms.add(c)
                    }
                }
            }
            if (headAcronyms.isNotEmpty()) {
                out.addAll(min(4, out.size), headAcronyms)
            }
            out.addAll(tailAcronyms)
        }
    }

    if (uCount >= 2) {
        if (bestPath != null && bestPath.parts.size >= 2) {
            for ((idx, part) in bestPath.parts.dropLast(1).withIndex()) {
                val endU = bestPath.unitEnds[idx]
                if (endU <= 0 || endU >= uCount) continue
                val matched = parsed.rawPrefix(endU)
                if (idx == 0) {
                    add(makeCandidate(part, matched))
                }
            }
        }
        val prefixSpans = spansByStart[0]
            .filter { it.endUnit < uCount && it.penalty == 0 }
            .sortedWith { lhs, rhs ->
                if (lhs.endUnit != rhs.endUnit) rhs.endUnit.compareTo(lhs.endUnit)
                else rhs.atoms.size.compareTo(lhs.atoms.size)
            }
        for (sp in prefixSpans) {
            val matched = parsed.rawPrefix(sp.endUnit)
            val pLimit = if (sp.atoms.size == 1) 96 else 12
            for (part in t9MandarinWords(sp.atoms, false, pLimit)) {
                add(makeCandidate(part, matched))
            }
        }
    }

    val topPrimary = out.firstOrNull { it.matchedInput == fullRaw && !it.isEmoji }
    val resolvedPreedit = if (topPrimary?.kind == CandidateKind.English) {
        topPrimary.text.lowercase().replace("'", "").take(uCount)
    } else {
        formatMandarinT9Preedit(
            primaryCandidate = topPrimary,
            parsed = parsed,
            mdIndex = mdIndex
        )
    }

    val finalCandidates = out.take(limit).toMutableList()
    annotateMandarinCandidateWuReadingsLocked(finalCandidates)
    return LookupResult(
        candidates = finalCandidates,
        preedit = resolvedPreedit,
        syllableOptions = syllableOptions
    )
}

private fun buildMandarinT9Edges(
    parsed: T9ParsedInput,
    mdIndex: T9PhonologyIndex
): List<List<T9SyllableEdge>> {
    val uCount = parsed.units.size
    val edges = ArrayList<List<T9SyllableEdge>>(uCount)
    for (i in 0 until uCount) {
        when (val kind = parsed.units[i].kind) {
            is T9InputUnit.Kind.Alpha -> {
                edges.add(listOf(T9SyllableEdge(i, i + 1, T9SpanAtom.Alpha(kind.word), NaviLexiconEngine.ToneRequirement.ANY)))
            }
            is T9InputUnit.Kind.Digit -> {
                val digits = StringBuilder(6)
                val completeList = ArrayList<T9SyllableEdge>()
                val prefixList = ArrayList<T9SyllableEdge>()
                val maxJ = min(uCount, i + 6)
                for (j in (i + 1)..maxJ) {
                    val dKind = parsed.units[j - 1].kind as? T9InputUnit.Kind.Digit ?: break
                    digits.append(dKind.ch)
                    val sub = digits.toString()
                    val lastU = parsed.units[j - 1]
                    val isComplete = mdIndex.digitsToDbSyllables.containsKey(sub)
                    if (isComplete) {
                        completeList.add(T9SyllableEdge(i, j, T9SpanAtom.T9Complete(sub), NaviLexiconEngine.ToneRequirement.ANY))
                    }
                    val isAtBoundaryOrEnd = (j == uCount) || lastU.forcedAfter
                    if (isAtBoundaryOrEnd && mdIndex.prefixDigitsToDbSyllables.containsKey(sub)) {
                        val topCompleteScore = mdIndex.digitsTopSingleScore[sub] ?: 0
                        if (!isComplete || j == uCount || topCompleteScore < 8_000) {
                            prefixList.add(T9SyllableEdge(i, j, T9SpanAtom.T9Prefix(sub), NaviLexiconEngine.ToneRequirement.ANY))
                        }
                    }
                    if (lastU.forcedAfter) break
                }
                edges.add(completeList.asReversed() + prefixList.asReversed())
            }
        }
    }
    return edges
}

private data class MandarinT9EvaluatedPath(
    val score: Int,
    val parts: List<NaviLexiconEngine.MandarinPart>,
    val unitEnds: List<Int>
)

private fun NaviLexiconEngine.evaluateMandarinT9Viterbi(
    uCount: Int,
    spansByStart: List<List<T9LatticeSpan>>
): List<MandarinT9EvaluatedPath> {
    if (uCount < 2) return emptyList()
    val beamSize = 3
    val best = Array(uCount + 1) { ArrayList<MandarinT9EvaluatedPath>() }
    best[0].add(MandarinT9EvaluatedPath(0, emptyList(), emptyList()))

    for (i in 0 until uCount) {
        if (best[i].isEmpty()) continue
        val countByEnd = HashMap<Int, Int>()
        val orderedSpans = spansByStart[i].sortedWith { lhs, rhs ->
            if (lhs.penalty != rhs.penalty) lhs.penalty.compareTo(rhs.penalty)
            else lhs.atoms.size.compareTo(rhs.atoms.size)
        }
        for (sp in orderedSpans) {
            val used = countByEnd[sp.endUnit] ?: 0
            if (used >= 3) continue
            val k = sp.atoms.size
            val hasPrefix = sp.atoms.any { it is T9SpanAtom.T9Prefix }
            val recallLimit = if (hasPrefix) 2 else if (k == 1) 8 else 4
            val items = t9MandarinWords(sp.atoms, false, recallLimit)
            if (items.isEmpty()) continue
            countByEnd[sp.endUnit] = used + 1

            for (base in best[i]) {
                var bestItem: Pair<Int, NaviLexiconEngine.MandarinPart>? = null
                for (item in items) {
                    var bonus = if (k >= 2) 5_500 * (k - 1) else 0
                    if (i == 0 && NaviLexiconEngine.pronouns.contains(item.text)) bonus += 1_500
                    val prev = base.parts.lastOrNull()
                    if (prev != null) {
                        if (NaviLexiconEngine.pronouns.contains(prev.text) &&
                            (NaviLexiconEngine.transitivePredicates.contains(item.text) || NaviLexiconEngine.commonPredicates.contains(item.text))
                        ) {
                            bonus += 2_800
                        }
                        if (NaviLexiconEngine.transitivePredicates.contains(prev.text) && NaviLexiconEngine.pronouns.contains(item.text)) {
                            bonus += 3_200
                        }
                    }
                    val s = base.score + item.score - segmentPenalty - sp.penalty + bonus
                    if (bestItem == null || s > bestItem.first) {
                        bestItem = s to item
                    }
                }
                if (bestItem != null) {
                    best[sp.endUnit].add(
                        MandarinT9EvaluatedPath(
                            score = bestItem.first,
                            parts = base.parts + bestItem.second,
                            unitEnds = base.unitEnds + sp.endUnit
                        )
                    )
                }
            }
            if (best[sp.endUnit].size > beamSize * 2) {
                best[sp.endUnit].sortByDescending { it.score }
                val dedup = ArrayList<MandarinT9EvaluatedPath>(beamSize)
                val seenTxt = HashSet<String>()
                for (p in best[sp.endUnit]) {
                    if (seenTxt.add(p.parts.joinToString("") { it.text })) {
                        dedup.add(p)
                        if (dedup.size >= beamSize) break
                    }
                }
                best[sp.endUnit].clear()
                best[sp.endUnit].addAll(dedup)
            }
        }
    }
    best[uCount].sortByDescending { it.score }
    val finals = ArrayList<MandarinT9EvaluatedPath>(beamSize)
    val seenTxt = HashSet<String>()
    for (p in best[uCount]) {
        if (seenTxt.add(p.parts.joinToString("") { it.text })) {
            finals.add(p)
            if (finals.size >= beamSize) break
        }
    }
    return finals
}

private fun NaviLexiconEngine.matchingMandarinSyls(
    atom: T9SpanAtom,
    mdIndex: T9PhonologyIndex
): Set<String> = when (atom) {
    is T9SpanAtom.Alpha -> {
        val s = atom.s
        val exact = mandarinInputToSyls[s]
        if (s.length >= 2 && !exact.isNullOrEmpty()) {
            exact
        } else {
            val out = HashSet<String>(exact ?: emptySet())
            if (out.isEmpty() || s.length == 1) {
                mandarinInitialToSyls[s]?.let { out.addAll(it) }
            }
            if (out.isEmpty()) {
                for (py in mandarinInputToSyls.keys) {
                    if (py.startsWith(s)) out.add(py)
                }
            }
            out
        }
    }
    is T9SpanAtom.T9Complete -> mdIndex.digitsToDbSyllables[atom.d] ?: emptySet()
    is T9SpanAtom.T9Prefix -> mdIndex.prefixDigitsToDbSyllables[atom.d] ?: emptySet()
}

private fun NaviLexiconEngine.mandarinAtomMatches(atom: T9SpanAtom, pySyl: String): Boolean = when (atom) {
    is T9SpanAtom.Alpha -> {
        val s = atom.s
        if (pySyl == s) true
        else if (s.length >= 2 && mandarinInputToSyls.containsKey(s)) false
        else pySyl.startsWith(s)
    }
    is T9SpanAtom.T9Complete -> Wugniu.toT9Digits(pySyl) == atom.d
    is T9SpanAtom.T9Prefix -> Wugniu.toT9Digits(pySyl).startsWith(atom.d)
}

private fun NaviLexiconEngine.decodeMandarinT9Row(
    row: SQLiteDatabase.Row,
    state: T9DatabaseState
): Pair<NaviLexiconEngine.MandarinPart, Int>? {
    val (decodedReading, decodedCount) = row.decodeSyllables(1, state.pinyinVocab)
    if (decodedCount <= 0 || decodedReading.isEmpty()) return null
    val dom = row.optionalInt(3)?.let { state.domainById[it] }
    val adjScore = filterAndScoreMandarinDomain(score = row.int(2), domain = dom) ?: return null
    val text = row.string(0)
    return NaviLexiconEngine.MandarinPart(
        text = text,
        simp = converter.toSimplified(text),
        pinyin = decodedReading,
        score = adjScore
    ) to decodedCount
}

private fun NaviLexiconEngine.t9MandarinWords(
    atoms: List<T9SpanAtom>,
    isSingleUnitInput: Boolean,
    limit: Int
): List<NaviLexiconEngine.MandarinPart> {
    if (atoms.isEmpty()) return emptyList()
    val k = atoms.size
    val standardCap = if (k == 1) 192 else 28
    val domSuffix = _options.enabledDomains.map { it.rawValue }.sorted().joinToString(",")
    val cacheKey = "mdt9|$domSuffix|${if (isSingleUnitInput) "1u" else "mu"}|" + atoms.joinToString(",") { it.cacheToken }
    if (limit <= standardCap) {
        t9MandarinCache.get(cacheKey)?.let { cached ->
            return if (cached.size > limit) cached.take(limit) else cached
        }
    }

    val state = ensureT9DatabaseLocked()
    val hasT9Md = state != null && state.pinyinVocab.isNotEmpty()
    val mdIndex = mandarinT9Index
    val byText = HashMap<String, NaviLexiconEngine.MandarinPart>()

    if (k == 1) {
        val matchingSyls = HashSet<String>(matchingMandarinSyls(atoms[0], mdIndex))
        val exactSyls = matchingSyls.toSet()
        val firstAtom = atoms[0]
        if (firstAtom is T9SpanAtom.T9Complete && isSingleUnitInput && firstAtom.d.length == 1) {
            mdIndex.prefixDigitsToDbSyllables[firstAtom.d]?.let { matchingSyls.addAll(it) }
        }
        if (matchingSyls.isEmpty()) return emptyList()

        if (hasT9Md) {
            val nonNullState = state!!
            val digitBuckets = matchingSyls.mapTo(HashSet()) { Wugniu.toT9Digits(it) }
                .filter { it.isNotEmpty() }
                .sorted()
            for (dbk in digitBuckets) {
                val packed = Wugniu.packT9Key(dbk)
                nonNullState.db.query(
                    "SELECT text, py, score, dom_id FROM t9_mandarin WHERE k_py = ? AND dom_id IS NULL ORDER BY score DESC LIMIT 192",
                    listOf(SQLiteDatabase.Value.Int64Val(packed))
                ) { row ->
                    val (part, scnt) = decodeMandarinT9Row(row, nonNullState) ?: return@query
                    if (scnt != 1 || !matchingSyls.contains(part.pinyin)) return@query
                    val cur = byText[part.text]
                    if (cur == null || part.score > cur.score) byText[part.text] = part
                }
            }
        } else {
            for (py in matchingSyls.sorted()) {
                db.query(
                    "SELECT text, COALESCE(simp, text), pinyin, score FROM mandarin WHERE pinyin = ? AND domain IS NULL ORDER BY score DESC LIMIT 64",
                    listOf(SQLiteDatabase.Value.Text(py))
                ) { row ->
                    val p = NaviLexiconEngine.MandarinPart(row.string(0), row.string(1), row.string(2), row.int(3))
                    val cur = byText[p.text]
                    if (cur == null || p.score > cur.score) byText[p.text] = p
                }
            }
        }
        var sorted = byText.values.sortedByDescending { it.score }
        if (exactSyls.isNotEmpty() && exactSyls.size < matchingSyls.size && firstAtom is T9SpanAtom.Alpha) {
            val exactTop = sorted.filter { exactSyls.contains(it.pinyin) }.take(4)
            if (exactTop.isNotEmpty()) {
                val exactSet = exactTop.mapTo(HashSet()) { it.text }
                sorted = exactTop + sorted.filter { !exactSet.contains(it.text) }
            }
        }
        val stored = if (sorted.size > standardCap) sorted.take(standardCap) else sorted
        if (limit <= standardCap) t9MandarinCache.set(stored, forKey = cacheKey, cost = stored.size)
        return if (sorted.size > limit) sorted.take(limit) else sorted
    }

    if (k !in 2..6) return emptyList()
    val digitsPerPos = ArrayList<List<String>>(k)
    for (atom in atoms) {
        val syls = matchingMandarinSyls(atom, mdIndex)
        if (syls.isEmpty()) return emptyList()
        val dSet = syls.mapTo(HashSet()) { Wugniu.toT9Digits(it) }.filter { it.isNotEmpty() }.sorted()
        if (dSet.isEmpty()) return emptyList()
        digitsPerPos.add(dSet)
    }
    val isLastPrefix = atoms[k - 1] is T9SpanAtom.T9Prefix

    if (hasT9Md) {
        val s = state!!
        var leading = listOf("")
        val loopEnd = if (isLastPrefix) k - 1 else k
        for (pos in 0 until loopEnd) {
            val next = ArrayList<String>()
            for (pfx in leading) {
                for (d in digitsPerPos[pos]) next.add(pfx + d)
            }
            leading = next.take(if (isLastPrefix) 8 else 24)
        }

        val checkAndInsert: (SQLiteDatabase.Row) -> Unit = check@{ row ->
            val (part, scnt) = decodeMandarinT9Row(row, s) ?: return@check
            if (scnt != k) return@check
            val syls = part.pinyin.split(" ").filter { it.isNotEmpty() }
            if (syls.size != k) return@check
            for (idx in 0 until k) {
                if (!mandarinAtomMatches(atoms[idx], syls[idx])) return@check
            }
            val cur = byText[part.text]
            if (cur == null || part.score > cur.score) byText[part.text] = part
        }

        if (!isLastPrefix) {
            val queryCap = max(limit * 4, 48)
            for (fullDigits in leading) {
                if (fullDigits.isEmpty()) continue
                val packed = Wugniu.packT9Key(fullDigits)
                state.db.query(
                    "SELECT text, py, score, dom_id FROM t9_mandarin WHERE k_py = ? ORDER BY score DESC LIMIT ?",
                    listOf(SQLiteDatabase.Value.Int64Val(packed), SQLiteDatabase.Value.IntVal(queryCap)),
                    checkAndInsert
                )
            }
        } else {
            val exactCandidates = ArrayList<String>()
            for (pfx in leading) {
                for (td in digitsPerPos[k - 1]) exactCandidates.add(pfx + td)
            }
            if (exactCandidates.size <= 24) {
                for (fullDigits in exactCandidates) {
                    val packed = Wugniu.packT9Key(fullDigits)
                    state.db.query(
                        "SELECT text, py, score, dom_id FROM t9_mandarin WHERE k_py = ? ORDER BY score DESC LIMIT 32",
                        listOf(SQLiteDatabase.Value.Int64Val(packed)),
                        checkAndInsert
                    )
                }
            } else {
                val ranges = ArrayList<Pair<Long, Long>>()
                val seenR = HashSet<String>()
                for (full in exactCandidates) {
                    if (full.length > 19) continue
                    val anchorLen = min(full.length - 1, max(3, leading.firstOrNull()?.length ?: 3) + 1)
                    if (anchorLen <= 0 || anchorLen >= full.length) continue
                    val anchor = full.substring(0, anchorLen)
                    if (seenR.add("$anchor|${full.length}")) {
                        Wugniu.packT9PrefixRange(anchor, full.length)?.let { ranges.add(it) }
                        if (ranges.size >= 14) break
                    }
                }
                for ((lo, hi) in ranges) {
                    state.db.query(
                        "SELECT text, py, score, dom_id FROM t9_mandarin WHERE k_py BETWEEN ? AND ? ORDER BY score DESC LIMIT 64",
                        listOf(SQLiteDatabase.Value.Int64Val(lo), SQLiteDatabase.Value.Int64Val(hi)),
                        checkAndInsert
                    )
                }
            }
        }
    }

    val sorted = byText.values.sortedByDescending { it.score }
    val stored = if (sorted.size > standardCap) sorted.take(standardCap) else sorted
    if (limit <= standardCap) t9MandarinCache.set(stored, forKey = cacheKey, cost = stored.size)
    return if (sorted.size > limit) sorted.take(limit) else sorted
}

private fun NaviLexiconEngine.t9MandarinAcronymWords(
    digits: List<Char>,
    limit: Int
): List<NaviLexiconEngine.MandarinPart> {
    val k = digits.size
    if (k !in 2..5) return emptyList()
    val state = ensureT9DatabaseLocked() ?: return emptyList()
    if (state.pinyinVocab.isEmpty()) return emptyList()
    val packed = Wugniu.packT9Key(digits.joinToString(""))
    val byText = HashMap<String, NaviLexiconEngine.MandarinPart>()
    state.db.query(
        "SELECT text, py, score, dom_id FROM t9_mandarin WHERE k_init = ? ORDER BY score DESC LIMIT 48",
        listOf(SQLiteDatabase.Value.Int64Val(packed))
    ) { row ->
        val (part, scnt) = decodeMandarinT9Row(row, state) ?: return@query
        if (scnt != k) return@query
        val cur = byText[part.text]
        if (cur == null || part.score > cur.score) byText[part.text] = part
    }
    val sorted = byText.values.sortedByDescending { it.score }
    return if (sorted.size > limit) sorted.take(limit) else sorted
}

private fun NaviLexiconEngine.formatMandarinT9Preedit(
    primaryCandidate: Candidate?,
    parsed: T9ParsedInput,
    mdIndex: T9PhonologyIndex
): String {
    val uCount = parsed.units.size
    if (uCount <= 0) return ""

    if (primaryCandidate != null && primaryCandidate.reading.isNotEmpty()) {
        val pySyls = primaryCandidate.reading.split(" ").filter { it.isNotEmpty() }
        val m = pySyls.size
        if (m > 0 && uCount >= m) {
            val isAcronymLength = m == uCount
            data class Step(val prevUnit: Int, val text: String, val manualAposCount: Int)
            val inf = Int.MAX_VALUE / 4
            val dp = Array(m + 1) { IntArray(uCount + 1) { inf } }
            val back = Array(m + 1) { arrayOfNulls<Step>(uCount + 1) }
            dp[0][0] = 0

            for (sIdx in 0 until m) {
                val py = pySyls[sIdx]
                val pyDigits = Wugniu.toT9Digits(py)
                for (uStart in sIdx until uCount) {
                    if (dp[sIdx][uStart] >= inf) continue
                    when (val kind = parsed.units[uStart].kind) {
                        is T9InputUnit.Kind.Alpha -> {
                            val word = kind.word
                            if (!mandarinAtomMatches(T9SpanAtom.Alpha(word), py)) continue
                            val extraApos = max(0, parsed.units[uStart].aposCountAfter - 1)
                            if (dp[sIdx][uStart] < dp[sIdx + 1][uStart + 1]) {
                                dp[sIdx + 1][uStart + 1] = dp[sIdx][uStart]
                                back[sIdx + 1][uStart + 1] = Step(uStart, word, extraApos)
                            }
                        }
                        is T9InputUnit.Kind.Digit -> {
                            val digits = StringBuilder(6)
                            val maxEnd = min(uCount, uStart + 6)
                            for (uEnd in (uStart + 1)..maxEnd) {
                                val dKind = parsed.units[uEnd - 1].kind as? T9InputUnit.Kind.Digit ?: break
                                digits.append(dKind.ch)
                                val sub = digits.toString()
                                val lastU = parsed.units[uEnd - 1]
                                val allowsPrefix = (uEnd == uCount) || lastU.forcedAfter || (digits.length == 1 && isAcronymLength)
                                if (pyDigits == sub) {
                                    if (dp[sIdx][uStart] < dp[sIdx + 1][uEnd]) {
                                        dp[sIdx + 1][uEnd] = dp[sIdx][uStart]
                                        back[sIdx + 1][uEnd] = Step(uStart, py, lastU.aposCountAfter)
                                    }
                                } else if (allowsPrefix && pyDigits.startsWith(sub) && py.length >= sub.length) {
                                    val candCost = dp[sIdx][uStart] + 10
                                    if (candCost < dp[sIdx + 1][uEnd]) {
                                        dp[sIdx + 1][uEnd] = candCost
                                        back[sIdx + 1][uEnd] = Step(uStart, py.substring(0, sub.length), lastU.aposCountAfter)
                                    }
                                }
                                if (lastU.forcedAfter) break
                            }
                        }
                    }
                }
            }
            if (dp[m][uCount] < inf) {
                val aligned = ArrayList<Pair<String, Int>>(m)
                var curU = uCount
                var valid = true
                for (sIdx in m downTo 1) {
                    val step = back[sIdx][curU]
                    if (step == null) {
                        valid = false
                        break
                    }
                    aligned.add(step.text to step.manualAposCount)
                    curU = step.prevUnit
                }
                if (valid) {
                    aligned.reverse()
                    val out = StringBuilder(parsed.raw.size + 4)
                    for ((idx, piece) in aligned.withIndex()) {
                        if (idx > 0) {
                            val prevCnt = aligned[idx - 1].second
                            if (prevCnt > 0) {
                                repeat(prevCnt) { out.append('\'') }
                            } else {
                                out.append(' ')
                            }
                        }
                        out.append(piece.first)
                    }
                    aligned.lastOrNull()?.second?.takeIf { it > 0 }?.let { lastCnt ->
                        repeat(lastCnt) { out.append('\'') }
                    }
                    return out.toString()
                }
            }
        }
    }
    return fastT9PreeditDisplay(parsed.rawString, pinyinInputSyllabifier, mdIndex)
}
