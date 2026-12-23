package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.TextView

/** ⌫ на панелях: срабатывает сразу и повторяется при удержании. */
@SuppressLint("ViewConstructor")
class EraseButton(context: Context, private val palette: Palette, private val onErase: () -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val timers = Handler(Looper.getMainLooper())
    private var held = false
    private val repeat = object : Runnable {
        override fun run() {
            if (!held) return
            onErase()
            timers.postDelayed(this, 55)
        }
    }

    override fun onDraw(canvas: Canvas) {
        box.set(3f * dp, 4f * dp, width - 3f * dp, height - 4f * dp)
        paint.color = if (held) palette.keyPressed else palette.serviceKey
        canvas.drawRoundRect(box, 7f * dp, 7f * dp, paint)
        paint.color = palette.label
        Glyphs.draw(canvas, Glyphs.erasePath(), box, 22f * dp, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = true
                Haptics.tick(context)
                onErase()
                timers.postDelayed(repeat, 420)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                held = false
                timers.removeCallbacks(repeat)
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        held = false
        timers.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }
}

/** Кнопка-надпись панели (АБВ, Очистить) в цветах клавиатуры. */
fun panelButton(context: Context, palette: Palette, text: String, onClick: () -> Unit): TextView {
    val dp = context.resources.displayMetrics.density
    return TextView(context).apply {
        this.text = text
        typeface = com.involta.voice.Volki.typeface(context)
        textSize = 15f
        setTextColor(palette.label)
        gravity = Gravity.CENTER
        minWidth = (56 * dp).toInt()
        setPadding((12 * dp).toInt(), 0, (12 * dp).toInt(), 0)
        background = GradientDrawable().apply {
            cornerRadius = 7 * dp
            setColor(palette.serviceKey)
        }
        setOnClickListener {
            Haptics.tick(context)
            onClick()
        }
    }
}
