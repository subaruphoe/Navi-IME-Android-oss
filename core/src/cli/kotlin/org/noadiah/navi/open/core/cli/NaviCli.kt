package org.noadiah.navi.open.core.cli

import org.noadiah.navi.open.core.CandidateKind
import org.noadiah.navi.open.core.EngineOptions
import org.noadiah.navi.open.core.NaviLexiconEngine
import org.noadiah.navi.open.core.ScriptOutput
import java.io.File
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val options = EngineOptions()
    val inputs = mutableListOf<String>()
    val alts = mutableMapOf<Int, Char>()
    var idx = 0
    while (idx < args.size) {
        when (val arg = args[idx]) {
            "--simp" -> options.script = ScriptOutput.SIMPLIFIED
            "--fuzzy" -> options.mergesTsiedoe = true
            "--no-mandarin" -> options.allowsMandarinPinyin = false
            "--conservative" -> options.enhancedTypoCorrection = false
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

    val t0 = System.currentTimeMillis()
    val engine = NaviLexiconEngine(dbFile, options)
    val loadMs = System.currentTimeMillis() - t0
    System.err.println("loaded in $loadMs ms, ${engine.syllabifier.syllables.size} syllables")

    fun show(input: String) {
        val startNs = System.nanoTime()
        val result = if (alts.isEmpty()) engine.lookup(input, 20) else engine.lookup(input, 20, alts)
        val ms = (System.nanoTime() - startNs) / 1_000_000.0
        println("▸ $input  [${engine.preeditDisplay(input)}]  ${"%.1f".format(ms)} ms")
        for ((i, c) in result.candidates.withIndex()) {
            val tag = when (c.kind) {
                is CandidateKind.Lexicon -> ""
                is CandidateKind.Mandarin -> " 〔普〕"
            }
            val rest = if (c.matchedInput == input) "" else "  (+${input.substring(c.matchedInput.length)})"
            val comment = c.comment?.let { "  — $it" } ?: ""
            println("  %2d. %s%s  %s%s%s".format(i + 1, c.text, tag, c.reading, rest, comment))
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
