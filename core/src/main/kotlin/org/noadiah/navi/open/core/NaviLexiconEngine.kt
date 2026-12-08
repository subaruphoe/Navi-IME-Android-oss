package org.noadiah.navi.open.core

import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 引擎選項，對應 App 設定頁（對齊 iOS Build 24 `EngineOptions`）。 */
class EngineOptions(
    var allowsMandarinPinyin: Boolean = true,
    /** 分尖團（預設為 false，即默認不分尖團）。 */
    var distinguishesTsiedoe: Boolean = false,
    var accent: AccentOptions = AccentOptions.newStyle,
    var scheme: RomanizationScheme = RomanizationScheme.WUGNIU,
    /** 擦音簡打（僅學堂／協會）：`ts` 打成 `tz`、`tsh` 可省打為 `ts`。 */
    var affricateShorthand: Boolean = false,
    nasalMedialShorthand: Boolean = true,
    palatalNasalShorthand: Boolean = false,
    /** 入聲韻尾自選（跟牢方案 ／ `-q` ／ `-h` ／ `-k`）。 */
    var checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME,
    /** 當前字母鍵盤佈局（QWERTY ／ Dvorak），供音節格鄰鍵容錯按實際鍵位幾何計權。 */
    var letterLayout: LetterLayout = LetterLayout.QWERTY,
    /** 增強糾錯（開啟後啟用多詞長句／前綴／組合音節格糾錯與動態分詞投射，預設開啟）。 */
    var enhancedTypoCorrection: Boolean = true,
    /** 聲調撳鈕（開啟後鍵盤空白鍵右側顯示「´」陰平標記鍵，預設關閉）。 */
    var toneKeyEnabled: Boolean = false,
    /** 強制打聲調（僅在 `toneKeyEnabled` 開啟時生效：陰平 1 調音節必須按「´」標註）。 */
    var strictToneInput: Boolean = false,
    /** 普通話「海派雙軌」輸入模式（執行期狀態，開啟時以漢語拼音全拼／簡拼／前綴組字，支援選詞記憶與聯想，並可選附帶上海話讀音）。 */
    isMandarinMode: Boolean = false,
    isMandarinReverseLookup: Boolean = false,
    /** 普通話模式下候選列是否同步顯示上海話讀音標註（預設關閉，經 `NaviSettingsKey.mandarinShowWuReading` 讀取）。 */
    var showWuReadingInMandarin: Boolean = false,
    var script: ScriptOutput = ScriptOutput.TRADITIONAL,
    /** 已啟用的專業領域拓展詞庫包。 */
    var enabledDomains: Set<LexiconDomain> = emptySet(),
    /** 虛詞寫法偏好：虛詞標記（如 "{leq he}"）→ 首選寫法（繁體）。 */
    var preferredVariants: Map<String, String> = emptyMap()
) {
    var isMandarinMode: Boolean = isMandarinMode || isMandarinReverseLookup

    /** 向後兼容別名：普通話反查模式 = isMandarinMode。 */
    var isMandarinReverseLookup: Boolean
        get() = isMandarinMode
        set(value) {
            isMandarinMode = value
        }

    private var _nasalMedialShorthand: Boolean = if (palatalNasalShorthand) false else nasalMedialShorthand
    private var _palatalNasalShorthand: Boolean = palatalNasalShorthand

    /** 鼻介音簡打（預設開啟，與「鼻音省略」互斥）。 */
    var nasalMedialShorthand: Boolean
        get() = _nasalMedialShorthand
        set(value) {
            _nasalMedialShorthand = value
            if (value) _palatalNasalShorthand = false
        }

    /** 鼻音省略（預設關閉，學堂／協會有效，與「鼻介音簡打」互斥）。 */
    var palatalNasalShorthand: Boolean
        get() = _palatalNasalShorthand
        set(value) {
            _palatalNasalShorthand = value
            if (value) _nasalMedialShorthand = false
        }

    /** 向後兼容別名：弗分尖團 = !distinguishesTsiedoe。 */
    var mergesTsiedoe: Boolean
        get() = !distinguishesTsiedoe
        set(value) {
            distinguishesTsiedoe = !value
        }

    val usesAffricateShorthand: Boolean
        get() = affricateShorthand && scheme != RomanizationScheme.QIAN_NAIRONG

    val usesPalatalNasalShorthand: Boolean
        get() = NasalShorthandPolicy.effectiveState(
            scheme = scheme,
            storedNasalMedial = _nasalMedialShorthand,
            storedPalatalNasal = _palatalNasalShorthand
        ).palatalNasal

    val usesNasalMedialShorthand: Boolean
        get() = NasalShorthandPolicy.effectiveState(
            scheme = scheme,
            storedNasalMedial = _nasalMedialShorthand,
            storedPalatalNasal = _palatalNasalShorthand
        ).nasalMedial

    val usesStrictToneInput: Boolean
        get() = toneKeyEnabled && strictToneInput

    /** 當前佈局下增強糾錯是否實際生效（九鍵模式固定停用，不改寫用戶為 26 鍵保存的偏好）。 */
    val usesEnhancedTypoCorrection: Boolean
        get() = enhancedTypoCorrection && letterLayout != LetterLayout.T9

    internal val effectivePreferredVariants: Map<String, String>
        get() {
            if (preferredVariants.none { (k, v) -> removedVariants[k] == v }) {
                return preferredVariants
            }
            return preferredVariants.filter { (k, v) -> removedVariants[k] != v }
        }

    fun copy(
        allowsMandarinPinyin: Boolean = this.allowsMandarinPinyin,
        distinguishesTsiedoe: Boolean = this.distinguishesTsiedoe,
        accent: AccentOptions = this.accent,
        scheme: RomanizationScheme = this.scheme,
        affricateShorthand: Boolean = this.affricateShorthand,
        nasalMedialShorthand: Boolean = this._nasalMedialShorthand,
        palatalNasalShorthand: Boolean = this._palatalNasalShorthand,
        checkedToneCoda: CheckedToneCoda = this.checkedToneCoda,
        letterLayout: LetterLayout = this.letterLayout,
        enhancedTypoCorrection: Boolean = this.enhancedTypoCorrection,
        toneKeyEnabled: Boolean = this.toneKeyEnabled,
        strictToneInput: Boolean = this.strictToneInput,
        isMandarinMode: Boolean = this.isMandarinMode,
        isMandarinReverseLookup: Boolean = isMandarinMode,
        showWuReadingInMandarin: Boolean = this.showWuReadingInMandarin,
        script: ScriptOutput = this.script,
        enabledDomains: Set<LexiconDomain> = this.enabledDomains,
        preferredVariants: Map<String, String> = this.preferredVariants
    ): EngineOptions {
        val nextPalatal = if (nasalMedialShorthand != this._nasalMedialShorthand && nasalMedialShorthand) {
            false
        } else {
            palatalNasalShorthand
        }
        val nextMedial = if (palatalNasalShorthand != this._palatalNasalShorthand && palatalNasalShorthand) {
            false
        } else {
            nasalMedialShorthand
        }
        val resolvedMandarin = if (isMandarinMode != this.isMandarinMode) isMandarinMode else isMandarinReverseLookup
        return EngineOptions(
            allowsMandarinPinyin = allowsMandarinPinyin,
            distinguishesTsiedoe = distinguishesTsiedoe,
            accent = accent,
            scheme = scheme,
            affricateShorthand = affricateShorthand,
            nasalMedialShorthand = nextMedial,
            palatalNasalShorthand = nextPalatal,
            checkedToneCoda = checkedToneCoda,
            letterLayout = letterLayout,
            enhancedTypoCorrection = enhancedTypoCorrection,
            toneKeyEnabled = toneKeyEnabled,
            strictToneInput = strictToneInput,
            isMandarinMode = resolvedMandarin,
            showWuReadingInMandarin = showWuReadingInMandarin,
            script = script,
            enabledDomains = enabledDomains,
            preferredVariants = preferredVariants
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EngineOptions) return false
        return allowsMandarinPinyin == other.allowsMandarinPinyin &&
            distinguishesTsiedoe == other.distinguishesTsiedoe &&
            accent == other.accent &&
            scheme == other.scheme &&
            affricateShorthand == other.affricateShorthand &&
            _nasalMedialShorthand == other._nasalMedialShorthand &&
            _palatalNasalShorthand == other._palatalNasalShorthand &&
            checkedToneCoda == other.checkedToneCoda &&
            letterLayout == other.letterLayout &&
            enhancedTypoCorrection == other.enhancedTypoCorrection &&
            toneKeyEnabled == other.toneKeyEnabled &&
            strictToneInput == other.strictToneInput &&
            isMandarinMode == other.isMandarinMode &&
            showWuReadingInMandarin == other.showWuReadingInMandarin &&
            script == other.script &&
            enabledDomains == other.enabledDomains &&
            preferredVariants == other.preferredVariants
    }

    override fun hashCode(): Int {
        var result = allowsMandarinPinyin.hashCode()
        result = 31 * result + distinguishesTsiedoe.hashCode()
        result = 31 * result + accent.hashCode()
        result = 31 * result + scheme.hashCode()
        result = 31 * result + affricateShorthand.hashCode()
        result = 31 * result + _nasalMedialShorthand.hashCode()
        result = 31 * result + _palatalNasalShorthand.hashCode()
        result = 31 * result + checkedToneCoda.hashCode()
        result = 31 * result + letterLayout.hashCode()
        result = 31 * result + enhancedTypoCorrection.hashCode()
        result = 31 * result + toneKeyEnabled.hashCode()
        result = 31 * result + strictToneInput.hashCode()
        result = 31 * result + isMandarinMode.hashCode()
        result = 31 * result + showWuReadingInMandarin.hashCode()
        result = 31 * result + script.hashCode()
        result = 31 * result + enabledDomains.hashCode()
        result = 31 * result + preferredVariants.hashCode()
        return result
    }

    companion object {
        internal val removedVariants: Map<String, String> = mapOf(
            "{va}" to "哇",
            "{vaq}" to "哇",
            "{laon}（上面）" to "上",
            "{laon}" to "上"
        )

        fun load(store: KeyValueStore = NaviSettingsStore.defaults): EngineOptions {
            val o = EngineOptions()
            if (store.hasKey(NaviSettingsKey.mandarinPinyin)) {
                o.allowsMandarinPinyin = store.getBoolean(NaviSettingsKey.mandarinPinyin, true)
            }
            if (store.hasKey(NaviSettingsKey.mandarinShowWuReading)) {
                o.showWuReadingInMandarin = store.getBoolean(NaviSettingsKey.mandarinShowWuReading, false)
            }
            if (store.hasKey(NaviSettingsKey.distinguishesTsiedoe)) {
                o.distinguishesTsiedoe = store.getBoolean(NaviSettingsKey.distinguishesTsiedoe, false)
            } else if (store.hasKey(NaviSettingsKey.fuzzyMatching)) {
                o.distinguishesTsiedoe = !store.getBoolean(NaviSettingsKey.fuzzyMatching, true)
            }
            store.getString(NaviSettingsKey.scheme)?.let { o.scheme = RomanizationScheme.fromRawValue(it) }
            o.accent = AccentOptions.load(store)
            o.affricateShorthand = store.getBoolean(NaviSettingsKey.affricateShorthand, false)
            val storedNasalMedial = if (store.hasKey(NaviSettingsKey.nasalMedialShorthand)) {
                store.getBoolean(NaviSettingsKey.nasalMedialShorthand, true)
            } else {
                true
            }
            val storedPalatalNasal = store.getBoolean(NaviSettingsKey.palatalNasalShorthand, false)
            val resolvedNasal = NasalShorthandPolicy.effectiveState(
                scheme = o.scheme,
                storedNasalMedial = storedNasalMedial,
                storedPalatalNasal = storedPalatalNasal
            )
            o.nasalMedialShorthand = resolvedNasal.nasalMedial
            o.palatalNasalShorthand = resolvedNasal.palatalNasal
            o.checkedToneCoda = CheckedToneCoda.load(store)
            store.getString(NaviSettingsKey.letterLayout)?.let { o.letterLayout = LetterLayout.fromRawValue(it) }
            if (store.hasKey(NaviSettingsKey.enhancedTypoCorrection)) {
                o.enhancedTypoCorrection = store.getBoolean(NaviSettingsKey.enhancedTypoCorrection, true)
            }
            o.toneKeyEnabled = store.getBoolean(NaviSettingsKey.toneKeyEnabled, false)
            o.strictToneInput = store.getBoolean(NaviSettingsKey.strictToneInput, false)
            o.enabledDomains = LexiconDomain.loadEnabled(store)
            store.getString(NaviSettingsKey.script)?.let { o.script = ScriptOutput.fromRawValue(it) }

            FunctionWordGroup.migrateRenamedTags(store)
            val variants = LinkedHashMap<String, String>()
            for (key in store.allKeys()) {
                if (key.startsWith(FunctionWordGroup.KEY_PREFIX)) {
                    val v = store.getString(key) ?: continue
                    val tag = key.removePrefix(FunctionWordGroup.KEY_PREFIX)
                    if (removedVariants[tag] == v) continue
                    variants[tag] = v
                }
            }
            o.preferredVariants = variants
            return o
        }
    }
}

/**
 * 基於 `navi.sqlite`（`schema_version = 3`）的正式輸入引擎。
 * 100% 對齊 iOS Build 24 `NaviLexiconEngine.swift`：
 * - 預算受控音節格（Syllable Lattice）鄰鍵／換位動態糾錯與分詞投射；
 * - 漢語拼音反查組字模式（`isMandarinReverseLookup`）與上海話讀音標註（`wuReadingAnnotation`）；
 * - 陰平聲調輸入（`´`）與強制打聲調（`strictToneInput`）；
 * - 蘇州口音 80 字精確分歧字集閘門（`suzhouOeE`）、來蘭／司書／脣音／錢拼濁音容錯；
 * - `{laon_loc}` 與 `{fw_phrase}` 正字法動態改寫；
 * - 打字記憶 v2（純實詞 `2–5` 字自組詞跨方案召回、實詞 Bigram、`selectionPrefs` 競爭衰減與單步反悔）。
 */
class NaviLexiconEngine(
    private val databaseFile: File,
    options: EngineOptions = EngineOptions(),
    val memory: UserMemoryStore = UserMemoryStore(null),
    private val explicitT9DatabaseFile: File? = null,
    private val t9DatabaseFileProvider: (() -> File?)? = null
) : InputEngine, AutoCloseable {

    enum class ToneRequirement(val rawValue: Int) {
        ANY(0),
        REQUIRE_TONE1(1),
        REQUIRE_NON_TONE1(2)
    }

    internal data class Entry(
        var text: String,
        var simp: String,
        var reading: String,
        var score: Int,
        var gloss: String?,
        var fwTag: String?,
        var source: String = "zaonhe",
        var domain: String? = null,
        var yinping: Int = 0
    ) {
        constructor(row: SQLiteDatabase.Row) : this(
            text = row.string(0),
            simp = row.optionalString(1) ?: row.string(0),
            reading = row.string(2),
            score = row.int(3),
            gloss = row.optionalString(4),
            fwTag = row.optionalString(5),
            source = row.string(6),
            domain = row.optionalString(7),
            yinping = row.int(8)
        )
    }

    internal data class SentencePath(
        val score: Int,
        val parts: List<Entry>
    )

    internal data class MandarinPart(
        val text: String,
        val simp: String,
        val pinyin: String,
        val score: Int,
        val isUserMemory: Boolean = false
    )

    internal data class MandarinPath(
        val score: Int,
        val parts: List<MandarinPart>
    )

    internal data class EnglishHit(
        val key: String,
        val display: String,
        val rank: Int,
        val isCanonicalSpecial: Boolean
    )

    private data class FuzzyLatticeOutcome(
        val promotesToPrimary: Boolean,
        val primaryTokens: List<Syllabifier.Token>,
        val primaryCandidate: Candidate,
        val secondaryDistinctCandidate: Candidate?,
        val additionalCandidates: List<Candidate>,
        val hasExactWord: Boolean,
        val usedTouchSample: Boolean
    )

    private data class ResolvedTokenSegmentations(
        val primary: List<Syllabifier.Token>,
        val equalCountAlternatives: List<List<Syllabifier.Token>> = emptyList(),
        val antiGluedAlternatives: List<List<Syllabifier.Token>> = emptyList(),
        val displacedBaseTokens: List<Syllabifier.Token>? = null
    )

    private data class RawReadingCandidate(
        val canonicalText: String,
        val reading: String,
        val weight: Int,
        val score: Int,
        val source: String,
        val domain: String?,
        val yinping: Int
    )

    private class ParsedInput(input: String) {
        val raw: CharArray = input.lowercase().toCharArray()
        val letters: List<Char>
        val rawEnd: IntArray
        val apostropheEnds: Set<Int>
        val apostropheCounts: Map<Int, Int>
        val tone1Ends: Set<Int>
        val forced: Set<Int>

        init {
            val lList = ArrayList<Char>(raw.size)
            val rEnd = ArrayList<Int>(raw.size + 1).apply { add(0) }
            val apos = HashSet<Int>()
            val aposCnt = HashMap<Int, Int>()
            val t1 = HashSet<Int>()
            val fSet = HashSet<Int>()
            for ((i, c) in raw.withIndex()) {
                when (c) {
                    '\'' -> {
                        if (lList.isNotEmpty()) {
                            apos.add(lList.size)
                            aposCnt[lList.size] = (aposCnt[lList.size] ?: 0) + 1
                            fSet.add(lList.size)
                        }
                        rEnd[rEnd.lastIndex] = i + 1
                    }
                    '´' -> {
                        if (lList.isNotEmpty()) {
                            t1.add(lList.size)
                            fSet.add(lList.size)
                        }
                        rEnd[rEnd.lastIndex] = i + 1
                    }
                    else -> {
                        lList.add(c)
                        rEnd.add(i + 1)
                    }
                }
            }
            letters = lList
            rawEnd = rEnd.toIntArray()
            apostropheEnds = apos
            apostropheCounts = aposCnt
            tone1Ends = t1
            forced = fSet
        }

        val rawString: String get() = String(raw)

        fun letterString(start: Int, endExclusive: Int): String =
            letters.subList(start, endExclusive).joinToString("")

        fun rawPrefix(letterCount: Int): String =
            if (letterCount >= letters.size) String(raw) else String(raw, 0, rawEnd[letterCount])
    }

    internal val db: SQLiteDatabase = SQLiteDatabase.openReadOnly(databaseFile)
    internal var t9State: T9DatabaseState? = null

    /** 鎖序：`lock` → `optionsLock` → `syllabifierLock`，絕不反向持有。 */
    internal val lock = ReentrantLock()
    private val optionsLock = ReentrantLock()
    internal val syllabifierLock = ReentrantLock()

    internal var activeSyllabifier: Syllabifier
    internal var activeT9Index: T9PhonologyIndex = T9PhonologyIndex.empty
    internal var activeMandarinT9Index: T9PhonologyIndex = T9PhonologyIndex.empty
    internal var isMandarinLookupActive: Boolean = false
    internal var isT9LayoutActive: Boolean = false
    val syllabifier: Syllabifier
        get() = syllabifierLock.withLock { activeSyllabifier }

    internal val pinyinSyllabifier: Syllabifier
    internal val pinyinInputSyllabifier: Syllabifier
    internal val converter: ChineseConverter
    internal val defaultWritingByTag: Map<String, String>
    internal val functionWordClusterTexts: Set<String>
    private val functionWordReadingsByText: Map<String, Set<String>>
    private val fwTagByTextAndReading: Map<String, String>
    internal val baseSyllables: Set<String>
    internal val basePinyinSyllables: Set<String>
    internal val devoicedDbSyllables: Set<String>
    internal val dbSyllableTopScore: Map<String, Int>

    internal var acceptableInputsCache: Map<String, Set<String>> = emptyMap()
    internal var acceptableInputsWithoutSuzhouOeECache: Map<String, Set<String>> = emptyMap()
    internal var inputToDbSyllables: Map<String, Set<String>> = emptyMap()
    internal var initialToDbSyllables: Map<String, Set<String>> = emptyMap()
    internal var t9PhonologyIndex: T9PhonologyIndex = T9PhonologyIndex.empty
    internal var mandarinT9Index: T9PhonologyIndex = T9PhonologyIndex.empty
    internal var mandarinInputToSyls: Map<String, Set<String>> = emptyMap()
    internal var mandarinInitialToSyls: Map<String, Set<String>> = emptyMap()

    internal val wordCache = CostBoundedCache<List<Entry>>(budget = 15_000)
    internal val t9WordCache = CostBoundedCache<List<Entry>>(budget = 10_000)
    internal val t9MandarinCache = CostBoundedCache<List<MandarinPart>>(budget = 6_000)
    private val mandarinWordCache = CostBoundedCache<List<MandarinPart>>(budget = 16_000)
    private val mandarinSentencePathsCache = CostBoundedCache<List<MandarinPath>>(budget = 8_000)
    private val englishPrefixCache = CostBoundedCache<List<EnglishHit>>(budget = 4_000)
    private val tokenChoiceCache = HashMap<String, ResolvedTokenSegmentations>()
    internal val sentencePathsCache = CostBoundedCache<List<SentencePath>>(budget = 8_000)
    private val knownWordCache = HashMap<String, Boolean>()
    private val glossCache = HashMap<String, String?>()
    private val hasGlossEntry = HashSet<String>()
    private val wuAnnotationCache = HashMap<String, String>()

    internal var prefersNonBlockingVectorWarmUp: Boolean = false
    private var _stagedOptions: EngineOptions = options.copy()
    internal var _options: EngineOptions = options.copy()
    private var lastCommittedText: String? = null
    private var previousLastCommittedText: String? = null
    internal var transientComposingContext: String? = null
    internal var asrConfusionIndex: ASRConfusionIndex? = null
    internal var mandarinWuHomophonesCache: MandarinWuHomophoneMap? = null
    internal val effectivePreviousContext: String?
        get() = transientComposingContext?.takeIf { it.isNotEmpty() } ?: lastCommittedText
    private var cachedCoinedRevision: Int = -1
    internal var cachedCoinedByCount: Map<Int, List<Entry>> = emptyMap()
    private var cachedMandarinCoinedRevision: Int = -1
    internal var cachedMandarinCoinedByCount: Map<Int, List<MandarinPart>> = emptyMap()
    internal val hasEnglishTable: Boolean
    internal var segmentPenalty: Int = 19_000

    internal fun resolveT9DatabaseFile(): File? {
        if (explicitT9DatabaseFile != null) {
            return explicitT9DatabaseFile.takeIf { it.exists() }
        }
        t9DatabaseFileProvider?.invoke()?.takeIf { it.exists() }?.let { return it }
        val sibling = File(databaseFile.parentFile, "navi_t9.sqlite")
        return sibling.takeIf { it.exists() }
    }

    var options: EngineOptions
        get() = optionsLock.withLock { _stagedOptions.copy() }
        set(newValue) {
            val copy = newValue.copy()
            lock.withLock {
                optionsLock.withLock { _stagedOptions = copy }
                applyOptionsLocked(copy)
            }
        }

    fun stageOptions(newValue: EngineOptions): Boolean {
        val copy = newValue.copy()
        val changed = optionsLock.withLock {
            if (_stagedOptions == copy) return@withLock false
            _stagedOptions = copy
            true
        }
        if (changed) {
            val flag = copy.isMandarinMode
            val t9Flag = copy.letterLayout == LetterLayout.T9
            syllabifierLock.withLock {
                isMandarinLookupActive = flag
                isT9LayoutActive = t9Flag
            }
        }
        return changed
    }

    fun applyStagedOptions() {
        lock.withLock { syncPendingStagedOptionsLocked() }
    }

    internal fun syncPendingStagedOptionsLocked() {
        val target = optionsLock.withLock { _stagedOptions.copy() }
        if (_options != target) {
            applyOptionsLocked(target)
        }
    }

    private fun applyOptionsLocked(newValue: EngineOptions) {
        if (_options == newValue) return
        val old = _options
        _options = newValue.copy()
        if (old.isMandarinMode != newValue.isMandarinMode ||
            old.showWuReadingInMandarin != newValue.showWuReadingInMandarin
        ) {
            val flag = newValue.isMandarinMode
            syllabifierLock.withLock { isMandarinLookupActive = flag }
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
        }
        if (old.scheme != newValue.scheme ||
            old.distinguishesTsiedoe != newValue.distinguishesTsiedoe ||
            old.accent != newValue.accent ||
            old.affricateShorthand != newValue.affricateShorthand ||
            old.nasalMedialShorthand != newValue.nasalMedialShorthand ||
            old.palatalNasalShorthand != newValue.palatalNasalShorthand ||
            old.checkedToneCoda != newValue.checkedToneCoda ||
            old.toneKeyEnabled != newValue.toneKeyEnabled ||
            old.enabledDomains != newValue.enabledDomains ||
            old.preferredVariants != newValue.preferredVariants
        ) {
            wordCache.removeAll()
            t9WordCache.removeAll()
            t9MandarinCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
            wuAnnotationCache.clear()
            knownWordCache.clear()
            cachedCoinedRevision = -1
            rebuildAcceptableInputsCache()
        } else if (old.usesStrictToneInput != newValue.usesStrictToneInput) {
            wordCache.removeAll()
            t9WordCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
            wuAnnotationCache.clear()
        } else if (old.letterLayout != newValue.letterLayout ||
            old.enhancedTypoCorrection != newValue.enhancedTypoCorrection
        ) {
            val t9Flag = newValue.letterLayout == LetterLayout.T9
            syllabifierLock.withLock { isT9LayoutActive = t9Flag }
            tokenChoiceCache.clear()
        }
    }

    init {
        isT9LayoutActive = options.letterLayout == LetterLayout.T9
        val syllables = HashSet<String>()
        db.query("SELECT text FROM syllable") { syllables.add(it.string(0)) }
        baseSyllables = syllables
        val sylTopScores = HashMap<String, Int>(syllables.size * 2)
        try {
            db.query("SELECT reading, MAX(score) FROM entry WHERE syllable_count = 1 GROUP BY reading") { row ->
                sylTopScores[row.string(0)] = row.int(1)
            }
        } catch (_: Throwable) {}
        dbSyllableTopScore = sylTopScores
        val devSyls = HashSet<String>(listOf("leq", "neq", "liq", "noq", "maq", "laq", "laeq", "gniq"))
        try {
            db.query("SELECT reading, yinping FROM entry WHERE (yinping & 32767) != 0") { row ->
                val rSyls = row.string(0).split(" ").filter { it.isNotEmpty() }
                val mask = row.int(1) and 0x7FFF
                for ((idx, rs) in rSyls.withIndex()) {
                    if (idx < 15 && ((mask shr idx) and 1) != 0) {
                        devSyls.add(rs)
                    }
                }
            }
        } catch (_: Throwable) {}
        devoicedDbSyllables = devSyls
        activeSyllabifier = Syllabifier(
            syllables = syllables,
            initials = Wugniu.standaloneInitials(options.scheme, allowsSonorantDevoiced = !options.toneKeyEnabled).toSet()
        )

        val pinyin = HashSet<String>()
        db.query("SELECT text FROM pinyin_syllable") { pinyin.add(it.string(0)) }
        basePinyinSyllables = pinyin
        pinyinSyllabifier = Syllabifier(syllables = pinyin)
        pinyinInputSyllabifier = Syllabifier(syllables = pinyin, initials = mandarinStandaloneInitials)
        isMandarinLookupActive = options.isMandarinMode
        var engTableExists = false
        try {
            db.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name='english' LIMIT 1") {
                engTableExists = true
            }
        } catch (_: Throwable) {}
        hasEnglishTable = engTableExists

        val mdTopScores = HashMap<String, Int>(pinyin.size * 2)
        try {
            db.query("SELECT pinyin, MAX(score) FROM mandarin WHERE domain IS NULL AND instr(pinyin, ' ') = 0 GROUP BY pinyin") { row ->
                mdTopScores[row.string(0)] = row.int(1)
            }
        } catch (_: Throwable) {}
        val builtMdT9 = buildMandarinT9PhonologyIndex(
            pinyinSyllables = pinyin,
            initials = mandarinStandaloneInitials,
            syllableTopScore = mdTopScores
        )
        mandarinT9Index = builtMdT9.first
        mandarinInputToSyls = builtMdT9.second
        mandarinInitialToSyls = builtMdT9.third
        activeMandarinT9Index = builtMdT9.first

        val t2s = HashMap<String, String>()
        db.query("SELECT k, v FROM t2s") { t2s[it.string(0)] = it.string(1) }
        var invariant = emptySet<String>()
        db.query("SELECT v FROM meta WHERE k = 't2s_invariant'") {
            invariant = it.string(0).toCodePointStrings().toSet()
        }
        converter = ChineseConverter(table = t2s, invariant = invariant)

        val defaults = HashMap<String, String>()
        val sizes = HashMap<String, Int>()
        val fwTexts = HashSet<String>(extraGrammarClusterWords)
        val fwReadings = HashMap<String, MutableSet<String>>()
        val fwTagMap = HashMap<String, String>()

        db.query("SELECT tag, text, rank FROM function_word") { row ->
            val tag = row.string(0)
            val text = row.string(1)
            sizes[tag] = (sizes[tag] ?: 0) + 1
            if (row.int(2) == 0) defaults[tag] = text
            fwTexts.add(text)
        }
        db.query("SELECT text, reading, fw_tag FROM entry WHERE fw_tag IS NOT NULL") { row ->
            val text = row.string(0)
            val reading = row.string(1)
            val tag = row.string(2)
            fwTagMap["$text|$reading"] = tag
            if (!isGrammaticalFunctionTag(tag)) return@query
            fwTexts.add(text)
            fwReadings.getOrPut(text) { HashSet() }.add(reading)
            if (tag == "{laon_loc}" || tag == "{laon shian}") {
                val chars = text.toCodePointStrings()
                val syls = reading.split(" ").filter { it.isNotEmpty() }
                if (chars.size == syls.size) {
                    for (variantChar in listOf("丄", "浪", "埌", "上")) {
                        val copy = chars.toMutableList()
                        var changed = false
                        for (idx in copy.indices) {
                            if (syls[idx] == "laon" &&
                                (copy[idx] == "浪" || copy[idx] == "丄" || copy[idx] == "埌" || copy[idx] == "上")
                            ) {
                                copy[idx] = variantChar
                                changed = true
                            }
                        }
                        if (changed) {
                            val rewritten = copy.joinToString("")
                            fwTexts.add(rewritten)
                            fwReadings.getOrPut(rewritten) { HashSet() }.add(reading)
                            fwTagMap["$rewritten|$reading"] = tag
                        }
                    }
                }
            }
        }
        for ((pron, r) in listOf(
            "我" to "ngu", "你" to "ni", "他" to "tha", "她" to "tha", "它" to "tha",
            "這" to "tse", "那" to "na", "誰" to "ze", "啥" to "sa",
            "的" to "tiq", "不" to "peq", "在" to "ze", "在" to "le"
        )) {
            fwReadings.getOrPut(pron) { HashSet() }.add(r)
        }
        defaults["{geq gheq}"] = "箇個"
        defaultWritingByTag = defaults.filter { (sizes[it.key] ?: 0) > 1 }
        functionWordClusterTexts = fwTexts
        functionWordReadingsByText = fwReadings
        fwTagByTextAndReading = fwTagMap

        db.query("SELECT v FROM meta WHERE k = 'log_total'") {
            segmentPenalty = it.string(0).toIntOrNull() ?: segmentPenalty
        }
        rebuildAcceptableInputsCache()
    }

    override fun close() {
        t9State?.db?.close()
        t9State = null
        db.close()
    }

    private fun rebuildAcceptableInputsCache() {
        val map = HashMap<String, Set<String>>(baseSyllables.size * 2)
        val noSuzhouMap = HashMap<String, Set<String>>()
        val inToDb = HashMap<String, MutableSet<String>>()
        val initMap = HashMap<String, MutableSet<String>>()
        val syllabifierVocab = HashSet<String>()
        val scheme = _options.scheme
        val shorthand = _options.usesAffricateShorthand
        val nasalMedial = _options.usesNasalMedialShorthand
        val palatalNasal = _options.usesPalatalNasalShorthand
        val coda = _options.checkedToneCoda
        val allowsDevoiced = !_options.toneKeyEnabled

        for (s in baseSyllables) {
            val canDevoice = devoicedDbSyllables.contains(s)
            var accepted = Wugniu.acceptableInputs(
                entrySyllable = s,
                distinguishesTsiedoe = _options.distinguishesTsiedoe,
                accent = _options.accent,
                scheme = scheme,
                checkedToneCoda = coda,
                nasalMedialShorthand = nasalMedial,
                palatalNasalShorthand = palatalNasal,
                allowsSonorantDevoiced = allowsDevoiced && canDevoice
            )
            if (shorthand) accepted = Wugniu.applyAffricateShorthand(accepted)
            map[s] = accepted

            if (_options.accent.suzhouOeE) {
                val plainAccent = _options.accent.copy(suzhouOeE = false)
                var plainAccepted = Wugniu.acceptableInputs(
                    entrySyllable = s,
                    distinguishesTsiedoe = _options.distinguishesTsiedoe,
                    accent = plainAccent,
                    scheme = scheme,
                    checkedToneCoda = coda,
                    nasalMedialShorthand = nasalMedial,
                    palatalNasalShorthand = palatalNasal,
                    allowsSonorantDevoiced = allowsDevoiced && canDevoice
                )
                if (shorthand) plainAccepted = Wugniu.applyAffricateShorthand(plainAccepted)
                noSuzhouMap[s] = plainAccepted
            }

            syllabifierVocab.addAll(accepted)
            if (_options.toneKeyEnabled && canDevoice && scheme != RomanizationScheme.QIAN_NAIRONG) {
                var blockedDevoiced = Wugniu.acceptableInputs(
                    entrySyllable = s,
                    distinguishesTsiedoe = _options.distinguishesTsiedoe,
                    accent = _options.accent,
                    scheme = scheme,
                    checkedToneCoda = coda,
                    nasalMedialShorthand = nasalMedial,
                    palatalNasalShorthand = palatalNasal,
                    allowsSonorantDevoiced = true
                )
                if (shorthand) blockedDevoiced = Wugniu.applyAffricateShorthand(blockedDevoiced)
                syllabifierVocab.addAll(blockedDevoiced)
            }
            if (!_options.distinguishesTsiedoe || _options.accent.mergesIeI) {
                val unmergedAccent = _options.accent.copy(mergesIeI = false)
                var unmerged = Wugniu.acceptableInputs(
                    entrySyllable = s,
                    distinguishesTsiedoe = true,
                    accent = unmergedAccent,
                    scheme = scheme,
                    checkedToneCoda = coda,
                    nasalMedialShorthand = nasalMedial,
                    palatalNasalShorthand = palatalNasal,
                    allowsSonorantDevoiced = canDevoice
                )
                if (shorthand) unmerged = Wugniu.applyAffricateShorthand(unmerged)
                if (!_options.distinguishesTsiedoe) {
                    unmerged = unmerged.filterTo(HashSet()) {
                        !Wugniu.isDisallowedSyllable(it, false, unmergedAccent, shorthand, scheme)
                    }
                }
                syllabifierVocab.addAll(unmerged)
            }

            var labialAliases = emptySet<String>()
            if (_options.accent.labialVW) {
                val plain = _options.accent.copy(labialVW = false)
                var base = Wugniu.acceptableInputs(
                    entrySyllable = s,
                    distinguishesTsiedoe = _options.distinguishesTsiedoe,
                    accent = plain,
                    scheme = scheme,
                    checkedToneCoda = coda,
                    nasalMedialShorthand = nasalMedial,
                    palatalNasalShorthand = palatalNasal,
                    allowsSonorantDevoiced = allowsDevoiced && canDevoice
                )
                if (shorthand) base = Wugniu.applyAffricateShorthand(base)
                labialAliases = accepted - base
            }

            for (acc in accepted) {
                inToDb.getOrPut(acc) { HashSet() }.add(s)
                if (labialAliases.contains(acc)) continue
                if (Wugniu.isStandaloneSonorantYinping(acc, scheme)) continue
                if (Wugniu.isNonStandaloneSonorantDevoiced(acc, scheme)) {
                    if (allowsDevoiced) {
                        if (acc.startsWith("lh")) {
                            initMap.getOrPut("lh") { HashSet() }.add(s)
                        } else if (scheme == RomanizationScheme.WUGNIU && acc.startsWith("kn")) {
                            initMap.getOrPut("kn") { HashSet() }.add(s)
                        }
                    }
                    continue
                }
                val (initStr, _) = Wugniu.splitInitialFinal(acc, scheme)
                if (initStr.isNotEmpty()) {
                    initMap.getOrPut(initStr) { HashSet() }.add(s)
                } else if (acc.isNotEmpty()) {
                    initMap.getOrPut(acc[0].toString()) { HashSet() }.add(s)
                }
            }
        }

        val initials = Wugniu.standaloneInitials(scheme, allowsSonorantDevoiced = allowsDevoiced).toMutableSet()
        val disallowedStandalonePartials = HashSet<String>()
        if (scheme == RomanizationScheme.QIAN_NAIRONG && !_options.accent.qianVFh) {
            initials.remove("v")
        }
        if (shorthand) {
            initials.removeAll(setOf("tsh", "zh"))
            initials.add("tz")
        }
        if (palatalNasal) {
            initials.removeAll(setOf("gn", "ny"))
            initMap.remove("gn")
            initMap.remove("ny")
            disallowedStandalonePartials.addAll(setOf("gn", "ny"))
        }

        acceptableInputsCache = map
        acceptableInputsWithoutSuzhouOeECache = noSuzhouMap
        inputToDbSyllables = inToDb
        initialToDbSyllables = initMap

        val updatedSyllabifier = Syllabifier(
            syllables = syllabifierVocab,
            initials = initials,
            disallowedStandalonePartials = disallowedStandalonePartials
        )
        val updatedT9Index = buildT9PhonologyIndex(
            options = _options,
            acceptableInputsCache = map,
            initialToDbSyllables = initMap,
            initials = initials,
            dbSyllableTopScore = dbSyllableTopScore
        )
        t9PhonologyIndex = updatedT9Index
        val t9Flag = _options.letterLayout == LetterLayout.T9
        syllabifierLock.withLock {
            activeSyllabifier = updatedSyllabifier
            activeT9Index = updatedT9Index
            isT9LayoutActive = t9Flag
        }
    }

    internal fun uncachedAcceptableInputs(entrySyl: String): Set<String> {
        val forms = Wugniu.acceptableInputs(
            entrySyllable = entrySyl,
            distinguishesTsiedoe = _options.distinguishesTsiedoe,
            accent = _options.accent,
            scheme = _options.scheme,
            checkedToneCoda = _options.checkedToneCoda,
            nasalMedialShorthand = _options.usesNasalMedialShorthand,
            palatalNasalShorthand = _options.usesPalatalNasalShorthand,
            allowsSonorantDevoiced = !_options.toneKeyEnabled && devoicedDbSyllables.contains(entrySyl)
        )
        return if (_options.usesAffricateShorthand) Wugniu.applyAffricateShorthand(forms) else forms
    }

    internal fun isDisallowedInputSyllable(syllable: String): Boolean =
        Wugniu.isDisallowedSyllable(
            syllable = syllable,
            distinguishesTsiedoe = _options.distinguishesTsiedoe,
            accent = _options.accent,
            affricateShorthand = _options.usesAffricateShorthand,
            scheme = _options.scheme,
            toneKeyEnabled = _options.toneKeyEnabled
        )

    // MARK: - InputEngine

    override fun lookup(input: String, limit: Int): LookupResult =
        lookupCandidatesTouchSamples(input, limit, emptyMap())

    override fun lookup(input: String, limit: Int, alternatives: Map<Int, Char>): LookupResult =
        lookupCandidates(input, limit, alternatives)

    override fun lookupTouchSamples(
        input: String,
        limit: Int,
        touchSamples: Map<Int, KeyTouchSample>
    ): LookupResult = lookupCandidatesTouchSamples(input, limit, touchSamples)

    override fun lookupCandidates(input: String, limit: Int, alternatives: Map<Int, Char>): LookupResult {
        val samples = HashMap<Int, KeyTouchSample>(alternatives.size)
        for ((idx, ch) in alternatives) {
            samples[idx] = KeyTouchSample(alt1 = ch, penalty1 = 1200)
        }
        return lookupCandidatesTouchSamples(input, limit, samples)
    }

    override fun lookupCandidatesTouchSamples(
        input: String,
        limit: Int,
        touchSamples: Map<Int, KeyTouchSample>
    ): LookupResult = lookupCandidatesTouchSamples(input, limit, touchSamples, composingContext = null)

    override fun lookupCandidatesTouchSamples(
        input: String,
        limit: Int,
        touchSamples: Map<Int, KeyTouchSample>,
        composingContext: String?
    ): LookupResult = lock.withLock {
        syncPendingStagedOptionsLocked()
        transientComposingContext = composingContext
        try {
            compute(input, limit, touchSamples)
        } catch (_: Throwable) {
            LookupResult()
        } finally {
            transientComposingContext = null
        }
    }

    override fun candidates(input: String, limit: Int): List<Candidate> =
        lookup(input, limit).candidates

    override fun isPlausibleContinuation(afterRawInput: String, next: Char): Boolean {
        val (wuSyl, isMandarin) = syllabifierLock.withLock { activeSyllabifier to isMandarinLookupActive }
        val target = if (isMandarin) pinyinInputSyllabifier else wuSyl
        return target.isPlausibleContinuation(afterRawInput, next)
    }

    override fun convertToActiveScript(traditionalText: String): String {
        if (traditionalText.isEmpty()) return ""
        return if (options.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(traditionalText) else traditionalText
    }

    internal fun annotateMandarinCandidateWuReadingsLocked(candidates: MutableList<Candidate>, maxCount: Int = Int.MAX_VALUE) {
        if (!_options.isMandarinMode || !_options.showWuReadingInMandarin || candidates.isEmpty()) return
        var annotatedCount = 0
        for (i in candidates.indices) {
            if (annotatedCount >= maxCount) break
            val c = candidates[i]
            if (c.kind != CandidateKind.Mandarin || c.isEmoji || c.wuReading != null) continue
            val wu = computeWuReadingAnnotationLocked(c.traditionalText, allowSimpFallback = false)
            if (wu.isNotEmpty()) {
                candidates[i] = c.copy(wuReading = wu)
            }
            annotatedCount += 1
        }
    }

    override fun wuReadingAnnotation(text: String): String {
        if (text.isEmpty()) return ""
        return lock.withLock {
            syncPendingStagedOptionsLocked()
            computeWuReadingAnnotationLocked(text, allowSimpFallback = true)
        }
    }

    override fun fastPreeditDisplay(input: String): String {
        data class FastSnap(
            val wuSyl: Syllabifier,
            val t9Idx: T9PhonologyIndex,
            val mdT9Idx: T9PhonologyIndex,
            val isMandarin: Boolean,
            val isT9: Boolean
        )
        val snap = syllabifierLock.withLock {
            FastSnap(activeSyllabifier, activeT9Index, activeMandarinT9Index, isMandarinLookupActive, isT9LayoutActive)
        }
        val hasDigits = input.any { it in '2'..'9' }
        if (snap.isMandarin) {
            if (snap.isT9 || hasDigits) {
                return fastT9PreeditDisplay(input, pinyinInputSyllabifier, snap.mdT9Idx)
            }
            val parsed = ParsedInput(input)
            val seg = pinyinInputSyllabifier.segment(parsed.letters, parsed.forced)
            return formatPreedit(seg.tokens, parsed, seg)
        }
        if (snap.isT9 || hasDigits) {
            return fastT9PreeditDisplay(input, snap.wuSyl, snap.t9Idx)
        }
        val parsed = ParsedInput(input)
        val seg = snap.wuSyl.segment(parsed.letters, parsed.forced)
        return formatPreedit(seg.tokens, parsed, seg)
    }

    override fun preeditDisplay(input: String): String =
        lookupCandidatesTouchSamples(input, 5, emptyMap()).preedit ?: fastPreeditDisplay(input)

    /** 判斷指定繁體詞條是否屬於虛詞簇。初始化後唯讀免鎖。 */
    fun isFunctionWordCluster(traditionalText: String): Boolean =
        functionWordClusterTexts.contains(traditionalText)

    private fun isKnownLexiconWordLocked(traditionalText: String, input: String = "", canonicalReading: String? = null): Boolean {
        if (traditionalText.codePointLen() < 2) return true
        if (!canonicalReading.isNullOrEmpty()) {
            val cacheKey = "$traditionalText|r:$canonicalReading"
            knownWordCache[cacheKey]?.let { return it }
            var existsWithReading = false
            try {
                db.query(
                    "SELECT source, domain FROM entry WHERE text = ? AND reading = ? LIMIT 8",
                    listOf(SQLiteDatabase.Value.Text(traditionalText), SQLiteDatabase.Value.Text(canonicalReading))
                ) { row ->
                    if (existsWithReading) return@query
                    val probe = Entry(
                        text = traditionalText,
                        simp = traditionalText,
                        reading = canonicalReading,
                        score = 0,
                        gloss = null,
                        fwTag = null,
                        source = row.string(0),
                        domain = row.optionalString(1)
                    )
                    if (filterAndScoreDomain(probe) != null) {
                        existsWithReading = true
                    }
                }
            } catch (_: Throwable) {}
            if (knownWordCache.size > 1024) knownWordCache.clear()
            knownWordCache[cacheKey] = existsWithReading
            return existsWithReading
        }
        knownWordCache[traditionalText]?.let { return it }
        var exists = false
        try {
            db.query(
                "SELECT source, domain FROM entry WHERE text = ? LIMIT 8",
                listOf(SQLiteDatabase.Value.Text(traditionalText))
            ) { row ->
                if (exists) return@query
                val probe = Entry(
                    text = traditionalText,
                    simp = traditionalText,
                    reading = "",
                    score = 0,
                    gloss = null,
                    fwTag = null,
                    source = row.string(0),
                    domain = row.optionalString(1)
                )
                if (filterAndScoreDomain(probe) != null) {
                    exists = true
                }
            }
        } catch (_: Throwable) {}

        if (!exists) {
            val domainClause = mandarinDomainSQLClause()
            if (input.isNotEmpty()) {
                try {
                    db.query(
                        "SELECT domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? AND text = ? $domainClause LIMIT 4",
                        listOf(SQLiteDatabase.Value.Text(input), SQLiteDatabase.Value.Text(traditionalText))
                    ) { row ->
                        if (filterAndScoreMandarinDomain(score = 0, domain = row.optionalString(0)) != null) {
                            exists = true
                        }
                    }
                } catch (_: Throwable) {}
            }
            if (!exists) {
                try {
                    db.query(
                        "SELECT domain FROM mandarin WHERE text = ? $domainClause LIMIT 4",
                        listOf(SQLiteDatabase.Value.Text(traditionalText))
                    ) { row ->
                        if (filterAndScoreMandarinDomain(score = 0, domain = row.optionalString(0)) != null) {
                            exists = true
                        }
                    }
                } catch (_: Throwable) {}
            }
        }
        if (knownWordCache.size > 1024) knownWordCache.clear()
        knownWordCache[traditionalText] = exists
        return exists
    }

    private fun canonicalizeReadingLocked(rawReading: String, canonicalHint: String?, traditionalText: String): String {
        if (!canonicalHint.isNullOrEmpty()) {
            val hintSyls = canonicalHint.split(" ").filter { it.isNotEmpty() }.map { Wugniu.indexSyllable(it) }
            if (hintSyls.isNotEmpty() && hintSyls.all { baseSyllables.contains(it) }) {
                return hintSyls.joinToString(" ")
            }
        }
        val rawSyls = rawReading.split(" ").filter { it.isNotEmpty() }
        if (rawSyls.isEmpty()) return ""
        val chars = traditionalText.toCodePointStrings()
        val hasAlignedChars = chars.size == rawSyls.size

        val resolved = ArrayList<String>(rawSyls.size)
        for ((idx, syl) in rawSyls.withIndex()) {
            val lowerSyl = syl.lowercase()
            val indexed = Wugniu.indexSyllable(lowerSyl)

            if (hasAlignedChars) {
                val chStr = chars[idx]
                val charDbSyllables = ArrayList<String>(8)
                try {
                    db.query(
                        "SELECT reading FROM entry WHERE text = ? AND syllable_count = 1 ORDER BY reading_weight DESC, score DESC LIMIT 8",
                        listOf(SQLiteDatabase.Value.Text(chStr))
                    ) { row ->
                        val r = row.string(0)
                        if (!charDbSyllables.contains(r)) charDbSyllables.add(r)
                    }
                } catch (_: Throwable) {}

                if (charDbSyllables.contains(indexed)) {
                    resolved.add(indexed)
                    continue
                }
                val matchedCharSyl = charDbSyllables.firstOrNull { legacySyllableMatches(lowerSyl, it) }
                if (matchedCharSyl != null) {
                    resolved.add(matchedCharSyl)
                    continue
                }
            }

            if (baseSyllables.contains(indexed)) {
                resolved.add(indexed)
                continue
            }
            val dbCands = inputToDbSyllables[lowerSyl]
            if (!dbCands.isNullOrEmpty()) {
                resolved.add(dbCands.min())
                continue
            }
            resolved.add(indexed)
        }
        return resolved.joinToString(" ")
    }

    private fun inferYinpingMaskLocked(text: String, canonicalReading: String): Int {
        val chars = text.toCodePointStrings()
        val syls = canonicalReading.split(" ").filter { it.isNotEmpty() }
        if (chars.size != syls.size || chars.size > 15) return 0
        var t1Mask = 0
        var dualMask = 0
        for (idx in chars.indices) {
            var charYinping: Int? = null
            try {
                db.query(
                    "SELECT yinping FROM entry WHERE text = ? AND reading = ? ORDER BY reading_weight DESC, score DESC LIMIT 1",
                    listOf(SQLiteDatabase.Value.Text(chars[idx]), SQLiteDatabase.Value.Text(syls[idx]))
                ) { row -> charYinping = row.int(0) }
            } catch (_: Throwable) {}
            if (charYinping != null) {
                if ((charYinping!! and 1) != 0) t1Mask = t1Mask or (1 shl idx)
                if (((charYinping!! shr 16) and 1) != 0) dualMask = dualMask or (1 shl idx)
            }
        }
        return t1Mask or (dualMask shl 16)
    }

    private fun containsFunctionWordMorphemeLocked(text: String, canonicalReading: String): Boolean {
        if (functionWordClusterTexts.contains(text)) return true
        val chars = text.toCodePointStrings()
        val syls = canonicalReading.split(" ").filter { it.isNotEmpty() }
        if (chars.size != syls.size || chars.size < 2) return false

        for (prefixLen in 1..min(2, chars.size - 1)) {
            val subText = chars.subList(0, prefixLen).joinToString("")
            val subReading = syls.subList(0, prefixLen).joinToString(" ")
            if (functionWordReadingsByText[subText]?.contains(subReading) == true) return true
        }
        for (suffixLen in 1..min(2, chars.size - 1)) {
            val start = chars.size - suffixLen
            val subText = chars.subList(start, chars.size).joinToString("")
            val subReading = syls.subList(start, syls.size).joinToString(" ")
            if (functionWordReadingsByText[subText]?.contains(subReading) == true) return true
        }
        return false
    }

    private fun isEligibleBigramContext(prev: String): Boolean {
        val body = if (prev.startsWith("md:")) prev.substring(3) else prev
        return UserMemoryStore.isCleanTokenText(body, 8)
    }

    private fun isEligibleBigramTarget(target: String): Boolean =
        UserMemoryStore.isCleanTokenText(target, 6) && !functionWordClusterTexts.contains(target)

    private fun isKnownMandarinWordLocked(traditionalText: String, pinyinKey: String = ""): Boolean {
        if (traditionalText.codePointLen() < 2) return true
        val domainClause = mandarinDomainSQLClause()
        var exists = false
        if (pinyinKey.isNotEmpty()) {
            try {
                db.query(
                    "SELECT domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? AND text = ? $domainClause LIMIT 4",
                    listOf(SQLiteDatabase.Value.Text(pinyinKey), SQLiteDatabase.Value.Text(traditionalText))
                ) { row ->
                    if (filterAndScoreMandarinDomain(score = 0, domain = row.optionalString(0)) != null) {
                        exists = true
                    }
                }
            } catch (_: Throwable) {}
        } else {
            try {
                db.query(
                    "SELECT domain FROM mandarin WHERE text = ? $domainClause LIMIT 4",
                    listOf(SQLiteDatabase.Value.Text(traditionalText))
                ) { row ->
                    if (filterAndScoreMandarinDomain(score = 0, domain = row.optionalString(0)) != null) {
                        exists = true
                    }
                }
            } catch (_: Throwable) {}
        }
        return exists
    }

    private fun matchesMandarinMemoryInput(input: String, pinyin: String): Boolean {
        val p = ParsedInput(input)
        if (p.letters.isEmpty()) return false
        val compactLetters = p.letters.joinToString("")
        val compactPinyin = pinyin.replace(" ", "")
        if (compactPinyin == compactLetters) return true
        val seg = pinyinInputSyllabifier.segment(p.letters, p.forced)
        if (matchesMandarinTokens(seg.tokens, pinyin)) return true
        if (p.letters.size <= 18) {
            for (alt in pinyinInputSyllabifier.exactSyllableSegmentations(p.letters, p.forced, maxExtraSyllables = 2, limit = 12)) {
                if (matchesMandarinTokens(alt, pinyin)) return true
            }
        }
        return false
    }

    private fun validatedCoinedTupleLocked(
        input: String,
        candidate: Candidate
    ): Triple<String, String, String>? {
        if (candidate.isEmoji ||
            candidate.containsFunctionWord ||
            input.isEmpty()
        ) {
            return null
        }
        val trad = candidate.traditionalText
        val tradLen = trad.codePointLen()
        if (tradLen !in 2..5 ||
            !UserMemoryStore.isCleanTokenText(trad, 5) ||
            functionWordClusterTexts.contains(trad)
        ) {
            return null
        }

        if (_options.isMandarinMode) {
            if (candidate.kind != CandidateKind.Mandarin) return null
            val normPy = candidate.reading.lowercase().split(" ").filter { it.isNotEmpty() }
            if (normPy.size != tradLen || !normPy.all { pinyinSyllabifier.syllables.contains(it) }) {
                return null
            }
            val joinedPy = normPy.joinToString(" ")
            val isLiteralMatch = if (input.any { it in '2'..'9' }) {
                matchesMandarinT9MemoryInput(input, joinedPy)
            } else {
                matchesMandarinMemoryInput(input, joinedPy)
            }
            if (!isLiteralMatch) return null
            val compactKey = normPy.joinToString("")
            if (isKnownMandarinWordLocked(trad, compactKey)) return null
            return Triple("md:$compactKey", trad, joinedPy)
        }

        if (candidate.kind != CandidateKind.Lexicon) return null
        val canonical = canonicalizeReadingLocked(
            rawReading = candidate.reading,
            canonicalHint = candidate.canonicalReading,
            traditionalText = trad
        )
        val syls = canonical.split(" ").filter { it.isNotEmpty() }
        if (syls.size != tradLen || !syls.all { baseSyllables.contains(it) }) return null

        val isLiteralMatch = if (input.any { it in '2'..'9' }) {
            matchesT9MemoryInput(input, canonical, trad) ||
                matchesT9MemoryInput(input, candidate.reading, trad)
        } else {
            val parsed = ParsedInput(input)
            matchesAnyExactSegmentation(parsed, canonical, trad) ||
                matchesAnyExactSegmentation(parsed, candidate.reading, trad)
        }
        if (!isLiteralMatch) return null
        if (containsFunctionWordMorphemeLocked(trad, canonical)) return null

        val canonicalKey = syls.joinToString("")
        if (isKnownLexiconWordLocked(trad, canonicalKey, canonical)) return null
        return Triple(canonicalKey, trad, canonical)
    }

    private fun migrateUpgradedMemoryLocked(): UserMemoryStore.MigrationResult {
        if (!memory.needsLexiconMigration) {
            return UserMemoryStore.MigrationResult(false, UserMemoryStore.Stats())
        }
        val outcome = memory.applyLexiconMigration { rawUnigrams, rawBigrams ->
            val cleanedUnigrams = LinkedHashMap<String, MutableList<UserMemoryStore.LearnedItem>>()
            for ((rawKey, items) in rawUnigrams) {
                val isMandarinBucket = rawKey.startsWith("md:")
                for (item in items) {
                    val trad = item.text
                    val tradLen = trad.codePointLen()
                    if (!item.isUserCoined ||
                        item.count <= 0 ||
                        tradLen !in 2..5 ||
                        !UserMemoryStore.isCleanTokenText(trad, 5) ||
                        functionWordClusterTexts.contains(trad)
                    ) {
                        continue
                    }
                    if (isMandarinBucket) {
                        val pySyls = item.reading.lowercase().split(" ").filter { it.isNotEmpty() }
                        if (pySyls.size != tradLen || !pySyls.all { pinyinSyllabifier.syllables.contains(it) }) {
                            continue
                        }
                        val normPy = pySyls.joinToString(" ")
                        val compactPy = pySyls.joinToString("")
                        if (isKnownMandarinWordLocked(trad, compactPy)) continue
                        val mdKey = "md:$compactPy"
                        val migratedItem = UserMemoryStore.LearnedItem(
                            text = trad,
                            reading = normPy,
                            count = item.count,
                            lastUsed = item.lastUsed,
                            isUserCoined = true
                        )
                        val bucket = cleanedUnigrams.getOrPut(mdKey) { mutableListOf() }
                        val existing = bucket.firstOrNull { it.text == trad }
                        if (existing != null) {
                            existing.count = max(existing.count, migratedItem.count)
                            existing.lastUsed = max(existing.lastUsed, migratedItem.lastUsed)
                        } else {
                            bucket.add(migratedItem)
                        }
                        continue
                    }
                    val canonical = canonicalizeReadingLocked(item.reading, null, trad)
                    val syls = canonical.split(" ").filter { it.isNotEmpty() }
                    if (syls.size != tradLen ||
                        !syls.all { baseSyllables.contains(it) } ||
                        containsFunctionWordMorphemeLocked(trad, canonical)
                    ) {
                        continue
                    }
                    val canonicalKey = syls.joinToString("")
                    if (canonicalKey.isEmpty() || isKnownLexiconWordLocked(trad, canonicalKey)) continue
                    val migratedItem = UserMemoryStore.LearnedItem(
                        text = trad,
                        reading = canonical,
                        count = item.count,
                        lastUsed = item.lastUsed,
                        isUserCoined = true
                    )
                    val bucket = cleanedUnigrams.getOrPut(canonicalKey) { mutableListOf() }
                    val existing = bucket.firstOrNull { it.text == trad }
                    if (existing != null) {
                        existing.count = max(existing.count, migratedItem.count)
                        existing.lastUsed = max(existing.lastUsed, migratedItem.lastUsed)
                        existing.reading = canonical
                    } else {
                        bucket.add(migratedItem)
                    }
                }
            }

            val cleanedBigrams = LinkedHashMap<String, Map<String, UserMemoryStore.BigramStat>>()
            for ((prev, nextMap) in rawBigrams) {
                if (!isEligibleBigramContext(prev)) continue
                val validNext = LinkedHashMap<String, UserMemoryStore.BigramStat>()
                for ((nextWord, stat) in nextMap) {
                    if (stat.count > 0 && isEligibleBigramTarget(nextWord)) {
                        validNext[nextWord] = stat
                    }
                }
                if (validNext.isNotEmpty()) cleanedBigrams[prev] = validNext
            }
            cleanedUnigrams to cleanedBigrams
        }
        if (outcome.changed) {
            cachedCoinedRevision = -1
            cachedMandarinCoinedRevision = -1
            wordCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
        }
        return outcome
    }

    fun migrateUpgradedMemoryIfNeeded(): UserMemoryStore.Stats {
        if (!memory.needsLexiconMigration) return memory.stats()
        val outcome = lock.withLock {
            syncPendingStagedOptionsLocked()
            migrateUpgradedMemoryLocked()
        }
        if (outcome.changed) memory.flush()
        return outcome.stats
    }

    internal fun refreshCoinedIndexIfNeededLocked() {
        if (memory.needsLexiconMigration) {
            val outcome = migrateUpgradedMemoryLocked()
            if (outcome.changed) memory.flushAsync()
        }
        val snap = memory.coinedSnapshot()
        if (snap.revision != cachedCoinedRevision) {
            val byCount = HashMap<Int, MutableList<Entry>>()
            for ((rawKey, item) in snap.items) {
                if (rawKey.startsWith("md:")) continue
                val textLen = item.text.codePointLen()
                if (!item.isUserCoined || textLen !in 2..5 || functionWordClusterTexts.contains(item.text)) continue
                val canonical = canonicalizeReadingLocked(item.reading, null, item.text)
                val syls = canonical.split(" ").filter { it.isNotEmpty() }
                if (syls.size != textLen ||
                    !syls.all { baseSyllables.contains(it) } ||
                    containsFunctionWordMorphemeLocked(item.text, canonical)
                ) {
                    continue
                }
                val entry = Entry(
                    text = item.text,
                    simp = converter.toSimplified(item.text),
                    reading = canonical,
                    score = 24_500 + min(item.count, 20) * 600,
                    gloss = null,
                    fwTag = null,
                    source = "user",
                    domain = null,
                    yinping = inferYinpingMaskLocked(item.text, canonical)
                )
                byCount.getOrPut(syls.size) { ArrayList() }.add(entry)
            }
            cachedCoinedByCount = byCount
            cachedCoinedRevision = snap.revision
        }

        if (snap.revision != cachedMandarinCoinedRevision) {
            val mdByCount = HashMap<Int, MutableList<MandarinPart>>()
            for ((rawKey, item) in snap.items) {
                if (!rawKey.startsWith("md:")) continue
                val textLen = item.text.codePointLen()
                if (!item.isUserCoined || textLen !in 2..5 || functionWordClusterTexts.contains(item.text)) continue
                val syls = item.reading.lowercase().split(" ").filter { it.isNotEmpty() }
                if (syls.size != textLen || !syls.all { pinyinSyllabifier.syllables.contains(it) }) continue
                val part = MandarinPart(
                    text = item.text,
                    simp = converter.toSimplified(item.text),
                    pinyin = syls.joinToString(" "),
                    score = 16_500 + min(item.count, 20) * 600,
                    isUserMemory = true
                )
                mdByCount.getOrPut(syls.size) { ArrayList() }.add(part)
            }
            cachedMandarinCoinedByCount = mdByCount
            cachedMandarinCoinedRevision = snap.revision
        }
    }

    internal fun matchingMandarinCoinedEntriesLocked(tokens: List<Syllabifier.Token>): List<MandarinPart> {
        val k = tokens.size
        if (k !in 2..5) return emptyList()
        refreshCoinedIndexIfNeededLocked()
        val bucket = cachedMandarinCoinedByCount[k]
        if (bucket.isNullOrEmpty()) return emptyList()
        return bucket.filter { matchesMandarinTokens(tokens, it.pinyin) }
    }

    private fun matchingCoinedEntriesLocked(
        tokens: List<Syllabifier.Token>,
        toneReqs: List<ToneRequirement>
    ): List<Entry> {
        val k = tokens.size
        if (k !in 2..5) return emptyList()
        refreshCoinedIndexIfNeededLocked()
        val bucket = cachedCoinedByCount[k]
        if (bucket.isNullOrEmpty()) return emptyList()
        return bucket.filter { e ->
            matchesToneRequirements(toneReqs, e.yinping) && matchesTokens(tokens, e.reading, e.text)
        }
    }

    @JvmName("matchingCoinedEntriesForSyllablesLocked")
    private fun matchingCoinedEntriesLocked(
        syllables: List<String>,
        toneReqs: List<ToneRequirement>
    ): List<Entry> {
        val k = syllables.size
        if (k !in 2..5) return emptyList()
        refreshCoinedIndexIfNeededLocked()
        val bucket = cachedCoinedByCount[k]
        if (bucket.isNullOrEmpty()) return emptyList()
        return bucket.filter { e ->
            matchesToneRequirements(toneReqs, e.yinping) && matchesActiveAccent(syllables, e.reading, e.text)
        }
    }

    private fun isPreferredOrthographicForm(tag: String, text: String, reading: String, opts: EngineOptions): Boolean {
        val prefs = opts.effectivePreferredVariants
        val prefGeq = prefs["{geq}"] ?: defaultWritingByTag["{geq}"] ?: "箇"
        val prefE = prefs["{e}"] ?: defaultWritingByTag["{e}"] ?: "埃"
        val prefGhaLi = prefs["{gha li}"] ?: defaultWritingByTag["{gha li}"] ?: "何裏"
        val prefTaq = prefs["{taeq}"] ?: defaultWritingByTag["{taeq}"] ?: "𡍲"
        val prefLaon = prefs["{laon}（上面）"] ?: prefs["{laon}"] ?: defaultWritingByTag["{laon}（上面）"] ?: defaultWritingByTag["{laon}"] ?: "丄"
        val prefClf = prefs["{gheq}（量詞）"] ?: defaultWritingByTag["{gheq}（量詞）"] ?: "個"
        val prefPoss = prefs["{gheq}（所屬）"] ?: prefs["{gheq}"] ?: defaultWritingByTag["{gheq}（所屬）"] ?: "个"
        val prefYi = prefs["{yi}"] ?: defaultWritingByTag["{yi}"] ?: "伊"
        val prefPeq = prefs["{peq}"] ?: defaultWritingByTag["{peq}"] ?: "撥"

        if (tag == "{laon_loc}") return rewriteLocativeLaon(text, reading, prefLaon) == text
        if (tag == "{fw_phrase}") return rewriteFunctionWordPhrase(text, reading, opts) == text
        prefs[tag]?.let { return text == it }
        if (tag == "{laon}") return text == prefLaon
        if (tag == "{laon shian}") return text.startsWith(prefLaon)
        if (tag == "{gheq}") return text == prefPoss || text == prefClf

        var matchedCompound = false
        var penalty = 0
        when {
            tag.startsWith("{geq ") -> {
                matchedCompound = true
                if (!text.startsWith(prefGeq)) penalty += 1
            }
            tag.startsWith("{e ") -> {
                matchedCompound = true
                if (!text.startsWith(prefE)) penalty += 1
            }
            tag.startsWith("{gha li ") -> {
                matchedCompound = true
                if (!text.startsWith(prefGhaLi)) penalty += 1
            }
            tag == "{yi la}" -> {
                matchedCompound = true
                if (!text.startsWith(prefYi)) penalty += 1
            }
            tag.startsWith("{peq ") -> {
                matchedCompound = true
                if (!text.startsWith(prefPeq)) penalty += 1
                if (tag == "{peq yi}" && !text.endsWith(prefYi)) penalty += 1
            }
        }
        if (tag.endsWith(" gheq}")) {
            matchedCompound = true
            if (!text.endsWith(prefClf)) penalty += 1
        } else if (tag.endsWith(" taeq}")) {
            matchedCompound = true
            if (!text.endsWith(prefTaq)) penalty += 1
        }
        if (matchedCompound) return penalty == 0
        defaultWritingByTag[tag]?.let { return text == it }
        return true
    }

    internal fun selectionPreferenceTargetLocked(text: String, reading: String, explicitTag: String?): String? {
        val resolvedTag = explicitTag ?: fwTagByTextAndReading["$text|$reading"]
        if (resolvedTag != null) {
            if (isLexicalVariantTag(resolvedTag)) return "text:$text"
            if (!isPreferredOrthographicForm(resolvedTag, text, reading, _options)) return null
            if (resolvedTag == "{gheq}" || resolvedTag == "{leq}" || resolvedTag == "{fen}" || resolvedTag == "{tse}" || resolvedTag == "{ku}") {
                return "text:$text"
            }
            if (resolvedTag == "{fw_phrase}") {
                return multiCharOrthographyTemplateTargetLocked(text, reading)
            }
            if (resolvedTag == "{laon_loc}") {
                val normalized = text
                    .replace("丄", "浪")
                    .replace("埌", "浪")
                    .replace("上", "浪")
                return "loc:$normalized"
            }
            return "tag:$resolvedTag"
        }
        if (text.codePointLen() >= 2 && reading.isNotEmpty()) {
            return multiCharOrthographyTemplateTargetLocked(text, reading)
        }
        return "text:$text"
    }

    private fun multiCharOrthographyTemplateTargetLocked(text: String, canonicalReading: String): String? {
        val chars = text.toCodePointStrings()
        val syls = canonicalReading.split(" ").filter { it.isNotEmpty() }
        if (chars.size != syls.size || chars.size < 2) {
            return if (text.codePointLen() <= 12) "text:$text" else null
        }
        val literalTags = setOf("{gheq}", "{leq}", "{fen}", "{tse}", "{ku}")
        val template = StringBuilder()
        var hasTemplateTag = false
        var i = 0
        while (i < chars.size) {
            var matchedSpan = 0
            for (len in min(2, chars.size - i) downTo 1) {
                val subText = chars.subList(i, i + len).joinToString("")
                val subReading = syls.subList(i, i + len).joinToString(" ")
                val tag = fwTagByTextAndReading["$subText|$subReading"]
                if (tag == null || !isGrammaticalFunctionTag(tag) || tag == "{fw_phrase}") {
                    continue
                }
                if (tag == "{laon_loc}") {
                    if (!isPreferredOrthographicForm(tag, subText, subReading, _options)) return null
                    val normalized = subText
                        .replace("丄", "{laon}")
                        .replace("浪", "{laon}")
                        .replace("埌", "{laon}")
                        .replace("上", "{laon}")
                    template.append(normalized)
                    hasTemplateTag = true
                    matchedSpan = len
                    break
                }
                if (defaultWritingByTag.containsKey(tag) && !literalTags.contains(tag)) {
                    if (!isPreferredOrthographicForm(tag, subText, subReading, _options)) return null
                    template.append(tag)
                    hasTemplateTag = true
                    matchedSpan = len
                    break
                }
            }
            if (matchedSpan > 0) {
                i += matchedSpan
            } else {
                template.append(chars[i])
                i += 1
            }
        }
        if (hasTemplateTag) {
            val key = "tpl:$template"
            return if (key.codePointLen() <= 24) key else null
        }
        return "text:$text"
    }

    private fun validatedSelectionPrefLocked(input: String, candidate: Candidate): Pair<String, String>? {
        if (candidate.isEmoji) return null
        val trad = candidate.traditionalText
        if (!UserMemoryStore.isCleanTokenText(trad, 6)) return null
        val isT9Input = input.any { it in '2'..'9' }

        if (_options.isMandarinMode) {
            if (candidate.kind != CandidateKind.Mandarin) return null
            val normKey = if (isT9Input) {
                val cleaned = input.lowercase().filter { it in 'a'..'z' || it in '2'..'9' }
                if (cleaned.isEmpty()) "" else "mdt9:$cleaned"
            } else {
                val cleaned = UserMemoryStore.normalizeKey(input)
                if (cleaned.isEmpty()) "" else "md:$cleaned"
            }
            if (normKey.isEmpty() || normKey.length > 25) return null
            val normPy = candidate.reading.lowercase().split(" ").filter { it.isNotEmpty() }.joinToString(" ")
            if (normPy.isEmpty()) return null
            val isLiteralMatch = if (isT9Input) {
                matchesMandarinT9MemoryInput(input, normPy)
            } else {
                matchesMandarinMemoryInput(input, normPy)
            }
            if (!isLiteralMatch) return null
            return normKey to "text:$trad"
        }

        if (candidate.kind != CandidateKind.Lexicon) return null
        val normKey = if (isT9Input) {
            val cleaned = input.lowercase().filter { it in 'a'..'z' || it in '2'..'9' }
            if (cleaned.isEmpty()) "" else "t9:$cleaned"
        } else {
            UserMemoryStore.normalizeKey(input)
        }
        if (normKey.length !in 1..20) return null
        val canonical = canonicalizeReadingLocked(candidate.reading, candidate.canonicalReading, trad)
        val isLiteralMatch = if (isT9Input) {
            (canonical.isNotEmpty() && matchesT9MemoryInput(input, canonical, trad)) ||
                (candidate.reading.isNotEmpty() && matchesT9MemoryInput(input, candidate.reading, trad))
        } else {
            val parsed = ParsedInput(input)
            if (parsed.letters.isEmpty()) return null
            (canonical.isNotEmpty() && matchesAnyExactSegmentation(parsed, canonical, trad)) ||
                (candidate.reading.isNotEmpty() && matchesAnyExactSegmentation(parsed, candidate.reading, trad))
        }
        if (!isLiteralMatch) return null
        val effectiveReading = canonical.ifEmpty { candidate.reading }
        val target = selectionPreferenceTargetLocked(trad, effectiveReading, null) ?: return null
        return normKey to target
    }

    override fun recordCommittedTurn(segments: List<Candidate>, composed: Candidate?, previousContext: String?) {
        lock.withLock {
            syncPendingStagedOptionsLocked()
            if (segments.any { it.kind == CandidateKind.English } &&
                segments.all { it.isEmoji || it.kind == CandidateKind.English }
            ) {
                return@withLock
            }
            val eligibleSegments = segments.filter { it.kind != CandidateKind.English }
            val beforeUnigramRev = memory.coinedSnapshot().revision
            previousLastCommittedText = lastCommittedText
            val startPrev = previousContext ?: lastCommittedText

            val coinedTuple = composed?.takeIf { it.kind != CandidateKind.English }?.let {
                validatedCoinedTupleLocked(it.matchedInput, it)
            }
            val bigramsToRecord = ArrayList<Pair<String, String>>()
            val selectionUpdates = ArrayList<Pair<String, String>>()
            val isMandarin = _options.isMandarinMode
            val expectedKind = if (isMandarin) CandidateKind.Mandarin else CandidateKind.Lexicon

            if (coinedTuple != null) {
                if (startPrev != null) {
                    val storedPrev = if (isMandarin) "md:$startPrev" else startPrev
                    if (isEligibleBigramContext(storedPrev) && isEligibleBigramTarget(coinedTuple.second)) {
                        bigramsToRecord.add(storedPrev to coinedTuple.second)
                    }
                }
            } else {
                var rolling = startPrev
                for (seg in eligibleSegments) {
                    if (!seg.isEmoji) {
                        if (rolling != null) {
                            val storedPrev = if (isMandarin) "md:$rolling" else rolling
                            if (isEligibleBigramContext(storedPrev) && isEligibleBigramTarget(seg.traditionalText)) {
                                bigramsToRecord.add(storedPrev to seg.traditionalText)
                            }
                        }
                        rolling = seg.traditionalText
                    }
                }
            }

            for (seg in eligibleSegments) {
                if (!seg.isEmoji && seg.matchedInput.isNotEmpty()) {
                    validatedSelectionPrefLocked(seg.matchedInput, seg)?.let { sp ->
                        selectionUpdates.add(sp)
                        if (!isMandarin) {
                            val trad = seg.traditionalText
                            val canonical = canonicalizeReadingLocked(seg.reading, seg.canonicalReading, trad)
                            val effectiveReading = canonical.ifEmpty { seg.reading }
                            val tag = fwTagByTextAndReading["$trad|$effectiveReading"]
                                ?: fwTagByTextAndReading["$trad|${seg.reading}"]
                            if (isLexicalVariantTag(tag)) {
                                selectionUpdates.add("lx:$tag" to "text:$trad")
                            }
                        }
                    }
                }
            }

            if (eligibleSegments.size >= 2 &&
                eligibleSegments.all { !it.isEmoji && it.kind == expectedKind && it.matchedInput.isNotEmpty() && it.reading.isNotEmpty() }
            ) {
                val fullTrad = eligibleSegments.joinToString("") { it.traditionalText }
                if (fullTrad.codePointLen() in 2..6) {
                    val fullInput = eligibleSegments.joinToString("") { it.matchedInput }
                    val fullDisp = eligibleSegments.joinToString(" ") { it.reading }
                    val fullCanon = eligibleSegments.joinToString(" ") { it.canonicalReading ?: it.reading }
                    val syntheticFull = Candidate(
                        text = eligibleSegments.joinToString("") { it.text },
                        traditionalText = fullTrad,
                        reading = fullDisp,
                        canonicalReading = fullCanon,
                        matchedInput = fullInput,
                        kind = expectedKind
                    )
                    validatedSelectionPrefLocked(fullInput, syntheticFull)?.let { fullSP ->
                        if (selectionUpdates.none { it.first == fullSP.first && it.second == fullSP.second }) {
                            selectionUpdates.add(fullSP)
                        }
                    }
                }
            }

            memory.recordTurn(coinedWord = coinedTuple, bigrams = bigramsToRecord, selectionPrefs = selectionUpdates)
            if (coinedTuple != null) {
                lastCommittedText = coinedTuple.second
            } else {
                val finalText = eligibleSegments.filter { !it.isEmoji }.joinToString("") { it.traditionalText }
                if (finalText.isNotEmpty()) lastCommittedText = finalText
            }

            if (memory.coinedSnapshot().revision != beforeUnigramRev || selectionUpdates.isNotEmpty()) {
                wordCache.removeAll()
                mandarinWordCache.removeAll()
                t9WordCache.removeAll()
                t9MandarinCache.removeAll()
            }
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
            mandarinSentencePathsCache.removeAll()
        }
    }

    override fun recordSelection(input: String, candidate: Candidate, previousContext: String?) {
        val adjusted = if (candidate.matchedInput.isEmpty() && input.isNotEmpty()) {
            candidate.copy(matchedInput = input)
        } else {
            candidate
        }
        recordCommittedTurn(
            segments = listOf(adjusted),
            composed = if (input.isEmpty()) null else adjusted,
            previousContext = previousContext
        )
    }

    override fun undoLastSelection() {
        lock.withLock {
            syncPendingStagedOptionsLocked()
            if (!memory.undoLastTurn()) return@withLock
            lastCommittedText = previousLastCommittedText
            previousLastCommittedText = null
            cachedCoinedRevision = -1
            cachedMandarinCoinedRevision = -1
            wordCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            t9WordCache.removeAll()
            t9MandarinCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
        }
    }

    override fun removeUserMemoryCandidate(candidate: Candidate): Boolean {
        if (!candidate.isUserMemory || candidate.traditionalText.isEmpty()) return false
        val removed = memory.removeLearnedEntries(
            text = candidate.traditionalText,
            canonicalReading = candidate.canonicalReading,
            persistAsync = true
        )
        if (!removed) return false
        lock.withLock {
            cachedCoinedRevision = -1
            cachedMandarinCoinedRevision = -1
            wordCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            t9WordCache.removeAll()
            t9MandarinCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
        }
        return true
    }

    fun reloadMemoryIfNeeded() {
        val beforeRev = memory.coinedSnapshot().revision
        memory.reloadIfNeeded()
        if (memory.needsLexiconMigration) {
            migrateUpgradedMemoryIfNeeded()
            return
        }
        val afterRev = memory.coinedSnapshot().revision
        if (afterRev == beforeRev) return
        lock.withLock {
            cachedCoinedRevision = -1
            cachedMandarinCoinedRevision = -1
            wordCache.removeAll()
            t9WordCache.removeAll()
            t9MandarinCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
        }
    }

    override fun predictions(afterContext: String, limit: Int): List<Candidate> = lock.withLock {
        syncPendingStagedOptionsLocked()
        try {
            computePredictions(afterContext, limit)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    override fun warmUp() {
        var didMigrate = false
        lock.withLock {
            syncPendingStagedOptionsLocked()
            prefersNonBlockingVectorWarmUp = true
            if (memory.needsLexiconMigration) {
                didMigrate = migrateUpgradedMemoryLocked().changed
            }
            try {
                wordsForSyllables(listOf("non", "hau"), emptyList(), 8)
                wordsForSyllables(listOf("zaon"), emptyList(), 8)
                mandarinWordsForTokens(listOf(Syllabifier.Token("shi", 0, 3, Syllabifier.Token.Kind.SYLLABLE)), 8)
                if (_options.letterLayout == LetterLayout.T9) {
                    warmUpT9Locked()
                }
            } catch (_: Throwable) {}
        }
        if (didMigrate) memory.flushAsync()
    }

    override fun trimMemory() {
        lock.withLock {
            wordCache.removeAll()
            t9WordCache.removeAll()
            t9MandarinCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
            knownWordCache.clear()
            glossCache.clear()
            hasGlossEntry.clear()
            wuAnnotationCache.clear()
            asrConfusionIndex = null
            db.releaseMemory()
            t9State?.db?.releaseMemory()
        }
    }

    override fun flushMemory() {
        memory.flush()
    }

    fun clearMemory() {
        lock.withLock {
            memory.clear()
            cachedCoinedRevision = -1
            cachedCoinedByCount = emptyMap()
            cachedMandarinCoinedRevision = -1
            cachedMandarinCoinedByCount = emptyMap()
            lastCommittedText = null
            previousLastCommittedText = null
            wordCache.removeAll()
            t9WordCache.removeAll()
            t9MandarinCache.removeAll()
            mandarinWordCache.removeAll()
            mandarinSentencePathsCache.removeAll()
            englishPrefixCache.removeAll()
            tokenChoiceCache.clear()
            sentencePathsCache.removeAll()
        }
    }

    fun isFullMandarinPinyin(input: String): Boolean {
        val letters = input.lowercase().filter { it != '\'' }.toList()
        if (letters.isEmpty()) return false
        return pinyinSyllabifier.segment(letters).trailingPartial.isEmpty()
    }

    fun searchLexicon(query: String, limit: Int = 150): List<LexiconEntry> = lock.withLock {
        syncPendingStagedOptionsLocked()
        try {
            performLexiconSearch(query, limit)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun performLexiconSearch(query: String, limit: Int): List<LexiconEntry> {
        val opts = _options
        val trimmed = query.trim()
        val out = ArrayList<LexiconEntry>()
        val seen = HashSet<String>()
        val parsedRomanization = Wugniu.parseRomanizationSearchQuery(trimmed)
        val hasExplicitToneQuery = parsedRomanization != null &&
            (parsedRomanization.normalizedRaw.contains('´') || parsedRomanization.acuteLetterIndices.isNotEmpty())
        val showsToneAccents = opts.toneKeyEnabled || hasExplicitToneQuery
        val prefLaon = opts.effectivePreferredVariants["{laon}（上面）"]
            ?: opts.effectivePreferredVariants["{laon}"]
            ?: defaultWritingByTag["{laon}（上面）"]
            ?: defaultWritingByTag["{laon}"]
            ?: "丄"

        fun appendEntry(
            text: String,
            simp: String,
            reading: String,
            score: Int,
            gloss: String?,
            source: String = "zaonhe",
            domain: String? = null,
            yinping: Int = 0,
            fwTag: String? = null,
            toneFilter: List<ToneRequirement> = emptyList()
        ) {
            if (!matchesToneRequirements(toneFilter, yinping)) return
            val rawEntry = Entry(text, simp, reading, score, gloss, fwTag, source, domain, yinping)
            val filtered = filterAndScoreDomain(rawEntry) ?: return
            if (filtered.fwTag == "{laon_loc}") {
                val rewritten = rewriteLocativeLaon(filtered.text, filtered.reading, prefLaon)
                if (rewritten != filtered.text) {
                    filtered.text = rewritten
                    filtered.simp = converter.toSimplified(rewritten)
                }
            } else if (filtered.fwTag == "{fw_phrase}") {
                val rewritten = rewriteFunctionWordPhrase(filtered.text, filtered.reading, opts)
                if (rewritten != filtered.text) {
                    filtered.text = rewritten
                    filtered.simp = converter.toSimplified(rewritten)
                }
            }
            val displayText = if (opts.script == ScriptOutput.SIMPLIFIED) filtered.simp else filtered.text
            val displayGloss = filtered.gloss?.takeIf { it.isNotEmpty() }?.let {
                if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(it) else it
            }

            val t1Mask = yinping and 0x7FFF
            val dualMask = (yinping shr 16) and 0x7FFF
            val masksToEmit: List<Int> = when {
                !showsToneAccents -> listOf(0)
                dualMask != 0 && !filtered.reading.contains(' ') -> when (toneFilter.firstOrNull()) {
                    ToneRequirement.REQUIRE_TONE1 -> listOf(t1Mask)
                    ToneRequirement.REQUIRE_NON_TONE1 -> listOf(0)
                    else -> listOf(0, t1Mask)
                }
                else -> {
                    var displayMask = t1Mask and dualMask.inv()
                    for ((idx, req) in toneFilter.withIndex()) {
                        if (idx < 15 && req == ToneRequirement.REQUIRE_TONE1 && ((t1Mask shr idx) and 1) != 0) {
                            displayMask = displayMask or (1 shl idx)
                        }
                    }
                    listOf(displayMask)
                }
            }

            for (mask in masksToEmit) {
                val displayReading = Wugniu.displayReading(
                    reading = filtered.reading,
                    distinguishesTsiedoe = opts.distinguishesTsiedoe,
                    accent = opts.accent,
                    scheme = opts.scheme,
                    checkedToneCoda = opts.checkedToneCoda,
                    text = filtered.text,
                    yinpingMask = mask
                )
                val dedupKey = "$displayText|$displayReading"
                if (seen.add(dedupKey)) {
                    out.add(LexiconEntry(displayText, displayReading, filtered.score, comment = displayGloss))
                }
            }
        }

        if (trimmed.isEmpty()) {
            db.query(
                "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE gloss IS NOT NULL AND gloss != '' ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.IntVal(limit * 2))
            ) { row ->
                appendEntry(
                    text = row.string(0),
                    simp = row.string(1),
                    reading = row.string(2),
                    score = row.int(3),
                    gloss = row.optionalString(4),
                    source = row.string(5),
                    domain = row.optionalString(6),
                    yinping = row.int(7),
                    fwTag = row.optionalString(8)
                )
            }
            return out.take(limit)
        }

        if (parsedRomanization != null) {
            val p = ParsedInput(parsedRomanization.normalizedRaw)
            if (p.letters.isNotEmpty()) {
                val resolvedSearchSegs = resolveTokenSegmentations(p)
                val tokens = resolvedSearchSegs.primary
                val hasImplicitDevoicedTone = tokens.any {
                    !isDisallowedInputSyllable(it.text) &&
                        Wugniu.isSonorantYinpingInput(it.text, opts.scheme, opts.checkedToneCoda)
                }
                fun searchToneReqs(seq: List<Syllabifier.Token>): List<ToneRequirement> {
                    val hasTone = hasExplicitToneQuery || seq.any {
                        !isDisallowedInputSyllable(it.text) &&
                            Wugniu.isSonorantYinpingInput(it.text, opts.scheme, opts.checkedToneCoda)
                    }
                    if (!hasTone) return emptyList()
                    return seq.map { tok ->
                        if (p.tone1Ends.contains(tok.end) ||
                            parsedRomanization.acuteLetterIndices.any { it in tok.start until tok.end } ||
                            (!isDisallowedInputSyllable(tok.text) && Wugniu.isSonorantYinpingInput(tok.text, opts.scheme, opts.checkedToneCoda))
                        ) {
                            ToneRequirement.REQUIRE_TONE1
                        } else {
                            ToneRequirement.ANY
                        }
                    }
                }
                val queryToneReqs = searchToneReqs(tokens)

                val exactMatches = wordsForTokens(tokens, queryToneReqs, limit)
                for ((idx, e) in exactMatches.withIndex()) {
                    if (idx < 8 || e.score >= 7800) {
                        appendEntry(e.text, e.simp, e.reading, e.score, e.gloss, e.source, e.domain, e.yinping, e.fwTag, queryToneReqs)
                    }
                }
                for (altSeq in (resolvedSearchSegs.equalCountAlternatives + resolvedSearchSegs.antiGluedAlternatives)) {
                    val altReqs = searchToneReqs(altSeq)
                    for (e in wordsForTokens(altSeq, altReqs, 8)) {
                        if (e.score >= 4200) {
                            appendEntry(e.text, e.simp, e.reading, e.score, e.gloss, e.source, e.domain, e.yinping, e.fwTag, altReqs)
                        }
                    }
                }

                val pyKey = p.letters.joinToString("")
                if (!hasExplicitToneQuery) {
                    val domainClause = mandarinDomainSQLClause()
                    val queryLimit = if (_options.enabledDomains.isEmpty()) 12 else 24
                    val mandarinScored = ArrayList<Pair<String, Int>>()
                    db.query(
                        "SELECT text, score, domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? $domainClause ORDER BY score DESC LIMIT ?",
                        listOf(SQLiteDatabase.Value.Text(pyKey), SQLiteDatabase.Value.IntVal(queryLimit))
                    ) { row ->
                        val adjScore = filterAndScoreMandarinDomain(score = row.int(1), domain = row.optionalString(2))
                            ?: return@query
                        mandarinScored.add(row.string(0) to adjScore)
                    }
                    if (_options.enabledDomains.isNotEmpty()) {
                        mandarinScored.sortByDescending { it.second }
                    }
                    val targetTexts = mandarinScored.take(12).map { it.first to (null as String?) }
                    for ((wuText, note) in targetTexts) {
                        db.query(
                            "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE text = ? ORDER BY reading_weight DESC, score DESC LIMIT 4",
                            listOf(SQLiteDatabase.Value.Text(wuText))
                        ) { row ->
                            val existingGloss = row.optionalString(4)
                            val mergedGloss = if (!existingGloss.isNullOrEmpty()) existingGloss else note
                            appendEntry(
                                text = row.string(0),
                                simp = row.string(1),
                                reading = row.string(2),
                                score = row.int(3),
                                gloss = mergedGloss,
                                source = row.string(5),
                                domain = row.optionalString(6),
                                yinping = row.int(7),
                                fwTag = row.optionalString(8)
                            )
                        }
                    }
                }

                if (out.size < limit && pyKey.length >= 2 &&
                    tokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE } &&
                    tokens.none { isDisallowedInputSyllable(it.text) }
                ) {
                    val minSylCount = max(2, tokens.size + 1)
                    var fuzzyPrefixes: List<String>
                    var canBuildPrefix = true
                    if (opts.scheme == RomanizationScheme.WUGNIU &&
                        opts.checkedToneCoda.effective(RomanizationScheme.WUGNIU) == CheckedToneCoda.Q &&
                        !hasImplicitDevoicedTone
                    ) {
                        fuzzyPrefixes = listOf(tokens.joinToString("") { Wugniu.fuzzySyllable(Wugniu.indexSyllable(it.text)) })
                    } else {
                        fuzzyPrefixes = listOf("")
                        for (tok in tokens) {
                            val dbSyls = inputToDbSyllables[tok.text]
                            if (dbSyls.isNullOrEmpty()) {
                                canBuildPrefix = false
                                break
                            }
                            val fs = dbSyls.mapTo(HashSet()) { Wugniu.fuzzySyllable(it) }
                            val next = ArrayList<String>()
                            for (pfx in fuzzyPrefixes) {
                                for (f in fs) next.add(pfx + f)
                            }
                            fuzzyPrefixes = next.take(16)
                        }
                    }
                    if (canBuildPrefix) {
                        for (fp in fuzzyPrefixes) {
                            db.query(
                                "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE syllable_count >= ? AND fuzzy_key >= ? AND fuzzy_key < ? ORDER BY score DESC LIMIT 80",
                                listOf(
                                    SQLiteDatabase.Value.IntVal(minSylCount),
                                    SQLiteDatabase.Value.Text(fp),
                                    SQLiteDatabase.Value.Text("$fp{")
                                )
                            ) { row ->
                                val text = row.string(0)
                                val reading = row.string(2)
                                val yinping = row.int(7)
                                if (!matchesToneRequirements(queryToneReqs, yinping)) return@query
                                if (hasImplicitDevoicedTone) {
                                    val rdgSyls = reading.split(" ").filter { it.isNotEmpty() }.take(tokens.size).joinToString(" ")
                                    val pfxText = text.toCodePointStrings().take(tokens.size).joinToString("")
                                    if (!matchesTokens(tokens, rdgSyls, pfxText)) return@query
                                } else {
                                    val disp = Wugniu.displayReading(reading, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, text)
                                    if (!disp.replace(" ", "").startsWith(pyKey)) return@query
                                }
                                appendEntry(
                                    text = text,
                                    simp = row.string(1),
                                    reading = reading,
                                    score = row.int(3),
                                    gloss = row.optionalString(4),
                                    source = row.string(5),
                                    domain = row.optionalString(6),
                                    yinping = yinping,
                                    fwTag = row.optionalString(8),
                                    toneFilter = queryToneReqs
                                )
                            }
                        }
                    }
                }
                for (e in exactMatches) {
                    appendEntry(e.text, e.simp, e.reading, e.score, e.gloss, e.source, e.domain, e.yinping, e.fwTag, queryToneReqs)
                }
            }
            return out.take(limit)
        }

        val canonicalQuery = canonicalizeOrthographySearchQuery(trimmed)
        val exactQueryTerms = if (canonicalQuery != trimmed) listOf(trimmed, canonicalQuery) else listOf(trimmed)
        for (qTerm in exactQueryTerms) {
            db.query(
                "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE text = ? OR simp = ? ORDER BY reading_weight DESC, score DESC LIMIT 50",
                listOf(SQLiteDatabase.Value.Text(qTerm), SQLiteDatabase.Value.Text(qTerm))
            ) { row ->
                appendEntry(row.string(0), row.string(1), row.string(2), row.int(3), row.optionalString(4), row.string(5), row.optionalString(6), row.int(7), row.optionalString(8))
            }
        }
        db.query(
            "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE gloss LIKE ? ORDER BY score DESC LIMIT 80",
            listOf(SQLiteDatabase.Value.Text("%$trimmed%"))
        ) { row ->
            appendEntry(row.string(0), row.string(1), row.string(2), row.int(3), row.optionalString(4), row.string(5), row.optionalString(6), row.int(7), row.optionalString(8))
        }
        if (out.size < limit) {
            for (qTerm in exactQueryTerms) {
                db.query(
                    "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE text LIKE ? OR simp LIKE ? ORDER BY score DESC LIMIT 80",
                    listOf(SQLiteDatabase.Value.Text("$qTerm%"), SQLiteDatabase.Value.Text("$qTerm%"))
                ) { row ->
                    appendEntry(row.string(0), row.string(1), row.string(2), row.int(3), row.optionalString(4), row.string(5), row.optionalString(6), row.int(7), row.optionalString(8))
                }
            }
        }
        if (out.size < limit) {
            for (qTerm in exactQueryTerms) {
                db.query(
                    "SELECT text, COALESCE(simp, text), reading, score, gloss, source, domain, yinping, fw_tag FROM entry WHERE text LIKE ? OR simp LIKE ? ORDER BY score DESC LIMIT 80",
                    listOf(SQLiteDatabase.Value.Text("%$qTerm%"), SQLiteDatabase.Value.Text("%$qTerm%"))
                ) { row ->
                    appendEntry(row.string(0), row.string(1), row.string(2), row.int(3), row.optionalString(4), row.string(5), row.optionalString(6), row.int(7), row.optionalString(8))
                }
            }
        }
        return out.take(limit)
    }

    // MARK: - Core Compute

    private fun compute(
        input: String,
        limit: Int,
        touchSamples: Map<Int, KeyTouchSample> = emptyMap()
    ): LookupResult {
        if (_options.isMandarinReverseLookup) {
            return computeMandarinReverseLookup(input, limit, touchSamples)
        }
        if (_options.letterLayout == LetterLayout.T9 || input.any { it in '2'..'9' }) {
            return computeT9(input, limit)
        }
        val p = ParsedInput(input)
        val n = p.letters.size
        if (n <= 0) return LookupResult()
        val opts = _options
        val seg = activeSyllabifier.segment(p.letters, p.forced)
        val resolvedSegs = resolveTokenSegmentations(p)
        val tokens = resolvedSegs.primary
        var activeTokens = tokens
        val activeToneReqs = toneRequirements(tokens, p.tone1Ends)
        val whole = p.letterString(0, n)
        val fullRaw = p.rawString
        var hasFullMatch = tokens.isNotEmpty() &&
            tokens.last().end == n &&
            (tokens.size >= 2 || tokens[0].kind == Syllabifier.Token.Kind.SYLLABLE)
        var hasDisallowedSharp = tokens.any {
            isDisallowedInputSyllable(it.text)
        }
        val pinyinSeg = pinyinSyllabifier.segment(p.letters, p.forced)
        val fullPinyin = opts.allowsMandarinPinyin && p.tone1Ends.isEmpty() && pinyinSeg.trailingPartial.isEmpty()

        var out = ArrayList<Candidate>()
        val seen = HashSet<String>()
        val triggers = ArrayList<String>()
        var primaryLongSentence: List<String>? = null
        var longSentenceVariants = 0
        var pinnedHeadCount = 1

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

        fun makeCandidate(e: Entry, matched: String, kind: CandidateKind = CandidateKind.Lexicon): Candidate {
            val rawGloss = e.gloss?.takeIf { it.isNotEmpty() }
            return Candidate(
                text = if (opts.script == ScriptOutput.SIMPLIFIED) e.simp else e.text,
                traditionalText = e.text,
                reading = Wugniu.displayReading(e.reading, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, e.text),
                canonicalReading = e.reading,
                containsFunctionWord = isGrammaticalFunctionTag(e.fwTag) || functionWordClusterTexts.contains(e.text),
                matchedInput = matched,
                comment = rawGloss,
                kind = kind,
                isUserMemory = e.source == "user"
            )
        }

        fun addPrefixWords(baseTokens: List<Syllabifier.Token>, preferredText: String) {
            if (baseTokens.size <= 2) return
            val baseReqs = toneRequirements(baseTokens, p.tone1Ends)
            val hits = ArrayList<Pair<Entry, String>>()
            for (len in min(4, baseTokens.size - 1) downTo 2) {
                val prefixTokens = baseTokens.subList(0, len)
                val prefixReqs = if (baseReqs.size >= len) baseReqs.subList(0, len) else emptyList()
                val end = prefixTokens.last().end
                val key = prefixTokens.joinToString("") { it.text }
                val matched = p.rawPrefix(end)
                for (entry in wordsForTokens(prefixTokens, prefixReqs, 16, key)) {
                    if (entry.text.codePointLen() in 2..4) {
                        hits.add(entry to matched)
                    }
                }
            }
            if (hits.isEmpty()) {
                val path = sentencePaths(baseTokens, baseReqs).firstOrNull {
                    it.parts.joinToString("") { part -> part.text } == preferredText
                }
                if (path != null) {
                    val prefixParts = ArrayList<Entry>()
                    var usedTokens = 0
                    for (part in path.parts) {
                        prefixParts.add(part)
                        usedTokens += part.reading.split(" ").count { it.isNotEmpty() }
                        val text = prefixParts.joinToString("") { it.text }
                        val cpLen = text.codePointLen()
                        if (cpLen > 4 || usedTokens >= baseTokens.size) break
                        if (cpLen < 2 || usedTokens <= 0) continue
                        val canon = prefixParts.joinToString(" ") { it.reading }
                        val hasFW = prefixParts.any { isGrammaticalFunctionTag(it.fwTag) || functionWordClusterTexts.contains(it.text) }
                        add(
                            Candidate(
                                text = prefixParts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text },
                                traditionalText = text,
                                reading = prefixParts.joinToString(" ") {
                                    Wugniu.displayReading(it.reading, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, it.text)
                                },
                                canonicalReading = canon,
                                containsFunctionWord = hasFW,
                                matchedInput = p.rawPrefix(baseTokens[usedTokens - 1].end)
                            )
                        )
                    }
                }
            }
            for (preferred in listOf(true, false)) {
                for ((entry, matched) in hits) {
                    if (preferredText.startsWith(entry.text) == preferred) {
                        add(makeCandidate(entry, matched))
                    }
                }
            }
        }

        val isAllInitials = tokens.size >= 2 && tokens.all { it.kind == Syllabifier.Token.Kind.INITIAL }
        val hasSharpTouch = touchSamples.values.any { it.penalty1 <= 1550 }

        val coinedEntries = if (hasDisallowedSharp) emptyList() else matchingCoinedEntriesLocked(tokens, activeToneReqs)
        val exactLimit = if (tokens.size == 1) max(limit, 256) else 16
        val exactTokens = if (hasDisallowedSharp) {
            emptyList()
        } else {
            wordsForTokens(tokens, activeToneReqs, exactLimit, whole, allowSelectionBoost = true)
        }
        var hasExactWuWord = coinedEntries.isNotEmpty() || exactTokens.isNotEmpty()
        val literalExactTopScore = max(
            coinedEntries.firstOrNull()?.score ?: 0,
            exactTokens.firstOrNull()?.score ?: 0
        )

        val secondaryEqualCoined = ArrayList<Entry>()
        val secondaryEqualExact = ArrayList<Entry>()
        val secondaryEqualSentenceCandidates = ArrayList<Candidate>()
        for (altSeq in resolvedSegs.equalCountAlternatives) {
            val altReqs = toneRequirements(altSeq, p.tone1Ends)
            secondaryEqualCoined.addAll(matchingCoinedEntriesLocked(altSeq, altReqs))
            val altWords = wordsForTokens(altSeq, altReqs, 12, whole, allowSelectionBoost = true)
            if (altWords.isNotEmpty()) hasExactWuWord = true
            secondaryEqualExact.addAll(altWords)
            if (altSeq.size >= 2) {
                val altPaths = sentencePaths(altSeq, altReqs)
                for (path in altPaths.take(1)) {
                    if (path.parts.size >= 2 || altSeq.any { it.kind != Syllabifier.Token.Kind.SYLLABLE }) {
                        val trad = path.parts.joinToString("") { it.text }
                        val dispText = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                        val rdg = path.parts.joinToString(" ") { it.reading }
                        val hasFW = path.parts.any { isGrammaticalFunctionTag(it.fwTag) || functionWordClusterTexts.contains(it.text) }
                        secondaryEqualSentenceCandidates.add(
                            Candidate(
                                text = dispText,
                                traditionalText = trad,
                                reading = Wugniu.displayReading(rdg, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, trad),
                                canonicalReading = rdg,
                                containsFunctionWord = hasFW,
                                matchedInput = fullRaw
                            )
                        )
                    }
                }
            }
        }
        if (secondaryEqualExact.size > 1) {
            secondaryEqualExact.sortByDescending { it.score }
        }

        val secondaryAntiGluedEntries = ArrayList<Entry>()
        val secondaryAntiGluedSentences = ArrayList<Candidate>()
        val baseRefBounds = (resolvedSegs.displacedBaseTokens ?: tokens).mapTo(HashSet()) { it.end }
        for (altSeq in resolvedSegs.antiGluedAlternatives) {
            val altReqs = toneRequirements(altSeq, p.tone1Ends)
            val altCoined = matchingCoinedEntriesLocked(altSeq, altReqs)
            val altWords = wordsForTokens(altSeq, altReqs, 6, whole, allowSelectionBoost = true).filter { e ->
                e.text.codePointLen() == altSeq.size &&
                    e.score >= 4_200 &&
                    !(tokens.size == 1 && e.text.toCodePointStrings().lastOrNull()?.let { modalExclamationSuffixes.contains(it) } == true)
            }
            if (altCoined.isNotEmpty() || altWords.isNotEmpty()) {
                hasExactWuWord = true
                secondaryAntiGluedEntries.addAll(altCoined)
                secondaryAntiGluedEntries.addAll(altWords)
            } else if (altSeq.size >= 3) {
                val extraBounds = altSeq.map { it.end }.filter { !baseRefBounds.contains(it) }
                val altPaths = sentencePaths(altSeq, altReqs)
                val bridged = altPaths.firstOrNull { sentencePathBridgesExtraBoundaries(it, altSeq, extraBounds) }
                if (bridged != null) {
                    val trad = bridged.parts.joinToString("") { it.text }
                    val dispText = bridged.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                    val rdg = bridged.parts.joinToString(" ") { it.reading }
                    val hasFW = bridged.parts.any { isGrammaticalFunctionTag(it.fwTag) || functionWordClusterTexts.contains(it.text) }
                    secondaryAntiGluedSentences.add(
                        Candidate(
                            text = dispText,
                            traditionalText = trad,
                            reading = Wugniu.displayReading(rdg, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, trad),
                            canonicalReading = rdg,
                            containsFunctionWord = hasFW,
                            matchedInput = fullRaw
                        )
                    )
                }
            }
        }
        if (secondaryAntiGluedEntries.size > 1) {
            secondaryAntiGluedEntries.sortByDescending { it.score }
        }

        val displacedBaseEntries: List<Entry> = resolvedSegs.displacedBaseTokens?.let { baseSeq ->
            if (baseSeq.none { isDisallowedInputSyllable(it.text) }) {
                wordsForTokens(
                    tokens = baseSeq,
                    toneReqs = toneRequirements(baseSeq, p.tone1Ends),
                    limit = if (baseSeq.size == 1) max(limit, 256) else 16,
                    fullInputKey = whole,
                    allowSelectionBoost = true
                )
            } else {
                emptyList()
            }
        } ?: emptyList()

        val literalPaths = if (!hasDisallowedSharp && tokens.size >= 2) {
            sentencePaths(tokens, activeToneReqs)
        } else {
            emptyList()
        }
        val wholeSelectionBoosts = if (whole.isEmpty()) emptyMap() else memory.selectionPreferenceBoosts(whole)
        fun selectionBoostForSentence(traditional: String, canonicalReading: String): Int {
            if (wholeSelectionBoosts.isEmpty()) return 0
            val target = selectionPreferenceTargetLocked(traditional, canonicalReading, null) ?: return 0
            return wholeSelectionBoosts[target] ?: 0
        }
        data class ScoredSentenceItem(
            val candidate: Candidate,
            val score: Int,
            val selBoost: Int
        )
        val scoredSentences: List<ScoredSentenceItem> = if (tokens.size < 2) {
            emptyList()
        } else {
            val finals = literalPaths.filter {
                it.parts.size >= 2 || tokens.any { tok -> tok.kind != Syllabifier.Token.Kind.SYLLABLE }
            }
            val items = finals.map { path ->
                val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                val trad = path.parts.joinToString("") { it.text }
                val reading = path.parts.joinToString(" ") { it.reading }
                val hasFW = path.parts.any { isGrammaticalFunctionTag(it.fwTag) || functionWordClusterTexts.contains(it.text) }
                val sb = selectionBoostForSentence(trad, reading)
                ScoredSentenceItem(
                    candidate = Candidate(
                        text = text,
                        traditionalText = trad,
                        reading = Wugniu.displayReading(reading, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, trad),
                        canonicalReading = reading,
                        containsFunctionWord = hasFW,
                        matchedInput = fullRaw
                    ),
                    score = path.score + sb,
                    selBoost = sb
                )
            }
            if (items.any { it.selBoost != 0 }) items.sortedByDescending { it.score } else items
        }
        val sentenceCandidates: List<Candidate> = scoredSentences.map { it.candidate }

        val mandarinCandidates = ArrayList<Candidate>()
        val mandarinTriggers = ArrayList<String>()
        var exactMandarinCount = 0
        var topMandarinPathScore = Int.MIN_VALUE / 4
        if (fullPinyin) {
            val domainClause = mandarinDomainSQLClause()
            val queryLimit = if (_options.enabledDomains.isEmpty()) 6 else 16
            val exactRows = ArrayList<MandarinPart>()
            db.query(
                "SELECT text, COALESCE(simp, text), pinyin, score, domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? $domainClause ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(whole), SQLiteDatabase.Value.IntVal(queryLimit))
            ) { row ->
                val sc = filterAndScoreMandarinDomain(score = row.int(3), domain = row.optionalString(4))
                    ?: return@query
                exactRows.add(MandarinPart(row.string(0), row.string(1), row.string(2), sc))
            }
            if (_options.enabledDomains.isNotEmpty()) {
                exactRows.sortByDescending { it.score }
            }
            for (item in exactRows.take(6)) {
                exactMandarinCount += 1
                if (exactMandarinCount == 1) {
                    val sylCount = max(1, pinyinSeg.syllables.size)
                    topMandarinPathScore = item.score - segmentPenalty + 5_500 * max(0, sylCount - 1)
                }
                val text = if (opts.script == ScriptOutput.SIMPLIFIED) item.simp else item.text
                mandarinCandidates.add(
                    Candidate(text = text, traditionalText = item.text, reading = item.pinyin, matchedInput = fullRaw, kind = CandidateKind.Mandarin)
                )
                if (mandarinTriggers.size < 3) mandarinTriggers.add(item.text)
            }
            if (exactMandarinCount == 0 && pinyinSeg.syllables.size in 2..8) {
                for (ms in bestMandarinSentences(pinyinSeg.syllables)) {
                    if (ms.score > topMandarinPathScore) topMandarinPathScore = ms.score
                    mandarinCandidates.add(
                        Candidate(text = ms.text, traditionalText = ms.traditional, reading = ms.pinyin, matchedInput = fullRaw, kind = CandidateKind.Mandarin)
                    )
                    if (mandarinTriggers.size < 3) mandarinTriggers.add(ms.traditional)
                }
            }
        }

        val isLiteralWuClearlyBroken: Boolean = run {
            if (coinedEntries.isNotEmpty() || literalExactTopScore != 0 || isAllInitials) return@run false
            if (hasDisallowedSharp) return@run true
            val hasBrokenNonSyllable = tokens.any { it.kind != Syllabifier.Token.Kind.SYLLABLE }
            if (opts.scheme == RomanizationScheme.QIAN_NAIRONG) {
                val hasDeadPartial = tokens.any { it.kind == Syllabifier.Token.Kind.PARTIAL }
                return@run hasDeadPartial || (fullPinyin && hasBrokenNonSyllable && tokens.size >= pinyinSeg.syllables.size + 2)
            }
            if (hasBrokenNonSyllable) return@run true
            if (!fullPinyin || tokens.size < pinyinSeg.syllables.size + 2) return@run false
            val topWuPath = literalPaths.firstOrNull()
            if (topWuPath != null && topWuPath.parts.any { it.reading.contains(' ') && it.score >= 2_000 }) {
                return@run false
            }
            true
        }

        val exactMandarinTopScore = if (exactMandarinCount > 0 && mandarinCandidates.isNotEmpty()) {
            topMandarinPathScore + segmentPenalty - 5_500 * max(0, pinyinSeg.syllables.size - 1)
        } else {
            0
        }
        val allWuComplete = tokens.isNotEmpty() && tokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        val effectiveWuExactScore = if (allWuComplete) literalExactTopScore else 0
        val englishOutcome = evaluateEnglishGateLocked(
            parsed = p,
            wuTokens = tokens,
            mandarinTokens = pinyinSeg.tokens,
            coinedCount = coinedEntries.size,
            exactWuCount = if (allWuComplete) exactTokens.size else 0,
            exactWuTopScore = effectiveWuExactScore,
            exactMandarinCount = exactMandarinCount,
            exactMandarinTopScore = exactMandarinTopScore,
            hasSharpTouch = hasSharpTouch
        )
        val shouldPromoteEnglish = englishOutcome?.second == true

        val hasSplitDiphthongExactMandarin = exactMandarinCount > 0 &&
            touchSamples.isEmpty() &&
            literalExactTopScore == 0 &&
            fullPinyin &&
            tokens.size > pinyinSeg.syllables.size &&
            tokens.withIndex().any { it.index > 0 && diphthongSplitVowels.contains(it.value.text) }

        val shouldBlockFuzzyForEnglishPrefix = !shouldPromoteEnglish &&
            englishOutcome == null &&
            touchSamples.isEmpty() &&
            hasUnambiguousEnglishPrefixLocked(
                parsed = p,
                wuTokens = tokens,
                mandarinTokens = pinyinSeg.tokens,
                literalExactTopScore = effectiveWuExactScore,
                hasSharpTouch = hasSharpTouch
            )

        val latticeOutcome: FuzzyLatticeOutcome? = if (!shouldPromoteEnglish &&
            !shouldBlockFuzzyForEnglishPrefix &&
            n in 2..24 &&
            !(exactMandarinCount > 0 && !hasSharpTouch && literalExactTopScore == 0 && (isLiteralWuClearlyBroken || hasSplitDiphthongExactMandarin))
        ) {
            evaluateFuzzyLattice(
                parsed = p,
                literalTokens = tokens,
                literalExactTopScore = literalExactTopScore,
                hasDisallowedSharp = hasDisallowedSharp,
                touchSamples = touchSamples,
                makeCandidate = { e, matched -> makeCandidate(e, matched) }
            )
        } else {
            null
        }

        val literalWuBestScore = literalPaths.firstOrNull()?.score ?: -45_000
        val shouldPromoteMandarin: Boolean = run {
            if (shouldPromoteEnglish ||
                !fullPinyin ||
                mandarinCandidates.isEmpty() ||
                latticeOutcome != null ||
                !isLiteralWuClearlyBroken ||
                (pinyinSeg.syllables.size < 2 && !hasDisallowedSharp)
            ) {
                return@run false
            }
            if (exactMandarinCount > 0) return@run true
            val hasBareMandarinVowel = pinyinSeg.syllables.drop(1).any { mandarinBareSplitSyllables.contains(it) }
            !hasBareMandarinVowel && topMandarinPathScore > literalWuBestScore + 8_000
        }

        if (shouldPromoteEnglish) {
            add(englishOutcome!!.first)
            for (prefCand in promotedEnglishContinuationCandidatesLocked(whole, fullRaw, limit = 2)) {
                add(prefCand)
            }
            pinnedHeadCount = out.size
        }

        if (latticeOutcome != null && latticeOutcome.promotesToPrimary) {
            activeTokens = latticeOutcome.primaryTokens
            hasFullMatch = true
            hasDisallowedSharp = false
            if (latticeOutcome.hasExactWord) hasExactWuWord = true

            val literalFirstWu = coinedEntries.firstOrNull()?.let { makeCandidate(it, fullRaw) }
                ?: exactTokens.firstOrNull()?.let { makeCandidate(it, fullRaw) }
                ?: sentenceCandidates.firstOrNull()
            add(latticeOutcome.primaryCandidate)
            val second = latticeOutcome.secondaryDistinctCandidate
            if (second != null) {
                add(second)
                if (literalFirstWu != null) add(literalFirstWu)
            } else if (literalFirstWu != null) {
                add(literalFirstWu)
            }
            pinnedHeadCount = if (activeTokens.size >= 3) 1 else min(3, out.size)
            for (extra in latticeOutcome.additionalCandidates) add(extra)
            triggers.clear()
            triggers.add(latticeOutcome.primaryCandidate.traditionalText)
        }

        if (shouldPromoteMandarin) {
            if (p.tone1Ends.isEmpty() && pinyinSeg.tokens.isNotEmpty()) {
                activeTokens = pinyinSeg.tokens
            }
            for (mc in mandarinCandidates) add(mc)
            pinnedHeadCount = max(pinnedHeadCount, min(mandarinCandidates.size, out.size))
        }

        if (!hasDisallowedSharp) {
            val latticePromoted = latticeOutcome?.promotesToPrimary == true
            for (coinedEntry in coinedEntries) {
                add(makeCandidate(coinedEntry, fullRaw), trigger = hasFullMatch && !latticePromoted)
            }
            for (coinedEntry in secondaryEqualCoined) {
                add(makeCandidate(coinedEntry, fullRaw), trigger = hasFullMatch && !latticePromoted)
            }

            if (exactTokens.isEmpty()) {
                for ((i, sc) in sentenceCandidates.withIndex()) {
                    add(
                        sc,
                        trigger = hasFullMatch && !shouldPromoteMandarin && !latticePromoted &&
                            (i == 0 || (i < 5 && canSentenceCandidateTriggerSuggestion(sc.traditionalText)))
                    )
                    if (i == 0) addPrefixWords(tokens, sc.traditionalText)
                    if (i == 0 && secondaryEqualExact.isNotEmpty()) {
                        for (e in secondaryEqualExact.take(8)) {
                            add(makeCandidate(e, fullRaw), trigger = hasFullMatch && !latticePromoted)
                        }
                    }
                }
                if (sentenceCandidates.isEmpty()) {
                    for (e in secondaryEqualExact.take(8)) {
                        add(makeCandidate(e, fullRaw), trigger = hasFullMatch && !latticePromoted)
                    }
                }
                for (sc in secondaryEqualSentenceCandidates) {
                    add(sc)
                }
            } else {
                val exactCap = if (tokens.size == 1) exactTokens.size else 12
                val primaryHead = exactTokens[0]
                val headSelBoost = if (wholeSelectionBoosts.isNotEmpty()) {
                    selectionPreferenceTargetLocked(primaryHead.text, primaryHead.reading, primaryHead.fwTag)?.let {
                        wholeSelectionBoosts[it] ?: 0
                    } ?: 0
                } else {
                    0
                }
                val isCuratedOrNormalizedPhrase = curatedLexiconSources.contains(primaryHead.source) ||
                    primaryHead.source.startsWith("wuphin") ||
                    primaryHead.fwTag != null
                val unverifiedPenalty = if (!isCuratedOrNormalizedPhrase && (primaryHead.score - headSelBoost) < 6_200) 1_600 else 0
                val exactComparable = primaryHead.score - segmentPenalty + 5_500 * max(0, tokens.size - 1) - unverifiedPenalty
                val topSent = scoredSentences.firstOrNull()
                val sentenceBeatsExact = topSent != null && (
                    (!isCuratedOrNormalizedPhrase && topSent.score > exactComparable) ||
                        (topSent.selBoost > headSelBoost && topSent.selBoost >= 2_250 && (primaryHead.score - headSelBoost) < 9_500) ||
                        (topSent.selBoost >= 3_700 && headSelBoost == 0)
                    )

                if (sentenceBeatsExact && sentenceCandidates.isNotEmpty()) {
                    val topSC = sentenceCandidates[0]
                    add(topSC, trigger = hasFullMatch && !latticePromoted && canSentenceCandidateTriggerSuggestion(topSC.traditionalText))
                    addPrefixWords(tokens, topSC.traditionalText)
                    add(makeCandidate(primaryHead, fullRaw), trigger = hasFullMatch && !latticePromoted)
                } else {
                    add(makeCandidate(primaryHead, fullRaw), trigger = hasFullMatch && !latticePromoted)
                    addPrefixWords(tokens, primaryHead.text)
                }

                if (secondaryEqualExact.isEmpty()) {
                    for ((idx, e) in exactTokens.drop(1).take(max(0, exactCap - 1)).withIndex()) {
                        add(makeCandidate(e, fullRaw), trigger = hasFullMatch && !latticePromoted && idx < 2)
                    }
                } else {
                    val mergedTail = (exactTokens.drop(1).take(max(0, exactCap - 1)) + secondaryEqualExact.take(8))
                        .sortedByDescending { it.score }
                    for ((idx, e) in mergedTail.take(14).withIndex()) {
                        add(makeCandidate(e, fullRaw), trigger = hasFullMatch && !latticePromoted && idx < 3)
                    }
                }
                for ((i, sc) in sentenceCandidates.withIndex()) {
                    add(sc, trigger = hasFullMatch && !latticePromoted && i < 5 && canSentenceCandidateTriggerSuggestion(sc.traditionalText))
                }
                for (sc in secondaryEqualSentenceCandidates.take(1)) {
                    add(sc)
                }
            }

            if (secondaryAntiGluedEntries.isNotEmpty() || secondaryAntiGluedSentences.isNotEmpty()) {
                val antiGluedCands = ArrayList<Candidate>()
                val antiGluedSeen = HashSet(seen)
                for (e in secondaryAntiGluedEntries.take(3)) {
                    val disp = if (opts.script == ScriptOutput.SIMPLIFIED) e.simp else e.text
                    if (antiGluedSeen.add(disp)) {
                        antiGluedCands.add(makeCandidate(e, fullRaw))
                    }
                }
                if (antiGluedCands.isEmpty()) {
                    for (sc in secondaryAntiGluedSentences.take(2)) {
                        if (antiGluedSeen.add(sc.text)) {
                            antiGluedCands.add(sc)
                        }
                    }
                }
                if (antiGluedCands.isNotEmpty()) {
                    if (tokens.size == 1 && !latticePromoted && !shouldPromoteMandarin) {
                        val topAntiScore = secondaryAntiGluedEntries.firstOrNull()?.score ?: 0
                        val insertIdx = if (topAntiScore >= 6_000) min(1, out.size) else min(2, out.size)
                        out.addAll(insertIdx, antiGluedCands)
                        for (c in antiGluedCands) {
                            seen.add(c.text)
                            if (triggers.size < 3) triggers.add(c.traditionalText)
                        }
                        pinnedHeadCount = max(pinnedHeadCount, min(insertIdx + antiGluedCands.size, out.size))
                    } else {
                        for (c in antiGluedCands) {
                            add(c, trigger = hasFullMatch && !latticePromoted && triggers.size < 3)
                        }
                    }
                }
            }

            for (e in displacedBaseEntries) {
                add(makeCandidate(e, fullRaw))
            }

            if (opts.scheme == RomanizationScheme.WUGNIU && n in 2..6 && seg.syllables.size < n && p.tone1Ends.isEmpty()) {
                val zMeansZh = !opts.distinguishesTsiedoe && !opts.usesAffricateShorthand
                val acronymToneReqs = if (opts.usesStrictToneInput) {
                    List(n) { ToneRequirement.REQUIRE_NON_TONE1 }
                } else {
                    emptyList()
                }
                val rawAcronyms = wordsByColumn(whole, "initials", 8).filter { e ->
                    e.text.codePointLen() == n &&
                        !(zMeansZh && e.reading.split(" ").any { it.startsWith("zi") }) &&
                        matchesToneRequirements(acronymToneReqs, e.yinping)
                }
                val acronymHits = applyMemoryAndContext(rawAcronyms, whole, allowSelectionBoost = true)
                for ((i, e) in acronymHits.withIndex()) {
                    add(makeCandidate(e, fullRaw), trigger = i == 0 && !shouldPromoteMandarin && !latticePromoted)
                }
            }
        }

        if (latticeOutcome != null && !latticeOutcome.promotesToPrimary) {
            val fullTexts = out.filter { it.matchedInput == fullRaw }.mapTo(HashSet()) { it.text }
            val fresh = latticeOutcome.additionalCandidates.filter { it.matchedInput == fullRaw && !fullTexts.contains(it.text) }
            if (fresh.isNotEmpty()) {
                val freshTexts = fresh.mapTo(HashSet()) { it.text }
                if (out.size > 1) {
                    val head = out[0]
                    val tail = out.drop(1).filter { !freshTexts.contains(it.text) }
                    out = ArrayList<Candidate>(1 + tail.size + fresh.size).apply {
                        this.add(head)
                        this.addAll(tail)
                    }
                }
                val fullMatchCount = out.takeWhile { it.matchedInput == fullRaw && !it.isEmoji }.size
                val insertAt = if (literalExactTopScore >= 1600 && !latticeOutcome.usedTouchSample) {
                    min(max(1, min(fullMatchCount, 2)), out.size)
                } else {
                    min(1, out.size)
                }
                out.addAll(insertAt, fresh)
                for (c in fresh) seen.add(c.text)
                pinnedHeadCount = max(pinnedHeadCount, min(insertAt + fresh.size, out.size))
            }
        }

        if (!shouldPromoteMandarin) {
            for (mc in mandarinCandidates) add(mc)
        }
        if (!shouldPromoteEnglish && englishOutcome != null && seen.add(englishOutcome.first.text)) {
            val insertIdx = min(out.size, 5)
            out.add(insertIdx, englishOutcome.first)
            pinnedHeadCount = max(pinnedHeadCount, min(insertIdx + 1, out.size))
        }
        if (!shouldPromoteEnglish && englishOutcome == null) {
            pinnedHeadCount = appendMixedEnglishPrefixesLocked(
                parsed = p,
                wuTokens = tokens,
                mandarinTokens = pinyinSeg.tokens,
                coinedCount = coinedEntries.size,
                exactWuTopScore = effectiveWuExactScore,
                exactMandarinTopScore = if (exactMandarinCount > 0) 6_500 else 0,
                hasSharpTouch = hasSharpTouch,
                out = out,
                seen = seen,
                pinnedHeadCount = pinnedHeadCount
            )
        }

        val prefixTokenSequences = ArrayList<List<Syllabifier.Token>>()
        prefixTokenSequences.add(tokens)
        for (altSeq in resolvedSegs.equalCountAlternatives) {
            if (!prefixTokenSequences.contains(altSeq)) prefixTokenSequences.add(altSeq)
        }
        resolvedSegs.displacedBaseTokens?.let { baseSeq ->
            if (baseSeq.size >= 2 && !prefixTokenSequences.contains(baseSeq)) {
                prefixTokenSequences.add(baseSeq)
            }
        }
        val validPrefixSeqs = prefixTokenSequences.filter { it.size >= 2 }
        val maxSeqLen = validPrefixSeqs.maxOfOrNull { it.size } ?: 0
        if (maxSeqLen >= 2) {
            val seenPrefixKeys = HashSet<String>()
            for (len in (maxSeqLen - 1) downTo 1) {
                if (len == 1 && validPrefixSeqs.size >= 2) {
                    val fetchedBySeq = ArrayList<Pair<String, List<Entry>>>()
                    for (tokenSeq in validPrefixSeqs) {
                        val prefixTokens = listOf(tokenSeq[0])
                        val endLetterIdx = prefixTokens[0].end
                        val prefixKey = prefixTokens[0].text
                        if (endLetterIdx >= n || !seenPrefixKeys.add("1:$endLetterIdx:$prefixKey")) continue
                        if (isDisallowedInputSyllable(prefixKey)) continue
                        val matched = p.rawPrefix(endLetterIdx)
                        val prefixToneReqs = toneRequirements(prefixTokens, p.tone1Ends)
                        val list = wordsForTokens(prefixTokens, prefixToneReqs, 256, prefixKey)
                        if (list.isNotEmpty()) {
                            fetchedBySeq.add(matched to list)
                        }
                    }
                    val headPreviewCount = 4
                    for ((matched, entries) in fetchedBySeq) {
                        for (e in entries.take(headPreviewCount)) {
                            add(makeCandidate(e, matched))
                        }
                    }
                    for ((matched, entries) in fetchedBySeq) {
                        for (e in entries.drop(headPreviewCount)) {
                            add(makeCandidate(e, matched))
                        }
                    }
                } else {
                    for (tokenSeq in validPrefixSeqs) {
                        if (len >= tokenSeq.size) continue
                        val prefixTokens = tokenSeq.subList(0, len)
                        val endLetterIdx = prefixTokens.last().end
                        if (endLetterIdx >= n) continue
                        if (prefixTokens.any { isDisallowedInputSyllable(it.text) }) continue
                        val prefixKey = prefixTokens.joinToString("") { it.text }
                        if (!seenPrefixKeys.add("$len:$endLetterIdx:$prefixKey")) continue
                        val matched = p.rawPrefix(endLetterIdx)
                        val prefixLimit = if (len == 1) 256 else 16
                        val prefixToneReqs = toneRequirements(prefixTokens, p.tone1Ends)
                        for (e in wordsForTokens(prefixTokens, prefixToneReqs, prefixLimit, prefixKey)) {
                            add(makeCandidate(e, matched))
                        }
                    }
                }
            }
        }

        if (activeTokens.size >= 3 && out.firstOrNull()?.matchedInput == fullRaw && out.size > pinnedHeadCount) {
            val head = out.subList(0, pinnedHeadCount).toList()
            val tail = out.subList(pinnedHeadCount, out.size).withIndex().sortedWith { lhs, rhs ->
                val lhsFull = lhs.value.matchedInput == fullRaw || lhs.value.isEmoji
                val rhsFull = rhs.value.matchedInput == fullRaw || rhs.value.isEmoji
                if (lhsFull != rhsFull) {
                    return@sortedWith if (lhsFull) -1 else 1
                }
                if (!lhsFull) {
                    val lenA = lhs.value.text.codePointLen()
                    val lenB = rhs.value.text.codePointLen()
                    if (lenA != lenB) return@sortedWith lenB.compareTo(lenA)
                }
                lhs.index.compareTo(rhs.index)
            }.map { it.value }
            out = ArrayList<Candidate>(head.size + tail.size).apply {
                addAll(head)
                addAll(tail)
            }
        }

        val primaryIsEnglish = shouldPromoteEnglish || out.firstOrNull()?.kind == CandidateKind.English
        val resolvedPreedit = if (primaryIsEnglish) {
            whole
        } else {
            formatPreedit(activeTokens, p, seg, opts.scheme)
        }
        return LookupResult(
            candidates = out.take(limit),
            preedit = resolvedPreedit
        )
    }

    // MARK: - Budgeted Fuzzy Syllable Lattice Decoder

    private fun evaluateFuzzyLattice(
        parsed: ParsedInput,
        literalTokens: List<Syllabifier.Token>,
        literalExactTopScore: Int,
        hasDisallowedSharp: Boolean,
        touchSamples: Map<Int, KeyTouchSample>,
        makeCandidate: (Entry, String) -> Candidate
    ): FuzzyLatticeOutcome? {
        val n = parsed.letters.size
        val opts = _options
        val fullRaw = parsed.rawString
        val isAllInitials = literalTokens.size >= 2 && literalTokens.all { it.kind == Syllabifier.Token.Kind.INITIAL }

        fun isIntentionalSharpSplit(idx: Int): Boolean {
            if (opts.distinguishesTsiedoe || touchSamples.isNotEmpty() || idx + 1 >= literalTokens.size) return false
            val combined = literalTokens[idx].text + literalTokens[idx + 1].text
            return Wugniu.isSharpSyllable(combined, opts.scheme)
        }

        val hasShatteredToken = !isAllInitials && literalTokens.withIndex().any { (idx, tok) ->
            if (tok.kind == Syllabifier.Token.Kind.SYLLABLE) return@any false
            if (isIntentionalSharpSplit(idx)) return@any false
            idx < literalTokens.size - 1 || !activeSyllabifier.prefixes.contains(tok.text)
        }
        val hasBareSplitAnomaly = !isAllInitials &&
            literalExactTopScore == 0 &&
            n >= 3 &&
            literalTokens.size >= 2 &&
            literalTokens.withIndex().any { (idx, tok) ->
                idx > 0 && tok.kind == Syllabifier.Token.Kind.SYLLABLE && diphthongSplitVowels.contains(tok.text)
            }
        val literalHasAnomaly = hasShatteredToken || hasBareSplitAnomaly
        val hasSharpTouch = touchSamples.values.any { it.penalty1 <= 1550 }

        if (!opts.distinguishesTsiedoe && touchSamples.isEmpty() &&
            literalTokens.indices.any { isIntentionalSharpSplit(it) }
        ) {
            return null
        }

        if (!literalHasAnomaly) {
            if (literalTokens.size == 1 && touchSamples.isEmpty()) return null
            if (isAllInitials && touchSamples.isEmpty()) return null
            if (hasDisallowedSharp && touchSamples.isEmpty()) return null
            if (literalExactTopScore >= 2800 && !hasSharpTouch) return null
            val litToneReqs = toneRequirements(literalTokens, parsed.tone1Ends)
            if (touchSamples.isEmpty() && literalTokens.size >= 3) {
                val topLitPath = sentencePaths(literalTokens, litToneReqs).firstOrNull()
                val lastPart = topLitPath?.parts?.lastOrNull()
                if (lastPart != null && lastPart.score >= 2500 && lastPart.reading.contains(' ')) {
                    return null
                }
            }
        } else if (hasDisallowedSharp && touchSamples.isEmpty()) {
            return null
        }

        val wholeLower = parsed.letterString(0, n)
        if (touchSamples.isEmpty()) {
            if (!opts.usesAffricateShorthand && wholeLower.startsWith("tz")) return null
            if (opts.usesAffricateShorthand && (wholeLower.startsWith("tsh") || wholeLower.startsWith("zhi"))) return null
        }

        val staticTable = KeyboardNeighborMap.table(opts.letterLayout)
        val enableStaticAt = BooleanArray(n)
        if (literalHasAnomaly) {
            for ((idx, tok) in literalTokens.withIndex()) {
                val isAnomTok = (tok.kind != Syllabifier.Token.Kind.SYLLABLE && idx < literalTokens.size - 1 && !isIntentionalSharpSplit(idx)) ||
                    (tok.kind == Syllabifier.Token.Kind.PARTIAL && !activeSyllabifier.prefixes.contains(tok.text)) ||
                    (idx > 0 && tok.kind == Syllabifier.Token.Kind.SYLLABLE && diphthongSplitVowels.contains(tok.text))
                if (isAnomTok) {
                    val prevStart = if (idx > 0) literalTokens[idx - 1].start else tok.start
                    val lo = max(0, if (diphthongSplitVowels.contains(tok.text)) prevStart else tok.start - 1)
                    val hi = min(n - 1, tok.end + 1)
                    if (lo <= hi) {
                        for (pos in lo..hi) enableStaticAt[pos] = true
                    }
                }
            }
        } else if (literalTokens.size >= 2) {
            val tailStart = literalTokens[max(0, literalTokens.size - 2)].start
            for (pos in tailStart until n) enableStaticAt[pos] = true
        }

        val allowedAltsAt = ArrayList<List<Syllabifier.AltSpec>>(n)
        for (pos in 0 until n) {
            val mapByChar = HashMap<Int, Pair<Int, Boolean>>()
            touchSamples[pos]?.let { sample ->
                sample.alt1?.let { a1 ->
                    val ci = Syllabifier.charIndex(a1)
                    if (ci >= 0) mapByChar[ci] = sample.penalty1.toInt() to true
                }
                sample.alt2?.let { a2 ->
                    val ci = Syllabifier.charIndex(a2)
                    if (ci >= 0 && !mapByChar.containsKey(ci)) {
                        mapByChar[ci] = sample.penalty2.toInt() to true
                    }
                }
            }
            if (enableStaticAt[pos]) {
                val origIdx = Syllabifier.charIndex(parsed.letters[pos])
                if (origIdx >= 0) {
                    for (nb in staticTable[origIdx]) {
                        if (pos > 0 && parsed.letters[pos - 1] == 't') {
                            if (!opts.usesAffricateShorthand && parsed.letters[pos] == 'z' && nb.character == 's') continue
                            if (opts.usesAffricateShorthand && parsed.letters[pos] == 's' && nb.character == 'z') continue
                        }
                        val cur = mapByChar[nb.charIndex]
                        if (cur != null) {
                            if (nb.penalty < cur.first) mapByChar[nb.charIndex] = nb.penalty to cur.second
                        } else {
                            mapByChar[nb.charIndex] = nb.penalty to false
                        }
                    }
                }
            }
            if (mapByChar.isEmpty()) {
                allowedAltsAt.add(emptyList())
            } else {
                allowedAltsAt.add(
                    mapByChar.map { Syllabifier.AltSpec(it.key, it.value.first, it.value.second) }
                        .sortedWith { a, b ->
                            when {
                                a.penalty != b.penalty -> a.penalty.compareTo(b.penalty)
                                a.fromTouch != b.fromTouch -> if (a.fromTouch) -1 else 1
                                else -> a.charIdx.compareTo(b.charIdx)
                            }
                        }
                )
            }
        }

        if (allowedAltsAt.all { it.isEmpty() } && !literalHasAnomaly) return null

        val edgeGraph = activeSyllabifier.fuzzyEdges(
            letters = parsed.letters,
            forced = parsed.forced,
            allowedAltsAt = allowedAltsAt,
            allowTransposition = literalHasAnomaly
        )

        data class LatticeBeamState(
            val tokens: List<Syllabifier.Token>,
            val editCount: Int,
            val touchEditCount: Int,
            val editPenalty: Int,
            val usedTouch: Boolean,
            val editedMask: Int,
            val rankCost: Int
        )
        val beamComparator = Comparator<LatticeBeamState> { lhs, rhs ->
            when {
                lhs.rankCost != rhs.rankCost -> lhs.rankCost.compareTo(rhs.rankCost)
                lhs.touchEditCount != rhs.touchEditCount -> rhs.touchEditCount.compareTo(lhs.touchEditCount)
                else -> lhs.editCount.compareTo(rhs.editCount)
            }
        }

        val beamWidth = 8
        val maxTotalEdits = 2
        val dp = Array(n + 1) { ArrayList<LatticeBeamState>() }
        dp[0].add(LatticeBeamState(emptyList(), 0, 0, 0, false, 0, 0))

        for (i in 0 until n) {
            val states = dp[i]
            if (states.isEmpty()) continue
            val targets = HashSet<Int>()
            for (edge in edgeGraph[i]) {
                if (isDisallowedInputSyllable(edge.text)) {
                    continue
                }
                if (edge.editCount > 0 &&
                    (Wugniu.isStandaloneSonorantYinping(edge.text, opts.scheme) ||
                        Wugniu.isNonStandaloneSonorantDevoiced(edge.text, opts.scheme))
                ) {
                    continue
                }
                val stepStructCost = when {
                    edge.kind == Syllabifier.Token.Kind.INITIAL -> 7_500
                    Wugniu.isStandaloneSonorantYinping(edge.text, opts.scheme) -> 7_800
                    n > 1 && bareSplitSyllables.contains(edge.text) -> 3_900
                    Wugniu.isNonStandaloneSonorantDevoiced(edge.text, opts.scheme) -> 3_400
                    else -> 3_000
                }
                val tok = Syllabifier.Token(edge.text, edge.start, edge.end, edge.kind)
                for (st in states) {
                    val nextEdits = st.editCount + edge.editCount
                    if (nextEdits > maxTotalEdits) continue
                    val tokIdx = st.tokens.size
                    val bit = if (edge.editCount > 0 && tokIdx < 30) (1 shl tokIdx) else 0
                    dp[edge.end].add(
                        LatticeBeamState(
                            tokens = st.tokens + tok,
                            editCount = nextEdits,
                            touchEditCount = st.touchEditCount + if (edge.usedTouchSample) 1 else 0,
                            editPenalty = st.editPenalty + edge.penalty,
                            usedTouch = st.usedTouch || edge.usedTouchSample,
                            editedMask = st.editedMask or bit,
                            rankCost = st.rankCost + stepStructCost + edge.penalty
                        )
                    )
                    targets.add(edge.end)
                }
            }
            for (target in targets.sorted()) {
                if (dp[target].size > beamWidth * 2) {
                    dp[target].sortWith(beamComparator)
                    val kept = dp[target].take(beamWidth)
                    dp[target].clear()
                    dp[target].addAll(kept)
                }
            }
        }

        val rawFinals = dp[n].filter { it.editCount in 1..maxTotalEdits }.sortedWith(beamComparator)
        if (rawFinals.isEmpty()) return null

        val topStates = ArrayList<LatticeBeamState>(3)
        val seenSig = HashSet<String>()
        seenSig.add(literalTokens.joinToString("'") { "${it.kind}:${it.text}" })
        for (st in rawFinals) {
            if (st.tokens.size >= 2 && st.tokens.dropLast(1).any { it.kind != Syllabifier.Token.Kind.SYLLABLE }) {
                continue
            }
            val sig = st.tokens.joinToString("'") { "${it.kind}:${it.text}" }
            if (seenSig.add(sig)) {
                topStates.add(st)
                if (topStates.size >= 3) break
            }
        }
        if (topStates.isEmpty()) return null

        val litExactScore = if (literalExactTopScore > 0) {
            literalExactTopScore - segmentPenalty + 5_500 * max(0, literalTokens.size - 1)
        } else {
            Int.MIN_VALUE / 4
        }
        val litToneReqsForScore = toneRequirements(literalTokens, parsed.tone1Ends)
        val litPathScore = if (!hasDisallowedSharp && literalTokens.size >= 2) {
            sentencePaths(literalTokens, litToneReqsForScore).firstOrNull()?.score ?: (Int.MIN_VALUE / 4)
        } else {
            Int.MIN_VALUE / 4
        }
        val litRawBest = max(litExactScore, litPathScore)
        var litAnomalyPenalty = 0
        if (!isAllInitials) {
            for ((idx, tok) in literalTokens.withIndex()) {
                if (tok.kind == Syllabifier.Token.Kind.PARTIAL && !activeSyllabifier.prefixes.contains(tok.text)) {
                    litAnomalyPenalty += 9_500
                } else if (tok.kind != Syllabifier.Token.Kind.SYLLABLE && idx < literalTokens.size - 1) {
                    litAnomalyPenalty += 6_800
                } else if (hasBareSplitAnomaly && tok.kind == Syllabifier.Token.Kind.SYLLABLE && bareSplitSyllables.contains(tok.text)) {
                    litAnomalyPenalty += 3_600
                }
            }
        }
        val literalBestScore = if (litRawBest <= Int.MIN_VALUE / 8) -45_000 else (litRawBest - litAnomalyPenalty)

        data class EvaluatedHypothesis(
            val state: LatticeBeamState,
            val totalScore: Int,
            val primaryCandidate: Candidate,
            val secondaryCandidates: List<Candidate>,
            val hasExactWord: Boolean,
            val hasMultiSyllableSupport: Boolean
        )

        val evaluated = ArrayList<EvaluatedHypothesis>()
        for (st in topStates) {
            val hKey = st.tokens.joinToString("") { it.text }
            val hToneReqs = toneRequirements(st.tokens, parsed.tone1Ends)
            val hExact = wordsForTokens(st.tokens, hToneReqs, 4, hKey)
            val hPaths = if (st.tokens.size >= 2) sentencePaths(st.tokens, hToneReqs) else emptyList()
            val hExactBest = hExact.firstOrNull()?.let {
                it.score - segmentPenalty + 5_500 * max(0, st.tokens.size - 1)
            } ?: (Int.MIN_VALUE / 4)
            val hPathBest = hPaths.firstOrNull()?.score ?: (Int.MIN_VALUE / 4)
            val hLexScore = max(hExactBest, hPathBest)
            if (hLexScore <= Int.MIN_VALUE / 8) continue

            var multiSylSupport = false
            val firstExact = hExact.firstOrNull()
            if (st.tokens.size >= 2 && firstExact != null && firstExact.score >= 1800) {
                multiSylSupport = true
            } else {
                val bestPath = hPaths.firstOrNull()
                if (bestPath != null) {
                    var tokCursor = 0
                    var allEditedSupported = true
                    for ((partIdx, part) in bestPath.parts.withIndex()) {
                        val len = max(1, part.reading.split(" ").count { it.isNotEmpty() })
                        val rangeEnd = tokCursor + len
                        var touchesEdit = false
                        for (ti in tokCursor until min(rangeEnd, 30)) {
                            if ((st.editedMask and (1 shl ti)) != 0) {
                                touchesEdit = true
                                break
                            }
                        }
                        if (touchesEdit) {
                            val prevPart = if (partIdx > 0) bestPath.parts[partIdx - 1] else null
                            val nextPart = if (partIdx + 1 < bestPath.parts.size) bestPath.parts[partIdx + 1] else null
                            val isCurrEnd = partIdx + 1 == bestPath.parts.size
                            val isNextEnd = partIdx + 2 == bestPath.parts.size
                            val hasStrongPair = (len >= 2 && part.score >= 2000) ||
                                (prevPart != null && contextBonus(prev = prevPart, curr = part, spanLength = len, isStart = false, isEnd = isCurrEnd) >= 3400) ||
                                (nextPart != null && contextBonus(prev = part, curr = nextPart, spanLength = 1, isStart = false, isEnd = isNextEnd) >= 3400)
                            if (!hasStrongPair) {
                                allEditedSupported = false
                                break
                            }
                        }
                        tokCursor = rangeEnd
                    }
                    multiSylSupport = allEditedSupported && bestPath.parts.isNotEmpty()
                }
            }

            val singleTouchHighFreq = st.tokens.size == 1 && st.usedTouch && (firstExact?.score ?: 0) >= 8500
            if (!multiSylSupport && !singleTouchHighFreq) continue

            if (hExact.isEmpty()) {
                val bestPath = hPaths.firstOrNull()
                if (bestPath != null) {
                    var tokCursor = 0
                    var leavesDanglingSplitVowel = false
                    for ((partIdx, part) in bestPath.parts.withIndex()) {
                        val span = max(1, part.reading.split(" ").count { it.isNotEmpty() })
                        if (span == 1 && tokCursor > 0 && tokCursor < st.tokens.size &&
                            diphthongSplitVowels.contains(st.tokens[tokCursor].text) &&
                            !parsed.apostropheEnds.contains(st.tokens[tokCursor].start)
                        ) {
                            val prevPart = if (partIdx > 0) bestPath.parts[partIdx - 1] else null
                            val isCurrEnd = partIdx + 1 == bestPath.parts.size
                            val strongPrev = prevPart != null && contextBonus(prev = prevPart, curr = part, spanLength = 1, isStart = false, isEnd = isCurrEnd) >= 3400
                            if (!strongPrev) {
                                leavesDanglingSplitVowel = true
                                break
                            }
                        }
                        tokCursor += span
                    }
                    if (leavesDanglingSplitVowel) continue
                }
            }

            val cands = ArrayList<Candidate>()
            val candSeen = HashSet<String>()
            fun push(c: Candidate) {
                if (candSeen.add(c.text)) cands.add(c)
            }
            for (e in hExact.take(2)) push(makeCandidate(e, fullRaw))
            for (path in hPaths.take(if (hExact.isEmpty()) 2 else 1)) {
                val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                val trad = path.parts.joinToString("") { it.text }
                val readingRaw = path.parts.joinToString(" ") { it.reading }
                val dispReading = Wugniu.displayReading(readingRaw, opts.distinguishesTsiedoe, opts.accent, opts.scheme, opts.checkedToneCoda, trad)
                push(Candidate(text = text, traditionalText = trad, reading = dispReading, canonicalReading = readingRaw, matchedInput = fullRaw))
            }
            val primary = cands.firstOrNull() ?: continue
            evaluated.add(
                EvaluatedHypothesis(
                    state = st,
                    totalScore = hLexScore - st.editPenalty,
                    primaryCandidate = primary,
                    secondaryCandidates = cands.drop(1),
                    hasExactWord = hExact.isNotEmpty(),
                    hasMultiSyllableSupport = multiSylSupport
                )
            )
        }

        if (evaluated.isEmpty()) return null
        evaluated.sortByDescending { it.totalScore }
        val best = evaluated[0]

        val wouldPromote = when {
            literalHasAnomaly -> best.totalScore > literalBestScore + 1_200
            best.state.usedTouch && literalExactTopScore < 2_400 -> best.totalScore > literalBestScore + 3_800
            literalTokens.size >= 2 && literalExactTopScore == 0 && best.hasMultiSyllableSupport -> best.totalScore > literalBestScore + 4_600
            else -> false
        }

        if (opts.usesEnhancedTypoCorrection && wouldPromote) {
            val secondDistinct = evaluated.drop(1).firstOrNull {
                it.primaryCandidate.reading != best.primaryCandidate.reading &&
                    it.primaryCandidate.text != best.primaryCandidate.text &&
                    it.totalScore > literalBestScore + 2_200
            }?.primaryCandidate
            val extras = best.secondaryCandidates.toMutableList()
            if (best.state.tokens.size > 2) {
                val extraSeen = HashSet<String>().apply {
                    add(best.primaryCandidate.text)
                    extras.forEach { add(it.text) }
                    secondDistinct?.let { add(it.text) }
                }
                for (prefLen in min(4, best.state.tokens.size - 1) downTo 2) {
                    val prefixMask = (1 shl min(prefLen, 30)) - 1
                    if ((best.state.editedMask and prefixMask) == 0) continue
                    val prefToks = best.state.tokens.subList(0, prefLen)
                    val prefEnd = prefToks.last().end
                    val litEndIdx = literalTokens.indexOfFirst { it.end == prefEnd }
                    if (litEndIdx >= 1) {
                        val litPrefToks = literalTokens.subList(0, litEndIdx + 1)
                        if (litPrefToks.all { it.kind == Syllabifier.Token.Kind.SYLLABLE && !isDisallowedInputSyllable(it.text) }) {
                            val litPrefKey = litPrefToks.joinToString("") { it.text }
                            val litToneReqs = toneRequirements(litPrefToks, parsed.tone1Ends)
                            val topLitPref = wordsForTokens(litPrefToks, litToneReqs, 1, litPrefKey).firstOrNull()
                            if (topLitPref != null && topLitPref.score >= 1_800) continue
                        }
                    }
                    val prefKey = prefToks.joinToString("") { it.text }
                    val prefMatched = parsed.rawPrefix(prefEnd)
                    val prefToneReqs = toneRequirements(prefToks, parsed.tone1Ends)
                    for (pe in wordsForTokens(prefToks, prefToneReqs, 3, prefKey).take(2)) {
                        if (pe.text.codePointLen() in 2..4) {
                            val c = makeCandidate(pe, prefMatched)
                            if (extraSeen.add(c.text)) extras.add(c)
                        }
                    }
                }
            }
            for (other in evaluated.drop(1).take(2)) {
                if (other.totalScore > literalBestScore && other.primaryCandidate.text != secondDistinct?.text) {
                    extras.add(other.primaryCandidate)
                }
            }
            return FuzzyLatticeOutcome(
                promotesToPrimary = true,
                primaryTokens = best.state.tokens,
                primaryCandidate = best.primaryCandidate,
                secondaryDistinctCandidate = secondDistinct,
                additionalCandidates = extras,
                hasExactWord = best.hasExactWord,
                usedTouchSample = best.state.usedTouch
            )
        }

        val tier2Margin = if (best.state.usedTouch) -1_800 else 1_200
        if (!wouldPromote && !(literalExactTopScore < 8_000 && best.totalScore > literalBestScore + tier2Margin)) {
            return null
        }
        val tier2List = ArrayList<Candidate>(2).apply { add(best.primaryCandidate) }
        evaluated.drop(1).firstOrNull()?.let { sec ->
            if (sec.primaryCandidate.text != best.primaryCandidate.text && sec.totalScore > literalBestScore + tier2Margin) {
                tier2List.add(sec.primaryCandidate)
            }
        }
        return FuzzyLatticeOutcome(
            promotesToPrimary = false,
            primaryTokens = literalTokens,
            primaryCandidate = best.primaryCandidate,
            secondaryDistinctCandidate = null,
            additionalCandidates = tier2List,
            hasExactWord = best.hasExactWord,
            usedTouchSample = best.state.usedTouch
        )
    }

    internal fun lookupGloss(traditionalText: String): String? {
        if (traditionalText.isEmpty()) return null
        if (hasGlossEntry.contains(traditionalText)) {
            return glossCache[traditionalText]
        }
        var found: String? = null
        try {
            db.query(
                "SELECT gloss FROM entry WHERE text = ? AND gloss IS NOT NULL AND gloss != '' ORDER BY score DESC LIMIT 1",
                listOf(SQLiteDatabase.Value.Text(traditionalText))
            ) { row -> found = row.optionalString(0) }
        } catch (_: Throwable) {}
        if (glossCache.size > 4096) {
            glossCache.clear()
            hasGlossEntry.clear()
        }
        glossCache[traditionalText] = found
        hasGlossEntry.add(traditionalText)
        return found
    }

    private fun computePredictions(context: String, limit: Int): List<Candidate> {
        val trimmed = context.trim()
        if (trimmed.isEmpty() || limit <= 0) return emptyList()
        val opts = _options
        val out = ArrayList<Candidate>(limit)
        val seen = HashSet<String>()
        val predKind = if (opts.isMandarinMode) CandidateKind.Mandarin else CandidateKind.Lexicon

        fun appendCandidate(traditional: String, reading: String = "") {
            if (traditional.isEmpty()) return
            val resolvedTrad = if (opts.isMandarinMode && !traditional.contains('{')) {
                traditional
            } else {
                resolvePreferredFunctionWords(traditional, opts)
            }
            if (resolvedTrad.contains('{') || resolvedTrad.contains('}')) return
            val display = if (opts.script == ScriptOutput.SIMPLIFIED) converter.toSimplified(resolvedTrad) else resolvedTrad
            if (seen.add(display)) {
                out.add(
                    Candidate(
                        text = display,
                        traditionalText = resolvedTrad,
                        reading = reading,
                        matchedInput = "",
                        kind = predKind
                    )
                )
            }
        }

        val trimmedChars = trimmed.toCodePointStrings()
        if (opts.isMandarinMode) {
            for (nextTrad in memory.topBigrams("md:$trimmed", 6)) {
                if (!functionWordClusterTexts.contains(nextTrad)) appendCandidate(nextTrad)
            }
            if (trimmedChars.size > 2) {
                val tail2 = trimmedChars.subList(trimmedChars.size - 2, trimmedChars.size).joinToString("")
                for (nextTrad in memory.topBigrams("md:$tail2", 4)) {
                    if (!functionWordClusterTexts.contains(nextTrad)) appendCandidate(nextTrad)
                }
            }
            if (trimmedChars.size in 1..3) {
                val domainClause = mandarinDomainSQLClause()
                val suffixItems = ArrayList<Pair<String, Int>>()
                val seenSuffix = HashSet<String>()
                db.query(
                    "SELECT text, score, domain FROM mandarin WHERE text > ? AND text < ? $domainClause ORDER BY score DESC LIMIT 36",
                    listOf(SQLiteDatabase.Value.Text(trimmed), SQLiteDatabase.Value.Text(trimmed + "\uFFFF"))
                ) { row ->
                    val full = row.string(0)
                    if (!full.startsWith(trimmed) || full.length <= trimmed.length) return@query
                    val sc = filterAndScoreMandarinDomain(score = row.int(1), domain = row.optionalString(2)) ?: return@query
                    val fullChars = full.toCodePointStrings()
                    if (fullChars.size <= trimmedChars.size) return@query
                    val suffix = fullChars.subList(trimmedChars.size, fullChars.size).joinToString("")
                    val sufLen = fullChars.size - trimmedChars.size
                    if (sufLen in 1..3 && seenSuffix.add(suffix)) {
                        suffixItems.add(suffix to sc)
                    }
                }
                if (_options.enabledDomains.isNotEmpty()) {
                    suffixItems.sortByDescending { it.second }
                }
                for (item in suffixItems.take(6)) {
                    appendCandidate(item.first)
                }
            }
            val sliced = out.take(limit).toMutableList()
            annotateMandarinCandidateWuReadingsLocked(sliced)
            return sliced
        }

        for (nextTrad in memory.topBigrams(trimmed, 6)) {
            if (!functionWordClusterTexts.contains(nextTrad)) appendCandidate(nextTrad)
        }
        if (trimmedChars.size > 2) {
            val tail2 = trimmedChars.subList(trimmedChars.size - 2, trimmedChars.size).joinToString("")
            for (nextTrad in memory.topBigrams(tail2, 4)) {
                if (!functionWordClusterTexts.contains(nextTrad)) appendCandidate(nextTrad)
            }
        }

        if (trimmedChars.size in 1..3) {
            val fetchedEntries = ArrayList<Entry>()
            val queryPrefixes = ArrayList<String>(2).apply { add(trimmed) }
            val laonNormalized = trimmed
                .replace("丄", "浪")
                .replace("埌", "浪")
                .replace("上", "浪")
            if (laonNormalized != trimmed) queryPrefixes.add(laonNormalized)
            for (qp in queryPrefixes) {
                db.query(
                    "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE text > ? AND text < ? ORDER BY score DESC LIMIT 36",
                    listOf(SQLiteDatabase.Value.Text(qp), SQLiteDatabase.Value.Text(qp + "\uFFFF"))
                ) { row ->
                    val e = filterAndScoreDomain(Entry(row)) ?: return@query
                    if (!e.text.startsWith(qp) || e.text.length <= qp.length) return@query
                    if (qp != trimmed || trimmed == "丄" || trimmed == "埌") {
                        if (e.fwTag != "{laon_loc}" && e.fwTag != "{laon shian}") return@query
                    }
                    fetchedEntries.add(e)
                }
            }
            val rankedEntries = applyFunctionWordPreference(fetchedEntries)
            val suffixEntries = ArrayList<String>()
            val seenSuffix = HashSet<String>()
            val literaryZaiWords = setOf(
                "善哉", "哀哉", "悠哉", "優哉", "優哉游哉", "怪哉", "妙哉", "悲哉", "嗚呼哀哉", "得其所哉", "謝覺哉", "木村拓哉"
            )
            for (e in rankedEntries) {
                val eChars = e.text.toCodePointStrings()
                if (eChars.size <= trimmedChars.size) continue
                var suffix = eChars.subList(trimmedChars.size, eChars.size).joinToString("")
                if (suffix.endsWith("哉") && !literaryZaiWords.contains(e.text)) {
                    val sufCps = suffix.toCodePointStrings()
                    suffix = sufCps.dropLast(1).joinToString("") + "了"
                }
                val sufLen = eChars.size - trimmedChars.size
                if (sufLen in 1..3 && seenSuffix.add(suffix)) {
                    suffixEntries.add(suffix)
                    if (suffixEntries.size >= 5) break
                }
            }
            for (suf in suffixEntries) appendCandidate(suf)
        }

        return out.take(limit)
    }

    // MARK: - Words & Token Matching

    internal fun filterAndScoreDomain(e: Entry): Entry? {
        val domStr = e.domain
        if (domStr.isNullOrEmpty()) {
            return if (e.source == "domain") null else e
        }
        val enabled = _options.enabledDomains
        val matched = enabled.isNotEmpty() && domStr.split(",").any {
            val d = LexiconDomain.fromRawValue(it)
            d != null && enabled.contains(d)
        }
        if (e.source == "domain" && !matched) return null
        return if (matched) e.copy(score = e.score + 1200) else e
    }

    /**
     * 過濾並為 `mandarin` 表中的專業領域詞條（`domain != null`）計分：
     * 基礎普通話詞庫（`domain == null`）始終保留；領域詞條僅於對應領域已開啟時保留並加 `+1200` 提權。
     */
    internal fun filterAndScoreMandarinDomain(score: Int, domain: String?): Int? {
        if (domain.isNullOrEmpty()) return score
        val enabled = _options.enabledDomains
        if (enabled.isEmpty()) return null
        val matched = domain.split(",").any {
            val d = LexiconDomain.fromRawValue(it)
            d != null && enabled.contains(d)
        }
        return if (matched) score + 1200 else null
    }

    /**
     * 為 `mandarin` SQL 查詢附加領域過濾條件，避免停用領域的高分詞在 SQL `LIMIT` 階段擠掉基礎詞條或已開啟領域詞條。
     */
    internal fun mandarinDomainSQLClause(): String {
        val enabled = _options.enabledDomains
        if (enabled.isEmpty()) return "AND domain IS NULL"
        val clauses = enabled.map { it.rawValue }.sorted().joinToString(" OR ") { "domain LIKE '%$it%'" }
        return "AND (domain IS NULL OR $clauses)"
    }

    internal fun applyMemoryAndContext(
        entries: List<Entry>,
        inputKey: String?,
        allowSelectionBoost: Boolean = false
    ): List<Entry> {
        if (entries.isEmpty()) return entries
        val selectionBoosts = if (allowSelectionBoost && !inputKey.isNullOrEmpty()) {
            memory.selectionPreferenceBoosts(inputKey)
        } else {
            emptyMap()
        }
        val prevTrimmed = effectivePreviousContext?.trim() ?: ""
        val boostsComplementDeLeq = prevTrimmed.isNotEmpty() && complementTakingVerbs.contains(prevTrimmed)
        if (selectionBoosts.isEmpty() && !boostsComplementDeLeq) return entries
        var anyBoosted = false
        val adjusted = entries.map { orig ->
            var delta = 0
            val target = selectionPreferenceTargetLocked(orig.text, orig.reading, orig.fwTag)
            if (target != null) {
                delta += selectionBoosts[target] ?: 0
            }
            if (boostsComplementDeLeq && orig.text == "得" && orig.reading == "leq") {
                delta += 2_200
            }
            if (delta != 0) {
                anyBoosted = true
                orig.copy(score = orig.score + delta)
            } else {
                orig
            }
        }
        return if (anyBoosted) adjusted.sortedByDescending { it.score } else adjusted
    }

    private fun matchingDbSyllables(token: Syllabifier.Token, allowBareNasalAsInitial: Boolean = false): Set<String> {
        if (isDisallowedInputSyllable(token.text)) {
            return emptySet()
        }
        return when (token.kind) {
            Syllabifier.Token.Kind.SYLLABLE -> {
                val base = inputToDbSyllables[token.text] ?: emptySet()
                if (allowBareNasalAsInitial && (token.text == "n" || token.text == "m")) {
                    base + (initialToDbSyllables[token.text] ?: emptySet())
                } else {
                    base
                }
            }
            Syllabifier.Token.Kind.INITIAL -> initialToDbSyllables[token.text] ?: emptySet()
            Syllabifier.Token.Kind.PARTIAL -> {
                val out = HashSet<String>()
                for ((dbSyl, allowed) in acceptableInputsCache) {
                    if (allowed.any { it.startsWith(token.text) }) out.add(dbSyl)
                }
                out
            }
        }
    }

    private fun toneRequirements(tokens: List<Syllabifier.Token>, tone1Ends: Set<Int>): List<ToneRequirement> {
        val strict = _options.usesStrictToneInput
        val scheme = _options.scheme
        val coda = _options.checkedToneCoda
        val hasImplicitDevoiced = tokens.any { tok ->
            Wugniu.isSonorantYinpingInput(tok.text, scheme, coda) ||
                (tok.kind == Syllabifier.Token.Kind.INITIAL && scheme == RomanizationScheme.WUGNIU && tok.text == "kn")
        }
        if (tone1Ends.isEmpty() && !strict && !hasImplicitDevoiced) return emptyList()
        return tokens.map { tok ->
            when {
                tone1Ends.contains(tok.end) -> ToneRequirement.REQUIRE_TONE1
                Wugniu.isSonorantYinpingInput(tok.text, scheme, coda) ||
                    (tok.kind == Syllabifier.Token.Kind.INITIAL && scheme == RomanizationScheme.WUGNIU && tok.text == "kn") ->
                    ToneRequirement.REQUIRE_TONE1
                strict && (tok.kind == Syllabifier.Token.Kind.SYLLABLE || tok.kind == Syllabifier.Token.Kind.INITIAL) ->
                    ToneRequirement.REQUIRE_NON_TONE1
                else -> ToneRequirement.ANY
            }
        }
    }

    internal fun matchesToneRequirements(reqs: List<ToneRequirement>, yinpingMask: Int): Boolean {
        if (reqs.isEmpty()) return true
        for ((idx, req) in reqs.withIndex()) {
            if (idx >= 15) break
            when (req) {
                ToneRequirement.ANY -> {}
                ToneRequirement.REQUIRE_TONE1 -> {
                    if (((yinpingMask shr idx) and 1) == 0) return false
                }
                ToneRequirement.REQUIRE_NON_TONE1 -> {
                    val hasTone1 = ((yinpingMask shr idx) and 1) != 0
                    val isDual = ((yinpingMask shr (idx + 16)) and 1) != 0
                    if (hasTone1 && !isDual) return false
                }
            }
        }
        return true
    }

    internal fun passesSuzhouOeEGate(inputSyl: String, entrySyl: String, entryChar: String?): Boolean {
        if (!_options.accent.suzhouOeE) return true
        val plainSet = acceptableInputsWithoutSuzhouOeECache[entrySyl]
        if (plainSet != null && !plainSet.contains(inputSyl)) {
            if (entryChar == null || !Wugniu.suzhouOeECharacters.contains(entryChar)) {
                return false
            }
        }
        return true
    }

    internal fun passesDevoicedCheckedGate(inputSyl: String, entryChar: String?): Boolean {
        if (!Wugniu.isCheckedSonorantDevoicedInput(inputSyl, _options.scheme, _options.checkedToneCoda)) {
            return true
        }
        return entryChar != null && Wugniu.devoicedCheckedCharacters.contains(entryChar)
    }

    private fun matchesTokens(tokens: List<Syllabifier.Token>, entryReading: String, entryText: String = ""): Boolean {
        val entrySyls = entryReading.split(" ").filter { it.isNotEmpty() }
        if (entrySyls.size != tokens.size) return false
        val entryChars = entryText.toCodePointStrings()
        val hasAlignedChars = entryChars.size == entrySyls.size
        val hasInitialToken = tokens.any { it.kind == Syllabifier.Token.Kind.INITIAL }
        for (idx in tokens.indices) {
            val tok = tokens[idx]
            val entrySyl = entrySyls[idx]
            val allowed = acceptableInputsCache[entrySyl] ?: uncachedAcceptableInputs(entrySyl)
            val ch = if (hasAlignedChars) entryChars[idx] else null
            when (tok.kind) {
                Syllabifier.Token.Kind.SYLLABLE -> {
                    if (isDisallowedInputSyllable(tok.text)) {
                        return false
                    }
                    if (allowed.contains(tok.text)) {
                        if (!passesSuzhouOeEGate(tok.text, entrySyl, ch)) return false
                        if (!passesDevoicedCheckedGate(tok.text, ch)) return false
                        continue
                    }
                    if (hasInitialToken && (tok.text == "n" || tok.text == "m") &&
                        initialToDbSyllables[tok.text]?.contains(entrySyl) == true
                    ) {
                        continue
                    }
                    return false
                }
                Syllabifier.Token.Kind.INITIAL -> {
                    if (initialToDbSyllables[tok.text]?.contains(entrySyl) != true) return false
                    if (tok.text == "lh") {
                        val isCheckedDevoiced = ch != null && Wugniu.devoicedCheckedCharacters.contains(ch)
                        if (!isCheckedDevoiced && !devoicedDbSyllables.contains(entrySyl)) {
                            return false
                        }
                    }
                }
                Syllabifier.Token.Kind.PARTIAL -> {
                    if (isDisallowedInputSyllable(tok.text)) {
                        return false
                    }
                    val ok = allowed.any { cand ->
                        cand.startsWith(tok.text) &&
                            passesSuzhouOeEGate(cand, entrySyl, ch) &&
                            passesDevoicedCheckedGate(cand, ch)
                    }
                    if (!ok) return false
                }
            }
        }
        return true
    }

    private fun wordsForTokens(
        tokens: List<Syllabifier.Token>,
        toneReqs: List<ToneRequirement> = emptyList(),
        limit: Int = 24,
        fullInputKey: String? = null,
        allowSelectionBoost: Boolean = false
    ): List<Entry> {
        if (tokens.isEmpty()) return emptyList()
        if (tokens.any { isDisallowedInputSyllable(it.text) }) {
            return emptyList()
        }
        val allCompleteSyllables = tokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        if (allCompleteSyllables) {
            var res = wordsForSyllables(tokens.map { it.text }, toneReqs, limit)
            if (tokens.size == 1 && (tokens[0].text == "n" || tokens[0].text == "m")) {
                val initTok = Syllabifier.Token(tokens[0].text, tokens[0].start, tokens[0].end, Syllabifier.Token.Kind.INITIAL)
                val extra = wordsForSingleNonSyllableToken(initTok, toneReqs.firstOrNull() ?: ToneRequirement.ANY, limit)
                val nasalTop = res.sortedByDescending { it.score }.take(4)
                val seen = res.mapTo(HashSet()) { it.text }
                val merged = res.toMutableList()
                for (e in extra) {
                    if (seen.add(e.text)) merged.add(e)
                }
                merged.sortByDescending { it.score }
                val nasalTexts = nasalTop.mapTo(HashSet()) { it.text }
                val rest = merged.filter { !nasalTexts.contains(it.text) }
                res = rest.take(3) + nasalTop + rest.drop(3)
            }
            if (fullInputKey != null) {
                res = applyMemoryAndContext(res, fullInputKey, allowSelectionBoost)
            }
            return res.take(limit)
        }

        val tokenDesc = tokens.joinToString("'") { "${it.kind}:${it.text}" }
        val cacheKey = "tok|$tokenDesc|$limit${toneCacheSuffix(toneReqs)}"
        wordCache.get(cacheKey)?.let { cached ->
            return if (fullInputKey != null) {
                applyMemoryAndContext(cached, fullInputKey, allowSelectionBoost)
            } else {
                cached
            }
        }

        var result: List<Entry> = emptyList()
        val k = tokens.size

        if (k == 1) {
            result = wordsForSingleNonSyllableToken(tokens[0], toneReqs.firstOrNull() ?: ToneRequirement.ANY, limit)
        } else if (tokens[0].kind == Syllabifier.Token.Kind.SYLLABLE && tokens[0].text != "n" && tokens[0].text != "m") {
            val leadingSyls = tokens.takeWhile { it.kind == Syllabifier.Token.Kind.SYLLABLE }.map { it.text }
            val fuzzySets = ArrayList<Set<String>>(leadingSyls.size)
            for (ls in leadingSyls) {
                val dbSyls = inputToDbSyllables[ls]
                if (dbSyls.isNullOrEmpty()) return emptyList()
                fuzzySets.add(dbSyls.mapTo(HashSet()) { Wugniu.fuzzySyllable(it) })
            }
            var fuzzyPrefixes = listOf("")
            for (fs in fuzzySets) {
                val next = ArrayList<String>()
                for (pfx in fuzzyPrefixes) {
                    for (f in fs) next.add(pfx + f)
                }
                fuzzyPrefixes = next.take(16)
            }
            val byText = HashMap<String, Entry>()
            val queryLimit = max(limit * 8, 128)
            for (fp in fuzzyPrefixes) {
                db.query(
                    "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE syllable_count = ? AND fuzzy_key >= ? AND fuzzy_key < ? ORDER BY score DESC LIMIT ?",
                    listOf(
                        SQLiteDatabase.Value.IntVal(k),
                        SQLiteDatabase.Value.Text(fp),
                        SQLiteDatabase.Value.Text("$fp{"),
                        SQLiteDatabase.Value.IntVal(queryLimit)
                    )
                ) { row ->
                    val e = filterAndScoreDomain(Entry(row)) ?: return@query
                    if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                    if (!matchesTokens(tokens, e.reading, e.text)) return@query
                    val cur = byText[e.text]
                    if (cur == null || e.score > cur.score) byText[e.text] = e
                }
            }
            result = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })
        } else if (k <= 6) {
            val byText = HashMap<String, Entry>()
            val charSets = tokens.map { tok ->
                val syls = matchingDbSyllables(tok, allowBareNasalAsInitial = true)
                syls.mapNotNullTo(HashSet()) { it.firstOrNull() }
            }
            if (charSets.none { it.isEmpty() }) {
                var initKeys = listOf("")
                for (cs in charSets) {
                    val next = ArrayList<String>()
                    for (prefix in initKeys) {
                        for (c in cs) next.add(prefix + c)
                    }
                    initKeys = next.take(16)
                }
                val queryLimit = max(limit * 8, 128)
                for (ik in initKeys) {
                    db.query(
                        "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE initials = ? AND syllable_count = ? ORDER BY score DESC LIMIT ?",
                        listOf(
                            SQLiteDatabase.Value.Text(ik),
                            SQLiteDatabase.Value.IntVal(k),
                            SQLiteDatabase.Value.IntVal(queryLimit)
                        )
                    ) { row ->
                        val e = filterAndScoreDomain(Entry(row)) ?: return@query
                        if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                        if (!matchesTokens(tokens, e.reading, e.text)) return@query
                        val cur = byText[e.text]
                        if (cur == null || e.score > cur.score) byText[e.text] = e
                    }
                }
            }
            result = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })
        }

        result = matchingCoinedEntriesLocked(tokens, toneReqs) + result
        if (result.size > limit) result = result.take(limit)
        wordCache.set(result, forKey = cacheKey, cost = result.size)
        return if (fullInputKey != null) {
            applyMemoryAndContext(result, fullInputKey, allowSelectionBoost)
        } else {
            result
        }
    }

    private fun wordsForSingleNonSyllableToken(
        token: Syllabifier.Token,
        toneReq: ToneRequirement = ToneRequirement.ANY,
        limit: Int
    ): List<Entry> {
        val standardCap = 256
        val initCacheKey = "init1|${_options.scheme.rawValue}|${token.kind}|${token.text}|t:${toneReq.rawValue}"
        if (limit <= standardCap) {
            wordCache.get(initCacheKey)?.let { cached ->
                return if (cached.size > limit) cached.take(limit) else cached
            }
        }
        val matchingSyls = matchingDbSyllables(token, allowBareNasalAsInitial = true)
        if (matchingSyls.isEmpty()) return emptyList()
        val singleReqs = if (toneReq == ToneRequirement.ANY) emptyList() else listOf(toneReq)
        val byText = HashMap<String, Entry>()
        val fuzzySyls = matchingSyls.mapTo(HashSet()) { Wugniu.fuzzySyllable(it) }.sorted()
        val perBucketLimit = 384
        for (fSyl in fuzzySyls) {
            db.query(
                "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE fuzzy_key = ? AND syllable_count = 1 ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(fSyl), SQLiteDatabase.Value.IntVal(perBucketLimit))
            ) { row ->
                val rawReading = row.string(2)
                if (!matchingSyls.contains(rawReading)) return@query
                val e = filterAndScoreDomain(Entry(row)) ?: return@query
                if (!matchesToneRequirements(singleReqs, e.yinping)) return@query
                if (token.kind == Syllabifier.Token.Kind.INITIAL && token.text == "lh") {
                    val isTone1 = (e.yinping and 1) != 0
                    val firstCp = e.text.toCodePointStrings().firstOrNull()
                    val isCheckedDevoiced = firstCp != null && Wugniu.devoicedCheckedCharacters.contains(firstCp)
                    if (!isTone1 && !isCheckedDevoiced) return@query
                }
                if (token.kind == Syllabifier.Token.Kind.PARTIAL && !matchesTokens(listOf(token), e.reading, e.text)) {
                    return@query
                }
                val cur = byText[e.text]
                if (cur == null || e.score > cur.score) byText[e.text] = e
            }
        }
        var result = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })
        val stored = if (result.size > standardCap) result.take(standardCap) else result
        wordCache.set(stored, forKey = initCacheKey, cost = stored.size)
        if (result.size > limit) result = result.take(limit)
        return result
    }

    private fun wordsByColumn(key: String, column: String, limit: Int = 24): List<Entry> {
        val cacheKey = "$column|$key|$limit"
        wordCache.get(cacheKey)?.let { return it }
        val rawList = ArrayList<Entry>()
        db.query(
            "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE $column = ? ORDER BY score DESC LIMIT ?",
            listOf(SQLiteDatabase.Value.Text(key), SQLiteDatabase.Value.IntVal(limit * 2))
        ) { row ->
            filterAndScoreDomain(Entry(row))?.let { rawList.add(it) }
        }
        var result = applyFunctionWordPreference(rawList.sortedByDescending { it.score })
        if (result.size > limit) result = result.take(limit)
        wordCache.set(result, forKey = cacheKey, cost = result.size)
        return result
    }

    private fun wordsForSyllables(
        inputSyllables: List<String>,
        toneReqs: List<ToneRequirement> = emptyList(),
        limit: Int = 24
    ): List<Entry> {
        if (inputSyllables.isEmpty()) return emptyList()
        val scheme = _options.scheme
        if (inputSyllables.any { isDisallowedInputSyllable(it) }) {
            return emptyList()
        }

        val standardCap = if (inputSyllables.size == 1) 256 else 32
        val baseCacheKey = "syl|${scheme.rawValue}|${inputSyllables.joinToString("'")}${toneCacheSuffix(toneReqs)}"
        if (limit <= standardCap) {
            wordCache.get(baseCacheKey)?.let { cached ->
                return if (cached.size > limit) cached.take(limit) else cached
            }
        }
        val customCacheKey = "$baseCacheKey|$limit"
        if (limit > standardCap) {
            wordCache.get(customCacheKey)?.let { return it }
        }

        val fuzzySets = ArrayList<Set<String>>(inputSyllables.size)
        for (inSyl in inputSyllables) {
            val dbSyls = inputToDbSyllables[inSyl]
            if (dbSyls.isNullOrEmpty()) return emptyList()
            fuzzySets.add(dbSyls.mapTo(HashSet()) { Wugniu.fuzzySyllable(it) })
        }

        val fetchCap = max(limit, standardCap)
        val byText = HashMap<String, Entry>()
        val joinedInput = inputSyllables.joinToString(" ")
        val exactTexts = HashSet<String>()
        var maxExactScore: Int? = null

        fun scoreForDisplayMatch(e: Entry) {
            val display = Wugniu.displayReading(e.reading, _options.distinguishesTsiedoe, _options.accent, scheme, _options.checkedToneCoda, e.text)
            val isExact = if (display == joinedInput) {
                true
            } else {
                val dispSyls = display.split(" ").filter { it.isNotEmpty() }
                dispSyls.size == inputSyllables.size && dispSyls.zip(inputSyllables).all { (dispSyl, inSyl) ->
                    when {
                        dispSyl == inSyl -> true
                        _options.usesAffricateShorthand && Wugniu.applyAffricateShorthand(setOf(dispSyl)).contains(inSyl) -> true
                        _options.usesNasalMedialShorthand && (
                            (dispSyl.startsWith("gni") && inSyl == "gn" + dispSyl.substring(3)) ||
                                (dispSyl.startsWith("nyi") && inSyl == "ny" + dispSyl.substring(3)) ||
                                (dispSyl.startsWith("ny") && inSyl == "nyi" + dispSyl.substring(2)) ||
                                (scheme == RomanizationScheme.QIAN_NAIRONG && ((dispSyl == "nyuoe" && inSyl == "nyoe") || (dispSyl == "nhyuoe" && inSyl == "nhyoe")))
                            ) -> true
                        !_options.usesNasalMedialShorthand && scheme == RomanizationScheme.YAHWE &&
                            dispSyl.startsWith("ny") && !dispSyl.startsWith("nyi") && inSyl == "nyi" + dispSyl.substring(2) -> true
                        _options.usesPalatalNasalShorthand && (
                            ((dispSyl.startsWith("gni") || dispSyl.startsWith("nyi")) && inSyl == "ni" + dispSyl.substring(3)) ||
                                (scheme == RomanizationScheme.YAHWE && dispSyl.startsWith("ny") && !dispSyl.startsWith("nyi") && inSyl == "ni" + dispSyl.substring(2))
                            ) -> true
                        scheme != RomanizationScheme.QIAN_NAIRONG -> {
                            val canonDisp = Wugniu.fromYahwe(Wugniu.indexSyllable(dispSyl))
                            val devForms = Wugniu.sonorantDevoicedForms(
                                schemeForms = setOf(dispSyl),
                                canonicalDbSyl = canonDisp,
                                scheme = scheme,
                                includeNonStandalone = !_options.toneKeyEnabled
                            )
                            devForms.contains(inSyl)
                        }
                        else -> false
                    }
                }
            }
            if (isExact) {
                e.score += 10
                exactTexts.add(e.text)
                maxExactScore = maxExactScore?.let { max(it, e.score) } ?: e.score
            }
        }

        var coarseKeys = listOf("")
        for (fs in fuzzySets) {
            val next = ArrayList<String>()
            for (pfx in coarseKeys) {
                for (f in fs) next.add(pfx + f)
            }
            coarseKeys = next.take(24)
        }

        val queryLimit = if (inputSyllables.size == 1) max(fetchCap * 4, 512) else max(fetchCap * 4, 64)
        for (ck in coarseKeys) {
            db.query(
                "SELECT text, COALESCE(simp, text), reading, score, gloss, fw_tag, source, domain, yinping FROM entry WHERE fuzzy_key = ? ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(ck), SQLiteDatabase.Value.IntVal(queryLimit))
            ) { row ->
                val e = filterAndScoreDomain(Entry(row)) ?: return@query
                if (!matchesToneRequirements(toneReqs, e.yinping)) return@query
                if (!matchesActiveAccent(inputSyllables, e.reading, e.text)) return@query
                scoreForDisplayMatch(e)
                val cur = byText[e.text]
                if (cur == null || e.score > cur.score) byText[e.text] = e
            }
        }

        if (inputSyllables.size == 1 && maxExactScore != null) {
            val fuzzyCap = maxExactScore!! - 100
            for ((k, e) in byText) {
                if (!exactTexts.contains(k) && e.score > fuzzyCap) {
                    e.score = fuzzyCap
                }
            }
        }

        var result = applyFunctionWordPreference(byText.values.sortedByDescending { it.score })
        val coinedHits = matchingCoinedEntriesLocked(inputSyllables, toneReqs)
        if (coinedHits.isNotEmpty()) {
            val seenTexts = coinedHits.mapTo(HashSet()) { it.text }
            result = coinedHits + result.filter { seenTexts.add(it.text) }
        }
        return if (limit <= standardCap) {
            val stored = if (result.size > standardCap) result.take(standardCap) else result
            wordCache.set(stored, forKey = baseCacheKey, cost = stored.size)
            if (stored.size > limit) stored.take(limit) else stored
        } else {
            val stored = if (result.size > limit) result.take(limit) else result
            wordCache.set(stored, forKey = customCacheKey, cost = stored.size)
            stored
        }
    }

    private fun matchesActiveAccent(inputSyllables: List<String>, entryReading: String, entryText: String = ""): Boolean {
        val entrySyllables = entryReading.split(" ").filter { it.isNotEmpty() }
        if (entrySyllables.size != inputSyllables.size) return false
        val entryChars = entryText.toCodePointStrings()
        val hasAlignedChars = entryChars.size == entrySyllables.size
        for (idx in inputSyllables.indices) {
            val inputSyl = inputSyllables[idx]
            val entrySyl = entrySyllables[idx]
            if (isDisallowedInputSyllable(inputSyl)) {
                return false
            }
            val allowed = acceptableInputsCache[entrySyl] ?: uncachedAcceptableInputs(entrySyl)
            if (!allowed.contains(inputSyl)) return false
            val ch = if (hasAlignedChars) entryChars[idx] else null
            if (!passesSuzhouOeEGate(inputSyl, entrySyl, ch)) return false
            if (!passesDevoicedCheckedGate(inputSyl, ch)) return false
        }
        return true
    }

    private fun rewriteLocativeLaon(text: String, reading: String, prefLaon: String): String {
        val prefChar = prefLaon.toCodePointStrings().firstOrNull() ?: return text
        val chars = text.toCodePointStrings().toMutableList()
        val syls = reading.split(" ").filter { it.isNotEmpty() }
        if (chars.size != syls.size) return text
        var changed = false
        for (i in chars.indices) {
            if (syls[i] == "laon" && (chars[i] == "浪" || chars[i] == "丄" || chars[i] == "埌" || chars[i] == "上")) {
                if (i > 0 && chars[i - 1] in setOf("勒", "拉", "來", "辣", "垃", "扗")) {
                    continue
                }
                if (chars[i] != prefChar) {
                    chars[i] = prefChar
                    changed = true
                }
            }
        }
        return if (changed) chars.joinToString("") else text
    }

    private fun rewriteFunctionWordPhrase(text: String, reading: String, opts: EngineOptions): String {
        val prefs = opts.effectivePreferredVariants
        val prefVeq = prefs["{veq}"] ?: defaultWritingByTag["{veq}"] ?: "弗"
        val prefGeq = prefs["{geq}"] ?: defaultWritingByTag["{geq}"] ?: "箇"
        val prefE = prefs["{e}"] ?: defaultWritingByTag["{e}"] ?: "埃"
        val prefGhaLi = prefs["{gha li}"] ?: defaultWritingByTag["{gha li}"] ?: "何裏"
        val prefTaq = prefs["{taeq}"] ?: defaultWritingByTag["{taeq}"] ?: "𡍲"
        val prefLaon = prefs["{laon}（上面）"] ?: prefs["{laon}"] ?: defaultWritingByTag["{laon}（上面）"] ?: defaultWritingByTag["{laon}"] ?: "丄"
        val prefVaq = prefs["{va}"] ?: defaultWritingByTag["{va}"] ?: "伐"
        val prefLau = prefs["{lau}"] ?: defaultWritingByTag["{lau}"] ?: "咾"
        val prefMeq = prefs["{meq}"] ?: defaultWritingByTag["{meq}"] ?: "末"
        val prefNon = prefs["{non}"] ?: defaultWritingByTag["{non}"] ?: "儂"
        val prefYi = prefs["{yi}"] ?: defaultWritingByTag["{yi}"] ?: "伊"
        val prefPeq = prefs["{peq}"] ?: defaultWritingByTag["{peq}"] ?: "撥"
        val prefClf = prefs["{gheq}（量詞）"] ?: defaultWritingByTag["{gheq}（量詞）"] ?: "個"
        val prefPoss = prefs["{gheq}（所屬）"] ?: prefs["{gheq}"] ?: defaultWritingByTag["{gheq}（所屬）"] ?: "个"
        val prefLeqSingle = prefs["{leq/laq}"] ?: defaultWritingByTag["{leq/laq}"] ?: "在"
        val prefLeqHe = prefs["{leq he}"] ?: defaultWritingByTag["{leq he}"] ?: "扗許"
        val prefLeqKe = prefs["{leq ke}"] ?: defaultWritingByTag["{leq ke}"] ?: "扗居"
        val prefLeqLaon = prefs["{leq laon}"] ?: defaultWritingByTag["{leq laon}"] ?: "扗丄"
        val prefLeqLaq = prefs["{leq laq}"] ?: defaultWritingByTag["{leq laq}"] ?: "垃拉"

        val allowsDativePeq = dativePeqWords.contains(text)
        val allowsLeadingYi = text.startsWith("伊𡍲") || text.startsWith("伊歇") || text.startsWith("伊頭") || text.startsWith("伊隻")

        if (prefVeq == "弗" && prefGeq == "箇" && prefE == "埃" && prefGhaLi == "何裏" &&
            prefTaq == "𡍲" && prefLaon == "丄" && prefVaq == "伐" && prefLau == "咾" &&
            prefMeq == "末" && prefNon == "儂" &&
            (prefYi == "伊" || !allowsLeadingYi) &&
            (prefPeq == "撥" || !allowsDativePeq) &&
            prefClf == "個" && prefPoss == "个" && prefLeqSingle == "在" &&
            prefLeqHe == "扗許" && prefLeqKe == "扗居" && prefLeqLaon == "扗丄" &&
            (prefLeqLaq == "垃拉" || !text.contains("垃拉"))
        ) {
            return text
        }

        val chars = text.toCodePointStrings()
        val syls = reading.split(" ").filter { it.isNotEmpty() }
        if (chars.size != syls.size) return text
        val out = StringBuilder(text.length)
        var changed = false
        var i = 0
        while (i < chars.size) {
            if (i + 1 < chars.size) {
                if (chars[i] == "何" && chars[i + 1] == "裏" && (syls[i] == "gha" || syls[i] == "a") && syls[i + 1] == "li") {
                    if (prefGhaLi != "何裏") changed = true
                    out.append(prefGhaLi)
                    i += 2
                    continue
                }
                if (chars[i] == "扗" && chars[i + 1] == "許") {
                    if (prefLeqHe != "扗許") changed = true
                    out.append(prefLeqHe)
                    i += 2
                    continue
                }
                if (chars[i] == "扗" && chars[i + 1] == "居") {
                    if (prefLeqKe != "扗居") changed = true
                    out.append(prefLeqKe)
                    i += 2
                    continue
                }
                if (chars[i] == "扗" && chars[i + 1] == "丄") {
                    if (prefLeqLaon != "扗丄") changed = true
                    out.append(prefLeqLaon)
                    i += 2
                    continue
                }
                if (chars[i] == "垃" && chars[i + 1] == "拉" && (syls[i] == "laq" || syls[i] == "leq" || syls[i] == "laeq")) {
                    if (prefLeqLaq != "垃拉") changed = true
                    out.append(prefLeqLaq)
                    i += 2
                    continue
                }
                if ((chars[i] == "箇" || chars[i] == "埃") && chars[i + 1] == "個" && syls[i + 1] == "gheq") {
                    val head = if (chars[i] == "箇") prefGeq else prefE
                    val combined = head + prefClf
                    if (combined != chars[i] + chars[i + 1]) changed = true
                    out.append(combined)
                    i += 2
                    continue
                }
            }
            val ch = chars[i]
            val syl = syls[i]
            val rep = when {
                ch == "弗" && syl == "veq" -> prefVeq
                ch == "箇" && syl == "geq" -> prefGeq
                ch == "埃" && (syl == "e" || syl == "ae") -> prefE
                ch == "𡍲" && (syl == "taeq" || syl == "taq") -> prefTaq
                ch == "丄" && syl == "laon" -> prefLaon
                ch == "伐" && (syl == "va" || syl == "vaq") -> prefVaq
                ch == "咾" && syl == "lau" -> prefLau
                ch == "末" && syl == "meq" -> prefMeq
                ch == "儂" && syl == "non" -> prefNon
                i == 0 && allowsLeadingYi && ch == "伊" && syl == "yi" -> prefYi
                allowsDativePeq && ch == "撥" && syl == "peq" -> prefPeq
                ch == "在" && (syl == "leq" || syl == "laq" || syl == "laeq" || syl == "la" || syl == "le") -> prefLeqSingle
                ch == "个" && syl == "gheq" -> prefPoss
                else -> ch
            }
            if (rep != ch) changed = true
            out.append(rep)
            i += 1
        }
        return if (changed) out.toString() else text
    }

    internal fun applyFunctionWordPreference(entries: List<Entry>): List<Entry> {
        if (entries.none { it.fwTag != null }) return entries
        val prefs = _options.effectivePreferredVariants
        val prefGeq = prefs["{geq}"] ?: defaultWritingByTag["{geq}"] ?: "箇"
        val prefE = prefs["{e}"] ?: defaultWritingByTag["{e}"] ?: "埃"
        val prefGhaLi = prefs["{gha li}"] ?: defaultWritingByTag["{gha li}"] ?: "何裏"
        val prefTaq = prefs["{taeq}"] ?: defaultWritingByTag["{taeq}"] ?: "𡍲"
        val prefLaon = prefs["{laon}（上面）"] ?: prefs["{laon}"] ?: defaultWritingByTag["{laon}（上面）"] ?: defaultWritingByTag["{laon}"] ?: "丄"
        val prefClf = prefs["{gheq}（量詞）"] ?: defaultWritingByTag["{gheq}（量詞）"] ?: "個"
        val prefPoss = prefs["{gheq}（所屬）"] ?: prefs["{gheq}"] ?: defaultWritingByTag["{gheq}（所屬）"] ?: "个"
        val prefYi = prefs["{yi}"] ?: defaultWritingByTag["{yi}"] ?: "伊"
        val prefPeq = prefs["{peq}"] ?: defaultWritingByTag["{peq}"] ?: "撥"

        val maxScoreByTag = HashMap<String, Int>()
        for (e in entries) {
            val tag = e.fwTag
            if (tag != null && tag != "{laon_loc}" && tag != "{fw_phrase}") {
                val cur = maxScoreByTag[tag]
                if (cur == null || e.score > cur) maxScoreByTag[tag] = e.score
            }
        }

        val lexicalBoostsByTag = HashMap<String, Map<String, Int>>()
        val out = ArrayList<Entry>(entries.size + 4)
        val seenText = HashSet<String>(entries.size * 2)
        for (rawEntry in entries) {
            val tag = rawEntry.fwTag
            if (tag == null) {
                if (seenText.add(rawEntry.text)) out.add(rawEntry)
                continue
            }
            val e = rawEntry.copy()
            if (isLexicalVariantTag(tag)) {
                val groupMax = maxScoreByTag[tag] ?: e.score
                val boosts = lexicalBoostsByTag.getOrPut(tag) {
                    memory.selectionPreferenceBoosts("lx:$tag")
                }
                val boost = boosts["text:${e.text}"] ?: 0
                if (boost > 0) {
                    e.score = groupMax + min(boost, 1_800)
                }
                if (seenText.add(e.text)) out.add(e)
                continue
            }
            if (tag == "{laon_loc}") {
                val rewritten = rewriteLocativeLaon(e.text, e.reading, prefLaon)
                if (rewritten != e.text) {
                    val preferredEntry = e.copy(
                        text = rewritten,
                        simp = converter.toSimplified(rewritten),
                        score = e.score + 500
                    )
                    if (seenText.add(preferredEntry.text)) out.add(preferredEntry)
                    e.score -= 500
                }
                if (seenText.add(e.text)) out.add(e)
                continue
            }
            if (tag == "{fw_phrase}") {
                val rewritten = rewriteFunctionWordPhrase(e.text, e.reading, _options)
                if (rewritten != e.text) {
                    val preferredEntry = e.copy(
                        text = rewritten,
                        simp = converter.toSimplified(rewritten),
                        score = e.score + 500
                    )
                    if (seenText.add(preferredEntry.text)) out.add(preferredEntry)
                    e.score -= 500
                }
                if (seenText.add(e.text)) out.add(e)
                continue
            }

            val groupMax = maxScoreByTag[tag] ?: e.score
            val explicit = prefs[tag]
            if (explicit != null) {
                e.score = if (e.text == explicit) groupMax else e.score - 2400
                if (seenText.add(e.text)) out.add(e)
                continue
            }
            if (tag == "{laon}") {
                e.score = if (e.text == prefLaon) groupMax else e.score - 2400
                if (seenText.add(e.text)) out.add(e)
                continue
            }
            if (tag == "{laon shian}") {
                e.score = if (e.text.startsWith(prefLaon)) groupMax else e.score - 2400
                if (seenText.add(e.text)) out.add(e)
                continue
            }
            if (tag == "{gheq}") {
                e.score = when (e.text) {
                    prefPoss -> groupMax
                    prefClf -> groupMax - 200
                    else -> e.score - 2400
                }
                if (seenText.add(e.text)) out.add(e)
                continue
            }

            var matchedCompound = false
            var penalty = 0
            when {
                tag.startsWith("{geq ") -> {
                    matchedCompound = true
                    if (!e.text.startsWith(prefGeq)) penalty += 1200
                }
                tag.startsWith("{e ") -> {
                    matchedCompound = true
                    if (!e.text.startsWith(prefE)) penalty += 1200
                }
                tag.startsWith("{gha li ") -> {
                    matchedCompound = true
                    if (!e.text.startsWith(prefGhaLi)) penalty += 1200
                }
                tag == "{yi la}" -> {
                    matchedCompound = true
                    if (!e.text.startsWith(prefYi)) penalty += 1200
                }
                tag.startsWith("{peq ") -> {
                    matchedCompound = true
                    if (!e.text.startsWith(prefPeq)) penalty += 1200
                    if (tag == "{peq yi}" && !e.text.endsWith(prefYi)) penalty += 800
                }
            }
            if (tag.endsWith(" gheq}")) {
                matchedCompound = true
                if (!e.text.endsWith(prefClf)) penalty += 800
            } else if (tag.endsWith(" taeq}")) {
                matchedCompound = true
                if (!e.text.endsWith(prefTaq)) penalty += 800
            }
            if (matchedCompound) {
                e.score = if (penalty == 0) groupMax else min(e.score, groupMax) - penalty
                if (seenText.add(e.text)) out.add(e)
                continue
            }
            defaultWritingByTag[tag]?.let { fallback ->
                e.score = if (e.text == fallback) groupMax else e.score - 2400
            }
            if (seenText.add(e.text)) out.add(e)
        }
        return out.sortedByDescending { it.score }
    }

    // MARK: - Contextual Sentence Composition (Viterbi + Collocation LM)

    internal fun contextBonus(
        prevPrev: Entry? = null,
        prev: Entry?,
        curr: Entry,
        spanLength: Int,
        isStart: Boolean,
        isEnd: Boolean = false
    ): Int {
        var bonus = 0
        if (spanLength >= 2) {
            bonus += 5_500 * (spanLength - 1)
        }
        if (isEnd && !isStart && nonFinalPureDegreeAdverbs.contains(curr.text)) {
            bonus -= 4_500
        }
        if (isStart) {
            if (pronouns.contains(curr.text)) {
                bonus += 1_500
            } else if (sentenceInitialConjunctives.contains(curr.text)) {
                bonus += 1_400
            }
        }
        val effectivePrevText = prev?.text ?: if (isStart) effectivePreviousContext else null
        if (curr.text == "得" && curr.reading == "leq") {
            if (isEnd || effectivePrevText == null) {
                bonus -= 8_500
            } else if (isStart) {
                val ctxText = effectivePreviousContext
                if (ctxText != null && isComplementTakingPredicate(ctxText)) {
                    bonus += 3_300
                }
            }
        }
        if (isEnd && spanLength == 1) {
            if (curr.fwTag == "{leq}") {
                bonus += 1_550
            } else if (sentenceFinalParticles.contains(curr.text)) {
                bonus += 1_550
            } else if (curr.fwTag == "{leq/laq}" || (curr.text == "在" && curr.reading == "leq")) {
                bonus -= 900
            }
        }
        if (prev != null) {
            if (pronouns.contains(prev.text)) {
                when {
                    demonstratives.contains(curr.text) -> bonus += 4_200
                    transitivePredicates.contains(curr.text) -> bonus += 3_200
                    commonPredicates.contains(curr.text) || complementTakingVerbs.contains(curr.text) || (isGrammaticalFunctionTag(curr.fwTag) && curr.fwTag != "{leq}") -> bonus += 2_400
                }
                if (mandarinPronouns.contains(prev.text) && (curr.text == "在" || curr.text.startsWith("在"))) {
                    bonus += 5_000
                }
                if (curr.fwTag == "{gheq}") {
                    val prefPoss = _options.preferredVariants["{gheq}（所屬）"]
                        ?: defaultWritingByTag["{gheq}（所屬）"] ?: "个"
                    if (curr.text == prefPoss) bonus += 2_000
                }
            }
            if (progressiveMarkers.contains(prev.text) &&
                !progressiveMarkers.contains(curr.text) &&
                !pureAdverbsIncompatibleWithDegree.contains(curr.text) &&
                !nonProgressivePredicates.contains(curr.text) &&
                (commonPredicates.contains(curr.text) || transitivePredicates.contains(curr.text) || interrogativeWords.contains(curr.text))
            ) {
                bonus += 3_600
            }
            if (transitivePredicates.contains(prev.text) && interrogativeWords.contains(curr.text)) {
                bonus += 4_200
            }
            if (transitivePredicates.contains(prev.text) && pronouns.contains(curr.text)) {
                bonus += 3_400
                if (wuPronouns.contains(curr.text)) bonus += 500
            }
            if (!isEnd && transitivePredicates.contains(prev.text) && classifiers.contains(curr.text)) {
                bonus += 5_600
            }
            if (pureDegreeAdverbs.contains(prev.text)) {
                if (qualitativeAdjectives.contains(curr.text)) {
                    bonus += 2_900
                } else if (pureAdverbsIncompatibleWithDegree.contains(curr.text)) {
                    bonus -= 2_200
                } else if (!isEnd && (commonPredicates.contains(curr.text) || transitivePredicates.contains(curr.text))) {
                    bonus += 1_800
                }
            } else if (degreeAndNegationAdverbs.contains(prev.text)) {
                if (qualitativeAdjectives.contains(curr.text)) {
                    bonus += 2_600
                } else if (commonPredicates.contains(curr.text) || transitivePredicates.contains(curr.text)) {
                    bonus += 2_600
                }
            }
            val prevChars = prev.text.toCodePointStrings()
            val prevTail = if (prevChars.size >= 2) prevChars.last() else prev.text
            val prevAllowsDeComplement = !isGrammaticalFunctionTag(prev.fwTag) || prev.fwTag == "{ku}"
            if (prevAllowsDeComplement && isComplementTakingPredicate(prev.text)) {
                if (curr.text == "得" && !isEnd) {
                    bonus += if (curr.reading == "leq") 3_300 else 3_200
                } else if (complementMarkers.contains(curr.text) && curr.text != "得") {
                    bonus += 1_850
                }
            } else if (!isGrammaticalFunctionTag(prev.fwTag) &&
                complementTakingVerbs.contains(prevTail) &&
                complementMarkers.contains(curr.text) &&
                curr.text != "得"
            ) {
                bonus += 1_850
            }
            if (prev.text == "得") {
                val headPred = prevPrev?.text ?: effectivePreviousContext
                val hasValidHead = headPred?.let { isComplementTakingPredicate(it) } ?: (prev.reading != "leq")
                if (hasValidHead && isValidPostDeComplement(curr, headPredicate = headPred, isEnd = isEnd)) {
                    bonus += if (prev.reading == "leq") 10_650 else 3_600
                    if (corePotentialComplementMarkers.contains(curr.text) || curr.text == "去") {
                        bonus += 2_000
                    } else if (headPred != null && motionSpeedVerbs.contains(headPred) && curr.text == "慢") {
                        bonus += 2_400
                    }
                } else if (prev.reading == "leq") {
                    bonus -= 5_000
                }
            }
            if ((prev.fwTag == "{leq}" || (prevChars.size >= 2 && prev.text.endsWith("了") && prev.reading.endsWith(" leq"))) &&
                determinersAndNumerals.contains(curr.text)
            ) {
                bonus += 2_800
            }
            if (!isGrammaticalFunctionTag(prev.fwTag) &&
                qualitativeAdjectives.contains(prev.text) &&
                !determinersAndNumerals.contains(prev.text) &&
                classifiers.contains(curr.text)
            ) {
                bonus -= 6_500
            }
            if (curr.text == "個" && curr.reading == "ku" &&
                (determinersAndNumerals.contains(prev.text) || determinersAndNumerals.contains(prevTail) || demonstratives.contains(prev.text))
            ) {
                bonus -= 8_000
            } else if ((determinersAndNumerals.contains(prev.text) || determinersAndNumerals.contains(prevTail)) &&
                classifiers.contains(curr.text)
            ) {
                bonus += 2_650
                if (curr.fwTag == "{gheq}") {
                    val prefClf = _options.preferredVariants["{gheq}（量詞）"]
                        ?: defaultWritingByTag["{gheq}（量詞）"] ?: "個"
                    if (curr.text == prefClf) bonus += 2_000
                }
            }
        }
        return bonus
    }

    private fun sentencePaths(tokens: List<Syllabifier.Token>, toneReqs: List<ToneRequirement> = emptyList()): List<SentencePath> {
        val count = tokens.size
        if (count < 1) return emptyList()
        val prevCtx = effectivePreviousContext
        val ctxSuffix = prevCtx?.let { "|ctx:$it" } ?: ""
        val pathKey = tokens.joinToString("'") { "${it.kind}:${it.text}" } + toneCacheSuffix(toneReqs) + ctxSuffix
        sentencePathsCache.get(pathKey)?.let { return it }

        val maxWordTokens = 6
        val beamSize = 5

        val best = Array(count + 1) { ArrayList<SentencePath>() }
        best[0].add(SentencePath(0, emptyList()))

        for (i in 0 until count) {
            if (best[i].isEmpty()) continue
            for (k in 1..maxWordTokens) {
                if (i + k > count) break
                val spanTokens = tokens.subList(i, i + k)
                val spanReqs = if (toneReqs.size == count) toneReqs.subList(i, i + k) else emptyList()
                val allSyllables = spanTokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
                val recallLimit = if (allSyllables) (if (k == 1) 20 else 5) else 3
                val topEntries = wordsForTokens(spanTokens, spanReqs, recallLimit)
                if (topEntries.isEmpty()) continue
                val candidatePool = if (allSyllables) topEntries else topEntries.take(2)
                val isStart = i == 0
                val isEnd = i + k == count
                for (base in best[i]) {
                    var bestStep1: Pair<Int, Entry>? = null
                    var bestStep2: Pair<Int, Entry>? = null
                    var deLeqStep: Pair<Int, Entry>? = null
                    val prevPart = base.parts.lastOrNull()
                    val prevPrevPart = if (base.parts.size >= 2) base.parts[base.parts.size - 2] else null
                    for (entry in candidatePool) {
                        val s = base.score + entry.score - segmentPenalty + contextBonus(
                            prevPrev = prevPrevPart,
                            prev = prevPart,
                            curr = entry,
                            spanLength = k,
                            isStart = isStart,
                            isEnd = isEnd
                        )
                        if (bestStep1 == null || s > bestStep1.first) {
                            bestStep2 = bestStep1
                            bestStep1 = s to entry
                        } else if (bestStep2 == null || s > bestStep2.first) {
                            bestStep2 = s to entry
                        }
                        if (!isEnd && (!isStart || prevCtx != null) && entry.text == "得" && entry.reading == "leq") {
                            val pText = prevPart?.text ?: prevCtx
                            if (pText != null && isComplementTakingPredicate(pText)) {
                                deLeqStep = s to entry
                            }
                        }
                    }
                    val stepsToEmit = ArrayList<Pair<Int, Entry>>(3)
                    bestStep1?.let { stepsToEmit.add(it) }
                    bestStep2?.let { stepsToEmit.add(it) }
                    if (deLeqStep != null && stepsToEmit.none { it.second.text == deLeqStep.second.text && it.second.reading == deLeqStep.second.reading }) {
                        stepsToEmit.add(deLeqStep)
                    }
                    for (chosen in stepsToEmit) {
                        best[i + k].add(
                            SentencePath(
                                score = chosen.first,
                                parts = base.parts + chosen.second
                            )
                        )
                    }
                }
                if (best[i + k].size > beamSize) {
                    best[i + k].sortByDescending { it.score }
                    val dedup = ArrayList<SentencePath>(beamSize + 1)
                    val seenText = HashSet<String>()
                    var pendingDeLeq: SentencePath? = null
                    for (path in best[i + k]) {
                        val joined = path.parts.joinToString("") { it.text }
                        if (!seenText.add(joined)) continue
                        if (!isEnd && pendingDeLeq == null && path.parts.lastOrNull()?.text == "得" && path.parts.lastOrNull()?.reading == "leq") {
                            pendingDeLeq = path
                        }
                        if (dedup.size < beamSize) {
                            dedup.add(path)
                        }
                    }
                    if (pendingDeLeq != null && dedup.none { it.parts.lastOrNull()?.text == "得" && it.parts.lastOrNull()?.reading == "leq" }) {
                        dedup.add(pendingDeLeq)
                    }
                    best[i + k].clear()
                    best[i + k].addAll(dedup)
                }
            }
        }

        val sortedPaths = best[count].sortedByDescending { it.score }.take(6)
        sentencePathsCache.set(sortedPaths, forKey = pathKey, cost = sortedPaths.sumOf { it.parts.size })
        return sortedPaths
    }

    private fun matchesAnyExactSegmentation(
        p: ParsedInput,
        entryReading: String,
        entryText: String
    ): Boolean {
        val resolved = resolveTokenSegmentations(p)
        if (matchesTokens(resolved.primary, entryReading, entryText)) return true
        for (alt in resolved.equalCountAlternatives) {
            if (matchesTokens(alt, entryReading, entryText)) return true
        }
        for (alt in resolved.antiGluedAlternatives) {
            if (matchesTokens(alt, entryReading, entryText)) return true
        }
        val base = resolved.displacedBaseTokens
        if (base != null && matchesTokens(base, entryReading, entryText)) return true
        if (p.letters.size <= 18) {
            val segs = activeSyllabifier.exactSyllableSegmentations(p.letters, p.forced, maxExtraSyllables = 2, limit = 12)
            for (alt in segs) {
                if (alt.none { isDisallowedInputSyllable(it.text) } && matchesTokens(alt, entryReading, entryText)) {
                    return true
                }
            }
        }
        return false
    }

    private fun resolveTokenSegmentations(p: ParsedInput): ResolvedTokenSegmentations {
        val ctxSuffix = effectivePreviousContext?.let { "|ctx:$it" } ?: ""
        val key = p.rawString + ctxSuffix
        tokenChoiceCache[key]?.let { return it }

        val defaultTokens = activeSyllabifier.segment(p.letters, p.forced).tokens
        if (p.letters.size !in 2..18 || defaultTokens.isEmpty()) {
            return ResolvedTokenSegmentations(primary = defaultTokens)
        }

        var completePrefixCount = 0
        while (completePrefixCount < defaultTokens.size &&
            defaultTokens[completePrefixCount].kind == Syllabifier.Token.Kind.SYLLABLE
        ) {
            completePrefixCount += 1
        }
        if (completePrefixCount < 1) {
            return ResolvedTokenSegmentations(primary = defaultTokens)
        }

        val completeEnd = defaultTokens[completePrefixCount - 1].end
        if (completeEnd < 2) {
            return ResolvedTokenSegmentations(primary = defaultTokens)
        }
        val tailTokens = defaultTokens.drop(completePrefixCount)
        val prefixForced = p.forced.filterTo(HashSet()) { it in 1 until completeEnd }
        val rawPrefixSegs = activeSyllabifier.exactSyllableSegmentations(
            p.letters.subList(0, completeEnd),
            prefixForced,
            maxExtraSyllables = 2,
            limit = 12
        )
        val allCandidates: List<List<Syllabifier.Token>> = if (rawPrefixSegs.isEmpty()) {
            listOf(defaultTokens)
        } else {
            rawPrefixSegs.map { it + tailTokens }
        }

        val nasalAliases = setOf("mh", "nh", "nk")
        val defaultUsesAlias = defaultTokens.any { nasalAliases.contains(it.text) }
        val defaultDevoicedStarts = defaultTokens
            .filter { Wugniu.isNonStandaloneSonorantDevoiced(it.text, _options.scheme) }
            .mapTo(HashSet()) { it.start }
        val defaultBoundaries = defaultTokens.mapTo(HashSet()) { it.end }
        val whole = p.letterString(0, p.letters.size)

        fun isAllowedAlt(alt: List<Syllabifier.Token>): Boolean {
            if (!defaultUsesAlias && alt.any { nasalAliases.contains(it.text) }) return false
            if (alt.any { isDisallowedInputSyllable(it.text) }) return false
            if (alt.size > defaultTokens.size) {
                if (alt.any {
                        Wugniu.isNonStandaloneSonorantDevoiced(it.text, _options.scheme) &&
                            !defaultDevoicedStarts.contains(it.start)
                    }
                ) {
                    return false
                }
                if (defaultTokens.size == 1 && alt.size == 2) {
                    val s0 = alt[0].text
                    val s1 = alt[1].text
                    if (s0 == "m" || s0 == "n" || s1 == "m" || s1 == "n") return false
                }
            }
            return true
        }

        fun scoreSegmentationWithTop(seq: List<Syllabifier.Token>): Triple<Int, Int, String?> {
            val reqs = toneRequirements(seq, p.tone1Ends)
            val coined = if (tailTokens.isEmpty()) matchingCoinedEntriesLocked(seq, reqs) else emptyList()
            val exact = wordsForTokens(seq, reqs, 8, whole, allowSelectionBoost = true)
            val coinedTop = coined.firstOrNull()?.score ?: 0
            val exactWordTop = exact.firstOrNull()?.score ?: 0
            val exactTop = max(coinedTop, exactWordTop)
            val topText = if (coinedTop >= exactWordTop && coined.isNotEmpty()) {
                coined.firstOrNull()?.text
            } else {
                exact.firstOrNull()?.text
            }
            val k = seq.size
            val wholeWordScore = if (exactTop > 0) {
                exactTop - segmentPenalty + if (k >= 2) 5_500 * (k - 1) else 0
            } else {
                Int.MIN_VALUE / 4
            }
            val pathScore = if (k >= 2) sentencePaths(seq, reqs).firstOrNull()?.score ?: wholeWordScore else wholeWordScore
            return Triple(max(wholeWordScore, pathScore), exactTop, topText)
        }

        val sameCountAlts = allCandidates.filter { it.size == defaultTokens.size && isAllowedAlt(it) }
        var bestSameSeq: List<Syllabifier.Token>? = null
        var bestSameScore = Int.MIN_VALUE / 4
        var bestSameExactTop = 0
        var bestSameTopText: String? = null
        val defaultEnds = defaultTokens.map { it.end }

        for (alt in sameCountAlts) {
            val (bScore, exTop, tText) = scoreSegmentationWithTop(alt)
            if (bestSameSeq == null ||
                bScore > bestSameScore ||
                (bScore == bestSameScore && alt.map { it.end } == defaultEnds)
            ) {
                bestSameSeq = alt
                bestSameScore = bScore
                bestSameExactTop = exTop
                bestSameTopText = tText
            }
        }

        data class ScoredAntiGlued(
            val tokens: List<Syllabifier.Token>,
            val normScore: Int,
            val exactTopScore: Int,
            val topText: String?
        )

        val validAntiGlued = ArrayList<ScoredAntiGlued>()
        for (alt in allCandidates) {
            if (alt.size <= defaultTokens.size || !isAllowedAlt(alt)) continue
            val extraSyls = alt.size - defaultTokens.size
            val extraBounds = alt.map { it.end }.filter { !defaultBoundaries.contains(it) }
            if (extraBounds.isEmpty()) continue
            val altReqs = toneRequirements(alt, p.tone1Ends)

            val coined = if (tailTokens.isEmpty()) matchingCoinedEntriesLocked(alt, altReqs) else emptyList()
            val exact = if (tailTokens.isEmpty()) {
                wordsForTokens(alt, altReqs, 8, whole, allowSelectionBoost = true).filter { e ->
                    e.text.codePointLen() == alt.size &&
                        e.score >= 4_200 &&
                        !(defaultTokens.size == 1 && e.text.toCodePointStrings().lastOrNull()?.let { modalExclamationSuffixes.contains(it) } == true)
                }
            } else {
                emptyList()
            }
            val coinedTop = coined.firstOrNull()?.score ?: 0
            val exactWordTop = exact.firstOrNull()?.score ?: 0
            val exactTop = max(coinedTop, exactWordTop)
            val topText = if (coinedTop >= exactWordTop && coined.isNotEmpty()) {
                coined.firstOrNull()?.text
            } else {
                exact.firstOrNull()?.text
            }
            var bridgedBestRaw: Int? = if (exactTop > 0) {
                exactTop - segmentPenalty + 5_500 * max(0, alt.size - 1)
            } else {
                null
            }
            if (alt.size >= 3) {
                val paths = sentencePaths(alt, altReqs)
                val bridgedPath = paths.firstOrNull { sentencePathBridgesExtraBoundaries(it, alt, extraBounds) }
                if (bridgedPath != null) {
                    bridgedBestRaw = max(bridgedBestRaw ?: (Int.MIN_VALUE / 4), bridgedPath.score)
                }
            }
            if (bridgedBestRaw != null) {
                validAntiGlued.add(
                    ScoredAntiGlued(
                        tokens = alt,
                        normScore = bridgedBestRaw - 5_500 * extraSyls,
                        exactTopScore = exactTop,
                        topText = topText
                    )
                )
            }
        }
        validAntiGlued.sortByDescending { it.normScore }

        val selBoosts = if (tailTokens.isEmpty()) memory.selectionPreferenceBoosts(whole) else emptyMap()
        val chosen: List<Syllabifier.Token>
        var displacedBase: List<Syllabifier.Token>? = null
        if (bestSameSeq != null) {
            val topAnti = validAntiGlued.firstOrNull()
            if (topAnti != null) {
                val sameSelBoost = bestSameTopText?.let { selBoosts["text:$it"] } ?: 0
                val antiSelBoost = topAnti.topText?.let { selBoosts["text:$it"] } ?: 0
                val shouldPromoteAnti = if (defaultTokens.size == 1) {
                    (antiSelBoost > sameSelBoost && topAnti.exactTopScore + antiSelBoost >= bestSameExactTop) ||
                        (bestSameExactTop < 7_500 && topAnti.exactTopScore > bestSameExactTop) ||
                        topAnti.exactTopScore > bestSameExactTop + 800
                } else {
                    (antiSelBoost > sameSelBoost && antiSelBoost > 0) ||
                        (bestSameExactTop == 0 && topAnti.normScore > bestSameScore)
                }
                if (shouldPromoteAnti) {
                    displacedBase = bestSameSeq
                    chosen = topAnti.tokens
                } else {
                    chosen = bestSameSeq
                }
            } else {
                chosen = bestSameSeq
            }
        } else if (validAntiGlued.isNotEmpty()) {
            chosen = validAntiGlued[0].tokens
        } else {
            chosen = defaultTokens
        }

        val finalEqualAlts = sameCountAlts.filter { it != chosen && it != displacedBase }
        val finalAntiAlts = validAntiGlued.map { it.tokens }.filter { it != chosen }
        val resolved = ResolvedTokenSegmentations(
            primary = chosen,
            equalCountAlternatives = finalEqualAlts,
            antiGluedAlternatives = finalAntiAlts,
            displacedBaseTokens = displacedBase
        )
        if (tokenChoiceCache.size > 2048) tokenChoiceCache.clear()
        tokenChoiceCache[key] = resolved
        return resolved
    }

    private fun disambiguatedTokens(p: ParsedInput): List<Syllabifier.Token> =
        resolveTokenSegmentations(p).primary

    // MARK: - R4 High-Confidence English Recognition, Prefix Completion & Next-Word Prediction

    internal fun lookupEnglishWordLocked(rawKey: String, minLength: Int = 2): EnglishHit? {
        if (!hasEnglishTable || rawKey.length !in minLength..24 ||
            !rawKey.all { it in 'a'..'z' || it in '0'..'9' } ||
            !rawKey.any { it in 'a'..'z' }
        ) {
            return null
        }
        var found: EnglishHit? = null
        try {
            db.query(
                "SELECT COALESCE(text, key), rank FROM english WHERE key = ? LIMIT 1",
                listOf(SQLiteDatabase.Value.Text(rawKey))
            ) { row ->
                val disp = row.string(0)
                val rank = row.int(1)
                val special = (disp != rawKey && rank <= 6_000) || canonicalSpecialEnglishKeys.contains(rawKey)
                found = EnglishHit(key = rawKey, display = disp, rank = rank, isCanonicalSpecial = special)
            }
        } catch (_: Throwable) {}
        return found
    }

    internal fun lookupEnglishPrefixLocked(rawPrefix: String, excludingExact: Boolean, limit: Int): List<EnglishHit> {
        if (!hasEnglishTable || limit <= 0 || rawPrefix.length !in 2..20 ||
            !rawPrefix.all { it in 'a'..'z' || it in '0'..'9' } ||
            !rawPrefix.any { it in 'a'..'z' }
        ) {
            return emptyList()
        }
        val lastCode = rawPrefix.last().code
        if (lastCode >= Char.MAX_VALUE.code) return emptyList()
        val cacheKey = "$rawPrefix|${if (excludingExact) 1 else 0}"
        englishPrefixCache.get(cacheKey)?.let { cached ->
            return cached.take(limit)
        }
        val upperKey = rawPrefix.dropLast(1) + (lastCode + 1).toChar()
        val prefixLen = rawPrefix.length
        val hits = ArrayList<EnglishHit>()
        try {
            db.query(
                "SELECT key, COALESCE(text, key), rank FROM english WHERE key >= ? AND key < ?",
                listOf(SQLiteDatabase.Value.Text(rawPrefix), SQLiteDatabase.Value.Text(upperKey))
            ) { row ->
                val key = row.string(0)
                if (excludingExact && key == rawPrefix) return@query
                val disp = row.string(1)
                val rank = row.int(2)
                val special = (disp != key && rank <= 6_000) || canonicalSpecialEnglishKeys.contains(key)
                hits.add(EnglishHit(key = key, display = disp, rank = rank, isCanonicalSpecial = special))
            }
        } catch (_: Throwable) {}
        hits.sortWith { lhs, rhs ->
            val lScore = lhs.rank + max(0, lhs.key.length - prefixLen) * 105 -
                (if (lhs.isCanonicalSpecial && lhs.key.length <= prefixLen + 2) 120 else 0)
            val rScore = rhs.rank + max(0, rhs.key.length - prefixLen) * 105 -
                (if (rhs.isCanonicalSpecial && rhs.key.length <= prefixLen + 2) 120 else 0)
            if (lScore != rScore) lScore.compareTo(rScore) else lhs.rank.compareTo(rhs.rank)
        }
        val capped = hits.take(max(limit, 16))
        englishPrefixCache.set(capped, forKey = cacheKey, cost = max(1, capped.size))
        return capped.take(limit)
    }

    internal fun lookupEnglishT9WordsLocked(digits: String, limit: Int = 3): List<EnglishHit> {
        if (!hasEnglishTable || digits.length !in 4..18 || !digits.all { it in '2'..'9' }) {
            return emptyList()
        }
        val out = ArrayList<EnglishHit>(limit)
        try {
            db.query(
                "SELECT COALESCE(text, key), key, rank FROM english WHERE t9_key = ? ORDER BY rank ASC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(digits), SQLiteDatabase.Value.IntVal(limit))
            ) { row ->
                val disp = row.string(0)
                val key = row.string(1)
                val rank = row.int(2)
                val special = (disp != key && rank <= 6_000) || canonicalSpecialEnglishKeys.contains(key)
                out.add(EnglishHit(key = key, display = disp, rank = rank, isCanonicalSpecial = special))
            }
        } catch (_: Throwable) {}
        return out
    }

    internal fun lookupEnglishT9PrefixLocked(digits: String, limit: Int = 2): List<EnglishHit> {
        if (!hasEnglishTable || limit <= 0 || digits.length !in 5..16 || !digits.all { it in '2'..'9' }) {
            return emptyList()
        }
        val lastCode = digits.last().code
        val upperDigits = digits.dropLast(1) + (lastCode + 1).toChar()
        val dLen = digits.length
        val hits = ArrayList<EnglishHit>()
        try {
            db.query(
                "SELECT COALESCE(text, key), key, rank FROM english WHERE t9_key > ? AND t9_key < ?",
                listOf(SQLiteDatabase.Value.Text(digits), SQLiteDatabase.Value.Text(upperDigits))
            ) { row ->
                val rank = row.int(2)
                if (rank > 2_500) return@query
                val disp = row.string(0)
                val key = row.string(1)
                if (key.length > dLen + 5) return@query
                val special = (disp != key && rank <= 6_000) || canonicalSpecialEnglishKeys.contains(key)
                hits.add(EnglishHit(key = key, display = disp, rank = rank, isCanonicalSpecial = special))
            }
        } catch (_: Throwable) {}
        hits.sortWith { lhs, rhs ->
            val lScore = lhs.rank + max(0, lhs.key.length - dLen) * 60
            val rScore = rhs.rank + max(0, rhs.key.length - dLen) * 60
            lScore.compareTo(rScore)
        }
        return hits.take(limit)
    }

    override fun englishCompletions(input: String, limit: Int): List<Candidate> {
        if (limit <= 0 || input.isEmpty() || input.length > 24) return emptyList()
        if (!input.all { it.code < 128 && (it.isLetter() || it.isDigit() || it == '\'') }) {
            return emptyList()
        }
        val hasApostrophe = input.contains('\'')
        val normKey = input.lowercase().replace("'", "")
        if (normKey.isEmpty() || !normKey.any { it in 'a'..'z' }) {
            return emptyList()
        }
        val lettersOnly = input.filter { it.isLetter() }
        val isAllCaps = lettersOnly.length >= 2 && lettersOnly.all { it.isUpperCase() }
        val isTitleCase = !isAllCaps && input.first().isUpperCase()

        return lock.withLock {
            val out = ArrayList<Candidate>(min(limit, 36))
            val seen = HashSet<String>()

            fun appendWord(rawDisplay: String) {
                val shaped = applyUserEnglishCasing(rawDisplay, isAllCaps = isAllCaps, isTitleCase = isTitleCase)
                if (!seen.add(shaped)) return
                out.add(
                    Candidate(
                        text = shaped,
                        traditionalText = shaped,
                        reading = shaped,
                        matchedInput = input,
                        kind = CandidateKind.English
                    )
                )
            }

            if (normKey.length == 1) {
                val ch = normKey[0]
                if (hasApostrophe && ch == 'i') {
                    for (w in listOf("I'm", "I'll", "I've", "I'd")) appendWord(w)
                }
                topSingleLetterEnglishWords[ch]?.let { seeds ->
                    for (w in seeds) {
                        appendWord(w)
                        if (out.size >= limit) return@withLock out
                    }
                }
                return@withLock out
            }

            // 1. 精確命中與同鍵縮略詞／大寫縮寫並存項
            val exactHit = lookupEnglishWordLocked(normKey, minLength = 2)
            val alternates = alternateEnglishForms[normKey].orEmpty()
            if (hasApostrophe) {
                for (alt in alternates) if (alt.contains('\'')) appendWord(alt)
                if (exactHit != null) appendWord(exactHit.display)
                for (alt in alternates) if (!alt.contains('\'')) appendWord(alt)
            } else {
                if (exactHit != null) appendWord(exactHit.display)
                for (alt in alternates) appendWord(alt)
            }

            // 2. 前綴補全預測
            if (out.size < limit) {
                val prefixes = lookupEnglishPrefixLocked(normKey, excludingExact = true, limit = limit * 2)
                if (hasApostrophe) {
                    for (p in prefixes) {
                        if (p.display.contains('\'')) {
                            appendWord(p.display)
                            if (out.size >= limit) return@withLock out
                        }
                    }
                }
                for (p in prefixes) {
                    appendWord(p.display)
                    if (out.size >= limit) return@withLock out
                }
            }

            // 3. 輕量拼寫容錯（常見拼寫錯誤表 ＋ 相鄰雙字母換位糾錯）
            if (out.isEmpty() && normKey.length >= 3) {
                commonEnglishTypos[normKey]?.let { appendWord(it) }
                val chars = normKey.toCharArray()
                for (i in 0 until chars.size - 1) {
                    if (chars[i] == chars[i + 1]) continue
                    val swapped = chars.copyOf()
                    val tmp = swapped[i]
                    swapped[i] = swapped[i + 1]
                    swapped[i + 1] = tmp
                    val probe = String(swapped)
                    val hit = lookupEnglishWordLocked(probe, minLength = 3)
                    if (hit != null && (hit.rank <= 8_000 || hit.isCanonicalSpecial)) {
                        appendWord(hit.display)
                        if (out.size >= limit) break
                    }
                }
            }

            out.take(limit)
        }
    }

    override fun englishNextWordPredictions(previousWord: String, limit: Int): List<Candidate> {
        if (limit <= 0) return emptyList()
        val clean = previousWord.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        val nextWords = englishNextWordMap[clean] ?: return emptyList()
        return nextWords.take(limit).map { w ->
            Candidate(
                text = w,
                traditionalText = w,
                reading = w,
                matchedInput = "",
                kind = CandidateKind.English
            )
        }
    }

    private fun hasUnambiguousEnglishPrefixLocked(
        parsed: ParsedInput,
        wuTokens: List<Syllabifier.Token>,
        mandarinTokens: List<Syllabifier.Token>,
        literalExactTopScore: Int,
        hasSharpTouch: Boolean
    ): Boolean {
        val n = parsed.letters.size
        val activeTokens = if (_options.isMandarinMode) mandarinTokens else wuTokens
        val hasPartialFailure = activeTokens.any { it.kind == Syllabifier.Token.Kind.PARTIAL }
        val isPureInitialAcronym = activeTokens.size == n && activeTokens.all { it.kind == Syllabifier.Token.Kind.INITIAL }
        val initialCount = activeTokens.count { it.kind == Syllabifier.Token.Kind.INITIAL }
        if (parsed.tone1Ends.isNotEmpty() || parsed.apostropheEnds.isNotEmpty() ||
            !(n in 4..20 || (n == 3 && (hasPartialFailure || (!isPureInitialAcronym && initialCount >= 2)))) ||
            literalExactTopScore != 0 || hasSharpTouch
        ) {
            return false
        }
        val isPureWu = wuTokens.isNotEmpty() && wuTokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        val isPureMd = mandarinTokens.isNotEmpty() && mandarinTokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        if (isPureWu || isPureMd) return false
        val whole = parsed.letterString(0, n)
        if (maxChineseAcronymScoreLocked(whole) >= 7_500) return false
        val topPref = lookupEnglishPrefixLocked(whole, excludingExact = false, limit = 1).firstOrNull() ?: return false
        if (n == 3) {
            return topPref.isCanonicalSpecial && topPref.rank <= 1_800
        }
        return topPref.rank <= 2_500 || topPref.isCanonicalSpecial
    }

    private fun promotedEnglishContinuationCandidatesLocked(whole: String, fullRaw: String, limit: Int): List<Candidate> {
        if (whole.length !in 3..18) return emptyList()
        val prefixes = lookupEnglishPrefixLocked(whole, excludingExact = true, limit = limit + 2)
        val out = ArrayList<Candidate>(limit)
        for (hit in prefixes) {
            if (hit.rank > 3_500 && !hit.isCanonicalSpecial) continue
            out.add(
                Candidate(
                    text = hit.display,
                    traditionalText = hit.display,
                    reading = hit.display,
                    matchedInput = fullRaw,
                    kind = CandidateKind.English
                )
            )
            if (out.size >= limit) break
        }
        return out
    }

    private fun appendMixedEnglishPrefixesLocked(
        parsed: ParsedInput,
        wuTokens: List<Syllabifier.Token>,
        mandarinTokens: List<Syllabifier.Token>,
        coinedCount: Int,
        exactWuTopScore: Int,
        exactMandarinTopScore: Int,
        hasSharpTouch: Boolean,
        out: ArrayList<Candidate>,
        seen: HashSet<String>,
        pinnedHeadCount: Int
    ): Int {
        val n = parsed.letters.size
        if (parsed.tone1Ends.isNotEmpty() || parsed.apostropheEnds.isNotEmpty() ||
            n !in 3..20 || coinedCount != 0 || hasSharpTouch
        ) {
            return pinnedHeadCount
        }
        val whole = parsed.letterString(0, n)
        val fullRaw = parsed.rawString
        val activeTokens = if (_options.isMandarinMode) mandarinTokens else wuTokens
        val isPureActive = activeTokens.isNotEmpty() && activeTokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        val hasPartialFailure = activeTokens.any { it.kind == Syllabifier.Token.Kind.PARTIAL }
        val activeExactScore = if (_options.isMandarinMode) exactMandarinTopScore else exactWuTopScore
        val fullChineseCount = out.takeWhile { it.matchedInput == fullRaw && !it.isEmoji }.size

        if (isPureActive && (fullChineseCount > 0 || activeExactScore >= 4_500)) {
            return pinnedHeadCount
        }

        val isPureInitialAcronym = activeTokens.size == n && activeTokens.all { it.kind == Syllabifier.Token.Kind.INITIAL }
        val initialCount = activeTokens.count { it.kind == Syllabifier.Token.Kind.INITIAL }
        val hasNonFinalInitial = activeTokens.dropLast(1).any { it.kind == Syllabifier.Token.Kind.INITIAL }
        val acronymScore = maxChineseAcronymScoreLocked(whole)
        val isFragmentedStitchedNoise = activeExactScore == 0 &&
            acronymScore < 7_500 &&
            (hasPartialFailure || (n >= 3 && !isPureInitialAcronym && (initialCount >= 2 || hasNonFinalInitial)))

        val requireCuratedSpecialOnly = !isFragmentedStitchedNoise && !hasPartialFailure &&
            fullChineseCount > 0 && activeTokens.lastOrNull()?.kind == Syllabifier.Token.Kind.INITIAL

        val maxAllowedRank = if (n == 3) 2_200 else 5_000
        val rawHits = lookupEnglishPrefixLocked(whole, excludingExact = true, limit = 4)
        val fresh = ArrayList<Candidate>(2)
        for (hit in rawHits) {
            if (requireCuratedSpecialOnly && !(hit.isCanonicalSpecial && hit.rank <= 2_000 && hit.key.length <= n + 4)) {
                continue
            }
            if (hit.rank > maxAllowedRank && !hit.isCanonicalSpecial) continue
            if (hit.key.length > n + 8) continue
            if (seen.contains(hit.display)) continue
            fresh.add(
                Candidate(
                    text = hit.display,
                    traditionalText = hit.display,
                    reading = hit.display,
                    matchedInput = fullRaw,
                    kind = CandidateKind.English
                )
            )
            if (fresh.size >= 2) break
        }
        if (fresh.isEmpty()) return pinnedHeadCount

        val insertAt = if (isFragmentedStitchedNoise) 0 else min(fullChineseCount, min(2, out.size))
        out.addAll(insertAt, fresh)
        for (c in fresh) {
            seen.add(c.text)
        }
        return max(pinnedHeadCount, min(insertAt + fresh.size, out.size))
    }

    private fun maxChineseAcronymScoreLocked(whole: String): Int {
        if (whole.length !in 2..6) return 0
        var maxScore = 0
        if (!_options.isMandarinMode) {
            try {
                db.query(
                    "SELECT score, source, domain FROM entry WHERE initials = ? AND syllable_count = ? ORDER BY score DESC LIMIT 4",
                    listOf(SQLiteDatabase.Value.Text(whole), SQLiteDatabase.Value.IntVal(whole.length))
                ) { row ->
                    val probe = Entry(
                        text = "",
                        simp = "",
                        reading = "",
                        score = row.int(0),
                        gloss = null,
                        fwTag = null,
                        source = row.string(1),
                        domain = row.optionalString(2)
                    )
                    filterAndScoreDomain(probe)?.let { filtered ->
                        maxScore = max(maxScore, filtered.score)
                    }
                }
            } catch (_: Throwable) {}
        } else {
            val domainClause = mandarinDomainSQLClause()
            try {
                db.query(
                    "SELECT score, pinyin, domain FROM mandarin WHERE initials = ? $domainClause ORDER BY score DESC LIMIT 4",
                    listOf(SQLiteDatabase.Value.Text(whole))
                ) { row ->
                    val py = row.string(1)
                    if (py.split(" ").count { it.isNotEmpty() } != whole.length) return@query
                    filterAndScoreMandarinDomain(score = row.int(0), domain = row.optionalString(2))?.let { sc ->
                        maxScore = max(maxScore, sc)
                    }
                }
            } catch (_: Throwable) {}
        }
        return maxScore
    }

    private fun evaluateEnglishGateLocked(
        parsed: ParsedInput,
        wuTokens: List<Syllabifier.Token>,
        mandarinTokens: List<Syllabifier.Token>,
        coinedCount: Int,
        exactWuCount: Int,
        exactWuTopScore: Int,
        exactMandarinCount: Int,
        exactMandarinTopScore: Int,
        hasSharpTouch: Boolean
    ): Pair<Candidate, Boolean>? {
        if (parsed.tone1Ends.isNotEmpty() || parsed.apostropheEnds.isNotEmpty() || parsed.letters.size !in 2..24) {
            return null
        }
        val whole = parsed.letterString(0, parsed.letters.size)
        val hit = lookupEnglishWordLocked(whole) ?: return null
        val fullRaw = parsed.rawString
        val cand = Candidate(
            text = hit.display,
            traditionalText = hit.display,
            reading = hit.display,
            matchedInput = fullRaw,
            kind = CandidateKind.English
        )

        val n = whole.length
        val isCuratedTwoLetter = n == 2 && curatedTwoLetterEnglishKeys.contains(whole)
        val allowSecondary = n >= 3 || isCuratedTwoLetter
        val isCuratedSpecial = canonicalSpecialEnglishKeys.contains(whole)
        val activeChineseTopScore = if (_options.isMandarinMode) exactMandarinTopScore else exactWuTopScore
        val exactThreshold = if (isCuratedSpecial && n >= 3) 8_000 else 6_500
        val lengthAllowed = n >= 4 || whole == "ok" || (n == 3 && (hit.rank <= 3_000 || hit.isCanonicalSpecial))
        val rankAllowed = hit.rank <= 8_000 || hit.isCanonicalSpecial
        if (!lengthAllowed || !rankAllowed ||
            coinedCount != 0 ||
            exactWuTopScore >= exactThreshold ||
            exactMandarinTopScore >= exactThreshold ||
            hasSharpTouch
        ) {
            return if (allowSecondary) (cand to false) else null
        }

        val isSingleWuSyl = wuTokens.size == 1 && wuTokens[0].kind == Syllabifier.Token.Kind.SYLLABLE
        val isSingleMdSyl = mandarinTokens.size == 1 && mandarinTokens[0].kind == Syllabifier.Token.Kind.SYLLABLE
        val blockedBySingleSyl = if (_options.isMandarinMode) {
            isSingleMdSyl || (!isCuratedSpecial && isSingleWuSyl)
        } else {
            isSingleWuSyl || isSingleMdSyl
        }
        if (blockedBySingleSyl) {
            return if (allowSecondary) (cand to false) else null
        }

        val isPureWu = wuTokens.isNotEmpty() && wuTokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        val isPureMd = mandarinTokens.isNotEmpty() && mandarinTokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        val acronymScore = maxChineseAcronymScoreLocked(whole)
        if (acronymScore >= 8_000) {
            return if (allowSecondary) (cand to false) else null
        }

        if (isPureWu || isPureMd) {
            if ((isCuratedSpecial && n >= 3 && activeChineseTopScore < 8_000) ||
                (hit.isCanonicalSpecial && !isPureMd && exactWuCount == 0 && exactMandarinCount == 0)
            ) {
                return cand to true
            }
            return if (allowSecondary) (cand to false) else null
        }

        return cand to true
    }

    // MARK: - Mandarin Multi-Word Sentence Composition, Reverse Lookup & Idiomatic Coining

    private fun matchesMandarinTokens(tokens: List<Syllabifier.Token>, pinyin: String): Boolean {
        val syls = pinyin.split(" ").filter { it.isNotEmpty() }
        if (syls.size != tokens.size) return false
        for (i in tokens.indices) {
            val tok = tokens[i]
            val syl = syls[i]
            when (tok.kind) {
                Syllabifier.Token.Kind.SYLLABLE -> if (syl != tok.text) return false
                Syllabifier.Token.Kind.INITIAL, Syllabifier.Token.Kind.PARTIAL -> if (!syl.startsWith(tok.text)) return false
            }
        }
        return true
    }

    private fun mandarinWordsForTokens(tokens: List<Syllabifier.Token>, limit: Int = 24): List<MandarinPart> {
        if (tokens.isEmpty()) return emptyList()
        val k = tokens.size
        val standardCap = if (k == 1) 256 else 32
        val cacheKey = tokens.joinToString(" ") { "${if (it.kind == Syllabifier.Token.Kind.SYLLABLE) "=" else "^"}${it.text}" }
        if (limit <= standardCap) {
            mandarinWordCache.get(cacheKey)?.let { cached ->
                return if (cached.size > limit) cached.take(limit) else cached
            }
        }

        val allComplete = tokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }
        val hasEnabledDomains = _options.enabledDomains.isNotEmpty()
        val domainClause = mandarinDomainSQLClause()

        if (allComplete) {
            val key = tokens.joinToString("") { it.text }
            val exactLimit = if (k == 1) max(limit * 2, 256) else max(limit * 2, 64)
            val byText = HashMap<String, MandarinPart>()
            val ordered = ArrayList<MandarinPart>()
            db.query(
                "SELECT text, COALESCE(simp, text), pinyin, score, domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? ${if (k == 1) "AND domain IS NULL" else domainClause} ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(key), SQLiteDatabase.Value.IntVal(exactLimit))
            ) { row ->
                val t = row.string(0)
                val py = row.string(2)
                if (py.split(" ").count { it.isNotEmpty() } != k) return@query
                val sc = filterAndScoreMandarinDomain(score = row.int(3), domain = row.optionalString(4))
                    ?: return@query
                val part = MandarinPart(t, row.string(1), py, sc)
                val existing = byText[t]
                if (existing != null) {
                    if (sc > existing.score) {
                        byText[t] = part
                    }
                } else {
                    byText[t] = part
                    ordered.add(part)
                }
            }
            val res = if (hasEnabledDomains && k >= 2) {
                byText.values.sortedByDescending { it.score }
            } else {
                ordered
            }
            if (limit <= standardCap) {
                val stored = if (res.size > standardCap) res.take(standardCap) else res
                mandarinWordCache.set(stored, forKey = cacheKey, cost = max(1, stored.size))
            }
            return if (res.size > limit) res.take(limit) else res
        }

        if (k == 1) {
            val prefix = tokens[0].text
            val ordered = ArrayList<MandarinPart>()
            val seen = HashSet<String>()
            val firstChar = prefix.firstOrNull()?.toString() ?: ""
            if (firstChar.isNotEmpty()) {
                val scanCap = if (prefix.length == 1) max(limit * 2, 256) else max(limit * 6, 512)
                db.query(
                    "SELECT text, COALESCE(simp, text), pinyin, score FROM mandarin WHERE initials = ? AND domain IS NULL ORDER BY score DESC LIMIT ?",
                    listOf(SQLiteDatabase.Value.Text(firstChar), SQLiteDatabase.Value.IntVal(scanCap))
                ) { row ->
                    val t = row.string(0)
                    val py = row.string(2)
                    if (!py.contains(' ') && py.startsWith(prefix) && seen.add(t)) {
                        ordered.add(MandarinPart(t, row.string(1), py, row.int(3)))
                    }
                }
            }
            if (limit <= standardCap) {
                val stored = if (ordered.size > standardCap) ordered.take(standardCap) else ordered
                mandarinWordCache.set(stored, forKey = cacheKey, cost = max(1, stored.size))
            }
            return if (ordered.size > limit) ordered.take(limit) else ordered
        }

        if (k <= 6) {
            val initKey = tokens.mapNotNull { it.text.firstOrNull() }.joinToString("")
            if (initKey.length != k) return emptyList()
            val leadingCount = tokens.takeWhile { it.kind == Syllabifier.Token.Kind.SYLLABLE }.size
            val scanCap = if (leadingCount == k - 1) max(limit * 10, 320) else max(limit * 8, 224)
            val byText = HashMap<String, MandarinPart>()
            db.query(
                "SELECT text, COALESCE(simp, text), pinyin, score, domain FROM mandarin WHERE initials = ? $domainClause ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(initKey), SQLiteDatabase.Value.IntVal(scanCap))
            ) { row ->
                val t = row.string(0)
                val py = row.string(2)
                if (!matchesMandarinTokens(tokens, py)) return@query
                val sc = filterAndScoreMandarinDomain(score = row.int(3), domain = row.optionalString(4))
                    ?: return@query
                val cur = byText[t]
                if (cur == null || sc > cur.score) {
                    byText[t] = MandarinPart(t, row.string(1), py, sc)
                }
            }
            val sorted = byText.values.sortedByDescending { it.score }
            if (limit <= standardCap) {
                val stored = if (sorted.size > standardCap) sorted.take(standardCap) else sorted
                mandarinWordCache.set(stored, forKey = cacheKey, cost = max(1, stored.size))
            }
            return if (sorted.size > limit) sorted.take(limit) else sorted
        }

        return emptyList()
    }

    private fun mandarinSentencePaths(tokens: List<Syllabifier.Token>): List<MandarinPath> {
        val count = tokens.size
        if (count !in 2..12) return emptyList()
        val cacheKey = tokens.joinToString(" ") { "${if (it.kind == Syllabifier.Token.Kind.SYLLABLE) "=" else "^"}${it.text}" }
        mandarinSentencePathsCache.get(cacheKey)?.let { return it }
        val maxSpan = min(6, count)
        val beamSize = 3
        val best = Array(count + 1) { ArrayList<MandarinPath>() }
        best[0].add(MandarinPath(0, emptyList()))

        for (i in 0 until count) {
            if (best[i].isEmpty()) continue
            for (k in 1..maxSpan) {
                if (i + k > count) break
                val spanTokens = tokens.subList(i, i + k)
                val items = mandarinWordsForTokens(spanTokens, 2)
                if (items.isEmpty()) continue
                for (base in best[i]) {
                    for (item in items) {
                        var bonus = if (k >= 2) 5_500 * (k - 1) else 0
                        if (i == 0 && pronouns.contains(item.text)) bonus += 1_500
                        val prev = base.parts.lastOrNull()
                        if (prev != null) {
                            if (pronouns.contains(prev.text) && (transitivePredicates.contains(item.text) || commonPredicates.contains(item.text))) {
                                bonus += 2_800
                            }
                            if (transitivePredicates.contains(prev.text) && pronouns.contains(item.text)) {
                                bonus += 3_200
                            }
                        }
                        val s = base.score + item.score - segmentPenalty + bonus
                        best[i + k].add(MandarinPath(s, base.parts + item))
                    }
                }
                if (best[i + k].size > beamSize) {
                    best[i + k].sortByDescending { it.score }
                    val dedup = ArrayList<MandarinPath>(beamSize)
                    val seen = HashSet<String>()
                    for (path in best[i + k]) {
                        val joined = path.parts.joinToString("") { it.text }
                        if (seen.add(joined)) {
                            dedup.add(path)
                            if (dedup.size == beamSize) break
                        }
                    }
                    best[i + k].clear()
                    best[i + k].addAll(dedup)
                }
            }
        }
        val result = best[count].sortedByDescending { it.score }
        mandarinSentencePathsCache.set(result, forKey = cacheKey, cost = max(1, result.size))
        return result
    }

    private fun evaluateMandarinFuzzyLattice(
        parsed: ParsedInput,
        literalTokens: List<Syllabifier.Token>,
        literalExactTopScore: Int,
        touchSamples: Map<Int, KeyTouchSample>,
        makeCandidate: (MandarinPart, String) -> Candidate
    ): FuzzyLatticeOutcome? {
        val n = parsed.letters.size
        val opts = _options
        val fullRaw = parsed.rawString
        val isAllInitials = literalTokens.size >= 2 && literalTokens.all { it.kind == Syllabifier.Token.Kind.INITIAL }

        val hasShatteredToken = !isAllInitials && literalTokens.withIndex().any { (idx, tok) ->
            if (tok.kind == Syllabifier.Token.Kind.SYLLABLE) return@any false
            idx < literalTokens.size - 1 || !pinyinInputSyllabifier.prefixes.contains(tok.text)
        }
        val hasBareSplitAnomaly = !isAllInitials &&
            literalExactTopScore == 0 &&
            n >= 3 &&
            literalTokens.size >= 2 &&
            literalTokens.withIndex().any { (idx, tok) ->
                idx > 0 && tok.kind == Syllabifier.Token.Kind.SYLLABLE && mandarinDiphthongSplitVowels.contains(tok.text)
            }
        val literalHasAnomaly = hasShatteredToken || hasBareSplitAnomaly
        val hasSharpTouch = touchSamples.values.any { it.penalty1 <= 1550 }

        val cachedTopLitPath = if (!literalHasAnomaly && literalTokens.size in 2..12) {
            mandarinSentencePaths(literalTokens).firstOrNull()
        } else {
            null
        }
        if (!literalHasAnomaly) {
            if (literalTokens.size == 1 && touchSamples.isEmpty()) return null
            if (isAllInitials && touchSamples.isEmpty()) return null
            if (literalExactTopScore >= 7_800 && !hasSharpTouch) return null
            if (!hasSharpTouch && literalTokens.size >= 2 && cachedTopLitPath != null &&
                cachedTopLitPath.parts.any { it.pinyin.contains(' ') && it.score >= 7_800 }
            ) {
                val singleParts = cachedTopLitPath.parts.filter { !it.pinyin.contains(' ') }
                val multiPartsOk = cachedTopLitPath.parts.all { !it.pinyin.contains(' ') || it.score >= 7_200 }
                val singlePartsOk = (singleParts.size <= 1 && singleParts.all { it.score >= 10_200 }) ||
                    (singleParts.size <= 2 && singleParts.all { pronouns.contains(it.text) || it.score >= 12_200 })
                if (multiPartsOk && singlePartsOk) {
                    return null
                }
            }
        }

        val staticTable = KeyboardNeighborMap.table(opts.letterLayout)
        val enableStaticAt = BooleanArray(n)
        if (literalHasAnomaly) {
            for ((idx, tok) in literalTokens.withIndex()) {
                val isAnomTok = (tok.kind != Syllabifier.Token.Kind.SYLLABLE && idx < literalTokens.size - 1) ||
                    (tok.kind == Syllabifier.Token.Kind.PARTIAL && !pinyinInputSyllabifier.prefixes.contains(tok.text)) ||
                    (idx > 0 && tok.kind == Syllabifier.Token.Kind.SYLLABLE && mandarinDiphthongSplitVowels.contains(tok.text))
                if (isAnomTok) {
                    val prevStart = if (idx > 0) literalTokens[idx - 1].start else tok.start
                    val lo = max(0, if (mandarinDiphthongSplitVowels.contains(tok.text)) prevStart else tok.start - 1)
                    val hi = min(n - 1, tok.end + 1)
                    if (lo <= hi) {
                        for (pos in lo..hi) enableStaticAt[pos] = true
                    }
                }
            }
        } else if (literalTokens.size >= 2) {
            if (literalExactTopScore == 0 && literalTokens.size >= 3 && cachedTopLitPath != null) {
                var tokCursor = 0
                var enabledAny = false
                for (part in cachedTopLitPath.parts) {
                    val len = max(1, part.pinyin.split(" ").count { it.isNotEmpty() })
                    val nextCursor = min(literalTokens.size, tokCursor + len)
                    val isSolidMultiWord = len >= 2 && part.score >= 8_000
                    if (!isSolidMultiWord && tokCursor < nextCursor) {
                        val startPos = literalTokens[tokCursor].start
                        val endPos = literalTokens[nextCursor - 1].end
                        for (pos in startPos until endPos) {
                            enableStaticAt[pos] = true
                            enabledAny = true
                        }
                    }
                    tokCursor = nextCursor
                }
                if (!enabledAny) {
                    val tailStart = literalTokens[max(0, literalTokens.size - 2)].start
                    for (pos in tailStart until n) enableStaticAt[pos] = true
                }
            } else if (literalExactTopScore == 0 && literalTokens.size == 2) {
                for (pos in 0 until n) enableStaticAt[pos] = true
            } else {
                val tailStart = literalTokens[max(0, literalTokens.size - 2)].start
                for (pos in tailStart until n) enableStaticAt[pos] = true
            }
        }

        val allowedAltsAt = ArrayList<List<Syllabifier.AltSpec>>(n)
        for (pos in 0 until n) {
            val mapByChar = HashMap<Int, Pair<Int, Boolean>>()
            touchSamples[pos]?.let { sample ->
                sample.alt1?.let { a1 ->
                    val ci = Syllabifier.charIndex(a1)
                    if (ci >= 0) mapByChar[ci] = sample.penalty1.toInt() to true
                }
                sample.alt2?.let { a2 ->
                    val ci = Syllabifier.charIndex(a2)
                    if (ci >= 0 && !mapByChar.containsKey(ci)) mapByChar[ci] = sample.penalty2.toInt() to true
                }
            }
            if (enableStaticAt[pos]) {
                val origIdx = Syllabifier.charIndex(parsed.letters[pos])
                if (origIdx >= 0) {
                    for (nb in staticTable[origIdx]) {
                        val cur = mapByChar[nb.charIndex]
                        if (cur != null) {
                            if (nb.penalty < cur.first) mapByChar[nb.charIndex] = nb.penalty to cur.second
                        } else {
                            mapByChar[nb.charIndex] = nb.penalty to false
                        }
                    }
                }
            }
            allowedAltsAt.add(
                if (mapByChar.isEmpty()) emptyList()
                else mapByChar.map { Syllabifier.AltSpec(it.key, it.value.first, it.value.second) }.sortedBy { it.penalty }
            )
        }

        val allowTransposition = literalHasAnomaly || (literalExactTopScore < 7_800 && !isAllInitials && n <= 12)
        if (allowedAltsAt.all { it.isEmpty() } && !allowTransposition) return null

        val edgeGraph = pinyinInputSyllabifier.fuzzyEdges(
            letters = parsed.letters,
            forced = parsed.forced,
            allowedAltsAt = allowedAltsAt,
            allowTransposition = allowTransposition
        )

        data class LatticeBeamState(
            val tokens: List<Syllabifier.Token>,
            val editCount: Int,
            val editPenalty: Int,
            val usedTouch: Boolean,
            val editedMask: Int,
            val rankCost: Int
        )

        val beamWidth = 12
        val maxTotalEdits = 2
        val dp = Array(n + 1) { ArrayList<LatticeBeamState>() }
        dp[0].add(LatticeBeamState(emptyList(), 0, 0, false, 0, 0))

        for (i in 0 until n) {
            val states = dp[i]
            if (states.isEmpty()) continue
            val targets = HashSet<Int>()
            for (edge in edgeGraph[i]) {
                val stepStructCost = when {
                    edge.kind == Syllabifier.Token.Kind.INITIAL -> 7_500
                    n > 1 && mandarinBareSplitSyllables.contains(edge.text) -> 3_900
                    else -> 3_000
                }
                val tok = Syllabifier.Token(edge.text, edge.start, edge.end, edge.kind)
                for (st in states) {
                    val nextEdits = st.editCount + edge.editCount
                    if (nextEdits > maxTotalEdits) continue
                    val tokIdx = st.tokens.size
                    val bit = if (edge.editCount > 0 && tokIdx < 30) (1 shl tokIdx) else 0
                    dp[edge.end].add(
                        LatticeBeamState(
                            tokens = st.tokens + tok,
                            editCount = nextEdits,
                            editPenalty = st.editPenalty + edge.penalty,
                            usedTouch = st.usedTouch || edge.usedTouchSample,
                            editedMask = st.editedMask or bit,
                            rankCost = st.rankCost + stepStructCost + edge.penalty
                        )
                    )
                    targets.add(edge.end)
                }
            }
            for (target in targets) {
                if (dp[target].size > beamWidth * 2) {
                    dp[target].sortBy { it.rankCost }
                    val kept = dp[target].take(beamWidth)
                    dp[target].clear()
                    dp[target].addAll(kept)
                }
            }
        }

        val rawFinals = dp[n].filter { it.editCount in 1..maxTotalEdits }.sortedBy { it.rankCost }
        if (rawFinals.isEmpty()) return null

        val topStates = ArrayList<LatticeBeamState>(12)
        val seenSig = HashSet<String>()
        seenSig.add(literalTokens.joinToString("'") { "${it.kind}:${it.text}" })
        for (st in rawFinals) {
            if (st.tokens.size >= 2 && st.tokens.dropLast(1).any { it.kind != Syllabifier.Token.Kind.SYLLABLE }) continue
            val sig = st.tokens.joinToString("'") { "${it.kind}:${it.text}" }
            if (seenSig.add(sig)) {
                topStates.add(st)
                if (topStates.size >= 12) break
            }
        }
        if (topStates.isEmpty()) return null

        val litExactScore = if (literalExactTopScore > 0) {
            literalExactTopScore - segmentPenalty + 5_500 * max(0, literalTokens.size - 1)
        } else {
            Int.MIN_VALUE / 4
        }
        val litPathScore = cachedTopLitPath?.score
            ?: if (literalTokens.size >= 2) mandarinSentencePaths(literalTokens).firstOrNull()?.score ?: (Int.MIN_VALUE / 4)
            else (Int.MIN_VALUE / 4)
        val litRawBest = max(litExactScore, litPathScore)
        var litAnomalyPenalty = 0
        if (!isAllInitials) {
            for ((idx, tok) in literalTokens.withIndex()) {
                if (tok.kind == Syllabifier.Token.Kind.PARTIAL && !pinyinInputSyllabifier.prefixes.contains(tok.text)) {
                    litAnomalyPenalty += 9_500
                } else if (tok.kind != Syllabifier.Token.Kind.SYLLABLE && idx < literalTokens.size - 1) {
                    litAnomalyPenalty += 6_800
                } else if (hasBareSplitAnomaly && tok.kind == Syllabifier.Token.Kind.SYLLABLE && mandarinBareSplitSyllables.contains(tok.text)) {
                    litAnomalyPenalty += 3_600
                }
            }
        }
        val literalBestScore = if (litRawBest <= Int.MIN_VALUE / 8) -45_000 else (litRawBest - litAnomalyPenalty)

        data class EvaluatedMandarinHypothesis(
            val state: LatticeBeamState,
            val totalScore: Int,
            val primaryCandidate: Candidate,
            val secondaryCandidates: List<Candidate>,
            val hasExactWord: Boolean,
            val hasMultiSyllableSupport: Boolean
        )

        val evaluated = ArrayList<EvaluatedMandarinHypothesis>()
        val hasDeadEndLiteralToken = literalTokens.any { it.kind != Syllabifier.Token.Kind.SYLLABLE }

        for (st in topStates) {
            val hExact = mandarinWordsForTokens(st.tokens, 4)
            val hPaths = if (st.tokens.size in 2..12) mandarinSentencePaths(st.tokens) else emptyList()
            val firstExact = hExact.firstOrNull()
            val hExactBest = firstExact?.let {
                it.score - segmentPenalty + 5_500 * max(0, st.tokens.size - 1)
            } ?: (Int.MIN_VALUE / 4)
            val hPathBest = hPaths.firstOrNull()?.score ?: (Int.MIN_VALUE / 4)
            val hLexScore = max(hExactBest, hPathBest)
            if (hLexScore <= Int.MIN_VALUE / 8) continue

            var multiSylSupport = false
            if (st.tokens.size >= 2 && firstExact != null && firstExact.score >= 7_200) {
                multiSylSupport = true
            } else {
                val bestPath = hPaths.firstOrNull()
                if (bestPath != null) {
                    var tokCursor = 0
                    var allEditedSupported = true
                    for (part in bestPath.parts) {
                        val len = max(1, part.pinyin.split(" ").count { it.isNotEmpty() })
                        val rangeEnd = tokCursor + len
                        var touchesEdit = false
                        for (ti in tokCursor until min(rangeEnd, 30)) {
                            if ((st.editedMask and (1 shl ti)) != 0) {
                                touchesEdit = true
                                break
                            }
                        }
                        if (touchesEdit && !(len >= 2 && part.score >= 7_200)) {
                            allEditedSupported = false
                            break
                        }
                        tokCursor = rangeEnd
                    }
                    multiSylSupport = allEditedSupported && bestPath.parts.isNotEmpty()
                }
            }

            if (!literalHasAnomaly) {
                val singleTouchHighFreq = st.tokens.size == 1 && st.usedTouch && (firstExact?.score ?: 0) >= 12_500
                if (!multiSylSupport && !singleTouchHighFreq) continue
            } else if (st.tokens.size == 1) {
                if (!((st.usedTouch || hasDeadEndLiteralToken) && (firstExact?.score ?: 0) >= 10_500)) continue
            }

            val cands = ArrayList<Candidate>()
            val candSeen = HashSet<String>()
            fun push(c: Candidate) {
                if (candSeen.add(c.text)) cands.add(c)
            }
            for (e in hExact.take(2)) push(makeCandidate(e, fullRaw))
            for (path in hPaths.take(if (hExact.isEmpty()) 2 else 1)) {
                val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                val trad = path.parts.joinToString("") { it.text }
                val py = path.parts.joinToString(" ") { it.pinyin }
                push(Candidate(text = text, traditionalText = trad, reading = py, matchedInput = fullRaw, kind = CandidateKind.Mandarin))
            }
            val primary = cands.firstOrNull() ?: continue
            evaluated.add(
                EvaluatedMandarinHypothesis(
                    state = st,
                    totalScore = hLexScore - st.editPenalty,
                    primaryCandidate = primary,
                    secondaryCandidates = cands.drop(1),
                    hasExactWord = hExact.isNotEmpty(),
                    hasMultiSyllableSupport = multiSylSupport
                )
            )
        }

        if (evaluated.isEmpty()) return null
        evaluated.sortByDescending { it.totalScore }
        val best = evaluated[0]

        val wouldPromote = when {
            literalHasAnomaly && literalExactTopScore == 0 -> best.totalScore > literalBestScore + 1_200
            best.state.usedTouch && literalExactTopScore < 8_200 -> best.totalScore > literalBestScore + 3_200
            literalTokens.size >= 2 && literalExactTopScore == 0 && best.hasMultiSyllableSupport -> best.totalScore > literalBestScore + 4_600
            else -> false
        }

        if (opts.usesEnhancedTypoCorrection && wouldPromote) {
            val secondDistinct = evaluated.drop(1).firstOrNull {
                it.primaryCandidate.reading != best.primaryCandidate.reading &&
                    it.primaryCandidate.text != best.primaryCandidate.text &&
                    it.totalScore > literalBestScore + 2_200
            }?.primaryCandidate
            val extras = best.secondaryCandidates.toMutableList()
            if (best.state.tokens.size > 2) {
                val extraSeen = HashSet<String>().apply {
                    add(best.primaryCandidate.text)
                    extras.forEach { add(it.text) }
                    secondDistinct?.let { add(it.text) }
                }
                for (prefLen in min(4, best.state.tokens.size - 1) downTo 2) {
                    val prefixMask = (1 shl min(prefLen, 30)) - 1
                    if ((best.state.editedMask and prefixMask) == 0) continue
                    val prefToks = best.state.tokens.subList(0, prefLen)
                    val prefEnd = prefToks.last().end
                    val litEndIdx = literalTokens.indexOfFirst { it.end == prefEnd }
                    if (litEndIdx >= 1) {
                        val litPrefToks = literalTokens.subList(0, litEndIdx + 1)
                        if (litPrefToks.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }) {
                            val topLitPref = mandarinWordsForTokens(litPrefToks, 1).firstOrNull()
                            if (topLitPref != null && topLitPref.score >= 1_800) continue
                        }
                    }
                    val prefMatched = parsed.rawPrefix(prefEnd)
                    for (pe in mandarinWordsForTokens(prefToks, 3).take(2)) {
                        if (pe.text.codePointLen() in 2..4) {
                            val c = makeCandidate(pe, prefMatched)
                            if (extraSeen.add(c.text)) extras.add(c)
                        }
                    }
                }
            }
            for (other in evaluated.drop(1).take(2)) {
                if (other.totalScore > literalBestScore && other.primaryCandidate.text != secondDistinct?.text) {
                    extras.add(other.primaryCandidate)
                }
            }
            return FuzzyLatticeOutcome(
                promotesToPrimary = true,
                primaryTokens = best.state.tokens,
                primaryCandidate = best.primaryCandidate,
                secondaryDistinctCandidate = secondDistinct,
                additionalCandidates = extras,
                hasExactWord = best.hasExactWord,
                usedTouchSample = best.state.usedTouch
            )
        }

        val tier2Margin = if (best.state.usedTouch) -1_800 else 1_200
        if (!wouldPromote && !(literalExactTopScore < 9_200 && best.totalScore > literalBestScore + tier2Margin)) {
            return null
        }
        val tier2List = ArrayList<Candidate>(2).apply { add(best.primaryCandidate) }
        evaluated.drop(1).firstOrNull()?.let { sec ->
            if (sec.primaryCandidate.text != best.primaryCandidate.text && sec.totalScore > literalBestScore + tier2Margin) {
                tier2List.add(sec.primaryCandidate)
            }
        }
        return FuzzyLatticeOutcome(
            promotesToPrimary = false,
            primaryTokens = literalTokens,
            primaryCandidate = best.primaryCandidate,
            secondaryDistinctCandidate = null,
            additionalCandidates = tier2List,
            hasExactWord = best.hasExactWord,
            usedTouchSample = best.state.usedTouch
        )
    }

    private fun computeMandarinReverseLookup(
        input: String,
        limit: Int,
        touchSamples: Map<Int, KeyTouchSample> = emptyMap()
    ): LookupResult {
        if (_options.letterLayout == LetterLayout.T9 || input.any { it in '2'..'9' }) {
            return computeMandarinT9ReverseLookup(input, limit)
        }
        val p = ParsedInput(input)
        val n = p.letters.size
        if (n <= 0) return LookupResult()
        val opts = _options
        val seg = pinyinInputSyllabifier.segment(p.letters, p.forced)
        var tokens = seg.tokens

        if (tokens.size >= 2 && n <= 16 && tokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }) {
            val alts = pinyinInputSyllabifier.minimalSyllableSegmentations(p.letters, p.forced, 6)
                .filter { it.size == tokens.size }
            if (alts.size >= 2) {
                var bestScore = Int.MIN_VALUE
                val defaultEnds = tokens.map { it.end }
                for (alt in alts) {
                    val s = mandarinSentencePaths(alt).firstOrNull()?.score ?: continue
                    if (s > bestScore || (s == bestScore && alt.map { it.end } == defaultEnds)) {
                        bestScore = s
                        tokens = alt
                    }
                }
            }
        }
        var activeTokens = tokens

        val whole = p.letterString(0, n)
        val fullRaw = p.rawString
        val allComplete = tokens.isNotEmpty() && tokens.all { it.kind == Syllabifier.Token.Kind.SYLLABLE }

        var out = ArrayList<Candidate>()
        val seen = HashSet<String>()
        val mandarinTriggers = ArrayList<String>()
        var literalExactTopScore = 0
        var exactMandarinCount = 0
        var pinnedHeadCount = 1

        fun add(c: Candidate, trigger: Boolean = false) {
            if (seen.add(c.text)) {
                out.add(c)
                if (trigger && mandarinTriggers.size < 4) {
                    mandarinTriggers.add(c.traditionalText)
                }
            }
        }

        fun makeMandarinCandidate(part: MandarinPart, matched: String): Candidate = Candidate(
            text = if (opts.script == ScriptOutput.SIMPLIFIED) part.simp else part.text,
            traditionalText = part.text,
            reading = part.pinyin,
            matchedInput = matched,
            kind = CandidateKind.Mandarin,
            isUserMemory = part.isUserMemory
        )

        val mdSelectionBoosts = if (whole.isEmpty()) emptyMap() else memory.selectionPreferenceBoosts("md:$whole")
        val coinedMdParts = matchingMandarinCoinedEntriesLocked(tokens)
        for (part in coinedMdParts) {
            val sb = mdSelectionBoosts["text:${part.text}"] ?: 0
            val boosted = if (sb != 0) part.copy(score = part.score + sb) else part
            literalExactTopScore = max(literalExactTopScore, boosted.score)
            add(makeMandarinCandidate(boosted, fullRaw), trigger = true)
        }

        val domainClause = mandarinDomainSQLClause()
        val hasEnabledDomains = _options.enabledDomains.isNotEmpty()
        if (allComplete) {
            val exactLimit = if (tokens.size == 1) max(limit, 256) else if (hasEnabledDomains) 48 else 24
            val exactParts = ArrayList<MandarinPart>()
            db.query(
                "SELECT text, COALESCE(simp, text), pinyin, score, domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? ${if (tokens.size == 1) "AND domain IS NULL" else domainClause} ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(whole), SQLiteDatabase.Value.IntVal(exactLimit))
            ) { row ->
                val sc = filterAndScoreMandarinDomain(score = row.int(3), domain = row.optionalString(4))
                    ?: return@query
                val t = row.string(0)
                val sb = mdSelectionBoosts["text:$t"] ?: 0
                exactParts.add(MandarinPart(t, row.string(1), row.string(2), sc + sb))
            }
            if ((hasEnabledDomains && tokens.size >= 2) || mdSelectionBoosts.isNotEmpty()) {
                exactParts.sortByDescending { it.score }
            }
            val cap = if (tokens.size == 1) max(limit, 256) else 24
            for (part in exactParts.take(cap)) {
                exactMandarinCount += 1
                literalExactTopScore = max(literalExactTopScore, part.score)
                add(makeMandarinCandidate(part, fullRaw), trigger = true)
            }
        } else if (tokens.isNotEmpty()) {
            val tokenLimit = if (tokens.size == 1) max(limit, 256) else 20
            var parts = mandarinWordsForTokens(tokens, tokenLimit)
            if (mdSelectionBoosts.isNotEmpty()) {
                parts = parts.map { pt ->
                    val sb = mdSelectionBoosts["text:${pt.text}"] ?: 0
                    if (sb != 0) pt.copy(score = pt.score + sb) else pt
                }.sortedByDescending { it.score }
            }
            if (tokens.size >= 2 && parts.isNotEmpty()) {
                exactMandarinCount = parts.size
                val nonSylCount = tokens.count { it.kind != Syllabifier.Token.Kind.SYLLABLE }
                literalExactTopScore = max(literalExactTopScore, max(0, parts[0].score - 2_800 * nonSylCount))
            }
            for (part in parts) {
                add(makeMandarinCandidate(part, fullRaw), trigger = tokens.size >= 2)
            }
        }

        if (tokens.size in 2..12) {
            var paths = mandarinSentencePaths(tokens)
            if (mdSelectionBoosts.isNotEmpty()) {
                paths = paths.map { path ->
                    val trad = path.parts.joinToString("") { it.text }
                    val sb = mdSelectionBoosts["text:$trad"] ?: 0
                    if (sb != 0) path.copy(score = path.score + sb) else path
                }.sortedByDescending { it.score }
            }
            for (path in paths) {
                if (path.parts.size >= 2 || tokens.any { it.kind != Syllabifier.Token.Kind.SYLLABLE }) {
                    val text = path.parts.joinToString("") { if (opts.script == ScriptOutput.SIMPLIFIED) it.simp else it.text }
                    val trad = path.parts.joinToString("") { it.text }
                    val py = path.parts.joinToString(" ") { it.pinyin }
                    add(Candidate(text = text, traditionalText = trad, reading = py, matchedInput = fullRaw, kind = CandidateKind.Mandarin), trigger = true)
                }
            }
        }

        val hasSharpTouch = touchSamples.values.any { it.penalty1 <= 1550 }
        val wuSegForMdEnglish = activeSyllabifier.segment(p.letters, p.forced)
        val englishOutcome: Pair<Candidate, Boolean>? = if (p.tone1Ends.isEmpty() && p.apostropheEnds.isEmpty() && n in 2..24 &&
            lookupEnglishWordLocked(whole) != null
        ) {
            evaluateEnglishGateLocked(
                parsed = p,
                wuTokens = wuSegForMdEnglish.tokens,
                mandarinTokens = tokens,
                coinedCount = coinedMdParts.size,
                exactWuCount = 0,
                exactWuTopScore = 0,
                exactMandarinCount = if (allComplete) exactMandarinCount else 0,
                exactMandarinTopScore = if (allComplete) literalExactTopScore else 0,
                hasSharpTouch = hasSharpTouch
            )
        } else {
            null
        }
        val shouldPromoteEnglish = englishOutcome?.second == true
        if (shouldPromoteEnglish) {
            val engCand = englishOutcome!!.first
            val engOut = ArrayList<Candidate>(out.size + 3)
            val engSeen = HashSet<String>()
            engOut.add(engCand)
            engSeen.add(engCand.text)
            for (cont in promotedEnglishContinuationCandidatesLocked(whole, fullRaw, limit = 2)) {
                if (engSeen.add(cont.text)) engOut.add(cont)
            }
            for (existing in out) {
                if (engSeen.add(existing.text)) engOut.add(existing)
            }
            val finalEng = engOut.take(limit).toMutableList()
            annotateMandarinCandidateWuReadingsLocked(finalEng)
            return LookupResult(
                candidates = finalEng,
                preedit = whole
            )
        }

        if (n in 2..6 && tokens.size < n) {
            val initHits = ArrayList<MandarinPart>()
            db.query(
                "SELECT text, COALESCE(simp, text), pinyin, score, domain FROM mandarin WHERE initials = ? $domainClause ORDER BY score DESC LIMIT ?",
                listOf(SQLiteDatabase.Value.Text(whole), SQLiteDatabase.Value.IntVal(if (hasEnabledDomains) 32 else 16))
            ) { row ->
                val py = row.string(2)
                if (py.split(" ").count { it.isNotEmpty() } != n) return@query
                val sc = filterAndScoreMandarinDomain(score = row.int(3), domain = row.optionalString(4))
                    ?: return@query
                val t = row.string(0)
                val sb = mdSelectionBoosts["text:$t"] ?: 0
                initHits.add(MandarinPart(t, row.string(1), py, sc + sb))
            }
            if (hasEnabledDomains || mdSelectionBoosts.isNotEmpty()) {
                initHits.sortByDescending { it.score }
            }
            for ((i, part) in initHits.take(16).withIndex()) {
                add(makeMandarinCandidate(part, fullRaw), trigger = i == 0)
            }
        }

        val shouldBlockMdFuzzyForEnglishPrefix = englishOutcome == null &&
            touchSamples.isEmpty() &&
            hasUnambiguousEnglishPrefixLocked(
                parsed = p,
                wuTokens = wuSegForMdEnglish.tokens,
                mandarinTokens = tokens,
                literalExactTopScore = if (allComplete) literalExactTopScore else 0,
                hasSharpTouch = hasSharpTouch
            )

        var didPromoteLattice = false
        if (!shouldBlockMdFuzzyForEnglishPrefix && n in 2..24) {
            val latticeOutcome = evaluateMandarinFuzzyLattice(
                parsed = p,
                literalTokens = tokens,
                literalExactTopScore = literalExactTopScore,
                touchSamples = touchSamples,
                makeCandidate = { part, matched -> makeMandarinCandidate(part, matched) }
            )
            if (latticeOutcome != null) {
                if (latticeOutcome.promotesToPrimary) {
                    didPromoteLattice = true
                    activeTokens = latticeOutcome.primaryTokens
                    val literalAsItIs = out.firstOrNull { !it.isEmoji }
                    val existingSnapshot = out.toList()
                    out.clear()
                    seen.clear()
                    mandarinTriggers.clear()
                    add(latticeOutcome.primaryCandidate, trigger = true)
                    val second = latticeOutcome.secondaryDistinctCandidate
                    if (second != null) {
                        add(second, trigger = true)
                        if (literalAsItIs != null) add(literalAsItIs)
                    } else if (literalAsItIs != null) {
                        add(literalAsItIs)
                    }
                    pinnedHeadCount = if (activeTokens.size >= 3) 1 else min(3, out.size)
                    for (extra in latticeOutcome.additionalCandidates) add(extra)
                    for (existing in existingSnapshot) add(existing)
                } else {
                    val fullTexts = out.filter { it.matchedInput == fullRaw }.mapTo(HashSet()) { it.text }
                    val fresh = latticeOutcome.additionalCandidates.filter { it.matchedInput == fullRaw && !fullTexts.contains(it.text) }
                    if (fresh.isNotEmpty()) {
                        val freshTexts = fresh.mapTo(HashSet()) { it.text }
                        if (out.size > 1) {
                            val head = out[0]
                            val tail = out.drop(1).filter { !freshTexts.contains(it.text) }
                            out = ArrayList<Candidate>(1 + tail.size + fresh.size).apply {
                                this.add(head)
                                this.addAll(tail)
                            }
                        }
                        val fullMatchCount = out.takeWhile { it.matchedInput == fullRaw && !it.isEmoji }.size
                        val insertAt = if (literalExactTopScore >= 6_000 && !latticeOutcome.usedTouchSample) {
                            min(max(1, min(fullMatchCount, 2)), out.size)
                        } else {
                            min(1, out.size)
                        }
                        out.addAll(insertAt, fresh)
                        for (c in fresh) {
                            seen.add(c.text)
                            if (mandarinTriggers.size < 4) mandarinTriggers.add(c.traditionalText)
                        }
                        pinnedHeadCount = max(pinnedHeadCount, min(insertAt + fresh.size, out.size))
                    }
                }
            }
        }

        if (!shouldPromoteEnglish && englishOutcome != null && seen.add(englishOutcome.first.text)) {
            val insertIdx = min(out.size, 5)
            out.add(insertIdx, englishOutcome.first)
            pinnedHeadCount = max(pinnedHeadCount, min(insertIdx + 1, out.size))
        }
        if (!shouldPromoteEnglish && englishOutcome == null) {
            pinnedHeadCount = appendMixedEnglishPrefixesLocked(
                parsed = p,
                wuTokens = wuSegForMdEnglish.tokens,
                mandarinTokens = tokens,
                coinedCount = coinedMdParts.size,
                exactWuTopScore = 0,
                exactMandarinTopScore = if (allComplete) literalExactTopScore else 0,
                hasSharpTouch = hasSharpTouch,
                out = out,
                seen = seen,
                pinnedHeadCount = pinnedHeadCount
            )
        }

        if (tokens.size >= 2) {
            for (len in (tokens.size - 1) downTo 1) {
                val prefixTokens = tokens.subList(0, len)
                val endIdx = prefixTokens.last().end
                if (endIdx >= n) continue
                val matched = p.rawPrefix(endIdx)
                val prefixLimit = if (len == 1) 256 else 16
                for (part in mandarinWordsForTokens(prefixTokens, prefixLimit)) {
                    add(makeMandarinCandidate(part, matched))
                }
            }
        }

        if (activeTokens.size >= 3 && out.firstOrNull()?.matchedInput == fullRaw && out.size > pinnedHeadCount) {
            val head = out.subList(0, pinnedHeadCount).toList()
            val tail = out.subList(pinnedHeadCount, out.size).withIndex().sortedWith { lhs, rhs ->
                val lhsFull = lhs.value.matchedInput == fullRaw || lhs.value.isEmoji
                val rhsFull = rhs.value.matchedInput == fullRaw || rhs.value.isEmoji
                if (lhsFull != rhsFull) {
                    return@sortedWith if (lhsFull) -1 else 1
                }
                if (!lhsFull) {
                    val lenA = lhs.value.text.codePointLen()
                    val lenB = rhs.value.text.codePointLen()
                    if (lenA != lenB) return@sortedWith lenB.compareTo(lenA)
                }
                lhs.index.compareTo(rhs.index)
            }.map { it.value }
            out = ArrayList<Candidate>(head.size + tail.size).apply {
                addAll(head)
                addAll(tail)
            }
        }

        val finalCandidates = out.take(limit).toMutableList()
        annotateMandarinCandidateWuReadingsLocked(finalCandidates)
        val mdPrimaryIsEnglish = finalCandidates.firstOrNull()?.kind == CandidateKind.English
        var resolvedPreedit = if (mdPrimaryIsEnglish) whole else formatPreedit(activeTokens, p, seg)
        val top = finalCandidates.firstOrNull()
        if (!mdPrimaryIsEnglish && p.apostropheCounts.isEmpty() && top != null &&
            top.kind == CandidateKind.Mandarin && !top.isEmoji && top.reading.isNotEmpty() &&
            top.reading.replace(" ", "") == whole
        ) {
            resolvedPreedit = top.reading
        }
        return LookupResult(
            candidates = finalCandidates,
            preedit = resolvedPreedit
        )
    }

    // MARK: - Wu Reading Annotation (Lexicon First, Compositional Fallback)

    private fun queryExactEntryReadingsLocked(queryText: String, allowSimpFallback: Boolean = false): List<RawReadingCandidate> {
        val rows = ArrayList<RawReadingCandidate>()
        fun collect(column: String, extraWhere: String = "") {
            try {
                db.query(
                    "SELECT text, COALESCE(simp, text), reading, reading_weight, score, source, domain, yinping FROM entry WHERE $column = ? $extraWhere ORDER BY reading_weight DESC, score DESC LIMIT 16",
                    listOf(SQLiteDatabase.Value.Text(queryText))
                ) { row ->
                    val probe = Entry(
                        text = row.string(0),
                        simp = row.string(1),
                        reading = row.string(2),
                        score = row.int(4),
                        gloss = null,
                        fwTag = null,
                        source = row.string(5),
                        domain = row.optionalString(6),
                        yinping = row.int(7)
                    )
                    val filtered = filterAndScoreDomain(probe) ?: return@query
                    rows.add(
                        RawReadingCandidate(
                            canonicalText = filtered.text,
                            reading = filtered.reading,
                            weight = row.int(3),
                            score = filtered.score,
                            source = filtered.source,
                            domain = filtered.domain,
                            yinping = filtered.yinping
                        )
                    )
                }
            } catch (_: Throwable) {}
        }
        collect("text")
        if (rows.isEmpty() && allowSimpFallback && queryText.codePointLen() <= 4) {
            collect("simp", "AND simp IS NOT NULL")
        }
        if (rows.isEmpty()) {
            val canonical = canonicalizeOrthographySearchQuery(queryText)
            if (canonical != queryText) {
                try {
                    db.query(
                        "SELECT text, COALESCE(simp, text), reading, reading_weight, score, source, domain, yinping FROM entry WHERE text = ? ORDER BY reading_weight DESC, score DESC LIMIT 16",
                        listOf(SQLiteDatabase.Value.Text(canonical))
                    ) { row ->
                        val probe = Entry(
                            text = row.string(0),
                            simp = row.string(1),
                            reading = row.string(2),
                            score = row.int(4),
                            gloss = null,
                            fwTag = null,
                            source = row.string(5),
                            domain = row.optionalString(6),
                            yinping = row.int(7)
                        )
                        val filtered = filterAndScoreDomain(probe) ?: return@query
                        rows.add(
                            RawReadingCandidate(
                                canonicalText = filtered.text,
                                reading = filtered.reading,
                                weight = row.int(3),
                                score = filtered.score,
                                source = filtered.source,
                                domain = filtered.domain,
                                yinping = filtered.yinping
                            )
                        )
                    }
                } catch (_: Throwable) {}
            }
        }
        rows.sortWith { lhs, rhs ->
            if (lhs.weight != rhs.weight) return@sortWith rhs.weight.compareTo(lhs.weight)
            val tierL = annotationSourceTier(lhs.source)
            val tierR = annotationSourceTier(rhs.source)
            if (tierL != tierR) return@sortWith tierR.compareTo(tierL)
            if (lhs.score != rhs.score) return@sortWith rhs.score.compareTo(lhs.score)
            lhs.reading.compareTo(rhs.reading)
        }
        return rows
    }

    private fun computeWuReadingAnnotationLocked(rawText: String, allowSimpFallback: Boolean = false): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ""
        wuAnnotationCache[trimmed]?.let { return it }
        val opts = _options

        fun formatReading(rawReading: String, text: String, yinping: Int = 0): String {
            val mask = if (opts.toneKeyEnabled) ((yinping and 0x7FFF) and ((yinping shr 16) and 0x7FFF).inv()) else 0
            return Wugniu.displayReading(
                reading = rawReading,
                distinguishesTsiedoe = opts.distinguishesTsiedoe,
                accent = opts.accent,
                scheme = opts.scheme,
                checkedToneCoda = opts.checkedToneCoda,
                text = text,
                yinpingMask = mask
            )
        }

        val chars = trimmed.toCodePointStrings()
        val directHits = queryExactEntryReadingsLocked(trimmed, allowSimpFallback = allowSimpFallback)

        if (chars.size == 1) {
            if (directHits.isEmpty()) {
                if (wuAnnotationCache.size > 4096) wuAnnotationCache.clear()
                wuAnnotationCache[trimmed] = ""
                return ""
            }
            val prominent = directHits.filter { it.weight >= 15 }
            val selected = prominent.ifEmpty { listOf(directHits[0]) }
            val formatted = ArrayList<String>(2)
            val seen = HashSet<String>()
            for (item in selected) {
                val t1 = item.yinping and 0x7FFF
                val dual = (item.yinping shr 16) and 0x7FFF
                val masks = if (opts.toneKeyEnabled && dual != 0) listOf(0, t1) else listOf(if (opts.toneKeyEnabled) t1 else 0)
                for (m in masks) {
                    val disp = Wugniu.displayReading(
                        reading = item.reading,
                        distinguishesTsiedoe = opts.distinguishesTsiedoe,
                        accent = opts.accent,
                        scheme = opts.scheme,
                        checkedToneCoda = opts.checkedToneCoda,
                        text = item.canonicalText,
                        yinpingMask = m
                    )
                    if (disp.isNotEmpty() && seen.add(disp)) {
                        formatted.add(disp)
                        if (formatted.size >= 2) break
                    }
                }
                if (formatted.size >= 2) break
            }
            val joined = formatted.joinToString(" / ")
            if (wuAnnotationCache.size > 2048) wuAnnotationCache.clear()
            wuAnnotationCache[trimmed] = joined
            return joined
        }

        val curatedDirect = directHits.filter { curatedLexiconSources.contains(it.source) }
        if (curatedDirect.isNotEmpty() ||
            (chars.size == 2 && directHits.isNotEmpty() && chars.none { standaloneColloquialReading.containsKey(it) })
        ) {
            val selected = if (curatedDirect.isNotEmpty()) {
                val hasAuthoritativePrimary = curatedDirect.any {
                    annotationSourceTier(it.source) >= 3 && it.weight >= 100
                }
                val prominent = curatedDirect.filter { item ->
                    if (hasAuthoritativePrimary) {
                        (annotationSourceTier(item.source) >= 3 && item.weight >= 20) || item.weight >= 75
                    } else {
                        item.weight >= 20
                    }
                }
                prominent.ifEmpty { listOf(curatedDirect[0]) }
            } else {
                listOf(directHits[0])
            }
            val formatted = ArrayList<String>(2)
            val seen = HashSet<String>()
            for (item in selected) {
                val disp = formatReading(item.reading, item.canonicalText, item.yinping)
                if (disp.isNotEmpty() && seen.add(disp)) {
                    formatted.add(disp)
                    if (formatted.size >= 2) break
                }
            }
            val joined = formatted.joinToString(" / ")
            if (wuAnnotationCache.size > 2048) wuAnnotationCache.clear()
            wuAnnotationCache[trimmed] = joined
            return joined
        }

        data class WordSpan(val text: String, val hits: List<RawReadingCandidate>)
        val m = chars.size
        val bestScore = IntArray(m + 1) { Int.MIN_VALUE / 4 }
        val backpointer = arrayOfNulls<Pair<Int, WordSpan>>(m + 1)
        bestScore[0] = 0

        for (i in 0 until m) {
            if (bestScore[i] <= Int.MIN_VALUE / 8) continue
            val maxK = min(6, m - i)
            for (k in 1..maxK) {
                val sub = chars.subList(i, i + k).joinToString("")
                val hits = queryExactEntryReadingsLocked(sub)
                if (k >= 2 && hits.isEmpty()) continue
                val top = hits.firstOrNull()
                val stepScore = if (top != null) {
                    val topTier = hits.maxOfOrNull { annotationSourceTier(it.source) } ?: 0
                    val curatedBonus = topTier * 600
                    val multiBonus = if (k >= 2) 4_800 * (k - 1) else 0
                    top.score + multiBonus + curatedBonus - segmentPenalty
                } else {
                    -segmentPenalty - 5_000
                }
                val candidateTotal = bestScore[i] + stepScore
                if (candidateTotal > bestScore[i + k]) {
                    bestScore[i + k] = candidateTotal
                    backpointer[i + k] = i to WordSpan(sub, hits)
                }
            }
        }

        val spans = ArrayList<WordSpan>()
        var cursor = m
        while (cursor > 0) {
            val step = backpointer[cursor] ?: break
            spans.add(step.second)
            cursor = step.first
        }
        spans.reverse()

        val segments = ArrayList<String>(spans.size)
        for (span in spans) {
            if (span.hits.isEmpty()) continue
            val spanChars = span.text.toCodePointStrings()
            val chosen: RawReadingCandidate = when {
                spanChars.size == 1 -> {
                    val colloq = standaloneColloquialReading[spanChars[0]]
                    span.hits.firstOrNull { colloq != null && it.reading == colloq }
                        ?: span.hits.firstOrNull { curatedLexiconSources.contains(it.source) }
                        ?: span.hits[0]
                }
                spanChars.size == 2 && spanChars[0] == spanChars[1] -> {
                    val colloq = standaloneColloquialReading[spanChars[0]]
                    span.hits.firstOrNull { colloq != null && it.reading == "$colloq $colloq" }
                        ?: span.hits.firstOrNull { curatedLexiconSources.contains(it.source) }
                        ?: span.hits[0]
                }
                else -> span.hits.firstOrNull { annotationSourceTier(it.source) > 0 } ?: span.hits[0]
            }
            val disp = formatReading(chosen.reading, chosen.canonicalText, chosen.yinping)
            if (disp.isNotEmpty()) segments.add(disp)
        }

        val result = segments.joinToString(" ")
        if (wuAnnotationCache.size > 2048) wuAnnotationCache.clear()
        wuAnnotationCache[trimmed] = result
        return result
    }

    private data class MandarinSentenceResult(
        val text: String,
        val traditional: String,
        val pinyin: String,
        val score: Int
    )

    private fun bestMandarinSentences(syllables: List<String>): List<MandarinSentenceResult> {
        val count = syllables.size
        if (count !in 2..8) return emptyList()
        val maxSpan = min(4, count)
        val beamSize = 2
        val best = Array(count + 1) { ArrayList<MandarinPath>() }
        best[0].add(MandarinPath(0, emptyList()))

        val domainClause = mandarinDomainSQLClause()
        val hasEnabledDomains = _options.enabledDomains.isNotEmpty()
        for (i in 0 until count) {
            if (best[i].isEmpty()) continue
            for (k in 1..maxSpan) {
                if (i + k > count) break
                val key = syllables.subList(i, i + k).joinToString("")
                var items = ArrayList<MandarinPart>(2)
                db.query(
                    "SELECT text, COALESCE(simp, text), pinyin, score, domain FROM mandarin WHERE replace(pinyin, ' ', '') = ? ${if (k == 1) "AND domain IS NULL" else domainClause} ORDER BY score DESC LIMIT ?",
                    listOf(SQLiteDatabase.Value.Text(key), SQLiteDatabase.Value.IntVal(if (hasEnabledDomains && k >= 2) 8 else 2))
                ) { row ->
                    val t = row.string(0)
                    if (t.codePointLen() == k) {
                        val sc = filterAndScoreMandarinDomain(score = row.int(3), domain = row.optionalString(4))
                            ?: return@query
                        items.add(MandarinPart(t, row.string(1), row.string(2), sc))
                    }
                }
                if (hasEnabledDomains && k >= 2 && items.size > 1) {
                    items.sortByDescending { it.score }
                    if (items.size > 2) {
                        items = ArrayList(items.take(2))
                    }
                }
                if (items.isEmpty()) continue
                for (base in best[i]) {
                    for (item in items) {
                        var bonus = if (k >= 2) 5_500 * (k - 1) else 0
                        if (i == 0 && pronouns.contains(item.text)) bonus += 1_500
                        val prev = base.parts.lastOrNull()
                        if (prev != null) {
                            if (pronouns.contains(prev.text) && (transitivePredicates.contains(item.text) || commonPredicates.contains(item.text))) {
                                bonus += 2_800
                            }
                            if (transitivePredicates.contains(prev.text) && pronouns.contains(item.text)) {
                                bonus += 3_200
                            }
                        }
                        val s = base.score + item.score - segmentPenalty + bonus
                        best[i + k].add(MandarinPath(s, base.parts + item))
                    }
                }
                if (best[i + k].size > beamSize) {
                    best[i + k].sortByDescending { it.score }
                    val kept = best[i + k].take(beamSize)
                    best[i + k].clear()
                    best[i + k].addAll(kept)
                }
            }
        }

        val finals = best[count].filter { it.parts.size >= 2 }
        if (finals.isEmpty()) return emptyList()
        val script = _options.script
        return finals.take(2).map { path ->
            MandarinSentenceResult(
                text = path.parts.joinToString("") { if (script == ScriptOutput.SIMPLIFIED) it.simp else it.text },
                traditional = path.parts.joinToString("") { it.text },
                pinyin = path.parts.joinToString(" ") { it.pinyin },
                score = path.score
            )
        }
    }

    internal fun resolvePreferredFunctionWords(word: String, opts: EngineOptions): String {
        val prefs = opts.effectivePreferredVariants
        fun pref(tag: String, fallback: String): String =
            prefs[tag] ?: defaultWritingByTag[tag] ?: fallback

        val prefLeqSingle = pref("{leq/laq}", "在")
        val prefLeqHe = pref("{leq he}", "扗許")
        val prefLeqKe = pref("{leq ke}", "扗居")
        val prefLeqLaq = pref("{leq laq}", "垃拉")
        val prefLeqLaon = pref("{leq laon}", "扗丄")
        val prefGeq = pref("{geq}", "箇")
        val prefE = pref("{e}", "埃")
        val prefGhaLi = pref("{gha li}", "何裏")
        val prefTaq = pref("{taeq}", "𡍲")
        val prefLaon = prefs["{laon}（上面）"] ?: prefs["{laon}"] ?: defaultWritingByTag["{laon}（上面）"] ?: defaultWritingByTag["{laon}"] ?: "丄"
        val prefClf = pref("{gheq}（量詞）", "個")
        val prefPoss = prefs["{gheq}（所屬）"] ?: prefs["{gheq}"] ?: defaultWritingByTag["{gheq}（所屬）"] ?: "个"
        val prefVaq = pref("{va}", "伐")
        val prefLau = pref("{lau}", "咾")
        val prefMeq = pref("{meq}", "末")
        val prefVeq = pref("{veq}", "弗")
        val prefViau = pref("{viau}", "覅")
        val prefMMeq = pref("{m meq}", "嘸沒")
        val prefNon = pref("{non}", "儂")
        val prefAqLa = pref("{aq la}", "阿拉")
        val prefNa = pref("{na}", "㑚")
        val prefYi = pref("{yi}", "伊")
        val prefPeq = pref("{peq}", "撥")

        var w = word
        if (w.contains('{')) {
            w = w
                .replace("{leq/laq}", prefLeqSingle)
                .replace("{leq he}", prefLeqHe)
                .replace("{leq ke}", prefLeqKe)
                .replace("{leq laq}", prefLeqLaq)
                .replace("{leq laon}", prefLeqLaon)
                .replace("{geq}", prefGeq)
                .replace("{e}", prefE)
                .replace("{gha li}", prefGhaLi)
                .replace("{taeq}", prefTaq)
                .replace("{laon}（上面）", prefLaon)
                .replace("{laon shian}", prefLaon + "向")
                .replace("{tsau laon}", "早$prefLaon")
                .replace("{tson laon}", "中$prefLaon")
                .replace("{laon}", prefLaon)
                .replace("{gheq}（量詞）", prefClf)
                .replace("{gheq}（所屬）", prefPoss)
                .replace("{va}", prefVaq)
                .replace("{lau}", prefLau)
                .replace("{meq}", prefMeq)
                .replace("{veq}", prefVeq)
                .replace("{viau}", prefViau)
                .replace("{m meq}", prefMMeq)
                .replace("{non}", prefNon)
                .replace("{aq la}", prefAqLa)
                .replace("{na}", prefNa)
                .replace("{yi}", prefYi)
                .replace("{peq}", prefPeq)
        }

        return when (w) {
            "對勿起", "對弗起" -> "對${prefVeq}起"
            "勿客氣", "弗客氣" -> "${prefVeq}客氣"
            "差勿多", "差弗多" -> "差${prefVeq}多"
            "怪勿得", "怪弗得" -> "怪${prefVeq}得"
            "勿曉得", "弗曉得" -> "${prefVeq}曉得"
            "是勿是", "是弗是" -> "是${prefVeq}是"
            "拎勿清", "拎弗清" -> "拎${prefVeq}清"
            "謝謝儂", "謝謝𡢿" -> "謝謝$prefNon"
            "儂好", "𡢿好" -> "${prefNon}好"
            "扗許", "勒海", "垃壗", "勒壗", "在許", "來海", "辣海" -> prefLeqHe
            "扗居", "勒該", "垃垓", "垃該", "在居", "扗該", "來該", "辣蓋" -> prefLeqKe
            "垃拉", "勒拉", "在扗", "辣辣" -> prefLeqLaq
            "扗丄", "勒浪", "拉浪", "來浪", "辣浪", "垃埌" -> prefLeqLaon
            "丄向", "浪向", "埌向", "上向" -> prefLaon + "向"
            "早丄", "早浪", "早埌" -> "早$prefLaon"
            "早丄向", "早浪向", "早埌向", "早上向" -> "早${prefLaon}向"
            "中丄", "中浪", "中埌" -> "中$prefLaon"
            "中丄向", "中浪向", "中埌向", "中上向" -> "中${prefLaon}向"
            "箇個", "搿個", "嗰個", "格個", "箇个", "搿个" -> prefGeq + prefClf
            "箇𡍲", "搿𡍲", "箇搭", "搿搭", "嗰搭", "格搭", "箇墶", "搿墶" -> prefGeq + prefTaq
            "箇歇", "搿歇", "嗰歇" -> prefGeq + "歇"
            "箇能", "搿能", "個能" -> prefGeq + "能"
            "箇面", "搿面", "嗰面", "格面" -> prefGeq + "面"
            "箇點", "搿點", "嗰點" -> prefGeq + "點"
            "箇眼", "搿眼" -> prefGeq + "眼"
            "箇種", "搿種", "嗰種", "格種" -> prefGeq + "種"
            "埃個", "哀個", "埃个", "哀个" -> prefE + prefClf
            "埃𡍲", "哀𡍲", "埃搭", "哀搭", "埃墶", "哀墶" -> prefE + prefTaq
            "埃能", "哀能" -> prefE + "能"
            "埃面", "哀面" -> prefE + "面"
            "埃點", "哀點" -> prefE + "點"
            "何裏", "阿里", "嚡裏", "阿裏" -> prefGhaLi
            "何裏𡍲", "阿里𡍲", "嚡裏𡍲", "何裏搭", "阿里搭", "嚡裏搭", "何裏墶", "阿里墶", "嚡裏墶" -> prefGhaLi + prefTaq
            "何裏個", "阿里個", "嚡裏個" -> prefGhaLi + prefClf
            "伊拉", "佢拉", "渠拉" -> prefYi + "拉"
            "伊個", "伊个" -> prefYi + prefClf
            "伊𡍲", "伊搭", "伊墶" -> prefYi + prefTaq
            "撥拉", "畀拉" -> prefPeq + "拉"
            "撥我", "畀我" -> prefPeq + "我"
            "撥儂", "畀儂", "撥𡢿", "畀𡢿" -> prefPeq + prefNon
            "撥伊", "畀伊", "撥佢", "畀佢", "撥渠", "畀渠" -> prefPeq + prefYi
            "弗", "勿" -> prefVeq
            "覅", "嫑" -> prefViau
            "嘸沒", "嘸末" -> prefMMeq
            "儂", "𡢿" -> prefNon
            "阿拉", "我拉" -> prefAqLa
            "㑚", "倷" -> prefNa
            "伊", "佢", "渠" -> prefYi
            "撥", "畀" -> prefPeq
            "伐", "𠲎" -> prefVaq
            "咾", "嘮" -> prefLau
            "末", "麼" -> prefMeq
            "𡍲", "墶" -> prefTaq
            else -> w
        }
    }

    companion object {
        internal val mandarinStandaloneInitials: Set<String> = setOf(
            "zh", "ch", "sh",
            "b", "p", "m", "f", "d", "t", "n", "l",
            "g", "k", "h", "j", "q", "x",
            "r", "z", "c", "s", "y", "w"
        )

        internal val curatedLexiconSources: Set<String> = setOf(
            "zaonhe", "suwu", "extra", "fw", "manual", "rime"
        )

        private fun annotationSourceTier(source: String): Int = when (source) {
            "extra", "manual", "fw" -> 3
            "zaonhe", "suwu" -> 2
            "rime" -> 1
            else -> 0
        }

        private fun applyUserEnglishCasing(canonical: String, isAllCaps: Boolean, isTitleCase: Boolean): String {
            if (isAllCaps) return canonical.uppercase()
            if (isTitleCase) {
                val hasInternalUpper = canonical.drop(1).any { it.isUpperCase() }
                if (hasInternalUpper || canonical.firstOrNull()?.isUpperCase() == true) {
                    return canonical
                }
                val first = canonical.firstOrNull() ?: return canonical
                return first.uppercaseChar() + canonical.drop(1)
            }
            return canonical
        }

        private val canonicalSpecialEnglishKeys: Set<String> = setOf(
            "ok", "ios", "ipad", "iphone", "ipod", "imac", "mac", "macbook", "macos", "ipados", "watchos", "tvos", "visionos",
            "airpods", "airdrop", "airplay", "airtag", "icloud", "facetime", "imessage", "appstore", "testflight", "carplay", "magsafe", "siri", "safari",
            "ai", "agi", "llm", "llms", "nlp", "gpt", "chatgpt", "openai", "claude", "gemini", "deepseek", "copilot",
            "api", "apis", "sdk", "ide", "cli", "json", "yaml", "toml", "xml", "csv", "tsv", "html", "css", "sql", "sqlite", "mysql",
            "wifi", "bluetooth", "nfc", "usb", "typec", "hdmi", "pdf", "url", "uri", "http", "https", "ssh", "ssl", "tls", "dns", "vpn", "gps",
            "cpu", "gpu", "npu", "ssd", "hdd", "oled", "lcd", "hdr", "fps", "rgb",
            "gif", "jpg", "jpeg", "png", "svg", "mp3", "mp4", "apk", "dmg", "exe",
            "tv", "pc", "github", "gitlab", "xcode", "vscode", "docker", "linux", "windows", "android",
            "wechat", "alipay", "google", "gmail", "youtube", "chrome", "microsoft", "amazon", "instagram", "whatsapp", "tiktok", "reddit", "discord", "telegram", "spotify", "netflix",
            "adhd", "ocd", "ptsd", "asd", "bpd", "mbti", "intj", "intp", "entj", "entp", "infj", "infp", "enfj", "enfp",
            "icu", "dna", "rna", "mri", "cpr", "bmi", "covid", "hiv", "hpv", "fda", "cdc",
            "sns", "kol", "koc", "mcn", "vlog", "vlogs", "plog", "ootd", "grwm", "asmr", "bgm", "ost", "bbs", "vip", "svip", "diy", "faq",
            "lol", "lmao", "rofl", "omg", "wtf", "btw", "idk", "imo", "imho", "tbh", "brb", "afk", "mvp", "npc", "rpg",
            "asap", "fyi", "tbd", "tba", "tbc", "aka", "rip", "atm", "otp", "pov", "irl", "tldr", "nsfw", "fomo", "yolo",
            "ppt", "powerpoint", "excel", "keynote", "outlook", "notion", "figma",
            "kpi", "okr", "roi", "gmv", "dau", "mau", "seo", "ceo", "cfo", "cto", "coo", "cmo", "cio",
            "b2b", "b2c", "c2c", "o2o", "saas", "crm", "erp", "sop", "nda", "ipo", "gdp", "cpi", "etf", "esg", "mba", "phd", "gpa", "ielts", "toefl",
            "navi", "app", "apps", "email", "emails", "emoji", "emojis", "podcast", "swift", "swiftui", "python", "javascript", "typescript", "kotlin"
        )

        private val curatedTwoLetterEnglishKeys: Set<String> = setOf(
            "ai", "ui", "ux", "hr", "pr", "pm", "qa", "qr", "dm", "tv", "pc", "id", "ip", "vr", "ar", "cv", "mv", "cp", "gg", "pk", "vp"
        )

        private val alternateEnglishForms: Map<String, List<String>> = mapOf(
            "its" to listOf("it's"),
            "ill" to listOf("I'll"),
            "were" to listOf("we're"),
            "well" to listOf("we'll"),
            "id" to listOf("ID", "I'd"),
            "hes" to listOf("he's"),
            "shes" to listOf("she's"),
            "wed" to listOf("we'd"),
            "hed" to listOf("he'd"),
            "shed" to listOf("she'd"),
            "shell" to listOf("she'll"),
            "hell" to listOf("he'll"),
            "led" to listOf("LED"),
            "ram" to listOf("RAM"),
            "pm" to listOf("PM"),
            "am" to listOf("AM"),
            "us" to listOf("US"),
            "it" to listOf("IT"),
            "os" to listOf("OS"),
            "ip" to listOf("IP"),
            "up" to listOf("UP"),
            "apple" to listOf("Apple"),
            "python" to listOf("Python")
        )

        private val commonEnglishTypos: Map<String, String> = mapOf(
            "teh" to "the", "adn" to "and", "taht" to "that", "tihs" to "this", "waht" to "what",
            "wiht" to "with", "ahve" to "have", "fro" to "for", "jsut" to "just", "firts" to "first",
            "recieve" to "receive", "definately" to "definitely", "seperate" to "separate",
            "occured" to "occurred", "untill" to "until", "wich" to "which", "thier" to "their",
            "becuase" to "because", "beacuse" to "because", "adress" to "address", "wierd" to "weird",
            "freind" to "friend", "tommorow" to "tomorrow", "tomorow" to "tomorrow",
            "goverment" to "government", "enviroment" to "environment", "accomodate" to "accommodate",
            "neccessary" to "necessary", "truely" to "truly", "impatiant" to "impatient",
            "iphnoe" to "iPhone", "adhhd" to "ADHD", "chatgtp" to "ChatGPT", "javascrpit" to "JavaScript"
        )

        private val topSingleLetterEnglishWords: Map<Char, List<String>> = mapOf(
            'a' to listOf("a", "and", "are", "about", "all", "as"),
            'b' to listOf("be", "but", "by", "back", "been", "best"),
            'c' to listOf("can", "can't", "could", "check", "call"),
            'd' to listOf("do", "don't", "did", "didn't", "day"),
            'e' to listOf("email", "even", "every", "each", "end"),
            'f' to listOf("for", "from", "first", "find", "free"),
            'g' to listOf("good", "get", "going", "great", "go"),
            'h' to listOf("have", "how", "he", "here", "hello"),
            'i' to listOf("I", "in", "is", "it", "I'm", "if"),
            'j' to listOf("just", "job", "join", "JSON", "July"),
            'k' to listOf("know", "keep", "key", "kind", "KPI"),
            'l' to listOf("like", "let", "let's", "look", "love"),
            'm' to listOf("me", "my", "more", "make", "much"),
            'n' to listOf("not", "no", "new", "now", "need"),
            'o' to listOf("of", "on", "or", "OK", "out", "one"),
            'p' to listOf("please", "people", "part", "place", "PPT"),
            'q' to listOf("question", "quick", "quite", "QA", "QR"),
            'r' to listOf("right", "really", "read", "run", "ROI"),
            's' to listOf("so", "see", "some", "should", "SNS"),
            't' to listOf("the", "to", "this", "that", "thanks"),
            'u' to listOf("up", "use", "us", "until", "UI"),
            'v' to listOf("very", "view", "version", "video", "VIP"),
            'w' to listOf("with", "we", "what", "will", "would"),
            'x' to listOf("Xcode", "XML", "Xbox", "XR"),
            'y' to listOf("you", "your", "you're", "yes", "year"),
            'z' to listOf("Zoom", "zero", "zone", "ZIP")
        )

        private val englishNextWordMap: Map<String, List<String>> = mapOf(
            "i" to listOf("am", "have", "think", "don't", "can", "will", "want", "need"),
            "i'm" to listOf("going", "not", "so", "sorry", "sure", "in", "here", "happy"),
            "i've" to listOf("been", "got", "seen", "had", "never"),
            "i'll" to listOf("be", "let", "check", "send", "see", "take"),
            "i'd" to listOf("like", "love", "prefer", "say", "rather"),
            "you" to listOf("are", "can", "have", "know", "want", "need"),
            "you're" to listOf("welcome", "right", "going", "so", "not"),
            "we" to listOf("are", "can", "have", "will", "need", "should"),
            "we're" to listOf("going", "not", "here", "looking", "ready"),
            "they" to listOf("are", "have", "can", "will", "were"),
            "he" to listOf("is", "was", "has", "can", "said"),
            "she" to listOf("is", "was", "has", "can", "said"),
            "it" to listOf("is", "was", "will", "works", "looks", "can"),
            "it's" to listOf("a", "not", "been", "great", "good", "OK"),
            "that's" to listOf("great", "right", "why", "good", "fine", "true"),
            "what's" to listOf("up", "going", "new", "your", "the"),
            "let's" to listOf("go", "see", "get", "make", "talk", "try"),
            "let" to listOf("me", "us", "it", "them"),
            "don't" to listOf("know", "worry", "have", "think", "want", "forget"),
            "can't" to listOf("wait", "find", "believe", "see", "make"),
            "didn't" to listOf("know", "get", "have", "see", "mean"),
            "doesn't" to listOf("work", "matter", "have", "make", "seem"),
            "thank" to listOf("you", "goodness", "God"),
            "thanks" to listOf("for", "again", "a", "so"),
            "good" to listOf("morning", "night", "luck", "idea", "afternoon", "job"),
            "happy" to listOf("birthday", "new", "to", "for", "weekend"),
            "looking" to listOf("forward", "for", "at", "good", "into"),
            "forward" to listOf("to"),
            "see" to listOf("you", "if", "what", "the", "soon"),
            "can" to listOf("you", "I", "we", "be", "help"),
            "could" to listOf("you", "be", "have", "please"),
            "would" to listOf("you", "like", "be", "love"),
            "should" to listOf("be", "have", "we", "I"),
            "will" to listOf("be", "have", "do", "let", "get"),
            "how" to listOf("are", "about", "much", "many", "to", "is"),
            "what" to listOf("is", "are", "about", "time", "do", "if"),
            "when" to listOf("you", "I", "is", "are", "it"),
            "where" to listOf("are", "is", "to", "can", "you"),
            "why" to listOf("not", "is", "are", "did", "don't"),
            "nice" to listOf("to", "work", "day", "job", "one"),
            "sorry" to listOf("for", "about", "to", "I"),
            "please" to listOf("let", "check", "find", "send", "help"),
            "make" to listOf("sure", "sense", "it", "a"),
            "take" to listOf("care", "a", "it", "time", "out"),
            "feel" to listOf("free", "like", "better", "good"),
            "talk" to listOf("to", "soon", "later", "about"),
            "best" to listOf("regards", "wishes", "way", "of"),
            "kind" to listOf("regards", "of"),
            "no" to listOf("problem", "worries", "way", "longer", "idea"),
            "not" to listOf("sure", "yet", "only", "working", "bad"),
            "so" to listOf("much", "good", "far", "sorry", "many"),
            "too" to listOf("much", "many", "late", "bad"),
            "very" to listOf("much", "good", "nice", "well", "important"),
            "a" to listOf("lot", "few", "little", "bit", "new", "good"),
            "of" to listOf("the", "course", "this", "my", "all"),
            "in" to listOf("the", "a", "my", "this", "addition", "order"),
            "on" to listOf("the", "my", "time", "this", "a"),
            "to" to listOf("the", "be", "do", "get", "make", "see", "go"),
            "for" to listOf("the", "your", "you", "me", "a", "example"),
            "at" to listOf("the", "least", "all", "home", "work", "first"),
            "by" to listOf("the", "now", "default", "way"),
            "as" to listOf("well", "soon", "a", "possible", "usual"),
            "with" to listOf("the", "you", "my", "a", "this"),
            "from" to listOf("the", "my", "now", "here"),
            "about" to listOf("the", "it", "this", "to", "that"),
            "have" to listOf("a", "to", "been", "any", "fun"),
            "has" to listOf("been", "a", "to", "no"),
            "is" to listOf("a", "the", "not", "it", "still", "good"),
            "are" to listOf("you", "not", "the", "still", "going"),
            "was" to listOf("a", "not", "the", "very", "so"),
            "social" to listOf("media", "network"),
            "artificial" to listOf("intelligence"),
            "machine" to listOf("learning"),
            "open" to listOf("source", "up", "the"),
            "user" to listOf("interface", "experience")
        )

        private val extraGrammarClusterWords: Set<String> = setOf(
            "我", "你", "您", "他", "她", "它", "我們", "你們", "他們", "她們", "它們",
            "這", "那", "哪", "誰", "啥", "這個", "那個", "哪個", "這裏", "那裏", "哪裏",
            "的", "了", "嗎", "呢", "吧", "啊", "呀", "哇", "喔", "哦", "噢",
            "不", "沒", "別", "很", "在"
        )

        private val bareSplitSyllables: Set<String> = setOf("a", "e", "i", "o", "u", "y", "m", "n", "r")
        private val diphthongSplitVowels: Set<String> = setOf("o", "u")
        private val mandarinBareSplitSyllables: Set<String> = setOf("a", "e", "o")
        private val mandarinDiphthongSplitVowels: Set<String> = setOf("o")

        private val dativePeqWords: Set<String> = setOf(
            "買撥", "送撥", "先撥", "併撥", "再撥儂", "傳撥儂", "傳撥我",
            "弗撥", "撥了", "撥人家", "也撥", "是撥", "就撥", "沒撥", "撥拉篤"
        )

        internal val pronouns: Set<String> = setOf(
            "儂", "𡢿", "我", "伊", "佢", "渠", "阿拉", "我拉", "伊拉", "佢拉", "渠拉", "㑚", "倷",
            "你", "他", "她", "它", "我們", "你們", "他們", "她們"
        )
        private val wuPronouns: Set<String> = setOf(
            "儂", "𡢿", "我", "伊", "佢", "渠", "阿拉", "我拉", "伊拉", "佢拉", "渠拉", "㑚", "倷"
        )
        private val mandarinPronouns: Set<String> = setOf(
            "你", "您", "他", "她", "它", "我們", "你們", "他們", "她們", "它們",
            "這", "那", "哪", "這個", "那個", "哪個", "誰"
        )
        private val progressiveMarkers: Set<String> = setOf(
            "在", "正在", "扗", "勒", "垃", "辣", "扗許", "勒海", "垃壗", "勒壗", "在許", "來海", "辣海",
            "扗居", "勒該", "垃垓", "辣蓋", "垃拉", "勒拉", "辣辣", "扗丄", "勒浪", "拉浪", "來浪", "辣浪", "垃埌"
        )
        private val interrogativeWords: Set<String> = setOf(
            "什麼", "啥", "什麼東西", "啥物事", "什麼人", "啥人", "誰",
            "什麼時候", "啥辰光", "爲什麼", "爲啥", "做什麼", "幹什麼", "做啥",
            "怎麼", "怎樣", "怎麼樣", "哪能", "哪裏", "阿里", "何裏", "幾化", "多少"
        )
        private val demonstratives: Set<String> = setOf(
            "箇個", "搿個", "嗰個", "格個", "箇个", "搿个", "迭個", "迭个", "埃個", "哀個", "埃个", "哀个",
            "箇𡍲", "搿𡍲", "箇搭", "搿搭", "箇墶", "搿墶", "迭𡍲", "迭搭", "迭墶", "埃𡍲", "埃搭", "埃墶",
            "箇", "搿", "嗰", "格", "迭", "埃", "哀", "啥", "啥人", "哪能", "幾",
            "這個", "那個", "哪個", "這裏", "那裏", "哪裏"
        )
        private val classifiers: Set<String> = setOf(
            "個", "个", "嗰", "隻", "本", "雙", "家", "人", "樣", "點", "趟", "回", "塊", "件",
            "記", "頓", "場", "陣", "聲", "口", "眼", "碗", "杯", "客", "盤", "瓶", "張", "條",
            "頂", "部", "輛", "座", "間", "位", "種", "批", "套", "頁", "句", "封", "支", "顆"
        )
        internal val commonPredicates: Set<String> = setOf(
            "扗許", "勒海", "垃壗", "垃拉", "歡喜", "喜歡", "曉得", "知道", "認得", "認識",
            "是", "有", "好", "講", "說", "做", "幹", "去", "來", "要", "會", "能", "可以",
            "勿", "弗", "不", "覅", "不要", "嘸沒", "沒有", "喫", "吃", "喝", "看", "想", "買",
            "玩", "白相", "睏", "睏覺", "睡", "睡覺", "做什麼", "幹什麼", "做啥",
            "老", "很", "也", "都"
        )
        internal val transitivePredicates: Set<String> = setOf(
            "歡喜", "喜歡", "愛", "曉得", "知道", "認得", "認識", "尋", "找", "看", "望",
            "幫", "相幫", "撥", "畀", "給", "問", "講", "說", "做", "幹", "吃", "喫", "喝", "買", "玩",
            "罵", "打", "謝謝", "請", "叫", "等", "陪", "想", "要", "有", "是", "爲", "怕", "恨", "信", "相信"
        )
        private val degreeAndNegationAdverbs: Set<String> = setOf(
            "弗", "勿", "不", "老", "很", "蠻", "忒", "頂", "太", "挺", "也", "都"
        )
        private val pureDegreeAdverbs: Set<String> = setOf(
            "老", "蠻", "忒", "頂", "太", "挺", "邪氣", "交關", "真", "好", "實在", "非常", "特別", "過於"
        )
        private val qualitativeAdjectives: Set<String> = setOf(
            "好", "冷", "熱", "靈", "大", "小", "多", "少", "快", "慢", "早", "晏", "晚", "遲", "貴", "便宜",
            "近", "遠", "長", "短", "高", "低", "胖", "瘦", "新", "舊", "香", "鮮", "甜", "鹹",
            "辣", "苦", "酸", "難", "對", "錯", "忙", "空", "累", "餓", "飽", "亮", "暗", "重", "輕",
            "髒", "亂", "臭", "美", "帥", "醜", "壞", "差", "棒", "傻", "呆", "笨", "蠢", "懶", "煩",
            "軟", "硬", "爛", "熟", "焦", "酥", "嫩", "淡", "濃", "厚", "薄", "闊", "寬", "狹", "窄",
            "深", "淺", "粗", "細", "直", "彎", "平", "穩", "準", "齊", "緊", "鬆", "響", "活", "像", "清", "明", "白",
            "乾淨", "清爽", "適意", "寫意", "舒服", "結棍", "靈光", "聰明", "漂亮", "可愛", "客氣",
            "開心", "快活", "高興", "光火", "生氣", "討厭", "觸氣", "懶惰", "懶樸", "無聊", "厭氣",
            "厲害", "熱鬧", "鬧猛", "害羞", "倒霉", "小氣", "過分", "離譜", "麻煩", "重要", "奇怪",
            "好看", "好喫", "好吃", "好聽", "好玩", "好笑", "老卵", "老𡳞", "有腔調", "紮臺型",
            "推板", "蹩腳", "恘", "齷齪", "邋遢", "戇", "難過", "傷心", "喫力", "要緊", "便當", "方便"
        )
        private val pureAdverbsIncompatibleWithDegree: Set<String> = setOf(
            "更", "再", "又", "也", "都", "儕", "才", "就", "只", "剛", "偏", "卻"
        )
        private val nonProgressivePredicates: Set<String> = setOf(
            "是", "有", "好", "要", "會", "能", "可以", "勿", "弗", "不", "覅", "不要", "嘸沒", "沒有",
            "曉得", "知道", "認得", "認識", "歡喜", "喜歡", "愛", "怕", "恨", "信", "相信", "老", "很", "也", "都"
        )
        internal val complementTakingVerbs: Set<String> = setOf(
            "講", "說", "話", "做", "幹", "辦", "燒", "煮", "炒", "烤", "蒸", "炸", "汏", "洗", "揩",
            "寫", "讀", "念", "看", "望", "張", "聽", "聞", "摸", "走", "跑", "飛", "跳", "爬", "游", "騎", "逃",
            "喫", "吃", "喝", "咬", "嚼", "吞", "咽", "睏", "睡", "躺", "坐", "立", "站", "蹲", "登", "住", "靠",
            "記", "拿", "抓", "拎", "搬", "抬", "扛", "拉", "推", "擺", "囥", "放", "裝", "塞", "掛", "貼", "縛", "綁",
            "關", "開", "穿", "戴", "買", "賣", "學", "考", "教", "問", "答", "對", "算", "畫", "拍", "唱", "演",
            "打", "罵", "笑", "哭", "叫", "喊", "氣", "嚇", "餓", "凍", "熱", "累", "痛", "癢", "急", "忙",
            "忘", "忘記", "曉", "懂", "認", "尋", "找", "想", "猜", "信", "合", "談", "聊", "玩", "白相",
            "來", "去", "進", "出", "上", "下", "過", "轉", "回", "用", "養", "請", "配", "比", "跟", "經",
            "受", "忍", "撐", "擋", "改", "修", "醫", "治", "救", "管", "賺", "花", "借", "還", "付", "揀", "選",
            "變", "長", "生", "死", "殺", "贏", "輸"
        )
        private val complementTakingMultiCharPredicates: Set<String> = setOf(
            "歡喜", "喜歡", "開心", "快活", "高興", "適意", "寫意", "舒服", "難過", "傷心", "光火", "生氣",
            "齷齪", "邋遢", "喫力", "便當", "方便", "白相", "忘記", "打扮", "收拾", "整理", "準備",
            "表現", "發揮", "解釋", "介紹", "照顧", "保護", "控制", "處理", "解決", "配合", "合作",
            "比賽", "練習", "複習", "學習", "工作", "生活", "休息", "鍛煉", "運動"
        )
        private val postDeResultativeComplements: Set<String> = setOf(
            "落", "起", "動", "見", "懂", "着", "著", "到", "出", "開", "下", "進", "上", "過", "來",
            "牢", "脫", "光", "完", "消", "及", "住", "成", "通", "掉", "醒", "飽", "穿", "透", "破", "化", "慣", "煞", "死",
            "出來", "出去", "進來", "進去", "下來", "下去", "上來", "上去", "起來", "過來", "過去", "轉來", "轉去", "攏來",
            "要命", "要死", "弗了", "勿了", "不了", "弗得了", "勿得了", "不得了", "一塌糊塗", "邪氣", "交關"
        )
        private val corePotentialComplementMarkers: Set<String> = setOf(
            "落", "起", "動", "見", "懂", "着", "著", "消", "及", "牢", "住", "成", "通", "掉", "醒", "透", "破", "慣"
        )
        private val directionalVerbsTakingDeQu: Set<String> = setOf(
            "過", "下", "出", "進", "上", "回", "轉", "開"
        )
        private val motionSpeedVerbs: Set<String> = setOf(
            "走", "跑", "飛", "跳", "爬", "游", "騎", "開", "逃"
        )
        private val nonFinalPureDegreeAdverbs: Set<String> = setOf(
            "蠻", "忒", "頂", "太", "挺", "非常", "過於"
        )
        private val complementMarkers: Set<String> = setOf("得", "脫", "煞", "牢", "着", "好")

        internal fun isComplementTakingPredicate(text: String): Boolean {
            if (text.isEmpty() || text.endsWith("得")) return false
            if (text.codePointLen() == 1) {
                return complementTakingVerbs.contains(text) ||
                    (qualitativeAdjectives.contains(text) && text != "老")
            }
            return complementTakingVerbs.contains(text) || complementTakingMultiCharPredicates.contains(text)
        }

        private fun isValidPostDeComplement(curr: Entry, headPredicate: String?, isEnd: Boolean): Boolean {
            if (curr.fwTag == "{ku}") return true
            if (!isEnd && (curr.fwTag == "{veq}" || curr.text == "弗" || curr.text == "勿" || curr.text == "不")) {
                return true
            }
            if (isGrammaticalFunctionTag(curr.fwTag)) return false
            if (curr.text == "了") return curr.reading == "liau"
            if (curr.text == "去") {
                return headPredicate != null && directionalVerbsTakingDeQu.contains(headPredicate)
            }
            if (postDeResultativeComplements.contains(curr.text) || qualitativeAdjectives.contains(curr.text)) {
                return true
            }
            if (!isEnd && pureDegreeAdverbs.contains(curr.text)) {
                return true
            }
            return false
        }
        private val sentenceInitialConjunctives: Set<String> = setOf(
            "如果", "假使", "其實", "因爲", "所以", "但是", "不過", "可是", "雖然", "既然", "原來", "難怪", "怪弗得", "怪勿得", "乃末"
        )
        private val sentenceFinalParticles: Set<String> = setOf(
            "了", "哉", "伐", "𠲎", "否", "个", "咾", "罷", "吧", "啊", "呀", "喔", "呢", "哇", "末", "朆"
        )
        private val determinersAndNumerals: Set<String> = setOf(
            "箇", "搿", "嗰", "格", "迭", "埃", "哀", "伊", "這", "那", "哪", "啥", "幾",
            "一", "兩", "二", "三", "四", "五", "六", "七", "八", "九", "十", "半", "每", "各"
        )

        internal fun isGrammaticalFunctionTag(tag: String?): Boolean =
            tag != null && tag.startsWith("{")

        internal fun isLexicalVariantTag(tag: String?): Boolean =
            tag != null && tag.startsWith("[")

        private val modalExclamationSuffixes: Set<String> = setOf("啊", "呀", "哇", "喔", "哦", "噢", "啦", "囉")

        private fun sentencePathBridgesExtraBoundaries(
            path: SentencePath,
            tokens: List<Syllabifier.Token>,
            extraBoundaries: List<Int>
        ): Boolean {
            if (extraBoundaries.isEmpty()) return true
            data class Span(val start: Int, val end: Int, val entry: Entry)
            val spans = ArrayList<Span>(path.parts.size)
            var tokIdx = 0
            for (part in path.parts) {
                val k = max(1, part.reading.split(" ").count { it.isNotEmpty() })
                if (tokIdx + k > tokens.size) return false
                val startPos = tokens[tokIdx].start
                val endPos = tokens[tokIdx + k - 1].end
                spans.add(Span(startPos, endPos, part))
                tokIdx += k
            }
            if (tokIdx != tokens.size) return false
            for (b in extraBoundaries) {
                val covering = spans.firstOrNull { it.start < b && b < it.end } ?: return false
                val e = covering.entry
                if (e.source != "user" && e.score < 4_200) return false
                if (e.text.codePointLen() == 2) {
                    val last = e.text.toCodePointStrings().lastOrNull()
                    if (last != null && modalExclamationSuffixes.contains(last) && e.score < 9_500) {
                        return false
                    }
                }
            }
            return true
        }
        private val standaloneColloquialReading: Map<String, String> = mapOf(
            "問" to "men",
            "大" to "du",
            "人" to "gnin",
            "生" to "san",
            "學" to "ghoq",
            "聽" to "thin",
            "物" to "meq",
            "熟" to "zoq",
            "白" to "baq",
            "日" to "gniq",
            "貴" to "ciu"
        )

        internal val singleCharMandarinFunctionTriggers: Set<String> = setOf(
            "給", "你", "您", "他", "她", "它", "的", "不", "沒", "別", "嗎", "很", "這", "那", "誰", "在", "挺", "太", "最"
        )

        private val safeSingleCharTriggers: Set<String> = setOf(
            "你", "您", "他", "她", "它", "這", "那", "不", "別", "給", "的", "嗎", "很", "太", "挺", "最", "誰"
        )

        private val degreeAndNegPrecedingMarkers: Set<String> = setOf(
            "很", "太", "挺", "最", "老", "忒", "蠻", "頂", "不", "弗", "勿", "常", "於", "真", "好"
        )

        private val degreeModifiedSinglePredicates: Set<String> = setOf(
            "髒", "晚", "遲", "差", "壞", "傻", "呆", "棒"
        )

        private val progressiveFollowChars: Set<String> = setOf(
            "做", "幹", "看", "吃", "玩", "睡", "忙", "等", "想", "說", "聽", "寫", "讀", "走", "跑", "笑", "哭", "找"
        )

        private val nonDegreeTaiPrefixes: List<String> = listOf(
            "太陽", "太空", "太太", "老太", "太平", "太子", "太后", "太上", "太監", "太極",
            "太湖", "太倉", "太原", "太古", "太醫", "太師", "太傅", "太保", "太公", "太婆",
            "太爺", "太奶", "太姥", "太歲", "太守", "太學", "太廟", "太史", "太宰", "太白"
        )
        private val nonDegreeTingPrefixes: List<String> = listOf(
            "挺身", "挺拔", "挺進", "挺立", "挺舉", "挺住", "筆挺", "力挺"
        )
        private val nonDegreeZuiPrefixes: List<String> = listOf(
            "最後", "最近", "最終", "最初", "最多", "最少", "最高法", "最低保"
        )

        internal fun isNonDegreeTaiWord(text: String): Boolean =
            nonDegreeTaiPrefixes.any { text.startsWith(it) || text.contains(it) }

        internal fun isNonDegreeTingWord(text: String): Boolean =
            nonDegreeTingPrefixes.any { text.startsWith(it) || text.contains(it) }

        internal fun isNonDegreeZuiWord(text: String): Boolean =
            nonDegreeZuiPrefixes.any { text.startsWith(it) || text.contains(it) }

        internal fun canSentenceCandidateTriggerSuggestion(text: String): Boolean {
            if (text.codePointLen() < 2 || protectedNonCompositionalWords.contains(text)) return false
            if (text.contains("不")) return true
            return isProductiveDegreePhrase(text)
        }

        internal fun isDegreeTargetPredicate(rest: String): Boolean {
            if (rest.isEmpty()) return false
            val restCps = rest.toCodePointStrings()
            val core = if (restCps.size >= 2 && restCps.last() == "了") {
                restCps.dropLast(1).joinToString("")
            } else {
                rest
            }
            if (core.isEmpty()) return false
            if (qualitativeAdjectives.contains(core) || commonPredicates.contains(core) || transitivePredicates.contains(core)) {
                return true
            }
            if (rest.endsWith("了")) return true
            val coreCps = core.toCodePointStrings()
            if (coreCps.size >= 2 && (core.startsWith("好") || core.startsWith("不") || core.startsWith("難") || core.startsWith("可") || core.startsWith("有"))) {
                return true
            }
            return false
        }

        internal fun isProductiveDegreePhrase(text: String): Boolean {
            val cps = text.toCodePointStrings()
            if (cps.size < 2 || protectedNonCompositionalWords.contains(text)) return false
            if (text.startsWith("很")) return cps.size >= 2
            if (text.startsWith("非常") || text.startsWith("過於")) return cps.size >= 3
            if (text.startsWith("太") && !isNonDegreeTaiWord(text)) {
                return isDegreeTargetPredicate(cps.drop(1).joinToString(""))
            }
            if (text.startsWith("挺") && !isNonDegreeTingWord(text)) {
                return isDegreeTargetPredicate(cps.drop(1).joinToString(""))
            }
            if (text.startsWith("最") && !isNonDegreeZuiWord(text)) {
                return isDegreeTargetPredicate(cps.drop(1).joinToString(""))
            }
            if (text.startsWith("老") || text.startsWith("忒") || text.startsWith("蠻") || text.startsWith("頂")) {
                return isDegreeTargetPredicate(cps.drop(1).joinToString(""))
            }
            return false
        }

        private fun isIntendedMultiCharTrigger(trigger: String, candidateRank: Int, previousText: String): Boolean {
            if (trigger == "道理") {
                val reasonPrefixes = listOf("有", "無", "沒", "嘸沒", "講", "說", "懂", "明", "知", "合", "大", "硬")
                if (previousText.isEmpty() || reasonPrefixes.any { previousText.endsWith(it) }) {
                    return false
                }
            }
            return candidateRank <= 4
        }

        private enum class ContextIntentVerdict {
            REJECTED,
            CONFIRMED,
            NEUTRAL
        }

        private val standaloneHighConfidenceSingleTriggers: Set<String> = setOf(
            "髒", "腿", "洗", "擦", "抹", "挑", "扔", "擲", "抓", "穿", "吃", "喝",
            "遲", "傻", "呆", "晚", "臉", "玩", "睡", "找", "藏", "說", "錢", "爸", "媽"
        )

        private val secondaryRankAllowedSingleTriggers: Set<String> = setOf(
            "晚", "玩", "睡", "找", "藏", "說", "錢", "臉", "挑", "擦", "傻", "呆", "腿"
        )

        private fun evaluateSingleCharContextIntent(trigger: String, previousText: String): ContextIntentVerdict {
            if (previousText.isEmpty()) return ContextIntentVerdict.NEUTRAL
            fun endsWithAny(suffixes: List<String>): Boolean = suffixes.any { previousText.endsWith(it) }

            val degreeCues = listOf(
                "很", "太", "老", "忒", "蠻", "頂", "真", "好", "挺", "最", "超", "特別", "非常",
                "有點", "有眼", "邪氣", "交關", "那麼", "這麼", "箇能", "搿能"
            )
            val preVerbalCues = listOf(
                "我", "儂", "你", "伊", "他", "她", "阿拉", "我們", "你們", "他們",
                "去", "來", "要", "想", "會", "能", "可以", "幫我", "扗許", "勒海", "在",
                "弗", "勿", "不", "覅", "別", "朆", "沒", "嘸沒", "先", "再", "多", "少", "快"
            )

            when (trigger) {
                "髒" -> {
                    if (endsWithAny(listOf("內", "心", "五", "腎", "肝", "脾", "肺"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(degreeCues + listOf("衣裳", "衣服", "手", "腳", "面孔", "臉", "頭", "鞋", "襪", "地", "地板", "檯子", "桌子", "碗", "水", "屋裏", "房間", "車", "物事", "東西", "嫌", "弄", "搞"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "差" -> {
                    if (endsWithAny(listOf("出", "公", "時", "誤", "偏", "交", "欽", "郵", "溫", "落", "反", "色", "相", "順", "逆", "一", "不"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(degreeCues + listOf("質量", "態度", "成績", "水平", "手藝", "味道", "運氣", "表現", "條件", "環境", "記性", "脾氣", "服務", "技術", "身體", "皮膚"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "壞" -> {
                    if (endsWithAny(listOf("手機", "電腦", "電視", "空調", "冰箱", "車", "車子", "燈", "門", "鎖", "錶", "鐘", "機器", "屏幕", "電池", "摔", "弄", "修", "破", "損"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(degreeCues + listOf("心", "心腸", "脾氣", "人", "種", "傢伙", "赤佬", "小赤佬", "學", "變", "使"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "鐘" -> {
                    if (endsWithAny(listOf("一", "二", "兩", "三", "四", "五", "六", "七", "八", "九", "十", "幾", "半", "點", "分", "刻", "秒", "鬧", "編", "警", "喪"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("看", "買", "掛", "修", "擺", "敲", "隻", "座", "臺", "牆上", "屋裏"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "家" -> {
                    if (endsWithAny(listOf("大", "國", "人", "專", "作", "畫", "科", "廠", "商", "店", "老", "一", "兩", "三", "幾", "全", "成", "搬", "顧", "當", "管", "自"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("回", "轉", "到", "去", "在", "扗", "勒", "垃", "辣", "我", "儂", "你", "伊", "他", "她", "阿拉", "我們", "你們", "他們", "誰", "啥人"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "話" -> {
                    if (endsWithAny(listOf("電", "通", "對", "普", "普通", "神", "童", "笑", "俗", "成", "會", "訓", "官", "佳", "後", "原"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("說", "講", "聽", "回", "搭", "接", "插", "真", "假", "空", "廢", "好", "壞", "實", "大", "句", "啥", "什麼", "有", "沒", "嘸沒", "多", "少"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "棒" -> {
                    if (endsWithAny(listOf("木", "鐵", "冰", "接力", "球", "棍", "撬", "一", "根"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(degreeCues)) return ContextIntentVerdict.CONFIRMED
                }
                "靠" -> {
                    if (endsWithAny(listOf("依", "可", "緊", "坐", "站", "立", "停", "走", "近", "岸", "邊", "牆", "窗", "背", "掛", "投", "牢"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("我", "哇", "哎", "唉", "真", "媽的"))) return ContextIntentVerdict.CONFIRMED
                }
                "放" -> {
                    if (endsWithAny(listOf("解", "開", "播", "投", "排", "縮", "綻", "釋", "流", "下", "心", "鬆", "棄", "假", "學", "工"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("拿", "把", "東西", "物事", "往", "裏", "上", "丄", "邊", "桌", "檯", "好", "亂", "哪裏", "何裏", "阿里", "這裏", "那裏", "箇𡍲", "搿搭"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "看", "望" -> {
                    if (endsWithAny(listOf("好", "難", "小", "高", "中", "待", "法", "見", "完", "過", "病", "書", "報"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("去", "來", "幫我", "讓我", "朝", "往", "向", "偷", "東", "西", "探", "回"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "提" -> {
                    if (endsWithAny(listOf("問", "問題", "議", "案", "出", "供", "高", "升", "前", "早", "醒", "起", "及", "拔", "倡", "煉", "取", "速", "名", "神", "琴", "菩"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("幫我", "手", "拿", "重", "袋", "包", "箱", "桶", "籃", "水", "壺", "菜", "物事", "東西"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "選" -> {
                    if (endsWithAny(listOf("大", "競", "當", "入", "落", "候", "預", "精", "節", "評", "普", "海"))) {
                        return ContextIntentVerdict.REJECTED
                    }
                    if (endsWithAny(listOf("儂", "你", "我", "自己", "自家", "隨便", "幫我", "去", "要", "想", "好", "難", "挑"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "爸", "媽" -> {
                    if (endsWithAny(listOf("我", "儂", "你", "伊", "他", "她", "阿", "叫", "喊", "問", "找", "尋", "跟", "搭"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "遲" -> {
                    if (endsWithAny(listOf("推", "延", "珊珊來"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(degreeCues + listOf("來", "到", "起", "睡", "睏", "早"))) return ContextIntentVerdict.CONFIRMED
                }
                "傻", "呆" -> {
                    if (endsWithAny(degreeCues + listOf("裝", "發", "嚇", "看", "人"))) return ContextIntentVerdict.CONFIRMED
                }
                "腿" -> {
                    if (endsWithAny(listOf("後", "拖後", "狗", "火", "雞", "鴨", "豬", "羊", "牛"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(degreeCues + listOf("長", "短", "粗", "細", "大", "小", "條", "雙", "隻", "酸", "痛", "疼", "麻", "斷", "翹"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "洗" -> {
                    if (endsWithAny(listOf("受", "領", "清", "血", "劫"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(preVerbalCues + listOf("衣裳", "衣服", "手", "面孔", "臉", "頭", "澡", "浴", "碗", "菜", "車"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "擦", "抹" -> {
                    if (endsWithAny(listOf("摩", "刮", "轉彎"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(preVerbalCues + listOf("拿", "把", "檯子", "桌子", "地", "地板", "面孔", "臉", "手", "嘴", "汗", "眼淚", "玻璃", "鞋"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
                "挑", "扔", "擲", "抓", "穿", "吃", "喝", "玩", "睡", "找", "藏", "說" -> {
                    if (trigger == "挑" && endsWithAny(listOf("出", "戰", "釁", "撥", "剔"))) return ContextIntentVerdict.REJECTED
                    if (trigger == "穿" && endsWithAny(listOf("看", "揭", "說", "拆", "貫", "洞", "越"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(preVerbalCues)) return ContextIntentVerdict.CONFIRMED
                }
                "臉" -> {
                    if (endsWithAny(listOf("翻", "變", "鬼", "笑", "哭"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(listOf("洗", "揩", "擦", "看", "丟", "沒", "要", "不", "紅", "大", "小", "圓"))) return ContextIntentVerdict.CONFIRMED
                }
                "錢" -> {
                    if (endsWithAny(listOf("姓"))) return ContextIntentVerdict.REJECTED
                    if (endsWithAny(listOf("有", "沒", "嘸沒", "幾化", "多少", "付", "給", "撥", "找", "賺", "花", "借", "還", "省", "加", "少", "多", "塊"))) {
                        return ContextIntentVerdict.CONFIRMED
                    }
                }
            }
            return ContextIntentVerdict.NEUTRAL
        }

        private val protectedNonCompositionalWords: Set<String> = setOf(
            "嘸沒", "嘸末", "無沒", "扗許", "勒海", "在海", "在許", "垃壗", "勒壗", "來海", "辣海",
            "扗居", "勒該", "在居", "垃垓", "垃該", "扗該", "來該", "辣蓋", "垃拉", "勒拉", "在扗", "辣辣",
            "扗丄", "勒浪", "拉浪", "來浪", "辣浪", "垃埌",
            "老家", "老師", "老實", "老頭", "老太", "老公", "老婆", "老鼠", "老虎", "老闆", "老外",
            "老鬼", "老茄", "老卵", "老𡳞", "老靈", "老嗲", "老結棍", "老底子", "老法頭", "老法師", "老話",
            "頂尖", "頂刮刮", "頂替", "屋頂", "頭頂", "山頂",
            "不過", "不同", "不但", "不僅", "不管", "不論", "不如", "不妨", "不料", "不必", "不足", "不斷",
            "不滿", "不利", "不便", "不良", "不法", "不見", "不見得", "不得已", "不至於", "不可", "不平", "不安",
            "不朽", "不屈", "不毛", "不軌", "不倫", "不諱", "不遜", "不羈", "不測", "不果", "不齒", "不二",
            "不公", "不仁", "不義", "不孝", "不忠", "不貞", "不潔", "不祥", "不吉", "不雅", "不妥", "不當", "不適",
            "不支", "不濟", "不力", "不備", "不周", "不敷", "不遂", "不逞", "不睦", "不和", "不合", "不屑", "不恥",
            "不惜", "不顧", "不計", "不拘", "不限", "不定", "不一", "不日", "不久", "不時", "不常", "不曾", "不再",
            "不復", "不單", "不光", "不只", "不止", "不外", "不外乎", "不無", "不乏", "不免", "不凡", "不俗", "不菲", "不淺",
            "不倒翁", "不夜城", "不動產", "不銹鋼", "不等式", "不速之客", "不可思議",
            "目的", "的確", "標的", "的士", "有的", "吉他", "其他", "利他", "排他", "無他",
            "在乎", "在於", "存在", "自在", "實在", "現在", "正在", "在家", "在場", "在校", "在職", "在世", "在座", "在線", "在內", "在外",
            "沒收", "沒落", "淹沒", "出沒", "埋沒", "吞沒", "罰沒", "古玩", "玩笑", "玩具", "玩偶", "吃力", "吃虧", "吃驚", "吃香",
            "出差", "時差", "誤差", "差不多", "差點", "電話", "對話", "普通話", "神話", "童話", "笑話",
            "大家", "國家", "人家", "專家", "作家", "畫家", "廠家", "商家", "一家", "分鐘", "點鐘", "鬧鐘"
        )

        private fun formatPreedit(
            tokens: List<Syllabifier.Token>,
            parsed: ParsedInput,
            fallbackSeg: Syllabifier.Segmentation,
            scheme: RomanizationScheme = RomanizationScheme.WUGNIU
        ): String {
            if (tokens.isNotEmpty()) {
                val out = StringBuilder(parsed.raw.size + 4)
                for ((idx, tok) in tokens.withIndex()) {
                    if (idx > 0) {
                        val prevEnd = tokens[idx - 1].end
                        val cnt = parsed.apostropheCounts[prevEnd] ?: 0
                        if (cnt > 0) {
                            repeat(cnt) { out.append('\'') }
                        } else {
                            out.append(' ')
                        }
                    }
                    var piece = if (tok.start >= 0 && tok.end <= parsed.letters.size && tok.start < tok.end) {
                        parsed.letterString(tok.start, tok.end)
                    } else {
                        tok.text
                    }
                    if (parsed.tone1Ends.contains(tok.end)) {
                        piece = Wugniu.applyAcuteAccent(piece, scheme)
                    }
                    out.append(piece)
                }
                val tailCnt = parsed.apostropheCounts[parsed.letters.size] ?: 0
                if (tailCnt > 0) {
                    repeat(tailCnt) { out.append('\'') }
                }
                return out.toString()
            }
            val list = if (fallbackSeg.trailingPartial.isEmpty()) {
                fallbackSeg.syllables
            } else {
                fallbackSeg.syllables + fallbackSeg.trailingPartial
            }
            var out = list.joinToString(" ")
            val tailCnt = parsed.apostropheCounts[parsed.letters.size] ?: 0
            if (tailCnt > 0) {
                out += "'".repeat(tailCnt)
            }
            return out
        }

        internal fun toneCacheSuffix(reqs: List<ToneRequirement>): String {
            if (reqs.isEmpty() || reqs.all { it == ToneRequirement.ANY }) return ""
            return "|t:" + reqs.joinToString("") { it.rawValue.toString() }
        }

        private fun legacySyllableMatches(rawInputSyl: String, canonicalDbSyl: String): Boolean {
            if (Wugniu.indexSyllable(rawInputSyl) == canonicalDbSyl) return true
            val permissiveAccent = AccentOptions.newStyle.copy(
                suzhouOeE = true,
                labialVW = true,
                qianOuAu = true,
                qianShZ = true,
                qianVFh = true
            )
            for (scheme in RomanizationScheme.entries) {
                for (tsiedoe in listOf(false, true)) {
                    val forms = Wugniu.acceptableInputs(
                        entrySyllable = canonicalDbSyl,
                        distinguishesTsiedoe = tsiedoe,
                        accent = permissiveAccent,
                        scheme = scheme,
                        nasalMedialShorthand = true,
                        palatalNasalShorthand = scheme != RomanizationScheme.QIAN_NAIRONG
                    )
                    if (forms.contains(rawInputSyl)) return true
                    if (scheme != RomanizationScheme.QIAN_NAIRONG &&
                        Wugniu.applyAffricateShorthand(forms).contains(rawInputSyl)
                    ) {
                        return true
                    }
                }
            }
            return false
        }

        internal fun canonicalizeOrthographySearchQuery(query: String): String {
            if (query.codePointLen() < 2) return query
            var s = query
                .replace("辣海", "扗許")
                .replace("勒海", "扗許")
                .replace("垃壗", "扗許")
                .replace("辣蓋", "扗居")
                .replace("勒該", "扗居")
                .replace("垃垓", "扗居")
                .replace("辣浪", "扗丄")
                .replace("勒浪", "扗丄")
                .replace("垃埌", "扗丄")
            if (s.startsWith("嚡裏") || s.startsWith("鞋裏") || s.startsWith("阿裏")) {
                s = "何裏" + s.substring(2)
            } else if (s.startsWith("阿里") &&
                !s.startsWith("阿里山") &&
                !s.startsWith("阿里巴巴") &&
                !s.startsWith("阿里地") &&
                !s.startsWith("阿里郎") &&
                !s.startsWith("阿里斯") &&
                !s.startsWith("阿里漢")
            ) {
                s = "何裏" + s.substring(2)
            }
            if (s.startsWith("哀個") || s.startsWith("哀歇") || s.startsWith("哀能") ||
                s.startsWith("哀點") || s.startsWith("哀眼") || s.startsWith("哀搭") ||
                s.startsWith("哀𡍲") || s.startsWith("哀面") || s == "哀樣"
            ) {
                s = "埃" + s.substring(1)
            }
            s = s
                .replace("勿", "弗")
                .replace("搿", "箇")
                .replace("嗰", "箇")
                .replace("𠲎", "伐")
                .replace("𡢿", "儂")
                .replace("墶", "𡍲")
                .replace("埌", "丄")
                .replace("畀", "撥")
            if (s.endsWith("浪向")) {
                s = s.removeSuffix("浪向") + "丄向"
            } else if (s.endsWith("浪")) {
                s = s.removeSuffix("浪") + "丄"
            }
            if (s.startsWith("阿里搭") || s.startsWith("何裏搭") || s.startsWith("嚡裏搭") ||
                s.startsWith("落裏搭") || s.startsWith("陸裏搭") || s.startsWith("別搭") ||
                s.startsWith("各搭") || s.startsWith("箇搭") || s.startsWith("迭搭") ||
                s.startsWith("埃搭") || s.endsWith("面搭")
            ) {
                s = s.replace("搭", "𡍲")
            }
            return s
        }
    }
}

/** 繁→簡最長匹配轉換（Unicode Code Point 安全版本，防止 CJK 擴展區漢字代理對截斷）。 */
class ChineseConverter(
    internal val table: Map<String, String>,
    internal val invariant: Set<String>
) {
    private val maxLength: Int = table.keys.maxOfOrNull { it.codePointLen() } ?: 1

    fun toSimplified(text: String): String {
        if (text.isEmpty()) return ""
        val chars = text.toCodePointStrings()
        val out = StringBuilder(text.length)
        var i = 0
        while (i < chars.size) {
            if (invariant.contains(chars[i])) {
                out.append(chars[i])
                i += 1
                continue
            }
            var matched = false
            for (len in min(maxLength, chars.size - i) downTo 1) {
                val key = if (len == 1) chars[i] else chars.subList(i, i + len).joinToString("")
                val v = table[key]
                if (v != null) {
                    out.append(v)
                    i += len
                    matched = true
                    break
                }
            }
            if (!matched) {
                out.append(chars[i])
                i += 1
            }
        }
        return out.toString()
    }
}
