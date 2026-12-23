package com.involta.voice.morph

import com.involta.voice.morph.MorphDict.Form
import com.involta.voice.morph.MorphDict.Tag

/**
 * Другие формы того же слова (для барабана). Первыми — согласованные с соседним словом
 * (предлог → падеж, прилагательное ↔ существительное: род, число, падеж), дальше по частоте
 * [freq] (частота формы в словаре подсказок; 0 — нет). Каждая форма один раз; подпись — окончание
 * «-ой» от общей основы всех форм или слово целиком, если общей основы нет (шёл / шла).
 */
class Endings(private val dict: MorphDict, private val freq: (String) -> Int) {

    /** Вариант: слово целиком (в регистре исходного) и подпись в меню. */
    data class Option(val word: String, val label: String)

    /** [options] по порядку: первые [TOP] — верхний ряд. */
    data class Menu(val word: String, val options: List<Option>) {
        val top: List<Option> get() = options.take(TOP)
        val rest: List<Option> get() = options.drop(TOP)
    }

    /** Меню для [word]; [previous] и [next] — соседние слова (для согласования). null — слова нет в словаре или других форм нет. */
    fun menu(word: String, previous: String? = null, next: String? = null): Menu? {
        val lw = word.lowercase()
        val parses = dict.parse(lw)
        if (parses.isEmpty()) return null
        val prev = previous?.let(::clean)?.lowercase()
        val nxt = next?.let(::clean)?.lowercase()

        // Лексемы (парадигма + основа) по группам частей речи; выбирается одна группа.
        val lexemes = LinkedHashMap<String, Lexeme>()
        for (p in parses) {
            val forms = dict.forms(p)
            if (forms.isEmpty()) continue
            val tag = dict.tag(p)
            val key = "${p.paradigm}:${forms[0].word}"
            val lex = lexemes.getOrPut(key) { Lexeme(group(tag.pos), forms, ArrayList()) }
            lex.ownTags.add(tag)
        }
        if (lexemes.isEmpty()) return null
        val prepCases = prev?.let { PREPOSITIONS[it] }
        val wantsNominal = prepCases != null || prev?.let { isAdjective(it) } == true
        val chosen = lexemes.values.groupBy { it.group }.entries.maxByOrNull { (g, ls) ->
            val bonus = if (wantsNominal && (g == "NOUN" || g == "ADJF")) 1_000_000 else 0
            bonus + ls.maxOf { l -> freq(l.forms[0].word) }
        }!!.value

        val current = chosen.flatMap { it.ownTags }
        val forms = chosen.flatMap { l -> l.forms.filter { f -> group(f.tag.pos) == l.group } }
            // Без редких вариантов (кнопкою, отображенье) и превосходной степени (новейший), если слово не такое.
            .filter { f -> f.word.equals(lw, ignoreCase = true) ||
                (f.tag.grammemes.none { it.startsWith("V-") } && (!f.tag.has("Supr") || current.any { it.has("Supr") })) }

        val agreed = agree(forms, current, prev, nxt, prepCases)
        // Одна форма — один раз; «е» и «ё» не различаются (еще = ещё).
        val seen = HashSet<String>()
        seen.add(yo(lw))
        val ordered = ArrayList<String>()
        for (w in agreed) if (seen.add(yo(w))) ordered.add(w)
        val byFreq = forms.map { it.word }.distinct().filter { yo(it) !in seen }
            .withIndex().sortedWith(compareByDescending<IndexedValue<String>> { freq(it.value) }.thenBy { it.index }).map { it.value }
        ordered.addAll(byFreq)
        val options = ordered.take(MAX_OPTIONS)
        if (options.isEmpty()) return null

        val stem = commonPrefix(options + lw)
        val useEndings = stem.length >= 3 || (stem.length >= 2 && stem.length * 2 >= lw.length)
        return Menu(word, options.map { w ->
            val rest = w.substring(stem.length)
            Option(matchCase(w, word), if (useEndings && rest.isNotEmpty()) "-$rest" else matchCase(w, word))
        })
    }

    private class Lexeme(val group: String, val forms: List<Form>, val ownTags: MutableList<Tag>)

    /** Формы, согласованные с соседом, по порядку предпочтения. */
    private fun agree(forms: List<Form>, current: List<Tag>, prev: String?, next: String?, prepCases: List<String>?): List<String> {
        val pos = current.firstOrNull()?.pos ?: return emptyList()
        val number = current.firstNotNullOfOrNull { it.number }
        val nominal = group(pos) == "NOUN" || group(pos) == "ADJF" || pos == "PRTF" || pos == "NPRO" || pos == "NUMR"
        if (!nominal) return emptyList()
        // Существительное после прилагательного; прилагательное рядом с существительным.
        val partner: List<Tag> = when (group(pos)) {
            "NOUN" -> prev?.let { p -> dict.parse(p).map(dict::tag).filter { it.pos == "ADJF" || it.pos == "PRTF" } }.orEmpty()
            "ADJF", "PRTF" -> (next?.let(::nouns).orEmpty()).ifEmpty { prev?.let(::nouns).orEmpty() }
            else -> emptyList()
        }
        if (partner.isNotEmpty()) {
            val currentCase = current.mapNotNull { it.case }
            val combos = partner.sortedByDescending { (if (it.number == number) 2 else 0) + (if (it.case in currentCase) 1 else 0) }
            for (t in combos) {
                val hit = forms.firstOrNull { f -> fits(f.tag, t) }
                if (hit != null) return listOf(hit.word)
            }
        }
        if (prepCases != null) {
            val out = ArrayList<String>()
            for (case in prepCases) {
                val inCase = forms.filter { it.tag.case == case }
                (inCase.firstOrNull { it.tag.number == number } ?: inCase.firstOrNull())?.let { out.add(it.word) }
            }
            return out
        }
        return emptyList()
    }

    private fun nouns(w: String): List<Tag> = dict.parse(w).map(dict::tag).filter { it.pos == "NOUN" }

    /** Форма [form] согласуется с соседом [t]: падеж, число, род в единственном, одушевлённость в вин. падеже. */
    private fun fits(form: Tag, t: Tag): Boolean {
        if (form.case == null || form.case != t.case || form.number != t.number) return false
        if (t.number == "sing" && form.gender != null && t.gender != null && form.gender != t.gender) return false
        if (form.case == "accs") {
            if (form.has("anim") && t.has("inan") || form.has("inan") && t.has("anim")) return false
        }
        return true
    }

    private fun isAdjective(w: String) = dict.parse(w).any { val p = dict.tag(it).pos; p == "ADJF" || p == "PRTF" }

    companion object {
        /** Верхний ряд меню. */
        const val TOP = 5
        /** Больше вариантов не показывается (всё меню видно без прокрутки). */
        const val MAX_OPTIONS = 25

        /** Предлоги и падежи после них, по порядку предпочтения. */
        val PREPOSITIONS: Map<String, List<String>> = buildMap {
            for (p in listOf("в", "во", "на")) put(p, listOf("loct", "accs"))
            for (p in listOf("с", "со")) put(p, listOf("ablt", "gent"))
            for (p in listOf("о", "об", "обо", "при")) put(p, listOf("loct"))
            for (p in listOf("к", "ко", "по")) put(p, listOf("datv"))
            for (p in listOf("у", "от", "ото", "из", "изо", "до", "без", "безо", "для", "около", "после", "возле",
                "кроме", "среди", "вокруг", "мимо", "из-за", "из-под", "против", "вместо", "ради", "вдоль",
                "напротив", "сверх", "внутри", "вне", "позади", "вблизи")) put(p, listOf("gent"))
            for (p in listOf("за", "под", "подо")) put(p, listOf("ablt", "accs"))
            for (p in listOf("над", "надо", "перед", "передо", "между")) put(p, listOf("ablt"))
            for (p in listOf("про", "через", "сквозь")) put(p, listOf("accs"))
        }

        /** Группа частей речи, внутри которой показываются формы. */
        fun group(pos: String): String = when (pos) {
            "ADJF", "ADJS" -> "ADJF"
            "VERB", "INFN" -> "VERB"
            else -> pos
        }

        private fun yo(w: String) = w.replace('ё', 'е')

        private fun clean(w: String): String = w.trim { !it.isLetterOrDigit() && it != '-' }

        fun commonPrefix(words: List<String>): String {
            if (words.isEmpty()) return ""
            var n = words.minOf { it.length }
            for (w in words) while (n > 0 && !w.regionMatches(0, words[0], 0, n)) n--
            return words[0].substring(0, n)
        }

        /** Регистр как у [like]: всё заглавными (больше одной буквы), с заглавной или как есть. */
        fun matchCase(w: String, like: String): String = when {
            like.length > 1 && like.all { !it.isLetter() || it.isUpperCase() } -> w.uppercase()
            like.firstOrNull()?.isUpperCase() == true -> w.replaceFirstChar { it.uppercaseChar() }
            else -> w
        }
    }
}
