package org.noadiah.navi.open.core

import java.nio.file.Files
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * 對齊 iOS 2026-11-30 ~ 2026-12-01 R1–R4 更新之全量單元測試集：
 * - R1：空白鍵抬起上屏（`beginSpacePress` 回傳 `false`）、內嵌 `markedText` 游標移動、跨段彈回與九鍵 `consumedLockSnapshots` 無損還原、`好耶` 移除與 `自家` 讀音校準；
 * - R2：`wuReadingAnnotation` 文白層級優先序（`extra/manual/fw > zaonhe > rime`）與最多顯示 2 個讀音上限；
 * - R3：普通話「海派雙軌」模式（霧凇拼音調頻主幹、精選海派特色詞、基礎滬語詞字面音＋滬普雙拼、`showWuReadingInMandarin`、`md:` / `mdt9:` 記憶隔離、長按刪除自組詞、普通話上屏後聯想、成句 `-了` 後綴與雙模推薦上下文消歧）；
 * - R4：衝突安全英語識別（`english` 表 26 鍵與九鍵置頂、重疊拼音與 `http` 雙模保護、`.English` 記憶免疫）；
 * - 鍵盤控制器：平板全寬 `effectiveLetterLayout` 自動回退 QWERTY、上海話詞典 `overrideOutput` 搜尋隔離、空白鍵角標與模式閃現。
 */
class NaviMandarinAndEnglishTests {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initDb() {
            NaviCoreTests.setUpDatabase()
        }

        private fun makeEngine(
            options: EngineOptions = EngineOptions(),
            memory: UserMemoryStore? = null
        ): NaviLexiconEngine {
            val mem = memory ?: UserMemoryStore(
                store = InMemoryKeyValueStore(),
                explicitStorageDirectory = Files.createTempDirectory("navi-md-eng-test").toFile()
            )
            return NaviLexiconEngine(
                databaseFile = NaviCoreTests.databaseFile,
                options = options,
                memory = mem,
                explicitT9DatabaseFile = NaviCoreTests.t9DatabaseFile
            )
        }

        private fun InputSession.typeChars(s: String) {
            typeBatch(s.map { it.toString() to null })
        }

        private fun InputSession.typeDigits(s: String) {
            typeT9DigitBatch(s.map { it.toString() })
        }
    }

    @Test
    fun engineOptionsCompatibilityAndSettingsKey() {
        val optsFromLegacy = EngineOptions(isMandarinReverseLookup = true)
        assertTrue(optsFromLegacy.isMandarinMode)
        assertTrue(optsFromLegacy.isMandarinReverseLookup)

        var opts = EngineOptions(isMandarinMode = true, showWuReadingInMandarin = true)
        assertTrue(opts.isMandarinMode)
        assertTrue(opts.isMandarinReverseLookup)
        assertTrue(opts.showWuReadingInMandarin)
        opts = opts.copy(isMandarinReverseLookup = false)
        assertFalse(opts.isMandarinMode)

        val store = InMemoryKeyValueStore()
        store.setBoolean(NaviSettingsKey.mandarinShowWuReading, true)
        val loaded = EngineOptions.load(store = store)
        assertTrue(loaded.showWuReadingInMandarin)
    }

    @Test
    fun wuReadingAnnotationAndR1R2StrataCalibration() {
        // R1: 好耶已移除，自家詞庫僅保留白讀 zy ka
        val wuEngine = makeEngine(EngineOptions(allowsMandarinPinyin = false))
        assertFalse(wuEngine.candidates("hauia", limit = 20).any { it.traditionalText == "好耶" })
        val zyCiaExact = wuEngine.searchLexicon("自家", limit = 10).filter { it.text == "自家" }
        assertTrue(zyCiaExact.isNotEmpty())
        assertTrue(zyCiaExact.all { it.reading == "zy ka" })

        // R2: 文白層級優先與最多 2 個讀音上限
        assertEquals("ngu zy ka", wuEngine.wuReadingAnnotation("我自家"))
        assertTrue(wuEngine.wuReadingAnnotation("大家").split(" / ").first() == "da ka")
        assertTrue(wuEngine.wuReadingAnnotation("大人").split(" / ").first() == "du gnin")
        for (probe in listOf("了", "個", "在", "大人", "大家", "上海人", "染", "睡覺")) {
            val parts = wuEngine.wuReadingAnnotation(probe).split(" / ").filter { it.isNotEmpty() }
            assertTrue(parts.size <= 2, "$probe 讀音標註超過 2 個：$parts")
        }

        // QWERTY 普通話模式附帶上海話讀音，且不覆蓋原始漢語拼音 reading
        val qwerty = makeEngine(
            EngineOptions(
                letterLayout = LetterLayout.QWERTY,
                isMandarinMode = true,
                showWuReadingInMandarin = true
            )
        )
        val qwertyLookup = qwerty.lookupCandidates("shuijiao", limit = 10, alternatives = emptyMap())
        val sleep = qwertyLookup.candidates.firstOrNull { it.traditionalText == "睡覺" }
        assertNotNull(sleep)
        assertEquals("shui jiao", sleep!!.reading)
        assertNotNull(sleep.wuReading)
        assertFalse(sleep.wuReading!!.isEmpty())


        // Dvorak 普通話模式
        val dvorak = makeEngine(
            EngineOptions(
                letterLayout = LetterLayout.DVORAK,
                isMandarinMode = true,
                showWuReadingInMandarin = true
            )
        )
        val dvSleep = dvorak.candidates("shuijiao", limit = 10).firstOrNull { it.traditionalText == "睡覺" }
        assertNotNull(dvSleep?.wuReading)

        // 九鍵（T9）普通話模式：74845426 -> shuijiao -> 睡覺
        val t9 = makeEngine(
            EngineOptions(
                letterLayout = LetterLayout.T9,
                isMandarinMode = true,
                showWuReadingInMandarin = true
            )
        )
        val t9Sleep = t9.candidates("74845426", limit = 12).firstOrNull { it.traditionalText == "睡覺" }
        assertNotNull(t9Sleep)
        assertNotNull(t9Sleep!!.wuReading)
        assertFalse(t9Sleep.wuReading!!.isEmpty())

        // 關閉開關時 wuReading 必須為 null
        val disabled = makeEngine(
            EngineOptions(
                isMandarinMode = true,
                showWuReadingInMandarin = false
            )
        )
        val plainSleep = disabled.candidates("shuijiao", limit = 10).firstOrNull { it.traditionalText == "睡覺" }
        assertNotNull(plainSleep)
        assertNull(plainSleep!!.wuReading)
    }

    @Test
    fun haipaiSpecialtyAndCoreMandarinQualityWithoutHomophonePollution() {
        val md = makeEngine(EngineOptions(isMandarinMode = true, showWuReadingInMandarin = true))

        assertTrue(md.candidates("wose", limit = 10).any { it.traditionalText == "殟塞" })
        assertTrue(md.candidates("ganaomeng", limit = 10).any { it.traditionalText == "軋鬧猛" })
        assertTrue(md.candidates("baixiang", limit = 10).any { it.traditionalText == "白相" })
        assertTrue(md.candidates("xiaonan", limit = 10).any { it.traditionalText == "小囝" || it.traditionalText == "小囡" })
        assertTrue(md.candidates("nongtang", limit = 10).any { it.traditionalText == "弄堂" })
        assertTrue(md.candidates("chaitou", limit = 10).any { it.traditionalText == "差頭" })

        assertEquals("是的", md.candidates("shide", limit = 5).firstOrNull()?.traditionalText)
        assertEquals("好的", md.candidates("haode", limit = 5).firstOrNull()?.traditionalText)
        assertEquals("吃飯", md.candidates("chifan", limit = 5).firstOrNull()?.traditionalText)
        assertEquals("幹嘛", md.candidates("ganma", limit = 5).firstOrNull()?.traditionalText)
        assertEquals("沒事", md.candidates("meishi", limit = 5).firstOrNull()?.traditionalText)
        assertEquals("微信", md.candidates("weixin", limit = 5).firstOrNull()?.traditionalText)
        assertEquals("我喜歡你", md.candidates("woxihuanni", limit = 5).firstOrNull()?.traditionalText)

        // 確保日常高頻普通話不被全庫運行期滬普諧音污染
        val shideTexts = md.candidates("shide", limit = 20).map { it.traditionalText }
        assertFalse(shideTexts.contains("戲臺"))
        val meishiTexts = md.candidates("meishi", limit = 20).map { it.traditionalText }
        assertNotNull(meishiTexts.firstOrNull())
        assertFalse(meishiTexts.first() == "無視")

        // 基礎滬語詞雙拼（字面音 + 正宗滬普近似音），且不侵佔普通話日常首選
        assertTrue(md.candidates("mesi", limit = 10).any { it.traditionalText == "物事" })
        assertTrue(md.candidates("wushi", limit = 15).any { it.traditionalText == "物事" })
        assertTrue(md.candidates("dongdi", limit = 10).any { it.traditionalText == "銅鈿" })
        assertTrue(md.candidates("nanweijing", limit = 10).any { it.traditionalText == "難爲情" })
        assertTrue(md.candidates("zenguang", limit = 10).any { it.traditionalText == "辰光" })
        assertTrue(md.candidates("longdang", limit = 10).any { it.traditionalText == "弄堂" })
        assertTrue(md.candidates("cadou", limit = 10).any { it.traditionalText == "差頭" })
        assertTrue(md.candidates("zesandi", limit = 10).any { it.traditionalText == "十三點" })
        assertTrue(md.candidates("kami", limit = 10).any { it.traditionalText == "揩面" })

        // 九鍵普通話核心與海派詞測試
        val t9Md = makeEngine(EngineOptions(letterLayout = LetterLayout.T9, isMandarinMode = true))
        assertEquals("是的", t9Md.candidates("74433", limit = 8).firstOrNull()?.traditionalText)
        assertTrue(t9Md.candidates("9673", limit = 15).any { it.traditionalText == "殟塞" })
        assertTrue(t9Md.candidates("426266364", limit = 10).any { it.traditionalText == "軋鬧猛" })
        assertEquals("我喜歡你", t9Md.candidates("9694482664", limit = 8).firstOrNull()?.traditionalText)
    }

    @Test
    fun minusLeSuffixInPostCommitPredictions() {
        val wu = makeEngine()
        for (prev in listOf("喫好", "買好", "做好", "結束")) {
            val preds = wu.predictions(afterContext = prev, limit = 20).map { it.traditionalText }
            assertTrue(preds.none { it == "哉" }, "$prev 後不應預測『哉』：$preds")
        }
    }

    @Test
    fun mandarinSessionPredictionsSegmentedCoinedWordsUndoDeleteAndIsolation() {
        val store = InMemoryKeyValueStore()
        val tempDir = Files.createTempDirectory("navi-mandarin-mem").toFile()
        val memory = UserMemoryStore(store = store, explicitStorageDirectory = tempDir)
        val engine = makeEngine(
            options = EngineOptions(isMandarinMode = true, showWuReadingInMandarin = true),
            memory = memory
        )
        val output = BufferTextOutput()
        val session = InputSession(engine = engine, output = output)

        // 1. 分段選詞組出詞庫外雙字詞「藍棉」（lan mian）
        session.typeChars("lanmian")
        val firstSeg = session.candidates.firstOrNull { it.traditionalText == "藍" && it.matchedInput.length == 3 }
        assertNotNull(firstSeg)
        session.select(firstSeg!!)
        assertEquals("mian", session.rawInput)

        val secondSeg = session.candidates.firstOrNull { it.traditionalText == "棉" }
        assertNotNull(secondSeg)
        session.select(secondSeg!!)
        assertEquals("藍棉", output.text)
        assertFalse(session.isComposing)

        // 2. 上屏後自動進入普通話聯想，不含未展開 `{...}` 或滬語語氣詞
        val forbiddenWu = setOf("哉", "伐", "咾", "末", "扗許")
        for (pred in session.candidates) {
            assertFalse(pred.text.contains("{"), "聯想不得包含未展開佔位符：${pred.text}")
            assertFalse(forbiddenWu.contains(pred.traditionalText), "普通話聯想不得混入吳語專屬助詞：${pred.text}")
        }

        // 3. 重打 lanmian 召回普通話自組詞「藍棉」，且打字記憶帶 md: 前綴
        session.clearComposing()
        session.typeChars("lanmian")
        val coinedHit = session.candidates.firstOrNull { it.traditionalText == "藍棉" }
        assertNotNull(coinedHit)
        assertTrue(coinedHit!!.isUserMemory)
        assertTrue(memory.learnedItems("md:lanmian").any { it.text == "藍棉" })
        assertTrue(memory.learnedItems("lanmian").isEmpty())

        // 4. 切回上海話模式，普通話自組詞絕不污染吳語候選
        session.clearComposing()
        engine.options = EngineOptions(isMandarinMode = false)
        assertFalse(engine.candidates("lanmian", limit = 20).any { it.traditionalText == "藍棉" })

        // 5. 普通話模式單步退格反悔（zhuomian -> 桌 + 棉）與長按刪除記憶詞
        engine.options = EngineOptions(isMandarinMode = true)
        output.text = ""
        session.typeChars("zhuomian")
        val zhuo = session.candidates.firstOrNull { it.traditionalText == "桌" && it.matchedInput.length == 4 }
        assertNotNull(zhuo)
        session.select(zhuo!!)
        val mian = session.candidates.firstOrNull { it.traditionalText == "棉" }
        assertNotNull(mian)
        session.select(mian!!)
        assertEquals("桌棉", output.text)
        assertTrue(engine.candidates("zhuomian", limit = 10).any { it.traditionalText == "桌棉" })

        session.deleteBackward()
        assertEquals("桌", output.text)
        assertFalse(engine.candidates("zhuomian", limit = 10).any { it.traditionalText == "桌棉" })

        // 長按刪除剛才記住的「藍棉」
        session.clearComposing()
        session.typeChars("lanmian")
        val toDelete = session.candidates.firstOrNull { it.traditionalText == "藍棉" && it.isUserMemory }
        assertNotNull(toDelete)
        session.deleteUserMemoryCandidate(toDelete!!)
        assertFalse(session.candidates.any { it.traditionalText == "藍棉" })
        assertTrue(memory.learnedItems("md:lanmian").none { it.text == "藍棉" })

        // 6. md: / mdt9: selectionPrefs 與 Bigram 隔離及 normalizeKey 防折疊
        assertEquals("", UserMemoryStore.normalizeKey("t9:666"))
        assertEquals("", UserMemoryStore.normalizeKey("mdt9:743"))
        assertEquals("md:lanmian", UserMemoryStore.normalizeKey("  md:lan'mian \n"))
        assertEquals("mdt9:743", UserMemoryStore.normalizeSelectionKey("  mdt9:743 "))
        assertEquals("lx:[keq_soe]", UserMemoryStore.normalizeSelectionKey(" lx:[keq_soe] "))

        memory.recordTurn(
            coinedWord = null,
            bigrams = emptyList(),
            selectionPrefs = listOf("md:she" to "text:社")
        )
        assertTrue((memory.selectionPreferenceBoosts("md:she")["text:社"] ?: 0) > 0)
        assertTrue(memory.selectionPreferenceBoosts("she").isEmpty())

        memory.recordTurn(
            coinedWord = null,
            bigrams = emptyList(),
            selectionPrefs = listOf("mdt9:743" to "text:設")
        )
        assertTrue((memory.selectionPreferenceBoosts("mdt9:743")["text:設"] ?: 0) > 0)
        assertTrue(memory.selectionPreferenceBoosts("t9:743").isEmpty())

        memory.recordTurn(
            coinedWord = null,
            bigrams = listOf("md:今天" to "開會"),
            selectionPrefs = listOf("md:kaihui" to "text:開會")
        )
        assertTrue(memory.topBigrams(afterPrevious = "md:今天").contains("開會"))
        assertTrue(memory.topBigrams(afterPrevious = "今天").isEmpty())

        // 7. JSON 導出與重導入保留 md: / mdt9: 命名空間
        val exported = memory.exportJSONData()
        val store2 = InMemoryKeyValueStore()
        val tempDir2 = Files.createTempDirectory("navi-mandarin-mem2").toFile()
        val memory2 = UserMemoryStore(store = store2, explicitStorageDirectory = tempDir2)
        val importedStats = memory2.importJSONData(exported, merge = false)
        assertTrue(importedStats.revision >= 0)
        assertTrue((memory2.selectionPreferenceBoosts("md:she")["text:社"] ?: 0) > 0)
        assertTrue((memory2.selectionPreferenceBoosts("mdt9:743")["text:設"] ?: 0) > 0)
        assertTrue(memory2.topBigrams(afterPrevious = "md:今天").contains("開會"))
    }

    @Test
    fun conflictSafeEnglishRecognition26KeyAndT9() {
        val wuEngine = makeEngine(EngineOptions(allowsMandarinPinyin = true, isMandarinMode = false))
        val mdEngine = makeEngine(EngineOptions(isMandarinMode = true, showWuReadingInMandarin = true))

        val clearCases = listOf(
            "apple" to "apple",
            "hello" to "hello",
            "world" to "world",
            "iphone" to "iPhone",
            "wifi" to "WiFi",
            "api" to "API",
            "ok" to "OK",
            "python" to "python"
        )
        for ((raw, expected) in clearCases) {
            val wuTop = wuEngine.candidates(raw, limit = 8).firstOrNull()
            assertEquals(expected, wuTop?.text, "滬語模式打 `$raw` 應置頂 `$expected`，實際為 ${wuTop?.text}")
            assertEquals(CandidateKind.English, wuTop?.kind)
            assertNull(wuTop?.wuReading)

            val mdTop = mdEngine.candidates(raw, limit = 8).firstOrNull()
            assertEquals(expected, mdTop?.text, "普通話模式打 `$raw` 應置頂 `$expected`，實際為 ${mdTop?.text}")
            assertEquals(CandidateKind.English, mdTop?.kind)
            assertNull(mdTop?.wuReading)
        }

        // 重疊拼音與專有名詞絕不劫持第 1 候選
        val overlapProtected = listOf("man", "fan", "me", "he", "she", "no", "we", "home", "name", "hao", "ai", "like", "make", "china", "shanghai")
        for (raw in overlapProtected) {
            val wuFirst = wuEngine.candidates(raw, limit = 8).firstOrNull()
            assertNotNull(wuFirst)
            assertTrue(wuFirst!!.kind != CandidateKind.English, "滬語模式重疊輸入 `$raw` 不應被英語搶走第 1 位：${wuFirst.text}")

            val mdFirst = mdEngine.candidates(raw, limit = 8).firstOrNull()
            assertNotNull(mdFirst)
            assertTrue(mdFirst!!.kind != CandidateKind.English, "普通話模式重疊輸入 `$raw` 不應被英語搶走第 1 位：${mdFirst.text}")
        }

        // 次要英語候選在普通話前 12 位仍可見
        for ((raw, expected) in listOf("name" to "name", "home" to "home", "like" to "like", "make" to "make")) {
            val top12 = mdEngine.candidates(raw, limit = 12)
            assertTrue(top12.any { it.text == expected && it.kind == CandidateKind.English }, "`$raw` 前 12 候選應保留次要英語 `$expected`")
        }

        // http 雙模隔離：滬語受「瞎七搭八」縮寫保護維持中文首位，普通話置頂 HTTP
        val wuHttp = wuEngine.candidates("http", limit = 12)
        assertTrue(wuHttp.firstOrNull()?.kind != CandidateKind.English)
        assertTrue(wuHttp.any { it.traditionalText == "瞎七搭八" })
        assertTrue(wuHttp.any { it.text == "HTTP" && it.kind == CandidateKind.English })
        val mdHttp = mdEngine.candidates("http", limit = 12)
        assertEquals("HTTP", mdHttp.firstOrNull()?.text)
        assertEquals(CandidateKind.English, mdHttp.firstOrNull()?.kind)

        // 九鍵英語識別與衝突保護
        val wuT9 = makeEngine(EngineOptions(letterLayout = LetterLayout.T9, isMandarinMode = false))
        val mdT9 = makeEngine(EngineOptions(letterLayout = LetterLayout.T9, isMandarinMode = true, showWuReadingInMandarin = true))
        assertEquals("apple", wuT9.candidates("27753", limit = 10).firstOrNull()?.text)
        assertEquals("apple", mdT9.candidates("27753", limit = 10).firstOrNull()?.text)
        assertTrue(wuT9.candidates("43556", limit = 10).any { it.text == "hello" && it.kind == CandidateKind.English })
        assertTrue(mdT9.candidates("474663", limit = 10).any { it.text == "iPhone" && it.kind == CandidateKind.English })
        // 滬語九鍵 474663 = iq gnoe（一元），不得被 iPhone 搶走首位
        assertTrue(wuT9.candidates("474663", limit = 10).firstOrNull()?.kind != CandidateKind.English)
        for (digits in listOf("9434", "6263", "5453")) {
            assertTrue(wuT9.candidates(digits, limit = 8).firstOrNull()?.kind != CandidateKind.English)
            assertTrue(mdT9.candidates(digits, limit = 8).firstOrNull()?.kind != CandidateKind.English)
        }

        // .English 候選提交絕不寫入 UserMemoryStore
        val memStore = InMemoryKeyValueStore()
        val mem = UserMemoryStore(memStore, Files.createTempDirectory("navi-eng-immune").toFile())
        val sessionEngine = makeEngine(EngineOptions(isMandarinMode = true), memory = mem)
        val out = BufferTextOutput()
        val session = InputSession(engine = sessionEngine, output = out)
        session.typeChars("wifi")
        val wifiCand = session.candidates.firstOrNull { it.text == "WiFi" && it.kind == CandidateKind.English }
        assertNotNull(wifiCand)
        session.select(wifiCand!!)
        assertEquals("WiFi", out.text)
        assertEquals(0, mem.stats().wordCount)
        assertEquals(0, mem.stats().bigramCount)
        assertTrue(mem.selectionPreferenceBoosts("wifi").isEmpty())
        assertTrue(mem.selectionPreferenceBoosts("md:wifi").isEmpty())
    }

    @Test
    fun inlineComposingCursorT9LockRestorationAndKeyboardControllerParity() {
        // 1. 空白鍵按下不立即上屏（beginSpacePress == false），抬起才上屏；內嵌游標移動與跨段彈回
        val engine = makeEngine()
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        val controller = KeyboardController(session = session, showsNextKeyboardKey = false)
        controller.feedback = SilentKeyFeedback()

        session.typeChars("nonhau")
        assertEquals("non hau", out.markedText)
        assertEquals("non hau".length, out.markedCursorOffset)

        // 按下空白鍵僅排隊，不上屏
        assertFalse(controller.beginSpacePress(timeMs = 100L))
        assertTrue(session.isComposing)
        assertEquals("", out.text)

        // 進入觸控板游標模式：左移 3 格越過 "hau" 停在空格前（"non| hau"，UTF-16 offset = 3），鬆開結束觸控板手勢
        controller.moveCursor(bySteps = -3)
        controller.endSpacePress()
        assertEquals("non hau", out.markedText)
        assertEquals(3, out.markedCursorOffset)
        assertTrue(session.candidates.any { it.traditionalText == "儂" })

        // 在游標位置退格刪掉 'n' -> "no|hau"，再補回 'n' -> "non| hau"
        session.deleteBackward()
        assertEquals("nohau", session.rawInput)
        session.type("n")
        assertEquals("nonhau", session.rawInput)
        assertEquals(3, session.composingCursorIndex)

        // 點選前綴「儂」後游標自動跳回末尾；再左移一步彈回已選分段「儂」恢復為完整組字
        val nong = session.candidates.firstOrNull { it.traditionalText == "儂" && it.matchedInput == "non" }
        assertNotNull(nong)
        session.select(nong!!)
        assertEquals("儂hau", out.markedText)
        assertEquals("儂hau".length, out.markedCursorOffset)
        assertTrue(session.moveCursor(offset = -3))
        assertTrue(session.moveCursor(offset = -1))
        assertTrue(session.selectedSegments.isEmpty())
        assertEquals("nonhau", session.rawInput)

        // 此時游標位於 "non| hau"（offset 3）：第一次空白鍵抬起選定光標前「儂」並跳回末尾，第二次空白鍵抬起完成整句上屏
        assertFalse(controller.beginSpacePress(timeMs = 200L))
        controller.endSpacePress()
        assertTrue(session.isComposing)
        assertEquals("儂hau", out.markedText)
        assertFalse(controller.beginSpacePress(timeMs = 220L))
        controller.endSpacePress()
        assertFalse(session.isComposing)
        assertEquals("儂好", out.text)

        // 2. 九鍵分段選詞後跨段退格／游標回退無損還原 consumedLockSnapshots
        val t9Engine = makeEngine(EngineOptions(letterLayout = LetterLayout.T9))
        val t9Out = BufferTextOutput()
        val t9Session = InputSession(engine = t9Engine, output = t9Out)
        t9Session.typeDigits("66428")
        // 鎖定首音節 "no"（消耗 "66"）-> rawInput = "no'428"
        val optNo = t9Session.syllableOptions.firstOrNull { it.text == "no" }
        if (optNo != null) {
            t9Session.selectSyllableOption(optNo)
            assertTrue(t9Session.rawInput.startsWith("no'"))
            val prefixCand = t9Session.candidates.firstOrNull { it.matchedInput == "no'" }
            if (prefixCand != null) {
                t9Session.select(prefixCand)
                assertEquals("428", t9Session.rawInput)
                // 退格撤銷分段選詞並無損還原鎖定音節快照，再退格解鎖回原始數字 "66428"
                t9Session.deleteBackward()
                assertEquals("no'428", t9Session.rawInput)
                assertTrue(t9Session.moveCursor(offset = -3))
                t9Session.deleteBackward()
                assertEquals("66428", t9Session.rawInput)
            }
        }

        // 3. 平板全寬下 T9 自動回退為 QWERTY（effectiveLetterLayout），同時保留偏好值
        controller.letterLayout = LetterLayout.T9
        controller.layoutClass = KeyboardLayoutClass.COMPACT
        assertEquals(LetterLayout.T9, controller.effectiveLetterLayout)
        assertTrue(controller.usesT9Grid)
        assertFalse(controller.effectiveEnhancedTypoCorrection)

        controller.layoutClass = KeyboardLayoutClass.PAD_PORTRAIT
        assertEquals(LetterLayout.T9, controller.letterLayout)
        assertEquals(LetterLayout.QWERTY, controller.effectiveLetterLayout)
        assertFalse(controller.usesT9Grid)
        assertTrue(controller.effectiveEnhancedTypoCorrection)
        assertTrue(engine.options.usesEnhancedTypoCorrection)

        controller.layoutClass = KeyboardLayoutClass.COMPACT
        assertEquals(LetterLayout.T9, controller.effectiveLetterLayout)

        // 4. 空白鍵角標與切換閃現
        controller.layoutClass = KeyboardLayoutClass.COMPACT
        controller.letterLayout = LetterLayout.QWERTY
        assertEquals("滬", controller.spaceModeBadgeText)
        controller.toggleMandarinMode()
        assertTrue(controller.isMandarinMode)
        assertEquals("普", controller.spaceModeBadgeText)
        assertEquals("普通話", controller.spaceModeFlashText)
        controller.toggleMandarinMode()
        assertFalse(controller.isMandarinMode)
        assertEquals("滬", controller.spaceModeBadgeText)
        assertEquals("上海閑話", controller.spaceModeFlashText)

        // 5. 上海話模式下詞典面板 overrideOutput 隔離宿主輸出與記憶庫
        out.text = ""
        controller.togglePanel(ToolbarPanel.DICTIONARY)
        out.text = "既有文字"
        assertEquals(ToolbarPanel.DICTIONARY, controller.activePanel)
        assertNotNull(session.overrideOutput)
        session.typeChars("nonhau")
        assertEquals("non hau", controller.dictionaryMarkedText)
        assertEquals("既有文字", out.text)
        val nh = session.candidates.firstOrNull { it.traditionalText == "儂好" }
        assertNotNull(nh)
        session.select(nh!!)
        assertEquals("儂好", controller.dictionaryQuery)
        assertEquals("", controller.dictionaryMarkedText)
        assertEquals("既有文字", out.text)

        controller.togglePanel(ToolbarPanel.DICTIONARY)
        assertNull(controller.activePanel)
        assertNull(session.overrideOutput)
    }

    @Test
    fun userMemoryPersistsCoinedWordsToDiskAcrossShanghaineseAndMandarin() {
        val store = InMemoryKeyValueStore()
        val storageDir = Files.createTempDirectory("navi-persist-verify").toFile()
        val sharedMemory = UserMemoryStore(store = store, explicitStorageDirectory = storageDir)
        assertNotNull(sharedMemory.storageFile)

        val engine = makeEngine(options = EngineOptions(isMandarinMode = false), memory = sharedMemory)
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)

        // 1. 上海話分段組詞上屏（白相 + 地鐵 -> 白相地鐵）並落盤
        session.typeChars("baqshiandithiq")
        val baqSian = session.candidates.firstOrNull { it.traditionalText == "白相" && it.matchedInput.length == 8 }
        assertNotNull(baqSian)
        session.select(baqSian!!)
        val diThiq = session.candidates.firstOrNull { it.traditionalText == "地鐵" }
        assertNotNull(diThiq)
        session.select(diThiq!!)
        assertEquals("白相地鐵", out.text)

        // 2. 普通話雙軌分段組詞上屏（藍 + 棉 -> 藍棉）並落盤
        engine.options = EngineOptions(isMandarinMode = true)
        session.typeChars("lanmian")
        val lan = session.candidates.firstOrNull { it.traditionalText == "藍" && it.matchedInput.length == 3 }
        assertNotNull(lan)
        session.select(lan!!)
        val mian = session.candidates.firstOrNull { it.traditionalText == "棉" }
        assertNotNull(mian)
        session.select(mian!!)

        session.flushMemory()
        assertTrue(sharedMemory.hasPersistedFile)
        assertTrue(store.getInt(NaviSettingsKey.userMemoryCounter, 0) > 0)

        // 3. 新建獨立實例從同一磁碟目錄重載，確認滬語與普通話自組詞皆已完整寫入檔案並可被查出
        val reloaded = UserMemoryStore(store = store, explicitStorageDirectory = storageDir)
        val entries = reloaded.allLearnedEntries(limit = 50)
        assertTrue(entries.any { it.text == "白相地鐵" && !it.inputKey.startsWith("md:") })
        assertTrue(entries.any { it.text == "藍棉" && it.inputKey == "md:lanmian" })
    }

    @Test
    fun englishExpandedLexiconMixedPrefixCompletionAndT9Collisions() {
        val wuEngine = makeEngine(EngineOptions(allowsMandarinPinyin = true, isMandarinMode = false))
        val mdEngine = makeEngine(EngineOptions(isMandarinMode = true, showWuReadingInMandarin = true))

        // 1. 擴展詞庫常見現代縮略詞與專有名詞（雙模皆可識別且大小寫規範）
        val expectedExact = mapOf(
            "adhd" to "ADHD",
            "sns" to "SNS",
            "mbti" to "MBTI",
            "chatgpt" to "ChatGPT",
            "javascript" to "JavaScript",
            "airpods" to "AirPods",
            "macbook" to "MacBook"
        )
        for ((input, expected) in expectedExact) {
            val wuHits = wuEngine.candidates(input, limit = 16).filter { it.kind == CandidateKind.English }.map { it.text }
            val mdHits = mdEngine.candidates(input, limit = 16).filter { it.kind == CandidateKind.English }.map { it.text }
            assertTrue(wuHits.contains(expected), "Wu exact English missing $expected for $input, got $wuHits")
            assertTrue(mdHits.contains(expected), "Mandarin exact English missing $expected for $input, got $mdHits")
        }

        // 2. 混輸英文前綴補全（包含較長英文前綴與高頻縮寫）
        val prefixCases = mapOf(
            "javas" to "JavaScript",
            "bluet" to "Bluetooth",
            "airp" to "AirPods",
            "macb" to "MacBook",
            "chatg" to "ChatGPT",
            "typesc" to "TypeScript",
            "adh" to "ADHD",
            "faq" to "FAQ",
            "ui" to "UI",
            "app" to "app"
        )
        for ((input, expected) in prefixCases) {
            val wuTexts = wuEngine.candidates(input, limit = 16).map { it.text }
            val mdTexts = mdEngine.candidates(input, limit = 16).map { it.text }
            assertTrue(wuTexts.contains(expected), "Wu mixed prefix missing $expected for $input, got $wuTexts")
            assertTrue(mdTexts.contains(expected), "Mandarin mixed prefix missing $expected for $input, got $mdTexts")
        }

        // 3. T9 碰撞修復：即使已有完整多字吳語／普通話詞命中，仍應保留高頻英語詞
        val t9Cases = mapOf(
            "798466" to "python",
            "2343" to "ADHD",
            "6284" to "MBTI",
            "2428478" to "ChatGPT"
        )
        val t9Wu = makeEngine(EngineOptions(isMandarinMode = false, letterLayout = LetterLayout.T9))
        val t9Md = makeEngine(EngineOptions(isMandarinMode = true, letterLayout = LetterLayout.T9))
        for ((digits, expected) in t9Cases) {
            val wuTexts = t9Wu.candidates(digits, limit = 12).map { it.text }
            val mdTexts = t9Md.candidates(digits, limit = 12).map { it.text }
            assertTrue(wuTexts.contains(expected), "T9 Wu missing $expected for $digits, got $wuTexts")
            assertTrue(mdTexts.contains(expected), "T9 Mandarin missing $expected for $digits, got $mdTexts")
        }
    }

    @Test
    fun abcPureEnglishModeSupportsCompletionConservativeSpaceContractionsAndNextWord() {
        val store = NaviSettingsStore.defaults
        val hadScript = store.hasKey(NaviSettingsKey.script)
        val prevScript = store.getString(NaviSettingsKey.script)
        try {
            if (hadScript) {
                store.setString(NaviSettingsKey.script, ScriptOutput.TRADITIONAL.rawValue)
            }
            val engine = makeEngine(EngineOptions(script = ScriptOutput.TRADITIONAL))
            val out = BufferTextOutput()
            val session = InputSession(engine = engine, output = out)
            val controller = KeyboardController(session = session)

            // 切至繁體 -> 簡體 -> English (ABC)
            controller.toggleScript()
            controller.toggleScript()
            assertTrue(controller.englishMode)
            assertEquals("ABC", controller.spaceModeBadgeText)

            // 1. 實時補全、選詞替換與下一詞預測
            "javas".forEach { controller.handle(KeyAction.CharacterKey(it.toString())) }
            assertTrue(controller.englishCandidates.any { it.text == "JavaScript" })
            val jsCandidate = controller.englishCandidates.first { it.text == "JavaScript" }
            controller.select(jsCandidate)
            assertEquals("JavaScript", out.text)

            // 選詞後點擊下一詞預測應自動補前置空格
            if (controller.englishCandidates.isNotEmpty()) {
                val next = controller.englishCandidates.first()
                controller.select(next)
                assertEquals("JavaScript ${next.text}", out.text)
            }

            // 2. 常見縮寫修正（im -> I'm、dont -> don't）與退格刷新
            out.text = ""
            controller.resetEnglishTypingState()
            "im".forEach { controller.handle(KeyAction.CharacterKey(it.toString())) }
            assertTrue(controller.englishCandidates.any { it.text == "I'm" }, "Got ${controller.englishCandidates.map { it.text }}")

            // 保守空格策略：按空白鍵直接保留字面 "im " 並觸發 next-word 預測，不強改
            assertFalse(controller.beginSpacePress(timeMs = 100L))
            controller.endSpacePress()
            assertEquals("im ", out.text)

            // dont -> don't + 相鄰換位／常見拼寫容錯 (iphnoe -> iPhone, recieve -> receive)
            out.text = ""
            controller.resetEnglishTypingState()
            "dont".forEach { controller.handle(KeyAction.CharacterKey(it.toString())) }
            assertTrue(controller.englishCandidates.any { it.text == "don't" }, "Got ${controller.englishCandidates.map { it.text }}")

            out.text = ""
            controller.resetEnglishTypingState()
            "iphnoe".forEach { controller.handle(KeyAction.CharacterKey(it.toString())) }
            assertTrue(controller.englishCandidates.any { it.text == "iPhone" }, "Got ${controller.englishCandidates.map { it.text }}")

            // 輸入非單字標點立即清空純英文補全欄
            controller.handle(KeyAction.CharacterKey("!"))
            assertTrue(controller.englishCandidates.isEmpty())
        } finally {
            if (hadScript && prevScript != null) {
                store.setString(NaviSettingsKey.script, prevScript)
            } else {
                store.remove(NaviSettingsKey.script)
            }
        }
    }

    @Test
    fun persistsMandarinModeWritesAndRestoresSetting() {
        val store = NaviSettingsStore.defaults
        val savedBefore = store.hasKey(NaviSettingsKey.mandarinMode)
        val prevVal = store.getBoolean(NaviSettingsKey.mandarinMode, false)
        try {
            store.setBoolean(NaviSettingsKey.mandarinMode, false)
            val controller = KeyboardController(session = InputSession(engine = makeEngine(), output = BufferTextOutput()))
            controller.persistsMandarinMode = true
            assertFalse(controller.isMandarinMode)

            controller.toggleMandarinMode()
            assertTrue(controller.isMandarinMode)
            assertTrue(store.getBoolean(NaviSettingsKey.mandarinMode, false))

            controller.applyStoredMandarinMode(false)
            assertFalse(controller.isMandarinMode)

            controller.applyStoredMandarinMode(true)
            assertTrue(controller.isMandarinMode)
        } finally {
            if (savedBefore) {
                store.setBoolean(NaviSettingsKey.mandarinMode, prevVal)
            } else {
                store.remove(NaviSettingsKey.mandarinMode)
            }
        }
    }
}
