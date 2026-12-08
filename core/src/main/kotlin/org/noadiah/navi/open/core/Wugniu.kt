package org.noadiah.navi.open.core

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Wugniu 正規化與三種拼音方案（吳語學堂 Wugniu `-q`、吳語協會 Yahwe `-h`、錢乃榮方案錢拼 `-k`）嚴格轉換。
 * 與 Tools/lexicon/wugniu_core.py 的 `index_syllable` / `fuzzy_syllable` 等價，由 wugniu_vectors.json 交叉驗證。
 */
object Wugniu {
    internal val deaccentMap: Map<Char, Char> = mapOf(
        'á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ý' to 'y',
        'ḿ' to 'm', 'ń' to 'n', 'ŕ' to 'r'
    )

    internal val accentMap: Map<Char, Char> = mapOf(
        'a' to 'á', 'e' to 'é', 'i' to 'í', 'o' to 'ó', 'u' to 'ú', 'y' to 'ý'
    )

    internal val sonorantAccentMap: Map<Char, Char> = mapOf(
        'm' to 'ḿ', 'n' to 'ń', 'r' to 'ŕ'
    )

    /**
     * 蘇州口音（`suzhouOeE`）字集：提取自 `wugniu_suwu.dict.yaml` 中所有擦音／塞擦音後具 `-oe`（上海）與 `-e`（蘇州）分歧的字（共 80 字，含擴展漢字 `𣿂` U+23FC2）。
     * 以單一 Unicode Code Point 字串集合儲存，避免 UTF-16 代理對截斷。
     */
    val suzhouOeECharacters: Set<String> = (
        "䭉催叡吹啐垂墜崔悴惙惴捶揣摧摻最椎槌槜歲毳毿水淬漼濉瀡炊焠燧猜率瑞璀瘁眭睡睢睿祟稅穗篅粹糝綏綴縗罪翠脃脆腏舍芮荽萃蕊蕤說誰諂贅追遂邃醉銳鋭錐錘鎚陲隋隧隨雖餟髓𣿂" +
            "岁税睡谁虽随遂隧穗髓锐锤坠缀赘掺籸缞说"
        ).toCodePointStrings().toSet()

    val suzhouOeECodePoints: Set<Int> = suzhouOeECharacters.map { it.codePointAt(0) }.toSet()

    /**
     * 次濁清化入聲（陰入 7 調，如「了 lheq」「呢 nheq」「咧 lhiq」「喏 nhoq」）字集：
     * 未開啟「聲調撳鈕」時允許以 `lh- / nh- / mh-` + 入聲韻尾精準打出，不混入一般陽入字。
     */
    val devoicedCheckedCharacters: Set<String> =
        "了呢咧喏啦𧻙孽搚㩉翋菈㕇𣤊𠜖𤛊𦒆".toCodePointStrings().toSet()

    internal val forcedInitials: List<Pair<String, String>> = listOf(
        "mh" to "m", "nh" to "n", "lh" to "l", "nk" to "ng", "kn" to "gn"
    )

    /** 成音節鼻音的陰平寫法（輸入別名，無論是否開啟聲調撳鈕皆接受）：mh = 陰平 m（姆）、nh = 陰平 n（嗯）。 */
    val yinpingNasalAliases: List<Pair<String, String>> = listOf("m" to "mh", "n" to "nh")

    internal val tsiedoeRules: List<Pair<String, String>> = listOf(
        "tshi" to "chi", "tsi" to "ci", "si" to "shi", "zi" to "zhi"
    )

    /** 吳語學堂完整聲母表（按長度降序）。 */
    val initialsLongestFirst: List<String> = listOf(
        "tsh", "ph", "mh", "th", "nh", "nk", "kn", "lh", "ts", "ch", "gn", "sh", "zh", "kh", "gh", "ng",
        "p", "b", "m", "f", "v", "t", "d", "n", "l", "s", "z", "c", "j", "k", "g", "h", "y", "w"
    )

    /** 錢乃榮方案（錢拼 `shanghe_xhipin`）聲母表（按長度降序）。 */
    val qianInitialsLongestFirst: List<String> = listOf(
        "bh", "dh", "gh", "jh", "xh", "hh", "fh", "sh", "yh", "wh", "ng",
        "b", "p", "m", "f", "v", "d", "t", "n", "l", "z", "c", "s", "j", "q", "x", "g", "k", "h", "y", "w"
    )

    /** 吳語學堂單打聲母表（不含協會式 ny；不含陰化記號 nh/mh/lh/nk/kn）。 */
    val standaloneInitials: List<String> = listOf(
        "tsh", "ts", "ch", "sh", "zh", "kh", "gh", "gn", "ng", "ph", "th",
        "p", "b", "m", "f", "v", "t", "d", "n", "l", "s", "z", "c", "j", "k", "g", "h", "y", "w"
    )

    private val yahweStandaloneInitials: List<String> = listOf(
        "tsh", "ts", "ch", "sh", "zh", "kh", "gh", "ny", "ng", "ph", "th",
        "p", "b", "m", "f", "v", "t", "d", "n", "l", "s", "z", "c", "j", "k", "g", "h", "y", "w"
    )

    private val yahweInitialsLongestFirst: List<String> = listOf(
        "tsh", "mh", "nh", "lh", "ts", "ch", "sh", "zh", "kh", "gh", "ny", "ng", "ph", "th",
        "p", "b", "m", "f", "v", "t", "d", "n", "l", "s", "z", "c", "j", "k", "g", "h", "y", "w"
    )

    fun standaloneInitials(
        scheme: RomanizationScheme,
        allowsSonorantDevoiced: Boolean = false
    ): List<String> = when (scheme) {
        RomanizationScheme.WUGNIU ->
            if (allowsSonorantDevoiced) standaloneInitials + listOf("lh", "kn") else standaloneInitials
        RomanizationScheme.YAHWE ->
            if (allowsSonorantDevoiced) yahweStandaloneInitials + listOf("lh") else yahweStandaloneInitials
        RomanizationScheme.QIAN_NAIRONG -> qianInitialsLongestFirst
    }

    /** 吳語學堂標準韻母表（保留 -ie、-aeq 及老派 -ae、噝音 -yu，由口音選項決定是否合流）。 */
    val finals: Set<String> = setOf(
        "a", "o", "e", "i", "u", "y", "yu", "er",
        "au", "eu", "oe", "ia", "io", "ie", "iu", "ua", "ue",
        "iau", "ieu", "ioe", "uoe",
        "an", "aon", "en", "on", "in", "ian", "iaon", "ion", "iun", "uan", "uaon", "uen", "un", "yun",
        "aq", "aeq", "oq", "eq", "iq", "iaq", "iaeq", "ioq", "iuq", "uaq", "uaeq", "ueq", "uq", "yuq",
        "ae", "iae", "uae",
        "m", "n", "ng"
    )

    /** 老派噝音圓脣舌尖元音音節（司書有別：書 syu、主 tsyu、處 tshyu、樹 zyu；零聲母 yu 為撮口呼，不屬此列）。 */
    internal val sibilantYuSyllables: Set<String> = setOf("tsyu", "tshyu", "syu", "zyu")

    fun splitInitialFinal(
        syllable: String,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU
    ): Pair<String, String> {
        val s = syllable.lowercase()
        if (s == "m" || s == "n" || s == "ng" || s == "mh" || s == "nh" || s == "nk" || s == "er" || s == "r") {
            return "" to s
        }
        val table = when (scheme) {
            RomanizationScheme.WUGNIU -> initialsLongestFirst
            RomanizationScheme.YAHWE -> yahweInitialsLongestFirst
            RomanizationScheme.QIAN_NAIRONG -> qianInitialsLongestFirst
        }
        if (scheme != RomanizationScheme.QIAN_NAIRONG && s.startsWith("tz") && s.length > 2) {
            return "tz" to s.substring(2)
        }
        for (initStr in table) {
            if (s.startsWith(initStr)) {
                val rest = s.substring(initStr.length)
                if (rest.isNotEmpty()) {
                    return initStr to rest
                }
            }
        }
        return "" to s
    }

    /** 是否為自成音節鼻音陰平寫法（`mh`／`nh`；錢拼不適用）。 */
    fun isStandaloneSonorantYinping(syllable: String, scheme: RomanizationScheme): Boolean {
        if (scheme == RomanizationScheme.QIAN_NAIRONG) return false
        val s = syllable.lowercase()
        return s == "mh" || s == "nh"
    }

    /**
     * 是否為非 `mh`／`nh` 自成音節以外的次濁清調拼法（如學堂 `mh- / nh- / lh- / kn- / nk-` 與 `nk`，協會 `mh- / nh- / lh-`）：
     * 開啟「聲調撳鈕」（`toneKeyEnabled == true`）後一律不再接受此類清調打法，改由聲調撳鈕「´」指定。
     */
    fun isNonStandaloneSonorantDevoiced(syllable: String, scheme: RomanizationScheme): Boolean {
        val s = syllable.lowercase()
        if (s == "mh" || s == "nh") return false
        return when (scheme) {
            RomanizationScheme.WUGNIU ->
                s == "nk" ||
                    s.startsWith("mh") ||
                    s.startsWith("nh") ||
                    s.startsWith("lh") ||
                    s.startsWith("kn") ||
                    s.startsWith("nk")
            RomanizationScheme.YAHWE ->
                s.startsWith("mh") ||
                    s.startsWith("nh") ||
                    s.startsWith("lh")
            RomanizationScheme.QIAN_NAIRONG -> false
        }
    }

    /** 是否為帶入聲韻尾的次濁清化輸入（陰入 7 調，如 `lheq`／`lheh`、`nheq`、`mhaq`）。 */
    fun isCheckedSonorantDevoicedInput(
        syllable: String,
        scheme: RomanizationScheme,
        checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME
    ): Boolean {
        if (!isNonStandaloneSonorantDevoiced(syllable, scheme)) return false
        val s = syllable.lowercase()
        if (s == "nk" || s.length < 3) return false
        val codaChar = checkedToneCoda.effective(scheme).codaLetter ?: return false
        if (s.last() != codaChar) return false
        val prev = s[s.length - 2]
        return "aeiouy".indexOf(prev) >= 0
    }

    /** 判斷輸入音節是否本身即指定陰平 1 調（含自成音節 `mh`／`nh` 及舒聲次濁轉清 `mh- / nh- / lh- / kn- / nk-` 與 `nk`，排除入聲）。 */
    fun isSonorantYinpingInput(
        syllable: String,
        scheme: RomanizationScheme,
        checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME
    ): Boolean {
        if (isStandaloneSonorantYinping(syllable, scheme)) return true
        if (!isNonStandaloneSonorantDevoiced(syllable, scheme)) return false
        return !isCheckedSonorantDevoicedInput(syllable, scheme, checkedToneCoda)
    }

    /** 由當前方案下已套用口音合流、簡打與入聲韻尾的普通音節集合 `schemeForms`，推導對應的次濁清調輸入形式。 */
    fun sonorantDevoicedForms(
        schemeForms: Set<String>,
        canonicalDbSyl: String,
        scheme: RomanizationScheme,
        includeNonStandalone: Boolean
    ): Set<String> {
        if (scheme == RomanizationScheme.QIAN_NAIRONG) return emptySet()
        val out = LinkedHashSet<String>()
        if (canonicalDbSyl == "m") {
            out.add("mh")
            return out
        }
        if (canonicalDbSyl == "n") {
            out.add("nh")
            return out
        }
        if (!includeNonStandalone) return out
        if (canonicalDbSyl == "ng") {
            if (scheme == RomanizationScheme.WUGNIU) {
                out.add("nk")
            }
            return out
        }
        when (scheme) {
            RomanizationScheme.WUGNIU -> {
                when {
                    canonicalDbSyl.startsWith("m") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("m") && !f.startsWith("mh") && f.length > 1) {
                                out.add("mh" + f.substring(1))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("n") && !canonicalDbSyl.startsWith("ng") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("n") && !f.startsWith("ng") && !f.startsWith("nh") && !f.startsWith("nk") && f.length > 1) {
                                out.add("nh" + f.substring(1))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("l") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("l") && !f.startsWith("lh") && f.length > 1) {
                                out.add("lh" + f.substring(1))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("gn") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("gn") && f.length > 2) {
                                out.add("kn" + f.substring(2))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("ng") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("ng") && f.length > 2) {
                                out.add("nk" + f.substring(2))
                            }
                        }
                    }
                }
            }
            RomanizationScheme.YAHWE -> {
                when {
                    canonicalDbSyl.startsWith("m") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("m") && !f.startsWith("mh") && f.length > 1) {
                                out.add("mh" + f.substring(1))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("n") && !canonicalDbSyl.startsWith("ng") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("n") && !f.startsWith("ng") && !f.startsWith("ny") && !f.startsWith("nh") && f.length > 1) {
                                out.add("nh" + f.substring(1))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("l") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("l") && !f.startsWith("lh") && f.length > 1) {
                                out.add("lh" + f.substring(1))
                            }
                        }
                    }
                    canonicalDbSyl.startsWith("gn") -> {
                        for (f in schemeForms) {
                            if (f.startsWith("nyi")) {
                                val rest = f.substring(3)
                                out.add("nhi$rest")
                                if (rest.isEmpty() || rest == "e") {
                                    out.add("nhii$rest")
                                }
                            }
                        }
                    }
                }
            }
            RomanizationScheme.QIAN_NAIRONG -> {}
        }
        return out
    }

    fun isSharpSyllable(
        syllable: String,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU
    ): Boolean {
        val s = syllable.lowercase()
        return when (scheme) {
            RomanizationScheme.WUGNIU, RomanizationScheme.YAHWE ->
                s.startsWith("tsi") || s.startsWith("tshi") || s.startsWith("si") ||
                    s.startsWith("tzi") || s.startsWith("zi")
            RomanizationScheme.QIAN_NAIRONG ->
                s.startsWith("zi") || s.startsWith("ci") || s.startsWith("si") ||
                    s.startsWith("zyu") || s.startsWith("cyu") || s.startsWith("syu") ||
                    s.startsWith("shi") || s.startsWith("shyu")
        }
    }

    fun isDisallowedSyllable(
        syllable: String,
        distinguishesTsiedoe: Boolean,
        accent: AccentOptions = AccentOptions.newStyle,
        affricateShorthand: Boolean = false,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU,
        toneKeyEnabled: Boolean = false
    ): Boolean {
        if (toneKeyEnabled && isNonStandaloneSonorantDevoiced(syllable, scheme)) {
            return true
        }
        if (!distinguishesTsiedoe && isSharpSyllable(syllable, scheme)) {
            val shorthandZi = affricateShorthand && scheme != RomanizationScheme.QIAN_NAIRONG &&
                syllable.lowercase().startsWith("zi")
            if (!shorthandZi) return true
        }
        if (accent.mergesIeI) {
            val s = syllable.lowercase()
            when (scheme) {
                RomanizationScheme.WUGNIU, RomanizationScheme.YAHWE -> {
                    if (s.endsWith("ie") || s == "ye") return true
                }
                RomanizationScheme.QIAN_NAIRONG -> {}
            }
        }
        return false
    }

    fun toRoundedSyllable(syllable: String): String {
        for ((jian, tuan) in tsiedoeRules) {
            if (syllable.startsWith(jian)) {
                return tuan + syllable.substring(jian.length)
            }
        }
        return syllable
    }

    /** 將指定方案下的音節入聲韻尾（學堂 `-q`、協會 `-h`、錢拼 `-k`）替換為用戶自選的入聲韻尾。 */
    fun applyCheckedToneCoda(
        syllable: String,
        coda: CheckedToneCoda,
        scheme: RomanizationScheme
    ): String {
        val target = coda.effective(scheme)
        val native = scheme.defaultCheckedToneCoda
        if (target == native) return syllable
        val nativeChar = native.codaLetter ?: return syllable
        val targetChar = target.codaLetter ?: return syllable
        if (syllable.length < 2 || syllable.last() != nativeChar) return syllable
        val prev = syllable[syllable.length - 2]
        if ("aeiouy".indexOf(prev) < 0) return syllable
        return syllable.dropLast(1) + targetChar
    }

    fun displayReading(
        reading: String,
        distinguishesTsiedoe: Boolean,
        accent: AccentOptions,
        scheme: RomanizationScheme,
        text: String?
    ): String = displayReading(
        reading = reading,
        distinguishesTsiedoe = distinguishesTsiedoe,
        accent = accent,
        scheme = scheme,
        checkedToneCoda = CheckedToneCoda.FOLLOW_SCHEME,
        text = text,
        yinpingMask = 0
    )

    fun displayReading(
        reading: String,
        distinguishesTsiedoe: Boolean,
        accent: AccentOptions = AccentOptions.newStyle,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU,
        checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME,
        text: String? = null,
        yinpingMask: Int = 0
    ): String {
        val syls = reading.split(" ").filter { it.isNotEmpty() }
        val chars: List<String>? = text?.toCodePointStrings()?.takeIf { it.size == syls.size }
        return syls.mapIndexed { idx, raw ->
            var s = raw
            val ch = chars?.get(idx)
            if (accent.mergesIeI && ch != "廿") {
                if (s == "yie") {
                    s = "yi"
                } else if (s.endsWith("ie") && s != "ie") {
                    s = s.dropLast(2) + "i"
                }
            }
            if (accent.mergesAehAh && s.endsWith("aeq")) {
                s = s.dropLast(3) + "aq"
            }
            if (accent.mergesAeE && s.endsWith("ae")) {
                s = s.dropLast(2) + "e"
                if (accent.mergesIeI && s.endsWith("ie") && s != "ie") {
                    s = s.dropLast(2) + "i"
                }
            }
            if (accent.mergesYuY && sibilantYuSyllables.contains(s)) {
                s = s.dropLast(1)
            }
            if (!distinguishesTsiedoe) {
                s = toRoundedSyllable(s)
            }
            val converted = when (scheme) {
                RomanizationScheme.WUGNIU -> s
                RomanizationScheme.YAHWE -> toYahwe(s)
                RomanizationScheme.QIAN_NAIRONG -> toQian(s)
            }
            val withCoda = applyCheckedToneCoda(converted, coda = checkedToneCoda, scheme = scheme)
            if (yinpingMask != 0 && idx < 15 && ((yinpingMask shr idx) and 1) != 0) {
                applyAcuteAccent(withCoda, scheme = scheme)
            } else {
                withCoda
            }
        }.joinToString(" ")
    }

    /** IME 索引形式：小寫、去陰平重音／尾標 1、陰化聲母還原、zhi-→zi-、零聲母簡寫、iaen→ian（保留老派 -ae 與噝音 -yu）。 */
    fun indexSyllable(syllable: String): String {
        var raw = syllable.lowercase()
        if (raw.length >= 2 && raw.endsWith("1")) {
            raw = raw.dropLast(1)
        }
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            sb.append(deaccentMap[c] ?: c)
        }
        var s = sb.toString()
        for ((forced, normal) in forcedInitials) {
            if (s.startsWith(forced)) {
                s = normal + s.substring(forced.length)
                break
            }
        }
        if (s.startsWith("zhi")) {
            s = "zi" + s.substring(3)
        }
        s = simplifyGlides(s)
        return normalizeFinalIME(s)
    }

    /** 將音節標上陰平重音符號（介音 `i`／`u` 後接元音時標在主元音上，如 `thaon` → `tháon`、`ciau` → `ciáu`、`kuoe` → `kuóe`）。 */
    fun applyAcuteAccent(
        syllable: String,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU
    ): String {
        if (syllable.isEmpty()) return syllable
        val (initStr, rest) = splitInitialFinal(syllable, scheme)
        if (rest.isNotEmpty()) {
            val restChars = rest.toCharArray()
            val isLeadingGlide = if (restChars.size >= 2 && accentMap.containsKey(restChars[1])) {
                restChars[0] == 'i' || restChars[0] == 'u' ||
                    (scheme == RomanizationScheme.QIAN_NAIRONG && restChars[0] == 'y' && restChars[1] == 'u')
            } else {
                false
            }
            val start = if (isLeadingGlide) 1 else 0
            for (i in start until restChars.size) {
                val accented = accentMap[restChars[i]]
                if (accented != null) {
                    restChars[i] = accented
                    return initStr + String(restChars)
                }
            }
            for (i in restChars.indices) {
                val accented = accentMap[restChars[i]]
                if (accented != null) {
                    restChars[i] = accented
                    return initStr + String(restChars)
                }
            }
        }
        val allChars = syllable.toCharArray()
        for (i in allChars.indices) {
            val accented = sonorantAccentMap[allChars[i]]
            if (accented != null) {
                allChars[i] = accented
                return String(allChars)
            }
        }
        return syllable + "´"
    }

    /** 將含後置「´」聲調鍵標記的原始輸入轉換為重音就位的拼寫（如 `"thaon´"` → `"tháon"`、`"lau´sy´"` → `"láusý"`）。 */
    fun formatRawInputWithTone(
        raw: String,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU
    ): String {
        if (!raw.contains('´')) return raw
        val out = StringBuilder(raw.length)
        val current = StringBuilder()
        for (ch in raw) {
            when (ch) {
                '´' -> {
                    if (current.isNotEmpty()) {
                        out.append(applyAcuteAccent(current.toString(), scheme = scheme))
                        current.setLength(0)
                    } else {
                        out.append(ch)
                    }
                }
                '\'' -> {
                    out.append(current)
                    current.setLength(0)
                    out.append(ch)
                }
                else -> current.append(ch)
            }
        }
        out.append(current)
        return out.toString()
    }

    data class RomanizationSearchQuery(
        val normalizedRaw: String,
        val acuteLetterIndices: Set<Int>
    )

    /** 解析詞庫搜尋欄中的拼音查詢（支援空白分詞、`'`、後置 `´`／`ˊ` 及帶重音符號的元音／鼻音如 `tháon`、`láu sý`、`ciáu`）。 */
    fun parseRomanizationSearchQuery(query: String): RomanizationSearchQuery? {
        val lower = Normalizer.normalize(query, Normalizer.Form.NFC).lowercase()
        if (lower.isEmpty()) return null
        val normalized = StringBuilder(lower.length)
        var letterCount = 0
        val acuteIndices = mutableSetOf<Int>()
        var idx = 0
        while (idx < lower.length) {
            val cp = lower.codePointAt(idx)
            idx += Character.charCount(cp)
            when {
                cp in 0x61..0x7A -> {
                    normalized.append(cp.toChar())
                    letterCount += 1
                }
                cp == 0x20 || cp == 0x27 -> {
                    if (normalized.isNotEmpty() && !normalized.endsWith("'") && !normalized.endsWith("´")) {
                        normalized.append('\'')
                    }
                }
                cp == 0x00B4 || cp == 0x02CA -> {
                    if (normalized.isNotEmpty() && !normalized.endsWith("'") && !normalized.endsWith("´")) {
                        normalized.append('´')
                    } else if (normalized.endsWith("'")) {
                        normalized.setLength(normalized.length - 1)
                        if (normalized.isNotEmpty() && !normalized.endsWith("´")) {
                            normalized.append('´')
                        }
                    } else {
                        return null
                    }
                }
                cp == 0x0301 -> {
                    if (letterCount <= 0) return null
                    acuteIndices.add(letterCount - 1)
                }
                cp <= 0xFFFF -> {
                    val plain = deaccentMap[cp.toChar()] ?: return null
                    normalized.append(plain)
                    acuteIndices.add(letterCount)
                    letterCount += 1
                }
                else -> return null
            }
        }
        if (letterCount <= 0) return null
        return RomanizationSearchQuery(normalized.toString(), acuteIndices)
    }

    private fun simplifyGlides(s: String): String {
        if (s == "ghie") return "yie"
        if (s.startsWith("ghi")) {
            val suf = s.substring(3)
            return if (suf.isEmpty() || suf.startsWith("n") || suf.startsWith("q")) "yi$suf" else "y$suf"
        }
        if (s.startsWith("ghu")) {
            val suf = s.substring(3)
            return if (suf.isEmpty()) "wu" else "w$suf"
        }
        return s
    }

    private fun normalizeFinalIME(s: String): String {
        for (initStr in initialsLongestFirst) {
            if (s.startsWith(initStr)) {
                var rest = s.substring(initStr.length)
                if (rest.endsWith("iaen")) {
                    rest = rest.dropLast(4) + "ian"
                }
                return initStr + rest
            }
        }
        return s
    }

    fun fromYahwe(syllable: String): String {
        var s = syllable
        if (s == "r") return "er"
        if (s.startsWith("nyi")) {
            s = "gni" + s.substring(3)
        } else if (s.startsWith("ny") && s.length > 2 && "aeou".indexOf(s[2]) >= 0) {
            s = "gni" + s.substring(2)
        }
        for (coda in listOf("n", "h", "q")) {
            if (s.endsWith("iui$coda")) {
                s = s.dropLast(3 + coda.length) + "iu" + coda
                break
            } else if (s.endsWith("yui$coda")) {
                s = s.dropLast(3 + coda.length) + "yu" + coda
                break
            }
        }
        if (s.length >= 2 && s.endsWith("h") && "aeiouy".indexOf(s[s.length - 2]) >= 0) {
            s = s.dropLast(1) + "q"
        }
        return normalizeFinalIME(s)
    }

    fun toYahwe(syllable: String): String {
        var s = syllable
        if (s == "er") return "r"
        if (s.startsWith("gni")) {
            val rest = s.substring(3)
            s = if (rest.isEmpty() || rest.startsWith("n") || rest.startsWith("q") || rest == "e") {
                "nyi$rest"
            } else {
                "ny$rest"
            }
        }
        for (coda in listOf("n", "q")) {
            if (s.endsWith("iu$coda")) {
                s = s.dropLast(2 + coda.length) + "iui" + coda
                break
            } else if (s.endsWith("yu$coda")) {
                s = s.dropLast(2 + coda.length) + "yui" + coda
                break
            }
        }
        if (s.endsWith("q")) {
            s = s.dropLast(1) + "h"
        }
        return s
    }

    internal fun toFullYahwe(syllable: String): String {
        var s = syllable
        if (s == "er") return "r"
        if (s.startsWith("gni")) {
            s = "nyi" + s.substring(3)
        }
        for (coda in listOf("n", "q")) {
            if (s.endsWith("iu$coda")) {
                s = s.dropLast(2 + coda.length) + "iui" + coda
                break
            } else if (s.endsWith("yu$coda")) {
                s = s.dropLast(2 + coda.length) + "yui" + coda
                break
            }
        }
        if (s.endsWith("q")) {
            s = s.dropLast(1) + "h"
        }
        return s
    }

    internal fun canDropPalatalMedialI(rest: String): Boolean {
        val first = rest.firstOrNull() ?: return false
        if (first == 'a' || first == 'o' || first == 'u') return true
        return rest == "eu"
    }

    /** 吳語學堂式音節 → 錢乃榮方案（錢拼 `shanghe_xhipin.schema.yaml`）音節。 */
    fun toQian(syllable: String): String {
        val sb = StringBuilder(syllable.length)
        for (c in syllable.lowercase()) {
            sb.append(deaccentMap[c] ?: c)
        }
        var s = sb.toString()
        for ((forced, normal) in forcedInitials) {
            if (s.startsWith(forced)) {
                s = normal + s.substring(forced.length)
                break
            }
        }
        s = simplifyGlides(s)
        s = normalizeFinalIME(s)
        if (s.startsWith("wue")) {
            s = "we" + s.substring(3)
        }
        if (sibilantYuSyllables.contains(s)) {
            s = s.dropLast(1)
        }
        if (s.endsWith("aeq")) {
            s = s.dropLast(3) + "aq"
        }
        if (s == "yie") {
            s = "yi"
        } else if (s.endsWith("ie") && s != "gnie" && s != "ie") {
            s = s.dropLast(2) + "i"
        }
        if (s.startsWith("gn") || s.startsWith("kn")) {
            s = "n" + s.substring(2)
        }
        if (s.startsWith("gh")) {
            s = "hh" + s.substring(2)
        }
        for (pre in listOf("ch", "sh", "zh", "c", "j")) {
            if (s.startsWith("${pre}iu")) {
                s = pre + s.substring(pre.length + 1)
                break
            }
        }
        if (s.isNotEmpty() && "bdgj".indexOf(s[0]) >= 0) {
            s = "${s[0]}h${s.substring(1)}"
        }
        s = s.replace("q", "k")
        s = s.replace("ch", "q")
        s = s.replace("c", "j")
        if (s.startsWith("sh")) {
            s = "x" + s.substring(2)
        }
        s = s.replace("zh", "xh")
        s = s.replace("z", "sh")
        s = s.replace("tsh", "c")
        s = s.replace("ts", "z")
        when {
            s.startsWith("ph") || s.startsWith("th") || s.startsWith("kh") ->
                s = s.substring(0, 1) + s.substring(2)
            s.startsWith("p") -> s = "b" + s.substring(1)
            s.startsWith("t") -> s = "d" + s.substring(1)
            s.startsWith("k") -> s = "g" + s.substring(1)
        }
        s = s.replace("v", "fh")
        when {
            s.startsWith("y") || s.startsWith("w") ->
                s = "${s[0]}h${s.substring(1)}"
            s.startsWith("i") && s.length >= 2 && "aeou".indexOf(s[1]) >= 0 ->
                s = "y" + s.substring(1)
            s.startsWith("u") && s.length >= 2 && "aeo".indexOf(s[1]) >= 0 ->
                s = "w" + s.substring(1)
            s == "i" || s.startsWith("in") || s.startsWith("ik") ->
                s = "yi" + s.substring(1)
            s == "u" ->
                s = "wu"
        }
        s = s.replace("iu", "yu")
        if (s.startsWith("yhoe")) {
            s = "yhuoe" + s.substring(4)
        } else if (s.startsWith("yoe")) {
            s = "yuoe" + s.substring(3)
        }
        for (pre in listOf("jh", "j", "q", "xh", "x")) {
            if (s.startsWith("${pre}ioe")) {
                s = "${pre}uoe" + s.substring(pre.length + 3)
                break
            }
        }
        for (pre in listOf("nh", "n")) {
            if (s.startsWith("${pre}ioe")) {
                s = "${pre}yuoe" + s.substring(pre.length + 3)
                break
            }
        }
        s = s.replace("au", "ao")
        s = s.replace("eu", "ou")
        s = s.replace("iou", "iu")
        s = s.replace("aon", "ang")
        s = s.replace("on", "ong")
        s = s.replace("uk", "uik")
        val initial = qianInitialsLongestFirst.firstOrNull { s.startsWith(it) } ?: ""
        if (initial.isNotEmpty() && initial !in setOf("y", "yh", "w", "wh") &&
            s.substring(initial.length) == "uen"
        ) {
            s = "${initial}un"
        }
        return s
    }

    /** 錢乃榮方案（`shanghe_xhipin.schema.yaml`）的 `derive` 派生與容錯拼法。 */
    fun qianVariants(
        qianSyllable: String,
        ouAu: Boolean = false,
        shZ: Boolean = false,
        vFh: Boolean = true,
        nasalMedialShorthand: Boolean = true
    ): Set<String> {
        val out = mutableSetOf(qianSyllable)
        if (vFh) {
            for (f in out.toList()) {
                if (f.startsWith("fh")) {
                    out.add("v" + f.substring(2))
                }
            }
        }
        val initial = qianInitialsLongestFirst.firstOrNull { qianSyllable.startsWith(it) } ?: ""
        if (initial.isNotEmpty() && initial !in setOf("y", "yh", "w", "wh")) {
            val fin = qianSyllable.substring(initial.length)
            if (fin == "iou") out.add("${initial}iu")
            if (fin == "uen") out.add("${initial}un")
            if (initial !in setOf("n", "nh", "l", "lh") &&
                fin in setOf("yu", "yun", "yuik", "yuk")
            ) {
                out.add(initial + fin.substring(1))
            }
        }
        for (f in out.toList()) {
            if (f.contains("uik")) {
                out.add(f.replace("uik", "uk"))
            }
        }
        for (f in out.toList()) {
            for (pre in listOf("yh", "y", "jh", "j", "q", "xh", "x")) {
                if (f == "${pre}uoe") {
                    out.add("${pre}u")
                }
            }
            for (pre in listOf("nh", "n")) {
                if (f == "${pre}yuoe") {
                    out.add("${pre}yu")
                    if (nasalMedialShorthand) {
                        out.add("${pre}yoe")
                    }
                }
            }
        }
        for (f in out.toList()) {
            if (f.contains("ao")) out.add(f.replace("ao", "oa"))
            if (f.contains("oe")) out.add(f.replace("oe", "eo"))
            if (f.endsWith("ong")) out.add(f.dropLast(3) + "on")
        }
        if (ouAu) {
            for (f in out.toList()) {
                if (f.endsWith("ou")) {
                    out.add(f.dropLast(2) + "au")
                }
                if (f.contains("ao")) {
                    out.add(f.replace("ao", "au"))
                }
            }
        }
        if (shZ) {
            for (f in out.toList()) {
                if (f.startsWith("sh")) {
                    out.add("z" + f.substring(2))
                }
            }
        }
        return out
    }

    /** 粗粒度口音折疊鍵（與 Tools/lexicon/wugniu_core.py 的 `fuzzy_syllable` 等價，對應 SQLite `fuzzy_key`）。 */
    fun fuzzySyllable(syllable: String): String {
        var s = fromYahwe(indexSyllable(syllable))
        for ((a, b) in listOf("tshi" to "chi", "tsi" to "ci", "si" to "shi", "zi" to "ji")) {
            if (s.startsWith(a)) {
                s = b + s.substring(a.length)
                break
            }
        }
        if (s.endsWith("ae")) s = s.dropLast(2) + "e"
        if (sibilantYuSyllables.contains(s)) s = s.dropLast(1)
        for (pre in listOf("tsh", "ts", "ch", "sh", "c", "j", "s", "z", "l")) {
            if (s == "${pre}ieu") {
                s = "${pre}eu"
                break
            }
        }
        if (s == "yie" || s == "ye" || s == "yi") return "yi"
        if (s == "ie" || s == "i") return "i"
        if (s.endsWith("ie")) s = s.dropLast(2) + "i"
        if (s.endsWith("aeq")) s = s.dropLast(3) + "aq"
        if (s.endsWith("eq")) s = s.dropLast(2) + "aq"
        if (s.endsWith("ioq")) s = s.dropLast(3) + "iuq"
        if (s == "yoq") s = "yuq"
        if (s.endsWith("aon")) s = s.dropLast(3) + "an"
        return s
    }

    fun acceptableInputs(
        entrySyllable: String,
        distinguishesTsiedoe: Boolean,
        accent: AccentOptions,
        scheme: RomanizationScheme = RomanizationScheme.WUGNIU,
        checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME,
        nasalMedialShorthand: Boolean = true,
        palatalNasalShorthand: Boolean = false,
        allowsSonorantDevoiced: Boolean = false
    ): Set<String> {
        val rawBase = fromYahwe(indexSyllable(entrySyllable))
        val baseSyl = if (distinguishesTsiedoe) rawBase else toRoundedSyllable(rawBase)
        var forms = mutableSetOf(baseSyl)
        if (baseSyl == "yie") forms.add("ye")
        if (scheme != RomanizationScheme.QIAN_NAIRONG) {
            if (baseSyl.startsWith("ia")) forms.add("y" + baseSyl.substring(1))
            if (baseSyl.startsWith("ya")) forms.add("i" + baseSyl.substring(1))
            if (baseSyl == "ie") {
                forms.add("ye")
                forms.add("yie")
                forms.add("ya")
            }
        }

        // 0. 中派：來蘭弗分（老派 -ae 也可用 -e 輸入；-e 詞條不反向接受 -ae）
        if (accent.mergesAeE) {
            for (f in forms.toList()) {
                if (f.endsWith("ae")) {
                    forms.add(f.dropLast(2) + "e")
                }
            }
        }

        // 0b. 中派：司書弗分（老派噝音 -yu 也可用 -y 輸入；-y 詞條不反向接受 -yu）
        if (accent.mergesYuY) {
            for (f in forms.toList()) {
                if (sibilantYuSyllables.contains(f)) {
                    forms.add(f.dropLast(1))
                }
            }
        }

        // 1. 中派：衣煙弗分
        if (accent.mergesIeI) {
            forms = forms.mapTo(mutableSetOf()) { f ->
                when {
                    f == "yie" || f == "ye" -> "yi"
                    f == "ie" -> "i"
                    f.endsWith("ie") -> f.dropLast(2) + "i"
                    else -> f
                }
            }
        }

        // 2. 中派：八百弗分
        if (accent.mergesAehAh) {
            for (f in forms.toList()) {
                if (f.endsWith("aeq")) {
                    forms.add(f.dropLast(3) + "aq")
                }
            }
        }

        // 3. 新派：打黨弗分
        if (accent.mergesAonAn) {
            for (f in forms.toList()) {
                if (f.endsWith("aon")) {
                    forms.add(f.dropLast(3) + "an")
                } else if (f.endsWith("an")) {
                    forms.add(f.dropLast(2) + "aon")
                }
            }
        }

        val preAhEhForms = forms.toSet()

        // 5. 新派：格割弗分 (-aq -eq)
        if (accent.mergesAhEh) {
            for (f in forms.toList()) {
                if (f.endsWith("aq")) {
                    forms.add(f.dropLast(2) + "eq")
                } else if (f.endsWith("eq")) {
                    forms.add(f.dropLast(2) + "aq")
                }
            }
        }

        // 5b. 連讀搭方言擴展：國骨弗分 (-ueq ⇄ -oq)
        if (accent.mergesUeqOq) {
            for (f in preAhEhForms) {
                if (f.endsWith("ueq")) {
                    forms.add(f.dropLast(3) + "oq")
                    if (scheme != RomanizationScheme.QIAN_NAIRONG && (f == "wueq" || f == "ueq")) {
                        forms.add("oq")
                        forms.add("woq")
                        forms.add("ghoq")
                    }
                } else if (f.endsWith("oq") && !f.endsWith("ioq") && f != "yoq") {
                    forms.add(f.dropLast(2) + "ueq")
                    if (scheme != RomanizationScheme.QIAN_NAIRONG && (f == "ghoq" || f == "woq" || f == "oq")) {
                        forms.add("ueq")
                        forms.add("wueq")
                    }
                }
            }
        }

        // 約一弗分：詞庫 -iaq 增加 -iq 輸入，不反向擴大 -iq 詞條
        if (accent.mergesIaqIq) {
            for (f in forms.toList()) {
                if (f.endsWith("iaq")) {
                    forms.add(f.dropLast(3) + "iq")
                }
            }
        }

        // 6. 新派：月肉弗分 (-iuq -ioq)
        if (accent.mergesIuhIoh) {
            for (f in forms.toList()) {
                when {
                    f.endsWith("ioq") -> forms.add(f.dropLast(3) + "iuq")
                    f.endsWith("iuq") -> forms.add(f.dropLast(3) + "ioq")
                    f == "yoq" -> forms.add("yuq")
                    f == "yuq" -> forms.add("yoq")
                }
                if (f == "gnioq" || f == "gniuq") {
                    forms.add("yuq")
                    forms.add("yoq")
                }
            }
        }

        // 7. 新派：齊其弗分 (zi-/zhi- ⇄ ji-)
        if (accent.mergesZhiJi) {
            val voiced = if (distinguishesTsiedoe) "zi" else "zhi"
            for (f in forms.toList()) {
                when {
                    f.startsWith("zhi") -> forms.add("ji" + f.substring(3))
                    f.startsWith("zi") -> forms.add("ji" + f.substring(2))
                    f.startsWith("ji") -> forms.add(voiced + f.substring(2))
                }
            }
        }

        // 8. 新派：乾官弗分 (-uoe ⇄ -oe)
        if (accent.mergesUoeOe) {
            for (f in forms.toList()) {
                when {
                    f.endsWith("uoe") -> forms.add(f.dropLast(3) + "oe")
                    f == "woe" -> {
                        forms.add("ghoe")
                        if (scheme != RomanizationScheme.QIAN_NAIRONG) forms.add("oe")
                    }
                    f == "oe" -> forms.add("uoe")
                    f == "ghoe" -> forms.add("woe")
                    f == "koe" || f == "khoe" || f == "hoe" || f == "goe" ->
                        forms.add(f.dropLast(2) + "uoe")
                }
            }
        }

        // 蘇州口音：僅限 tsh/ts/s/z + oe（並由引擎層嚴格限定於 suzhouOeECharacters 分歧字集）
        if (accent.suzhouOeE) {
            for (initial in listOf("tsh", "ts", "s", "z")) {
                if (forms.contains("${initial}oe")) {
                    forms.add("${initial}e")
                }
            }
        }

        // 脣音容錯：vu／wu 互通，vi 額外接受 we；wi 不是合法音節，其他 v-／w- 音節不變
        if (accent.labialVW) {
            if (forms.contains("vu")) forms.add("wu")
            if (forms.contains("wu")) forms.add("vu")
            if (forms.contains("vi")) forms.add("we")
        }

        // 9. 連讀弱化：zaon->laon、zhia／zia->ya
        if (accent.mergesZaonLaon) {
            for (f in forms.toList()) {
                if (f == "zaon") forms.add("laon")
                else if (f == "zan") forms.add("lan")
            }
        }
        if (accent.mergesZiaYa) {
            for (f in forms.toList()) {
                if (f.startsWith("zhia")) {
                    forms.add("y" + f.substring(3))
                } else if (f.startsWith("zia")) {
                    forms.add("y" + f.substring(2))
                }
            }
        }

        if (!distinguishesTsiedoe) {
            forms = forms.map(::toRoundedSyllable)
                .filterNot { isSharpSyllable(it, RomanizationScheme.WUGNIU) }
                .toMutableSet()
        }

        forms = forms.filterNot {
            isDisallowedSyllable(it, distinguishesTsiedoe = distinguishesTsiedoe, accent = accent, scheme = RomanizationScheme.WUGNIU)
        }.toMutableSet()

        val usePalatalNasal = scheme != RomanizationScheme.QIAN_NAIRONG && palatalNasalShorthand
        val useNasalMedial = nasalMedialShorthand && !usePalatalNasal
        val schemeForms: Set<String> = when (scheme) {
            RomanizationScheme.WUGNIU -> {
                val wugniuForms = forms.toMutableSet()
                if (useNasalMedial) {
                    for (f in forms) {
                        if (f.startsWith("gni")) {
                            val rest = f.substring(3)
                            if (canDropPalatalMedialI(rest)) {
                                wugniuForms.add("gn$rest")
                            }
                        }
                    }
                }
                if (usePalatalNasal) {
                    for (f in forms) {
                        if (f.startsWith("gni")) {
                            wugniuForms.add("ni" + f.substring(3))
                        }
                    }
                }
                wugniuForms
            }
            RomanizationScheme.YAHWE -> {
                val yahweForms = mutableSetOf<String>()
                fun addYahweUiAliases(y: String) {
                    yahweForms.add(y)
                    when {
                        y.endsWith("iuih") -> yahweForms.add(y.dropLast(4) + "iuh")
                        y.endsWith("iuin") -> yahweForms.add(y.dropLast(4) + "iun")
                        y.endsWith("yuih") -> yahweForms.add(y.dropLast(4) + "yuh")
                        y.endsWith("yuin") -> yahweForms.add(y.dropLast(4) + "yun")
                    }
                }
                for (f in forms) {
                    addYahweUiAliases(toFullYahwe(f))
                    if (useNasalMedial || !f.startsWith("gni")) {
                        addYahweUiAliases(toYahwe(f))
                    }
                }
                if (usePalatalNasal) {
                    for (y in yahweForms.toList()) {
                        if (y.startsWith("nyi")) {
                            yahweForms.add("ni" + y.substring(3))
                        }
                    }
                }
                yahweForms.filterNot {
                    isDisallowedSyllable(it, distinguishesTsiedoe = distinguishesTsiedoe, accent = accent, scheme = RomanizationScheme.YAHWE)
                }.toSet()
            }
            RomanizationScheme.QIAN_NAIRONG -> {
                val qianForms = mutableSetOf<String>()
                for (f in forms) {
                    val q = toQian(f)
                    qianForms.addAll(
                        qianVariants(
                            qianSyllable = q,
                            ouAu = accent.qianOuAu,
                            shZ = accent.qianShZ,
                            vFh = accent.qianVFh,
                            nasalMedialShorthand = useNasalMedial
                        )
                    )
                    if (!accent.mergesIeI && f.endsWith("ie") && f != "gnie" && f != "ie" && f != "yie" && q.endsWith("i")) {
                        val ieForm = q.dropLast(1) + "ie"
                        qianForms.addAll(
                            qianVariants(
                                qianSyllable = ieForm,
                                ouAu = accent.qianOuAu,
                                shZ = accent.qianShZ,
                                vFh = accent.qianVFh,
                                nasalMedialShorthand = useNasalMedial
                            )
                        )
                    }
                }
                qianForms.filterNot {
                    isDisallowedSyllable(it, distinguishesTsiedoe = distinguishesTsiedoe, accent = accent, scheme = RomanizationScheme.QIAN_NAIRONG)
                }.toSet()
            }
        }

        val codaAdjusted: Set<String> = if (checkedToneCoda.effective(scheme) == scheme.defaultCheckedToneCoda) {
            schemeForms
        } else {
            schemeForms.mapTo(mutableSetOf()) {
                applyCheckedToneCoda(it, coda = checkedToneCoda, scheme = scheme)
            }
        }

        val devoiced = sonorantDevoicedForms(
            schemeForms = codaAdjusted,
            canonicalDbSyl = rawBase,
            scheme = scheme,
            includeNonStandalone = allowsSonorantDevoiced
        )
        return codaAdjusted + devoiced
    }

    /** 擦音簡打（學堂／協會）：`tsh` → `ts`、`ts` → `tz`、團音 `zhi-` → `zi-`。 */
    fun applyAffricateShorthand(forms: Set<String>): Set<String> =
        forms.mapTo(mutableSetOf()) { f ->
            when {
                f.startsWith("tsh") -> "ts" + f.substring(3)
                f.startsWith("ts") -> "tz" + f.substring(2)
                f.startsWith("zhi") -> "zi" + f.substring(3)
                else -> f
            }
        }

    // MARK: - T9 九鍵編碼與打包

    /** 將單個英文字母映射為九鍵數字字符（`a-c → 2 ... w-z → 9`）。 */
    fun toT9Digit(ch: Char): Char? {
        val code = ch.code
        val lower = if (code in 65..90) code + 32 else code
        return when (lower) {
            in 97..99 -> '2'   // a b c
            in 100..102 -> '3' // d e f
            in 103..105 -> '4' // g h i
            in 106..108 -> '5' // j k l
            in 109..111 -> '6' // m n o
            in 112..115 -> '7' // p q r s
            in 116..118 -> '8' // t u v
            in 119..122 -> '9' // w x y z
            else -> null
        }
    }

    /** 將拼音字串轉換為對應九鍵數字串（忽略空白與非字母符號）。 */
    fun toT9Digits(s: String): String {
        val out = StringBuilder(s.length)
        for (ch in s) {
            val d = toT9Digit(ch)
            if (d != null) out.append(d)
        }
        return out.toString()
    }

    /** 返回九鍵數字鍵（`'2'..'9'`）對應的小寫字母陣列（按鍵面順序）。 */
    fun t9Letters(digit: Char): List<String> = when (digit) {
        '2' -> listOf("a", "b", "c")
        '3' -> listOf("d", "e", "f")
        '4' -> listOf("g", "h", "i")
        '5' -> listOf("j", "k", "l")
        '6' -> listOf("m", "n", "o")
        '7' -> listOf("p", "q", "r", "s")
        '8' -> listOf("t", "u", "v")
        '9' -> listOf("w", "x", "y", "z")
        else -> emptyList()
    }

    /**
     * 將 `'2'..'9'` 組成的九鍵數字串無損編碼為正 64-bit 整數（與 `Tools/lexicon/build_navi_t9.py` 的 `pack_t9_int64` 嚴格位級對齊）：
     * - 長度 `1..19`：`(length << (3 * length)) | oct_digits`（最高佔 61 bits，固定長度下保持字典序連續區間）；
     * - 長度 `>= 20`：置 bit 61 並使用 61-bit FNV-1a 雜湊。
     */
    fun packT9Key(digits: String): Long {
        val utf8 = digits.encodeToByteArray()
        val n = utf8.size
        if (n <= 0) return 0L
        if (n <= 19) {
            var value = n.toLong()
            for (b in utf8) {
                val ub = b.toInt() and 0xFF
                if (ub !in 50..57) return 0L
                value = (value shl 3) or (ub - 50).toLong()
            }
            return value
        }
        var h: ULong = 14_695_981_039_346_656_037uL
        for (b in utf8) {
            val ub = (b.toInt() and 0xFF).toULong()
            h = h xor ub
            h = (h * 1_099_511_628_211uL) and 0x1FFF_FFFF_FFFF_FFFFuL
        }
        return ((1uL shl 61) or h).toLong()
    }

    /** 計算指定九鍵數字前綴在固定總長度 `totalLength`（`prefix.length < totalLength <= 19`）下的閉區間 `[lo, hi]`。 */
    fun packT9PrefixRange(prefix: String, totalLength: Int): Pair<Long, Long>? {
        val utf8 = prefix.encodeToByteArray()
        val pLen = utf8.size
        if (pLen <= 0 || totalLength <= pLen || totalLength > 19) return null
        var base = totalLength.toLong()
        for (b in utf8) {
            val ub = b.toInt() and 0xFF
            if (ub !in 50..57) return null
            base = (base shl 3) or (ub - 50).toLong()
        }
        val shift = (totalLength - pLen) * 3
        val lo = base shl shift
        val hi = lo or ((1L shl shift) - 1L)
        return lo to hi
    }
}

/**
 * 預計算的靜態鍵盤幾何鄰鍵表（對應 `KeyboardLayout` 的 QWERTY 與 Dvorak 真實鍵位中心座標）。
 */
object KeyboardNeighborMap {
    data class Neighbor(
        val character: Char,
        val charIndex: Int,
        val penalty: Int
    )

    val qwerty: List<List<Neighbor>> = buildTable(LetterLayout.QWERTY)
    val dvorak: List<List<Neighbor>> = buildTable(LetterLayout.DVORAK)
    val empty: List<List<Neighbor>> = List(26) { emptyList() }

    fun table(layout: LetterLayout): List<List<Neighbor>> = when (layout) {
        LetterLayout.QWERTY -> qwerty
        LetterLayout.DVORAK -> dvorak
        LetterLayout.T9 -> empty
    }

    private fun buildTable(layout: LetterLayout): List<List<Neighbor>> {
        val coordsX = DoubleArray(26)
        val coordsY = DoubleArray(26)
        fun put(rowStr: String, xOffset: Double, y: Double) {
            for ((i, ch) in rowStr.withIndex()) {
                val idx = ch.code - 97
                coordsX[idx] = xOffset + i.toDouble()
                coordsY[idx] = y
            }
        }
        when (layout) {
            LetterLayout.QWERTY, LetterLayout.T9 -> {
                put("qwertyuiop", xOffset = 0.5, y = 0.5)
                put("asdfghjkl", xOffset = 1.0, y = 1.5)
                put("zxcvbnm", xOffset = 2.0, y = 2.5)
            }
            LetterLayout.DVORAK -> {
                put("pyfgcrl", xOffset = 2.30, y = 0.5)
                put("aoeuidhtns", xOffset = 0.50, y = 1.5)
                put("qjkxbmwvz", xOffset = 1.80, y = 2.5)
            }
        }
        val out = ArrayList<List<Neighbor>>(26)
        for (a in 0 until 26) {
            val list = mutableListOf<Pair<Neighbor, Double>>()
            for (b in 0 until 26) {
                if (a == b) continue
                val dx = coordsX[a] - coordsX[b]
                val dy = coordsY[a] - coordsY[b]
                val dist = sqrt(dx * dx + dy * dy)
                if (dist > 1.25) continue
                val pen = if (dist <= 1.06) 2350 else 2950
                val ch = (97 + b).toChar()
                list.add(Neighbor(character = ch, charIndex = b, penalty = pen) to dist)
            }
            list.sortBy { it.second }
            out.add(list.take(4).map { it.first })
        }
        return out
    }
}

/**
 * 吳語音節與聲母切分器。內建連續扁平 `ShortArray` 音節 Trie（`childTable`），
 * 零堆分配支援前端動態寬容區 `isPlausibleContinuation` 與後端音節格模糊邊 `fuzzyEdges`。
 */
class Syllabifier(
    val syllables: Set<String>,
    val initials: Set<String> = Wugniu.standaloneInitials.toSet(),
    val disallowedStandalonePartials: Set<String> = emptySet()
) {
    data class Token(
        val text: String,
        val start: Int,
        val end: Int,
        val kind: Kind
    ) {
        enum class Kind {
            SYLLABLE,
            INITIAL,
            PARTIAL
        }
    }

    data class AltSpec(
        val charIdx: Int,
        val penalty: Int,
        val fromTouch: Boolean
    )

    data class FuzzyEdge(
        val start: Int,
        val end: Int,
        val text: String,
        val kind: Token.Kind,
        val editCount: Int,
        val penalty: Int,
        val usedTouchSample: Boolean
    )

    data class Segmentation(
        val boundaries: List<Int>,
        val trailingPartial: String,
        val syllables: List<String>,
        val tokens: List<Token> = emptyList()
    )

    internal val prefixes: Set<String>
    internal val maxLength: Int
    private val childTable: ShortArray
    private val nodeSyllable: Array<String?>
    private val nodeInitial: Array<String?>

    init {
        val prefSet = HashSet<String>()
        var table = ShortArray(26 * 64) { -1 }
        var nodeCount = 1
        val sylList = ArrayList<String?>().apply { add(null) }
        val initList = ArrayList<String?>().apply { add(null) }

        fun ensureNodeCapacity(neededNodes: Int) {
            if (neededNodes * 26 > table.size) {
                val nextSize = max(neededNodes * 26, table.size * 2)
                val nextTable = ShortArray(nextSize) { -1 }
                System.arraycopy(table, 0, nextTable, 0, min(table.size, neededNodes * 26))
                table = nextTable
            }
        }

        fun insertWord(word: String, isSyllable: Boolean) {
            var cur = 0
            val p = StringBuilder(word.length)
            for (c in word) {
                p.append(c)
                prefSet.add(p.toString())
                val idx = charIndex(c)
                if (idx < 0) return
                val next = table[cur * 26 + idx].toInt()
                if (next >= 0) {
                    cur = next
                } else {
                    val newNode = nodeCount
                    nodeCount += 1
                    ensureNodeCapacity(nodeCount)
                    table[cur * 26 + idx] = newNode.toShort()
                    sylList.add(null)
                    initList.add(null)
                    cur = newNode
                }
            }
            if (isSyllable) {
                sylList[cur] = word
            } else {
                initList[cur] = word
            }
        }

        for (s in syllables) insertWord(s, isSyllable = true)
        for (initStr in initials) insertWord(initStr, isSyllable = false)

        this.prefixes = prefSet
        this.maxLength = max(
            syllables.maxOfOrNull { it.length } ?: 6,
            initials.maxOfOrNull { it.length } ?: 3
        )
        this.childTable = table.copyOf(nodeCount * 26)
        this.nodeSyllable = sylList.toTypedArray()
        this.nodeInitial = initList.toTypedArray()
    }

    /** O(1)／微秒級判定在 `rawInput` 之後輸入 `next` 是否能合法延續正在拼寫的音節或開啟新音節。 */
    fun isPlausibleContinuation(afterRawInput: String, next: Char): Boolean {
        val nextIdx = charIndex(next)
        if (nextIdx < 0) return true
        if (afterRawInput.isEmpty() || afterRawInput.endsWith("'") || afterRawInput.endsWith("´")) {
            return childTable[nextIdx] >= 0
        }
        val letters = ArrayList<Char>(24)
        val forced = HashSet<Int>()
        val startOffset = max(0, afterRawInput.length - 24)
        for (i in startOffset until afterRawInput.length) {
            val c = afterRawInput[i]
            if (c == '\'' || c == '´') {
                if (letters.isNotEmpty()) forced.add(letters.size)
            } else if (charIndex(c) >= 0) {
                letters.add(c)
            }
        }
        if (letters.isEmpty()) return childTable[nextIdx] >= 0
        val seg = segment(letters, forced)
        val lastTok = seg.tokens.lastOrNull() ?: return childTable[nextIdx] >= 0
        var cur = 0
        for (c in lastTok.text) {
            val ci = charIndex(c)
            if (ci < 0) {
                cur = -1
                break
            }
            cur = childTable[cur * 26 + ci].toInt()
            if (cur < 0) break
        }
        return when (lastTok.kind) {
            Token.Kind.INITIAL, Token.Kind.PARTIAL ->
                cur >= 0 && childTable[cur * 26 + nextIdx] >= 0
            Token.Kind.SYLLABLE -> {
                if (cur >= 0 && childTable[cur * 26 + nextIdx] >= 0) true
                else childTable[nextIdx] >= 0
            }
        }
    }

    /** 零遞迴展開每個起點的精確與 1-edit 模糊音節邊（每音節至多 1 處鄰鍵替換或相鄰雙鍵換位）。 */
    fun fuzzyEdges(
        letters: List<Char>,
        forced: Set<Int>,
        allowedAltsAt: List<List<AltSpec>>,
        allowTransposition: Boolean = true
    ): List<List<FuzzyEdge>> {
        val n = letters.size
        if (n == 0) return emptyList()
        val letterIdx = IntArray(n) { charIndex(letters[it]) }
        val allEdges = ArrayList<List<FuzzyEdge>>(n)

        for (i in 0 until n) {
            val byTarget = ArrayList<FuzzyEdge>()

            fun record(edge: FuzzyEdge) {
                val existingIdx = byTarget.indexOfFirst {
                    it.end == edge.end && it.text == edge.text && it.kind == edge.kind
                }
                if (existingIdx >= 0) {
                    if (edge.penalty < byTarget[existingIdx].penalty) {
                        byTarget[existingIdx] = edge
                    }
                } else {
                    byTarget.add(edge)
                }
            }

            fun finishExactWalk(
                startNode: Int,
                startQ: Int,
                editCount: Int,
                penalty: Int,
                usedTouch: Boolean
            ) {
                var bNode = startNode
                var q = startQ
                val syl0 = nodeSyllable[bNode]
                if (syl0 != null) {
                    record(FuzzyEdge(i, q, syl0, Token.Kind.SYLLABLE, editCount, penalty, usedTouch))
                } else if (editCount == 0 && q == n && q - i <= 3) {
                    val initStr = nodeInitial[bNode]
                    if (initStr != null) {
                        record(FuzzyEdge(i, q, initStr, Token.Kind.INITIAL, 0, penalty, usedTouch))
                    }
                }
                while (q < n && q - i < maxLength) {
                    if (forced.contains(q)) break
                    val cNext = letterIdx[q]
                    if (cNext < 0) break
                    val nxt = childTable[bNode * 26 + cNext].toInt()
                    if (nxt < 0) break
                    bNode = nxt
                    q += 1
                    val syl = nodeSyllable[bNode]
                    if (syl != null) {
                        record(FuzzyEdge(i, q, syl, Token.Kind.SYLLABLE, editCount, penalty, usedTouch))
                    } else if (editCount == 0 && q == n && q - i <= 3) {
                        val initStr = nodeInitial[bNode]
                        if (initStr != null) {
                            record(FuzzyEdge(i, q, initStr, Token.Kind.INITIAL, 0, penalty, usedTouch))
                        }
                    }
                }
            }

            var curNode = 0
            val limitStep = min(maxLength, n - i)
            for (step in 0 until limitStep) {
                val pos = i + step
                if (step > 0 && forced.contains(pos)) break
                val origIdx = letterIdx[pos]

                if (pos < allowedAltsAt.size) {
                    for (alt in allowedAltsAt[pos]) {
                        if (alt.charIdx != origIdx && alt.charIdx in 0..25) {
                            val branch = childTable[curNode * 26 + alt.charIdx].toInt()
                            if (branch >= 0) {
                                finishExactWalk(branch, pos + 1, 1, alt.penalty, alt.fromTouch)
                            }
                        }
                    }
                }

                if (allowTransposition && pos + 1 < n && step + 1 < maxLength && !forced.contains(pos + 1)) {
                    val nextIdx = letterIdx[pos + 1]
                    if (origIdx >= 0 && nextIdx >= 0 && origIdx != nextIdx) {
                        val n1 = childTable[curNode * 26 + nextIdx].toInt()
                        if (n1 >= 0) {
                            val n2 = childTable[n1 * 26 + origIdx].toInt()
                            if (n2 >= 0) {
                                finishExactWalk(n2, pos + 2, 1, 2150, false)
                            }
                        }
                    }
                }

                if (origIdx < 0) break
                val exactNext = childTable[curNode * 26 + origIdx].toInt()
                if (exactNext < 0) break
                curNode = exactNext
                val exactEnd = pos + 1
                val syl = nodeSyllable[curNode]
                if (syl != null) {
                    record(FuzzyEdge(i, exactEnd, syl, Token.Kind.SYLLABLE, 0, 0, false))
                } else if (exactEnd == n && exactEnd - i <= 3) {
                    val initStr = nodeInitial[curNode]
                    if (initStr != null) {
                        record(FuzzyEdge(i, exactEnd, initStr, Token.Kind.INITIAL, 0, 0, false))
                    }
                }
            }
            allEdges.add(byTarget)
        }
        return allEdges
    }

    fun edges(letters: List<Char>, forced: Set<Int>): List<List<Int>> {
        val n = letters.size
        val result = ArrayList<MutableList<Int>>(n + 1)
        repeat(n + 1) { result.add(mutableListOf()) }
        for (i in 0 until n) {
            val sb = StringBuilder(maxLength)
            var j = i
            while (j < n && j - i < maxLength) {
                if (j > i && forced.contains(j)) break
                sb.append(letters[j])
                j += 1
                val s = sb.toString()
                if (syllables.contains(s)) result[i].add(j)
                if (!prefixes.contains(s)) break
            }
        }
        return result
    }

    fun segment(input: String, forced: Set<Int> = emptySet()): Segmentation =
        segment(input.toList(), forced)

    fun segment(letters: List<Char>, forced: Set<Int> = emptySet()): Segmentation {
        val n = letters.size
        if (n == 0) return Segmentation(emptyList(), "", emptyList(), emptyList())
        val sylEdges = edges(letters, forced)

        val bestCost = IntArray(n + 1) { Int.MAX_VALUE }
        val bestBounds = Array<List<Int>>(n + 1) { emptyList() }
        bestCost[0] = 0
        for (i in 0 until n) {
            if (bestCost[i] == Int.MAX_VALUE) continue
            for (j in sylEdges[i]) {
                val syl = letters.subList(i, j).joinToString("")
                val candCost = bestCost[i] + stepCost(syl, n)
                val candBounds = bestBounds[i] + j
                if (isBetterPath(candCost, candBounds, bestCost[j], bestBounds[j])) {
                    bestCost[j] = candCost
                    bestBounds[j] = candBounds
                }
            }
        }

        var end = n
        while (end > 0 && bestCost[end] == Int.MAX_VALUE) end -= 1
        val boundaries = bestBounds[end]
        val outSyllables = ArrayList<String>(boundaries.size)
        var start = 0
        for (b in boundaries) {
            outSyllables.add(letters.subList(start, b).joinToString(""))
            start = b
        }
        val tail = letters.subList(end, n).joinToString("")
        val tokens = tokenize(letters, forced, sylEdges)
        return Segmentation(boundaries, tail, outSyllables, tokens)
    }

    private fun tokenize(
        letters: List<Char>,
        forced: Set<Int>,
        sylEdges: List<List<Int>>
    ): List<Token> {
        val n = letters.size
        val bestCost = IntArray(n + 1) { Int.MAX_VALUE }
        val bestBounds = Array<List<Int>>(n + 1) { emptyList() }
        val bestTokens = Array<List<Token>>(n + 1) { emptyList() }
        bestCost[0] = 0

        for (i in 0 until n) {
            if (bestCost[i] == Int.MAX_VALUE) continue
            for (j in sylEdges[i]) {
                val syl = letters.subList(i, j).joinToString("")
                val candCost = bestCost[i] + stepCost(syl, n)
                val candBounds = bestBounds[i] + j
                if (isBetterPath(candCost, candBounds, bestCost[j], bestBounds[j])) {
                    bestCost[j] = candCost
                    bestBounds[j] = candBounds
                    bestTokens[j] = bestTokens[i] + Token(syl, i, j, Token.Kind.SYLLABLE)
                }
            }

            val sub = StringBuilder(3)
            var j = i
            while (j < n && j - i < 3) {
                if (j > i && forced.contains(j)) break
                sub.append(letters[j])
                j += 1
                val initStr = sub.toString()
                if (initials.contains(initStr)) {
                    val candCost = bestCost[i] + 36
                    val candBounds = bestBounds[i] + j
                    if (isBetterPath(candCost, candBounds, bestCost[j], bestBounds[j])) {
                        bestCost[j] = candCost
                        bestBounds[j] = candBounds
                        bestTokens[j] = bestTokens[i] + Token(initStr, i, j, Token.Kind.INITIAL)
                    }
                }
            }

            val prefixTargets = ArrayList<Int>(forced.size + 1).apply {
                add(n)
                for (f in forced) {
                    if (f in (i + 1) until n) add(f)
                }
            }
            for (target in prefixTargets) {
                if (target - i > maxLength) continue
                if (forced.any { it in (i + 1) until target }) continue
                val rem = letters.subList(i, target).joinToString("")
                if (prefixes.contains(rem) &&
                    !syllables.contains(rem) &&
                    !initials.contains(rem) &&
                    !disallowedStandalonePartials.contains(rem)
                ) {
                    val candCost = bestCost[i] + 34
                    val candBounds = bestBounds[i] + target
                    if (isBetterPath(candCost, candBounds, bestCost[target], bestBounds[target])) {
                        bestCost[target] = candCost
                        bestBounds[target] = candBounds
                        bestTokens[target] = bestTokens[i] + Token(rem, i, target, Token.Kind.PARTIAL)
                    }
                }
            }
        }

        if (bestCost[n] != Int.MAX_VALUE) return bestTokens[n]
        var end = n
        while (end > 0 && bestCost[end] == Int.MAX_VALUE) end -= 1
        val out = bestTokens[end].toMutableList()
        if (end < n) {
            var segStart = end
            for (idx in (end + 1)..n) {
                if (idx == n || forced.contains(idx)) {
                    if (segStart < idx) {
                        out.add(Token(letters.subList(segStart, idx).joinToString(""), segStart, idx, Token.Kind.PARTIAL))
                    }
                    segStart = idx
                }
            }
        }
        return out
    }

    fun exactSyllableSegmentations(
        input: String,
        forced: Set<Int> = emptySet(),
        maxExtraSyllables: Int = 2,
        limit: Int = 12
    ): List<List<Token>> = exactSyllableSegmentations(input.toList(), forced, maxExtraSyllables, limit)

    fun exactSyllableSegmentations(
        letters: List<Char>,
        forced: Set<Int> = emptySet(),
        maxExtraSyllables: Int = 2,
        limit: Int = 12
    ): List<List<Token>> {
        val n = letters.size
        if (n == 0 || limit <= 0) return emptyList()
        val sylEdges = edges(letters, forced)
        val remaining = IntArray(n + 1) { Int.MAX_VALUE }
        remaining[n] = 0
        for (i in n - 1 downTo 0) {
            for (j in sylEdges[i]) {
                if (remaining[j] != Int.MAX_VALUE) {
                    remaining[i] = min(remaining[i], remaining[j] + 1)
                }
            }
        }
        if (remaining[0] == Int.MAX_VALUE) return emptyList()
        val minSyl = remaining[0]
        val maxSyl = minSyl + maxOf(0, maxExtraSyllables)

        val canReach = Array(maxSyl + 1) { BooleanArray(n + 1) }
        canReach[0][n] = true
        for (rem in 1..maxSyl) {
            for (i in 0 until n) {
                if (sylEdges[i].any { canReach[rem - 1][it] }) {
                    canReach[rem][i] = true
                }
            }
        }

        val sortedEdges = sylEdges.map { it.sortedDescending() }
        val results = mutableListOf<List<Token>>()
        val path = mutableListOf<Token>()
        fun walk(i: Int, rem: Int) {
            if (results.size >= limit) return
            if (rem == 0) {
                if (i == n) {
                    results.add(path.toList())
                }
                return
            }
            for (j in sortedEdges[i]) {
                if (canReach[rem - 1][j]) {
                    path.add(Token(letters.subList(i, j).joinToString(""), i, j, Token.Kind.SYLLABLE))
                    walk(j, rem - 1)
                    path.removeAt(path.lastIndex)
                    if (results.size >= limit) return
                }
            }
        }
        for (targetSyl in minSyl..maxSyl) {
            if (canReach[targetSyl][0]) {
                walk(0, targetSyl)
                if (results.size >= limit) break
            }
        }
        return results
    }

    fun minimalSyllableSegmentations(
        input: String,
        forced: Set<Int> = emptySet(),
        limit: Int = 8
    ): List<List<Token>> = exactSyllableSegmentations(input.toList(), forced, maxExtraSyllables = 0, limit = limit)

    fun minimalSyllableSegmentations(
        letters: List<Char>,
        forced: Set<Int> = emptySet(),
        limit: Int = 8
    ): List<List<Token>> = exactSyllableSegmentations(letters, forced, maxExtraSyllables = 0, limit = limit)

    companion object {
        private val singleCharBareSyllables: Set<String> = setOf("a", "e", "i", "o", "u", "y", "m", "n", "r")
        private val yinpingNasalAliasSyllables: Set<String> = setOf("mh", "nh", "nk")

        fun charIndex(c: Char): Int = if (c in 'a'..'z') c.code - 97 else -1

        private fun stepCost(syl: String, totalLength: Int): Int {
            if (yinpingNasalAliasSyllables.contains(syl)) return 40
            if (syl.length >= 3 &&
                (syl.startsWith("mh") || syl.startsWith("nh") || syl.startsWith("lh") ||
                    syl.startsWith("kn") || syl.startsWith("nk"))
            ) {
                return 12
            }
            return if (totalLength > 1 && singleCharBareSyllables.contains(syl)) 11 else 10
        }

        private fun isBetterPath(
            costA: Int,
            boundsA: List<Int>,
            costB: Int,
            boundsB: List<Int>
        ): Boolean {
            if (costA != costB) return costA < costB
            val len = min(boundsA.size, boundsB.size)
            for (i in 0 until len) {
                if (boundsA[i] != boundsB[i]) return boundsA[i] > boundsB[i]
            }
            return boundsA.size < boundsB.size
        }
    }
}
