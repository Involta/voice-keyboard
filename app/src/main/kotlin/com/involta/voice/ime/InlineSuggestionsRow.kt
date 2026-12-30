package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestion
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.annotation.RequiresApi

/**
 * Полоса inline-подсказок автозаполнения над клавишами (issue #10, Android 11+): сюда клавиатура
 * кладёт плашки, которые отдал сервис автозаполнения (логин, пароль, почта). Подсказок нет —
 * полоса невидима и высоты не занимает. Каждая плашка — отдельный InlineContentView (SurfaceControl),
 * его содержимое и нажатие обрабатывает сервис автозаполнения; клавиатура только ставит его в ряд.
 */
@SuppressLint("ViewConstructor")
class InlineSuggestionsRow(context: Context) : HorizontalScrollView(context) {
    /** Ряд плашек: по центру, если помещается; шире экрана — прокручивается вбок. */
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }
    /** Номер показа: подсказка, пришедшая после смены поля или нового ответа, уже не показывается. */
    private var generation = 0

    init {
        isFillViewport = true
        isHorizontalScrollBarEnabled = false
        val d = resources.displayMetrics.density
        minimumHeight = (52f * d).toInt()
        setPadding(0, (4f * d).toInt(), 0, (4f * d).toInt())
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        visibility = GONE
    }

    /**
     * Показать [suggestions]: каждая раздувается в размер по содержимому (WRAP_CONTENT, но в
     * пределах min/max из запроса) и встаёт в ряд. Пустой ответ — полосу спрятать.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun show(suggestions: List<InlineSuggestion>) {
        val gen = ++generation
        row.removeAllViews()
        if (suggestions.isEmpty()) {
            visibility = GONE
            return
        }
        visibility = VISIBLE
        val gap = (12f * resources.displayMetrics.density).toInt()
        for (s in suggestions.take(InlineAutofill.MAX_SUGGESTIONS)) {
            s.inflate(context, Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                context.mainExecutor) { view ->
                if (gen != generation) return@inflate
                val lp = view.layoutParams
                row.addView(view, LinearLayout.LayoutParams(lp?.width ?: ViewGroup.LayoutParams.WRAP_CONTENT,
                    lp?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = gap / 2
                    marginEnd = gap / 2
                })
            }
        }
    }

    /** Убрать подсказки (сменилось поле, клавиатура скрыта). */
    fun clear() {
        generation++
        row.removeAllViews()
        visibility = GONE
    }
}
