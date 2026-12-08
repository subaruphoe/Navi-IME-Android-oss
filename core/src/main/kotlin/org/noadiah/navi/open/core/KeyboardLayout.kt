package org.noadiah.navi.open.core

import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 字母鍵位排列。 */
enum class LetterLayout(val rawValue: String) {
    QWERTY("qwerty"),
    DVORAK("dvorak"),
    T9("t9");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            QWERTY -> "QWERTY"
            DVORAK -> "Dvorak"
            T9 -> "九鍵"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    companion object {
        fun fromRawValue(value: String?): LetterLayout =
            entries.firstOrNull { it.rawValue == value } ?: QWERTY
    }
}

enum class KeyboardMode {
    LETTERS,
    NUMBERS,
    SYMBOLS
}

enum class ShiftState {
    OFF,
    ONCE,
    LOCKED
}

enum class FlickDirection {
    CENTER,
    LEFT,
    UP,
    RIGHT,
    DOWN
}

/** 九鍵／日語風格三向／四向十字滑動（Flick）與長按十字氣泡配置（如九鍵標點鍵 `，。?!` 與字母鍵 `ABC`–`WXYZ`）。 */
data class FlickCrossSpec(
    val center: String?,
    val left: String,
    val up: String,
    val right: String,
    val down: String?,
    val centerLabel: String,
    val displaysUppercase: Boolean = false
) {
    fun symbol(forDirection: FlickDirection): String? = when (forDirection) {
        FlickDirection.CENTER -> center
        FlickDirection.LEFT -> left
        FlickDirection.UP -> up
        FlickDirection.RIGHT -> right
        FlickDirection.DOWN -> down
    }

    fun displaySymbol(forDirection: FlickDirection): String? {
        val sym = symbol(forDirection) ?: return null
        return if (displaysUppercase) sym.uppercase() else sym
    }

    companion object {
        fun t9Letters(letters: String): FlickCrossSpec? {
            val chars = letters.lowercase().map { it.toString() }
            if (chars.size < 3) return null
            return FlickCrossSpec(
                center = null,
                left = chars[0],
                up = chars[1],
                right = chars[2],
                down = if (chars.size >= 4) chars[3] else null,
                centerLabel = letters.uppercase(),
                displaysUppercase = true
            )
        }
    }
}

/** 鍵帽立體與材質造型（不改變外層觸控幾何尺寸）。 */
enum class KeyCapStyle {
    /** 系統原生平面鍵帽（Material You / System） */
    FLAT,
    /** 古卷雙欄線羊皮紙鍵帽＋朱砂雙線框印章確認鍵（塔納赫古卷） */
    MANUSCRIPT_SEAL,
    /** 3D 厚底積木鍵帽（小綠鳥） */
    TACTILE_3D,
    /** 溫潤釉面微高光鍵帽（越窯青瓷、白玉蘭） */
    GLAZED,
    /** 光明節 Na Nach 幾何光環燭光鍵帽（漸變細邊＋燭台琥珀金確認鍵） */
    HANUKKAH_GLOW,
    /** 復古打字機金屬包圈圓鍵（老上海打字機） */
    TYPEWRITER_RING
}

/**
 * 鍵盤佈局形態：依裝置類型（手機 vs 平板／摺疊展開大屏）與實際容器寬度動態決定。
 * - 手機各方向以及小浮動視窗（`< 600dp`）一律維持 `COMPACT`（10 鍵緊湊佈局，避免手機橫屏高度爆滿）；
 * - 平板豎屏（`600..<980dp`）為 `PAD_PORTRAIT`（11.5 單位 11 鍵全寬佈局）；
 * - 平板橫屏／大屏（`>= 980dp`）為 `PAD_LANDSCAPE`（11.5 單位 11 鍵全寬佈局）。
 */
enum class KeyboardLayoutClass(val rawValue: String) {
    COMPACT("compact"),
    PAD_PORTRAIT("padPortrait"),
    PAD_LANDSCAPE("padLandscape");

    val isPadFull: Boolean get() = this != COMPACT
    val gridUnits: Double get() = if (isPadFull) 11.5 else 10.0

    val candidatePanelColumns: Int
        get() = when (this) {
            COMPACT -> 5
            PAD_PORTRAIT -> 8
            PAD_LANDSCAPE -> 10
        }

    val candidatePanelRowHeight: Double
        get() = when (this) {
            COMPACT -> 48.0
            PAD_PORTRAIT -> 52.0
            PAD_LANDSCAPE -> 56.0
        }

    val secondaryMenuPreferredSlotWidth: Double
        get() = when (this) {
            COMPACT -> 44.0
            PAD_PORTRAIT -> 52.0
            PAD_LANDSCAPE -> 58.0
        }

    val secondaryMenuSlotHeight: Double
        get() = when (this) {
            COMPACT -> 42.0
            PAD_PORTRAIT -> 46.0
            PAD_LANDSCAPE -> 50.0
        }
}

sealed class KeyAction {
    data class CharacterKey(val char: String) : KeyAction()
    data class T9Key(val digit: String, val letters: String) : KeyAction()
    data object T9Separator : KeyAction()
    data object T9SeparatorOrKaomoji : KeyAction()
    data object T9SelectSyllable : KeyAction()
    data object T9EnglishMode : KeyAction()
    data object ExitEnglishMode : KeyAction()
    data object EmojiKeyboard : KeyAction()
    data object TallReturnBottom : KeyAction()
    data object Shift : KeyAction()
    data object Kaomoji : KeyAction()
    data object Delete : KeyAction()
    data object Space : KeyAction()
    data object ReturnKey : KeyAction()
    data object NextKeyboard : KeyAction()
    data object DismissKeyboard : KeyAction()
    data class Mode(val mode: KeyboardMode) : KeyAction()
    data object Spacer : KeyAction()
}

sealed class KeyWidth {
    data class Units(val value: Double) : KeyWidth()
    data object Square : KeyWidth()
    data object Flexible : KeyWidth()
}

data class KeySpec(
    val action: KeyAction,
    val width: KeyWidth = KeyWidth.Units(1.0),
    val id: String = action.toString(),
    /** 長按二級選單的選項（首項為按鍵本身的符號）；空表示無長按選單。 */
    val variants: List<String> = emptyList(),
    /** 平板全寬鍵盤向下輕掃（Flick Down）輸出的快捷符號／數字。 */
    val flickDown: String? = null,
    /** 自訂鍵帽顯示文字（如九鍵標點鍵顯示 `"，。?!"`、符號模式鍵顯示 `"#@$"`）。 */
    val labelOverride: String? = null,
    /** 三向／四向十字滑動（Flick）與長按十字選單配置（用於原生九鍵標點鍵 `，。?!` 與字母鍵 `ABC`–`WXYZ`）。 */
    val flickCross: FlickCrossSpec? = null,
    /** 是否縱向跨越兩行（如原生九鍵右側縱向跨第 3、4 行的「確認」回車鍵）。 */
    val spansTwoRows: Boolean = false,
    /** 是否採用恆定對稱觸發區（不吞併鄰接留白，亦不參與字母鍵動態糾錯與滑指改鍵，如 Dvorak 首行 `p` 左側獨立逗號鍵）。 */
    val constantHitArea: Boolean = false
) {
    companion object {
        fun chars(string: String): List<KeySpec> =
            string.map { KeySpec(KeyAction.CharacterKey(it.toString())) }

        fun charsWithFlicks(string: String, flicks: List<String>): List<KeySpec> =
            string.mapIndexed { index, ch ->
                val flick = flicks.getOrNull(index)
                KeySpec(KeyAction.CharacterKey(ch.toString()), flickDown = flick)
            }

        fun punct(vararg variants: String): KeySpec =
            KeySpec(KeyAction.CharacterKey(variants[0]), variants = variants.toList())
    }
}

/** 中文標點及其長按變體（首項為按鍵本身）。 */
object PunctuationVariants {
    val openQuote: List<String> = listOf("「", "『", "“", "‘", "\"")
    val closeQuote: List<String> = listOf("」", "』", "”", "’", "\"")
    val currency: List<String> = listOf("£", "¢", "¥", "$", "₽", "€", "﷼", "₩", "฿", "\u20C1")
}

data class KeyboardLayout(val rows: List<List<KeySpec>>) {
    companion object {
        fun make(
            mode: KeyboardMode,
            showsNextKeyboardKey: Boolean,
            letters: LetterLayout = LetterLayout.QWERTY,
            isEnglish: Boolean = false,
            showsToneKey: Boolean = false,
            isMandarinReverseLookup: Boolean = false,
            isInlineDictionarySearch: Boolean = false,
            currencySymbol: String = "¥",
            layoutClass: KeyboardLayoutClass = KeyboardLayoutClass.COMPACT
        ): KeyboardLayout {
            if (layoutClass.isPadFull) {
                return makePadFullLayout(
                    mode = mode,
                    showsNextKeyboardKey = showsNextKeyboardKey,
                    letters = if (letters == LetterLayout.T9) LetterLayout.QWERTY else letters,
                    isEnglish = isEnglish,
                    showsToneKey = showsToneKey,
                    currencySymbol = currencySymbol
                )
            }

            if (mode == KeyboardMode.LETTERS && letters == LetterLayout.T9 && !isEnglish) {
                return makeCompactT9Layout(
                    showsNextKeyboardKey = showsNextKeyboardKey,
                    showsToneKey = showsToneKey
                )
            }

            val bottom = mutableListOf<KeySpec>(
                KeySpec(
                    KeyAction.Mode(if (mode == KeyboardMode.LETTERS) KeyboardMode.NUMBERS else KeyboardMode.LETTERS),
                    width = KeyWidth.Square,
                    id = "bottom.mode"
                )
            )
            if (showsNextKeyboardKey) {
                bottom.add(KeySpec(KeyAction.NextKeyboard, width = KeyWidth.Square))
            }
            if (letters == LetterLayout.T9 && isEnglish && mode == KeyboardMode.LETTERS) {
                bottom.add(KeySpec(KeyAction.ExitEnglishMode, width = KeyWidth.Square, id = "bottom.exitEnglish"))
            }
            bottom.add(KeySpec(KeyAction.EmojiKeyboard, width = KeyWidth.Square, id = "bottom.emoji"))
            bottom.add(KeySpec(KeyAction.Space, width = KeyWidth.Flexible))
            if (showsToneKey && mode == KeyboardMode.LETTERS && !isEnglish) {
                bottom.add(KeySpec(KeyAction.CharacterKey("´"), width = KeyWidth.Units(1.0), id = "bottom.tone"))
            }
            bottom.add(KeySpec(KeyAction.ReturnKey, width = KeyWidth.Units(2.30)))

            return when {
                mode == KeyboardMode.LETTERS && letters == LetterLayout.DVORAK -> {
                    // 26 鍵錯落 Dvorak 佈局（10.30 單位網格，三行字母鍵完全等寬）：
                    // Row 1: 左留白 0.80u + 獨立逗號鍵 (1.0u) + p y f g c r l (7) + Delete (1.30u)
                    // Row 2: a o e u i d h t n s (10) + 右留白 0.30u
                    // Row 3: Shift (1.30u) + q j k x b m w v z (9)
                    val dvorakComma = if (isEnglish) {
                        KeySpec(KeyAction.CharacterKey(","), id = "dvorak.r1.comma", constantHitArea = true)
                    } else {
                        KeySpec(
                            KeyAction.CharacterKey("，"),
                            id = "dvorak.r1.comma",
                            variants = listOf("，", ","),
                            constantHitArea = true
                        )
                    }
                    KeyboardLayout(
                        rows = listOf(
                            listOf(KeySpec(KeyAction.Spacer, width = KeyWidth.Units(0.80), id = "dvorak.r1.left"), dvorakComma) +
                                KeySpec.chars("pyfgcrl") +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.30))),
                            KeySpec.chars("aoeuidhtns") +
                                listOf(KeySpec(KeyAction.Spacer, width = KeyWidth.Units(0.30), id = "dvorak.r2.right")),
                            listOf(KeySpec(KeyAction.Shift, width = KeyWidth.Units(1.30))) +
                                KeySpec.chars("qjkxbmwvz"),
                            bottom
                        )
                    )
                }
                mode == KeyboardMode.LETTERS -> {
                    KeyboardLayout(
                        rows = listOf(
                            KeySpec.chars("qwertyuiop"),
                            KeySpec.chars("asdfghjkl"),
                            listOf(KeySpec(KeyAction.Shift, width = KeyWidth.Units(1.30))) +
                                KeySpec.chars("zxcvbnm") +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.30))),
                            bottom
                        )
                    )
                }
                mode == KeyboardMode.NUMBERS -> {
                    KeyboardLayout(
                        rows = listOf(
                            KeySpec.chars("1234567890"),
                            KeySpec.chars("-/") +
                                listOf(
                                    KeySpec.punct("：", ":"),
                                    KeySpec.punct("；", ";"),
                                    KeySpec.punct("（", "("),
                                    KeySpec.punct("）", ")"),
                                    KeySpec(
                                        KeyAction.CharacterKey(currencySymbol),
                                        id = "currency",
                                        variants = (listOf(currencySymbol) + PunctuationVariants.currency).distinct()
                                    )
                                ) +
                                KeySpec.chars("@") +
                                listOf(
                                    KeySpec(KeyAction.CharacterKey("「"), variants = PunctuationVariants.openQuote),
                                    KeySpec(KeyAction.CharacterKey("」"), variants = PunctuationVariants.closeQuote)
                                ),
                            listOf(KeySpec(KeyAction.Mode(KeyboardMode.SYMBOLS), width = KeyWidth.Units(1.30))) +
                                listOf(
                                    KeySpec.punct("。", "."),
                                    KeySpec.punct("，", ","),
                                    KeySpec(KeyAction.CharacterKey("、")),
                                    KeySpec.punct("？", "?"),
                                    KeySpec.punct("！", "!"),
                                    KeySpec(KeyAction.CharacterKey("."))
                                ) +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.30))),
                            bottom
                        )
                    )
                }
                else -> {
                    KeyboardLayout(
                        rows = listOf(
                            listOf(KeySpec.punct("【", "〖", "["), KeySpec.punct("】", "〗", "]")) +
                                KeySpec.chars("{}#%^*+="),
                            KeySpec.chars("_") +
                                listOf(KeySpec.punct("—", "——")) +
                                KeySpec.chars("\\|~") +
                                listOf(KeySpec.punct("《", "〈", "<"), KeySpec.punct("》", "〉", ">")) +
                                KeySpec.chars("€&·"),
                            listOf(KeySpec(KeyAction.Mode(KeyboardMode.NUMBERS), width = KeyWidth.Units(1.30))) +
                                listOf(
                                    KeySpec.punct("…", "……"),
                                    KeySpec.punct("，", ","),
                                    KeySpec(KeyAction.Kaomoji),
                                    KeySpec.punct("？", "?"),
                                    KeySpec.punct("！", "!"),
                                    KeySpec(KeyAction.CharacterKey("’"))
                                ) +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.30))),
                            bottom
                        )
                    )
                }
            }
        }

        /**
         * 5 等寬欄 × 4 列緊湊九鍵（九宮格）佈局（對齊 iOS 原生九鍵幾何）：
         * - 全部 5 欄嚴格等寬（`10.00` 單位網格下每欄 `2.00u`）；
         * - 第 4 列中央「選定」空白鍵精確橫跨第 3、4 兩欄加中間縫隙（`4.00u`），右側「確認」鍵縱向跨越第 3、4 兩列高。
         */
        private fun makeCompactT9Layout(
            showsNextKeyboardKey: Boolean,
            showsToneKey: Boolean
        ): KeyboardLayout {
            val col = 2.00
            val doubleCol = 4.00

            val row0 = listOf(
                KeySpec(KeyAction.Mode(KeyboardMode.NUMBERS), width = KeyWidth.Units(col), id = "t9.mode.num", labelOverride = "123"),
                KeySpec(
                    KeyAction.CharacterKey("，"),
                    width = KeyWidth.Units(col),
                    id = "t9.1.punct",
                    labelOverride = "，。?!",
                    flickCross = FlickCrossSpec(
                        center = "，",
                        left = "，",
                        up = "。",
                        right = "？",
                        down = "！",
                        centerLabel = "，。?!"
                    )
                ),
                KeySpec(
                    KeyAction.T9Key(digit = "2", letters = "ABC"),
                    width = KeyWidth.Units(col),
                    id = "t9.2",
                    flickCross = FlickCrossSpec.t9Letters("ABC")
                ),
                KeySpec(
                    KeyAction.T9Key(digit = "3", letters = "DEF"),
                    width = KeyWidth.Units(col),
                    id = "t9.3",
                    flickCross = FlickCrossSpec.t9Letters("DEF")
                ),
                KeySpec(KeyAction.Delete, width = KeyWidth.Units(col), id = "t9.delete")
            )

            val row1 = listOf(
                KeySpec(KeyAction.Mode(KeyboardMode.SYMBOLS), width = KeyWidth.Units(col), id = "t9.mode.sym", labelOverride = "#@$"),
                KeySpec(
                    KeyAction.T9Key(digit = "4", letters = "GHI"),
                    width = KeyWidth.Units(col),
                    id = "t9.4",
                    flickCross = FlickCrossSpec.t9Letters("GHI")
                ),
                KeySpec(
                    KeyAction.T9Key(digit = "5", letters = "JKL"),
                    width = KeyWidth.Units(col),
                    id = "t9.5",
                    flickCross = FlickCrossSpec.t9Letters("JKL")
                ),
                KeySpec(
                    KeyAction.T9Key(digit = "6", letters = "MNO"),
                    width = KeyWidth.Units(col),
                    id = "t9.6",
                    flickCross = FlickCrossSpec.t9Letters("MNO")
                ),
                KeySpec(KeyAction.T9SeparatorOrKaomoji, width = KeyWidth.Units(col), id = "t9.separator")
            )

            val row2 = listOf(
                KeySpec(KeyAction.T9EnglishMode, width = KeyWidth.Units(col), id = "t9.abc"),
                KeySpec(
                    KeyAction.T9Key(digit = "7", letters = "PQRS"),
                    width = KeyWidth.Units(col),
                    id = "t9.7",
                    flickCross = FlickCrossSpec.t9Letters("PQRS")
                ),
                KeySpec(
                    KeyAction.T9Key(digit = "8", letters = "TUV"),
                    width = KeyWidth.Units(col),
                    id = "t9.8",
                    flickCross = FlickCrossSpec.t9Letters("TUV")
                ),
                KeySpec(
                    KeyAction.T9Key(digit = "9", letters = "WXYZ"),
                    width = KeyWidth.Units(col),
                    id = "t9.9",
                    flickCross = FlickCrossSpec.t9Letters("WXYZ")
                ),
                KeySpec(KeyAction.ReturnKey, width = KeyWidth.Units(col), id = "t9.return", spansTwoRows = true)
            )

            val bottomLeading = if (showsNextKeyboardKey) {
                KeySpec(KeyAction.NextKeyboard, width = KeyWidth.Units(col), id = "t9.globe")
            } else {
                KeySpec(KeyAction.EmojiKeyboard, width = KeyWidth.Units(col), id = "t9.emoji")
            }

            val row3 = mutableListOf(
                bottomLeading,
                KeySpec(KeyAction.T9SelectSyllable, width = KeyWidth.Units(col), id = "t9.selectSyllable")
            )
            if (showsToneKey) {
                row3.add(KeySpec(KeyAction.Space, width = KeyWidth.Units(2.60), id = "t9.space"))
                row3.add(KeySpec(KeyAction.CharacterKey("´"), width = KeyWidth.Units(1.40), id = "t9.tone"))
            } else {
                row3.add(KeySpec(KeyAction.Space, width = KeyWidth.Units(doubleCol), id = "t9.space"))
            }
            row3.add(KeySpec(KeyAction.TallReturnBottom, width = KeyWidth.Units(col), id = "t9.return.bottom"))

            return KeyboardLayout(rows = listOf(row0, row1, row2, row3))
        }

        /** 平板 11 鍵全寬佈局（11.50 單位網格，含首行 Delete、第二行 Return、雙 Shift、獨立逗句號、收起鍵盤鍵與 Flick-Down 快捷符號）。 */
        private fun makePadFullLayout(
            mode: KeyboardMode,
            showsNextKeyboardKey: Boolean,
            letters: LetterLayout,
            isEnglish: Boolean,
            showsToneKey: Boolean,
            currencySymbol: String
        ): KeyboardLayout {
            val nextMode = if (mode == KeyboardMode.LETTERS) KeyboardMode.NUMBERS else KeyboardMode.LETTERS
            val bottom = mutableListOf<KeySpec>(
                KeySpec(KeyAction.Mode(nextMode), width = KeyWidth.Units(1.25), id = "pad.mode.left")
            )
            if (showsNextKeyboardKey) {
                bottom.add(KeySpec(KeyAction.NextKeyboard, width = KeyWidth.Units(1.15)))
            }
            bottom.add(KeySpec(KeyAction.Space, width = KeyWidth.Flexible))
            if (showsToneKey && mode == KeyboardMode.LETTERS && !isEnglish) {
                bottom.add(KeySpec(KeyAction.CharacterKey("´"), width = KeyWidth.Units(1.0), id = "pad.bottom.tone"))
            }
            bottom.add(KeySpec(KeyAction.Mode(nextMode), width = KeyWidth.Units(1.25), id = "pad.mode.right"))
            bottom.add(KeySpec(KeyAction.DismissKeyboard, width = KeyWidth.Units(1.25)))

            val commaKey = if (isEnglish) {
                KeySpec(KeyAction.CharacterKey(","), id = "pad.comma", flickDown = "!")
            } else {
                KeySpec(KeyAction.CharacterKey("，"), id = "pad.comma", variants = listOf("，", ",", "！", "!"), flickDown = "！")
            }
            val periodKey = if (isEnglish) {
                KeySpec(KeyAction.CharacterKey("."), id = "pad.period", flickDown = "?")
            } else {
                KeySpec(KeyAction.CharacterKey("。"), id = "pad.period", variants = listOf("。", ".", "？", "?"), flickDown = "？")
            }

            return when {
                mode == KeyboardMode.LETTERS && letters == LetterLayout.DVORAK -> {
                    val r1Flicks = listOf("1", "2", "3", "4", "5", "6", "7")
                    val r2Flicks = if (isEnglish) {
                        listOf("8", "9", "0", "@", "#", "$", "(", ")", ";", ":")
                    } else {
                        listOf("8", "9", "0", "@", "#", "¥", "（", "）", "；", "：")
                    }
                    val r3Flicks = if (isEnglish) {
                        listOf("\"", "'", "%", "-", "+", "=", "/", "&", "*")
                    } else {
                        listOf("「", "」", "%", "—", "～", "、", "/", "&", "*")
                    }
                    KeyboardLayout(
                        rows = listOf(
                            listOf(KeySpec(KeyAction.Spacer, width = KeyWidth.Units(1.00), id = "pad.dvorak.r1.left")) +
                                KeySpec.charsWithFlicks("pyfgcrl", r1Flicks) +
                                listOf(commaKey, periodKey, KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.50))),
                            KeySpec.charsWithFlicks("aoeuidhtns", r2Flicks) +
                                listOf(KeySpec(KeyAction.ReturnKey, width = KeyWidth.Units(1.50))),
                            listOf(KeySpec(KeyAction.Shift, width = KeyWidth.Units(1.25), id = "pad.shift.left")) +
                                KeySpec.charsWithFlicks("qjkxbmwvz", r3Flicks) +
                                listOf(KeySpec(KeyAction.Shift, width = KeyWidth.Units(1.25), id = "pad.shift.right")),
                            bottom
                        )
                    )
                }
                mode == KeyboardMode.LETTERS -> {
                    val r1Flicks = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
                    val r2Flicks = if (isEnglish) {
                        listOf("@", "#", "$", "&", "*", "(", ")", "\"", "'")
                    } else {
                        listOf("@", "#", "¥", "&", "*", "（", "）", "「", "」")
                    }
                    val r3Flicks = if (isEnglish) {
                        listOf("%", "-", "+", "=", "/", ";", ":")
                    } else {
                        listOf("%", "—", "～", "、", "/", "；", "：")
                    }
                    KeyboardLayout(
                        rows = listOf(
                            KeySpec.charsWithFlicks("qwertyuiop", r1Flicks) +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.50))),
                            listOf(KeySpec(KeyAction.Spacer, width = KeyWidth.Units(0.45), id = "pad.qwerty.r2.left")) +
                                KeySpec.charsWithFlicks("asdfghjkl", r2Flicks) +
                                listOf(KeySpec(KeyAction.ReturnKey, width = KeyWidth.Units(2.05))),
                            listOf(KeySpec(KeyAction.Shift, width = KeyWidth.Units(1.25), id = "pad.shift.left")) +
                                KeySpec.charsWithFlicks("zxcvbnm", r3Flicks) +
                                listOf(commaKey, periodKey, KeySpec(KeyAction.Shift, width = KeyWidth.Units(1.25), id = "pad.shift.right")),
                            bottom
                        )
                    )
                }
                mode == KeyboardMode.NUMBERS -> {
                    KeyboardLayout(
                        rows = listOf(
                            KeySpec.chars("1234567890") +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.50))),
                            listOf(KeySpec(KeyAction.Spacer, width = KeyWidth.Units(0.45), id = "pad.num.r2.left")) +
                                KeySpec.chars("-/") +
                                listOf(
                                    KeySpec.punct("：", ":"),
                                    KeySpec.punct("；", ";"),
                                    KeySpec.punct("（", "("),
                                    KeySpec.punct("）", ")"),
                                    KeySpec(
                                        KeyAction.CharacterKey(currencySymbol),
                                        id = "currency",
                                        variants = (listOf(currencySymbol) + PunctuationVariants.currency).distinct()
                                    )
                                ) +
                                KeySpec.chars("&@") +
                                listOf(KeySpec(KeyAction.ReturnKey, width = KeyWidth.Units(2.05))),
                            listOf(KeySpec(KeyAction.Mode(KeyboardMode.SYMBOLS), width = KeyWidth.Units(1.25), id = "pad.num.sym.left")) +
                                listOf(
                                    KeySpec.punct("。", "."),
                                    KeySpec.punct("，", ","),
                                    KeySpec(KeyAction.CharacterKey("、")),
                                    KeySpec.punct("？", "?"),
                                    KeySpec.punct("！", "!"),
                                    KeySpec(KeyAction.CharacterKey("「"), variants = PunctuationVariants.openQuote),
                                    KeySpec(KeyAction.CharacterKey("」"), variants = PunctuationVariants.closeQuote),
                                    KeySpec(KeyAction.CharacterKey(".")),
                                    KeySpec(KeyAction.Kaomoji)
                                ) +
                                listOf(KeySpec(KeyAction.Mode(KeyboardMode.SYMBOLS), width = KeyWidth.Units(1.25), id = "pad.num.sym.right")),
                            bottom
                        )
                    )
                }
                else -> {
                    KeyboardLayout(
                        rows = listOf(
                            listOf(KeySpec.punct("【", "〖", "["), KeySpec.punct("】", "〗", "]")) +
                                KeySpec.chars("{}#%^*+=") +
                                listOf(KeySpec(KeyAction.Delete, width = KeyWidth.Units(1.50))),
                            listOf(KeySpec(KeyAction.Spacer, width = KeyWidth.Units(0.45), id = "pad.sym.r2.left")) +
                                KeySpec.chars("_") +
                                listOf(KeySpec.punct("—", "——")) +
                                KeySpec.chars("\\|~") +
                                listOf(KeySpec.punct("《", "〈", "<"), KeySpec.punct("》", "〉", ">")) +
                                KeySpec.chars("€·") +
                                listOf(KeySpec(KeyAction.ReturnKey, width = KeyWidth.Units(2.05))),
                            listOf(KeySpec(KeyAction.Mode(KeyboardMode.NUMBERS), width = KeyWidth.Units(1.25), id = "pad.sym.num.left")) +
                                listOf(
                                    KeySpec.punct("…", "……"),
                                    KeySpec.punct("，", ","),
                                    KeySpec(KeyAction.CharacterKey("&")),
                                    KeySpec(KeyAction.Kaomoji),
                                    KeySpec.punct("？", "?"),
                                    KeySpec.punct("！", "!"),
                                    KeySpec(KeyAction.CharacterKey("’")),
                                    KeySpec(KeyAction.CharacterKey("\"")),
                                    KeySpec(KeyAction.CharacterKey("°"))
                                ) +
                                listOf(KeySpec(KeyAction.Mode(KeyboardMode.NUMBERS), width = KeyWidth.Units(1.25), id = "pad.sym.num.right")),
                            bottom
                        )
                    )
                }
            }
        }
    }
}

/**
 * 鍵盤尺寸基準參數（同一 `layoutClass` 下所有皮膚共用固定觸控幾何，保證零死區觸控與鄰鍵容錯一致）。
 */
data class NaviKeyboardDimensions(
    val skinID: KeyboardSkinID = KeyboardSkinID.SYSTEM,
    val capStyle: KeyCapStyle = KeyCapStyle.FLAT,
    val layoutClass: KeyboardLayoutClass = KeyboardLayoutClass.COMPACT,
    val keyHeight: Double = 45.0,
    val keySpacing: Double = 5.0,
    val rowSpacing: Double = 8.5,
    val horizontalPadding: Double = 3.5,
    val keyCornerRadius: Double = 8.5,
    val topBarHeight: Double = 46.0,
    val t9SyllableBarHeight: Double = 26.0,
    val bottomPadding: Double = 6.0,
    val dictionaryPopupHeight: Double = 148.0,
    val dictionaryReverseButtonHeight: Double = 34.0,
    val dictionaryPopupBottomPadding: Double = 6.0
) {
    val keysAreaHeight: Double get() = keyHeight * 4.0 + rowSpacing * 3.0
    val totalHeight: Double get() = topBarHeight + keysAreaHeight + 9.0 + bottomPadding

    fun dictionaryHeight(isReverseLookup: Boolean): Double =
        if (isReverseLookup) dictionaryPopupHeight else dictionaryPopupHeight + dictionaryReverseButtonHeight + 6.0

    fun height(
        showingDictionaryPopup: Boolean = false,
        isReverseLookup: Boolean = false,
        showingT9Syllables: Boolean = false
    ): Double = totalHeight +
        (if (showingT9Syllables) t9SyllableBarHeight + 2.0 else 0.0) +
        (if (showingDictionaryPopup) dictionaryHeight(isReverseLookup) + dictionaryPopupBottomPadding + 2.0 else 0.0)

    /**
     * 套用原生九鍵（5 等寬欄 × 4 列）緊湊幾何參數：
     * - 左右外邊距 `7.0dp`、欄間距 `6.0dp`、行間距 `6.5dp`、單行鍵高 `46.5dp`、圓角 `>= 10.0dp`；
     * - 鍵位區總高 `46.5 * 4 + 6.5 * 3 = 205.5dp` 與 26 鍵（`45 * 4 + 8.5 * 3 = 205.5dp`）完全相等，切換 `123`／`#@$`／`ABC` 時鍵盤高度零跳動。
     */
    fun applyingT9CompactMetrics(): NaviKeyboardDimensions {
        if (layoutClass != KeyboardLayoutClass.COMPACT) return this
        return copy(
            keyHeight = 46.5,
            rowSpacing = 6.5,
            keySpacing = 6.0,
            horizontalPadding = 7.0,
            keyCornerRadius = max(keyCornerRadius, 10.0)
        )
    }

    companion object {
        val standard = NaviKeyboardDimensions()

        fun resolveLayoutClass(isTablet: Boolean, containerWidthDp: Double): KeyboardLayoutClass {
            if (!isTablet || containerWidthDp < 600.0) return KeyboardLayoutClass.COMPACT
            return if (containerWidthDp >= 980.0) KeyboardLayoutClass.PAD_LANDSCAPE else KeyboardLayoutClass.PAD_PORTRAIT
        }

        fun forSkinAndLayout(
            skin: KeyboardSkinID,
            layoutClass: KeyboardLayoutClass = KeyboardLayoutClass.COMPACT
        ): NaviKeyboardDimensions {
            val baseCap = when (skin) {
                KeyboardSkinID.SYSTEM -> KeyCapStyle.FLAT
                KeyboardSkinID.TANAKH -> KeyCapStyle.MANUSCRIPT_SEAL
                KeyboardSkinID.HANUKKAH -> KeyCapStyle.HANUKKAH_GLOW
            }
            val baseRadius = when (skin) {
                KeyboardSkinID.SYSTEM -> 8.5
                KeyboardSkinID.TANAKH -> 9.0
                KeyboardSkinID.HANUKKAH -> 10.0
            }
            return when (layoutClass) {
                KeyboardLayoutClass.COMPACT -> NaviKeyboardDimensions(
                    skinID = skin,
                    capStyle = baseCap,
                    layoutClass = KeyboardLayoutClass.COMPACT,
                    keyCornerRadius = baseRadius,
                    bottomPadding = 6.0
                )
                KeyboardLayoutClass.PAD_PORTRAIT -> NaviKeyboardDimensions(
                    skinID = skin,
                    capStyle = baseCap,
                    layoutClass = KeyboardLayoutClass.PAD_PORTRAIT,
                    keyHeight = 54.0,
                    keySpacing = 7.0,
                    rowSpacing = 9.0,
                    horizontalPadding = 6.0,
                    keyCornerRadius = max(baseRadius + 1.0, 9.5),
                    topBarHeight = 50.0,
                    t9SyllableBarHeight = 28.0,
                    bottomPadding = 7.0,
                    dictionaryPopupHeight = 168.0,
                    dictionaryReverseButtonHeight = 38.0
                )
                KeyboardLayoutClass.PAD_LANDSCAPE -> NaviKeyboardDimensions(
                    skinID = skin,
                    capStyle = baseCap,
                    layoutClass = KeyboardLayoutClass.PAD_LANDSCAPE,
                    keyHeight = 64.0,
                    keySpacing = 9.0,
                    rowSpacing = 10.5,
                    horizontalPadding = 8.0,
                    keyCornerRadius = max(baseRadius + 2.0, 10.5),
                    topBarHeight = 54.0,
                    t9SyllableBarHeight = 30.0,
                    bottomPadding = 8.0,
                    dictionaryPopupHeight = 188.0,
                    dictionaryReverseButtonHeight = 42.0
                )
            }
        }
    }
}

/** 按鍵在水平方向的視覺範圍與觸發範圍。 */
data class KeyHitColumn(
    var visualMinX: Double,
    var visualWidth: Double,
    var hitMinX: Double,
    var hitMaxX: Double
) {
    val hitWidth: Double get() = max(0.0, hitMaxX - hitMinX)
    val leadingInset: Double get() = visualMinX - hitMinX
    val trailingInset: Double get() = hitMaxX - (visualMinX + visualWidth)
}

/**
 * 根據可用寬度計算每個按鍵的實際寬度與全行零死區（50/50 中線分配）觸發範圍。
 */
class KeyMetrics(
    totalWidth: Double,
    dimensions: NaviKeyboardDimensions = NaviKeyboardDimensions.standard
) {
    val spacing: Double = dimensions.keySpacing
    val keyHeight: Double = dimensions.keyHeight
    val available: Double = max(0.0, totalWidth - dimensions.horizontalPadding * 2.0)
    val isPadFull: Boolean = dimensions.layoutClass.isPadFull
    val gridUnits: Double = dimensions.layoutClass.gridUnits
    val unit: Double = max(0.0, (available + spacing) / gridUnits - spacing)

    fun widths(forRow: List<KeySpec>): List<Double> {
        val functionWidth = width(1.30)
        if (!isPadFull) {
            if (forRow.size == 8 && forRow[0].action is KeyAction.Mode && forRow.last().action == KeyAction.Delete) {
                val symbolWidth = max(0.0, (available - 2.0 * functionWidth - spacing * 9.0) / 6.0)
                return listOf(functionWidth) + List(6) { symbolWidth } + listOf(functionWidth)
            }
            if (forRow.size == 9 && forRow.first().action == KeyAction.Shift && forRow.last().action == KeyAction.Delete) {
                return listOf(functionWidth) + List(7) { unit } + listOf(functionWidth)
            }
            if (forRow.size == 10 && forRow.first().action == KeyAction.Shift && forRow.last().action != KeyAction.Delete) {
                val letterWidth = max(0.0, (available - functionWidth - spacing * 9.0) / 9.0)
                return listOf(functionWidth) + List(9) { letterWidth }
            }
            if (forRow.size == 10 && forRow.first().id == "dvorak.r1.left" && forRow.last().action == KeyAction.Delete) {
                val letterWidth = max(0.0, (available + spacing) / 10.30 - spacing)
                val leading = max(0.0, available - 8.0 * letterWidth - functionWidth - spacing * 9.0)
                return listOf(leading) + List(8) { letterWidth } + listOf(functionWidth)
            }
        }

        val hasSquare = forRow.any { it.width == KeyWidth.Square }
        val totalUnits = forRow.fold(0.0) { sum, key ->
            when (val w = key.width) {
                is KeyWidth.Units -> sum + w.value
                KeyWidth.Square, KeyWidth.Flexible -> sum
            }
        }
        val flexCount = forRow.count { it.width == KeyWidth.Flexible }
        if (!hasSquare && flexCount == 0 && totalUnits > gridUnits + 0.001) {
            val rowPitch = (available + spacing) / totalUnits
            return forRow.map { key ->
                when (val w = key.width) {
                    is KeyWidth.Units -> max(0.0, w.value * rowPitch - spacing)
                    KeyWidth.Square, KeyWidth.Flexible -> 0.0
                }
            }
        }
        val fixed = forRow.fold(0.0) { sum, key ->
            when (val w = key.width) {
                is KeyWidth.Units -> sum + width(w.value)
                KeyWidth.Square -> sum + keyHeight
                KeyWidth.Flexible -> sum
            }
        }
        val gaps = spacing * max(0, forRow.size - 1).toDouble()
        val remaining = available - fixed - gaps
        val flexWidth = if (flexCount > 0) max(unit, remaining / flexCount.toDouble()) else 0.0
        val scale = if (flexCount == 0 && fixed + gaps > available && fixed > 0.0) (available - gaps) / fixed else 1.0
        return forRow.map { key ->
            when (val w = key.width) {
                is KeyWidth.Units -> width(w.value) * scale
                KeyWidth.Square -> keyHeight * scale
                KeyWidth.Flexible -> flexWidth
            }
        }
    }

    private fun width(units: Double): Double =
        max(0.0, units * (unit + spacing) - spacing)

    /**
     * 將相鄰按鍵之間的整個分隔縫隙按中線 50/50 完整分配為按鍵觸發地盤，並將行首／行尾邊距納入邊緣按鍵，
     * 做到全行 0pt 死區，杜絕快速連打落入縫隙吞字。
     */
    fun hitColumns(
        forRow: List<KeySpec>,
        widths: List<Double>,
        totalWidth: Double,
        padding: Double
    ): List<KeyHitColumn> {
        val n = forRow.size
        if (n == 0) return emptyList()
        val rowWidth = widths.sum() + spacing * (n - 1).toDouble()
        var x = padding + max(0.0, (available - rowWidth) / 2.0)
        val visualX = ArrayList<Double>(n)

        if (!isPadFull && n == 9 && forRow.first().action == KeyAction.Shift && forRow.last().action == KeyAction.Delete) {
            val innerWidth = widths.subList(1, 8).sum() + spacing * 6.0
            visualX.add(padding)
            var middleX = padding + (available - innerWidth) / 2.0
            for (i in 1..7) {
                visualX.add(middleX)
                middleX += widths[i] + spacing
            }
            visualX.add(padding + available - widths[8])
        } else if (!isPadFull && n == 8 && forRow[0].action is KeyAction.Mode && forRow.last().action == KeyAction.Delete) {
            x = padding
            for ((index, w) in widths.withIndex()) {
                visualX.add(x)
                x += w + spacing + if (index == 0 || index == n - 2) spacing else 0.0
            }
        } else {
            for (w in widths) {
                visualX.add(x)
                x += w + spacing
            }
        }

        val columns = MutableList(n) { i ->
            KeyHitColumn(
                visualMinX = visualX[i],
                visualWidth = widths[i],
                hitMinX = visualX[i],
                hitMaxX = visualX[i] + widths[i]
            )
        }

        for (i in forRow.indices) {
            if (forRow[i].action == KeyAction.Spacer) continue
            if (i > 0 && forRow[i - 1].action != KeyAction.Spacer) {
                val prevVisualMax = visualX[i - 1] + widths[i - 1]
                columns[i].hitMinX = (prevVisualMax + visualX[i]) * 0.5
            } else if (forRow[i].constantHitArea) {
                val fixedMinX = max(0.0, visualX[i] - spacing * 0.5)
                columns[i].hitMinX = fixedMinX
                if (i > 0 && forRow[i - 1].action == KeyAction.Spacer) {
                    columns[i - 1].hitMinX = 0.0
                    columns[i - 1].hitMaxX = fixedMinX
                }
            } else {
                columns[i].hitMinX = 0.0
                if (i > 0) {
                    columns[i - 1].hitMinX = 0.0
                    columns[i - 1].hitMaxX = 0.0
                }
            }

            if (i + 1 < n && forRow[i + 1].action != KeyAction.Spacer) {
                val currVisualMax = visualX[i] + widths[i]
                columns[i].hitMaxX = (currVisualMax + visualX[i + 1]) * 0.5
            } else if (forRow[i].constantHitArea) {
                val fixedMaxX = min(totalWidth, visualX[i] + widths[i] + spacing * 0.5)
                columns[i].hitMaxX = fixedMaxX
                if (i + 1 < n && forRow[i + 1].action == KeyAction.Spacer) {
                    columns[i + 1].hitMinX = fixedMaxX
                    columns[i + 1].hitMaxX = totalWidth
                }
            } else {
                columns[i].hitMaxX = totalWidth
                if (i + 1 < n) {
                    columns[i + 1].hitMinX = totalWidth
                    columns[i + 1].hitMaxX = totalWidth
                }
            }
        }
        return columns
    }
}

data class KeyPoint(val x: Double, val y: Double)
data class KeySize(val width: Double, val height: Double)

/**
 * 雙層空間觸控解析器：
 * - Layer 1（無形動態寬容區）：在兩鍵交界窄過渡帶內，若本鍵無法延續當前音節前綴而緊鄰鍵能合法續接，直接吸附為緊鄰鍵；
 * - Layer 2（連續觸點取樣）：為鍵帽中～外圈觸點計算 Top-2 鄰鍵與對數似然距離罰分（`KeyTouchSample`）。
 */
class KeyAmbiguityResolver(
    val keys: List<LetterKey>,
    val pitch: KeySize,
    var threshold: Double = 0.24
) {
    data class LetterKey(
        val character: Char,
        val center: KeyPoint,
        val row: Int = 0,
        val col: Int = 0,
        val isEdgeOrCorner: Boolean = false
    )

    data class ResolvedKeyTouch(
        val character: Char,
        val row: Int,
        val col: Int,
        val touchSample: KeyTouchSample?
    )

    private val neighborIndices: List<List<Int>> = run {
        if (pitch.width <= 0.0 || pitch.height <= 0.0) {
            List(keys.size) { emptyList() }
        } else {
            keys.indices.map { i ->
                val pairs = ArrayList<Pair<Int, Double>>()
                for (j in keys.indices) {
                    if (i == j) continue
                    val dx = (keys[i].center.x - keys[j].center.x) / pitch.width
                    val dy = (keys[i].center.y - keys[j].center.y) / pitch.height
                    val d = sqrt(dx * dx + dy * dy)
                    if (d <= 1.48) pairs.add(j to d)
                }
                pairs.sortBy { it.second }
                pairs.take(6).map { it.first }
            }
        }
    }

    companion object {
        fun create(
            rows: List<List<KeySpec>>,
            columns: List<List<KeyHitColumn>>,
            keyHeight: Double,
            rowSpacing: Double,
            keySpacing: Double
        ): KeyAmbiguityResolver? {
            val keys = mutableListOf<LetterKey>()
            var unitWidth = 0.0
            for (r in rows.indices) {
                if (r >= columns.size) break
                val row = rows[r]
                val centerY = r.toDouble() * (keyHeight + rowSpacing) + keyHeight / 2.0
                val letterCols = row.indices.filter { idx ->
                    idx < columns[r].size &&
                        !row[idx].constantHitArea &&
                        (row[idx].action as? KeyAction.CharacterKey)?.let {
                            it.char.length == 1 && it.char[0].isLetter()
                        } == true
                }
                val firstCol = letterCols.firstOrNull()
                val lastCol = letterCols.lastOrNull()
                for (i in letterCols) {
                    val act = row[i].action as? KeyAction.CharacterKey ?: continue
                    val col = columns[r][i]
                    keys.add(
                        LetterKey(
                            character = act.char[0],
                            center = KeyPoint(col.visualMinX + col.visualWidth / 2.0, centerY),
                            row = r,
                            col = i,
                            isEdgeOrCorner = (i == firstCol || i == lastCol)
                        )
                    )
                    unitWidth = max(unitWidth, col.visualWidth)
                }
            }
            if (keys.isEmpty()) return null
            return KeyAmbiguityResolver(
                keys = keys,
                pitch = KeySize(width = unitWidth + keySpacing, height = keyHeight + rowSpacing)
            )
        }
    }

    fun center(of: Char): KeyPoint? =
        keys.firstOrNull { it.character == of }?.center

    private fun normDist(point: KeyPoint, k: LetterKey): Double {
        val dx = (point.x - k.center.x) / pitch.width
        val dy = (point.y - k.center.y) / pitch.height
        return sqrt(dx * dx + dy * dy)
    }

    fun alternative(forOwn: Char, at: KeyPoint): Char? {
        if (pitch.width <= 0.0 || pitch.height <= 0.0) return null
        val ownIdx = keys.indexOfFirst { it.character == forOwn }
        if (ownIdx < 0) return null
        val d1 = normDist(at, keys[ownIdx])
        var bestChar: Char? = null
        var bestDist = Double.MAX_VALUE
        val candidates = neighborIndices[ownIdx].ifEmpty { keys.indices.filter { it != ownIdx } }
        for (j in candidates) {
            val d = normDist(at, keys[j])
            if (d < bestDist) {
                bestDist = d
                bestChar = keys[j].character
            }
        }
        val c = bestChar ?: return null
        return if (bestDist - d1 < threshold) c else null
    }

    fun resolveTouch(
        forOwn: Char,
        row: Int = 0,
        col: Int = 0,
        at: KeyPoint,
        rawInput: String,
        enhanced: Boolean,
        engine: InputEngine
    ): ResolvedKeyTouch {
        if (pitch.width <= 0.0 || pitch.height <= 0.0) {
            return ResolvedKeyTouch(forOwn, row, col, null)
        }
        val ownIdx = keys.indexOfFirst { it.character == forOwn }
        if (ownIdx < 0) {
            return ResolvedKeyTouch(forOwn, row, col, null)
        }

        val ownKey = keys[ownIdx]
        val dOwn = normDist(at, ownKey)
        val scored = ArrayList<Pair<LetterKey, Double>>(6)
        for (j in neighborIndices[ownIdx]) {
            scored.add(keys[j] to normDist(at, keys[j]))
        }
        scored.sortBy { it.second }

        if (enhanced && rawInput.isNotEmpty() && scored.isNotEmpty()) {
            val (bestKey, bestDist) = scored[0]
            val gap = bestDist - dOwn
            val snapLimit = if (bestKey.isEdgeOrCorner) 0.30 else 0.24
            val dirDot = (at.x - ownKey.center.x) * (bestKey.center.x - ownKey.center.x) +
                (at.y - ownKey.center.y) * (bestKey.center.y - ownKey.center.y)
            if (gap < snapLimit && bestDist < 0.78 && dirDot > 0.0) {
                val ownPlausible = engine.isPlausibleContinuation(rawInput, forOwn)
                if (!ownPlausible && engine.isPlausibleContinuation(rawInput, bestKey.character)) {
                    val secondAlt = scored.getOrNull(1)?.let { (k2, d2) ->
                        if (d2 - dOwn < 0.45) k2.character else null
                    }
                    val sample = KeyTouchSample(alt1 = forOwn, penalty1 = 950, alt2 = secondAlt, penalty2 = 2200)
                    return ResolvedKeyTouch(
                        character = bestKey.character,
                        row = bestKey.row,
                        col = bestKey.col,
                        touchSample = sample
                    )
                }
            }
        }

        var alt1: Char? = null
        var pen1: Short = 1200
        var alt2: Char? = null
        var pen2: Short = 2200
        if (scored.isNotEmpty()) {
            val (firstKey, firstDist) = scored[0]
            val gap1 = firstDist - dOwn
            if (gap1 < 0.56 && firstDist < 1.18) {
                alt1 = firstKey.character
                val rawPen = 1050 + (max(0.0, gap1) * 2800.0).toInt()
                pen1 = min(2750, max(1050, rawPen)).toShort()
            }
        }
        if (alt1 != null && scored.size >= 2) {
            val (secondKey, secondDist) = scored[1]
            val gap2 = secondDist - dOwn
            if (gap2 < 0.44 && secondDist < 1.18) {
                alt2 = secondKey.character
                val rawPen2 = 1350 + (max(0.0, gap2) * 3000.0).toInt()
                pen2 = min(2950, max(1350, rawPen2)).toShort()
            }
        }
        val sample = if (alt1 != null) KeyTouchSample(alt1, pen1, alt2, pen2) else null
        return ResolvedKeyTouch(forOwn, row, col, sample)
    }
}

typealias ResolvedKeyTouch = KeyAmbiguityResolver.ResolvedKeyTouch

/**
 * 鍵位網格預算幾何（對齊 iOS `KeyGridGeometry`）：
 * 支援 26 鍵、平板 11 鍵全寬與緊湊 5 等寬欄九鍵，並將第 4 行右側 `TallReturnBottom` 精準路由至第 3 行雙倍高 `ReturnKey`。
 */
class KeyGridGeometry(
    val totalWidth: Double,
    controller: KeyboardController,
    val dimensions: NaviKeyboardDimensions = NaviKeyboardDimensions.standard
) {
    data class HitTarget(
        val row: Int,
        val col: Int,
        val spec: KeySpec,
        val column: KeyHitColumn
    )

    val rows: List<List<KeySpec>> = controller.layout.rows
    val columns: List<List<KeyHitColumn>>
    val rowMaxYs: List<Double>
    val keysAreaHeight: Double = dimensions.keysAreaHeight
    val resolver: KeyAmbiguityResolver?

    init {
        val metrics = KeyMetrics(totalWidth = totalWidth, dimensions = dimensions)
        columns = rows.map { row ->
            val widths = metrics.widths(row)
            metrics.hitColumns(
                forRow = row,
                widths = widths,
                totalWidth = totalWidth,
                padding = dimensions.horizontalPadding
            )
        }
        rowMaxYs = rows.indices.map { r ->
            if (r == rows.size - 1) {
                Double.POSITIVE_INFINITY
            } else {
                r.toDouble() * (dimensions.keyHeight + dimensions.rowSpacing) + dimensions.keyHeight + dimensions.rowSpacing * 0.5
            }
        }
        resolver = if (controller.mode == KeyboardMode.LETTERS && !controller.usesT9Grid && controller.effectiveLetterLayout != LetterLayout.T9) {
            KeyAmbiguityResolver.create(
                rows = rows,
                columns = columns,
                keyHeight = dimensions.keyHeight,
                rowSpacing = dimensions.rowSpacing,
                keySpacing = dimensions.keySpacing
            )
        } else {
            null
        }
    }

    fun hitTarget(at: KeyPoint): HitTarget? {
        if (rows.isEmpty() || at.y < -14.0 || at.y > keysAreaHeight + 16.0) return null
        val rowIndex = rowMaxYs.indexOfFirst { at.y <= it }.let { if (it >= 0) it else max(0, rows.size - 1) }
        val row = rows[rowIndex]
        val rowCols = columns[rowIndex]
        val clampedX = min(max(0.0, at.x), max(0.0, totalWidth))
        for (c in row.indices) {
            if (row[c].action == KeyAction.Spacer) continue
            val col = rowCols[c]
            if (clampedX >= col.hitMinX && clampedX <= col.hitMaxX) {
                if (row[c].action == KeyAction.TallReturnBottom && rowIndex > 0) {
                    val retCol = rows[rowIndex - 1].indexOfFirst { it.spansTwoRows }
                    if (retCol >= 0) {
                        return HitTarget(
                            row = rowIndex - 1,
                            col = retCol,
                            spec = rows[rowIndex - 1][retCol],
                            column = columns[rowIndex - 1][retCol]
                        )
                    }
                }
                return HitTarget(row = rowIndex, col = c, spec = row[c], column = col)
            }
        }
        return null
    }

    fun visualTarget(at: KeyPoint): HitTarget? {
        if (rows.isEmpty()) return null
        val rowStride = dimensions.keyHeight + dimensions.rowSpacing
        val approxRow = (at.y / max(rowStride, 1.0)).toInt()
        if (approxRow !in rows.indices) return null
        val rowTop = approxRow.toDouble() * rowStride
        if (at.y < rowTop) return null
        val isInRowGap = at.y > rowTop + dimensions.keyHeight
        val row = rows[approxRow]
        val rowCols = columns[approxRow]
        for (c in row.indices) {
            if (row[c].action == KeyAction.Spacer) continue
            val col = rowCols[c]
            val insetX = min(2.5, col.visualWidth * 0.10)
            if (at.x >= col.visualMinX + insetX && at.x <= col.visualMinX + col.visualWidth - insetX) {
                if (row[c].spansTwoRows) {
                    return HitTarget(row = approxRow, col = c, spec = row[c], column = col)
                }
                if (isInRowGap) return null
                if (row[c].action == KeyAction.TallReturnBottom && approxRow > 0) {
                    val retCol = rows[approxRow - 1].indexOfFirst { it.spansTwoRows }
                    if (retCol >= 0) {
                        return HitTarget(
                            row = approxRow - 1,
                            col = retCol,
                            spec = rows[approxRow - 1][retCol],
                            column = columns[approxRow - 1][retCol]
                        )
                    }
                }
                return HitTarget(row = approxRow, col = c, spec = row[c], column = col)
            }
        }
        return null
    }
}

/** 長按二級選單的水平排列幾何。 */
data class SecondaryMenuLayout(
    val minX: Double,
    val slotWidth: Double,
    val slotHeight: Double,
    val count: Int
) {
    val width: Double get() = slotWidth * count.toDouble() + 2.0 * INSET
    val height: Double get() = slotHeight + 2.0 * INSET

    fun index(atX: Double): Int {
        val slot = floor((atX - minX - INSET) / slotWidth).toInt()
        return min(count - 1, max(0, slot))
    }

    companion object {
        const val INSET: Double = 6.0
        const val SLOT_HEIGHT: Double = 42.0
        const val PREFERRED_SLOT_WIDTH: Double = 44.0

        fun create(
            count: Int,
            keyCenterX: Double,
            keyboardWidth: Double,
            margin: Double,
            preferredSlotWidth: Double = PREFERRED_SLOT_WIDTH,
            slotHeight: Double = SLOT_HEIGHT
        ): SecondaryMenuLayout {
            val n = max(1, count)
            val available = max(1.0, keyboardWidth - 2.0 * margin - 2.0 * INSET)
            val sw = min(preferredSlotWidth, available / n.toDouble())
            val w = sw * n.toDouble() + 2.0 * INSET
            val x = keyCenterX - INSET - sw / 2.0
            val clampedMinX = min(max(x, margin), max(margin, keyboardWidth - margin - w))
            return SecondaryMenuLayout(minX = clampedMinX, slotWidth = sw, slotHeight = slotHeight, count = n)
        }
    }
}

/** 回車鍵語義類型。 */
enum class ReturnKeyKind {
    DEFAULT,
    GO,
    SEARCH,
    JOIN,
    NEXT,
    ROUTE,
    SEND,
    DONE,
    CONTINUE,
    EMERGENCY_CALL;

    val symbolName: String
        get() = when (this) {
            SEARCH -> "magnifyingglass"
            GO, NEXT, CONTINUE, JOIN, ROUTE -> "arrow.right"
            SEND -> "arrow.up"
            DONE -> "checkmark"
            EMERGENCY_CALL -> "phone.fill"
            DEFAULT -> "return.left"
        }

    val isProminent: Boolean
        get() = this != DEFAULT

    val titleKey: String
        get() = when (this) {
            SEARCH -> "搜尋"
            GO -> "前往"
            SEND -> "傳送"
            DONE -> "完成"
            NEXT -> "下一個"
            CONTINUE -> "繼續"
            JOIN -> "加入"
            ROUTE -> "路線"
            EMERGENCY_CALL -> "確認"
            DEFAULT -> "換行"
        }

    companion object
}

/** 按鍵回饋（觸覺／聲音）。 */
interface KeyFeedback {
    fun keyDown(action: KeyAction)
    fun keyRepeat(action: KeyAction) {
        keyDown(action)
    }
    fun candidateSelected() {
        keyDown(KeyAction.CharacterKey(""))
    }
    fun uiTap() {
        keyDown(KeyAction.Space)
    }
    fun cursorMoved() {}
    fun menuPop() {}
    fun selectionChanged() {}
    fun secondaryMenuOpened() {
        menuPop()
    }
    fun secondaryMenuSelectionChanged() {
        selectionChanged()
    }
}

class SilentKeyFeedback : KeyFeedback {
    override fun keyDown(action: KeyAction) {}
    override fun keyRepeat(action: KeyAction) {}
    override fun candidateSelected() {}
    override fun uiTap() {}
    override fun cursorMoved() {}
}

/** 震動回饋強度檔位與雙指極速連擊動態阻尼。 */
enum class HapticIntensity(val level: Int) {
    SOFT_IMPACT(0),
    LIGHT_IMPACT(1),
    RIGID_IMPACT(2),
    MEDIUM_IMPACT(3),
    HEAVY_IMPACT(4);

    companion object {
        fun from(sliderValue: Double): HapticIntensity = when {
            sliderValue < 0.15 -> SOFT_IMPACT
            sliderValue < 0.38 -> LIGHT_IMPACT
            sliderValue < 0.63 -> RIGID_IMPACT
            sliderValue < 0.88 -> MEDIUM_IMPACT
            else -> HEAVY_IMPACT
        }

        /** 計算雙指極速連擊時的瞬態阻尼係數（`< 85ms` 線性收斂至 `0.78`）。 */
        fun rapidFireDampingFactor(intervalSeconds: Double): Float {
            if (intervalSeconds < 0.0) return 1.0f
            if (intervalSeconds >= 0.085) return 1.0f
            if (intervalSeconds <= 0.045) return 0.78f
            val t = ((intervalSeconds - 0.045) / 0.040).toFloat()
            return 0.78f + 0.22f * t
        }
    }
}

enum class ToolbarPanel {
    CLIPBOARD,
    DICTIONARY,
    EMOJI
}

/** 九鍵標點鍵（`，。?!`）四向十字滑動／長按十字引導浮層狀態。 */
data class T9FlickPopupState(
    val spec: FlickCrossSpec,
    val row: Int,
    val col: Int,
    val visualMinX: Double,
    val visualWidth: Double,
    val mode: Mode
) {
    sealed class Mode {
        data object Cross : Mode()
        data class Directional(val direction: FlickDirection) : Mode()
    }
}

/** 長按候選詞彈出「刪脫」氣泡的錨點狀態（像素座標）。 */
data class CandidateDeleteMenuState(
    val candidate: Candidate,
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float
)

/** 詞典搜尋欄專用的記憶體 `TextOutput` 轉接器：讓吳語詞典搜尋走完整 `InputSession` 組字／選詞／T9／退格流程，同時徹底隔離宿主輸入框與個人記憶。 */
private class DictionarySearchTextOutput : TextOutput {
    var text: String = ""
        set(value) {
            if (field != value) {
                field = value
                onTextChange?.invoke(value)
            }
        }

    var markedText: String = ""
        @JvmName("assignMarkedText")
        set(value) {
            if (field != value) {
                field = value
                onMarkedTextChange?.invoke(value)
            }
        }

    var markedCursorOffset: Int? = null
    var onTextChange: ((String) -> Unit)? = null
    var onMarkedTextChange: ((String) -> Unit)? = null

    override val supportsMarkedText: Boolean get() = true

    override fun insert(text: String) {
        markedText = ""
        markedCursorOffset = null
        this.text += text
    }

    override fun deleteBackward() {
        if (markedText.isNotEmpty()) {
            markedText = ""
            markedCursorOffset = null
            return
        }
        if (text.isNotEmpty()) {
            val lastCp = text.codePointBefore(text.length)
            text = text.substring(0, text.length - Character.charCount(lastCp))
        }
    }

    override fun setMarkedText(text: String) {
        markedText = text
        markedCursorOffset = text.length
    }

    override fun setMarkedText(text: String, selectedUTF16Offset: Int?) {
        markedText = text
        val maxLen = text.length
        markedCursorOffset = min(max(selectedUTF16Offset ?: maxLen, 0), maxLen)
    }

    override fun unmarkText() {
        text += markedText
        markedText = ""
        markedCursorOffset = null
    }

    override val hasTextBeforeCursor: Boolean
        get() = markedText.isNotEmpty() || text.isNotEmpty()

    override fun canMoveCursor(offset: Int): Boolean =
        offset != 0 && (markedText.isNotEmpty() || text.isNotEmpty())
}

/** 詞典「普通話反查」模式下，依用戶實際選字粒度生成的單個注音積木塊（上標上海話讀音、下排漢字）。 */
data class ReverseLookupBlock(
    val id: String = UUID.randomUUID().toString(),
    var text: String,
    var traditionalText: String = text,
    var reading: String,
    val isComposingPreview: Boolean = false
)

/** 常用顏文字清單。 */
object KaomojiCatalog {
    val list: List<String> = listOf(
        "(⁎⁍̴̛ᴗ⁍̴̛⁎)", "(｡ì _ í｡)", "(´▽｀)", "(≧∇≦)", "(o^^o)",
        "^_^", "(^_−)−☆", "(⁎˃ᴗ˂⁎)", "(๑•̀ㅂ•́)و✧", "(｡•̀ᴗ-)✧",
        "(´･ω･`)", "( ´▽` )ﾉ", "(つД`)ノ", "(╥﹏╥)", "(>_<)",
        "(⊙_⊙)", "(°_°)", "(¬_¬)", "¯\\_(ツ)_/¯", "(╯°□°）╯︵ ┻━┻",
        "(づ｡◕‿‿◕｡)づ", "(っ˘ω˘ς )", "(=^･ω･^=)", "ʕ •ᴥ•ʔ", "(・ω・)ノ"
    )

    val candidates: List<Candidate> = list.map {
        Candidate(text = it, reading = "", matchedInput = "")
    }
}

/**
 * 鍵盤核心狀態控制器（對齊 iOS Build 24 `KeyboardViewModel.swift`），
 * 封裝 `InputSession` 並處理模式、大小寫、皮膚、佈局形態、二級選單、Flick-Down、詞典普通話反查與高速觸控序列。
 */
class KeyboardController(
    val session: InputSession,
    showsNextKeyboardKey: Boolean = false
) {
    private data class PendingPress(
        val token: Int,
        var action: KeyAction,
        var touchSample: KeyTouchSample?,
        val timeMs: Long
    )

    private data class PendingVariantTap(
        val action: KeyAction,
        val timeMs: Long
    )

    private data class PendingFlickCrossTap(
        val spec: FlickCrossSpec,
        val primaryAction: KeyAction,
        var direction: FlickDirection,
        val visualMinX: Double,
        val visualWidth: Double,
        val row: Int,
        val col: Int,
        val timeMs: Long
    )

    var mode: KeyboardMode = KeyboardMode.LETTERS
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var shift: ShiftState = ShiftState.OFF
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var isCandidatePanelExpanded: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value && candidateStripVisibleIDs != latestStripVisibleIDs) {
                    candidateStripVisibleIDs = latestStripVisibleIDs
                }
                session.candidateLimit = if (value) 300 else 120
                if (value && session.isComposing) {
                    session.expandCandidatesIfNeeded()
                }
                notifyStateChanged()
            }
        }

    var candidateStripVisibleIDs: List<String> = emptyList()
        private set
    private var latestStripVisibleIDs: List<String> = emptyList()

    fun updateCandidateStripVisibleIDs(ids: List<String>) {
        latestStripVisibleIDs = ids
        if (isCandidatePanelExpanded && candidateStripVisibleIDs != ids) {
            candidateStripVisibleIDs = ids
            notifyStateChanged()
        }
    }

    fun toggleCandidatePanel() {
        feedback.uiTap()
        isCandidatePanelExpanded = !isCandidatePanelExpanded
    }

    var showsKaomoji: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    val displayedCandidates: List<Candidate>
        get() = when {
            showsKaomoji -> KaomojiLibrary.candidates.ifEmpty { KaomojiCatalog.candidates }
            englishMode -> englishCandidates
            else -> session.candidates
        }

    var activePanel: ToolbarPanel? = null
        set(value) {
            if (field != value) {
                val wasDictionary = field == ToolbarPanel.DICTIONARY
                field = value
                if (wasDictionary) {
                    session.cancelDictionarySearch()
                    teardownDictionaryOverrideOutput()
                    committedReverseLookupBlocks = emptyList()
                    previewReverseLookupBlockIDs.clear()
                    dictionaryQuery = ""
                    dictionaryResults = emptyList()
                }
                notifyStateChanged()
            }
        }

    var dictionaryQuery: String = ""
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var dictionaryMarkedText: String = ""
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var dictionaryResults: List<LexiconEntry> = emptyList()
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    /** 是否處於「普通話（海派雙軌）」輸入模式（由工具列獨立切換，與詞典面板解耦）。 */
    var isMandarinMode: Boolean = false
        private set

    /** 是否將普通話／上海話模式持久化至設定存儲（僅系統鍵盤服務啟用，單元測試維持隔離）。 */
    var persistsMandarinMode: Boolean = false

    /** 向後相容別名。 */
    val isMandarinReverseLookup: Boolean
        get() = isMandarinMode

    var committedReverseLookupBlocks: List<ReverseLookupBlock> = emptyList()
        private set
    private val previewReverseLookupBlockIDs = mutableListOf<String>()
    private var dictionaryOutputAdapter: DictionarySearchTextOutput? = null

    val isInlineDictionarySearchActive: Boolean
        get() = activePanel == ToolbarPanel.DICTIONARY && !isMandarinMode

    /** 空白鍵右下角模式標示（英文 `"ABC"`、普通話 `"普"`、上海話 `"滬"`／`"沪"`）。 */
    val spaceModeBadgeText: String
        get() = when {
            englishMode -> "ABC"
            isMandarinMode -> "普"
            script == ScriptOutput.TRADITIONAL -> "滬"
            else -> "沪"
        }

    var spaceModeFlashText: String? = null
        private set
    var spaceModeFlashOpacity: Float = 0f
        private set
    var spaceModeFlashToken: Int = 0
        private set
    private var spaceModeFlashJob: Job? = null
    private val flashScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun dispatchToControllerUI(block: () -> Unit) {
        val exec = session.uiExecutor
        if (exec != null) {
            exec(block)
        } else {
            block()
        }
    }

    fun triggerSpaceModeFlash(text: String) {
        spaceModeFlashJob?.cancel()
        spaceModeFlashText = text
        spaceModeFlashOpacity = 1f
        spaceModeFlashToken += 1
        val token = spaceModeFlashToken
        notifyStateChanged()
        spaceModeFlashJob = flashScope.launch {
            delay(700L)
            dispatchToControllerUI {
                if (spaceModeFlashToken == token) {
                    spaceModeFlashOpacity = 0f
                    notifyStateChanged()
                }
            }
            delay(350L)
            dispatchToControllerUI {
                if (spaceModeFlashToken == token) {
                    spaceModeFlashText = null
                    notifyStateChanged()
                }
            }
        }
    }

    fun cancelSpaceModeFlash() {
        spaceModeFlashJob?.cancel()
        spaceModeFlashJob = null
        if (spaceModeFlashOpacity != 0f || spaceModeFlashText != null) {
            spaceModeFlashOpacity = 0f
            spaceModeFlashText = null
            spaceModeFlashToken += 1
            notifyStateChanged()
        }
    }

    var candidateDeleteMenu: CandidateDeleteMenuState? = null
        private set

    fun presentCandidateDeleteMenu(
        candidate: Candidate,
        leftPx: Float,
        topPx: Float,
        widthPx: Float,
        heightPx: Float
    ) {
        if (!candidate.isUserMemory) return
        feedback.secondaryMenuOpened()
        candidateDeleteMenu = CandidateDeleteMenuState(
            candidate = candidate,
            leftPx = leftPx,
            topPx = topPx,
            widthPx = widthPx,
            heightPx = heightPx
        )
        notifyStateChanged()
    }

    fun dismissCandidateDeleteMenu() {
        if (candidateDeleteMenu != null) {
            candidateDeleteMenu = null
            notifyStateChanged()
        }
    }

    fun confirmDeleteUserMemoryCandidate() {
        val menu = candidateDeleteMenu ?: return
        candidateDeleteMenu = null
        feedback.uiTap()
        session.deleteUserMemoryCandidate(menu.candidate)
        notifyStateChanged()
    }

    val displayedReverseLookupBlocks: List<ReverseLookupBlock>
        get() {
            if (!isMandarinMode) return emptyList()
            val composingSegs = session.selectedSegments
            if (composingSegs.isEmpty()) {
                previewReverseLookupBlockIDs.clear()
                return committedReverseLookupBlocks
            }
            while (previewReverseLookupBlockIDs.size > composingSegs.size) {
                previewReverseLookupBlockIDs.removeAt(previewReverseLookupBlockIDs.lastIndex)
            }
            while (previewReverseLookupBlockIDs.size < composingSegs.size) {
                previewReverseLookupBlockIDs.add(UUID.randomUUID().toString())
            }
            val previews = composingSegs.mapIndexed { idx, seg ->
                val annotation = session.engine.wuReadingAnnotation(seg.traditionalText)
                ReverseLookupBlock(
                    id = previewReverseLookupBlockIDs[idx],
                    text = seg.text,
                    traditionalText = seg.traditionalText,
                    reading = annotation,
                    isComposingPreview = true
                )
            }
            return committedReverseLookupBlocks + previews
        }

    var showsNextKeyboardKey: Boolean = showsNextKeyboardKey
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    /** 鍵盤打字候選的輸出字形（由鍵盤頂欄「繁／简」控制，與 App 介面語言脫鉤）。 */
    var script: ScriptOutput = ScriptOutput.TRADITIONAL
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    /** 鍵盤自身 UI 文案的介面字形（跟隨「設定 → App → 介面字形」與系統語言，不受鍵盤「繁／简」切換影響）。 */
    var uiScript: ScriptOutput = NaviI18n.loadAppScript()
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    /** EN 英文模式（相容別名 `englishMode` / `isEnglish`）。 */
    var englishMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (!value) {
                    resetEnglishTypingState()
                }
                notifyStateChanged()
            }
        }

    var isEnglish: Boolean
        get() = englishMode
        set(value) {
            englishMode = value
        }

    /** 純英文（`ABC`）模式下的即時單詞補全／大小寫縮寫修正與空白後下詞預測列表。 */
    var englishCandidates: List<Candidate> = emptyList()
        private set
    private var englishTypingBuffer: String = ""
    private var lastEnglishWord: String = ""
    private var englishNextWordNeedsLeadingSpace: Boolean = false

    var currencySymbol: String = "¥"
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var showsPreeditInBar: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var showsKeyCallouts: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var skin: KeyboardSkinID = KeyboardSkinPreferences.activeSkin()
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var layoutClass: KeyboardLayoutClass = KeyboardLayoutClass.COMPACT
        set(value) {
            if (field != value) {
                val oldPadFull = field.isPadFull
                field = value
                showsSecondaryMenu = false
                candidateDeleteMenu = null
                if (value.isPadFull != oldPadFull) {
                    syncEngineTypoPreferences()
                }
                notifyStateChanged()
            }
        }

    var letterLayout: LetterLayout = LetterLayout.QWERTY
        set(value) {
            if (field != value) {
                field = value
                t9FlickPopup = null
                pendingFlickCrossTap = null
                syncEngineTypoPreferences()
                notifyStateChanged()
            }
        }

    /** 當前實際渲染與送往引擎的字母佈局：平板全寬佈局下若用戶偏好為九鍵，自動切回 26 鍵 QWERTY，同時保留存儲偏好供小窗／手機恢復。 */
    val effectiveLetterLayout: LetterLayout
        get() = if (layoutClass.isPadFull && letterLayout == LetterLayout.T9) LetterLayout.QWERTY else letterLayout

    /** 當前是否渲染緊湊九鍵（九宮格）鍵位網格（上海話／普通話與詞典速查下皆保持九鍵；僅平板全寬、英文與非字母面板切換）。 */
    val usesT9Grid: Boolean
        get() = mode == KeyboardMode.LETTERS &&
            effectiveLetterLayout == LetterLayout.T9 &&
            !englishMode &&
            activePanel != ToolbarPanel.CLIPBOARD &&
            activePanel != ToolbarPanel.EMOJI

    /** 九鍵組字時是否於候選列正上方顯示橫向「選讀音列」（含普通話模式與詞典速查）。 */
    val showsT9SyllableBar: Boolean
        get() = usesT9Grid &&
            session.isComposing &&
            !showsKaomoji

    var showWuReadingInMandarin: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncEngineTypoPreferences()
                notifyStateChanged()
            }
        }

    var enhancedTypoCorrection: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                syncEngineTypoPreferences()
                notifyStateChanged()
            }
        }

    /** 當前佈局下實際生效的增強糾錯狀態（實際呈現九鍵模式下固定為 `false`，保留用戶為 26 鍵存儲的設定值）。 */
    val effectiveEnhancedTypoCorrection: Boolean
        get() = enhancedTypoCorrection && effectiveLetterLayout != LetterLayout.T9

    var toneKeyEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncEngineTypoPreferences()
                notifyStateChanged()
            }
        }

    var strictToneInput: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                syncEngineTypoPreferences()
                notifyStateChanged()
            }
        }

    val showsToneKey: Boolean
        get() = toneKeyEnabled && mode == KeyboardMode.LETTERS && !englishMode && !isMandarinMode

    var returnKeyKind: ReturnKeyKind = ReturnKeyKind.DEFAULT
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var longPressReturnForcesNewline: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyStateChanged()
            }
        }

    var isForcingNewlineReturn: Boolean = false
        private set

    /** 計算當前鍵盤狀態對應的精確容器高度（九鍵選讀音欄於組字時獨立顯示於候選欄上方）。 */
    fun preferredHeight(
        baseDimensions: NaviKeyboardDimensions = NaviKeyboardDimensions.forSkinAndLayout(skin, layoutClass)
    ): Double {
        val activeDims = if (usesT9Grid) baseDimensions.applyingT9CompactMetrics() else baseDimensions
        return activeDims.height(
            showingDictionaryPopup = activePanel == ToolbarPanel.DICTIONARY,
            isReverseLookup = isMandarinMode,
            showingT9Syllables = showsT9SyllableBar
        )
    }

    var t9FlickPopup: T9FlickPopupState? = null
        private set

    var isTrackpadMode: Boolean = false
        private set

    // 長按二級選單狀態
    var showsSecondaryMenu: Boolean = false
        private set
    var secondaryMenuIndex: Int = 0
        private set
    var secondaryMenuOptions: List<String> = emptyList()
        private set
    var secondaryMenuLayout: SecondaryMenuLayout? = null
        private set
    var secondaryMenuRow: Int = 0
        private set

    val clipboardStore: ClipboardHistoryStore get() = ClipboardHistoryStore.shared

    var feedback: KeyFeedback = SilentKeyFeedback()
    var onNextKeyboard: (() -> Unit)? = null
    var onDismissKeyboard: (() -> Unit)? = null
    var onOpenSettings: (() -> Unit)? = null
    var onPreferredHeightChange: ((Double) -> Unit)? = null
    var onStateChanged: (() -> Unit)? = null

    private var lastShiftTapMs: Long = 0L
    private var pressCounter: Int = 0
    private val pendingPresses = mutableListOf<PendingPress>()
    private var pendingSpaceTapTimeMs: Long? = null
    private var pendingReturnTapTimeMs: Long? = null
    private var pendingVariantTap: PendingVariantTap? = null
    private var pendingFlickCrossTap: PendingFlickCrossTap? = null
    private var deferredReturnToken: Int? = null

    init {
        session.onStateChanged = { notifyStateChanged() }
        session.onDidCommitSegments = { segments -> appendReverseLookupSegments(segments) }
        session.onDidInsertLiteral = { literal -> appendReverseLookupLiteral(literal) }
        session.onDidDeleteCommittedCharacter = { deleteLastReverseLookupCharacter() }
        reloadPreferences()
    }

    private fun notifyStateChanged() {
        onStateChanged?.invoke()
    }

    fun reloadPreferences(store: KeyValueStore = NaviSettingsStore.defaults) {
        longPressReturnForcesNewline = if (store.hasKey(NaviSettingsKey.longPressReturnForNewline)) {
            store.getBoolean(NaviSettingsKey.longPressReturnForNewline, false)
        } else {
            false
        }
        enhancedTypoCorrection = if (store.hasKey(NaviSettingsKey.enhancedTypoCorrection)) {
            store.getBoolean(NaviSettingsKey.enhancedTypoCorrection, true)
        } else {
            true
        }
        toneKeyEnabled = store.getBoolean(NaviSettingsKey.toneKeyEnabled, false)
        strictToneInput = store.getBoolean(NaviSettingsKey.strictToneInput, false)
        showWuReadingInMandarin = store.getBoolean(NaviSettingsKey.mandarinShowWuReading, false)
        store.getString(NaviSettingsKey.letterLayout)?.let { letterLayout = LetterLayout.fromRawValue(it) }
        uiScript = NaviI18n.loadAppScript(store)
        script = store.getString(NaviSettingsKey.script)?.let { ScriptOutput.fromRawValue(it) }
            ?: NaviI18n.currentAppScript()
        showsKeyCallouts = store.getBoolean(NaviSettingsKey.keyCallouts, false)
        skin = KeyboardSkinPreferences.activeSkin(store)
        if (persistsMandarinMode && store.hasKey(NaviSettingsKey.mandarinMode)) {
            isMandarinMode = store.getBoolean(NaviSettingsKey.mandarinMode, false)
        }
        syncEngineTypoPreferences()
    }

    /** 於鍵盤啟動／出現時無閃現套用持久化存儲的輸入模式狀態。 */
    fun applyStoredMandarinMode(enabled: Boolean) {
        if (enabled == isMandarinMode) return
        session.clearComposing()
        isMandarinMode = enabled
        notifyStateChanged()
    }

    private fun syncEngineTypoPreferences() {
        val layout = effectiveLetterLayout
        val enhanced = effectiveEnhancedTypoCorrection
        val toneKey = toneKeyEnabled
        val strictTone = strictToneInput
        val mandarinMode = isMandarinMode
        val showWu = showWuReadingInMandarin
        session.updateEngineOptions { opts ->
            opts.letterLayout = layout
            opts.enhancedTypoCorrection = enhanced
            opts.toneKeyEnabled = toneKey
            opts.strictToneInput = strictTone
            opts.isMandarinMode = mandarinMode
            opts.showWuReadingInMandarin = showWu
        }
    }

    private fun appendReverseLookupSegments(segments: List<Candidate>) {
        if (activePanel != ToolbarPanel.DICTIONARY || !isMandarinMode) {
            previewReverseLookupBlockIDs.clear()
            return
        }
        val reusableIDs = previewReverseLookupBlockIDs.toList()
        previewReverseLookupBlockIDs.clear()
        val updated = committedReverseLookupBlocks.toMutableList()
        for ((idx, seg) in segments.withIndex()) {
            if (seg.text.isEmpty()) continue
            val blockID = reusableIDs.getOrNull(idx) ?: UUID.randomUUID().toString()
            val reading = when {
                seg.isEmoji -> ""
                else -> session.engine.wuReadingAnnotation(seg.traditionalText)
            }
            updated.add(
                ReverseLookupBlock(
                    id = blockID,
                    text = seg.text,
                    traditionalText = seg.traditionalText,
                    reading = reading
                )
            )
        }
        committedReverseLookupBlocks = updated
        notifyStateChanged()
    }

    private fun appendReverseLookupLiteral(literal: String) {
        if (activePanel != ToolbarPanel.DICTIONARY || !isMandarinMode || literal.isEmpty()) return
        val reading = session.engine.wuReadingAnnotation(literal)
        committedReverseLookupBlocks = committedReverseLookupBlocks + ReverseLookupBlock(
            text = literal,
            traditionalText = literal,
            reading = reading
        )
        notifyStateChanged()
    }

    private fun deleteLastReverseLookupCharacter() {
        if (activePanel != ToolbarPanel.DICTIONARY || !isMandarinMode) return
        val last = committedReverseLookupBlocks.lastOrNull() ?: return
        val updated = committedReverseLookupBlocks.toMutableList()
        val textCps = last.text.toCodePointStrings()
        if (textCps.size <= 1) {
            updated.removeAt(updated.lastIndex)
            committedReverseLookupBlocks = updated
            notifyStateChanged()
            return
        }
        val newText = textCps.dropLast(1).joinToString("")
        val tradCps = last.traditionalText.toCodePointStrings()
        val newTrad = if (tradCps.size > 1) tradCps.dropLast(1).joinToString("") else newText
        val newReading = session.engine.wuReadingAnnotation(newTrad)
        updated[updated.lastIndex] = last.copy(
            text = newText,
            traditionalText = newTrad,
            reading = newReading
        )
        committedReverseLookupBlocks = updated
        notifyStateChanged()
    }

    /** 切換「上海閑話 ↔ 普通話（海派雙軌）」輸入模式。 */
    fun toggleMandarinMode() {
        feedback.uiTap()
        setMandarinMode(!isMandarinMode)
    }

    /** 顯式設定普通話／上海話模式：安全清空組字與內嵌暫定文字、同步詞典覆寫輸出、並在空白鍵中央閃現語言提示。 */
    fun setMandarinMode(enabled: Boolean) {
        if (enabled == isMandarinMode && !englishMode) return
        candidateDeleteMenu = null
        showsSecondaryMenu = false
        showsKaomoji = false
        isCandidatePanelExpanded = false
        isTrackpadMode = false
        if (activePanel == ToolbarPanel.CLIPBOARD || activePanel == ToolbarPanel.EMOJI) {
            activePanel = null
        }
        pendingPresses.clear()
        pendingSpaceTapTimeMs = null
        pendingReturnTapTimeMs = null
        pendingVariantTap = null
        pendingFlickCrossTap = null
        t9FlickPopup = null
        deferredReturnToken = null

        session.clearComposing()
        dictionaryMarkedText = ""
        if (englishMode) {
            englishMode = false
        }
        isMandarinMode = enabled
        if (persistsMandarinMode) {
            NaviSettingsStore.defaults.setBoolean(NaviSettingsKey.mandarinMode, enabled)
        }
        mode = KeyboardMode.LETTERS
        shift = ShiftState.OFF

        if (activePanel == ToolbarPanel.DICTIONARY) {
            committedReverseLookupBlocks = emptyList()
            previewReverseLookupBlockIDs.clear()
            if (enabled) {
                session.overrideOutput = null
                dictionaryOutputAdapter?.markedText = ""
                dictionaryOutputAdapter?.markedCursorOffset = null
            } else {
                wireDictionaryOverrideOutput()
                refreshDictionaryResults()
            }
        } else {
            session.overrideOutput = null
        }

        syncEngineTypoPreferences()
        triggerSpaceModeFlash(NaviI18n.text(if (enabled) "普通話" else "上海閑話", uiScript))
        notifyStateChanged()
    }

    fun activateMandarinReverseLookup() {
        setMandarinMode(true)
    }

    fun deactivateMandarinReverseLookup() {
        setMandarinMode(false)
    }

    private fun wireDictionaryOverrideOutput() {
        val adapter = dictionaryOutputAdapter ?: DictionarySearchTextOutput().also { dictionaryOutputAdapter = it }
        adapter.onTextChange = null
        adapter.onMarkedTextChange = null
        adapter.text = dictionaryQuery
        adapter.markedText = ""
        adapter.markedCursorOffset = null
        dictionaryMarkedText = ""
        adapter.onTextChange = { newText ->
            if (dictionaryQuery != newText) {
                dictionaryQuery = newText
            }
            refreshDictionaryResults()
        }
        adapter.onMarkedTextChange = { newMarked ->
            if (dictionaryMarkedText != newMarked) {
                dictionaryMarkedText = newMarked
            }
            if (dictionaryQuery.isEmpty()) {
                refreshDictionaryResults()
            }
        }
        session.overrideOutput = adapter
    }

    private fun teardownDictionaryOverrideOutput() {
        session.clearComposing()
        session.overrideOutput = null
        dictionaryMarkedText = ""
        dictionaryOutputAdapter?.markedText = ""
        dictionaryOutputAdapter?.markedCursorOffset = null
    }

    private fun closeDictionaryPanel() {
        teardownDictionaryOverrideOutput()
        isCandidatePanelExpanded = false
        committedReverseLookupBlocks = emptyList()
        previewReverseLookupBlockIDs.clear()
        dictionaryQuery = ""
        dictionaryResults = emptyList()
        activePanel = null
    }

    fun handleKeyboardWillDisappear() {
        cancelSpaceModeFlash()
        candidateDeleteMenu = null
        if (activePanel == ToolbarPanel.DICTIONARY || session.overrideOutput != null) {
            closeDictionaryPanel()
        }
    }

    /** 鍵盤視窗收起或按系統返回鍵關閉時，統一清理所有臨時面板、覆寫輸出與待命觸控狀態。 */
    fun resetTransientStateOnHide() {
        cancelSpaceModeFlash()
        candidateDeleteMenu = null
        pendingPresses.clear()
        pendingSpaceTapTimeMs = null
        pendingReturnTapTimeMs = null
        pendingVariantTap = null
        pendingFlickCrossTap = null
        t9FlickPopup = null
        deferredReturnToken = null
        isForcingNewlineReturn = false
        isTrackpadMode = false
        showsSecondaryMenu = false
        showsKaomoji = false
        isCandidatePanelExpanded = false
        if (activePanel == ToolbarPanel.DICTIONARY || session.overrideOutput != null) {
            closeDictionaryPanel()
        } else if (activePanel != null) {
            activePanel = null
        }
        if (dictionaryQuery.isNotEmpty() || dictionaryResults.isNotEmpty()) {
            dictionaryQuery = ""
            dictionaryResults = emptyList()
        }
        notifyStateChanged()
    }

    val layout: KeyboardLayout
        get() = KeyboardLayout.make(
            mode = mode,
            showsNextKeyboardKey = showsNextKeyboardKey,
            letters = effectiveLetterLayout,
            isEnglish = englishMode,
            showsToneKey = showsToneKey,
            isMandarinReverseLookup = isMandarinMode,
            isInlineDictionarySearch = isInlineDictionarySearchActive,
            currencySymbol = currencySymbol,
            layoutClass = layoutClass
        )

    fun displayText(forCharacter: String): String =
        if (mode == KeyboardMode.LETTERS && shift != ShiftState.OFF && !isSeparatorKeyActive) {
            forCharacter.uppercase()
        } else {
            forCharacter
        }

    val isSeparatorKeyActive: Boolean
        get() = mode == KeyboardMode.LETTERS && !englishMode && session.isComposing

    val returnSymbolName: String
        get() = if (isForcingNewlineReturn || (isInlineDictionarySearchActive && !session.isComposing)) {
            "return.left"
        } else {
            returnKeyKind.symbolName
        }

    val usesLongPressReturnForNewline: Boolean
        get() = longPressReturnForcesNewline &&
            (returnKeyKind != ReturnKeyKind.DEFAULT || session.isComposing || isInlineDictionarySearchActive)

    val isReturnKeyProminent: Boolean
        get() = when {
            isInlineDictionarySearchActive && !session.isComposing -> false
            usesT9Grid -> returnKeyKind.isProminent
            else -> returnKeyKind.isProminent || session.isComposing
        }

    val spaceTitle: String
        get() = if (session.isComposing) {
            NaviI18n.text("選定", uiScript)
        } else {
            NaviI18n.text(if (isMandarinMode) "漢語拼音" else "上海閑話", uiScript)
        }

    val returnTitle: String
        get() = when {
            isInlineDictionarySearchActive && !session.isComposing -> NaviI18n.text("關閉", uiScript)
            session.isComposing -> NaviI18n.text("確認", uiScript)
            else -> NaviI18n.text(returnKeyKind.titleKey, uiScript)
        }

    // MARK: - Secondary Menu

    fun beginSecondaryMenu(
        options: List<String>,
        row: Int,
        keyCenterX: Double,
        keyboardWidth: Double,
        margin: Double
    ) {
        pendingVariantTap = null
        val unique = options.distinct()
        if (unique.isEmpty()) return
        secondaryMenuOptions = unique
        secondaryMenuIndex = 0
        secondaryMenuRow = row
        secondaryMenuLayout = SecondaryMenuLayout.create(
            count = unique.size,
            keyCenterX = keyCenterX,
            keyboardWidth = keyboardWidth,
            margin = margin,
            preferredSlotWidth = layoutClass.secondaryMenuPreferredSlotWidth,
            slotHeight = layoutClass.secondaryMenuSlotHeight
        )
        showsSecondaryMenu = true
        feedback.secondaryMenuOpened()
        notifyStateChanged()
    }

    fun updateSecondaryMenu(atX: Double) {
        if (!showsSecondaryMenu) return
        val menuLayout = secondaryMenuLayout ?: return
        val index = menuLayout.index(atX)
        if (index != secondaryMenuIndex) {
            secondaryMenuIndex = index
            feedback.secondaryMenuSelectionChanged()
            notifyStateChanged()
        }
    }

    fun commitSecondaryMenu() {
        if (!showsSecondaryMenu) return
        val symbol = secondaryMenuOptions.getOrNull(secondaryMenuIndex) ?: return
        showsSecondaryMenu = false
        commitPendingPresses()
        handle(KeyAction.CharacterKey(symbol))
    }

    fun cancelSecondaryMenu() {
        if (showsSecondaryMenu) {
            showsSecondaryMenu = false
            notifyStateChanged()
        }
    }

    fun beginVariantKeyPress(action: KeyAction, timeMs: Long = System.currentTimeMillis()) {
        flushPendingSpaceIfNeeded()
        flushPendingReturnIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        feedback.keyDown(action)
        pendingVariantTap = PendingVariantTap(action, timeMs)
    }

    fun endVariantKeyPress() {
        commitPendingPresses()
        val tap = pendingVariantTap
        if (tap != null) {
            pendingVariantTap = null
            handle(tap.action)
        }
    }

    fun cancelVariantKeyPress() {
        pendingVariantTap = null
        cancelSecondaryMenu()
    }

    private fun flushPendingVariantIfNeeded() {
        val tap = pendingVariantTap
        if (tap != null) {
            pendingVariantTap = null
            commitPendingPresses()
            handle(tap.action)
        }
    }

    /**
     * 按下九鍵三向／四向十字滑動鍵（標點鍵 `，。?!` 或字母鍵 `ABC`–`WXYZ`）：
     * - 短按抬起執行 `primaryAction`（如輸入九鍵數字或輸出 `，`）；
     * - 朝有效方向滑動輸出對應符號或小寫英文字母並顯示方向氣泡，長按靜止顯示十字引導浮層。
     */
    fun beginFlickCrossKeyPress(
        spec: FlickCrossSpec,
        primaryAction: KeyAction = KeyAction.CharacterKey(spec.center ?: ""),
        row: Int,
        col: Int,
        visualMinX: Double,
        visualWidth: Double,
        timeMs: Long = System.currentTimeMillis()
    ) {
        flushPendingSpaceIfNeeded()
        flushPendingReturnIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        showsSecondaryMenu = false
        feedback.keyDown(primaryAction)
        if (primaryAction is KeyAction.T9Key) {
            prefetchIfComposingT9Digit(primaryAction.digit)
        }
        pendingFlickCrossTap = PendingFlickCrossTap(
            spec = spec,
            primaryAction = primaryAction,
            direction = FlickDirection.CENTER,
            visualMinX = visualMinX,
            visualWidth = visualWidth,
            row = row,
            col = col,
            timeMs = timeMs
        )
        t9FlickPopup = null
        notifyStateChanged()
    }

    fun showFlickCrossGuide() {
        val tap = pendingFlickCrossTap ?: return
        if (t9FlickPopup == null) {
            t9FlickPopup = T9FlickPopupState(
                spec = tap.spec,
                row = tap.row,
                col = tap.col,
                visualMinX = tap.visualMinX,
                visualWidth = tap.visualWidth,
                mode = T9FlickPopupState.Mode.Cross
            )
            feedback.secondaryMenuOpened()
            notifyStateChanged()
        }
    }

    fun updateFlickCrossDirection(direction: FlickDirection, isLongPressed: Boolean) {
        val tap = pendingFlickCrossTap ?: return
        val resolvedDir = if (direction != FlickDirection.CENTER && tap.spec.symbol(direction) == null) {
            FlickDirection.CENTER
        } else {
            direction
        }
        val changed = tap.direction != resolvedDir
        tap.direction = resolvedDir
        when {
            resolvedDir != FlickDirection.CENTER -> {
                t9FlickPopup = T9FlickPopupState(
                    spec = tap.spec,
                    row = tap.row,
                    col = tap.col,
                    visualMinX = tap.visualMinX,
                    visualWidth = tap.visualWidth,
                    mode = T9FlickPopupState.Mode.Directional(resolvedDir)
                )
                if (changed) feedback.secondaryMenuSelectionChanged()
            }
            isLongPressed -> {
                t9FlickPopup = T9FlickPopupState(
                    spec = tap.spec,
                    row = tap.row,
                    col = tap.col,
                    visualMinX = tap.visualMinX,
                    visualWidth = tap.visualWidth,
                    mode = T9FlickPopupState.Mode.Cross
                )
                if (changed) feedback.secondaryMenuSelectionChanged()
            }
            else -> {
                t9FlickPopup = null
            }
        }
        notifyStateChanged()
    }

    fun endFlickCrossKeyPress() {
        t9FlickPopup = null
        commitPendingPresses()
        val tap = pendingFlickCrossTap
        if (tap != null) {
            pendingFlickCrossTap = null
            executeFlickCrossTap(tap.spec, tap.primaryAction, tap.direction)
        } else {
            notifyStateChanged()
        }
    }

    fun cancelFlickCrossKeyPress() {
        t9FlickPopup = null
        pendingFlickCrossTap = null
        notifyStateChanged()
    }

    private fun flushPendingFlickCrossIfNeeded() {
        t9FlickPopup = null
        val tap = pendingFlickCrossTap
        if (tap != null) {
            pendingFlickCrossTap = null
            commitPendingPresses()
            executeFlickCrossTap(tap.spec, tap.primaryAction, tap.direction)
        }
    }

    private fun executeFlickCrossTap(spec: FlickCrossSpec, primaryAction: KeyAction, direction: FlickDirection) {
        val symbol = spec.symbol(direction)
        if (symbol != null) {
            handleFlickLiteral(symbol)
        } else {
            handle(primaryAction)
        }
    }

    // MARK: - Key Press & Overlap Fast-Typing Pipeline

    private fun isDeferredInputAction(action: KeyAction): Boolean =
        action is KeyAction.CharacterKey || action is KeyAction.T9Key

    fun keyDown(action: KeyAction) {
        feedback.keyDown(action)
    }

    fun pressBegan(action: KeyAction, alternative: Char? = null, timeMs: Long = System.currentTimeMillis()): Int {
        val sample = if (alternative != null && alternative.isLetter()) {
            KeyTouchSample(alt1 = alternative, penalty1 = 1200)
        } else {
            null
        }
        return pressBegan(action = action, touchSample = sample, timeMs = timeMs)
    }

    fun pressBegan(
        action: KeyAction,
        touchSample: KeyTouchSample?,
        timeMs: Long = System.currentTimeMillis()
    ): Int {
        val isInputKey = isDeferredInputAction(action)
        val spaceTime = pendingSpaceTapTimeMs
        if (spaceTime != null) {
            if (isInputKey && timeMs < spaceTime) {
                pendingSpaceTapTimeMs = null
                pressCounter += 1
                feedback.keyDown(action)
                commitPendingPresses()
                handle(action, touchSample)
                pendingSpaceTapTimeMs = spaceTime
                return pressCounter
            }
            flushPendingSpaceIfNeeded()
        }

        val returnTime = pendingReturnTapTimeMs
        if (returnTime != null) {
            if (isInputKey && timeMs < returnTime) {
                pendingReturnTapTimeMs = null
                pressCounter += 1
                feedback.keyDown(action)
                commitPendingPresses()
                handle(action, touchSample)
                pendingReturnTapTimeMs = returnTime
                return pressCounter
            }
            flushPendingReturnIfNeeded()
        }

        val variantTap = pendingVariantTap
        if (variantTap != null) {
            if (isInputKey && timeMs < variantTap.timeMs) {
                pressCounter += 1
                feedback.keyDown(action)
                commitPendingPresses()
                handle(action, touchSample)
                return pressCounter
            }
            flushPendingVariantIfNeeded()
        }

        val flickCross = pendingFlickCrossTap
        if (flickCross != null) {
            if (isInputKey && timeMs < flickCross.timeMs) {
                pressCounter += 1
                feedback.keyDown(action)
                commitPendingPresses()
                handle(action, touchSample)
                return pressCounter
            }
            flushPendingFlickCrossIfNeeded()
        }

        if (action == KeyAction.ReturnKey && usesLongPressReturnForNewline) {
            pressCounter += 1
            commitPendingPresses()
            deferredReturnToken = pressCounter
            pendingReturnTapTimeMs = timeMs
            isForcingNewlineReturn = false
            feedback.keyDown(action)
            return pressCounter
        }

        pressCounter += 1
        feedback.keyDown(action)
        if (isInputKey) {
            if (pendingPresses.isEmpty()) {
                pendingPresses.add(PendingPress(pressCounter, action, touchSample, timeMs))
                when (action) {
                    is KeyAction.CharacterKey -> prefetchIfComposingLetter(action.char, touchSample)
                    is KeyAction.T9Key -> prefetchIfComposingT9Digit(action.digit)
                    else -> {}
                }
            } else {
                val due = (pendingPresses + PendingPress(pressCounter, action, touchSample, timeMs))
                    .sortedWith { a, b ->
                        if (a.timeMs == b.timeMs) a.token.compareTo(b.token) else a.timeMs.compareTo(b.timeMs)
                    }
                pendingPresses.clear()
                commitCharacterPresses(due)
            }
        } else {
            commitPendingPresses()
            handle(action, touchSample)
        }
        return pressCounter
    }

    private fun prefetchIfComposingLetter(c: String, touchSample: KeyTouchSample?) {
        if (mode == KeyboardMode.LETTERS &&
            !englishMode &&
            shift == ShiftState.OFF &&
            (activePanel == null || activePanel == ToolbarPanel.DICTIONARY) &&
            c.length == 1 &&
            c[0] in 'a'..'z'
        ) {
            session.prefetchLookup(c, touchSample)
        }
    }

    private fun prefetchIfComposingT9Digit(digit: String) {
        if (usesT9Grid && digit.length == 1 && digit[0] in '2'..'9') {
            session.prefetchLookup(digit, null)
        }
    }

    private fun commitCharacterPresses(due: List<PendingPress>) {
        if (due.isEmpty()) return
        cancelSpaceModeFlash()
        if (due.size > 1 &&
            activePanel != ToolbarPanel.CLIPBOARD &&
            activePanel != ToolbarPanel.EMOJI &&
            !showsKaomoji &&
            !englishMode &&
            mode == KeyboardMode.LETTERS &&
            shift == ShiftState.OFF
        ) {
            val t9Batch = ArrayList<String>(due.size)
            var allT9 = true
            for (press in due) {
                val act = press.action
                if (act is KeyAction.T9Key && act.digit.length == 1 && act.digit[0] in '2'..'9') {
                    t9Batch.add(act.digit)
                } else {
                    allT9 = false
                    break
                }
            }
            if (allT9) {
                showsSecondaryMenu = false
                session.typeT9DigitBatch(t9Batch)
                if (!session.isComposing) isCandidatePanelExpanded = false
                notifyStateChanged()
                return
            }

            val batch = ArrayList<Pair<String, KeyTouchSample?>>(due.size)
            var allSimple = true
            for (press in due) {
                val act = press.action
                if (act is KeyAction.CharacterKey && act.char.length == 1 && act.char[0] in 'a'..'z') {
                    batch.add(act.char to press.touchSample)
                } else {
                    allSimple = false
                    break
                }
            }
            if (allSimple) {
                showsSecondaryMenu = false
                session.typeBatch(batch)
                if (!session.isComposing) isCandidatePanelExpanded = false
                notifyStateChanged()
                return
            }
        }
        for (press in due) {
            handle(press.action, press.touchSample)
        }
    }

    fun pressEnded(token: Int, action: KeyAction) {
        if (action == KeyAction.ReturnKey && deferredReturnToken == token) {
            deferredReturnToken = null
            endReturnPress()
            return
        }
        val index = pendingPresses.indexOfFirst { it.token == token }
        if (index < 0) return
        val due = pendingPresses.subList(0, index + 1).toList()
        repeat(index + 1) { pendingPresses.removeAt(0) }
        commitCharacterPresses(due)
    }

    fun pressCancelled(token: Int) {
        if (deferredReturnToken == token) {
            deferredReturnToken = null
            cancelReturnPress()
        }
        pendingPresses.removeAll { it.token == token }
    }

    /** 取消所有尚未抬手上屏的延遲按鍵狀態（例如大面積長按進入增強語音時使用）。 */
    fun cancelAllPendingPresses() {
        pendingPresses.clear()
        if (deferredReturnToken != null || pendingReturnTapTimeMs != null || isForcingNewlineReturn) {
            deferredReturnToken = null
            cancelReturnPress()
        }
        if (pendingSpaceTapTimeMs != null || isTrackpadMode) {
            cancelSpacePress()
        }
        if (pendingFlickCrossTap != null || t9FlickPopup != null) {
            cancelFlickCrossKeyPress()
        }
        if (pendingVariantTap != null || showsSecondaryMenu) {
            cancelVariantKeyPress()
        }
    }

    fun hasPendingPress(token: Int): Boolean =
        pendingPresses.any { it.token == token }

    fun retargetPendingPress(token: Int, toAction: KeyAction, touchSample: KeyTouchSample?): Boolean {
        val index = pendingPresses.indexOfFirst { it.token == token }
        if (index < 0) return false
        if (pendingPresses[index].action == toAction) return true
        pendingPresses[index].action = toAction
        pendingPresses[index].touchSample = touchSample
        feedback.secondaryMenuSelectionChanged()
        when (toAction) {
            is KeyAction.CharacterKey -> prefetchIfComposingLetter(toAction.char, touchSample)
            is KeyAction.T9Key -> prefetchIfComposingT9Digit(toAction.digit)
            else -> {}
        }
        return true
    }

    fun commitFlickDown(token: Int, flick: String): Boolean {
        val index = pendingPresses.indexOfFirst { it.token == token }
        if (index < 0) return false
        val earlier = pendingPresses.subList(0, index).toList()
        repeat(index + 1) { pendingPresses.removeAt(0) }
        for (press in earlier) {
            handle(press.action, press.touchSample)
        }
        handleFlickLiteral(flick)
        return true
    }

    fun commitVariantFlickDown(flick: String): Boolean {
        if (pendingVariantTap == null) return false
        pendingVariantTap = null
        cancelSecondaryMenu()
        commitPendingPresses()
        handleFlickLiteral(flick)
        return true
    }

    private fun handleFlickLiteral(flick: String) {
        showsSecondaryMenu = false
        cancelSpaceModeFlash()
        resetEnglishTypingState()
        if (activePanel == ToolbarPanel.CLIPBOARD || activePanel == ToolbarPanel.EMOJI) activePanel = null
        if (showsKaomoji) showsKaomoji = false
        session.insertLiteral(flick)
        if (!session.isComposing) isCandidatePanelExpanded = false
        notifyStateChanged()
    }

    fun commitPendingPresses() {
        if (pendingPresses.isEmpty()) return
        val due = pendingPresses.toList()
        pendingPresses.clear()
        commitCharacterPresses(due)
    }

    // MARK: - Return & Space Trackpad

    fun beginReturnPress(timeMs: Long = System.currentTimeMillis()) {
        flushPendingSpaceIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        feedback.keyDown(KeyAction.ReturnKey)
        isForcingNewlineReturn = false
        pendingReturnTapTimeMs = timeMs
    }

    fun triggerLongPressReturnNewline(): Boolean {
        if (pendingReturnTapTimeMs == null && !usesLongPressReturnForNewline) return false
        pendingReturnTapTimeMs = null
        deferredReturnToken = null
        isForcingNewlineReturn = true
        feedback.keyRepeat(KeyAction.ReturnKey)
        if (isInlineDictionarySearchActive) {
            closeDictionaryPanel()
            notifyStateChanged()
            return true
        }
        session.forceNewline()
        if (!session.isComposing) isCandidatePanelExpanded = false
        notifyStateChanged()
        return true
    }

    fun handleLongPressReturn(): Boolean {
        if (!usesLongPressReturnForNewline) return false
        return triggerLongPressReturnNewline()
    }

    fun endReturnPress() {
        isForcingNewlineReturn = false
        if (pendingReturnTapTimeMs != null) {
            pendingReturnTapTimeMs = null
            handle(KeyAction.ReturnKey)
        }
    }

    fun cancelReturnPress() {
        isForcingNewlineReturn = false
        pendingReturnTapTimeMs = null
    }

    private fun flushPendingReturnIfNeeded() {
        isForcingNewlineReturn = false
        if (pendingReturnTapTimeMs != null) {
            pendingReturnTapTimeMs = null
            deferredReturnToken = null
            handle(KeyAction.ReturnKey)
        }
    }

    fun beginSpacePress(timeMs: Long = System.currentTimeMillis()): Boolean {
        isTrackpadMode = false
        flushPendingReturnIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        feedback.keyDown(KeyAction.Space)
        pendingSpaceTapTimeMs = timeMs
        return false
    }

    fun activateTrackpadMode() {
        pendingSpaceTapTimeMs = null
        cancelSpaceModeFlash()
        if (!isTrackpadMode) {
            isTrackpadMode = true
            val targetOut = session.overrideOutput ?: session.output
            val hasControllableText = if (session.isComposing) {
                session.canMoveComposingCursor(-1) || session.canMoveComposingCursor(1)
            } else {
                (targetOut?.canMoveCursor(-1) == true) || (targetOut?.canMoveCursor(1) == true)
            }
            if (hasControllableText) {
                feedback.cursorMoved()
            }
            notifyStateChanged()
        }
    }

    fun moveCursor(bySteps: Int) {
        if (bySteps == 0) return
        activateTrackpadMode()
        val step = if (bySteps > 0) 1 else -1
        var movedAny = false
        repeat(abs(bySteps)) {
            val targetOut = session.overrideOutput ?: session.output
            val canMove = if (session.isComposing) {
                session.canMoveComposingCursor(step)
            } else {
                targetOut?.canMoveCursor(step) == true
            }
            if (canMove && session.moveCursor(step)) {
                movedAny = true
            }
        }
        if (movedAny) {
            if (englishMode) {
                resetEnglishTypingState()
            }
            feedback.cursorMoved()
        }
    }

    fun endSpacePress() {
        if (isTrackpadMode) {
            isTrackpadMode = false
            pendingSpaceTapTimeMs = null
            notifyStateChanged()
        } else if (pendingSpaceTapTimeMs != null) {
            pendingSpaceTapTimeMs = null
            handle(KeyAction.Space)
        }
    }

    fun cancelSpacePress() {
        isTrackpadMode = false
        pendingSpaceTapTimeMs = null
        notifyStateChanged()
    }

    private fun flushPendingSpaceIfNeeded() {
        if (pendingSpaceTapTimeMs != null) {
            pendingSpaceTapTimeMs = null
            handle(KeyAction.Space)
        }
    }

    fun performRepeatDelete(): Boolean {
        if (isInlineDictionarySearchActive) {
            if (!session.isComposing && dictionaryQuery.isEmpty()) return false
            feedback.keyRepeat(KeyAction.Delete)
            session.deleteBackward()
            return true
        }
        val targetOut = session.overrideOutput ?: session.output
        val canDelete = session.isComposing || (targetOut?.hasTextBeforeCursor ?: true)
        if (canDelete) {
            feedback.keyRepeat(KeyAction.Delete)
        }
        handle(KeyAction.Delete)
        return canDelete
    }

    fun handle(action: KeyAction) {
        handle(action, touchSample = null)
    }

    fun handle(action: KeyAction, alternative: Char?) {
        val sample = if (alternative != null && alternative.isLetter()) {
            KeyTouchSample(alt1 = alternative, penalty1 = 1200)
        } else {
            null
        }
        handle(action, touchSample = sample)
    }

    fun handle(action: KeyAction, touchSample: KeyTouchSample?) {
        showsSecondaryMenu = false
        if (candidateDeleteMenu != null) candidateDeleteMenu = null
        if (activePanel == ToolbarPanel.CLIPBOARD ||
            (activePanel == ToolbarPanel.EMOJI && action != KeyAction.Delete && action != KeyAction.EmojiKeyboard)
        ) {
            activePanel = null
        }
        if (showsKaomoji) showsKaomoji = false
        when (action) {
            KeyAction.Kaomoji -> {
                cancelSpaceModeFlash()
                resetEnglishTypingState()
                if (session.isComposing) session.space()
                session.clearPredictions()
                showsKaomoji = true
            }
            KeyAction.EmojiKeyboard -> {
                cancelSpaceModeFlash()
                resetEnglishTypingState()
                togglePanel(ToolbarPanel.EMOJI)
                return
            }
            is KeyAction.CharacterKey -> {
                cancelSpaceModeFlash()
                val c = action.char
                if (englishMode) {
                    val out = if (mode == KeyboardMode.LETTERS && shift != ShiftState.OFF) c.uppercase() else c
                    session.insertLiteral(out)
                    handleEnglishLiteralInserted(out)
                    if (shift == ShiftState.ONCE) shift = ShiftState.OFF
                } else if (mode == KeyboardMode.LETTERS && !session.isComposing && shift != ShiftState.OFF && c.firstOrNull()?.isLetter() == true) {
                    session.insertLiteral(c.uppercase())
                    if (shift == ShiftState.ONCE) shift = ShiftState.OFF
                } else {
                    session.type(c, touchSample = if (mode == KeyboardMode.LETTERS) touchSample else null)
                }
            }
            is KeyAction.T9Key -> {
                cancelSpaceModeFlash()
                session.typeT9Digit(action.digit)
            }
            KeyAction.T9Separator -> {
                if (session.isComposing) {
                    session.type("'")
                }
            }
            KeyAction.T9SeparatorOrKaomoji -> {
                if (session.isComposing) {
                    session.type("'")
                } else {
                    session.clearPredictions()
                    showsKaomoji = true
                }
            }
            KeyAction.T9SelectSyllable -> {
                if (session.isComposing && session.hasSyllableOptions) {
                    session.toggleOrAdvanceSyllableSelection()
                } else {
                    session.insertLiteral("。")
                }
            }
            KeyAction.T9EnglishMode -> {
                if (session.isComposing) session.space()
                session.clearPredictions()
                resetEnglishTypingState()
                t9FlickPopup = null
                pendingFlickCrossTap = null
                shift = ShiftState.OFF
                englishMode = true
                triggerSpaceModeFlash("English")
            }
            KeyAction.ExitEnglishMode -> {
                session.clearPredictions()
                resetEnglishTypingState()
                t9FlickPopup = null
                pendingFlickCrossTap = null
                shift = ShiftState.OFF
                englishMode = false
                triggerSpaceModeFlash(NaviI18n.text(if (isMandarinMode) "普通話" else "上海閑話", uiScript))
            }
            KeyAction.TallReturnBottom -> {
                if (isInlineDictionarySearchActive && !session.isComposing) {
                    closeDictionaryPanel()
                } else {
                    resetEnglishTypingState()
                    session.returnKey()
                }
            }
            KeyAction.Shift -> {
                if (isSeparatorKeyActive) {
                    session.type("'")
                } else {
                    val now = System.currentTimeMillis()
                    shift = if (now - lastShiftTapMs < 300L) {
                        ShiftState.LOCKED
                    } else {
                        if (shift == ShiftState.OFF) ShiftState.ONCE else ShiftState.OFF
                    }
                    lastShiftTapMs = now
                }
            }
            KeyAction.Delete -> {
                if (isInlineDictionarySearchActive && !session.isComposing && dictionaryQuery.isEmpty()) {
                    closeDictionaryPanel()
                } else if (englishMode) {
                    session.deleteBackward()
                    handleEnglishBackspace()
                } else {
                    session.deleteBackward()
                }
            }
            KeyAction.Space -> {
                if (englishMode) {
                    session.space()
                    handleEnglishSpace()
                } else {
                    session.space()
                }
            }
            KeyAction.ReturnKey -> {
                if (isInlineDictionarySearchActive && !session.isComposing) {
                    closeDictionaryPanel()
                } else {
                    resetEnglishTypingState()
                    session.returnKey()
                }
            }
            KeyAction.NextKeyboard -> onNextKeyboard?.invoke()
            KeyAction.DismissKeyboard -> {
                cancelSpaceModeFlash()
                if (activePanel == ToolbarPanel.DICTIONARY || session.overrideOutput != null) {
                    closeDictionaryPanel()
                }
                onDismissKeyboard?.invoke()
            }
            is KeyAction.Mode -> mode = action.mode
            KeyAction.Spacer -> {}
        }
        if (!session.isComposing && (!englishMode || englishCandidates.isEmpty())) {
            isCandidatePanelExpanded = false
        }
        notifyStateChanged()
    }

    fun closeEmojiKeyboard() {
        feedback.uiTap()
        t9FlickPopup = null
        pendingFlickCrossTap = null
        if (activePanel == ToolbarPanel.EMOJI) {
            activePanel = null
        }
    }

    fun togglePanel(panel: ToolbarPanel) {
        feedback.uiTap()
        candidateDeleteMenu = null
        showsSecondaryMenu = false
        t9FlickPopup = null
        pendingFlickCrossTap = null
        if (activePanel == panel) {
            if (panel == ToolbarPanel.DICTIONARY) {
                teardownDictionaryOverrideOutput()
                committedReverseLookupBlocks = emptyList()
                previewReverseLookupBlockIDs.clear()
                dictionaryQuery = ""
                dictionaryResults = emptyList()
            }
            activePanel = null
            return
        }
        if (activePanel == ToolbarPanel.DICTIONARY || session.overrideOutput != null) {
            teardownDictionaryOverrideOutput()
            committedReverseLookupBlocks = emptyList()
            previewReverseLookupBlockIDs.clear()
            dictionaryQuery = ""
            dictionaryResults = emptyList()
        }
        showsKaomoji = false
        isCandidatePanelExpanded = false
        if (panel == ToolbarPanel.EMOJI) {
            if (session.isComposing) {
                session.space()
            }
            session.clearPredictions()
            activePanel = ToolbarPanel.EMOJI
            return
        }
        if (panel == ToolbarPanel.CLIPBOARD) {
            ClipboardHistoryStore.shared.syncNow()
        } else {
            ClipboardHistoryStore.shared.reload()
        }
        if (panel == ToolbarPanel.DICTIONARY) {
            if (englishMode) {
                englishMode = false
            }
            mode = KeyboardMode.LETTERS
            shift = ShiftState.OFF
            if (!isMandarinMode) {
                val rawQuery = if (usesT9Grid || session.rawInput.any { it in '2'..'9' }) {
                    session.preeditReading.replace(" ", "").replace("'", "")
                } else {
                    session.rawInput
                }
                session.clearComposing()
                if (rawQuery.isNotEmpty()) {
                    dictionaryQuery = rawQuery
                } else if (dictionaryQuery.isEmpty()) {
                    contextLookupCandidate?.let { dictionaryQuery = it }
                }
                wireDictionaryOverrideOutput()
                activePanel = panel
                refreshDictionaryResults()
                return
            } else {
                session.overrideOutput = null
                committedReverseLookupBlocks = emptyList()
                previewReverseLookupBlockIDs.clear()
            }
        }
        activePanel = panel
    }

    val contextLookupCandidate: String?
        get() = session.output?.contextTextForLookup

    fun setDictionaryQueryText(query: String) {
        session.clearComposing()
        dictionaryMarkedText = ""
        val adapter = dictionaryOutputAdapter
        if (adapter != null && session.overrideOutput === adapter) {
            adapter.markedText = ""
            adapter.markedCursorOffset = null
            adapter.text = query
        } else {
            dictionaryQuery = query
            refreshDictionaryResults()
        }
    }

    val formattedDictionaryQuery: String
        get() {
            val activeScheme = (session.engine as? NaviLexiconEngine)?.options?.scheme ?: RomanizationScheme.WUGNIU
            return Wugniu.formatRawInputWithTone(dictionaryQuery, activeScheme)
        }

    fun refreshDictionaryResults() {
        val activeQuery = when {
            dictionaryQuery.isNotEmpty() -> dictionaryQuery
            !usesT9Grid && session.rawInput.isNotEmpty() -> session.rawInput
            else -> ""
        }
        val expectedDictQuery = dictionaryQuery
        session.searchDictionary(
            query = activeQuery,
            limit = 40,
            script = script,
            toneKeyEnabled = toneKeyEnabled,
            strictToneInput = strictToneInput
        ) { results ->
            if (activePanel == ToolbarPanel.DICTIONARY && !isMandarinMode && dictionaryQuery == expectedDictQuery) {
                dictionaryResults = results
            }
        }
    }

    fun selectDictionaryEntry(entry: LexiconEntry) {
        feedback.candidateSelected()
        teardownDictionaryOverrideOutput()
        session.insertLiteral(entry.text)
        activePanel = null
    }

    fun insertClipboardItem(item: ClipboardItem) {
        feedback.candidateSelected()
        session.insertLiteral(item.text)
        activePanel = null
    }

    fun selectSyllableOption(option: SyllableOption) {
        flushPendingSpaceIfNeeded()
        flushPendingReturnIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        feedback.candidateSelected()
        session.selectSyllableOption(option)
        notifyStateChanged()
    }

    fun select(candidate: Candidate) {
        candidateDeleteMenu = null
        flushPendingSpaceIfNeeded()
        flushPendingReturnIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        feedback.candidateSelected()
        if (showsKaomoji) {
            resetEnglishTypingState()
            session.insertLiteral(candidate.text)
            showsKaomoji = false
            isCandidatePanelExpanded = false
            notifyStateChanged()
            return
        }
        if (englishMode) {
            selectEnglishModeCandidate(candidate)
            return
        }
        session.select(candidate)
        if (!session.isComposing) isCandidatePanelExpanded = false
        notifyStateChanged()
    }

    fun dismissPredictions() {
        candidateDeleteMenu = null
        showsKaomoji = false
        feedback.uiTap()
        if (englishMode) {
            session.cancelEnglishCompletions()
            if (englishCandidates.isNotEmpty()) englishCandidates = emptyList()
        }
        session.clearPredictions()
        isCandidatePanelExpanded = false
        notifyStateChanged()
    }

    /** 宿主輸入框外部清空或游標跳轉時同步重設純英文補全緩衝。 */
    fun resetEnglishTypingState() {
        session.cancelEnglishCompletions()
        englishTypingBuffer = ""
        lastEnglishWord = ""
        englishNextWordNeedsLeadingSpace = false
        var changed = false
        if (englishCandidates.isNotEmpty()) {
            englishCandidates = emptyList()
            changed = true
        }
        if (englishMode && isCandidatePanelExpanded) {
            isCandidatePanelExpanded = false
            changed = true
        }
        if (changed) notifyStateChanged()
    }

    private fun handleEnglishLiteralInserted(inserted: String) {
        if (inserted.length != 1) {
            resetEnglishTypingState()
            return
        }
        val ch = inserted[0]
        if (ch.code >= 128) {
            resetEnglishTypingState()
            return
        }
        val isWordChar = ch.isLetter() || ch.isDigit() || (ch == '\'' && englishTypingBuffer.isNotEmpty())
        if (!isWordChar) {
            resetEnglishTypingState()
            return
        }
        englishTypingBuffer += ch
        lastEnglishWord = ""
        englishNextWordNeedsLeadingSpace = false
        refreshEnglishCompletions()
    }

    private fun handleEnglishBackspace() {
        if (englishTypingBuffer.isNotEmpty()) {
            englishTypingBuffer = englishTypingBuffer.dropLast(1)
            refreshEnglishCompletions()
        } else {
            resetEnglishTypingState()
        }
    }

    private fun handleEnglishSpace() {
        if (englishTypingBuffer.isNotEmpty()) {
            val finished = englishTypingBuffer
            englishTypingBuffer = ""
            lastEnglishWord = finished
            englishNextWordNeedsLeadingSpace = false
            session.cancelEnglishCompletions()
            englishCandidates = session.engine.englishNextWordPredictions(finished, limit = 8)
            if (englishCandidates.isEmpty() && isCandidatePanelExpanded) {
                isCandidatePanelExpanded = false
            }
            notifyStateChanged()
        } else if (lastEnglishWord.isNotEmpty() && englishNextWordNeedsLeadingSpace) {
            englishNextWordNeedsLeadingSpace = false
        } else {
            resetEnglishTypingState()
        }
    }

    private fun refreshEnglishCompletions() {
        if (!englishMode ||
            englishTypingBuffer.isEmpty() ||
            englishTypingBuffer.length > 24 ||
            !englishTypingBuffer.any { it.code < 128 && it.isLetter() }
        ) {
            session.cancelEnglishCompletions()
            var changed = false
            if (englishCandidates.isNotEmpty()) {
                englishCandidates = emptyList()
                changed = true
            }
            if (isCandidatePanelExpanded) {
                isCandidatePanelExpanded = false
                changed = true
            }
            if (changed) notifyStateChanged()
            return
        }
        val snapshot = englishTypingBuffer
        session.updateEnglishCompletions(snapshot, limit = 36) { list ->
            if (!englishMode || englishTypingBuffer != snapshot) return@updateEnglishCompletions
            var changed = false
            if (englishCandidates != list) {
                englishCandidates = list
                changed = true
            }
            if (list.isEmpty() && isCandidatePanelExpanded) {
                isCandidatePanelExpanded = false
                changed = true
            }
            if (changed) notifyStateChanged()
        }
    }

    private fun selectEnglishModeCandidate(candidate: Candidate) {
        session.cancelEnglishCompletions()
        isCandidatePanelExpanded = false
        if (englishTypingBuffer.isNotEmpty() || candidate.matchedInput.isNotEmpty()) {
            val deleteCount = englishTypingBuffer.length
            englishTypingBuffer = ""
            session.replaceRecentLiteral(deletingCount = deleteCount, inserting = candidate.text)
            lastEnglishWord = candidate.text
            englishNextWordNeedsLeadingSpace = true
            englishCandidates = session.engine.englishNextWordPredictions(candidate.text, limit = 8)
        } else {
            val toInsert = (if (englishNextWordNeedsLeadingSpace) " " else "") + candidate.text
            session.insertLiteral(toInsert)
            lastEnglishWord = candidate.text
            englishNextWordNeedsLeadingSpace = true
            englishCandidates = session.engine.englishNextWordPredictions(candidate.text, limit = 8)
        }
        notifyStateChanged()
    }

    fun toggleScript() {
        candidateDeleteMenu = null
        cancelSpaceModeFlash()
        flushPendingSpaceIfNeeded()
        flushPendingReturnIfNeeded()
        flushPendingVariantIfNeeded()
        flushPendingFlickCrossIfNeeded()
        commitPendingPresses()
        showsKaomoji = false
        feedback.uiTap()
        session.clearPredictions()
        if (activePanel == ToolbarPanel.DICTIONARY) {
            englishMode = false
            val target = if (script == ScriptOutput.TRADITIONAL) ScriptOutput.SIMPLIFIED else ScriptOutput.TRADITIONAL
            applyScript(target)
            if (session.isComposing) {
                session.expandCandidatesIfNeeded()
            }
            notifyStateChanged()
            return
        }
        if (activePanel == ToolbarPanel.CLIPBOARD) {
            activePanel = null
        }
        when {
            englishMode -> {
                englishMode = false
                applyScript(ScriptOutput.TRADITIONAL)
                triggerSpaceModeFlash(NaviI18n.text(if (isMandarinMode) "普通話" else "上海閑話", uiScript))
            }
            script == ScriptOutput.TRADITIONAL -> applyScript(ScriptOutput.SIMPLIFIED)
            else -> {
                if (session.isComposing) session.space()
                session.clearPredictions()
                englishMode = true
                triggerSpaceModeFlash("English")
            }
        }
        notifyStateChanged()
    }

    private fun applyScript(value: ScriptOutput) {
        script = value
        NaviSettingsStore.defaults.setString(NaviSettingsKey.script, value.rawValue)
        session.updateEngineOptions { it.script = value }
        if (isInlineDictionarySearchActive) {
            refreshDictionaryResults()
        } else if (isMandarinMode && committedReverseLookupBlocks.isNotEmpty()) {
            committedReverseLookupBlocks = committedReverseLookupBlocks.map { block ->
                block.copy(text = session.engine.convertToActiveScript(block.traditionalText))
            }
        }
    }
}
