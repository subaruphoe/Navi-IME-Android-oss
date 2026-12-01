package org.noadiah.navi.open.core.cli

import org.noadiah.navi.open.core.AccentOptions
import org.noadiah.navi.open.core.CandidateKind
import org.noadiah.navi.open.core.EngineOptions
import org.noadiah.navi.open.core.FunctionWordGroup
import org.noadiah.navi.open.core.KeyTouchSample
import org.noadiah.navi.open.core.LetterLayout
import org.noadiah.navi.open.core.NaviLexiconEngine
import org.noadiah.navi.open.core.OrthographyPreset
import org.noadiah.navi.open.core.RomanizationScheme
import org.noadiah.navi.open.core.ScriptOutput
import java.io.File
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val options = EngineOptions()
    val inputs = mutableListOf<String>()
    val alts = mutableMapOf<Int, Char>()
    var composingContext: String? = null
    var limit = 20
    var idx = 0
    while (idx < args.size) {
        when (val arg = args[idx]) {
            "--simp" -> options.script = ScriptOutput.SIMPLIFIED
            "--sharp" -> options.distinguishesTsiedoe = true
            "--fuzzy" -> options.mergesTsiedoe = true
            "--wugniu" -> options.scheme = RomanizationScheme.WUGNIU
            "--yahwe" -> options.scheme = RomanizationScheme.YAHWE
            "--qian" -> options.scheme = RomanizationScheme.QIAN_NAIRONG
            "--new" -> options.accent = AccentOptions.newStyle
            "--middle" -> options.accent = AccentOptions.middleStyle
            "--tone" -> options.toneKeyEnabled = true
            "--strict-tone" -> {
                options.toneKeyEnabled = true
                options.strictToneInput = true
            }
            "--t9" -> options.letterLayout = LetterLayout.T9
            "--dvorak" -> options.letterLayout = LetterLayout.DVORAK
            "--qwerty" -> options.letterLayout = LetterLayout.QWERTY
            "--mandarin" -> options.isMandarinMode = true
            "--wu-reading" -> options.showWuReadingInMandarin = true
            "--english" -> Unit
            "--no-mandarin" -> options.allowsMandarinPinyin = false
            "--conservative" -> options.enhancedTypoCorrection = false
            "--ctx" -> composingContext = args.getOrNull(++idx)
            "--limit" -> args.getOrNull(++idx)?.toIntOrNull()?.takeIf { it > 0 }?.let { limit = it }
            "--alt" -> {
                val spec = args.getOrNull(++idx) ?: ""
                val parts = spec.split(":")
                if (parts.size == 2 && parts[1].isNotEmpty()) {
                    parts[0].toIntOrNull()?.let { alts[it] = parts[1][0] }
                }
            }
            else -> inputs.add(arg)
        }
        idx++
    }

    val dbFile = listOf(
        File("app/src/main/assets/navi.sqlite"),
        File("../app/src/main/assets/navi.sqlite"),
        File("core/src/test/resources/navi.sqlite"),
        File("src/test/resources/navi.sqlite")
    ).firstOrNull { it.exists() }

    if (dbFile == null) {
        System.err.println("navi.sqlite not found")
        exitProcess(1)
    }

    val t9DbFile = listOf(
        File(dbFile.parentFile, "navi_t9.sqlite"),
        File("app/src/main/assets/navi_t9.sqlite"),
        File("../app/src/main/assets/navi_t9.sqlite"),
        File("core/src/test/resources/navi_t9.sqlite")
    ).firstOrNull { it.exists() }

    val fwGroups = FunctionWordGroup.load(dbFile)
    if (options.preferredVariants.isEmpty()) {
        options.preferredVariants = OrthographyPreset.COMMON.selections(fwGroups)
    }

    val t0 = System.currentTimeMillis()
    val engine = NaviLexiconEngine(
        databaseFile = dbFile,
        options = options,
        explicitT9DatabaseFile = t9DbFile
    )
    val loadMs = System.currentTimeMillis() - t0
    val modeDesc = if (engine.options.isMandarinMode) "普通話" else "上海話"
    System.err.println("loaded in $loadMs ms | 模式=$modeDesc | 方案=${engine.options.scheme.rawValue} | ${engine.syllabifier.syllables.size} syllables")

    fun show(rawInput: String) {
        val input = if (engine.options.toneKeyEnabled && rawInput.contains('^')) {
            rawInput.replace("^", "´")
        } else {
            rawInput
        }
        val touchSamples = if (alts.isEmpty()) {
            emptyMap()
        } else {
            alts.mapValues { (_, ch) -> KeyTouchSample(alt1 = ch, penalty1 = 1200) }
        }
        val startNs = System.nanoTime()
        val result = engine.lookupCandidatesTouchSamples(
            input = input,
            limit = limit,
            touchSamples = touchSamples,
            composingContext = composingContext
        )
        val ms = (System.nanoTime() - startNs) / 1_000_000.0
        val preedit = result.preedit ?: engine.preeditDisplay(input)
        val ctxLabel = composingContext?.let { " (ctx: $it)" } ?: ""
        println("▸ $input  [$preedit]$ctxLabel  ${"%.1f".format(ms)} ms")
        for ((i, c) in result.candidates.withIndex()) {
            val tag = when (c.kind) {
                is CandidateKind.Lexicon -> ""
                is CandidateKind.Mandarin -> " 〔普〕"
                is CandidateKind.English -> " 〔EN〕"
            }
            val rest = if (c.matchedInput == input) "" else "  (+${input.substring(c.matchedInput.length)})"
            val wuTag = c.wuReading?.takeIf { it.isNotEmpty() }?.let { "  〔滬 $it〕" } ?: ""
            val comment = c.comment?.let { "  — $it" } ?: ""
            println("  %2d. %s%s  %s%s%s%s".format(i + 1, c.text, tag, c.reading, wuTag, rest, comment))
        }
    }

    if (inputs.isEmpty()) {
        while (true) {
            val line = readlnOrNull() ?: break
            val s = line.trim()
            if (s.isNotEmpty()) show(s)
        }
    } else {
        inputs.forEach(::show)
    }
}
