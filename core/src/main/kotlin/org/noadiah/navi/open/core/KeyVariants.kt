package org.noadiah.navi.open.core

/**
 * 按鍵長按變體（首項即按鍵本身，短按上屏首項）。
 * 對齊 iOS：中文標點一律全角，變體依序由左至右；英文模式底列逗號、句號沒有選單。
 */
object KeyVariants {
    private val currencyCandidates = listOf("£", "¢", "¥", "$", "₽", "€", "﷼", "₩", "฿", "\u20C1")

    fun options(
        forCharacter: String,
        englishMode: Boolean = false,
        currencySymbol: String = "¥"
    ): List<String>? {
        if (englishMode && (forCharacter == "，" || forCharacter == "。")) return null
        return when (forCharacter) {
            "「" -> listOf("「", "『", "“", "‘", "\"")
            "」" -> listOf("」", "』", "”", "’", "\"")
            "：" -> listOf("：", ":")
            "；" -> listOf("；", ";")
            "（" -> listOf("（", "(")
            "）" -> listOf("）", ")")
            "？" -> listOf("？", "?")
            "！" -> listOf("！", "!")
            "。" -> listOf("。", ".")
            "，" -> listOf("，", ",")
            "【" -> listOf("【", "〖", "[")
            "】" -> listOf("】", "〗", "]")
            "《" -> listOf("《", "〈", "<")
            "》" -> listOf("》", "〉", ">")
            "—" -> listOf("—", "——")
            "…" -> listOf("…", "……")
            in currencyCandidates -> currencyOptions(currencySymbol)
            else -> null
        }
    }

    fun currencyOptions(main: String): List<String> {
        val list = mutableListOf<String>()
        if (main.isNotEmpty()) list.add(main)
        for (symbol in currencyCandidates) {
            if (symbol !in list) list.add(symbol)
        }
        return list
    }
}