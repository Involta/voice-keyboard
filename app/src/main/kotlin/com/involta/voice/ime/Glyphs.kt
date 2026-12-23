package com.involta.voice.ime

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.PathParser
import com.involta.voice.keys.EnterKind

/** Значки служебных клавиш: контуры в сетке 24×24, масштабируются под клавишу. */
object Glyphs {
    private val erase = PathParser.createPathFromPathData(
        "M22,3H7c-0.69,0 -1.23,0.35 -1.59,0.88L0,12l5.41,8.11c0.36,0.53 0.9,0.89 1.59,0.89h15c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM19,15.59L17.59,17 14,13.41 10.41,17 9,15.59 12.59,12 9,8.41 10.41,7 14,10.59 17.59,7 19,8.41 15.41,12 19,15.59z"
    )
    private val newLine = PathParser.createPathFromPathData("M19,7v4H5.83l3.58,-3.59L8,6l-6,6 6,6 1.41,-1.41L5.83,13H21V7z")
    private val send = PathParser.createPathFromPathData("M2.01,21L23,12 2.01,3 2,10l15,2 -15,2z")
    private val search = PathParser.createPathFromPathData(
        "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z"
    )
    private val done = PathParser.createPathFromPathData("M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    private val forward = PathParser.createPathFromPathData("M12,4l-1.41,1.41L16.17,11H4v2h12.17l-5.58,5.59L12,20l8,-8z")
    private val back = PathParser.createPathFromPathData("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z")

    /** Стрелка Shift: контур или заливка; [bar] — черта снизу (Caps Lock). */
    private fun shiftPath(): Path = Path().apply {
        moveTo(12f, 3.5f); lineTo(21f, 12.5f); lineTo(16f, 12.5f); lineTo(16f, 18f)
        lineTo(8f, 18f); lineTo(8f, 12.5f); lineTo(3f, 12.5f); close()
    }

    fun enterPath(kind: EnterKind): Path = when (kind) {
        EnterKind.NEW_LINE -> newLine
        EnterKind.SEND -> send
        EnterKind.SEARCH -> search
        EnterKind.DONE -> done
        EnterKind.PREVIOUS -> back
        EnterKind.GO, EnterKind.NEXT -> forward
    }

    fun erasePath(): Path = erase

    /** Рисует контур [src] из сетки 24×24 по центру [box] размером [size] px. */
    fun draw(canvas: Canvas, src: Path, box: RectF, size: Float, paint: Paint) {
        val m = Matrix()
        val k = size / 24f
        m.setScale(k, k)
        m.postTranslate(box.centerX() - size / 2f, box.centerY() - size / 2f)
        val p = Path(src)
        p.transform(m)
        canvas.drawPath(p, paint)
    }

    fun drawShift(canvas: Canvas, box: RectF, size: Float, filled: Boolean, locked: Boolean, paint: Paint) {
        val old = paint.style
        paint.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = size / 14f
        paint.strokeJoin = Paint.Join.ROUND
        draw(canvas, shiftPath(), box, size, paint)
        paint.style = Paint.Style.FILL
        if (locked) {
            val k = size / 24f
            val left = box.centerX() - size / 2f
            val top = box.centerY() - size / 2f
            canvas.drawRect(left + 8f * k, top + 19.8f * k, left + 16f * k, top + 21.6f * k, paint)
        }
        paint.style = old
    }

    /** Глобус: окружность, меридиан и две параллели. */
    fun drawGlobe(canvas: Canvas, box: RectF, size: Float, paint: Paint, line: Float = size / 13f) {
        val old = paint.style
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        val r = size * 0.4f
        val cx = box.centerX()
        val cy = box.centerY()
        canvas.drawCircle(cx, cy, r, paint)
        canvas.drawOval(cx - r * 0.42f, cy - r, cx + r * 0.42f, cy + r, paint)
        canvas.drawLine(cx - r, cy, cx + r, cy, paint)
        canvas.drawLine(cx - r * 0.86f, cy - r * 0.5f, cx + r * 0.86f, cy - r * 0.5f, paint)
        canvas.drawLine(cx - r * 0.86f, cy + r * 0.5f, cx + r * 0.86f, cy + r * 0.5f, paint)
        paint.style = old
    }

    // ---- контурные значки в стиле iPhone (сетка 24×24, линия [line] px) ----

    private fun stroke(paint: Paint, size: Float, line: Float = size / 14f, block: () -> Unit) {
        val style = paint.style; val width = paint.strokeWidth; val cap = paint.strokeCap; val join = paint.strokeJoin
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        block()
        paint.style = style; paint.strokeWidth = width; paint.strokeCap = cap; paint.strokeJoin = join
    }

    private val eraseOutline: Path = PathParser.createPathFromPathData(
        "M8.2,5.5H20a2,2 0 0 1 2,2V16.5a2,2 0 0 1 -2,2H8.2a1.6,1.6 0 0 1 -1.2,-0.55L2,12l5,-5.95A1.6,1.6 0 0 1 8.2,5.5z" +
            "M11,9l6,6M17,9l-6,6"
    )
    private val returnArrow: Path = PathParser.createPathFromPathData("M20,6.5v4.5a2,2 0 0 1 -2,2H4.5M8.5,9l-4,4 4,4")
    private val mic: Path = PathParser.createPathFromPathData(
        "M12,3a3,3 0 0 1 3,3v5.5a3,3 0 0 1 -6,0V6a3,3 0 0 1 3,-3z" +
            "M5.5,11.2a6.5,6.5 0 0 0 13,0M12,17.8V21"
    )

    /** ⌫: контур клавиши с крестиком. */
    fun drawErase(canvas: Canvas, box: RectF, size: Float, paint: Paint) = stroke(paint, size) { draw(canvas, eraseOutline, box, size, paint) }

    /** ↵ «новая строка»: контурная стрелка. */
    fun drawReturn(canvas: Canvas, box: RectF, size: Float, paint: Paint) = stroke(paint, size) { draw(canvas, returnArrow, box, size, paint) }

    /** Микрофон: контур. */
    fun drawMic(canvas: Canvas, box: RectF, size: Float, paint: Paint, line: Float = size / 14f) =
        stroke(paint, size, line) { draw(canvas, mic, box, size, paint) }

    /** Смайлик: контур круга, глаза и улыбка. */
    fun drawSmile(canvas: Canvas, box: RectF, size: Float, paint: Paint) {
        val k = size / 24f
        val cx = box.centerX(); val cy = box.centerY()
        stroke(paint, size) {
            canvas.drawCircle(cx, cy, 10f * k, paint)
            val r = RectF(cx - 5.2f * k, cy - 4.2f * k, cx + 5.2f * k, cy + 5.6f * k)
            canvas.drawArc(r, 25f, 130f, false, paint)
        }
        val style = paint.style
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx - 3.4f * k, cy - 2.6f * k, 1.35f * k, paint)
        canvas.drawCircle(cx + 3.4f * k, cy - 2.6f * k, 1.35f * k, paint)
        paint.style = style
    }
}
