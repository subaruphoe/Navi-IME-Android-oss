package org.noadiah.navi.open.core

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 跨平台鍵值儲存抽象介面。
 * Android 端由 `SharedPreferences` 實作，JVM 測試端由 `InMemoryKeyValueStore` 實作。
 */
interface KeyValueStore {
    fun getBoolean(key: String, default: Boolean = false): Boolean
    fun hasKey(key: String): Boolean
    fun setBoolean(key: String, value: Boolean)
    fun setBoolean(value: Boolean, key: String) = setBoolean(key, value)
    fun getInt(key: String, default: Int = 0): Int
    fun setInt(key: String, value: Int)
    fun setInt(value: Int, key: String) = setInt(key, value)
    fun getDouble(key: String, default: Double = 0.0): Double
    fun setDouble(key: String, value: Double)
    fun setDouble(value: Double, key: String) = setDouble(key, value)
    fun getString(key: String): String?
    fun setString(key: String, value: String?)
    fun getBytes(key: String): ByteArray?
    fun setBytes(key: String, value: ByteArray?)
    fun setBytes(value: ByteArray?, key: String) = setBytes(key, value)
    fun remove(key: String)
    fun allKeys(): Set<String>
}

class InMemoryKeyValueStore : KeyValueStore {
    private val map = ConcurrentHashMap<String, Any>()

    override fun hasKey(key: String): Boolean = map.containsKey(key)
    override fun getBoolean(key: String, default: Boolean): Boolean = (map[key] as? Boolean) ?: default
    override fun setBoolean(key: String, value: Boolean) { map[key] = value }
    override fun getInt(key: String, default: Int): Int = (map[key] as? Number)?.toInt() ?: default
    override fun setInt(key: String, value: Int) { map[key] = value }
    override fun getDouble(key: String, default: Double): Double = (map[key] as? Number)?.toDouble() ?: default
    override fun setDouble(key: String, value: Double) { map[key] = value }
    override fun getString(key: String): String? = map[key] as? String
    override fun setString(key: String, value: String?) {
        val (k, v) = if (value != null && value.startsWith("navi.") && !key.startsWith("navi.")) {
            value to key
        } else {
            key to value
        }
        if (v == null) map.remove(k) else map[k] = v
    }
    override fun getBytes(key: String): ByteArray? = (map[key] as? ByteArray)?.clone()
    override fun setBytes(key: String, value: ByteArray?) {
        if (value == null) map.remove(key) else map[key] = value.clone()
    }
    override fun remove(key: String) { map.remove(key) }
    override fun allKeys(): Set<String> = map.keys.toSet()
}

/**
 * 「鼻介音簡打」與「鼻音省略」互斥與鎖定規則：任一項開啟時，另一項關閉並鎖定（錢拼無「鼻音省略」，故在錢拼下不鎖定「鼻介音簡打」）。
 */
object NasalShorthandPolicy {
    data class State(
        val nasalMedial: Boolean,
        val palatalNasal: Boolean,
        val isNasalMedialLocked: Boolean = false,
        val isPalatalNasalLocked: Boolean = false
    )

    fun supportsPalatalNasal(scheme: RomanizationScheme): Boolean =
        scheme != RomanizationScheme.QIAN_NAIRONG

    fun effectiveState(
        scheme: RomanizationScheme,
        storedNasalMedial: Boolean,
        storedPalatalNasal: Boolean
    ): State {
        if (!supportsPalatalNasal(scheme)) {
            return State(
                nasalMedial = storedNasalMedial,
                palatalNasal = false,
                isNasalMedialLocked = false,
                isPalatalNasalLocked = true
            )
        }
        if (storedNasalMedial) {
            return State(
                nasalMedial = true,
                palatalNasal = false,
                isNasalMedialLocked = false,
                isPalatalNasalLocked = true
            )
        }
        if (storedPalatalNasal) {
            return State(
                nasalMedial = false,
                palatalNasal = true,
                isNasalMedialLocked = true,
                isPalatalNasalLocked = false
            )
        }
        return State(
            nasalMedial = false,
            palatalNasal = false,
            isNasalMedialLocked = false,
            isPalatalNasalLocked = false
        )
    }

    fun settingNasalMedial(
        enabled: Boolean,
        scheme: RomanizationScheme,
        storedPalatalNasal: Boolean
    ): State = effectiveState(
        scheme = scheme,
        storedNasalMedial = enabled,
        storedPalatalNasal = if (enabled) false else storedPalatalNasal
    )

    fun settingPalatalNasal(
        enabled: Boolean,
        scheme: RomanizationScheme,
        storedNasalMedial: Boolean
    ): State = effectiveState(
        scheme = scheme,
        storedNasalMedial = if (enabled) false else storedNasalMedial,
        storedPalatalNasal = enabled
    )

    fun canEditNasalMedial(
        scheme: RomanizationScheme,
        storedNasalMedial: Boolean,
        storedPalatalNasal: Boolean
    ): Boolean = !effectiveState(scheme, storedNasalMedial, storedPalatalNasal).palatalNasal

    fun canEditPalatalNasal(
        scheme: RomanizationScheme,
        storedNasalMedial: Boolean,
        storedPalatalNasal: Boolean
    ): Boolean = supportsPalatalNasal(scheme) &&
        !effectiveState(scheme, storedNasalMedial, storedPalatalNasal).nasalMedial
}

/** 輸出字形與 App 介面變體（`wuu-Hant` 繁體滬語 ／ `wuu-Hans` 簡體滬語）。 */
enum class ScriptOutput(val rawValue: String) {
    TRADITIONAL("traditional"),
    SIMPLIFIED("simplified");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            TRADITIONAL -> "繁體"
            SIMPLIFIED -> "简体"
        }

    val localeIdentifier: String
        get() = when (this) {
            TRADITIONAL -> "wuu-Hant"
            SIMPLIFIED -> "wuu-Hans"
        }

    companion object {
        fun fromRawValue(raw: String?): ScriptOutput =
            entries.firstOrNull { it.rawValue == raw } ?: TRADITIONAL
    }
}

/** 主 App 圖標款式（對應系統桌面替換圖標與 App 內展示圖標，對齊 iOS Build 29 `NaviAppIcon`）。 */
enum class NaviAppIcon(val rawValue: String) {
    GENESIS("genesis"),
    SEIGAIHA("seigaiha");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            GENESIS -> "創世記"
            SEIGAIHA -> "青海波"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    val alternateIconName: String?
        get() = when (this) {
            GENESIS -> null
            SEIGAIHA -> "AppIconSeigaiha"
        }

    val previewImageName: String
        get() = when (this) {
            GENESIS -> "OnboardingAppIcon"
            SEIGAIHA -> "SeigaihaAppIcon"
        }

    companion object {
        fun fromRawValue(raw: String?): NaviAppIcon =
            entries.firstOrNull { it.rawValue == raw } ?: GENESIS

        fun fromAlternateIconName(name: String?): NaviAppIcon = when (name) {
            "AppIconSeigaiha" -> SEIGAIHA
            else -> GENESIS
        }

        fun load(store: KeyValueStore = NaviSettingsStore.defaults): NaviAppIcon =
            fromRawValue(store.getString(NaviSettingsKey.appIcon))
    }
}

/** 拼音方案。Wugniu 為權威存儲，其餘方案由 `RomanizationConverter` 規則推導。 */
enum class RomanizationScheme(val rawValue: String) {
    WUGNIU("wugniu"),
    YAHWE("yahwe"),
    QIAN_NAIRONG("qianNairong");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            WUGNIU -> "吳語學堂拼音"
            YAHWE -> "吳語協會式"
            QIAN_NAIRONG -> "錢乃榮方案"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    /** 該方案原生的入聲韻尾（學堂 `-q`、協會 `-h`、錢拼 `-k`）。 */
    val defaultCheckedToneCoda: CheckedToneCoda
        get() = when (this) {
            WUGNIU -> CheckedToneCoda.Q
            YAHWE -> CheckedToneCoda.H
            QIAN_NAIRONG -> CheckedToneCoda.K
        }

    companion object {
        fun fromRawValue(raw: String?): RomanizationScheme =
            entries.firstOrNull { it.rawValue == raw } ?: WUGNIU
    }
}

/** 入聲韻尾自選設定（跟牢方案 ／ `-q` ／ `-h` ／ `-k`）。 */
enum class CheckedToneCoda(val rawValue: String) {
    FOLLOW_SCHEME("follow"),
    Q("q"),
    H("h"),
    K("k");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            FOLLOW_SCHEME -> "跟牢方案"
            Q -> "-q"
            H -> "-h"
            K -> "-k"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    val codaLetter: Char?
        get() = when (this) {
            FOLLOW_SCHEME -> null
            Q -> 'q'
            H -> 'h'
            K -> 'k'
        }

    fun effective(scheme: RomanizationScheme): CheckedToneCoda = when (this) {
        FOLLOW_SCHEME -> scheme.defaultCheckedToneCoda
        Q, H, K -> this
    }

    fun normalizedSelection(scheme: RomanizationScheme): CheckedToneCoda =
        if (this == scheme.defaultCheckedToneCoda) FOLLOW_SCHEME else this

    companion object {
        fun availableOptions(scheme: RomanizationScheme): List<CheckedToneCoda> {
            val native = scheme.defaultCheckedToneCoda
            val others = listOf(Q, H, K).filter { it != native }
            return listOf(FOLLOW_SCHEME) + others
        }

        fun fromRawValue(raw: String?): CheckedToneCoda =
            entries.firstOrNull { it.rawValue == raw } ?: FOLLOW_SCHEME

        fun load(store: KeyValueStore = NaviSettingsStore.defaults): CheckedToneCoda =
            fromRawValue(store.getString(NaviSettingsKey.checkedToneCoda))
    }
}

/** 專業領域下載型拓展詞庫包（藥品、宗教、人名、電腦、科技、商業、法律、語言學、網絡熱詞）。 */
enum class LexiconDomain(val rawValue: String) {
    MEDICINE("medicine"),
    RELIGION("religion"),
    NAMES("names"),
    COMPUTING("computing"),
    SCIENCE_TECH("science_tech"),
    BUSINESS("business"),
    LAW("law"),
    LINGUISTICS("linguistics"),
    SLANG("slang");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            MEDICINE -> "藥品"
            RELIGION -> "宗教"
            NAMES -> "人名"
            COMPUTING -> "電腦"
            SCIENCE_TECH -> "科技"
            BUSINESS -> "商業"
            LAW -> "法律"
            LINGUISTICS -> "語言學"
            SLANG -> "網絡熱詞"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    val subtitle: String
        get() = when (this) {
            MEDICINE -> "中西藥名、抗生素、慢病藥、靶向藥搭常用醫療術語。"
            RELIGION -> "佛教、基督宗教、猶太教、道教、伊斯蘭教搭傳統術數詞彙。"
            NAMES -> "古今歷史名人、學者、作家搭上海文化人物。"
            COMPUTING -> "軟硬體、寫程序、網路、系統搭資料庫。"
            SCIENCE_TECH -> "人工智能、半導體、航太、理化生醫搭現代工程。"
            BUSINESS -> "金融、財經、貿易、會計、投資搭企業管理。"
            LAW -> "民商法、刑法、打官司、法條術語搭司法實務。"
            LINGUISTICS -> "語音、音系、漢語音韻、方言調查搭句法語義術語。"
            SLANG -> "網路流行語、衝浪熱梗、職場黑話搭二次元詞彙。"
        }

    fun subtitle(script: ScriptOutput): String = NaviI18n.text(subtitle, script)

    val estimatedEntryCount: Int
        get() = when (this) {
            MEDICINE -> 4_423
            RELIGION -> 2_614
            NAMES -> 5_131
            COMPUTING -> 5_210
            SCIENCE_TECH -> 1_484
            BUSINESS -> 4_529
            LAW -> 5_900
            LINGUISTICS -> 1_444
            SLANG -> 695
        }

    val estimatedBytes: Int
        get() = when (this) {
            MEDICINE -> 706_059
            RELIGION -> 409_809
            NAMES -> 759_252
            COMPUTING -> 883_577
            SCIENCE_TECH -> 258_833
            BUSINESS -> 717_326
            LAW -> 1_089_396
            LINGUISTICS -> 221_939
            SLANG -> 103_620
        }

    val settingsKey: String get() = KEY_PREFIX + rawValue
    val downloadedKey: String get() = KEY_PREFIX + "downloaded." + rawValue
    val countKey: String get() = KEY_PREFIX + "count." + rawValue
    val bytesKey: String get() = KEY_PREFIX + "bytes." + rawValue
    val versionKey: String get() = KEY_PREFIX + "version." + rawValue

    companion object {
        const val KEY_PREFIX = "navi.domain."

        fun fromRawValue(raw: String?): LexiconDomain? = entries.firstOrNull { it.rawValue == raw }

        fun loadEnabled(store: KeyValueStore = NaviSettingsStore.defaults): Set<LexiconDomain> {
            val out = mutableSetOf<LexiconDomain>()
            for (domain in entries) {
                if (store.getBoolean(domain.settingsKey, false) &&
                    DomainPackManager.isDownloaded(domain, store)
                ) {
                    out.add(domain)
                }
            }
            return out
        }
    }
}

/** 虛詞的一個「說法」（同一讀音）及其各種寫法，用戶可選偏好寫法。 */
data class FunctionWordGroup(
    val id: String,
    val category: String,
    val reading: String,
    val variants: MutableList<String>
) {
    val settingsKey: String get() = KEY_PREFIX + id

    companion object {
        const val KEY_PREFIX = "navi.variant."
        val renamedTags: Map<String, String> = mapOf("{taq}" to "{taeq}", "{vaq}" to "{va}")

        fun canonicalTag(tag: String): String = when {
            tag == "{taq}" -> "{taeq}"
            tag.endsWith(" taq}") -> tag.dropLast(4) + "taeq}"
            tag == "{vaq}" -> "{va}"
            tag.endsWith(" vaq}") -> tag.dropLast(4) + "va}"
            else -> tag
        }

        fun migrateRenamedTags(store: KeyValueStore) {
            for ((old, new) in renamedTags) {
                val oldKey = KEY_PREFIX + old
                val value = store.getString(oldKey) ?: continue
                if (store.getString(KEY_PREFIX + new) == null) {
                    store.setString(KEY_PREFIX + new, value)
                }
                store.remove(oldKey)
            }
        }

        val samples: List<FunctionWordGroup> = listOf(
            FunctionWordGroup("{leq he}", "在（處所／進行）", "{leq he}", mutableListOf("扗許", "勒海", "垃𡋤", "垃壗")),
            FunctionWordGroup("{leq ke}", "在（處所／進行）", "{leq ke}", mutableListOf("扗居", "勒該", "垃垓")),
            FunctionWordGroup("{veq}", "否定", "{veq}", mutableListOf("弗", "勿"))
        )

        fun load(databaseFile: File): List<FunctionWordGroup> {
            val db = try {
                SQLiteDatabase.openReadOnly(databaseFile)
            } catch (_: Throwable) {
                return samples
            }
            return db.use {
                val groups = mutableListOf<FunctionWordGroup>()
                val index = mutableMapOf<String, Int>()
                try {
                    it.query("SELECT tag, category, text FROM function_word ORDER BY ord") { row ->
                        val tag = canonicalTag(row.string(0))
                        val idx = index[tag]
                        if (idx != null) {
                            groups[idx].variants.add(row.string(2))
                        } else {
                            index[tag] = groups.size
                            groups.add(
                                FunctionWordGroup(
                                    id = tag,
                                    category = row.string(1),
                                    reading = tag,
                                    variants = mutableListOf(row.string(2))
                                )
                            )
                        }
                    }
                } catch (_: Throwable) {
                    return samples
                }
                if (groups.isEmpty()) samples else groups
            }
        }
    }
}

/**
 * 正字法預設：一次套用整套虛詞寫法，對應 iOS `OrthographyPreset.swift`。
 * 未列出的組用詞庫預設寫法（rank 0）。
 */
enum class OrthographyPreset(val rawValue: String) {
    COMMON("common"),
    DICTIONARY("dictionary"),
    MISSIONARY("missionary"),
    CUSTOM("custom");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            COMMON -> "通用吳語"
            DICTIONARY -> "上海話大詞典"
            MISSIONARY -> "傳教士"
            CUSTOM -> "自訂"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    /** 與詞庫預設不同的寫法。 */
    val overrides: Map<String, String>
        get() = when (this) {
            COMMON -> mapOf(
                "{geq}" to "箇",
                "{leq laq}" to "在扗",
                "{peq}" to "畀",
                "{taeq}" to "𡍲",
                "{yi}" to "佢"
            )
            DICTIONARY -> mapOf(
                "{leq/laq}" to "辣",
                "{leq he}" to "辣海",
                "{leq ke}" to "辣蓋",
                "{leq laq}" to "辣辣",
                "{leq laon}" to "辣浪",
                "{laon}（上面）" to "浪",
                "{geq}" to "搿",
                "{e}" to "哀",
                "{gha li}" to "阿里",
                "{taeq}" to "搭",
                "{veq}" to "勿",
                "{yi}" to "伊",
                "{peq}" to "撥"
            )
            MISSIONARY -> mapOf(
                "{leq/laq}" to "垃",
                "{leq he}" to "垃壗",
                "{leq ke}" to "垃垓",
                "{leq laq}" to "垃拉",
                "{leq laon}" to "垃埌",
                "{laon}（上面）" to "埌",
                "{geq}" to "搿",
                "{e}" to "哀",
                "{gha li}" to "阿里",
                "{taeq}" to "墶",
                "{va}" to "否",
                "{veq}" to "勿",
                "{yi}" to "伊",
                "{peq}" to "撥"
            )
            CUSTOM -> emptyMap()
        }

    val preferences: Map<String, String> get() = overrides

    /** 該預設下每組的寫法；組內沒有的寫法略過（詞庫更新後可能移除）。 */
    fun selections(groups: List<FunctionWordGroup>): Map<String, String> {
        val out = mutableMapOf<String, String>()
        for (g in groups) {
            val v = overrides[g.id]
            if (v != null && g.variants.contains(v)) {
                out[g.id] = v
            } else {
                val first = g.variants.firstOrNull()
                if (first != null) out[g.id] = first
            }
        }
        return out
    }

    companion object {
        val GENERIC_WU: OrthographyPreset get() = COMMON
        val SHANGHAI_DICTIONARY: OrthographyPreset get() = DICTIONARY

        /** 分段按鈕可選項（「自訂」由當前設定推導，不可點選）。 */
        val selectable: List<OrthographyPreset> get() = listOf(COMMON, DICTIONARY, MISSIONARY)

        fun fromRawValue(raw: String?): OrthographyPreset = when (raw) {
            "common", "genericWu" -> COMMON
            "dictionary", "shanghaiDictionary" -> DICTIONARY
            "missionary" -> MISSIONARY
            else -> CUSTOM
        }

        /** 當前選擇符合哪個預設；都不符合即自訂。`current` 缺的組按預設寫法計。 */
        fun matching(current: Map<String, String>, groups: List<FunctionWordGroup>): OrthographyPreset {
            val effective = groups.associate { g ->
                g.id to (current[g.id] ?: g.variants.firstOrNull() ?: "")
            }
            for (preset in selectable) {
                if (preset.selections(groups) == effective) return preset
            }
            return CUSTOM
        }

        /** 依當前存儲判斷落在哪個預設；任一行與預設不同即為自訂。 */
        fun resolve(groups: List<FunctionWordGroup>, store: KeyValueStore): OrthographyPreset {
            FunctionWordGroup.migrateRenamedTags(store)
            val current = mutableMapOf<String, String>()
            for (key in store.allKeys()) {
                if (!key.startsWith(FunctionWordGroup.KEY_PREFIX)) continue
                val tag = FunctionWordGroup.canonicalTag(key.substring(FunctionWordGroup.KEY_PREFIX.length))
                val stored = store.getString(key) ?: continue
                current[tag] = stored
            }
            return matching(current, groups)
        }

        /** 套用預設：先清掉所有舊偏好鍵，再寫入該預設，確保「其餘取詞庫預設」。 */
        fun apply(preset: OrthographyPreset, store: KeyValueStore, groups: List<FunctionWordGroup>? = null) {
            if (preset == CUSTOM) return
            for (key in store.allKeys()) {
                if (key.startsWith(FunctionWordGroup.KEY_PREFIX)) store.remove(key)
            }
            val mapToWrite = if (groups != null && groups.isNotEmpty()) {
                preset.selections(groups)
            } else {
                preset.overrides
            }
            for ((tag, value) in mapToWrite) {
                store.setString(FunctionWordGroup.KEY_PREFIX + tag, value)
            }
        }
    }
}

/** 口音預設（詞庫以中派口音為基底，預設採用新派口音配置）。 */
enum class AccentPreset(val rawValue: String) {
    NEW_STYLE("newStyle"),
    MIDDLE_STYLE("middleStyle"),
    CUSTOM("custom");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            NEW_STYLE -> "新派口音"
            MIDDLE_STYLE -> "中派口音"
            CUSTOM -> "自訂"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)
}

/** 口音細項設定。預設為新派口音配置（所有噝音 -yu 併入 -y、-ae 併入 -e，濁音一律寫 zi-）。 */
data class AccentOptions(
    var mergesIeI: Boolean = true,
    var mergesAehAh: Boolean = true,
    var mergesAonAn: Boolean = true,
    var mergesIuhIoh: Boolean = true,
    var mergesIaqIq: Boolean = true,
    var mergesAhEh: Boolean = true,
    var mergesZhiJi: Boolean = true,
    var mergesUoeOe: Boolean = true,
    var mergesAeE: Boolean = true,
    var mergesYuY: Boolean = true,
    var mergesUeqOq: Boolean = false,
    var mergesZaonLaon: Boolean = false,
    var mergesZiaYa: Boolean = false,
    var suzhouOeE: Boolean = false,
    var labialVW: Boolean = false,
    var qianOuAu: Boolean = false,
    var qianShZ: Boolean = false,
    var qianVFh: Boolean = true
) {
    val preset: AccentPreset
        get() {
            val copy = this.copy(
                mergesUeqOq = false,
                mergesZaonLaon = false,
                mergesZiaYa = false,
                suzhouOeE = false,
                labialVW = false,
                qianOuAu = false,
                qianShZ = false,
                qianVFh = true
            )
            return when (copy) {
                newStyle -> AccentPreset.NEW_STYLE
                middleStyle -> AccentPreset.MIDDLE_STYLE
                else -> AccentPreset.CUSTOM
            }
        }

    fun apply(preset: AccentPreset) {
        val target = when (preset) {
            AccentPreset.NEW_STYLE -> newStyle
            AccentPreset.MIDDLE_STYLE -> middleStyle
            AccentPreset.CUSTOM -> return
        }
        mergesIeI = target.mergesIeI
        mergesAehAh = target.mergesAehAh
        mergesAonAn = target.mergesAonAn
        mergesIuhIoh = target.mergesIuhIoh
        mergesIaqIq = target.mergesIaqIq
        mergesAhEh = target.mergesAhEh
        mergesZhiJi = target.mergesZhiJi
        mergesUoeOe = target.mergesUoeOe
        mergesAeE = target.mergesAeE
        mergesYuY = target.mergesYuY
    }

    companion object {
        val newStyle: AccentOptions get() = AccentOptions()

        val middleStyle: AccentOptions
            get() = AccentOptions(
                mergesIeI = true,
                mergesAehAh = true,
                mergesAonAn = false,
                mergesIuhIoh = false,
                mergesIaqIq = false,
                mergesAhEh = false,
                mergesZhiJi = false,
                mergesUoeOe = false
            )

        fun load(store: KeyValueStore = NaviSettingsStore.defaults): AccentOptions {
            fun bool(key: String, def: Boolean): Boolean =
                if (store.hasKey(key)) store.getBoolean(key, def) else def

            val suzhou = if (store.hasKey(NaviSettingsKey.accentSuzhouOeE)) {
                store.getBoolean(NaviSettingsKey.accentSuzhouOeE, false)
            } else {
                bool(NaviSettingsKey.accentNingboOeE, false)
            }

            return AccentOptions(
                mergesIeI = bool(NaviSettingsKey.accentIeI, true),
                mergesAehAh = bool(NaviSettingsKey.accentAehAh, true),
                mergesAonAn = bool(NaviSettingsKey.accentAonAn, true),
                mergesIuhIoh = bool(NaviSettingsKey.accentIuhIoh, true),
                mergesIaqIq = bool(
                    NaviSettingsKey.accentIaqIq,
                    bool(NaviSettingsKey.accentIuhIoh, true) &&
                        bool(NaviSettingsKey.accentAhEh, true) &&
                        bool(NaviSettingsKey.accentZhiJi, true) &&
                        bool(NaviSettingsKey.accentUoeOe, true)
                ),
                mergesAhEh = bool(NaviSettingsKey.accentAhEh, true),
                mergesZhiJi = bool(NaviSettingsKey.accentZhiJi, true),
                mergesUoeOe = bool(NaviSettingsKey.accentUoeOe, true),
                mergesAeE = bool(NaviSettingsKey.accentAeE, true),
                mergesYuY = bool(NaviSettingsKey.accentYuY, true),
                mergesUeqOq = bool(NaviSettingsKey.accentUeqOq, false),
                mergesZaonLaon = bool(NaviSettingsKey.accentZaonLaon, false),
                mergesZiaYa = bool(NaviSettingsKey.accentZiaYa, false),
                suzhouOeE = suzhou,
                labialVW = bool(NaviSettingsKey.accentLabialVW, false),
                qianOuAu = bool(NaviSettingsKey.qianOuAu, false),
                qianShZ = bool(NaviSettingsKey.qianShZ, false),
                qianVFh = bool(NaviSettingsKey.qianVFh, true)
            )
        }
    }
}

object NaviSettingsKey {
    const val script = "navi.script"
    const val appScript = "navi.appScript"
    const val appIcon = "navi.appIcon"
    const val hasCompletedOnboarding = "navi.hasCompletedOnboarding"
    const val onboardingCompletedVersion = "navi.onboardingCompletedVersion"
    const val currentOnboardingVersion = 2
    const val romanizationIntroCompletedVersion = "navi.romanizationIntroCompletedVersion"
    const val currentRomanizationIntroVersion = 3
    const val scheme = "navi.scheme"
    const val mandarinMode = "navi.mandarin.mode"
    const val mandarinPinyin = "navi.mandarinPinyin"
    const val mandarinShowWuReading = "navi.mandarin.showWuReading"
    const val inlinePreedit = "navi.inlinePreedit"
    const val longPressReturnForNewline = "navi.longPressReturnForNewline"
    const val keyCallouts = "navi.keyCallouts"
    const val keyboardSkin = "navi.keyboardSkin"
    const val openSettingsRequested = "navi.openSettingsRequested"
    const val letterLayout = "navi.letterLayout"
    const val enhancedTypoCorrection = "navi.enhancedTypoCorrection"
    const val toneKeyEnabled = "navi.toneKeyEnabled"
    const val strictToneInput = "navi.strictToneInput"
    const val haptics = "navi.haptics"
    const val hapticIntensity = "navi.hapticIntensity"
    const val keySound = "navi.keySound"
    const val keySoundVolume = "navi.keySoundVolume"
    const val showsComments = "navi.showsComments"
    const val distinguishesTsiedoe = "navi.distinguishesTsiedoe"
    const val affricateShorthand = "navi.affricateShorthand"
    const val nasalMedialShorthand = "navi.nasalMedialShorthand"
    const val palatalNasalShorthand = "navi.palatalNasalShorthand"
    const val checkedToneCoda = "navi.checkedToneCoda"
    const val qianOuAu = "navi.qian.ou_au"
    const val qianShZ = "navi.qian.sh_z"
    const val qianVFh = "navi.qian.v_fh"
    const val fuzzyMatching = "navi.fuzzyMatching"

    // 口音細項設定鍵
    const val accentIeI = "navi.accent.ie_i"
    const val accentAehAh = "navi.accent.aeh_ah"
    const val accentAonAn = "navi.accent.aon_an"
    const val accentIuhIoh = "navi.accent.iuh_ioh"
    const val accentIaqIq = "navi.accent.iaq_iq"
    const val accentAhEh = "navi.accent.ah_eh"
    const val accentZhiJi = "navi.accent.zhi_ji"
    const val accentUoeOe = "navi.accent.uoe_oe"
    const val accentUeqOq = "navi.accent.ueq_oq"
    const val accentZaonLaon = "navi.accent.zaon_laon"
    const val accentZiaYa = "navi.accent.zia_ya"
    const val accentSuzhouOeE = "navi.accent.suzhou_oe_e"
    const val accentNingboOeE = "navi.accent.ningbo_oe_e"
    const val accentAeE = "navi.accent.ae_e"
    const val accentYuY = "navi.accent.yu_y"
    const val accentLabialVW = "navi.accent.labial_v_w"
    const val domainRemoteBaseURL = "navi.domain.remoteBaseURL"

    // 端側增強語音輸入設定鍵（開源版僅使用本地離線 Qwen3-ASR-0.6B 模型）
    const val voiceInputEnabled = "navi.voice.enabled"
    const val openVoiceSettingsRequested = "navi.voice.openSettingsRequested"
    const val voiceTouchRadiusThreshold = "navi.voice.touchRadiusThreshold"
    const val voiceHoldDelayMs = "navi.voice.holdDelayMs"
    const val voiceRemoteModelBaseURL = "navi.voice.remoteModelBaseURL"
    const val voiceModelInstalledFlag = "navi.voice.modelInstalled"

    // 打字記憶、剪貼簿與雲端備份設定鍵
    const val userMemoryCounter = "navi.userMemory.counter"
    const val clipboardCounter = "navi.clipboard.counter"
    const val cloudAutoBackup = "navi.memory.cloudAutoBackup"
    const val lastCloudBackupTimestamp = "navi.memory.lastCloudBackupTimestamp"
    const val lastCloudBackupWordCount = "navi.memory.lastCloudBackupWordCount"
    const val lastCloudBackupBigramCount = "navi.memory.lastCloudBackupBigramCount"
    const val lastCloudBackupRevision = "navi.memory.lastCloudBackupRevision"

    // Uppercase aliases
    const val SCRIPT = script
    const val APP_SCRIPT = appScript
    const val APP_ICON = appIcon
    const val SCHEME = scheme
    const val MANDARIN_MODE = mandarinMode
    const val MANDARIN_PINYIN = mandarinPinyin
    const val MANDARIN_SHOW_WU_READING = mandarinShowWuReading
    const val INLINE_PREEDIT = inlinePreedit
    const val KEY_CALLOUTS = keyCallouts
    const val KEYBOARD_SKIN = keyboardSkin
    const val OPEN_SETTINGS_REQUESTED = openSettingsRequested
    const val CURRENT_ONBOARDING_VERSION = currentOnboardingVersion
    const val CURRENT_ROMANIZATION_INTRO_VERSION = currentRomanizationIntroVersion
    const val LETTER_LAYOUT = letterLayout
    const val ENHANCED_TYPO_CORRECTION = enhancedTypoCorrection
    const val TONE_KEY_ENABLED = toneKeyEnabled
    const val STRICT_TONE_INPUT = strictToneInput
    const val HAPTICS = haptics
    const val HAPTIC_INTENSITY = hapticIntensity
    const val KEY_SOUND = keySound
    const val KEY_SOUND_VOLUME = keySoundVolume
    const val SHOWS_COMMENTS = showsComments
    const val DISTINGUISHES_TSIEDOE = distinguishesTsiedoe
    const val AFFRICATE_SHORTHAND = affricateShorthand
    const val NASAL_MEDIAL_SHORTHAND = nasalMedialShorthand
    const val PALATAL_NASAL_SHORTHAND = palatalNasalShorthand
    const val CHECKED_TONE_CODA = checkedToneCoda
    const val QIAN_OU_AU = qianOuAu
    const val QIAN_SH_Z = qianShZ
    const val QIAN_V_FH = qianVFh
    const val LONG_PRESS_RETURN_FOR_NEWLINE = longPressReturnForNewline
    const val HAS_COMPLETED_ONBOARDING = hasCompletedOnboarding
    const val ONBOARDING_COMPLETED_VERSION = onboardingCompletedVersion
    const val ROMANIZATION_INTRO_COMPLETED_VERSION = romanizationIntroCompletedVersion
    const val ACCENT_IE_I = accentIeI
    const val ACCENT_AEH_AH = accentAehAh
    const val ACCENT_AON_AN = accentAonAn
    const val ACCENT_IUH_IOH = accentIuhIoh
    const val ACCENT_IAQ_IQ = accentIaqIq
    const val ACCENT_AH_EH = accentAhEh
    const val ACCENT_ZHI_JI = accentZhiJi
    const val ACCENT_UOE_OE = accentUoeOe
    const val ACCENT_UEQ_OQ = accentUeqOq
    const val ACCENT_ZAON_LAON = accentZaonLaon
    const val ACCENT_ZIA_YA = accentZiaYa
    const val ACCENT_SUZHOU_OE_E = accentSuzhouOeE
    const val ACCENT_NINGBO_OE_E = accentNingboOeE
    const val ACCENT_AE_E = accentAeE
    const val ACCENT_YU_Y = accentYuY
    const val ACCENT_LABIAL_V_W = accentLabialVW
    const val DOMAIN_REMOTE_BASE_URL = domainRemoteBaseURL
    const val VOICE_INPUT_ENABLED = voiceInputEnabled
    const val OPEN_VOICE_SETTINGS_REQUESTED = openVoiceSettingsRequested
    const val VOICE_TOUCH_RADIUS_THRESHOLD = voiceTouchRadiusThreshold
    const val VOICE_HOLD_DELAY_MS = voiceHoldDelayMs
    const val VOICE_REMOTE_MODEL_BASE_URL = voiceRemoteModelBaseURL
    const val VOICE_MODEL_INSTALLED_FLAG = voiceModelInstalledFlag
    const val USER_MEMORY_COUNTER = userMemoryCounter
    const val CLIPBOARD_COUNTER = clipboardCounter
    const val CLOUD_AUTO_BACKUP = cloudAutoBackup
    const val LAST_CLOUD_BACKUP_TIMESTAMP = lastCloudBackupTimestamp
    const val LAST_CLOUD_BACKUP_WORD_COUNT = lastCloudBackupWordCount
    const val LAST_CLOUD_BACKUP_BIGRAM_COUNT = lastCloudBackupBigramCount
    const val LAST_CLOUD_BACKUP_REVISION = lastCloudBackupRevision
}

object NaviSettingsStore {
    @Volatile
    var defaults: KeyValueStore = InMemoryKeyValueStore()

    @Volatile
    var appSupportDirectory: File = File(System.getProperty("java.io.tmpdir"), "NaviIME")
}

enum class OnboardingTypingMode(val rawValue: String) {
    WU_PINYIN("wuPinyin"),
    MANDARIN_HAIPAI("mandarinHaipai");

    val id: String get() = rawValue

    val titleKey: String
        get() = when (this) {
            WU_PINYIN -> "吳語拼音"
            MANDARIN_HAIPAI -> "漢語拼音 + 滬普詞彙"
        }

    val subtitleKey: String
        get() = when (this) {
            WU_PINYIN -> "直接用吳語拼音打正宗上海閑話，忘記哪能講个詞也好混打普通話。"
            MANDARIN_HAIPAI -> "當日常主力拼音鍵盤用，內建滬普詞彙搭上海閑話注音，隨時一鍵切吳語。"
        }

    companion object {
        fun current(store: KeyValueStore = NaviSettingsStore.defaults): OnboardingTypingMode =
            if (store.getBoolean(NaviSettingsKey.mandarinMode, false)) MANDARIN_HAIPAI else WU_PINYIN

        fun apply(
            mode: OnboardingTypingMode,
            store: KeyValueStore = NaviSettingsStore.defaults,
            preserveExistingWuScheme: Boolean = true
        ) {
            when (mode) {
                WU_PINYIN -> {
                    store.setBoolean(NaviSettingsKey.mandarinMode, false)
                    if (!preserveExistingWuScheme) {
                        store.setString(NaviSettingsKey.scheme, RomanizationScheme.WUGNIU.rawValue)
                    }
                }
                MANDARIN_HAIPAI -> {
                    store.setBoolean(NaviSettingsKey.mandarinMode, true)
                    store.setString(NaviSettingsKey.scheme, RomanizationScheme.QIAN_NAIRONG.rawValue)
                    if (!store.hasKey(NaviSettingsKey.mandarinShowWuReading)) {
                        store.setBoolean(NaviSettingsKey.mandarinShowWuReading, true)
                    }
                    if (!store.hasKey(NaviSettingsKey.mandarinPinyin)) {
                        store.setBoolean(NaviSettingsKey.mandarinPinyin, true)
                    }
                }
            }
        }
    }
}

/** 開源版語音識別引擎模式（僅本地端側免費離線模型 Qwen3-ASR-0.6B）。 */
enum class VoiceRecognitionMode(val rawValue: String) {
    LOCAL("local");

    val id: String get() = rawValue

    companion object {
        fun fromRawValue(raw: String?): VoiceRecognitionMode? =
            entries.firstOrNull { it.rawValue == raw }

        fun effective(store: KeyValueStore = NaviSettingsStore.defaults): VoiceRecognitionMode = LOCAL
    }
}
