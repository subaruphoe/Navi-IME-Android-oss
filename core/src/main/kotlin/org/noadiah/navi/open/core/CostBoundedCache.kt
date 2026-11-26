package org.noadiah.navi.open.core

import kotlin.math.max

/**
 * 以「成本」（如詞條數）而非鍵數限制大小的快取。
 *
 * 按總成本計，超出預算就整體清空（簡單且無額外簿記），防止單音節大查詢累積導致鍵盤記憶體暴漲。
 */
class CostBoundedCache<Value>(val budget: Int) {
    private data class Entry<V>(val value: V, val cost: Int)

    private val storage = HashMap<String, Entry<Value>>()

    var totalCost: Int = 0
        private set

    val count: Int
        get() = storage.size

    operator fun get(key: String): Value? = storage[key]?.value

    fun set(value: Value, forKey: String, cost: Int) {
        val normalizedCost = max(1, cost)
        val old = storage.remove(forKey)
        if (old != null) {
            totalCost -= old.cost
        }
        if (totalCost + normalizedCost > budget) {
            storage.clear()
            totalCost = 0
        }
        storage[forKey] = Entry(value, normalizedCost)
        totalCost += normalizedCost
    }

    operator fun set(key: String, cost: Int, value: Value) {
        set(value, forKey = key, cost = cost)
    }

    fun removeAll() {
        storage.clear()
        totalCost = 0
    }
}
