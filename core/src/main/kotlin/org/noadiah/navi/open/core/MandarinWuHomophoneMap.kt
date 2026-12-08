package org.noadiah.navi.open.core

/**
 * 輕量執行期「普通話漢語拼音音節→吳語底層索引音節」同／近音諧音對照表，
 * 供普通話單字音近橋接與 `ASRConfusionIndex` 音節混淆索引共用。
 */
internal class MandarinWuHomophoneMap(
    pinyinSyllables: Set<String>,
    baseSyllables: Set<String>
) {
    data class Target(
        val dbSyllable: String,
        val penalty: Int
    )

    private val table: Map<String, List<Target>>

    init {
        val built = HashMap<String, List<Target>>(pinyinSyllables.size)
        for (py in pinyinSyllables) {
            val scoresByWu = HashMap<String, Int>()

            fun record(wuSyl: String, penalty: Int) {
                if (!baseSyllables.contains(wuSyl)) return
                val prev = scoresByWu[wuSyl]
                if (prev == null || penalty < prev) {
                    scoresByWu[wuSyl] = penalty
                }
            }

            colloquialOverrides[py]?.forEach { (ws, pen) -> record(ws, pen) }
            if (baseSyllables.contains(py)) {
                record(py, 90)
            }

            var pyInit = ""
            var pyFinal = py
            for ((prefix, _) in initialRules) {
                if (py.startsWith(prefix)) {
                    pyInit = prefix
                    pyFinal = py.substring(prefix.length)
                    break
                }
            }

            val wuOnsets: List<String> = if (pyInit.isEmpty()) {
                listOf("", "gh", "ng", "y", "w")
            } else {
                initialRules.firstOrNull { it.first == pyInit }?.second ?: listOf(pyInit)
            }

            val wuRhymes: List<String> = when {
                pyFinal == "i" && coronalSibilants.contains(pyInit) ->
                    listOf("y", "yq", "i", "iq", "eq", "z")
                pyFinal == "u" && (pyInit == "j" || pyInit == "q" || pyInit == "x" || pyInit == "y") ->
                    listOf("iu", "yu", "y", "iuq", "ioq")
                pyFinal == "an" && pyInit == "y" ->
                    listOf("ie", "yoe", "oe", "i")
                pyFinal == "e" && pyInit == "y" ->
                    listOf("ia", "iq", "yeq", "ie", "y")
                pyFinal == "uan" && (pyInit == "j" || pyInit == "q" || pyInit == "x" || pyInit == "y") ->
                    listOf("yoe", "oe", "ioq")
                pyFinal == "ue" && (pyInit == "j" || pyInit == "q" || pyInit == "x" || pyInit == "y") ->
                    listOf("ioq", "iuq", "iaq", "oe")
                pyFinal == "un" && (pyInit == "j" || pyInit == "q" || pyInit == "x" || pyInit == "y") ->
                    listOf("iuin", "iun", "in", "yoe")
                else -> finalRules[pyFinal] ?: listOf(pyFinal)
            }

            for ((oIdx, wo) in wuOnsets.withIndex()) {
                for ((rIdx, wr) in wuRhymes.withIndex()) {
                    val candidate = wo + wr
                    val pen = 130 + oIdx * 35 + rIdx * 25
                    record(candidate, pen)
                }
            }

            if (scoresByWu.isEmpty()) {
                val firstChar = py.firstOrNull()?.toString() ?: ""
                for (wu in baseSyllables) {
                    if (wu.startsWith(firstChar)) {
                        record(wu, 280)
                    }
                }
            }

            val sorted = scoresByWu.map { Target(it.key, it.value) }
                .sortedWith(compareBy<Target> { it.penalty }.thenBy { it.dbSyllable })
            built[py] = sorted.take(6)
        }
        table = built
    }

    fun targets(pinyinSyllable: String, limit: Int = 4): List<Target> {
        val list = table[pinyinSyllable] ?: return emptyList()
        return if (list.size > limit) list.take(limit) else list
    }

    companion object {
        private val colloquialOverrides: Map<String, List<Pair<String, Int>>> = mapOf(
            "nong" to listOf("non" to 40, "lon" to 170),
            "e" to listOf("gheq" to 110, "e" to 70, "eq" to 140, "ng" to 230),
            "me" to listOf("meq" to 70, "me" to 90, "mo" to 220),
            "si" to listOf("zy" to 80, "sy" to 90, "si" to 120, "seq" to 170, "sz" to 220),
            "wo" to listOf("ngu" to 120, "ueq" to 90, "wu" to 140, "oq" to 180, "gho" to 220),
            "se" to listOf("seq" to 70, "se" to 100, "saq" to 200),
            "ga" to listOf("gaeq" to 80, "ga" to 100, "ka" to 160, "kaeq" to 180),
            "bai" to listOf("baq" to 80, "be" to 140, "paq" to 180),
            "xiang" to listOf("sian" to 70, "shian" to 90, "zian" to 160),
            "ge" to listOf("gheq" to 90, "geq" to 110, "keq" to 160, "ka" to 180, "koq" to 220),
            "a" to listOf("aq" to 90, "a" to 80, "aeq" to 140),
            "la" to listOf("la" to 70, "laq" to 100, "laeq" to 130),
            "le" to listOf("leq" to 80, "laq" to 120, "loq" to 180),
            "na" to listOf("na" to 70, "naeq" to 140),
            "ning" to listOf("gnin" to 70, "nin" to 120),
            "sha" to listOf("sa" to 80, "saq" to 120, "saeq" to 140),
            "zhe" to listOf("geq" to 120, "tse" to 100, "zheq" to 180, "zeq" to 180),
            "nei" to listOf("ne" to 120, "gnin" to 200),
            "dei" to listOf("teq" to 100, "de" to 140),
            "sei" to listOf("zy" to 120, "seq" to 140, "se" to 160),
            "zhei" to listOf("zeq" to 120, "tseq" to 140, "diq" to 160),
            "nan" to listOf("noe" to 80, "nae" to 110, "ne" to 140),
            "nang" to listOf("non" to 120, "naon" to 120),
            "bo" to listOf("baq" to 100, "boq" to 120, "poq" to 160),
            "cha" to listOf("tsha" to 80, "tsho" to 100, "zo" to 160),
            "chai" to listOf("tsha" to 80, "ze" to 160),
            "tou" to listOf("deu" to 80, "theu" to 110, "teu" to 140),
            "nao" to listOf("nau" to 80, "lau" to 160),
            "meng" to listOf("man" to 80, "men" to 110, "mon" to 160),
            "tang" to listOf("daon" to 80, "thaon" to 110, "taon" to 140),
            "xiao" to listOf("siau" to 70, "shiau" to 90, "ciau" to 140),
            "hao" to listOf("hau" to 60, "ghau" to 120),
            "ni" to listOf("ni" to 60, "gni" to 100),
            "ta" to listOf("ta" to 80, "tha" to 80, "taeq" to 120, "da" to 140),
            "ba" to listOf("ba" to 80, "pa" to 100, "va" to 120, "vaq" to 140),
            "wa" to listOf("va" to 100, "ua" to 90, "uaeq" to 140),
            "ma" to listOf("ma" to 80, "mo" to 120, "maq" to 140),
            "di" to listOf("di" to 80, "ti" to 100, "diq" to 120),
            "zi" to listOf("zy" to 80, "tsy" to 100, "tzy" to 120),
            "chi" to listOf("chiq" to 80, "tshy" to 100, "tshiq" to 120),
            "shi" to listOf("zy" to 90, "sy" to 100, "seq" to 120, "zeq" to 140),
            "ren" to listOf("gnin" to 80, "zen" to 100, "nyin" to 140),
            "hen" to listOf("ghen" to 100, "hen" to 120),
            "wen" to listOf("ven" to 90, "men" to 110, "ueq" to 140),
            "fen" to listOf("fen" to 80, "ven" to 120),
            "qing" to listOf("chin" to 80, "tshin" to 100, "jin" to 120),
            "jing" to listOf("cin" to 80, "tsin" to 100, "jin" to 120),
            "xin" to listOf("sin" to 80, "shin" to 100, "zin" to 140),
            "guo" to listOf("koq" to 80, "ku" to 100, "ghoq" to 140),
            "hua" to listOf("gho" to 90, "hua" to 90, "wa" to 140),
            "zuo" to listOf("tsu" to 80, "zoq" to 100, "tsoq" to 120),
            "lai" to listOf("le" to 70, "lae" to 100),
            "qu" to listOf("chi" to 80, "chiu" to 100, "tshi" to 120),
            "you" to listOf("yeu" to 70, "ieu" to 110),
            "mei" to listOf("me" to 80, "m" to 140, "veq" to 200),
            "bu" to listOf("peq" to 100, "pu" to 100, "veq" to 180),
            "wei" to listOf("we" to 80, "ve" to 110, "ui" to 130),
            "shen" to listOf("sen" to 80, "zen" to 100, "sa" to 180),
            "cai" to listOf("tshe" to 80, "ze" to 100),
            "du" to listOf("tu" to 80, "du" to 100, "doq" to 140),
            "fa" to listOf("faeq" to 80, "fa" to 100, "va" to 140),
            "ke" to listOf("kheq" to 80, "khu" to 110, "keq" to 130),
            "da" to listOf("da" to 80, "du" to 100, "taeq" to 140),
            "shui" to listOf("sy" to 90, "se" to 110, "zy" to 140),
            "jiao" to listOf("ciau" to 80, "kau" to 100, "tsiau" to 120),
            "jue" to listOf("cioq" to 80, "koq" to 120, "jioq" to 140),
            "gang" to listOf("kaon" to 80, "gaeq" to 160),
            "yao" to listOf("yau" to 70, "iau" to 90, "ngau" to 160),
            "lao" to listOf("lau" to 70),
            "guai" to listOf("kua" to 90, "kuae" to 110),
            "er" to listOf("er" to 80, "gni" to 120, "ng" to 160)
        )

        private val initialRules: List<Pair<String, List<String>>> = listOf(
            "zh" to listOf("ts", "z", "tsh", "dz"),
            "ch" to listOf("tsh", "ts", "c", "z"),
            "sh" to listOf("s", "sh", "z", "zy"),
            "b" to listOf("p", "b", "v"),
            "p" to listOf("ph", "p", "b"),
            "m" to listOf("m", ""),
            "f" to listOf("f", "v"),
            "d" to listOf("t", "d"),
            "t" to listOf("th", "t", "d"),
            "n" to listOf("n", "gn", "l", "ny"),
            "l" to listOf("l", "n"),
            "g" to listOf("k", "g", "gh"),
            "k" to listOf("kh", "k", "g"),
            "h" to listOf("h", "gh", ""),
            "j" to listOf("c", "j", "ts", "z"),
            "q" to listOf("ch", "tsh", "c", "j"),
            "x" to listOf("sh", "s", "z", "y"),
            "r" to listOf("z", "gn", "ny", "l"),
            "z" to listOf("ts", "z"),
            "c" to listOf("tsh", "ts", "z"),
            "s" to listOf("s", "z", "sh"),
            "y" to listOf("y", "gh", "gn", ""),
            "w" to listOf("w", "v", "u", "gh", "ng")
        )

        private val finalRules: Map<String, List<String>> = mapOf(
            "a" to listOf("a", "aq", "ae", "aeq", "o"),
            "o" to listOf("o", "oq", "u", "uq", "ueq"),
            "e" to listOf("e", "eq", "eu", "aeq", "oq", "u"),
            "i" to listOf("i", "iq", "ie", "y", "yq"),
            "u" to listOf("u", "uq", "eu", "y", "yu", "iu"),
            "v" to listOf("iu", "yu", "y", "iuq"),
            "ai" to listOf("e", "ae", "a", "aq", "aeq"),
            "ei" to listOf("e", "ei", "eq", "i", "y"),
            "ao" to listOf("au", "oq", "o"),
            "ou" to listOf("eu", "u", "oq"),
            "an" to listOf("oe", "e", "ae", "an"),
            "en" to listOf("en", "eq", "in", "an"),
            "ang" to listOf("aon", "an", "aq"),
            "eng" to listOf("en", "an", "on"),
            "ong" to listOf("on", "oq", "aon"),
            "ia" to listOf("ia", "iaq", "a"),
            "ie" to listOf("iq", "ia", "ie", "i", "iaq"),
            "iao" to listOf("iau", "au"),
            "iu" to listOf("ieu", "iu", "eu"),
            "ian" to listOf("ie", "i", "ian", "ae"),
            "in" to listOf("in", "iq", "en"),
            "iang" to listOf("ian", "iaon"),
            "ing" to listOf("in", "iq", "en"),
            "iong" to listOf("ion", "on"),
            "ua" to listOf("ua", "uaq", "o"),
            "uo" to listOf("u", "uo", "ueq", "oq"),
            "uai" to listOf("ue", "ua", "uae"),
            "ui" to listOf("ue", "e", "y", "ui"),
            "uan" to listOf("uoe", "oe", "uae"),
            "un" to listOf("uen", "un", "en"),
            "uang" to listOf("uaon", "aon", "uan"),
            "ue" to listOf("ioq", "iaq", "iuq", "oe"),
            "van" to listOf("yoe", "oe", "iu"),
            "ve" to listOf("ioq", "iuq", "oe"),
            "vn" to listOf("iun", "iuin", "in")
        )

        private val coronalSibilants = setOf("z", "c", "s", "zh", "ch", "sh", "r")
    }
}
