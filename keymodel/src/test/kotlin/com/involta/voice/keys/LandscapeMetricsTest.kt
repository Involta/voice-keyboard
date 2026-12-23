package com.involta.voice.keys

import com.involta.voice.words.KeyRects
import com.involta.voice.words.TouchKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Альбомная клавиатура ([LandscapeMetrics]) и то, что портретная не изменилась. */
class LandscapeMetricsTest {
    /** Экран: px и плотность. */
    private data class Screen(val name: String, val width: Float, val height: Float, val density: Float)

    private val screens = listOf(
        Screen("Xiaomi 17", 2656f, 1220f, 2.75f),
        Screen("2400×1080", 2400f, 1080f, 2.625f),
        Screen("2400×1080 @2.75", 2400f, 1080f, 2.75f),
    )

    private fun metrics(s: Screen) = LandscapeMetrics(s.width, s.height, s.density)

    private fun near(msg: String, want: Float, got: Float, tol: Float = 0.01f) =
        assertTrue("$msg: надо $want, а $got", abs(want - got) <= tol)

    private fun keysOf(m: LandscapeMetrics, sheet: Sheet, lang: Lang, digits: Boolean = true) =
        m.place(Sheets.build(sheet, lang, GridOptions(digitsRow = digits)), digits)

    private fun row(keys: List<LandscapeMetrics.Key>, r: Int) = keys.filter { it.row == r }.sortedBy { it.left }

    @Test
    fun sidesAndField() {
        for (s in screens) {
            val m = metrics(s)
            // Сборка 263: поле клавиш — 100 % поля 260 (80 пт по бокам из 852), по центру экрана.
            val S = LandscapeMetrics.SCALE
            assertEquals(1f, S)
            near("${s.name}: поле сбоку как в 260", s.width * 80f / 852f, m.side)
            near("${s.name}: поле клавиш", s.width * 692f / 852f * S, m.field, 0.001f * s.width)
            near("${s.name}: поле сбоку", (s.width - m.field) / 2f, m.side)
            near("${s.name}: зазор", 6f * m.field / 692.5f, m.gapX)
            near("${s.name}: клавиша 32 dp × 0,9", 32f * s.density * S, m.keyHeight)
            near("${s.name}: шаг рядов", 40.5f * s.density * S, m.rowPitch)
        }
    }

    @Test
    fun russianElevenEqualKeys() {
        for (s in screens) {
            val m = metrics(s)
            val keys = keysOf(m, Sheet.LETTERS, Lang.RU)
            val w = (m.field - 10 * m.gapX) / 11f
            for (r in 1..3) {
                val row = row(keys, r)
                assertEquals("${s.name}: ряд $r", 11, row.size)
                near("${s.name}: ряд $r слева", m.side, row.first().left)
                near("${s.name}: ряд $r справа", s.width - m.side, row.last().right, 0.05f)
                for (k in row) near("${s.name}: ширина ${k.cell.tap}", w, k.right - k.left, 0.05f)
                for (i in 1 until row.size) near("${s.name}: зазор ряда $r", m.gapX, row[i].left - row[i - 1].right, 0.05f)
            }
            assertEquals(Tap.Shift, row(keys, 3).first().cell.tap)
            assertEquals(Tap.Erase, row(keys, 3).last().cell.tap)
        }
    }

    @Test
    fun englishRows() {
        for (s in screens) {
            val m = metrics(s)
            val pt = m.pt
            val keys = keysOf(m, Sheet.LETTERS, Lang.EN)
            val r1 = row(keys, 1); val r2 = row(keys, 2); val r3 = row(keys, 3)
            assertEquals(10, r1.size); assertEquals(9, r2.size); assertEquals(9, r3.size)
            // 64 pt; 10 букв — ровно на ширину поля (64 × 10 + 6 × 9 = 694 > 692,5: буквы чуть уже, 63,85).
            for (k in r1 + r2 + r3.drop(1).dropLast(1)) near("${s.name}: ширина буквы", 64f * pt, k.right - k.left, 0.2f * pt)
            near("${s.name}: Q слева", m.side, r1.first().left)
            near("${s.name}: P справа", s.width - m.side, r1.last().right, 0.05f)
            near("${s.name}: сдвиг второго ряда", m.side + 35f * pt, r2.first().left, 0.05f)
            near("${s.name}: ⇧", 85f * pt, r3.first().right - r3.first().left)
            near("${s.name}: ⇧ слева", m.side, r3.first().left)
            near("${s.name}: ⌫", 85f * pt, r3.last().right - r3.last().left)
            near("${s.name}: ⌫ справа", s.width - m.side, r3.last().right, 0.05f)
            // Z — под второй колонкой второго ряда (сдвиг ряда 2 и одна клавиша).
            near("${s.name}: Z", r2[1].left, r3[1].left, 0.05f)
            assertEquals("z", (r3[1].cell.tap as Tap.Type).text)
            assertTrue("${s.name}: M не заходит на ⌫", r3[r3.size - 2].right + m.gapX <= r3.last().left)
        }
    }

    @Test
    fun bottomRow() {
        for (s in screens) for (lang in Lang.entries) for (sheet in Sheet.entries) {
            val m = metrics(s)
            val pt = m.pt
            val row = row(keysOf(m, sheet, lang), 4)
            assertEquals(5, row.size)
            assertEquals(Tap.Space, row[2].cell.tap)
            for ((i, want) in listOf(0 to 64f, 1 to 63f, 3 to 63f, 4 to 133f)) near("${s.name} $lang $sheet: клавиша $i", want * pt, row[i].right - row[i].left, 0.05f)
            near("${s.name}: слева", m.side, row.first().left)
            near("${s.name}: справа", s.width - m.side, row.last().right, 0.05f)
            for (i in 1 until row.size) near("${s.name}: зазор", m.gapX, row[i].left - row[i - 1].right, 0.05f)
        }
    }

    @Test
    fun digitsRowLikeLetterRow() {
        for (s in screens) {
            val m = metrics(s)
            val digits = row(keysOf(m, Sheet.LETTERS, Lang.RU), 0)
            assertEquals(10, digits.size)
            assertTrue(digits.all { it.cell.flat })
            near("${s.name}: цифры сверху", m.top, digits.first().top)
            near("${s.name}: шаг ряда цифр", m.rowPitch, row(keysOf(m, Sheet.LETTERS, Lang.RU), 1).first().top - digits.first().top)
            near("${s.name}: цифры по ширине поля", s.width - m.side, digits.last().right, 0.05f)
        }
    }

    /** Ничего не вылезает: клавиши — в поле и в высоте клавиатуры, клавиатура — не выше 3/4 экрана. */
    @Test
    fun fitsOnScreen() {
        for (s in screens) for (lang in Lang.entries) for (sheet in Sheet.entries) for (digits in listOf(true, false)) {
            val m = metrics(s)
            val h = m.padHeight(digits)
            for (k in keysOf(m, sheet, lang, digits)) {
                val what = "${s.name} $lang $sheet цифры=$digits ${k.cell.tap}"
                assertTrue("$what слева", k.left >= m.side - 0.01f)
                assertTrue("$what справа", k.right <= s.width - m.side + 0.01f)
                assertTrue("$what сверху", k.top >= m.top - 0.01f)
                assertTrue("$what снизу", k.bottom <= h)
                assertTrue("$what ширина", k.right - k.left > 0f)
            }
            assertTrue("${s.name}: клавиатура $h из ${s.height}", h < s.height * 0.75f)
            // Глобус и микрофон — в боковых полях, не на клавишах.
            assertTrue(m.globeCenterX + m.iconDiameter / 2f < m.side)
            assertTrue(m.micCenterX - m.iconDiameter / 2f > s.width - m.side)
        }
    }

    /** Глобус и микрофон — сбоку, на высоте ряда ⇧ … ⌫ (второго снизу, сборка 264), на всех листах. */
    @Test
    fun iconsOnShiftRow() {
        for (s in screens) for (lang in Lang.entries) for (sheet in Sheet.entries) for (digits in listOf(true, false)) {
            val m = metrics(s)
            val keys = keysOf(m, sheet, lang, digits)
            val shiftRow = keys.maxOf { it.row } - 1
            assertEquals(shiftRow, m.iconRow(digits) - (m.rowCount(digits) - keys.maxOf { it.row } - 1))
            val k = row(keys, shiftRow).first()
            near("${s.name} $lang $sheet цифры=$digits: высота значков", (k.top + k.bottom) / 2f, m.iconCenterY(digits))
            // Как в 260 (по центру бокового поля) относительно края клавиш, в масштабе.
            val side260 = s.width * LandscapeMetrics.SIDE
            near("${s.name}: глобус у клавиш", m.side - side260 / 2f * LandscapeMetrics.SCALE, m.globeCenterX)
            near("${s.name}: микрофон у клавиш", s.width - m.globeCenterX, m.micCenterX)
        }
        val m = metrics(screens[0])
        assertEquals(Tap.Shift, row(keysOf(m, Sheet.LETTERS, Lang.RU), m.iconRow(true)).first().cell.tap)
        assertEquals(Tap.Erase, row(keysOf(m, Sheet.LETTERS, Lang.EN), m.iconRow(true)).last().cell.tap)
    }

    /**
     * Вариант В1 (сборка 258): строки подсказок нет, отступ сверху — как в портрете этого экрана;
     * 264: строки ✦ нет, снизу — как в портрете под плашкой ✦. Клавиши 32 dp, шаг рядов 40,5 dp.
     */
    @Test
    fun topAndBottomLikePortrait() {
        for (s in screens) for (digits in listOf(true, false)) for (inset in listOf(0f, 24f * s.density, 48f * s.density)) {
            val m = metrics(s)
            val p = KeyMetrics(s.height)
            val what = "${s.name} цифры=$digits низ=$inset"
            val keys = keysOf(m, Sheet.LETTERS, Lang.RU, digits)
            // Сверху: середина первого ряда — где середина первого ряда портрета (знаки на той же высоте).
            val first = row(keys, 0).first()
            val portraitFirst = KeyRects.place(Sheets.build(Sheet.LETTERS, Lang.RU, GridOptions(digitsRow = digits)), s.height, digits)
                .first().second
            near("$what: верх ряда портрета", p.gapY, portraitFirst.top)
            // Всё, кроме отступа под плашкой ✦ до низа, — в масштабе [LandscapeMetrics.SCALE] (263: 100 %).
            val S = LandscapeMetrics.SCALE
            near("$what: середина первого ряда", (p.gapY + p.keyHeight / 2f) * S, (first.top + first.bottom) / 2f)
            // Снизу (264): строки ✦ нет; от низа ряда пробела до низа экрана — как в портрете от низа
            // плашки ✦ (плашка — от середины глобуса на FIX_DY, высотой FIX_HEIGHT клавиши).
            val portraitGlobeCenter = p.rowsHeight(digits) + p.iconTopGap + p.iconDiameter / 2f
            val portraitFixBottom = portraitGlobeCenter + LandscapeMetrics.FIX_DY * p.iconScale + p.keyHeight * LandscapeMetrics.FIX_HEIGHT / 2f
            val portraitBelowFix = p.padHeight(digits, inset) + inset - portraitFixBottom
            val bottom = keys.maxOf { it.bottom }
            near("$what: низ нижнего ряда", m.rowsBottom(digits), bottom)
            near("$what: от ряда пробела до низа", portraitBelowFix, m.padHeight(digits, inset) + inset - bottom, 0.05f)
            assertTrue("$what: под рядом пробела есть отступ", m.bottomHeight(inset) > 0f)
            // Клавиши и шаг рядов — 32 и 40,5 dp в масштабе.
            near("$what: клавиша", 32f * s.density * S, first.bottom - first.top)
            near("$what: шаг рядов", 40.5f * s.density * S, row(keys, 1).first().top - first.top)
        }
        // Эмулятор 1080×2400 @2,625: отступ сверху — 18,3 dp, как в 260.
        val emu = metrics(screens[1])
        near("эмулятор: отступ сверху, dp", 18.3f, emu.top / 2.625f, 0.2f)
        near("эмулятор: клавиша 32 dp", 84f, emu.keyHeight, 0.01f)
        // 264: клавиатура ниже, чем 263 (со строкой ✦), примерно на 50 dp.
        val p = KeyMetrics(1080f)
        val was263 = (p.iconTopGap + p.iconDiameter) + maxOf(p.iconBottomGap - 48f, p.keyHeight * 0.15f)
        near("эмулятор: ниже на строку ✦, dp", 50f, (was263 - emu.bottomHeight(48f)) / 2.625f, 3f)
    }

    /** Знаки, значки и скругления — размеры портрета этого экрана в масштабе (263: те же, что в портрете). */
    @Test
    fun glyphsLikePortrait() {
        for (s in screens) {
            val m = metrics(s)
            val p = KeyMetrics(s.height)
            val S = LandscapeMetrics.SCALE
            near("${s.name}: кегль", p.keyHeight * S, m.glyphHeight)
            near("${s.name}: значки", p.iconScale * S, m.iconScale)
            near("${s.name}: скругление", p.keyRadius * S, m.keyRadius)
        }
    }

    /**
     * Соседние клавиши (пороги промаха считаются по ним, [TouchKeys.ADJACENT_DP]) в альбомной — те
     * же, что в портретной: на тех же парах букв правила работают одинаково.
     */
    @Test
    fun adjacentKeysSameAsPortrait() {
        for ((portrait, land) in listOf(KeyRects.PHONE to KeyRects.LAND, KeyRects.PHONE_EN to KeyRects.LAND_EN)) {
            fun pairs(r: KeyRects) = r.letters.flatMap { a -> r.letters.filter { b -> a < b && r.of(a)!!.gap(r.of(b)!!) <= TouchKeys.ADJACENT_DP }.map { b -> "$a$b" } }.toSet()
            assertEquals(pairs(portrait), pairs(land))
        }
    }

    /** Окно под вырезом камеры (на всю ширину) — только в альбомной; портрет — режим системы, как в 255. */
    @Test
    fun cutoutOnlyInLandscape() {
        for (s in screens) {
            assertTrue("${s.name}: альбомная", LandscapeMetrics.underCutout(s.width.toInt(), s.height.toInt()))
            assertFalse("${s.name}: портрет", LandscapeMetrics.underCutout(s.height.toInt(), s.width.toInt()))
        }
        assertFalse("квадратный", LandscapeMetrics.underCutout(1080, 1080))
    }

    /** Портретная геометрия — как до альбомной (снимок src/test/resources/portrait-geometry.txt). */
    @Test
    fun portraitUnchanged() {
        val sb = StringBuilder()
        for (w in listOf(1080f / 2.75f, 1220f / 2.75f, 1080f, 1220f)) for (lang in Lang.entries) for (sheet in Sheet.entries) for (d in listOf(true, false)) {
            val m = KeyMetrics(w)
            sb.append("# $w $lang $sheet $d pad=${m.padHeight(d)} strip=${m.stripHeight} r=${m.keyRadius} pr=${m.panelRadius} g=${m.globeCenterX} mic=${m.micCenterX} icon=${m.iconDiameter}\n")
            for ((c, r) in KeyRects.place(Sheets.build(sheet, lang, GridOptions(digitsRow = d)), w, d))
                sb.append("${c.tap} ${r.left} ${r.top} ${r.right} ${r.bottom}\n")
        }
        val want = javaClass.getResource("/portrait-geometry.txt")!!.readText().replace("\r\n", "\n")
        assertEquals(want, sb.toString())
    }
}
