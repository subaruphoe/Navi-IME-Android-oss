package org.noadiah.navi.open.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.abs

class NaviCoreTests {

    companion object {
        lateinit var databaseFile: File
        lateinit var t9DatabaseFile: File

        @JvmStatic
        @BeforeAll
        fun setUpDatabase() {
            val resourceUrl = NaviCoreTests::class.java.classLoader.getResource("navi.sqlite")
            val candidateFile = if (resourceUrl != null) {
                File(resourceUrl.toURI())
            } else {
                val f1 = File("src/test/resources/navi.sqlite")
                if (f1.exists()) f1 else File("core/src/test/resources/navi.sqlite")
            }
            assertTrue(candidateFile.exists(), "navi.sqlite should exist at ${candidateFile.absolutePath}")
            databaseFile = candidateFile

            val t9Url = NaviCoreTests::class.java.classLoader.getResource("navi_t9.sqlite")
            val t9File = if (t9Url != null) {
                File(t9Url.toURI())
            } else {
                val f1 = File("src/test/resources/navi_t9.sqlite")
                if (f1.exists()) f1 else File("core/src/test/resources/navi_t9.sqlite")
            }
            assertTrue(t9File.exists(), "navi_t9.sqlite should exist at ${t9File.absolutePath}")
            t9DatabaseFile = t9File
        }

        fun makeEngine(options: EngineOptions = EngineOptions()): NaviLexiconEngine =
            NaviLexiconEngine(databaseFile, options, explicitT9DatabaseFile = t9DatabaseFile)
    }

    // =========================================================================
    // 1. WugniuParityTests
    // =========================================================================

    @Test
    fun matchesPythonVectors() {
        val resourceUrl = NaviCoreTests::class.java.classLoader.getResource("wugniu_vectors.json")
        val vectorsFile = if (resourceUrl != null) {
            File(resourceUrl.toURI())
        } else {
            val f1 = File("src/test/resources/wugniu_vectors.json")
            if (f1.exists()) f1 else File("core/src/test/resources/wugniu_vectors.json")
        }
        assertTrue(vectorsFile.exists())
        val jsonText = vectorsFile.readText(StandardCharsets.UTF_8)
        val arr = Json.parseToJsonElement(jsonText).jsonArray
        assertTrue(arr.size > 500)
        for (element in arr) {
            val obj = element.jsonObject
            val input = obj["in"]!!.jsonPrimitive.content
            val expectedIndex = obj["index"]!!.jsonPrimitive.content
            val expectedFuzzy = obj["fuzzy"]!!.jsonPrimitive.content
            val index = Wugniu.indexSyllable(input)
            assertEquals(expectedIndex, index, "index($input)")
            assertEquals(expectedFuzzy, Wugniu.fuzzySyllable(index), "fuzzy($input)")
        }
    }

    @Test
    fun toneMarksAreIgnored() {
        assertEquals("ni", Wugniu.indexSyllable("ní"))
        assertEquals("ni", Wugniu.indexSyllable("nhi"))
        assertEquals("gniau", Wugniu.indexSyllable("kniau"))
        assertEquals("shiau", Wugniu.fuzzySyllable("siau"))
    }

    @Test
    fun syllabifierPrefersFewestSyllables() {
        val s = Syllabifier(setOf("non", "no", "n", "on", "hau", "ha", "u"))
        val seg = s.segment("nonhau".toList())
        assertEquals(listOf("non", "hau"), seg.syllables)
        assertTrue(seg.trailingPartial.isEmpty())
        val partial = s.segment("nonh".toList())
        assertEquals(listOf("non"), partial.syllables)
        assertEquals("h", partial.trailingPartial)
    }

    // =========================================================================
    // 2. LexiconEngineTests
    // =========================================================================

    @Test
    fun sentenceComposition() {
        val engine = makeEngine()
        assertEquals("儂好", engine.candidates("nonhau", limit = 5).firstOrNull()?.text)
        assertEquals("我垃拉喫飯", engine.candidates("ngulaqlaqchiqve", limit = 5).firstOrNull()?.text)
        assertTrue(engine.candidates("zyku", limit = 5).any { it.text == "如果" })
        assertEquals("non geq gheq", engine.preeditDisplay("nongeqgheq"))
        assertEquals("n'", engine.preeditDisplay("n'"))
        assertEquals("n'a", engine.preeditDisplay("n'a"))
        assertEquals("non'hau'", engine.preeditDisplay("non'hau'"))
        assertEquals("儂箇個", engine.candidates("nongeqgheq", limit = 5).firstOrNull()?.text)
        assertFalse(engine.candidates("nongeqgheq", limit = 5).any { it.text == "拿額个" })
    }

    @Test
    fun domainExpansionPacksToggle() {
        val engine = makeEngine()
        var o = EngineOptions()
        engine.options = o
        assertFalse(engine.candidates("sekavishin", limit = 10).any { it.text == "三界唯心" })

        o = o.copy(enabledDomains = setOf(LexiconDomain.RELIGION))
        engine.options = o
        assertEquals("三界唯心", engine.candidates("sekavishin", limit = 10).firstOrNull()?.text)

        o = o.copy(enabledDomains = setOf(LexiconDomain.COMPUTING))
        engine.options = o
        assertTrue(engine.candidates("vule", limit = 10).any { it.text == "父類" })

        o = o.copy(enabledDomains = setOf(LexiconDomain.MEDICINE))
        engine.options = o
        assertTrue(engine.candidates("puloqfen", limit = 10).any { it.text == "布洛芬" })
    }

    @Test
    fun longWordIncludesAllFirstSyllableSingleChars() {
        val engine = makeEngine()
        val cands = engine.candidates("zaonheghegho", limit = 250)
        val firstSyllableSingleChars = cands.filter {
            it.matchedInput == "zaon" && it.text.codePointCount(0, it.text.length) == 1
        }
        assertTrue(firstSyllableSingleChars.size > 20)
    }

    private fun assertNonIncreasingLengths(candidates: List<Candidate>) {
        val lengths = candidates.map { it.text.codePointCount(0, it.text.length) }
        assertTrue(
            lengths.zipWithNext().all { (a, b) -> a >= b },
            "候選字數應由長到短：$lengths"
        )
    }

    @Test
    fun composedSentenceIsFollowedByExistingPrefixWords() {
        val engine = makeEngine(EngineOptions(allowsMandarinPinyin = false))
        val input = "iyiqtinnoveqtshin"
        val candidates = engine.candidates(input, limit = 120)
        val first = candidates.first()
        assertEquals(input, first.matchedInput)
        val prefix = candidates.first {
            it.matchedInput == "iyiq" && it.text.codePointCount(0, it.text.length) in 2..4
        }
        assertTrue(engine.candidates(prefix.matchedInput, limit = 120).any { it.text == prefix.text })
        assertNonIncreasingLengths(candidates.drop(1))
    }

    @Test
    fun longSentencesSuppressNearDuplicateAlternatives() {
        val engine = makeEngine(EngineOptions(allowsMandarinPinyin = false))
        val input = "iyiqtinnoveqtshin"
        val full = engine.candidates(input, limit = 300).filter {
            it.kind == CandidateKind.Lexicon &&
                it.matchedInput == input && it.text.codePointCount(0, it.text.length) >= 5
        }
        assertTrue(full.isNotEmpty())
        assertTrue(full.size <= 2)
        if (full.size == 2) {
            val a = full[0].text
            val b = full[1].text
            val difference = abs(a.length - b.length) + a.zip(b).count { it.first != it.second }
            assertTrue(difference >= 2)
        }
    }

    @Test
    fun sentenceWithoutLexiconPrefixOffersPathPrefix() {
        val engine = makeEngine(EngineOptions(allowsMandarinPinyin = false).apply {
            accent = AccentOptions(mergesIeI = false, mergesAonAn = false)
        })
        val input = "iyiqtinnoveqtshin"
        val candidates = engine.candidates(input, limit = 120)
        val first = candidates.first()
        assertEquals(input, first.matchedInput)
        val prefix = candidates.drop(1).first {
            it.text.codePointCount(0, it.text.length) in 2..4 &&
                it.matchedInput != input &&
                first.text.startsWith(it.text)
        }
        assertTrue(input.startsWith(prefix.matchedInput))
        assertNonIncreasingLengths(candidates.drop(1))
    }

    @Test
    fun existingWholeWordAlsoPromotesItsShortPrefix() {
        val engine = makeEngine(EngineOptions(allowsMandarinPinyin = false))
        val candidates = engine.candidates("zaonheghegho", limit = 120)
        assertEquals("上海閒話", candidates.first().text)
        val prefix = candidates.first { it.text == "上海" }
        assertEquals("zaonhe", prefix.matchedInput)
        assertNonIncreasingLengths(candidates.drop(1))
    }

    @Test
    fun i18nAndFunctionWordScriptMapping() {
        assertEquals("設定", NaviI18n.text("設定", ScriptOutput.TRADITIONAL))
        assertEquals("设定", NaviI18n.text("設定", ScriptOutput.SIMPLIFIED))
        assertEquals("药品", NaviI18n.text("藥品", ScriptOutput.SIMPLIFIED))
        assertEquals("记牢个词汇", NaviI18n.text("記牢个詞彙", ScriptOutput.SIMPLIFIED))
        assertEquals("上一趟云端备份", NaviI18n.text("上一趟雲端備份", ScriptOutput.SIMPLIFIED))
        assertEquals("豪燥备份到 Google 云端", NaviI18n.text("豪燥備份到 Google 雲端", ScriptOutput.SIMPLIFIED))
        assertEquals("呒没寻着搭界词条", NaviI18n.text("嘸沒尋着搭界詞條", ScriptOutput.SIMPLIFIED))

        val groups = FunctionWordGroup.load(databaseFile)
        val leqHe = groups.first { it.id == "{leq he}" }
        val tradDisplay = NaviI18n.displayVariants(leqHe, ScriptOutput.TRADITIONAL).map { it.display }
        val simpDisplay = NaviI18n.displayVariants(leqHe, ScriptOutput.SIMPLIFIED).map { it.display }
        assertTrue(tradDisplay.contains("垃壗") && !tradDisplay.contains("垃𡋤"))
        assertTrue(simpDisplay.contains("垃𡋤") && !simpDisplay.contains("垃壗"))

        val engine = makeEngine(
            EngineOptions(
                preferredVariants = mutableMapOf(
                    "{geq}" to "搿",
                    "{taeq}" to "𡍲",
                    "{gheq}（量詞）" to "个",
                    "{e}" to "哀"
                )
            )
        )
        assertEquals("搿𡍲", engine.candidates("geqtaq", limit = 5).firstOrNull()?.text)
        assertEquals("搿个", engine.candidates("geqgheq", limit = 5).firstOrNull()?.text)
        assertEquals("哀𡍲", engine.candidates("etaq", limit = 5).firstOrNull()?.text)
    }

    @Test
    fun canonicalTagRenamesLegacyTags() {
        assertEquals("{taeq}", FunctionWordGroup.canonicalTag("{taq}"))
        assertEquals("{va}", FunctionWordGroup.canonicalTag("{vaq}"))
        assertEquals("{geq taeq}", FunctionWordGroup.canonicalTag("{geq taq}"))
        assertEquals("{e taeq}", FunctionWordGroup.canonicalTag("{e taq}"))
        assertEquals("{leq he}", FunctionWordGroup.canonicalTag("{leq he}"))
        assertEquals("{laon}（上面）", FunctionWordGroup.canonicalTag("{laon}（上面）"))
    }

    @Test
    fun legacyPreferenceKeyMigratesToNewKey() {
        val store = InMemoryKeyValueStore()
        store.setString("navi.variant.{taq}", "搭")
        store.setString("navi.variant.{vaq}", "𠲎")
        val options = EngineOptions.load(store)
        assertEquals("搭", options.preferredVariants["{taeq}"])
        assertEquals("𠲎", options.preferredVariants["{va}"])
        assertNull(options.preferredVariants["{taq}"])
        assertEquals("搭", store.getString("navi.variant.{taeq}"))
        assertEquals("𠲎", store.getString("navi.variant.{va}"))
    }

    @Test
    fun migrationKeepsExistingNewKeyValue() {
        val store = InMemoryKeyValueStore()
        store.setString("navi.variant.{taq}", "搭")
        store.setString("navi.variant.{taeq}", "𡍲")
        val options = EngineOptions.load(store)
        assertEquals("𡍲", options.preferredVariants["{taeq}"])
        assertEquals("𡍲", store.getString("navi.variant.{taeq}"))
    }

    @Test
    fun legacyDbTagStillMatchesNewPreferenceKey() {
        val engine = makeEngine(
            EngineOptions(preferredVariants = mutableMapOf("{taeq}" to "搭"))
        )
        assertEquals("箇搭", engine.candidates("geqtaq", limit = 5).firstOrNull()?.text)
    }

    @Test
    fun orthographyPresetResolveAndApply() {
        val groups = FunctionWordGroup.load(databaseFile)
        val store = InMemoryKeyValueStore()
        assertEquals(OrthographyPreset.CUSTOM, OrthographyPreset.resolve(groups, store))

        OrthographyPreset.apply(OrthographyPreset.SHANGHAI_DICTIONARY, store)
        assertEquals(OrthographyPreset.SHANGHAI_DICTIONARY, OrthographyPreset.resolve(groups, store))
        assertEquals("搿", store.getString("navi.variant.{geq}"))
        assertEquals("搭", store.getString("navi.variant.{taeq}"))
        assertEquals("勿", store.getString("navi.variant.{veq}"))
        assertEquals("辣", store.getString("navi.variant.{leq/laq}"))

        store.setString("navi.variant.{gheq}（量詞）", "个")
        assertEquals(OrthographyPreset.CUSTOM, OrthographyPreset.resolve(groups, store))

        OrthographyPreset.apply(OrthographyPreset.GENERIC_WU, store)
        assertEquals(OrthographyPreset.GENERIC_WU, OrthographyPreset.resolve(groups, store))
        assertNull(store.getString("navi.variant.{gheq}（量詞）"))
        assertEquals("在扗", store.getString("navi.variant.{leq laq}"))
    }

    @Test
    fun partialMatchKeepsRemainder() {
        val engine = makeEngine()
        val c = engine.candidates("nonhau", limit = 10).firstOrNull { it.text == "儂" }
        assertEquals("non", c?.matchedInput)
    }

    @Test
    fun apostropheIsBoundaryAndConsumed() {
        val engine = makeEngine()
        val c = engine.candidates("non'hau", limit = 10).firstOrNull { it.text == "儂" }
        assertEquals("non'", c?.matchedInput)
    }

    @Test
    fun mandarinMixedInputLookup() {
        val engine = makeEngine()
        val r = engine.lookup("zhidao", limit = 10)
        assertEquals(CandidateKind.Lexicon, r.candidates.firstOrNull()?.kind)
        assertTrue(r.candidates.any { it.text == "知道" && it.kind == CandidateKind.Mandarin })
    }

    @Test
    fun noAssociationsOnPartialInput() {
        val engine = makeEngine()
        val r = engine.lookup("t", limit = 20)
        assertTrue(r.candidates.isNotEmpty())
        assertFalse(r.candidates.any { it.kind == CandidateKind.Mandarin })
        assertFalse(engine.isFullMandarinPinyin("t"))
        assertTrue(engine.isFullMandarinPinyin("ta"))
    }

    @Test
    fun functionWordTagCoversAllReadings() {
        val engine = makeEngine()
        for (input in listOf("leqhe", "laqhe", "lehe")) {
            assertEquals("扗許", engine.candidates(input, limit = 3).firstOrNull()?.text, input)
        }
        assertEquals("阿拉", engine.candidates("aqla", limit = 3).firstOrNull()?.text)
    }

    @Test
    fun simplifiedOutput() {
        val engine = makeEngine(EngineOptions(script = ScriptOutput.SIMPLIFIED))
        assertTrue(engine.candidates("zaonheghegho", limit = 5).any { it.text.contains("话") })
        assertEquals("生氣", engine.candidates("sanchi", limit = 5).firstOrNull()?.traditionalText)
    }

    @Test
    fun variantPreference() {
        val engine = makeEngine()
        engine.options = EngineOptions(preferredVariants = mutableMapOf("{veq}" to "勿"))
        assertEquals("勿", engine.candidates("veq", limit = 5).firstOrNull()?.text)

        engine.options = EngineOptions(preferredVariants = mutableMapOf("{leq he}" to "勒海"))
        assertEquals("勒海", engine.candidates("leqhe", limit = 3).firstOrNull()?.text)

        for (v in listOf("在", "扗", "勒", "垃")) {
            engine.options = EngineOptions(preferredVariants = mutableMapOf("{leq/laq}" to v))
            assertEquals(v, engine.candidates("leq", limit = 5).firstOrNull()?.text)
            assertEquals(v, engine.candidates("laq", limit = 5).firstOrNull()?.text)
        }

        engine.options = EngineOptions(preferredVariants = mutableMapOf("{leq laq}" to "在扗"))
        assertEquals("在扗", engine.candidates("leqlaq", limit = 5).firstOrNull()?.text)
        assertEquals("在扗", engine.candidates("laqlaq", limit = 5).firstOrNull()?.text)

        for (v in listOf("丄", "浪", "埌")) {
            engine.options = EngineOptions(preferredVariants = mutableMapOf("{laon}（上面）" to v))
            assertEquals(v, engine.candidates("laon", limit = 5).firstOrNull()?.text)
        }
        // 已移除的舊選項「上」自動回退至預設「丄」
        engine.options = EngineOptions(preferredVariants = mutableMapOf("{laon}（上面）" to "上"))
        assertEquals("丄", engine.candidates("laon", limit = 5).firstOrNull()?.text)
    }

    @Test
    fun tsiedoeMergedByDefaultAndCanBeDistinguished() {
        val engine = makeEngine()
        var o = EngineOptions()
        assertFalse(o.distinguishesTsiedoe)
        engine.options = o
        assertTrue(engine.candidates("shi", limit = 24).any { it.text == "西" })
        for ((input, sharpCharacter) in listOf("si" to "西", "siau" to "小")) {
            assertFalse(
                engine.candidates(input, limit = 120).any {
                    it.kind == CandidateKind.Lexicon && it.matchedInput == input && it.text == sharpCharacter
                },
                input
            )
        }

        o = o.copy(distinguishesTsiedoe = true)
        engine.options = o
        assertFalse(engine.candidates("shi", limit = 24).any { it.text == "西" })
        assertTrue(engine.candidates("si", limit = 24).any { it.text == "西" })
    }

    @Test
    fun voicedZiProducesXiexie() {
        val engine = makeEngine()
        var o = EngineOptions()
        o.scheme = RomanizationScheme.WUGNIU
        o.distinguishesTsiedoe = false
        engine.options = o

        assertEquals("謝謝", engine.candidates("zhzh", limit = 10).firstOrNull()?.text)
        assertEquals("謝謝", engine.candidates("zh'zh", limit = 10).firstOrNull()?.text)
        assertFalse(engine.candidates("zz", limit = 10).any { it.text == "謝謝" })

        o.affricateShorthand = true
        engine.options = o
        assertEquals("謝謝", engine.candidates("zz", limit = 10).firstOrNull()?.text)
        o.affricateShorthand = false
        engine.options = o

        assertEquals("謝謝", engine.candidates("zhiazhia", limit = 10).firstOrNull()?.text)
        assertEquals("zhia zhia", engine.candidates("zhiazhia", limit = 10).firstOrNull()?.reading)
        assertNotEquals("謝謝", engine.candidates("ziazia", limit = 10).firstOrNull()?.text)

        o.distinguishesTsiedoe = true
        engine.options = o
        assertEquals("謝謝", engine.candidates("zz", limit = 10).firstOrNull()?.text)
        assertEquals("謝謝", engine.candidates("ziazia", limit = 10).firstOrNull()?.text)
        assertEquals("zia zia", engine.candidates("ziazia", limit = 10).firstOrNull()?.reading)
        assertNotEquals("謝謝", engine.candidates("zhiazhia", limit = 10).firstOrNull()?.text)
        assertTrue(engine.candidates("zia", limit = 60).any { it.text == "謝" })
        o.accent = AccentOptions.newStyle.copy(mergesIeI = false)
        engine.options = o
        assertTrue(engine.candidates("zie", limit = 60).any { it.text == "錢" })
        o.accent = AccentOptions.newStyle
        engine.options = o
        assertFalse(engine.candidates("zie", limit = 60).any { it.text == "錢" })
        o.distinguishesTsiedoe = false
        engine.options = o

        val vkc = engine.searchLexicon("弗客氣", limit = 5).firstOrNull { it.text == "弗客氣" }
        assertEquals("veq khaq chi", vkc?.reading)
    }

    @Test
    fun stableTokenizerInitialsAndNoExcessivePredictions() {
        val engine = makeEngine()
        for (initial in listOf("t", "d", "sh", "kh", "gn", "ts", "tsh", "c", "ch", "zh")) {
            val cands = engine.candidates(initial, limit = 10)
            assertTrue(cands.isNotEmpty(), "單打聲母 $initial 應有候選字")
            val firstText = cands.first().text
            assertEquals(1, firstText.codePointCount(0, firstText.length))
        }

        for (initialsInput in listOf("nh", "zh", "bd", "shgh")) {
            val cands = engine.candidates(initialsInput, limit = 10)
            assertTrue(cands.isNotEmpty(), "全聲母輸入 $initialsInput 應有候選詞")
        }

        assertEquals("chian khau d", engine.preeditDisplay("chiankhaud"))
        val chianCands = engine.candidates("chiankhaud", limit = 10)
        assertEquals(3, chianCands.first().text.codePointCount(0, chianCands.first().text.length))
        assertEquals("chiankhaud", chianCands.first().matchedInput)

        assertEquals("ya su c", engine.preeditDisplay("yasuc"))
        val yasuCands = engine.candidates("yasuc", limit = 15)
        assertFalse(yasuCands.any { it.text == "耶穌基督" })
        assertEquals(3, yasuCands.first().text.codePointCount(0, yasuCands.first().text.length))
    }

    @Test
    fun userMemoryLearnsSelectedWords() {
        val engine = makeEngine()
        engine.clearMemory()
        val before = engine.candidates("veq", limit = 30)
        assertEquals("弗", before.firstOrNull()?.text)

        // 正字法保護：偶選同組非首選異寫「勿」不覆蓋正字法首選「弗」，亦不污染 unigrams
        before.firstOrNull { it.text == "勿" }?.let { veqCandidate ->
            engine.recordSelection("veq", veqCandidate)
        }
        val after = engine.candidates("veq", limit = 30)
        assertEquals("弗", after.firstOrNull()?.text)
        val store = engine.memory
        assertTrue(store.allLearnedEntries().isEmpty())
        assertEquals(0, store.stats().wordCount)

        // 含語法虛詞簇的短語（如「儂箇𡍲」）不寫入自組詞 unigrams
        val fwPhrase = Candidate(text = "儂箇𡍲", traditionalText = "儂箇𡍲", reading = "non geq taeq", matchedInput = "nongeqtaq")
        engine.recordSelection("nongeqtaq", fwPhrase)
        assertTrue(store.allLearnedEntries().isEmpty())
        assertEquals(0, store.stats().wordCount)

        // 詞庫外純實詞 2–5 字自組詞（如「白相貓」）組 1 趟即記牢，並支援跨方案召回與單步反悔
        val coined = Candidate(
            text = "白相貓",
            traditionalText = "白相貓",
            reading = "baq shian mau",
            canonicalReading = "baq sian mau",
            matchedInput = "baqshianmau"
        )
        engine.recordSelection("baqshianmau", coined)
        assertEquals(listOf("白相貓"), store.allLearnedEntries().map { it.text })
        assertEquals(1, store.stats().wordCount)
        assertEquals("白相貓", engine.candidates("baqshianmau", limit = 5).firstOrNull()?.text)

        // 切換至吳語協會式與錢拼仍能召回同一自組詞
        engine.options = EngineOptions(scheme = RomanizationScheme.YAHWE)
        assertEquals("白相貓", engine.candidates("bahshianmau", limit = 5).firstOrNull()?.text)
        engine.options = EngineOptions(scheme = RomanizationScheme.QIAN_NAIRONG)
        assertEquals("白相貓", engine.candidates("bhakxianmao", limit = 5).firstOrNull()?.text)
        engine.options = EngineOptions()

        // 單步反悔回滾
        engine.undoLastSelection()
        assertEquals(0, store.stats().wordCount)

        val zeqheu = engine.candidates("zeqheu", limit = 12)
        assertEquals("日鱟", zeqheu.firstOrNull()?.text)

        engine.clearMemory()
    }

    @Test
    fun strictSchemeSeparationWugniuYahweQian() {
        val engine = makeEngine()
        // 1. 吳語學堂
        engine.options = EngineOptions(scheme = RomanizationScheme.WUGNIU)
        assertTrue(engine.candidates("paq", limit = 10).any { it.text == "百" })
        assertEquals("儂箇個", engine.candidates("nongeqgheq", limit = 10).firstOrNull()?.text)
        assertFalse(engine.candidates("pah", limit = 10).any { it.text == "百" })
        assertFalse(engine.candidates("bak", limit = 10).any { it.text == "百" })

        // 2. 吳語協會式
        engine.options = EngineOptions(scheme = RomanizationScheme.YAHWE)
        assertTrue(engine.candidates("pah", limit = 10).any { it.text == "百" })
        assertTrue(engine.candidates("nyin", limit = 10).any { it.text == "人" })
        assertTrue(engine.candidates("nyoh", limit = 10).any { it.text == "肉" })
        assertEquals("儂箇個", engine.candidates("nongehgheh", limit = 10).firstOrNull()?.text)
        assertFalse(engine.candidates("paq", limit = 10).any { it.text == "百" })

        // 3. 錢乃榮方案
        engine.options = EngineOptions(scheme = RomanizationScheme.QIAN_NAIRONG)
        assertEquals("儂好", engine.candidates("nonghao", limit = 10).firstOrNull()?.text)
        assertEquals("上海", engine.candidates("shanghe", limit = 10).firstOrNull()?.text)
        assertEquals("白相", engine.candidates("bhakxian", limit = 10).firstOrNull()?.text)
        assertTrue(engine.candidates("bak", limit = 10).any { it.text == "百" })
        assertEquals("儂箇個", engine.candidates("nongghekhhek", limit = 10).firstOrNull()?.text)
    }

    @Test
    fun qianAllowsDroppingYAfterNonNLInitialsForYuYunYuik() {
        assertEquals(setOf("syu", "su"), Wugniu.qianVariants("syu"))
        assertEquals(setOf("shyun", "shun"), Wugniu.qianVariants("shyun"))
        assertEquals(setOf("jhyun", "jhun"), Wugniu.qianVariants("jhyun"))
        assertTrue(Wugniu.qianVariants("shyuik").contains("shuik"))
        assertEquals(setOf("nyu"), Wugniu.qianVariants("nyu"))
        assertEquals(setOf("lyu"), Wugniu.qianVariants("lyu"))
        assertTrue(Wugniu.qianVariants("yhu").contains("yhu"))
        assertFalse(Wugniu.qianVariants("yhu").contains("yu"))
        assertFalse(Wugniu.qianVariants("yhu").contains("u"))

        val engine = makeEngine(EngineOptions(scheme = RomanizationScheme.QIAN_NAIRONG, distinguishesTsiedoe = true))
        assertTrue(engine.candidates("shyun", limit = 10).any { it.text == "巡" })
        assertTrue(engine.candidates("shun", limit = 10).any { it.text == "巡" })

        engine.options = EngineOptions(scheme = RomanizationScheme.QIAN_NAIRONG)
        assertTrue(engine.candidates("jhun", limit = 10).any { it.text == "巡" })
    }

    @Test
    fun postCommitBigramAndSuffixPredictions() {
        val engine = makeEngine()
        engine.clearMemory()

        // 1. 詞庫複合詞後綴聯想（如打「上海」上屏後，從詞庫複合詞提取「閒話」「人」等後綴聯想）
        val output = BufferTextOutput()
        val session = InputSession(engine = engine, output = output)
        for (c in "zaonhe") session.type(c.toString())
        session.space()
        assertEquals("上海", output.text)
        assertFalse(session.isComposing)
        assertTrue(session.candidates.any { it.text == "閒話" || it.text == "人" })

        // 2. 用戶實詞 Bigram 記憶聯想
        session.reset()
        output.text = ""
        for (c in "nonhau") session.type(c.toString())
        session.space()
        for (c in "chiqve") session.type(c.toString())
        session.space()
        assertEquals("儂好喫飯", output.text)

        val preds = engine.predictions(afterContext = "儂好", limit = 10)
        assertEquals("喫飯", preds.firstOrNull()?.text)

        engine.clearMemory()
    }

    // =========================================================================
    // 3. AffricateShorthandTests
    // =========================================================================

    @Test
    fun affricateShorthand() {
        val eOff = makeEngine(EngineOptions(scheme = RomanizationScheme.WUGNIU, affricateShorthand = false))
        assertTrue(eOff.candidates("tsau", limit = 20).filter { it.matchedInput == "tsau" }.any { it.text == "早" })
        assertTrue(eOff.candidates("tshau", limit = 20).filter { it.matchedInput == "tshau" }.any { it.text == "草" })
        assertFalse(eOff.candidates("tzau", limit = 20).filter { it.matchedInput == "tzau" }.any { it.text == "早" })

        val eWugniu = makeEngine(EngineOptions(scheme = RomanizationScheme.WUGNIU, affricateShorthand = true))
        assertTrue(eWugniu.candidates("tzau", limit = 20).filter { it.matchedInput == "tzau" }.any { it.text == "早" })
        assertTrue(eWugniu.candidates("tsau", limit = 20).filter { it.matchedInput == "tsau" }.any { it.text == "草" })
        assertFalse(eWugniu.candidates("tsau", limit = 20).filter { it.matchedInput == "tsau" }.any { it.text == "早" })
        assertTrue(eWugniu.candidates("tzaulaon", limit = 20).filter { it.matchedInput == "tzaulaon" }.any { it.text.startsWith("早") })

        val qianOpts = EngineOptions(scheme = RomanizationScheme.QIAN_NAIRONG, affricateShorthand = true)
        assertFalse(qianOpts.usesAffricateShorthand)
    }

    @Test
    fun iaqCanBeTypedAsIqOnlyWhenEnabled() {
        for (distinguishes in listOf(false, true)) {
            for (scheme in RomanizationScheme.entries) {
                val accent = AccentOptions.middleStyle
                val original = Wugniu.acceptableInputs("ciaq", distinguishes, accent, scheme)
                val canonical = when (scheme) {
                    RomanizationScheme.WUGNIU -> "ciaq"
                    RomanizationScheme.YAHWE -> "ciah"
                    RomanizationScheme.QIAN_NAIRONG -> "jiak"
                }
                val alias = when (scheme) {
                    RomanizationScheme.WUGNIU -> "ciq"
                    RomanizationScheme.YAHWE -> "cih"
                    RomanizationScheme.QIAN_NAIRONG -> "jik"
                }
                assertTrue(original.contains(canonical), "$scheme $original")
                assertFalse(original.contains(alias), "$scheme $original")
                val mergedAccent = accent.copy(mergesIaqIq = true)
                val merged = Wugniu.acceptableInputs("ciaq", distinguishes, mergedAccent, scheme)
                assertTrue(merged.contains(canonical) && merged.contains(alias), "$scheme $merged")
                val reverse = Wugniu.acceptableInputs("ciq", distinguishes, mergedAccent, scheme)
                assertFalse(reverse.contains(canonical), "不應反向將 -iq 增加 -iaq 輸入: $scheme $reverse")
            }
        }
    }

    @Test
    fun keyboardFindsJiaoWithIqWhenEnabled() {
        val options = EngineOptions(allowsMandarinPinyin = false)
        options.accent = AccentOptions.middleStyle
        val engine = makeEngine(options)
        for (scheme in RomanizationScheme.entries) {
            options.scheme = scheme
            for (separates in listOf(false, true)) {
                options.distinguishesTsiedoe = separates
                val alias = when (scheme) {
                    RomanizationScheme.WUGNIU -> "ciq"
                    RomanizationScheme.YAHWE -> "cih"
                    RomanizationScheme.QIAN_NAIRONG -> "jik"
                }
                options.accent = options.accent.copy(mergesIaqIq = false)
                engine.options = options
                assertFalse(
                    engine.candidates(alias, limit = 300).any { it.text == "腳" && it.matchedInput == alias },
                    "$scheme $alias"
                )
                options.accent = options.accent.copy(mergesIaqIq = true)
                engine.options = options
                assertTrue(
                    engine.candidates(alias, limit = 300).any { it.text == "腳" && it.matchedInput == alias },
                    "$scheme $alias"
                )
            }
        }
    }

    @Test
    fun accentIaqIqPresetsAndExistingValuesArePreserved() {
        assertTrue(AccentOptions.newStyle.mergesIaqIq && AccentOptions.newStyle.mergesAonAn)
        assertFalse(AccentOptions.middleStyle.mergesIaqIq || AccentOptions.middleStyle.mergesAonAn)

        val store = InMemoryKeyValueStore()
        assertTrue(AccentOptions.load(store).mergesIaqIq)
        for (key in listOf(
            NaviSettingsKey.accentIuhIoh,
            NaviSettingsKey.accentAhEh,
            NaviSettingsKey.accentZhiJi,
            NaviSettingsKey.accentUoeOe
        )) {
            store.setBoolean(false, key)
        }
        store.setBoolean(true, NaviSettingsKey.accentAonAn)
        val oldMiddle = AccentOptions.load(store)
        assertFalse(oldMiddle.mergesIaqIq)
        assertTrue(oldMiddle.mergesAonAn)
        assertEquals(AccentPreset.CUSTOM, oldMiddle.preset)

        store.setBoolean(true, NaviSettingsKey.accentIaqIq)
        assertTrue(AccentOptions.load(store).mergesIaqIq)

        val middle = oldMiddle.copy()
        middle.apply(AccentPreset.MIDDLE_STYLE)
        assertFalse(middle.mergesAonAn || middle.mergesIaqIq)
        assertEquals(AccentPreset.MIDDLE_STYLE, middle.preset)
    }

    @Test
    fun suzhouOeEAliasesAnd80CharGate() {
        val options = EngineOptions(allowsMandarinPinyin = false)
        options.accent = AccentOptions.middleStyle
        val engine = makeEngine(options)
        assertEquals(94, Wugniu.suzhouOeECharacters.size)

        for (scheme in RomanizationScheme.entries) {
            options.scheme = scheme
            for (distinguishes in listOf(false, true)) {
                options.distinguishesTsiedoe = distinguishes
                val tsheAlias = Wugniu.displayReading("tshe", distinguishes, options.accent, scheme)
                val seAlias = Wugniu.displayReading("se", distinguishes, options.accent, scheme)

                options.accent = options.accent.copy(suzhouOeE = false)
                engine.options = options
                assertFalse(
                    engine.candidates(tsheAlias, limit = 300).any {
                        it.text == "脆" && it.matchedInput == tsheAlias
                    }
                )
                assertFalse(
                    engine.candidates(seAlias, limit = 300).any { it.text == "歲" && it.matchedInput == seAlias }
                )

                options.accent = options.accent.copy(suzhouOeE = true)
                engine.options = options
                assertTrue(
                    engine.candidates(tsheAlias, limit = 300).any { it.text == "脆" && it.matchedInput == tsheAlias },
                    "$scheme $tsheAlias"
                )
                assertTrue(
                    engine.candidates(seAlias, limit = 300).any { it.text == "歲" && it.matchedInput == seAlias },
                    "$scheme $seAlias"
                )
                // 非分歧字（如「算」「酸」在蘇州亦讀 -oe）不得誤放行 -e
                assertFalse(
                    engine.candidates(seAlias, limit = 300).any {
                        (it.text == "算" || it.text == "酸") && it.matchedInput == seAlias
                    },
                    "$scheme $seAlias should not match 算/酸"
                )
            }
        }
    }

    @Test
    fun suzhouOptionMigratesLegacyNingboKeyAndPresetsAreIndependent() {
        val store = InMemoryKeyValueStore()
        assertFalse(AccentOptions.load(store).suzhouOeE)
        // 驗證舊鍵 accentNingboOeE 平滑遷移
        store.setBoolean(true, NaviSettingsKey.accentNingboOeE)
        val options = AccentOptions.load(store)
        assertTrue(options.suzhouOeE)
        assertEquals(AccentPreset.NEW_STYLE, options.preset)
        val middle = options.copy()
        middle.apply(AccentPreset.MIDDLE_STYLE)
        assertTrue(middle.suzhouOeE)
        assertEquals(AccentPreset.MIDDLE_STYLE, middle.preset)
    }

    // =========================================================================
    // 4. InputSessionTests & InlinePreeditTests
    // =========================================================================

    @Test
    fun inputSessionAndInlinePreedit() {
        val output = BufferTextOutput("前")
        val session = InputSession(engine = SampleLexiconEngine(), output = output)
        for (c in "nonhau") session.type(c.toString())
        assertEquals("儂好", session.candidates.firstOrNull()?.text)
        assertEquals(session.inlinePreeditText, output.markedText)
        assertEquals("前", output.text)

        val non = session.candidates.first { it.text == "儂" }
        session.select(non)
        assertEquals("hau", session.rawInput)
        assertEquals("儂", session.preeditSelectedText)
        assertTrue(output.markedText.startsWith("儂"))

        session.space()
        assertTrue(output.markedText.isEmpty())
        assertEquals("前儂好", output.text)
    }

    @Test
    fun repeatDeleteTriggersFeedbackForEveryCharacterUntilEmpty() {
        class RecordingFeedback : KeyFeedback {
            val actions = mutableListOf<KeyAction>()
            override fun keyDown(action: KeyAction) {
                actions.add(action)
            }
        }

        val output = BufferTextOutput("上海")
        val session = InputSession(engine = SampleLexiconEngine(), output = output)
        val model = KeyboardController(session = session)
        val spy = RecordingFeedback()
        model.feedback = spy

        session.type("n")
        session.type("o")
        assertEquals("no", session.rawInput)

        assertTrue(model.performRepeatDelete())
        assertEquals("n", session.rawInput)
        assertEquals(1, spy.actions.size)

        assertTrue(model.performRepeatDelete())
        assertTrue(session.rawInput.isEmpty())
        assertEquals(2, spy.actions.size)

        assertTrue(model.performRepeatDelete())
        assertEquals("上", output.text)
        assertEquals(3, spy.actions.size)

        assertTrue(model.performRepeatDelete())
        assertTrue(output.text.isEmpty())
        assertEquals(4, spy.actions.size)

        assertFalse(model.performRepeatDelete())
        assertEquals(4, spy.actions.size)
    }

    // =========================================================================
    // 5. KeyHitAndCorrectionTests
    // =========================================================================

    @Test
    fun keyHitAreasAndNeighborCorrection() {
        val totalWidth = 393.0
        val dims = NaviKeyboardDimensions.standard
        val metrics = KeyMetrics(totalWidth, dims)

        for (letters in listOf(LetterLayout.QWERTY, LetterLayout.DVORAK)) {
            val rows = KeyboardLayout.make(KeyboardMode.LETTERS, showsNextKeyboardKey = false, letters = letters).rows
            val cols = rows.map { metrics.hitColumns(it, metrics.widths(it), totalWidth, dims.horizontalPadding) }
            val resolver = KeyAmbiguityResolver.create(rows, cols, dims.keyHeight, dims.rowSpacing, dims.keySpacing)
            assertNotNull(resolver)
            assertEquals(26, resolver!!.keys.size)

            for (row in rows) {
                for (i in 0 until row.size - 1) {
                    val actX = row[i].action
                    val actY = row[i + 1].action
                    val x = if (actX is KeyAction.CharacterKey && actX.char.length == 1 && actX.char[0].isLetter()) actX.char[0] else continue
                    val y = if (actY is KeyAction.CharacterKey && actY.char.length == 1 && actY.char[0].isLetter()) actY.char[0] else continue
                    val a = resolver.center(x)!!
                    val b = resolver.center(y)!!
                    val midPoint = KeyPoint(a.x + (b.x - a.x) * 0.45, a.y + (b.y - a.y) * 0.45)
                    assertEquals(y, resolver.alternative(x, midPoint), "$letters $x->$y")
                }
            }
        }

        // 驗證 50/50 零死區觸發範圍覆蓋全寬 [0, totalWidth]
        val qwertyRow0 = KeyboardLayout.make(KeyboardMode.LETTERS, showsNextKeyboardKey = false).rows[0]
        val hitCols0 = metrics.hitColumns(qwertyRow0, metrics.widths(qwertyRow0), totalWidth, dims.horizontalPadding)
        assertEquals(0.0, hitCols0.first().hitMinX, 1e-6)
        assertEquals(totalWidth, hitCols0.last().hitMaxX, 1e-6)
        for (i in 0 until hitCols0.size - 1) {
            assertEquals(hitCols0[i].hitMaxX, hitCols0[i + 1].hitMinX, 1e-6)
        }

        // 開啟增強糾錯（預設）：高置信度糾錯升任第 1 位並動態投射預編輯分詞
        val eEnhanced = makeEngine(EngineOptions(enhancedTypoCorrection = true))
        val rEnhanced = eEnhanced.lookup("nonhsu", limit = 20, alternatives = mapOf(4 to 'a'))
        assertEquals("儂好", rEnhanced.candidates.firstOrNull()?.text)
        assertEquals("non hsu", rEnhanced.preedit)

        // 關閉增強糾錯（保守模式）：保留原字面首選與原分詞，糾錯置於第 2 位
        val eConservative = makeEngine(EngineOptions(enhancedTypoCorrection = false))
        assertEquals("non h su", eConservative.preeditDisplay("nonhsu"))
        val rConservative = eConservative.lookup("nonhsu", limit = 20, alternatives = mapOf(4 to 'a'))
        assertNotEquals("儂好", rConservative.candidates.firstOrNull()?.text)
        assertEquals("儂好", rConservative.candidates.drop(1).firstOrNull()?.text)
        assertEquals("nonhsu", rConservative.candidates.drop(1).firstOrNull()?.matchedInput)
    }

    @Test
    fun fastTypingPreservesOrderAndCommitsOnTouchDown() {
        val yahweEngine = makeEngine(EngineOptions(scheme = RomanizationScheme.YAHWE))
        val output = BufferTextOutput()
        val session = InputSession(engine = yahweEngine, output = output)
        session.usesAsyncLookup = true
        val model = KeyboardController(session = session)

        val tM = model.pressBegan(KeyAction.CharacterKey("m"))
        model.pressEnded(tM, KeyAction.CharacterKey("m"))
        val tE = model.pressBegan(KeyAction.CharacterKey("e"))
        model.pressEnded(tE, KeyAction.CharacterKey("e"))
        val tK = model.pressBegan(KeyAction.CharacterKey("k"))
        val tO = model.pressBegan(KeyAction.CharacterKey("o"))
        assertEquals("meko", session.rawInput)
        val tH = model.pressBegan(KeyAction.CharacterKey("h"))
        model.pressEnded(tH, KeyAction.CharacterKey("h"))
        model.pressEnded(tO, KeyAction.CharacterKey("o"))
        model.pressEnded(tK, KeyAction.CharacterKey("k"))

        assertEquals("mekoh", session.rawInput)
        assertEquals("me koh", session.preeditReading)
        assertEquals("me koh", yahweEngine.fastPreeditDisplay("mekoh"))
    }

    // =========================================================================
    // 6. EngineFeatureTests & UserMemoryBackupTests
    // =========================================================================

    @Test
    fun userMemoryExportImportMergeReplaceAndBackup() {
        val kv = InMemoryKeyValueStore()
        val storeA = UserMemoryStore(kv)
        storeA.record(input = "nonho", traditionalText = "儂好", reading = "non ho")
        storeA.record(input = "nonho", traditionalText = "儂好", reading = "non ho")
        storeA.record(input = "tshiqve", traditionalText = "喫飯", reading = "tshiq ve", previousContext = "儂好")

        assertEquals(2, storeA.stats().wordCount)
        assertEquals(1, storeA.stats().bigramCount)
        assertEquals("儂好", storeA.allLearnedEntries().firstOrNull()?.text)
        assertEquals(2, storeA.allLearnedEntries().firstOrNull()?.count)

        val exportedData = storeA.exportJSONData()
        assertTrue(exportedData.isNotEmpty())

        val storeB = UserMemoryStore(null)
        storeB.record(input = "lauloe", traditionalText = "老卵", reading = "lau loe")
        val mergedStats = storeB.importJSONData(exportedData, merge = true)
        assertEquals(3, mergedStats.wordCount)
        assertEquals(1, mergedStats.bigramCount)
        assertEquals(2, storeB.learnedItems("nonho").firstOrNull()?.count)
        assertEquals("老卵", storeB.learnedItems("lauloe").firstOrNull()?.text)
        assertTrue(storeB.topBigrams("儂好").contains("喫飯"))

        val replacedStats = storeB.importJSONData(exportedData, merge = false)
        assertEquals(2, replacedStats.wordCount)
        assertTrue(storeB.learnedItems("lauloe").isEmpty())
        assertEquals("儂好", storeB.learnedItems("nonho").firstOrNull()?.text)
    }

    @Test
    fun flushMemoryPersistsPendingSelectionImmediately() {
        val kv = InMemoryKeyValueStore()
        val memory = UserMemoryStore(kv).apply { saveDelay = 60.0 }
        val engine = NaviLexiconEngine(databaseFile, EngineOptions(), memory)
        engine.recordSelection(
            "baqshianmau",
            Candidate(
                text = "白相貓",
                traditionalText = "白相貓",
                reading = "baq shian mau",
                canonicalReading = "baq sian mau",
                matchedInput = "baqshianmau"
            )
        )
        // 尚未到延遲存檔時間，磁碟檔案尚未建立。
        assertFalse(memory.hasPersistedFile)

        engine.flushMemory()
        assertTrue(memory.hasPersistedFile)
        assertEquals("白相貓", UserMemoryStore(kv).learnedItems("baqsianmau").firstOrNull()?.text)
    }

    @Test
    fun yingIsSupportedInGninAndInWithWuReadingAnnotation() {
        val wugniuEngine = makeEngine(EngineOptions(scheme = RomanizationScheme.WUGNIU))
        val gninTop = wugniuEngine.candidates("gnin", limit = 10).map { it.traditionalText }
        val inTop = wugniuEngine.candidates("in", limit = 15).map { it.traditionalText }
        assertTrue(gninTop.contains("癮"), "Expected 癮 in gnin top 10, got $gninTop")
        assertTrue(inTop.contains("癮"), "Expected 癮 in in top 15, got $inTop")

        val phrase = wugniuEngine.candidates("veqkugnin", limit = 15).map { it.traditionalText }
        assertTrue(phrase.contains("弗過癮") || phrase.contains("勿過癮"), "Expected 弗過癮/勿過癮 for veqkugnin, got $phrase")

        val yahweEngine = makeEngine(EngineOptions(scheme = RomanizationScheme.YAHWE))
        val nyinTop = yahweEngine.candidates("nyin", limit = 10).map { it.traditionalText }
        assertTrue(nyinTop.contains("癮"), "Expected 癮 in Yahwe nyin top 10, got $nyinTop")

        val t9Engine = makeEngine(EngineOptions(letterLayout = LetterLayout.T9))
        val t9Ying = (t9Engine.candidates("46", limit = 20) + t9Engine.candidates("4646", limit = 20)).map { it.traditionalText }
        assertTrue(t9Ying.contains("癮"), "Expected 癮 in T9 46/4646, got $t9Ying")

        // 普通話「癮」或詞彙查滬音注音應保留合法 gnin/in
        val mdEngine = makeEngine(EngineOptions(isMandarinMode = true, showWuReadingInMandarin = true))
        val guoyin = mdEngine.candidates("guoyin", limit = 12).firstOrNull { it.traditionalText == "過癮" }
        assertNotNull(guoyin)
        assertTrue(guoyin!!.wuReading?.let { it.contains("gnin") || it.contains("in") } == true)
    }

    @Test
    fun deLeqTernaryComplementDisambiguationAndSelectionPrefs() {
        val engine = makeEngine(EngineOptions(scheme = RomanizationScheme.WUGNIU))
        val cases = listOf(
            "bauleqkhua" to "跑得快",
            "kaonleqhau" to "講得好",
            "kaonleqlaulinkuaon" to "講得老靈光",
            "chiqleqloq" to "喫得落",
            "khoeleqci" to "看得見",
            "thinleqton" to "聽得懂",
            "maleqchi" to "買得起",
            "kuleqchi" to "過得去",
            "tseuleqme" to "走得慢",
            "tseuleqdon" to "走得動",
            "bauleqveqkhua" to "跑得弗快"
        )
        for ((input, expected) in cases) {
            val top = engine.candidates(input, limit = 5).map { it.traditionalText }
            assertEquals(expected, top.firstOrNull(), "Input $input expected top1=$expected, got $top")
        }

        // 上下文「跑」之後打「得快」應優選「得快」
        val withCtx = engine.lookupCandidatesTouchSamples("leqkhua", limit = 10, touchSamples = emptyMap(), composingContext = "跑")
            .candidates.take(3).map { it.traditionalText }
        assertEquals("得快", withCtx.firstOrNull(), "Context 跑 + leqkhua got $withCtx")

        // 非補語語境不得誤搶首選（例如一般兩字詞、疑問句、主從等）
        val nonComplementChecks = listOf(
            "bauleq" to "跑勒",
            "chiqleqva" to "喫勒伐",
            "chiqleqlianuoe" to "喫勒兩碗",
            "maleqizaon" to "買勒衣裳",
            "zyuleqzaonhe" to "住勒上海",
            "nonleqchiqve" to "儂勒喫飯"
        )
        for ((input, disallowedAsDe) in nonComplementChecks) {
            val top1 = engine.candidates(input, limit = 5).firstOrNull()?.traditionalText ?: ""
            assertFalse(
                top1.contains("得") && !disallowedAsDe.contains("得"),
                "Non-complement $input should not rank 「得」 #1, got $top1"
            )
        }

        // selectionPrefs 手動選字與撤銷學習（搭配上下文「跑」取得「得快」並學習偏好）
        val leqkhuaCandidates = engine.lookupCandidatesTouchSamples("leqkhua", limit = 12, touchSamples = emptyMap(), composingContext = "跑").candidates
        val picked = leqkhuaCandidates.firstOrNull { it.traditionalText == "得快" }
        assertNotNull(picked)
        engine.recordSelection("leqkhua", picked!!)
        assertEquals("得快", engine.candidates("leqkhua", limit = 5).firstOrNull()?.traditionalText)
        engine.undoLastSelection()

        // 吳語協會式 baulehkhua
        val yahweEngine = makeEngine(EngineOptions(scheme = RomanizationScheme.YAHWE))
        val yahweTop = yahweEngine.candidates("baulehkhua", limit = 5).firstOrNull()?.traditionalText
        assertEquals("跑得快", yahweTop)

        // 九鍵樂格配對
        val t9Engine = makeEngine(EngineOptions(letterLayout = LetterLayout.T9))
        val t9Cases = listOf(
            "2285375482" to "跑得快",
            "5266537428" to "講得好",
            "2447537567" to "喫得落"
        )
        for ((digits, expected) in t9Cases) {
            val top = t9Engine.candidates(digits, limit = 5).map { it.traditionalText }
            assertTrue(top.contains(expected), "T9 $digits expected $expected in top 5, got $top")
        }
        val t9BauLeq = t9Engine.candidates("228537", limit = 5).firstOrNull()?.traditionalText ?: ""
        assertFalse(t9BauLeq == "跑得")
    }

    @Test
    fun onboardingTypingModeApplySetsAndRestoresPresets() {
        val store = InMemoryKeyValueStore()
        OnboardingTypingMode.apply(OnboardingTypingMode.MANDARIN_HAIPAI, store = store, preserveExistingWuScheme = false)
        assertEquals(OnboardingTypingMode.MANDARIN_HAIPAI, OnboardingTypingMode.current(store))
        assertTrue(store.getBoolean(NaviSettingsKey.mandarinMode, false))
        assertEquals(RomanizationScheme.QIAN_NAIRONG.rawValue, store.getString(NaviSettingsKey.scheme))
        assertTrue(store.getBoolean(NaviSettingsKey.mandarinShowWuReading, false))
        assertTrue(store.getBoolean(NaviSettingsKey.mandarinPinyin, false))

        OnboardingTypingMode.apply(OnboardingTypingMode.WU_PINYIN, store = store, preserveExistingWuScheme = false)
        assertEquals(OnboardingTypingMode.WU_PINYIN, OnboardingTypingMode.current(store))
        assertFalse(store.getBoolean(NaviSettingsKey.mandarinMode, true))
        assertEquals(RomanizationScheme.WUGNIU.rawValue, store.getString(NaviSettingsKey.scheme))
    }

    @Test
    fun onboardingRouteReDisplaysForExistingUsersUpgradingToV3() {
        assertEquals(3, NaviSettingsKey.currentRomanizationIntroVersion)
        assertEquals(OnboardingRoute.FULL, OnboardingRoute.resolve(0, false, 0))
        assertEquals(OnboardingRoute.ROMANIZATION_UPDATE, OnboardingRoute.resolve(2, true, 2))
        assertEquals(OnboardingRoute.MAIN, OnboardingRoute.resolve(2, true, 3))
        assertEquals(OnboardingRoute.FULL, OnboardingRoute.resolve(2, true, 3, forceFull = true))
    }
}