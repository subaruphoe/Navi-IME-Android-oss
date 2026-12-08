package org.noadiah.navi.open.core

import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ASRConfusionRescorerTests {

    companion object {
        @JvmStatic
        @BeforeAll
        fun initDb() {
            NaviCoreTests.setUpDatabase()
        }

        private fun makeTestEngine(
            preset: OrthographyPreset = OrthographyPreset.COMMON,
            script: ScriptOutput = ScriptOutput.TRADITIONAL
        ): NaviLexiconEngine {
            val dbFile = NaviCoreTests.databaseFile
            val groups = FunctionWordGroup.load(dbFile)
            val opts = EngineOptions(
                preferredVariants = preset.selections(groups),
                script = script
            )
            val tmpDir = Files.createTempDirectory("navi-asr-test").toFile()
            return NaviLexiconEngine(
                databaseFile = dbFile,
                options = opts,
                memory = UserMemoryStore(InMemoryKeyValueStore(), explicitStorageDirectory = tmpDir),
                explicitT9DatabaseFile = NaviCoreTests.t9DatabaseFile
            )
        }
    }

    @Test
    fun glottalCodaDropPenaltyIsLowerThanCrossVowelCheckedConfusion() {
        val dropPen = ASRPhoneticConfusion.syllablePenalty("chi", "chiq")
        val closeCheckedPen = ASRPhoneticConfusion.syllablePenalty("faeq", "feq")
        val crossVowelCheckedPen = ASRPhoneticConfusion.syllablePenalty("koq", "keq")
        val distantCheckedPen = ASRPhoneticConfusion.syllablePenalty("paq", "poq")

        assertNotNull(dropPen)
        assertNotNull(closeCheckedPen)
        assertNotNull(crossVowelCheckedPen)
        assertNotNull(distantCheckedPen)
        assertTrue(dropPen!! < closeCheckedPen!!)
        assertTrue(closeCheckedPen < crossVowelCheckedPen!!)
        assertTrue(crossVowelCheckedPen < distantCheckedPen!!)
    }

    @Test
    fun rescuesVoicingAndGlottalDropCompoundsAndPreservesCleanContext() {
        val engine = makeTestEngine(OrthographyPreset.COMMON, ScriptOutput.TRADITIONAL)

        // 1. 清濁混淆成詞：八想 -> 白相，並附原字與異寫備選
        val r1 = engine.rescoreASR(
            listOf(
                ASRObservedUnit("侬", 0.96),
                ASRObservedUnit("去", 0.85),
                ASRObservedUnit("八", 0.90),
                ASRObservedUnit("想", 0.89),
                ASRObservedUnit("伐", 0.95)
            )
        )
        assertEquals("儂去白相伐", r1.text)
        val baqSianSeg = r1.segments.firstOrNull { it.text == "白相" }
        assertNotNull(baqSianSeg)
        assertTrue(baqSianSeg!!.autoCorrected)
        assertTrue(baqSianSeg.uncertain)
        assertTrue(baqSianSeg.alternatives.any { it.text == "八想" && it.source == "asr_raw" })
        assertTrue(baqSianSeg.alternatives.any { it.text == "薄相" && it.source == "wu_variant" })

        // 2. 促音脫落成詞：去饭 -> 喫飯
        val r2 = engine.rescoreASR(
            listOf(
                ASRObservedUnit("阿拉", 0.95),
                ASRObservedUnit("一道", 0.91),
                ASRObservedUnit("去", 0.74),
                ASRObservedUnit("饭", 0.93)
            )
        )
        assertEquals("阿拉一道喫飯", r2.text)

        // 3. 反事實局部邊際隔離：「伊会」保持不變，「上海盐话」糾正為「上海閒話」
        val r3 = engine.rescoreASR(
            listOf(
                ASRObservedUnit("伊", 0.95),
                ASRObservedUnit("会", 0.90),
                ASRObservedUnit("讲", 0.92),
                ASRObservedUnit("上海", 0.98),
                ASRObservedUnit("盐", 0.76),
                ASRObservedUnit("话", 0.94)
            )
        )
        assertEquals("伊會講上海閒話", r3.text)

        // 4. 通順原句零誤標藍線
        val r4 = engine.rescoreASR(
            listOf(
                ASRObservedUnit("今朝", 0.98),
                ASRObservedUnit("天气", 0.97),
                ASRObservedUnit("老", 0.95),
                ASRObservedUnit("好", 0.96)
            )
        )
        assertEquals("今朝天氣老好", r4.text)
        assertTrue(r4.segments.none { it.uncertain })
    }

    @Test
    fun alignsNegationSlotWithOrthographyPreset() {
        val commonEngine = makeTestEngine(OrthographyPreset.COMMON, ScriptOutput.TRADITIONAL)
        val dictEngine = makeTestEngine(OrthographyPreset.DICTIONARY, ScriptOutput.TRADITIONAL)

        val input = listOf(
            ASRObservedUnit("我", 0.99),
            ASRObservedUnit("法", 0.78),
            ASRObservedUnit("晓得", 0.94),
            ASRObservedUnit("客", 0.81),
            ASRObservedUnit("算", 0.90),
            ASRObservedUnit("伐", 0.92)
        )

        val resCommon = commonEngine.rescoreASR(input)
        val resDict = dictEngine.rescoreASR(input)

        assertTrue(resCommon.text.startsWith("我弗曉得"), "Got ${resCommon.text}")
        assertTrue(resDict.text.startsWith("我勿曉得"), "Got ${resDict.text}")
        val khaqSoeSeg = resDict.segments.firstOrNull { it.rawText == "客算" }
        assertNotNull(khaqSoeSeg)
        assertTrue(khaqSoeSeg!!.uncertain)
        assertTrue(khaqSoeSeg.text == "合算" || khaqSoeSeg.alternatives.firstOrNull()?.text == "合算")
    }

    @Test
    fun breaksBadBPEBoundariesAndRescuesKeqSoeWithoutSwallowingFinalParticle() {
        val engine = makeTestEngine(OrthographyPreset.DICTIONARY, ScriptOutput.TRADITIONAL)

        val units = listOf(
            ASRObservedUnit("我", 0.99),
            ASRObservedUnit("帮", 0.95),
            ASRObservedUnit("侬", 0.97),
            ASRObservedUnit("讲", 0.96),
            ASRObservedUnit("搿", 0.91),
            ASRObservedUnit("块", 0.95),
            ASRObservedUnit("地方", 0.98),
            ASRObservedUnit("是", 0.97),
            ASRObservedUnit("顶", 0.92),
            ASRObservedUnit("顶搿", 0.68, listOf(ASRCandidateToken("跌个", 0.14))),
            ASRObservedUnit("算个", 0.72, listOf(ASRCandidateToken("生个", 0.11))),
            ASRObservedUnit("。", 0.99)
        )

        val res = engine.rescoreASR(units)
        assertEquals("我幫儂講搿塊地方是頂頂合算个。", res.text)
        assertFalse(res.text.contains("迭個"))
        assertFalse(res.text.contains("生活"))
        assertFalse(res.text.contains("適合"))

        val keqSoeSeg = res.segments.firstOrNull { it.text == "合算" }
        assertNotNull(keqSoeSeg)
        assertTrue(keqSoeSeg!!.autoCorrected)
        assertTrue(keqSoeSeg.alternatives.any { it.text == "格算" })
        assertTrue(keqSoeSeg.alternatives.any { it.text == "佮算" })
    }

    @Test
    fun preservesLowConfidenceWuMorphemesAndSurfacesLaonShian() {
        val dictEngine = makeTestEngine(OrthographyPreset.DICTIONARY, ScriptOutput.TRADITIONAL)

        val units = listOf(
            ASRObservedUnit("因爲", 0.96),
            ASRObservedUnit("基本上", 0.84),
            ASRObservedUnit("講", 0.72, listOf(ASRCandidateToken("向", 0.16))),
            ASRObservedUnit("呢", 0.94),
            ASRObservedUnit("，", 0.99),
            ASRObservedUnit("伊拉", 0.95),
            ASRObservedUnit("屋裏向", 0.91),
            ASRObservedUnit("物事", 0.89),
            ASRObservedUnit("儕是", 0.38, listOf(ASRCandidateToken("只是", 0.31))),
            ASRObservedUnit("交給", 0.93),
            ASRObservedUnit("伊拉", 0.92),
            ASRObservedUnit("伊拉", 0.88),
            ASRObservedUnit("爺", 0.39, listOf(ASRCandidateToken("圍", 0.29))),
            ASRObservedUnit("管個", 0.52, listOf(ASRCandidateToken("觀个", 0.27))),
            ASRObservedUnit("。", 0.99)
        )

        val res = dictEngine.rescoreASR(units)
        assertFalse(res.text.contains("只是"))
        assertFalse(res.text.contains("圍觀"))
        assertTrue(res.text.contains("儕是"))
        assertTrue(res.text.contains("爺管"))

        val hasDirectLaonShian = res.text.contains("基本浪向")
        val hasBlueLineLaonShian = res.segments.any { seg ->
            seg.uncertain && seg.alternatives.any { it.text.contains("浪向") }
        }
        assertTrue(hasDirectLaonShian || hasBlueLineLaonShian)

        val transitiveUnits = listOf(
            ASRObservedUnit("我", 0.98),
            ASRObservedUnit("基本上", 0.91),
            ASRObservedUnit("講", 0.88),
            ASRObservedUnit("上海", 0.97),
            ASRObservedUnit("閒話", 0.94)
        )
        val resTransitive = dictEngine.rescoreASR(transitiveUnits)
        assertEquals("我基本上講上海閒話", resTransitive.text)
    }

    @Test
    fun bufferTextOutputReplaceTrailingTextRewritesSpanInPlace() {
        val buffer = BufferTextOutput(text = "哈囉，儂去白相伐")
        assertTrue(buffer.replaceTrailingText("白相伐", "薄相伐"))
        assertEquals("哈囉，儂去薄相伐", buffer.text)
        assertTrue(buffer.replaceTrailingText("薄相伐", "白相伐"))
        assertEquals("哈囉，儂去白相伐", buffer.text)
        assertFalse(buffer.replaceTrailingText("不存在", "X"))
        assertEquals("哈囉，儂去白相伐", buffer.text)
    }

    @Test
    fun voiceModelRequiredAssetsSizeBoundsMatchRealArtifacts() {
        val actualSizes = mapOf(
            "runtime/ort.webgpu.min.mjs" to 70_742L,
            "runtime/ort-wasm-simd-threaded.asyncify.mjs" to 53_457L,
            "runtime/ort-wasm-simd-threaded.asyncify.wasm" to 28_747_738L,
            "runtime/transformers.min.js" to 587_917L,
            "models/qwen3-asr-0.6b-webgpu/processor_config.json" to 487L,
            "models/qwen3-asr-0.6b-webgpu/tokenizer_config.json" to 998L,
            "models/qwen3-asr-0.6b-webgpu/tokenizer.json" to 11_429_653L,
            "models/qwen3-asr-0.6b-webgpu/embed.onnx" to 97_239_424L,
            "models/qwen3-asr-0.6b-webgpu/audio.onnx" to 210_584_567L,
            "models/qwen3-asr-0.6b-webgpu/lm/model.onnx" to 276_541L,
            "models/qwen3-asr-0.6b-webgpu/lm/model.onnx.data" to 361_562_112L
        )
        assertEquals(actualSizes.size, VoiceModelManager.requiredAssets.size)
        for (spec in VoiceModelManager.requiredAssets) {
            val real = actualSizes[spec.relativePath] ?: 0L
            assertTrue(real >= spec.minExpectedBytes, "minExpectedBytes too high for ${spec.relativePath}")
            assertTrue(spec.mirrorURLs.isNotEmpty())
        }
    }

    @Test
    fun voiceAudioProcessorDecodesNormalizesAndWritesWav() {
        val sampleCount = 16_000
        val quietSamples = ShortArray(sampleCount) { i ->
            val t = i.toDouble() / 16000.0
            val wave = sin(2.0 * PI * 240.0 * t) * 0.65 + sin(2.0 * PI * 1100.0 * t) * 0.35
            (wave * 600.0).roundToInt().toShort()
        }

        val b64Chunk = VoiceAudioProcessor.encodeNormalizedInt16Base64(quietSamples.copyOfRange(0, 683))
        val decoded = VoiceAudioProcessor.decodeInt16ChunkAndMeter(b64Chunk)
        assertNotNull(decoded)
        assertEquals(683, decoded!!.first.size)
        assertTrue(decoded.second.level > 0.25f)

        val norm = VoiceAudioProcessor.normalizeGain(quietSamples)
        assertTrue(norm.appliedGain > 15.0f)
        val boostedPeak = norm.samples16k.maxOfOrNull { abs(it.toInt()) } ?: 0
        assertTrue(boostedPeak in 16_000..32_767)

        val streamNorm = VoiceAudioProcessor.StreamingGainNormalizer()
        val chunkOut = streamNorm.processChunk(quietSamples.copyOfRange(0, 1600))
        val streamPeak = chunkOut.maxOfOrNull { abs(it.toInt()) } ?: 0
        assertTrue(streamPeak in 8_000..32_767)
    }

    @Test
    fun cancelAllPendingPressesDropsDeferredCharacterSpaceAndFlickCrossKeys() {
        val engine = makeTestEngine(OrthographyPreset.COMMON, ScriptOutput.TRADITIONAL)
        val out = BufferTextOutput()
        val session = InputSession(engine = engine, output = out)
        val controller = KeyboardController(session = session)

        // 1. 延遲字母鍵取消後不再觸發組字或上屏
        val charTok = controller.pressBegan(KeyAction.CharacterKey("n"))
        assertTrue(controller.hasPendingPress(charTok))
        controller.cancelAllPendingPresses()
        assertFalse(controller.hasPendingPress(charTok))
        controller.pressEnded(charTok, KeyAction.CharacterKey("n"))
        assertFalse(session.isComposing)
        assertEquals("", out.text)

        // 2. 九鍵數字鍵取消後不留殘餘組字
        val t9Tok = controller.pressBegan(KeyAction.T9Key("6", "MNO"))
        assertTrue(controller.hasPendingPress(t9Tok))
        controller.cancelAllPendingPresses()
        controller.pressEnded(t9Tok, KeyAction.T9Key("6", "MNO"))
        assertFalse(session.isComposing)
        assertEquals("", out.text)

        // 3. 空白鍵長按取消後不補發空格
        controller.beginSpacePress()
        controller.cancelAllPendingPresses()
        controller.endSpacePress()
        assertEquals("", out.text)

        // 4. 九鍵四向十字標點鍵取消後不輸出標點
        val crossSpec = FlickCrossSpec(
            center = "，",
            left = "，",
            up = "。",
            right = "？",
            down = "！",
            centerLabel = "，。?!"
        )
        controller.beginFlickCrossKeyPress(
            spec = crossSpec,
            primaryAction = KeyAction.CharacterKey("，"),
            row = 3,
            col = 1,
            visualMinX = 60.0,
            visualWidth = 60.0
        )
        controller.showFlickCrossGuide()
        assertNotNull(controller.t9FlickPopup)
        controller.cancelAllPendingPresses()
        assertNull(controller.t9FlickPopup)
        controller.endFlickCrossKeyPress()
        assertEquals("", out.text)
    }
}
