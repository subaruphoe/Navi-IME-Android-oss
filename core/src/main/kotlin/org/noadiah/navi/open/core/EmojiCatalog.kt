package org.noadiah.navi.open.core

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 純幾何矩形（零平台 UI 依賴，供跨平台氣泡與觸控座標計算共用）。 */
data class KeyRect(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double
) {
    val minX: Double get() = x
    val minY: Double get() = y
    val maxX: Double get() = x + width
    val maxY: Double get() = y + height
    val midX: Double get() = x + width * 0.5
    val midY: Double get() = y + height * 0.5

    companion object {
        val ZERO = KeyRect(0.0, 0.0, 0.0, 0.0)
    }
}

/**
 * Emoji 膚色變體氣泡座標與命中計算（跨平台純幾何模型，對齊 iOS `EmojiSkinTonePopoverGeometry`）：
 * 保證永遠錨定在被按壓 Emoji 正上方並自動跟隨水平位置，第 0 列亦完整保持於容器內（`minY >= 0, maxY <= cellRect.minY`）。
 */
data class EmojiSkinTonePopoverGeometry(
    val frame: KeyRect,
    /** 各變體格在氣泡自身座標系內的矩形（`0..<frame.width, 0..<frame.height`）。 */
    val slotFrames: List<KeyRect>,
    /** 黃色基礎款（第 0 格）與 5 款膚色（第 1..5 格）之間的原生分隔線矩形。 */
    val dividerFrame: KeyRect
) {
    fun slotIndex(forContainerPoint: KeyPoint, pressedCellMaxY: Double): Int? {
        if (forContainerPoint.y < frame.minY - 44.0 || forContainerPoint.y > pressedCellMaxY + 44.0) {
            return null
        }
        val localX = forContainerPoint.x - frame.minX
        if (localX < -24.0 || localX > frame.width + 24.0) {
            return null
        }
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        for ((i, slot) in slotFrames.withIndex()) {
            val d = abs(localX - slot.midX)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    companion object {
        fun compute(
            cellRectInContainer: KeyRect,
            containerWidth: Double,
            choiceCount: Int,
            initialIndex: Int,
            isPadFull: Boolean = false
        ): EmojiSkinTonePopoverGeometry {
            val count = max(1, choiceCount)
            val slotW = if (isPadFull) 44.0 else 38.0
            val slotH = if (isPadFull) 44.0 else 38.0
            val padX = 8.0
            val padY = 4.0
            val dividerGap = if (count > 1) 9.0 else 0.0
            val slotSpacing = 2.0
            val popoverH = slotH + padY * 2.0

            val slots = ArrayList<KeyRect>(count)
            var cursorX = padX
            var divFrame = KeyRect.ZERO
            for (i in 0 until count) {
                slots.add(KeyRect(x = cursorX, y = padY, width = slotW, height = slotH))
                if (i == 0 && count > 1) {
                    divFrame = KeyRect(
                        x = cursorX + slotW + floor((dividerGap - 1.0) * 0.5),
                        y = floor((popoverH - 22.0) * 0.5),
                        width = 1.0,
                        height = 22.0
                    )
                    cursorX += slotW + dividerGap
                } else if (i < count - 1) {
                    cursorX += slotW + slotSpacing
                } else {
                    cursorX += slotW
                }
            }

            val popoverW = cursorX + padX
            val safeIndex = min(max(0, initialIndex), count - 1)
            val anchorOffset = slots[safeIndex].midX
            val idealX = cellRectInContainer.midX - anchorOffset
            val edgeMargin = 6.0
            val clampedX = min(max(edgeMargin, idealX), max(edgeMargin, containerWidth - popoverW - edgeMargin))
            val clampedY = max(0.0, cellRectInContainer.minY - popoverH - 2.0)

            return EmojiSkinTonePopoverGeometry(
                frame = KeyRect(
                    x = clampedX.roundToLong().toDouble(),
                    y = clampedY.roundToLong().toDouble(),
                    width = popoverW,
                    height = popoverH
                ),
                slotFrames = slots,
                dividerFrame = divFrame
            )
        }
    }
}

/** 離線提取自系統原生 Emoji 分類、排列次序與膚色變體的靜態目錄。 */
enum class EmojiCategoryID(val rawValue: String) {
    RECENTS("recents"),
    PEOPLE("people"),
    NATURE("nature"),
    FOOD_AND_DRINK("foodanddrink"),
    ACTIVITY("activity"),
    TRAVEL_AND_PLACES("travelandplaces"),
    OBJECTS("objects"),
    SYMBOLS("symbols"),
    FLAGS("flags");

    val id: String get() = rawValue

    val titleKey: String
        get() = when (this) {
            RECENTS -> "常用"
            PEOPLE -> "笑面孔搭人"
            NATURE -> "動物搭自然"
            FOOD_AND_DRINK -> "喫食搭茶水"
            ACTIVITY -> "活動"
            TRAVEL_AND_PLACES -> "出行搭地方"
            OBJECTS -> "物事"
            SYMBOLS -> "符號"
            FLAGS -> "旗幟"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(titleKey, script)

    companion object {
        fun fromRawValue(value: String?): EmojiCategoryID? =
            entries.firstOrNull { it.rawValue == value }
    }
}

class EmojiCatalog(
    private val store: KeyValueStore = NaviSettingsStore.defaults,
    explicitJson: String? = null
) {
    @Serializable
    private data class RawCategory(
        val id: String,
        val emojis: List<String>
    )

    @Serializable
    private data class RawCatalog(
        val prepopulated: List<String> = emptyList(),
        val categories: List<RawCategory> = emptyList(),
        val skinTones: Map<String, List<String>> = emptyMap()
    )

    private val lock = ReentrantLock()
    private var _prepopulated: List<String> = DEFAULT_PREPOPULATED
    private var emojisByCategory: Map<EmojiCategoryID, List<String>> = emptyMap()
    private var skinToneVariantsByBase: Map<String, List<String>> = emptyMap()
    private var cachedRecents: List<String> = emptyList()
    private var cachedSkinPreferences: MutableMap<String, String> = LinkedHashMap()

    val prepopulated: List<String>
        get() = lock.withLock { _prepopulated }

    val isLoaded: Boolean
        get() = lock.withLock { emojisByCategory.isNotEmpty() }

    init {
        val rawText = explicitJson ?: readBundledCatalogJson()
        if (rawText != null) {
            applyRawJsonLocked(rawText)
        }
        reloadPreferencesFromStore()
    }

    fun ensureLoadedFromJson(jsonText: String) {
        lock.withLock {
            if (emojisByCategory.isNotEmpty()) return
            applyRawJsonLocked(jsonText)
            if (cachedRecents.isEmpty() || !store.hasKey(RECENTS_DEFAULTS_KEY)) {
                cachedRecents = _prepopulated.take(MAX_RECENT_COUNT)
            }
        }
    }

    fun reloadPreferencesFromStore() {
        lock.withLock {
            val savedRecents = store.getString(RECENTS_DEFAULTS_KEY)?.let { raw ->
                try {
                    json.decodeFromString<List<String>>(raw)
                } catch (_: Throwable) {
                    null
                }
            }
            cachedRecents = if (!savedRecents.isNullOrEmpty()) {
                savedRecents.take(MAX_RECENT_COUNT)
            } else {
                _prepopulated.take(MAX_RECENT_COUNT)
            }

            val savedSkins = store.getString(SKIN_TONE_DEFAULTS_KEY)?.let { raw ->
                try {
                    json.decodeFromString<Map<String, String>>(raw)
                } catch (_: Throwable) {
                    null
                }
            }
            cachedSkinPreferences = LinkedHashMap(savedSkins ?: emptyMap())
        }
    }

    private fun applyRawJsonLocked(jsonText: String) {
        try {
            val decoded = json.decodeFromString<RawCatalog>(jsonText)
            if (decoded.prepopulated.isNotEmpty()) {
                _prepopulated = decoded.prepopulated
            }
            val cats = LinkedHashMap<EmojiCategoryID, List<String>>()
            for (cat in decoded.categories) {
                val catId = EmojiCategoryID.fromRawValue(cat.id) ?: continue
                cats[catId] = cat.emojis
            }
            emojisByCategory = cats
            skinToneVariantsByBase = decoded.skinTones
        } catch (_: Throwable) {
        }
    }

    fun emojis(category: EmojiCategoryID): List<String> = lock.withLock {
        if (category == EmojiCategoryID.RECENTS) {
            cachedRecents
        } else {
            emojisByCategory[category] ?: emptyList()
        }
    }

    /** 回傳指定基礎 Emoji 應顯示的字形（若用戶曾長按揀過膚色則回傳記憶膚色）。 */
    fun resolvedEmoji(base: String): String = lock.withLock {
        cachedSkinPreferences[base] ?: base
    }

    /** 若該基礎 Emoji 支援膚色選擇，回傳 `[黃色預設] + 5 種膚色`；否則回傳空陣列。 */
    fun skinToneChoices(base: String): List<String> = lock.withLock {
        val variants = skinToneVariantsByBase[base]
        if (variants.isNullOrEmpty()) emptyList() else listOf(base) + variants
    }

    fun recordUsedEmoji(emoji: String, base: String? = null) {
        if (emoji.isEmpty()) return
        val snapshot: Pair<List<String>, Map<String, String>?> = lock.withLock {
            val next = ArrayList<String>(MAX_RECENT_COUNT)
            next.add(emoji)
            for (existing in cachedRecents) {
                if (existing != emoji && next.size < MAX_RECENT_COUNT) {
                    next.add(existing)
                }
            }
            cachedRecents = next

            var updatedSkins: Map<String, String>? = null
            if (base != null && skinToneVariantsByBase.containsKey(base)) {
                if (emoji == base) {
                    if (cachedSkinPreferences.remove(base) != null) {
                        updatedSkins = LinkedHashMap(cachedSkinPreferences)
                    }
                } else if (cachedSkinPreferences[base] != emoji) {
                    cachedSkinPreferences[base] = emoji
                    updatedSkins = LinkedHashMap(cachedSkinPreferences)
                }
            }
            next.toList() to updatedSkins
        }

        store.setString(RECENTS_DEFAULTS_KEY, json.encodeToString(snapshot.first))
        snapshot.second?.let { skins ->
            store.setString(SKIN_TONE_DEFAULTS_KEY, json.encodeToString(skins))
        }
    }

    companion object {
        private const val RECENTS_DEFAULTS_KEY = "navi.emoji.recents.v1"
        private const val SKIN_TONE_DEFAULTS_KEY = "navi.emoji.skinTones.v1"
        private const val MAX_RECENT_COUNT = 30
        private val DEFAULT_PREPOPULATED = listOf("😂", "❤️", "😍", "👍", "😊", "😭", "🙏", "🎉", "🔥", "🥰")
        private val json = Json { ignoreUnknownKeys = true }

        val shared: EmojiCatalog by lazy { EmojiCatalog() }

        private fun readBundledCatalogJson(): String? {
            val stream = EmojiCatalog::class.java.classLoader?.getResourceAsStream("emoji_catalog.json")
                ?: EmojiCatalog::class.java.getResourceAsStream("/emoji_catalog.json")
                ?: return null
            return try {
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (_: Throwable) {
                null
            }
        }
    }
}
