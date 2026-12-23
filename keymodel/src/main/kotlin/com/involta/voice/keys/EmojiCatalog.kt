package com.involta.voice.keys

/** Группа эмодзи для панели. */
data class EmojiGroup(val key: String, val title: String, val icon: String, val items: List<String>)

/**
 * Разбор emoji-test.txt (данные Unicode, UTS #51): только полностью квалифицированные эмодзи,
 * без группы «Component» и без вариантов с тоном кожи. Порядок — как в файле (порядок CLDR).
 */
object EmojiCatalog {
    private val titles = mapOf(
        "Smileys & Emotion" to ("Смайлы" to "😀"),
        "People & Body" to ("Люди" to "👋"),
        "Animals & Nature" to ("Природа" to "🐻"),
        "Food & Drink" to ("Еда" to "🍔"),
        "Travel & Places" to ("Места" to "🚗"),
        "Activities" to ("Занятия" to "⚽"),
        "Objects" to ("Предметы" to "💡"),
        "Symbols" to ("Символы" to "❤️"),
        "Flags" to ("Флаги" to "🏁"),
    )

    private val skinTones = 0x1F3FB..0x1F3FF

    fun parse(lines: Sequence<String>): List<EmojiGroup> {
        val groups = LinkedHashMap<String, MutableList<String>>()
        var group: String? = null
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("# group:")) {
                group = line.removePrefix("# group:").trim()
                continue
            }
            if (line.isEmpty() || line.startsWith("#")) continue
            val g = group ?: continue
            if (g == "Component") continue
            val semi = line.indexOf(';')
            val hash = line.indexOf('#')
            if (semi < 0 || hash < semi) continue
            if (line.substring(semi + 1, hash).trim() != "fully-qualified") continue
            val codes = line.substring(0, semi).trim().split(' ').filter { it.isNotEmpty() }
                .map { it.toIntOrNull(16) ?: return@map -1 }
            if (codes.any { it < 0 || it in skinTones }) continue
            val emoji = buildString { codes.forEach { appendCodePoint(it) } }
            groups.getOrPut(g) { mutableListOf() }.add(emoji)
        }
        return groups.map { (k, items) ->
            val (title, icon) = titles[k] ?: (k to (items.firstOrNull() ?: "?"))
            EmojiGroup(k, title, icon, items)
        }
    }
}
