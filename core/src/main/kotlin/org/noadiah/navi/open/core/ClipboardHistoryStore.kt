package org.noadiah.navi.open.core

import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ClipboardItem(
    val id: String = UUID.randomUUID().toString(),
    var text: String,
    val copiedAtEpochMillis: Long = System.currentTimeMillis()
)

/**
 * 剪貼簿歷史記錄與「鉚牢」（永久置頂）儲存管理器。
 *
 * 隱私與系統提示保護設計（Android 12+ 零無故剪貼簿讀取提示）：
 * 1. **被動監聽零內容讀取**：打字期間（`notifyTypingActivity`、`notifyHostInteraction`、`startMonitoring`）絕不讀取系統 `ClipboardManager.primaryClip`，
 *    僅透過 `systemPasteboardMetadataProvider` 檢查不觸發系統 Toast 的 `ClipDescription` 時間戳與 MIME 元數據，並結合 `InputConnection` 宿主上下文零權限捕獲輸入框內的複製／剪下。
 * 2. **主動打開剪貼簿單次嘗試保證**：僅當用戶主動點開鍵盤「剪貼簿」面板或主 App「管理剪貼簿」（`syncNow()`）時，
 *    對每個新的剪貼簿變更序號嘗試讀取唯一一次，並持久化 `LAST_ATTEMPTED_CHANGE_COUNT_KEY`，杜絕重複讀取。
 */
class ClipboardHistoryStore(
    private val store: KeyValueStore = NaviSettingsStore.defaults
) {
    sealed class PinResult {
        data object Pinned : PinResult()
        data object Unpinned : PinResult()
        data object AlreadyPinned : PinResult()
    }

    sealed class SystemPasteboardReadOutcome {
        data class Found(val text: String) : SystemPasteboardReadOutcome()
        data object EmptyContent : SystemPasteboardReadOutcome()
        data object Blocked : SystemPasteboardReadOutcome()
    }

    data class PasteboardMetadata(
        val changeCount: Int,
        val hasTextOrUri: Boolean
    )

    data class HostContext(
        val before: String?,
        val selected: String?,
        val after: String?
    )

    var items: List<ClipboardItem> = emptyList()
        private set

    /** 「鉚牢」欄目：永久保存，不受 `MAX_ITEMS` 淘汰，亦不會被 `clear()` 清空。 */
    var pinnedItems: List<ClipboardItem> = emptyList()
        private set

    var hasPendingSystemPasteboard: Boolean = false
        private set

    var onItemsChanged: (() -> Unit)? = null
    var hostContextProvider: (() -> HostContext)? = null

    private var lastLoadedClipboardCounter: Int? = null
    private var lastSeenChangeCount: Int = -1
    private var isProcessActive: Boolean = false

    private var currentHostSelectedText: String? = null
    private var lastNonEmptyHostSelectedText: String? = null
    private var lastNonEmptyHostSelectedAtMs: Long = 0L
    private var currentHostFullContext: String = ""
    private var lastHostContextShrinkDiff: String? = null
    private var lastHostContextShrinkAtMs: Long = 0L
    private var typingCooldownUntilNano: Long = 0L

    init {
        reload()
    }

    fun reload() {
        val currentCounter = store.getInt(NaviSettingsKey.clipboardCounter, 0)
        if (lastLoadedClipboardCounter != null && lastLoadedClipboardCounter == currentCounter) {
            return
        }
        lastLoadedClipboardCounter = currentCounter

        val bytes = store.getBytes(STORAGE_KEY)
        items = if (bytes != null) {
            try {
                json.decodeFromString<List<ClipboardItem>>(bytes.decodeToString())
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val pinnedBytes = store.getBytes(PINNED_STORAGE_KEY)
        pinnedItems = if (pinnedBytes != null) {
            try {
                json.decodeFromString<List<ClipboardItem>>(pinnedBytes.decodeToString())
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    fun record(rawText: String, changeCount: Int? = null) {
        if (changeCount != null) {
            store.setInt(LAST_RECORDED_CHANGE_COUNT_KEY, changeCount)
            store.setInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, changeCount)
        }
        hasPendingSystemPasteboard = false

        val cleaned = cleanPasteboardString(rawText)
        val trimmed = cleaned.trim()
        if (trimmed.isEmpty()) return

        reload()
        if (items.firstOrNull()?.text == cleaned) return
        val mutable = items.filter { it.text != cleaned }.toMutableList()
        mutable.add(0, ClipboardItem(text = cleaned))
        items = mutable.take(MAX_ITEMS)
        persist()
        onItemsChanged?.invoke()
    }

    fun applySystemPasteboardReadOutcome(
        outcome: SystemPasteboardReadOutcome,
        changeCount: Int,
        fallbackHostText: String? = null
    ) {
        store.setInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, changeCount)
        when (outcome) {
            is SystemPasteboardReadOutcome.Found -> record(outcome.text, changeCount = changeCount)
            SystemPasteboardReadOutcome.EmptyContent -> {
                store.setInt(LAST_RECORDED_CHANGE_COUNT_KEY, changeCount)
                hasPendingSystemPasteboard = false
            }
            SystemPasteboardReadOutcome.Blocked -> {
                if (fallbackHostText != null && cleanPasteboardString(fallbackHostText).trim().isNotEmpty()) {
                    record(fallbackHostText, changeCount = changeCount)
                } else {
                    hasPendingSystemPasteboard = true
                    onItemsChanged?.invoke()
                }
            }
        }
    }

    fun shouldAttemptSystemPasteboardRead(forChangeCount: Int): Boolean {
        val recordedCount = if (store.hasKey(LAST_RECORDED_CHANGE_COUNT_KEY)) {
            store.getInt(LAST_RECORDED_CHANGE_COUNT_KEY, -1)
        } else {
            -1
        }
        if (forChangeCount == recordedCount) return false
        val attemptedCount = if (store.hasKey(LAST_ATTEMPTED_CHANGE_COUNT_KEY)) {
            store.getInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, -1)
        } else {
            -1
        }
        return forChangeCount != attemptedCount
    }

    fun isPinned(text: String): Boolean = pinnedItems.any { it.text == text }

    fun pin(rawText: String): PinResult {
        val cleaned = cleanPasteboardString(rawText)
        if (cleaned.trim().isEmpty()) return PinResult.AlreadyPinned
        reload()
        if (pinnedItems.any { it.text == cleaned }) {
            return PinResult.AlreadyPinned
        }
        pinnedItems = listOf(ClipboardItem(text = cleaned)) + pinnedItems
        persist()
        onItemsChanged?.invoke()
        return PinResult.Pinned
    }

    fun pin(item: ClipboardItem): PinResult {
        val cleaned = cleanPasteboardString(item.text)
        if (cleaned.trim().isEmpty()) return PinResult.AlreadyPinned
        reload()
        if (pinnedItems.any { it.text == cleaned }) {
            return PinResult.AlreadyPinned
        }
        pinnedItems = listOf(item.copy(text = cleaned)) + pinnedItems
        persist()
        onItemsChanged?.invoke()
        return PinResult.Pinned
    }

    fun togglePin(item: ClipboardItem): PinResult {
        reload()
        return if (isPinned(item.text)) {
            unpinByText(item.text)
            PinResult.Unpinned
        } else {
            pin(item)
        }
    }

    fun unpin(id: String) {
        reload()
        val idx = pinnedItems.indexOfFirst { it.id == id }
        if (idx < 0) return
        val removed = pinnedItems[idx]
        pinnedItems = pinnedItems.filterIndexed { i, _ -> i != idx }
        if (items.none { it.text == removed.text }) {
            items = (listOf(ClipboardItem(text = removed.text)) + items).take(MAX_ITEMS)
        }
        persist()
        onItemsChanged?.invoke()
    }

    fun unpinByText(text: String) {
        reload()
        if (pinnedItems.none { it.text == text }) return
        pinnedItems = pinnedItems.filter { it.text != text }
        if (items.none { it.text == text }) {
            items = (listOf(ClipboardItem(text = text)) + items).take(MAX_ITEMS)
        }
        persist()
        onItemsChanged?.invoke()
    }

    fun removePinned(id: String) {
        reload()
        pinnedItems = pinnedItems.filter { it.id != id }
        systemPasteboardMetadataProvider?.invoke()?.let { meta ->
            store.setInt(LAST_RECORDED_CHANGE_COUNT_KEY, meta.changeCount)
            store.setInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, meta.changeCount)
        }
        hasPendingSystemPasteboard = false
        persist()
        onItemsChanged?.invoke()
    }

    fun updatePinned(id: String, newText: String) {
        val cleaned = cleanPasteboardString(newText)
        if (cleaned.trim().isEmpty()) return
        reload()
        val idx = pinnedItems.indexOfFirst { it.id == id }
        if (idx < 0) return
        val keepID = pinnedItems[idx].id
        val updated = pinnedItems.toMutableList()
        updated[idx] = updated[idx].copy(text = cleaned)
        pinnedItems = updated.filter { it.id == keepID || it.text != cleaned }
        persist()
        onItemsChanged?.invoke()
    }

    fun movePinned(fromIndices: List<Int>, toOffset: Int) {
        reload()
        val valid = fromIndices.filter { it in pinnedItems.indices }.distinct()
        if (valid.isEmpty()) return
        val moving = valid.map { pinnedItems[it] }
        val adjustedDestination = toOffset - valid.count { it < toOffset }
        val remaining = pinnedItems.toMutableList()
        for (idx in valid.sortedDescending()) {
            remaining.removeAt(idx)
        }
        val target = min(max(0, adjustedDestination), remaining.size)
        remaining.addAll(target, moving)
        pinnedItems = remaining
        persist()
        onItemsChanged?.invoke()
    }

    fun remove(id: String) {
        reload()
        items = items.filter { it.id != id }
        systemPasteboardMetadataProvider?.invoke()?.let { meta ->
            store.setInt(LAST_RECORDED_CHANGE_COUNT_KEY, meta.changeCount)
            store.setInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, meta.changeCount)
        }
        hasPendingSystemPasteboard = false
        persist()
        onItemsChanged?.invoke()
    }

    /** 清空一般複製記錄（「鉚牢」欄永久保存，不受影響）。 */
    fun clear() {
        reload()
        items = emptyList()
        systemPasteboardMetadataProvider?.invoke()?.let { meta ->
            store.setInt(LAST_RECORDED_CHANGE_COUNT_KEY, meta.changeCount)
            store.setInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, meta.changeCount)
        }
        hasPendingSystemPasteboard = false
        persist()
        onItemsChanged?.invoke()
    }

    fun updateHostContext(before: String?, selected: String?, after: String?) {
        val nowMs = System.currentTimeMillis()
        val trimmedSelected = selected?.trim().orEmpty()
        if (trimmedSelected.isNotEmpty() && selected != null) {
            currentHostSelectedText = selected
            lastNonEmptyHostSelectedText = selected
            lastNonEmptyHostSelectedAtMs = nowMs
        } else {
            currentHostSelectedText = null
        }

        val full = (before.orEmpty()) + (selected.orEmpty()) + (after.orEmpty())
        if (full != currentHostFullContext) {
            if (currentHostFullContext.isNotEmpty() &&
                full.length < currentHostFullContext.length &&
                currentHostFullContext.length <= 600
            ) {
                val removed = removedSubstring(from = currentHostFullContext, to = full)
                if (removed != null && removed.trim().isNotEmpty()) {
                    lastHostContextShrinkDiff = removed
                    lastHostContextShrinkAtMs = nowMs
                    // 若沒有配置系統元數據監聽（如測試環境），長度 >= 2 的宿主剪下直接記入
                    if (systemPasteboardMetadataProvider == null && removed.length >= 2) {
                        record(removed)
                    }
                }
            }
            currentHostFullContext = full
        }
    }

    fun notifyTypingActivity() {
        typingCooldownUntilNano = System.nanoTime() + 850_000_000L
    }

    fun notifyHostInteraction() {
        if (System.nanoTime() < typingCooldownUntilNano) return
        checkPasteboard(allowSystemPasteboardRead = false)
    }

    fun startMonitoring() {
        reload()
        val wasActive = isProcessActive
        isProcessActive = true
        if (!wasActive) {
            lastSeenChangeCount = systemPasteboardMetadataProvider?.invoke()?.changeCount ?: -1
        }
        checkPasteboard(allowSystemPasteboardRead = false)
    }

    fun stopMonitoring() {
        isProcessActive = false
        lastSeenChangeCount = -1
        currentHostSelectedText = null
        lastNonEmptyHostSelectedText = null
        lastNonEmptyHostSelectedAtMs = 0L
        currentHostFullContext = ""
        lastHostContextShrinkDiff = null
        lastHostContextShrinkAtMs = 0L
    }

    fun syncNow() {
        reload()
        val prevActive = isProcessActive
        isProcessActive = true
        if (systemPasteboardMetadataProvider != null) {
            checkPasteboard(allowSystemPasteboardRead = true)
        } else {
            val sysText = systemPasteboardProvider?.invoke()
            if (!sysText.isNullOrBlank()) {
                record(sysText)
            }
        }
        isProcessActive = prevActive
    }

    private fun checkPasteboard(allowSystemPasteboardRead: Boolean) {
        if (!isProcessActive) return
        if (!allowSystemPasteboardRead && System.nanoTime() < typingCooldownUntilNano) return

        hostContextProvider?.invoke()?.let { ctx ->
            updateHostContext(ctx.before, ctx.selected, ctx.after)
        }

        val meta = systemPasteboardMetadataProvider?.invoke() ?: return
        val currentCount = meta.changeCount
        val recordedCount = if (store.hasKey(LAST_RECORDED_CHANGE_COUNT_KEY)) {
            store.getInt(LAST_RECORDED_CHANGE_COUNT_KEY, -1)
        } else {
            -1
        }

        val changedWhileActive = (lastSeenChangeCount != -1 && currentCount != lastSeenChangeCount)
        lastSeenChangeCount = currentCount

        if (currentCount == recordedCount) {
            if (hasPendingSystemPasteboard) {
                hasPendingSystemPasteboard = false
                onItemsChanged?.invoke()
            }
            reload()
            return
        }

        if (changedWhileActive) {
            val exactHostText = resolveExactActiveHostSelectionOrCut()
            if (exactHostText != null) {
                record(exactHostText, changeCount = currentCount)
                return
            }
        }

        if (!meta.hasTextOrUri) {
            store.setInt(LAST_RECORDED_CHANGE_COUNT_KEY, currentCount)
            store.setInt(LAST_ATTEMPTED_CHANGE_COUNT_KEY, currentCount)
            hasPendingSystemPasteboard = false
            return
        }

        if (!shouldAttemptSystemPasteboardRead(currentCount)) {
            if (!hasPendingSystemPasteboard) {
                hasPendingSystemPasteboard = true
                onItemsChanged?.invoke()
            }
            return
        }

        if (!allowSystemPasteboardRead) return

        val rawText = systemPasteboardProvider?.invoke()
        val outcome = systemPasteboardOutcomeProvider?.invoke() ?: when {
            rawText == null -> SystemPasteboardReadOutcome.Blocked
            extractCleanedText(listOf(rawText), null) != null ->
                SystemPasteboardReadOutcome.Found(extractCleanedText(listOf(rawText), null)!!)
            else -> SystemPasteboardReadOutcome.EmptyContent
        }
        val fallback = resolveFallbackHostText(changedWhileActive)
        applySystemPasteboardReadOutcome(outcome, changeCount = currentCount, fallbackHostText = fallback)
    }

    private fun resolveExactActiveHostSelectionOrCut(): String? {
        val current = currentHostSelectedText
        if (current != null && current.trim().isNotEmpty()) return current
        val nowMs = System.currentTimeMillis()
        val recentSelected = lastNonEmptyHostSelectedText
        if (recentSelected != null &&
            nowMs - lastNonEmptyHostSelectedAtMs < 6_000L &&
            recentSelected.trim().isNotEmpty()
        ) {
            return recentSelected
        }
        val diff = lastHostContextShrinkDiff
        if (diff != null &&
            nowMs - lastHostContextShrinkAtMs < 3_000L &&
            diff.trim().isNotEmpty()
        ) {
            return diff
        }
        return null
    }

    private fun resolveFallbackHostText(changedWhileActive: Boolean): String? {
        resolveExactActiveHostSelectionOrCut()?.let { return it }
        if (changedWhileActive) {
            val trimmed = currentHostFullContext.trim()
            if (trimmed.isNotEmpty() && trimmed.length <= 200) {
                return currentHostFullContext
            }
        }
        return null
    }

    val latestString: String?
        get() {
            val first = items.firstOrNull()?.text?.trim()
            if (!first.isNullOrEmpty()) return first
            val firstPinned = pinnedItems.firstOrNull()?.text?.trim()
            if (!firstPinned.isNullOrEmpty()) return firstPinned
            return null
        }

    private fun persist() {
        try {
            store.setBytes(STORAGE_KEY, json.encodeToString(items).encodeToByteArray())
            store.setBytes(PINNED_STORAGE_KEY, json.encodeToString(pinnedItems).encodeToByteArray())
            val nextCounter = store.getInt(NaviSettingsKey.clipboardCounter, 0) + 1
            store.setInt(NaviSettingsKey.clipboardCounter, nextCounter)
            lastLoadedClipboardCounter = nextCounter
        } catch (_: Throwable) {}
    }

    companion object {
        const val STORAGE_KEY = "navi.clipboardHistory"
        const val PINNED_STORAGE_KEY = "navi.clipboardPinned"
        const val LAST_RECORDED_CHANGE_COUNT_KEY = "navi.clipboardLastChangeCount"
        const val LAST_ATTEMPTED_CHANGE_COUNT_KEY = "navi.clipboardLastAttemptedChangeCount"
        const val MAX_ITEMS = 30
        private val json = Json { ignoreUnknownKeys = true }

        @Volatile
        var systemPasteboardProvider: (() -> String?)? = null

        @Volatile
        var systemPasteboardOutcomeProvider: (() -> SystemPasteboardReadOutcome)? = null

        @Volatile
        var systemPasteboardMetadataProvider: (() -> PasteboardMetadata?)? = null

        val shared: ClipboardHistoryStore by lazy { ClipboardHistoryStore() }

        fun cleanPasteboardString(raw: String): String =
            raw.replace("\uFFFC", "")

        fun extractCleanedText(
            strings: List<String>?,
            urls: List<String>?,
            itemStrings: List<String> = emptyList()
        ): String? {
            if (!strings.isNullOrEmpty()) {
                val nonEmpty = strings.map(::cleanPasteboardString).filter { it.trim().isNotEmpty() }
                if (nonEmpty.isNotEmpty()) {
                    return if (nonEmpty.size == 1) nonEmpty[0] else nonEmpty.joinToString("\n")
                }
            }
            if (!urls.isNullOrEmpty()) {
                val nonEmptyUrls = urls.filter { it.trim().isNotEmpty() }
                if (nonEmptyUrls.isNotEmpty()) {
                    return if (nonEmptyUrls.size == 1) nonEmptyUrls[0] else nonEmptyUrls.joinToString("\n")
                }
            }
            if (itemStrings.isNotEmpty()) {
                val cleanedItems = itemStrings.map(::cleanPasteboardString).filter { it.trim().isNotEmpty() }
                if (cleanedItems.isNotEmpty()) {
                    return cleanedItems[0]
                }
            }
            return null
        }

        internal fun removedSubstring(from: String, to: String): String? {
            val oldCps = from.toCodePointStrings()
            val newCps = to.toCodePointStrings()
            if (oldCps.size <= newCps.size) return null
            var prefixLen = 0
            while (prefixLen < newCps.size && oldCps[prefixLen] == newCps[prefixLen]) {
                prefixLen++
            }
            var suffixLen = 0
            while (suffixLen < (newCps.size - prefixLen) &&
                oldCps[oldCps.size - 1 - suffixLen] == newCps[newCps.size - 1 - suffixLen]
            ) {
                suffixLen++
            }
            if (prefixLen + suffixLen != newCps.size) return null
            val removedStart = prefixLen
            val removedEnd = oldCps.size - suffixLen
            if (removedEnd <= removedStart) return null
            return oldCps.subList(removedStart, removedEnd).joinToString("")
        }
    }
}
