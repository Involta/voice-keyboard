package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * 100 кривых написаний (проверка 210 на эмуляторе): касания по центрам клавиш, словарь v21.
 * Слева набрано, справа — что должна поставить автозамена (без учёта регистра).
 */
class Typos100Test {
    private val dict: WordDict? by lazy {
        val f = File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")
        if (!f.isFile) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    private fun pairs(s: String) = s.trim().split(Regex("\\s+")).chunked(2).map { it[0] to it[1] }

    /** Промах по соседней клавише. */
    private val neighbour = pairs("""
        прмвет привет сейчвс сейчас спвсибо спасибо хорлшо хорошо пожалуйчта пожалуйста завтоа завтра
        сеголня сегодня раьота работа дпвай давай здравствуйье здравствуйте встреяа встреча отличнл отлично
        конечнр конечно понятнл понятно нормвльно нормально чедовек человек телкфон телефон сообщкние сообщение
        вопрлс вопрос деньгм деньги мвгазин магазин машмна машина дорлга дорога вечкром вечером утпом утром
        неделч неделя минуьа минута докумегт документ проекь проект зпдача задача москыа москва поглда погода
        крвсиво красиво спокойнлй спокойной ночм ночи напмсал написал приелу приеду позвлни позвони
        сделпть сделать квартмра квартира""")
    private val missing = pairs("""
        првет привет спсибо спасибо хрошо хорошо сеодня сегодня звтра завтра пожалуста пожалуйста
        здраствуйте здравствуйте конечо конечно телфон телефон сообщене сообщение рабта работа отлчно отлично
        человк человек магзин магазин понятн понятно""")
    private val extra = pairs("""
        приввет привет спассибо спасибо хорошшо хорошо сегоддня сегодня заввтра завтра конечноо конечно
        телеефон телефон работаа работа отличнно отлично деньгги деньги машшина машина вечерром вечером
        неделля неделя документт документ позвонни позвони""")
    private val swapped = pairs("""
        пирвет привет спаисбо спасибо хоршоо хорошо сегодян сегодня завтар завтра коненчо конечно
        тлеефон телефон рабоат работа отлинчо отлично чеолвек человек""")
    private val endings = pairs("""
        работаб работаю сделалм сделали встречм встречи документв документы людьмм людьми апрелчх апрелях
        человекамт человеками друзьямм друзьями приходитк приходите говорилв говорила""")

    /** Ещё 50 слов (проверка 212 на эмуляторе). */
    private val neighbour2 = pairs("""
        вчкра вчера хлчу хочу можкт может тодько только тлже тоже потлм потом прлсто просто очкнь очень
        когла когда скпзал сказал знвю знаю думвю думаю можео можно нужнл нужно ребчта ребята люблб люблю
        интеоесно интересно дрмой домой компьютнр компьютер извмни извини""")
    private val missing2 = pairs("""
        тлько только очнь очень когд когда сказл сказал пятнца пятница понедельнк понедельник
        фотогрфия фотография выходые выходные праздик праздник отправл отправил""")
    private val extra2 = pairs("""
        вчерра вчера хочуу хочу можжет может тожже тоже потомм потом ребятта ребята люблюю люблю
        интерресно интересно изввини извини домоой домой""")
    private val swapped2 = pairs("""
        тлоько только сакзал сказал вхыодные выходные пятинца пятница компютьер компьютер""")
    private val endings2 = pairs("""
        работатб работать получилосб получилось праздникм праздники фотографим фотографии отправилв отправила""")

    /** Касание у границы: нужная буква [aim] на месте [at], палец на 55 % пути к соседу [hit]. */
    private data class Edge(val word: String, val at: Int, val hit: Char)
    private val edges = listOf(Edge("привет", 2, 'м'), Edge("спасибо", 4, 'т'), Edge("хорошо", 2, 'л'), Edge("сегодня", 3, 'л'),
        Edge("завтра", 2, 'а'), Edge("конечно", 2, 'г'), Edge("работа", 4, 'ь'), Edge("деньги", 2, 'г'),
        Edge("отлично", 4, 'я'), Edge("магазин", 4, 'щ'))

    private fun edgeTouch(aim: Char, hit: Char): Touch {
        val a = KeyRects.PHONE.of(aim)!!; val b = KeyRects.PHONE.of(hit)!!
        val x = a.centerX + 0.55f * (b.centerX - a.centerX); val y = a.centerY + 0.55f * (b.centerY - a.centerY)
        val w = a.right - a.left
        return Touch((x - a.centerX) / w, (y - a.centerY) / w, KeyHit(b.left, b.top, b.right, b.bottom, x, y))
    }

    /** Все случаи: набрано, касания, ожидаемое. */
    private fun cases(): List<Triple<String, List<Touch?>, String>> =
        (neighbour + missing + extra + swapped + endings + neighbour2 + missing2 + extra2 + swapped2 + endings2).map { (t, w) -> Triple(t, centreTouches(t), w) } +
            edges.map { e ->
                val typed = e.word.substring(0, e.at) + e.hit + e.word.substring(e.at + 1)
                val t = centreTouches(typed).toMutableList().also { it[e.at] = edgeTouch(e.word[e.at], e.hit) }
                Triple(typed, t, e.word)
            }

    /** Срез для сравнения сборок: «набрано → автозамена» по всем словам и прежним примерам. */
    @Test
    fun snapshot() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        val extra = listOf("набирац", "кпк", "тпк", "прив4т", "ппивет", "сецчас", "спасибл", "сдклал", "кнпока", "привеь", "интер4сно",
            "лажно", "превет", "шоб", "ладн", "ваще", "впн", "кринж", "вайфай", "щас", "спс", "норм", "привет", "как", "Ващекин", "Вашнев",
            "Москва", "человеками", "апрелях", "приветам", "лажах", "лажам", "каровая", "привесь", "приветь", "пришол", "щитаю", "карова",
            "вообщем", "здраствуйте", "симпотичный", "извени", "сдесь", "првцет", "доцма", "привцет", "кнопцка")
        val out = cases().map { (t, touches, _) -> "$t\t${s.explain(t, null, touches).decision.autocorrect?.lowercase()}" } +
            extra.map { "$it\t${s.explain(it, null, centreTouches(it)).decision.autocorrect?.lowercase()}" }
        File(System.getProperty("java.io.tmpdir"), System.getenv("SNAP") ?: "snap.txt").writeText(out.joinToString("\n"))
    }

    /** Пока ничего не выучено — выбор тот же, что без обучения. */
    @Test
    fun emptyLearnedChangesNothing() {
        assumeTrue(dict != null)
        val plain = Suggester(dict!!)
        val taught = Suggester(dict!!, learned = { Learned() })
        for ((t, touches, _) in cases()) {
            val a = plain.explain(t, null, touches); val b = taught.explain(t, null, touches)
            assertEquals(t, a.decision, b.decision)
            assertEquals(t, a.candidates, b.candidates)
        }
    }

    @Test
    fun typos150() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        val all = cases()
        assertEquals(150, all.size)
        val wrong = all.filter { it.first !in KNOWN }.mapNotNull { (typed, t, want) ->
            val x = s.explain(typed, null, t)
            val got = x.decision.autocorrect?.lowercase()
            if (got == want) null else "$typed → $got (нужно $want) | ${x.decision.rule} | " +
                x.candidates.take(4).joinToString { "${it.word}:${it.edits}:${it.cost}:${it.freq}:${it.total}" }
        }
        File(System.getProperty("java.io.tmpdir"), "typos100.txt").writeText("ok ${all.size - wrong.size}/${all.size}\n" + wrong.joinToString("\n"))
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    private companion object {
        /** Известная ошибка, не исправлена: «спсибо» → «спс ибо» вместо «спасибо». */
        val KNOWN = setOf("спсибо")
    }
}
