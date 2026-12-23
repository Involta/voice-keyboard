package com.involta.voice.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Шестерёнка (кнопка настроек): 8 зубцов, отверстие в центре. Путь переиспользуется. */
class GearIcon {
    private val path = Path()

    /** Залить шестерёнку [paint] с центром [cx], [cy]; [r] — радиус по зубцам. */
    fun draw(canvas: Canvas, paint: Paint, cx: Float, cy: Float, r: Float) {
        val p = path
        p.rewind()
        val teeth = 8
        val inner = r * 0.74f
        val steps = teeth * 4
        for (i in 0 until steps) {
            // Зубец: две точки на внешнем радиусе, две — на внутреннем.
            val rr = if (i % 4 == 0 || i % 4 == 1) r else inner
            val a = (i + 0.5) * 2 * Math.PI / steps
            val x = cx + (rr * Math.cos(a)).toFloat()
            val y = cy + (rr * Math.sin(a)).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        p.addCircle(cx, cy, r * 0.32f, Path.Direction.CCW)
        p.fillType = Path.FillType.EVEN_ODD
        paint.style = Paint.Style.FILL
        canvas.drawPath(p, paint)
    }
}
