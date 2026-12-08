package org.noadiah.navi.open.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * 開源版對齊 iOS 1.2.1 / Build 32 單元測試集：
 * - 滬語細粒度 Micro-POS 語法槽位、Schema v4 普通話領域過濾；
 * - 九鍵獨立詞庫 `navi_t9.sqlite`（學堂／協會／錢拼、自選入聲韻尾 `-k`、擦音簡打、首字母簡拼、陰平聲調 `´`、選讀音列即時預覽循環與 LIFO 退格解鎖、`m` 成音節鼻音抗前文干擾、自組詞跨九鍵／26 鍵召回）；
 * - 緊湊 5 等寬欄九鍵佈局幾何、雙行高「確認」鍵命中路由、預編輯等長、連點分隔鍵追加 `'`、九鍵普通話反查、標點與字母鍵三／四向十字滑動、緊湊 26 鍵正方形 `123`＋`EmojiKey`、Dvorak 首列獨立逗號鍵、內建 Emoji 目錄與上方跟隨膚色氣泡幾何；
 * - 次濁轉清（`mh-`/`nh-`/`lh-`/`kn-`/`nk`）與 `toneKeyEnabled` 互斥、「染」文白讀音全庫嚴查、入聲八百 `aq`/`aeq` 老派校準與開源邊界驗證。
 */
class NaviT9AndParityTests {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initDb() {
            NaviCoreTests.setUpDatabase()
        }

        private fun makeEngine(options: EngineOptions = EngineOptions()): NaviLexiconEngine =
            NaviCoreTests.makeEngine(options)

        private fun makeT9Engine(): NaviLexiconEngine =
            NaviCoreTests.makeEngine(EngineOptions(letterLayout = LetterLayout.T9))
    }

    @Test
    fun microPosSlotsAndSchemaV4DomainMandarinWork() {
        val engine = makeEngine(EngineOptions(allowsMandarinPinyin = false))
        val lauEntry = NaviLexiconEngine.Entry(
            text = "老", simp = "老", reading = "lau", score = 12_000,
            gloss = null, fwTag = null, source = "", domain = null, yinping = 0
        )
        val coldEntry = NaviLexiconEngine.Entry(
            text = "冷", simp = "冷", reading = "lan", score = 11_000,
            gloss = null, fwTag = null, source = "", domain = null, yinping = 0
        )
        val gengEntry = NaviLexiconEngine.Entry(
            text = "更", simp = "更", reading = "ken", score = 11_000,
            gloss = null, fwTag = null, source = "", domain = null, yinping = 0
        )
        assertTrue(engine.contextBonus(prev = lauEntry, curr = coldEntry, spanLength = 1, isStart = false, isEnd = true) > 2_000)
        assertTrue(engine.contextBonus(prev = lauEntry, curr = gengEntry, spanLength = 1, isStart = false, isEnd = true) < 0)

        // Schema v4 領域普通話混打：關閉藥品／宗教包時不出現專業詞條，開啟後可透過漢語拼音打出
        val mdOff = makeEngine(EngineOptions(allowsMandarinPinyin = true, enabledDomains = emptySet()))
        assertFalse(mdOff.candidates("youmeishafen", limit = 15).any { it.traditionalText == "右美沙芬" })
        assertFalse(mdOff.candidates("sanjieweixin", limit = 15).any { it.traditionalText == "三界唯心" })

        val mdMed = makeEngine(EngineOptions(allowsMandarinPinyin = true, enabledDomains = setOf(LexiconDomain.MEDICINE)))
        assertEquals("右美沙芬", mdMed.candidates("youmeishafen", limit = 15).firstOrNull()?.traditionalText)
        assertFalse(mdMed.candidates("sanjieweixin", limit = 15).any { it.traditionalText == "三界唯心" })

        val mdRel = makeEngine(EngineOptions(allowsMandarinPinyin = true, enabledDomains = setOf(LexiconDomain.RELIGION)))
        assertEquals("三界唯心", mdRel.candidates("sanjieweixin", limit = 15).firstOrNull()?.traditionalText)
    }

    @Test
    fun basicWugniuT9MultiSchemeAcronymsAndLiveSyllablePreview() {
        val engine = makeT9Engine()
        val nonHau = engine.lookup("666428", limit = 15)
        assertEquals("儂好", nonHau.candidates.firstOrNull()?.traditionalText)
        assertEquals("non hau", nonHau.preedit)
        assertTrue(engine.lookup("6664", limit = 15).candidates.take(8).any { it.traditionalText == "儂好" })

        engine.options = EngineOptions(letterLayout = LetterLayout.T9, scheme = RomanizationScheme.YAHWE)
        assertEquals("白相", engine.candidates("22474426", limit = 10).firstOrNull()?.traditionalText)

        engine.options = EngineOptions(letterLayout = LetterLayout.T9, scheme = RomanizationScheme.QIAN_NAIRONG)
        assertEquals("上海", engine.candidates("7426443", limit = 10).firstOrNull()?.traditionalText)
        assertTrue(engine.candidates("74", limit = 30).any { it.traditionalText == "上海" })

        engine.options = EngineOptions(
            letterLayout = LetterLayout.T9,
            scheme = RomanizationScheme.WUGNIU,
            checkedToneCoda = CheckedToneCoda.K,
            affricateShorthand = true
        )
        assertTrue(engine.candidates("225", limit = 15).any { it.traditionalText == "白" })
        assertTrue(engine.candidates("8928", limit = 10).any { it.traditionalText == "早" })

        engine.options = EngineOptions(letterLayout = LetterLayout.T9)
        assertTrue(engine.candidates("94", limit = 30).any { it.traditionalText == "上海" })
        assertTrue(engine.candidates("99", limit = 30).any { it.traditionalText == "謝謝" })

        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        session.typeT9Digit("6")
        assertEquals(listOf("m", "n", "o"), session.syllableOptions.map { it.text })
        session.toggleOrAdvanceSyllableSelection()
        assertEquals("m", session.preeditReading)
        val topM = session.candidates.take(3).map { it.traditionalText }
        assertTrue(topM.contains("嘸") || topM.contains("姆"))
        assertNotEquals("末", session.candidates.firstOrNull()?.traditionalText)
        val mCand = session.candidates.first { it.traditionalText == "嘸" || it.traditionalText == "姆" }
        session.select(mCand)
        assertFalse(session.isComposing)
        assertEquals(mCand.traditionalText, out.text)
    }

    @Test
    fun t9PreeditKeyCountRepeatedSeparatorMandarinReverseFlickAndEmojiPanelDelete() {
        val engine = makeT9Engine()
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        val controller = KeyboardController(session = session, showsNextKeyboardKey = false)
        controller.feedback = SilentKeyFeedback()
        controller.letterLayout = LetterLayout.T9

        controller.handle(KeyAction.T9Key(digit = "6", letters = "MNO"))
        assertEquals(1, session.preeditReading.length)
        assertNotEquals("ngu", session.preeditReading)
        controller.handle(KeyAction.T9Key(digit = "6", letters = "MNO"))
        assertEquals("no", session.preeditReading)
        controller.handle(KeyAction.T9Key(digit = "6", letters = "MNO"))
        assertEquals("non", session.preeditReading)

        // 連點分隔鍵追加多個 '
        session.reset()
        out.text = ""
        controller.handle(KeyAction.T9Key(digit = "6", letters = "MNO"))
        controller.handle(KeyAction.T9Key(digit = "6", letters = "MNO"))
        controller.handle(KeyAction.T9SeparatorOrKaomoji)
        controller.handle(KeyAction.T9SeparatorOrKaomoji)
        assertEquals("66''", session.rawInput)
        assertEquals("no''", session.preeditReading)
        assertTrue(out.text.isEmpty())

        // 普通話九鍵雙軌模式
        session.reset()
        controller.activateMandarinReverseLookup()
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertTrue(controller.usesT9Grid)
        for (digit in listOf("3", "6", "6", "4", "9", "4")) {
            controller.handle(KeyAction.T9Key(digit = digit, letters = ""))
        }
        assertTrue(session.candidates.take(5).any { it.traditionalText == "東西" })
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        controller.deactivateMandarinReverseLookup()

        // 標點鍵 `,。?!` 與字母鍵 2 ABC ~ 9 WXYZ 三／四向十字滑動輸出小寫字母，短按輸入數字
        val punctKey = controller.layout.rows[0].first { it.id == "t9.1.punct" }
        val punctCross = punctKey.flickCross!!
        assertEquals("，", punctCross.symbol(FlickDirection.LEFT))
        assertEquals("。", punctCross.symbol(FlickDirection.UP))
        assertEquals("？", punctCross.symbol(FlickDirection.RIGHT))
        assertEquals("！", punctCross.symbol(FlickDirection.DOWN))

        session.reset()
        out.text = ""
        val key2 = controller.layout.rows[0].first { it.id == "t9.2" }
        val cross2 = key2.flickCross!!
        assertNull(cross2.down)
        controller.beginFlickCrossKeyPress(cross2, key2.action, 0, 2, 160.0, 70.0)
        controller.endFlickCrossKeyPress()
        assertEquals("2", session.rawInput)

        session.reset()
        out.text = ""
        controller.beginFlickCrossKeyPress(cross2, key2.action, 0, 2, 160.0, 70.0)
        controller.updateFlickCrossDirection(FlickDirection.UP, isLongPressed = false)
        controller.endFlickCrossKeyPress()
        assertEquals("b", out.text)

        val key9 = controller.layout.rows[2].first { it.id == "t9.9" }
        val cross9 = key9.flickCross!!
        assertEquals("z", cross9.down)
        controller.beginFlickCrossKeyPress(cross9, key9.action, 2, 3, 240.0, 70.0)
        controller.updateFlickCrossDirection(FlickDirection.DOWN, isLongPressed = false)
        controller.endFlickCrossKeyPress()
        assertEquals("bz", out.text)

        // Emoji 面板：膚色氣泡永遠位於正上方，刪除鍵保留於 Emoji 面板內連刪
        assertEquals("笑面孔搭人", EmojiCategoryID.PEOPLE.titleKey)
        val row0Cell = KeyRect(x = 12.0, y = 48.0, width = 36.0, height = 32.0)
        val geom = EmojiSkinTonePopoverGeometry.compute(row0Cell, 390.0, 6, 0, isPadFull = false)
        assertTrue(geom.frame.minY >= 0.0 && geom.frame.maxY <= row0Cell.minY)
        assertEquals(1.0, geom.dividerFrame.width, 0.001)

        controller.handle(KeyAction.EmojiKeyboard)
        assertEquals(ToolbarPanel.EMOJI, controller.activePanel)
        controller.handle(KeyAction.Delete)
        assertEquals(ToolbarPanel.EMOJI, controller.activePanel)
        assertEquals("b", out.text)
        assertTrue(controller.performRepeatDelete())
        assertEquals(ToolbarPanel.EMOJI, controller.activePanel)
        assertEquals("", out.text)
    }

    @Test
    fun compactSquareBottomKeysDvorakCommaSonorantDevoicingAndOssBoundaries() {
        // 開源版免費保留 SYSTEM、TANAKH 與 HANUKKAH 三款皮膚，且剪貼簿鉚牢無數量限制
        assertEquals(listOf(KeyboardSkinID.SYSTEM, KeyboardSkinID.TANAKH, KeyboardSkinID.HANUKKAH), KeyboardSkinID.entries)
        val clip = ClipboardHistoryStore(store = InMemoryKeyValueStore())
        for (i in 1..5) {
            assertEquals(ClipboardHistoryStore.PinResult.Pinned, clip.pin("常用釘選 $i"))
        }
        assertEquals(5, clip.pinnedItems.size)

        val session = InputSession(output = BufferTextOutput())
        val controller = KeyboardController(session = session, showsNextKeyboardKey = false)
        val dims = NaviKeyboardDimensions.standard
        val qwertyGeo = KeyGridGeometry(totalWidth = 393.0, controller = controller, dimensions = dims)
        val modeIdx = qwertyGeo.rows[3].indexOfFirst { it.id == "bottom.mode" }
        val emojiIdx = qwertyGeo.rows[3].indexOfFirst { it.id == "bottom.emoji" }
        assertEquals(dims.keyHeight, qwertyGeo.columns[3][modeIdx].visualWidth, 0.01)
        assertEquals(dims.keyHeight, qwertyGeo.columns[3][emojiIdx].visualWidth, 0.01)

        controller.letterLayout = LetterLayout.DVORAK
        val dvorakGeo = KeyGridGeometry(totalWidth = 393.0, controller = controller, dimensions = dims)
        assertEquals("dvorak.r1.comma", dvorakGeo.rows[0][1].id)
        assertTrue(dvorakGeo.rows[0][1].constantHitArea)
        assertFalse(dvorakGeo.resolver!!.keys.any { it.character == '，' || it.character == ',' })

        val unmerged = AccentOptions.middleStyle.copy(mergesIeI = false)
        val engine = makeEngine(
            EngineOptions(
                allowsMandarinPinyin = false,
                enhancedTypoCorrection = false,
                toneKeyEnabled = false,
                accent = unmerged
            )
        )
        val mhiauDevoiced = engine.candidates("mhiau", limit = 60).map { it.traditionalText }
        assertTrue(mhiauDevoiced.contains("瞄") && mhiauDevoiced.contains("喵"))
        assertFalse(mhiauDevoiced.contains("苗"))
        val knieDevoiced = engine.candidates("knie", limit = 60).map { it.traditionalText }
        assertTrue(knieDevoiced.contains("捻") && knieDevoiced.contains("粘"))
        assertFalse(knieDevoiced.contains("年"))
        assertTrue(engine.candidates("kniecieu", limit = 20).any { it.traditionalText == "研究" })
        assertTrue(engine.candidates("lheq", limit = 10).any { it.traditionalText == "了" })
        assertFalse(engine.candidates("lheq", limit = 10).any { it.traditionalText == "勒" })
        assertTrue(engine.candidates("mh", limit = 10).any { it.traditionalText == "姆" })
        assertTrue(engine.candidates("nh", limit = 10).any { it.traditionalText == "嗯" })
        assertTrue(engine.candidates("nk", limit = 10).any { it.traditionalText == "嗯" })
        assertEquals("儂好", engine.candidates("nonhau", limit = 5).firstOrNull()?.traditionalText)

        val toneEngine = makeEngine(
            EngineOptions(
                allowsMandarinPinyin = false,
                enhancedTypoCorrection = false,
                toneKeyEnabled = true,
                accent = unmerged
            )
        )
        for (rejected in listOf("mhiau", "knie", "nhie", "lha", "lheq", "nk", "nku", "nhau", "lh")) {
            assertTrue(toneEngine.candidates(rejected, limit = 20).isEmpty())
        }
        assertEquals(mhiauDevoiced, toneEngine.candidates("miau´", limit = 60).map { it.traditionalText })
        assertEquals(knieDevoiced, toneEngine.candidates("gnie´", limit = 60).map { it.traditionalText })
        assertTrue(toneEngine.candidates("mh", limit = 15).any { it.traditionalText == "姆" })
        assertTrue(toneEngine.candidates("nh", limit = 15).any { it.traditionalText == "嗯" })

        val vowels = PhoneticReference.vowels(
            scheme = RomanizationScheme.WUGNIU,
            accent = AccentOptions.middleStyle,
            checkedToneCoda = CheckedToneCoda.FOLLOW_SCHEME
        )
        assertEquals("呱", vowels.firstOrNull { it.wugniu == "uaq" }?.traditional)
        assertEquals(4_423, LexiconDomain.MEDICINE.estimatedEntryCount)
        assertEquals(2_614, LexiconDomain.RELIGION.estimatedEntryCount)
        assertEquals(5_131, LexiconDomain.NAMES.estimatedEntryCount)
        assertEquals(5_210, LexiconDomain.COMPUTING.estimatedEntryCount)
        assertEquals(1_484, LexiconDomain.SCIENCE_TECH.estimatedEntryCount)
        assertEquals(4_529, LexiconDomain.BUSINESS.estimatedEntryCount)
        assertEquals(5_900, LexiconDomain.LAW.estimatedEntryCount)
        assertEquals(1_444, LexiconDomain.LINGUISTICS.estimatedEntryCount)
        assertEquals(695, LexiconDomain.SLANG.estimatedEntryCount)
    }

    @Test
    fun ambiguousAntiGluingIdiomsDomainsAndLexicalVariants() {
        val mem = UserMemoryStore(InMemoryKeyValueStore())
        val baseOpts = EngineOptions(
            distinguishesTsiedoe = false,
            accent = AccentOptions.newStyle,
            scheme = RomanizationScheme.WUGNIU
        )
        val engine = NaviLexiconEngine(
            databaseFile = NaviCoreTests.databaseFile,
            options = baseOpts,
            memory = mem,
            explicitT9DatabaseFile = NaviCoreTests.t9DatabaseFile
        )

        val khue = engine.candidates("khue", limit = 8).map { it.text }
        assertTrue(khue.contains("塊"))
        assertTrue(khue.contains("可愛"))
        assertEquals("好可愛", engine.candidates("haukhue", limit = 5).firstOrNull()?.text)
        assertTrue(engine.candidates("lie", limit = 5).any { it.text == "戀愛" })

        assertEquals("苦口婆心", engine.candidates("khukheubushin", limit = 5).firstOrNull()?.text)
        assertEquals("不由自主", engine.candidates("peqyeuzytsy", limit = 5).firstOrNull()?.text)
        assertEquals("葉公好龍", engine.candidates("yiqkonhaulon", limit = 5).firstOrNull()?.text)

        engine.options = baseOpts.copy(
            scheme = RomanizationScheme.YAHWE,
            enabledDomains = setOf(LexiconDomain.LINGUISTICS, LexiconDomain.SLANG)
        )
        val inyi = engine.candidates("inyi", limit = 10).map { it.text }
        assertTrue(inyi.contains("意念"))
        assertTrue(inyi.contains("音系"))
        assertEquals("全濁聲母", engine.candidates("zhizohsenmu", limit = 5).firstOrNull()?.text)
        assertTrue(engine.candidates("necioe", limit = 5).any { it.text == "內卷" })

        engine.options = baseOpts
        val keqCand = engine.candidates("keqsoe", limit = 10).first { it.text == "佮算" }
        assertFalse(keqCand.containsFunctionWord)
        engine.recordCommittedTurn(listOf(keqCand), keqCand, null)
        assertEquals(0, mem.stats().wordCount)
        assertEquals("佮算", engine.candidates("keqsoe", limit = 5).firstOrNull()?.text)
        assertEquals("佮算", engine.candidates("kaqsoe", limit = 5).firstOrNull()?.text)
    }
}
