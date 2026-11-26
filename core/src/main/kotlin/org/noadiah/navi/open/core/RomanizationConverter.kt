package org.noadiah.navi.open.core

data class RomanizationRule(
    val pattern: String,
    val template: String
)

class RomanizationConverter(val rules: List<RomanizationRule>) {
    private val compiled: List<Pair<Regex, String>> = rules.map { Regex(it.pattern) to it.template }

    fun convert(syllable: String): String {
        var result = syllable
        for ((regex, template) in compiled) {
            result = regex.replace(result, template)
        }
        return result
    }

    fun convertReading(reading: String): String =
        reading.split(" ").filter { it.isNotEmpty() }.joinToString(" ") { convert(it) }

    companion object {
        val identity = RomanizationConverter(emptyList())
    }
}

val RomanizationScheme.rulesFromWugniu: List<RomanizationRule>
    get() = when (this) {
        RomanizationScheme.WUGNIU -> emptyList()
        RomanizationScheme.YAHWE -> listOf(
            RomanizationRule("^er$", "r"),
            RomanizationRule("^gn(?!i)", "nyi"),
            RomanizationRule("^gn", "ny"),
            RomanizationRule("iuq$", "iuih"),
            RomanizationRule("iun$", "iuin"),
            RomanizationRule("q$", "h")
        )
        RomanizationScheme.QIAN_NAIRONG -> listOf(
            RomanizationRule("^([mnl])h", "$1"),
            RomanizationRule("^(g|k)n", "n"),
            RomanizationRule("^nk", "ng"),
            RomanizationRule("^(tsh|ts|s|z)yu$", "$1y"),
            RomanizationRule("^gh", "hh"),
            RomanizationRule("^(c|j|[csz]h)i(?=u)", "$1"),
            RomanizationRule("^([bdgj])", "$1h"),
            RomanizationRule("q", "k"),
            RomanizationRule("ch", "q"),
            RomanizationRule("c", "j"),
            RomanizationRule("^sh", "x"),
            RomanizationRule("zh", "xh"),
            RomanizationRule("z", "sh"),
            RomanizationRule("tsh", "c"),
            RomanizationRule("ts", "z"),
            RomanizationRule("^p(?!h)", "b"),
            RomanizationRule("^t(?!h)", "d"),
            RomanizationRule("^k(?!h)", "g"),
            RomanizationRule("^([ptk])h", "$1"),
            RomanizationRule("v", "fh"),
            RomanizationRule("^wue", "we"),
            RomanizationRule("^([yw])", "$1h"),
            RomanizationRule("^i(?=[aeou])", "y"),
            RomanizationRule("^u(?=[aeo])", "w"),
            RomanizationRule("^i(?=n|k|$)", "yi"),
            RomanizationRule("^u$", "wu"),
            RomanizationRule("iu", "yu"),
            RomanizationRule("(yh?)oe", "$1uoe"),
            RomanizationRule("(jh?|q|xh?)ioe", "$1uoe"),
            RomanizationRule("(nh?)ioe", "$1yuoe"),
            RomanizationRule("au", "ao"),
            RomanizationRule("eu", "ou"),
            RomanizationRule("iou", "iu"),
            RomanizationRule("aon", "ang"),
            RomanizationRule("on", "ong"),
            RomanizationRule("uk", "uik"),
            RomanizationRule("^(?![yw])(.+)uen$", "$1un")
        )
    }

fun RomanizationScheme.converterFromWugniu(): RomanizationConverter =
    RomanizationConverter(rulesFromWugniu)
