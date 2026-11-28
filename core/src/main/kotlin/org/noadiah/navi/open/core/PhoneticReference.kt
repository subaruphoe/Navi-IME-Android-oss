package org.noadiah.navi.open.core

import kotlin.math.min

/**
 * 三套拼音參考表，支援依用戶當前方案、尖團、擦音簡打與口音設定動態過濾及轉寫。
 */
data class PhoneticReferenceEntry(
    val yahwe: String,
    val wugniu: String,
    val qian: String,
    val simplified: String,
    val traditional: String = simplified
) {
    fun spelling(scheme: RomanizationScheme): String = when (scheme) {
        RomanizationScheme.WUGNIU -> wugniu
        RomanizationScheme.YAHWE -> yahwe
        RomanizationScheme.QIAN_NAIRONG -> qian
    }

    fun examples(script: ScriptOutput): String =
        if (script == ScriptOutput.TRADITIONAL) traditional else simplified
}

object PhoneticReference {
    /** 未合流基準輔音表（27 條）。 */
    val consonants: List<PhoneticReferenceEntry> = listOf(
        PhoneticReferenceEntry("p", "p", "b", "巴百"),
        PhoneticReferenceEntry("ph", "ph", "p", "怕捧"),
        PhoneticReferenceEntry("b", "b", "bh", "旁别", traditional = "旁別"),
        PhoneticReferenceEntry("m", "m", "mh", "没母", traditional = "沒母"),
        PhoneticReferenceEntry("f", "f", "f", "夫反"),
        PhoneticReferenceEntry("v", "v", "fh", "佛犯"),
        PhoneticReferenceEntry("t", "t", "d", "多德"),
        PhoneticReferenceEntry("th", "th", "t", "体通", traditional = "體通"),
        PhoneticReferenceEntry("d", "d", "dh", "地同"),
        PhoneticReferenceEntry("n", "n", "n", "纳努", traditional = "納努"),
        PhoneticReferenceEntry("ny", "gn", "nh", "尼女"),
        PhoneticReferenceEntry("l", "l", "lh", "勒路"),
        PhoneticReferenceEntry("lh", "lh", "", "了拉"),
        PhoneticReferenceEntry("ts", "ts", "z", "煮增质", traditional = "煮增質"),
        PhoneticReferenceEntry("tsh", "tsh", "c", "处仓出", traditional = "處倉出"),
        PhoneticReferenceEntry("s", "s", "s", "书三", traditional = "書三"),
        PhoneticReferenceEntry("z", "z", "sh", "传食", traditional = "傳食"),
        PhoneticReferenceEntry("c", "c", "j", "居尖"),
        PhoneticReferenceEntry("ch", "ch", "q", "曲青"),
        PhoneticReferenceEntry("j", "j", "jh", "求极", traditional = "求極"),
        PhoneticReferenceEntry("sh", "sh", "x", "戏血", traditional = "戲血"),
        PhoneticReferenceEntry("zh", "zh", "xh", "谢墙", traditional = "謝牆"),
        PhoneticReferenceEntry("k", "k", "g", "工各"),
        PhoneticReferenceEntry("kh", "kh", "k", "苦客"),
        PhoneticReferenceEntry("g", "g", "gh", "共搞"),
        PhoneticReferenceEntry("ng", "ng", "ng", "鹅牙", traditional = "鵝牙"),
        PhoneticReferenceEntry("h", "h", "h", "好黑"),
        PhoneticReferenceEntry("gh / w / y", "gh / w / y", "hh / wh / yh", "红胡夜", traditional = "紅胡夜")
    )

    /** 未合流基準元音表（51 條，含老派 -ae 與噝音 -yu 韻系，已移除詞庫不使用的 ou）。 */
    val vowels: List<PhoneticReferenceEntry> = listOf(
        PhoneticReferenceEntry("a", "a", "a", "蟹"),
        PhoneticReferenceEntry("ua", "ua", "ua", "怪"),
        PhoneticReferenceEntry("ia", "ia", "ia", "写", traditional = "寫"),
        PhoneticReferenceEntry("o", "o", "o", "沙"),
        PhoneticReferenceEntry("io", "io", "io", "靴"),
        PhoneticReferenceEntry("y", "y", "y", "斯"),
        PhoneticReferenceEntry("yu", "yu", "y", "书", traditional = "書"),
        PhoneticReferenceEntry("i", "i", "i", "移"),
        PhoneticReferenceEntry("u", "u", "u", "副"),
        PhoneticReferenceEntry("iu", "iu", "(y)u", "喂", traditional = "餵"),
        PhoneticReferenceEntry("e", "e", "e", "雷"),
        PhoneticReferenceEntry("ue", "ue", "ue", "会", traditional = "會"),
        PhoneticReferenceEntry("ae", "ae", "ae", "兰", traditional = "蘭"),
        PhoneticReferenceEntry("uae", "uae", "uae", "关", traditional = "關"),
        PhoneticReferenceEntry("iae", "iae", "iae", "也"),
        PhoneticReferenceEntry("au", "au", "ao", "包"),
        PhoneticReferenceEntry("iau", "iau", "iao", "萧", traditional = "蕭"),
        PhoneticReferenceEntry("eu", "eu", "ou", "勾"),
        PhoneticReferenceEntry("ieu", "ieu", "iou", "旧", traditional = "舊"),
        PhoneticReferenceEntry("ie", "ie", "ie", "先"),
        PhoneticReferenceEntry("oe", "oe", "oe", "干"),
        PhoneticReferenceEntry("uoe", "uoe", "uoe", "碗"),
        PhoneticReferenceEntry("ioe", "ioe", "ioe", "捐"),
        PhoneticReferenceEntry("an", "an", "an", "梗"),
        PhoneticReferenceEntry("uan", "uan", "uan", "横", traditional = "橫"),
        PhoneticReferenceEntry("ian", "ian", "ian", "阳", traditional = "陽"),
        PhoneticReferenceEntry("aon", "aon", "ang", "刚", traditional = "剛"),
        PhoneticReferenceEntry("uaon", "uaon", "uang", "黄", traditional = "黃"),
        PhoneticReferenceEntry("iaon", "iaon", "iang", "旺"),
        PhoneticReferenceEntry("on", "on", "ong", "东", traditional = "東"),
        PhoneticReferenceEntry("ion", "ion", "iong", "兄"),
        PhoneticReferenceEntry("en", "en", "en", "真"),
        PhoneticReferenceEntry("uen", "uen", "uen", "昆"),
        PhoneticReferenceEntry("in", "in", "in", "清"),
        PhoneticReferenceEntry("iu(i)n", "iun", "(y)un", "君"),
        PhoneticReferenceEntry("aeh", "aeq", "ak", "鸭", traditional = "鴨"),
        PhoneticReferenceEntry("uaeh", "uaeq", "uak", "刮"),
        PhoneticReferenceEntry("iaeh", "iaeq", "iak", "甲"),
        PhoneticReferenceEntry("ah", "aq", "ak", "格"),
        PhoneticReferenceEntry("uah", "uaq", "uak", "呱"),
        PhoneticReferenceEntry("iah", "iaq", "iak", "脚", traditional = "腳"),
        PhoneticReferenceEntry("eh", "eq", "ek", "黑"),
        PhoneticReferenceEntry("ueh", "ueq", "uek", "阔", traditional = "闊"),
        PhoneticReferenceEntry("ih", "iq", "ik", "立"),
        PhoneticReferenceEntry("iuih", "iuq", "yuik", "决", traditional = "決"),
        PhoneticReferenceEntry("oh", "oq", "ok", "读", traditional = "讀"),
        PhoneticReferenceEntry("ioh", "ioq", "iok", "局"),
        PhoneticReferenceEntry("r", "er", "er", "而"),
        PhoneticReferenceEntry("m", "m", "m", "无", traditional = "無"),
        PhoneticReferenceEntry("mh", "mh", "", "姆"),
        PhoneticReferenceEntry("n", "n", "n", "尔", traditional = "爾"),
        PhoneticReferenceEntry("nh", "nh", "", "嗯"),
        PhoneticReferenceEntry("ng", "ng", "ng", "五")
    )

    fun consonants(
        scheme: RomanizationScheme,
        distinguishesTsiedoe: Boolean = false,
        affricateShorthand: Boolean = false,
        accent: AccentOptions = AccentOptions.newStyle
    ): List<PhoneticReferenceEntry> {
        val usesShorthand = affricateShorthand && scheme != RomanizationScheme.QIAN_NAIRONG
        val hidesZh = distinguishesTsiedoe || accent.mergesZhiJi || usesShorthand

        return consonants.mapNotNull { entry ->
            when {
                entry.wugniu == "lh" && scheme == RomanizationScheme.QIAN_NAIRONG -> null
                entry.wugniu == "zh" && hidesZh -> null
                entry.wugniu == "ts" && usesShorthand ->
                    PhoneticReferenceEntry("tz", "tz", entry.qian, entry.simplified, traditional = entry.traditional)
                entry.wugniu == "tsh" && usesShorthand ->
                    PhoneticReferenceEntry("ts", "ts", entry.qian, entry.simplified, traditional = entry.traditional)
                entry.wugniu == "c" && distinguishesTsiedoe ->
                    PhoneticReferenceEntry(entry.yahwe, entry.wugniu, entry.qian, "居鸡", traditional = "居雞")
                entry.wugniu == "ch" && distinguishesTsiedoe ->
                    PhoneticReferenceEntry(entry.yahwe, entry.wugniu, entry.qian, "曲气", traditional = "曲氣")
                else -> entry
            }
        }
    }

    fun vowels(
        scheme: RomanizationScheme,
        accent: AccentOptions = AccentOptions.newStyle,
        checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME
    ): List<PhoneticReferenceEntry> {
        val filtered = vowels.filter { entry ->
            when (entry.wugniu) {
                "ie" -> !accent.mergesIeI
                "ae", "uae", "iae" -> !accent.mergesAeE
                "yu" -> scheme != RomanizationScheme.QIAN_NAIRONG && !accent.mergesYuY
                "uoe" -> !accent.mergesUoeOe
                "an", "uan", "ian" -> !accent.mergesAonAn
                "aeq", "uaeq", "iaeq" -> scheme != RomanizationScheme.QIAN_NAIRONG && !accent.mergesAehAh
                "iaq" -> !accent.mergesIaqIq
                "eq" -> !accent.mergesAhEh
                "ueq" -> !accent.mergesAhEh && !accent.mergesUeqOq
                "iuq" -> !accent.mergesIuhIoh
                "mh", "nh" -> scheme != RomanizationScheme.QIAN_NAIRONG
                else -> true
            }
        }
        if (checkedToneCoda.effective(scheme) == scheme.defaultCheckedToneCoda) {
            return filtered
        }
        return filtered.map { entry ->
            PhoneticReferenceEntry(
                Wugniu.applyCheckedToneCoda(entry.yahwe, coda = checkedToneCoda, scheme = RomanizationScheme.YAHWE),
                Wugniu.applyCheckedToneCoda(entry.wugniu, coda = checkedToneCoda, scheme = RomanizationScheme.WUGNIU),
                Wugniu.applyCheckedToneCoda(entry.qian, coda = checkedToneCoda, scheme = RomanizationScheme.QIAN_NAIRONG),
                entry.simplified,
                traditional = entry.traditional
            )
        }
    }
}

/**
 * 參考表按原始次序排版；較長的複合聲母跨兩欄，其餘每格一欄。
 */
object PhoneticReferenceRows {
    data class Cell(
        val index: Int,
        val entry: PhoneticReferenceEntry,
        val span: Int
    )

    fun make(
        entries: List<PhoneticReferenceEntry>,
        scheme: RomanizationScheme,
        columns: Int
    ): List<List<Cell>> {
        if (columns <= 0) return emptyList()
        val rows = mutableListOf<List<Cell>>()
        var current = mutableListOf<Cell>()
        var used = 0
        for ((index, entry) in entries.withIndex()) {
            val span = min(columns, if (entry.spelling(scheme).contains(" / ")) 2 else 1)
            if (used + span > columns && current.isNotEmpty()) {
                rows.add(current)
                current = mutableListOf()
                used = 0
            }
            current.add(Cell(index = index, entry = entry, span = span))
            used += span
            if (used == columns) {
                rows.add(current)
                current = mutableListOf()
                used = 0
            }
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }
}
