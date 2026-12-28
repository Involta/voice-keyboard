package com.involta.voice.words

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Таблица отладки 335 меняет только вывод: автозамена и порядок подсказок — как в сборке 334 (HEAD 2dade19f4c)
 * со словарём v26. Эталон debug335-decisions.tsv снят до правок; снять заново — VOICELAB_DUMP335=1.
 */
class Decisions335Test {
    @Test
    fun sameAs334() {
        assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val now = Debug335Set.cases.map { Debug335Set.decision(it) }
        if (System.getenv("VOICELAB_DUMP335") != null) { File("src/test/resources/debug335-decisions.tsv").writeText(now.joinToString("\n", postfix = "\n")); return }
        val want = Decisions335Test::class.java.getResource("/debug335-decisions.tsv")!!.readText().lines().filter { it.isNotEmpty() }
        val diff = want.zip(now).filter { it.first != it.second }
        assertTrue("${now.size} из ${want.size}, разошлись ${diff.size}:\n" + diff.take(20).joinToString("\n") { "${it.first}\n  → ${it.second}" }, want.size == now.size && diff.isEmpty())
        println("сверено ${now.size}")
    }
}
