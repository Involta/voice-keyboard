package com.involta.voice.words

import com.involta.voice.keys.Lang
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Набор слов таблицы отладки 335 (debug335-words.tsv: слова макетов, check-400-words и дополнения) и
 * касания к ним: по серединам клавиш, сдвиг вниз, к правому и левому краю, альбомная раскладка.
 */
internal object Debug335Set {
    data class Case(val lang: Lang, val typed: String, val shift: String, val touches: List<Touch?>?)

    private fun load(f: File?) = f?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    val ru: WordDict? by lazy { load(lockedDict("main_ru.dict")) }
    val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }

    fun rects(lang: Lang, land: Boolean = false): KeyRects = when {
        land -> if (lang == Lang.EN) KeyRects.LAND_EN else KeyRects.LAND
        else -> if (lang == Lang.EN) KeyRects.PHONE_EN else KeyRects.PHONE
    }

    fun suggester(lang: Lang, land: Boolean = false, user: List<String> = emptyList(), learned: Learned? = null) =
        Suggester(if (lang == Lang.EN) en!! else ru!!, keys = { rects(lang, land) }, lang = lang, userWords = { user }, learned = { learned })

    val SHIFTS = listOf("середина", "ниже", "правее", "левее", "альбом")

    /** Касания слова со сдвигом [shift]; символа нет на листе — середины клавиш (null). */
    fun touches(typed: String, lang: Lang, shift: String): List<Touch?>? {
        val r = rects(lang, shift == "альбом")
        return typed.map { c ->
            val k = r.of(TouchKeys.base(c.lowercaseChar())) ?: return@map null
            touchOn(c, if (shift == "правее") (k.right - k.left) * 0.45f else if (shift == "левее") -(k.right - k.left) * 0.45f else 0f,
                if (shift == "ниже") (k.bottom - k.top) * 0.3f else 0f, r)
        }.takeIf { l -> l.none { it == null } }
    }

    val cases: List<Case> by lazy {
        val lines = Debug335Set::class.java.getResource("/debug335-words.tsv")!!.readText().lines().filter { it.isNotEmpty() }
        lines.flatMap { l ->
            val (tag, w) = l.split('\t')
            val lang = if (tag == "en") Lang.EN else Lang.RU
            SHIFTS.map { Case(lang, w, it, touches(w, lang, it)) }
        }
    }

    /** Что ставит пробел и порядок подсказок — строкой. */
    fun decision(c: Case): String {
        val s = suggester(c.lang, c.shift == "альбом").suggest(c.typed, null, c.touches)
        return listOf(c.lang.tag, c.typed, c.shift, s.autocorrect ?: "-", s.left ?: "-", s.middle ?: "-", s.right ?: "-", s.bySpace.toString()).joinToString("\t")
    }
}
