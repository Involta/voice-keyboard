package com.involta.voice.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * Значки клавиш как у iPhone: ⇧, ⌫ (узкие и широкие), смайлик, ↵ «новая строка», глобус и
 * микрофон. Формы сняты со скриншотов клавиатуры iPhone: координаты — px экрана шириной 1080
 * при высоте клавиши [KEY_HEIGHT], (0,0) — центр значка; толщины линий — там же.
 */
internal object IconShapes {
    sealed class Part
    /** Ломаная [xy] (x, y парами): [stroke] > 0 — линия такой толщины, 0 — заливка. */
    class Line(val xy: FloatArray, val closed: Boolean, val stroke: Float, val roundCap: Boolean = false) : Part()
    /** Эллипс: [stroke] > 0 — контур, 0 — заливка. */
    class Oval(val cx: Float, val cy: Float, val rx: Float, val ry: Float, val stroke: Float) : Part()

    class Shape(vararg val parts: Part) {
        /** Границы точек ломаных и эллипсов (без толщины линий). */
        val bounds: RectF = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE).also { b ->
            for (p in parts) when (p) {
                is Line -> for (i in p.xy.indices step 2) b.union(p.xy[i], p.xy[i + 1])
                is Oval -> b.union(RectF(p.cx - p.rx, p.cy - p.ry, p.cx + p.rx, p.cy + p.ry))
            }
        }
    }

    /** Высота клавиши, при которой сняты формы, px. */
    const val KEY_HEIGHT = 119.2f

    val SHIFT_NARROW = Shape(
        Line(floatArrayOf(-1.47f, -16.97f, -1.07f, -17.31f, -0.67f, -17.55f, -0.28f, -17.69f, 0.12f, -17.74f, 0.51f, -17.69f, 0.91f, -17.55f, 1.31f, -17.3f, 1.7f, -16.96f, 18.52f, -0.37f, 19.03f, 0.18f, 19.46f, 0.75f, 19.83f, 1.34f, 20.13f, 1.97f, 20.36f, 2.62f, 20.53f, 3.31f, 20.63f, 4.02f, 20.66f, 4.75f, 20.66f, 2.63f, 20.62f, 3.33f, 20.48f, 3.94f, 20.24f, 4.46f, 19.91f, 4.88f, 19.49f, 5.21f, 18.97f, 5.45f, 18.36f, 5.59f, 17.66f, 5.63f, 10.23f, 5.63f, 10.22f, 5.63f, 10.22f, 5.63f, 10.21f, 5.64f, 10.21f, 5.64f, 10.21f, 5.64f, 10.21f, 5.64f, 10.21f, 5.65f, 10.21f, 5.65f, 10.21f, 13.78f, 10.14f, 14.78f, 9.94f, 15.64f, 9.61f, 16.37f, 9.14f, 16.97f, 8.54f, 17.44f, 7.81f, 17.77f, 6.95f, 17.97f, 5.95f, 18.03f, -5.89f, 18.03f, -6.89f, 17.97f, -7.76f, 17.77f, -8.49f, 17.44f, -9.09f, 16.97f, -9.55f, 16.37f, -9.89f, 15.64f, -10.09f, 14.78f, -10.15f, 13.78f, -10.15f, 5.65f, -10.15f, 5.65f, -10.15f, 5.64f, -10.15f, 5.64f, -10.16f, 5.64f, -10.16f, 5.64f, -10.16f, 5.63f, -10.17f, 5.63f, -10.17f, 5.63f, -17.6f, 5.63f, -18.31f, 5.59f, -18.92f, 5.45f, -19.43f, 5.21f, -19.86f, 4.88f, -20.19f, 4.46f, -20.42f, 3.94f, -20.56f, 3.33f, -20.61f, 2.63f, -20.61f, 4.75f, -20.58f, 4.02f, -20.47f, 3.31f, -20.31f, 2.63f, -20.07f, 1.97f, -19.77f, 1.35f, -19.4f, 0.75f, -18.96f, 0.18f, -18.46f, -0.36f), closed = true, stroke = 0f, roundCap = false),
    )

    val SHIFT_WIDE = Shape(
        Line(floatArrayOf(-1.87f, -23.99f, -1.43f, -24.36f, -1f, -24.63f, -0.57f, -24.79f, -0.13f, -24.84f, 0.3f, -24.78f, 0.73f, -24.62f, 1.16f, -24.35f, 1.59f, -23.98f, 24.48f, -1.13f, 25.2f, -0.35f, 25.82f, 0.47f, 26.35f, 1.33f, 26.78f, 2.23f, 27.11f, 3.17f, 27.35f, 4.15f, 27.49f, 5.17f, 27.54f, 6.23f, 27.54f, 1.86f, 27.47f, 2.87f, 27.27f, 3.74f, 26.93f, 4.49f, 26.46f, 5.09f, 25.85f, 5.57f, 25.11f, 5.9f, 24.23f, 6.11f, 23.22f, 6.17f, 13.03f, 6.17f, 13.02f, 6.17f, 13.02f, 6.17f, 13.01f, 6.18f, 13.01f, 6.18f, 13.01f, 6.18f, 13.01f, 6.19f, 13.01f, 6.19f, 13.01f, 6.2f, 13.01f, 17.73f, 12.92f, 19.07f, 12.65f, 20.23f, 12.2f, 21.21f, 11.58f, 22.02f, 10.77f, 22.64f, 9.79f, 23.09f, 8.63f, 23.36f, 7.29f, 23.44f, -8.04f, 23.44f, -9.38f, 23.36f, -10.54f, 23.09f, -11.52f, 22.64f, -12.32f, 22.02f, -12.95f, 21.21f, -13.4f, 20.23f, -13.66f, 19.07f, -13.75f, 17.73f, -13.75f, 6.2f, -13.75f, 6.19f, -13.75f, 6.19f, -13.76f, 6.18f, -13.76f, 6.18f, -13.76f, 6.18f, -13.77f, 6.17f, -13.77f, 6.17f, -13.78f, 6.17f, -23.97f, 6.17f, -24.98f, 6.11f, -25.86f, 5.9f, -26.6f, 5.57f, -27.21f, 5.09f, -27.68f, 4.49f, -28.02f, 3.74f, -28.22f, 2.87f, -28.29f, 1.86f, -28.29f, 6.23f, -28.24f, 5.17f, -28.1f, 4.16f, -27.85f, 3.18f, -27.52f, 2.24f, -27.08f, 1.34f, -26.55f, 0.49f, -25.93f, -0.33f, -25.21f, -1.11f), closed = true, stroke = 0f, roundCap = false),
    )

    val ERASE_NARROW = Shape(
        Line(floatArrayOf(-19.49f, -0.17f, -4.65f, -15.98f, 14.67f, -15.98f, 15.68f, -15.91f, 16.55f, -15.7f, 17.29f, -15.36f, 17.88f, -14.88f, 18.35f, -14.27f, 18.69f, -13.51f, 18.89f, -12.62f, 18.95f, -11.59f, 18.95f, 11.34f, 18.89f, 12.37f, 18.69f, 13.26f, 18.35f, 14.01f, 17.88f, 14.63f, 17.29f, 15.11f, 16.55f, 15.45f, 15.68f, 15.66f, 14.67f, 15.73f, -4.65f, 15.73f), closed = true, stroke = 3.62f, roundCap = false),
        Line(floatArrayOf(-2.43f, -6.29f, 9.69f, 6.13f), closed = false, stroke = 3.37f, roundCap = true),
        Line(floatArrayOf(9.69f, -6.29f, -2.43f, 6.13f), closed = false, stroke = 3.37f, roundCap = true),
    )

    val ERASE_WIDE = Shape(
        Line(floatArrayOf(-26.78f, -0.33f, -6.72f, -21.75f, 20.53f, -21.75f, 21.8f, -21.67f, 22.89f, -21.41f, 23.82f, -20.99f, 24.58f, -20.4f, 25.17f, -19.64f, 25.59f, -18.71f, 25.85f, -17.61f, 25.93f, -16.35f, 25.93f, 15.88f, 25.85f, 17.14f, 25.59f, 18.24f, 25.17f, 19.17f, 24.58f, 19.93f, 23.82f, 20.52f, 22.89f, 20.94f, 21.8f, 21.19f, 20.53f, 21.28f, -6.72f, 21.28f), closed = true, stroke = 4.22f, roundCap = false),
        Line(floatArrayOf(-4.21f, -9.04f, 13.47f, 8.63f), closed = false, stroke = 4.30f, roundCap = true),
        Line(floatArrayOf(13.47f, -9.04f, -4.21f, 8.63f), closed = false, stroke = 4.30f, roundCap = true),
    )

    val SMILE = Shape(
        Oval(0.29f, 0.06f, 23.94f, 23.94f, 4.33f),
        Oval(-7.29f, -5.92f, 3.02f, 3.65f, 0f),
        Oval(7.97f, -5.92f, 3.02f, 3.65f, 0f),
        Line(floatArrayOf(-15.15f, 2.67f, -13.22f, 3.26f, -11.29f, 3.78f, -9.36f, 4.21f, -7.43f, 4.57f, -5.5f, 4.85f, -3.57f, 5.04f, -1.64f, 5.16f, 0.29f, 5.2f, 2.22f, 5.16f, 4.15f, 5.04f, 6.08f, 4.85f, 8.01f, 4.57f, 9.94f, 4.21f, 11.87f, 3.78f, 13.8f, 3.26f, 15.73f, 2.67f, 15.73f, 2.67f, 15.54f, 4.1f, 15.25f, 5.44f, 14.86f, 6.69f, 14.36f, 7.84f, 13.75f, 8.91f, 13.05f, 9.88f, 12.24f, 10.76f, 11.32f, 11.54f, 10.31f, 12.23f, 9.19f, 12.84f, 7.96f, 13.34f, 6.64f, 13.76f, 5.2f, 14.08f, 3.67f, 14.31f, 2.03f, 14.45f, 0.29f, 14.5f, -1.45f, 14.45f, -3.09f, 14.31f, -4.62f, 14.08f, -6.05f, 13.76f, -7.38f, 13.34f, -8.61f, 12.84f, -9.73f, 12.23f, -10.74f, 11.54f, -11.66f, 10.76f, -12.47f, 9.88f, -13.17f, 8.91f, -13.77f, 7.84f, -14.27f, 6.69f, -14.67f, 5.44f, -14.96f, 4.1f, -15.15f, 2.67f), closed = true, stroke = 2.75f, roundCap = false),
        Line(floatArrayOf(-13.32f, 9.15f, -11.62f, 9.13f, -9.92f, 9.11f, -8.22f, 9.1f, -6.52f, 9.09f, -4.81f, 9.08f, -3.11f, 9.07f, -1.41f, 9.06f, 0.29f, 9.06f, 1.99f, 9.06f, 3.69f, 9.07f, 5.4f, 9.08f, 7.1f, 9.09f, 8.8f, 9.1f, 10.5f, 9.11f, 12.2f, 9.13f, 13.91f, 9.15f, 13.91f, 9.15f, 13.72f, 10.13f, 13.45f, 11.04f, 13.09f, 11.89f, 12.64f, 12.67f, 12.1f, 13.39f, 11.48f, 14.05f, 10.76f, 14.65f, 9.95f, 15.18f, 9.06f, 15.66f, 8.07f, 16.06f, 7f, 16.41f, 5.84f, 16.69f, 4.58f, 16.91f, 3.24f, 17.07f, 1.81f, 17.16f, 0.29f, 17.2f, 0.29f, 17.2f, -1.23f, 17.16f, -2.66f, 17.07f, -4f, 16.91f, -5.25f, 16.69f, -6.42f, 16.41f, -7.49f, 16.06f, -8.48f, 15.66f, -9.37f, 15.18f, -10.18f, 14.65f, -10.9f, 14.05f, -11.52f, 13.39f, -12.06f, 12.67f, -12.51f, 11.89f, -12.87f, 11.04f, -13.14f, 10.13f, -13.32f, 9.15f), closed = true, stroke = 0f, roundCap = false),
    )

    /**
     * Звёздочка клавиши листа «123»: 10 одинаковых лучей от центра через 36°, первый — вверх,
     * со скруглёнными концами; радиус с концом луча — 27 (по макету), толщина луча 0,16 радиуса,
     * в центре круг радиусом 0,18 радиуса.
     */
    val STAR = run {
        val radius = 27f
        val stroke = 0.16f * radius
        val r = radius - stroke / 2f
        val rays = (0 until 10).map { i ->
            val a = Math.toRadians(36.0 * i)
            Line(floatArrayOf(0f, 0f, (r * Math.sin(a)).toFloat(), (-r * Math.cos(a)).toFloat()), closed = false, stroke = stroke, roundCap = true)
        }
        Shape(*(rays + Oval(0f, 0f, 0.18f * radius, 0.18f * radius, 0f)).toTypedArray())
    }

    val RETURN = Shape(
        Line(floatArrayOf(2.69f, -21.49f, 19.54f, -21.49f, 20.79f, -21.41f, 21.86f, -21.16f, 22.77f, -20.75f, 23.52f, -20.17f, 24.1f, -19.42f, 24.51f, -18.51f, 24.76f, -17.44f, 24.84f, -16.19f, 24.84f, 0.25f, 24.75f, 1.67f, 24.47f, 2.89f, 24f, 3.93f, 23.34f, 4.78f, 22.49f, 5.44f, 21.45f, 5.91f, 20.23f, 6.19f, 18.81f, 6.28f, -24.73f, 6.28f), closed = false, stroke = 4.67f, roundCap = false),
        Line(floatArrayOf(-9.56f, -8.61f, -24.73f, 6.28f, -9.56f, 21.13f), closed = false, stroke = 4.58f, roundCap = true),
    )

    val GLOBE = Shape(
        Oval(0.23f, -0.54f, 34.76f, 34.76f, 4.08f),
        Oval(0.23f, -0.54f, 15.89f, 34.76f, 4.17f),
        Line(floatArrayOf(0.23f, -35.31f, 0.23f, 34.22f), closed = false, stroke = 3.92f, roundCap = false),
        Line(floatArrayOf(-34.53f, -0.54f, 35f, -0.54f), closed = false, stroke = 3.92f, roundCap = false),
        Line(floatArrayOf(-25.9f, -23.48f, -22.63f, -21.94f, -19.36f, -20.6f, -16.1f, -19.47f, -12.83f, -18.54f, -9.57f, -17.82f, -6.3f, -17.31f, -3.03f, -17f, 0.23f, -16.9f, 3.5f, -17f, 6.77f, -17.31f, 10.03f, -17.82f, 13.3f, -18.54f, 16.57f, -19.47f, 19.83f, -20.6f, 23.1f, -21.94f, 26.36f, -23.48f), closed = false, stroke = 3.92f, roundCap = false),
        Line(floatArrayOf(-25.9f, 22.39f, -22.63f, 20.85f, -19.36f, 19.51f, -16.1f, 18.38f, -12.83f, 17.46f, -9.57f, 16.74f, -6.3f, 16.22f, -3.03f, 15.92f, 0.23f, 15.81f, 3.5f, 15.92f, 6.77f, 16.22f, 10.03f, 16.74f, 13.3f, 17.46f, 16.57f, 18.38f, 19.83f, 19.51f, 23.1f, 20.85f, 26.36f, 22.39f), closed = false, stroke = 3.92f, roundCap = false),
    )

    val MIC = Shape(
        Line(floatArrayOf(-10.36f, -26.21f, -10.28f, -27.56f, -10.01f, -28.88f, -9.58f, -30.16f, -8.98f, -31.37f, -8.23f, -32.49f, -7.34f, -33.51f, -6.32f, -34.4f, -5.2f, -35.15f, -3.99f, -35.75f, -2.71f, -36.18f, -1.39f, -36.45f, -0.04f, -36.53f, 1.31f, -36.45f, 2.63f, -36.18f, 3.91f, -35.75f, 5.12f, -35.15f, 6.25f, -34.4f, 7.26f, -33.51f, 8.15f, -32.49f, 8.9f, -31.37f, 9.5f, -30.16f, 9.94f, -28.88f, 10.2f, -27.56f, 10.29f, -26.21f, 10.29f, -0.23f, 10.2f, 1.12f, 9.94f, 2.44f, 9.5f, 3.72f, 8.9f, 4.93f, 8.15f, 6.05f, 7.26f, 7.07f, 6.25f, 7.96f, 5.12f, 8.71f, 3.91f, 9.31f, 2.63f, 9.74f, 1.31f, 10.01f, -0.04f, 10.09f, -1.39f, 10.01f, -2.71f, 9.74f, -3.99f, 9.31f, -5.2f, 8.71f, -6.32f, 7.96f, -7.34f, 7.07f, -8.23f, 6.05f, -8.98f, 4.93f, -9.58f, 3.72f, -10.01f, 2.44f, -10.28f, 1.12f, -10.36f, -0.23f), closed = true, stroke = 4.5f, roundCap = false),
        Line(floatArrayOf(-23.12f, -7.36f, -23.12f, 2.01f, -22.92f, 4.72f, -22.33f, 7.38f, -21.36f, 9.95f, -20.03f, 12.38f, -18.35f, 14.63f, -16.36f, 16.67f, -14.09f, 18.46f, -11.58f, 19.97f, -8.87f, 21.17f, -6.01f, 22.04f, -3.05f, 22.57f, -0.04f, 22.75f, 2.97f, 22.57f, 5.94f, 22.04f, 8.79f, 21.17f, 11.5f, 19.97f, 14.01f, 18.46f, 16.28f, 16.67f, 18.27f, 14.63f, 19.95f, 12.38f, 21.29f, 9.95f, 22.26f, 7.38f, 22.85f, 4.72f, 23.04f, 2.01f, 23.04f, -7.36f), closed = false, stroke = 4.5f, roundCap = true),
        Line(floatArrayOf(-0.04f, 22.75f, -0.04f, 34.13f), closed = false, stroke = 4.5f, roundCap = false),
        Line(floatArrayOf(-16.3f, 36.59f, 16.23f, 36.59f), closed = false, stroke = 4.67f, roundCap = true),
    )

    private val path = Path()
    private val oval = RectF()

    /**
     * Рисует [shape] с центром ([cx], [cy]) в масштабе [k] (высота клавиши / [KEY_HEIGHT]) цветом
     * [paint]. [outline] > 0 — заливки рисуются контуром такой толщины (⇧ без Shift).
     */
    fun draw(canvas: Canvas, shape: Shape, cx: Float, cy: Float, k: Float, paint: Paint, outline: Float = 0f) {
        val style = paint.style; val width = paint.strokeWidth; val cap = paint.strokeCap; val join = paint.strokeJoin
        paint.strokeJoin = Paint.Join.ROUND
        for (p in shape.parts) {
            val own = when (p) { is Line -> p.stroke; is Oval -> p.stroke }
            // Контур залитой формы ([outline]) — внутрь: внешний край совпадает с залитой формой, как у iPhone.
            val inside = own <= 0f && outline > 0f
            val stroke = if (own > 0f) own else outline
            if (stroke > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = (if (inside) 2 * stroke else stroke) * k
            } else paint.style = Paint.Style.FILL
            when (p) {
                is Line -> {
                    paint.strokeCap = if (p.roundCap) Paint.Cap.ROUND else Paint.Cap.BUTT
                    path.rewind()
                    path.moveTo(cx + p.xy[0] * k, cy + p.xy[1] * k)
                    for (i in 2 until p.xy.size step 2) path.lineTo(cx + p.xy[i] * k, cy + p.xy[i + 1] * k)
                    if (p.closed) path.close()
                    if (inside) {
                        canvas.save()
                        canvas.clipPath(path)
                        canvas.drawPath(path, paint)
                        canvas.restore()
                    } else canvas.drawPath(path, paint)
                }
                is Oval -> {
                    oval.set(cx + (p.cx - p.rx) * k, cy + (p.cy - p.ry) * k, cx + (p.cx + p.rx) * k, cy + (p.cy + p.ry) * k)
                    canvas.drawOval(oval, paint)
                }
            }
        }
        paint.style = style; paint.strokeWidth = width; paint.strokeCap = cap; paint.strokeJoin = join
    }
}
