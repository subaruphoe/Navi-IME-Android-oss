package org.noadiah.navi.open.core

/**
 * 顏文字清單。保持資源檔原有順序，包括重複項、反斜線和 Unicode 組合字元，不去重。
 */
object KaomojiLibrary {
    private var cached: List<Candidate> = emptyList()

    val entries: List<String>
        get() = cached.map { it.text }

    val candidates: List<Candidate>
        get() = cached

    fun load(text: String) {
        cached = text
            .split('\n')
            .map { it.removeSuffix("\r") }
            .filter { it.isNotEmpty() }
            .mapIndexed { index, entry ->
                Candidate(text = entry, reading = "", matchedInput = "#$index")
            }
    }
}