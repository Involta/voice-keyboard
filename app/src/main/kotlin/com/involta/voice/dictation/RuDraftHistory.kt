package com.involta.voice.dictation

/**
 * История правок черновика для «↶ ↷». Правки, идущие подряд быстрее [coalesceMs], сливаются в
 * один шаг (иначе отмена шла бы по букве).
 */
class RuDraftHistory(private val coalesceMs: Long = 800) {
    data class Entry(val text: String, val cursor: Int)

    private val items = arrayListOf(Entry("", 0))
    private var index = 0
    private var lastAt = 0L

    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < items.size - 1

    /** Новое состояние после правки пользователя. */
    fun record(text: String, cursor: Int, now: Long) {
        if (text == items[index].text) {
            items[index] = Entry(text, cursor)
            return
        }
        while (items.size - 1 > index) items.removeAt(items.size - 1)
        if (index > 0 && now - lastAt < coalesceMs) {
            items[index] = Entry(text, cursor)
        } else {
            items.add(Entry(text, cursor))
            index++
        }
        lastAt = now
    }

    /** Отдельный шаг (итог диктовки, вставка из буфера) — не сливается с соседними. */
    fun push(text: String, cursor: Int) {
        if (text == items[index].text) return
        while (items.size - 1 > index) items.removeAt(items.size - 1)
        items.add(Entry(text, cursor))
        index++
        lastAt = 0
    }

    fun undo(): Entry? {
        if (!canUndo) return null
        index--
        lastAt = 0
        return items[index]
    }

    fun redo(): Entry? {
        if (!canRedo) return null
        index++
        lastAt = 0
        return items[index]
    }
}
