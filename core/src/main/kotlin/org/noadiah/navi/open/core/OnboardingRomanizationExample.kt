package org.noadiah.navi.open.core

/**
 * 引導頁例句：以分尖團吳語學堂讀音為基準，顯示時套用現有口音及拼音方案轉寫。
 */
object OnboardingRomanizationExample {
    data class Token(
        val traditional: String,
        val simplified: String = traditional,
        val reading: String? = null
    ) {
        fun text(script: ScriptOutput): String =
            if (script == ScriptOutput.TRADITIONAL) traditional else simplified

        fun displayReading(
            scheme: RomanizationScheme,
            distinguishesTsiedoe: Boolean,
            accent: AccentOptions,
            affricateShorthand: Boolean = false,
            checkedToneCoda: CheckedToneCoda = CheckedToneCoda.FOLLOW_SCHEME
        ): String {
            val r = reading ?: return ""
            val original = r.split(" ").filter { it.isNotEmpty() }
            val displayed = Wugniu.displayReading(
                r,
                distinguishesTsiedoe = distinguishesTsiedoe,
                accent = accent,
                scheme = RomanizationScheme.WUGNIU,
                text = traditional
            ).split(" ").filter { it.isNotEmpty() }

            return original.zip(displayed).joinToString(" ") { (raw, base) ->
                val accepted = Wugniu.acceptableInputs(
                    raw,
                    distinguishesTsiedoe = distinguishesTsiedoe,
                    accent = accent,
                    scheme = RomanizationScheme.WUGNIU
                )
                var selected = base
                if (accent.mergesZhiJi) {
                    val merged = when {
                        selected.startsWith("zhi") -> "ji" + selected.substring(3)
                        selected.startsWith("zi") -> "ji" + selected.substring(2)
                        else -> null
                    }
                    if (merged != null && accepted.contains(merged)) {
                        selected = merged
                    }
                }
                if (accent.mergesUoeOe && selected.endsWith("uoe")) {
                    val merged = selected.dropLast(3) + "oe"
                    if (accepted.contains(merged)) {
                        selected = merged
                    }
                }
                val converted = when (scheme) {
                    RomanizationScheme.WUGNIU -> selected
                    RomanizationScheme.YAHWE -> Wugniu.toYahwe(selected)
                    RomanizationScheme.QIAN_NAIRONG -> Wugniu.toQian(selected)
                }
                val withCoda = Wugniu.applyCheckedToneCoda(converted, coda = checkedToneCoda, scheme = scheme)
                if (affricateShorthand && scheme != RomanizationScheme.QIAN_NAIRONG) {
                    Wugniu.applyAffricateShorthand(setOf(withCoda)).firstOrNull() ?: withCoda
                } else {
                    withCoda
                }
            }
        }
    }

    val paragraphs: List<List<Token>> = listOf(
        listOf(
            Token("箇𡍲", simplified = "箇𡍲", reading = "geq taeq"),
            Token("請", simplified = "请", reading = "tshin"),
            Token("先", reading = "sie"),
            Token("揀", simplified = "拣", reading = "ke"),
            Token("儂", simplified = "侬", reading = "non"),
            Token("歡喜", simplified = "欢喜", reading = "huoe shi"),
            Token("个", reading = "gheq"),
            Token("拼音", reading = "phin in"),
            Token("方案", reading = "faon oe"),
            Token("。")
        ),
        listOf(
            Token("心", reading = "sin"),
            Token("裏向", simplified = "里向", reading = "li shian"),
            Token("弗", reading = "veq"),
            Token("大", reading = "da"),
            Token("篤定", simplified = "笃定", reading = "toq din"),
            Token("？"),
            Token("儘管", simplified = "尽管", reading = "zin kuoe"),
            Token("試試", simplified = "试试", reading = "sy sy"),
            Token("看", reading = "khoe"),
            Token("，"),
            Token("阿拉", reading = "aq la"),
            Token("挨下來", simplified = "挨下来", reading = "a gho le"),
            Token("會得", simplified = "会得", reading = "we teq"),
            Token("教", reading = "kau"),
            Token("清爽", reading = "tshin saon"),
            Token("。")
        )
    )
}

/**
 * 合併例句中的標點與前一個詞，保留詞本身以維持漢字與拼音對齊。
 */
object OnboardingWordGrouping {
    data class Unit(
        val token: OnboardingRomanizationExample.Token,
        var punctuation: String
    )

    fun make(tokens: List<OnboardingRomanizationExample.Token>): List<Unit> {
        val result = mutableListOf<Unit>()
        for (token in tokens) {
            if (token.reading == null && result.isNotEmpty()) {
                result[result.size - 1].punctuation += token.traditional
            } else {
                result.add(Unit(token = token, punctuation = ""))
            }
        }
        return result
    }
}

/**
 * 將既有安裝引導與拼音介紹分開版本化，避免更新時重做安裝步驟。
 */
enum class OnboardingRoute {
    FULL,
    ROMANIZATION_UPDATE,
    MAIN;

    companion object {
        fun resolve(
            completedVersion: Int,
            legacyCompleted: Boolean,
            romanizationVersion: Int,
            forceFull: Boolean = false
        ): OnboardingRoute {
            if (forceFull) return FULL
            val completed = completedVersion >= NaviSettingsKey.currentOnboardingVersion || legacyCompleted
            if (!completed) return FULL
            return if (romanizationVersion >= NaviSettingsKey.currentRomanizationIntroVersion) {
                MAIN
            } else {
                ROMANIZATION_UPDATE
            }
        }
    }
}

object OnboardingPreferences {
    private val accentKeys = listOf(
        NaviSettingsKey.accentIeI,
        NaviSettingsKey.accentAehAh,
        NaviSettingsKey.accentAonAn,
        NaviSettingsKey.accentIuhIoh,
        NaviSettingsKey.accentIaqIq,
        NaviSettingsKey.accentAhEh,
        NaviSettingsKey.accentZhiJi,
        NaviSettingsKey.accentUoeOe,
        NaviSettingsKey.accentUeqOq,
        NaviSettingsKey.accentZaonLaon,
        NaviSettingsKey.accentZiaYa,
        NaviSettingsKey.accentSuzhouOeE,
        NaviSettingsKey.accentNingboOeE,
        NaviSettingsKey.accentLabialVW,
        NaviSettingsKey.accentAeE,
        NaviSettingsKey.accentYuY
    )

    fun hasPreviouslyUsedApp(store: KeyValueStore): Boolean {
        return store.getInt(NaviSettingsKey.onboardingCompletedVersion, 0) > 0 ||
            store.getBoolean(NaviSettingsKey.hasCompletedOnboarding, false) ||
            store.getBoolean("navi.keyboardHasAppeared", false) ||
            store.getInt(NaviSettingsKey.romanizationIntroCompletedVersion, 0) > 0 ||
            listOf(
                NaviSettingsKey.scheme,
                NaviSettingsKey.distinguishesTsiedoe,
                NaviSettingsKey.fuzzyMatching
            ).any { store.hasKey(it) } ||
            accentKeys.any { store.hasKey(it) }
    }

    /** 僅新用戶且完全未設定口音時初始化中派；舊用戶的隱式新派預設也不覆寫。 */
    fun prepare(store: KeyValueStore, hasPreviouslyUsedApp: Boolean) {
        if (!store.hasKey(NaviSettingsKey.distinguishesTsiedoe) &&
            store.hasKey(NaviSettingsKey.fuzzyMatching)
        ) {
            store.setBoolean(
                NaviSettingsKey.distinguishesTsiedoe,
                !store.getBoolean(NaviSettingsKey.fuzzyMatching, true)
            )
        }
        if (hasPreviouslyUsedApp || accentKeys.any { store.hasKey(it) }) return
        applyPreset(AccentPreset.MIDDLE_STYLE, store)
    }

    fun applyPreset(preset: AccentPreset, store: KeyValueStore): AccentOptions {
        val options = AccentOptions.load(store)
        if (preset == AccentPreset.CUSTOM) return options
        options.apply(preset)
        for ((key, value) in listOf(
            NaviSettingsKey.accentIeI to options.mergesIeI,
            NaviSettingsKey.accentAehAh to options.mergesAehAh,
            NaviSettingsKey.accentAonAn to options.mergesAonAn,
            NaviSettingsKey.accentIuhIoh to options.mergesIuhIoh,
            NaviSettingsKey.accentIaqIq to options.mergesIaqIq,
            NaviSettingsKey.accentAhEh to options.mergesAhEh,
            NaviSettingsKey.accentZhiJi to options.mergesZhiJi,
            NaviSettingsKey.accentUoeOe to options.mergesUoeOe,
            NaviSettingsKey.accentAeE to options.mergesAeE,
            NaviSettingsKey.accentYuY to options.mergesYuY
        )) {
            store.setBoolean(key, value)
        }
        return options
    }
}

/**
 * 保留學堂／協會的偏好；錢拼沒有噝音 -yu 對應拼音，故僅在畫面上強制開啟並鎖定「司書弗分」。
 */
object AccentOptionPresentation {
    fun canEditYuY(scheme: RomanizationScheme): Boolean =
        scheme != RomanizationScheme.QIAN_NAIRONG

    fun effectiveYuY(scheme: RomanizationScheme, stored: Boolean): Boolean =
        !canEditYuY(scheme) || stored

    fun effectiveOptions(options: AccentOptions, scheme: RomanizationScheme): AccentOptions =
        options.copy(mergesYuY = effectiveYuY(scheme, options.mergesYuY))
}

/**
 * 同一讀音的寫法按共用字靠攏；首項固定為詞庫預設，同分維持原先順序。
 * 注意：以 Unicode Code Point 集合計算交集，避免擴展漢字（如 `𡋤` U+212E4 與 `𡍲` U+21372 共用 UTF-16 高代理項 0xD844）誤判共用字！
 */
object OrthographyVariantOrdering {
    fun grouped(variants: List<NaviI18n.VariantPair>): List<NaviI18n.VariantPair> {
        val first = variants.firstOrNull() ?: return emptyList()
        val result = mutableListOf(first)
        val remaining = variants.drop(1).toMutableList()
        while (remaining.isNotEmpty()) {
            val previousCodePoints = result.last().display.codePoints().toArray().toSet()
            var best = 0
            var bestOverlap = -1
            for ((index, variant) in remaining.withIndex()) {
                val variantCodePoints = variant.display.codePoints().toArray().toSet()
                val overlap = previousCodePoints.intersect(variantCodePoints).size
                if (overlap > bestOverlap) {
                    best = index
                    bestOverlap = overlap
                }
            }
            result.add(remaining.removeAt(best))
        }
        return result
    }

    fun grouped(
        groups: List<FunctionWordGroup>,
        script: ScriptOutput
    ): Map<String, List<NaviI18n.VariantPair>> =
        groups.associate { it.id to grouped(NaviI18n.displayVariants(it, script)) }
}
