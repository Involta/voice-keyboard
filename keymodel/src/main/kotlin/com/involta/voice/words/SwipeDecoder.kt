package com.involta.voice.words

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** Точка пути свайп-ввода: dp от левого верхнего угла поля клавиш; [t] — время события, мс. */
data class SwipePoint(val x: Float, val y: Float, val t: Long = 0L)

/**
 * Свайп-ввод: слово по пути пальца, проведённого по буквам без отрыва. Путь сравнивается с
 * ломаной по центрам букв слова: буквы слова должны по порядку оказаться рядом с путём
 * ([letterErr]), а путь — рядом с ломаной ([cover]). Из близких по цене слов выбирается более
 * частое. Дерево словаря обходится в ширину с лучом: на каждом числе букв остаются [BEAM]
 * самых близких к пути префиксов, ветка с буквой далеко от пути дальше не идёт.
 */
class SwipeDecoder(private val dict: WordDict) {
    /** Найденное слово: [cost] — цена (меньше — лучше), [freq] — частота словаря. */
    data class Match(val word: String, val freq: Int, val cost: Float)

    /**
     * Слова к пути [points] на раскладке [rects]; [userWords] («Словарь») участвуют наравне со
     * словарём. Не больше [limit] слов, лучшие первыми.
     */
    fun decode(points: List<SwipePoint>, rects: KeyRects, userWords: Collection<String> = emptyList(), limit: Int = 5): List<Match> {
        val path = Path.of(points) ?: return emptyList()
        val geom = Geometry(path, rects)
        if (geom.letterCount == 0) return emptyList()
        val found = HashMap<String, Match>()
        fun keep(m: Match) {
            val key = m.word.lowercase()
            val old = found[key]
            if (old == null || m.cost < old.cost) found[key] = m
        }
        var budget = BUDGET
        class State(
            val parent: State?, val node: WordDict.TrieNode, val pos: Int, val sum: Float, val poly: Float,
            val len: Int, val first: FloatArray, val last: FloatArray, val key: Float,
        )
        class Cand(val state: State, val cheap: Float)
        val cands = ArrayList<Cand>()
        fun expand(parent: State?, nodes: List<WordDict.TrieNode>): List<State> {
            val out = ArrayList<State>(nodes.size)
            for (node in nodes) {
                if (budget <= 0) break
                budget--
                var pos = parent?.pos ?: 0
                var sum = parent?.sum ?: 0f
                var poly = parent?.poly ?: 0f
                var l = parent?.len ?: 0
                var first: FloatArray? = parent?.first
                var last: FloatArray? = parent?.last
                var ok = true
                for (ch in node.text) {
                    val c = ch.lowercaseChar()
                    val ctr = geom.center(c)
                    if (ctr == null) { ok = false; break }
                    // Первая буква — на клавише, с которой начали: далеко от начала пути — мимо.
                    if (l == 0) {
                        if (geom.startErr(ctr) > START_MAX) { ok = false; break }
                        first = ctr
                    } else {
                        val dx = ctr[0] - last!![0]
                        val dy = ctr[1] - last!![1]
                        poly += sqrt(dx * dx + dy * dy)
                    }
                    val m = geom.match(c, pos)
                    if (m == null) { ok = false; break }
                    pos = m.first
                    sum += m.second
                    l++
                    last = ctr
                    if (l > MAX_LETTERS || sum > l * MAX_AVG) { ok = false; break }
                }
                if (!ok) continue
                val st = State(parent, node, pos, sum, poly, l, first!!, last!!, sum / l - PROGRESS_W * pos / geom.path.size)
                if (node.suggestable && l >= 2) {
                    // Быстрый отбор без обхода пути: полную цену считаем только избранным.
                    val startErr = geom.startErr(first)
                    val endErr = geom.endErr(last)
                    val err = sum / l
                    if (startErr <= START_MAX && endErr <= END_MAX && err <= LETTER_MAX) {
                        val cheap = err + geom.ends(startErr, endErr) + geom.lenPen(poly, l) - FREQ_W * node.freq
                        cands.add(Cand(st, cheap))
                    }
                }
                out.add(st)
            }
            return out
        }
        // Луч по участкам пути: префиксы делятся по тому, где они идут по пути, и в каждом
        // участке остаются лучшие. Правильная ветка не вытесняется пачкой чужих совпадений,
        // идущих по другому отрезку пути.
        fun prune(states: List<State>): List<State> {
            if (states.size <= BEAM) return states.sortedBy { it.key }
            val buckets = Array(BUCKETS) { ArrayList<State>() }
            for (s in states) {
                val b = (s.pos.toLong() * BUCKETS / geom.path.size).toInt().coerceIn(0, BUCKETS - 1)
                buckets[b].add(s)
            }
            val per = (BEAM + BUCKETS - 1) / BUCKETS
            val out = ArrayList<State>(BEAM)
            for (b in buckets) {
                b.sortBy { it.key }
                out.addAll(b.take(per))
            }
            return out.sortedBy { it.key }
        }
        var frontier = prune(expand(null, dict.rootNodes()))
        var depth = 0
        while (frontier.isNotEmpty() && depth++ < MAX_LETTERS) {
            val next = ArrayList<State>()
            for (s in frontier) {
                if (budget <= 0) break
                if (s.len < MAX_LETTERS && s.node.children >= 0) next.addAll(expand(s, s.node.next))
            }
            frontier = prune(next)
        }
        // Слово и центры букв — по цепочке состояний, только для избранных кандидатов.
        fun materials(st: State): Pair<String, List<FloatArray>> {
            val parts = ArrayList<State>()
            var cur: State? = st
            while (cur != null) { parts.add(cur); cur = cur.parent }
            val word = StringBuilder()
            val centers = ArrayList<FloatArray>(st.len)
            for (i in parts.indices.reversed()) {
                for (ch in parts[i].node.text) {
                    word.append(ch)
                    centers.add(geom.center(ch.lowercaseChar())!!)
                }
            }
            return word.toString() to centers
        }
        // Личные слова «Словаря» — как частые.
        for (raw in userWords) {
            val w = raw.trim()
            if (w.length < 2 || w.length > MAX_LETTERS || w.any { !it.isLetter() }) continue
            var pos = 0
            var sum = 0f
            val centers = ArrayList<FloatArray>(w.length)
            var ok = true
            for ((i, ch) in w.withIndex()) {
                val c = ch.lowercaseChar()
                val ctr = geom.center(c)
                if (ctr == null) { ok = false; break }
                if (i == 0 && geom.pointDist(ctr, geom.path.xs[0], geom.path.ys[0]) > START_MAX) { ok = false; break }
                val m = geom.match(c, pos)
                if (m == null) { ok = false; break }
                pos = m.first
                sum += m.second
                centers.add(ctr)
            }
            if (ok) geom.score(USER_FREQ, w, centers, sum, pos)?.let(::keep)
        }
        // Полная цена (с обходом пути) — только лучшим кандидатам по быстрой оценке.
        for (c in cands.sortedBy { it.cheap }.take(CANDIDATES)) {
            val st = c.state
            val (word, centers) = materials(st)
            geom.score(st.node.freq, word, centers, st.sum, st.pos)?.let(::keep)
        }
        return found.values.sortedWith(compareBy<Match> { it.cost }.thenByDescending { it.freq }).take(limit)
    }

    /** Геометрия пути: равномерные точки и совпадения букв с путём. */
    private class Geometry(val path: Path, rects: KeyRects) {
        private val m = path.size
        private val xs = path.xs
        private val ys = path.ys
        private val centers = HashMap<Char, FloatArray>()
        private val dists = HashMap<Char, FloatArray>()
        private val hits = HashMap<Char, Hits>()

        /** Точки пути, где он подходит к клавише буквы ближе [MATCH_MAX], и расстояния в них. */
        private class Hits(val idx: IntArray, val dist: FloatArray)

        init {
            for ((c, r) in rects.keys) if (c.isLetter()) centers[c.lowercaseChar()] = floatArrayOf(r.centerX, r.centerY)
            // «Ё» — на клавише «Е»: отдельной клавиши нет.
            centers['е']?.let { centers.putIfAbsent('ё', it) }
        }

        val letterCount: Int get() = centers.size

        fun center(c: Char): FloatArray? = centers[c.lowercaseChar()]

        private fun dist(c: Char): FloatArray? {
            val key = c.lowercaseChar()
            dists[key]?.let { return it }
            val ctr = centers[key] ?: return null
            val out = FloatArray(m) { j ->
                val dx = xs[j] - ctr[0]
                val dy = ys[j] - ctr[1]
                sqrt(dx * dx + dy * dy)
            }
            dists[key] = out
            return out
        }

        private fun hits(c: Char): Hits? {
            val key = c.lowercaseChar()
            hits[key]?.let { return it }
            val d = dist(c) ?: return null
            var n = 0
            for (v in d) if (v <= MATCH_MAX) n++
            val idx = IntArray(n)
            val ds = FloatArray(n)
            var k = 0
            for (j in d.indices) if (d[j] <= MATCH_MAX) { idx[k] = j; ds[k] = d[j]; k++ }
            return Hits(idx, ds).also { hits[key] = it }
        }

        /**
         * Жадное совпадение буквы [c] с путём не раньше позиции [pos]: первый заход пути в
         * пределах [MATCH_MAX] от клавиши и ближайшая точка этого захода. Пара (индекс, расстояние)
         * или null — буква не на пути.
         */
        fun match(c: Char, pos: Int): Pair<Int, Float>? {
            val h = hits(c) ?: return null
            var lo = 0
            var hi = h.idx.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (h.idx[mid] < pos) lo = mid + 1 else hi = mid
            }
            if (lo >= h.idx.size) return null
            var best = lo
            var j = lo + 1
            while (j < h.idx.size && h.idx[j] == h.idx[j - 1] + 1) {
                if (h.dist[j] < h.dist[best]) best = j
                j++
            }
            return h.idx[best] to h.dist[best]
        }

        fun startErr(c: FloatArray): Float = pointDist(c, xs[0], ys[0])

        fun endErr(c: FloatArray): Float = pointDist(c, xs[m - 1], ys[m - 1])

        fun lenPen(poly: Float, letters: Int): Float =
            if (letters >= 2 && poly > 1f) (abs(path.total / poly - 1f) - LEN_FREE).coerceAtLeast(0f).coerceAtMost(2f) * LEN_W else 0f

        /** Промах по краям пути: небольшая неточность пальца в пределах клавиши — без штрафа. */
        fun ends(startErr: Float, endErr: Float): Float =
            END_W * ((startErr - END_FREE).coerceAtLeast(0f) + (endErr - END_FREE).coerceAtLeast(0f))

        fun pointDist(c: FloatArray, x: Float, y: Float): Float {
            val dx = x - c[0]
            val dy = y - c[1]
            return sqrt(dx * dx + dy * dy)
        }

        /** Цена слова [word] с центрами букв [centers], суммой расстояний букв [sum] и последней позицией [pos]. */
        fun score(freq: Int, word: String, centers: List<FloatArray>, sum: Float, pos: Int): Match? {
            val n = centers.size
            val startErr = startErr(centers[0])
            val endErr = endErr(centers[n - 1])
            if (startErr > START_MAX || endErr > END_MAX) return null
            val letterErr = sum / n
            if (letterErr > LETTER_MAX) return null
            val cover = coverage(centers)
            if (cover > COVER_MAX) return null
            // Неразобранный хвост пути после последней буквы.
            var poly = 0f
            for (i in 1 until n) {
                val dx = centers[i][0] - centers[i - 1][0]
                val dy = centers[i][1] - centers[i - 1][1]
                poly += sqrt(dx * dx + dy * dy)
            }
            val tail = (path.total - path.arc[pos.coerceIn(0, m - 1)] - TAIL_FREE).coerceAtLeast(0f)
            val cost = letterErr + COVER_W * cover + ends(startErr, endErr) + lenPen(poly, n) + TAIL_W * tail - FREQ_W * freq
            return Match(word, freq, cost)
        }

        /** Среднее квадратичное расстояние от точек пути до ломаной по центрам букв слова, dp. */
        private fun coverage(centers: List<FloatArray>): Float {
            var sum = 0f
            for (j in 0 until m) {
                val px = xs[j]
                val py = ys[j]
                var b = Float.MAX_VALUE
                for (i in 0 until centers.size - 1) {
                    val d = segDist(px, py, centers[i], centers[i + 1])
                    if (d < b) b = d
                }
                sum += b * b
            }
            return sqrt(sum / m)
        }

        private fun segDist(px: Float, py: Float, a: FloatArray, b: FloatArray): Float {
            val dx = b[0] - a[0]
            val dy = b[1] - a[1]
            val len2 = dx * dx + dy * dy
            if (len2 <= 1e-4f) return pointDist(a, px, py)
            val t = (((px - a[0]) * dx + (py - a[1]) * dy) / len2).coerceIn(0f, 1f)
            val ex = px - (a[0] + t * dx)
            val ey = py - (a[1] + t * dy)
            return sqrt(ex * ex + ey * ey)
        }
    }

    /** Путь пальца, пересэмплированный с равным шагом по длине. */
    private class Path(val xs: FloatArray, val ys: FloatArray, val arc: FloatArray, val total: Float) {
        val size: Int get() = xs.size

        companion object {
            fun of(points: List<SwipePoint>): Path? {
                // Слишком близкие точки — дрожание пальца, не движение.
                val raw = ArrayList<SwipePoint>(points.size)
                for (p in points) {
                    val last = raw.lastOrNull()
                    if (last != null && dist(last.x, last.y, p.x, p.y) < MIN_STEP) continue
                    raw.add(p)
                }
                if (raw.size < 2) return null
                val seg = FloatArray(raw.size)
                var acc = 0f
                for (i in 1 until raw.size) {
                    acc += dist(raw[i - 1].x, raw[i - 1].y, raw[i].x, raw[i].y)
                    seg[i] = acc
                }
                if (acc < MIN_LEN) return null
                val count = max(2, ceil(acc / STEP).toInt() + 1)
                val xs = FloatArray(count)
                val ys = FloatArray(count)
                val arc = FloatArray(count)
                var at = 0
                for (i in 0 until count) {
                    val along = acc * i / (count - 1)
                    while (at < raw.size - 2 && seg[at + 1] < along) at++
                    val segLen = seg[at + 1] - seg[at]
                    val t = if (segLen <= 0f) 0f else ((along - seg[at]) / segLen).coerceIn(0f, 1f)
                    xs[i] = raw[at].x + (raw[at + 1].x - raw[at].x) * t
                    ys[i] = raw[at].y + (raw[at + 1].y - raw[at].y) * t
                    arc[i] = along
                }
                return Path(xs, ys, arc, acc)
            }

            private fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
                val dx = bx - ax
                val dy = by - ay
                return sqrt(dx * dx + dy * dy)
            }
        }
    }

    private companion object {
        /** Точки пути ближе этого — дрожание, dp. */
        const val MIN_STEP = 1.5f
        /** Шаг равномерной выборки пути, dp. */
        const val STEP = 4f
        /** Путь короче — не свайп-ввод, dp. */
        const val MIN_LEN = 12f
        /** Буква «попала» в путь, если путь подошёл к её клавише ближе этого, dp. */
        const val MATCH_MAX = 26f
        /** Средняя цена буквы для отсечения ветки, dp. */
        const val MAX_AVG = 20f
        /** Первая буква — не дальше этого от начала пути, dp. */
        const val START_MAX = 26f
        /** Последняя буква — не дальше этого от конца пути, dp. */
        const val END_MAX = 28f
        /** Средняя цена буквы у принятого слова, dp. */
        const val LETTER_MAX = 24f
        /** Среднее квадратичное отклонение пути от ломаной по буквам, dp. */
        const val COVER_MAX = 32f
        /** Неразобранный хвост пути, dp (цена за 1 dp хвоста). */
        const val TAIL_W = 0.7f
        /** Вес отклонения пути от ломаной. */
        const val COVER_W = 1.2f
        /** Вес промаха по краям пути (первая и последняя буквы). */
        const val END_W = 0.5f
        /** Промах по краю пути до этого — в пределах клавиши, без штрафа, dp. */
        const val END_FREE = 6f
        /** Хвост пути после последней буквы до этого — без штрафа, dp. */
        const val TAIL_FREE = 8f
        /** Расхождение длины пути с ломаной до этой доли — без штрафа. */
        const val LEN_FREE = 0.12f
        /** Бонус за частоту слова (0–255): частые слова при равной геометрии. */
        const val FREQ_W = 0.1f
        /** Штраф за несовпадение длины пути с ломаной по буквам (доля × вес). */
        const val LEN_W = 14f
        /** Частота личных слов «Словаря». */
        const val USER_FREQ = 220
        const val MAX_LETTERS = 18
        /** Ширина луча: сколько префиксов разной длины живёт на каждом шаге поиска. */
        const val BEAM = 320
        /** Сколько кандидатов с лучшей быстрой оценкой получают полную цену (с обходом пути). */
        const val CANDIDATES = 120
        /** При равной цене вперёд идёт префикс, дальше прошедший по пути (доля пути × вес, dp). */
        const val PROGRESS_W = 0.03f
        /** На сколько участков делится путь при отборе префиксов в луч. */
        const val BUCKETS = 8
        /** Сколько узлов дерева можно посмотреть за один свайп. */
        const val BUDGET = 12000
    }
}
