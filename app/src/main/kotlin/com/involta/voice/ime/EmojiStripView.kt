package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import com.involta.voice.keys.EmojiStrip

/**
 * Эмодзи в альбомной ([EmojiStrip]): лента разделов с горизонтальной прокруткой, 3 ряда по
 * столбцам, без подписей разделов (266). Тап — эмодзи; [onSection] — раздел,
 * который сейчас открыт (подсветка в нижней строке).
 */
@SuppressLint("ViewConstructor")
class EmojiStripView(
    context: Context,
    palette: Palette,
    private val sections: List<Pair<String, List<String>>>,
    private val onPick: (String) -> Unit,
    private val onSection: (Int) -> Unit,
) : View(context) {
    private val dp = resources.displayMetrics.density
    private var strip: EmojiStrip? = null
    private val sizes = sections.map { it.second.size }
    private var scroll = 0f
    /** Раздел, выбранный в нижней строке: подсвечен, пока ленту не тронули (в конце ленты короткие разделы до края не доходят). */
    private var pinned: Int? = null
    private var shown = -1

    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val bounds = Rect()
    /** Сдвиг базовой линии от середины ячейки, px. */
    private var emojiDy = 0f

    private val scroller = OverScroller(context)
    private var velocity: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val s = EmojiStrip(w / dp, h / dp, sizes)
        strip = s
        // Размер шрифта — так, чтобы рисунок эмодзи был [EmojiStrip.emoji] по высоте.
        emojiPaint.textSize = 100f
        emojiPaint.getTextBounds("😀", 0, "😀".length, bounds)
        val k = if (bounds.height() > 0) 100f / bounds.height() else 0.85f
        emojiPaint.textSize = s.emoji * dp * k
        emojiPaint.getTextBounds("😀", 0, "😀".length, bounds)
        emojiDy = -bounds.exactCenterY()
        // Раздел выбран до раскладки (открытие на смайликах) — сразу на нём, без прокрутки.
        scroll = (pinned?.let { s.scrollTo(it) * dp } ?: scroll).coerceIn(0f, s.maxScroll * dp)
        report()
    }

    /** Перемотать к началу раздела [section]. */
    fun scrollToSection(section: Int) {
        val s = strip ?: run { pinned = section; return }
        pinned = section
        scroller.forceFinished(true)
        val to = s.scrollTo(section) * dp
        scroller.startScroll(scroll.toInt(), 0, (to - scroll).toInt(), 0, 250)
        postInvalidateOnAnimation()
        report()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scroll = scroller.currX.toFloat().coerceIn(0f, (strip?.maxScroll ?: 0f) * dp)
            report()
            postInvalidateOnAnimation()
        }
    }

    private fun report() {
        val s = strip ?: return
        val now = pinned ?: s.sectionAt(scroll / dp)
        if (now != shown) { shown = now; onSection(now) }
    }

    override fun onDraw(canvas: Canvas) {
        val s = strip ?: return
        val sc = scroll / dp
        val first = ((sc - s.pitch) / s.pitch).toInt().coerceAtLeast(0)
        val last = ((sc + s.widthDp) / s.pitch).toInt() + 1
        for ((i, sec) in sections.withIndex()) {
            val items = sec.second
            val start = s.sectionStart[i]
            val end = s.sectionStart.getOrNull(i + 1) ?: s.totalColumns
            if (end < first || start > last) continue
            for (col in maxOf(start, first)..minOf(end - 1, last)) for (row in 0 until EmojiStrip.ROWS) {
                val idx = (col - start) * EmojiStrip.ROWS + row
                if (idx >= items.size) break
                val cx = (s.columnLeft(col, sc) + s.emoji / 2f) * dp
                val cy = (s.rowTop(row) + s.emoji / 2f) * dp
                canvas.drawText(items[idx], cx, cy + emojiDy, emojiPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val s = strip ?: return false
        if (velocity == null) velocity = VelocityTracker.obtain()
        velocity?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                downX = ev.x; downY = ev.y; lastX = ev.x
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && kotlin.math.abs(ev.x - downX) > slop) { dragging = true; pinned = null }
                if (dragging) {
                    scroll = (scroll - (ev.x - lastX)).coerceIn(0f, s.maxScroll * dp)
                    report()
                    invalidate()
                }
                lastX = ev.x
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    velocity?.computeCurrentVelocity(1000)
                    val vx = velocity?.xVelocity ?: 0f
                    scroller.fling(scroll.toInt(), 0, -vx.toInt(), 0, 0, (s.maxScroll * dp).toInt(), 0, 0)
                    postInvalidateOnAnimation()
                } else {
                    s.hit(ev.x / dp, ev.y / dp, scroll / dp, sizes)?.let { (sec, i) ->
                        Haptics.tick(context)
                        onPick(sections[sec].second[i])
                    }
                }
                velocity?.recycle(); velocity = null
            }
            MotionEvent.ACTION_CANCEL -> { velocity?.recycle(); velocity = null }
        }
        return true
    }
}
