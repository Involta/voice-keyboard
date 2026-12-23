package com.involta.voice.keys

/** Недавние: последнее — первым, без повторов, не больше [limit]. */
class RecentList(private val limit: Int = 32, initial: List<String> = emptyList()) {
    private val items = ArrayList(initial.distinct().take(limit))

    val list: List<String> get() = items.toList()

    fun push(item: String) {
        items.remove(item)
        items.add(0, item)
        while (items.size > limit) items.removeAt(items.size - 1)
    }
}
