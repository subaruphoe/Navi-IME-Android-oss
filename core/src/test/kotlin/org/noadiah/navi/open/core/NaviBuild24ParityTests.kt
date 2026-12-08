package org.noadiah.navi.open.core

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * iOS Build 24 同步全量單元測試集：
 * 涵蓋新口音（來蘭、司書、脣音、錢拼濁音容錯）、入聲韻尾自選、鼻音簡打互斥策略、
 * 聲調撳鈕與強制打聲調、普通話反查組字與上海話注音積木、正字法預設與字形排序、
 * 拼音參考表、鍵盤皮膚與權限、平板 11 鍵全寬佈局與 Flick-Down、剪貼簿釘選與限額、
 * 成本上限快取與專業領域詞庫 v2。
 */
class NaviBuild24ParityTests {

    private fun makeEngine(options: EngineOptions = EngineOptions()): NaviLexiconEngine {
        NaviCoreTests.setUpDatabase()
        return NaviLexiconEngine(NaviCoreTests.databaseFile, options)
    }

    @Test
    fun accentAeEAndYuYAndLabialVW() {
        // 1. 來蘭弗分 (-ae -> -e) 與老派區分
        val oldAccent = AccentOptions.middleStyle.copy(
            mergesIeI = false,
            mergesAehAh = false,
            mergesAeE = false,
            mergesYuY = false
        )
        val oldOpts = EngineOptions(allowsMandarinPinyin = false, accent = oldAccent)
        val eOld = makeEngine(oldOpts)
        assertTrue(eOld.candidates("lae", limit = 40).any { it.text == "蘭" })
        assertFalse(eOld.candidates("le", limit = 40).any { it.text == "蘭" })
        assertTrue(eOld.candidates("le", limit = 40).any { it.text == "來" })

        val midOpts = EngineOptions(allowsMandarinPinyin = false, accent = AccentOptions.middleStyle)
        val eMid = makeEngine(midOpts)
        assertTrue(eMid.candidates("le", limit = 60).any { it.text == "蘭" })
        assertFalse(eMid.candidates("lae", limit = 40).any { it.text == "來" })

        // 2. 司書弗分 (tsyu/tshyu/syu/zyu -> tsy/tshy/sy/zy) 與老派區分
        assertTrue(eOld.candidates("syu", limit = 30).any { it.text == "書" })
        assertFalse(eOld.candidates("sy", limit = 30).any { it.text == "書" })
        assertTrue(eMid.candidates("sy", limit = 50).any { it.text == "書" })

        // 3. 脣音容錯 (vu <-> wu, vi -> we) 僅對完整音節生效，不污染單打聲母
        val labialOff = EngineOptions(allowsMandarinPinyin = false, accent = AccentOptions.newStyle.copy(labialVW = false))
        val eLabialOff = makeEngine(labialOff)
        assertFalse(eLabialOff.candidates("wu", limit = 40).any { it.text == "舞" })

        val labialOn = EngineOptions(allowsMandarinPinyin = false, accent = AccentOptions.newStyle.copy(labialVW = true))
        val eLabialOn = makeEngine(labialOn)
        assertTrue(eLabialOn.candidates("wu", limit = 60).any { it.text == "舞" })
        assertTrue(eLabialOn.candidates("we", limit = 80).any { it.text == "微" || it.text == "味" || it.text == "維" })
    }

    @Test
    fun qianVoicingAndCheckedToneCodaAndNasalShorthand() {
        // 1. 錢拼濁音容錯 (qianShZ: sh- -> z-, qianVFh: fh- -> v-, qianOuAu: -ou/-ao -> -au)
        val qianStrict = EngineOptions(
            scheme = RomanizationScheme.QIAN_NAIRONG,
            allowsMandarinPinyin = false,
            accent = AccentOptions.newStyle.copy(qianShZ = false, qianVFh = false, qianOuAu = false)
        )
        val eQian = makeEngine(qianStrict)
        assertTrue(eQian.candidates("fhak", limit = 30).any { it.text == "伐" })
        assertFalse(eQian.candidates("vak", limit = 30).any { it.text == "伐" })

        eQian.options = qianStrict.copy(accent = qianStrict.accent.copy(qianVFh = true, qianShZ = true, qianOuAu = true))
        assertTrue(eQian.candidates("vak", limit = 30).any { it.text == "伐" })
        assertTrue(eQian.candidates("zanghe", limit = 20).any { it.text == "上海" })
        assertTrue(eQian.candidates("nonghau", limit = 20).any { it.text == "儂好" })

        // 2. 入聲韻尾自選 (學堂改用 -h / -k)
        val wugniuH = EngineOptions(
            scheme = RomanizationScheme.WUGNIU,
            checkedToneCoda = CheckedToneCoda.H,
            allowsMandarinPinyin = false
        )
        val eCoda = makeEngine(wugniuH)
        val paqCand = eCoda.candidates("pah", limit = 20).firstOrNull { it.text == "百" }
        assertNotNull(paqCand)
        assertEquals("pah", paqCand?.reading)

        // 3. 鼻介音簡打與鼻音省略互斥策略
        val opts = EngineOptions(scheme = RomanizationScheme.WUGNIU)
        assertTrue(opts.usesNasalMedialShorthand)
        assertFalse(opts.usesPalatalNasalShorthand)
        opts.palatalNasalShorthand = true
        assertFalse(opts.usesNasalMedialShorthand)
        assertTrue(opts.usesPalatalNasalShorthand)
        val ePalatal = makeEngine(opts)
        assertTrue(ePalatal.candidates("niq", limit = 30).any { it.text == "日" || it.text == "熱" })
    }

    @Test
    fun toneKeyAndStrictToneInput() {
        val eTone = makeEngine(EngineOptions(allowsMandarinPinyin = false, toneKeyEnabled = true, strictToneInput = false))
        // thaon´ 指定陰平 1 調 -> 「湯」（排除去聲「燙」）
        val thaonTone1 = eTone.candidates("thaon´", limit = 20)
        assertTrue(thaonTone1.any { it.text == "湯" })
        assertFalse(thaonTone1.any { it.text == "燙" })
        assertEquals("tháon", eTone.preeditDisplay("thaon´"))

        // 開啟強制打聲調：未打 ´ 的 thaon 不出陰平字「湯」，只出非陰平字「燙」
        eTone.options = eTone.options.copy(strictToneInput = true)
        val thaonUntoned = eTone.candidates("thaon", limit = 30)
        assertFalse(thaonUntoned.any { it.text == "湯" })
        assertTrue(thaonUntoned.any { it.text == "燙" })
        assertTrue(eTone.candidates("thaon´", limit = 20).any { it.text == "湯" })

        // Return 鍵帶 ´ 原文輸出轉換為主元音重音符號
        val out = BufferTextOutput()
        val session = InputSession(engine = eTone, output = out)
        for (ch in listOf("t", "h", "a", "o", "n", "´")) session.type(ch)
        session.returnKey()
        assertEquals("tháon", out.text)
    }

    @Test
    fun mandarinReverseLookupAndBlocks() {
        val engine = makeEngine()
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        val controller = KeyboardController(session = session)

        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals(ToolbarPanel.DICTIONARY, controller.activePanel)
        controller.activateMandarinReverseLookup()
        assertTrue(controller.isMandarinReverseLookup)
        assertTrue(engine.options.isMandarinReverseLookup)

        for (c in "xihuan") {
            val tok = controller.pressBegan(KeyAction.CharacterKey(c.toString()))
            controller.pressEnded(tok, KeyAction.CharacterKey(c.toString()))
        }
        assertTrue(session.candidates.any { it.text == "喜歡" && it.kind == CandidateKind.Mandarin })

        controller.select(session.candidates.first { it.text == "喜歡" })
        assertEquals("喜歡", out.text)
        assertEquals(1, controller.committedReverseLookupBlocks.size)
        assertEquals("喜歡", controller.committedReverseLookupBlocks[0].text)
        assertTrue(controller.committedReverseLookupBlocks[0].reading.contains("shi"))

        // 退格同步縮短反查積木塊
        controller.handle(KeyAction.Delete)
        assertEquals("喜", out.text)
        assertEquals(1, controller.committedReverseLookupBlocks.size)
        assertEquals("喜", controller.committedReverseLookupBlocks[0].text)

        // 再次點擊詞典工具鈕僅收起詞典面板，普通話雙軌模式保持獨立；點擊工具列普通話切換鈕恢復滬語輸入模式
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals(null, controller.activePanel)
        assertTrue(controller.isMandarinMode)
        controller.toggleMandarinMode()
        assertFalse(controller.isMandarinMode)
        assertFalse(controller.isMandarinReverseLookup)
        assertFalse(engine.options.isMandarinReverseLookup)
    }

    @Test
    fun inlineDictionaryReopenClearsStaleQueryUnlessContextAvailable() {
        val engine = makeEngine()
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        val controller = KeyboardController(session = session)

        // 1. 打開內嵌詞典並輸入拼音查詢（上海話模式下透過 overrideOutput 框內組字）
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals(ToolbarPanel.DICTIONARY, controller.activePanel)
        assertEquals("", controller.dictionaryQuery)
        assertEquals("", controller.dictionaryMarkedText)

        for (c in "nonhau") {
            val tok = controller.pressBegan(KeyAction.CharacterKey(c.toString()))
            controller.pressEnded(tok, KeyAction.CharacterKey(c.toString()))
        }
        assertEquals("non hau", controller.dictionaryMarkedText)
        assertEquals("", controller.dictionaryQuery)
        assertTrue(controller.dictionaryResults.any { it.text == "儂好" })

        // 2. 關閉詞典後，輸入框為空時再次打開：應自動清空，不殘留上次組字與查詢
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals(null, controller.activePanel)
        assertEquals("", controller.dictionaryQuery)
        assertEquals("", controller.dictionaryMarkedText)

        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals(ToolbarPanel.DICTIONARY, controller.activePanel)
        assertEquals("", controller.dictionaryQuery)
        assertEquals("", controller.dictionaryMarkedText)

        // 3. 框內選詞上屏進搜尋欄後關閉面板；當宿主輸入框有上下文時重開應自動提取上下文，清空輸入框再重開則回到空白
        for (c in "zaonhe") {
            val tok = controller.pressBegan(KeyAction.CharacterKey(c.toString()))
            controller.pressEnded(tok, KeyAction.CharacterKey(c.toString()))
        }
        assertEquals("zaon he", controller.dictionaryMarkedText)
        val shCand = session.candidates.firstOrNull { it.traditionalText == "上海" }
        assertNotNull(shCand)
        controller.select(shCand!!)
        assertEquals("上海", controller.dictionaryQuery)
        assertEquals("", controller.dictionaryMarkedText)
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals(null, controller.activePanel)
        assertEquals("", controller.dictionaryQuery)

        out.text = "上海"
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals("上海", controller.dictionaryQuery)

        controller.togglePanel(ToolbarPanel.DICTIONARY)
        out.text = ""
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertEquals("", controller.dictionaryQuery)
    }

    @Test
    fun mandarinReverseLookupResetsCleanlyOnSystemBackHide() {
        val engine = makeEngine()
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        val controller = KeyboardController(session = session)

        // 1. 進入普通話雙軌模式並打開詞典積木面板
        controller.activateMandarinReverseLookup()
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertTrue(controller.isMandarinMode)
        assertTrue(engine.options.isMandarinMode)
        for (c in "xihuan") session.type(c.toString())
        assertTrue(session.candidates.any { it.text == "喜歡" })

        // 2. 模擬 Android 按系統返回鍵收起鍵盤（resetTransientStateOnHide）：清理臨時面板與組字，保持獨立普通話雙軌狀態
        session.reset()
        controller.resetTransientStateOnHide()
        assertEquals(null, controller.activePanel)
        assertNull(session.overrideOutput)
        assertEquals("", controller.dictionaryQuery)
        assertTrue(controller.isMandarinMode)

        // 3. 切回上海話模式後打上海話拼音，確認回到正常滬語模式且詞典 overrideOutput 已徹底釋放
        controller.deactivateMandarinReverseLookup()
        assertFalse(controller.isMandarinMode)
        assertFalse(engine.options.isMandarinMode)
        for (c in "nonhau") session.type(c.toString())
        assertEquals("儂好", session.candidates.firstOrNull()?.text)

        // 4. 上海話模式下打開詞典掛載 overrideOutput，按系統返回鍵收起鍵盤時必須安全卸載 overrideOutput
        session.reset()
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertNotNull(session.overrideOutput)
        controller.resetTransientStateOnHide()
        assertEquals(null, controller.activePanel)
        assertNull(session.overrideOutput)
    }

    @Test
    fun orthographyPresetsAndVariantOrderingAndFwPhraseRewriting() {
        NaviCoreTests.setUpDatabase()
        val groups = FunctionWordGroup.load(NaviCoreTests.databaseFile)
        val ordered = OrthographyVariantOrdering.grouped(groups, ScriptOutput.TRADITIONAL)
        assertEquals(groups.size, ordered.size)

        // 傳教士預設驗證
        val store = InMemoryKeyValueStore()
        OrthographyPreset.apply(OrthographyPreset.MISSIONARY, store)
        assertEquals(OrthographyPreset.MISSIONARY, OrthographyPreset.resolve(groups, store))
        assertEquals("搿", store.getString("navi.variant.{geq}"))
        assertEquals("哀", store.getString("navi.variant.{e}"))
        assertEquals("垃", store.getString("navi.variant.{leq/laq}"))
        assertEquals("墶", store.getString("navi.variant.{taeq}"))
        assertEquals("否", store.getString("navi.variant.{va}"))

        // {fw_phrase} 與 {laon_loc} 動態改寫驗證
        val dictStore = InMemoryKeyValueStore()
        OrthographyPreset.apply(OrthographyPreset.DICTIONARY, dictStore)
        val engine = makeEngine(EngineOptions.load(dictStore))
        assertEquals("勿曉得", engine.candidates("veqshiauteq", limit = 5).firstOrNull()?.text)
        assertEquals("早浪", engine.candidates("tsaulaon", limit = 5).firstOrNull()?.text)
    }

    @Test
    fun phoneticReferenceAndKeyboardSkinsAndTabletLayout() {
        val consonants = PhoneticReference.consonants(
            scheme = RomanizationScheme.WUGNIU,
            distinguishesTsiedoe = false,
            affricateShorthand = false,
            accent = AccentOptions.newStyle
        )
        val vowels = PhoneticReference.vowels(
            scheme = RomanizationScheme.WUGNIU,
            accent = AccentOptions.newStyle,
            checkedToneCoda = CheckedToneCoda.FOLLOW_SCHEME
        )
        assertTrue(consonants.isNotEmpty())
        assertTrue(vowels.none { it.wugniu == "ou" })
        val cRows = PhoneticReferenceRows.make(consonants, RomanizationScheme.WUGNIU, columns = 6)
        assertTrue(cRows.all { row -> row.sumOf { it.span } <= 6 })

        // 皮膚切換與引導模式檢查（開源版免費內建 SYSTEM、TANAKH 與 HANUKKAH 三款純向量皮膚）
        val kv = InMemoryKeyValueStore()
        assertEquals(listOf(KeyboardSkinID.SYSTEM, KeyboardSkinID.TANAKH, KeyboardSkinID.HANUKKAH), KeyboardSkinID.entries)
        OnboardingTypingMode.apply(OnboardingTypingMode.MANDARIN_HAIPAI, store = kv, preserveExistingWuScheme = false)
        assertTrue(kv.getBoolean(NaviSettingsKey.mandarinMode, false))
        assertEquals(RomanizationScheme.QIAN_NAIRONG.rawValue, kv.getString(NaviSettingsKey.scheme))
        OnboardingTypingMode.apply(OnboardingTypingMode.WU_PINYIN, store = kv, preserveExistingWuScheme = false)
        assertFalse(kv.getBoolean(NaviSettingsKey.mandarinMode, true))
        assertEquals(KeyboardSkinID.SYSTEM, KeyboardSkinPreferences.activeSkin(kv))
        KeyboardSkinPreferences.selectSkin(KeyboardSkinID.TANAKH, kv)
        assertEquals(KeyboardSkinID.TANAKH, KeyboardSkinPreferences.activeSkin(kv))
        KeyboardSkinPreferences.selectSkin(KeyboardSkinID.HANUKKAH, kv)
        assertEquals(KeyboardSkinID.HANUKKAH, KeyboardSkinPreferences.activeSkin(kv))

        // 平板佈局形態與 Flick-Down 驗證
        assertEquals(KeyboardLayoutClass.COMPACT, NaviKeyboardDimensions.resolveLayoutClass(isTablet = false, containerWidthDp = 840.0))
        assertEquals(KeyboardLayoutClass.COMPACT, NaviKeyboardDimensions.resolveLayoutClass(isTablet = true, containerWidthDp = 420.0))
        assertEquals(KeyboardLayoutClass.PAD_PORTRAIT, NaviKeyboardDimensions.resolveLayoutClass(isTablet = true, containerWidthDp = 768.0))
        assertEquals(KeyboardLayoutClass.PAD_LANDSCAPE, NaviKeyboardDimensions.resolveLayoutClass(isTablet = true, containerWidthDp = 1080.0))

        val padLayout = KeyboardLayout.make(
            mode = KeyboardMode.LETTERS,
            showsNextKeyboardKey = true,
            letters = LetterLayout.QWERTY,
            layoutClass = KeyboardLayoutClass.PAD_PORTRAIT
        )
        assertEquals(11, padLayout.rows[0].size)
        assertEquals("1", padLayout.rows[0][0].flickDown)
        assertEquals("0", padLayout.rows[0][9].flickDown)
        assertTrue(padLayout.rows[3].any { it.action == KeyAction.DismissKeyboard })

        val out = BufferTextOutput()
        val session = InputSession(engine = SampleLexiconEngine(), output = out)
        val controller = KeyboardController(session = session).apply {
            layoutClass = KeyboardLayoutClass.PAD_PORTRAIT
        }
        val tok = controller.pressBegan(KeyAction.CharacterKey("q"))
        assertTrue(controller.commitFlickDown(tok, "1"))
        assertEquals("1", out.text)
    }

    @Test
    fun clipboardPinLimitAndCostBoundedCache() {
        // 1. CostBoundedCache 淘汰驗證
        val cache = CostBoundedCache<String>(budget = 10)
        cache.set("a", forKey = "k1", cost = 6)
        cache.set("b", forKey = "k2", cost = 6)
        assertTrue(cache.totalCost <= 10)
        assertEquals("b", cache.get("k2"))

        // 2. ClipboardHistoryStore 釘選（開源版無數量限制）
        val kv = InMemoryKeyValueStore()
        val clipStore = ClipboardHistoryStore(store = kv)
        val item1 = ClipboardItem(id = "1", text = "第一條", copiedAtEpochMillis = 1000L)
        val item2 = ClipboardItem(id = "2", text = "第二條", copiedAtEpochMillis = 2000L)
        assertEquals(ClipboardHistoryStore.PinResult.Pinned, clipStore.pin(item1))
        assertEquals(ClipboardHistoryStore.PinResult.Pinned, clipStore.pin(item2))
        assertEquals(2, clipStore.pinnedItems.size)
        clipStore.unpin("1")
        assertEquals(1, clipStore.pinnedItems.size)
    }

    @Test
    fun inputSessionBackspaceUndoSegmentAndDeferredLiteralCommit() {
        val engine = makeEngine()
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)

        // 1. 分段選詞後按退格：無損撤銷上一次選詞並還原剩餘拼音
        for (c in "zaonheghegho") session.type(c.toString())
        val zaonhe = session.candidates.first { it.text == "上海" && it.matchedInput == "zaonhe" }
        session.select(zaonhe)
        assertEquals("上海", session.preeditSelectedText)
        assertEquals("ghegho", session.rawInput)

        session.deleteBackward()
        assertEquals("", session.preeditSelectedText)
        assertEquals("zaonheghegho", session.rawInput)

        // 2. 組字中直接輸入標點：首選詞與標點合併為單次原子輸出
        session.reset()
        for (c in "nonhau") session.type(c.toString())
        session.insertLiteral("，")
        assertFalse(session.isComposing)
        assertEquals("儂好，", out.text)
    }

    @Test
    fun build29AppDisplayNameUiScriptDecouplingAppIconAndSkinPadding() {
        // 1. 系統語系與顯示名稱規則
        assertEquals(ScriptOutput.SIMPLIFIED, NaviI18n.currentAppScript(listOf("zh-Hans-CN")))
        assertEquals(ScriptOutput.SIMPLIFIED, NaviI18n.currentAppScript(listOf("wuu-Hans-CN")))
        assertEquals(ScriptOutput.TRADITIONAL, NaviI18n.currentAppScript(listOf("zh-Hant-TW")))
        assertEquals(ScriptOutput.TRADITIONAL, NaviI18n.currentAppScript(listOf("en-US")))

        assertEquals("Navi 輸入法", NaviI18n.appDisplayName(ScriptOutput.TRADITIONAL, "Navi 輸入法"))
        assertEquals("Navi 输入法", NaviI18n.appDisplayName(ScriptOutput.SIMPLIFIED, "Navi 輸入法"))
        assertEquals("Navi IME", NaviI18n.appDisplayName(ScriptOutput.TRADITIONAL, "Navi IME"))
        assertEquals("Navi IME", NaviI18n.appDisplayName(ScriptOutput.SIMPLIFIED, "Navi IME"))
        assertEquals("界面字形", NaviI18n.text("介面字形", ScriptOutput.SIMPLIFIED))
        assertEquals("拣「Navi 输入法」", NaviI18n.text("揀「Navi 輸入法」", ScriptOutput.SIMPLIFIED))
        assertEquals("转到 Navi 输入法", NaviI18n.text("轉到 Navi 輸入法", ScriptOutput.SIMPLIFIED))

        // 2. 介面字形 (appScript) 與打字輸出字形 (script) 獨立持久化與鍵盤切換脫鉤
        val store = InMemoryKeyValueStore()
        assertEquals(ScriptOutput.TRADITIONAL, NaviI18n.loadAppScript(store, listOf("en-US")))
        assertEquals(ScriptOutput.SIMPLIFIED, NaviI18n.loadAppScript(store, listOf("zh-Hans-CN")))

        NaviI18n.setAppScript(ScriptOutput.SIMPLIFIED, store)
        store.setString(NaviSettingsKey.script, ScriptOutput.TRADITIONAL.rawValue)
        assertEquals(ScriptOutput.SIMPLIFIED, NaviI18n.loadAppScript(store, listOf("en-US")))
        assertEquals(ScriptOutput.TRADITIONAL.rawValue, store.getString(NaviSettingsKey.script))

        val controller = KeyboardController(session = InputSession(output = BufferTextOutput()))
        controller.uiScript = ScriptOutput.TRADITIONAL
        controller.script = ScriptOutput.TRADITIONAL
        assertEquals("上海閑話", controller.spaceTitle)

        controller.toggleScript()
        assertEquals(ScriptOutput.SIMPLIFIED, controller.script)
        assertEquals(ScriptOutput.TRADITIONAL, controller.uiScript)
        assertEquals("上海閑話", controller.spaceTitle)

        controller.toggleScript()
        assertTrue(controller.englishMode)
        assertEquals(ScriptOutput.TRADITIONAL, controller.uiScript)

        controller.toggleScript()
        assertFalse(controller.englishMode)
        assertEquals(ScriptOutput.TRADITIONAL, controller.script)
        assertEquals(ScriptOutput.TRADITIONAL, controller.uiScript)

        // 3. NaviAppIcon 模型與多語標題
        assertEquals(listOf(NaviAppIcon.GENESIS, NaviAppIcon.SEIGAIHA), NaviAppIcon.entries)
        assertEquals(NaviAppIcon.GENESIS, NaviAppIcon.load(store))
        assertEquals(null, NaviAppIcon.GENESIS.alternateIconName)
        assertEquals("AppIconSeigaiha", NaviAppIcon.SEIGAIHA.alternateIconName)
        assertEquals(NaviAppIcon.GENESIS, NaviAppIcon.fromAlternateIconName(null))
        assertEquals(NaviAppIcon.SEIGAIHA, NaviAppIcon.fromAlternateIconName("AppIconSeigaiha"))

        store.setString(NaviSettingsKey.appIcon, NaviAppIcon.SEIGAIHA.rawValue)
        assertEquals(NaviAppIcon.SEIGAIHA, NaviAppIcon.load(store))
        assertEquals("图标", NaviI18n.text("圖標", ScriptOutput.SIMPLIFIED))
        assertEquals("創世記", NaviAppIcon.GENESIS.title(ScriptOutput.TRADITIONAL))
        assertEquals("创世记", NaviAppIcon.GENESIS.title(ScriptOutput.SIMPLIFIED))
        assertEquals("青海波", NaviAppIcon.SEIGAIHA.title(ScriptOutput.TRADITIONAL))
        assertEquals("青海波", NaviAppIcon.SEIGAIHA.title(ScriptOutput.SIMPLIFIED))

        // 4. Android 自訂皮膚不額外墊高底部內距（與 SYSTEM 一致）
        for (skin in KeyboardSkinID.entries) {
            assertEquals(6.0, NaviKeyboardDimensions.forSkinAndLayout(skin, KeyboardLayoutClass.COMPACT).bottomPadding)
            assertEquals(7.0, NaviKeyboardDimensions.forSkinAndLayout(skin, KeyboardLayoutClass.PAD_PORTRAIT).bottomPadding)
            assertEquals(8.0, NaviKeyboardDimensions.forSkinAndLayout(skin, KeyboardLayoutClass.PAD_LANDSCAPE).bottomPadding)
        }

        // 5. 顏文字資源同步為 353 行無重複
        val kaomojiFile = java.io.File("../app/src/main/assets/kaomoji.txt").let {
            if (it.exists()) it else java.io.File("app/src/main/assets/kaomoji.txt")
        }
        if (kaomojiFile.exists()) {
            KaomojiLibrary.load(kaomojiFile.readText())
            assertEquals(353, KaomojiLibrary.candidates.size)
            assertEquals(353, KaomojiLibrary.candidates.map { it.id }.toSet().size)
        }
    }
    @Test
    fun enhancedTypoDoesNotHijackSingleCharPrefixesAndBiqBeqEqualWeights() {
        val dvorakOpts = EngineOptions(
            enhancedTypoCorrection = true,
            letterLayout = LetterLayout.DVORAK
        )
        val engine = makeEngine(dvorakOpts)
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out).apply {
            candidateLimit = 300
        }

        // 1. Dvorak 下打 phuin（想分段選詞庫外「破音」）：單字前綴候選必須全為合法原音節 phu（破、普、鋪…），絕不被 phe 劫持
        for (c in "phuin") session.type(c.toString())
        val singleCharPrefixes = session.candidates.filter { !it.isEmoji && it.text.codePointLen() == 1 }
        assertTrue(singleCharPrefixes.isNotEmpty())
        assertEquals("破", singleCharPrefixes.first().traditionalText)
        assertTrue(singleCharPrefixes.all { it.matchedInput == "phu" && it.reading == "phu" })
        assertFalse(singleCharPrefixes.any { it.traditionalText == "呸" || it.traditionalText == "沛" || it.traditionalText == "胚" })

        // 分段選「破＋音」記牢自組詞「破音」後，重打 phuin 直接居首，不被「配音」搶位
        val phuPo = singleCharPrefixes.first { it.traditionalText == "破" }
        session.select(phuPo)
        assertEquals("in", session.rawInput)
        val inYin = session.candidates.first { it.traditionalText == "音" }
        session.select(inYin)
        assertEquals("破音", out.text)

        for (c in "phuin") session.type(c.toString())
        assertEquals("破音", session.candidates.firstOrNull()?.traditionalText)
        session.reset()

        // 2. 普通話反查打 tuguo：單字前綴維持字面 tu，不被 ru 劫持
        engine.options = engine.options.copy(
            letterLayout = LetterLayout.QWERTY,
            isMandarinReverseLookup = true
        )
        val mdRes = engine.lookup("tuguo", limit = 300)
        val mdSingles = mdRes.candidates.filter { !it.isEmoji && it.text.codePointLen() == 1 }
        assertTrue(mdSingles.isNotEmpty())
        assertTrue(mdSingles.all { it.matchedInput == "tu" && it.reading == "tu" })
        assertFalse(mdSingles.any { it.traditionalText == "如" || it.traditionalText == "乳" })

        // 3. 「鼻」biq / beq 與「鼻頭」biq deu / beq deu 等權重（100）
        engine.options = EngineOptions(accent = AccentOptions.middleStyle, distinguishesTsiedoe = true)
        assertEquals("鼻頭", engine.candidates("biqdeu", limit = 5).firstOrNull()?.text)
        assertEquals("鼻頭", engine.candidates("beqdeu", limit = 5).firstOrNull()?.text)
        assertTrue(engine.candidates("biq", limit = 5).any { it.text == "鼻" })
        assertTrue(engine.candidates("beq", limit = 5).any { it.text == "鼻" })
    }
}
