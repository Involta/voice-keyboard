package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EmojiCatalogTest {
    private val sample = """
        # group: Smileys & Emotion
        # subgroup: face-smiling
        1F600                                                  ; fully-qualified     # 😀 E1.0 grinning face
        263A FE0F                                              ; fully-qualified     # ☺️ E0.6 smiling face
        263A                                                   ; unqualified         # ☺ E0.6 smiling face
        # group: People & Body
        1F44B                                                  ; fully-qualified     # 👋 E0.6 waving hand
        1F44B 1F3FB                                            ; fully-qualified     # 👋🏻 E1.0 waving hand: light skin tone
        # group: Component
        1F3FB                                                  ; component           # 🏻 E1.0 light skin tone
    """.trimIndent()

    @Test
    fun keepsFullyQualifiedWithoutTonesAndComponents() {
        val groups = EmojiCatalog.parse(sample.lineSequence())
        assertEquals(listOf("Smileys & Emotion", "People & Body"), groups.map { it.key })
        assertEquals(listOf("😀", "☺️"), groups[0].items)
        assertEquals(listOf("👋"), groups[1].items)
        assertEquals("Смайлы", groups[0].title)
    }

    @Test
    fun parsesShippedUnicodeFile() {
        val f = listOf("../app/src/main/assets/emoji-test.txt", "app/src/main/assets/emoji-test.txt").map { File(it) }.first { it.isFile }
        val groups = EmojiCatalog.parse(f.readLines().asSequence())
        assertEquals(9, groups.size)
        assertTrue(groups.sumOf { it.items.size } > 1500)
        assertFalse(groups.flatMap { it.items }.any { s -> s.codePoints().anyMatch { it in 0x1F3FB..0x1F3FF } })
        assertTrue("😀" in groups.first().items)
    }
}
